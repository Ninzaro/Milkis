# साझा खाता (SaajhaKhata) — Privacy Policy

*Last updated: September 13, 2026*  
*Effective Date: September 13, 2026*  
*Hosted at: `https://saajhakhata.in/privacy`*

---

## 1. Introduction & Scope

**साझा खाता (SaajhaKhata)** (referred to as "we", "us", "our", or the "Platform"), operated by SaajhaKhata Technologies, is a shared debtor ledger application designed for milk round vendors, small merchants, and their household customers across India.

This Privacy Policy explains how we collect, store, process, transfer, and protect your personal information in accordance with the **Digital Personal Data Protection Act, 2023 (DPDP Act)**, the Information Technology Act, 2000, and guidelines issued by the Reserve Bank of India (RBI) and National Payments Corporation of India (NPCI).

This policy applies to all users of the **SaajhaKhata** Android application (`in.saajhakhata.app`) and related backend APIs.

---

## 2. Roles under the DPDP Act (Data Fiduciary vs. Data Processor)

In accordance with Section 2 of the DPDP Act:

1. **Vendor Accounts & Platform Identity**:
   - For vendor personal data (mobile number, PAN, bank account details for payouts, subscription billing records), **SaajhaKhata is the Data Fiduciary**.
2. **Household Customer Records Entered by Vendors**:
   - When a dairy vendor creates a customer record (household name, phone number, address, and daily milk quantity defaults), the **Vendor is the Data Fiduciary**, and **SaajhaKhata acts as the Data Processor** under a Data Processing Agreement (DPA) agreed to at vendor registration.
3. **Household Self-Registration**:
   - When a household customer installs the app and verifies their phone number via OTP, SaajhaKhata becomes a joint Data Fiduciary for their account credentials and direct app preferences.

---

## 3. Data We Collect & Specific Permissions

We practice strict **data minimization** (collecting only what is strictly necessary to maintain the shared ledger):

| Category | Specific Data Points | Purpose | Legal Basis / Consent |
|---|---|---|---|
| **Identity & Authentication** | Mobile phone number (`+91` E.164 standard) | OTP verification, login, account identification | Direct user consent via OTP verification |
| **Ledger & Delivery Data** | Daily quantity delivered, unit rate, delivery dates, skip/vacation windows, confirm/dispute status | Doorstep delivery record keeping, dispute resolution | Performance of ledger service |
| **Payment Records** | Cash collection timestamps, UPI payment link status, transaction reference IDs | Shared khata accounting, reconciliation | Performance of service & statutory tax requirements |
| **Vendor Financial PII** | PAN, Bank Account Number, IFSC code | Payout settlement via RBI-authorized payment aggregators | Regulatory KYC compliance |
| **Device & App Diagnostics** | Device ID, operating system version, Play Integrity verification tokens, crash logs | Anti-abuse protection, OTP fraud mitigation, app stability | Legitimate security interest |

### Permissions Declared:

1. **Contacts (`READ_CONTACTS`)**:
   - **Explicit User Selection Only**: We use the native system contact picker. The app accesses **only the specific contact** that the vendor explicitly taps to import as a customer. We **never** scan, harvest, or upload your entire contact address book to our servers.
2. **SMS (`RECEIVE_SMS` / `READ_SMS`)**:
   - **Zero SMS Permission**: The application **does not request** or use `READ_SMS` or `RECEIVE_SMS` permissions. OTP verification is handled seamlessly via Google Play Services SMS Retriever API or direct user entry.
3. **Storage / Media**:
   - Used only to temporarily save exported ledger CSV statements locally on your device upon explicit user request.

---

## 4. How Data Is Processed and Shared

We do **not** sell, rent, or trade your personal data to third parties or advertisers. We share information only with regulated infrastructure processors:

- **SMS & OTP Providers**: MSG91 / Firebase Authentication for delivering cryptographically secure 6-digit one-time passwords.
- **Payment Gateway**: Razorpay Software Private Limited (RBI-authorized Payment Aggregator) for processing subscription UPI Autopay and household UPI payment links.
- **Cloud Infrastructure**: Google Cloud Platform (Asia-South1 / Mumbai data centers) with encryption at rest (AES-256) and in transit (TLS 1.3).
- **Communication Pipe**: Meta Cloud API for sending automated transactional WhatsApp notifications (e.g. delivery summaries, payment receipts) only to registered phone numbers.

---

## 5. Data Retention & 30-Day Tombstone Deletion Policy

We adhere to both the **DPDP Right to Erasure** and Indian statutory financial retention mandates (Indian Income Tax Act, 1961):

### Account & Tenant Deletion Lifecycle:
1. **Deletion Request**: A vendor owner can initiate account/tenant deletion directly within the application (`Settings > Delete Account`).
2. **30-Day Tombstone Window**:
   - Upon initiation, the tenant enters a 30-day **TOMBSTONE** status.
   - All vendor mutations are immediately blocked.
   - The account owner may cancel the deletion request at any point during these 30 days.
3. **Hard Deletion of PII Columns**:
   - After 30 days, an automated worker permanently scrubs all Personally Identifiable Information (PII):
     - Mobile phone numbers in user and membership tables are wiped/anonymized.
     - Customer names, addresses, and delivery notes are permanently wiped.
     - Bank details, PAN, and UPI identifiers are permanently destroyed.
4. **Financial Record Retention (8-Year Rule)**:
   - Numerical ledger rows (`amount_paise`, `qty_milli`, `service_date`, `status`) are retained associated only with an anonymous tombstone identifier for at least **8 financial years** to satisfy Section 44AA of the Indian Income Tax Act.
   - These rows contain zero personal identifiers, zero phone numbers, and zero customer names.
   - Database partitions are never dropped prematurely.

---

## 6. Rights of Data Principals

Under the DPDP Act, you have the following rights:

1. **Right to Access & Summary**: You can view all ledger transactions linked to your phone number at any time in the app.
2. **Right to Data Portability (Ledger Export)**: Household customers and vendors can export their complete ledger history in standard CSV format at any time (`GET /v1/debtors/{id}/export-csv`).
3. **Right to Correction**: Vendors can update customer names and delivery details. Households can dispute inaccurate delivery entries before month-end settlement.
4. **Right to Erasure**: Subject to the statutory 8-year tax retention of financial amounts, you can request complete erasure of your personal identity.
5. **Right of Grievance Redressal**: You can file a grievance with our designated Grievance Officer.

---

## 7. Security Safeguards

- **Multi-Tenant Isolation**: Every database query strictly isolates tenant data using cryptographic token validation and tenant identifier checks.
- **IDOR Prevention**: Household users can never view or modify ledger rows belonging to other households.
- **Log Hygiene**: Passwords, OTP codes, full bank account numbers, and JWT tokens are never logged or stored in application log files.
- **Device Security**: Route and ledger views verify device lock screen security (`KeyguardManager.isDeviceSecure`) to safeguard financial data against unauthorized physical access.

---

## 8. Grievance Redressal Officer

In compliance with the DPDP Act and the Information Technology Rules, 2011, the details of our Grievance Officer are:

- **Designation**: Grievance Redressal Officer
- **Entity**: SaajhaKhata Technologies
- **Email**: `grievance@saajhakhata.in`
- **Address**: Cyber City, Gurugram, Haryana 122002, India
- **Response Timeline**: Acknowledgement within 24 hours; resolution within 15 business days.

---

## 9. Changes to This Policy

We may update this Privacy Policy periodically to reflect technological, operational, or legal changes. Any material updates will be notified via in-app banner or SMS before taking effect. Continued use of the service constitutes acceptance of the updated policy.
