# साझा खाता (SaajhaKhata) — Design Document

| Field | Value |
| --- | --- |
| **Title** | SaajhaKhata: shared debtor ledger for milk routes (and later any kirana udhaar) |
| **Working name** | **साझा खाता** / **SaajhaKhata** |
| **Author** | TBD (engineering) |
| **Date** | 2026-09-13 |
| **Revised** | 2026-09-13 (operator decisions: PA flag off, placeholder prices, working name, WABA/Play later); 2026-09-13 (added §4a bootstrap/free-tier stack) |
| **Status** | Draft |
| **Audience** | Senior engineers implementing v1 from scratch |
| **Suggested repo path** | `D:\Coding\Milkis` |

Tagline (in-app): **एक बही, दो तरफ़ भरोसा.** One book. Both sides trust it.

The **internal working name** is Hindi, not cutesy-English, and is vertical-agnostic: the object is a shared *khata*, not a “milk app”. Package name **`in.saajhakhata.app` stays**. Play Store listing title is a **string resource**, default `साझा खाता`, **replaceable before Play upload** — the owner picks the final listing name later. This working name is **not trademark-cleared**. Play subtitle and empty-state vendor noun come from `tenant.vertical` (default `milk` → “दूधवाला”), never from a `role == DOODHWALA` code branch.

---

## Overview

Small-town Indian milk routes still run on two paper diaries. Quantity is not a subscription: a household takes 1.5 L today, 0 L during a wedding, an extra pouch on Sunday, dahi on Tuesday. The vendor writes one tally, the household writes another, and month-end is an argument. Vacation is a verbal “12–18 mat lana”. Collection is a cash trip. Neither side has a book the other will accept.

SaajhaKhata is a **pure Android, offline-first, phone-number-identity SaaS** that gives vendor and household **one shared debtor ledger**. The vendor writes the **actual** at the door. The household **confirms or disputes**. WhatsApp (`2L`, `skip`) is **intent for the next round**, not a bill — unless it confirms pending actuals under the match rules in §9. Milk + extras (dahi, paneer, extra pouch) ship in v1 as **catalog rows** (`item.unit_code`, `step_milli`, `aliases[]`); the billed objects are always debtor / item / entry / payment so kirana udhaar can land later without a rewrite.

We charge the **vendor** (trial → monthly/yearly via Razorpay UPI Autopay, GST-inclusive). Households are free and belong to a vendor. The vendor can run the entire book even if the household never installs; when they do, history is already waiting.

---

## Background & Motivation

### Current state

- Household: wall calendar / copy-school diary. Tick marks, “1½”, “×”.
- Vendor: a second notebook, or memory, or a helper who cannot be audited.
- Month-end: two numbers, one fight, relationship damage, leakage of 5–15% of billed milk into “maybe they took it”.
- Collection: doorstep cash. UPI happens ad hoc; a screenshot is treated as proof and then disputed.
- Digital substitutes today are either (a) vendor-only Excel/WhatsApp blasts the household does not trust, or (b) dairy-plant ERP that assumes fixed packets and literate office staff.

### Why now

- Cheap Android + UPI + WhatsApp are already the operating system of this market.
- Meta Cloud API + Razorpay Payment Links make “shared book + collect” a product, not a WhatsApp wrapper.
- Play Billing is the wrong checkout for this buyer: vendors pay rent and wholesale with UPI, not cards on Google Play.

### Pain we refuse to re-create

- A vendor-only app the household never sees (back to two books).
- Treating a WhatsApp “2L” as a delivery (it is a wish).
- Blocking the morning round on network.
- Assuming the vendor reads and types easily. He does the math himself, but many vendors and homes read little: big buttons, few words, nothing to type at login. A helper is optional.

---

## Goals & Non-Goals

### Goals (v1)

1. One APK, two first-class roles: **vendor** (owner + optional helper) and **household**.
2. Shared ledger both sides can point at: actual → confirm/dispute → billed; payment → balance.
3. Offline morning round (5:30–8:30 IST) with explicit sync/conflict rules and a `sync_event` log.
4. WhatsApp Business Cloud API: outbound templates + inbound parse bound to registered numbers; multi-item rounds confirmable.
5. Catalog: milk + extras on the same round; per-household per-item rates and standing defaults; items carry unit/step/aliases.
6. UPI payment links (gateway webhook is the official UPI record) + cash collection. Partial payments. Gross credit; MDR is COGS.
7. Skip/vacation from app or WhatsApp; route flags SKIP; vendor may still record an exception.
8. Auto-confirm so the vendor is not stuck; dispute window after that. Rule published in-app.
9. Hindi + English, large type, cheap phones, 5:30am glanceable UI.
10. Tenant + plan gating from day one. Charge the vendor; households free. Household confirm/dispute/intent/skip survive vendor non-pay.
11. Production-grade: real OTP auth, PostgreSQL, audit trail, linked entry → statement → payment.

### Non-goals (v1)

- Dairy plant, fat %, cattle, procurement, BMC.
- Marketplace of random vendors / “find a doodhwala”.
- GST **e-invoicing** (IRN / NIC). We **do** emit a simple 18% GST tax invoice for SaaS (Razorpay invoice URL). That is not e-invoicing.
- Loans, BNPL, credit scoring.
- iOS, web app, vendor desktop (a static Play-privacy URL is allowed and required).
- General kirana POS (barcode, GST slab, stock, multi-counter).
- Voice-first or helper-mandatory UX.
- Taking a **cut** of household UPI collections. Gateway MDR is **platform COGS**, not deducted from the household’s ledger credit. Our take-rate is ₹0 in v1.
- LLM parsing of WhatsApp (deterministic parser only).
- Negative `ledger_entry` amounts or reversing-entry bookkeeping.

### Success metrics (first 6 months after launch)

| Metric | Target |
| --- | --- |
| Vendor morning-round completion (actuals marked for ≥90% of non-skip doors) | ≥ 70% of active vendors |
| Household confirm rate (tap or matching WA) before auto-confirm | ≥ 35% of entries |
| Dispute rate | < 4% of entries |
| Month-end “argument” support tickets / vendor | < 0.2 |
| UPI collect share of recorded payments | ≥ 25% |
| Trial → paid (day 14) | ≥ 12% |
| p95 vendor sync (mutation ack) on good network | < 400 ms |
| Payment/WhatsApp silent drop | **`captured_unposted_age_seconds` p99 < 30s; 0 missing `gateway_event` after 5 min; `wa_inbound` ack p99 < 2s** (alerted, not hoped) |

---

## Key Decisions

| # | Decision | Rationale |
| --- | --- | --- |
| K1 | **Internal working name: साझा खाता (SaajhaKhata).** Package `in.saajhakhata.app`. Play listing title is replaceable before upload. **Not trademark-cleared.** `tenant.vertical` (default `milk`) owns vendor-noun copy. | Names the trust object, not the vertical. Survives kirana. No `DOODHWALA` role enum. Final Play name is an owner listing decision, not an engineering rename. |
| K2 | **Kotlin everywhere: Android Kotlin 2.0 + backend Kotlin 2.0 / Spring Boot 3.4 on JRE 21 + virtual threads. PostgreSQL 16, Redis 7. Persistence = Spring Data JDBC + Flyway. Not Java sources, not jOOQ, not JPA.** | One language for a small team. JDBC SQL we can read. jOOQ is a second query DSL we will not staff. |
| K3 | **Identity = the owner's Google account, or a one-time login link the owner gives to a home or helper, + our JWT. No OTP in the app. FCM is not identity.** | Many users will not manage a phone number and a code, and every SMS costs money. The phone number stays the contact for WhatsApp. OTP endpoints remain on the server, unused by the app. |
| K4 | **One platform WABA number (Meta Cloud API, direct). Not per-vendor WABA in v1.** Display name (Devanagari **साझा खाता** vs Latin **SaajhaKhata**) is chosen **at WABA apply time**, not now. Does not block Android/backend. | A doodhwala will not complete Meta KYC. Binding is sender phone → household membership. |
| K5 | **Razorpay for vendor SaaS (UPI Autopay) and household UPI Payment Links. No Play Billing in v1 — do not add it now.** Closed testing / free APK is fine. Lawyer Play-policy sentence comes later; it does not block Autopay code. No platform cut of collections. Cashfree is the named fallback, not a dual-write. | Owner decision: proceed with Razorpay Autopay. Vendors pay UPI, not Play cards. |
| K6 | **Household UPI: commit `payment(status=LINK_OPEN, gateway_link_id=NULL)` **before** any Razorpay HTTP. Success → UPDATE `gateway_link_id`/`short_url`. Definite 4xx reject → cancel link if known, then `VOID_LINK`. Timeout/5xx/unknown → **leave `LINK_OPEN`**, do not create a second link; reuse `idempotency_key`. Official post is `payment.captured` on `/hooks/razorpay/collect`, which UPDATEs that row to `POSTED` by `notes.payment_id` even if `gateway_link_id` is still null. Billing webhooks never write `payment` rows. Screenshot is never a posting source. Cash = vendor-recorded `POSTED`. Ledger credit = **gross**; MDR is platform COGS funded from **company float**, never deducted from the debtor or from the vendor payout.** | Razorpay-success + DB-commit-fail must still credit the household. Timeout+VOID_LINK would mint a second payable link. |
| K7 | **Offline-first Room + mutation log + UUIDv7 `client_uuid`. Global idempotency is unpartitioned `mutation_ack(tenant_id, client_uuid PK)` for **all** mutation types. Partitioned `(tenant_id, client_uuid, service_date)` on `ledger_entry` is an extra. Replay with a different payload/service_date is `REJECTED`. Actuals never mutate after confirm — correction VOIDED the old row and inserts a new one.** | Partition uniques cannot enforce global uuid; archive must not resurrect a uuid. |
| K8 | **Auto-confirm at 21:00 IST on D+1 if that instant is still future; otherwise `now() + 24h`. Dispute until 21:00 IST on D+7. After `dispute_until`, state `LOCKED`. Dispute allowed iff `dispute_count = 0`; on dispute set to 1. Vendor reject does not reset it.** | Vendor is not stuck; one fight per line; no ping-pong. |
| K9 | **Intent ≠ actual ≠ confirm.** WhatsApp qty never inserts `LedgerEntry`. Bare `haan`/button confirms **all** pending lines for that debtor on `[today-1, today]`. Qty confirms that item only when ` | Δqty_milli | ≤ 1` (exact milli). Mismatch → Intent, **never** confirm, **never** dispute. `step_milli` is the route stepper only.** | Prevents billing a wish; `2L` must not silently accept a 1.5 L actual. |
| K10 | **Money is `BIGINT` paise. Qty is `BIGINT` milli-units (1000 = 1.000 of `item.unit_code`). Half-up via `Math.multiplyExact`. Client must not send `rate_paise` or `amount_paise`; server snapshots `debtor_item.rate_paise`. Reject `qty_milli < 0`, `qty_milli > COALESCE(item.max_qty_milli, 1_000_000_000)`, `rate_paise <= 0`.** | Paneer-in-grams (200 g = 200000 milli) and kirana kg must not 422 at a 1000-unit cap written for litres. |
| K11 | **Business calendar is `Asia/Kolkata`. `service_date` is an IST date.** Route default = IST today; today-1 until 11:00 IST; owner backdates in `[today-31, today]`. **Future actuals are 422.** Future **intents** allowed through today+14. | A 00:30 UTC write is still “today’s round”. Intents cover pre-records; actuals do not. |
| K12 | **Plan gating in the API from day one.** Household confirm/dispute/intent/skip are **never** blocked by vendor non-pay. Vendor mutations follow grace then read-only. | Shared book must still close. |
| K13 | **minSdk 24, targetSdk 35, Compose Material 3, Hindi default with in-app English toggle. Vendors open the ledger with the phone's own lock, or a 4-digit app PIN where the phone has none.** | Cheap Androids; stolen-phone blast radius. |
| K14 | **Household collections: platform Razorpay merchant. Vendor payout = **gross** from a **company float** RazorpayX account (topped up), T+1. MDR booked as COGS against that float, not against `payment.amount_paise`. Two P1 identities (never `gross - payouts - MDR = 0`): (1) `sum(POSTED UPI_GATEWAY gross) - sum(payouts_gross) = 0`; (2) `sum(Razorpay settlement net) + sum(MDR reports) - sum(POSTED gross) = 0`. Float: `Δfloat = -payouts_gross + settlement_net + company_topup`. Alert if settlement+float < next batch. ₹0 platform cut. Production `upi_collect` **off until a lawyer writes yes.** App, cash, WhatsApp, bills still ship. **Do not switch to Alternative H** unless later told. Route/linked accounts remains a named alternative, not the plan.** | Owner decision: keep the flag off; do not redesign collect onto sub-merchants. Razorpay settles net. |
| K15 | **Repo at `D:\Coding\Milkis` with two Gradle builds (`android/`, `backend/`), no root composite. CI runs each working-directory separately.** | Android Studio opens `android/` cleanly. Composites were unspecified. |
| K16 | **IDs are UUIDv7 in Room, JSON, and Postgres `UUID`. Not ULID, not `CHAR(26)`.** | Time-sortable, native `uuid` type, Moshi-friendly. Generated on device before UI success. |
| K17 | **Billed-exclusion = `confirm_state` only.** Live states: `PENDING_CONFIRM`, `CONFIRMED`, `AUTO_CONFIRMED`, `DISPUTED`. Non-billed: `VOIDED`, `SUPERSEDED`, `LOCKED` is billed (frozen). No `voided` boolean. No negative `ledger_entry`. At most one live row per `(tenant_id, debtor_id, item_id, service_date)` via partial unique index. | Stops double-count on correction. |
| K18 | **`sync_event` is the pull log.** `tenant.sync_rev` is the max rev. Snapshot then incremental. First-install does not dump unbounded history. | Rev-only scans cannot represent tombstones or page stably. |
| K19 | **`item` is first-class:** `unit_code`, `step_milli`, `always_on_route`, `aliases[]`, `qty_precision`. Parser matches aliases from DB. Seed milk via catalog SQL, not `if (sku=="milk")`. | Kirana must not rewrite route/parser. |
| K20 | **Server is source of truth for money.** Same-user PENDING double-tap = LWW (SUPERSEDE in one TX). Different `recorder_user_id` = `CONFLICT`, not silent LWW. Owner resolves via `POST /entries/{id}/takeover` (`keep=mine` **requires** `qty_milli`; `theirs` ignores it); owner may VOID **any** tenant `PENDING_CONFIRM`. Helper cannot void others. | Helper vs owner on the stairwell must not silently drop a qty, and the owner must have an API to unstick the live unique index. |
| K21 | **DPDP: vendor is fiduciary of household phones they enter; platform is processor of that PII and fiduciary of vendor accounts. Contacts = selected-only, purpose-limited. Tenant delete = 30-day tombstone then hard-delete **PII columns** (phone/name/PAN/bank), not `amount_paise` history. Household in-app export of own ledger. Partition archive is DETACH+GCS; **no DROP in v1**; GCS TTL ≥ 8 years.** | India 2023/2025 + IT Act books retention. Amounts remaining on tombstone UUIDs is void if we DROP the partitions. |
| K22 | **SaaS prices are GST-inclusive (`plan.gst_inclusive=true`, 18%). Entitlement table is ours. Dunning is a dated table, not a word.** | Indian finance asks in week 2. |
| K23 | **Pre-revenue, run free-tier equivalents of the §4 stack (Neon, Upstash, Firebase Phone Auth, Sentry) behind the same adapter boundaries; see §4a. Cutover to §4's Cloud SQL/Memorystore/MSG91/OTel is a config and adapter-implementation swap, not a rewrite.** | Avoid paying for idle infra before there are vendors; avoid a stack that requires a rewrite to graduate. |

---

## Proposed Design

### 1. Product shape

One Play Store listing, one APK, role known from the login:

- If the phone is a **vendor_owner** or **vendor_helper** on a tenant → vendor shell.
- If the phone is a **household member** on one or more tenants → household shell (tenant picker if many).
- If **both** (vendor in the morning, household of another vendor) → last-used shell + persistent role switcher (wired to `GET /v1/me`).
- If neither → **create vendor** (`POST /v1/tenants`, new trial) **or** wait for invite. Empty-state uses `vertical` copy: milk default “आपका दूधवाला आपको जोड़े”.
- An existing **household** user may later tap Settings → “अपना खाता शुरू करें” and `POST /v1/tenants`. That adds an owner membership; it does not delete household ones.

Vendor can operate 100% of the ledger with zero household installs. Household install attaches `user_id` to the pre-created membership; snapshot + pull rebuilds history.

`tenant.vertical` (`milk` \| `kirana`, default `milk`) is a string-resource key for vendor noun / empty states only. No domain branch on it in v1.

### 2. High-level architecture

```mermaid
flowchart LR
  subgraph devices [Android APK]
    V[Vendor / Helper Compose UI]
    H[Household Compose UI]
    Room[(Room + mutation log)]
    WM[WorkManager sync]
    V --> Room
    H --> Room
    Room --> WM
  end

  subgraph gcp [GCP asia-south1]
    API[Spring Boot API Kotlin]
    PG[(PostgreSQL 16)]
    RD[(Redis 7)]
    WA[whatsapp-worker]
    PAY[payments-worker]
    BILL[billing-worker]
    CONF[confirm-worker]
    API --> PG
    API --> RD
    WA --> PG
    PAY --> PG
    BILL --> PG
    CONF --> PG
  end

  FCM[Firebase Cloud Messaging]
  MSG91[MSG91 OTP + SMS]
  META[Meta WhatsApp Cloud API]
  RZP[Razorpay Subs + Links + X Payouts]

  WM -->|JWT + mutations| API
  API --> FCM
  API --> MSG91
  META -->|webhooks| WA
  WA --> META
  RZP -->|collect hooks| PAY
  RZP -->|billing hooks| BILL
  PAY --> RZP
  BILL --> RZP
```

Deployables (same `backend/` Gradle build, different main classes):

| Process | Role |
| --- | --- |
| `api` | Auth, CRUD, sync push/pull/snapshot, plan gates, contacts ingest |
| `whatsapp-worker` | Outbound templates, inbound parse, 24h session replies |
| `payments-worker` | `/hooks/razorpay/collect` only + RazorpayX payouts |
| `billing-worker` | `/hooks/razorpay/billing` only, trial expiry, dunning, entitlements |
| `confirm-worker` | Auto-confirm, dispute-window → `LOCKED`, route materialize, partition/archive |

Local: `infra/docker-compose.yml` runs **Postgres 16 + Redis 7 only**. API + workers on the host via Gradle. No Mailhog, no MinIO.

Observability backend for v1: **GCP Cloud Monitoring + Cloud Trace + Cloud Logging** (OpenTelemetry exporter). Not Grafana Cloud.

### 3. Repo layout

Suggested disk location: **`D:\Coding\Milkis`**.

**Two Gradle builds, no root `settings.gradle.kts`.** CI:

- `.github/workflows/android.yml` → `working-directory: android`
- `.github/workflows/backend.yml` → `working-directory: backend`

```
D:\Coding\Milkis\
  README.md
  docs\
    design.md
    openapi.yaml
    privacy.md                     # static page source for saajhakhata.in/privacy
    runbooks\
      payments.md
      whatsapp.md
      incidents.md
  android\
    settings.gradle.kts
    app\
    core\
      design\
      model\
      data\                        # handwritten Retrofit (not generated in v1)
      sync\
      common\
    feature\
      auth\
      onboarding\
      route\
      ledger\
      catalog\
      payments\
      household\
      settings\
    baselineprofile\
  backend\
    settings.gradle.kts
    gradle\libs.versions.toml
    app-api\
    app-whatsapp\
    app-payments\
    app-billing\
    app-confirm\
    modules\
      domain\
      persist\                     # Spring Data JDBC + Flyway only
      security\
      razorpay\
      whatsapp\
      msg91\
      fcm\
      testfixtures\
    db\migration\
  infra\
    docker-compose.yml             # postgres:16, redis:7
    terraform\
    k6\                            # burst scenarios
  .github\workflows\
```

Android client is **handwritten Retrofit in `core/data`**. OpenAPI is generated from Spring and checked in; we do not generate Kotlin clients in v1 (nullability fights Compose).

### 4. Implementation stack (locked)

| Layer | Choice | Why |
| --- | --- | --- |
| Android UI | Kotlin 2.0, Jetpack Compose, Material 3, Compose Navigation | World-class UI; large type via one scale |
| DI | Hilt | Standard |
| Local DB | Room (SQLite). SQLCipher **not** in v1. Vendor ledger behind the phone lock or an app PIN; tokens in Android Keystore (not done yet: they are in DataStore) | Offline-first; encryption tax deferred |
| Sync jobs | WorkManager (expedited on route screen). Refresh token **single-flight** (`Mutex`) | Survives 6am process death; no concurrent refresh reuse |
| Prefs | DataStore | |
| Network | OkHttp + Retrofit + Moshi | |
| Push | FCM | |
| Backend language | **Kotlin 2.0**, Spring Boot 3.4, JRE 21, virtual threads | Matches K2; not Java sources |
| SQL | PostgreSQL 16, Flyway, **Spring Data JDBC (not JPA, not jOOQ)** | Readable SQL; ledger joins stay explicit |
| Cache / locks | Redis 7 | See key layout §24 |
| Time | `java.time`, `Clock` bean `Asia/Kolkata` | |
| IDs | **UUIDv7** (`UUID` everywhere) | K16 |
| Money | `Long` paise / milli | |
| Observability | OpenTelemetry → **GCP Cloud Monitoring / Trace / Logging** | One vendor with compute |
| Secrets | GCP Secret Manager / local `.env` | |
| Region | **GCP `asia-south1` (Mumbai)** | IST burst |

**Not chosen:** Flutter; Node; Firebase/Supabase as source of truth; Play Billing as primary; Java-source backend; jOOQ.

### 4a. Bootstrap stack (pre-revenue, free-tier)

Section 4 is the **target** stack once there is paying vendor volume. Before that, run on free tiers of the same or drop-in-compatible services so switching later is a config/env change, not a migration. No architecture decision in §4 changes — only which vendor backs each interface during bootstrap.

| Layer | Bootstrap (free) | Why this one | Cutover to §4 target |
| --- | --- | --- | --- |
| Backend hosting | **Cloud Run** (GCP free tier: 2M requests/mo, scales to zero) | Same platform as the target (`asia-south1`), not a different stack — just staying inside its free allotment. `min-instances=0` acceptable pre-launch. | Raise `min-instances` to 2 for the 04:30–09:00 IST burst once real vendor volume exists. No code change. |
| Database | **Neon** (serverless Postgres 16, free tier, branching) | Real Postgres — Flyway migrations, `Spring Data JDBC`, partial unique indexes, and range partitions all run unmodified. Avoid Supabase/Firebase as the database; they are not source-of-truth-compatible with K7/K17/K20. | `pg_dump`/`pg_restore` (or logical replication) to **Cloud SQL** `db-custom-8-32768` when scale numbers (§5) require it. Same engine, same migrations. |
| Cache / locks | **Upstash Redis** (serverless, free tier, pay-per-request) | Matches the low, bursty usage of the route-snapshot/lock pattern (§5) better than an always-on free box. | Swap connection string to **GCP Memorystore** at volume. No code change (still Redis). |
| Auth | **Google sign-in through Firebase** for owners, login links for everyone else (§12) | Free, no SMS, nothing to type | OTP can return through the `OtpSender` interface if a paid SMS route is wanted |
| Monitoring / errors | **Sentry** free tier (~5k events/mo), both Android and backend, plus Cloud Run's built-in free logs/metrics | Catches the payment/webhook edge cases designed against in K6/K7 (timeout-vs-4xx, unposted captures) before users report them, without standing up an observability stack pre-revenue. | Add OpenTelemetry → **GCP Cloud Monitoring/Trace/Logging** (§4) once the p95/SLO metrics in §5 need real dashboards and alerting. Sentry can stay permanently for error tracking — it is not replaced, only supplemented. |
| Version control / CI | **GitHub** (free private repos; free Actions minutes) | Already matches the repo layout in §3 (`android.yml`, `backend.yml` as separate working directories). Nothing to change. | Add paid Actions minutes or GitHub Team only if CI volume or seat count outgrows the free tier. |
| Static frontend (Play Store privacy page) | **Cloudflare Pages** or **GitHub Pages** for `saajhakhata.in/privacy` | Free, static, zero maintenance — this is the one page required in v1 per §"Non-goals" (no web app, but a privacy URL is required). | Only relevant if the future web port (mentioned as later work) is built — that graduates to a real framework, unrelated to the mobile/API stack. |

**Rule for the bootstrap period:** every free-tier swap above sits behind an existing adapter boundary (`OtpSender`, payment worker, notification sender) that the target design already implies via the `whatsapp-worker` / `payments-worker` / `billing-worker` split (§2). No ledger, sync, or domain code should reference a vendor SDK directly — only the worker/adapter layer does. This keeps K2–K22 unchanged regardless of which free or paid service is behind an interface at a given time.

### 5. Scale numbers (design, not hope)

| Quantity | v1 design point | 10k-vendor point (no rewrite) |
| --- | --- | --- |
| Vendors | 1k–3k | 10k |
| Households / vendor | 30–80 typical | avg 50 → **500k households** |
| Items / round | 1–3 | |
| Entries / day | ~150k | **~600k/day** |
| Morning burst | 05:00–08:00 IST | 40% of daily actuals in 60 minutes → **~240k writes/hour ≈ 70/s avg, 400–800/s peak** |
| Sync pull | 05:20 stampede | 10k devices; **Redis route snapshot** (below) |
| WhatsApp outbound | invites + bills + UPI, not 500k daily confirms | **≤ 2 utility templates / household / week** on paid plans |
| WhatsApp inbound | sparse | 5–15% of doors → **25k–75k/day** |
| Payments | month-end clustered | 1–5 per household / month; webhooks **50/s peak** on 1st–5th |
| Storage | | ~220M entry rows/year → monthly RANGE partitions + **DETACH + GCS archive > 24 months, no DROP in v1** |

**Route snapshot (not a clause — a contract):**

- Key: `route:{tenant_id}:{service_date}` → JSON blob of `route_stop_day` for that IST date.
- Built at 04:00 IST by confirm-worker; also on-demand if missing (single-flight lock `lock:route:{tenant_id}:{service_date}`, SET NX EX 30).
- TTL: expire 14:00 IST same day.
- Invalidation: any intent / skip / actual / rate write for that tenant+date **DELs the key** and increments `tenant.sync_rev` (clients pull events; they do not blindly trust a stale snapshot ETag).
- Client: `GET /v1/route/{service_date}` with `If-None-Match: etag`. 304 if match. Route screen uses this; ledger uses `sync_event`.

**Capacity envelope:** Cloud Run API (min instances 2 from 04:30–09:00 IST), PgBouncer in front of Cloud SQL HA. Floor at 10k vendors: **`db-custom-8-32768`** (not 4 vCPU — 800/s writes + 10k pulls + partition indexes). Redis Standard 2 GB.

**Archive:** confirm-worker ensures partitions for rolling **+2 months**. Job `archive_old_partitions` **DETACH + COPY to GCS** for `service_date < IST_today - 24 months`. **Do not DROP in v1.** Detached partitions remain queryable via support restore (attach from GCS dump). GCS object TTL **≥ 8 years** (IT Act books of account). DPDP hard-delete is PII columns only, not `amount_paise` rows. Restore = support-only runbook, not a product API.

**Load test (PR 23b):** k6 in `infra/k6/`: 800 concurrent `POST /v1/sync/push`, 10k `GET /v1/sync/pull`, 10k `GET /v1/route/{today}`. Gate: p95 push ack < 400 ms, p95 pull < 300 ms, error rate < 0.5%.

p95 targets: OTP send < 2 s; mutation ack < 400 ms; webhook-to-ledger < 3 s; inbound WA parse + ack < 2 s.

### 6. Domain model (debtor-first, not MilkApp)

```mermaid
erDiagram
  TENANT ||--o{ MEMBERSHIP : has
  TENANT ||--o{ DEBTOR : has
  TENANT ||--o{ ITEM : has
  TENANT ||--o{ SUBSCRIPTION : has
  TENANT ||--o{ SYNC_EVENT : log
  DEBTOR ||--|| MEMBERSHIP : primary
  DEBTOR ||--o{ DEBTOR_ITEM : rates
  DEBTOR ||--o{ LEDGER_ENTRY : billed
  DEBTOR ||--o{ PAYMENT : paid
  DEBTOR ||--o{ INTENT : wishes
  DEBTOR ||--o{ SKIP_WINDOW : vacations
  DEBTOR ||--o{ STATEMENT : monthly
  ITEM ||--o{ LEDGER_ENTRY : of
  PAYMENT ||--o{ GATEWAY_EVENT : posted_from
  USER ||--o{ MEMBERSHIP : acts_as
  USER ||--o{ AUDIT_EVENT : writes
```

Core nouns:

- **Tenant** — one vendor business. `vertical` for copy only.
- **User** — a phone that has logged in at least once.
- **Membership** — `(phone, tenant_id, role)` unique. `user_id` nullable until install. **`membership.phone` is the only phone used for WhatsApp and OTP match.**
- **Debtor** — household / later kirana walk-in. **No `debtor.phone` column.** `primary_membership_id` (FK to the household membership) is the phone source.
- **Item** — catalog row with `unit_code`, `step_milli`, `always_on_route`, `aliases TEXT[]`, `qty_precision`.
- **DebtorItem** — standing default qty + rate for that party+item.
- **LedgerEntry** — billed source. Non-negative `qty_milli` / `amount_paise`.
- **Intent** — household wish. **Never billed.**
- **SkipWindow** — inclusive IST date range.
- **Payment** — cash or gateway. Open-item on the debtor.
- **Statement** — immutable monthly snapshot. Not required to pay.
- **SyncEvent** — pull log.
- **Balance** is computed.

**Balance definition (published, one exclusion mechanism):**

```
billed_paise = SUM(entry.amount_paise)
               WHERE confirm_state IN
                 ('PENDING_CONFIRM','CONFIRMED','AUTO_CONFIRMED','DISPUTED','LOCKED')

paid_paise   = SUM(payment.amount_paise)
               WHERE status = 'POSTED' AND method IN ('CASH','UPI_GATEWAY','REFUND')
               -- REFUND rows store negative amount_paise
               -- LINK_OPEN / FAILED / VOID_LINK do not affect paid

balance_paise = billed_paise - paid_paise
```

Pending counts toward billed (vendor already delivered). Disputed and locked still count until the owner sets `VOIDED`. UI shows disputed as a yellow chip. `VOIDED` and `SUPERSEDED` are never billed. There is **no** `voided` boolean and **no** negative reversing entry.

### 7. Role model

Source of truth = **mutation × role**. Owner FCM on every helper `PAYMENT_CASH` and every helper-caused `VOIDED`/`SUPERSEDED`. Tenant setting `helper_can_cash` default **true**.

| Mutation / API | owner | helper | household |
| --- | --- | --- | --- |
| `ENTRY_ACTUAL` today / today-1 (before 11:00) | yes | yes | no |
| `ENTRY_ACTUAL` backdated (`[today-31, today-2]`) | yes | **no** | no |
| `ENTRY_ACTUAL` future `today+1` | no (use intent) | no | no |
| Same-user second PENDING actual (double-tap) | LWW SUPERSEDE | LWW SUPERSEDE | — |
| Other-user second actual on same live key | CONFLICT | CONFLICT | — |
| Void/correct **own** `PENDING_CONFIRM` same `service_date` | yes | yes | no |
| Void **any** tenant `PENDING_CONFIRM` (incl. helper's) | yes | **no** | no |
| `ENTRY_TAKEOVER` (`keep=mine\|theirs`) other-recorder CONFLICT | yes | **no** | no |
| Void/correct `CONFIRMED` / `AUTO_CONFIRMED` / `DISPUTED` / `LOCKED` | yes (VOIDED+new) | **no** | no |
| `ENTRY_CONFIRM` / `ENTRY_DISPUTE` | no | no | **own debtor only** (dispute is **per entry_id**, never batch) |
| `ENTRY_RESOLVE` (accept/reject dispute) | yes | **no** | no |
| `INTENT_UPSERT` | no | no | own |
| `SKIP_UPSERT` / `SKIP_DELETE` (household) | no | no | own |
| Skip-on-behalf (vendor records vacation) | yes | yes | — |
| `PAYMENT_CASH` | yes | if `helper_can_cash` | no |
| `COLLECT_LINK` (UPI) | yes | **no** | no (they *pay* the link) |
| Catalog / rates / standing qty `PUT debtor_item` | yes | **no** | no |
| Add/remove household, contacts import | yes | **no** | no |
| Invite/revoke helper, billing, bank/PAN, export CSV | yes | **no** | no |
| Change `route_seq` | yes | **no** | no |
| `GET` own ledger / route | yes | yes (full tenant) | own debtor |

Revoke helper: `membership.status = REVOKED`; access `jti` denylisted in Redis `sess:deny:{jti}` until expiry (15 min). Refresh family revoked. WorkManager’s next call gets 401 → login screen. Denylist is **mandatory**.

No third role in v1. One household phone per debtor. Extra family phones = v1.1.

### 8. Confirm / dispute state machine

```mermaid
stateDiagram-v2
  [*] --> LocalDraft: vendor records on device
  LocalDraft --> PendingConfirm: sync APPLIED
  PendingConfirm --> Confirmed: household tap OR WA confirm
  PendingConfirm --> AutoConfirmed: confirm-worker
  PendingConfirm --> Disputed: household dispute in window
  PendingConfirm --> Superseded: same-user LWW
  PendingConfirm --> Voided: owner/helper correction of pending
  Confirmed --> Disputed: household dispute if dispute_count=0 and now<=dispute_until
  AutoConfirmed --> Disputed: same
  Disputed --> Voided: owner accept
  Disputed --> Confirmed: owner reject (confirmed_via=VENDOR_REJECT)
  Confirmed --> Locked: now>dispute_until
  AutoConfirmed --> Locked: now>dispute_until
  Disputed --> Locked: now>dispute_until unresolved
  Locked --> Voided: owner correction only
  Confirmed --> Voided: owner correction
  AutoConfirmed --> Voided: owner correction
  Voided --> [*]
  Superseded --> [*]
```

`confirm_state` enum (CHECK constraint):  
`PENDING_CONFIRM | CONFIRMED | AUTO_CONFIRMED | DISPUTED | LOCKED | VOIDED | SUPERSEDED`.

**Billed?** Yes for the first five. No for `VOIDED`, `SUPERSEDED`.

Columns on every entry: `auto_confirm_at`, `dispute_until`, `confirmed_via` (`TAP` \| `WA` \| `AUTO` \| `VENDOR_REJECT` \| null), `dispute_count INT DEFAULT 0`, `supersedes_id UUID NULL`, `client_uuid UUID NOT NULL`.

**Published auto-confirm rule:**

> Delivery on service date **D** (IST) is auto-confirmed at **21:00 IST on D+1**, except: if that instant is **already past at insert** (backdated extra / late correction), `auto_confirm_at = now() + 24 hours`. After confirm (manual or auto), the household may dispute **once**: allowed **iff `dispute_count = 0`**; on dispute set `dispute_count = 1`. Vendor reject does **not** reset it. Window ends **21:00 IST on D+7**. After `dispute_until` the line becomes **`LOCKED`**: no household transition. Owner may still correct (VOIDED + new line). Vendor reject of a dispute sets `CONFIRMED` + `confirmed_via=VENDOR_REJECT` and **forbids re-dispute of that `entry_id`**.

Worked example (on-time): actual 2026-10-03 06:12 IST → auto-confirm 2026-10-04 21:00 IST → dispute deadline 2026-10-10 21:00 IST.

Worked example (backdate): owner adds extra dahi on the 12th for the 3rd at 15:00 IST on the 12th. D+1 21:00 is past → `auto_confirm_at = 2026-10-13 15:00 IST`, `dispute_until` still 2026-10-10 21:00 IST **if that is future**, else `dispute_until = auto_confirm_at + 6 days` so the household always has a published window of at least 24h to confirm and 6 days after auto-confirm to dispute. Terms copy uses the timestamps **on the entry**, not a mental D+1.

**Correction path (single mechanism):** set old row `confirm_state=VOIDED` (amount stays on the row for audit, **excluded from billed because VOIDED is not in the IN-list**). Insert a **new** row with new `client_uuid`, `qty_milli >= 0`, `PENDING_CONFIRM`, server-snapshot rate, `supersedes_id = old.id`. **Do not insert a negative reversing line.** Household FCM/WA “line replaced”. Helper cannot correct non-pending.

**Confirm-worker (idempotent):**

- Every 5 min, and a dedicated 21:00 IST run.
- `SELECT id, service_date FROM ledger_entry WHERE confirm_state='PENDING_CONFIRM' AND auto_confirm_at <= now() LIMIT 1000 FOR UPDATE SKIP LOCKED` per batch. Indexes: `ledger_entry_auto_confirm`, `ledger_entry_lock` (§23).
- `UPDATE ledger_entry SET confirm_state='AUTO_CONFIRMED', confirmed_via='AUTO', ... WHERE id=? AND service_date=?` (partition key required). Write `sync_event`. **Do not notify household** (no spam).
- Second query: `SELECT id, service_date … WHERE confirm_state IN ('CONFIRMED','AUTO_CONFIRMED','DISPUTED') AND dispute_until <= now() FOR UPDATE SKIP LOCKED` → `LOCKED`. No extra notify.
- Re-runs are no-ops (state already terminal). Tests at 18:30 UTC, 23:59 IST, 00:01 IST. India has no DST; still pin `Asia/Kolkata`.

### 9. Intent vs actual vs confirm

| Object | Author | When | Billable? | Typical source |
| --- | --- | --- | --- | --- |
| **Standing default** | Owner | Rarely | No | Rate screen. Route convenience only |
| **Intent** | Household | Future round | **No** | App or WA qty |
| **Skip window** | Household or vendor-on-behalf | Date range | No | App or WA `skip 12-18` |
| **Actual (`LedgerEntry`)** | Owner / helper | At the door | **Yes** (pending) | Route UI, offline |
| **Confirm** | Household or auto-confirm | After actual | State change | App, WA, timer |
| **Dispute** | Household | In window, once | Still billed until VOIDED | App or WA `गलत` |

**WhatsApp inbound is intent, not a bill**, except:

**Bare confirm** (`haan` / `ok` / `confirm` / `ठीक` / `yes` / button id `confirm`): confirm **all** `PENDING_CONFIRM` for that debtor with `service_date` in `[IST_today-1, IST_today]`. Multi-item rounds (milk+dahi) confirm together. If none: “कोई पेंडिंग डिलीवरी नहीं”.

**Qty message:** parse item via **DB aliases** (not compiled SKU regex). If a `PENDING_CONFIRM` exists for that debtor+item on `[today-1, today]` **and** `|parsed_qty_milli - entry.qty_milli| ≤ 1` (exact at stored milli precision), confirm **that item only**. Otherwise write **Intent** for the next round. **Never confirm on a slack equal to `step_milli`.** **Never dispute on a qty mismatch** — mismatch is intent, not fight. `step_milli` is the route stepper only (K9). Worked example: actual 1.5 L + inbound `2L` → Δ=500 ≠ confirm; Intent tomorrow (or today if §10 next-round applies).

**Bare dispute** (`galat` / button `dispute`): if **exactly one** in-window disputable entry (`PENDING_CONFIRM`/`CONFIRMED`/`AUTO_CONFIRMED`, `dispute_count=0`, `now <= dispute_until`) on `[today-1, today]`, dispute it. If **several**, session-reply numbered list (“1 दूध 1.5L  2 दही 1”) and wait; **do not pick latest**. Date in the message (`गलत 3/10`) scopes to that `service_date`.

Qty **never** inserts `LedgerEntry`.

### 10. Morning route algorithm

Materialized at **04:00 IST** into `route_stop_day` and Redis `route:{tenant_id}:{service_date}`. Recompute on invalidation (§5).

```
for each debtor in tenant ordered by route_seq, name:
    skips = skip_windows covering D
    for each item in tenant.catalog:
        standing = debtor_item.default_qty_milli or 0
        intent   = latest intent for (debtor, item, D)
        on_route = item.always_on_route OR standing > 0 OR intent exists
        if not on_route: continue
        if skips:
            suggested = 0; flag = SKIP
        else if intent:
            suggested = intent.qty_milli; flag = INTENT   # 0 is valid
        else:
            suggested = standing; flag = DEFAULT
```

**Seed (catalog data, not code):** tenant-create inserts items from `catalog_seed` where `vertical='milk'`:

| sku | unit_code | step_milli | max_qty_milli | always_on_route | aliases | qty_precision |
| --- | --- | --- | --- | --- | --- | --- |
| `milk` | `L` | **500** | 100000 (100 L) | true | `{दूध,doodh,milk,l,ltr,लीटर}` | 1 |
| `dahi` | `pcs` | 1000 | 20000 | false | `{दही,dahi,curd}` | 0 |
| `paneer` | `g` | 50000 | 5000000 (5 kg) | false | `{पनीर,paneer}` | 0 |
| `pouch_extra` | `pcs` | 1000 | 50000 | false | `{पाउच,pouch,extra}` | 0 |

**Milli-units:** 1000 = 1.000 of `unit_code`. Milk 1.5 L → `qty_milli=1500`. Paneer 200 g → `qty_milli=200000` (unit = `g`, 200.000 g). Rate is paise per 1.000 unit: paneer ₹400/kg should be modeled as unit `g` at `rate_paise=40` (₹0.40/g) **or** unit `kg` at `rate_paise=40000` with qty 0.200 kg = `qty_milli=200`. **v1 seed uses `g` for paneer** so WhatsApp `पनीर 200` maps `qty_milli = 200 * 1000 = 200000`. `amountPaise(200000, 40) = 8000` paise = ₹80.00.

Vendor actions: accept suggested / change by `step_milli` / exception actual on SKIP (“तो भी दिया”) / unvisited stays unvisited. Standing is never billed. Zero actual **only** if vendor taps “0 लिया”. Skip doors create no entry by default.

**Next-round for intents (locked, not hidden):**

- If `now < 11:00 IST` AND no **live** actual for `(debtor, item, today)` → intent applies to **today**.
- Else → **tomorrow**, or the next date not fully covered by a skip window.

Route order: owner drags `route_seq`. Helpers cannot reorder.

### 11. Sync protocol (offline actuals)

**IDs:** every local write gets a **UUIDv7** `client_uuid` **before** UI success.

**Client Room:** mirror tables + `sync_mutation(client_uuid PK, type, payload_json, base_row_version, client_ts, status, tries)`.

WorkManager: network-connected, every 15 min + on Sync / reconnect / route pause. Refresh token: process-wide `Mutex`; only one refresh in flight.

#### Mutation types (offline push)

| `type` | Payload (JSON) | `base_row_version` |
| --- | --- | --- |
| `ENTRY_ACTUAL` | `{debtor_id, item_id, service_date, qty_milli, occurred_at}` — **no rate, no amount** | null (create) |
| `SKIP_UPSERT` | `{debtor_id, from_date, to_date}` | null or existing skip version |
| `SKIP_DELETE` | `{skip_id}` | required |
| `INTENT_UPSERT` | `{debtor_id, item_id, service_date, qty_milli}` | null |
| `PAYMENT_CASH` | `{debtor_id, amount_paise, collected_at, note?}` | null |
| `ENTRY_CONFIRM` | `{entry_id}` | required |
| `ENTRY_DISPUTE` | `{entry_id, reason?}` | required |

Online-only (not in mutation log): `COLLECT_LINK`, `ENTRY_RESOLVE`, `ENTRY_CORRECT` (confirmed lines), `ENTRY_TAKEOVER`, catalog, rates, helpers, billing, contacts.

#### Push

`POST /v1/sync/push`

```json
{
  "device_id": "018f...",
  "clock_skew_ms": 1200,
  "mutations": [
    {
      "client_uuid": "018f8b2a-6c3d-7e10-9a11-0123456789ab",
      "type": "ENTRY_ACTUAL",
      "base_row_version": null,
      "client_ts": "2026-10-03T00:42:11.003Z",
      "payload": {
        "debtor_id": "018f...",
        "item_id": "018f...",
        "service_date": "2026-10-03",
        "qty_milli": 1500,
        "occurred_at": "2026-10-03T00:42:10.441Z"
      }
    }
  ]
}
```

**Idempotency (global, unpartitioned):** table `mutation_ack` is the source of truth for **every** mutation type (entries, cash, skip, intent, confirm, dispute, collect). Partitioned `ledger_entry (tenant_id, client_uuid, service_date)` is an extra uniqueness check only.

```sql
CREATE TABLE mutation_ack (
  tenant_id     UUID NOT NULL,
  client_uuid   UUID NOT NULL,
  mutation_type TEXT NOT NULL,
  service_date  DATE NULL,          -- null for cash / confirm / dispute / collect
  payload_hash  TEXT NOT NULL,      -- sha256 of canonical JSON
  result        TEXT NOT NULL,      -- APPLIED | DUPLICATE | CONFLICT | REJECTED
  server_id     UUID NULL,
  created_at    TIMESTAMPTZ NOT NULL,
  PRIMARY KEY (tenant_id, client_uuid)
);
```

**One TX, no silent drops:** `mutation_ack` + domain row(s) + N `sync_event` + `sync_rev` increment(s) commit together or not at all. Never commit an `APPLIED` ack without the domain write; never commit a domain write without the ack (cash has no partitioned unique — a retry would double-POST).

Push handler (same TX):

```sql
INSERT INTO mutation_ack (tenant_id, client_uuid, mutation_type, service_date, payload_hash, result, server_id, created_at)
VALUES (...)
ON CONFLICT (tenant_id, client_uuid)
  DO UPDATE SET client_uuid = mutation_ack.client_uuid  -- no-op so RETURNING is the existing row
RETURNING *;
```

Postgres `ON CONFLICT DO NOTHING RETURNING *` returns **zero rows** on conflict — do not use it. After RETURNING, compare `payload_hash` (and `service_date`) to the incoming mutation:

- mismatch → `REJECTED` / `IDEMPOTENCY_PAYLOAD_MISMATCH`; no domain write.
- match and `server_id IS NOT NULL` → prior committed ack → `DUPLICATE` with that `server_id`; no domain write.
- match and `server_id IS NULL` → this statement inserted the row (new mutation). Write domain row(s) + N `sync_event` + `sync_rev`, then `UPDATE mutation_ack SET result='APPLIED', server_id=?`. If any of those fail, the TX rolls back the ack too.

Survives 24-month partition DETACH. Cash has no `service_date`; still keyed by `client_uuid`.

**Server-authoritative money:** look up `debtor_item.rate_paise` (fallback `item.default_rate_paise`). `amount_paise = amountPaise(qty_milli, rate)`. If the client illegally sends `rate_paise`/`amount_paise` and they differ → `409 RATE_CHANGED` (client refetches snapshot). If they match, ignore the fields.

**`service_date` acceptance:**

| Path | Allowed `service_date` (IST) | Who |
| --- | --- | --- |
| Route `ENTRY_ACTUAL` | `{today}` plus `{today-1}` if `now < 11:00 IST` | owner, helper |
| Owner extra / correction | `[today-31, today]` | owner only |
| Future actual | **422** | — |
| Intent | `[today, today+14]` | household |
| Skip | from ≥ today-1, span ≤ 60 days | household / vendor-on-behalf |

Clock skew > 10 min: still accept; banner; never infer dates from `client_ts`. Auto-confirm timestamps = server IST clock using K8 (including the past-`auto_confirm_at` rewrite).

#### Conflict rules

| Collision | Rule |
| --- | --- |
| Same `(tenant_id, client_uuid, service_date)` replay | `DUPLICATE` |
| Two `ENTRY_ACTUAL`, same live key `(debtor, item, service_date)`, **same** `recorder_user_id`, both would be PENDING | **LWW by server receive time, one TX:** `SELECT … FOR UPDATE` on the live unique key; old row `SUPERSEDED`; insert new live row; both kept. Return `APPLIED` with `superseded_id` |
| Same live key, **different** `recorder_user_id` | **`CONFLICT`**, no insert. Return both payloads + `conflict_rule=OTHER_RECORDER_LIVE` + live `entry_id`. FCM both devices immediately. Owner resolves via `POST /entries/{id}/takeover` (§22). Helper cannot void others. Helper’s optimistic Room row is marked `CONFLICT` and **not billed** locally. **Server still bills the live (first) row until takeover/void.** |
| Incoming actual, live row already `CONFIRMED`/`AUTO_CONFIRMED`/`DISPUTED`/`LOCKED` | `CONFLICT` / `NEEDS_CORRECTION`. Owner-only `ENTRY_CORRECT` online |
| Confirm vs vendor edit, `row_version` mismatch | Confirm wins if it landed first (bare confirm applies to whatever qty is live). Vendor 409. If vendor landed first (still pending): **bare** confirm (no qty) applies to the **new** qty. Qty-bearing confirm (`2L`) uses §9: ` | Δ | ≤ 1` milli confirms; otherwise **Intent**, `confirm_state` unchanged. **Never dispute on qty mismatch.** |
| Skip overlap | Union. Delete = tombstone `SKIP_DELETE` event |
| Intents same `(debtor, item, service_date)` | Last write wins |
| Payments | Append-only. Duplicate cash `client_uuid` → `DUPLICATE`. Never LWW amounts |

Live unique key (Postgres):

```sql
CREATE UNIQUE INDEX ledger_entry_one_live
  ON ledger_entry (tenant_id, debtor_id, item_id, service_date)
  WHERE confirm_state NOT IN ('VOIDED','SUPERSEDED');
```

LWW SUPERSEDE and insert **must be one transaction** so this index holds.

#### Pull = event log

```sql
CREATE TABLE sync_event (
  tenant_id   UUID NOT NULL,
  rev         BIGINT NOT NULL,
  debtor_id   UUID NULL,           -- NULL = tenant-wide (items, tenant settings)
  visibility  TEXT NOT NULL,       -- TENANT or DEBTOR
  op          TEXT NOT NULL,       -- UPSERT_ENTRY, SUPERSEDE_ENTRY, VOID_ENTRY,
                                   -- UPSERT_PAYMENT, UPSERT_SKIP, DELETE_SKIP,
                                   -- UPSERT_INTENT, UPSERT_ITEM, UPSERT_DEBTOR, ...
  row_pk      UUID NOT NULL,
  payload     JSONB NOT NULL,
  created_at  TIMESTAMPTZ NOT NULL,
  PRIMARY KEY (tenant_id, rev)
);
```

**Rev allocation (no lost-update):** for **each** `sync_event` row in the TX:

```sql
UPDATE tenant SET sync_rev = sync_rev + 1 WHERE id = :tenant_id RETURNING sync_rev;
```

Use the returned value as `sync_event.rev`. Row lock on `tenant` serializes concurrent writers; two TXs cannot both insert `rev=6`. One domain TX **may write N consecutive events** (same-user LWW writes `SUPERSEDE_ENTRY` then `UPSERT_ENTRY`; takeover `mine` does the same) and **must include `mutation_ack` in that same TX**. Never reuse a rev; never skip.

**Visibility is a per-op contract** (not a “household-safe payload” hope):

| `op` | `visibility` | `debtor_id` | Household sees? |
| --- | --- | --- | --- |
| `UPSERT_ITEM`, `UPSERT_TENANT_SETTINGS` | `TENANT` | **NULL required** | yes (catalog / shop name) |
| `UPSERT_ENTRY`, `VOID_ENTRY`, `SUPERSEDE_ENTRY` | `DEBTOR` | that debtor | only if `jwt.debtor_id` matches |
| `UPSERT_PAYMENT`, `UPSERT_SKIP`, `DELETE_SKIP`, `UPSERT_INTENT` | `DEBTOR` | that debtor | match |
| `UPSERT_DEBTOR` | `DEBTOR` | that debtor | match (own name/seq only) |

Writer **rejects** (test + CHECK in app) any `visibility='TENANT'` payload whose JSON contains a non-null `debtor_id`. PR 4 IDOR suite includes: household pull of `since_rev=0` must not contain another household’s qty, balance, or name. Helper/owner get all events for the tenant. Household `GET /v1/sync/pull?since_rev=` = `visibility='TENANT' OR (visibility='DEBTOR' AND debtor_id = jwt.debtor_id)`. Page `limit=500` **stable** (ORDER BY rev). Client sends last `rev` received.

**First install / reinstall:** `GET /v1/sync/snapshot` returns current items, memberships, debtors (role-filtered), **62 days** of live+voided entries, open `LINK_OPEN`/`POSTED` payments, active skips/intents, `sync_rev`. Then incremental pull. Uninstall loses unsynced local mutations — banner before wipe.

#### MutationResult

```json
{
  "client_uuid": "018f...",
  "result": "APPLIED",
  "server_id": "018f...",
  "new_row_version": 1,
  "conflict_rule": null,
  "superseded_id": null,
  "ist_service_date": "2026-10-03",
  "confirm_state": "PENDING_CONFIRM",
  "amount_paise": 9000,
  "rate_paise": 6000,
  "error_code": null,
  "message": null
}
```

`result` ∈ `APPLIED | DUPLICATE | CONFLICT | REJECTED`. Push response also includes `server_time`, `ist_today`, `tenant_rev`.

### 12. Auth (Google for owners, links for everyone else)

Nobody types a number or a code.

**Owner:** taps the Google account already on the phone. Firebase gives an ID token, `POST /v1/auth/firebase/verify` checks it and returns our tokens. The user row is keyed by the Firebase uid and has no phone. A new owner confirms the dairy's name, which creates it with `POST /v1/tenants`.

**Home or helper:** the owner taps the share icon on their row and sends a link on WhatsApp from his own number, or shows it as a QR.

1. `POST /v1/links { debtor_id | helper_id }`, owner only → `<public-url>/j#<code>`. The code follows `#`, so it is never in a request or a server log. Only its hash is stored.
2. One use, 7 days. A new link ends the last unused one. The same phone may repeat the call for 10 minutes, in case the first answer was lost.
3. `GET /j` is a small page whose button opens the app. The app's own scanner reads the QR directly.
4. Logged out: `POST /v1/auth/link { code, device_id }` creates the user and the session. Logged in: after a yes, `POST /v1/links/accept { code }` adds the role to that user.
5. `POST /v1/links/cancel`, removing a helper or deleting a customer ends the link and the logins made with it; an access token lives at most 15 minutes longer.

Whoever opens an unused link first gets in. The owner sees how many phones are connected and can stop them all.

**Tokens:** access JWT **15 min**, refresh **30 days** hashed in `device_session`. Claims: `sub`, `phone` (may be missing), `roles: [{tenant_id, role, debtor_id}]` (debtor_id **required** for household role, omitted for vendor roles), `ver`. **No selected `tid` in the token.** Refresh is a hashed jti family: reuse of a rotated refresh → revoke family, 401, log in again. Android: `Mutex` single-flight.

**App lock:** see "App lock" under the Android screens.

**OTP** (`/v1/auth/otp/*`, `OtpSender`) stays on the server and is not used by the app. Never log OTP.

**E.164 normalize (single function, used by contacts, WA and OTP):**

```kotlin
fun normalizeInE164(raw: String): String? {
    val s = raw.lowercase()
        .replace("whatsapp:", "")
        .replace(Regex("[\\s\\-()]"), "")
        .replaceFirst(Regex("^\\+"), "")
    val ten = when {
        s.matches(Regex("^[6-9]\\d{9}$")) -> s
        s.matches(Regex("^91[6-9]\\d{9}$")) -> s.drop(2)
        s.matches(Regex("^0[6-9]\\d{9}$")) -> s.drop(1)
        else -> return null // landlines, 11-digit STD, VOIP junk
    }
    return "+91$ten"
}
```

Meta `from` `9198…` (no plus) normalizes to `+9198…`. Reject anything that does not match `^\+91[6-9]\d{9}$`.

### 13. WhatsApp (Cloud API)

**Ownership:** one platform WABA, one number. Direct Cloud API. BSP only as KYC pipe if Meta refuses direct. **Display name is chosen at WABA apply time** — candidates **साझा खाता** (Devanagari) and **SaajhaKhata** (Latin). Does not block Android or backend. Templates and in-app copy stay bilingual regardless.

**Binding:** inbound `from` → `normalizeInE164` → **`membership.phone` WHERE role='household' AND status='ACTIVE'`**.

- 0 household matches: “यह नंबर किसी खाते से जुड़ा नहीं। अपने {vendor_noun} से निमंत्रण माँगें।”
- 1 household match: use it. **Owner/helper rows are ignored for inbound** (a doodhwala who is also a customer is not forced through a picker at 05:30).
- >1 household match: numbered picker. Persist `wa_binding:{phone}` → `{tenant_id, debtor_id, pending_body, expires_at}` in Redis **24h**. **Replay the original body** after the user replies `1`/`2`. If 24h expires, ask again; do not silently drop the first `2L`.

**Outbound templates** (hi + en_US, Utility):

| Template name | When | Buttons (IDs) |
| --- | --- | --- |
| `invite_household` | Vendor adds phone | Open Play |
| `skip_ack` | Skip recorded | |
| `confirm_request` | After actuals, **only if no FCM token** | `confirm` / `dispute` quick-reply |
| `weekly_summary` | Sunday 19:00 IST, plan-gated | Open ledger |
| `monthly_statement` | 1st 10:00 IST | Pay UPI |
| `bill_upi_link` | Owner “UPI माँगें” | URL = hosted link |
| `payment_received` | Collect row → POSTED | |
| `dispute_received` | To owner | |
| `helper_invite` | Owner adds helper | |
| `trial_expiry` | Dunning table | Pay sub |
| `intent_ack` | Session reply after parse | |

**FCM vs WA confirm_request (no 15-min wait):** if the household has an FCM token, **FCM only**. If not, WA `confirm_request` (plan-gated). Never both. Android delivery receipts are unreliable; we do not wait on them. Max 1 confirm_request per household per `service_date`. Marketing templates forbidden.

**Inbound parser (deterministic, ordered, no LLM):**

**Step 0:** if interactive reply / button payload id is `confirm` or `dispute`, map to `CONFIRM` / `DISPUTE` **before** text rules. Corpus includes button payloads, not only 200 free-form lines.

Normalize text: strip `whatsapp:`, lowercase Latin, keep Devanagari, map `१२`→`12` (needed for parse; **display** still Latin digits). Collapse space. Token dictionary for SKIP/DISPUTE/CONFIRM as before.

Rules:

1. Disambiguation numeric reply while `wa_binding` pending → set binding, **replay** `pending_body` through this list.
2. `DISPUTE` → §9 bare-dispute (all-or-ask, never “latest”).
3. `CONFIRM` → §9 bare-confirm (all pending items).
4. `SKIP` + two days: inclusive window. If both days ≥ today, current month. If `end < start` (`skip 25-2`), `end` is **next month**. If today is the 20th and `skip 12-18`, those days are past → **next month** 12–18. Span cap 60 days.
5. `SKIP` without dates → today if before 11:00 IST and no live actuals; else tomorrow.
6. Qty: scan for `(\d+(?:\.\d+)?)\s*(alias)` and `(alias)\s*(\d+)` against **all item.aliases for that tenant** (longest alias first). Default item if a bare `(\d+(?:\.\d+)?)l` matches the tenant’s `always_on_route` item (seed: milk). Multiple tokens → multiple item actions (confirm-or-intent per §9).
7. Unparsed → help text. `sk_wa_unparsed_total`. After 3 unparsed / 24h, FCM the owner.

Webhook: `X-Hub-Signature-256`, 200 then outbox. Unique `wamid`.

### 14. Payments

**Two money flows, never mixed. Two webhook URLs, never mixed.**

1. **SaaS fee** — Razorpay Subscriptions, UPI Autopay. Worker: `billing-worker`. Path: `POST /hooks/razorpay/billing`.
2. **Household collection** — Razorpay Payment Link. Worker: `payments-worker`. Path: `POST /hooks/razorpay/collect`.

```mermaid
sequenceDiagram
  participant V as Vendor app
  participant API as api
  participant R as Razorpay
  participant H as Household
  participant W as payments-worker
  participant X as RazorpayX
  V->>API: POST /v1/debtors/{id}/collect
  API->>API: COMMIT payment LINK_OPEN (gateway_link_id NULL)
  API->>R: Create Payment Link notes.purpose=household_collect notes.payment_id
  alt create ok
    R-->>API: short_url
    API->>API: UPDATE gateway_link_id, short_url
  else definite 4xx
    API->>R: cancel link if gateway_link_id known
    API->>API: VOID_LINK
  else timeout / 5xx / unknown
    API->>API: leave LINK_OPEN (no second link)
  end
  API-->>V: payment_id, short_url (if ok)
  API->>H: WA/FCM
  H->>R: UPI pay (gross)
  R->>W: payment.captured
  W->>W: verify signature, purpose, UPDATE LINK_OPEN to POSTED
  W->>X: T+1 payout gross (MDR is our COGS)
  W->>H: payment_received
  W->>V: FCM
```

**Collect request/response:**

```json
// POST /v1/debtors/{id}/collect   owner only
{ "amount_paise": 124050, "idempotency_key": "018f..." }

// 201
{ "payment_id": "018f...", "status": "LINK_OPEN", "short_url": "https://rzp.io/...", "amount_paise": 124050 }
```

**Collect lifecycle (commit, then HTTP — never one TX across Razorpay):**

1. Insert + **commit** `payment(id, tenant_id, debtor_id, status=LINK_OPEN, method=UPI_GATEWAY, amount_paise, gateway_link_id=NULL, client_uuid, idempotency_key UNIQUE)`. `id` is our `notes.payment_id`. Replay of the same `idempotency_key` while status is `LINK_OPEN` **returns that row** — never a second Payment Link.
2. HTTP: Razorpay Payment Link create with `notes.purpose=household_collect`, `notes.payment_id`, `notes.tenant_id`, `notes.debtor_id`. Use Razorpay's idempotency header = our `idempotency_key`.
3. On HTTP success: `UPDATE payment SET gateway_link_id=?, short_url=? WHERE id=?`. Return 201 with `short_url`.
4. On **definite 4xx / reject**: if `gateway_link_id` is already known, **cancel the Razorpay link first**, then `VOID_LINK`. Owner may `POST /collect` with a **new** idempotency key.
5. On **timeout / 5xx / unknown**: **leave `LINK_OPEN`**. Do **not** `VOID_LINK`. Do **not** create a second link. Return `202` with the existing `payment_id` and `status=LINK_OPEN` (`short_url` may still be null). Owner retry **must** reuse the same `idempotency_key` (poll/retrieve the Razorpay link, or wait for `payment.captured`). A retrieve job (payments-worker, every 30s for `LINK_OPEN` older than 15s with null `gateway_link_id`) calls Razorpay fetch-by-notes/`idempotency_key`.
6. `amount_paise > 0` required; partial vs balance allowed; overpay allowed (advance, UI “जमा”).

If step 3 never commits (crash after Razorpay success): row stays `LINK_OPEN` with `gateway_link_id` NULL. Household can still pay the live link. Webhook **must still post**. Timeout follows step 5, not step 4 — otherwise a retry mints a second payable link.

**Webhook collect handler (only path that POSTs household money):**

1. Verify Razorpay signature.
2. Persist `gateway_event(gateway='razorpay', gateway_event_id UNIQUE, payload)` `ON CONFLICT DO NOTHING`. If conflict, return 200 (replay).
3. Require `notes.purpose == household_collect` and `notes.payment_id`. Else **drop + alert** `sk_payment_webhook_unknown_purpose` — **do not insert a payment**.
4. `UPDATE payment SET status='POSTED', gateway_payment_id=?, posted_at=now() WHERE id=notes.payment_id AND status IN ('LINK_OPEN','FAILED','VOID_LINK')`. Match **by `notes.payment_id` even if `gateway_link_id` is NULL**. If 0 rows (already POSTED): no-op. `VOID_LINK → POSTED` is a P1 log `sk_payment_void_then_captured` (Razorpay create succeeded after we thought it failed) — still credit; do not drop money. **Never INSERT payment from the webhook.**
5. Unique partial index `payment_gateway_pid ON payment (gateway, gateway_payment_id) WHERE gateway_payment_id IS NOT NULL` so one captured id cannot attach to two rows.
6. Write `sync_event` UPSERT_PAYMENT. Outbox FCM/WA.
7. Ignore `payment.authorized`, `order.paid`, `payment_link.paid` for posting if `payment.captured` already applied (or when they arrive first: store event, do not POSTED until `captured`).
8. `payment.failed` after POSTED: ignore. `payment.failed` on LINK_OPEN: set `FAILED`. Owner may new-collect with a **new** idempotency key (this is a definite gateway fail, unlike HTTP timeout).

**MDR and payout (locked):** household ledger credit = **gross** `amount_paise`. Vendor payout = **gross** from a **company float** RazorpayX account (we top it up). Razorpay settles **net of MDR** into the platform merchant account; those rupees are **not** the payout source. MDR is platform COGS against the float (`sk_mdr_paise_total`), never deducted from `payment.amount_paise`. Do not post net.

**Cash:**

```json
// mutation PAYMENT_CASH or POST /v1/payments
{ "debtor_id": "018f...", "amount_paise": 50000, "collected_at": "2026-10-03T08:01:00+05:30", "note": "गेट पर" }
```

`status=POSTED`, `method=CASH` immediately. Helper if `helper_can_cash`. Owner FCM on helper cash: “सहायक ने ₹500 नकद दर्ज”. Screenshot UI: “स्क्रीनशॉट खाते में जमा नहीं होता”.

**Refunds (owner-only, rare):** new `payment` row `method=REFUND`, `amount_paise` **negative**, `parent_payment_id`. Does not mutate the original POSTED row.

**Payout:** onboarding collects bank + IFSC + PAN + UPI VPA (display). Daily 13:00 IST RazorpayX composite **from the company float account**: `sum(POSTED UPI_GATEWAY amount_paise) - already_paid_out` (gross). Idempotency Redis `payout:{tenant_id}:{date}`.

**Two reconcile identities (both P1, never mixed).** Do **not** use `gross - payouts - MDR = 0` — that equals `-MDR` and will page every non-zero MDR day or tempt net payouts.

```
# 1. Vendor identity — every household rupee reached the vendor
sum(POSTED UPI_GATEWAY gross) - sum(payouts_gross) = 0     → sk_payout_vendor_gap_paise

# 2. PG books — Razorpay settlement + MDR explains POSTED gross
sum(Razorpay settlement net) + sum(MDR reports) - sum(POSTED gross) = 0
                                                           → sk_payout_pg_gap_paise

# Float (informational + shortfall alert, not a zero-identity)
Δfloat = -payouts_gross + settlement_net + company_topup
```

Alert `sk_payout_float_shortfall_paise` if `company_float + settlement_net_pending < next_batch_gross` before firing payouts. Alert captured-not-paid-out > 48h. PAN/bank envelope-encrypted (KMS).

**SaaS webhooks** (`/hooks/razorpay/billing`): `subscription.*` and subscription `payment.captured` update `subscription` / entitlement **only**. If a billing event is accidentally posted to the collect URL (or lacks purpose), drop + alarm. Billing worker has **no code path** that inserts into `payment`.

### 15. Subscription / plan schema and gates

```
plan_code: trial | khata | route
trial: 14 days from tenant.created_at
khata: monthly UPI Autopay
route: yearly (no proration in v1)
```

Prices are **GST-inclusive 18%**. Stored as `plan.price_paise` + `plan.gst_inclusive=true`. **₹299 / month and ₹2,999 / year are placeholders**, not locked business prices — they do not block building; the `plan` table is the source of truth and can change without a schema rewrite. Razorpay invoice URL stored on `subscription.invoice_url`. This is a tax invoice, **not** GST e-invoicing (non-goal).

| Plan | Price (incl. GST, **placeholder**) | Households (add cap) | WhatsApp | UPI collect | Reports |
| --- | --- | --- | --- | --- | --- |
| `trial` | ₹0 / 14d | 40 | Invites + skip ack | **Off** in production until a lawyer writes yes; per-tenant `upi_collect` allowlist for dogfood | 14 days |
| `khata` | ₹299 / month (placeholder) | 80 | Full utility | On **only after** PA written yes | 12 months |
| `route` | ₹2,999 / year (placeholder) | 200 | Full | On **only after** PA written yes | 24 months |

Household **add** cap: `403 PLAN_LIMIT`. Existing households all stay active on downgrade (no “which 80”). Writes that would **add** over cap are blocked. Actuals on existing doors still allowed (vendor-side, if subscription permits writes).

**Gate map:**

| Feature | trial | khata | route | Unpaid after grace |
| --- | --- | --- | --- | --- |
| Vendor `ENTRY_ACTUAL`, cash, collect, catalog, add household | yes (caps) | yes | yes | **blocked** |
| Helper writes | as owner | as owner | as owner | blocked |
| **Household confirm / dispute / intent / skip** | yes | yes | yes | **always yes** |
| Household read ledger | yes | yes | yes | yes |
| WA invite | ≤40 | yes | yes | no |
| WA confirm_request / weekly / monthly | no | yes | yes | no |
| UPI collect links | allowlist only | yes **after** R1 lawyer yes; flag off until then | same | no |
| Helper seats | 1 | 2 | 5 | no |
| CSV export | no | yes | yes | no |

**Dunning (vendor Autopay):**

| When | Action |
| --- | --- |
| Mandate create | UPI Autopay; first debit **AFA**. Subsequent < ₹15,000: no AFA if NPCI allows. Charge at **21:00 IST** (inside NPCI non-peak windows) |
| D+0 period due | Razorpay auto-retry |
| D+1 | FCM + WA `trial_expiry` to owner |
| D+2 | SMS |
| D+3 | Razorpay retry |
| D+7 | treat as halted; `subscription.status=PAST_DUE`, `grace_until = now()+7d`. Vendor writes still allowed during grace |
| grace end | `status=EXPIRED`. Vendor mutations blocked. Household writes still allowed. Data kept |

No proration, no mid-cycle downgrade credit. Upgrade `khata`→`route` is a new Razorpay subscription at period end (v1: cancel+new, no unused-day refund).

Play: Data safety declares Account info + Financial info. Subscription is **B2B SaaS collected outside the app via Razorpay UPI Autopay**; household app is free. **Do not add Play Billing now.** Closed testing / free APK is the v1 path. A lawyer sentence on paid-digital-goods comes later and does **not** block PR 18 Autopay code or closed testing. Dual Play Billing only if Google later forces it.

### 16. Push notifications: FCM vs WhatsApp vs both

| Event | Household has FCM token | Else | Vendor |
| --- | --- | --- | --- |
| Actuals pending confirm | FCM only | WA `confirm_request` if plan | — |
| Auto-confirm / LOCKED | none | none | — |
| Dispute | — | — | FCM + in-app |
| Skip / intent | — | WA ack | FCM digest 05:00 IST |
| UPI link | FCM + in-app | WA | — |
| Payment POSTED | FCM | WA | FCM |
| Helper cash / void | — | — | **FCM always** |
| CONFLICT other-recorder | — | — | FCM both devices |
| Invite | — | WA then SMS | — |

Never both FCM and WA for confirm_request. Token present ⇒ FCM only.

### 17. Contacts import

- `READ_CONTACTS` runtime, only on “घर जोड़ें”. Rationale: “आपके चुने हुए नंबर खाते में जुड़ेंगे। पूरी सूची सर्वर पर नहीं जाती।”
- Search, multi-select; already-on-route disabled.
- Upload **selected** `{name, phones[]}` only. `normalizeInE164`; drop failures; dedupe on `membership.phone`.
- Creates `membership(role=household)` + `debtor.primary_membership_id`. No second phone column.
- Audit `CONTACTS_IMPORT` with **count**, not numbers in logs.
- DPDP purpose limitation: onboarding the route, nothing else.
- Play Data safety: contacts optional, app functionality.

### 18. Multi-language (Hindi + English)

- `values/` + `values-hi/`. Default `hi` if `LocaleList` contains `hi*`. In-app toggle sticks (shared phones).
- Zero hardcoded UI strings. **Latin digits for all money and qty** (`DecimalFormat` with `DecimalFormatSymbols` zero digit `'0'`, **not** Eastern Arabic-Indic, not Devanagari digits). Parser still maps `१२`→`12`. Labels may be Devanagari (`1.5 लीटर`).
- Font: Anek Devanagari, one family for Hindi and English, shipped in the app. Min 16 sp (14 sp only inside table cells), route qty 40 sp or more, CTA 60 dp.
- Default dark 17:00–07:00 IST, and whenever the phone is set to dark.

### 19. Money and rounding

```kotlin
fun amountPaise(qtyMilli: Long, ratePaise: Long, maxQtyMilli: Long = 1_000_000_000L): Long {
    require(qtyMilli >= 0) { "qty" }
    require(ratePaise > 0) { "rate" }
    require(qtyMilli <= maxQtyMilli) { "qty too large" } // default 1e9 milli = 1_000_000 units
    val num = Math.multiplyExact(qtyMilli, ratePaise)
    return (num + 500L) / 1000L // half-up for non-negative
}
```

Per-item override: `item.max_qty_milli` (seed paneer `g` = `5_000_000` → 5 kg; milk `L` = `100_000` → 100 L). Global ceiling 1e9 still applies.

Example: 1.5 L × ₹60/L → `1500 * 6000 = 9_000_000; +500; /1000 = 9000` paise = ₹90.00.

JSON: `"amount_paise": 9000`, `"qty_milli": 1500`. Never `"amount": 90.0`. Server computes both; client display-only.

Rate changes do not rewrite old entries. New actuals snapshot `rate_paise` at record time from `debtor_item`.

Refunds live on **payment** (signed). `ledger_entry.qty_milli` and `amount_paise` are **never negative**. Zero qty actual only via explicit “0 लिया”.

### 20. Timezones

- Instants: `timestamptz`.
- `service_date`, skip dates, statement period: `date` meaning **IST calendar date**.
- “Today’s round” = `LocalDate.now(ZoneId.of("Asia/Kolkata"))`.
- Jobs in IST: 04:00 materialize, 21:00 auto-confirm, 13:00 payouts, 19:00 Sunday weekly, 21:00 Autopay debit.
- No `TIMESTAMP WITHOUT TIME ZONE`.

### 21. Android UX (both roles, day one)

**Look ("bahi"):** the app is the vendor's red ledger. Red cover on top, square ruled paper, a double red line beside the house numbers. Pen blue = written, green with a tick = both sides agree, yellow **only** for a questioned day. Only things you press are round. No cards, no shadows. One main action per screen, undo instead of "are you sure". Colours and type live in `core/design`, shared pieces in `ui/BookUi.kt`.

**Vendor tabs:** फेरा (round) | बही (book) | वसूली (collect) | दुकान (shop: products, sales, reports, contacts, settings).

**Round:** one row = one door, one door open at a time. Its quantity is already filled in: what the home asked for today, otherwise what it usually took in the last 14 days. One tap writes it and the next door opens. "नहीं लिया" writes an explicit zero. Milk left in the can and homes left stay on top.

**Book:** search, balance, most owed first. One home = one month page (`book/MonthBook.kt`), the same page the home sees. The owner can write or correct a day up to 31 days back; a correction is VOIDED + new.

**Household home:** today's line, big. **हाँ, सही है** confirms **all** `PENDING_CONFIRM` on `[today-1, today]` (matches WA bare confirm). **"गलत है" is per line**, never batch. Then the last five days, holidays and orders, and the amount due.

**App lock:** see "App lock" under the Android screens.

**OTP** (`/v1/auth/otp/*`, `OtpSender`) stays on the server and is not used by the app. Never log OTP.

**E.164 normalize (single function, used by contacts, WA and OTP):**

```kotlin
fun normalizeInE164(raw: String): String? {
    val s = raw.lowercase()
        .replace("whatsapp:", "")
        .replace(Regex("[\\s\\-()]"), "")
        .replaceFirst(Regex("^\\+"), "")
    val ten = when {
        s.matches(Regex("^[6-9]\\d{9}$")) -> s
        s.matches(Regex("^91[6-9]\\d{9}$")) -> s.drop(2)
        s.matches(Regex("^0[6-9]\\d{9}$")) -> s.drop(1)
        else -> return null // landlines, 11-digit STD, VOIP junk
    }
    return "+91$ten"
}
```

Meta `from` `9198…` (no plus) normalizes to `+9198…`. Reject anything that does not match `^\+91[6-9]\d{9}$`.

### 13. WhatsApp (Cloud API)

**Ownership:** one platform WABA, one number. Direct Cloud API. BSP only as KYC pipe if Meta refuses direct. **Display name is chosen at WABA apply time** — candidates **साझा खाता** (Devanagari) and **SaajhaKhata** (Latin). Does not block Android or backend. Templates and in-app copy stay bilingual regardless.

**Binding:** inbound `from` → `normalizeInE164` → **`membership.phone` WHERE role='household' AND status='ACTIVE'`**.

- 0 household matches: “यह नंबर किसी खाते से जुड़ा नहीं। अपने {vendor_noun} से निमंत्रण माँगें।”
- 1 household match: use it. **Owner/helper rows are ignored for inbound** (a doodhwala who is also a customer is not forced through a picker at 05:30).
- >1 household match: numbered picker. Persist `wa_binding:{phone}` → `{tenant_id, debtor_id, pending_body, expires_at}` in Redis **24h**. **Replay the original body** after the user replies `1`/`2`. If 24h expires, ask again; do not silently drop the first `2L`.

**Outbound templates** (hi + en_US, Utility):

| Template name | When | Buttons (IDs) |
| --- | --- | --- |
| `invite_household` | Vendor adds phone | Open Play |
| `skip_ack` | Skip recorded | |
| `confirm_request` | After actuals, **only if no FCM token** | `confirm` / `dispute` quick-reply |
| `weekly_summary` | Sunday 19:00 IST, plan-gated | Open ledger |
| `monthly_statement` | 1st 10:00 IST | Pay UPI |
| `bill_upi_link` | Owner “UPI माँगें” | URL = hosted link |
| `payment_received` | Collect row → POSTED | |
| `dispute_received` | To owner | |
| `helper_invite` | Owner adds helper | |
| `trial_expiry` | Dunning table | Pay sub |
| `intent_ack` | Session reply after parse | |

**FCM vs WA confirm_request (no 15-min wait):** if the household has an FCM token, **FCM only**. If not, WA `confirm_request` (plan-gated). Never both. Android delivery receipts are unreliable; we do not wait on them. Max 1 confirm_request per household per `service_date`. Marketing templates forbidden.

**Inbound parser (deterministic, ordered, no LLM):**

**Step 0:** if interactive reply / button payload id is `confirm` or `dispute`, map to `CONFIRM` / `DISPUTE` **before** text rules. Corpus includes button payloads, not only 200 free-form lines.

Normalize text: strip `whatsapp:`, lowercase Latin, keep Devanagari, map `१२`→`12` (needed for parse; **display** still Latin digits). Collapse space. Token dictionary for SKIP/DISPUTE/CONFIRM as before.

Rules:

1. Disambiguation numeric reply while `wa_binding` pending → set binding, **replay** `pending_body` through this list.
2. `DISPUTE` → §9 bare-dispute (all-or-ask, never “latest”).
3. `CONFIRM` → §9 bare-confirm (all pending items).
4. `SKIP` + two days: inclusive window. If both days ≥ today, current month. If `end < start` (`skip 25-2`), `end` is **next month**. If today is the 20th and `skip 12-18`, those days are past → **next month** 12–18. Span cap 60 days.
5. `SKIP` without dates → today if before 11:00 IST and no live actuals; else tomorrow.
6. Qty: scan for `(\d+(?:\.\d+)?)\s*(alias)` and `(alias)\s*(\d+)` against **all item.aliases for that tenant** (longest alias first). Default item if a bare `(\d+(?:\.\d+)?)l` matches the tenant’s `always_on_route` item (seed: milk). Multiple tokens → multiple item actions (confirm-or-intent per §9).
7. Unparsed → help text. `sk_wa_unparsed_total`. After 3 unparsed / 24h, FCM the owner.

Webhook: `X-Hub-Signature-256`, 200 then outbox. Unique `wamid`.

### 14. Payments

**Two money flows, never mixed. Two webhook URLs, never mixed.**

1. **SaaS fee** — Razorpay Subscriptions, UPI Autopay. Worker: `billing-worker`. Path: `POST /hooks/razorpay/billing`.
2. **Household collection** — Razorpay Payment Link. Worker: `payments-worker`. Path: `POST /hooks/razorpay/collect`.

```mermaid
sequenceDiagram
  participant V as Vendor app
  participant API as api
  participant R as Razorpay
  participant H as Household
  participant W as payments-worker
  participant X as RazorpayX
  V->>API: POST /v1/debtors/{id}/collect
  API->>API: COMMIT payment LINK_OPEN (gateway_link_id NULL)
  API->>R: Create Payment Link notes.purpose=household_collect notes.payment_id
  alt create ok
    R-->>API: short_url
    API->>API: UPDATE gateway_link_id, short_url
  else definite 4xx
    API->>R: cancel link if gateway_link_id known
    API->>API: VOID_LINK
  else timeout / 5xx / unknown
    API->>API: leave LINK_OPEN (no second link)
  end
  API-->>V: payment_id, short_url (if ok)
  API->>H: WA/FCM
  H->>R: UPI pay (gross)
  R->>W: payment.captured
  W->>W: verify signature, purpose, UPDATE LINK_OPEN to POSTED
  W->>X: T+1 payout gross (MDR is our COGS)
  W->>H: payment_received
  W->>V: FCM
```

**Collect request/response:**

```json
// POST /v1/debtors/{id}/collect   owner only
{ "amount_paise": 124050, "idempotency_key": "018f..." }

// 201
{ "payment_id": "018f...", "status": "LINK_OPEN", "short_url": "https://rzp.io/...", "amount_paise": 124050 }
```

**Collect lifecycle (commit, then HTTP — never one TX across Razorpay):**

1. Insert + **commit** `payment(id, tenant_id, debtor_id, status=LINK_OPEN, method=UPI_GATEWAY, amount_paise, gateway_link_id=NULL, client_uuid, idempotency_key UNIQUE)`. `id` is our `notes.payment_id`. Replay of the same `idempotency_key` while status is `LINK_OPEN` **returns that row** — never a second Payment Link.
2. HTTP: Razorpay Payment Link create with `notes.purpose=household_collect`, `notes.payment_id`, `notes.tenant_id`, `notes.debtor_id`. Use Razorpay's idempotency header = our `idempotency_key`.
3. On HTTP success: `UPDATE payment SET gateway_link_id=?, short_url=? WHERE id=?`. Return 201 with `short_url`.
4. On **definite 4xx / reject**: if `gateway_link_id` is already known, **cancel the Razorpay link first**, then `VOID_LINK`. Owner may `POST /collect` with a **new** idempotency key.
5. On **timeout / 5xx / unknown**: **leave `LINK_OPEN`**. Do **not** `VOID_LINK`. Do **not** create a second link. Return `202` with the existing `payment_id` and `status=LINK_OPEN` (`short_url` may still be null). Owner retry **must** reuse the same `idempotency_key` (poll/retrieve the Razorpay link, or wait for `payment.captured`). A retrieve job (payments-worker, every 30s for `LINK_OPEN` older than 15s with null `gateway_link_id`) calls Razorpay fetch-by-notes/`idempotency_key`.
6. `amount_paise > 0` required; partial vs balance allowed; overpay allowed (advance, UI “जमा”).

If step 3 never commits (crash after Razorpay success): row stays `LINK_OPEN` with `gateway_link_id` NULL. Household can still pay the live link. Webhook **must still post**. Timeout follows step 5, not step 4 — otherwise a retry mints a second payable link.

**Webhook collect handler (only path that POSTs household money):**

1. Verify Razorpay signature.
2. Persist `gateway_event(gateway='razorpay', gateway_event_id UNIQUE, payload)` `ON CONFLICT DO NOTHING`. If conflict, return 200 (replay).
3. Require `notes.purpose == household_collect` and `notes.payment_id`. Else **drop + alert** `sk_payment_webhook_unknown_purpose` — **do not insert a payment**.
4. `UPDATE payment SET status='POSTED', gateway_payment_id=?, posted_at=now() WHERE id=notes.payment_id AND status IN ('LINK_OPEN','FAILED','VOID_LINK')`. Match **by `notes.payment_id` even if `gateway_link_id` is NULL**. If 0 rows (already POSTED): no-op. `VOID_LINK → POSTED` is a P1 log `sk_payment_void_then_captured` (Razorpay create succeeded after we thought it failed) — still credit; do not drop money. **Never INSERT payment from the webhook.**
5. Unique partial index `payment_gateway_pid ON payment (gateway, gateway_payment_id) WHERE gateway_payment_id IS NOT NULL` so one captured id cannot attach to two rows.
6. Write `sync_event` UPSERT_PAYMENT. Outbox FCM/WA.
7. Ignore `payment.authorized`, `order.paid`, `payment_link.paid` for posting if `payment.captured` already applied (or when they arrive first: store event, do not POSTED until `captured`).
8. `payment.failed` after POSTED: ignore. `payment.failed` on LINK_OPEN: set `FAILED`. Owner may new-collect with a **new** idempotency key (this is a definite gateway fail, unlike HTTP timeout).

**MDR and payout (locked):** household ledger credit = **gross** `amount_paise`. Vendor payout = **gross** from a **company float** RazorpayX account (we top it up). Razorpay settles **net of MDR** into the platform merchant account; those rupees are **not** the payout source. MDR is platform COGS against the float (`sk_mdr_paise_total`), never deducted from `payment.amount_paise`. Do not post net.

**Cash:**

```json
// mutation PAYMENT_CASH or POST /v1/payments
{ "debtor_id": "018f...", "amount_paise": 50000, "collected_at": "2026-10-03T08:01:00+05:30", "note": "गेट पर" }
```

`status=POSTED`, `method=CASH` immediately. Helper if `helper_can_cash`. Owner FCM on helper cash: “सहायक ने ₹500 नकद दर्ज”. Screenshot UI: “स्क्रीनशॉट खाते में जमा नहीं होता”.

**Refunds (owner-only, rare):** new `payment` row `method=REFUND`, `amount_paise` **negative**, `parent_payment_id`. Does not mutate the original POSTED row.

**Payout:** onboarding collects bank + IFSC + PAN + UPI VPA (display). Daily 13:00 IST RazorpayX composite **from the company float account**: `sum(POSTED UPI_GATEWAY amount_paise) - already_paid_out` (gross). Idempotency Redis `payout:{tenant_id}:{date}`.

**Two reconcile identities (both P1, never mixed).** Do **not** use `gross - payouts - MDR = 0` — that equals `-MDR` and will page every non-zero MDR day or tempt net payouts.

```
# 1. Vendor identity — every household rupee reached the vendor
sum(POSTED UPI_GATEWAY gross) - sum(payouts_gross) = 0     → sk_payout_vendor_gap_paise

# 2. PG books — Razorpay settlement + MDR explains POSTED gross
sum(Razorpay settlement net) + sum(MDR reports) - sum(POSTED gross) = 0
                                                           → sk_payout_pg_gap_paise

# Float (informational + shortfall alert, not a zero-identity)
Δfloat = -payouts_gross + settlement_net + company_topup
```

Alert `sk_payout_float_shortfall_paise` if `company_float + settlement_net_pending < next_batch_gross` before firing payouts. Alert captured-not-paid-out > 48h. PAN/bank envelope-encrypted (KMS).

**SaaS webhooks** (`/hooks/razorpay/billing`): `subscription.*` and subscription `payment.captured` update `subscription` / entitlement **only**. If a billing event is accidentally posted to the collect URL (or lacks purpose), drop + alarm. Billing worker has **no code path** that inserts into `payment`.

### 15. Subscription / plan schema and gates

```
plan_code: trial | khata | route
trial: 14 days from tenant.created_at
khata: monthly UPI Autopay
route: yearly (no proration in v1)
```

Prices are **GST-inclusive 18%**. Stored as `plan.price_paise` + `plan.gst_inclusive=true`. **₹299 / month and ₹2,999 / year are placeholders**, not locked business prices — they do not block building; the `plan` table is the source of truth and can change without a schema rewrite. Razorpay invoice URL stored on `subscription.invoice_url`. This is a tax invoice, **not** GST e-invoicing (non-goal).

| Plan | Price (incl. GST, **placeholder**) | Households (add cap) | WhatsApp | UPI collect | Reports |
| --- | --- | --- | --- | --- | --- |
| `trial` | ₹0 / 14d | 40 | Invites + skip ack | **Off** in production until a lawyer writes yes; per-tenant `upi_collect` allowlist for dogfood | 14 days |
| `khata` | ₹299 / month (placeholder) | 80 | Full utility | On **only after** PA written yes | 12 months |
| `route` | ₹2,999 / year (placeholder) | 200 | Full | On **only after** PA written yes | 24 months |

Household **add** cap: `403 PLAN_LIMIT`. Existing households all stay active on downgrade (no “which 80”). Writes that would **add** over cap are blocked. Actuals on existing doors still allowed (vendor-side, if subscription permits writes).

**Gate map:**

| Feature | trial | khata | route | Unpaid after grace |
| --- | --- | --- | --- | --- |
| Vendor `ENTRY_ACTUAL`, cash, collect, catalog, add household | yes (caps) | yes | yes | **blocked** |
| Helper writes | as owner | as owner | as owner | blocked |
| **Household confirm / dispute / intent / skip** | yes | yes | yes | **always yes** |
| Household read ledger | yes | yes | yes | yes |
| WA invite | ≤40 | yes | yes | no |
| WA confirm_request / weekly / monthly | no | yes | yes | no |
| UPI collect links | allowlist only | yes **after** R1 lawyer yes; flag off until then | same | no |
| Helper seats | 1 | 2 | 5 | no |
| CSV export | no | yes | yes | no |

**Dunning (vendor Autopay):**

| When | Action |
| --- | --- |
| Mandate create | UPI Autopay; first debit **AFA**. Subsequent < ₹15,000: no AFA if NPCI allows. Charge at **21:00 IST** (inside NPCI non-peak windows) |
| D+0 period due | Razorpay auto-retry |
| D+1 | FCM + WA `trial_expiry` to owner |
| D+2 | SMS |
| D+3 | Razorpay retry |
| D+7 | treat as halted; `subscription.status=PAST_DUE`, `grace_until = now()+7d`. Vendor writes still allowed during grace |
| grace end | `status=EXPIRED`. Vendor mutations blocked. Household writes still allowed. Data kept |

No proration, no mid-cycle downgrade credit. Upgrade `khata`→`route` is a new Razorpay subscription at period end (v1: cancel+new, no unused-day refund).

Play: Data safety declares Account info + Financial info. Subscription is **B2B SaaS collected outside the app via Razorpay UPI Autopay**; household app is free. **Do not add Play Billing now.** Closed testing / free APK is the v1 path. A lawyer sentence on paid-digital-goods comes later and does **not** block PR 18 Autopay code or closed testing. Dual Play Billing only if Google later forces it.

### 16. Push notifications: FCM vs WhatsApp vs both

| Event | Household has FCM token | Else | Vendor |
| --- | --- | --- | --- |
| Actuals pending confirm | FCM only | WA `confirm_request` if plan | — |
| Auto-confirm / LOCKED | none | none | — |
| Dispute | — | — | FCM + in-app |
| Skip / intent | — | WA ack | FCM digest 05:00 IST |
| UPI link | FCM + in-app | WA | — |
| Payment POSTED | FCM | WA | FCM |
| Helper cash / void | — | — | **FCM always** |
| CONFLICT other-recorder | — | — | FCM both devices |
| Invite | — | WA then SMS | — |

Never both FCM and WA for confirm_request. Token present ⇒ FCM only.

### 17. Contacts import

- `READ_CONTACTS` runtime, only on “घर जोड़ें”. Rationale: “आपके चुने हुए नंबर खाते में जुड़ेंगे। पूरी सूची सर्वर पर नहीं जाती।”
- Search, multi-select; already-on-route disabled.
- Upload **selected** `{name, phones[]}` only. `normalizeInE164`; drop failures; dedupe on `membership.phone`.
- Creates `membership(role=household)` + `debtor.primary_membership_id`. No second phone column.
- Audit `CONTACTS_IMPORT` with **count**, not numbers in logs.
- DPDP purpose limitation: onboarding the route, nothing else.
- Play Data safety: contacts optional, app functionality.

### 18. Multi-language (Hindi + English)

- `values/` + `values-hi/`. Default `hi` if `LocaleList` contains `hi*`. In-app toggle sticks (shared phones).
- Zero hardcoded UI strings. **Latin digits for all money and qty** (`DecimalFormat` with `DecimalFormatSymbols` zero digit `'0'`, **not** Eastern Arabic-Indic, not Devanagari digits). Parser still maps `१२`→`12`. Labels may be Devanagari (`1.5 लीटर`).
- Font: Anek Devanagari, one family for Hindi and English, shipped in the app. Min 16 sp (14 sp only inside table cells), route qty 40 sp or more, CTA 60 dp.
- Default dark 17:00–07:00 IST, and whenever the phone is set to dark.

### 19. Money and rounding

```kotlin
fun amountPaise(qtyMilli: Long, ratePaise: Long, maxQtyMilli: Long = 1_000_000_000L): Long {
    require(qtyMilli >= 0) { "qty" }
    require(ratePaise > 0) { "rate" }
    require(qtyMilli <= maxQtyMilli) { "qty too large" } // default 1e9 milli = 1_000_000 units
    val num = Math.multiplyExact(qtyMilli, ratePaise)
    return (num + 500L) / 1000L // half-up for non-negative
}
```

Per-item override: `item.max_qty_milli` (seed paneer `g` = `5_000_000` → 5 kg; milk `L` = `100_000` → 100 L). Global ceiling 1e9 still applies.

Example: 1.5 L × ₹60/L → `1500 * 6000 = 9_000_000; +500; /1000 = 9000` paise = ₹90.00.

JSON: `"amount_paise": 9000`, `"qty_milli": 1500`. Never `"amount": 90.0`. Server computes both; client display-only.

Rate changes do not rewrite old entries. New actuals snapshot `rate_paise` at record time from `debtor_item`.

Refunds live on **payment** (signed). `ledger_entry.qty_milli` and `amount_paise` are **never negative**. Zero qty actual only via explicit “0 लिया”.

### 20. Timezones

- Instants: `timestamptz`.
- `service_date`, skip dates, statement period: `date` meaning **IST calendar date**.
- “Today’s round” = `LocalDate.now(ZoneId.of("Asia/Kolkata"))`.
- Jobs in IST: 04:00 materialize, 21:00 auto-confirm, 13:00 payouts, 19:00 Sunday weekly, 21:00 Autopay debit.
- No `TIMESTAMP WITHOUT TIME ZONE`.

### 21. Android UX (both roles, day one)

**Vendor home (route):** one row = one door. Large name, stepper in `item.step_milli`, “दर्ज”. SKIP section collapsed. Bottom: Route | Khata | Collect | Settings. Sync icon + last-ok time.

**Vendor khata:** search, running balance, month grid. **Add extra to a past day (owner)** uses §11 backdate window and VOIDED+new if a live line exists.

**Household home:** आज card lists each pending/in-window line. Giant **हाँ** confirms **all** `PENDING_CONFIRM` on `[today-1, today]` (matches WA bare confirm). **गलत is per-line** (one row, one button). If `count > 1` and they somehow hit a leftover bulk control, open a chooser — **never batch-dispute**. Matches WA §9 (picker if several). Month total, skip calendar, UPI button if `LINK_OPEN`.

**App lock:** vendors open the app with the phone's fingerprint or lock, asked again after 10 minutes away. Where `KeyguardManager.isDeviceSecure == false` they choose a 4-digit PIN instead: salted PBKDF2 hash, and a growing wait after every fifth wrong try. "Forgot PIN" logs out. Anyone holding a phone with no lock can also use its Google account, so the PIN stops a glance, not a thief. Homes see only their own bill and are not asked. Logging out asks first and says how to come back.

### 22. API surface

All `/v1`, JSON, `Authorization: Bearer`.

**Tenant selection:** `X-Tenant-Id` **required** on every `/v1/**` except `/auth/**`, `GET /me`, `POST /tenants`. API **403** unless that UUID is in `jwt.roles[].tenant_id`. Household handlers additionally bind `debtor_id = roles[i].debtor_id` for that tenant and **ignore** body `debtor_id` if it differs. Webhooks have no JWT; `tenant_id` comes from **signed** Razorpay notes or the stored `payment`/`subscription` row, never a query param.

Representative paths:

| Method | Path | Body / notes |
| --- | --- | --- |
| POST | `/auth/firebase/verify` | `{id_token, device_id}` |
| POST | `/auth/link` | `{code, device_id}` |
| POST | `/links`, `/links/cancel` | `{debtor_id}` or `{helper_id}`, owner only |
| POST | `/links/accept` | `{code}` |
| POST | `/auth/otp/start` | `{phone, device_id, play_integrity_token}`, not used by the app |
| POST | `/auth/otp/verify` | `{phone, otp, device_id}` |
| POST | `/auth/refresh` | `{refresh_token, device_id}` |
| POST | `/tenants` | `{display_name, city, locale, vertical?}` |
| GET | `/me` | memberships + last_tenant_id |
| POST | `/sync/push` | §11 |
| GET | `/sync/pull?since_rev=` | §11 |
| GET | `/sync/snapshot` | 62-day snapshot |
| GET | `/route/{service_date}` | ETag snapshot |
| GET/POST | `/items` | catalog |
| POST | `/debtors` | `{name, phone}` |
| POST | `/debtors/import-contacts` | `{contacts:[{name,phones[]}]}` |
| PATCH | `/debtors/{id}/route-seq` | `{route_seq}` |
| PUT | `/debtors/{id}/items/{itemId}` | `{rate_paise, default_qty_milli}` |
| POST | `/entries/{id}/confirm` | `{ }` household |
| POST | `/entries/{id}/dispute` | `{ "reason": "qty" }` |
| POST | `/entries/{id}/resolve` | `{ "action": "accept" \| "reject" }` owner; accept ⇒ VOIDED; reject ⇒ CONFIRMED + no re-dispute |
| POST | `/entries/{id}/correct` | `{ "qty_milli": 1000 }` owner; VOIDED+new |
| POST | `/entries/{id}/takeover` | `{ "keep": "mine" \| "theirs", "qty_milli": <required if mine> }` **owner only**. Resolves `OTHER_RECORDER_LIVE`. `keep=mine` **requires** `qty_milli` (422 if missing or `< 0`); server does **not** store the owner's CONFLICT qty. Client sends qty from the CONFLICT response / local mutation. Same TX: SUPERSEDE live row + insert owner actual at that qty. `keep=theirs` **ignores** `qty_milli`; drop the owner's pending local mutation; live helper/other row stays billed. Helper 403. |
| POST | `/debtors/{id}/collect` | `{amount_paise, idempotency_key}` |
| POST | `/payments` | cash (or via sync) |
| GET | `/debtors/{id}/ledger` | |
| GET | `/reports/month?ym=2026-10` | plan-gated |
| POST | `/helpers` | `{phone, name}` |
| DELETE | `/devices/{device_id}` | remote logout |

Webhooks:

- `POST /hooks/whatsapp`
- `POST /hooks/razorpay/collect`
- `POST /hooks/razorpay/billing`

**Statement vs live:** monthly WA sends the **statement snapshot** generated at job time (immutable). Footer: “बाद में सुधार होने पर बकाया बदल सकता है। अभी बकाया ऐप में देखें.” UPI collect amount always uses **live** `balance_paise`, never the snapshot.

### 23. Data model (SQL sketch)

```sql
CREATE TABLE ledger_entry (
  id                UUID NOT NULL,          -- UUIDv7
  tenant_id         UUID NOT NULL,
  debtor_id         UUID NOT NULL,
  item_id           UUID NOT NULL,
  service_date      DATE NOT NULL,          -- IST calendar date
  qty_milli         BIGINT NOT NULL CHECK (qty_milli >= 0 AND qty_milli <= 1000000000),
  rate_paise        BIGINT NOT NULL CHECK (rate_paise > 0),
  amount_paise      BIGINT NOT NULL CHECK (amount_paise >= 0),
  confirm_state     TEXT NOT NULL CHECK (confirm_state IN (
                      'PENDING_CONFIRM','CONFIRMED','AUTO_CONFIRMED',
                      'DISPUTED','LOCKED','VOIDED','SUPERSEDED')),
  auto_confirm_at   TIMESTAMPTZ NOT NULL,
  dispute_until     TIMESTAMPTZ NOT NULL,
  confirmed_via     TEXT,
  dispute_count     INT NOT NULL DEFAULT 0,
  supersedes_id     UUID,
  recorder_user_id  UUID NOT NULL,
  recorder_role     TEXT NOT NULL,
  client_uuid       UUID NOT NULL,
  row_version       INT NOT NULL DEFAULT 1,
  created_at        TIMESTAMPTZ NOT NULL,
  updated_at        TIMESTAMPTZ NOT NULL,
  PRIMARY KEY (id, service_date)
) PARTITION BY RANGE (service_date);

CREATE UNIQUE INDEX ledger_entry_idempotency
  ON ledger_entry (tenant_id, client_uuid, service_date);

CREATE UNIQUE INDEX ledger_entry_one_live
  ON ledger_entry (tenant_id, debtor_id, item_id, service_date)
  WHERE confirm_state NOT IN ('VOIDED','SUPERSEDED');

CREATE INDEX ledger_entry_auto_confirm
  ON ledger_entry (auto_confirm_at)
  WHERE confirm_state = 'PENDING_CONFIRM';

CREATE INDEX ledger_entry_lock
  ON ledger_entry (dispute_until)
  WHERE confirm_state IN ('CONFIRMED','AUTO_CONFIRMED','DISPUTED');

CREATE INDEX ledger_entry_debtor_day
  ON ledger_entry (tenant_id, debtor_id, service_date);
```

Global idempotency (unpartitioned; K7):

```sql
CREATE TABLE mutation_ack (
  tenant_id     UUID NOT NULL,
  client_uuid   UUID NOT NULL,
  mutation_type TEXT NOT NULL,
  service_date  DATE,
  payload_hash  TEXT NOT NULL,
  result        TEXT NOT NULL,
  server_id     UUID,
  created_at    TIMESTAMPTZ NOT NULL,
  PRIMARY KEY (tenant_id, client_uuid)
);
```

`item` includes `unit_code TEXT`, `step_milli BIGINT`, `max_qty_milli BIGINT NOT NULL DEFAULT 1000000000`, `always_on_route BOOLEAN`, `aliases TEXT[]`, `qty_precision INT`, `default_rate_paise BIGINT`.

`debtor` has `primary_membership_id UUID NOT NULL` — **no phone column**.

`payment.status` CHECK: `LINK_OPEN | FAILED | POSTED | VOID_LINK`; `method` CHECK: `CASH | UPI_GATEWAY | REFUND`; `amount_paise` positive except `REFUND`. Unique `payment (gateway, gateway_payment_id) WHERE gateway_payment_id IS NOT NULL`. Unique `payment (tenant_id, idempotency_key)` on collect rows.

Also: `app_user`, `tenant` (`vertical`, `sync_rev`, `helper_can_cash`, flags), `membership` (unique phone+tenant+role), `debtor_item`, `intent`, `skip_window`, `gateway_event`, `statement`, `subscription`, `plan`, `audit_event`, `device_session`, `outbox`, `payout_batch`, `sync_event` (§11), `mutation_ack` (§11), `route_stop_day`, `tenant_flag`.

Flyway forward-only. confirm-worker: +2 month partitions; archive DETACH+GCS, **no DROP in v1**.

### 24. Security & Privacy

| Threat | Severity | Mitigation |
| --- | --- | --- |
| Cross-tenant IDOR | **Critical** | `X-Tenant-Id` must be in `roles[]`; every repository method takes non-optional `TenantId` first; household `debtor_id` from JWT not body. PR 4 **must** ship tests: foreign debtor_id, foreign entry_id, helper `/billing`, household `/debtors`, missing header, header for a tenant the user left, **household `sync/pull` `TENANT` events must not contain `debtor_id` or another household's qty/balance**, writer rejects `visibility=TENANT` with a debtor in payload |
| OTP brute / SMS pumping | **High** | Integrity on unknown devices at first start; Redis limits; E.164 mobile-only; MSG91 DLT |
| WhatsApp spoofing | **High** | Signed Cloud API webhooks only; bind `membership.phone` |
| Helper cash pocketing | **High** | Owner FCM every helper cash; `helper_can_cash`; daily digest; cannot UPI-collect |
| Webhook replay / purpose mix-up | **Critical** | Split URLs; `notes.purpose`; `gateway_event` unique; billing cannot write `payment` |
| Payment mis-attribution | **Critical** | Match `notes.payment_id` even if `gateway_link_id` is null; status IN (`LINK_OPEN`,`FAILED`,`VOID_LINK`); unique captured `gateway_payment_id`; never match amount+phone |
| Stolen vendor phone | **Med** | Phone lock or app PIN; 15 min JWT; remote session revoke; PAN/bank not cached on device |
| Contacts exfil | **Med** | Selected-only; purpose limitation |
| Invite spam | **High** | Plan caps; daily invite cap; no marketing templates |
| Refresh reuse (WorkManager) | **Med** | Server family revoke; client Mutex |

**Redis key layout:**

| Key | TTL | Purpose |
| --- | --- | --- |
| `otp:{e164}` | 10 min | hashed OTP |
| `otp:rl:phone:{e164}` | 1 h | send count |
| `otp:rl:device:{id}` | 1 h | |
| `otp:rl:ip:{ip}` | 1 h | |
| `sess:deny:{jti}` | 15 min | access denylist |
| `wa:disambig:{e164}` | 24 h | picker + pending_body |
| `idem:rzp:{event_id}` | 7 d | extra webhook lock |
| `payout:{tenant_id}:{date}` | 3 d | payout lock |
| `lock:route:{tenant_id}:{date}` | 30 s | snapshot stampede |
| `route:{tenant_id}:{date}` | until 14:00 IST | snapshot JSON |

**Webhooks:** tenant only from signed payload / stored row.

**DPDP (K21):** Vendor is data fiduciary of household names/phones they enter; SaajhaKhata is processor under a DPA presented at vendor signup. Platform is fiduciary of vendor account, PAN, bank. Contacts consent is purpose-limited to creating debtors. Households can export their own ledger in-app (`GET /debtors/{id}/ledger` CSV of **their** rows). Tenant-initiated delete: 30-day tombstone, then hard-delete **PII columns only** (phones, names, PAN, bank). `amount_paise` / `qty_milli` / `service_date` **remain** on a tombstone `debtor_id`. That history lives in Postgres partitions and, after 24 months, in **GCS** (DETACH+COPY, **no DROP in v1**, TTL ≥ 8 years). Access/erasure tickets: support tooling time-boxed, audit, **cannot trigger payouts**.

**Play:** Data safety form; no `READ_SMS`; contacts declared; finance-adjacent extra review expected. Privacy policy at static `https://saajhakhata.in/privacy` (hosted from `docs/privacy.md`, not a product web app).

### 25. Observability

v1 backend: **GCP Cloud Monitoring + Cloud Trace + Cloud Logging**. Structured JSON (`trace_id`, `tenant_id`, `payment_id` / `wamid` / `client_uuid`). Never OTP, never full bank.

**Golden signals:**

- `sk_payment_webhook_received_total{event,path}`
- `sk_payment_posted_total{result=updated|already|rejected}`
- `sk_payment_captured_unposted_age_seconds` — **P1 if p99 > 30s**
- `sk_payment_webhook_unknown_purpose_total` — **P1 any**
- `sk_mdr_paise_total`
- `sk_payout_float_shortfall_paise` — **P1 if float + pending settlement net < next batch gross**
- `sk_payout_vendor_gap_paise` — **P1 if `sum(POSTED gross) - sum(payouts_gross) ≠ 0`**
- `sk_payout_pg_gap_paise` — **P1 if `sum(settlement net) + sum(MDR reports) - sum(POSTED gross) ≠ 0`**
- `sk_payment_void_then_captured_total` — **P1 any**
- `sk_payout_lag_seconds` — **P1 > 48h**
- `sk_helper_cash_paise_total{tenant}`
- `sk_wa_inbound_received_total` / `_parsed_total{rule}` / `_unparsed_total` — **P2 if unparsed ratio > 15% for 1h**
- `sk_wa_outbound_total{template,status}`
- `sk_sync_push_total{result}` / `sk_sync_conflict_total{rule}`
- `sk_otp_sent_total` / `sk_otp_verify_fail_total`
- `sk_plan_gate_reject_total{feature}`
- `sk_auto_confirm_total`
- `sk_outbox_age_seconds` — **P1 > 60s**

**P1 pager (IST-aware):** captured-unposted p99 > 30s; 0 missing `gateway_event` after 5 min for a captured id; WA inbound queue age > 10s during 05:00–11:00; API 5xx > 2% / 5 min; Cloud SQL CPU > 80% during burst.

**Outbox:** same TX as ledger change; poller sends FCM/WA.

**Frozen deploys:** 05:00–08:00 IST.

**Runbooks:** `docs/runbooks/payments.md`, `whatsapp.md`. Golden-signal counters ship **in the same PR as the feature** (not a cleanup PR).

### 26. Risks

| Risk | Severity | Mitigation |
| --- | --- | --- |
| Meta WABA approval / utility rejects | **High** | KYC week 0. App-only still ships |
| RBI PA license for platform-collect | **High** | Production `upi_collect` **off until a lawyer writes yes**. App, cash, WhatsApp, bills still ship. **Do not switch to Alternative H** unless later told. |
| Razorpay vendor bank KYC | **Med** | SaaS Autopay on our KYC; household collect waits on the PA flag |
| Play Store financial + contacts + dual-role + B2B sub outside Play | **Med** | Data safety, privacy URL, video of both roles, free APK / closed testing. Lawyer sentence later; no Play Billing now. |
| Invite spam / quality score | **High** | Caps; vendor asserts customer relationship |
| IST date bugs | **High** | Clock bean; boundary tests |
| Offline conflict | **Med** | Other-recorder CONFLICT; airplane-mode QA 40 doors |
| Parser misfire bills a wish | **High** | Intent cannot insert entries; corpus + button IDs |
| Helper fake milk / pocket cash | **Med/High** | Audit; FCM on cash; owner void |
| Morning stampede | **Med** | Redis snapshot + lock; k6; 8 vCPU floor |

### 27. Rollout plan

1. **Internal dogfood** = milestone **M1** (PRs listed in PR Plan). 3–5 vendors, WABA test number, Razorpay test keys, `upi_collect` off except allowlist.
2. **Closed Play testing** = **M2** (depends on M1, not on a subset of UI PRs).
3. Flags: `whatsapp_outbound`, `upi_collect`, `auto_confirm`, `helpers`, `contacts_import`. Per tenant.
4. Open testing → production. Frozen deploys 05:00–08:00 IST.
5. **Rollback:** `/v1` stays backward compatible for one Android version. Auto-confirm flag off leaves pending (safe). Payment poison: stop collect consumer; replay from stored `gateway_event`.

---

## API / Interface Changes

Greenfield. Android talks only to `/v1` + FCM; never to Meta or Razorpay except opening the hosted Payment Link URL.

```kotlin
interface SyncApi {
    @POST("v1/sync/push")
    suspend fun push(@Body body: PushRequest): PushResponse

    @GET("v1/sync/pull")
    suspend fun pull(@Query("since_rev") sinceRev: Long): PullResponse

    @GET("v1/sync/snapshot")
    suspend fun snapshot(): SnapshotResponse
}
```

---

## Data Model Changes

Greenfield. Flyway forward-only. Kirana later: new `item` rows + aliases; still `ledger_entry`. No POS cart table in v1.

---

## Alternatives Considered

### A. Per-vendor WhatsApp Business numbers

Rejected for v1: Meta KYC per vendor is lethal. Revisit embedded signup on `route` plan.

### B. Firebase Auth + Firestore offline

Rejected: weak tenancy, no relational ledger, expensive India OTP. FCM-only from Google.

### C. Play Billing for vendor subscriptions

Rejected for v1 (owner): wrong instrument. **Proceed with Razorpay UPI Autopay.** Household APK is free. Lawyer Play-policy sentence comes later; **do not add Play Billing now.** Dual Play Billing only if Google later forces it.

### D. Direct UPI VPA intent (`upi://pay?pa=vendor@upi`)

Rejected as official path: no webhook; screenshot culture returns. VPA is display-only.

### E. LLM inbound parse

Rejected: 6am instability; can bill a wish.

### F. Flutter / KMP UI

Rejected for v1: Android-only; Compose + Room + WorkManager is the native offline stack.

### G. Cashfree instead of Razorpay

Cashfree: slightly lower MDR, stronger **payouts**, competitive Payment Links. Weaker **subscription/Autopay** maturity and dunning than Razorpay (the SaaS collection path we cannot get wrong). Webhook notes/idempotency are fine on both. **Decision: Razorpay.** Fallback if Autopay KYC or UPI mandate failure-rate is unacceptable after dogfood — swap billing first, keep collect, no dual-write.

### H. Razorpay Route / linked accounts in v1 (no platform custody)

Each vendor completes Razorpay sub-merchant KYC; money never sits with us; PA-license risk collapses. **Rejected as v1 default and not the fallback unless later told:** KYC friction kills doodhwala onboarding. Owner: keep production `upi_collect` **off** until a lawyer writes yes; ship app/cash/WhatsApp/bills; **do not switch to Route/sub-merchants** unless instructed.

### I. Event-sourced ledger as source of truth

`sync_event` + `sync_rev` is already an event log for **clients**. Making it the **only** money source (fold on read, no current-row amounts) would slow the 5:30am route (need fold or snapshot table anyway) and complicate the one-live-row unique index. **Decision: current-row + `sync_event` outbox/pull log.** Events are not replayed to recompute balances in v1.

### J. SMS-only confirm if WABA slips

App-only still ships (FCM + in-app हाँ/गलत). SMS as a **confirm channel** is not added: DLT templates, cost, and parser-on-SMS duplicate WA without the 24h session. Invite SMS fallback stays. No SMS inbound parser in v1.

---

## Resolved decisions (operator)

Owner answers, treated as final. These are **not** engineering blockers.

| # | Topic | Decision |
| --- | --- | --- |
| R1 | **PA / UPI collect** | Production `upi_collect` **off** until a lawyer writes yes. App, cash, WhatsApp, bills **still ship**. **Do not switch to Alternative H** (Razorpay Route / linked accounts) unless later told. |
| R2 | **Prices** | Decide later. ₹299 / ₹2,999 GST-inclusive remain **placeholders** in the `plan` table, not locked business prices. **Do not block building.** |
| R3 | **Name** | Keep साझा खाता / SaajhaKhata **internally** (package `in.saajhakhata.app`). Owner picks a final Play listing name later. Working name is **not trademark-cleared**. Listing title is replaceable before Play upload. |
| R4 | **WABA display name** | Decide when applying for WABA. Candidates: Devanagari **साझा खाता** and Latin **SaajhaKhata**. **Does not block Android/backend.** |
| R5 | **Play Billing** | **Proceed with Razorpay UPI Autopay** for vendor SaaS. Lawyer sentence comes later. **Do not add Play Billing now.** Closed testing / free APK is fine. |

### Pending external (not engineering blockers)

These wait on lawyers / Meta / Play listing copy. Engineering continues.

- Written PA opinion (keeps `upi_collect=off` until then).
- Trademark clearance of the working name (and of whatever listing name is chosen).
- Final Play Store listing title (string resource; default साझा खाता).
- WABA display name at apply time (Devanagari vs Latin).
- Play paid-digital-goods counsel sentence (does not block Autopay code or closed testing).

Not open for engineering: stack, money model, sync protocol, PR sequence.

---

## References

- Meta WhatsApp Cloud API pricing and template categories; India INR WABA billing.
- Razorpay Subscriptions + UPI Autopay; Payment Links; webhooks; RazorpayX Payouts; Route/linked accounts.
- Cashfree Subscriptions / Payouts (fallback comparison).
- TRAI DLT; MSG91 OTP.
- Google Play Data safety + contacts; paid digital goods vs B2B.
- RBI PA/PG guidelines.
- NPCI UPI Autopay windows and AFA thresholds.
- Digital Personal Data Protection Act, 2023 (and 2025 enforcement rules).

---

## PR Plan

Each PR is independently reviewable. **Golden-signal metrics for a feature land in that feature’s PR.** Parallelism: Android shells (PR 6) run **in parallel** with backend PRs 2–5.

**M1 Dogfood (internal)** = PRs 1–12, 15, 21, 4b, 8a/8b, 23a (metrics subset).  
**M2 Closed Play testing (PR 24)** depends on **M1**, not on a UI-only subset.  
PRs 16–17 merge with production `upi_collect=off` (R1). PR 18 **builds** Razorpay UPI Autopay; production enable does not wait on Play Billing (R5) — the Play lawyer sentence comes later and is not a code gate. Household UPI collect stays flag-off until a lawyer writes yes.

### PR 1 — Monorepo skeleton

- **Title:** `chore: scaffold saajhakhata (android + backend Gradle builds + compose)`
- **Files:** `android/`, `backend/`, `infra/docker-compose.yml` (postgres+redis only), README, CI working-directories
- **Depends on:** none
- **Changes:** `/health` 200, `assembleDebug`

### PR 2 — Domain money types + Flyway core schema

- **Title:** `feat(db): partitioned ledger_entry, mutation_ack, items with units, sync_event, payments`
- **Files:** `V001__init.sql`, domain paise/milli, UUIDv7, CHECK states, partial unique live index, `sync_event`, unpartitioned `mutation_ack`, auto-confirm/lock/debtor-day indexes
- **Depends on:** PR 1
- **Changes:** schema legal on Postgres 16; seed catalog SQL for `vertical=milk`; `qty_milli` cap 1e9; `item.max_qty_milli`

### PR 3 — Phone OTP + JWT

- **Title:** `feat(auth): MSG91 OTP, E.164 normalize, device JWT`
- **Files:** msg91, security, Redis OTP keys, Integrity on unknown devices
- **Depends on:** PR 2
- **Changes:** `/auth/otp/*`, `/auth/refresh`, reuse detection

### PR 4 — Tenancy, roles, PlanGuard + IDOR suite

- **Title:** `feat(billing): plans, PlanGuard, X-Tenant-Id, IDOR tests`
- **Files:** plan/subscription, `PlanGuard`, tenant filter, **IDOR tests listed in §24**
- **Depends on:** PR 3
- **Changes:** helper **authorization** matrix (§7) enforced even without helper UI; household writes excluded from expiry block; IDOR includes household `sync/pull` must not leak `debtor_id` on TENANT events

### PR 4b — DPDP deletion job + privacy static page

- **Title:** `feat(privacy): 30-day tombstone job and privacy.md`
- **Files:** `docs/privacy.md`, deletion worker, audit
- **Depends on:** PR 4
- **Changes:** K21 PII-column delete only; amounts remain; no partition DROP

### PR 5 — Catalog + debtors by phone

- **Title:** `feat(ledger): catalog seed, debtor via membership.phone`
- **Files:** item/debtor APIs, aliases, `primary_membership_id`, no `debtor.phone`
- **Depends on:** PR 4
- **Changes:** household cap; E.164; `always_on_route` from data

### PR 6 — Android design system + dual-role shells *(parallel with 2–5)*

- **Title:** `feat(android): Compose design system, hi/en, role switcher`
- **Files:** `core/design`, feature shells, `values-hi`, device-lock gate
- **Depends on:** PR 1
- **Changes:** fake repositories; `tenant.vertical` noun; Latin digits

### PR 7 — Android OTP login

- **Title:** `feat(android): OTP login, Mutex refresh, /me role routing`
- **Files:** `feature/auth`, DataStore, Retrofit
- **Depends on:** PR 3, PR 6
- **Changes:** SMS Retriever; dual-role switcher **wired to `/me`**

### PR 8a — Backend sync_event + push/pull/snapshot

- **Title:** `feat(sync): push/pull/snapshot protocol and MutationResult`
- **Files:** sync controllers, `mutation_ack` **in the same TX** as domain+events+rev, `ON CONFLICT DO UPDATE` no-op RETURNING, visibility table, RATE_CHANGED, service_date windows
- **Depends on:** PR 2, PR 5
- **Changes:** implementable event log; never commit ack without domain write; N events per TX; TENANT payloads cannot contain `debtor_id`; no Android yet

### PR 8b — Android Room + WorkManager

- **Title:** `feat(android): Room mutation log and sync worker`
- **Files:** `core/sync`, WorkManager
- **Depends on:** PR 7, PR 8a
- **Changes:** UUIDv7 client_uuid; optimistic UI; CONFLICT local state

### PR 9 — Ledger state machine + skip/intent APIs

- **Title:** `feat(ledger): actuals, confirm, dispute, void, skip, intent, takeover`
- **Files:** state machine tests, entry/skip/intent APIs, `ENTRY_RESOLVE` / `ENTRY_TAKEOVER` bodies
- **Depends on:** PR 5, PR 8a
- **Changes:** VOIDED+new; owner VOID any pending; takeover `mine` **requires** `qty_milli` (422 if missing); `theirs` ignores qty; qty confirm `|Δ|≤1`; skip/intent **in this PR**

### PR 10 — Morning route + vendor UI

- **Title:** `feat(route): IST route algorithm, Redis snapshot, 5:30am UI`
- **Files:** `route_stop_day`, Redis keys, `feature/route`
- **Depends on:** PR 9, PR 8b
- **Changes:** steppers from `step_milli`; stampede lock; metrics `sk_sync_*`

### PR 11 — Household ledger UI

- **Title:** `feat(android): household confirm/dispute/skip/intent UI`
- **Files:** `feature/household`
- **Depends on:** PR 9, PR 10
- **Changes:** giant हाँ = confirm all pending; गलत = **per-line** (chooser if count>1); works with zero WA

### PR 12 — Auto-confirm worker

- **Title:** `feat(confirm): D+1 21:00 auto-confirm and LOCKED job`
- **Files:** `app-confirm`, IST tests, `sk_auto_confirm_total`
- **Depends on:** PR 9
- **Changes:** K8 past-insert rewrite; `SELECT id, service_date … FOR UPDATE SKIP LOCKED`; `UPDATE … WHERE id=? AND service_date=?`; flag `auto_confirm`

### PR 13 — WhatsApp outbound *(decoupled from Android household UI)*

- **Title:** `feat(wa): Cloud API outbound templates and outbox`
- **Files:** `app-whatsapp`, template registry, invite on debtor create
- **Depends on:** PR 5
- **Changes:** flag `whatsapp_outbound`; `sk_wa_outbound_*` in this PR

### PR 14 — WhatsApp inbound parser

- **Title:** `feat(wa): inbound parser, buttons, multi-item confirm, wa_binding replay`
- **Files:** parser + corpus (free-form **and** button payloads), disambiguation
- **Depends on:** PR 13, PR 9
- **Changes:** §9 match rules; `sk_wa_unparsed_total`

### PR 15 — Cash payments + balance

- **Title:** `feat(pay): cash POSTED and computed balance`
- **Files:** payment APIs, `sk_helper_cash_paise_total`, owner FCM
- **Depends on:** PR 9
- **Changes:** partial cash; helper_can_cash

### PR 16 — Razorpay collect links + webhook UPDATE

- **Title:** `feat(pay): Payment Links, commit LINK_OPEN then HTTP, webhook UPDATE`
- **Files:** `app-payments`, `sk_payment_captured_unposted_age_seconds`, unknown-purpose alert, `sk_payment_void_then_captured_total`
- **Depends on:** PR 15, PR 13
- **Changes:** flag `upi_collect` default **off** (R1 — production stays off until a lawyer writes yes); never INSERT from webhook; post by `notes.payment_id` even if `gateway_link_id` is null; unique `(gateway, gateway_payment_id)`; 4xx → cancel-then-VOID_LINK; timeout/5xx → leave LINK_OPEN and reuse `idempotency_key`

### PR 17 — RazorpayX payouts

- **Title:** `feat(pay): T+1 gross payouts from company float`
- **Files:** bank/PAN, payout job, float top-up runbook, reconcile job
- **Depends on:** PR 16
- **Changes:** payout source = company float not merchant settlement; MDR COGS vs float; identities `POSTED_gross - payouts_gross = 0` and `settlement_net + MDR - POSTED_gross = 0`; `Δfloat = -payouts_gross + settlement_net + topup`; **never** `gross - payouts - MDR = 0`. Production path remains behind `upi_collect=off` (R1).

### PR 18 — Razorpay Subscriptions + dunning table

- **Title:** `feat(billing): UPI Autopay, GST-inclusive plans, dunning`
- **Files:** `app-billing`, paywall, dunning dates, invoice_url
- **Depends on:** PR 4, PR 13
- **Changes:** household writes remain allowed on EXPIRED; **build Autopay now** (R5); placeholder ₹299/₹2,999 in `plan` table (R2); production Play-policy lawyer sentence is **not** a merge gate; **no Play Billing**

### PR 19 — Contacts import

- **Title:** `feat(android): selected-only READ_CONTACTS import`
- **Files:** onboarding, import API, Data safety notes
- **Depends on:** PR 5, PR 7
- **Changes:** DPDP copy; no full-book upload

### PR 20 — FCM routing

- **Title:** `feat(notify): FCM confirm; WA only if no token`
- **Files:** fcm module, token register
- **Depends on:** PR 11, PR 13
- **Changes:** §16 matrix; no 15-min wait

### PR 21 — Helper invite UI *(authz already in PR 4)*

- **Title:** `feat(roles): helper invite UI and actor chip`
- **Files:** Android settings, `/helpers`, revoke
- **Depends on:** PR 4, PR 10, PR 15
- **Changes:** own OTP; part of **M1 dogfood**

### PR 22 — Monthly statement + weekly summary

- **Title:** `feat(reports): immutable statement snapshot`
- **Files:** statement table, WA footer about live vs snapshot
- **Depends on:** PR 13, PR 18
- **Changes:** collect amount still live balance

### PR 23a — Observability baseline *(also required inside 14/16)*

- **Title:** `chore(ops): OTel, P1 alerts, deploy freeze, runbooks`
- **Files:** OTel, Cloud Monitoring dashboards, freeze window
- **Depends on:** PR 1
- **Changes:** can merge early; payment P1 must already exist in PR 16

### PR 23b — k6 burst + partition archive job

- **Title:** `test(load): 800 push / 10k pull; DETACH+GCS archive (no DROP)`
- **Files:** `infra/k6`, archive SQL, restore runbook
- **Depends on:** PR 8a, PR 10
- **Changes:** stampede; 24-month DETACH+COPY to GCS TTL≥8y; **no DROP in v1**

### PR 24 — Play closed testing

- **Title:** `chore(play): Data safety, privacy URL, closed testing APK`
- **Files:** listing hi/en, Baseline Profile, Proguard
- **Depends on:** **M1** (PRs 1–12, 15, 21, 4b, 8a/8b, 23a)
- **Changes:** shippable **free** APK / closed testing (R5); listing title is a **replaceable** string (default साझा खाता, R3); WA still flag-gated; `upi_collect` **off**

PRs 16–17 must not enable production household UPI (`upi_collect` stays **off** until a lawyer writes yes — R1). PR 18 Autopay code merges; turning on live vendor charges is an ops/flag step, not a Play Billing PR.

---

*End of design document.*
