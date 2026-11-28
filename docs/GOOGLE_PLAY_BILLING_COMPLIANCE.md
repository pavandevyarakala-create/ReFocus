# Google Play Billing Policy & Alternative Billing (User Choice Billing) Compliance Report — Re:Focus

## Executive Summary

Re:Focus delivers digital focus-habit gating, short-form feed halting, and attention-protection services. Under Google Play's Developer Program Policies, digital features, subscription gating, and app-unlock mechanisms are categorized as digital content and services.

This document details the compliance architecture for Re:Focus regarding Google Play Billing, specifically under the **User Choice Billing (UCB)** framework applicable to users in India, and provides technical and procedural guidance for production release.

---

## 1. Regulatory Context & India User Choice Billing (UCB)

### 1.1 The Legal and Policy Framework
- In response to directives issued by the Competition Commission of India (CCI), Google permits developers distributing apps to users in India to offer an alternative in-app billing system alongside Google Play's billing system.
- This program is officially designated as **User Choice Billing (UCB)**.
- Re:Focus utilizes Razorpay as its recurring AutoPay (UPI e-Mandate and Card recurring) engine in India.

### 1.2 Eligible Scope
- **Geographic restriction:** Alternative billing is available exclusively to users located in India making purchases within the app.
- **Service category:** Digital subscriptions (e.g., Re:Focus 7-day introductory access and recurring monthly membership) qualify for UCB.
- **Platform requirements:** Compliant integration requires presenting both options when alternative billing is active on Google Play distributions.

---

## 2. Mandatory Policy Requirements for User Choice Billing

To remain compliant with Google Play Policies while operating Razorpay alternative billing in India:

### 2.1 The Choice Screen
- When a user initiates subscription checkout, they must be presented with a neutral, equitable choice screen:
  1. **Google Play Billing** (processed via Google Play payment methods: Play Balance, UPI, Net Banking, Cards).
  2. **Alternative Billing (Razorpay)** (processed via UPI AutoPay, Debit/Credit Card recurring mandates).
- Neither option may be deceptively pre-selected, hidden, or characterized negatively.

### 2.2 Pricing and Terms Transparency
- All pricing terms must be unambiguously disclosed prior to purchase authorization:
  - **Introductory Payment:** Explicitly state ₹2 for 7 days of introductory access.
  - **Recurring Debits:** Explicitly state ₹29/month recurring AutoPay thereafter (or ₹19/month for the first 3 billing cycles when an authorized coupon is redeemed).
  - **Billing Frequency:** Clearly mark billing cycle as monthly.
  - **Cancellation:** Provide prominent instructions on how to cancel (via in-app Settings $\to$ Manage Membership or via Razorpay/UPI mandate management in the user's UPI app).

### 2.3 Service Fee Differential
- Google Play applies a service fee on in-app transactions:
  - For standard Google Play Billing: typically 15% (for the first \$1M USD under the 15% tier) or 30%.
  - For Alternative Billing (UCB): Google discounts the service fee by **4%** (e.g., 11% instead of 15%, or 26% instead of 30%).
- Developers must report alternative billing transactions to Google using Google Play's Alternative Billing APIs or the Google Play Console reporting tools.

### 2.4 Consumer Protection & Data Privacy
- **Payment Security:** All payment credentials (card details, UPI PINs, bank accounts) must be collected strictly by the PCI-DSS Level 1 certified payment gateway (Razorpay). Neither the Android application nor the Cloudflare Worker backend captures or stores sensitive payment credentials.
- **Customer Support:** The app must provide direct access to customer support and billing inquiries.
- **Refund Policy:** Clear refund terms must be accessible within the app's Terms of Service and Settings.

---

## 3. Re:Focus Implementation Architecture

### 3.1 Backend & Entitlement Architecture Parity
The Re:Focus subscription backend is decoupled from the payment provider:
- **Authoritative Entitlement Store:** Cloud Firestore `/users/{uid}/subscription/status`.
- **Cryptographic Leases:** The Cloudflare Worker issues ECDSA-signed offline `AuthorizationToken` leases regardless of whether the underlying subscription originated from Google Play Billing or Razorpay.
- **Unified Domain Models:** Android domain models (`SubscriptionInfo`, `SubscriptionState`, `AccessState`) observe the backend entitlement status and operate identically across all payment rails.

### 3.2 Dual-Billing Integration Architecture
When releasing on Google Play with UCB:
```
                                 [ User Taps Subscribe ]
                                            │
                                            ▼
                          [ Google Play Choice Dialog / Screen ]
                                  ┌─────────┴─────────┐
                                  ▼                   ▼
                     [ Google Play Billing ]    [ Alternative Billing ]
                     (Play In-App Purchase)           (Razorpay)
                                  │                       │
                                  ▼                       ▼
                       [ Google Play Receipt ]    [ Razorpay Mandate ]
                                  │                       │
                                  ▼                       ▼
                      [ Worker: Verify Play ]   [ Worker: Verify Rzp ]
                                  └─────────┬─────────┘
                                            ▼
                             [ Cloud Firestore Entitlement ]
                                            │
                                            ▼
                            [ Authoritative Signed Lease ]
```

---

## 4. Operational Checklist for Play Store Submission

1. **Google Play Console Enrollment:**
   - Complete the "Alternative billing declaration" form in the Google Play Console for India.
   - Accept the Alternative Billing Terms of Service.

2. **In-App Disclosure Verification:**
   - Verify that `SubscriptionBottomSheet.kt` and `LockedAppScreen.kt` display exact pricing:
     - ₹2 upfront for 7 days.
     - ₹29/month standard recurring (or ₹19/month for 3 renewals with coupon).
     - Cancellation anytime in app Settings.

3. **Customer Support Channel:**
   - Ensure `support@refocus.app` or the in-app support link is functional and documented in `LegalContent.kt`.

4. **Terms of Service & Privacy Policy:**
   - Ensure the updated `LegalContent.kt` containing Section 4 (Introductory Access & Billing) and Section 7 (Payment Processing) is published on the external web policy URL required by Google Play Console.
