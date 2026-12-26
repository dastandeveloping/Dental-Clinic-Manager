import { createClient } from "https://esm.sh/@supabase/supabase-js@2";

const cors = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Headers": "authorization, x-client-info, apikey, content-type",
  "Access-Control-Allow-Methods": "POST, OPTIONS",
};
const reply = (status: number, payload: Record<string, unknown>) =>
  new Response(JSON.stringify(payload), { status, headers: { ...cors, "Content-Type": "application/json" } });

const validEmail = (value: string) => /^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(value) && value.length <= 254;
const hex = (bytes: Uint8Array) => [...bytes].map((b) => b.toString(16).padStart(2, "0")).join("");

Deno.serve(async (request: Request) => {
  if (request.method === "OPTIONS") return new Response("ok", { headers: cors });
  if (request.method !== "POST") return reply(405, { error: "Method not allowed" });

  const url = Deno.env.get("SUPABASE_URL");
  const anonKey = Deno.env.get("SUPABASE_ANON_KEY");
  const serviceKey = Deno.env.get("SUPABASE_SERVICE_ROLE_KEY");
  if (!url || !anonKey || !serviceKey) return reply(500, { error: "Invitation service is not configured" });

  const authorization = request.headers.get("Authorization") ?? "";
  if (!authorization.startsWith("Bearer ")) return reply(401, { error: "Sign in is required" });

  let body: Record<string, unknown>;
  try { body = await request.json(); } catch { return reply(400, { error: "Invalid JSON body" }); }

  const clinicId = typeof body.clinic_id === "string" ? body.clinic_id.trim() : "";
  const email = typeof body.email === "string" ? body.email.trim().toLowerCase() : "";
  const fullName = typeof body.full_name === "string" ? body.full_name.trim() : "";
  const phone = typeof body.phone === "string" ? body.phone.trim() : "";
  const specialty = typeof body.specialty === "string" ? body.specialty.trim() : "";
  const expiresHours = Number.isInteger(body.expires_hours) ? Number(body.expires_hours) : 72;

  if (!/^[0-9a-f-]{36}$/i.test(clinicId) || !validEmail(email) ||
      fullName.length < 1 || fullName.length > 160 ||
      phone.length > 40 || specialty.length > 120 ||
      expiresHours < 1 || expiresHours > 168) {
    return reply(400, { error: "Enter the dentist's full name and a valid email address. Link expiry must be 1–168 hours." });
  }

  const callerToken = authorization.slice(7);
  const caller = createClient(url, anonKey, {
    global: { headers: { Authorization: "Bearer " + callerToken } },
    auth: { persistSession: false, autoRefreshToken: false },
  });
  const admin = createClient(url, serviceKey, { auth: { persistSession: false, autoRefreshToken: false } });

  const { data: authData, error: authError } = await caller.auth.getUser(callerToken);
  if (authError || !authData.user) return reply(401, { error: "Your session is invalid or expired" });
  const callerId = authData.user.id;

  const { data: clinic, error: clinicError } = await admin.from("clinics").select("id").eq("id", clinicId).maybeSingle();
  if (clinicError) return reply(500, { error: "Could not verify the clinic" });
  if (!clinic) return reply(404, { error: "Clinic not found" });

  const { data: owner, error: ownerError } = await admin.from("app_owners").select("user_id").eq("user_id", callerId).maybeSingle();
  if (ownerError) return reply(500, { error: "Could not verify application-owner access" });
  const isOwner = !!owner;

  const { data: manager, error: managerError } = await admin.from("clinic_memberships")
    .select("id").eq("clinic_id", clinicId).eq("user_id", callerId).eq("role", "MANAGER").eq("active", true).maybeSingle();
  if (managerError) return reply(500, { error: "Could not verify clinic-Manager access" });
  if (!isOwner && !manager) return reply(403, { error: "Only the application owner or this clinic's Manager can create invite links" });

  const { data: duplicate, error: duplicateError } = await admin.from("clinic_memberships")
    .select("id").eq("clinic_id", clinicId).ilike("email", email).maybeSingle();
  if (duplicateError) return reply(500, { error: "Could not check existing clinic membership" });
  if (duplicate) return reply(409, { error: "This email already belongs to a member of this clinic" });

  const random = new Uint8Array(32);
  crypto.getRandomValues(random);
  const token = btoa(String.fromCharCode(...random)).replace(/\+/g, "-").replace(/\//g, "_").replace(/=+$/g, "");
  const digest = await crypto.subtle.digest("SHA-256", new TextEncoder().encode(token));
  const tokenHash = hex(new Uint8Array(digest));
  const expiresAt = new Date(Date.now() + expiresHours * 60 * 60 * 1000).toISOString();

  const { data: invitation, error: insertError } = await admin.from("clinic_invitations").insert({
    clinic_id: clinicId,
    role: "DENTIST",
    email,
    full_name: fullName,
    phone,
    specialty,
    token_hash: tokenHash,
    expires_at: expiresAt,
    created_by: callerId,
  }).select("id").single();

  if (insertError || !invitation) return reply(500, { error: "Could not create the invitation link" });
  return reply(200, {
    token,
    invitation_id: invitation.id,
    role: "DENTIST",
    expires_at: expiresAt,
    message: "Single-use invitation link created",
  });
});
