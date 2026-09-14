---
name: security-review
description: >-
  Audit and enforce multi-tenant isolation, role authorization, webhook authenticity,
  phone auth anti-abuse, DPDP compliance, and financial fraud prevention. Use when
  reviewing auth flows, security filters, payment webhooks, contacts import, or data retention jobs.
---

# Security Review Skill — SaajhaKhata (`in.saajhakhata.app`)

This skill defines the security, privacy, and compliance auditing protocols for SaajhaKhata across Android and backend services:

- **Tenancy & Auth**: Multi-tenant JWT with `X-Tenant-Id` header enforcement, MSG91 DLT OTP, Redis rate limiting, and Play Integrity.
- **Authorization**: Strict role separation between Vendor Owner, Vendor Helper, and Household debtor.
- **Webhooks & Money**: HMAC-signed webhooks (Meta Cloud API, Razorpay Collect & Billing), idempotent ledger posting, and company float controls.
- **Privacy & Regulations**: Digital Personal Data Protection Act (DPDP India 2023/2025) and RBI / NPCI compliance rules.

---

## When to Use This Skill

Activate this skill when:

- Reviewing or modifying authentication endpoints (`/auth/**`), JWT generation, or refresh token family handling.
- Modifying security filters, role guards (`PlanGuard`), or tenant resolution logic.
- Adding or changing Webhook listeners (`/hooks/whatsapp`, `/hooks/razorpay/collect`, `/hooks/razorpay/billing`).
- Inspecting financial logic: UPI collect link generation, cash recording, payouts, or reconciliation.
- Reviewing contact ingest (`READ_CONTACTS`), PII storage, logging statements, or database deletion jobs.

---

## Security Invariants & Threat Defenses

### 1. Multi-Tenant Isolation & IDOR Defense (§22, §24)

- **Tenant Header Constraint**:
  - `X-Tenant-Id` is mandatory on all `/v1/**` requests (except `/auth/**`, `GET /me`, and `POST /tenants`).
  - The security filter must verify that `X-Tenant-Id` is present in the authenticated token's `jwt.roles[].tenant_id`. Return `403 Forbidden` immediately if absent or mismatched.
- **Repository Isolation**:
  - Every Spring Data JDBC query must take `tenant_id` as the primary leading filter:

    ```sql
    SELECT * FROM ledger_entry WHERE tenant_id = :tenantId AND id = :id ...
    ```

- **Household Scoping**:
  - Household users can only access data where `debtor_id == jwt.roles[i].debtor_id`.
  - Server must ignore any client-supplied `debtor_id` in request bodies for household callers.
- **Sync Event Leak Prevention**:
  - Events with `visibility = 'TENANT'` must strictly have `debtor_id = NULL`. The server must reject and alert if a `TENANT` payload contains customer PII, debtor balances, or debtor UUIDs.
  - Household incremental sync (`GET /v1/sync/pull`) must filter `visibility = 'TENANT' OR (visibility = 'DEBTOR' AND debtor_id = :debtorId)`.

### 2. Role Authorization Matrix Enforcement (§7)

- **Helper Privilege Restrictions**:
  - Helper is permitted to record actuals only for `{today}` and `{today-1}` before 11:00 IST.
  - Helper cannot backdate actuals (`[today-31, today-2]`), cannot void non-pending lines, cannot resolve disputes, cannot create UPI collect links, and cannot modify catalog rates.
  - Helper can record cash **only** if `tenant.helper_can_cash == true`.
  - Every helper cash payment and helper-initiated void triggers an immediate high-priority FCM notification to the owner.
- **Instant Revocation**:
  - When an owner revokes a helper (`membership.status = REVOKED`), the access token's `jti` must be denylisted in Redis (`sess:deny:{jti}`) for its remaining TTL (15 min), and the refresh token family must be revoked immediately.

### 3. Webhook Authenticity & Isolation (§13, §14)

- **Split Razorpay Webhooks**:
  - Collect webhooks (`POST /hooks/razorpay/collect`) and SaaS billing webhooks (`POST /hooks/razorpay/billing`) are separate endpoints with distinct handler workers.
  - Verify Razorpay HMAC signature using endpoint-specific webhook secrets.
  - Require `notes.purpose == 'household_collect'` and valid `notes.payment_id` on collect endpoints. If mismatched, drop the webhook and alert `sk_payment_webhook_unknown_purpose`.
  - The billing worker must have **no code path** that creates or modifies `payment` rows.
- **Meta WhatsApp Webhooks**:
  - Verify `X-Hub-Signature-256`. Deduplicate inbound messages by `wamid` stored in `gateway_event`.

### 4. Phone Auth & Anti-Abuse Defenses (§12)

- **Phone Number Normalization**:
  - All phone inputs must pass `normalizeInE164`. Reject any number not matching `^\+91[6-9]\d{9}$` (filtering out landlines, 11-digit STD, and VOIP ranges).
- **Rate Limiting (Redis)**:
  - Limit OTP requests to: 5 sends / phone / hour, 10 / device / hour, 30 / IP / hour.
- **Play Integrity**:
  - Play Integrity token verification is mandatory on `POST /auth/otp/start` for any unknown device (where `device_id` has no existing session).
- **Token Hygiene**:
  - Store OTP hashes in Redis with 10-minute TTL.
  - **Never** log OTP codes, JWT tokens, refresh tokens, or full bank account numbers in application logs or OpenTelemetry spans.

### 5. Double-Spend & Financial Guardrails (§14, §17, K6)

- **Payment Lifecycle & Idempotency**:
  - Insert and commit `payment(status = LINK_OPEN, gateway_link_id = NULL)` **before** issuing the HTTP request to Razorpay.
  - Replays of the same `idempotency_key` while `LINK_OPEN` must return the existing row—never mint a second Payment Link.
  - Definite 4xx: Cancel Razorpay link if known, then update to `VOID_LINK`.
  - Timeout / 5xx / Unknown: **Leave `LINK_OPEN`**. Do not VOID and do not create a second link.
  - Unique partial index: `CREATE UNIQUE INDEX payment_gateway_pid ON payment (gateway, gateway_payment_id) WHERE gateway_payment_id IS NOT NULL`.
- **UPI Collect Kill Switch**:
  - Production `upi_collect` flag remains **OFF** until explicit written approval from legal counsel (R1).

### 6. DPDP Act (India) & Data Retention Compliance (§17, §24, K21)

- **Contacts Import Purpose Limitation**:
  - Android client only uploads contacts explicitly selected by the vendor.
  - Purpose is limited to debtor onboarding.
  - Log only the count of imported contacts; never dump phone numbers or full address books to logs.
- **PII Hard-Deletion vs Financial Retention**:
  - Tenant deletion initiates a 30-day tombstone, after which **only PII columns** (phones, names, PAN, bank details) are hard-deleted.
  - Financial rows (`amount_paise`, `qty_milli`, `service_date`) remain associated with tombstone UUIDs for at least 8 years to comply with the Indian Income Tax Act.
  - Partitions are detached and copied to GCS (TTL >= 8 years). **Never DROP partitions in v1.**
- **At-Rest Encryption**:
  - Vendor bank account numbers and PAN must use KMS envelope encryption before database storage.

---

## Actionable Security Checklist

### A. Authentication & Tenancy

- [ ] Is `X-Tenant-Id` checked against `jwt.roles[].tenant_id` for every protected endpoint?
- [ ] Do all queries enforce `tenant_id` as the first WHERE predicate?
- [ ] Is household user access bound strictly to their `jwt.debtor_id`?
- [ ] Are unknown devices validated via Play Integrity before OTP generation?
- [ ] Are OTP rate limits enforced in Redis for phone, device, and IP?

### B. Authorization & Roles

- [ ] Are helper write permissions restricted to current round actuals and conditional cash?
- [ ] Is helper token denylist checked in Redis (`sess:deny:{jti}`) on every request?
- [ ] Does helper cash recording emit an immediate FCM alert to the vendor owner?
- [ ] Are plan limits (`PlanGuard`) checked on household creation and report generation?

### C. Webhooks & Payments

- [ ] Are HMAC signatures verified for all Meta and Razorpay webhooks?
- [ ] Does the collect webhook verify `notes.purpose == 'household_collect'`?
- [ ] Does the billing webhook strictly avoid touching `payment` rows?
- [ ] Does collect link generation commit `LINK_OPEN` before calling Razorpay?
- [ ] Is production `upi_collect` feature flag disabled by default?

### D. Data Privacy & Logs

- [ ] Are OTPs, passwords, JWTs, and full bank accounts masked from logs and traces?
- [ ] Does contacts import upload only user-selected entries?
- [ ] Are PII columns sanitized on deletion while preserving financial audit records?
- [ ] Are vendor PAN and bank details encrypted via KMS?

---

## Required Verification Steps

Execute these tests to certify security compliance:

1. **IDOR & Tenancy Test Suite (PR 4)**:

   ```powershell
   cd backend
   ./gradlew :app-api:test --tests "*Idor*"
   ```

2. **Webhook Signature Verification Tests**:

   ```powershell
   cd backend
   ./gradlew :app-whatsapp:test --tests "*SignatureTest*"
   ./gradlew :app-payments:test --tests "*RazorpayWebhookTest*"
   ```

3. **Log Sanitization Audit**:
   - Inspect test execution logs to verify no raw phone numbers, OTPs, or Bearer tokens are printed in stdout or JSON log lines.
