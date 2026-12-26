alter table public.clinic_device_bindings
  add column if not exists active_session_id uuid;

create or replace function public.is_active_clinic_member(target_clinic uuid)
returns boolean
language sql
stable
security definer
set search_path = ''
as $function$
  select exists (
    select 1
      from public.clinic_memberships cm
     where cm.clinic_id = target_clinic
       and cm.user_id = (select auth.uid())
       and cm.active = true
       and (
         not exists (
           select 1
             from public.clinic_device_bindings b
            where b.user_id = cm.user_id
         )
         or exists (
           select 1
             from public.clinic_device_bindings b
            where b.user_id = cm.user_id
              and b.active_session_id::text = (select auth.jwt() ->> 'session_id')
         )
       )
  );
$function$;

create or replace function public.approve_clinic_device_transfer(
  p_user_id uuid,
  p_owner_id uuid
) returns void
language plpgsql
security definer
set search_path = ''
as $function$
begin
  if p_user_id is null or p_owner_id is null or not exists (
    select 1 from public.app_owners ao where ao.user_id = p_owner_id
  ) then
    raise exception 'Only the application owner can approve device transfers';
  end if;

  update public.clinic_device_bindings
     set blocked_device_ids = case
           when device_id = any(blocked_device_ids) then blocked_device_ids
           else array_append(blocked_device_ids, device_id)
         end,
         device_id = pending_device_id,
         device_label = pending_device_label,
         bound_at = now(),
         active_session_id = null,
         pending_device_id = null,
         pending_device_label = '',
         pending_requested_at = null,
         transfer_approved_by = p_owner_id,
         transfer_approved_at = now(),
         updated_at = now()
   where user_id = p_user_id
     and pending_device_id is not null;

  if not found then
    raise exception 'No pending device-change request exists';
  end if;

  delete from auth.sessions where user_id = p_user_id;
end;
$function$;

revoke all on function public.approve_clinic_device_transfer(uuid, uuid)
  from public, anon, authenticated;
grant execute on function public.approve_clinic_device_transfer(uuid, uuid)
  to service_role;
