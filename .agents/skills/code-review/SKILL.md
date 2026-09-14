---
name: code-review
description: >-
  Review Kotlin code across android and backend for architectural conformance,
  domain invariant preservation, and idiomatic implementation. Use when reviewing
  pull requests, auditing ledger/sync/payment logic, or inspecting changes touching
  Spring Data JDBC, Room, or Jetpack Compose.
---

# Code Review Skill — SaajhaKhata (`in.saajhakhata.app`)

This skill guides the review of all Kotlin changes across the dual-Gradle project:

- **Android**: `android/` (Kotlin 2.0, Jetpack Compose Material 3, Room, WorkManager, Hilt, handwritten Retrofit)
- **Backend**: `backend/` (Kotlin 2.0, Spring Boot 3.4, JRE 21 with virtual threads, Spring Data JDBC, Flyway, PostgreSQL 16, Redis 7)

Use this skill to prevent regressions against domain contracts, money arithmetic, multi-tenant isolation, and offline sync invariants.

---

## When to Use This Skill

Activate this skill when:

- Reviewing pull requests or commits touching `android/` or `backend/`.
- Inspecting changes to the ledger state machine, money calculation, auto-confirm worker, or morning route logic.
- Evaluating changes to sync mutations, Room schemas, Postgres Flyway migrations, or Redis keys.
- Auditing integrations with Razorpay (Subscriptions / Payment Links / RazorpayX Payouts), Meta WhatsApp Cloud API, or MSG91 OTP.

---

## Architectural & Domain Invariants to Enforce

### 1. Money & Quantity Invariants (§10, §19, K10)

- **Money Representation**: Strictly `BIGINT` paise (`Long`). Never use `Double` or `Float` for money or quantities.
- **Quantity Representation**: Strictly `BIGINT` milli-units (`Long` where `1000` = 1.000 of `item.unit_code`).
  - Milk: 1.5 L = `1500` milli-units (`unit_code = "L"`).
  - Paneer: 200 g = `200000` milli-units (`unit_code = "g"`, rate in paise per gram).
- **Rounding Function**: Must use `amountPaise(qtyMilli, ratePaise, maxQtyMilli)`:

  ```kotlin
  val num = Math.multiplyExact(qtyMilli, ratePaise)
  val amountPaise = (num + 500L) / 1000L // Half-up rounding
  ```

- **Validation Rules**: Reject `qty_milli < 0`, `rate_paise <= 0`, or `qty_milli > COALESCE(item.max_qty_milli, 1_000_000_000L)`.
- **Server Authority**: The client must **never** authoritatively send `rate_paise` or `amount_paise`. The backend snapshots rates from `debtor_item.rate_paise` (fallback `item.default_rate_paise`).
- **No Negative Entries**: `ledger_entry.amount_paise` and `qty_milli` are **never negative**. Corrections VOID the old row and insert a new live row. Refunds exist on `payment` (with negative `amount_paise`), never on `ledger_entry`.

### 2. Timezone & Service Date Invariants (§11, §20, K11)

- **Calendar Timezone**: All business dates (`service_date`, skip dates, statement periods) must be IST (`Asia/Kolkata`) `LocalDate`. Never use `TIMESTAMP WITHOUT TIME ZONE`.
- **Service Date Windows**:
  - Route actuals (`ENTRY_ACTUAL`): `{today}` and `{today-1}` before 11:00 IST only.
  - Owner backdates / corrections: Allowed within `[today-31, today]`.
  - Future actuals (`service_date > today`): **Strict 422 Unprocessable Entity**. Future wishes must be `Intent`, never `LedgerEntry`.

### 3. Multi-Tenancy & Authorization (§4, §7, §22, §24)

- **Tenant Scope**: Every backend repository method and query must take `tenant_id: UUID` as its leading parameter.
- **Header Enforcement**: All `/v1/**` endpoints (except `/auth/**`, `GET /me`, `POST /tenants`) require `X-Tenant-Id` and must verify that the UUID exists in `jwt.roles[].tenant_id`.
- **Role Enforcement**:
  - Helpers cannot backdate actuals, void non-pending lines, resolve disputes, create UPI collect links, or modify catalog/rates.
  - Household callers must have their `debtor_id` extracted from JWT claims, ignoring any `debtor_id` passed in request bodies.
- **Dynamic Copy**: Never hardcode vendor terms or create a `DOODHWALA` role enum. Vendor noun must resolve dynamically from `tenant.vertical` (default `milk` -> "दूधवाला", kirana -> "दुकानदार").

### 4. Offline Sync & Idempotency Protocol (§11, K7, K16)

- **ID Generation**: All entities use **UUIDv7**. Client generates `client_uuid` before displaying optimistic UI success.
- **Global Idempotency**: Table `mutation_ack(tenant_id, client_uuid)` is the unpartitioned source of truth for **all** mutation types.
- **Atomic Execution**: In the push handler, `mutation_ack` insert, domain write(s), `sync_event` rows, and `tenant.sync_rev` increment must commit in the **same transaction**.
- **Postgres Conflict Clause**: Use `ON CONFLICT (tenant_id, client_uuid) DO UPDATE SET client_uuid = mutation_ack.client_uuid RETURNING *`. Do **not** use `DO NOTHING` (which returns 0 rows).
- **Concurrency & Conflicts**:
  - Same-recorder second PENDING actual: LWW via `SUPERSEDED` old row + insert new row in 1 TX.
  - Different-recorder second actual: Must result in `CONFLICT` (`OTHER_RECORDER_LIVE`), never a silent overwrite.
  - Refresh Token Mutex: Android client must use a process-wide `Mutex` to ensure single-flight token refresh.

### 5. Technology Stack Discipline (§4, K2)

- **Backend Stack**: Kotlin 2.0 on Spring Boot 3.4, JRE 21 virtual threads, Spring Data JDBC + Flyway.
  - **Forbidden**: Java sources, JPA / Hibernate, jOOQ, negative ledger amounts.
- **Android Stack**: Kotlin 2.0, Jetpack Compose Material 3, Room, WorkManager, Hilt.
  - **Forbidden**: Auto-generated Kotlin OpenAPI client (use handwritten Retrofit in `core/data`).

---

## Actionable Review Checklist

### A. Core Ledger & Math

- [ ] Are all monetary values stored as `Long` paise and quantities as `Long` milli-units?
- [ ] Is rounding performed half-up via `Math.multiplyExact`?
- [ ] Is `rate_paise` validated as `> 0` and `qty_milli` validated against `item.max_qty_milli`?
- [ ] Does rate snapshot come from `debtor_item` rather than client request?
- [ ] Are corrections implemented via `VOIDED` + new row rather than negative entries or mutation of confirmed lines?

### B. Sync & Database

- [ ] Does `mutation_ack` commit in the exact same database transaction as domain writes and `sync_event`?
- [ ] Does the push endpoint use `DO UPDATE SET client_uuid = ... RETURNING *` to handle idempotency?
- [ ] Are `sync_event` entries tagged with correct visibility (`TENANT` vs `DEBTOR`)?
- [ ] Do `TENANT` visibility events strictly avoid leaking `debtor_id`, balances, or customer names?
- [ ] Does every Flyway migration maintain partition constraints and partial unique indexes (e.g., `ledger_entry_one_live`)?

### C. Concurrency & Security

- [ ] Does every repository query filter on `tenant_id` first?
- [ ] Is `X-Tenant-Id` verified against JWT roles?
- [ ] Are helper authorization boundaries enforced per §7?
- [ ] Does Android token refresh use a single-flight `Mutex`?
- [ ] Are sensitive tokens and keys excluded from logs and stored in Keystore / Secret Manager?

### D. Android Client

- [ ] Are numeric values formatted with Latin digits (`0-9`), avoiding Devanagari numerals?
- [ ] Is device lock verified via `KeyguardManager.isDeviceSecure` before showing route/ledger?
- [ ] Are strings externalized to `values/` and `values-hi/` with zero hardcoded UI strings?
- [ ] Is `client_uuid` (UUIDv7) generated prior to optimistic UI completion?

---

## Required Verification Steps

When executing a code review, ensure the following commands run and pass:

1. **Backend Verification**:

   ```powershell
   cd backend
   ./gradlew check
   ./gradlew test
   ```

2. **Android Verification**:

   ```powershell
   cd android
   ./gradlew lintDebug
   ./gradlew testDebugUnitTest
   ```

3. **Architecture & Contract Checks**:
   - Verify that any new database migration runs cleanly against PostgreSQL 16.
   - Verify that no JPA or jOOQ dependencies have been introduced.
   - Verify that no floating-point currency calculations exist in domain logic.
