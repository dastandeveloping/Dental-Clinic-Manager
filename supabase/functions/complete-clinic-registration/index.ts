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
  const anon = Deno.env.get("SUPABASE_ANON_KEY");
  const service = Deno.env.get("SUPABASE_SERVICE_ROLE_KEY");
  if (!url || !anon || !service) return reply(500, { error: "Clinic registration is not configured" });

  const authorization = request.headers.get("Authorization") ?? "";
  if (!authorization.startsWith("Bearer ")) return reply(401, { error: "Verify your email and sign in to finish clinic registration" });
  const token = authorization.slice(7);

  const caller = createClient(url, anon, {
    global: { headers: { Authorization: "Bearer " + token } },
    auth: { persistSession: false, autoRefreshToken: false },
  });
  const admin = createClient(url, service, { auth: { persistSession: false, autoRefreshToken: false } });

  const { data: authData, error: authError } = await caller.auth.getUser(token);
  if (authError || !authData.user) return reply(401, { error: "Your sign-in session is invalid or expired" });

  const user = authData.user;
  const metadata = (user.user_metadata ?? {}) as Record<string, unknown>;
  const registrationPending = metadata.dentalclinics_clinic_registration_pending === true;

  if (!registrationPending) {
    const { data: owner, error: ownerError } = await admin.from("app_owners")
      .select("user_id").eq("user_id", user.id).maybeSingle();
    if (ownerError) return reply(500, { error: "Could not verify account type" });
    if (owner) return reply(200, { registered: true, already_completed: true, owner_exempt: true });

    const { data: memberships, error: membershipError } = await admin.from("clinic_memberships")
      .select("id,clinic_id,role").eq("user_id", user.id).eq("active", true).limit(1);
    if (membershipError) return reply(500, { error: "Could not verify existing clinic access" });
    if (memberships?.length) {
      return reply(200, { registered: true, already_completed: true, existing_membership: true });
    }
    return reply(403, { error: "This account has no pending clinic registration or active clinic membership" });
  }
    return reply(403, { error: "This account has no pending clinic registration" });
  }

  const clinicName = typeof metadata.dentalclinics_clinic_name === "string"
    ? metadata.dentalclinics_clinic_name.trim() : "";
  const fullName = typeof metadata.full_name === "string"
    ? metadata.full_name.trim() : "";
  const phone = typeof metadata.phone === "string" ? metadata.phone.trim() : "";
  const email = typeof user.email === "string" ? user.email.trim().toLowerCase() : "";

  if (!clinicName || clinicName.length > 160 || !fullName || fullName.length > 160 ||
      !email || email.length > 254 || phone.length > 40) {
    return reply(400, { error: "Clinic name, Manager name, and valid account email are required" });
  }

  const { data: owner, error: ownerError } = await admin.from("app_owners")
    .select("user_id").eq("user_id", user.id).maybeSingle();
  if (ownerError) return reply(500, { error: "Could not verify account type" });
  if (owner) return reply(403, { error: "Platform Owner accounts do not use customer self-registration" });

  const { data: priorMemberships, error: membershipLookupError } = await admin.from("clinic_memberships")
    .select("id,clinic_id,role").eq("user_id", user.id).limit(5);
  if (membershipLookupError) return reply(500, { error: "Could not verify existing clinic access" });
  if (priorMemberships?.length) {
    const managerMembership = priorMemberships.find(m => m.role === "MANAGER");
    if (managerMembership) {
      const { data: existingClinic } = await admin.from("clinics")
        .select("id,name").eq("id", managerMembership.clinic_id).eq("created_by", user.id).maybeSingle();
      if (existingClinic) {
        await admin.auth.admin.updateUserById(user.id, {
          user_metadata: { ...metadata, dentalclinics_clinic_registration_pending: false, dentalclinics_clinic_registration_completed: true },
        });
        return reply(200, { registered: true, clinic: existingClinic, already_completed: true });
      }
    }
    return reply(409, { error: "This account already belongs to a clinic. Sign in and ask the clinic Manager to add your account instead." });
  }

  const { data: clinic, error: clinicError } = await admin.from("clinics")
    .insert({ name: clinicName, created_by: user.id })
    .select("id,name,created_at").single();
  if (clinicError || !clinic) {
    console.error("Self-registration clinic insert failed", { code: clinicError?.code, message: clinicError?.message });
    return reply(500, { error: "Could not create your clinic. No account access was changed; try again." });
  }

  const { error: createMembershipError } = await admin.from("clinic_memberships").insert({
    clinic_id: clinic.id,
    user_id: user.id,
    role: "MANAGER",
    full_name: fullName,
    email,
    phone,
    specialty: "",
    active: true,
    created_by: user.id,
  });

  if (createMembershipError) {
    const { error: rollbackError } = await admin.from("clinics").delete().eq("id", clinic.id);
    console.error("Self-registration membership insert failed", {
      code: createMembershipError.code,
      message: createMembershipError.message,
      rollback_failed: !!rollbackError,
    });
    return reply(500, { error: "Manager access could not be created. " + (rollbackError ? "Contact support before retrying." : "The incomplete clinic was rolled back; try again.") });
  }

  const { error: metadataError } = await admin.auth.admin.updateUserById(user.id, {
    user_metadata: { ...metadata, dentalclinics_clinic_registration_pending: false, dentalclinics_clinic_registration_completed: true },
  });
  if (metadataError) {
    console.error("Clinic created but registration metadata could not be finalized", { message: metadataError.message });
  }

  return reply(200, {
    registered: true,
    clinic: { id: clinic.id, name: clinic.name },
    manager_role: "MANAGER",
    trial_days: 14,
    message: "Clinic registered. Your 14-day customer trial has started.",
  });
});
