# DentalClinics cloud access setup

This branch contains the first database migration for owner-controlled clinic access.

## Access model

- **Application owner:** manually bootstrapped by the project owner; can create clinics, appoint/revoke clinic Managers, and see all clinic memberships.
- **Clinic Manager:** full administrative role inside their own clinic; can add Dentist memberships only in that clinic.
- **Dentist:** clinic-scoped member; cannot create clinics, invite users, or appoint Managers.
- No public self-registration or direct table writes are enabled by this migration.

## Apply the migration

1. Create a Supabase project.
2. Open **SQL Editor** in the Supabase dashboard.
3. Run the contents of `supabase/migrations/20261222000100_clinic_access_control.sql`.
4. Create the first application-owner Auth user using the Supabase dashboard's Auth user management.
5. In the SQL Editor, bootstrap that exact Auth user UUID:

```sql
insert into public.app_owners(user_id)
values ('REPLACE-WITH-THE-OWNER-AUTH-USER-UUID');
```

Only do this for the application owner account. Do not expose this table to ordinary users.

## Important: account invitations are a separate trusted-server step

The SQL migration intentionally does not create Auth users. Supabase Auth user invitations require a trusted server-side function using the Supabase service-role key. That key must never be placed in the Android APK, browser code, Git repository, or a public configuration file.

Next implementation step:
- Add a Supabase Edge Function (or equivalent trusted backend endpoint) that authenticates the caller, verifies either application-owner authority or clinic-Manager authority for the requested action, sends the invitation using the Auth Admin API, and then calls the appropriate membership operation.
- Only application owners may create clinics and appoint additional Managers.
- Clinic Managers may invite Dentists only into clinics they manage.
- Do not expose a public signup route.

## Current limitations

This is the database access-control foundation, not a complete online app. The current Android build still uses local SharedPreferences for clinic profiles and Room for clinic records. No cloud URL/key has been configured, no Android authentication screen has been connected, and no live sync or push notifications are active yet.

Patient photos, X-rays, videos and PDFs are intentionally excluded from cloud storage in the agreed initial design.
