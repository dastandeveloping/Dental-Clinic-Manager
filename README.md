# DentalClinics (`dental-clinics-online-offline`)

Multi-clinic online/offline Android application ported from `dental-clinics-online-offline` (commit `8a37285`) as a standalone native Gradle project (`com.dastan.dentalclinics`, Room database `dental_clinics.db`).

## Required Configuration (AI Studio Secrets)
Configure these values in the **Secrets panel in AI Studio** (never commit `.env`):
- `SUPABASE_URL` — your Supabase project URL (`https://...supabase.co`)
- `SUPABASE_PUBLISHABLE_KEY` — your Supabase anon/publishable client key

Placeholders are declared in `.env.example` and injected into `BuildConfig` via the Secrets Gradle Plugin.

## Features Preserved
- Encrypted Supabase session auth, multi-role clinic access, offline session fallback, and read-only subscription banner (`DentalClinicsAuth.kt`).
- Lightweight Supabase REST sync client (`DentalClinicsCloudSync.kt`) and local account profiles (`ClinicAccounts.kt`).
- Full English, Kurdish (`کوردی`), and Arabic (`العربية`) RTL translations (`AppLanguage.kt`).
- Complete patient registry, odontogram charting, appointments calendar, invoices, payments, PDF exports, attachments, Iraqi carrier badges (including Zain logo asset), and unified DentalClinics tooth launcher icon.
- Isolated Room database (`dental_clinics.db`) with all schema migrations intact.

## Build Setup
- AGP `9.1.1`, Gradle `9.3.1`, Kotlin `2.2.21`, Java `21`, Android SDK `36` (`compileSdk = 36`, `targetSdk = 36`, `minSdk = 24`).
- `versionCode = 1064`, `versionName = "1.0.64"`.


## Secure cloud onboarding (development branch dentalclinics-invitations-development)

- Customer clinic self-registration is available from the sign-in screen. The first account becomes the clinic Manager. If email confirmation is enabled, registration is finalized at the first verified sign-in. The existing database entitlement trigger supplies the standard 14-day customer trial.
- An active clinic Manager can create a Dentist account directly without an invitation. Full name and phone are required; email and specialty are optional. The app displays a generated temporary password once. The Manager must verify the phone number with the Dentist and share the password privately.
- Dentists sign in using the phone number and temporary password. Enable Phone authentication in Supabase Auth providers to support phone/password login. Iraqi numbers are normalized to E.164 (07… becomes +9647…). Require password change after first login.
- Invitation links remain a separate path: a Dentist self-registers through a single-use link and waits for Manager approval. Direct email invitations remain available for email-based team access.
- Device-bound logout clears the active session_id from clinic_device_bindings before local session data is cleared. The same approved phone can sign in again; a different phone still requires Platform Owner approval.
- Google Drive backup uses the Android Storage Access Framework picker. The selected Google account is independent from the DentalClinics email/phone sign-in account.

Deploy the authenticated Edge Functions add-clinic-dentist, complete-clinic-registration, end-device-session, check-device-binding, owner-manage-device-transfers, invite-clinic-member, and create-invitation-link to the same Supabase project with JWT verification enabled. Keep accept-invitation public with its own single-use token validation. Never place the Supabase service-role key in the Android app or repository.


## Multi-device account access

- A Dentist or Manager account is not locked to one phone, tablet, or installation. The same account may sign in on multiple devices at the same time with its existing email/phone and password.
- All devices use the same Supabase clinic account and active clinic memberships. Online changes synchronize through the same cloud patient, appointment, and invoice records. Existing clinic membership and row-level security checks remain required on every device.
- Signing out revokes only the current device's authentication session. It does not invalidate sessions on the user's other devices.
- Google Drive backup remains separate from the DentalClinics sign-in. On each device, select the same Google account in the Android file/Drive picker to access the same Drive backup location. The Supabase cloud sync is the shared live data source; Drive remains the backup/restore destination.
- Device identifiers are diagnostic only. Platform Owner approval is not required when a Dentist changes phones, reinstalls the app, or signs in on another device.
