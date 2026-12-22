-- DentalClinics: application-owner and clinic-scoped access control.
-- Apply this migration in the Supabase SQL editor before enabling cloud sign-in.
create extension if not exists pgcrypto;

create table if not exists public.app_owners (
  user_id uuid primary key references auth.users(id) on delete cascade,
  created_at timestamptz not null default now()
);

create table if not exists public.clinics (
  id uuid primary key default gen_random_uuid(),
  name text not null check (length(trim(name)) between 1 and 160),
  created_at timestamptz not null default now(),
  created_by uuid not null references auth.users(id)
);

create table if not exists public.clinic_memberships (
  id uuid primary key default gen_random_uuid(),
  clinic_id uuid not null references public.clinics(id) on delete cascade,
  user_id uuid not null references auth.users(id) on delete cascade,
  role text not null check (role in ('MANAGER', 'DENTIST')),
  full_name text not null check (length(trim(full_name)) between 1 and 160),
  email text not null,
  phone text not null default '',
  specialty text not null default '',
  active boolean not null default true,
  created_at timestamptz not null default now(),
  created_by uuid not null references auth.users(id),
  unique (clinic_id, user_id)
);

create index if not exists clinic_memberships_user_active_idx
  on public.clinic_memberships(user_id, active);
create index if not exists clinic_memberships_clinic_role_idx
  on public.clinic_memberships(clinic_id, role, active);

create or replace function public.is_app_owner()
returns boolean
language sql stable security definer
set search_path = ''
as $$
  select exists (
    select 1 from public.app_owners ao where ao.user_id = (select auth.uid())
  );
$$;

create or replace function public.is_active_clinic_member(target_clinic uuid)
returns boolean
language sql stable security definer
set search_path = ''
as $$
  select exists (
    select 1 from public.clinic_memberships cm
    where cm.clinic_id = target_clinic
      and cm.user_id = (select auth.uid())
      and cm.active = true
  );
$$;

create or replace function public.is_clinic_manager(target_clinic uuid)
returns boolean
language sql stable security definer
set search_path = ''
as $$
  select exists (
    select 1 from public.clinic_memberships cm
    where cm.clinic_id = target_clinic
      and cm.user_id = (select auth.uid())
      and cm.role = 'MANAGER'
      and cm.active = true
  );
$$;

-- Only a pre-authorized application owner can create a clinic and appoint
-- its initial Manager. No public clinic registration is exposed.
create or replace function public.create_clinic_for_owner(
  p_name text,
  p_manager_user_id uuid,
  p_full_name text,
  p_email text,
  p_phone text default '',
  p_specialty text default ''
)
returns uuid
language plpgsql security definer
set search_path = ''
as $$
declare new_clinic_id uuid;
begin
  if not public.is_app_owner() then
    raise exception 'Only the application owner can create clinics';
  end if;
  if p_manager_user_id is null or not exists (
    select 1 from auth.users u where u.id = p_manager_user_id
  ) then
    raise exception 'Manager account must exist before clinic assignment';
  end if;
  insert into public.clinics(name, created_by)
  values (trim(p_name), (select auth.uid()))
  returning id into new_clinic_id;
  insert into public.clinic_memberships(
    clinic_id, user_id, role, full_name, email, phone, specialty, created_by
  ) values (
    new_clinic_id, p_manager_user_id, 'MANAGER',
    trim(p_full_name), lower(trim(p_email)), coalesce(p_phone, ''),
    coalesce(p_specialty, ''), (select auth.uid())
  );
  return new_clinic_id;
end;
$$;

-- A Manager may add Dentists only to a clinic they manage.
-- The target auth user must already have been invited/created by the trusted
-- server-side invitation flow; this function cannot create Auth users.
create or replace function public.add_dentist_to_clinic(
  p_clinic_id uuid,
  p_user_id uuid,
  p_full_name text,
  p_email text,
  p_phone text default '',
  p_specialty text default ''
)
returns uuid
language plpgsql security definer
set search_path = ''
as $$
declare new_membership_id uuid;
begin
  if not public.is_clinic_manager(p_clinic_id) then
    raise exception 'Only a Manager of this clinic can add Dentist members';
  end if;
  if p_user_id is null or not exists (
    select 1 from auth.users u where u.id = p_user_id
  ) then
    raise exception 'Dentist account must be invited before clinic assignment';
  end if;
  insert into public.clinic_memberships(
    clinic_id, user_id, role, full_name, email, phone, specialty, created_by
  ) values (
    p_clinic_id, p_user_id, 'DENTIST', trim(p_full_name),
    lower(trim(p_email)), coalesce(p_phone, ''),
    coalesce(p_specialty, ''), (select auth.uid())
  )
  returning id into new_membership_id;
  return new_membership_id;
end;
$$;

-- Only the application owner can appoint additional Managers.
create or replace function public.appoint_clinic_manager(
  p_clinic_id uuid,
  p_user_id uuid,
  p_full_name text,
  p_email text,
  p_phone text default '',
  p_specialty text default ''
)
returns uuid
language plpgsql security definer
set search_path = ''
as $$
declare new_membership_id uuid;
begin
  if not public.is_app_owner() then
    raise exception 'Only the application owner can appoint clinic Managers';
  end if;
  if not exists (select 1 from public.clinics c where c.id = p_clinic_id) then
    raise exception 'Clinic not found';
  end if;
  if p_user_id is null or not exists (
    select 1 from auth.users u where u.id = p_user_id
  ) then
    raise exception 'Manager account must exist before appointment';
  end if;
  insert into public.clinic_memberships(
    clinic_id, user_id, role, full_name, email, phone, specialty, created_by
  ) values (
    p_clinic_id, p_user_id, 'MANAGER', trim(p_full_name),
    lower(trim(p_email)), coalesce(p_phone, ''),
    coalesce(p_specialty, ''), (select auth.uid())
  )
  returning id into new_membership_id;
  return new_membership_id;
end;
$$;

-- Owner-only role changes/removal. Clinic Managers cannot promote members.
create or replace function public.set_clinic_membership_active(
  p_membership_id uuid,
  p_active boolean
)
returns void
language plpgsql security definer
set search_path = ''
as $$
begin
  if not public.is_app_owner() then
    raise exception 'Only the application owner can change clinic membership status';
  end if;
  update public.clinic_memberships
    set active = p_active
    where id = p_membership_id;
  if not found then raise exception 'Membership not found'; end if;
end;
$$;

alter table public.app_owners enable row level security;
alter table public.clinics enable row level security;
alter table public.clinic_memberships enable row level security;

drop policy if exists app_owners_read_self on public.app_owners;
create policy app_owners_read_self on public.app_owners
  for select to authenticated using (user_id = (select auth.uid()));

drop policy if exists clinics_read_authorized on public.clinics;
create policy clinics_read_authorized on public.clinics
  for select to authenticated
  using (public.is_app_owner() or public.is_active_clinic_member(id));

drop policy if exists memberships_read_same_clinic on public.clinic_memberships;
create policy memberships_read_same_clinic on public.clinic_memberships
  for select to authenticated
  using (
    public.is_app_owner()
    or (
      user_id = (select auth.uid()) and active = true
    )
    or public.is_active_clinic_member(clinic_id)
  );

-- No direct INSERT/UPDATE/DELETE policies are granted. Mutations must use the
-- checked functions above or the trusted server-side invitation service.
revoke all on public.app_owners, public.clinics, public.clinic_memberships from anon;
grant select on public.app_owners, public.clinics, public.clinic_memberships to authenticated;
revoke all on function public.create_clinic_for_owner(text, uuid, text, text, text, text) from public, anon;
revoke all on function public.add_dentist_to_clinic(uuid, uuid, text, text, text, text) from public, anon;
revoke all on function public.appoint_clinic_manager(uuid, uuid, text, text, text, text) from public, anon;
revoke all on function public.set_clinic_membership_active(uuid, boolean) from public, anon;
grant execute on function public.create_clinic_for_owner(text, uuid, text, text, text, text) to authenticated;
grant execute on function public.add_dentist_to_clinic(uuid, uuid, text, text, text, text) to authenticated;
grant execute on function public.appoint_clinic_manager(uuid, uuid, text, text, text, text) to authenticated;
grant execute on function public.set_clinic_membership_active(uuid, boolean) to authenticated;
