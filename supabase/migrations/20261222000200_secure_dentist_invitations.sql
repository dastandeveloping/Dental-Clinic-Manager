-- Require all Dentist invitations to pass through the trusted Edge Function.
-- This prevents a clinic Manager from attaching an arbitrary existing Auth user
-- by calling the earlier membership RPC directly.
revoke all on function public.add_dentist_to_clinic(uuid, uuid, text, text, text, text)
  from public, anon, authenticated;

-- Helper functions are used by RLS policies and checked RPCs. Keep them
-- callable by signed-in users only; they disclose only authorization booleans.
revoke all on function public.is_app_owner() from public, anon;
revoke all on function public.is_active_clinic_member(uuid) from public, anon;
revoke all on function public.is_clinic_manager(uuid) from public, anon;
grant execute on function public.is_app_owner() to authenticated;
grant execute on function public.is_active_clinic_member(uuid) to authenticated;
grant execute on function public.is_clinic_manager(uuid) to authenticated;
