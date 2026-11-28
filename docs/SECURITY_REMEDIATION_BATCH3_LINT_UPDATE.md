# Remediation — Batch 3: Release Lint (F-019) and Update Handling (F-012)

Date: 2026-11-28 · Branch: `legacy-reel-increment-recovery` · Nothing committed or pushed.

Not touched: `worker/`, `PRODUCTION_READINESS_AUDIT.md`, tracking detection logic and unrelated UI. `MainScreen.kt` needed no change, because the update lock lives in `MainActivity.kt`.

## F-019 — Release lint failure: **Fixed**
- **Cause:** `TicksPremiumCelebrationOverlay.performHapticFeedback` called the vibrator, but `VIBRATE` was not declared in the manifest. Lint reported 2 `MissingPermission` errors. At runtime the `SecurityException` was swallowed by `catch (_: Exception) {}`, so the haptic never worked.
- **Changes:**
  - `AndroidManifest.xml`: added `<uses-permission android:name="android.permission.VIBRATE" />`. This is a normal permission, granted automatically with no user prompt.
  - `TicksPremiumCelebrationOverlay.kt`: the empty catch is replaced. A `SecurityException` is logged with `Log.w`, and any other exception with `Log.d`. Haptics remain non-fatal.
- **Result:** `gradlew lintProdRelease` reports **0 errors, 73 warnings** (warnings unchanged from the audit baseline).

## F-012 — Every update forced, app locked, counting disabled: **Fixed**
- **Cause:**
  - Any Play `UPDATE_AVAILABLE` with IMMEDIATE allowed was set to `UPDATE_REQUIRED`. There was no `updatePriority()` check.
  - Every cancel or failure set `UPDATE_FAILED`, which kept the app locked.
  - `ReelTrackerService.incrementProductionCount()` rejected every reel while `isUpdateRequired` was true.
- **Changes:**
  - **New `core/update/AppUpdatePolicy.kt`:** pure decision logic with no Play Core objects, so it is unit-testable.
    - **Mandatory** only when `updatePriority() >= 4` (`MANDATORY_UPDATE_PRIORITY`) *and* IMMEDIATE is allowed.
    - Any other available update becomes the new non-locking status **`UPDATE_AVAILABLE`**.
    - An existing mandatory lock is kept until Play reports `UPDATE_NOT_AVAILABLE`.
    - After a flow result, a mandatory flow that is cancelled or fails becomes `UPDATE_FAILED` (stays locked). A non-mandatory flow returns to `UPDATE_AVAILABLE` (unlocked).
  - **`AppUpdateStatus.kt`:** added `UPDATE_AVAILABLE`.
  - **`InAppUpdateManager.kt`:**
    - `checkForUpdate` and the resume path use `AppUpdatePolicy.resolveStatus` with `updatePriority()`.
    - The manager remembers whether the active flow is mandatory. Only a mandatory flow sets `UPDATE_IN_PROGRESS`, which locks.
    - `handleActivityResult` uses `statusAfterFlowResult`.
    - New `isUpdateAvailable` flow (any pending update). `isUpdateRequired` now means "locked", i.e. mandatory only.
  - **`MainActivity.kt`:** shows `MandatoryUpdateScreen` only when `AppUpdatePolicy.isAppLocked(status)`, so normal updates no longer lock the app.
  - **`ReelTrackerService.kt`:** removed the update gate from `incrementProductionCount()`. Counting is never dropped because of update state. The overlay is now fed from `isUpdateAvailable`.
  - **`OverlayStateManager.kt`:** `OverlayState.isUpdateRequired` is renamed to **`isUpdateAvailable`**, since it now reflects any pending update.
  - **`FloatingCounterManager.kt`:**
    - When `isUpdateAvailable` is true, the counter shows **"UPDATE"** instead of the number. This happens through a shared `floatingCounterPrimaryText()` helper.
    - The count keeps advancing underneath, and the real number returns when the update is no longer pending.
    - The existing update styling, width and recomposition behaviour are unchanged (field rename only).

## Tests
- **`core/update/InAppUpdateManagerTest.kt`** (12 tests, rewritten against the real `AppUpdatePolicy` instead of local copies of the old logic). It covers:
  - Priority 0–3 means `UPDATE_AVAILABLE`: not locked, but pending.
  - Priority 4–5 means `UPDATE_REQUIRED`: locked.
  - Priority 5 without IMMEDIATE is not forced.
  - A mandatory lock persists until Play reports no update.
  - Developer-triggered in-progress updates lock only when mandatory.
  - Unknown availability doesn't invent an update.
  - Cancelling or failing a **mandatory** flow stays locked; a **non-mandatory** flow stays unlocked.
- **New `services/UpdateAvailableCounterRegressionTest.kt`** (6 tests): the counter shows `"UPDATE"` when an update is available and the number otherwise, and the count keeps advancing while `"UPDATE"` shows. Source checks confirm that `incrementProductionCount` doesn't consult update state, and that the overlay is fed from `isUpdateAvailable` through the shared helper.
- **Updated `TransitionLedgerAcceptanceTest`:** it previously *required* the update gate in `incrementProductionCount`, which is the F-012 bug. It now asserts the gate is absent. The authorization and DayManager gate checks are unchanged.
- **Updated `FloatingCounterSamsungDisplayTest`:** field rename only.

## Verification
| Command | Result |
|---|---|
| `gradlew testProdDebugUnitTest --rerun` (forced fresh run) | 1387 tests, **1 failure**: `RequestOptimizationAndSecurityTest.testSubscriptionRepository_Behavioral_CallerCancellationDoesNotCancelSharedFlight` (expected 1 HTTP request, got 2). All Batch 3 tests passed: InAppUpdateManagerTest 12/12, UpdateAvailableCounterRegressionTest 6/6, TransitionLedgerAcceptanceTest 8/8, FloatingCounterSamsungDisplayTest 5/5. |
| Same class re-run in isolation with `--rerun`, ×3 | 22/22 passed each time. The failure is a timing-dependent flake in `SubscriptionRepository` single-flight code, which this batch does not touch. |
| `gradlew lintProdRelease` | **BUILD SUCCESSFUL: 0 errors, 73 warnings** |

Diff check:
- Changes are confined to the files listed above, plus the new `AppUpdatePolicy.kt` and the new test.
- The pre-existing uncommitted edits in these files were snapshotted beforehand and preserved; only the intended lines differ.
- An accidental CRLF→LF conversion of `FloatingCounterManager.kt` by `sed` was found and reverted, so its diff is only the real edits.

## Remaining risks / follow-ups
- **Mandatory updates now depend on Play Console priority.** A release meant to be forced must be published with in-app update priority 4 or 5 (set via the Play Developer API or the publishing tooling). Otherwise users only see the "UPDATE" nudge.
- **Optional updates have no in-app "Update now" entry point yet.** The overlay label only nudges; it doesn't start an update. `startImmediateUpdate` supports non-mandatory flows, but no UI calls it. A FLEXIBLE flow or a settings entry would be the natural next step.
- **The flaky `SubscriptionRepository` shared-flight test should be stabilised separately.** It is outside this batch.
- **Not verified on a device.** These changes have not been tested with a real Play update; Play internal app sharing would be the way to do it.
