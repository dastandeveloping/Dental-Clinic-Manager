import { createClient } from "https://esm.sh/@supabase/supabase-js@2";
const cors = { "Access-Control-Allow-Origin": "*", "Access-Control-Allow-Headers": "authorization, x-client-info, apikey, content-type", "Access-Control-Allow-Methods": "POST, OPTIONS" };
const reply = (status: number, payload: Record<string, unknown>) => new Response(JSON.stringify(payload), { status, headers: { ...cors, "Content-Type": "application/json" } });
Deno.serve(async (req: Request) => {
  if (req.method === "OPTIONS") return new Response("ok", { headers: cors });
  if (req.method !== "POST") return reply(405, { error: "Method not allowed" });
  const url = Deno.env.get("SUPABASE_URL"), anon = Deno.env.get("SUPABASE_ANON_KEY"), service = Deno.env.get("SUPABASE_SERVICE_ROLE_KEY");
  if (!url || !anon || !service) return reply(500, { error: "Device management is not configured" });
  const authorization = req.headers.get("Authorization") ?? "";
  if (!authorization.startsWith("Bearer ")) return reply(401, { error: "Sign in is required" });
  let body: Record<string, unknown>; try { body = await req.json(); } catch { return reply(400, { error: "Invalid JSON body" }); }
  const action = typeof body.action === "string" ? body.action : "";
  const targetUserId = typeof body.user_id === "string" ? body.user_id.trim() : "";
  const token = authorization.slice(7);
  const caller = createClient(url, anon, { global: { headers: { Authorization: "Bearer " + token } }, auth: { persistSession: false, autoRefreshToken: false } });
  const admin = createClient(url, service, { auth: { persistSession: false, autoRefreshToken: false } });
  const { data: authData, error: authError } = await caller.auth.getUser(token);
  if (authError || !authData.user) return reply(401, { error: "Your session is invalid or expired" });
  const { data: owner, error: ownerError } = await admin.from("app_owners").select("user_id").eq("user_id", authData.user.id).maybeSingle();
  if (ownerError) return reply(500, { error: "Could not verify owner access" });
  if (!owner) return reply(403, { error: "Only the application owner can manage device transfers" });
  if (action === "approve") {
    if (!/^[0-9a-f-]{36}$/i.test(targetUserId)) return reply(400, { error: "A valid dentist account is required" });
    const { error } = await admin.rpc("approve_clinic_device_transfer", { p_user_id: targetUserId, p_owner_id: authData.user.id });
    if (error) return reply(409, { error: error.message || "Could not approve the device request" });
    return reply(200, { approved: true, user_id: targetUserId, message: "New device approved. The previous phone is blocked." });
  }
  if (action !== "list") return reply(400, { error: "Unsupported device-management action" });
  const { data: pending, error: pendingError } = await admin.from("clinic_device_bindings")
    .select("user_id,device_label,pending_device_label,pending_requested_at")
    .not("pending_device_id", "is", null).order("pending_requested_at", { ascending: true });
  if (pendingError) return reply(500, { error: "Could not load pending device requests" });
  const ids = (pending ?? []).map((p) => p.user_id);
  const memberships = ids.length
    ? await admin.from("clinic_memberships").select("user_id,full_name,email,clinic_id").in("user_id", ids)
    : { data: [], error: null };
  if (memberships.error) return reply(500, { error: "Could not load dentist details" });
  const clinicIds = [...new Set((memberships.data ?? []).map((m) => m.clinic_id))];
  const clinics = clinicIds.length
    ? await admin.from("clinics").select("id,name").in("id", clinicIds)
    : { data: [], error: null };
  if (clinics.error) return reply(500, { error: "Could not load clinic names" });
  const clinicName = new Map((clinics.data ?? []).map((c) => [c.id, c.name]));
  const byUser = new Map<string, { full_name: string; email: string; clinic_names: string[] }>();
  for (const m of memberships.data ?? []) {
    const item = byUser.get(m.user_id) ?? { full_name: m.full_name ?? "", email: m.email ?? "", clinic_names: [] };
    const name = clinicName.get(m.clinic_id);
    if (name && !item.clinic_names.includes(name)) item.clinic_names.push(name);
    byUser.set(m.user_id, item);
  }
  return reply(200, { requests: (pending ?? []).map((p) => ({
    user_id: p.user_id, full_name: byUser.get(p.user_id)?.full_name ?? "Dentist",
    email: byUser.get(p.user_id)?.email ?? "", clinic_names: byUser.get(p.user_id)?.clinic_names ?? [],
    current_device_label: p.device_label, pending_device_label: p.pending_device_label,
    pending_requested_at: p.pending_requested_at,
  })) });
});