# REEL — Production Readiness Audit

| | |
|---|---|
| **Application** | REEL — Android package `com.reeltrak.app`, launcher label "Ticks", code/docs brand "Re:Focus" |
| **Audit date** | 2026-11-28 |
| **Branch audited** | `legacy-reel-increment-recovery` (working tree, including uncommitted changes) |
| **Version audited** | versionCode 5 / versionName 1.0.4, minSdk 26, targetSdk/compileSdk 36 |
| **Audit type** | Independent, read-only. No application source, config, test, or infrastructure was modified. |
| **Final verdict** | **NOT READY FOR PRODUCTION** (see §21) |

---

## Table of Contents

1. Executive Summary
2. Project Architecture
3. Feature Inventory
4. Skills and Documentation Reviewed
5. Critical Findings (P0 / P1)
6. Functional Bugs
7. Android and Lifecycle Audit
8. UI/UX Audit
9. Backend and Database Audit
10. Payments and Subscription Audit
11. Security and Privacy Audit
12. Performance and Battery Audit
13. Testing and QA Audit
14. Play Store and Release Readiness
15. Maintainability and Technical Debt
16. Missing Features and Product Improvements
17. Positive Findings
18. Complete Findings Register
19. Recommended Remediation Roadmap
20. Production Readiness Scorecard
21. Final Production Verdict
22. Audit Limitations
23. Final Verification Checklist

**Evidence conventions.**
- Android paths are relative to `app/src/main/java/com/reeltrak/app/` unless they start with `app/`, `worker/`, `public/`, `admin/`, or `docs/`.
- `RTS` means `services/ReelTrackerService.kt`.
- `W:` means `worker/src/index.js`.

**Classification labels.**
- **Confirmed**: verified by reading the code path, or by running a tool.
- **Likely**: the code path strongly implies the behaviour, but it was not executed.
- **Potential risk**: depends on conditions not observable from the code.
- **Unverified**: could not be checked.

All findings are code-based unless they say otherwise. No device or emulator interaction was performed (see §22).

---

## 1. Executive Summary

### Overall assessment

REEL is technically ambitious. It is built with unusual care in some areas and has serious problems in others. The pieces:

- **Android app.** About 43,000 lines of Kotlin with Jetpack Compose, Hilt, Room and DataStore. An AccessibilityService detects Instagram Reels and YouTube Shorts. A floating overlay counter, daily limits and a premium "Strict Mode" eject the user from the feed.
- **Backend.** One Cloudflare Worker file of about 11,100 lines. It handles Razorpay subscriptions, webhooks, backup/restore, account deletion, coupons and signed offline entitlement leases.
- **Database.** Firestore, behind owner-scoped security rules.

The engineering investment is visible:
- 1,374 Android unit tests and 488 Worker tests, all passing.
- An idempotent, transactional reel-count pipeline.
- ECDSA-signed entitlement leases.
- A monotonic, server-anchored clock.
- Strict Firestore rules.

**The application is not ready for public release.**

### Biggest strengths
1. **Count persistence is transactional and idempotent.**
   - One Room transaction does an `UPDATE … +1` and writes an idempotency marker.
   - The ledger only advances after the database accepts the write.
   - A database failure produces no count rather than a phantom count.
2. **Entitlement is server-authoritative.**
   - Payment callbacks never unlock anything locally.
   - Firestore rules forbid client writes to subscription data.
   - Leases are signed with ECDSA P-256, and the lease cache is encrypted with a Keystore AES-GCM key.
3. **Webhook security basics are right.** HMAC is checked over the exact raw body with a constant-time compare, there is a compare-and-set claim per event, and the plan, currency and amount are validated.
4. **No foreground service, no battery-optimisation exemption, no exact alarms, no boot receiver.** The app relies correctly on the system-bound accessibility service.
5. **Strict release hygiene.**
   - R8 and resource shrinking are on.
   - `v/d/i` logs are stripped.
   - Cleartext traffic is blocked.
   - Release builds never fall back to debug signing.
   - The build enforces separation between production and staging environments.

### Biggest weaknesses and most serious risks
1. **Play Payments policy (P0).** Digital subscriptions are sold only through Razorpay. There is no Google Play Billing and no User Choice Billing integration, although the project's own compliance document requires both.
2. **Webhook event-ordering logic is broken (P0/P1).**
   - The "stale event" guard compares entity creation timestamps against the server's own `updatedAt`.
   - As a result, refunds, halts, cancellations and lost disputes are probably acknowledged and then discarded, so the user keeps premium and the mandate keeps billing.
   - Renewals and server-side reconciles can also be dropped, so paying users can lose access.
3. **Cross-user data read (P1).** `/api/restore/chunk` does not validate `backupId`. That allows path traversal to another user's `daily_data`.
4. **Committed secret (P1).** A Razorpay test key secret is in six tracked Markdown files and pushed to `origin/main`.
5. **Tracking engine reliability (P1).**
   - There is an ABBA lock-order deadlock between the ledger and the session manager, which can cause an ANR and freeze tracking.
   - Content and scroll events from every app on the device reach the analysis queue, which drains battery and has privacy implications.
   - The YouTube Shorts viewing-time limit is never enforced, so a paid feature is missing.
   - Any available Play update is treated as mandatory: the app locks and counts are dropped.
6. **Misleading disclosures (P1).**
   - The public Terms and Privacy pages advertise ₹79/month and a free trial with "no payment details".
   - The app charges ₹2 then ₹39 or ₹349 and has no free trial.
   - Onboarding says "100% on device. No … data uploads", but daily data syncs to Firestore.
   - One accessibility-permission path skips the prominent disclosure.
7. **Subscription UX defects (P1).**
   - Cancelling checkout re-opens it on every resume.
   - "₹2 for 7 days" is shown to users who are not eligible.
   - Renewals get no grace period.
   - Yearly subscribers are shown as monthly.
8. **Zero operational visibility.** There is no crash reporting, analytics, monitoring or alerting in either the app or the Worker.
9. **Lint gate fails.** `lintProdRelease` reports 2 errors (`MissingPermission`).

### Is the app ready for public release?
**No.** There are 2 P0 and 20 P1 findings (see §18). Several of them are policy blockers that would likely cause Play rejection or removal, or are financial-integrity defects. See §21.

### Finding counts

| Severity | Count |
|---|---|
| P0 — Critical | 2 |
| P1 — High | 20 |
| P2 — Medium | 39 |
| P3 — Low | 28 |
| P4 — Optional | 11 |
| **Total** | **100** |

---

## 2. Project Architecture

### 2.1 Repository structure
The repository root mixes product code with a lot of unrelated material. It is also stored inside a OneDrive-synced folder.

| Path | Contents |
|---|---|
| `app/` | The only Gradle module (`:app`). Kotlin and Compose. |
| `worker/` | Cloudflare Worker: `src/index.js` (11,101 lines), `src/couponSystem.js` (663), tests, `wrangler.jsonc` |
| `firestore.rules`, `firestore.indexes.json`, `firebase.json`, `.firebaserc` | Firebase project `refocus-504119` |
| `public/` | Firebase Hosting site: index, privacy, terms, support, delete-account and data-deletion pages |
| `admin/index.html` | Coupon admin console. Not deployed; runs from localhost:8000. |
| `docs/` | 120+ Markdown audit, remediation and plan documents, plus architecture docs |
| Root `*.md` | 12 more audit reports |
| Unrelated assets | ~50 Blender `.blend` files (~350 MB: "ArdenKite_SERAPH_…", "Transformer"), `Phase7_*` render folders, `video_production/`, `refocus-ad/`, `temp_repos/`, `reconstructed_old_subsystem/`, `.venv/`, an unrelated PDF form, screenshots, `old_runner.mjs` (1.2 MB) |
| Tracked build artefacts | `app/release/*.apk`, `app/prod/release/*.apk`, `app/staging/release/*.apk`, baseline-profile `.dm` files, `.gradle/` caches. `.gradle/` is gitignored but tracked anyway. |
| Tracked sensitive archive | `app/src/staging/certificates.zip`, containing three `.der` certificates (public certificates, not keys) |

Git history has only 6 commits, `.git` is 672 MB, and there are 13 garbage temp objects.

### 2.2 Technologies and toolchain

| Item | Value |
|---|---|
| Language | Kotlin 2.0.0, JVM 17 |
| Build | AGP 8.6.1, Gradle 8.7, KSP 2.0.0-1.0.21 |
| UI | Jetpack Compose (BOM 2024.05.00), Material 3, Navigation Compose 2.7.7, Coil 2.6.0 |
| DI | Hilt 2.51.1 (+ hilt-work) |
| Persistence | Room 2.6.1 (schema v14, WAL), DataStore Preferences 1.1.1, SharedPreferences |
| Background | AccessibilityService (system-bound), WorkManager 2.9.0 |
| Backend SDKs | Firebase BoM 33.1.2 (Auth, Firestore, App Check Play Integrity / debug), Credential Manager 1.2.2 + googleid 1.1.1 |
| Payments | Razorpay Checkout 1.6.38 |
| Networking | OkHttp 4.12.0 |
| Updates | Play In-App Updates 2.1.0 |
| Tests | JUnit 4, Robolectric 4.13, coroutines-test |
| Not present | Crashlytics, Analytics, Sentry, Play Billing Library, LeakCanary, baseline-profile generator module, CI workflows |

Many dependencies are about two years behind current releases. Lint reports 18 `GradleDependency` warnings.

### 2.3 Build variants

- **Flavour dimension `environment`.**
  - `prod`: Worker `refocus-razorpay-worker…workers.dev`, Firebase project `refocus-504119`.
  - `staging`: application ID suffix `.staging`, staging Worker. The Firebase project comes from a property or environment variable and defaults to a placeholder.
- **Build types.** `debug`, and `release` with minify, resource shrinking and signing from environment variables or properties. Release is never debug-signed.
- **Custom tasks.** `validateProdEnvironment`, `validateStagingEnvironment`, `requireProdReleaseSigning` (wired to `bundleProdRelease`), `verifyReleaseSigning`.

### 2.4 Android components (manifest)

| Component | Details |
|---|---|
| Permissions | `INTERNET`, `SYSTEM_ALERT_WINDOW`, `POST_NOTIFICATIONS` |
| `MainActivity` | Exported launcher activity; Razorpay `PaymentResultWithDataListener` |
| `ReelTrackerService` | AccessibilityService, protected by `BIND_ACCESSIBILITY_SERVICE` |
| `InitializationProvider` | Not exported; the WorkManager initializer is removed so Hilt can supply the WorkerFactory |
| Accessibility config | Events: viewScrolled, windowStateChanged, windowContentChanged, viewFocused. Flags: includeNotImportantViews, retrieveInteractiveWindows, reportViewIds. `canRetrieveWindowContent=true`, `notificationTimeout=0`. **No `packageNames` filter.** |
| Backup | `allowBackup=true`. Full-backup and data-extraction rules include all `database`, `file` and `sharedpref` domains. |

### 2.5 Application architecture
This is a single-module app, split into packages in a layered style: `core`, `data`, `domain`, `features/*`, `services`.

**Tracking pipeline**

1. **Event intake.** `RTS.onAccessibilityEvent` runs on the main thread. It applies a System UI guard, updates `DirectionStateManager` (scroll direction and feed transition token), applies a relevance filter, then queues a `TrackingAnalysisRequest` into `LatestStateAnalysisQueue` (conflated, single consumer on `Dispatchers.Default`).
2. **Snapshot analysis.** `processLatestUIState` reads `rootInActiveWindow` and runs `InstagramDetectorV2` or `YouTubeDetectorV2`. These do a bounded BFS and produce a `DetectionSnapshot` carrying a `SemanticFingerprint` (creator, caption, audio).
3. **Ledger.** `TransitionLedger.process` checks history and authorisation.
4. **Persistence.** `DayManager.acceptReelTransition` runs a Room transaction, which increments the count and writes the idempotency marker.
5. **UI.** `DayManager.currentDayStats` drives the overlay (`FloatingCounterManager`), daily-limit and Strict Mode enforcement, and notifications.

**Entitlement**

1. The Firestore listener on `users/{uid}/subscription/status` feeds `SubscriptionRepositoryImpl`, then `SubscriptionManager.accessState`.
2. `SubscriptionManager` combines the Firestore state with `SubscriptionTimeAuthority` (a monotonic, server-anchored clock) and `AppAuthorizationManager` (the signed lease from `/api/subscription/lease`).
3. The result gates Strict Mode, analytics, calendar and limits.

**Payments**

1. The UI calls `RazorpaySubscriptionPurchaseServiceImpl`.
2. The service calls Worker `/api/create-subscription`, opens Razorpay Checkout, then calls `/api/verify-subscription`.
3. Razorpay webhooks reach the Worker, which writes Firestore. The client listener then picks up the new state.

**Backup and restore.** Manual only, through Worker endpoints: chunked uploads, a restore journal, and a `RestoreAckWorker`. Firestore is otherwise used only for account-status listeners and backup-status listeners.

**Account isolation.** Room rows are partitioned by `account_scope`: `SHA-256(uid)` for signed-in users, `'local'` for guest / Free Mode. DataStore keys are scoped `account_<scope>_*`, with fallback to global keys (see F-041).

### 2.6 Backend integrations

| Integration | Purpose |
|---|---|
| Firebase Auth | Google sign-in through Credential Manager |
| Firestore | Subscription state (server-written), account status, `daily_data` (client-written, owner-scoped), backup snapshots, coupons, event logs |
| Firebase App Check | Play Integrity. The Worker runs it in **audit** mode in production. |
| Cloudflare Worker | All payment, entitlement, backup and deletion APIs; daily cron at 03:00 for account purges |
| Razorpay | Subscriptions, UPI AutoPay / card mandates, webhooks |
| Play In-App Updates | Forced immediate updates (see F-012) |
| Firebase Hosting | Legal and support pages, and a web account-deletion portal |

---

## 3. Feature Inventory

**Verification column.**
- **C**: code-traced.
- **T**: covered by passing unit tests.
- **D**: device-verified. **No feature is device-verified.**

| # | Feature | Implementation | Depends on | Functional assessment | Verification |
|---|---|---|---|---|---|
| 1 | Onboarding (7 steps + premium screen) | `features/onboarding/ui/OnboardingScreen.kt` (3,081 lines), `OnboardingViewModel` | DataStore, `PermissionSetupManager` | Works in code. Long; Skip only on step 4. Copy contradicts the privacy policy (F-017). | C, T |
| 2 | Permission setup (3 separate implementations) | `OnboardingScreen` step 6, `PermissionSetupScreen.kt`, `PermissionSetupWizardScreen.kt`, `core/permission/PermissionSetupManager.kt` | Settings intents | One path skips the accessibility disclosure (F-016). Notifications are hard-required (F-033). | C, T |
| 3 | Google sign-in / Free Mode | `core/auth/GoogleAuthManager.kt`, `features/auth/LoginViewModel.kt` (1,334 lines) | Credential Manager, Firebase Auth, Worker | Sound Credential Manager use. A failed sign-in can leave Firebase half signed in (F-044). | C, T |
| 4 | Reel detection: Instagram | `services/tracking/engine/detector/InstagramDetectorV2.kt`, `InstagramAntiChimericFilter.kt` | Accessibility tree, IG resource IDs | Works under the assumptions made. Fragile IDs, English heuristics, same-creator undercount, chimeric double-count (F-035, F-036, F-039, F-079). | C, T |
| 5 | Reel detection: YouTube Shorts | `YouTubeDetectorV2.kt` | YT resource IDs | Works under the assumptions made. Same caveats; two-sample stability check can be bypassed through the token path (F-036). | C, T |
| 6 | Ad exclusion | `AdClassifier.kt` | English strings | English-only. "Paid partnership" content is treated as an ad and never counted (F-039). | C, T |
| 7 | Counting and deduplication | `TransitionLedger.kt`, `DayManager.kt`, `DailyReelDataDao.kt` | Room | Transactional and idempotent. Deadlock risk (F-008). 10-entry history. | C, T |
| 8 | Floating overlay counter | `services/FloatingCounterManager.kt`, `services/overlay/**` | SYSTEM_ALERT_WINDOW | Clean attach/detach lifecycle. Uses `TYPE_APPLICATION_OVERLAY` where `TYPE_ACCESSIBILITY_OVERLAY` would do (F-080). Count never decreases on the same day (F-037). | C, T |
| 9 | Daily limit and reminders | `DayManager`, `ReelNotificationManager` | Notifications | Works. Duplicate "limit reached" notifications (F-032). | C, T |
| 10 | Strict Mode (eject on limit) | `RTS` enforcement, `StrictModeEnforcementGate.kt` | Premium entitlement | Serialised and robust gate. Can be bypassed through the platform toggles (F-031). Notification spam (F-032). | C, T |
| 11 | Reels viewing timer / cooldown | `CumulativeReelsViewingTimerManager.kt` | — | Instagram works. **YouTube never enforced and accrues time while away** (F-011). | C, T |
| 12 | Dashboard (today, streak, goal, weekly graph, badges) | `features/dashboard/**`, `DashboardViewModel.kt` | Room, DataStore | Streak and badges capped by a 91-day window, so 100- and 365-day badges cannot unlock (F-040). | C, T |
| 13 | Analytics / Calendar history | `features/analytics/ui/*` | Entitlement | Shows the paywall while access is INITIALIZING (F-063). | C, T |
| 14 | Settings (appearance, platforms, limits, counter style) | `features/settings/**` | DataStore | Settings leak between accounts (F-041). | C, T |
| 15 | Manual cloud backup / restore | `LocalBackupRepositoryImpl`, `LocalRestoreRepositoryImpl`, `SyncManager`, `RestoreAckWorker` | Worker, entitlement | Carefully built. IST date bug (F-070), lost ACKs (F-071), counting blocked during restore (F-072). | C, T |
| 16 | Subscription purchase (Razorpay) | `RazorpaySubscriptionPurchaseServiceImpl.kt`, `SubscriptionScreen.kt`, `SubscriptionBottomSheet.kt` | Worker, Razorpay | Policy blocker (F-001). Checkout re-open loop (F-013). Wrong intro-price display (F-014). | C, T |
| 17 | Subscription management / cancel / restore | `SubscriptionScreen`, `MembershipSurface`, Worker | Worker | Cancelled-in-period users see the paywall (F-047). Restore does not persist server-side (F-006). | C, T |
| 18 | Coupons | Worker `couponSystem.js`, `/api/coupon/validate` | Firestore | Validated server-side. Full collection scans (F-055). Admin deactivate broken (F-056). | C, T |
| 19 | Offline entitlement lease | `AppAuthorizationManager.kt`, Worker `/api/subscription/lease` | Keystore | Sound crypto. Lease valid up to a year and cannot be revoked (F-052). | C, T |
| 20 | Account deletion (in-app and web portal) | `SettingsScreen`, `AccountRepositoryImpl`, `public/delete-account.html`, Worker cron | Worker | Silent failure, no local wipe, purge may exceed limits, not all collections purged (F-020, F-054, F-087). | C, T |
| 21 | In-app updates | `core/update/InAppUpdateManager.kt`, `MandatoryUpdateScreen.kt` | Play Core | Every update is mandatory and blocks counting (F-012). | C, T |
| 22 | Notifications | `services/notifications/ReelNotificationManager.kt` | POST_NOTIFICATIONS | Channels and immutable PendingIntents are fine. Spam, unhandled extra, launcher small icon (F-032, F-083, F-082). | C, T |
| 23 | App tour | `core/tour/TourCoordinator.kt`, `features/tour/ui/TourOverlay.kt` | — | Works; state resets on rotation (minor). | C |
| 24 | Legal screens | `features/legal/**` | — | In-app legal text is more accurate than the hosted pages (F-017). | C |
| 25 | Widgets | — | — | **Not implemented.** | C |
| 26 | Situational notifications | `SituationalNotificationEngine.kt` | — | Dead code: never invoked. | C |
| 27 | TikTok tracking | `SessionManager.TRACKED_PACKAGES` | — | Package listed but no detector exists: half-implemented (F-079). | C |

---

## 4. Skills and Documentation Reviewed

### 4.1 Skills discovered

Location: `.agents/skills/`. There is no `.claude/`, `.codex/` or `.github/` directory, and no `CLAUDE.md`, `AGENTS.md` or `GEMINI.md` exists. Skills found:

- `android-accessibility`
- `animate-compose` (empty directory, plus a loose `.md` file)
- `compose-expert`
- `design-motion-principles`
- `frontend-design-review`
- `jetpack-compose-audit`
- `mobile-android-design`
- `mobile-design`
- `mobile-design-ruben`
- `mobile-ui-ux-designer`
- `ui-android`
- `ui-animation`
- `ui-ux-pro-max`

User-level skills (`design-taste-frontend`, `find-skills`) are web-oriented and are not relevant.

### 4.2 Skills read and how they shaped the audit

| Skill | Files read | Influence |
|---|---|---|
| `jetpack-compose-audit` | `SKILL.md`, `references/scoring.md` (other references skimmed by the UI sub-audit) | Structured the Compose review: performance, state, side effects, API quality, splash/launch resources. Its rule against judging from grep hits alone is why counts were backed by file reads. The compiler-reports step was skipped (no Compose compiler metrics were generated). |
| `android-accessibility` | `SKILL.md` | Thresholds used: 48dp touch targets, 4.5:1 / 3:1 contrast, content-description rules, semantics roles and state. Produced F-061, F-064, F-065. |
| `ui-android` | `SKILL.md`, `ban-patterns.md`, `verification.md` | Verification greps (literal dp/sp/Color, infinite motion, dark-mode parity, empty/loading/error states). Produced F-062, F-066, F-091. |
| `mobile-android-design` | `SKILL.md` | Material 3 theming, dynamic colour, adaptive layouts (findings in §8, P4). |

Not applied: `compose-expert` (overlaps with the above), the motion and animation skills (motion is not a production-readiness concern here), and the web design skills.

### 4.3 Project documentation reviewed

| Document | Notes |
|---|---|
| `docs/GOOGLE_PLAY_BILLING_COMPLIANCE.md` | Mandates a User Choice Billing choice screen. **Not implemented** (F-001). |
| `docs/SUBSCRIPTION_SPECIFICATION.md`, `docs/TRIAL_AND_ACCESS_MODEL.md` | Describe a "free trial", which the code does not offer. |
| `docs/PAYMENT_FLOW_SOURCE_OF_TRUTH.md` | Describes ₹99 one-time / 28 days, which contradicts the code (F-090). |
| `docs/architecture.md`, `codebase_map.md`, `accessibility_service.md`, `overlay_architecture.md`, `database.md`, `state_management.md` | Read for intent. Partly stale (the 750 ms dwell is documented, but production uses 0). |
| ~110 historical audit and remediation reports | Sampled. Several contain the committed Razorpay test secret (F-007). Earlier reports claimed readiness; this audit does not rely on them. |

**Missing resources:** a README at the repository root, a CI configuration, a contribution guide, a release runbook tied to real infrastructure, and a store listing draft.

---

## 5. Critical Findings (P0 / P1)

Full detail for every finding is in §18. This section summarises the release-blocking set.

### P0 — Critical

**F-001 — Digital subscriptions sold only through Razorpay; no Google Play Billing or User Choice Billing integration**
- **Classification:** Confirmed compliance issue.
- **Evidence:**
  - `app/build.gradle.kts:182` declares `com.razorpay:checkout:1.6.38`.
  - A grep for `billingclient`, `UserChoice` or `AlternativeBilling` across `app/` returns nothing.
  - `docs/GOOGLE_PLAY_BILLING_COMPLIANCE.md` §2.1 requires a Play/Razorpay choice screen.
  - `features/subscription/ui/SubscriptionScreen.kt:318` offers only "AutoPay via Razorpay".
- **Impact:** Play Payments policy requires Play Billing for digital features, or enrolment in User Choice Billing (India) with the Play Billing Library APIs and external transaction reporting. Likely outcomes are rejection or removal and a strike on the developer account. The whole revenue model is blocked on Play.
- **Fix:** Integrate Play Billing Library v7+ with User Choice Billing (India), show the choice screen, report alternative-billing transactions, and add server-side Play purchase verification. Alternatively, move fully to Play Billing.

**F-002 — Webhook "stale event" guard discards refunds, halts, cancellations and disputes (revocations never applied)**
- **Classification:** Likely bug. The logic was confirmed by reading the code; behaviour against real Razorpay payloads was not executed.
- **Evidence:**
  - `W:4898-4964` `extractAuthoritativeEventTimeMs` prefers, in order: the entity `updated_at`, then `created_at`, then `current_start`, then the subscription `created_at`, then the payment `created_at`. The webhook's own `created_at` comes last.
  - `W:4984-4991` `isEventStale` treats any event older than the stored `updatedAt` as stale.
  - Razorpay subscription, payment and refund entities carry creation timestamps, not update timestamps. So the computed "event time" is the original creation time, which is earlier than the `updatedAt` written by the activation itself.
  - Callers: `W:5282, 5322, 5363, 5438, 5482, 5556`.
  - Test fixtures invent `updated_at` on subscription entities (`worker/test_runner.mjs:2792, 2970, 5879`), which hides the bug.
- **Impact:**
  - `subscription.halted`, `cancelled`, `pending` and `completed`, `refund.processed`, and every dispute event after the first are acknowledged with HTTP 200, marked COMPLETED, and change nothing.
  - Refunded and charged-back users keep premium until the period ends (up to a year on yearly plans).
  - Lost disputes never cancel the mandate.
  - This is direct financial loss and chargeback risk with the payment provider.
- **Fix:**
  - Use the webhook's top-level `created_at` (or the payment `created_at` for charges).
  - Compare it only against `lastEventTimestamp`, never against server-written `updatedAt`.
  - Add tests with real Razorpay sample payloads.
  - Alert on every ignored or stale outcome.

### P1 — High

| ID | Title | Class | Key evidence |
|---|---|---|---|
| F-003 | Renewal `subscription.charged` can be dropped as stale after `ensure-subscription` marks EXPIRED at the cycle boundary, so the paying user is locked out | Likely | `W:~7568-7580`, `W:6205`, `W:4984-4991` |
| F-004 | Promo renewal amount check is off by one when `/verify` wins the activation race; the ₹29 cycle is rejected as `ignored_amount_mismatch` | Likely | `W:6158-6166`, `W:5213-5218` |
| F-005 | (merged into F-003 and F-006) | — | — |
| F-006 | Server-initiated reconciles (ensure, restore, cancel) pass no event time, so `isEventStale` fails closed and nothing is written, yet the API returns `success:true` | Likely | `W:4972-4974`, `W:7436, 7549, 8650, 8674, 8833, 8877-8900` |
| F-007 | Razorpay **test** key secret committed in 6 tracked Markdown files and pushed to `origin/main` | Confirmed | `BACKEND_FIREBASE_SECURITY_AUDIT.md`, `SECURITY_RECONNAISSANCE.md`, `docs/BACKEND_FIREBASE_SECURITY_AUDIT.md`, `docs/SECURITY_RECONNAISSANCE.md`, `docs/FINAL_SECURITY_THREAT_MODEL_AND_REMEDIATION_ROADMAP.md`, `docs/FIREBASE_BACKEND_ATTACK_SURFACE_SECURITY_AUDIT.md`. Value not reproduced. |
| F-008 | ABBA lock-order deadlock between `TransitionLedger` and `SessionManager`; can ANR the main thread and stop tracking | Confirmed (lock analysis) | `TransitionLedger.kt:486` → `notifyTransitionCommitted:624` → `SessionManager.incrementReel` (lock at :139). Reverse path: `SessionManager.transitionTo` (lock at :46, `onStateChanged` at :68) → `RTS:2177 transitionLedger.clearActive()` (lock at `TransitionLedger.kt:725`), triggered from the screen-off receiver (`RTS:305-313`, `RTS:341`) |
| F-009 | Cross-user backup read: path traversal through an unvalidated `backupId` in `/api/restore/chunk` | Likely vulnerability | `W:10739` reads `backupId` from the query; `W:10790` → `fetchSnapshotRecords` → `users/${uid}/backup_snapshots/${backupId}` (`W:1520`) → `new URL(...)` (`W:1363`), which normalises `../`. No check that `backupId` matches the claim's pinned snapshot. |
| F-010 | Accessibility service receives and processes content and scroll events from **every app** | Confirmed | `res/xml/accessibility_service_config.xml` has no `packageNames` and `notificationTimeout=0`. Untracked-app events fall through to `processingQueue.request` (`RTS:805-829`). `directionManager.updateDirection` runs before filtering (`RTS:714`). |
| F-011 | YouTube Shorts viewing-time limit is never enforced, and its timer accrues while the screen is off or the user is in another app | Confirmed | `RTS:1793` (`snapshot.platform == "Instagram"`), `RTS:1802`. Screen-off pauses only the IG timer (`RTS:311,319`). |
| F-012 | Any available Play update is treated as mandatory: full app lock and **reel counting disabled** | Confirmed | `core/update/InAppUpdateManager.kt:114-115` (no `updatePriority` or staleness check), `:190-193` (cancel leaves the app locked), `RTS:2030-2032` (`incrementProductionCount` rejected) |
| F-013 | Cancelling Razorpay checkout makes it re-open automatically on every resume | Confirmed | `data/services/RazorpaySubscriptionPurchaseServiceImpl.kt:355-361` (the recovery record is kept on cancel), `:104-112`, `:606-622` (`"CREATED"` → `openRazorpayCheckout`) |
| F-014 | "₹2 for 7 days" is displayed to users who are not eligible for the intro offer, who are then charged full price | Confirmed | `SubscriptionScreen.kt:303,727`, `MembershipSurface.kt:367`, `LockedFeatureScreen.kt:242`. The server charges full price when the trial is used (`W:8011-8015`). Recovery always reports `amount:200` (`W:8822`). |
| F-015 | No billing grace period at renewal; paying users are locked from `currentPeriodEnd` until the webhook arrives | Likely | `data/remote/dto/CloudSubscriptionDto.kt:232-233` (grace only when `cancelAtPeriodEnd`), `domain/managers/SubscriptionManager.kt:145-175` |
| F-016 | Accessibility prominent-disclosure gaps: one path opens Settings with no disclosure; disclosures omit the BACK/HOME automation; the consent button says "Open Settings" | Confirmed | `features/onboarding/ui/PermissionSetupScreen.kt:166-167`, `PermissionSetupWizardScreen.kt:299`, `OnboardingScreen.kt:281-286`, `res/values/strings.xml:4` |
| F-017 | Public pricing and privacy claims contradict the product: ₹79/month and a free trial needing no payment details; in-app "100% on device / no data uploads" | Confirmed | `public/terms.html:71-72`, `public/privacy.html:156,161`, `OnboardingScreen.kt:2486`, `:2168-2169`, `:285`. Actual: ₹2 intro, then ₹39/₹349; cloud sync to Firestore (`features/legal/data/LegalContent.kt:56`). |
| F-018 | No crash reporting, error monitoring, analytics or alerting in either the app or the Worker | Confirmed | No Crashlytics or Sentry dependency. No `observability` in `wrangler.jsonc`. Worker anomalies return 200 with only `console.*`. |
| F-019 | Release lint gate fails (2 errors) | Confirmed (executed) | `lintProdRelease`: `MissingPermission` VIBRATE at `features/subscription/ui/TicksPremiumCelebrationOverlay.kt:421,428` (also swallowed by `catch (_: Exception) {}`, so the haptic never works) |
| F-020 | Account deletion: failure is silent, sign-out can be cancelled, local data is never wiped, and the in-session status listener ignores PENDING_DELETION/DELETED | Confirmed | `features/settings/ui/SettingsScreen.kt:92-97` (`onFailure = {}`); `MainScreen.kt:538`; `MainScreen.kt:161-167`. `DailyReelDataDao.clearAll()` has no external caller. |
| F-021 | Notification permission and every core permission hard-gate the **entire** app, including Settings, account deletion and subscription management | Confirmed | `core/permission/PermissionSetupManager.kt:215-225`, `features/main/ui/MainScreen.kt:79-108`, `PermissionSetupWizardScreen.kt:90-95` |
| F-022 | Signed-in users upgrading from DB ≤ v13 see all history disappear (rows migrated to the `'local'` scope and never adopted) | Likely (conditional on ≤v13 having shipped) | `core/di/DatabaseModule.kt:175-243`, `LoginViewModel.kt:356` |

F-021 and F-022 are rated P1 because they block mandatory account management (a Play requirement) or risk data loss.

---

## 6. Functional Bugs

### 6.1 Confirmed bugs (non-P1)

| ID | Bug | Evidence | Severity |
|---|---|---|---|
| F-031 | Strict Mode bypass: turning a platform's tracking toggle off removes all enforcement, as often as the user likes | `features/settings/ui/SettingsScreen.kt:256-265`, `SettingsViewModel.kt:299-308`, `RTS:125-134, 160-164` | P2 |
| F-037 | Overlay count never decreases on the same date (account switch or restore), so Strict Mode can use another account's count | `RTS:403` `maxOf(currentState.count, totalToday)`; `RTS:1756-1757` | P2 |
| F-040 | Longest streak and 100/365-day badges are capped by the 91-day habit window | `features/dashboard/viewmodel/DashboardViewModel.kt:370-383` (`for (i in 0..90)`), `:423-444` | P2 |
| F-041 | Settings, badges, daily intent and limit flag leak between accounts (scoped reads fall back to global keys; some setters write global keys) | `data/repository/PreferencesRepositoryImpl.kt:200, 274, 286, 315, 470-481, ~490, 72-81, 551-560` | P2 |
| F-044 | A sign-in that fails the account-status check leaves Firebase signed in with the scope switched | `LoginViewModel.kt:653-677, 735` | P2 |
| F-046 | Yearly subscribers shown as Monthly with the wrong renewal price (Razorpay `plan_…` IDs map to MONTHLY) | `domain/models/SubscriptionInfo.kt:37-43`; Worker stores the Razorpay plan ID (`W:5034, 5185, 8443`) | P2 |
| F-047 | Users who cancelled but are still inside their paid period see the purchase paywall; Subscribe returns 409 | `SubscriptionScreen.kt:90-92` vs `CloudSubscriptionDto.kt:220` | P2 |
| F-053 | Cancelling account deletion does not re-enable the mandate that the deletion request cancelled | `W:6980-6989` vs `W:7024-7220` | P2 |
| F-056 | Admin coupon deactivation is unreachable: the router returns 405 for PATCH/PUT | `admin/index.html:341`, `W:5773` | P2 |
| F-063 | Analytics and Calendar show the paywall while access is `INITIALIZING` | `features/analytics/ui/AnalyticsScreen.kt:41-51`, `CalendarScreen.kt:59-61` | P2 |
| F-070 | Restore uses the IST date as "today" instead of the device's local date | `data/repository/LocalRestoreRepositoryImpl.kt:129, 139-141, 641, 681`; `SyncManager.kt:97-104` | P3 |
| F-071 | Restore ACK is silently dropped after sign-out or account switch (`Result.success()` without sending) | `core/sync/RestoreAckWorker.kt:64-75` | P3 |
| F-074 | Pending ejection notifications accumulate without bound when notifications are denied, then replay in a burst | `services/notifications/ReelNotificationManager.kt:528-539, 655-679` | P3 |
| F-081 | `open_strict_mode` notification extra is never handled | `ReelNotificationManager.kt:349`; `MainActivity` handles only `open_counter_appearance` | P3 |
| F-084 | Staging release builds always evaluate as `Tampered` (the package check ignores `.staging`) | `data/security/authorization/AppIntegrityManager.kt:138`, `SubscriptionManager.kt:131` | P3 |
| F-085 | OkHttp responses not closed (backup chunks, ensure-subscription, restore, cancel, account deletion) | `LocalBackupRepositoryImpl.kt:~395-401`, `SubscriptionRepositoryImpl.kt:340-356, 577, 613`, `AccountRepositoryImpl` | P3 |
| F-093 | `FinalSyncGrace` lease state is unreachable (contradictory expiry conditions) | `AppAuthorizationManager.kt:353` vs `AuthorizationToken.kt:65` | P4 |

### 6.2 Counting accuracy (likely bugs)

| ID | Issue | Evidence | Severity |
|---|---|---|---|
| F-035 | **Undercount.** Consecutive reels from the same creator are treated as one when either caption is empty or captions are similar (25+ characters within 8% Levenshtein, or a near-identical prefix). Typical cases: series posts, "Day 12 / Day 13". | `services/tracking/engine/model/DetectionSnapshot.kt:101-120, 204-205`; `data/local/entity/AcceptedReelTransitionState.kt:74-86` | P2 |
| F-036 | **Double-count.** Partially bound ("chimeric") Instagram snapshots can count twice because the anti-chimeric threshold is 0 in production. The YouTube two-sample stability check is bypassed by the transition-token path. | `InstagramDetectorV2.kt:58`, `InstagramAntiChimericFilter.kt:78`, `TransitionLedger.kt:586-587`; tests use 1000 ms (`BrainPalCountingParityTest.kt:193`) | P2 |
| F-039 | Ad and UI heuristics are English-only. "Paid partnership" organic content is classified as an ad and never counted. | `AdClassifier.kt:36-53, 86, 127-130`; `YouTubeDetectorV2.kt:273`; `InstagramDetectorV2.kt:232-235` | P2 |
| F-075 | Third-party overlay windows (chat heads, caller ID) and non-Motorola OEM system UI are treated as leaving the app, which ends the session | `RTS:762-766, 972-986` | P3 |
| F-076 | Backward time-zone shift merges two calendar days into one row | `DayManager.kt:323-325, 670-680` | P3 |
| F-095 | 10-entry dedup history (scrolling back more than 10 reels and forward again recounts them); the ledger is not cleared at midnight; dwell is 0, so quickly flicked reels can be missed between conflated samples | `TransitionLedger.kt:405`; `RTS:111` | P4 |

### 6.3 Edge-case failures

- **Restore blocks counting.** Reels scrolled during a slow multi-chunk restore are silently not counted (F-072, P3). `SyncManager.restoreFromCloud`, `LocalRestoreRepositoryImpl.kt:644`.
- **Account scope race.** Two writers of the account scope (`LoginViewModel` and `ReelTrackerService`). A teardown race can leave the uid scope active after sign-out, which rejects every reel (F-043, P2). `LoginViewModel.kt:242-256`, `RTS:541-555`.
- **Natural exit starts a cooldown.** Leaving reels voluntarily after the limit triggers a cooldown and an "ejected" notification (F-077, P3). `CumulativeReelsViewingTimerManager.kt:569-573`.
- **HOME escalation counter not reset.** The counter is not reset on app departure, so three separate re-entries minutes apart escalate to HOME (F-078, P3). `RTS:787`.

---

## 7. Android and Lifecycle Audit

### 7.1 Permissions

| Permission | Status |
|---|---|
| Accessibility (special) | Required. Disclosure gaps (F-016). Revocation leads to a full-app lock (F-021). No "Strict Mode disabled" alert when the service is turned off (F-073). |
| `SYSTEM_ALERT_WINDOW` (special) | Required for the overlay. Unnecessary: `TYPE_ACCESSIBILITY_OVERLAY` needs no permission and is not hidden by `HIDE_OVERLAY_WINDOWS` (F-080). |
| `POST_NOTIFICATIONS` (runtime, 33+) | Hard-required even though counting works without it (F-021). Permanent denial correctly routes to app settings. |
| `VIBRATE` | **Missing**, yet the app vibrates. The call fails silently (F-019). |
| Not requested (good) | `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`, `FOREGROUND_SERVICE*`, `SCHEDULE_EXACT_ALARM`, `RECEIVE_BOOT_COMPLETED`, `QUERY_ALL_PACKAGES`, `PACKAGE_USAGE_STATS` |

Permission state is re-checked on `ON_RESUME`. Guidance for sideload "restricted settings" exists.

### 7.2 Lifecycle

**Process death and restart**
- The active fingerprint and history are persisted in SharedPreferences, and missed transitions are recovered on cold start.
- Restarting the service does not recount the current reel.
- `onServiceConnected` is not idempotent: it launches about 12 collectors each time (F-096, P4).

**Device restart**
- No boot receiver is needed; the system rebinds enabled accessibility services.
- The day rollover cross-checks broadcasts against elapsed realtime.
- The subscription clock tracks reboots and locks after more than 2 offline reboots (F-051).

**Configuration change**
- Rotation only repositions the overlay.
- `remember`-based state is lost on recreation: start destination, tour, calendar month (F-097, P4).

**Force stop**
- The accessibility service stays disabled until the user re-enables it, which is a platform limitation.
- `docs/FORCE_STOP_MISSED_MIDNIGHT_RECOVERY.md` covers midnight recovery. It is not device-verified.

**Task removal**
- Unaffected, because the service is system-bound.

### 7.3 Threading and concurrency

- **F-008:** ABBA deadlock (P1).
- **F-034:** blocking database work.
  - `runBlocking(Dispatchers.IO)` runs inside the count path while holding `pipelineMutex` and the ledger lock (`DayManager.kt:655`).
  - Main-thread IPC: `rootInActiveWindow`, window iteration, and strict-mode root reads on `Dispatchers.Main` (`RTS:658, 691, 771, 921-970, 1806-1856`).
  - Code comments wrongly describe `onAccessibilityEvent` as running on a "binder thread" (`RTS:760, 778`).
  - Non-volatile fields are written from multiple threads (`ytStableCount`, `ytLastSeenFingerprint`, `consecutivePendingCount`, `pendingReanalysisJob`, `lastScrollFromIndex`).
  - Rated P2.

### 7.4 Compatibility

**Edge-to-edge**
- `enableEdgeToEdge()` is called and insets are applied.
- Predictive back is supported: Compose `BackHandler` is used and there are no `onBackPressed` overrides.

**Detection fragility**
- Detection depends on Instagram and YouTube resource IDs (`reels_viewer_root`, `clips_viewer`, about 15 YouTube ID substrings) and on English text. One app update can silently break counting (F-079, P3).
- There is no telemetry to detect this (F-018).

**OEM coverage**
- System overlays are only recognised for AOSP, IMEs and Motorola (F-075).
- Samsung and MIUI are not covered.
- `FloatingCounterSamsungDisplayTest` covers overlay positioning only.

**Other**
- Tablets and foldables: no adaptive layouts (P4).
- Dark mode: supported in Compose, but the cold-start window is cream (#FCF4E9) and there is no `values-night` (F-066, P2).
- Font scaling: high clipping risk (F-062).

### 7.5 Android compliance

| Area | Status |
|---|---|
| Exported components | Minimal and protected |
| PendingIntent flags | All `FLAG_IMMUTABLE` |
| Notification channels | Created, with legacy migration. Importance too high for low-value channels; lock-screen visibility PUBLIC (F-082, P3). Small icon is the full-colour launcher mipmap (F-083, P3). |
| Receivers | Screen-state receiver registered with `RECEIVER_EXPORTED`; should be `NOT_EXPORTED` (F-098, P4) |
| Foreground service | None, correctly |
| Data safety implications | Accessibility tree content is processed. Creator, caption and audio of viewed reels are stored in Room and SharedPreferences and logged at warn level in release (F-038). The Data Safety form must reflect "app activity / other user-generated content". |

---

## 8. UI/UX Audit

These findings come from reading the code. **Nothing was visually verified** (§22). The skills used are described in §4.

### 8.1 Design system
- **Three overlapping token and typography systems (F-064, P2).**
  - Material `ReFocusTypography`, also aliased as `GenesisTypography`.
  - `ReFocusTheme.Typography`.
  - `TicksTheme.Typography` / `Dimens`, with conflicting radii: Ticks 10/16 vs ReFocus 12/18.
  - Legacy `Genesis*` and `ReFocusLime*` aliases.
- **Usage counts across the codebase.**
  - Typography: MaterialTheme.typography 215, ReFocusTheme.Typography 64, TicksTheme.Typography 17.
  - 383 inline `fontSize`.
  - About 70 `Color(0x…)` literals outside the theme.
- **Duplicated screens (F-065, P2).**
  - 3 paywalls: `SubscriptionScreen` (1,091 lines), `SubscriptionBottomSheet` (1,685 lines), and an unused `LockedAppScreen`.
  - 3 permission flows.
  - 3 top bars.
  - These duplicates directly caused F-014 and F-016.

### 8.2 Accessibility
- **Contrast failures (F-061, P2).** Computed ratios:

  | Text | Background | Ratio |
  |---|---|---|
  | Light textMuted #8C8C8C | #FFFFFF | 3.36:1 |
  | Light textMuted #8C8C8C | #F1F3F5 | 3.02:1 |
  | Dark textMuted #727272 | #242424 | 3.23:1 |
  | Brand green #1DB954 as text | white | 2.59:1 |

  - Muted text is used 56 times, including the **11sp billing disclosure** (`SubscriptionBottomSheet.kt:527-534`).
- **Missing semantics (F-067, P2).**
  - 66 `.clickable`, but only one `Role`.
  - 0 `heading()`, 0 `liveRegion`.
  - The segmented theme control, nav dock items and calendar cells have no role or selected state.
  - The nav dock is read twice by TalkBack.
  - Calendar days rely on colour alone.
- **Touch targets under 48dp (F-068, P2).** Examples:
  - The shared top-bar back button is 32dp (`TicksComponents.kt:173-175`).
  - 40dp and 44dp buttons.
  - A "Retry" chip of about 28dp.
- **Font scaling (F-062, P2).** 81 font sizes under 12sp (down to 9sp), 376 fixed `.height(N.dp)`, only 17 `maxLines`. The bottom nav dock is a fixed 66dp with a 10.5sp label.

### 8.3 Content and copy
- **Localization (F-060, P2).** 2 string resources against about 350 literal UI strings. Billing and legal copy is hardcoded in composables.
- **Brand chaos (F-069, P3).** "Ticks" (launcher label, 72 strings), "REEL" (onboarding), "Re:Focus" (website, docs, Worker), "ReelTrak" (package). A reviewer comparing the store listing, disclosure and app will see three names.
- **Hardcoded price tables (F-045, P2).** At least four copies, with fallbacks that can show the wrong renewal price, e.g. `else -> "₹39 / mo"` for coupon users.
- **Cancellation path not named.** "Cancel anytime in Settings" does not say where (P4).

### 8.4 States and flow
- Paywall flashes during INITIALIZING (F-063).
- Onboarding is 7 steps plus a premium screen, with Skip only on step 4. Recommend letting users skip the narrative screens (P4).
- Dead UI: about 2,700 lines with zero references, for example `DailyLimitAvatar` (976 lines) and `TicksStrictModeOnboardingSheet` (F-091, P3). R8 strips it, so the cost is maintenance.

### 8.5 Compose quality (jetpack-compose-audit lens)

Positives:
- `collectAsStateWithLifecycle` is used 88 times.
- Main lists are lazy.
- Reduced motion is respected through `ANIMATOR_DURATION_SCALE`.
- Overlay animation runs only while visible and throttles to about 15 fps at rest.

Issues:
- A few `collectAsState()` calls without lifecycle awareness.
- Formatters allocated during composition.
- Deprecated `LocalLifecycleOwner` import (4 places).
- Giant composables: MainContent about 452 lines, SettingsScreen about 402 (F-092, P3).

Indicative scores:

| Category | Score (0–10) |
|---|---|
| Performance | 7 |
| State | 6 |
| Side effects | 6 |
| API quality | 4 |
| **Overall** | **~60/100** (Medium confidence) |

---

## 9. Backend and Database Audit

### 9.1 Worker API inventory (`worker/src/index.js`, router at 5761)

| Route | Auth |
|---|---|
| `/`, `/health` | none |
| `/api/time` | none; App Check audit |
| `/api/razorpay-webhook` | HMAC over raw body |
| `/api/admin/coupons`, `/redemptions`, `/analytics` | Firebase ID token + `ADMIN_UIDS`; no App Check |
| `/api/coupon/validate` | ID token + App Check (audit) |
| `/api/account/status`, `request-deletion`, `cancel-deletion` | ID token + App Check (audit) |
| `/api/ensure-subscription`, `/api/subscription/lease` | ID token + App Check (audit) |
| `/api/create-`, `verify-`, `cancel-`, `restore-subscription` | ID token + App Check (audit) |
| `/api/backup/status`, `backup`, `init`, `chunk`, `finalize`, `abort` | ID token; entitlement re-checked only on status, backup, init |
| `/api/restore`, `ack`, `abort`, `heartbeat`, `chunk` | ID token; entitlement checked only on `/api/restore` |
| cron `0 3 * * *` | account purge (25 users per run) |

Dead code: a duplicate admin block at `W:10834-10993`, and `/api/admin/coupons/:code` PATCH/PUT, which the router never reaches.

### 9.2 Findings

| ID | Finding | Evidence | Severity |
|---|---|---|---|
| F-002, F-003, F-004, F-006 | Event-time / staleness logic family (see §5) | `W:4898-4995` | P0/P1 |
| F-009 | Path traversal (cross-user read). The same unencoded path interpolation appears at `W:9488, 9596, 10172, 1324`. | §5 | P1 |
| F-048 | App Check is `audit` in production; enforcing it would break the web deletion portal, which sends no App Check token | `worker/wrangler.jsonc` vars; `W:626-660`; `public/delete-account.html:379-476` | P2 |
| F-049 | Per-route rate limits only exist per isolate; one global binding (120/60s). The in-memory map rejects new keys at 10,000, so a burst locks users out of that isolate. The webhook route fails closed at 120/min per IP. | `W:213-330, 254-268, 5905` | P2 |
| F-052 | Offline lease cannot be revoked and lasts until `currentPeriodEnd` (up to a year); combined with F-002, revocations never reach the device | `W:7810-7840` | P2 |
| F-054 | Account purge deletes one document per subrequest, so a heavy user exceeds Workers subrequest limits; the cron backlog blocks the head of the queue | `W:3945-3990, 4684, 11022` | P2 |
| F-055 | Coupon lookups scan up to 5,000 docs in memory on hot paths; beyond 5,000 they silently miss. The per-user coupon check fails open on a Firestore error. | `W:2767, 2886`; `couponSystem.js:284, 340, 348` | P2 |
| F-057 | PENDING (payment retry) is treated inconsistently: rules allow sync, but lease and ensure-subscription deny | `W:5275, 7770`; `firestore.rules:28` | P3 |
| F-058 | Webhook idempotency gaps. The event ID comes from a header the HMAC does not cover. Side effects (coupon counters) are not atomic, so a retry after partial failure double-increments. The 2-minute claim lease has no heartbeat. | `W:5959-5966, 6233-6247, 4732` | P3 |
| F-059 | 62 outbound `fetch` calls with no timeouts or retries; webhooks do about 10–20 sequential subrequests | `W` (0 `AbortSignal`) | P3 |
| F-086 | Auth errors echo the expected issuer and audience; credential-config errors are echoed. The ID-token JWKS is not refreshed on an unknown `kid`; there is no `iat` check; `exp` is optional. | `W:348-363, 414, 420-426, 8195` | P4 |
| F-087 | Deletion does not purge coupon redemptions, disputes or `razorpay_events` that hold the uid; `data-deletion.html` names the wrong path | `W:4202, 4314-4321`; `public/data-deletion.html:81` | P3 |
| F-088 | `firebase_uid` taken from client-controllable *payment* notes is trusted for payment-only events | `W:6002-6004` | P3 |
| F-089 | `backup/chunk`, `finalize`, `restore/chunk` do not re-check entitlement | §9.1 | P3 |

### 9.3 Firestore rules

The rules are good:
- Owner-scoped.
- Default deny.
- No client writes to subscription, account, backup or coupon data.
- Strict field whitelists on `daily_data`.
- The sync-period check uses `request.time`.

Indexes are declared. There is **no backup or point-in-time recovery configuration** visible in the repository (Unverified, P3, F-099).

### 9.4 Local database (Room v14)

Positives:
- 4 tables, WAL mode.
- Explicit migrations 1→14 with no destructive fallback.
- The v14 SQL matches `schemas/14.json`.

Concerns:
- **Only `14.json` is exported and there is no `MigrationTestHelper` test.**
- `MIGRATION_6_8` and `MIGRATION_7_8` re-run `5_8` SQL, which reads `daily_statistics`. That could crash if the table was already dropped.
- `onOpen` swallows all exceptions.
- These are F-073 (P3, Unverified).
- The DataStore has no corruption handler (F-094, P3).

---

## 10. Payments and Subscription Audit

**Products as implemented.**
- ₹2 for a 7-day introductory period through a mandate, then ₹39/month or ₹349/year.
- With a coupon: ₹19/month for 3 cycles, then ₹29/month, or ₹249/year.
- Server-side eligibility is enforced by uid plus an HMAC registry of the Google `sub`. Reinstalling cannot reset the trial (good).

### 10.1 Lifecycle trace

| Stage | Behaviour | Status |
|---|---|---|
| Initiation | `purchaseMutex` and disabled CTA; the server has a distributed creation lock | OK |
| Intro-price display | Shown to users who are not eligible | **F-014 (P1)** |
| Success | `onPaymentSuccess` → persist pending → `/verify` with retries (429/5xx, Retry-After, 401 refresh). Entitlement arrives only through Firestore. | OK (server-authoritative) |
| Pending (UPI) | `MandatePending`; the recovery record is committed with `commit()` before checkout | OK |
| Cancellation (checkout) | Checkout re-opens on every resume | **F-013 (P1)** |
| Duplicate attempt | Unknown or network-failed status clears the recovery record, so a second mandate is possible | F-050 (P2, Potential) |
| Activation race (verify vs webhook) | Both paths are server-authoritative, but staleness can drop the later event | F-003 (P1) |
| Renewal | Can be dropped as stale; promo amount off by one; no grace period | F-003, F-004, F-015 (P1) |
| Cancel at period end | Server-side; UI shows the paywall | F-047 (P2). Server `cancelAtPeriodEnd` may not persist (F-006). |
| Refund / halt / dispute | **Likely ignored** | **F-002 (P0)** |
| Grace period | Only 2 minutes, and only for subscriptions set to cancel at period end | F-015 |
| Restore | Reports success without writing (F-006); says "restored" for trial users | P1 / P4 |
| Offline | 24 h offline lease; locks after more than 2 offline reboots. Strict Mode escapable by staying offline 24 h. | F-051 (P3) |
| Clock tampering | Monotonic, server-anchored clock with rollback detection. Falls back to device time, or anchors to the doc's `updatedAt`, when uncalibrated. | F-051 (P3, Potential) |
| Account switch | Cache reset on uid change, lease bound to uid. No leakage found. | OK |
| Coupons | Server-validated; counter double-increment risk | F-058 |
| Mock purchase service | Not bound in DI; unreachable in release | OK |
| Plan display | Yearly shown as monthly | F-046 (P2) |
| Battery cost of entitlement | A 1 Hz ticker for the life of the process writes SharedPreferences about twice a second | **F-042 (P2)** |

### 10.2 Answers to the key questions
- **Can users get premium without paying?** Not directly. After paying, though, they can keep premium through refunds and chargebacks (F-002, F-052). Rooted devices can edit the Firestore offline cache, which grants up to the 24 h lease (F-051).
- **Can paying users lose access?** Yes, through F-003, F-004, F-006, F-015, F-053 and F-057.
- **Financial inconsistencies.** Unrevoked refunds and chargebacks, coupon counters that can double-count, and advertised prices that differ from the amount charged (F-014, F-017).

---

## 11. Security and Privacy Audit

| ID | Issue | Severity |
|---|---|---|
| F-007 | Razorpay test key secret in 6 tracked files, pushed to GitHub. The `.env` file itself is gitignored and untracked. No `rzp_live` key, private key or service-account JSON was found in tracked files or history. | P1 |
| F-009 | Cross-user restore read through path traversal | P1 |
| F-038 | **Viewing history in release logcat.** `Log.w` survives R8 (only `v/d/i` are stripped). `DailyReelDataDao.kt:46-49, 61-64` logs `fp=$fingerprint`, i.e. the `SemanticFingerprint` data class with creator, caption and audio, for every counted reel. The watchdog logs foreground package names (`RTS:2231`). Subscription IDs are also logged (`RazorpaySubscriptionPurchaseServiceImpl.kt:199`). | P2 |
| F-010 | The service ingests events from all apps; the tree is read for untracked apps on content and scroll events | P1 (battery/privacy) |
| F-017 | Privacy claims contradict behaviour ("100% on device", "no uploads"); `privacy.html` claims App Check protection while it runs in audit mode | P1 |
| F-048 | App Check audit-only | P2 |
| F-100 | Auto Backup includes all shared prefs, the DB and DataStore: Firebase Auth persistence, in-flight request IDs, the full multi-account history with reel identifiers, and the notification queues. The encrypted lease cache is restored but fails gracefully. | P2 |
| F-086 | Auth error detail leakage, JWKS `kid` refresh, optional `exp` | P4 |
| — | Hosting CSP allows `'unsafe-inline'` scripts (`firebase.json`) | P4 (part of F-086) |

**Secrets hygiene.**
- The three `google-services.json` files exist locally and are gitignored and untracked.
- The admin page embeds the public Firebase web API key, which is public by design.
- `local.properties` is tracked in git even though it is gitignored (path only). Low risk.

**Network.** HTTPS only, cleartext blocked, and the App Check header is sent only to the Worker host. There is no certificate pinning, which is acceptable.

**Local data protection.** Room is not encrypted; it holds reel identifiers. The lease cache is encrypted with Keystore AES-GCM.

**Permission minimisation.** `SYSTEM_ALERT_WINDOW` is unnecessary (F-080). The accessibility scope is broader than needed (F-010).

---

## 12. Performance and Battery Audit

No profiling, battery-historian runs or device measurements were done. Everything below is **inferred from source**.

| ID | Issue | Evidence | Severity |
|---|---|---|---|
| F-010 | Content and scroll events from every app reach the analysis queue (up to about 20 analyses per second). Each costs a root IPC; main-thread `event.source` IPC runs per event. | §5 | P1 |
| F-042 | The 1 Hz subscription ticker runs all day (the process is kept alive by the accessibility service) and does about 2 `SharedPreferences.apply()` calls per second | `SubscriptionManager.kt:81-104`, `SubscriptionTimeAuthority.kt:278-296` | P2 |
| F-034 | Main-thread IPC and `runBlocking` in the count path | §7.3 | P2 |
| F-030 | While watching: a 300 ms watchdog poll (root plus window IPC); up to 400 node fetches per analysis; a nested 60-node walk per node on YouTube (worst case O(100×60)); content-changed events from playback re-trigger full analysis | `RTS:2198-2246`; `YouTubeDetectorV2.kt:569, 588-608`; `InstagramDetectorV2.kt:246` | P2 |
| F-032 | Notification storms: IMPORTANCE_HIGH, sound and vibration, with a new ID per enforcement | §6 | P2 |
| — | `SlidingDeduplicationCache.committedHistory` grows without bound for the life of the service (slow leak) | F-095 | P4 |

**Good:**
- No wakelocks, alarms or foreground service.
- Bounded BFS with node recycling.
- A conflated queue.
- The overlay animation suspends when idle.
- AGSL is gated to API 33+.

**APK size:** release 9.6 MB; debug 30.5 MB.

---

## 13. Testing and QA Audit

### 13.1 Executed checks

| Check | Command | Result |
|---|---|---|
| Android unit tests | `gradlew testProdDebugUnitTest` | **1,374 tests, 117 suites, 0 failures, 0 errors, 0 skipped.** Gradle reported the task UP-TO-DATE: the results came from an earlier run on the same day with unchanged inputs and were reused, not re-executed in this session. |
| Debug build | `assembleProdDebug` | Success (up to date), 30.5 MB APK |
| Release build | `assembleProdRelease` | Success: R8 ran, 9.6 MB APK, **unsigned** (no signing environment present, as designed) |
| Release lint | `lintProdRelease` | **FAILED: 2 errors, 73 warnings** (F-019). Warnings: 18 GradleDependency, 10 UnusedResources, 5 IconLocation, 5 IconLauncherShape, 5 IconDuplicates, 4 ObsoleteSdkInt, 16 ModifierParameter, plus others. |
| Worker tests | `node worker/test_runner.mjs` | **482 passed, 0 failed** |
| Coupon tests | `node worker/coupon_system.test.mjs` | **6 passed, 0 failed** |
| Staging variant | not built | `validateStagingEnvironment` requires real staging credentials |
| Instrumentation / UI tests | none exist | — |
| Bundle | `bundleProdRelease` not run | Requires signing (`requireProdReleaseSigning`) |

### 13.2 Quality assessment
- **Breadth is impressive; depth has blind spots.** There are many tests named after past bugs ("Bug007…", "Phase4…").
- **Tests don't use production configuration.** Counting tests use dwell and chimeric thresholds that differ from production (dwell 0, chimeric 0), so production behaviour for F-036 is untested.
- **Worker fixtures are invented.** They put `updated_at` on Razorpay subscription entities, which hides F-002, F-003 and F-006. There are no real Razorpay sample payloads.
- **Mocked `fetch` keys on strings.** That makes path traversal (F-009) undetectable.
- **No concurrency tests** for the ledger/session lock interaction (F-008).
- **No Room `MigrationTestHelper` tests;** only the v14 schema is exported.
- **No instrumentation, UI, accessibility or screenshot-diff tests.** Two "ScreenshotTest" classes run under Robolectric.
- **No CI.** No `.github/workflows` or any pipeline. Lint and tests are not enforced on commit.
- **No static analysis** beyond Android Lint (no detekt or ktlint).
- **Coverage measurement:** none configured (no JaCoCo or Kover).

---

## 14. Play Store and Release Readiness

| Item | Status |
|---|---|
| Application ID | `com.reeltrak.app` |
| Version | versionCode 5 / 1.0.4 |
| Target SDK | 36: compliant |
| R8 / shrink | Enabled |
| Release signing | Environment-driven; never falls back to debug. `bundleProdRelease` requires signing. |
| App Bundle | Not generated (signing not available) |
| Payments policy | **Blocker: F-001** |
| AccessibilityService policy | Disclosure gaps (F-016). The Play Console accessibility declaration with a video is required (not an accessibility tool). Broad scope (F-010). |
| Deceptive behaviour / user data | Misleading claims (F-017) |
| Account deletion requirement | In-app path can be blocked by the permission lock (F-021) and fails silently (F-020). A web portal exists. |
| Privacy policy / Data Safety | Hosted policy contradicts behaviour and pricing (F-017, F-087). The Data Safety form must declare app activity, user-generated content identifiers, and cloud sync. |
| Brand and naming | "Ticks" / "Re:Focus" / "REEL" / "ReelTrak" mismatch (F-069) |
| Crash reporting | **None (F-018)** |
| Logging | `w/e` logs survive in release with PII (F-038) |
| Lint | **Fails (F-019)** |
| Debug code | Mock purchase service not bound. Debug App Check is reflection-loaded only in debug builds. 20 `@Preview`s in main (stripped). |
| Notification icon | Full-colour launcher used as small icon (F-083) |
| In-app updates | Hostile forced-update logic (F-012) |
| Backup config | Over-inclusive (F-100) |
| Dependencies | About two years old (18 lint warnings). **No vulnerability scan was run** (Unverified). |
| License compliance | Fonts Sora and Michroma (OFL; licence files not bundled; Unverified). No OSS licence screen. |
| Store assets | No screenshots, feature graphic or listing text found in the repository (Unverified). |
| Reproducibility | No CI. APKs committed to git. Repository in OneDrive (risk of corrupting `.git`). |

---

## 15. Maintainability and Technical Debt

- **Monolithic files.**
  - Android: `RTS` (2,312 lines), `OnboardingScreen.kt` (3,081), `SubscriptionBottomSheet.kt` (1,685), `LoginViewModel.kt` (1,334, mixing auth, navigation persistence, onboarding and logout countdown).
  - Worker: one file of **11,101 lines** with duplicated, unreachable blocks.
- **Dead code.**
  - About 2,700 lines of unused UI (F-091).
  - Unused classes: `SlidingDeduplicationCache.evaluate`, `PendingDailyWriteBuffer`, `SnapshotCoordinator`, `SnapshotGenerationManager`, `SituationalNotificationEngine`, `SyncWorker`, `CloudDailyReelData`, `NavGraph.kt`.
  - About 9 dead `SyncManager` methods.
  - 0-byte files: `services/accessibility/ReelDetectionService.kt`, `ViewNodeParser.kt`, and three in `domain/usecases/*`.
  - Empty `services/boot/`.
  - This is F-091 and F-101.
- **Duplicate implementations.** Three paywalls, three permission flows, three top bars, three token systems; `performSecureTeardown` and `performGhostSessionCleanup` are identical.
- **Error handling.**
  - About 128 `catch (_: …)` blocks (swallowed exceptions), about 21 in `RTS` alone.
  - String-matching HTTP codes (`message.contains("410")`).
  - `CancellationException` swallowed in `GoogleAuthManager.signIn` (catches `Throwable`).
  - Account-status checks fail open (`getOrDefault(ACTIVE)`).
  - This is F-102.
- **Documentation drift.** More than 120 audit reports in the repository with conflicting pricing and behaviour (F-090). They are a liability: stale claims, and they leaked the secret.
- **Repository hygiene (F-103, P2).**
  - About 350 MB of unrelated Blender files and renders in the working tree (untracked, but in the project folder).
  - APKs and `.gradle` tracked.
  - Only 6 commits, so history is too coarse to bisect regressions.
  - The OneDrive location can corrupt `.git` (garbage objects are already present).
- **Domain layer anaemic.** Empty use-case files; business logic lives in `ReelTrackerService`, ViewModels and repositories.

---

## 16. Missing Features and Product Improvements

### 1. Essential production requirements
- **Play Billing / User Choice Billing** (F-001).
- **Crash and error reporting** (Crashlytics or Sentry) and **Worker alerting** (F-018).
- **Detection-health telemetry.** Count events such as "reel surface seen but container not found" per app version, so that an Instagram or YouTube update that breaks counting is caught within hours, not via reviews.
- **Remote configuration** for detector resource IDs and string tables, so counting can be fixed without an app release.
- **A minimum-version policy** driven by the server or Play update priority, instead of forcing every update (F-012).
- **In-app support / contact** and a visible "how to cancel" path.

### 2. Important quality improvements
- A degraded-mode dashboard when permissions are missing, instead of a full lock.
- An alert when Strict Mode is broken because the accessibility service was disabled.
- Price and eligibility quotes fetched from the server before showing the CTA.
- Full localization (at minimum Hindi, given the India-first pricing).
- Accessible contrast and TalkBack semantics.

### 3. Valuable product enhancements
- A home-screen widget (not implemented) showing today's count and limit.
- A weekly summary notification or report (currently scaffolded in `docs/weekly_activity.md` but not wired up).
- Per-app limits (Instagram vs YouTube).
- An honest accuracy indicator ("counting paused: Instagram layout changed").

### 4. Optional ideas
- Material You dynamic colour, tablet layouts, an achievements share card.

### 5. Unnecessary complexity to remove
- TikTok package stub.
- Three design systems.
- `SituationalNotificationEngine`.
- Unused dwell/chimeric machinery, if production keeps the thresholds at 0.
- The 120 historical audit documents (archive them outside the repository).

---

## 17. Positive Findings

1. **Transactional, idempotent counting.**
   - Single-statement SQL increment.
   - Idempotency marker in the same transaction.
   - Tri-state acceptance (ACCEPTED, ALREADY_ACCEPTED, REJECTED).
   - The ledger is never ahead of the database.
2. **Bounded, recycled accessibility traversal.** The latest-state conflated queue, a freshness gate against out-of-order results, and serialized detector use.
3. **Robust day rollover.**
   - Broadcasts are cross-checked against elapsed realtime.
   - Missed-midnight recovery on cold start.
   - The same-day count is monotonic in memory.
   - `LocalDate`-based date logic is safe across DST.
4. **Server-authoritative entitlement.**
   - No client unlock path.
   - Firestore rules deny client writes to subscription data.
   - ECDSA P-256 leases verified with only the public key in the APK.
   - AES-GCM Keystore lease cache bound to the uid and integrity digest.
   - Certificate pinning to both the Play App Signing key and the upload key.
5. **Monotonic, reboot-aware, rollback-resistant subscription clock.**
6. **Webhook security.**
   - Raw-body HMAC with constant-time compare.
   - Body size bounds.
   - Compare-and-set event claims with release on error.
   - Plan, currency and amount validation.
   - Ownership checks on verify and restore.
   - Production refuses test keys; staging refuses live keys.
7. **Trial abuse resistance** through an HMAC'd Google-sub registry.
8. **Well-engineered backup and restore.**
   - Idempotency keys and a restore journal written inside the data transaction.
   - Crash recovery.
   - Validation before commit.
   - Refuses to overwrite a non-empty server backup with empty local data.
9. **Platform discipline.**
   - No foreground service, battery exemption, exact alarms or boot receiver.
   - Immutable PendingIntents.
   - Minimal exported surface.
   - Cleartext blocked.
   - Edge-to-edge and predictive-back compatible.
10. **Release safety rails.**
    - Never debug-signed.
    - Production/staging isolation enforced at build time and at runtime.
    - R8, resource shrinking, and stripped verbose logs.
11. **Strict Mode enforcement gate.** Tokens, generations, rate limiting and a foreground re-check before acting; the cooldown survives reboots and resists clock rollback.
12. **Billing disclosure in the bottom sheet is clear.** It shows the ₹2 charge, renewal price, period and AutoPay, says the ₹2 is not a free authorisation, and includes an in-app cancel flow.
13. **Large test investment:** 1,862 automated tests, all passing.
14. **Credential Manager integration** follows current guidance: button-initiated, variant-specific web client ID, fails closed.
15. **Firestore listeners** use `callbackFlow`, `awaitClose`, `WhileSubscribed` and `flatMapLatest`. No leaks were found.

---

## 18. Complete Findings Register

**Columns:**
- **Cls** (classification): C = Confirmed, L = Likely, PR = Potential risk, U = Unverified, M = Missing capability, D = Design recommendation.
- **Conf** (confidence): H = High, M = Medium, L = Low.

IDs are stable; gaps (F-005, F-023–F-029) are merged or reserved.

### P0 — Critical (2)

| ID | Title | Category | Cls | File:line | Recommended resolution | Verify by | Conf |
|---|---|---|---|---|---|---|---|
| F-001 | No Play Billing / User Choice Billing; Razorpay-only digital subscriptions | Compliance / Payments | C | `app/build.gradle.kts:182`; `SubscriptionScreen.kt:318`; `docs/GOOGLE_PLAY_BILLING_COMPLIANCE.md` | Integrate Play Billing Library with UCB, show the choice screen, report alternative-billing transactions, verify Play purchases server-side | Play Console pre-launch review; UCB test track | H |
| F-002 | Revocation webhooks (refund, halt, cancel, dispute) discarded as stale | Payments / Backend | L | `W:4898-4995`, callers `W:5282-5556` | Event time = webhook `created_at`; compare only with `lastEventTimestamp`; real-payload tests; alert on ignored | Razorpay test-mode refund and halt in staging; check Firestore | H |

### P1 — High (20)

| ID | Title | Category | Cls | File:line | Recommended resolution | Verify by | Conf |
|---|---|---|---|---|---|---|---|
| F-003 | Renewal or activation webhooks dropped as stale after server writes, locking out paying users | Payments | L | `W:~7568-7580, 6205, 6098-6110` | As F-002; add a cron reconcile sweep against Razorpay | Simulate boundary renewal in staging | M |
| F-004 | Promo renewal amount off by one when verify wins the race | Payments | L | `W:6158-6166, 5213-5218` | Use Razorpay `paid_count` or offer state; alert on mismatch | Staging coupon subscription through cycle 4 | M |
| F-006 | Server reconciles (ensure, restore, cancel) never persist; return success | Payments | L | `W:4972, 7436, 7549, 8650, 8674, 8833, 8877-8900` | Bypass event ordering for authoritative fetches or use the fetch time | Call restore and check that Firestore changed | H |
| F-007 | Razorpay test key secret committed and pushed | Security | C | 6 tracked `.md` files (§5) | Rotate the key; scrub files and history; add secret scanning | `git log -S` returns nothing; key rotated in dashboard | H |
| F-008 | ABBA deadlock between ledger and session locks | Concurrency | C | `TransitionLedger.kt:486, 624, 725`; `SessionManager.kt:46, 68, 139`; `RTS:2177, 341` | Never invoke callbacks under locks; single serialisation domain | Stress test of screen-off during commit; ANR traces | H |
| F-009 | Cross-user backup read through `backupId` path traversal | Security / AuthZ | L | `W:10739, 10790, 1520, 1363` | Validate IDs `^[A-Za-z0-9_-]{1,128}$`; encode segments; require `backupId == claim.pinnedSnapshotId` | Staging negative test with `../` | M-H |
| F-010 | Accessibility service processes events from all apps | Battery / Privacy / Policy | C | `res/xml/accessibility_service_config.xml`; `RTS:714, 805-829` | Early-return for untracked, non-System-UI packages; `packageNames` + window-change; `notificationTimeout` ≈ 50–100 ms | Battery Historian over a 24 h soak; event counter | H |
| F-011 | YouTube viewing-time limit never enforced; timer accrues while away | Strict Mode | C | `RTS:1793, 1802, 311, 319, 788, 1702` | Choose the timer by package; pause both timers on screen-off and departure | Unit test plus device test on YouTube | H |
| F-012 | Every Play update forced; app locked and counting disabled | Lifecycle / Product | C | `InAppUpdateManager.kt:114-115, 190-193`; `RTS:2030-2032` | Gate on `updatePriority` or server minimum version; FLEXIBLE otherwise; never drop counts | Internal app-sharing update test | H |
| F-013 | Cancelled checkout re-opens on every resume | Payments UX | C | `RazorpaySubscriptionPurchaseServiceImpl.kt:355-361, 104-112, 606-622` | Persist a user-cancelled flag; show a "Resume checkout" button instead of auto-launching | Device: cancel, background, resume | H |
| F-014 | ₹2 intro price shown to ineligible users | Payments / Consumer | C | `SubscriptionScreen.kt:303, 727`; `MembershipSurface.kt:367`; `LockedFeatureScreen.kt:242`; `W:8011-8015, 8822` | Server quote endpoint drives all price copy | Account with consumed trial sees full price | H |
| F-015 | No renewal grace period | Entitlement | L | `CloudSubscriptionDto.kt:206, 232-233`; `SubscriptionManager.kt:145-175` | Server-written `graceUntil` (24–72 h) | Staging renewal with delayed webhook | M-H |
| F-016 | Prominent-disclosure gaps for the accessibility service | Policy | C | `PermissionSetupScreen.kt:166-167`; `PermissionSetupWizardScreen.kt:299`; `OnboardingScreen.kt:281-286`; `strings.xml:4` | One disclosure composable on every path; describe BACK/HOME actions; "Agree" CTA | Walk every entry point | H |
| F-017 | Public and in-app pricing and privacy claims contradict the product | Compliance / Trust | C | `public/terms.html:71-72`; `public/privacy.html:156, 161`; `OnboardingScreen.kt:2486, 2168, 285` | Single pricing source; rewrite copy and legal pages | Copy review against the Worker price table | H |
| F-018 | No crash reporting, monitoring or alerting | Observability | M | App deps; `wrangler.jsonc` | Crashlytics or Sentry; Workers Logs or Logpush plus alerts; dead-letter list | Forced test crash appears in dashboard | H |
| F-019 | Release lint fails (missing VIBRATE) | Release | C | `TicksPremiumCelebrationOverlay.kt:421, 428` | Add permission or remove haptic; stop swallowing exceptions | `gradlew lintProdRelease` passes | H |
| F-020 | Account deletion silent failure, no local wipe, no reaction in session | Account / Compliance | C | `SettingsScreen.kt:92-97`; `MainScreen.kt:161-167, 538` | Surface errors; immediate teardown; purge scoped Room and DataStore; handle DELETED | Delete account and inspect device storage | H |
| F-021 | Permission gate hides all of the app, including account management | Permissions / Policy | C | `PermissionSetupManager.kt:215-225`; `MainScreen.kt:79-108` | Degraded mode; notifications optional; Settings and Account always reachable | Revoke each permission and reach the delete-account screen | H |
| F-022 | Pre-v14 upgrade hides signed-in users' history | Data integrity | L | `DatabaseModule.kt:175-243`; `LoginViewModel.kt:356` | Adopt `'local'` rows into the uid scope once | Migration test from v13 with a signed-in user | M |
| F-100 | Auto Backup over-inclusive (auth persistence, request IDs, multi-account DB, reel identifiers) | Security / Privacy | PR | `res/xml/backup_rules.xml`; `data_extraction_rules.xml` | Exclude Firebase prefs, request-ID keys, the transition-state table; consider excluding the DB | `adb bmgr` backup/restore test | M |

### P2 — Medium (39)

| ID | Title | Category | Cls | Evidence | Resolution | Conf |
|---|---|---|---|---|---|---|
| F-030 | Heavy per-analysis IPC while watching (300 ms watchdog, nested YouTube walk) | Battery | PR | `RTS:2198-2246`; `YouTubeDetectorV2.kt:569, 588-608` | Cheap ID checks first, cache container per window, window events instead of polling | M |
| F-031 | Strict Mode bypass through platform toggles | Strict Mode | C | `SettingsScreen.kt:256-265`; `RTS:160-164` | Lock toggles while Strict Mode is on | H |
| F-032 | Ejection notification spam; duplicate limit alerts | Notifications | C | `RTS:1962-1996`; `ReelNotificationManager.kt:503, 633`; `DayManager.kt:354` | Fixed IDs, `setOnlyAlertOnce`, throttle | H |
| F-034 | `runBlocking` and main-thread IPC; data races on non-volatile fields | Threading | C | `DayManager.kt:655`; `RTS:658, 691, 771, 1806-1856` | Move IPC off main; suspend through the pipeline; `@Volatile` / confinement | M |
| F-035 | Same-creator consecutive reels undercounted | Accuracy | L | `DetectionSnapshot.kt:101-120, 204-205`; `AcceptedReelTransitionState.kt:74-86` | Use adapter index or token as primary new-item evidence | H |
| F-036 | Chimeric double-count; YouTube stability bypass | Accuracy | L | `InstagramDetectorV2.kt:58`; `TransitionLedger.kt:586-587` | Non-zero chimeric threshold; gate token path on stability | M |
| F-037 | Overlay count never decreases same-day | UI consistency | C | `RTS:403, 1756-1757` | DayManager authoritative on scope change or restore | H |
| F-038 | Reel creator, caption and audio and foreground packages logged in release | Privacy | C | `DailyReelDataDao.kt:46-49, 61-64`; `RTS:2231` | Remove or gate logs; strip `w` in release | H |
| F-039 | English-only heuristics; "Paid partnership" excluded | Accuracy / i18n | C | `AdClassifier.kt:36-53, 86, 127-130` | Structural signals; localized sets; don't treat partnerships as ads | M |
| F-040 | Streak and badges capped by 91-day window | Calculation | C | `DashboardViewModel.kt:370-383, 423-444` | Compute from full history or persisted longest streak | H |
| F-041 | Settings and badges leak across accounts | Isolation | C | `PreferencesRepositoryImpl.kt:200, 274, 286, 315, 470-481` | One-time migration, then no global fallback | H |
| F-042 | 1 Hz ticker with continuous SharedPreferences writes | Battery | C | `SubscriptionManager.kt:81-104`; `SubscriptionTimeAuthority.kt:278-296` | Single scheduled expiry timer; throttle persistence | H |
| F-043 | Dual account-scope owners; teardown race | Concurrency | L | `LoginViewModel.kt:242-256`; `RTS:541-555`; `DayManager.kt:177` | Single owner driven by AuthStateListener | M |
| F-044 | Failed account check leaves Firebase signed in | Auth | C | `LoginViewModel.kt:653-677, 735` | Roll back on any non-success exit | H |
| F-045 | Hardcoded price tables with wrong fallbacks | Payments UX | L | `SubscriptionBottomSheet.kt:467-592`; `SubscriptionScreen.kt:602-727, 899`; `MembershipSurface.kt:224-230` | Single PricingModel from the server | M-H |
| F-046 | Yearly shown as Monthly | Payments UX | C | `SubscriptionInfo.kt:37-43`; `W:5034, 5185, 8443` | Server writes normalized `planType` | H |
| F-047 | Cancelled-but-active users see the paywall | Payments UX | C | `SubscriptionScreen.kt:90-92`; `CloudSubscriptionDto.kt:220` | Key on `accessState == ACTIVE` | H |
| F-048 | App Check audit-only; web portal incompatible with enforcement | Security | C | `wrangler.jsonc`; `W:626-660`; `delete-account.html:379-476` | Web App Check (reCAPTCHA Enterprise); then enforce | H |
| F-049 | Rate limits per-isolate; DoS of the limiter map; webhook throttling | Abuse | C | `W:213-330, 254-268, 5905` | Per-route bindings or Durable Object; exempt the webhook (HMAC-gated) | H |
| F-050 | Recovery record cleared on unknown status, so a duplicate mandate is possible | Payments | PR | `RazorpaySubscriptionPurchaseServiceImpl.kt:193-201` | Block new checkout until status is known; server cancels stale `created` | M |
| F-052 | Offline lease valid until period end; not revocable | Entitlement | PR | `W:7810-7840` | 24–72 h leases with refresh | H |
| F-053 | Cancel-deletion doesn't restore the mandate | Payments | C | `W:6980-6989, 7024-7220` | Re-enable renewal on cancel-deletion | H |
| F-054 | Purge exceeds subrequest limits; cron backlog | Privacy / Ops | L | `W:3945-3990, 4684, 11022` | Batch deletes (≤500 per commit); bounded work per run | M |
| F-055 | Coupon full-collection scans; silent miss beyond 5,000; fail-open | Scalability | C | `W:2767, 2886`; `couponSystem.js:284, 340, 348` | Indexed queries or deterministic doc IDs; fail closed | H |
| F-056 | Admin coupon deactivation unreachable (405) | Admin | C | `admin/index.html:341`; `W:5773` | Allow PATCH in router; add a router-level test | H |
| F-060 | Localization absent (2 string resources vs about 350 literals) | i18n | C | `res/values/strings.xml` | Extract strings, starting with billing, legal, permissions | H |
| F-061 | Muted text and green-as-text fail WCAG AA | Accessibility | C | `core/ui/theme/Color.kt:21, 53-72` | Darken or lighten muted tokens; use `accentText` | H |
| F-062 | Tiny fonts and fixed heights; font-scaling clipping | Accessibility | L | 81 sizes under 12sp; 376 fixed heights; `ReFocusFloatingNavDock.kt:97, 258` | `heightIn(min)`, typography tokens, test at 200% | M |
| F-063 | Paywall shown during INITIALIZING | UX | L | `AnalyticsScreen.kt:41-51`; `CalendarScreen.kt:59-61` | Neutral or skeleton state | M-H |
| F-064 | Three overlapping design systems | Design system | C | `Type.kt`, `ReFocusDesignTokens.kt`, `TicksDesignTokens.kt`, `Color.kt:127-138` | Consolidate to one token API over M3 | H |
| F-065 | Duplicated paywalls, permission flows, top bars | Maintainability | C | §8.1 | Consolidate | H |
| F-066 | Cream cold-start window clashes with dark mode | Dark mode | L | `res/values/themes.xml:4`; `values-v31/themes.xml:5-6` | `values-night` / DayNight parent | M |
| F-067 | Custom controls lack semantics; colour-only state | Accessibility | C | `AppearanceSettingControl.kt:241-245`; `ReFocusFloatingNavDock.kt:217-262`; `GoalCalendar.kt:189-193` | `selectable(role)`, `stateDescription`, `heading()` | H |
| F-068 | Touch targets under 48dp | Accessibility | C | `TicksComponents.kt:173-175`; `SettingsDialogs.kt:85, 115`; `BackupSettingItem.kt:141` | Remove size overrides; `minimumInteractiveComponentSize()` | H |
| F-073 | Migration chain unverifiable (only `14.json`, no migration tests; risky 6/7→8) | Database | U | `DatabaseModule.kt:107-117, 288` | Recover old schemas; MigrationTestHelper | M |
| F-080 | `TYPE_APPLICATION_OVERLAY` requires SYSTEM_ALERT_WINDOW unnecessarily | Permissions | C | `FloatingCounterManager.kt:546` | `TYPE_ACCESSIBILITY_OVERLAY`; drop the permission | H |
| F-090 | Docs, site and code disagree on pricing and trial | Compliance / Docs | C | `docs/PAYMENT_FLOW_SOURCE_OF_TRUTH.md:20, 142`; `docs/TRIAL_AND_ACCESS_MODEL.md` | Single source of truth; archive stale docs | H |
| F-102 | Systemic swallowed exceptions (~128), fail-open status checks, string-matched HTTP codes | Reliability | C | §15 | Typed errors, logging, explicit fail policies | H |
| F-103 | Repository hygiene: APKs and `.gradle` tracked, 350 MB unrelated assets, 6 commits, OneDrive location | Release engineering | C | §2.1 | Move repository out of OneDrive; untrack artefacts; separate unrelated work | H |

### P3 — Low (28)

| ID | Title | Cls | Evidence | Resolution |
|---|---|---|---|---|
| F-051 | Clock fallback to device time or `updatedAt` when uncalibrated; Strict Mode escapable offline 24 h; first cache snapshot after restart may lock | PR | `SubscriptionRepositoryImpl.kt:156-171, 525-528`; `CloudSubscriptionDto.kt:119-120`; `SubscriptionTimeAuthority.kt:362-412` | Fail closed when uncalibrated; refresh sync timestamp |
| F-057 | PENDING grace treated inconsistently | C | `W:5275, 7770`; `firestore.rules:28` | One entitlement predicate shared by rules, lease and ensure |
| F-058 | Webhook idempotency gaps (unsigned event ID header, non-atomic counters) | PR | `W:5959-5966, 6233-6247, 4732` | Derive ID from the signed body; atomic or idempotent counter updates |
| F-059 | No timeouts or retries on 62 outbound fetches | C | `W` | AbortSignal timeouts; bounded retry |
| F-069 | Brand inconsistency (Ticks / Re:Focus / REEL / ReelTrak) | C | `strings.xml:3`; `OnboardingScreen.kt:2128`; site | Choose one brand everywhere |
| F-070 | Restore uses IST "today" | L | `LocalRestoreRepositoryImpl.kt:129, 641` | Use the device local date |
| F-071 | Restore ACK lost after sign-out or switch | C | `RestoreAckWorker.kt:64-75` | Look up by scope and key from input; retry instead of success |
| F-072 | Restore blocks counting for the whole download | PR | `LocalRestoreRepositoryImpl.kt:644` | Restoring flag only around the transaction |
| F-074 | Pending ejection notifications unbounded and replayed late | C | `ReelNotificationManager.kt:528-539, 655-679` | Expire after 10 min, cap the queue |
| F-075 | Third-party overlays and OEM system UI treated as departure | PR | `RTS:762-766, 972-986` | Confirm with application-type window |
| F-076 | Backward time-zone shift merges days | C | `DayManager.kt:323-325, 670-680` | Follow the new local date |
| F-077 | Natural exit after limit triggers cooldown and "ejected" notification | C | `CumulativeReelsViewingTimerManager.kt:569-573` | Separate natural exit from ejection |
| F-078 | HOME-escalation counter not reset on departure | C | `RTS:787` | Reset on departure, or use time decay |
| F-079 | Fragile resource-ID detection; hardcoded packages; TikTok stub | C | `InstagramDetectorV2.kt:270, 415`; `YouTubeDetectorV2.kt:506-521`; `SessionManager.kt:209` | Remote-configurable IDs and telemetry; remove TikTok |
| F-081 | `open_strict_mode` extra unhandled | C | `ReelNotificationManager.kt:349` | Handle in `onCreate` / `onNewIntent` |
| F-082 | Channel importance HIGH and lock-screen PUBLIC for low-value content | C | `ReelNotificationManager.kt:139-188` | DEFAULT/LOW, VISIBILITY_PRIVATE |
| F-083 | Launcher mipmap used as notification small icon | C | `ReelNotificationManager.kt:320...638` | Monochrome `ic_stat_*` |
| F-084 | Staging release always Tampered | C | `AppIntegrityManager.kt:138` | Per-flavour package and certificate pins |
| F-085 | Unclosed OkHttp responses | C | §6.1 | `.use {}` |
| F-087 | Deletion leaves coupon, dispute and event records; wrong path in docs | C | `W:4202, 4314-4321`; `data-deletion.html:81` | Extend purge list; fix docs |
| F-088 | uid trusted from payment notes for payment-only events | PR | `W:6002-6004` | Resolve the uid through the server-side map only |
| F-089 | Backup and restore chunk endpoints skip entitlement re-check | C | §9.1 | Re-check per request or bind to claim |
| F-091 | About 2,700 lines of dead UI plus dead services and 0-byte files | C | §8.4, §15 | Delete |
| F-092 | Giant files and composables | C | §15 | Split by responsibility |
| F-094 | DataStore without corruption handler | C | `PreferencesRepositoryImpl.kt:27` | `ReplaceFileCorruptionHandler` and `.catch` |
| F-096 | `onServiceConnected` not idempotent; watchdog swallows all exceptions | PR | `RTS:386-586, 2241` | Guard re-entry; log failures |
| F-099 | Firestore backup/PITR not configured (not visible in repo) | U | — | Enable PITR or scheduled exports |
| F-101 | Dead sync paths (`SyncWorker`, 9 `SyncManager` methods, `NavGraph.kt`) | C | §15 | Delete |

### P4 — Optional (11)

| ID | Title | Evidence |
|---|---|---|
| F-086 | Auth error detail leakage; JWKS `kid` refresh; optional `exp`; CSP `unsafe-inline` | `W:348-363, 414, 420-426, 8195`; `firebase.json` |
| F-093 | Unreachable `FinalSyncGrace`; stale `uiMode`; "restored" message for trial users | `AppAuthorizationManager.kt:353`; `SubscriptionViewModel.kt:62-68`; `SubscriptionRepositoryImpl.kt:583-590` |
| F-095 | 10-entry dedup history; ledger not cleared at midnight; unbounded `committedHistory` | `TransitionLedger.kt:405`; `SlidingDeduplicationCache` |
| F-097 | `remember` vs `rememberSaveable` state loss on recreation | `RootNavigation.kt:33`; `MainScreen.kt:~174` |
| F-098 | Screen-state receiver `RECEIVER_EXPORTED` | `RTS:581-586` |
| F-104 | No dynamic colour or adaptive layouts | Theme |
| F-105 | Onboarding length; Skip only on step 4 | `OnboardingScreen.kt:147-148` |
| F-106 | Deprecated `LocalLifecycleOwner` import; `collectAsState` without lifecycle; formatters in composition | §8.5 |
| F-107 | Redundant "Google Logo" content description; duplicated dock labels | `GoogleSignInButton.kt:94` |
| F-108 | Light-theme `primary` near-black vs dark-theme green | `Theme.kt:92, 97-98` |
| F-109 | Session-restore duplicate check by email instead of uid | `LoginViewModel.kt:336` |

**Totals:** P0 2 · P1 20 · P2 39 · P3 28 · P4 11 = **100**.

F-100 is placed in P1 because it is part of the release privacy posture. If it is treated as P2, P1 becomes 19.

---

## 19. Recommended Remediation Roadmap

### Phase A — Release blockers

| # | Item | Findings | Complexity | Depends on |
|---|---|---|---|---|
| A1 | Play Billing / User Choice Billing integration and server verification | F-001 | Large | Play Console enrolment |
| A2 | Rewrite webhook event-time and staleness logic; reconcile writes; real-payload test fixtures | F-002, F-003, F-004, F-006 | Medium | — |
| A3 | Rotate the Razorpay test key; purge it from files and history; secret scanning | F-007 | Small | — |
| A4 | Validate and encode IDs; bind restore chunk to the pinned snapshot | F-009 | Small | — |
| A5 | Fix pricing, trial and privacy claims across site, app and legal; single pricing source | F-014, F-017, F-045, F-090 | Medium | A1 (choice-screen copy) |
| A6 | Unified accessibility disclosure with automation description and an "Agree" CTA | F-016 | Small | — |
| A7 | Account deletion: surface errors, wipe locally, keep reachable without permissions | F-020, F-021 | Medium | — |
| A8 | Crash reporting and Worker alerting | F-018 | Small–Medium | — |
| A9 | Pass lint (VIBRATE); add CI running tests and lint | F-019 | Small | — |
| A10 | Forced-update policy | F-012 | Small | — |

### Phase B — Critical reliability and correctness

| # | Item | Findings | Complexity |
|---|---|---|---|
| B1 | Remove lock nesting in ledger and session; concurrency test | F-008, F-034 | Medium |
| B2 | YouTube timer enforcement and pausing | F-011 | Small |
| B3 | Checkout recovery UX, duplicate-mandate guard | F-013, F-050 | Small |
| B4 | Server-defined renewal grace; shorter revocable lease | F-015, F-052 | Medium (depends on A2) |
| B5 | Plan type normalisation; cancelled-in-period UI; cancel-deletion mandate | F-046, F-047, F-053 | Small |
| B6 | DB scope adoption migration plus MigrationTestHelper with recovered schemas | F-022, F-073 | Medium |
| B7 | Counting accuracy: index/token-based identity, chimeric threshold, ad heuristics | F-035, F-036, F-039 | Large (needs device corpus) |
| B8 | Strict Mode bypass through toggles; overlay count authority | F-031, F-037 | Small |
| B9 | Account isolation of preferences; single scope owner; sign-in rollback | F-041, F-043, F-044 | Medium |
| B10 | Streak and badge calculation from full history | F-040 | Small |

### Phase C — Security and performance

| # | Item | Findings | Complexity |
|---|---|---|---|
| C1 | Accessibility event scoping and early filtering; reduce watchdog and nested walks | F-010, F-030 | Medium |
| C2 | Replace 1 Hz ticker | F-042 | Small |
| C3 | Release logging policy (strip/gate `w`, remove fingerprints) | F-038 | Small |
| C4 | Backup-rule exclusions | F-100 | Small |
| C5 | App Check enforcement (plus web App Check for the portal) | F-048 | Medium |
| C6 | Distributed rate limiting; outbound timeouts; webhook atomicity | F-049, F-058, F-059 | Medium |
| C7 | Purge batching; coupon indexing; full purge coverage | F-054, F-055, F-087 | Medium |
| C8 | `TYPE_ACCESSIBILITY_OVERLAY`; drop SYSTEM_ALERT_WINDOW | F-080 | Small |

### Phase D — UX and product quality

| # | Item | Findings | Complexity |
|---|---|---|---|
| D1 | Notification hygiene (IDs, importance, icon, throttling, stale queue) | F-032, F-074, F-081, F-082, F-083 | Small |
| D2 | Contrast, semantics, touch targets, font scaling | F-061, F-062, F-067, F-068 | Medium |
| D3 | String extraction and localization | F-060 | Large |
| D4 | INITIALIZING state; night theme; brand unification | F-063, F-066, F-069 | Small |
| D5 | Detection-health telemetry and remote ID configuration | F-079 | Medium |

### Phase E — Technical debt and maintainability

| # | Item | Findings | Complexity |
|---|---|---|---|
| E1 | Consolidate design systems and duplicated screens | F-064, F-065 | Large |
| E2 | Delete dead code; split monolithic files (RTS, LoginViewModel, Worker index.js into route modules) | F-091, F-092, F-101 | Large |
| E3 | Error-handling policy (typed errors, no silent catches) | F-102 | Medium |
| E4 | Repository hygiene (leave OneDrive, untrack artefacts, archive audit docs, meaningful commits) | F-103 | Small |
| E5 | Dependency upgrades plus vulnerability scan | §14 | Medium |

### Phase F — Optional enhancements
Widget, weekly report, per-app limits, dynamic colour, tablet layouts, onboarding shortening (F-104, F-105).

---

## 20. Production Readiness Scorecard

Scores are not averaged; the verdict is set by the blockers.

| Area | Score | Reasoning and evidence |
|---|---|---|
| Core functionality | **5/10** | Instagram counting pipeline is well designed and passes extensive tests. YouTube time limit broken (F-011); forced update disables counting (F-012); accuracy issues (F-035, F-036, F-039). Not device-verified. |
| Feature reliability | **4/10** | Deadlock risk (F-008), account-scope races (F-043), notification storms (F-032), detection fragility with no telemetry (F-079). |
| Architecture | **5/10** | Sound layering intent and idempotent persistence. 2,300-line service, 11,000-line Worker file, anaemic domain layer, dual scope owners, triplicated UI flows. |
| Code quality | **5/10** | Careful in core areas. About 128 swallowed exceptions, about 3,000 lines of dead code, 0-byte files, giant composables. |
| Android compatibility | **6/10** | targetSdk 36, edge-to-edge, predictive back, no FGS or alarms. Main-thread IPC, OEM gaps, font-scale risk, unnecessary overlay permission. |
| UI/UX | **5/10** (code-based, NOT visually verified) | Ambitious, theme-aware. Three design systems, misleading copy, hardcoded prices, permission lock. |
| Security | **4/10** | Strong crypto, rules and HMAC. Path traversal (F-009), committed secret (F-007), App Check audit-only (F-048), per-isolate rate limits. |
| Privacy | **3/10** | Reads all apps' events (F-010), logs viewing history in release (F-038), "100% on device" claim false (F-017), over-inclusive backup (F-100), incomplete deletion (F-020, F-087). |
| Backend reliability | **3/10** | Webhook ordering logic broken (F-002 to F-006), no timeouts, purge limits, no monitoring. |
| Database integrity | **6/10** | Transactional Room writes, explicit migrations, strict Firestore rules. Unverified migration chain, scope-adoption gap, no PITR evidence. |
| Payments and subscriptions | **2/10** | Policy blocker (F-001), revocations likely ignored (F-002), paying users can lose access (F-003, F-004, F-006, F-015), price misdisplay (F-014, F-046). |
| Performance | **5/10** (inferred) | Bounded traversal and conflation. Global event processing, main-thread IPC, 1 Hz ticker. No measurements. |
| Battery efficiency | **4/10** (inferred, NOT measured) | No FGS or wakelocks. All-app event processing and continuous prefs writes are likely the dominant drains. |
| Testing | **6/10** | 1,862 passing tests. Fixtures diverge from production (thresholds, Razorpay payloads); no migration, instrumentation or concurrency tests; no CI. |
| Accessibility (of the app's own UI) | **4/10** | Good icon labelling, reduced motion respected. Contrast failures, missing semantics, small targets, no localization. |
| Play Store readiness | **2/10** | Billing policy, disclosure, misleading claims, account-deletion reachability, failing lint, brand mismatch. |
| Observability | **1/10** | No crash reporting, analytics, metrics or alerts; anomalies return 200 silently. |
| Maintainability | **4/10** | Huge files, duplication, 120+ conflicting docs, 6-commit history, OneDrive repository. |

---

## 21. Final Production Verdict

## **NOT READY FOR PRODUCTION**

**Why.**
- The app cannot pass Google Play review as built, because it sells digital subscriptions through Razorpay with no Play Billing or User Choice Billing (F-001).
- The payment backend's event-ordering logic likely ignores refunds, chargebacks, halts and cancellations, and can drop renewals and reconciles. That creates direct financial loss and lockouts for paying users (F-002, F-003, F-004, F-006).
- There is a likely cross-user data-read vulnerability (F-009) and a committed payment-provider secret (F-007).
- Public and in-app claims about price, trial and data handling are materially false (F-014, F-017).
- There is no crash reporting or alerting to detect any of these in the field (F-018).

**Remaining release blockers** (all must be closed and re-verified):
- F-001: Play Billing / UCB
- F-002, F-003, F-004, F-006: webhook and reconcile event-time logic
- F-007: rotate and purge secret
- F-009: path traversal
- F-012: forced-update lock
- F-014, F-017: price, trial and privacy claims
- F-016: accessibility prominent disclosure
- F-018: crash reporting and alerting
- F-019: release lint
- F-020, F-021: account deletion completeness and reachability

The other P1 items (F-008, F-010, F-011, F-013, F-015, F-022, F-100) should be fixed before a broad launch. They may be acceptable for a closed test track with monitoring in place.

---

## 22. Audit Limitations

- **No device or emulator interaction.** An AVD (`Pixel_10_Pro_XL`) exists, but no device was connected and the app was not installed or launched. All UI/UX, counting-accuracy, overlay, Strict Mode, notification, battery and OEM findings are **code-based**. Visual quality, actual Instagram/YouTube resource IDs and event rates on current app versions, and real battery drain are **NOT VERIFIED**.
- **No backend access.** No call was made to the production or staging Worker, Firestore or Razorpay. Webhook findings F-002 to F-006 are inferred from code plus knowledge of Razorpay payload shapes. Confirm them with Razorpay test-mode events in staging.
- **No signing credentials.** The release was built unsigned; no AAB was produced; no Play Console access.
- **Unit test execution.** Gradle reused up-to-date results from an earlier same-day run with unchanged inputs; tests were not re-executed from scratch in this session.
- **No dependency vulnerability scan** (OWASP or `npm audit`) and no licence audit were run.
- **No profiling** (startup, memory, jank, Battery Historian).
- **Firestore console settings** (PITR, backups, IAM, App Check enforcement in the Firebase console) and Cloudflare dashboard settings (secrets, observability) were not visible.
- **Coverage method.** The worker `index.js` (11,101 lines) and the largest Kotlin files were reviewed systematically by parallel sub-audits, each instructed to stay read-only. The lead auditor then re-verified every P0 and P1 finding, and a sample of P2 findings, against the source. Some P3 and P4 items rest on sub-audit evidence with the stated confidence.
- **Assumptions.**
  - Distribution is through Google Play, based on the Play In-App Updates and Play Integrity usage.
  - The target market is India (INR pricing).
  - F-022 assumes a build with DB ≤ v13 reached signed-in users.
- **Build side effects.** Running Gradle updated build outputs under `app/build/` and the already-tracked `.gradle/` cache files. No source, configuration, test or resource file was modified.

---

## 23. Final Verification Checklist

Use this after remediation. Every item must be ticked with evidence (log, screenshot, test name, or PR link).

### Policy and compliance
- [ ] Play Billing Library integrated; UCB choice screen shown on every purchase entry point; alternative-billing transactions reported; Play purchases verified server-side.
- [ ] A single accessibility disclosure, with an "Agree" CTA, gates every path to Accessibility Settings. It describes the data read, on-device processing, and BACK/HOME actions.
- [ ] Play Console Accessibility API declaration and video submitted.
- [ ] Terms, Privacy, Data-deletion pages, in-app legal, onboarding copy and store listing all state identical pricing, trial terms and data flows.
- [ ] Data Safety form matches actual collection: activity, identifiers, cloud sync, payment processor.
- [ ] One brand name across launcher, listing, disclosures, checkout descriptor and website.
- [ ] Account deletion is reachable with every permission revoked, reports errors, wipes local data, and the server purges every uid-linked collection.

### Payments
- [ ] Razorpay test-mode refund, halt, cancel, dispute-lost, and renewal events each change Firestore state correctly (staging, real payloads).
- [ ] Renewal at the period boundary with a delayed webhook keeps access during the grace period.
- [ ] Promo subscription correctly accepts ₹19 ×3, then ₹29.
- [ ] Restore and cancel endpoints persist state.
- [ ] Ineligible account never sees "₹2"; yearly subscriber sees yearly terms; cancelled-in-period user sees the "access until" view.
- [ ] Cancelled checkout does not re-open by itself.
- [ ] Lease lifetime ≤ 72 h; refund revokes access on the device within that window.

### Security and privacy
- [ ] Razorpay test key rotated; `git log -S` finds no secret in any branch; secret scanning enabled.
- [ ] `/api/restore/chunk` and all ID-taking endpoints reject `../` and other non-conforming IDs (negative tests).
- [ ] App Check enforced in production (web portal uses web App Check).
- [ ] Release logcat during a 30-minute session contains no creator, caption, audio, package names, uid or subscription IDs.
- [ ] Backup rules exclude auth persistence, request IDs and reel identifiers (`adb shell bmgr` test).

### Reliability and correctness
- [ ] Concurrency stress test (screen off/on and auth change during counting) produces no deadlock or ANR.
- [ ] YouTube viewing limit ejects; timer paused while screen is off or in another app.
- [ ] Available Play update does not lock the app or stop counting unless high priority or below the minimum version.
- [ ] Strict Mode cannot be disabled through platform toggles while active.
- [ ] Migration tests from every historical schema version pass; signed-in history survives the upgrade.
- [ ] Streak and badges are correct over a history longer than 91 days.
- [ ] Settings and badges isolated between two accounts on one device.
- [ ] Counting accuracy validated on a recorded device corpus: same-creator series, ads, paid partnerships, non-English locale, rapid flicks, ≥3 OEMs.

### Performance and battery
- [ ] 24 h Battery Historian soak shows no meaningful drain attributable to the app outside reel sessions.
- [ ] No 1 Hz timers or continuous SharedPreferences writes while idle (StrictMode or disk-write tracing).
- [ ] No main-thread IPC in accessibility callbacks (StrictMode or traces).

### Quality gates
- [ ] CI runs unit tests, Worker tests, `lintProdRelease` (0 errors) and builds a signed AAB on every PR.
- [ ] Crash reporting receives a forced test crash from a release build; Worker alerts fire on webhook `ignored_*`, 5xx rate and purge failures.
- [ ] WCAG AA contrast for all text tokens; TalkBack walkthrough of all screens; 200% font-scale walkthrough without clipping.
- [ ] Dependency vulnerability scan clean; OSS licences screen present.
- [ ] Repository moved out of OneDrive; build artefacts untracked; release built reproducibly from a tagged commit.

---

*End of report. This audit did not modify any application source, configuration, test, resource, or infrastructure. The only file created in the repository is this report.*
