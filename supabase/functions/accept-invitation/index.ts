import { createClient } from "https://esm.sh/@supabase/supabase-js@2";
const cors = { "Access-Control-Allow-Origin": "*", "Access-Control-Allow-Headers": "authorization, x-client-info, apikey, content-type", "Access-Control-Allow-Methods": "POST, OPTIONS" };
const reply = (status: number, payload: Record<string, unknown>) => new Response(JSON.stringify(payload), { status, headers: { ...cors, "Content-Type": "application/json" } });
const hex = (bytes: Uint8Array) => [...bytes].map((b) => b.toString(16).padStart(2, "0")).join("");
Deno.serve(async (req: Request) => {
  if (req.method === "OPTIONS") return new Response("ok", { headers: cors });
  if (req.method !== "POST") return reply(405, { error: "Method not allowed" });
  const url = Deno.env.get("SUPABASE_URL"), anon = Deno.env.get("SUPABASE_ANON_KEY"), service = Deno.env.get("SUPABASE_SERVICE_ROLE_KEY");
  if (!url || !anon || !service) return reply(500, { error: "Invitation service is not configured" });
  let b: Record<string, unknown>; try { b = await req.json(); } catch { return reply(400, { error: "Invalid JSON body" }); }
  const token = typeof b.token === "string" ? b.token.trim() : "";
  const name = typeof b.full_name === "string" ? b.full_name.trim() : "";
  const email = typeof b.email === "string" ? b.email.trim().toLowerCase() : "";
  const password = typeof b.password === "string" ? b.password : "";
  const phone = typeof b.phone === "string" ? b.phone.trim() : "";
  const specialty = typeof b.specialty === "string" ? b.specialty.trim() : "";
  const deviceId = typeof b.device_id === "string" ? b.device_id.trim().toLowerCase() : "";
  const deviceLabel = typeof b.device_label === "string" ? b.device_label.trim() : "";
  if (!/^[A-Za-z0-9_-]{40,50}$/.test(token) || !name || name.length > 160 ||
      !/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(email) || email.length > 254 ||
      password.length < 6 || password.length > 128 || phone.length > 40 ||
      specialty.length > 120 || !/^[a-f0-9]{64}$/.test(deviceId) || deviceLabel.length > 120) {
    return reply(400, { error: "Enter a valid invitation, name, email, and password" });
  }
  const digest = await crypto.subtle.digest("SHA-256", new TextEncoder().encode(token));
  const hash = hex(new Uint8Array(digest));
  const admin = createClient(url, service, { auth: { persistSession: false, autoRefreshToken: false } });
  const anonClient = createClient(url, anon, { auth: { persistSession: false, autoRefreshToken: false } });
  const { data: invite, error: lookupError } = await admin.from("clinic_invitations")
    .select("id,clinic_id,email,expires_at").eq("token_hash", hash)
    .is("redeemed_at", null).is("revoked_at", null).gt("expires_at", new Date().toISOString()).maybeSingle();
  if (lookupError) return reply(500, { error: "Could not validate invitation" });
  if (!invite) return reply(400, { error: "Invitation is invalid, expired, revoked, or already used" });
  if (invite.email && invite.email.toLowerCase() !== email) return reply(403, { error: "This invitation was issued for a different email address" });
  const { data: signup, error: signupError } = await anonClient.auth.signUp({ email, password, options: { data: { full_name: name } } });
  if (signupError || !signup.user) return reply(409, { error: signupError?.message ?? "Could not create account. If you already have an account, sign in first." });
  const { data: redeem, error: redeemError } = await admin.rpc("redeem_clinic_invitation_with_device", {
    p_token_hash: hash, p_user_id: signup.user.id, p_email: email, p_full_name: name,
    p_phone: phone, p_specialty: specialty, p_device_id: deviceId, p_device_label: deviceLabel,
  });
  if (redeemError || !redeem?.ok) {
    return reply(400, { error: redeem?.error ?? redeemError?.message ?? "Invitation could not be accepted. Contact the clinic owner before trying again." });
  }
  return reply(200, {
    accepted: true, status: "PENDING", request_id: redeem.request_id,
    email_confirmation_required: !signup.session, device_bound: true, multi_device_allowed: false,
    message: "Invitation accepted and bound to this device. Sign in on this same device; the clinic Manager must approve the membership request.",
  });
});