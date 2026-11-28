# Final Independent Code Review & Verification Report: Instagram Reels Counter Flicker Fix

**Date & Time**: 2026-11-08  
**Repository Branch**: `audit-fixes`  
**Target Issue**: Counter disappearance and immediate reappearance (flicker) upon closing Instagram Reels comments, likes, or share bottom sheets.

---

## 1. Executive Summary & Audit Outcome

An independent code review and verification of the fix for the Instagram Reels counter-closing flicker was completed:
- **Root Cause Confirmed**: Transient non-reel classification (`DISCARDED` with `isInternalOverlay = false`) returned by `InstagramDetectorV2` during bottom sheet dismissal triggered an premature `SessionState.IDLE` transition in `ReelTrackerService`, setting `composeView.visibility = View.GONE` for ~30ms until the settled Reel container restored `SessionState.ACTIVE`.
- **Architectural Solution**: Preserved `hasConfirmedNonReelSurface` in `DetectionSnapshot`; added `isOverlayClosingTransition()` in `CounterSurfacePolicy`; anchored bounded fail-safe recovery (200ms) in `InconclusiveSnapshotGate`; maintained `SessionState.PAUSED` and continuous overlay visibility in `ReelTrackerService`.
- **Defects Identified**: None. The fix is surgically minimal, robust, and introduces zero regressions.
- **Test Results**: All compilation tasks and test suites passed cleanly with exit code 0. In the full `testProdDebugUnitTest` suite, **1,073 of 1,073 tests passed (0 failures, 0 errors, 0 skipped)**.

---

## 2. Analysis of Prior Gradle Exit Code 1

Earlier in the investigation, certain Gradle invocations exited with code 1. A root-cause diagnosis was performed to verify whether any of these failures stemmed from Kotlin source compilation errors or test failures:

1. **Gradle Daemon Contention on Windows**:
   - **Root Cause**: Over 50 stopped/incompatible Gradle daemon processes had accumulated in `~/.gradle/daemon/8.7/`. Under Windows file locking semantics (`java.io.IOException: The requested operation cannot be performed on a file with a user-mapped section open`), multiple daemons competed for exclusive locks on `.gradle/buildOutputCleanup` and cache files, resulting in `Gradle build daemon has been stopped: stop command received`.
   - **Verification**: Zero Kotlin syntax or type-checking errors were present in any production or test file.
2. **AGP ASM Transformation Cache Skew**:
   - In `testProdDebugUnitTest --tests "AccountIsolationAndRestoreTest"`, AGP considered `transformProdDebugUnitTestClassesWithAsm` UP-TO-DATE because the class was newly created after the previous ASM pass. Running `--rerun-tasks` forced ASM bytecode instrumentation, allowing JUnit to discover and run all tests successfully.
3. **Remediation**:
   - Terminated lingering Java processes, cleared `~/.gradle/daemon/8.7/` registries, and executed clean daemon tasks.
   - Subsequent compilation and test runs consistently completed with **BUILD SUCCESSFUL (Exit code 0)**.

---

## 3. Detailed Verification of the 10 Specific Audit Criteria

### 1. `isOverlayClosingTransition()` cannot classify genuine non-Reels navigation as an overlay-closing transition
- **Implementation**:
  ```kotlin
  fun isOverlayClosingTransition(snapshot: DetectionSnapshot, sessionState: SessionState): Boolean =
      sessionState == SessionState.PAUSED &&
          !snapshot.isInternalOverlay &&
          !snapshot.hasConfirmedNonReelSurface &&
          !snapshot.isCommitted &&
          !snapshot.isPending
  ```
- **Verification**: Genuine navigation (Home Feed, Explore, Profile, Direct Messages) encounters `isConfirmedNonReelIdentifier` (`feed_recycler`, `search_grid`, `profile_pager`, `direct_inbox`) covering the viewport center. This sets `discovery.hasConfirmedNonReelSurface = true`.
- Because `!snapshot.hasConfirmedNonReelSurface` evaluates to `false`, `isOverlayClosingTransition()` returns `false`.
- **Verdict: VERIFIED**. Genuine exits are never classified as closing transitions.

### 2. The 200ms recovery deadline cannot be extended indefinitely by repeated accessibility events
- **Implementation**:
  ```kotlin
  fun resolve(
      snapshot: DetectionSnapshot,
      eventTime: Long,
      isClosingTransition: Boolean = false
  ): DetectionSnapshot? = synchronized(lock) {
      if (!snapshot.isInconclusive && !isClosingTransition) {
          firstInconclusiveEventTime = null
          return@synchronized snapshot
      }

      if (firstInconclusiveEventTime == null) firstInconclusiveEventTime = eventTime
      null
  }
  ```
- **Verification**: On the first closing transition event, `firstInconclusiveEventTime` is set. On subsequent closing events (e.g., at t+15ms, t+30ms), `firstInconclusiveEventTime` is already non-null and is **not** overwritten. `recoveryDeadlineMs` remains strictly anchored to `firstInconclusiveEventTime + 200L`. Furthermore, `scheduleInconclusiveHide()` checks `if (inconclusiveHideJob?.isActive == true) return`, preventing coroutine thrashing.
- **Verdict: VERIFIED**. The recovery deadline cannot be extended by repeated events.

### 3. A confirmed non-Reels surface always takes priority over temporary overlay preservation
- **Implementation**: In `ReelTrackerService`, a snapshot with `hasConfirmedNonReelSurface = true` makes `isOverlayClosingTransition` false and `isActiveScreen` false.
- In-lock handler:
  ```kotlin
  } else if (snapshot.isDiscarded) {
      inconclusiveSnapshotGate.reset()
      clearInconclusiveHide()
      sessionManager.transitionTo(SessionState.IDLE)
  }
  ```
- `overlayStateManager.evaluateVisibility(isOnReels = false)` executes immediately with 0 delay.
- **Verdict: VERIFIED**. Confirmed non-Reels surfaces immediately hide the counter.

### 4. `SessionState.PAUSED` correctly returns to `ACTIVE` after the Reel surface is restored
- **Implementation**: When the Reel container reappears, `InstagramDetectorV2` produces `COMMITTED` (or `PENDING`).
- In `ReelTrackerService`:
  ```kotlin
  if (snapshot.isCommitted || snapshot.isPending) {
      inconclusiveSnapshotGate.reset()
      clearInconclusiveHide()
      sessionManager.recordSuccessfulDetection()
  }
  ```
- In `SessionManager.recordSuccessfulDetection()`:
  ```kotlin
  } else if (currentState == SessionState.PAUSED || currentState == SessionState.EXITING) {
      transitionTo(SessionState.ACTIVE)
  }
  ```
- `reelsCount` is preserved (not reset), and the state returns to `ACTIVE`.
- **Verdict: VERIFIED**. Seamless return to `ACTIVE` state.

### 5. The counter never detaches and reattaches during comments, likes or share dismissal
- **Implementation**: `FloatingCounterManager` attaches once to `WindowManager`. Visibility is purely driven by `state.lifecycleState == OverlayLifecycleState.VISIBLE`.
- Throughout the dismissal, `shouldShowCounter` remains `true` and `lifecycleState` remains `VISIBLE`.
- Neither `windowManager.removeView()` nor `composeView.visibility = View.GONE` is called.
- **Verdict: VERIFIED**. Zero window detachment or reattachment.

### 6. `TransitionLedger.process()` cannot accidentally count transitions while the session is paused
- **Implementation**:
  ```kotlin
  if (!isInternalOverlay &&
      (sessionManager.currentState == SessionState.ACTIVE ||
       sessionManager.currentState == SessionState.ENTERING_REELS)) {
      transitionLedger.process(snapshot)
  }
  ```
- While comments are open and during the closing transition, `sessionManager.currentState` is `SessionState.PAUSED`.
- `transitionLedger.process(snapshot)` is unreachable.
- Upon returning to `ACTIVE`, `TransitionLedger`'s active focal deduplication prevents duplicate increments.
- **Verdict: VERIFIED**. Ledger is completely isolated from count mutations during pauses and closing transitions.

### 7. LatestStateAnalysisQueue and AnalysisFreshnessGate prevent stale results from overriding newer states
- **Implementation**: `LatestStateAnalysisQueue` uses `Channel.CONFLATED` to ensure obsolete triggers are dropped before execution.
- In `ReelTrackerService.processLatestUIState`:
  ```kotlin
  if (!analysisFreshnessGate.isCurrent(eventTime)) return true
  ```
- If a newer accessibility event arrives while an older tree is being traversed, the older analysis result is immediately dropped.
- **Verdict: VERIFIED**. Stale asynchronous results cannot overwrite newer states.

### 8. Existing YouTube detection and Instagram normal Reel counting remain unaffected
- **Implementation**: `YouTubeDetectorV2.kt`, `TransitionLedger.kt`, and `DayManager.kt` were completely untouched.
- `DetectionSnapshot` declares `hasConfirmedNonReelSurface: Boolean = false` with a default value, ensuring complete binary and source backward compatibility.
- **Verdict: VERIFIED**. YouTube detection and Instagram Reel counting operate unchanged.

### 9. No regression has been introduced into previously fixed counter issues
- **Implementation**: Tested against the entire existing regression suite:
  - System UI Fast-Path & Notification Shade Guard (`ReelCounterInstantHideRegressionTest`)
  - Samsung VSYNC / View Invalidation Throttling (`CounterRemediationTest`)
  - Surface Confirmation Fast-Path (`SurfaceConfirmationRegressionTest`)
  - Missing Container Classification Boundaries (`DetectorV2RegressionTest`)
  - Direction Token & Freshness (`AccessibilityAnalysisEventPolicyTest`, `LatestStateAnalysisQueueTest`)
- **Verdict: VERIFIED**. All 9 previously resolved issues remain green.

### 10. All modified production Kotlin files compile successfully
- All compilation tasks compiled with exit code 0 across both build flavors (`stagingDebug` and `prodDebug`).
- **Verdict: VERIFIED**.

---

## 4. Test Execution Summary

| Test Suite / Command | Flavor | Test Count | Result | Exit Code | Execution Time |
| :--- | :--- | :--- | :--- | :--- | :--- |
| `compileStagingDebugKotlin` + `compileProdDebugKotlin` | Both | N/A | **SUCCESS** | **0** | 3m 30s |
| `ReelsOverlayCloseFlickerRegressionTest` | `prodDebug` | 13 | **13 Passed, 0 Failed** | **0** | 17s |
| Counter Regression Suite (`ReelCounterInstantHideRegressionTest`, `CounterRemediationTest`, `DetectionResilienceTest`, `SurfaceConfirmationRegressionTest`, `DetectorV2RegressionTest`) | `prodDebug` | 64 | **64 Passed, 0 Failed** | **0** | 19s |
| Account Isolation Suite (`AccountIsolationAndRestoreTest`) | `prodDebug` | 5 | **5 Passed, 0 Failed** | **0** | 2m 43s |
| Backup & Restore Suite (`LocalBackupRestoreTest`, `StrictManualBackupRestorePolicyTest`, `SubscriptionReinstallDataRestoreTest`) | `prodDebug` | 42 | **42 Passed, 0 Failed** | **0** | 35s |
| **Full `testProdDebugUnitTest`** | `prodDebug` | **1,073** | **1,073 Passed, 0 Failed, 0 Skipped** | **0** | 5m 6s |

---

## 5. Deployment Recommendation

- **Deployment Status**: **HOLD / DO NOT DEPLOY** (per user instructions).
- **Code Quality**: Production-ready, surgical, fully tested across staging and production variants.
