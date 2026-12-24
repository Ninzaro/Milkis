# साझा खाता (SaajhaKhata)

> **एक बही, दो तरफ़ भरोसा.** One book. Both sides trust it.

SaajhaKhata is an offline-first shared debtor ledger for Indian milk delivery rounds (and later general kirana udhaar).
It operates as a single Android application with dual-role shells for vendors and households, backed by a high-throughput Kotlin Spring Boot backend.

---

## Project Structure

This repository uses a dual-Gradle architecture without a root composite build (`AGENTS.md`, `docs/design.md` K15):

- `android/`: Android application (`in.saajhakhata.app`) built with Jetpack Compose Material 3, Room, WorkManager, and Hilt.
- `backend/`: Multi-module Kotlin backend on Spring Boot 3.4, JRE 21 with virtual threads, Spring Data JDBC, Flyway, PostgreSQL 16, and Redis 7.
- `docs/`: Product specification (`product.md`), technical design document (`design.md`), and runbooks.
- `infra/`: Local infrastructure (`docker-compose.yml` for Postgres 16 & Redis 7).

---

## Quickstart

### 1. Start Local Infrastructure

```bash
docker compose -f infra/docker-compose.yml up -d
```

### 2. Run Backend Services

The API does not start without a login-signing secret and an OTP provider. Never commit these values.

```bash
cd backend
export SAAJHAKHATA_JWT_SECRET="$(openssl rand -hex 32)"
export SAAJHAKHATA_OTP_PROVIDER=mock   # local only; sends no SMS
./gradlew :app-api:bootRun
```

On Windows PowerShell, use `$env:SAAJHAKHATA_JWT_SECRET = "<at least 32 random characters>"` and `$env:SAAJHAKHATA_OTP_PROVIDER = "mock"`.

For real logins, set `SAAJHAKHATA_OTP_PROVIDER=firebase` and `GOOGLE_APPLICATION_CREDENTIALS` to the path of the Firebase service account key. The server then checks the owner's Google login with Firebase, and push notifications use the same key. Keep the key outside the repository.

Google login also needs, in the Firebase console, Google turned on under Authentication and the app's SHA-1 fingerprint added. It works on the free plan and sends no SMS.

Set `SAAJHAKHATA_PUBLIC_URL` to the address phones use to reach the server, such as `https://api.example.in`. Login links and QR codes for homes and helpers start with it; the default is `http://localhost:8080`.

Webhooks reject every call until `WHATSAPP_APP_SECRET`, `WHATSAPP_VERIFY_TOKEN` and `RAZORPAY_WEBHOOK_SECRET` are set.

To build an app that talks to a hosted server, run `./gradlew assembleDebug -Psaajhakhata.serverUrl=https://api.example.in` in `android/`. A release build does not start without an `https` address. `backend/Dockerfile` packs the server for hosting.

The API health check is available at `http://localhost:8080/actuator/health` (or `/health`).

### 3. Run Backend Verification

```bash
cd backend
./gradlew check
```

### 4. Run Android Verification

```bash
cd android
./gradlew assembleDebug
./gradlew testDebugUnitTest
```

---

## Key Invariants

1. **Money & Units**: All monetary values are strictly `Long` paise. All quantities are strictly `Long` milli-units (1.000 L = 1000). Half-up rounding via `Math.multiplyExact`.
2. **Server-Authoritative**: The client never sends rate or amount. Rates are snapshotted on the server.
3. **No Negative Entries**: Corrections VOID the existing entry and insert a new live entry with `supersedes_id`.
4. **Timezone**: All business dates (`service_date`) are evaluated in `Asia/Kolkata` (IST).
5. **Multi-Tenancy**: All backend queries enforce `tenant_id`. `X-Tenant-Id` header is required and validated against JWT roles.
