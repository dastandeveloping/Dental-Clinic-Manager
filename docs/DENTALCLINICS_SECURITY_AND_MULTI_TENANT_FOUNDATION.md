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
