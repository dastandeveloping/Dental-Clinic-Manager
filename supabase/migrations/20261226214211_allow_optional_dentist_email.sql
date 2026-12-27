-- Optional email contact for phone-first Dentist accounts.
-- Authentication is still handled by Supabase Auth; the phone number is the
-- primary login identifier for accounts created by the direct-add workflow.
alter table public.clinic_memberships
  alter column email drop not null;
