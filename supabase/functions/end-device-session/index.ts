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
  if (!url || !anon) return reply(500, { error: "Session service is not configured" });

  const authorization = request.headers.get("Authorization") ?? "";
  if (!authorization.startsWith("Bearer ")) return reply(401, { error: "Sign in is required" });
  const token = authorization.slice(7);

  const caller = createClient(url, anon, {
    global: { headers: { Authorization: "Bearer " + token } },
    auth: { persistSession: false, autoRefreshToken: false },
  });
  const { data: authData, error: authError } = await caller.auth.getUser(token);
  if (authError || !authData.user) return reply(401, { error: "Your session is invalid or expired" });

  // Revoke only this device's local Auth session. Other signed-in devices
  // using the same account remain active.
  const logout = await fetch(url + "/auth/v1/logout?scope=local", {
    method: "POST",
    headers: {
      "apikey": anon,
      "Authorization": "Bearer " + token,
      "Content-Type": "application/json",
    },
  });
  if (!logout.ok) return reply(502, { error: "Could not revoke this device's sign-in session" });
  return reply(200, {
    signed_out: true,
    auth_session_revoked: true,
    other_device_sessions_preserved: true,
  });
});
