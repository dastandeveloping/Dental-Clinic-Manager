create or replace function public.update_clinic_name_for_owner(
  p_clinic_id uuid,
  p_name text
) returns void
language plpgsql
security definer
set search_path = ''
as $function$
begin
  if not public.is_app_owner() then
    raise exception 'Only the application owner can rename clinics';
  end if;
  if p_clinic_id is null or p_name is null
     or length(trim(p_name)) < 1 or length(trim(p_name)) > 160 then
    raise exception 'Clinic name must contain 1 to 160 characters';
  end if;
  update public.clinics
     set name = trim(p_name)
   where id = p_clinic_id;
  if not found then
    raise exception 'Clinic not found';
  end if;
end;
$function$;
revoke all on function public.update_clinic_name_for_owner(uuid, text) from public, anon;
grant execute on function public.update_clinic_name_for_owner(uuid, text) to authenticated;
