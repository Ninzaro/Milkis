# Product understanding: Android debtor ledger (milk first)

This is **not an implementation plan**. It is the product as I now understand it. No code until you confirm.

---

## One-sentence version

A **purely Android, two-sided account-book**: the vendor runs his own daily round (milk + extras today; any grocery/udhaar later), records what was delivered, the household confirms, both see the same dues, WhatsApp carries orders/skips/bills/UPI, and **the vendor pays a subscription** to use it. A helper is optional — most vendors will use the app themselves.

---

## What I had wrong, and what is right now

| I had assumed | You corrected |
| --- | --- |
| Vendors are often illiterate; helper is central | **Most vendors can calculate and enter records themselves.** Helper exists only for the few who need it. Primary UX is the vendor on his own phone. |
| Web dashboard for the literate operator | **No web in v1. Pure Android.** Web is a later port if needed — do not design v1 around a browser. |
| Milk-specific product forever | **Milk is the first vertical.** The underlying thing is a **debtor ledger** (udhaar / hisab) that can later hold groceries or any goods. |
| Product with no business model in the design | **Subscription product.** Build tenancy, plans, and limits so you can charge vendors and make money. |
| Customers appear somehow | **Vendor onboards customers by mobile number**, including from phone contacts. |

Unchanged from before:

- Both sides ship on day one (vendor app + household app — one Android app, two roles).
- Vendor writes the actual delivery; customer confirms or disputes.
- Full WhatsApp Business: outbound summaries/bills/UPI **and** inbound `2L` / `skip` / extras.
- Catalog v1: milk + extras (dahi, paneer, extra pouch, …).

---

## The problem

Morning supply in small-town India is not a subscription.

- Quantity changes every day (milk, and often a dahi/pouch on the same round).
- Household keeps a diary or wall calendar; vendor keeps another tally.
- Month-end is two books arguing.
- Vacation is a verbal “don’t come from the 12th.”
- Collection is a second trip for cash.

Replace the paper diary with **one book both sides trust**, on Android, with WhatsApp as the channel people already live in.

---

## Who uses it

**Vendor (primary user, paying customer of *this* product)**

- Typical doodhwala / middleman who **can** use a phone, do the math, and punch litres himself.
- Morning: see route, mark delivered (milk + extras), see who is on skip.
- Anytime: who owes what, send WhatsApp bill + UPI link, mark cash.
- Adds households from contacts or by typing a mobile number.

**Household (free user of the vendor’s book)**

- Confirm/dispute today’s actuals.
- Mark skip/vacation.
- WhatsApp: `2L`, `skip`, extras.
- See week/month bill, pay UPI.

**Helper / proxy (optional, not the default story)**

- Only when a vendor wants someone else to mark on his behalf.
- Own login on the same vendor account, with an audit of who entered what.
- Do not build the whole app as if every vendor needs a babysitter.

**You (the business)**

- Sell subscriptions to vendors.
- Households are not the ones you invoice.

One Android APK. Role is chosen at login/onboarding (vendor vs household). Not a website.

---

## Trust model (still the heart of the book)

Two different quantities. Mixing them is how these apps fail.

**Intent (before the round)** — what they *want* tomorrow. Set in the app or WhatsApp (`2L`, `skip`, `1 dahi`). Drives the morning route list. Not a bill.

**Actual (at the door)** — what the vendor recorded as handed over. This is what money is made from. Must work **offline** (morning signal is bad), then sync.

**Confirm (after)** — household accepts or disputes. Confirmed lines are locked. Disputes stay visible. If they never tap confirm, a published rule auto-confirms after a window so the vendor is not stuck.

WhatsApp `2L` is **intent**, not a bill — unless it is clearly matching a pending actual as a confirm.

A standing default (“this house usually takes 1.5L”) is only a route convenience. The day’s **actual** is the source of truth.

---

## Daily loop

```
Vendor onboards
  Pays / starts trial → creates his shop.
  Adds households: pick from phone contacts and/or type mobile numbers.
  Those numbers get a WhatsApp/SMS invite. Until they install, the vendor can already run the book against that number.

Night before
  Household (app or WhatsApp) sets tomorrow: 2L + dahi, or skip.

~5:30am — vendor’s Android
  Route: House A 2L + dahi, House B SKIP, House C 1L.
  At the door, vendor marks actuals (offline). Syncs later.

During the day
  Household gets “2L + dahi recorded — confirm?”
  Confirms or disputes.

Settlement
  Vendor: Collect → WhatsApp bill + UPI link.
  Household pays. Gateway webhook posts to the ledger. Due drops.
  Cash still recordable.
```

---

## Onboarding (vendor creates the household)

This is a first-class flow, not a settings afterthought.

1. Vendor signs up with one tap on **his** Google account.
2. Creates customers by **mobile number**.
3. Can pull from **device contacts** (permission, search, multi-select) so he does not type 40 numbers.
4. Optional: name, address/landmark, default items, rate per item.
5. Invite goes to that number (WhatsApp first, SMS fallback).
6. Household opens the login link the vendor sent on WhatsApp, or scans his QR, and lands on an already-running book — history the vendor already entered is waiting.
7. If they never install: vendor still records, bills, and collects. The book must not depend on the household opening the app.

Identity = the vendor's Google account, or the link he gives a home or helper. WhatsApp inbound only affects the household whose number sent the message.

---

## Catalog now vs ledger later

**v1 vertical:** milk round — litres of milk plus extras on the same delivery (dahi, paneer, extra pouch, …). Rates per household per item.

**Underlying product:** a **debtor ledger**.

- Debtor = household / party (named, mobile, running balance).
- Item = anything sold on credit (milk today; atta, oil, grocery tomorrow).
- Entry = date, item, qty, rate, amount, who recorded, confirm state.
- Payment = UPI or cash, partial allowed.
- Balance = billed − paid.

Do **not** hard-wire the database and screens as “MilkApp.” Milk is the first pack of items and copy. Adding “kirana udhaar” later should be new items and maybe a mode switch — not a rewrite. Data management for debtors (who owes, aging, history) is the long-term asset.

v1 does **not** ship a general kirana POS. It ships milk + extras with a model that is not a dead end.

---

## WhatsApp Business (v1, full)

- Outbound templates: invite, tomorrow’s skip/order ack, “confirm today’s delivery,” weekly/monthly summary, bill, UPI link.
- Inbound: `2L`, `skip`, extras, tied to registered number.
- Vendor can run collection without a second cash trip.
- Helper/family can still *read* WhatsApp even if we no longer assume the vendor is illiterate.

---

## Monetization (subscription — keep this in scope)

You make money from **vendors**, not from households.

Design so this is not bolted on later:

- **Vendor tenant** with a plan: trial → paid subscription (monthly/yearly).
- **Households are free** and belong to a vendor. They do not subscribe.
- **Gating** that is easy to change: e.g. max households, WhatsApp reminders, UPI collect links, extra items, reports. Exact prices/limits can wait; the **hooks** cannot.
- **UPI collection fees** are separate from your subscription (gateway charges). Do not silently eat collections as your revenue unless you later choose a “pay-in” cut — v1 revenue story is **SaaS subscription**.
- Vendor can keep using the ledger if a household never joins; you still charge the vendor.

Empty state on day one is: vendor just subscribed (or in trial), zero households, “add from contacts.”

---

## Platform and quality bar

- **Android only** for v1 (phones the vendor and household already have). No iOS, no web.
- One app, two roles. Later a web version is a port, not a current surface.
- Google login for vendors, login links for homes and helpers. Roles: vendor owner, optional helper, household.
- Real database: vendor → debtors → items → entries → invoices/payments. Linked. Audit of who wrote what.
- Offline morning marking, then sync.
- Hindi + English, large type, 5:30am glanceable, cheap Android.
- Modern UI — not a government form, not a WhatsApp wrapper.

Not in v1: dairy-plant/fat billing, cattle, marketplace of random vendors, GST e-invoicing, loans, iOS, web.

---

## Success

1. Kitchen calendar is no longer the source of truth.
2. Vendor punches the round himself in 30 seconds a house.
3. Adding 40 households is “pick from contacts,” not a data-entry project.
4. Month-end argument shrinks; skip days actually drop off the morning list.
5. Collection can be a WhatsApp UPI link.
6. You can charge the vendor a subscription without rewriting the app.
7. The same debtor book can later hold grocery udhaar without throwing milk away.

---

## After you confirm

1. Design: Android app architecture, data model (debtor-first), auth, WhatsApp intent-vs-actual, UPI, subscription/tenancy, onboarding from contacts.
2. Then build — real backend, real auth, linked ledger → bill → payment.

No code until you say this is the product. Other changes can still land; this is the current picture, not a frozen spec.
