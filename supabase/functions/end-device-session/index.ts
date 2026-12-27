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
  if (!/^[0-9a-f-]{36}$/i.test(id)) throw new Error("Session ID is missing from the signed access token");
  return id;
}

Deno.serve(async (request: Request) => {
  if (request.method === "OPTIONS") return new Response("ok", { headers: cors });
  if (request.method !== "POST") return reply(405, { error: "Method not allowed" });

  const url = Deno.env.get("SUPABASE_URL");
  const anon = Deno.env.get("SUPABASE_ANON_KEY");
  const service = Deno.env.get("SUPABASE_SERVICE_ROLE_KEY");
  if (!url || !anon || !service) return reply(500, { error: "Session service is not configured" });

  const authorization = request.headers.get("Authorization") ?? "";
  if (!authorization.startsWith("Bearer ")) return reply(401, { error: "Sign in is required" });
  const token = authorization.slice(7);
  const caller = createClient(url, anon, {
    global: { headers: { Authorization: "Bearer " + token } },
    auth: { persistSession: false, autoRefreshToken: false },
  });
  const admin = createClient(url, service, { auth: { persistSession: false, autoRefreshToken: false } });

  const { data: authData, error: authError } = await caller.auth.getUser(token);
  if (authError || !authData.user) return reply(401, { error: "Your session is invalid or expired" });
  let sessionId = "";
  try { sessionId = sessionIdFromJwt(token); } catch {
    return reply(401, { error: "Cannot identify this sign-in session. Sign in again." });
  }

  const { error: clearError } = await admin.from("clinic_device_bindings")
    .update({ active_session_id: null, updated_at: new Date().toISOString() })
    .eq("user_id", authData.user.id)
    .eq("active_session_id", sessionId);
  if (clearError) return reply(500, { error: "Could not invalidate the active clinic session. Local logout should still be completed." });

  // Revoke only this Auth session after the clinic RLS session binding has been cleared.
  const logout = await fetch(url + "/auth/v1/logout?scope=local", {
    method: "POST",
    headers: {
      "apikey": anon,
      "Authorization": "Bearer " + token,
      "Content-Type": "application/json",
    },
  });
  return reply(200, {
    signed_out: true,
    clinic_session_invalidated: true,
    auth_session_revoked: logout.ok,
  });
});
