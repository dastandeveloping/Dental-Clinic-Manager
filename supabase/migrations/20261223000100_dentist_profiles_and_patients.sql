-- DentalClinics: editable dentist profiles and clinic-scoped patient records.
-- Backward-compatible: adds new tables/functions; existing memberships remain unchanged.

create table if not exists public.clinic_patients (
  id uuid primary key default gen_random_uuid(),
  clinic_id uuid not null references public.clinics(id) on delete cascade,
  patient_code text not null,
  full_name text not null check (length(trim(full_name)) between 1 and 180),
  date_of_birth date,
  gender text not null default '' check (gender in ('', 'MALE', 'FEMALE', 'OTHER')),
  phone text not null default '',
  second_phone text not null default '',
  email text not null default '',
  address text not null default '',
  notes text not null default '',
  created_by uuid not null references auth.users(id),
  assigned_dentist_id uuid references auth.users(id) on delete set null,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now(),
  archived_at timestamptz,
  unique (clinic_id, patient_code)
);

create index if not exists clinic_patients_clinic_name_idx
  on public.clinic_patients(clinic_id, full_name);
create index if not exists clinic_patients_creator_idx
  on public.clinic_patients(clinic_id, created_by);
create index if not exists clinic_patients_assigned_idx
  on public.clinic_patients(clinic_id, assigned_dentist_id);

alter table public.clinic_patients enable row level security;

drop policy if exists clinic_patients_select_member on public.clinic_patients;
create policy clinic_patients_select_member on public.clinic_patients
for select to authenticated
using (public.is_app_owner() or public.is_active_clinic_member(clinic_id));

drop policy if exists clinic_patients_insert_member on public.clinic_patients;
create policy clinic_patients_insert_member on public.clinic_patients
for insert to authenticated
with check (
  created_by = (select auth.uid())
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
using (public.is_app_owner() or public.is_active_clinic_member(clinic_id))
with check (public.is_app_owner() or public.is_active_clinic_member(clinic_id));

drop policy if exists clinic_patients_delete_manager on public.clinic_patients;
create policy clinic_patients_delete_manager on public.clinic_patients
for delete to authenticated
using (public.is_app_owner() or public.is_clinic_manager(clinic_id));

revoke all on public.clinic_patients from anon;
grant select, insert, update, delete on public.clinic_patients to authenticated;

create or replace function public.touch_clinic_patient_updated_at()
returns trigger
language plpgsql
set search_path = ''
as $$
begin
  new.updated_at = now();
  return new;
end;
$$;

drop trigger if exists clinic_patients_touch_updated_at on public.clinic_patients;
create trigger clinic_patients_touch_updated_at
before update on public.clinic_patients
for each row execute function public.touch_clinic_patient_updated_at();

-- Managers may edit profile/contact fields of Dentists in their own clinic.
-- Role and active status are intentionally not client-editable through this RPC.
create or replace function public.update_clinic_dentist_profile(
  p_membership_id uuid,
  p_full_name text,
  p_email text,
  p_phone text default '',
  p_specialty text default ''
)
returns void
language plpgsql
security definer
set search_path = ''
as $$
declare target_clinic uuid;
begin
  if length(trim(coalesce(p_full_name, ''))) not between 1 and 160
     or length(trim(coalesce(p_email, ''))) not between 3 and 254
     or length(coalesce(p_phone, '')) > 40
     or length(coalesce(p_specialty, '')) > 120 then
    raise exception 'Invalid Dentist profile fields';
  end if;

  select clinic_id into target_clinic
  from public.clinic_memberships
  where id = p_membership_id and role = 'DENTIST' and active = true;

  if target_clinic is null then
    raise exception 'Active Dentist membership not found';
  end if;

  if not public.is_app_owner() and not public.is_clinic_manager(target_clinic) then
    raise exception 'Only this clinic Manager can edit Dentist profiles';
  end if;

  update public.clinic_memberships
  set full_name = trim(p_full_name),
      email = lower(trim(p_email)),
      phone = coalesce(trim(p_phone), ''),
      specialty = coalesce(trim(p_specialty), '')
  where id = p_membership_id;
end;
$$;

revoke all on function public.update_clinic_dentist_profile(uuid, text, text, text, text)
from public, anon;
grant execute on function public.update_clinic_dentist_profile(uuid, text, text, text, text)
to authenticated;

comment on table public.clinic_patients is
'Clinic-scoped patient records. Active Managers and Dentists can add and edit patients in their own clinic; only Managers can delete.';
