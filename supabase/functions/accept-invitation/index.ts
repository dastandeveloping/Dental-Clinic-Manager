import { createClient } from "https://esm.sh/@supabase/supabase-js@2";

const cors = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Headers": "authorization, x-client-info, apikey, content-type",
  "Access-Control-Allow-Methods": "POST, OPTIONS",
};
const reply = (status: number, payload: Record<string, unknown>) =>
  new Response(JSON.stringify(payload), { status, headers: { ...cors, "Content-Type": "application/json" } });
const hex = (bytes: Uint8Array) => [...bytes].map((b) => b.toString(16).padStart(2, "0")).join("");

Deno.serve(async (request: Request) => {
  if (request.method === "OPTIONS") return new Response("ok", { headers: cors });
  if (request.method !== "POST") return reply(405, { error: "Method not allowed" });

  const url = Deno.env.get("SUPABASE_URL");
  const anonKey = Deno.env.get("SUPABASE_ANON_KEY");
  const serviceKey = Deno.env.get("SUPABASE_SERVICE_ROLE_KEY");
  if (!url || !anonKey || !serviceKey) return reply(500, { error: "Invitation service is not configured" });

  let body: Record<string, unknown>;
  try { body = await request.json(); } catch { return reply(400, { error: "Invalid JSON body" }); }

  const token = typeof body.token === "string" ? body.token.trim() : "";
  const fullName = typeof body.full_name === "string" ? body.full_name.trim() : "";
  const email = typeof body.email === "string" ? body.email.trim().toLowerCase() : "";
  const password = typeof body.password === "string" ? body.password : "";
  const phone = typeof body.phone === "string" ? body.phone.trim() : "";
  const specialty = typeof body.specialty === "string" ? body.specialty.trim() : "";

  if (!/^[A-Za-z0-9_-]{40,50}$/.test(token) ||
      fullName.length < 1 || fullName.length > 160 ||
      !/^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$/.test(email) || email.length > 254 ||
      password.length < 6 || password.length > 128 ||
      phone.length > 40 || specialty.length > 120) {
    return reply(400, { error: "Enter a valid invitation, full name, email, and password (at least 6 characters)" });
  }

  const digest = await crypto.subtle.digest("SHA-256", new TextEncoder().encode(token));
  const tokenHash = hex(new Uint8Array(digest));
  const admin = createClient(url, serviceKey, { auth: { persistSession: false, autoRefreshToken: false } });
  const anon = createClient(url, anonKey, { auth: { persistSession: false, autoRefreshToken: false } });

  const { data: invitation, error: lookupError } = await admin.from("clinic_invitations")
    .select("id,clinic_id,email,expires_at")
    .eq("token_hash", tokenHash)
    .is("redeemed_at", null)
    .is("revoked_at", null)
    .gt("expires_at", new Date().toISOString())
    .maybeSingle();

  if (lookupError) return reply(500, { error: "Could not validate invitation" });
  if (!invitation) return reply(400, { error: "Invitation is invalid, expired, revoked, or already used" });
  if (invitation.email && invitation.email.toLowerCase() !== email) {
    return reply(403, { error: "This invitation was issued for a different email address" });
  }

  // Create the account through the public Supabase Auth sign-up API.
  // The invite itself is the one-time authorization; database redemption is atomic.
  const { data: signup, error: signupError } = await anon.auth.signUp({
    email,
    password,
    options: { data: { full_name: fullName } },
  });
  if (signupError || !signup.user) {
    return reply(409, { error: signupError?.message ?? "Could not create account. If you already have an account, sign in first." });
  }

  const { data: redemption, error: redemptionError } = await admin.rpc("redeem_clinic_invitation", {
    p_token_hash: tokenHash,
    p_user_id: signup.user.id,
    p_email: email,
    p_full_name: fullName,
    p_phone: phone,
    p_specialty: specialty,
  });

  if (redemptionError || !redemption?.ok) {
    return reply(500, {
      error: "Your account was created, but the join request could not be recorded. Sign in and try the invite link again. " +
        (redemption?.error ?? redemptionError?.message ?? ""),
    });
  }

  return reply(200, {
    accepted: true,
    status: "PENDING",
    request_id: redemption.request_id,
    email_confirmation_required: !signup.session,
    message: "Account created. Sign in; the clinic Manager must approve your join request.",
  });
});
