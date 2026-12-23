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
  if (!url || !anonKey || !serviceKey) return reply(500, { error: "Clinic creation service is not configured" });

  const authorization = request.headers.get("Authorization");
  if (!authorization?.startsWith("Bearer ")) return reply(401, { error: "Sign in is required" });

  let body: Record<string, unknown>;
  try { body = await request.json(); } catch { return reply(400, { error: "Request body must be valid JSON" }); }

  const clinicName = typeof body.clinic_name === "string" ? body.clinic_name.trim() : "";
  const email = typeof body.manager_email === "string" ? body.manager_email.trim().toLowerCase() : "";
  const fullName = typeof body.manager_full_name === "string" ? body.manager_full_name.trim() : "";
  const phone = typeof body.manager_phone === "string" ? body.manager_phone.trim() : "";
  const specialty = typeof body.manager_specialty === "string" ? body.manager_specialty.trim() : "";
  const planCode = typeof body.plan_code === "string" && ["TRIAL", "STARTER", "PRO", "ENTERPRISE"].includes(body.plan_code)
    ? body.plan_code
    : "TRIAL";
  const trialDaysRaw = typeof body.trial_days === "number" ? body.trial_days : 14;
  const trialDays = Math.min(Math.max(Math.round(trialDaysRaw), 1), 365);

  if (clinicName.length < 1 || clinicName.length > 160 ||
      !/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(email) ||
      fullName.length < 1 || fullName.length > 160 || phone.length > 40 || specialty.length > 120) {
    return reply(400, { error: "Enter a valid clinic name and Manager name/email" });
  }

  const token = authorization.slice("Bearer ".length);
  const caller = createClient(url, anonKey, {
    global: { headers: { Authorization: "Bearer " + token } },
    auth: { persistSession: false, autoRefreshToken: false },
  });
  const admin = createClient(url, serviceKey, {
    auth: { persistSession: false, autoRefreshToken: false },
  });

  const { data: authData, error: authError } = await caller.auth.getUser(token);
  if (authError || !authData.user) return reply(401, { error: "Your session is invalid or expired" });

  const { data: owner, error: ownerError } = await admin
    .from("app_owners").select("user_id").eq("user_id", authData.user.id).maybeSingle();
  if (ownerError) return reply(500, { error: "Could not verify application-owner access" });
  if (!owner) return reply(403, { error: "Only the application owner can create clinics" });

  const { data: existing } = await admin
    .from("clinic_memberships").select("id").ilike("email", email).limit(1);
  if (existing?.length) return reply(409, { error: "This email already belongs to a clinic account" });

  const { data: clinic, error: clinicError } = await admin
    .from("clinics").insert({ name: clinicName, created_by: authData.user.id })
    .select("id,name,created_at").single();
  if (clinicError || !clinic) return reply(500, { error: "Could not create the clinic" });

  const planDefaults: Record<string, { status: string; maxDentists: number; maxPatients: number; price: number }> = {
    TRIAL: { status: "TRIALING", maxDentists: 3, maxPatients: 500, price: 0 },
    STARTER: { status: "ACTIVE", maxDentists: 3, maxPatients: 1500, price: 29 },
    PRO: { status: "ACTIVE", maxDentists: 10, maxPatients: 10000, price: 69 },
    ENTERPRISE: { status: "ACTIVE", maxDentists: 50, maxPatients: 100000, price: 149 },
  };
  const defaults = planDefaults[planCode];
  const trialEndsAt = new Date(Date.now() + trialDays * 24 * 60 * 60 * 1000).toISOString();
  const periodEnd = new Date(Date.now() + 30 * 24 * 60 * 60 * 1000).toISOString();

  await admin.from("clinic_subscriptions").upsert({
    clinic_id: clinic.id,
    plan_code: planCode,
    status: defaults.status,
    billing_cycle: "MONTHLY",
    monthly_price_usd: defaults.price,
    max_dentists: defaults.maxDentists,
    max_patients: defaults.maxPatients,
    trial_ends_at: planCode === "TRIAL" ? trialEndsAt : null,
    current_period_end: planCode === "TRIAL" ? trialEndsAt : periodEnd,
    updated_by: authData.user.id,
  });

  const { data: invitation, error: inviteError } = await admin.auth.admin.inviteUserByEmail(email, {
    data: { full_name: fullName, clinic_id: clinic.id, invited_role: "MANAGER" },
  });
  if (inviteError || !invitation.user) {
    await admin.from("clinics").delete().eq("id", clinic.id);
    return reply(400, { error: inviteError?.message ?? "Manager invitation could not be sent; clinic creation was rolled back" });
  }

  const { error: membershipError } = await admin.from("clinic_memberships").insert({
    clinic_id: clinic.id,
    user_id: invitation.user.id,
    role: "MANAGER",
    full_name: fullName,
    email,
    phone,
    specialty,
    active: true,
    created_by: authData.user.id,
  });

  if (membershipError) {
    return reply(500, {
      error: "The Manager invitation was sent, but membership creation failed. Do not retry; contact the application owner for reconciliation.",
      clinic_id: clinic.id,
    });
  }

  await admin.from("audit_events").insert({
    clinic_id: clinic.id,
    actor_id: authData.user.id,
    action: "CLINIC_CREATED",
    target_type: "clinics",
    target_id: clinic.id,
    metadata: { clinic_name: clinicName, plan_code: planCode, manager_email: email },
  });

  return reply(200, {
    clinic,
    plan_code: planCode,
    invited: true,
    manager_email: email,
    message: "Clinic created and Manager invitation sent",
  });
});
