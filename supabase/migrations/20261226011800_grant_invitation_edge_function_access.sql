-- Allow trusted Edge Functions using the service-role key to perform
-- server-side invitation authorization and direct membership creation.
-- Client roles are unchanged and receive no new privileges.
grant select on table public.clinics, public.app_owners, public.clinic_memberships to service_role;
grant insert on table public.clinic_memberships to service_role;
