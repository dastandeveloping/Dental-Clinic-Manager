-- DentalClinics: commercial multi-tenant SaaS foundation.
-- Adds subscriptions/entitlements, hardened RLS, offline-sync-ready appointments & invoices,
-- secure single-use hashed invitations, pending Dentist approval queue, and append-only audit log.
-- Safe and idempotent: preserves existing clinics, memberships, and patients; never deletes data on expiry.

create extension if not exists pgcrypto;

-- ---------------------------------------------------------------------------
-- 1. Subscriptions & commercial entitlements (supports manual activation now
--    for cash/ZainCash/QiCard/bank transfer and automated webhooks later).
-- ---------------------------------------------------------------------------
create table if not exists public.clinic_subscriptions (
  clinic_id uuid primary key references public.clinics(id) on delete cascade,
  plan_code text not null default 'TRIAL'
    check (plan_code in ('TRIAL', 'STARTER', 'PRO', 'ENTERPRISE')),
  status text not null default 'TRIALING'
    check (status in ('TRIALING', 'ACTIVE', 'PAST_DUE', 'READ_ONLY', 'SUSPENDED')),
  billing_cycle text not null default 'MONTHLY'
    check (billing_cycle in ('MONTHLY', 'ANNUAL', 'CUSTOM')),
  monthly_price_usd numeric(10, 2) not null default 0 check (monthly_price_usd >= 0),
  max_dentists integer not null default 3 check (max_dentists between 1 and 500),
  max_patients integer not null default 500 check (max_patients between 1 and 1000000),
  trial_ends_at timestamptz default (now() + interval '14 days'),
  current_period_end timestamptz,
  payment_reference text not null default '',
  notes text not null default '',
  updated_by uuid references auth.users(id) on delete set null,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now()
);

-- Backfill any existing clinics with a 14-day trial so nothing is locked out.
insert into public.clinic_subscriptions (clinic_id, plan_code, status, trial_ends_at)
select c.id, 'TRIAL', 'TRIALING', now() + interval '14 days'
from public.clinics c
on conflict (clinic_id) do nothing;

alter table public.clinic_subscriptions enable row level security;

drop policy if exists clinic_subscriptions_select_authorized on public.clinic_subscriptions;
create policy clinic_subscriptions_select_authorized on public.clinic_subscriptions
for select to authenticated
using (public.is_app_owner() or public.is_active_clinic_member(clinic_id));

revoke all on public.clinic_subscriptions from anon;
revoke insert, update, delete on public.clinic_subscriptions from authenticated;
grant select on public.clinic_subscriptions to authenticated;

create or replace function public.is_clinic_writable(target_clinic uuid)
returns boolean
language sql stable security definer
set search_path = ''
as $$
  select
    public.is_app_owner()
    or exists (
      select 1
      from public.clinic_subscriptions s
      where s.clinic_id = target_clinic
        and (
          s.status in ('ACTIVE', 'PAST_DUE')
          or (
            s.status = 'TRIALING'
            and (s.trial_ends_at is null or s.trial_ends_at > now() - interval '3 days')
          )
        )
    )
    -- Graceful fallback for legacy clinics created before subscriptions row exists.
    or not exists (
      select 1 from public.clinic_subscriptions s where s.clinic_id = target_clinic
    );
$$;

revoke all on function public.is_clinic_writable(uuid) from public, anon;
grant execute on function public.is_clinic_writable(uuid) to authenticated;

-- ---------------------------------------------------------------------------
-- 2. Append-only audit events (security, billing, invitations, approvals).
-- ---------------------------------------------------------------------------
create table if not exists public.audit_events (
  id uuid primary key default gen_random_uuid(),
  clinic_id uuid references public.clinics(id) on delete set null,
  actor_id uuid references auth.users(id) on delete set null,
  action text not null check (length(trim(action)) between 1 and 120),
  target_type text not null default '',
  target_id text not null default '',
  metadata jsonb not null default '{}'::jsonb,
  created_at timestamptz not null default now()
);

create index if not exists audit_events_clinic_created_idx
  on public.audit_events(clinic_id, created_at desc);
create index if not exists audit_events_created_idx
  on public.audit_events(created_at desc);

alter table public.audit_events enable row level security;

drop policy if exists audit_events_select_scoped on public.audit_events;
create policy audit_events_select_scoped on public.audit_events
for select to authenticated
using (
  public.is_app_owner()
  or (clinic_id is not null and public.is_clinic_manager(clinic_id))
);

revoke all on public.audit_events from anon;
revoke insert, update, delete on public.audit_events from authenticated;
grant select on public.audit_events to authenticated;

create or replace function public.log_audit_event(
  p_clinic_id uuid,
  p_action text,
  p_target_type text default '',
  p_target_id text default '',
  p_metadata jsonb default '{}'::jsonb
)
returns void
language sql security definer
set search_path = ''
as $$
  insert into public.audit_events (clinic_id, actor_id, action, target_type, target_id, metadata)
  values (p_clinic_id, (select auth.uid()), p_action, coalesce(p_target_type, ''), coalesce(p_target_id, ''), coalesce(p_metadata, '{}'::jsonb));
$$;

revoke all on function public.log_audit_event(uuid, text, text, text, jsonb) from public, anon, authenticated;

-- ---------------------------------------------------------------------------
-- 3. Shared updated_at & immutability helpers for clinic-scoped tables.
-- ---------------------------------------------------------------------------
create or replace function public.touch_updated_at()
returns trigger
language plpgsql
set search_path = ''
as $$
begin
  new.updated_at = now();
  return new;
end;
$$;

create or replace function public.guard_immutable_clinic_ownership()
returns trigger
language plpgsql
set search_path = ''
as $$
begin
  if new.clinic_id is distinct from old.clinic_id then
    raise exception 'Record cannot be moved to another clinic';
  end if;
  if new.created_by is distinct from old.created_by then
    raise exception 'Record creator cannot be changed';
  end if;
  return new;
end;
$$;

-- Harden clinic_patients if it already exists.
do $$
begin
  if exists (
    select 1 from information_schema.tables
    where table_schema = 'public' and table_name = 'clinic_patients'
  ) then
    drop trigger if exists clinic_patients_guard_ownership on public.clinic_patients;
    create trigger clinic_patients_guard_ownership
    before update on public.clinic_patients
    for each row execute function public.guard_immutable_clinic_ownership();

    drop policy if exists clinic_patients_insert_member on public.clinic_patients;
    create policy clinic_patients_insert_member on public.clinic_patients
    for insert to authenticated
    with check (
      created_by = (select auth.uid())
      and public.is_clinic_writable(clinic_id)
      and (
        public.is_app_owner()
        or public.is_active_clinic_member(clinic_id)
      )
      and (
        assigned_dentist_id is null
        or assigned_dentist_id = (select auth.uid())
        or public.is_clinic_manager(clinic_id)
        or public.is_app_owner()
      )
    );

    drop policy if exists clinic_patients_update_member on public.clinic_patients;
    create policy clinic_patients_update_member on public.clinic_patients
    for update to authenticated
    using (
      public.is_app_owner()
      or (public.is_active_clinic_member(clinic_id) and public.is_clinic_writable(clinic_id))
    )
    with check (
      (
        public.is_app_owner()
        or (public.is_active_clinic_member(clinic_id) and public.is_clinic_writable(clinic_id))
      )
      and (
        assigned_dentist_id is null
        or assigned_dentist_id = (select auth.uid())
        or public.is_clinic_manager(clinic_id)
        or public.is_app_owner()
      )
    );
  end if;
end;
$$;

-- ---------------------------------------------------------------------------
-- 4. Clinic-scoped appointments (offline-sync friendly with soft deletes).
-- ---------------------------------------------------------------------------
create table if not exists public.clinic_appointments (
  id uuid primary key default gen_random_uuid(),
  clinic_id uuid not null references public.clinics(id) on delete cascade,
  patient_id uuid references public.clinic_patients(id) on delete set null,
  patient_name text not null check (length(trim(patient_name)) between 1 and 180),
  dentist_id uuid references auth.users(id) on delete set null,
  title text not null check (length(trim(title)) between 1 and 180),
  starts_at timestamptz not null,
  duration_minutes integer not null default 30 check (duration_minutes between 5 and 480),
  status text not null default 'SCHEDULED'
    check (status in ('SCHEDULED', 'CONFIRMED', 'COMPLETED', 'CANCELLED', 'NO_SHOW')),
  notes text not null default '',
  created_by uuid not null references auth.users(id),
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now(),
  deleted_at timestamptz
);

create index if not exists clinic_appointments_clinic_starts_idx
  on public.clinic_appointments(clinic_id, starts_at desc);
create index if not exists clinic_appointments_clinic_updated_idx
  on public.clinic_appointments(clinic_id, updated_at desc);

alter table public.clinic_appointments enable row level security;

drop policy if exists clinic_appointments_select_member on public.clinic_appointments;
create policy clinic_appointments_select_member on public.clinic_appointments
for select to authenticated
using (public.is_app_owner() or public.is_active_clinic_member(clinic_id));

drop policy if exists clinic_appointments_insert_member on public.clinic_appointments;
create policy clinic_appointments_insert_member on public.clinic_appointments
for insert to authenticated
with check (
  created_by = (select auth.uid())
  and (public.is_app_owner() or (public.is_active_clinic_member(clinic_id) and public.is_clinic_writable(clinic_id)))
);

drop policy if exists clinic_appointments_update_member on public.clinic_appointments;
create policy clinic_appointments_update_member on public.clinic_appointments
for update to authenticated
using (public.is_app_owner() or (public.is_active_clinic_member(clinic_id) and public.is_clinic_writable(clinic_id)))
with check (public.is_app_owner() or (public.is_active_clinic_member(clinic_id) and public.is_clinic_writable(clinic_id)));

drop policy if exists clinic_appointments_delete_manager on public.clinic_appointments;
create policy clinic_appointments_delete_manager on public.clinic_appointments
for delete to authenticated
using (public.is_app_owner() or public.is_clinic_manager(clinic_id));

revoke all on public.clinic_appointments from anon;
grant select, insert, update, delete on public.clinic_appointments to authenticated;

drop trigger if exists clinic_appointments_touch_updated_at on public.clinic_appointments;
create trigger clinic_appointments_touch_updated_at
before update on public.clinic_appointments
for each row execute function public.touch_updated_at();

drop trigger if exists clinic_appointments_guard_ownership on public.clinic_appointments;
create trigger clinic_appointments_guard_ownership
before update on public.clinic_appointments
for each row execute function public.guard_immutable_clinic_ownership();

-- ---------------------------------------------------------------------------
-- 5. Clinic-scoped invoices & payments (USD + IQD ready for clinics in Iraq).
-- ---------------------------------------------------------------------------
create table if not exists public.clinic_invoices (
  id uuid primary key default gen_random_uuid(),
  clinic_id uuid not null references public.clinics(id) on delete cascade,
  patient_id uuid references public.clinic_patients(id) on delete set null,
  patient_name text not null check (length(trim(patient_name)) between 1 and 180),
  description text not null check (length(trim(description)) between 1 and 240),
  currency text not null default 'USD' check (currency in ('USD', 'IQD')),
  total_amount numeric(14, 2) not null check (total_amount >= 0),
  paid_amount numeric(14, 2) not null default 0 check (paid_amount >= 0),
  status text not null default 'UNPAID' check (status in ('UNPAID', 'PARTIAL', 'PAID', 'VOID')),
  notes text not null default '',
  issued_at timestamptz not null default now(),
  created_by uuid not null references auth.users(id),
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now(),
  deleted_at timestamptz,
  constraint clinic_invoices_paid_lte_total check (paid_amount <= total_amount or status = 'VOID')
);

create index if not exists clinic_invoices_clinic_issued_idx
  on public.clinic_invoices(clinic_id, issued_at desc);

alter table public.clinic_invoices enable row level security;

drop policy if exists clinic_invoices_select_member on public.clinic_invoices;
create policy clinic_invoices_select_member on public.clinic_invoices
for select to authenticated
using (public.is_app_owner() or public.is_active_clinic_member(clinic_id));

drop policy if exists clinic_invoices_insert_member on public.clinic_invoices;
create policy clinic_invoices_insert_member on public.clinic_invoices
for insert to authenticated
with check (
  created_by = (select auth.uid())
  and (public.is_app_owner() or (public.is_active_clinic_member(clinic_id) and public.is_clinic_writable(clinic_id)))
);

drop policy if exists clinic_invoices_update_member on public.clinic_invoices;
create policy clinic_invoices_update_member on public.clinic_invoices
for update to authenticated
using (public.is_app_owner() or (public.is_active_clinic_member(clinic_id) and public.is_clinic_writable(clinic_id)))
with check (public.is_app_owner() or (public.is_active_clinic_member(clinic_id) and public.is_clinic_writable(clinic_id)));

drop policy if exists clinic_invoices_delete_manager on public.clinic_invoices;
create policy clinic_invoices_delete_manager on public.clinic_invoices
for delete to authenticated
using (public.is_app_owner() or public.is_clinic_manager(clinic_id));

revoke all on public.clinic_invoices from anon;
grant select, insert, update, delete on public.clinic_invoices to authenticated;

drop trigger if exists clinic_invoices_touch_updated_at on public.clinic_invoices;
create trigger clinic_invoices_touch_updated_at
before update on public.clinic_invoices
for each row execute function public.touch_updated_at();

drop trigger if exists clinic_invoices_guard_ownership on public.clinic_invoices;
create trigger clinic_invoices_guard_ownership
before update on public.clinic_invoices
for each row execute function public.guard_immutable_clinic_ownership();

-- ---------------------------------------------------------------------------
-- 6. Secure hashed, expiring, single-use invitations & Dentist approval queue.
-- ---------------------------------------------------------------------------
create table if not exists public.clinic_invitations (
  id uuid primary key default gen_random_uuid(),
  clinic_id uuid not null references public.clinics(id) on delete cascade,
  role text not null default 'DENTIST' check (role in ('DENTIST', 'MANAGER')),
  email text not null default '',
  full_name text not null default '',
  phone text not null default '',
  specialty text not null default '',
  token_hash text not null unique,
  expires_at timestamptz not null,
  redeemed_at timestamptz,
  revoked_at timestamptz,
  created_by uuid not null references auth.users(id),
  created_at timestamptz not null default now()
);

create index if not exists clinic_invitations_clinic_idx
  on public.clinic_invitations(clinic_id, created_at desc);

alter table public.clinic_invitations enable row level security;

drop policy if exists clinic_invitations_select_scoped on public.clinic_invitations;
create policy clinic_invitations_select_scoped on public.clinic_invitations
for select to authenticated
using (public.is_app_owner() or public.is_clinic_manager(clinic_id));

revoke all on public.clinic_invitations from anon;
revoke insert, update, delete on public.clinic_invitations from authenticated;
grant select on public.clinic_invitations to authenticated;

create table if not exists public.clinic_join_requests (
  id uuid primary key default gen_random_uuid(),
  clinic_id uuid not null references public.clinics(id) on delete cascade,
  invitation_id uuid references public.clinic_invitations(id) on delete set null,
  user_id uuid references auth.users(id) on delete set null,
  full_name text not null check (length(trim(full_name)) between 1 and 160),
  email text not null check (length(trim(email)) between 3 and 254),
  phone text not null default '',
  specialty text not null default '',
  status text not null default 'PENDING' check (status in ('PENDING', 'APPROVED', 'REJECTED')),
  reviewer_id uuid references auth.users(id) on delete set null,
  reviewed_at timestamptz,
  decision_note text not null default '',
  created_at timestamptz not null default now()
);

create index if not exists clinic_join_requests_clinic_status_idx
  on public.clinic_join_requests(clinic_id, status, created_at desc);

alter table public.clinic_join_requests enable row level security;

drop policy if exists clinic_join_requests_select_scoped on public.clinic_join_requests;
create policy clinic_join_requests_select_scoped on public.clinic_join_requests
for select to authenticated
using (
  public.is_app_owner()
  or public.is_clinic_manager(clinic_id)
  or (user_id is not null and user_id = (select auth.uid()))
);

revoke all on public.clinic_join_requests from anon;
revoke insert, update, delete on public.clinic_join_requests from authenticated;
grant select on public.clinic_join_requests to authenticated;

-- ---------------------------------------------------------------------------
-- 7. Checked RPCs for billing, approvals, invitations & member lifecycle.
-- ---------------------------------------------------------------------------
create or replace function public.owner_update_clinic_subscription(
  p_clinic_id uuid,
  p_plan_code text,
  p_status text,
  p_billing_cycle text,
  p_monthly_price_usd numeric,
  p_max_dentists integer,
  p_max_patients integer,
  p_trial_ends_at timestamptz default null,
  p_current_period_end timestamptz default null,
  p_payment_reference text default '',
  p_notes text default ''
)
returns void
language plpgsql security definer
set search_path = ''
as $$
begin
  if not public.is_app_owner() then
    raise exception 'Only the application owner can update clinic subscriptions';
  end if;
  if not exists (select 1 from public.clinics c where c.id = p_clinic_id) then
    raise exception 'Clinic not found';
  end if;
  insert into public.clinic_subscriptions (
    clinic_id, plan_code, status, billing_cycle, monthly_price_usd,
    max_dentists, max_patients, trial_ends_at, current_period_end,
    payment_reference, notes, updated_by, updated_at
  ) values (
    p_clinic_id, p_plan_code, p_status, p_billing_cycle, coalesce(p_monthly_price_usd, 0),
    p_max_dentists, p_max_patients, p_trial_ends_at, p_current_period_end,
    coalesce(trim(p_payment_reference), ''), coalesce(trim(p_notes), ''),
    (select auth.uid()), now()
  )
  on conflict (clinic_id) do update set
    plan_code = excluded.plan_code,
    status = excluded.status,
    billing_cycle = excluded.billing_cycle,
    monthly_price_usd = excluded.monthly_price_usd,
    max_dentists = excluded.max_dentists,
    max_patients = excluded.max_patients,
    trial_ends_at = excluded.trial_ends_at,
    current_period_end = excluded.current_period_end,
    payment_reference = excluded.payment_reference,
    notes = excluded.notes,
    updated_by = excluded.updated_by,
    updated_at = now();

  perform public.log_audit_event(
    p_clinic_id,
    'SUBSCRIPTION_UPDATED',
    'clinic_subscriptions',
    p_clinic_id::text,
    jsonb_build_object(
      'plan_code', p_plan_code,
      'status', p_status,
      'billing_cycle', p_billing_cycle,
      'monthly_price_usd', coalesce(p_monthly_price_usd, 0),
      'max_dentists', p_max_dentists,
      'payment_reference', coalesce(trim(p_payment_reference), '')
    )
  );
end;
$$;

revoke all on function public.owner_update_clinic_subscription(uuid, text, text, text, numeric, integer, integer, timestamptz, timestamptz, text, text)
from public, anon;
grant execute on function public.owner_update_clinic_subscription(uuid, text, text, text, numeric, integer, integer, timestamptz, timestamptz, text, text)
to authenticated;

create or replace function public.revoke_clinic_invitation(p_invitation_id uuid)
returns void
language plpgsql security definer
set search_path = ''
as $$
declare target_clinic uuid;
begin
  select clinic_id into target_clinic
  from public.clinic_invitations
  where id = p_invitation_id and redeemed_at is null and revoked_at is null;

  if target_clinic is null then
    raise exception 'Active invitation not found';
  end if;
  if not public.is_app_owner() and not public.is_clinic_manager(target_clinic) then
    raise exception 'Not authorized to revoke this invitation';
  end if;

  update public.clinic_invitations set revoked_at = now() where id = p_invitation_id;
  perform public.log_audit_event(target_clinic, 'INVITATION_REVOKED', 'clinic_invitations', p_invitation_id::text, '{}'::jsonb);
end;
$$;

revoke all on function public.revoke_clinic_invitation(uuid) from public, anon;
grant execute on function public.revoke_clinic_invitation(uuid) to authenticated;

create or replace function public.set_clinic_member_active_scoped(
  p_membership_id uuid,
  p_active boolean
)
returns void
language plpgsql security definer
set search_path = ''
as $$
declare
  target_clinic uuid;
  target_role text;
  target_user uuid;
begin
  select clinic_id, role, user_id
    into target_clinic, target_role, target_user
  from public.clinic_memberships
  where id = p_membership_id;

  if target_clinic is null then
    raise exception 'Membership not found';
  end if;

  if not public.is_app_owner() then
    if not public.is_clinic_manager(target_clinic) then
      raise exception 'Only a clinic Manager or platform owner can update team access';
    end if;
    if target_role <> 'DENTIST' then
      raise exception 'Managers can only activate or deactivate Dentist accounts';
    end if;
    if target_user = (select auth.uid()) then
      raise exception 'You cannot deactivate your own account';
    end if;
  end if;

  update public.clinic_memberships set active = p_active where id = p_membership_id;
  perform public.log_audit_event(
    target_clinic,
    case when p_active then 'MEMBER_ACTIVATED' else 'MEMBER_DEACTIVATED' end,
    'clinic_memberships',
    p_membership_id::text,
    jsonb_build_object('role', target_role)
  );
end;
$$;

revoke all on function public.set_clinic_member_active_scoped(uuid, boolean) from public, anon;
grant execute on function public.set_clinic_member_active_scoped(uuid, boolean) to authenticated;

create or replace function public.review_clinic_join_request(
  p_request_id uuid,
  p_approve boolean,
  p_decision_note text default ''
)
returns void
language plpgsql security definer
set search_path = ''
as $$
declare
  req record;
  active_dentists integer;
  seat_limit integer;
begin
  select * into req
  from public.clinic_join_requests
  where id = p_request_id and status = 'PENDING';

  if req.id is null then
    raise exception 'Pending join request not found';
  end if;

  if not public.is_app_owner() and not public.is_clinic_manager(req.clinic_id) then
    raise exception 'Only this clinic Manager or platform owner can review join requests';
  end if;

  if p_approve then
    if req.user_id is null then
      raise exception 'Applicant must verify their account before approval';
    end if;

    select count(*) into active_dentists
    from public.clinic_memberships
    where clinic_id = req.clinic_id and role = 'DENTIST' and active = true;

    select max_dentists into seat_limit
    from public.clinic_subscriptions
    where clinic_id = req.clinic_id;

    if seat_limit is not null and active_dentists >= seat_limit then
      raise exception 'Clinic Dentist seat limit (%) reached. Upgrade plan before approving.', seat_limit;
    end if;

    insert into public.clinic_memberships (
      clinic_id, user_id, role, full_name, email, phone, specialty, active, created_by
    ) values (
      req.clinic_id, req.user_id, 'DENTIST', req.full_name, lower(req.email),
      req.phone, req.specialty, true, (select auth.uid())
    )
    on conflict (clinic_id, user_id) do update set
      active = true,
      full_name = excluded.full_name,
      phone = excluded.phone,
      specialty = excluded.specialty;
  end if;

  update public.clinic_join_requests
  set status = case when p_approve then 'APPROVED' else 'REJECTED' end,
      reviewer_id = (select auth.uid()),
      reviewed_at = now(),
      decision_note = coalesce(trim(p_decision_note), '')
  where id = p_request_id;

  perform public.log_audit_event(
    req.clinic_id,
    case when p_approve then 'JOIN_REQUEST_APPROVED' else 'JOIN_REQUEST_REJECTED' end,
    'clinic_join_requests',
    p_request_id::text,
    jsonb_build_object('email', lower(req.email), 'note', coalesce(trim(p_decision_note), ''))
  );
end;
$$;

revoke all on function public.review_clinic_join_request(uuid, boolean, text) from public, anon;
grant execute on function public.review_clinic_join_request(uuid, boolean, text) to authenticated;

comment on table public.clinic_subscriptions is
'Commercial subscription state per clinic. Expiration moves clinics to READ_ONLY; data is never deleted.';
comment on table public.audit_events is
'Append-only security, billing, invitation, and approval audit trail.';
