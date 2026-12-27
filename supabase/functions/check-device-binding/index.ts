import { createClient } from "https://esm.sh/@supabase/supabase-js@2";
const cors = { "Access-Control-Allow-Origin": "*", "Access-Control-Allow-Headers": "authorization, x-client-info, apikey, content-type", "Access-Control-Allow-Methods": "POST, OPTIONS" };
const reply = (status: number, payload: Record<string, unknown>) => new Response(JSON.stringify(payload), { status, headers: { ...cors, "Content-Type": "application/json" } });

function readSessionId(jwt: string): string {
  const parts = jwt.split(".");
  if (parts.length !== 3) throw new Error("Invalid access token");
  const encoded = parts[1].replace(/-/g, "+").replace(/_/g, "/");
  const padded = encoded.padEnd(Math.ceil(encoded.length / 4) * 4, "=");
  const bytes = Uint8Array.from(atob(padded), (character) => character.charCodeAt(0));
  const claims = JSON.parse(new TextDecoder().decode(bytes)) as Record<string, unknown>;
  const sessionId = typeof claims.session_id === "string" ? claims.session_id : "";
  if (!/^[0-9a-f-]{36}$/i.test(sessionId)) throw new Error("This sign-in session cannot be verified. Please sign in again.");
  return sessionId;
}

Deno.serve(async (req: Request) => {
  if (req.method === "OPTIONS") return new Response("ok", { headers: cors });
  if (req.method !== "POST") return reply(405, { error: "Method not allowed" });
  const url = Deno.env.get("SUPABASE_URL"), anon = Deno.env.get("SUPABASE_ANON_KEY"), service = Deno.env.get("SUPABASE_SERVICE_ROLE_KEY");
  if (!url || !anon || !service) return reply(500, { error: "Device security is not configured" });
  const authorization = req.headers.get("Authorization") ?? "";
  if (!authorization.startsWith("Bearer ")) return reply(401, { error: "Sign in is required" });
  let body: Record<string, unknown>; try { body = await req.json(); } catch { return reply(400, { error: "Invalid JSON body" }); }
  const deviceId = typeof body.device_id === "string" ? body.device_id.trim().toLowerCase() : "";
  const deviceLabel = typeof body.device_label === "string" ? body.device_label.trim() : "";
  if (!/^[a-f0-9]{64}$/.test(deviceId) || deviceLabel.length > 120) return reply(400, { error: "A valid device identity is required" });

  const token = authorization.slice(7);
  const caller = createClient(url, anon, { global: { headers: { Authorization: "Bearer " + token } }, auth: { persistSession: false, autoRefreshToken: false } });
  const admin = createClient(url, service, { auth: { persistSession: false, autoRefreshToken: false } });
  const { data: authData, error: authError } = await caller.auth.getUser(token);
  if (authError || !authData.user) return reply(401, { error: "Your session is invalid or expired" });
  let sessionId = "";
  try { sessionId = readSessionId(token); } catch (error) {
    return reply(401, { error: error instanceof Error ? error.message : "Cannot verify sign-in session" });
  }

  const userId = authData.user.id;
  const { data: owner, error: ownerError } = await admin.from("app_owners").select("user_id").eq("user_id", userId).maybeSingle();
  if (ownerError) return reply(500, { error: "Could not verify account permissions" });
  if (owner) return reply(200, { allowed: true, owner_exempt: true });

  let { data: binding, error: bindingError } = await admin.from("clinic_device_bindings")
    .select("device_id,device_label,pending_device_id,pending_device_label,blocked_device_ids")
    .eq("user_id", userId).maybeSingle();
  if (bindingError) return reply(500, { error: "Could not verify this device" });

  if (!binding) {
    const { error: insertError } = await admin.from("clinic_device_bindings").insert({
      user_id: userId, device_id: deviceId, device_label: deviceLabel, active_session_id: sessionId,
    });
    if (!insertError) return reply(200, { allowed: true, first_device: true });
    if (insertError.code !== "23505") return reply(500, { error: "Could not register this device" });
    const retry = await admin.from("clinic_device_bindings")
      .select("device_id,device_label,pending_device_id,pending_device_label,blocked_device_ids")
      .eq("user_id", userId).maybeSingle();
    binding = retry.data; bindingError = retry.error;
    if (bindingError || !binding) return reply(500, { error: "Could not verify this device" });
  }

  const blocked = Array.isArray(binding.blocked_device_ids) ? binding.blocked_device_ids : [];
  const wasRetired = blocked.includes(deviceId);
  if (binding.device_id === deviceId && !wasRetired) {
    const { error: sessionError } = await admin.from("clinic_device_bindings")
      .update({ active_session_id: sessionId, updated_at: new Date().toISOString() })
      .eq("user_id", userId).eq("device_id", deviceId);
    if (sessionError) return reply(500, { error: "Could not verify the active device session" });
    return reply(200, { allowed: true, device_label: binding.device_label });
  }

  if (!binding.pending_device_id || binding.pending_device_id === deviceId) {
    const { error: pendingError } = await admin.from("clinic_device_bindings").update({
      pending_device_id: deviceId, pending_device_label: deviceLabel,
      pending_requested_at: new Date().toISOString(), updated_at: new Date().toISOString(),
    }).eq("user_id", userId);
    if (pendingError) return reply(500, { error: "Could not submit the device-change request" });
    return reply(403, {
      error: wasRetired
        ? "This phone was previously replaced. The application owner must approve its reactivation before you can use it again."
        : "This account is registered on another phone. Your device-change request has been sent to the application owner for approval.",
      code: wasRetired ? "DEVICE_REAPPROVAL_REQUIRED" : "DEVICE_APPROVAL_REQUIRED",
      pending_approval: true,
    });
  }

  return reply(403, { error: "A device-change request is already waiting for the application owner. Please contact the owner.", code: "DEVICE_APPROVAL_PENDING", pending_approval: true });
});