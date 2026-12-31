create table if not exists public.clinic_access_notes (
  clinic_id uuid primary key references public.clinic_subscriptions(clinic_id) on delete cascade,
  note text not null default '',
  updated_at timestamptz not null default now(),
  constraint clinic_access_notes_length_check check (length(note) <= 500)
);
alter table public.clinic_access_notes enable row level security;
revoke all on table public.clinic_access_notes from anon, authenticated;
grant select on table public.clinic_access_notes to authenticated;
drop policy if exists clinic_access_notes_owner_read on public.clinic_access_notes;
create policy clinic_access_notes_owner_read on public.clinic_access_notes
for select to authenticated using (public.is_app_owner());

revoke select on table public.clinic_subscriptions from authenticated;
grant select (
  clinic_id,status,access_type,trial_started_at,trial_ends_at,access_ends_at,
  platform_exempt,created_at,updated_at
) on table public.clinic_subscriptions to authenticated;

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
    access_ends_at=v_access_ends_at,granted_by=auth.uid(),updated_at=now()
  where clinic_id=p_clinic_id;
  insert into public.clinic_access_notes(clinic_id,note,updated_at)
  values(p_clinic_id,left(coalesce(p_note,''),500),now())
  on conflict(clinic_id) do update set note=excluded.note,updated_at=now();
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
    access_ends_at=null,granted_by=null,updated_at=now() where clinic_id=p_clinic_id;
  delete from public.clinic_access_notes where clinic_id=p_clinic_id;
  return jsonb_build_object('ok',true,'clinic_id',p_clinic_id,'status',v_status);
end;
$function$;

revoke all on function public.owner_set_clinic_access(uuid,text,integer,text) from public,anon;
revoke all on function public.owner_revoke_clinic_access(uuid) from public,anon;
grant execute on function public.owner_set_clinic_access(uuid,text,integer,text) to authenticated;
grant execute on function public.owner_revoke_clinic_access(uuid) to authenticated;
