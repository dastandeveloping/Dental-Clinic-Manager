# DentalClinics Commercial and Security Foundation

Status: approved architecture baseline; implementation is staged and must be verified before production use.

Target branch: `dental-clinics-online-offline`

## Current implementation audit

The current branch is not yet a multi-tenant commercial system:

- `ClinicAccounts.kt` stores clinic accounts in local Android SharedPreferences.
- Clinic setup creates a local Manager profile; it does not create a remotely authenticated clinic tenant.
- The current Supabase authentication flow verifies membership in `app_owners` and is Platform-Owner-only.
- Dentist self-registration, approval queues, invitation tokens, subscription enforcement, tenant-scoped server authorization, and a platform security audit trail are not implemented in the inspected account/authentication files.
- Local profile data and UI-level account status must not be treated as a security boundary.

Do not market or deploy the current build as production-ready multi-clinic software.

## Roles and ownership

Use distinct, non-interchangeable roles:

1. Platform Owner: operator of the DentalClinics service; manages platform configuration, clinic onboarding, subscription state, and platform-level support.
2. Clinic Owner: owner of one clinic tenant; manages that clinic's settings, staff, invitations, and approvals.
3. Clinic Manager: delegated administrator within one clinic; may approve and invite dentists only within the clinic(s) explicitly assigned to them.
4. Dentist: member of a clinic with access limited to assigned/authorized clinic data.

A user may have memberships in multiple clinics only through explicit membership records. Never infer clinic access from a user-supplied clinic ID.

## Tenant isolation

- Every tenant-owned record must carry a non-null `clinic_id`.
- Enforce authorization in PostgreSQL/Supabase Row Level Security and trusted server-side functions; Android UI checks are supplementary only.
- Deny by default. A request without a verified authenticated identity and authorized clinic membership must fail.
- Prevent cross-tenant reads, writes, storage access, search, exports, and realtime subscriptions.
- Platform-level access must use narrowly scoped, audited server-side operations. Never embed a Supabase service-role key in the APK.
- Storage paths and policies must bind objects to the authorized clinic and patient; unguessable URLs alone are not authorization.

## Dentist self-registration and approval

- Public registration creates an unapproved application, not an active clinic membership.
- Registration must not accept a client-selected privileged role or bypass approval.
- An Owner may approve/reject applicants for their clinic. A Manager may do so only for their explicitly assigned clinic.
- Approval creates/activates a membership for the selected clinic and assigns the permitted Dentist role.
- Pending/rejected/suspended users cannot read patient, appointment, financial, or document records.
- Record reviewer, decision, timestamp, clinic, and reason where appropriate. Notify the applicant without exposing clinical data.
- Prevent duplicate active memberships and handle duplicate email/account identity safely.

## Invitation links

- Owner and authorized Manager can create clinic-scoped invitations.
- Generate high-entropy random tokens on the server; store only a cryptographic hash.
- Invitations are single-use by default, expire, can be revoked, and are rate-limited.
- Bind each token to one clinic, intended role (Dentist only in the initial release), issuer, expiry, and optional recipient email.
- Redeeming an invitation creates a pending application/membership; it does not bypass approval.
- Do not put personal or patient data in invitation URLs. Avoid logging raw tokens. Validate all redemption on the server.

## Clinic onboarding and subscriptions

- Clinics register independently and receive a tenant record only through a trusted onboarding operation.
- Initial policy: new clinic registration enters a review/trial state; platform approval can be enabled before commercial self-service is opened.
- Subscription status controls product entitlements, not data ownership.
- Expiration must not delete clinic data. Provide a defined grace/read-only/export and recovery policy.
- Keep payment-provider secrets and subscription state changes server-side; verify payment webhooks.

## Security baseline

- TLS for all network traffic.
- Supabase Auth or an equivalent trusted identity provider; secure session handling and refresh-token rotation.
- Offer MFA, and require it for privileged platform and clinic-owner roles before commercial launch.
- Least-privilege role and membership policies; server-side validation for every privileged action.
- Encrypt backups and sensitive stored files; use managed secrets and key rotation.
- Rate-limit authentication, registration, invitation redemption, and sensitive endpoints.
- Maintain append-only audit events for approvals, role changes, invitations, access changes, exports, and administrative actions. Avoid logging passwords, tokens, or clinical contents.
- Provide device/session revocation and incident-response procedures.
- Establish retention, deletion, export, and backup-restore procedures appropriate to applicable privacy obligations.

## Implementation sequence and release gates

1. Inspect the full source and existing Supabase schema/policies; document actual tables, migrations, auth flows, and storage buckets before changing production data.
2. Design and review tenant schema and RLS policies. Add automated cross-tenant negative tests before enabling tenant data.
3. Implement clinic onboarding and explicit membership/role assignment.
4. Implement dentist self-registration and approval workflow.
5. Implement secure invitations and redemption.
6. Implement clinic-owner/manager profile editing with immutable identity and membership IDs.
7. Implement subscription entitlements and platform administration.
8. Add security tests, backup/restore tests, and operational monitoring.

A release must pass build tests, authorization/RLS tests (including cross-tenant denial), authentication tests, dependency scanning, and APK signing-certificate verification. Never weaken the existing permanent signing-certificate gate.

## Data migration and compatibility

- Do not silently migrate or discard current local clinic records.
- Preserve stable user, clinic, patient, and appointment identifiers when migrating.
- Back up and verify data before any migration; provide rollback.
- Do not treat SharedPreferences records as authenticated users.
- Do not change the package ID, database identity, or permanent APK signing key as part of this work without an explicitly reviewed migration plan.

## Non-goals for the first implementation step

This document does not claim that RLS, tenant isolation, invitations, MFA, subscriptions, or approval workflows have already been implemented. These require schema-aware implementation and tests against the actual Supabase project.


## Verified production-backend and release checkpoint (2026-12-22)

This checkpoint records a read-only inspection of the connected Supabase project and the latest branch build. It is evidence for planning, not a claim of production readiness.

### APK compatibility baseline

- Latest branch workflow run inspected: build #60, commit `3b56a58b0f0e0b334606112ccf082b3525fb3eec`; GitHub Actions reported success.
- Downloaded artifact: `DentalClinics-signed-apk`, artifact ID `17591123503`, 11,316,865 bytes.
- Artifact ZIP SHA-256: `0d61f4fd65e4705deaea0bbb1f027313517667e8580134c2ef7fe0a7e2f300d4`.
- Extracted APK SHA-256: `110efe2a8faceb518a9762ea5cc5e05074a0f30b55428dddd2e37a438ec7e3b8`.
- APK signing certificate SHA-256: `217c46cc8f204d5f469821bef6c1a2dcfa0ca97d003fd05d71ebae764d645edd`; this matches the established permanent certificate fingerprint.
- This verifies the artifact's certificate identity, not installation/update behavior or runtime regression tests. Those still require device testing before release.

### Live database schema observed

The public schema currently contains only `app_owners`, `clinics`, and `clinic_memberships`. The membership table currently has `id`, `clinic_id`, `user_id`, `role`, `full_name`, `email`, `phone`, `specialty`, `active`, `created_at`, and `created_by`. It has no approval status, invitation-token hash, invitation expiry/revocation, or reviewer/decision fields. The inspected project had zero clinic rows and zero membership rows at this checkpoint. No Storage buckets were present in the earlier audit.

The only recorded migration at this checkpoint is `20261222212635_restrict_platform_admin_rpc_execution`. It revokes direct authenticated execution of the three platform-administration RPCs while preserving authenticated execution of the narrowly scoped RLS helper functions. Current Android Owner login and local setup paths were inspected and do not call those three restricted RPC endpoints. The APK artifact certificate was verified separately; full device regression testing remains outstanding.

### Invitation endpoint blocker — do not use for production onboarding yet

The active Edge Function `bright-action` (display name `invite-clinic-member.`) currently:
- accepts both `MANAGER` and `DENTIST` roles;
- restricts Manager invitations to the Platform Owner, and Dentist invitations to a Manager of that clinic or the Platform Owner;
- sends an Auth invitation and immediately inserts a membership with `active = true`;
- does not create a pending approval record or use hashed, expiring, revocable, single-use invitation tokens.

This conflicts with the approved Dentist approval and invitation policy. The current database schema also lacks the fields/tables needed to implement that policy safely. Do not patch the Edge Function alone: first design a backward-compatible schema and authorization/RLS migration, then implement server-side invitation redemption and approval as one tested workflow. Keep the current function unchanged until a reviewed replacement and rollback plan are ready.
