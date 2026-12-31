import { createClient } from "https://esm.sh/@supabase/supabase-js@2";

const cors = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Headers": "authorization, x-client-info, apikey, content-type",
  "Access-Control-Allow-Methods": "POST, OPTIONS",
};
const reply = (status: number, payload: Record<string, unknown>) =>
  new Response(JSON.stringify(payload), { status, headers: { ...cors, "Content-Type": "application/json" } });

const hex = (bytes: Uint8Array) => [...bytes].map((b) => b.toString(16).padStart(2, "0")).join("");


function sessionIdFromJwt(token: string): string {
  const parts = token.split(".");
  if (parts.length !== 3) throw new Error("Invalid access token");
  const encoded = parts[1].replace(/-/g, "+").replace(/_/g, "/");
  const padded = encoded.padEnd(Math.ceil(encoded.length / 4) * 4, "=");
  const bytes = Uint8Array.from(atob(padded), c => c.charCodeAt(0));
  const claims = JSON.parse(new TextDecoder().decode(bytes)) as Record<string, unknown>;
  const id = typeof claims.session_id === "string" ? claims.session_id : "";
  if (!/^[0-9a-f-]{36}$/i.test(id)) throw new Error("Cannot verify this sign-in session");
  return id;
}

async function requireActiveDeviceSession(
  admin: ReturnType<typeof createClient>,
  userId: string,
  token: string
): Promise<string | null> {
  let sessionId = "";
  try { sessionId = sessionIdFromJwt(token); } catch {
    return "This sign-in session cannot be verified. Sign in again.";
  }
  const { data: binding, error } = await admin.from("clinic_device_bindings")
    .select("active_session_id").eq("user_id", userId).maybeSingle();
  if (error) return "Could not verify the active device session";
  if (!binding || binding.active_session_id !== sessionId) {
    return "This is not the currently approved active device session. Sign in again on your approved phone.";
  }
  return null;
}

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
  const expiresHours = Number.isInteger(body.expires_hours) ? Number(body.expires_hours) : 72;

  if (!/^[0-9a-f-]{36}$/i.test(clinicId) ||
      expiresHours < 1 || expiresHours > 168) {
    return reply(400, { error: "A valid clinic and link expiry (1–168 hours) are required." });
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
  if (clinicError) {
    console.error("create-invitation-link: clinic lookup failed", {
      code: clinicError.code,
      message: clinicError.message,
    });
    return reply(500, { error: "Could not verify the clinic" });
  }
  if (!clinic) return reply(404, { error: "Clinic not found" });

  const { data: owner, error: ownerError } = await admin.from("app_owners").select("user_id").eq("user_id", callerId).maybeSingle();
  if (ownerError) {
    console.error("create-invitation-link: owner lookup failed", {
      code: ownerError.code,
      message: ownerError.message,
    });
    return reply(500, { error: "Could not verify application-owner access" });
  }
  const isOwner = !!owner;
  if (!isOwner) {
    const sessionProblem = await requireActiveDeviceSession(admin, callerId, callerToken);
    if (sessionProblem) return reply(403, { error: sessionProblem });
  }

  const { data: manager, error: managerError } = await admin.from("clinic_memberships")
    .select("id").eq("clinic_id", clinicId).eq("user_id", callerId).eq("role", "MANAGER").eq("active", true).maybeSingle();
  if (managerError) {
    console.error("create-invitation-link: Manager lookup failed", {
      code: managerError.code,
      message: managerError.message,
    });
    return reply(500, { error: "Could not verify clinic-Manager access" });
  }
  if (!isOwner && !manager) return reply(403, { error: "Only the application owner or this clinic's Manager can create invite links" });

  const random = new Uint8Array(32);
  crypto.getRandomValues(random);
  const token = btoa(String.fromCharCode(...random)).replace(/\+/g, "-").replace(/\//g, "_").replace(/=+$/g, "");
  const digest = await crypto.subtle.digest("SHA-256", new TextEncoder().encode(token));
  const tokenHash = hex(new Uint8Array(digest));
  const expiresAt = new Date(Date.now() + expiresHours * 60 * 60 * 1000).toISOString();

  const { data: invitation, error: insertError } = await admin.from("clinic_invitations").insert({
    clinic_id: clinicId,
    role: "DENTIST",
    email: null,
    full_name: "",
    phone: "",
    specialty: "",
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
