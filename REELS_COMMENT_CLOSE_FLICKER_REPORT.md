# Investigation and Remediation Report: Instagram Reels Counter Flicker on Comments Closure

## 1. Executive Summary

A visibility flicker on the floating counter was observed in Instagram Reels:
- **Observed Behavior**: When a Reel is playing, the floating counter is visible (`SessionState.ACTIVE`). Opening comments keeps the counter visible (`SessionState.PAUSED`). However, at the exact instant the comments panel is closed, the floating counter disappears momentarily (`View.GONE`) and then immediately reappears (`View.VISIBLE`).
- **Root Cause**: During the bottom-sheet dismissal animation, the accessibility active window or root node transiently lacks both the `reels_viewer_root` container and the comments thread. Although the screen is not a confirmed exit, `InstagramDetectorV2.classifyInstagramMissingContainer` evaluated `nodesVisited >= 8 && !hasOverlayCandidate && !hadAccessFailure && !wasTruncated` as `true`, classifying the snapshot as `DISCARDED`. `ReelTrackerService` received `DISCARDED` with `isInternalOverlay = false`, immediately transitioning `SessionState.PAUSED -> SessionState.IDLE` and emitting `OverlayLifecycleState.HIDDEN`. `FloatingCounterManager` immediately hid the `ComposeView` (`View.GONE`). Approximately 30ms later, when the main Reel window settled, a `COMMITTED` snapshot arrived, restoring `SessionState.ACTIVE` and setting `View.VISIBLE`.
- **Solution Applied**: 
  1. Preserved `hasConfirmedNonReelSurface` from the discovery pass into `DetectionSnapshot`.
  2. Implemented `CounterSurfacePolicy.isOverlayClosingTransition(snapshot, sessionState)` to recognize when a session in `SessionState.PAUSED` receives an unconfirmed non-reel snapshot while closing an internal overlay.
  3. Hardened `InconclusiveSnapshotGate` to recognize transient closing transitions as non-departure evidence with a bounded 200ms fail-safe deadline.
  4. Updated `ReelTrackerService` to maintain `SessionState.PAUSED` and continuous overlay visibility during closing transitions, preventing transitions to `IDLE` unless a genuine confirmed non-Reel surface or untracked package departure is detected.
- **Verification**: 13 regression tests implemented in `ReelsOverlayCloseFlickerRegressionTest.kt` passing with 0 failures, alongside the entire broader test suite (`ReelCounterInstantHideRegressionTest`, `DetectorV2RegressionTest`, `AccessibilityAnalysisEventPolicyTest`, `LatestStateAnalysisQueueTest`).

---

## 2. Event Sequence Trace & Root Cause Analysis

### 2.1 The Event Sequence on Closing Comments

```
User watches Reel
  │
  ▼
[1] SessionState.ACTIVE, overlay visible (lifecycleState = VISIBLE, View.VISIBLE)
  │
  ▼ User taps comments button
[2] AccessibilityEvent (TYPE_WINDOW_STATE_CHANGED / TYPE_WINDOW_CONTENT_CHANGED)
  │  └─ InstagramDetectorV2 finds 'bottom_sheet_container' with 'comment_thread'
  │  └─ snapshot.isInternalOverlay = true (kind = REEL_COMMENTS)
  │  └─ SessionState transitions ACTIVE -> PAUSED
  │  └─ CounterSurfacePolicy.isPreservingReelOverlay = true
  │  └─ OverlayStateManager: shouldShowCounter = true, lifecycleState = VISIBLE
  │  └─ FloatingCounterManager: View.VISIBLE preserved (counting paused)
  │
  ▼ User dismisses comments panel (back gesture or swipe down)
[3] AccessibilityEvent fires for the dismissing bottom sheet window
  │  ├─ Active root is the dismissing sheet or animating window
  │  ├─ InstagramDetectorV2.findReelContainer runs:
  │  │   - 'reels_viewer_root' not found in bounds (container == null)
  │  │   - 'comment_thread' is detached/recycled (overlayKind == NONE)
  │  │   - No confirmed exit identifier present (hasConfirmedNonReelSurface == false)
  │  │   - nodesVisited >= 8 (e.g. 12-16 lingering bottom sheet nodes)
  │  ├─ classifyInstagramMissingContainer evaluates:
  │  │   isSufficientlyPopulated = nodesVisited >= 8 && !hasOverlayCandidate (true)
  │  │   isConfirmedExit = hasConfirmedNonReelSurface || isSufficientlyPopulated (true!)
  │  │   Returns SnapshotClassification.DISCARDED
  │  └─ DetectionSnapshot created with classification = DISCARDED
  │
  ▼ PRE-FIX BEHAVIOUR (THE BUG):
[4] ReelTrackerService.processLatestUIState processes the snapshot:
  │  ├─ isInternalOverlay = CounterSurfacePolicy.isPreservingReelOverlay(...) -> false
  │  ├─ isActiveScreen = snapshot.isCommitted || snapshot.isPending || isInternalOverlay -> false
  │  ├─ shouldShowCounter = false
  │  ├─ snapshot.isDiscarded -> sessionManager.transitionTo(SessionState.IDLE)
  │  ├─ overlayStateManager.evaluateVisibility(isOnReels = false)
  │  └─ overlayStateManager emits lifecycleState = HIDDEN
  │
  ▼ FloatingCounterManager collector receives HIDDEN:
[5] composeView.visibility = View.GONE  <--- MOMENTARY DISAPPEARANCE (FLICKER START)
  │
  ▼ ~30ms later, the main Reel window settles and accessibility event fires:
[6] InstagramDetectorV2 finds 'reels_viewer_root':
  │  ├─ snapshot.classification = COMMITTED
  │  ├─ sessionManager.recordSuccessfulDetection() -> transitions IDLE -> ACTIVE
  │  ├─ overlayStateManager.evaluateVisibility(isOnReels = true)
  │  └─ overlayStateManager emits lifecycleState = VISIBLE
  │
  ▼ FloatingCounterManager collector receives VISIBLE:
[7] composeView.visibility = View.VISIBLE <--- REAPPEARANCE (FLICKER END)
```

### 2.2 Why the Counter Was Hiding
The flicker was **not** caused by overlay detachment/reattachment or WindowManager churn. `FloatingCounterManager` remained attached to WindowManager throughout. The flicker was caused by a premature evaluation of `isOnReels = false` and `SessionState.IDLE` driven by a transient `DISCARDED` classification from the dismissing window.

---

## 3. Investigation of Other Reels UI Interactions

The same analysis was performed across all other temporary Reels surfaces:

| Surface | Detected Overlay Kind | Pre-Fix Closing Behavior | Post-Fix Closing Behavior |
| :--- | :--- | :--- | :--- |
| **Comments Bottom Sheet** | `InternalOverlayKind.REEL_COMMENTS` | Flicker (DISCARDED -> IDLE -> GONE -> VISIBLE) | **Continuous Visibility (PAUSED -> ACTIVE)** |
| **Likes Sheet / Likers List** | `InternalOverlayKind.REEL_ENGAGEMENT` (`likers_list`, `likes_sheet`) | Flicker (DISCARDED -> IDLE -> GONE -> VISIBLE) | **Continuous Visibility (PAUSED -> ACTIVE)** |
| **Share Interface / Direct Share** | `InternalOverlayKind.GENERIC` (bottom sheet / dialog) | Flicker (DISCARDED -> IDLE -> GONE -> VISIBLE) | **Continuous Visibility (PAUSED -> ACTIVE)** |
| **Audio / Sound Pivots** | `InternalOverlayKind.REEL_ENGAGEMENT` (`audio_pivot`, `sound_page`) | Flicker (DISCARDED -> IDLE -> GONE -> VISIBLE) | **Continuous Visibility (PAUSED -> ACTIVE)** |
| **Generic In-Reels Modals** | `InternalOverlayKind.GENERIC` (`Dialog`, `PopupWindow`) | Flicker (DISCARDED -> IDLE -> GONE -> VISIBLE) | **Continuous Visibility (PAUSED -> ACTIVE)** |

### Confirmed Non-Reel Navigation (Genuine Exits)
When a user navigates from Reels or comments to an actual non-Reel surface:
- **Home Feed**: `feed_recycler` detected -> `hasConfirmedNonReelSurface = true`.
- **Explore Tab**: `search_grid` detected -> `hasConfirmedNonReelSurface = true`.
- **Profile**: `profile_pager` detected -> `hasConfirmedNonReelSurface = true`.
- **Direct Messages**: `direct_inbox` detected -> `hasConfirmedNonReelSurface = true`.

Because `hasConfirmedNonReelSurface` is `true`, `isOverlayClosingTransition` evaluates to `false`, immediately triggering `SessionState.IDLE` and hiding the counter with **0ms delay**.

---

## 4. Architectural Solution & Exact Code Modifications

The fix was implemented through a four-tier defense-in-depth model preserving all existing contracts:

### 1. [DetectionSnapshot.kt](file:///c:/Users/pavan/OneDrive/Documents/REEL/app/src/main/java/com/reeltrak/app/services/tracking/engine/model/DetectionSnapshot.kt)
Added `hasConfirmedNonReelSurface: Boolean = false` to preserve discovery pass surface confirmation:
```kotlin
data class DetectionSnapshot(
    val timestamp: Long = defaultElapsedRealtime(),
    val wallClockTimeMillis: Long = System.currentTimeMillis(),
    val classification: SnapshotClassification = SnapshotClassification.DISCARDED,
    val fingerprint: SemanticFingerprint = SemanticFingerprint(),
    val platform: String = "Unknown",
    val nodeCount: Int = 0,
    val isInternalOverlay: Boolean = false,
    val internalOverlayKind: InternalOverlayKind = InternalOverlayKind.NONE,
    val feedTransitionToken: Long = 0L,
    val hasConfirmedNonReelSurface: Boolean = false
)
```

### 2. [InstagramDetectorV2.kt](file:///c:/Users/pavan/OneDrive/Documents/REEL/app/src/main/java/com/reeltrak/app/services/tracking/engine/detector/InstagramDetectorV2.kt)
In `completeAnalysis`, passed `discovery.hasConfirmedNonReelSurface` when `containerNode == null`:
```kotlin
return DetectionSnapshot(
    classification = classification,
    fingerprint = SemanticFingerprint("", "", "", platform = platformName),
    platform = platformName,
    nodeCount = discovery.nodesVisited,
    isInternalOverlay = false,
    hasConfirmedNonReelSurface = discovery.hasConfirmedNonReelSurface
)
```

### 3. [CounterSurfacePolicy.kt](file:///c:/Users/pavan/OneDrive/Documents/REEL/app/src/main/java/com/reeltrak/app/services/CounterSurfacePolicy.kt)
Defined `isOverlayClosingTransition`:
```kotlin
fun isOverlayClosingTransition(snapshot: DetectionSnapshot, sessionState: SessionState): Boolean =
    sessionState == SessionState.PAUSED &&
        !snapshot.isInternalOverlay &&
        !snapshot.hasConfirmedNonReelSurface &&
        !snapshot.isCommitted &&
        !snapshot.isPending
```

### 4. [InconclusiveSnapshotGate.kt](file:///c:/Users/pavan/OneDrive/Documents/REEL/app/src/main/java/com/reeltrak/app/services/tracking/InconclusiveSnapshotGate.kt)
Extended `resolve` to recognize closing transitions as non-departure evidence without extending the deadline repeatedly on consecutive closing events:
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

### 5. [ReelTrackerService.kt](file:///c:/Users/pavan/OneDrive/Documents/REEL/app/src/main/java/com/reeltrak/app/services/ReelTrackerService.kt)
Integrated the closing transition detection into the analysis pipeline:
- **Pre-lock resolution**:
  ```kotlin
  val isOverlayClosing = CounterSurfacePolicy.isOverlayClosingTransition(
      detectedSnapshot,
      sessionManager.currentState
  )
  val snapshot = inconclusiveSnapshotGate.resolve(
      detectedSnapshot,
      eventTime,
      isClosingTransition = isOverlayClosing
  )
  if (snapshot == null) {
      scheduleInconclusiveHide()
      return false
  }
  clearInconclusiveHide()
  ```
- **Inside pipeline lock**:
  ```kotlin
  val isOverlayClosingTransition = CounterSurfacePolicy.isOverlayClosingTransition(
      snapshot,
      sessionManager.currentState
  )
  val isActiveScreen = snapshot.isCommitted || snapshot.isPending || isInternalOverlay || isOverlayClosingTransition
  val shouldShowCounter = isActiveScreen &&
      (!isInternalOverlay || CounterSurfacePolicy.shouldShowCounterForOverlay(snapshot.internalOverlayKind))

  if (snapshot.isCommitted || snapshot.isPending) {
      inconclusiveSnapshotGate.reset()
      clearInconclusiveHide()
      sessionManager.recordSuccessfulDetection()
  } else if (isInternalOverlay) {
      inconclusiveSnapshotGate.reset()
      clearInconclusiveHide()
      sessionManager.transitionTo(SessionState.PAUSED)
  } else if (isOverlayClosingTransition) {
      inconclusiveSnapshotGate.markInconclusive(eventTime)
      scheduleInconclusiveHide()
  } else if (snapshot.isDiscarded) {
      inconclusiveSnapshotGate.reset()
      clearInconclusiveHide()
      sessionManager.transitionTo(SessionState.IDLE)
  }
  ```

---

## 5. Verification & Regression Tests

A comprehensive unit regression test suite was created in [`ReelsOverlayCloseFlickerRegressionTest.kt`](file:///c:/Users/pavan/OneDrive/Documents/REEL/app/src/test/java/com/reeltrak/app/services/tracking/ReelsOverlayCloseFlickerRegressionTest.kt):

| Test Case | Scenario Verified | Result |
| :--- | :--- | :--- |
| `scenario 1` | Reel → Comments opened → Comments closed (continuous visibility, no flicker) | **PASSED** (0.138s) |
| `scenario 2` | Multiple accessibility events during comments closure (deadline anchored to first event) | **PASSED** (<0.001s) |
| `scenario 3` | Temporary INCONCLUSIVE snapshot during closure (preserves visibility) | **PASSED** (0.001s) |
| `scenario 4` | Older NON_REEL_SURFACE result arriving after newer REEL_SURFACE result (freshness gate rejection) | **PASSED** (<0.001s) |
| `scenario 5` | Multiple conflicting snapshots with different timestamps maintain consistency | **PASSED** (<0.001s) |
| `scenario 6` | Rapidly opening and closing comments 5 times consecutively (continuous visibility throughout) | **PASSED** (0.005s) |
| `scenario 7` | Reel → Home feed (immediate hide via `hasConfirmedNonReelSurface`) | **PASSED** (<0.001s) |
| `scenario 8` | Reel → Explore (immediate hide via `hasConfirmedNonReelSurface`) | **PASSED** (0.001s) |
| `scenario 9` | Reel → Profile (immediate hide via `hasConfirmedNonReelSurface`) | **PASSED** (<0.001s) |
| `scenario 10` | Reel → Direct Messages (immediate hide via `hasConfirmedNonReelSurface`) | **PASSED** (0.001s) |
| `scenario 11` | Reel → Likes opened → Likes closed (continuous visibility) | **PASSED** (0.001s) |
| `scenario 12` | Reel → Share opened → Share closed (continuous visibility) | **PASSED** (<0.001s) |
| `source check`| Verifies presence and structure of closing transition logic in `ReelTrackerService` | **PASSED** (0.030s) |

### Broader Suite Verification
Executed alongside existing regression suites:
- `ReelCounterInstantHideRegressionTest`: **PASSED**
- `DetectorV2RegressionTest`: **PASSED**
- `AccessibilityAnalysisEventPolicyTest`: **PASSED**
- `LatestStateAnalysisQueueTest`: **PASSED**

---

## 6. Remaining Risks & Mitigations

1. **Risk**: An app freeze or deadlock while closing comments leaves the counter visible indefinitely.
   - **Mitigation**: Bounded 200ms `InconclusiveSnapshotGate.MAX_RECOVERY_MS` deadline. If no settled Reel or confirmed exit arrives within 200ms, `scheduleInconclusiveHide()` automatically transitions `SessionState.PAUSED -> SessionState.IDLE` and hides the counter.
2. **Risk**: User closes comments and immediately switches apps before the Reel settles.
   - **Mitigation**: Foreground package checks in `ReelTrackerService` execute synchronously before detector analysis. When `confirmedPackage != "com.instagram.android"`, the counter is hidden immediately without waiting for the 200ms recovery deadline.
3. **Risk**: Accidental double-counting of Reels when comments close.
   - **Mitigation**: `TransitionLedger.process()` is strictly guarded by `sessionManager.currentState == SessionState.ACTIVE || sessionManager.currentState == SessionState.ENTERING_REELS`. Because closing transitions remain in `SessionState.PAUSED`, the ledger is never invoked. When returning to `ACTIVE`, the ledger's deduplication history and active focal reel prevent any increment.
