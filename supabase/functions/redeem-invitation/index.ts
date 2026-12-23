// DentalClinics: redeem a single-use Dentist invitation link into a PENDING approval request.
// Redeeming never activates clinic access automatically — a Manager or Platform Owner must approve.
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

async function sha256Hex(value: string): Promise<string> {
  const bytes = new TextEncoder().encode(value);
  const digest = await crypto.subtle.digest("SHA-256", bytes);
  return Array.from(new Uint8Array(digest)).map(b => b.toString(16).padStart(2, "0")).join("");
}

Deno.serve(async (request: Request) => {
  if (request.method === "OPTIONS") return new Response("ok", { headers: corsHeaders });
  if (request.method !== "POST") return reply(405, { error: "Method not allowed" });

  const url = Deno.env.get("SUPABASE_URL");
  const serviceKey = Deno.env.get("SUPABASE_SERVICE_ROLE_KEY");
  if (!url || !serviceKey) {
    return reply(500, { error: "Redemption service is not configured" });
  }

  let body: Record<string, unknown>;
  try {
    body = await request.json();
  } catch {
    return reply(400, { error: "Request body must be valid JSON" });
  }

  const rawToken = typeof body.token === "string" ? body.token.trim() : "";
  const fullName = typeof body.full_name === "string" ? body.full_name.trim() : "";
  const email = typeof body.email === "string" ? body.email.trim().toLowerCase() : "";
  const password = typeof body.password === "string" ? body.password : "";
  const phone = typeof body.phone === "string" ? body.phone.trim() : "";
  const specialty = typeof body.specialty === "string" ? body.specialty.trim() : "";

  if (!/^[a-f0-9]{64}$/i.test(rawToken)) {
    return reply(400, { error: "Invalid invitation token" });
  }
  if (!fullName || fullName.length > 160 || !/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(email)) {
    return reply(400, { error: "Provide your full name and a valid email address" });
  }
  if (password.length < 8) {
    return reply(400, { error: "Choose a password with at least 8 characters" });
  }

  const admin = createClient(url, serviceKey, {
    auth: { persistSession: false, autoRefreshToken: false },
  });

  const tokenHash = await sha256Hex(rawToken.toLowerCase());
  const { data: invite, error: lookupError } = await admin
    .from("clinic_invitations")
    .select("id, clinic_id, email, expires_at, redeemed_at, revoked_at")
    .eq("token_hash", tokenHash)
    .maybeSingle();

  if (lookupError || !invite) return reply(404, { error: "Invitation link not found or invalid" });
  if (invite.revoked_at) return reply(410, { error: "This invitation link was revoked by the clinic" });
  if (invite.redeemed_at) return reply(409, { error: "This invitation link has already been used" });
  if (new Date(invite.expires_at).getTime() < Date.now()) {
    return reply(410, { error: "This invitation link has expired" });
  }
  if (invite.email && invite.email.toLowerCase() !== email) {
    return reply(403, { error: "Please use the email address this invitation was issued for" });
  }

  const { data: created, error: authError } = await admin.auth.admin.createUser({
    email,
    password,
    email_confirm: false,
    user_metadata: { full_name: fullName, pending_clinic_id: invite.clinic_id },
  });
  if (authError || !created.user) {
    return reply(400, { error: authError?.message ?? "Could not create applicant account" });
  }

  const { error: reqError } = await admin.from("clinic_join_requests").insert({
    clinic_id: invite.clinic_id,
    invitation_id: invite.id,
    user_id: created.user.id,
    full_name: fullName,
    email,
    phone,
    specialty,
    status: "PENDING",
  });

  if (reqError) {
    return reply(500, { error: "Account created, but join request could not be saved. Contact the clinic Manager." });
  }

  await admin.from("clinic_invitations")
    .update({ redeemed_at: new Date().toISOString() })
    .eq("id", invite.id);

  await admin.from("audit_events").insert({
    clinic_id: invite.clinic_id,
    actor_id: created.user.id,
    action: "INVITATION_REDEEMED_PENDING",
    target_type: "clinic_invitations",
    target_id: invite.id,
    metadata: { email },
  });

  return reply(200, {
    submitted: true,
    status: "PENDING",
    message: "Your request was submitted and is waiting for clinic Manager approval.",
  });
});
