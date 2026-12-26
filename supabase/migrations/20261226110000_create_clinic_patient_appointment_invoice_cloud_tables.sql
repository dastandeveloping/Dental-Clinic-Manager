
create table if not exists public.clinic_patients (
  id uuid primary key default gen_random_uuid(),
  clinic_id uuid not null references public.clinics(id) on delete cascade,
  patient_code text not null check (length(btrim(patient_code)) between 1 and 40),
  full_name text not null check (length(btrim(full_name)) between 1 and 180),
  date_of_birth date,
  phone text not null default '',
  second_phone text not null default '',
  email text not null default '',
  gender text not null default '',
  address text not null default '',
  notes text not null default '',
  created_by uuid not null references auth.users(id),
  archived_at timestamptz,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now(),
  constraint clinic_patients_clinic_code_unique unique (clinic_id, patient_code)
);

create table if not exists public.clinic_appointments (
  id uuid primary key default gen_random_uuid(),
  clinic_id uuid not null references public.clinics(id) on delete cascade,
  patient_id uuid references public.clinic_patients(id) on delete set null,
  patient_name text not null default 'Patient',
  title text not null default 'Dental visit',
  starts_at timestamptz not null,
  duration_minutes integer not null default 30 check (duration_minutes between 5 and 480),
  status text not null default 'SCHEDULED'
    check (status in ('SCHEDULED','CONFIRMED','COMPLETED','CANCELLED','NO_SHOW')),
  notes text not null default '',
  created_by uuid not null references auth.users(id),
  deleted_at timestamptz,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now()
);

create table if not exists public.clinic_invoices (
  id uuid primary key default gen_random_uuid(),
  clinic_id uuid not null references public.clinics(id) on delete cascade,
  patient_id uuid references public.clinic_patients(id) on delete set null,
  patient_name text not null default 'Patient',
  description text not null default 'Dental service',
  currency text not null default 'IQD' check (currency in ('IQD','USD')),
  total_amount numeric(14,2) not null default 0 check (total_amount >= 0),
  paid_amount numeric(14,2) not null default 0 check (paid_amount >= 0 and paid_amount <= total_amount),
  status text not null default 'UNPAID' check (status in ('UNPAID','PARTIAL','PAID')),
  notes text not null default '',
  issued_at timestamptz not null default now(),
  created_by uuid not null references auth.users(id),
  deleted_at timestamptz,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now()
);

create index if not exists clinic_patients_clinic_updated_idx
  on public.clinic_patients (clinic_id, updated_at desc);
create index if not exists clinic_appointments_clinic_starts_idx
  on public.clinic_appointments (clinic_id, starts_at desc);
create index if not exists clinic_invoices_clinic_issued_idx
  on public.clinic_invoices (clinic_id, issued_at desc);

alter table public.clinic_patients enable row level security;
alter table public.clinic_appointments enable row level security;
alter table public.clinic_invoices enable row level security;

drop policy if exists clinic_patients_member_access on public.clinic_patients;
create policy clinic_patients_member_access on public.clinic_patients
  for all to authenticated
  using (public.is_active_clinic_member(clinic_id))
  with check (public.is_active_clinic_member(clinic_id));

drop policy if exists clinic_appointments_member_access on public.clinic_appointments;
create policy clinic_appointments_member_access on public.clinic_appointments
  for all to authenticated
  using (public.is_active_clinic_member(clinic_id))
  with check (public.is_active_clinic_member(clinic_id));

drop policy if exists clinic_invoices_member_access on public.clinic_invoices;
create policy clinic_invoices_member_access on public.clinic_invoices
  for all to authenticated
  using (public.is_active_clinic_member(clinic_id))
  with check (public.is_active_clinic_member(clinic_id));

grant select, insert, update, delete on public.clinic_patients to authenticated;
grant select, insert, update, delete on public.clinic_appointments to authenticated;
grant select, insert, update, delete on public.clinic_invoices to authenticated;

notify pgrst, 'reload schema';
