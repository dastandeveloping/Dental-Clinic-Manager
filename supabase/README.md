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

## Secure invitation function

The trusted invitation endpoint is in `supabase/functions/invite-clinic-member/index.ts`.
A follow-up migration revokes the direct Dentist-membership RPC from authenticated
clients so Manager invitations must use this endpoint.

Deploy from the Supabase CLI environment (not from the Android app):

1. Link the local Supabase project and set the three server secrets:
   - `SUPABASE_URL`
   - `SUPABASE_ANON_KEY`
   - `SUPABASE_SERVICE_ROLE_KEY`
2. Apply the new migration `20261222000200_secure_dentist_invitations.sql` in the SQL Editor.
3. Deploy the function: `supabase functions deploy invite-clinic-member`.
4. Keep the service-role key only in Supabase's server-side function secrets. Never put it in GitHub source, Android resources, browser JavaScript, or a client config.

The function accepts an authenticated POST with `clinic_id`, `role` (`MANAGER` or `DENTIST`), `email`, and `full_name`; `phone` and `specialty` are optional. Only an application owner can invite Managers. A clinic Manager can invite Dentists only into their own clinic. There is no public signup path.

Important operational note: the function sends the Auth invitation before inserting the clinic membership. If the membership insert fails after the email is sent, it returns an explicit reconciliation error; do not repeatedly resend invitations. Resolve the pending Auth user with the application owner before retrying.


## Create a clinic from the DentalClinics website

The website's Owner panel uses the trusted `create-clinic` Edge Function to create a clinic and invite its first Manager. Deploy it after setting the server-side secrets listed above:

```bash
supabase functions deploy create-clinic
```

The browser calls this function with the signed-in Owner session. It never receives the service-role key. The function verifies Owner status on the server, creates the clinic, sends the Manager invitation, and writes the Manager membership. If invitation delivery fails, it attempts to remove the newly created clinic. If membership creation fails after an invitation was sent, it returns the clinic ID for manual reconciliation rather than silently retrying.

The new function source is `supabase/functions/create-clinic/index.ts`. It must be deployed to the same Supabase project used by the website and Android app before the Create Clinic form can succeed.
