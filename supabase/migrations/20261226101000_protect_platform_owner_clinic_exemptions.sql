alter table public.clinic_subscriptions
  add column if not exists platform_exempt boolean not null default false;

update public.clinic_subscriptions s
set platform_exempt = exists (
  select 1 from public.clinics c
  join public.app_owners ao on ao.user_id = c.created_by
  where c.id = s.clinic_id
);

create or replace function public.create_clinic_subscription_for_new_clinic()
returns trigger language plpgsql security definer set search_path = '' as $function$
declare v_owner boolean;
begin
  select exists(select 1 from public.app_owners ao where ao.user_id=new.created_by) into v_owner;
  insert into public.clinic_subscriptions(
    clinic_id,status,access_type,trial_started_at,trial_ends_at,platform_exempt
  ) values (
    new.id,case when v_owner then 'ACTIVE' else 'TRIALING' end,
    case when v_owner then 'OWNER_UNLIMITED' else 'STANDARD_TRIAL' end,
    now(),now()+interval '14 days',v_owner
  )
  on conflict(clinic_id) do nothing;
  return new;
end;
$function$;

create or replace function public.owner_set_clinic_access(
  p_clinic_id uuid,p_access_type text,p_duration_days integer default null,p_note text default ''
)
returns jsonb language plpgsql security definer set search_path = '' as $function$
declare v_access_ends_at timestamptz; v_platform_exempt boolean;
begin
  if not public.is_app_owner() then raise exception 'Only the platform owner can grant special clinic access'; end if;
  if p_access_type is null or p_access_type not in ('CUSTOM_DAYS','UNLIMITED') then
    raise exception 'Access type must be CUSTOM_DAYS or UNLIMITED';
  end if;
  if p_access_type='CUSTOM_DAYS' and (p_duration_days is null or p_duration_days<1 or p_duration_days>36500) then
    raise exception 'Custom access duration must be between 1 and 36500 days';
  end if;
  if length(coalesce(p_note,''))>500 then raise exception 'Private note must be 500 characters or fewer'; end if;
  select platform_exempt into v_platform_exempt from public.clinic_subscriptions where clinic_id=p_clinic_id;
  if not found then raise exception 'Clinic subscription not found'; end if;
  if v_platform_exempt then raise exception 'Platform-owner clinics are permanently exempt and cannot be changed here'; end if;
  if p_access_type='CUSTOM_DAYS' then v_access_ends_at:=now()+make_interval(days=>p_duration_days); else v_access_ends_at:=null; end if;
  update public.clinic_subscriptions set
    status='ACTIVE',
    access_type=case when p_access_type='UNLIMITED' then 'OWNER_UNLIMITED' else 'OWNER_CUSTOM' end,
    access_ends_at=v_access_ends_at,access_note=left(coalesce(p_note,''),500),
    granted_by=auth.uid(),updated_at=now()
  where clinic_id=p_clinic_id;
  return jsonb_build_object('ok',true,'clinic_id',p_clinic_id,
    'access_type',case when p_access_type='UNLIMITED' then 'OWNER_UNLIMITED' else 'OWNER_CUSTOM' end,
    'access_ends_at',v_access_ends_at);
end;
$function$;

create or replace function public.owner_revoke_clinic_access(p_clinic_id uuid)
returns jsonb language plpgsql security definer set search_path = '' as $function$
declare v_trial_ends_at timestamptz; v_status text; v_platform_exempt boolean;
begin
  if not public.is_app_owner() then raise exception 'Only the platform owner can revoke special clinic access'; end if;
  select trial_ends_at,platform_exempt into v_trial_ends_at,v_platform_exempt
  from public.clinic_subscriptions where clinic_id=p_clinic_id for update;
  if not found then raise exception 'Clinic subscription not found'; end if;
  if v_platform_exempt then raise exception 'Platform-owner clinics are permanently exempt and cannot be changed here'; end if;
  v_status:=case when v_trial_ends_at>now() then 'TRIALING' else 'READ_ONLY' end;
  update public.clinic_subscriptions set status=v_status,access_type='STANDARD_TRIAL',
    access_ends_at=null,access_note='',granted_by=null,updated_at=now() where clinic_id=p_clinic_id;
  return jsonb_build_object('ok',true,'clinic_id',p_clinic_id,'status',v_status);
end;
$function$;

revoke all on function public.create_clinic_subscription_for_new_clinic() from public,anon,authenticated;
revoke all on function public.owner_set_clinic_access(uuid,text,integer,text) from public,anon;
revoke all on function public.owner_revoke_clinic_access(uuid) from public,anon;
grant execute on function public.owner_set_clinic_access(uuid,text,integer,text) to authenticated;
grant execute on function public.owner_revoke_clinic_access(uuid) to authenticated;
