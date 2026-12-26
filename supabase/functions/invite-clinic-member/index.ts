import { createClient } from "https://esm.sh/@supabase/supabase-js@2";

const cors = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Headers": "authorization, x-client-info, apikey, content-type",
  "Access-Control-Allow-Methods": "POST, OPTIONS",
};
const reply = (status: number, payload: Record<string, unknown>) =>
  new Response(JSON.stringify(payload), { status, headers: { ...cors, "Content-Type": "application/json" } });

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
  const role = body.role;
  const email = typeof body.email === "string" ? body.email.trim().toLowerCase() : "";
  const fullName = typeof body.full_name === "string" ? body.full_name.trim() : "";
  const phone = typeof body.phone === "string" ? body.phone.trim() : "";
  const specialty = typeof body.specialty === "string" ? body.specialty.trim() : "";
  if (!/^[0-9a-f-]{36}$/i.test(clinicId) || !/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(email) ||
      email.length > 254 || !fullName || fullName.length > 160 || phone.length > 40 ||
      specialty.length > 120 || (role !== "MANAGER" && role !== "DENTIST")) {
    return reply(400, { error: "Provide a valid clinic, name, email, and role" });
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
  if (role === "MANAGER" && !isOwner) return reply(403, { error: "Only the application owner can invite a Manager" });

  if (role === "DENTIST") {
    const { data: manager, error: managerError } = await admin.from("clinic_memberships")
      .select("id").eq("clinic_id", clinicId).eq("user_id", callerId).eq("role", "MANAGER").eq("active", true).maybeSingle();
    if (managerError) return reply(500, { error: "Could not verify clinic-Manager access" });
    if (!manager && !isOwner) return reply(403, { error: "Only a Manager of this clinic can invite Dentists" });
  }

  const { data: duplicate, error: duplicateError } = await admin.from("clinic_memberships")
    .select("id").eq("clinic_id", clinicId).ilike("email", email).maybeSingle();
  if (duplicateError) return reply(500, { error: "Could not check existing clinic membership" });
  if (duplicate) return reply(409, { error: "This email already has a membership in this clinic" });

  const { data: invitation, error: inviteError } = await admin.auth.admin.inviteUserByEmail(email, {
    data: { full_name: fullName, clinic_id: clinicId, invited_role: role },
  });
  if (inviteError || !invitation.user) return reply(400, { error: inviteError?.message ?? "Invitation could not be sent" });

  const { error: membershipError } = await admin.from("clinic_memberships").insert({
    clinic_id: clinicId, user_id: invitation.user.id, role, full_name: fullName,
    email, phone, specialty, active: true, created_by: callerId,
  });
  if (membershipError) {
    return reply(500, { error: "The Auth invitation was sent, but clinic membership could not be saved. Contact the application owner before retrying." });
  }

  return reply(200, { invited: true, role, clinic_id: clinicId, email, message: "Invitation sent successfully" });
});
