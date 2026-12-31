import { createClient } from "https://esm.sh/@supabase/supabase-js@2";
const cors = { "Access-Control-Allow-Origin": "*", "Access-Control-Allow-Headers": "authorization, x-client-info, apikey, content-type", "Access-Control-Allow-Methods": "POST, OPTIONS" };
const reply = (status: number, payload: Record<string, unknown>) =>
  new Response(JSON.stringify(payload), { status, headers: { ...cors, "Content-Type": "application/json" } });

Deno.serve(async (req: Request) => {
  if (req.method === "OPTIONS") return new Response("ok", { headers: cors });
  if (req.method !== "POST") return reply(405, { error: "Method not allowed" });

  const url = Deno.env.get("SUPABASE_URL");
  const anon = Deno.env.get("SUPABASE_ANON_KEY");
  const service = Deno.env.get("SUPABASE_SERVICE_ROLE_KEY");
  if (!url || !anon || !service) return reply(500, { error: "Account access service is not configured" });

  const authorization = req.headers.get("Authorization") ?? "";
  if (!authorization.startsWith("Bearer ")) return reply(401, { error: "Sign in is required" });
  const token = authorization.slice(7);
  const caller = createClient(url, anon, {
    global: { headers: { Authorization: "Bearer " + token } },
    auth: { persistSession: false, autoRefreshToken: false },
  });
  const admin = createClient(url, service, { auth: { persistSession: false, autoRefreshToken: false } });

  const { data: authData, error: authError } = await caller.auth.getUser(token);
  if (authError || !authData.user) return reply(401, { error: "Your session is invalid or expired" });

  const userId = authData.user.id;
  const { data: owner, error: ownerError } = await admin.from("app_owners")
    .select("user_id").eq("user_id", userId).maybeSingle();
  if (ownerError) return reply(500, { error: "Could not verify account permissions" });
  if (owner) return reply(200, { allowed: true, owner_exempt: true, multi_device: true });

  const { data: membership, error: membershipError } = await admin.from("clinic_memberships")
    .select("clinic_id").eq("user_id", userId).eq("active", true).limit(1).maybeSingle();
  if (membershipError) return reply(500, { error: "Could not verify clinic membership" });
  if (!membership) {
    return reply(403, {
      allowed: false,
      error: "This account is not assigned to an active clinic. Ask the clinic Manager to approve your account.",
      code: "ACTIVE_CLINIC_MEMBERSHIP_REQUIRED",
    });
  }

  // Device identity is diagnostic only. An active clinic membership authorizes
  // the same account on phones, tablets, and other trusted devices concurrently.
  return reply(200, {
    allowed: true,
    multi_device: true,
    device_binding_required: false,
    message: "Account access approved on this device.",
  });
});
