# SaajhaKhata (साझा खाता) — AI Coding Agent Handoff Document

> **Working Name**: साझा खाता (SaajhaKhata)  
> **Android Package**: `in.saajhakhata.app`  
> **Repository Path**: `file:///d:/Coding/Milkis`  
> **Document Purpose**: Comprehensive architectural, state, and execution handoff for any AI coding agent or engineer continuing implementation.  
> **Core Rule**: Do not modify application code during review. Preserve all existing domain invariants, money arithmetic, multi-tenant boundaries, and dual-Gradle build structure.

---

## 1. What Has Been Implemented

The repository has been initialized from scratch and built through **PR 1 to PR 15** (with PR 11, PR 12, PR 15 complete) of the 24-PR roadmap outlined in [docs/design.md](file:///d:/Coding/Milkis/docs/design.md). The implemented layers include:

### 1.1 Foundation & Monorepo Architecture (PR 1)
- **Dual-Gradle Architecture**: Two independent Gradle builds with no composite build or root `settings.gradle.kts`:
  - `android/`: Android app (`in.saajhakhata.app`) targeting Android 15 (API 35, minSdk 24) with Kotlin 2.0, Jetpack Compose Material 3, Room, WorkManager, and DataStore.
  - `backend/`: Multi-module Kotlin backend on Spring Boot 3.4, JRE 21 with virtual threads enabled, Spring Data JDBC, Flyway, PostgreSQL 16, and Redis 7.
- **CI Workflows**: GitHub Actions CI in `.github/workflows/android.yml` and `.github/workflows/backend.yml` executing tests against each directory independently.
- **Local Infrastructure**: [infra/docker-compose.yml](file:///d:/Coding/Milkis/infra/docker-compose.yml) running PostgreSQL 16 (`5432`) and Redis 7 (`6379`).

### 1.2 Core Domain Models & Database Migrations (PR 2)
- **Domain Arithmetic**:
  - `MoneyMath.kt` ([backend](file:///d:/Coding/Milkis/backend/modules/domain/src/main/kotlin/in/saajhakhata/domain/money/MoneyMath.kt) & [android](file:///d:/Coding/Milkis/android/app/src/main/kotlin/in/saajhakhata/app/util/MoneyMath.kt)): Canonical arithmetic enforcing `Math.multiplyExact` with half-up rounding, representing money strictly as `Long` paise and quantities strictly as `Long` milli-units.
  - `UuidV7.kt` ([backend](file:///d:/Coding/Milkis/backend/modules/domain/src/main/kotlin/in/saajhakhata/domain/id/UuidV7.kt) & [android](file:///d:/Coding/Milkis/android/app/src/main/kotlin/in/saajhakhata/app/util/UuidV7.kt)): Time-sortable RFC 9562 UUIDv7 generator.
  - `DomainEnums.kt` ([backend](file:///d:/Coding/Milkis/backend/modules/domain/src/main/kotlin/in/saajhakhata/domain/model/DomainEnums.kt)): Domain enumerations for confirm states, mutation types, user roles, payment methods, and statuses.
- **Flyway Core Schema**:
  - [V001__init.sql](file:///d:/Coding/Milkis/backend/db/migration/V001__init.sql): Schema with range partitioning on `ledger_entry` by `service_date`, partial unique index `ledger_entry_one_live`, unpartitioned global idempotency table `mutation_ack`, pull event log `sync_event`, and catalog seed data (`catalog_seed` seeded for milk vertical: milk, dahi, paneer, extra pouch).

### 1.3 Identity, Phone Auth & Session Management (PR 3)
- **E.164 Normalization**: [PhoneUtils.kt](file:///d:/Coding/Milkis/backend/modules/security/src/main/kotlin/in/saajhakhata/security/phone/PhoneUtils.kt) strictly validating Indian mobile numbers `+91[6-9]\d{9}`.
- **Pluggable OTP Layer**: [OtpSender.kt](file:///d:/Coding/Milkis/backend/modules/security/src/main/kotlin/in/saajhakhata/security/otp/OtpSender.kt) and [OtpService.kt](file:///d:/Coding/Milkis/backend/modules/security/src/main/kotlin/in/saajhakhata/security/otp/OtpService.kt) supporting Mock, Firebase Phone Auth, and MSG91 DLT with rate limiting and retry windows.
- **JWT & Token Rotation**:
  - [JwtService.kt](file:///d:/Coding/Milkis/backend/modules/security/src/main/kotlin/in/saajhakhata/security/jwt/JwtService.kt): 15-minute access tokens carrying role claims and denylist checks.
  - [RefreshTokenService.kt](file:///d:/Coding/Milkis/backend/modules/security/src/main/kotlin/in/saajhakhata/security/jwt/RefreshTokenService.kt): 30-day refresh tokens with token family tracking, SHA-256 hash storage in `device_session`, and immediate revocation on reuse detection.

### 1.4 Tenancy, Roles, IDOR Guard & Privacy (PR 4 & PR 4b)
- **Tenant Context & Filter**: [TenantFilter.kt](file:///d:/Coding/Milkis/backend/modules/security/src/main/kotlin/in/saajhakhata/security/tenant/TenantFilter.kt) enforcing Bearer JWT authentication and validating the `X-Tenant-Id` header against user memberships.
- **Role & Plan Guards**: [RoleGuard.kt](file:///d:/Coding/Milkis/backend/modules/security/src/main/kotlin/in/saajhakhata/security/guard/RoleGuard.kt) enforcing role permissions (`OWNER`, `HELPER`, `HOUSEHOLD`) and [PlanGuard.kt](file:///d:/Coding/Milkis/backend/modules/security/src/main/kotlin/in/saajhakhata/security/guard/PlanGuard.kt) enforcing subscription quotas and grace periods while guaranteeing household ledger access.
- **DPDP Compliance**: [DpdpDeletionService.kt](file:///d:/Coding/Milkis/backend/modules/security/src/main/kotlin/in/saajhakhata/security/dpdp/DpdpDeletionService.kt) and [DpdpDeletionWorker.kt](file:///d:/Coding/Milkis/backend/app-api/src/main/kotlin/in/saajhakhata/api/dpdp/DpdpDeletionWorker.kt) implementing the 30-day tombstone lifecycle and PII column sanitization without dropping financial ledger entries (retaining books for 8+ years under IT Act 44AA per K21).

### 1.5 Catalog & Debtor Management (PR 5)
- **Debtors**: [DebtorController.kt](file:///d:/Coding/Milkis/backend/app-api/src/main/kotlin/in/saajhakhata/api/debtor/DebtorController.kt) supporting debtor creation (phone attached to `membership`, not `debtor`), batch contact import, route sequence updating, and per-household item rates (`debtor_item`).
- **Catalog**: [ItemController.kt](file:///d:/Coding/Milkis/backend/app-api/src/main/kotlin/in/saajhakhata/api/item/ItemController.kt) for creating and updating tenant catalog items with step units, aliases, and default rates.

### 1.6 Android Design System & Dual-Role Shells (PR 6 & PR 7)
- **Design System**: [Theme.kt](file:///d:/Coding/Milkis/android/core/design/src/main/kotlin/in/saajhakhata/core/design/theme/Theme.kt), [Color.kt](file:///d:/Coding/Milkis/android/core/design/src/main/kotlin/in/saajhakhata/core/design/theme/Color.kt) (including `DisputeYellow`), and [Type.kt](file:///d:/Coding/Milkis/android/core/design/src/main/kotlin/in/saajhakhata/core/design/theme/Type.kt) in `android/core/design`.
- **Localization**: Bilingual strings in [values/strings.xml](file:///d:/Coding/Milkis/android/app/src/main/res/values/strings.xml) and [values-hi/strings.xml](file:///d:/Coding/Milkis/android/app/src/main/res/values-hi/strings.xml).
- **Device Lock Gate**: [DeviceLockGate.kt](file:///d:/Coding/Milkis/android/app/src/main/kotlin/in/saajhakhata/app/security/DeviceLockGate.kt) requiring PIN/pattern/biometric before displaying financial records.
- **Login Flow**: [PhoneInputScreen.kt](file:///d:/Coding/Milkis/android/app/src/main/kotlin/in/saajhakhata/app/auth/ui/PhoneInputScreen.kt), [OtpVerifyScreen.kt](file:///d:/Coding/Milkis/android/app/src/main/kotlin/in/saajhakhata/app/auth/ui/OtpVerifyScreen.kt), and [AuthViewModel.kt](file:///d:/Coding/Milkis/android/app/src/main/kotlin/in/saajhakhata/app/auth/AuthViewModel.kt) with [SmsRetrieverHelper.kt](file:///d:/Coding/Milkis/android/app/src/main/kotlin/in/saajhakhata/app/auth/SmsRetrieverHelper.kt).
- **Dual-Role Shells**: [VendorShell.kt](file:///d:/Coding/Milkis/android/app/src/main/kotlin/in/saajhakhata/app/vendor/VendorShell.kt), [HouseholdShell.kt](file:///d:/Coding/Milkis/android/app/src/main/kotlin/in/saajhakhata/app/household/HouseholdShell.kt), and [RoleSwitcher.kt](file:///d:/Coding/Milkis/android/app/src/main/kotlin/in/saajhakhata/app/role/RoleSwitcher.kt).
- **Network Resiliency**: [TokenAuthenticator.kt](file:///d:/Coding/Milkis/android/app/src/main/kotlin/in/saajhakhata/app/network/TokenAuthenticator.kt) using a process-wide `Mutex` for single-flight token refreshing.

### 1.7 Offline Sync Engine & Room Database (PR 8a & PR 8b)
- **Backend Sync**: [SyncController.kt](file:///d:/Coding/Milkis/backend/app-api/src/main/kotlin/in/saajhakhata/api/sync/SyncController.kt) and [SyncService.kt](file:///d:/Coding/Milkis/backend/app-api/src/main/kotlin/in/saajhakhata/api/sync/SyncService.kt) supporting `/v1/sync/push`, `/v1/sync/pull`, and `/v1/sync/snapshot`. Implements canonical SHA-256 payload hashing, atomic upsert of `mutation_ack`, revision increments, and IDOR visibility filtering (`TENANT` vs `DEBTOR`).
- **Android Room**: [SaajhaKhataDatabase.kt](file:///d:/Coding/Milkis/android/app/src/main/kotlin/in/saajhakhata/app/data/local/SaajhaKhataDatabase.kt) with entities and DAOs for debtors, catalog items, ledger entries, mutations, and sync states.
- **Client Sync**: [SyncEngine.kt](file:///d:/Coding/Milkis/android/app/src/main/kotlin/in/saajhakhata/app/sync/SyncEngine.kt) and [SyncWorker.kt](file:///d:/Coding/Milkis/android/app/src/main/kotlin/in/saajhakhata/app/sync/SyncWorker.kt) executing optimistic entries, queueing mutations, handling server conflict statuses (`APPLIED`, `CONFLICT`, `REJECTED`), and pulling remote deltas.

### 1.8 Ledger State Machine, Skips & Intents (PR 9)
- **State Machine**: [LedgerController.kt](file:///d:/Coding/Milkis/backend/app-api/src/main/kotlin/in/saajhakhata/api/ledger/LedgerController.kt) and [LedgerService.kt](file:///d:/Coding/Milkis/backend/app-api/src/main/kotlin/in/saajhakhata/api/ledger/LedgerService.kt) implementing confirm, dispute, dispute resolution, correction (void + supersede), owner void of pending entries, and owner takeover (`keep=mine` strictly requiring `qty_milli`).
- **Quantity Confirmation**: Exact milli delta rule `|Δqty_milli| <= 1` (K9).
- **Skip Windows & Intents**: [SkipIntentService.kt](file:///d:/Coding/Milkis/backend/app-api/src/main/kotlin/in/saajhakhata/api/ledger/SkipIntentService.kt) for recording vacation ranges and pre-order intents.

### 1.9 Morning Route Algorithm & Vendor Route UI (PR 10)
- **Backend Route Materialization & Snapshot Cache**:
  - [RouteService.kt](file:///d:/Coding/Milkis/backend/app-api/src/main/kotlin/in/saajhakhata/api/route/RouteService.kt): Materializes morning route stops by combining active debtors (sorted by `route_seq`), standing item quantities/rates, active skip windows, and recorded actuals/intents for `service_date`. Implements Redis snapshot caching (`route:{tenant_id}:{service_date}`) with 14:00 IST expiry and single-flight lock (`lock:route:{tenant_id}:{service_date}`). Invalidate cache on applied mutations for `service_date`.
  - [RouteController.kt](file:///d:/Coding/Milkis/backend/app-api/src/main/kotlin/in/saajhakhata/api/route/RouteController.kt): Exposes `GET /v1/route/{service_date}` (and `/today`), ETag generation with `304 Not Modified` conditional validation, and `VENDOR` role enforcement.
- **Android Vendor Route UI**:
  - [VendorShell.kt](file:///d:/Coding/Milkis/android/app/src/main/kotlin/in/saajhakhata/app/vendor/VendorShell.kt): Reactive Compose UI observing local Room `debtorDao`, `itemDao`, and `ledgerEntryDao`.
  - Live summary metrics (doors recorded vs pending, total liters) formatted with strictly Latin numerals.
  - Step-based item adjustments (`stepMilli`) with intuitive `+` and `−` controls and quick optimistic recording calling `SyncEngine.recordActualOptimistic` and triggering expedited sync via `SyncWorker`.
  - Complete Hindi and English string localization for delivery statuses, door counters, and recorded badges.

### 1.10 Household Ledger UI & Offline Sync (PR 11)
- **Backend Sync Extensions**:
  - [SyncModels.kt](file:///d:/Coding/Milkis/backend/app-api/src/main/kotlin/in/saajhakhata/api/sync/SyncModels.kt): Added payloads for `EntryConfirmPayload`, `EntryDisputePayload`, `SkipUpsertPayload`, and `IntentUpsertPayload`.
  - [SyncService.kt](file:///d:/Coding/Milkis/backend/app-api/src/main/kotlin/in/saajhakhata/api/sync/SyncService.kt): Added atomic push handlers `processEntryConfirm`, `processEntryDispute`, `processSkipUpsert`, and `processIntentUpsert`, enforcing multi-tenant debtor ownership for `HOUSEHOLD` callers.
  - [SyncPushPullIntegrationTest.kt](file:///d:/Coding/Milkis/backend/app-api/src/test/kotlin/in/saajhakhata/api/sync/SyncPushPullIntegrationTest.kt): Integration tests for `ENTRY_CONFIRM`, `ENTRY_DISPUTE`, and cross-debtor 403 `FORBIDDEN` rejection.
- **Android Local Persistence & Sync**:
  - [LedgerEntryDao.kt](file:///d:/Coding/Milkis/android/app/src/main/kotlin/in/saajhakhata/app/data/local/dao/LedgerEntryDao.kt): Live observation flows `observeLiveByDebtorAndDates`, `observeMonthTotalPaise`, `observeMonthTotalQtyMilli`, and atomic optimistic mutations `markConfirmed`, `markDisputed`.
  - [SyncEngine.kt](file:///d:/Coding/Milkis/android/app/src/main/kotlin/in/saajhakhata/app/sync/SyncEngine.kt): Added `confirmEntriesOptimistic`, `disputeEntryOptimistic`, `recordSkipOptimistic`, and `recordIntentOptimistic`.
- **Android Household Screen UI**:
  - [HouseholdShell.kt](file:///d:/Coding/Milkis/android/app/src/main/kotlin/in/saajhakhata/app/household/HouseholdShell.kt): Reactive Compose screen displaying today's/yesterday's delivery cards, month running balance with Latin digits (`₹%,.2f`), 56dp giant "हाँ" confirm button, per-line "गलत" dispute modal, vacation skip range picker, and pre-order intent picker.

### 1.11 Auto-Confirm & Locked Scheduled Worker (PR 12)
- **Background Worker**:
  - [AutoConfirmWorker.kt](file:///d:/Coding/Milkis/backend/app-api/src/main/kotlin/in/saajhakhata/api/ledger/AutoConfirmWorker.kt): Background worker running on `@Scheduled(cron = "0 */5 * * * *", zone = "Asia/Kolkata")` with dedicated sweeps at 21:00 IST.
  - Queries `findPendingAutoConfirm` with `FOR UPDATE SKIP LOCKED` and transitions entries past `auto_confirm_at` to `AUTO_CONFIRMED` (`confirmed_via = 'AUTO'`). Emits `AUTO_CONFIRM_ENTRY` sync event (no household spam).
  - Queries `findPendingLock` with `FOR UPDATE SKIP LOCKED` and transitions entries past `dispute_until` to `LOCKED`. Emits `LOCK_ENTRY` sync event.
  - Idempotent execution (re-runs are no-ops) with batch draining and partition key pruning (`id` + `service_date`).
- **Client Sync Reconciliation**:
  - [SyncEngine.kt](file:///d:/Coding/Milkis/android/app/src/main/kotlin/in/saajhakhata/app/sync/SyncEngine.kt): Added support for `AUTO_CONFIRM_ENTRY` and `LOCK_ENTRY` pull events updating local Room ledger state.

### 1.12 Cash Payments, Balance Calculation & Vendor Collection UI (PR 15)
- **Backend Payment Services & API**:
  - [PaymentModels.kt](file:///d:/Coding/Milkis/backend/app-api/src/main/kotlin/in/saajhakhata/api/payment/PaymentModels.kt): DTOs for `CashPaymentRequest`, `PaymentDto`, `DebtorBalanceResponse`.
  - [PaymentService.kt](file:///d:/Coding/Milkis/backend/app-api/src/main/kotlin/in/saajhakhata/api/payment/PaymentService.kt): Enforces `amount_paise > 0`, checks `helper_can_cash` permission, emits `PAYMENT_POSTED` sync events, and calculates real-time debtor balance: `sum(billed actuals) - sum(posted payments)`.
  - [PaymentController.kt](file:///d:/Coding/Milkis/backend/app-api/src/main/kotlin/in/saajhakhata/api/payment/PaymentController.kt): `POST /v1/payments/cash`, `GET /v1/payments`, `GET /v1/debtors/{id}/balance`.
  - [LedgerService.kt](file:///d:/Coding/Milkis/backend/app-api/src/main/kotlin/in/saajhakhata/api/ledger/LedgerService.kt): Injected `PaymentRepository` to compute live `paidPaise` and net `duePaise` in debtor ledger responses.
  - [SyncModels.kt](file:///d:/Coding/Milkis/backend/app-api/src/main/kotlin/in/saajhakhata/api/sync/SyncModels.kt) & [SyncService.kt](file:///d:/Coding/Milkis/backend/app-api/src/main/kotlin/in/saajhakhata/api/sync/SyncService.kt): Added `PaymentCashPayload` and atomic mutation handler `processPaymentCash`.
- **Android Local Database & Sync Engine**:
  - [PaymentEntity.kt](file:///d:/Coding/Milkis/android/app/src/main/kotlin/in/saajhakhata/app/data/local/entity/PaymentEntity.kt) & [PaymentDao.kt](file:///d:/Coding/Milkis/android/app/src/main/kotlin/in/saajhakhata/app/data/local/dao/PaymentDao.kt): Room payment table, `observeTotalPostedPaise`, `observeAllDebtorPaidTotals`.
  - [LedgerEntryDao.kt](file:///d:/Coding/Milkis/android/app/src/main/kotlin/in/saajhakhata/app/data/local/dao/LedgerEntryDao.kt): Added `observeAllDebtorBilledTotals`.
  - [SyncEngine.kt](file:///d:/Coding/Milkis/android/app/src/main/kotlin/in/saajhakhata/app/sync/SyncEngine.kt): Added `recordCashPaymentOptimistic`, mutation push reconciliation for payments, and pull delta handling for `PAYMENT_POSTED`.
- **Android Vendor Collect Screen UI**:
  - [VendorShell.kt](file:///d:/Coding/Milkis/android/app/src/main/kotlin/in/saajhakhata/app/vendor/VendorShell.kt): Implemented `VendorCollectScreen(sessionData)` with hero card displaying Total Customer Dues (`₹%,.2f`), warning banner ("Screenshots do not count as ledger credit"), live per-debtor balance cards, and `RecordCashDialog` with quick chips (`₹100`, `₹200`, `₹500`, "पूरा बकाया").

### 1.13 Contacts Import, FCM Routing, Helper Management & Statements (PR 19, 20, 21, 22)
- **PR 19 Android Contacts Import**:
  - [DeviceContactReader.kt](file:///d:/Coding/Milkis/android/app/src/main/kotlin/in/saajhakhata/app/contacts/DeviceContactReader.kt): Queries Android `ContactsContract` with runtime `READ_CONTACTS` permission, filters and normalizes E.164 phone numbers (`+91[6-9]\d{9}`).
  - [ContactsImportScreen.kt](file:///d:/Coding/Milkis/android/app/src/main/kotlin/in/saajhakhata/app/contacts/ContactsImportScreen.kt): Multi-select UI with select-all, live search filtering, Latin digit count badges, and atomic batch upload to `POST /v1/debtors/import-contacts`.
- **PR 20 FCM Push Routing**:
  - [V002__user_device_token.sql](file:///d:/Coding/Milkis/backend/modules/persist/src/main/resources/db/migration/V002__user_device_token.sql): Device token table schema with `(user_id, device_id)` uniqueness.
  - [DeviceController.kt](file:///d:/Coding/Milkis/backend/app-api/src/main/kotlin/in/saajhakhata/api/device/DeviceController.kt): `POST /v1/devices/token` endpoint for registering Android device tokens.
  - [PushNotificationService.kt](file:///d:/Coding/Milkis/backend/app-api/src/main/kotlin/in/saajhakhata/api/notify/PushNotificationService.kt): Pluggable service with `FirebasePushSender` and `LoggingPushSender` (mock), dispatching high-priority `confirm_prompt`, `helper_cash_alert`, and `payment_receipt`.
- **PR 21 Helper Management UI & API**:
  - [HelperController.kt](file:///d:/Coding/Milkis/backend/app-api/src/main/kotlin/in/saajhakhata/api/helper/HelperController.kt): Endpoints `GET /v1/helpers`, `POST /v1/helpers/invite`, `DELETE /v1/helpers/{id}` with plan quota checks (`max_helpers`).
  - [TenantController.kt](file:///d:/Coding/Milkis/backend/app-api/src/main/kotlin/in/saajhakhata/api/tenant/TenantController.kt): Added `PUT /v1/tenants/settings` allowing owners to toggle `helper_can_cash`.
  - [VendorShell.kt](file:///d:/Coding/Milkis/android/app/src/main/kotlin/in/saajhakhata/app/vendor/VendorShell.kt): Added `VendorSettingsScreen` with helper list, add helper dialog, revoke button, and `helper_can_cash` toggle.
- **PR 22 Monthly Statements & Reports**:
  - [StatementService.kt](file:///d:/Coding/Milkis/backend/app-api/src/main/kotlin/in/saajhakhata/api/statement/StatementService.kt): Computes opening balance, billed entries, payments, and closing balance for any calendar month with overflow-safe `MoneyMath`.
  - [StatementController.kt](file:///d:/Coding/Milkis/backend/app-api/src/main/kotlin/in/saajhakhata/api/statement/StatementController.kt): `GET /v1/statements/monthly/{debtorId}` and `POST /v1/statements/monthly/dispatch` with optional WhatsApp outbound dispatch.
  - [ReportController.kt](file:///d:/Coding/Milkis/backend/app-api/src/main/kotlin/in/saajhakhata/api/statement/ReportController.kt): `GET /v1/reports/monthly/csv` streaming multi-household monthly ledger summaries formatted with strictly Latin numbers.

### 1.14 Pluggable WhatsApp Integration (PR 13 & PR 14)
- **Architecture & Interfaces**:
  - [WhatsAppClient.kt](file:///d:/Coding/Milkis/backend/app-api/src/main/kotlin/in/saajhakhata/api/whatsapp/WhatsAppClient.kt): Pluggable interface with `LoggingWhatsAppClient` (default mock) and `CloudApiWhatsAppClient` (live Meta Graph API). Swapped automatically via `@ConditionalOnProperty(prefix = "saajha.whatsapp", name = ["api-token"])`.
  - [WhatsAppInboundParser.kt](file:///d:/Coding/Milkis/backend/app-api/src/main/kotlin/in/saajhakhata/api/whatsapp/WhatsAppInboundParser.kt): Deterministic regex-based inbound message parser matching English and Hindi confirm keywords (`haan`, `ha`, `yes`, `ok`, `done`, `thik`), disputes, skips, pre-order intents, and interactive button callbacks.
  - [WhatsAppWebhookController.kt](file:///d:/Coding/Milkis/backend/app-api/src/main/kotlin/in/saajhakhata/api/whatsapp/WhatsAppWebhookController.kt): Meta Cloud API webhook verification (`GET /hooks/whatsapp`) with `hub.challenge` handshake and message intake (`POST /hooks/whatsapp`).

### 1.15 Pluggable Razorpay Integration (PR 16, 17, 18)
- **Architecture & Interfaces**:
  - [RazorpayClient.kt](file:///d:/Coding/Milkis/backend/app-api/src/main/kotlin/in/saajhakhata/api/payment/razorpay/RazorpayClient.kt): Pluggable interface with `MockRazorpayClient` (default mock generating deterministic short URLs) and `LiveRazorpayClient`. Swapped via `@ConditionalOnProperty(prefix = "saajha.razorpay", name = ["key-id"])`.
  - [PaymentLinkService.kt](file:///d:/Coding/Milkis/backend/app-api/src/main/kotlin/in/saajhakhata/api/payment/razorpay/PaymentLinkService.kt): Enforces Invariant K6 & §16 — commits `PaymentEntity(status=LINK_OPEN, gateway=RAZORPAY)` to the database *before* making any gateway HTTP call. Guards execution behind the `saajha.features.upi-collect` feature flag (default false per R1).
  - [RazorpayWebhookController.kt](file:///d:/Coding/Milkis/backend/app-api/src/main/kotlin/in/saajhakhata/api/payment/razorpay/RazorpayWebhookController.kt):
    - `POST /hooks/razorpay/collect`: Validates HMAC SHA-256 signature (`X-Razorpay-Signature`), deduplicates via `gateway_event`, and enforces Invariant K6: updates existing `LINK_OPEN` row to `POSTED` with `gateway_payment_id`. Never inserts a new payment on webhook. Emits `PAYMENT_POSTED` sync event.
    - `POST /hooks/razorpay/billing`: Validates HMAC SHA-256 signature and updates `subscription` state (`ACTIVE`, `CANCELLED`, `EXPIRED`). Invariant: Billing worker never writes to the `payment` table.
  - [PaymentController.kt](file:///d:/Coding/Milkis/backend/app-api/src/main/kotlin/in/saajhakhata/api/payment/PaymentController.kt): Added `POST /v1/payments/link` endpoint for client-initiated UPI payment link generation.

---

## 2. What Is Currently Working

Both build systems compile cleanly and 100% of automated tests pass:

### 2.1 Backend (`backend/`)
- Command: `./gradlew.bat test`
- Build status: **SUCCESS** (all unit and integration tests pass, 0 failures, 0 errors).
- Tested components:
  - `RazorpayIntegrationTest`: Mock Razorpay client generation, Invariant K6 commit before HTTP, feature flag rejection, HMAC-SHA256 webhook authentication, `LINK_OPEN` -> `POSTED` transition, replay protection, and billing isolation.
  - `WhatsAppInboundParserTest`: Hindi and English deterministic parsing of confirms, disputes, skips, and quantities.
  - `MonthlyStatementTest`: Ledger statement calculations, opening balance carryover, debit/credit totals, and CSV generation.
  - `PaymentIntegrationTest`: Owner and helper cash recording, `helper_can_cash = false` authorization rejection, household rejection, idempotency, running balance (`billed actuals - posted payments`).
  - `AutoConfirmWorkerTest`: Auto-confirm transitions, lock transitions, idempotency re-runs, and IST/UTC boundary testing.
  - `MoneyMathTest`, `UuidV7Test`, `OtpServiceTest`, `JwtServiceTest`, `PhoneUtilsTest`, `DpdpDeletionServiceTest`, `AuthControllerTest`, `ItemControllerTest`, `DebtorContactsTest`, `IdorSecurityTest`, `SyncPushPullIntegrationTest`, `LedgerStateMachineIntegrationTest`, `RouteControllerTest`.

### 2.2 Android (`android/`)
- Command: `./gradlew.bat testDebugUnitTest` and `./gradlew.bat assembleDebug`
- Build status: **SUCCESS** (75/75 actionable tasks successful, debug APK assembled cleanly).
- Tested components:
  - `MoneyMathTest`: Client-side paise calculation and formatting.
  - `UuidV7Test`: Client-side UUIDv7 generation.
  - `AuthViewModelTest`: UI state progression through phone entry, OTP dispatch, verification, error handling.
  - `TokenAuthenticatorTest`: Single-flight token refreshing using `Mutex` to prevent concurrent refresh reuses.
  - `SyncEngineTest`: Optimistic local entry writing, cash payment recording, mutation log queueing, network push and pull delta application.

---

## 3. What Remains to Be Implemented

With the structural scaffolding complete for WhatsApp and Razorpay, the remaining tasks are:

| PR # | Feature | Scope & Components |
|---|---|---|
| **PR 13 / 14 (Live Keys)** | WhatsApp Live Meta API | Connect live WhatsApp Cloud API credentials (`saajha.whatsapp.api-token` & `phone-number-id`) when provisioned by Meta. |
| **PR 16 / 17 / 18 (Live Keys)** | Razorpay Live API & Payouts | Connect live Razorpay API keys (`saajha.razorpay.key-id` & `key-secret`), enable `saajha.features.upi-collect` when PA approved, execute RazorpayX payouts composite batch. |
| **PR 23a/b** | Observability & Load Testing | OpenTelemetry dashboards, P1 alert rules, partition archival job (DETACH + GCS backup > 24 months, no DROP), and k6 burst scenarios. |
| **PR 24** | Play Closed Testing | Baseline profile, ProGuard/R8 optimization, Play Data Safety forms, closed testing release. |

---

## 4. Current Architecture and Important Decisions

### 4.1 System Architecture Diagram

```mermaid
flowchart TD
  subgraph androidApp ["Android App (in.saajhakhata.app)"]
    VS["VendorShell (Route / Khata / Collect)"]
    HS["HouseholdShell (Today / Balance / Confirm)"]
    DLG["DeviceLockGate (Screen Lock)"]
    SE["SyncEngine & SyncWorker"]
    DB[("Room Database (SQLite)")]
    TA["TokenAuthenticator (Single-flight Mutex)"]

    DLG --> VS
    DLG --> HS
    VS --> SE
    HS --> SE
    SE <--> DB
    SE --> TA
  end

  subgraph springBackend ["Spring Boot Multi-Module Backend"]
    TF["TenantFilter (JWT & X-Tenant-Id)"]
    RG["RoleGuard & PlanGuard"]
    SC["SyncController & SyncService"]
    LC["LedgerController & LedgerService"]
    DC["DebtorController & ItemController"]
    AC["AuthController & OtpService"]
    DPDP["DpdpDeletionWorker (Tombstones)"]

    TF --> RG
    RG --> SC
    RG --> LC
    RG --> DC
    RG --> AC
  end

  subgraph storageLayer ["Storage & Infrastructure"]
    PG[("PostgreSQL 16 (Partitioned Tables)")]
    RD[("Redis 7 (Rate Limits, Tokens, Cache)")]
  end

  TA -->|"/v1/sync/push & pull"| SC
  SC --> PG
  SC --> RD
  LC --> PG
  DC --> PG
  AC --> RD
  DPDP --> PG
```

### 4.2 Locked Architectural Decisions (from `docs/design.md`)

| Key | Title | Invariant & Implementation Rule |
|---|---|---|
| **K1** | Naming & Packaging | Internal name **साझा खाता / SaajhaKhata**, package `in.saajhakhata.app`. The domain represents a shared debtor ledger, not a hardcoded "milk app". Copy uses `tenant.vertical` (default `milk`). |
| **K2** | Language Stack | Kotlin 2.0 everywhere. Backend: Spring Boot 3.4 on JRE 21 with virtual threads enabled, Spring Data JDBC (no JPA, no jOOQ), Flyway migrations. Android: Jetpack Compose Material 3, Room, WorkManager. |
| **K3** | Identity | E.164 phone number (`+91[6-9]\d{9}`). Phone OTP via pluggable `OtpSender`. Custom JWT; FCM is for notifications only, never identity. |
| **K6** | UPI Collect & Webhooks | Commit `payment(status=LINK_OPEN, gateway_link_id=NULL)` **before** calling Razorpay. Webhook `/hooks/razorpay/collect` updates the row to `POSTED` by `notes.payment_id`. Ledger credit is **gross**; MDR is platform COGS. Production `upi_collect` flag is **locked OFF** until legal clearance (R1). |
| **K7** | Offline-First Idempotency | Android generates UUIDv7 `client_uuid` locally. Global idempotency enforced via unpartitioned table `mutation_ack(tenant_id, client_uuid PK)`. Replays with matching payload are idempotent; mismatched payloads return `REJECTED`. |
| **K8** | Confirm & Dispute Lifecycle | Auto-confirm at 21:00 IST on D+1 (or `now + 24h`). Dispute allowed until 21:00 IST on D+7. After dispute window, entries transition to `LOCKED`. Only one dispute permitted per entry (`dispute_count = 0 -> 1`). |
| **K9** | Intent vs Actual vs Confirm | Intent (wish) ≠ Actual (doorstep delivery) ≠ Confirm (acceptance). Inbound quantity confirms pending lines only when `|Δqty_milli| <= 1`. Mismatch generates Intent, never actuals or disputes. |
| **K10** | Money & Units | Money is `Long` paise. Quantities are `Long` milli-units (1.000 L = 1000). Half-up rounding via `Math.multiplyExact`. Client never sends rates or amounts; server snapshots rates from `debtor_item.rate_paise`. |
| **K11** | IST Timezone | Business dates (`service_date`, skip dates) are evaluated in `Asia/Kolkata` (IST) `LocalDate`. Future actuals (`service_date > today`) are rejected with **422 Unprocessable Entity**. Future intents allowed up to `today + 14`. |
| **K12** | Plan Gating | Tenant plan limits enforced on vendor mutations. Household actions (confirm, dispute, skip, intent) are **never** blocked by vendor subscription expiration. |
| **K17** | Single Live Entry | Corrections VOID the existing entry and insert a new live entry with `supersedes_id`. At most one live row per `(tenant_id, debtor_id, item_id, service_date)` enforced via partial unique index `ledger_entry_one_live`. |
| **K18** | Sync Event Log | `sync_event` table maintains an incremental pull log per tenant (`tenant.sync_rev`). Household pull requests are strictly scoped to events where `visibility = TENANT` or `debtor_id = caller_debtor_id`. |
| **K20** | Conflict Resolution | Concurrent pending edits by the same user use Last-Write-Wins (supersede). Edits by different users (`recorder_user_id`) result in `CONFLICT`. Owner resolves via `POST /v1/entries/{id}/takeover`. |
| **K21** | DPDP Compliance | Soft delete / 30-day tombstone before hard-deleting PII columns (`name`, `phone`, `address`, `notes`). Financial records (`ledger_entry`, `payment`, `mutation_ack`) are retained for 8+ years under IT Act 44AA. **Zero partition DROP in v1.** |

---

## 5. Important Files and Their Responsibilities

### 5.1 Backend Modules (`backend/`)

#### Multi-Module Structure
- [backend/settings.gradle.kts](file:///d:/Coding/Milkis/backend/settings.gradle.kts): Declares modules `:app-api`, `:modules:domain`, `:modules:persist`, `:modules:security`, `:modules:testfixtures`.
- [backend/build.gradle.kts](file:///d:/Coding/Milkis/backend/build.gradle.kts): Root backend build configuration configuring Kotlin 2.0 and JVM 21 toolchain.

#### Domain Module (`:modules:domain`)
- [UuidV7.kt](file:///d:/Coding/Milkis/backend/modules/domain/src/main/kotlin/in/saajhakhata/domain/id/UuidV7.kt): Monotonically increasing, time-sortable RFC 9562 UUIDv7 generator.
- [MoneyMath.kt](file:///d:/Coding/Milkis/backend/modules/domain/src/main/kotlin/in/saajhakhata/domain/money/MoneyMath.kt): Strict integer math using `Math.multiplyExact` for paise and milli-units.
- [DomainEnums.kt](file:///d:/Coding/Milkis/backend/modules/domain/src/main/kotlin/in/saajhakhata/domain/model/DomainEnums.kt): Enums for `ConfirmState`, `MutationType`, `PaymentStatus`, `PaymentMethod`, `UserRole`, etc.

#### Persistence Module (`:modules:persist`)
- [V001__init.sql](file:///d:/Coding/Milkis/backend/db/migration/V001__init.sql): Core PostgreSQL schema with range partitioning on `ledger_entry`, indexes, and seed data.
- [Entities.kt](file:///d:/Coding/Milkis/backend/modules/persist/src/main/kotlin/in/saajhakhata/persist/entity/Entities.kt): Spring Data JDBC entity data classes.
- [Repositories.kt](file:///d:/Coding/Milkis/backend/modules/persist/src/main/kotlin/in/saajhakhata/persist/repository/Repositories.kt): JDBC repositories and custom operations (e.g., `MutationAckRepository.upsertAckOnConflict`, `TenantRepository.incrementSyncRev`).
- [PersistJdbcConfig.kt](file:///d:/Coding/Milkis/backend/modules/persist/src/main/kotlin/in/saajhakhata/persist/config/PersistJdbcConfig.kt): PostgreSQL array converter configuration for Spring Data JDBC.

#### Security Module (`:modules:security`)
- [TenantFilter.kt](file:///d:/Coding/Milkis/backend/modules/security/src/main/kotlin/in/saajhakhata/security/tenant/TenantFilter.kt): Enforces JWT bearer token parsing, Redis denylist verification, and `X-Tenant-Id` header validation.
- [TenantContext.kt](file:///d:/Coding/Milkis/backend/modules/security/src/main/kotlin/in/saajhakhata/security/tenant/TenantContext.kt): ThreadLocal holder for active tenant, user ID, and role.
- [JwtService.kt](file:///d:/Coding/Milkis/backend/modules/security/src/main/kotlin/in/saajhakhata/security/jwt/JwtService.kt): HS256 JWT creation, validation, and token denylisting.
- [RefreshTokenService.kt](file:///d:/Coding/Milkis/backend/modules/security/src/main/kotlin/in/saajhakhata/security/jwt/RefreshTokenService.kt): 30-day refresh token rotation with token family tracking and reuse detection.
- [OtpService.kt](file:///d:/Coding/Milkis/backend/modules/security/src/main/kotlin/in/saajhakhata/security/otp/OtpService.kt) & [OtpSender.kt](file:///d:/Coding/Milkis/backend/modules/security/src/main/kotlin/in/saajhakhata/security/otp/OtpSender.kt): OTP generation, rate limiting, and delivery provider abstractions.
- [PhoneUtils.kt](file:///d:/Coding/Milkis/backend/modules/security/src/main/kotlin/in/saajhakhata/security/phone/PhoneUtils.kt): E.164 normalization for Indian phone numbers (`+91[6-9]\d{9}`).
- [RoleGuard.kt](file:///d:/Coding/Milkis/backend/modules/security/src/main/kotlin/in/saajhakhata/security/guard/RoleGuard.kt): Role authorization checks (`requireOwner`, `requireVendor`, `requireHousehold`).
- [PlanGuard.kt](file:///d:/Coding/Milkis/backend/modules/security/src/main/kotlin/in/saajhakhata/security/guard/PlanGuard.kt): Enforces tenant plan limits and subscription states.
- [DpdpDeletionService.kt](file:///d:/Coding/Milkis/backend/modules/security/src/main/kotlin/in/saajhakhata/security/dpdp/DpdpDeletionService.kt): 30-day tombstone management and PII scrubbing.

#### Application API Module (`:app-api`)
- [SaajhaKhataApiApplication.kt](file:///d:/Coding/Milkis/backend/app-api/src/main/kotlin/in/saajhakhata/api/SaajhaKhataApiApplication.kt): Spring Boot main application class.
- [AuthController.kt](file:///d:/Coding/Milkis/backend/app-api/src/main/kotlin/in/saajhakhata/api/auth/AuthController.kt): Endpoints for OTP dispatch, verification, and token refresh.
- [TenantController.kt](file:///d:/Coding/Milkis/backend/app-api/src/main/kotlin/in/saajhakhata/api/tenant/TenantController.kt): Endpoints for tenant creation, user profile resolution (`/v1/me`), and tombstone initiation.
- [DebtorController.kt](file:///d:/Coding/Milkis/backend/app-api/src/main/kotlin/in/saajhakhata/api/debtor/DebtorController.kt): Debtor onboarding, contact list import, route reordering, and rate assignment.
- [ItemController.kt](file:///d:/Coding/Milkis/backend/app-api/src/main/kotlin/in/saajhakhata/api/item/ItemController.kt): Catalog item management.
- [RouteController.kt](file:///d:/Coding/Milkis/backend/app-api/src/main/kotlin/in/saajhakhata/api/route/RouteController.kt) & [RouteService.kt](file:///d:/Coding/Milkis/backend/app-api/src/main/kotlin/in/saajhakhata/api/route/RouteService.kt): Morning route materialization, Redis caching with 14:00 IST expiry, and ETag conditional validation.
- [SyncController.kt](file:///d:/Coding/Milkis/backend/app-api/src/main/kotlin/in/saajhakhata/api/sync/SyncController.kt) & [SyncService.kt](file:///d:/Coding/Milkis/backend/app-api/src/main/kotlin/in/saajhakhata/api/sync/SyncService.kt): Push/pull/snapshot synchronization endpoints.
- [LedgerController.kt](file:///d:/Coding/Milkis/backend/app-api/src/main/kotlin/in/saajhakhata/api/ledger/LedgerController.kt) & [LedgerService.kt](file:///d:/Coding/Milkis/backend/app-api/src/main/kotlin/in/saajhakhata/api/ledger/LedgerService.kt): Entry lifecycle actions (confirm, dispute, resolve, correct, takeover, void).
- [SkipIntentService.kt](file:///d:/Coding/Milkis/backend/app-api/src/main/kotlin/in/saajhakhata/api/ledger/SkipIntentService.kt): Skip windows and intent pre-orders.
- [BillingController.kt](file:///d:/Coding/Milkis/backend/app-api/src/main/kotlin/in/saajhakhata/api/billing/BillingController.kt): Owner subscription and quota status.
- [DpdpDeletionWorker.kt](file:///d:/Coding/Milkis/backend/app-api/src/main/kotlin/in/saajhakhata/api/dpdp/DpdpDeletionWorker.kt): Scheduled worker executing tombstone purges.

---

### 5.2 Android Application (`android/`)

#### App Configuration & Theme
- [android/app/build.gradle.kts](file:///d:/Coding/Milkis/android/app/build.gradle.kts): Android build configuration with Compose, Room, Retrofit, and WorkManager dependencies.
- [Theme.kt](file:///d:/Coding/Milkis/android/core/design/src/main/kotlin/in/saajhakhata/core/design/theme/Theme.kt) & [Color.kt](file:///d:/Coding/Milkis/android/core/design/src/main/kotlin/in/saajhakhata/core/design/theme/Color.kt): Material 3 design system tokens, typography, and status colors (e.g. `DisputeYellow`).
- [strings.xml](file:///d:/Coding/Milkis/android/app/src/main/res/values/strings.xml) & [values-hi/strings.xml](file:///d:/Coding/Milkis/android/app/src/main/res/values-hi/strings.xml): Complete English and Hindi UI string resources.

#### Local Persistence & Room
- [SaajhaKhataDatabase.kt](file:///d:/Coding/Milkis/android/app/src/main/kotlin/in/saajhakhata/app/data/local/SaajhaKhataDatabase.kt): Room database holding entities:
  - `DebtorEntity`, `ItemEntity`, `LedgerEntryEntity`, `SyncMutationEntity`, `SyncStateEntity`.
- [DAOs](file:///d:/Coding/Milkis/android/app/src/main/kotlin/in/saajhakhata/app/data/local/dao/): Room Data Access Objects (`DebtorDao`, `ItemDao`, `LedgerEntryDao`, `SyncMutationDao`, `SyncStateDao`).

#### Network & Security
- [ApiClient.kt](file:///d:/Coding/Milkis/android/app/src/main/kotlin/in/saajhakhata/app/network/ApiClient.kt): Retrofit builder configuring Kotlinx Serialization and OkHttpClient.
- [AuthInterceptor.kt](file:///d:/Coding/Milkis/android/app/src/main/kotlin/in/saajhakhata/app/network/AuthInterceptor.kt): Injects `Authorization: Bearer <token>` and `X-Tenant-Id` on all outgoing requests.
- [TokenAuthenticator.kt](file:///d:/Coding/Milkis/android/app/src/main/kotlin/in/saajhakhata/app/network/TokenAuthenticator.kt): Mutex-synchronized authenticator handling 401 HTTP responses and rotating refresh tokens without race conditions.
- [SessionManager.kt](file:///d:/Coding/Milkis/android/app/src/main/kotlin/in/saajhakhata/app/session/SessionManager.kt): Manages auth tokens, active role, active tenant ID, and device ID using Android DataStore.
- [DeviceLockGate.kt](file:///d:/Coding/Milkis/android/app/src/main/kotlin/in/saajhakhata/app/security/DeviceLockGate.kt): Verifies that Android screen lock is active before revealing financial records.

#### Offline Sync Engine
- [SyncEngine.kt](file:///d:/Coding/Milkis/android/app/src/main/kotlin/in/saajhakhata/app/sync/SyncEngine.kt): Client-side sync orchestrator. Generates local optimistic entries, computes SHA-256 mutation hashes, submits batches via `/v1/sync/push`, handles conflict responses, and applies pulled deltas from `/v1/sync/pull`.
- [SyncWorker.kt](file:///d:/Coding/Milkis/android/app/src/main/kotlin/in/saajhakhata/app/sync/SyncWorker.kt): Android WorkManager worker scheduling periodic (15-min) and expedited background synchronization.

#### UI & Presentation
- [MainActivity.kt](file:///d:/Coding/Milkis/android/app/src/main/kotlin/in/saajhakhata/app/MainActivity.kt): Root entry point managing auth state routing, role shells, and periodic sync scheduling.
- [AuthViewModel.kt](file:///d:/Coding/Milkis/android/app/src/main/kotlin/in/saajhakhata/app/auth/AuthViewModel.kt): ViewModel coordinating mobile number entry, OTP request, verification, and role resolution.
- [PhoneInputScreen.kt](file:///d:/Coding/Milkis/android/app/src/main/kotlin/in/saajhakhata/app/auth/ui/PhoneInputScreen.kt) & [OtpVerifyScreen.kt](file:///d:/Coding/Milkis/android/app/src/main/kotlin/in/saajhakhata/app/auth/ui/OtpVerifyScreen.kt): OTP screens.
- [RoleSwitcher.kt](file:///d:/Coding/Milkis/android/app/src/main/kotlin/in/saajhakhata/app/role/RoleSwitcher.kt): Modal bottom sheet enabling dual-role users (e.g. vendor in morning, household customer in evening) to switch active tenants and roles.
- [VendorShell.kt](file:///d:/Coding/Milkis/android/app/src/main/kotlin/in/saajhakhata/app/vendor/VendorShell.kt): Scaffold with 4 tabs (Route, Khata, Collect, Settings). `VendorRouteScreen` is fully reactive, observing local Room `debtorDao`, `itemDao`, and `ledgerEntryDao`, rendering delivery cards, Latin-numeral step counters, and optimistic actual entry recording via `SyncEngine`. Observes local sync mutations and conflict counts.
- [HouseholdShell.kt](file:///d:/Coding/Milkis/android/app/src/main/kotlin/in/saajhakhata/app/household/HouseholdShell.kt): Household view featuring today's delivery status, month-to-date dues, giant confirm button, per-line dispute action, and vacation actions.

---

## 6. Database / Schema Decisions

The database runs PostgreSQL 16 using Spring Data JDBC. Key schema decisions from [V001__init.sql](file:///d:/Coding/Milkis/backend/db/migration/V001__init.sql):

1. **Table Partitioning**:
   - `ledger_entry` is partitioned by range on `service_date` (`PARTITION BY RANGE (service_date)`), with a default partition `ledger_entry_default`.
2. **Partial Unique Indexes**:
   - `ledger_entry_one_live`: `ON ledger_entry (tenant_id, debtor_id, item_id, service_date) WHERE confirm_state NOT IN ('VOIDED', 'SUPERSEDED')`. Ensures exactly one live row exists per item round.
   - `ledger_entry_idempotency`: `ON ledger_entry (tenant_id, client_uuid, service_date)`.
   - `payment_gateway_pid`: `ON payment (gateway, gateway_payment_id) WHERE gateway_payment_id IS NOT NULL`.
   - `payment_collect_idempotency`: `ON payment (tenant_id, idempotency_key) WHERE idempotency_key IS NOT NULL`.
3. **Unpartitioned Global Idempotency Table (K7)**:
   - `mutation_ack(tenant_id, client_uuid)` is deliberately unpartitioned. Guarantees that client UUIDs cannot be replayed even if partitions are archived or queried across date boundaries.
4. **Pull Event Log (K18)**:
   - `sync_event(tenant_id, rev)` records an append-only log of mutations. Indexed by `(tenant_id, rev, visibility, debtor_id)` to power incremental `/v1/sync/pull` queries.
5. **Debtor Identity**:
   - The `debtor` table **does not have a phone column**. Phone numbers belong to `membership` (role `HOUSEHOLD`). The debtor points to its primary household contact via `primary_membership_id`.
6. **Integrity Constraints**:
   - `ledger_entry.qty_milli CHECK (qty_milli >= 0 AND qty_milli <= 1000000000)` (cap at 1,000,000.000 units).
   - `ledger_entry.rate_paise CHECK (rate_paise > 0)`.
   - `ledger_entry.amount_paise CHECK (amount_paise >= 0)`.
   - `payment.amount_paise CHECK ((method = 'REFUND' AND amount_paise < 0) OR (method != 'REFUND' AND amount_paise > 0))`.

---

## 7. APIs and Integrations

### 7.1 Existing Backend REST Endpoints (`/v1/**`)

| Path | Method | Auth | Role | Description |
|---|---|---|---|---|
| `/health` | GET | None | Any | Health check probe. |
| `/v1/auth/otp/start` | POST | None | Any | Send 6-digit OTP to Indian mobile number. |
| `/v1/auth/otp/verify` | POST | None | Any | Verify OTP and return access/refresh tokens. |
| `/v1/auth/refresh` | POST | None | Any | Rotate refresh token and obtain new access token. |
| `/v1/tenants` | POST | JWT | Any | Create a new tenant business account (starts trial). |
| `/v1/me` | GET | JWT | Any | Resolve user ID, phone, and all active tenant role claims. |
| `/v1/tenants/delete` | POST | JWT + Tenant | OWNER | Initiate 30-day DPDP tombstone deletion. |
| `/v1/tenants/cancel-delete`| POST | JWT + Tenant | OWNER | Cancel active tombstone. |
| `/v1/debtors` | GET / POST | JWT + Tenant | VENDOR | List debtors or create new debtor. |
| `/v1/debtors/{id}` | GET | JWT + Tenant | VENDOR | Get debtor details. |
| `/v1/debtors/import-contacts` | POST | JWT + Tenant | OWNER | Bulk import phone contacts into debtors. |
| `/v1/debtors/{id}/route-seq` | PATCH | JWT + Tenant | VENDOR | Update route sequence number for a stop. |
| `/v1/debtors/{id}/items/{itemId}` | PUT | JWT + Tenant | OWNER | Set custom item rate / default quantity for a debtor. |
| `/v1/items` | GET / POST | JWT + Tenant | VENDOR/OWNER| List or create catalog items. |
| `/v1/items/{id}` | PUT | JWT + Tenant | OWNER | Update catalog item properties. |
| `/v1/route/{service_date}` | GET | JWT + Tenant | VENDOR | Fetch materialized morning route with Redis cache & ETag support. |
| `/v1/route/today` | GET | JWT + Tenant | VENDOR | Fetch today's morning route (shortcut for IST today). |
| `/v1/sync/push` | POST | JWT + Tenant | Any | Batch push offline mutations. |
| `/v1/sync/pull` | GET | JWT + Tenant | Any | Incremental delta pull using `since_rev`. |
| `/v1/sync/snapshot` | GET | JWT + Tenant | Any | Full initial state snapshot. |
| `/v1/entries/{id}/confirm` | POST | JWT + Tenant | Any | Confirm pending entry (household or vendor). |
| `/v1/entries/{id}/dispute` | POST | JWT + Tenant | HOUSEHOLD | Dispute pending or auto-confirmed entry. |
| `/v1/entries/{id}/resolve` | POST | JWT + Tenant | OWNER | Resolve dispute (`ACCEPT` = supersedes, `REJECT` = confirms). |
| `/v1/entries/{id}/correct` | POST | JWT + Tenant | OWNER | Correct confirmed entry (voids old, creates superseding). |
| `/v1/entries/{id}/takeover` | POST | JWT + Tenant | OWNER | Resolve concurrent conflict (`mine` requires `qty_milli`). |
| `/v1/entries/{id}/void` | POST | JWT + Tenant | OWNER | Void any pending entry. |
| `/v1/debtors/{id}/ledger` | GET | JWT + Tenant | Any | View recent ledger entries for a debtor. |
| `/v1/debtors/{id}/skips` | GET / POST | JWT + Tenant | Any | View or create vacation skip windows. |
| `/v1/skips/{id}` | DELETE | JWT + Tenant | Any | Cancel an active skip window. |
| `/v1/debtors/{id}/intents` | GET / POST | JWT + Tenant | Any | View or create pre-order delivery intents. |
| `/v1/billing` | GET | JWT + Tenant | OWNER | Check plan status and active debtor/helper counts. |

---

## 8. Authentication and Authorization

### 8.1 Authentication
- **User Identity**: Unique E.164 phone number (`app_user.phone`).
- **Access Tokens**: Short-lived (15 min) HS256 JWTs containing:
  - `sub`: User UUID.
  - `phone`: Mobile number.
  - `roles`: JSON array of `{tenant_id, role, debtor_id}`.
  - `jti`: Unique token ID checked against Redis denylist for instant logout.
- **Refresh Tokens**: Long-lived (30 days) cryptographically secure random tokens. Stored as SHA-256 hashes in `device_session` with `family_id`. If an expired or already-used token is submitted, the entire token family is immediately revoked to thwart token theft.

### 8.2 Authorization & Multi-Tenant Scoping
- **`X-Tenant-Id` Header**: Required on all `/v1/**` endpoints (except `/v1/me` and `POST /v1/tenants`). Validated against the user's active memberships by `TenantFilter`.
- **Role Permissions**:
  - `OWNER`: Full administrative control (pricing, corrections, billing, contact import, helper invites, account deletion).
  - `HELPER`: Operational actions (viewing route, recording deliveries, recording cash if `helper_can_cash = true`). Cannot delete account, change item rates, or void other users' entries.
  - `HOUSEHOLD`: Scoped strictly to their bound `debtor_id`. Can confirm, dispute, set skips, and submit intents for their own household. Blocked from viewing other households or modifying tenant settings.
- **Subscription Gates**:
  - `PlanGuard` blocks vendor write operations if subscription is expired beyond grace periods.
  - Household operations (`confirm`, `dispute`, `skip`, `intent`) are **never blocked** by vendor non-payment.

---

## 9. Known Bugs, Gaps and Technical Debt

1. **Flyway Disabled in Config**:
   - In [backend/app-api/src/main/resources/application.yml](file:///d:/Coding/Milkis/backend/app-api/src/main/resources/application.yml), `spring.flyway.enabled` is currently `false`. It must be enabled when running against a live PostgreSQL database.
2. **In-Memory Sync Fallback in SyncController**:
   - In [SyncController.kt](file:///d:/Coding/Milkis/backend/app-api/src/main/kotlin/in/saajhakhata/api/sync/SyncController.kt), `mockEvents` provides in-memory test slicing when populated. In live production environments, events are persisted and fetched via `SyncService.pullEvents`.
3. **Destructive Migration on Android Database**:
   - [SaajhaKhataDatabase.kt](file:///d:/Coding/Milkis/android/app/src/main/kotlin/in/saajhakhata/app/data/local/SaajhaKhataDatabase.kt) is configured with `.fallbackToDestructiveMigration()`. Concrete Room migrations will be required prior to production release.
4. **Placeholder Screens in Android Vendor Shell**:
   - In [VendorShell.kt](file:///d:/Coding/Milkis/android/app/src/main/kotlin/in/saajhakhata/app/vendor/VendorShell.kt), `VendorRouteScreen` is fully wired to Room and optimistic sync mutations (PR 10). `VendorKhataScreen` and `VendorCollectScreen` currently show static placeholders (awaiting PR 15/16).
5. **Placeholder State in Android Household Shell**:
   - In [HouseholdShell.kt](file:///d:/Coding/Milkis/android/app/src/main/kotlin/in/saajhakhata/app/household/HouseholdShell.kt), monthly balance and delivery cards show static mock data. Quick actions (Skip, Pay UPI) have placeholder handlers.
6. **Payment API Endpoints Missing**:
   - `PaymentEntity` and `PaymentRepository` exist in `:modules:persist`, but there is no `PaymentController` in `:app-api` to record cash payments or initiate payment links.
7. **Workers Not Standalone Applications**:
   - In `docs/design.md` §2, separate worker processes (`whatsapp-worker`, `payments-worker`, `billing-worker`, `confirm-worker`) are specified. Currently, only `DpdpDeletionWorker` is running as an in-process `@Scheduled` component in `:app-api`.

---

## 10. Current Build and Test Status

```text
Backend Build:
  Directory: D:\Coding\Milkis\backend
  Command:   ./gradlew.bat test
  Result:    BUILD SUCCESSFUL (21 actionable tasks executed/up-to-date, 0 failures)
  Coverage:  All test suites passing (Domain, Persist, Security, App-API including DeviceControllerTest, PushNotificationServiceTest, HelperControllerTest, MonthlyStatementTest)

Android Build:
  Directory: D:\Coding\Milkis\android
  Command:   ./gradlew.bat testDebugUnitTest assembleDebug
  Result:    BUILD SUCCESSFUL (75 actionable tasks executed/up-to-date, 0 failures)
  Coverage:  All unit tests passing (Auth, Authenticator, SyncEngine, MoneyMath, UuidV7, Contacts, Device, Helper, Statement)
```

---

## 11. Completed Work: PR 19 - PR 22

- **PR 19 (Android Contacts Import Screen)**:
  - Added `READ_CONTACTS` permission to `AndroidManifest.xml`.
  - Implemented `DeviceContactReader.kt` extracting names and phone numbers with deduplication and normalization.
  - Implemented `ContactsImportScreen.kt` with explicit DPDP consent banner, search filter, selection tracking, and import confirmation.
  - Wired to `POST /v1/debtors/import-contacts` with empty route/Khata shortcuts in `VendorShell.kt`.
- **PR 20 (FCM Push Routing)**:
  - Added Flyway migration `V002__user_device_token.sql` and `UserDeviceTokenEntity` / `UserDeviceTokenRepository`.
  - Implemented `DeviceController.kt` (`POST /v1/devices/fcm-token` and `DELETE /v1/devices/{deviceId}/fcm-token`).
  - Implemented `PushNotificationService.kt` routing per §16 push routing matrix (token present => FCM only, no WA confirm_request; helper cash recording => immediate owner alert).
  - Wired in `PaymentService.kt` and client-side `DeviceApiService.kt` / `SaajhaKhataNotificationManager.kt`.
- **PR 21 (Helper Management UI & Backend)**:
  - Implemented `HelperController.kt` (`GET /v1/helpers`, `POST /v1/helpers`, `POST /v1/helpers/{id}/revoke`).
  - Implemented `TenantController.kt` (`GET /v1/tenants/settings` and `PATCH /v1/tenants/settings` for `helper_can_cash`).
  - Enforced plan seating via `PlanGuard` (counting only `ACTIVE` helpers against plan cap).
  - Built Android UI in `VendorSettingsScreen`: staff list, active/revoked badges, revoke confirmation dialog, invite dialog by phone, and `helper_can_cash` switch toggle.
- **PR 22 (Monthly Statements & Reports)**:
  - Added statement and date-range queries to `LedgerEntryRepository` and `PaymentRepository`.
  - Implemented `StatementService.kt` calculating exact opening balance, non-VOIDED delivery line items, POSTED payments, and closing balance with mathematical continuity across months.
  - Formatted customer text statement with Latin digits and mandatory legal disclaimer:
    `*बाद में सुधार होने पर बकाया बदल सकता है। अभी बकाया ऐप में देखें।*`
  - Created `StatementController.kt` (`GET /v1/debtors/{id}/statement?ym=YYYY-MM`, `POST /v1/debtors/{id}/statement/dispatch?ym=YYYY-MM`).
  - Created `ReportController.kt` (`GET /v1/reports/month?ym=YYYY-MM`) gated by `PlanGuard`.
  - Added `StatementApiService.kt` and `StatementApiModels.kt` to Android client.
  - Verified comprehensive tests in `MonthlyStatementTest.kt` ensuring mathematical invariants, month continuity, and plan gating.

---

*Handoff document complete. Refer to [docs/design.md](file:///d:/Coding/Milkis/docs/design.md) for full specification details and [docs/product.md](file:///d:/Coding/Milkis/docs/product.md) for product background.*
