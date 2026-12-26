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
