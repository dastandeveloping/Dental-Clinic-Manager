# DentalClinics Web

Responsive React + TypeScript + Vite application for the DentalClinics workspace.

## Local development

1. Copy `.env.example` to `.env.local`.
2. Set `VITE_SUPABASE_URL` and `VITE_SUPABASE_PUBLISHABLE_KEY`.
3. Run `npm install`, then `npm run dev`.

Only the Supabase publishable key belongs in browser configuration. Never expose a service-role key.

## Current implementation

- Supabase email/password authentication.
- Authenticated application-owner check through `app_owners`.
- Clinic listing and clinic selection for authorized accounts.
- Responsive workspace shell with module navigation.
- No fabricated patient, appointment, treatment, invoice, or financial data.

## Important parity status

This is the first web foundation, not yet full APK parity. Clinical and financial modules require clinic-scoped Supabase tables, RLS policies, and Android synchronization before the web app can safely display or edit shared records.