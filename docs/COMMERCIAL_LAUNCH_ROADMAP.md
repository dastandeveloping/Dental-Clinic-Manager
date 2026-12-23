# DentalClinics Commercial Launch Roadmap

This guide turns the upgraded `Dental-Clinic-Manager` codebase into a sellable, multi-clinic SaaS product (Android APK + Web Portal + Supabase backend).

## 1. Go-Live Checklist (Order Matters)

### Step A — Apply the Database Migration
Run the SQL migrations in order in the Supabase SQL Editor (verify backup first if you already have data):
1. `supabase/migrations/20261222000100_clinic_access_control.sql` (if not already applied)
2. `supabase/migrations/20261222000200_secure_dentist_invitations.sql` (if not already applied)
3. `supabase/migrations/20261223000100_dentist_profiles_and_patients.sql` (if not already applied)
4. `supabase/migrations/20261223000200_commercial_saas_foundation.sql` (NEW — subscriptions, appointments, invoices, hashed invitations, join requests, audit log, hardened RLS)

### Step B — Deploy Supabase Edge Functions
Deploy these functions with secrets `SUPABASE_URL`, `SUPABASE_ANON_KEY`, and `SUPABASE_SERVICE_ROLE_KEY`:
- `create-clinic` (fixed email validation regex + creates starting trial/plan + audit log)
- `invite-clinic-member` (enforces `max_dentists` seat limit + audit log)
- `create-invitation-link` (NEW — generates single-use, expiring, SHA-256-hashed invite links)
- `redeem-invitation` (NEW — creates applicant account + `PENDING` approval request; never bypasses Manager approval)

### Step C — Enable Web Hosting (GitHub Pages)
Currently `.github/workflows/dentalclinics-web.yml` builds cleanly, but deployment returns `404` because Pages is disabled:
1. Go to GitHub → **Settings → Pages → Source: GitHub Actions**.
2. Re-run **DentalClinics Web** workflow (or merge this branch to `dental-clinics-online-offline`).
3. Confirm repository secret `SUPABASE_PUBLISHABLE_KEY` is set (never use the service-role key).

### Step D — Build & Test the Signed Android APK
Once merged to `dental-clinics-online-offline` (or run via `workflow_dispatch`), `Build DentalClinics Signed APK` compiles the updated `DentalClinicsAuth.kt` + `DentalClinicsCloudSync.kt` and verifies your permanent signing certificate SHA-256 (`217c46cc...`).
- Test **offline launch** (turn on Airplane Mode, reopen app — session stays active with the offline banner).
- Test **Manager & Dentist logins** (no longer blocked by Owner-only check).
- Test **logout** and verify the account must sign back in.

## 2. Monetization Strategy (Fastest Path to Revenue)

Start selling **before** integrating complex payment gateways:
1. **Manual Activation (Day 1 — works great in Iraq):**
   - Collect monthly/annual fees via **ZainCash, QiCard, cash, or bank transfer**.
   - Open **Plans & Clinics** in the web portal (as Platform Owner).
   - Click **Edit plan** → select `STARTER` / `PRO` / `ENTERPRISE` → set `ACTIVE`, expiry date, and payment reference receipt (e.g. `ZC-2026-1042`).
   - All changes are recorded in `audit_events`.
2. **Suggested Starting Pricing (USD/month or IQD equivalent):**
   - **Trial:** Free for 14 days (3 dentists, 500 patients) — great for closing clinics.
   - **Starter ($29/mo):** Solo & small clinics (up to 3 dentists, 1,500 patients).
   - **Pro ($69/mo):** Busy multi-dentist clinics (up to 10 dentists, 10,000 patients).
   - **Enterprise ($149/mo):** Large centers & multi-branch chains (up to 50 dentists).
   - Offer **2 months free** on annual plans to lock in upfront cash flow.
3. **Never Delete Customer Data:**
   - When a clinic stops paying, switch status to `READ_ONLY`. They can still view and export CSV backups, which builds trust and makes renewals much easier.

## 3. Next Technical Milestones
1. **Full Two-Way Room ↔ Supabase Sync Worker:** Wire `DentalClinicsCloudSync` into a background `WorkManager` queue that pushes local Room changes and pulls cloud updates when connectivity returns.
2. **Arabic & Kurdish (Sorani) RTL UI:** Add full i18n/RTL support across web and Android (huge competitive edge in Iraq & Kurdistan).
3. **Treatments & Odontogram Sync:** Mirror the Android odontogram and treatment history tables in Supabase.
4. **Automated Billing Webhooks:** Connect a local/regional or international payment processor when clinic volume justifies automation.
5. **Security & Compliance Before Scale:** Enforce MFA for Platform Owner and Clinic Managers, add automated RLS negative tests, and schedule regular Supabase database backups.
6. **Clean Gradle Repo Structure:** Replace the `.zip` overlay in CI with a single native Android Studio Gradle project (and stop committing `.gradle/` cache files).
