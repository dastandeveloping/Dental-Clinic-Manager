alter table public.clinic_patients
  add column if not exists assigned_user_id uuid references auth.users(id) on delete set null;

create index if not exists clinic_patients_clinic_assigned_user_idx
  on public.clinic_patients (clinic_id, assigned_user_id);
