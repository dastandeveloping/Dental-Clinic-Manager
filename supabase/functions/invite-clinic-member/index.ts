// DentalClinics: trusted invitation endpoint.
// Deploy with Supabase secrets SUPABASE_URL, SUPABASE_ANON_KEY,
// and SUPABASE_SERVICE_ROLE_KEY. Never bundle the service-role key in an app.
import { createClient } from "https://esm.sh/@supabase/supabase-js@2";

const corsHeaders = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Headers": "authorization, x-client-info, apikey, content-type",
  "Access-Control-Allow-Methods": "POST, OPTIONS",
};

function reply(status: number, payload: Record<string, unknown>) {
  return new Response(JSON.stringify(payload), {
    status,
    headers: { ...corsHeaders, "Content-Type": "application/json" },
  });
}

Deno.serve(async (request: Request) => {
  if (request.method === "OPTIONS") return new Response("ok", { headers: corsHeaders });
  if (request.method !== "POST") return reply(405, { error: "Method not allowed" });

  const url = Deno.env.get("SUPABASE_URL");
  const anonKey = Deno.env.get("SUPABASE_ANON_KEY");
  const serviceKey = Deno.env.get("SUPABASE_SERVICE_ROLE_KEY");
  if (!url || !anonKey || !serviceKey) {
    return reply(500, { error: "Invitation service is not configured" });
  }

  const authorization = request.headers.get("Authorization");
  if (!authorization?.startsWith("Bearer ")) {
    return reply(401, { error: "Sign in is required" });
  }

  let body: Record<string, unknown>;
  try {
    body = await request.json();
  } catch {
    return reply(400, { error: "Request body must be valid JSON" });
  }

  const clinicId = typeof body.clinic_id === "string" ? body.clinic_id : "";
  const email = typeof body.email === "string" ? body.email.trim().toLowerCase() : "";
  const fullName = typeof body.full_name === "string" ? body.full_name.trim() : "";
  const phone = typeof body.phone === "string" ? body.phone.trim() : "";
  const specialty = typeof body.specialty === "string" ? body.specialty.trim() : "";
  const role = body.role;

  if (!clinicId || !/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(email) ||
      !fullName || fullName.length > 160 || phone.length > 40 ||
      specialty.length > 120 || (role !== "MANAGER" && role !== "DENTIST")) {
    return reply(400, { error: "Provide a valid clinic, email, name, and role" });
  }

  const token = authorization.slice("Bearer ".length);
  const callerClient = createClient(url, anonKey, {
    global: { headers: { Authorization: "Bearer " + token } },
    auth: { persistSession: false, autoRefreshToken: false },
  });
  const admin = createClient(url, serviceKey, {
    auth: { persistSession: false, autoRefreshToken: false },
  });

  const { data: authData, error: authError } = await callerClient.auth.getUser(token);
  if (authError || !authData.user) return reply(401, { error: "Your session is invalid or expired" });
  const callerId = authData.user.id;

  const { data: clinic, error: clinicError } = await admin
    .from("clinics").select("id").eq("id", clinicId).maybeSingle();
  if (clinicError) return reply(500, { error: "Could not verify clinic" });
  if (!clinic) return reply(404, { error: "Clinic not found" });

  const { data: owner, error: ownerError } = await admin
    .from("app_owners").select("user_id").eq("user_id", callerId).maybeSingle();
  if (ownerError) return reply(500, { error: "Could not verify application-owner access" });
  const isOwner = !!owner;

  if (role === "MANAGER" && !isOwner) {
    return reply(403, { error: "Only the application owner can invite a clinic Manager" });
  }

  if (role === "DENTIST") {
    const { data: manager, error: managerError } = await admin
      .from("clinic_memberships")
      .select("id")
      .eq("clinic_id", clinicId)
      .eq("user_id", callerId)
      .eq("role", "MANAGER")
      .eq("active", true)
      .maybeSingle();
    if (managerError) return reply(500, { error: "Could not verify clinic-Manager access" });
    if (!manager && !isOwner) {
      return reply(403, { error: "Only a Manager of this clinic can invite Dentists" });
    }
  }

  if (role === "DENTIST") {
    const [{ count: activeDentists }, { data: sub }] = await Promise.all([
      admin.from("clinic_memberships")
        .select("id", { count: "exact", head: true })
        .eq("clinic_id", clinicId)
        .eq("role", "DENTIST")
        .eq("active", true),
      admin.from("clinic_subscriptions")
        .select("max_dentists, status")
        .eq("clinic_id", clinicId)
        .maybeSingle(),
    ]);
    if (sub && (sub.status === "READ_ONLY" || sub.status === "SUSPENDED") && !isOwner) {
      return reply(403, { error: "Your clinic subscription is not active. Renew to invite new Dentists." });
    }
    if (sub && typeof activeDentists === "number" && activeDentists >= sub.max_dentists && !isOwner) {
      return reply(403, { error: `Dentist seat limit (${sub.max_dentists}) reached. Upgrade your plan to add more Dentists.` });
    }
  }

  const { data: duplicate, error: duplicateError } = await admin
    .from("clinic_memberships")
    .select("id")
    .eq("clinic_id", clinicId)
    .ilike("email", email)
    .maybeSingle();
  if (duplicateError) return reply(500, { error: "Could not check existing clinic membership" });
  if (duplicate) return reply(409, { error: "This email already has a membership in this clinic" });

  const { data: invitation, error: inviteError } = await admin.auth.admin.inviteUserByEmail(email, {
    data: { full_name: fullName, clinic_id: clinicId, invited_role: role },
  });
  if (inviteError || !invitation.user) {
    return reply(400, { error: inviteError?.message ?? "Invitation could not be sent" });
  }

  const { error: membershipError } = await admin.from("clinic_memberships").insert({
    clinic_id: clinicId,
    user_id: invitation.user.id,
    role,
    full_name: fullName,
    email,
    phone,
    specialty,
    active: true,
    created_by: callerId,
  });

  if (membershipError) {
    // The Auth invitation may already have been sent. Do not silently delete
    // an Auth user; return an explicit reconciliation message for the owner.
    return reply(500, {
      error: "The invitation was sent, but clinic membership could not be saved. Contact the application owner before retrying.",
    });
  }

  await admin.from("audit_events").insert({
    clinic_id: clinicId,
    actor_id: callerId,
    action: "MEMBER_INVITED_DIRECT",
    target_type: "clinic_memberships",
    target_id: invitation.user.id,
    metadata: { role, email },
  });

  return reply(200, {
    invited: true,
    role,
    clinic_id: clinicId,
    email,
    message: "Invitation sent successfully",
  });
});
