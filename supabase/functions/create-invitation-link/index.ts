// DentalClinics: generate single-use, expiring, hashed Dentist invitation links.
// Raw token is returned ONCE in the response and never persisted in Postgres.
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

function generateToken(): string {
  const raw = new Uint8Array(32);
  crypto.getRandomValues(raw);
  return Array.from(raw).map(b => b.toString(16).padStart(2, "0")).join("");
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
  const fullName = typeof body.full_name === "string" ? body.full_name.trim() : "";
  const email = typeof body.email === "string" ? body.email.trim().toLowerCase() : "";
  const phone = typeof body.phone === "string" ? body.phone.trim() : "";
  const specialty = typeof body.specialty === "string" ? body.specialty.trim() : "";
  const expiresHoursRaw = typeof body.expires_hours === "number" ? body.expires_hours : 72;
  const expiresHours = Math.min(Math.max(Math.round(expiresHoursRaw), 1), 168);

  if (!clinicId || fullName.length > 160 || phone.length > 40 || specialty.length > 120) {
    return reply(400, { error: "Invalid invitation details" });
  }
  if (email && !/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(email)) {
    return reply(400, { error: "Enter a valid email address or leave it blank" });
  }

  const bearer = authorization.slice("Bearer ".length);
  const caller = createClient(url, anonKey, {
    global: { headers: { Authorization: "Bearer " + bearer } },
    auth: { persistSession: false, autoRefreshToken: false },
  });
  const admin = createClient(url, serviceKey, {
    auth: { persistSession: false, autoRefreshToken: false },
  });

  const { data: authData, error: authError } = await caller.auth.getUser(bearer);
  if (authError || !authData.user) return reply(401, { error: "Your session is invalid or expired" });
  const callerId = authData.user.id;

  const [{ data: owner }, { data: manager }, { data: sub }] = await Promise.all([
    admin.from("app_owners").select("user_id").eq("user_id", callerId).maybeSingle(),
    admin.from("clinic_memberships")
      .select("id")
      .eq("clinic_id", clinicId)
      .eq("user_id", callerId)
      .eq("role", "MANAGER")
      .eq("active", true)
      .maybeSingle(),
    admin.from("clinic_subscriptions").select("status").eq("clinic_id", clinicId).maybeSingle(),
  ]);

  if (!owner && !manager) {
    return reply(403, { error: "Only a clinic Manager or platform owner can create invite links" });
  }
  if (!owner && sub && (sub.status === "READ_ONLY" || sub.status === "SUSPENDED")) {
    return reply(403, { error: "Renew your subscription before creating new invite links" });
  }

  const rawToken = generateToken();
  const tokenHash = await sha256Hex(rawToken);
  const expiresAt = new Date(Date.now() + expiresHours * 60 * 60 * 1000).toISOString();

  const { data: row, error: insertError } = await admin
    .from("clinic_invitations")
    .insert({
      clinic_id: clinicId,
      role: "DENTIST",
      email,
      full_name: fullName,
      phone,
      specialty,
      token_hash: tokenHash,
      expires_at: expiresAt,
      created_by: callerId,
    })
    .select("id, clinic_id, role, email, full_name, expires_at, created_at")
    .single();

  if (insertError || !row) {
    return reply(500, { error: "Could not create invitation link" });
  }

  await admin.from("audit_events").insert({
    clinic_id: clinicId,
    actor_id: callerId,
    action: "INVITATION_LINK_CREATED",
    target_type: "clinic_invitations",
    target_id: row.id,
    metadata: { role: "DENTIST", email, expires_at: expiresAt },
  });

  return reply(200, {
    invitation: row,
    token: rawToken,
    message: "Single-use invitation link created. It will only be shown once.",
  });
});
