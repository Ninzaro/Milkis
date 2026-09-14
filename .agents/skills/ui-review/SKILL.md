---
name: ui-review
description: >-
  Review and validate Android Jetpack Compose Material 3 UI/UX, dual-role shells,
  bilingual localization, 5:30am glanceability, and accessibility. Use when inspecting
  Compose components, checking string resources in values-hi, verifying keyguard
  security locks, or auditing route and ledger screen interactions.
---

# UI Review Skill — SaajhaKhata (`in.saajhakhata.app`)

This skill governs the user interface and user experience review for the SaajhaKhata Android application:

- **Framework**: Jetpack Compose with Material 3 (`android/core/design`, `android/feature/*`).
- **Target Platform**: minSdk 24, targetSdk 35 on budget Android hardware (Redmi, Realme, Samsung M-series).
- **Dual-Role Model**: One APK supporting both **Vendor** (Owner / Helper) and **Household** shells.

---

## When to Use This Skill

Activate this skill when:

- Creating, modifying, or reviewing Jetpack Compose screens, composables, or theme tokens.
- Reviewing bilingual UI strings (`values/` and `values-hi/`) and number formatting.
- Auditing the Vendor Route screen, Household Home screen, or Khata ledger views.
- Validating the device lock security gate (`KeyguardManager.isDeviceSecure`).
- Verifying accessibility, touch target sizing, dark mode contrast, or offline status indicators.

---

## Architectural & UX Standards to Enforce

### 1. Dual-Role Architecture & Shell Switching (§1, §21)

- **Role Separation**:
  - Authenticated user with vendor membership -> Vendor shell (Route, Khata, Collect, Settings).
  - Authenticated user with household membership -> Household shell (Today's deliveries, History, Skip, Pay).
  - User with both memberships -> Persistent role switcher in the app bar / navigation drawer wired to `GET /v1/me`.
- **Dynamic Vendor Noun**:
  - The vendor noun displayed in UI copy must come dynamically from `tenant.vertical` (default `milk` -> "दूधवाला", `kirana` -> "दुकानदार").
  - **Never** hardcode "दूधवाला" in layout files and **never** branch on an enum like `role == DOODHWALA`.

### 2. Device Security Gate (§13, §21)

- **Keyguard Lock Check**:
  - Before rendering the route or ledger screen, check `KeyguardManager.isDeviceSecure`.
  - If `false`, strictly block access and display a full-screen prompt: *"फोन में लॉक लगाएँ"* (Please enable screen lock on your phone) with an intent button leading to device security settings.
  - Stolen or unattended vendor phones must not expose customer ledger books.

### 3. Localization & Digit Formatting Invariant (§18)

- **Default Locale**: Hindi (`values-hi/`) is default if `LocaleList` contains `hi*`; English toggle in Settings must persist in DataStore.
- **LATIN DIGITS INVARIANT**:
  - All monetary amounts (e.g. `₹90.00`) and quantity values (e.g. `1.5 L`, `200 g`) must **always** use Latin digits (`0-9`).
  - Use `DecimalFormat` with `DecimalFormatSymbols` zero digit set explicitly to `'0'`.
  - **Never** render Eastern Arabic-Indic or Devanagari numerals (`१, २, ३`) in amounts or quantities, even in Hindi mode.
  - Labels and text may use Devanagari (e.g. `1.5 लीटर`), but the numbers themselves must remain Latin digits.
- **Zero Hardcoded Strings**: All text displayed in UI must reference `stringResource(R.string.*)`.

### 4. 5:30 AM Glanceability & Typography Standards (§18, §21)

- **Morning Round Ergonomics**:
  - Primary use is 05:00–08:00 IST in outdoor/stairwell low-light conditions with one-handed operation.
  - Automatic dark theme default from 17:00 to 07:00 IST.
  - Fonts: Noto Sans + Noto Sans Devanagari.
- **Sizing Tokens**:
  - Minimum body text: `16 sp`.
  - Route quantity stepper text: `28 sp` bold.
  - Primary action button (CTA) height: Minimum `56 dp`.
  - General touch target size: Minimum `48 dp x 48 dp`.

### 5. Screen-Specific Interaction Contracts

#### A. Vendor Route Screen (`feature/route`)

- One door = one row in the lazy list.
- Stepper buttons must increment/decrement by `item.step_milli` (e.g., +/- 500 mL for milk).
- Quick record button: Prominent "दर्ज" (Record) CTA.
- Skip section: Collapsed by default at the bottom with a badge showing count of vacation doors.
- Sync status: Visible sync icon in app bar showing connection state and timestamp of last successful sync.

#### B. Household Home Screen (`feature/household`)

- "आज" (Today) card: Displays all pending actuals delivered during the current round.
- Giant **हाँ** (Confirm) button: Confirms **all** pending lines for `[today-1, today]`.
- **गलत** (Dispute) button: Must be **strictly per-line**. Never offer a bulk dispute button. If multiple items are displayed, dispute requires tapping the specific item's dispute icon.
- Disputed items must render with a high-contrast yellow warning chip.

#### C. Payment & Cash Handling Screens (`feature/payments`)

- Cash payment receipt screen must prominently display:
  > *"स्क्रीनशॉट खाते में जमा नहीं होता"* (Screenshots do not count as ledger credit).
- Collect screen must display live ledger balance (`balance_paise`), not a cached or stale monthly snapshot.
- Unsynced mutation warning: If local mutations are queued in Room, warn user before allowing logout or data clearing.

---

## Actionable UI Review Checklist

### A. Design System & Compose Hygiene

- [ ] Are all UI components using tokens from `core/design` (Material 3 colors, shapes, typography)?
- [ ] Are composables stateless with state hoisting, passing lambdas for user actions?
- [ ] Are list keys explicitly provided to `items(items, key = { ... })` using UUIDv7 IDs?
- [ ] Are touch targets at least 48 dp (and primary CTAs at least 56 dp high)?

### B. Typography & Formatting

- [ ] Are all currency amounts and quantities formatted strictly with Latin digits (`0-9`)?
- [ ] Does `values-hi/strings.xml` contain translations for every key in `values/strings.xml`?
- [ ] Are there zero hardcoded strings in composable files?
- [ ] Is dynamic copy correctly substituting the vendor noun from `tenant.vertical`?

### C. Security & Error States

- [ ] Is `KeyguardManager.isDeviceSecure` checked on route and ledger screen entries?
- [ ] Is there an offline indicator when WorkManager has pending unsynced mutations?
- [ ] Does the dispute UI prevent accidental bulk dispute?
- [ ] Are loading and empty states properly handled (e.g., initial empty route with "घर जोड़ें" CTA)?

---

## Required Verification Steps

Validate Compose layouts and resources with the following commands:

1. **Android Resource & Compilation Check**:

   ```powershell
   cd android
   ./gradlew assembleDebug
   ```

2. **Android Lint Translation & Layout Audit**:

   ```powershell
   cd android
   ./gradlew lintDebug
   # Check lint report for: MissingTranslation, HardcodedText, ExtraTranslation
   ```

3. **Compose Preview & Visual Inspection**:
   - Inspect Compose Previews in Android Studio across:
     - Phone dimension: 360 x 640 dp (small budget device).
     - Locales: `en` and `hi`.
     - Themes: Light and Dark mode.
     - Font scaling: 1.0x and 1.3x.
