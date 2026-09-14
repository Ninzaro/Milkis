---
name: testing
description: >-
  Execute, author, and validate automated tests across Android and backend suites.
  Use when writing unit or integration tests, validating PR test coverage, testing
  state machine transitions, verifying the WhatsApp deterministic parser corpus,
  or running k6 load tests.
---

# Testing Skill — SaajhaKhata (`in.saajhakhata.app`)

This skill defines the testing standards, test harnesses, and execution procedures for the dual-Gradle architecture of SaajhaKhata:

- **Backend Tests**: `backend/` using Spring Boot 3.4 Test, Testcontainers (PostgreSQL 16 + Redis 7 in `backend/modules/testfixtures/`), and WireMock.
- **Android Tests**: `android/` using JUnit 4/5, MockK, Kotlinx Coroutines Turbine, Compose UI Test, and WorkManager Test.
- **Load / Burst Tests**: `infra/k6/` k6 scenarios simulating morning route sync bursts.

---

## When to Use This Skill

Activate this skill when:

- Creating or executing unit, slice, or integration tests for backend or Android features.
- Validating the ledger confirm/dispute state machine, auto-confirm worker, or backdated entry rules.
- Expanding or verifying the 200+ case WhatsApp inbound parser test corpus.
- Testing sync push/pull concurrency, conflict resolution, or idempotency replay logic.
- Verifying Razorpay payment webhooks, double-posting guards, and float reconciliation identities.
- Running regression or load benchmarks before milestone releases (M1 Dogfood, PR 23b load test).

---

## Critical Test Scenarios & Invariants to Cover

### 1. Ledger State Machine & Auto-Confirm Worker (§8, §12)

- **State Progression**:
  - `PENDING_CONFIRM` -> `CONFIRMED` via user tap or matching WhatsApp confirm.
  - `PENDING_CONFIRM` -> `AUTO_CONFIRMED` via confirm-worker at 21:00 IST on D+1 (or `now() + 24h` if inserted past 21:00 IST on D+1).
  - `CONFIRMED` / `AUTO_CONFIRMED` / `DISPUTED` -> `LOCKED` once `now() > dispute_until` (21:00 IST on D+7).
- **Dispute Invariant**:
  - Allowed if and only if `dispute_count == 0`; increments to 1 upon dispute.
  - Vendor rejection of dispute sets `CONFIRMED` (`confirmed_via = VENDOR_REJECT`) and strictly forbids re-dispute.
- **Correction Invariant**:
  - Corrections must update old row to `confirm_state = VOIDED` and insert a new row with `supersedes_id = old.id` and `PENDING_CONFIRM`.
  - Never generate negative reversing entries.
- **Clock Boundary Tests**:
  - Test transitions across IST day boundaries (18:30 UTC / 00:00 IST) and job triggers (04:00 IST route generation, 21:00 IST auto-confirm).

### 2. WhatsApp Inbound Parser Corpus (§9, §13)

- **Exact Qty Match Invariant**:
  - If a pending actual exists, inbound qty confirms that item **only if** `|parsed_qty_milli - entry.qty_milli| <= 1`.
  - If delta > 1 milli-unit, the parser must record an **Intent**, **never** confirm, and **never** dispute!
- **Bare Commands**:
  - Bare confirm (`haan`, `ok`, `confirm`, `ठीक`) confirms all pending entries for that debtor on `[today-1, today]`.
  - Bare dispute (`galat`, `गलत`): disputes single pending entry; if multiple lines exist, prompts with numbered selection list.
- **Skip Parsing & Date Roll**:
  - `skip 12-18`: inclusive date range in current month (or next month if today > 18).
  - `skip 25-2`: start in current month, end date rolls into next month.
  - Maximum skip span capped at 60 days.
- **Catalog Alias Match**:
  - Item aliases must match against the tenant catalog dynamically (e.g. `{दूध, doodh, milk, l, ltr}`), ordered by longest alias first.

### 3. Sync & Idempotency Harness (§11, K7)

- **Replay Tests**:
  - Mutation push with identical `client_uuid` and matching payload hash -> returns `DUPLICATE` with existing `server_id`.
  - Mutation push with identical `client_uuid` and altered payload -> returns `REJECTED` (`IDEMPOTENCY_PAYLOAD_MISMATCH`).
- **Conflict Tests**:
  - Same recorder double-tap on same live key: LWW SUPERSEDE (old row `SUPERSEDED`, new row active in same TX).
  - Different recorder on same live key: Returns `CONFLICT` (`OTHER_RECORDER_LIVE`), optimistic Room row tagged as conflict and not billed locally.
  - Owner takeover: `POST /entries/{id}/takeover` with `keep=mine` requires `qty_milli`; `keep=theirs` ignores `qty_milli`.

### 4. Payment Webhook & Reconciliation (§14, §17)

- **Collect Link Webhook**:
  - Must UPDATE row to `POSTED` by `notes.payment_id` even if `gateway_link_id` is null on the payment row.
  - Webhook with unknown purpose or missing `notes.payment_id` must drop and increment `sk_payment_webhook_unknown_purpose`.
  - Never INSERT a payment row from a webhook handler.
- **Reconciliation Identities**:
  - Identity 1: `sum(POSTED UPI_GATEWAY gross) - sum(payouts_gross) == 0`.
  - Identity 2: `sum(Razorpay settlement net) + sum(MDR reports) - sum(POSTED gross) == 0`.
  - Never evaluate `gross - payouts - MDR = 0` (which mathematically equals `-MDR` and produces false alerts).

---

## Actionable Testing Checklist

### A. Pre-Test Environment

- [ ] Are local Docker containers running for backend integration tests?

  ```powershell
  docker compose -f infra/docker-compose.yml up -d
  ```

- [ ] Is `Clock` bean mocked or pinned to `Asia/Kolkata` in tests?

### B. Unit & Integration Test Suite

- [ ] **Money Math**: Are all test assertions verifying `BIGINT` paise and milli-units without float conversion?
- [ ] **IDOR Security Suite (PR 4)**:
  - [ ] Foreign `debtor_id` query returns 404/403.
  - [ ] Helper cannot call `/billing` or owner-only endpoints.
  - [ ] Household `sync/pull` never contains other households' events.
  - [ ] `visibility='TENANT'` rejects payloads containing a `debtor_id`.
- [ ] **Room & Sync**:
  - [ ] WorkManager sync worker recovers after simulated process death.
  - [ ] Android refresh token mutex prevents concurrent refresh calls.
- [ ] **Parser Corpus**: Does the full 200+ WhatsApp test suite pass without regressions?

### C. Load & Burst Performance (`infra/k6/`)

- [ ] 800 concurrent `POST /v1/sync/push` requests maintain p95 latency < 400 ms.
- [ ] 10,000 concurrent `GET /v1/sync/pull` requests maintain p95 latency < 300 ms.
- [ ] Error rate remains strictly below 0.5%.

---

## Required Verification Commands

Run the respective Gradle suites from their dedicated working directories:

### 1. Backend Test Verification

```powershell
cd backend
# Run full test suite with Testcontainers
./gradlew test

# Run specific domain test slice
./gradlew :modules:domain:test

# Run API integration and IDOR tests
./gradlew :app-api:test --tests "*Idor*"
./gradlew :app-api:test --tests "*SyncApiTest*"
```

### 2. Android Test Verification

```powershell
cd android
# Run unit tests on debug build
./gradlew testDebugUnitTest

# Run Compose UI tests (if running on connected device or emulator)
./gradlew connectedDebugAndroidTest
```

### 3. Load Test Verification (k6)

```powershell
cd infra/k6
k6 run --vus 50 --duration 30s scenarios/sync_burst.js
```
