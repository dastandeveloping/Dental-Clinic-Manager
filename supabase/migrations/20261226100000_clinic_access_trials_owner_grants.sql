create table if not exists public.clinic_subscriptions (
  clinic_id uuid primary key references public.clinics(id) on delete cascade,
  status text not null default 'TRIALING' check (status in ('TRIALING','ACTIVE','READ_ONLY','SUSPENDED')),
  access_type text not null default 'STANDARD_TRIAL' check (access_type in ('STANDARD_TRIAL','PAID','OWNER_CUSTOM','OWNER_UNLIMITED')),
  trial_started_at timestamptz not null default now(),
  trial_ends_at timestamptz not null,
  access_ends_at timestamptz null,
  access_note text not null default '',
  granted_by uuid null references auth.users(id),
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now(),
  constraint clinic_subscriptions_note_check check (length(access_note) <= 500)
);

alter table public.clinic_subscriptions enable row level security;
revoke all on table public.clinic_subscriptions from anon, authenticated;
grant select on table public.clinic_subscriptions to authenticated;
drop policy if exists clinic_subscriptions_read_authorized on public.clinic_subscriptions;
create policy clinic_subscriptions_read_authorized on public.clinic_subscriptions
for select to authenticated using (public.is_app_owner() or public.is_active_clinic_member(clinic_id));

insert into public.clinic_subscriptions (clinic_id,status,access_type,trial_started_at,trial_ends_at)
select c.id,
  case when exists(select 1 from public.app_owners ao where ao.user_id=c.created_by) then 'ACTIVE'
       when c.created_at + interval '14 days' > now() then 'TRIALING' else 'READ_ONLY' end,
  case when exists(select 1 from public.app_owners ao where ao.user_id=c.created_by) then 'OWNER_UNLIMITED' else 'STANDARD_TRIAL' end,
  c.created_at,c.created_at + interval '14 days'
from public.clinics c on conflict (clinic_id) do nothing;

create or replace function public.create_clinic_subscription_for_new_clinic()
returns trigger language plpgsql security definer set search_path = '' as $function$
declare v_owner boolean;
begin
  select exists(select 1 from public.app_owners ao where ao.user_id=new.created_by) into v_owner;
  insert into public.clinic_subscriptions(clinic_id,status,access_type,trial_started_at,trial_ends_at)
  values(new.id,case when v_owner then 'ACTIVE' else 'TRIALING' end,
    case when v_owner then 'OWNER_UNLIMITED' else 'STANDARD_TRIAL' end,now(),now()+interval '14 days')
  on conflict(clinic_id) do nothing;
  return new;
end;
$function$;

drop trigger if exists clinics_create_subscription on public.clinics;
create trigger clinics_create_subscription after insert on public.clinics
for each row execute function public.create_clinic_subscription_for_new_clinic();

create or replace function public.owner_set_clinic_access(
  p_clinic_id uuid,p_access_type text,p_duration_days integer default null,p_note text default ''
)
returns jsonb language plpgsql security definer set search_path = '' as $function$
declare v_access_ends_at timestamptz;
begin
  if not public.is_app_owner() then raise exception 'Only the platform owner can grant special clinic access'; end if;
  if p_access_type not in ('CUSTOM_DAYS','UNLIMITED') then raise exception 'Access type must be CUSTOM_DAYS or UNLIMITED'; end if;
  if p_access_type='CUSTOM_DAYS' and (p_duration_days is null or p_duration_days<1 or p_duration_days>36500) then
    raise exception 'Custom access duration must be between 1 and 36500 days';
  end if;
  if length(coalesce(p_note,''))>500 then raise exception 'Private note must be 500 characters or fewer'; end if;
  if not exists(select 1 from public.clinics c where c.id=p_clinic_id) then raise exception 'Clinic not found'; end if;
  if p_access_type='CUSTOM_DAYS' then v_access_ends_at:=now()+make_interval(days=>p_duration_days); else v_access_ends_at:=null; end if;
  insert into public.clinic_subscriptions(
    clinic_id,status,access_type,trial_started_at,trial_ends_at,access_ends_at,access_note,granted_by,updated_at
  ) values (
    p_clinic_id,'ACTIVE',case when p_access_type='UNLIMITED' then 'OWNER_UNLIMITED' else 'OWNER_CUSTOM' end,
    now(),now()+interval '14 days',v_access_ends_at,left(coalesce(p_note,''),500),auth.uid(),now()
  )
  on conflict(clinic_id) do update set
    status='ACTIVE',access_type=excluded.access_type,access_ends_at=excluded.access_ends_at,
    access_note=excluded.access_note,granted_by=auth.uid(),updated_at=now();
  return jsonb_build_object('ok',true,'clinic_id',p_clinic_id,
    'access_type',case when p_access_type='UNLIMITED' then 'OWNER_UNLIMITED' else 'OWNER_CUSTOM' end,
    'access_ends_at',v_access_ends_at);
end;
$function$;

create or replace function public.owner_revoke_clinic_access(p_clinic_id uuid)
returns jsonb language plpgsql security definer set search_path = '' as $function$
declare v_trial_ends_at timestamptz; v_status text;
begin
  if not public.is_app_owner() then raise exception 'Only the platform owner can revoke special clinic access'; end if;
  select trial_ends_at into v_trial_ends_at from public.clinic_subscriptions where clinic_id=p_clinic_id for update;
  if not found then raise exception 'Clinic subscription not found'; end if;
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
