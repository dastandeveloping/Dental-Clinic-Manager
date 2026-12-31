import { createClient } from "https://esm.sh/@supabase/supabase-js@2";

const cors = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Headers": "authorization, x-client-info, apikey, content-type",
  "Access-Control-Allow-Methods": "POST, OPTIONS",
};
const reply = (status: number, payload: Record<string, unknown>) =>
  new Response(JSON.stringify(payload), { status, headers: { ...cors, "Content-Type": "application/json" } });

function sessionIdFromJwt(token: string): string {
  const parts = token.split(".");
  if (parts.length !== 3) throw new Error("Invalid access token");
  const encoded = parts[1].replace(/-/g, "+").replace(/_/g, "/");
  const padded = encoded.padEnd(Math.ceil(encoded.length / 4) * 4, "=");
  const bytes = Uint8Array.from(atob(padded), c => c.charCodeAt(0));
  const claims = JSON.parse(new TextDecoder().decode(bytes)) as Record<string, unknown>;
  const id = typeof claims.session_id === "string" ? claims.session_id : "";
  if (!/^[0-9a-f-]{36}$/i.test(id)) throw new Error("This sign-in session cannot be verified. Sign in again.");
  return id;
}

function normalizePhone(raw: string): string {
  const cleaned = raw.trim().replace(/[\s().-]/g, "");
  const digits = cleaned.replace(/\D/g, "");
  let e164 = "";
  if (cleaned.startsWith("+")) e164 = "+" + digits;
  else if (digits.startsWith("00964")) e164 = "+" + digits.slice(2);
  else if (digits.startsWith("964")) e164 = "+" + digits;
  else if (digits.startsWith("0")) e164 = "+964" + digits.slice(1);
  if (!/^\+[1-9][0-9]{7,14}$/.test(e164)) throw new Error("Enter a valid Iraqi phone number or an international number beginning with +.");
  return e164;
}

function password(): string {
  const alphabet = "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz23456789!@#$%*-_";
  const bytes = new Uint8Array(28);
  crypto.getRandomValues(bytes);
  return Array.from(bytes, b => alphabet[b % alphabet.length]).join("");
}

Deno.serve(async (request: Request) => {
  if (request.method === "OPTIONS") return new Response("ok", { headers: cors });
  if (request.method !== "POST") return reply(405, { error: "Method not allowed" });

  const url = Deno.env.get("SUPABASE_URL");
  const anon = Deno.env.get("SUPABASE_ANON_KEY");
  const service = Deno.env.get("SUPABASE_SERVICE_ROLE_KEY");
  if (!url || !anon || !service) return reply(500, { error: "Direct Dentist setup is not configured" });

  const authorization = request.headers.get("Authorization") ?? "";
  if (!authorization.startsWith("Bearer ")) return reply(401, { error: "Sign in is required" });
  const token = authorization.slice(7);

  let body: Record<string, unknown>;
  try { body = await request.json(); } catch { return reply(400, { error: "Invalid JSON body" }); }
  const clinicId = typeof body.clinic_id === "string" ? body.clinic_id.trim() : "";
  const fullName = typeof body.full_name === "string" ? body.full_name.trim() : "";
  const rawPhone = typeof body.phone === "string" ? body.phone.trim() : "";
  const email = typeof body.email === "string" ? body.email.trim().toLowerCase() : "";
  const specialty = typeof body.specialty === "string" ? body.specialty.trim() : "";
  if (!/^[0-9a-f-]{36}$/i.test(clinicId) || !fullName || fullName.length > 160 ||
      !rawPhone || rawPhone.length > 40 || email.length > 254 ||
      (email && !/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(email)) || specialty.length > 120) {
    return reply(400, { error: "Full name and phone are required. Email and specialty are optional." });
  }

  let phone = "";
  let sessionId = "";
  try {
    phone = normalizePhone(rawPhone);
    sessionId = sessionIdFromJwt(token);
  } catch (error) {
    return reply(400, { error: error instanceof Error ? error.message : "Invalid phone or session" });
  }

  const caller = createClient(url, anon, {
    global: { headers: { Authorization: "Bearer " + token } },
    auth: { persistSession: false, autoRefreshToken: false },
  });
  const admin = createClient(url, service, { auth: { persistSession: false, autoRefreshToken: false } });

  const { data: authData, error: authError } = await caller.auth.getUser(token);
  if (authError || !authData.user) return reply(401, { error: "Your sign-in session is invalid or expired" });
  const userId = authData.user.id;

  const { data: owner, error: ownerError } = await admin.from("app_owners")
    .select("user_id").eq("user_id", userId).maybeSingle();
  if (ownerError) return reply(500, { error: "Could not verify Platform Owner access" });
  const isOwner = !!owner;

  const { data: clinic, error: clinicError } = await admin.from("clinics")
    .select("id").eq("id", clinicId).maybeSingle();
  if (clinicError) return reply(500, { error: "Could not verify the clinic" });
  if (!clinic) return reply(404, { error: "Clinic not found" });

  if (!isOwner) {
    const { data: manager, error: managerError } = await admin.from("clinic_memberships")
      .select("id").eq("clinic_id", clinicId).eq("user_id", userId)
      .eq("role", "MANAGER").eq("active", true).maybeSingle();
    if (managerError) return reply(500, { error: "Could not verify Manager permissions" });
    if (!manager) return reply(403, { error: "Only this clinic's active Manager can add Dentists" });

    const { data: binding, error: bindingError } = await admin.from("clinic_device_bindings")
      .select("device_id,active_session_id").eq("user_id", userId).maybeSingle();
    if (bindingError) return reply(500, { error: "Could not verify the active device session" });
    if (!binding || binding.active_session_id !== sessionId) {
      return reply(403, { error: "This sign-in is no longer the active approved device session. Sign in again on your approved phone." });
    }

    const { data: sub, error: subError } = await admin.from("clinic_subscriptions")
      .select("status,access_type,trial_ends_at,access_ends_at").eq("clinic_id", clinicId).maybeSingle();
    if (subError) return reply(500, { error: "Could not verify clinic access" });
    const now = Date.now();
    const trialExpired = sub?.access_type === "STANDARD_TRIAL" && !!sub.trial_ends_at &&
      Date.parse(sub.trial_ends_at) <= now;
    const customExpired = sub?.access_type === "OWNER_CUSTOM" && !!sub.access_ends_at &&
      Date.parse(sub.access_ends_at) <= now;
    if (sub && (sub.status === "READ_ONLY" || sub.status === "SUSPENDED" || trialExpired || customExpired)) {
      return reply(403, { error: "This clinic is read-only or suspended. The Manager cannot create new Dentist accounts until access is restored." });
    }
  }

  const { data: duplicatePhone, error: duplicatePhoneError } = await admin.from("clinic_memberships")
    .select("id").eq("clinic_id", clinicId).eq("phone", phone).limit(1);
  if (duplicatePhoneError) return reply(500, { error: "Could not check existing clinic phone numbers" });
  if (duplicatePhone?.length) return reply(409, { error: "This phone number is already assigned to a member of this clinic" });

  if (email) {
    const { data: duplicateEmail, error: duplicateEmailError } = await admin.from("clinic_memberships")
      .select("id").eq("clinic_id", clinicId).ilike("email", email).limit(1);
    if (duplicateEmailError) return reply(500, { error: "Could not check existing clinic email addresses" });
    if (duplicateEmail?.length) return reply(409, { error: "This email address is already assigned to a member of this clinic" });
  }

  const temporaryPassword = password();
  const userPayload: Record<string, unknown> = {
    phone,
    phone_confirm: true,
    password: temporaryPassword,
    user_metadata: { full_name: fullName, account_created_by_manager: true },
  };
  if (email) userPayload.email = email;

  const { data: created, error: createError } = await admin.auth.admin.createUser(userPayload as never);
  if (createError || !created.user) {
    const message = createError?.message ?? "Could not create the Dentist account";
    const duplicate = /already|registered|unique|exists/i.test(message);
    return reply(duplicate ? 409 : 400, {
      error: duplicate
        ? "This phone number or email is already registered with a DentalClinics account. Use the invitation option to assign an existing account, or enter a different phone number."
        : message,
    });
  }

  const { error: membershipError } = await admin.from("clinic_memberships").insert({
    clinic_id: clinicId,
    user_id: created.user.id,
    role: "DENTIST",
    full_name: fullName,
    email: email || null,
    phone,
    specialty,
    active: true,
    created_by: userId,
  });

  if (membershipError) {
    const { error: rollbackError } = await admin.auth.admin.deleteUser(created.user.id);
    console.error("Direct Dentist membership insert failed", {
      code: membershipError.code,
      message: membershipError.message,
      rollback_failed: !!rollbackError,
    });
    return reply(500, {
      error: rollbackError
        ? "The login account was created but clinic assignment and automatic rollback both failed. Contact the application owner before retrying."
        : "Clinic assignment failed; the newly created login account was safely rolled back. Correct the details and try again.",
    });
  }

  await admin.from("audit_events").insert({
    clinic_id: clinicId,
    actor_id: userId,
    action: "DENTIST_ACCOUNT_CREATED_DIRECT",
    target_type: "clinic_memberships",
    target_id: created.user.id,
    metadata: { phone, email: email || null, created_by_role: isOwner ? "OWNER" : "MANAGER" },
  });

  return reply(200, {
    created: true,
    role: "DENTIST",
    clinic_id: clinicId,
    full_name: fullName,
    phone,
    login_identifier: phone,
    temporary_password: temporaryPassword,
    email_optional: true,
    message: "Dentist account created. Share the temporary password with the Dentist privately.",
  });
});
