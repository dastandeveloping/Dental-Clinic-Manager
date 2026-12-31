-- The owner clinic-creation RPC is SECURITY DEFINER and performs its own
-- is_app_owner() authorization check. Authenticated clients need EXECUTE
-- permission to call it; anonymous/public callers must remain blocked.
revoke all on function public.create_clinic_for_owner(text, uuid, text, text, text, text)
  from public, anon, authenticated;

grant execute on function public.create_clinic_for_owner(text, uuid, text, text, text, text)
  to authenticated;
