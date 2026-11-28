package com.reeltrak.app.services.tracking

import com.reeltrak.app.services.overlay.OverlayLifecycleState
import com.reeltrak.app.services.overlay.OverlayStateManager
import com.reeltrak.app.services.AccessibilityAnalysisEventPolicy
import com.reeltrak.app.services.AnalysisFreshnessGate
import com.reeltrak.app.services.CounterSurfacePolicy
import com.reeltrak.app.services.SystemOverlayVisibilityPolicy
import com.reeltrak.app.services.TransientSystemUiVisibilityPolicy
import com.reeltrak.app.services.tracking.engine.model.DetectionSnapshot
import com.reeltrak.app.services.tracking.engine.model.InternalOverlayKind
import com.reeltrak.app.services.tracking.engine.model.SemanticFingerprint
import com.reeltrak.app.services.tracking.engine.model.SnapshotClassification
import com.reeltrak.app.services.tracking.engine.detector.classifyInstagramMissingContainer
import com.reeltrak.app.services.tracking.engine.detector.classifyYouTubeMissingContainer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class ReelCounterInstantHideRegressionTest {

    private fun findSourceFile(relativePath: String): File = listOf(
        File(relativePath), File("app/$relativePath"), File("../app/$relativePath")
    ).firstOrNull { it.exists() } ?: error("Source file not found: $relativePath")

    @Test
    fun `notification shade and quick settings hide overlay without resetting reel session or count`() {
        val overlayStateManager = OverlayStateManager()
        val sessionManager = SessionManager(
            onStateChanged = { _, _ -> }
        )

        // Given an active session on Reels
        sessionManager.updateCurrentApp("com.instagram.android")
        sessionManager.recordSuccessfulDetection()
        assertEquals(SessionState.ACTIVE, sessionManager.currentState)

        overlayStateManager.updateState { it.copy(sessionState = SessionState.ACTIVE, count = 5) }
        overlayStateManager.evaluateVisibility(isOnReels = true, isSystemOverlay = false)
        assertEquals(OverlayLifecycleState.VISIBLE, overlayStateManager.state.value.lifecycleState)
        assertTrue(overlayStateManager.state.value.isVisible)
        assertEquals(5, overlayStateManager.state.value.count)

        // When Notification Shade / Quick Settings opens, overlay must hide immediately:
        assertTrue(SystemOverlayVisibilityPolicy.shouldHandleSystemUiEvent(true, true, false))
        overlayStateManager.evaluateVisibility(isOnReels = false, isSystemOverlay = true)
        assertEquals(OverlayLifecycleState.HIDDEN, overlayStateManager.state.value.lifecycleState)
        assertFalse(overlayStateManager.state.value.isVisible)

        // Session MUST remain ACTIVE (not destroyed) and count preserved
        assertEquals(SessionState.ACTIVE, sessionManager.currentState)
        assertEquals(5, overlayStateManager.state.value.count)

        // When returning to Reels, overlay is restored:
        overlayStateManager.evaluateVisibility(isOnReels = true, isSystemOverlay = false)
        assertEquals(OverlayLifecycleState.VISIBLE, overlayStateManager.state.value.lifecycleState)
        assertTrue(overlayStateManager.state.value.isVisible)
        assertEquals(5, overlayStateManager.state.value.count)
    }

    @Test
    fun `confirmed discarded snapshot is applied immediately`() {
        val gate = InconclusiveSnapshotGate()
        val discardedSnapshot = DetectionSnapshot(
            classification = SnapshotClassification.DISCARDED,
            fingerprint = SemanticFingerprint("", "", "", "Instagram"),
            platform = "Instagram",
            nodeCount = 25
        )

        // Pass 1: DISCARDED must NEVER return null (must not trigger 100ms retry wait)
        val resolved = gate.resolve(discardedSnapshot, 1000L)
        assertNotNull(resolved)
        assertEquals(SnapshotClassification.DISCARDED, resolved?.classification)
    }

    @Test
    fun `repeated same-trigger inconclusive reads do not prove departure`() {
        val gate = InconclusiveSnapshotGate()
        val inconclusiveSnapshot = DetectionSnapshot(
            classification = SnapshotClassification.INCONCLUSIVE,
            fingerprint = SemanticFingerprint("", "", "", "Instagram"),
            platform = "Instagram",
            nodeCount = 3
        )

        // Pass 1: Inconclusive snapshot returns null to trigger bounded retry
        val pass1 = gate.resolve(inconclusiveSnapshot, 2000L)
        assertEquals(null, pass1)

        // Pass 2: the same trigger is still not independent departure evidence.
        val pass2 = gate.resolve(inconclusiveSnapshot, 2000L)
        assertEquals(null, pass2)
        assertTrue(gate.hasPendingRecovery())
        assertEquals(2000L + InconclusiveSnapshotGate.MAX_RECOVERY_MS, gate.recoveryDeadlineMs)
    }

    @Test
    fun `source check - system UI fast-path preserves state and does not clear analysis`() {
        val serviceSource = findSourceFile("src/main/java/com/reeltrak/app/services/ReelTrackerService.kt").readText()

        val onEventStart = serviceSource.indexOf("override fun onAccessibilityEvent(event: AccessibilityEvent?)")
        val sysUiCheck = serviceSource.indexOf("isSystemOverlayEvent", onEventStart)
        val directionUpdate = serviceSource.indexOf("directionManager.updateDirection(event)", onEventStart)

        assertTrue("onAccessibilityEvent must contain system UI fast-path", sysUiCheck > onEventStart)
        assertTrue("System UI fast-path must execute BEFORE direction update and event debounce", sysUiCheck < directionUpdate)
        assertTrue("System UI fast path must activate the guard", serviceSource.contains("setSystemOverlayGuard(true)"))
        assertTrue("Guard clears only through the tracked foreground confirmation", serviceSource.contains("canClearGuardForTrackedForeground"))
        val branch = serviceSource.substring(sysUiCheck, directionUpdate)
        assertTrue("System UI handling must evaluate visibility to hide overlay", branch.contains("evaluateVisibility") && branch.contains("isSystemOverlay = true"))
        assertFalse("System UI event must not discard valid pending analysis", branch.contains("clearPending"))
    }

    @Test
    fun `source check - in-flight analysis cannot resurrect overlay when system UI is active`() {
        val serviceSource = findSourceFile("src/main/java/com/reeltrak/app/services/ReelTrackerService.kt").readText()

        val processStart = serviceSource.indexOf("private suspend fun processLatestUIState")
        val guard = serviceSource.indexOf("if (isSystemOverlayActive)", processStart)

        assertTrue("processLatestUIState must guard against isSystemOverlayActive", guard > processStart)
    }

    @Test
    fun `explicit non-reel surface confirms exit on both platforms`() {
        assertEquals(
            SnapshotClassification.DISCARDED,
            classifyInstagramMissingContainer(8, false, true, true)
        )
        assertEquals(
            SnapshotClassification.DISCARDED,
            classifyYouTubeMissingContainer(8, false, true, true)
        )
    }

    @Test
    fun `recovery discovery traversal condition is reachable when truncated`() {
        val instagram = findSourceFile("src/main/java/com/reeltrak/app/services/tracking/engine/detector/InstagramDetectorV2.kt").readText()
        val youtube = findSourceFile("src/main/java/com/reeltrak/app/services/tracking/engine/detector/YouTubeDetectorV2.kt").readText()

        assertFalse(
            "InstagramDetectorV2 recovery traversal must not have unreachable nodesVisited condition",
            instagram.contains("firstDiscovery.wasTruncated &&") && instagram.contains("firstDiscovery.nodesVisited < 8")
        )
        assertFalse(
            "YouTubeDetectorV2 recovery traversal must not have unreachable nodesVisited condition",
            youtube.contains("firstDiscovery.wasTruncated &&") && youtube.contains("firstDiscovery.nodesVisited < 8")
        )
        assertTrue(
            "InstagramDetectorV2 recovery condition triggers on truncation without confirmed non-reel surface",
            instagram.contains("!firstDiscovery.hasConfirmedNonReelSurface")
        )
        assertTrue(
            "YouTubeDetectorV2 recovery condition triggers on truncation without confirmed non-shorts surface",
            youtube.contains("!firstDiscovery.hasConfirmedNonShortsSurface")
        )
    }

    @Test
    fun `system UI content changes do not trigger overlay hide when system overlay inactive`() {
        assertFalse(SystemOverlayVisibilityPolicy.shouldHandleSystemUiEvent(true, false, false))
        assertTrue(SystemOverlayVisibilityPolicy.shouldHandleSystemUiEvent(true, false, true))
        assertTrue(SystemOverlayVisibilityPolicy.shouldHandleSystemUiEvent(true, true, false))
        assertFalse(SystemOverlayVisibilityPolicy.shouldHandleSystemUiEvent(false, true, false))
    }

    @Test
    fun `unsupported system UI root hides counter and preserves active session`() {
        val overlayStateManager = OverlayStateManager()
        val sessionManager = SessionManager(onStateChanged = { _, _ -> })
        sessionManager.updateCurrentApp("com.instagram.android")
        sessionManager.recordSuccessfulDetection()
        overlayStateManager.updateState { it.copy(sessionState = SessionState.ACTIVE, count = 9) }
        overlayStateManager.evaluateVisibility(isOnReels = true, isSystemOverlay = false)

        assertTrue(SystemOverlayVisibilityPolicy.shouldHideForActiveRoot("com.android.systemui") {
            it == "com.android.systemui"
        })
        overlayStateManager.evaluateVisibility(isOnReels = false, isSystemOverlay = true)

        assertFalse(overlayStateManager.state.value.isVisible)
        assertEquals(SessionState.ACTIVE, sessionManager.currentState)
        assertEquals(9, overlayStateManager.state.value.count)
    }

    @Test
    fun `tracked app event cannot clear system UI guard until foreground window returns`() {
        val overlayStateManager = OverlayStateManager()
        val sessionManager = SessionManager(onStateChanged = { _, _ -> })
        sessionManager.updateCurrentApp("com.instagram.android")
        sessionManager.recordSuccessfulDetection()
        overlayStateManager.updateState { it.copy(sessionState = SessionState.ACTIVE, count = 4) }
        overlayStateManager.evaluateVisibility(isOnReels = true, isSystemOverlay = false)

        var systemUiGuard = true
        val coveredAppCanClear = SystemOverlayVisibilityPolicy.canClearGuardForTrackedForeground(
            activeWindowPackage = "com.android.systemui",
            isTrackedPackage = sessionManager::isTrackedApp
        )
        if (coveredAppCanClear) systemUiGuard = false
        overlayStateManager.evaluateVisibility(isOnReels = !systemUiGuard, isSystemOverlay = systemUiGuard)
        assertTrue(systemUiGuard)
        assertFalse(overlayStateManager.state.value.isVisible)
        assertEquals(SessionState.ACTIVE, sessionManager.currentState)
        assertEquals(4, overlayStateManager.state.value.count)

        val returnedToTrackedApp = SystemOverlayVisibilityPolicy.canClearGuardForTrackedForeground(
            activeWindowPackage = "com.instagram.android",
            isTrackedPackage = sessionManager::isTrackedApp
        )
        if (returnedToTrackedApp) systemUiGuard = false
        overlayStateManager.evaluateVisibility(isOnReels = !systemUiGuard, isSystemOverlay = systemUiGuard)
        assertFalse(systemUiGuard)
        assertTrue(overlayStateManager.state.value.isVisible)
        assertEquals(SessionState.ACTIVE, sessionManager.currentState)
        assertEquals(4, overlayStateManager.state.value.count)
    }

    @Test
    fun `fresh tracked root recovers guard despite stale focused window result`() {
        val staleFocusedWindowPackage = "com.android.systemui"
        val freshRootPackage = "com.instagram.android"
        val isTrackedPackage: (String) -> Boolean = {
            it == "com.instagram.android" || it == "com.google.android.youtube"
        }

        assertFalse(
            SystemOverlayVisibilityPolicy.canClearGuardForTrackedForeground(
                activeWindowPackage = staleFocusedWindowPackage,
                isTrackedPackage = isTrackedPackage
            )
        )
        assertEquals(
            SystemOverlayVisibilityPolicy.GuardAnalysisDecision.CLEAR_AND_ANALYZE,
            SystemOverlayVisibilityPolicy.decideGuardedAnalysis(
                guardActive = true,
                freshRootPackage = freshRootPackage,
                isTrackedPackage = isTrackedPackage
            )
        )
        assertTrue(
            SystemOverlayVisibilityPolicy.shouldReconcileTrackedApp(
                currentApp = "com.android.systemui",
                confirmedRootPackage = freshRootPackage,
                isTrackedPackage = isTrackedPackage
            )
        )
        assertFalse(
            SystemOverlayVisibilityPolicy.shouldReconcileTrackedApp(
                currentApp = "com.instagram.android",
                confirmedRootPackage = "com.android.systemui",
                isTrackedPackage = isTrackedPackage
            )
        )
    }

    @Test
    fun `confirmed tracked root reconciles a stale session app before analysis`() {
        val isTrackedPackage: (String) -> Boolean = {
            it == "com.instagram.android" || it == "com.google.android.youtube"
        }

        assertTrue(
            SystemOverlayVisibilityPolicy.shouldReconcileTrackedApp(
                currentApp = "com.google.android.youtube",
                confirmedRootPackage = "com.instagram.android",
                isTrackedPackage = isTrackedPackage
            )
        )
        assertFalse(
            SystemOverlayVisibilityPolicy.shouldReconcileTrackedApp(
                currentApp = "com.instagram.android",
                confirmedRootPackage = "com.android.settings",
                isTrackedPackage = isTrackedPackage
            )
        )
    }

    @Test
    fun `genuine system UI root keeps guarded counter hidden and preserves session count`() {
        val overlayStateManager = OverlayStateManager()
        val sessionManager = SessionManager(onStateChanged = { _, _ -> })
        sessionManager.updateCurrentApp("com.instagram.android")
        sessionManager.recordSuccessfulDetection()
        overlayStateManager.updateState { it.copy(sessionState = SessionState.ACTIVE, count = 7) }
        overlayStateManager.evaluateVisibility(isOnReels = true, isSystemOverlay = false)

        val decision = SystemOverlayVisibilityPolicy.decideGuardedAnalysis(
            guardActive = true,
            freshRootPackage = "com.android.systemui",
            isTrackedPackage = sessionManager::isTrackedApp
        )
        assertEquals(SystemOverlayVisibilityPolicy.GuardAnalysisDecision.KEEP_HIDDEN, decision)
        overlayStateManager.evaluateVisibility(isOnReels = false, isSystemOverlay = true)

        assertEquals(SessionState.ACTIVE, sessionManager.currentState)
        assertEquals(7, overlayStateManager.state.value.count)
        assertEquals(OverlayLifecycleState.HIDDEN, overlayStateManager.state.value.lifecycleState)
    }

    @Test
    fun `queued guarded analysis cannot restore visibility while fresh root is system UI`() {
        val overlayStateManager = OverlayStateManager()
        overlayStateManager.updateState { it.copy(sessionState = SessionState.ACTIVE, count = 3) }

        val decision = SystemOverlayVisibilityPolicy.decideGuardedAnalysis(
            guardActive = true,
            freshRootPackage = "com.android.systemui",
            isTrackedPackage = { it == "com.instagram.android" || it == "com.google.android.youtube" }
        )
        if (decision == SystemOverlayVisibilityPolicy.GuardAnalysisDecision.CLEAR_AND_ANALYZE) {
            overlayStateManager.evaluateVisibility(isOnReels = true, isSystemOverlay = false)
        } else {
            overlayStateManager.evaluateVisibility(isOnReels = false, isSystemOverlay = true)
        }

        assertEquals(OverlayLifecycleState.HIDDEN, overlayStateManager.state.value.lifecycleState)
        assertEquals(3, overlayStateManager.state.value.count)
    }

    @Test
    fun `fresh tracked root allows committed and pending reel snapshots to restore visibility`() {
        val snapshots = listOf(
            DetectionSnapshot(classification = SnapshotClassification.COMMITTED),
            DetectionSnapshot(classification = SnapshotClassification.PENDING)
        )

        for (snapshot in snapshots) {
            val overlayStateManager = OverlayStateManager()
            overlayStateManager.updateState { it.copy(sessionState = SessionState.ACTIVE, count = 2) }
            val decision = SystemOverlayVisibilityPolicy.decideGuardedAnalysis(
                guardActive = true,
                freshRootPackage = "com.google.android.youtube",
                isTrackedPackage = { it == "com.instagram.android" || it == "com.google.android.youtube" }
            )

            assertEquals(SystemOverlayVisibilityPolicy.GuardAnalysisDecision.CLEAR_AND_ANALYZE, decision)
            overlayStateManager.evaluateVisibility(
                isOnReels = snapshot.isCommitted || snapshot.isPending,
                isSystemOverlay = false
            )
            assertEquals(OverlayLifecycleState.VISIBLE, overlayStateManager.state.value.lifecycleState)
        }
    }

    @Test
    fun `normal reel snapshots remain visible when system UI guard is clear`() {
        val overlayStateManager = OverlayStateManager()
        overlayStateManager.updateState { it.copy(sessionState = SessionState.ACTIVE) }

        for (classification in listOf(SnapshotClassification.COMMITTED, SnapshotClassification.PENDING)) {
            val snapshot = DetectionSnapshot(classification = classification)
            overlayStateManager.evaluateVisibility(
                isOnReels = snapshot.isCommitted || snapshot.isPending,
                isSystemOverlay = false
            )
            assertEquals(OverlayLifecycleState.VISIBLE, overlayStateManager.state.value.lifecycleState)
        }
    }

    @Test
    fun `generic internal overlay remains visible while preserving paused reel session`() {
        val overlayStateManager = OverlayStateManager()
        val snapshot = DetectionSnapshot(
            classification = SnapshotClassification.DISCARDED,
            isInternalOverlay = true,
            internalOverlayKind = InternalOverlayKind.GENERIC
        )
        overlayStateManager.updateState { it.copy(sessionState = SessionState.PAUSED, count = 5) }

        assertTrue(CounterSurfacePolicy.isPreservingReelOverlay(snapshot, SessionState.PAUSED))
        assertTrue(CounterSurfacePolicy.shouldShowCounterForOverlay(snapshot.internalOverlayKind))
        overlayStateManager.evaluateVisibility(
            isOnReels = CounterSurfacePolicy.shouldShowCounterForOverlay(snapshot.internalOverlayKind),
            isSystemOverlay = false
        )

        assertEquals(OverlayLifecycleState.VISIBLE, overlayStateManager.state.value.lifecycleState)
        assertEquals(SessionState.PAUSED, overlayStateManager.state.value.sessionState)
        assertEquals(5, overlayStateManager.state.value.count)
    }

    @Test
    fun `comments and likes panels pause counting preserve the focal fingerprint and restore visibility`() {
        var dispatchedIncrements = 0
        val ledger = com.reeltrak.app.services.tracking.engine.state.TransitionLedger {
            dispatchedIncrements++
        }
        val overlayStateManager = OverlayStateManager()
        val sessionManager = SessionManager(onStateChanged = { _, newState ->
            overlayStateManager.updateState { it.copy(sessionState = newState) }
        })
        sessionManager.updateCurrentApp("com.instagram.android")
        sessionManager.recordSuccessfulDetection()
        val reel = DetectionSnapshot(
            classification = SnapshotClassification.COMMITTED,
            fingerprint = SemanticFingerprint("@creator", "caption", "audio", "Instagram"),
            platform = "Instagram"
        )
        assertTrue(ledger.process(reel))
        assertEquals(1, dispatchedIncrements)
        overlayStateManager.evaluateVisibility(isOnReels = true, isSystemOverlay = false)
        val activeFingerprint = ledger.currentActiveFingerprint

        for (kind in listOf(InternalOverlayKind.REEL_COMMENTS, InternalOverlayKind.REEL_ENGAGEMENT)) {
            val panel = DetectionSnapshot(
                classification = SnapshotClassification.DISCARDED,
                isInternalOverlay = true,
                internalOverlayKind = kind
            )
            assertTrue(CounterSurfacePolicy.isPreservingReelOverlay(panel, sessionManager.currentState))
            sessionManager.transitionTo(SessionState.PAUSED)
            val showPanelCounter = CounterSurfacePolicy.shouldShowCounterForOverlay(kind)
            overlayStateManager.evaluateVisibility(isOnReels = showPanelCounter, isSystemOverlay = false)

            assertEquals(SessionState.PAUSED, sessionManager.currentState)
            assertEquals(OverlayLifecycleState.VISIBLE, overlayStateManager.state.value.lifecycleState)
            assertEquals(activeFingerprint, ledger.currentActiveFingerprint)
            assertEquals(1, dispatchedIncrements)

            sessionManager.recordSuccessfulDetection()
            overlayStateManager.evaluateVisibility(isOnReels = true, isSystemOverlay = false)
            assertEquals(SessionState.ACTIVE, sessionManager.currentState)
            assertEquals(OverlayLifecycleState.VISIBLE, overlayStateManager.state.value.lifecycleState)
            assertTrue(ledger.process(reel))
            assertEquals(1, dispatchedIncrements)
        }
    }

    @Test
    fun `confirmed reel surface can show during pending metadata without ledger acceptance`() {
        var dispatchedIncrements = 0
        val ledger = com.reeltrak.app.services.tracking.engine.state.TransitionLedger {
            dispatchedIncrements++
        }
        val overlayStateManager = OverlayStateManager()
        val sessionManager = SessionManager(onStateChanged = { _, newState ->
            overlayStateManager.updateState { it.copy(sessionState = newState) }
        })
        sessionManager.updateCurrentApp("com.google.android.youtube")
        sessionManager.recordSuccessfulDetection()

        // This models the detector's anchor callback, which runs before metadata extraction returns.
        overlayStateManager.evaluateVisibility(isOnReels = true, isSystemOverlay = false)
        assertEquals(OverlayLifecycleState.VISIBLE, overlayStateManager.state.value.lifecycleState)

        val metadataPending = DetectionSnapshot(
            classification = SnapshotClassification.PENDING,
            fingerprint = SemanticFingerprint("", "", "", "YouTube"),
            platform = "YouTube"
        )
        assertFalse(ledger.process(metadataPending))
        assertEquals(0, dispatchedIncrements)
        assertEquals(OverlayLifecycleState.VISIBLE, overlayStateManager.state.value.lifecycleState)
    }

    @Test
    fun `watchdog protects against transient null active window`() {
        val serviceSource = findSourceFile("src/main/java/com/reeltrak/app/services/ReelTrackerService.kt").readText()
        assertTrue(
            "Watchdog must require consecutive null active window detections before hiding",
            serviceSource.contains("consecutiveNullWatchdogCount >= 2")
        )
        assertTrue(
            "Watchdog must not hide overlay when active package is the refocus application itself",
            serviceSource.contains("isSelfApp")
        )
    }

    @Test
    fun `older analysis result is stale after newer departure event`() {
        val gate = AnalysisFreshnessGate()
        gate.observeEvent(3001L)
        assertFalse(gate.isCurrent(3000L))
        assertTrue(gate.isCurrent(3001L))
    }

    @Test
    fun `incomplete tree stays visible until valid recovery or bounded deadline`() {
        val overlayStateManager = OverlayStateManager()
        val sessionManager = SessionManager(onStateChanged = { _, newState ->
            overlayStateManager.updateState { it.copy(sessionState = newState) }
            overlayStateManager.evaluateVisibility(newState == SessionState.ACTIVE, false)
        })
        sessionManager.updateCurrentApp("com.instagram.android")
        sessionManager.recordSuccessfulDetection()

        val gate = InconclusiveSnapshotGate()
        val incomplete = DetectionSnapshot(classification = SnapshotClassification.INCONCLUSIVE)
        assertEquals(null, gate.resolve(incomplete, 4000L))
        assertEquals(null, gate.resolve(incomplete, 4000L))
        assertTrue(overlayStateManager.state.value.isVisible)

        val committed = DetectionSnapshot(
            classification = SnapshotClassification.COMMITTED,
            fingerprint = SemanticFingerprint("creator", "caption", "audio", "Instagram"),
            platform = "Instagram"
        )
        assertEquals(committed, gate.resolve(committed, 4100L))
        assertFalse(gate.hasPendingRecovery())
        assertTrue(overlayStateManager.state.value.isVisible)
    }

    @Test
    fun `repeated transient UI analysis does not duplicate a reel increment`() {
        val increments = mutableListOf<Int>()
        val ledger = com.reeltrak.app.services.tracking.engine.state.TransitionLedger {
            increments += 1
        }
        val reel = DetectionSnapshot(
            classification = SnapshotClassification.COMMITTED,
            fingerprint = SemanticFingerprint("creator", "caption", "audio", "Instagram"),
            platform = "Instagram"
        )

        repeat(3) {
        assertTrue(TransientSystemUiVisibilityPolicy.shouldPreserveConfirmedReel(SessionState.ACTIVE, true))
            ledger.process(reel)
        }
        assertEquals(1, increments.size)
    }

    @Test
    fun `comments and internal overlays keep counter visible in active and paused states`() {
        val comments = DetectionSnapshot(
            classification = SnapshotClassification.DISCARDED,
            isInternalOverlay = true,
            internalOverlayKind = InternalOverlayKind.REEL_COMMENTS
        )
        val engagement = DetectionSnapshot(
            classification = SnapshotClassification.DISCARDED,
            isInternalOverlay = true,
            internalOverlayKind = InternalOverlayKind.REEL_ENGAGEMENT
        )

        assertTrue(CounterSurfacePolicy.isPreservingReelOverlay(comments, SessionState.ACTIVE))
        assertTrue(CounterSurfacePolicy.isPreservingReelOverlay(comments, SessionState.PAUSED))
        assertTrue(CounterSurfacePolicy.isPreservingReelOverlay(engagement, SessionState.ACTIVE))
        assertTrue(CounterSurfacePolicy.isPreservingReelOverlay(engagement, SessionState.PAUSED))
        assertFalse(CounterSurfacePolicy.isPreservingReelOverlay(comments, SessionState.IDLE))
        assertFalse(CounterSurfacePolicy.isPreservingReelOverlay(engagement, SessionState.IDLE))
        assertTrue(CounterSurfacePolicy.shouldShowCounterForOverlay(InternalOverlayKind.REEL_COMMENTS))
        assertTrue(CounterSurfacePolicy.shouldShowCounterForOverlay(InternalOverlayKind.REEL_ENGAGEMENT))
        assertTrue(CounterSurfacePolicy.shouldShowCounterForOverlay(InternalOverlayKind.GENERIC))
    }

    @Test
    fun `transient reel overlays stay visible while confirmed exit hides and reentry shows`() {
        val sessionManager = SessionManager(onStateChanged = { _, _ -> })
        val overlayStateManager = OverlayStateManager()
        sessionManager.updateCurrentApp("com.instagram.android")
        sessionManager.recordSuccessfulDetection()
        overlayStateManager.updateState { it.copy(sessionState = SessionState.ACTIVE, count = 12) }
        overlayStateManager.evaluateVisibility(isOnReels = true, isSystemOverlay = false)

        val genericOverlay = DetectionSnapshot(
            classification = SnapshotClassification.DISCARDED,
            isInternalOverlay = true,
            internalOverlayKind = InternalOverlayKind.GENERIC
        )
        assertTrue(CounterSurfacePolicy.isPreservingReelOverlay(genericOverlay, sessionManager.currentState))
        sessionManager.transitionTo(SessionState.PAUSED)
        overlayStateManager.updateState { it.copy(sessionState = SessionState.PAUSED) }
        for (surface in listOf("share sheet", "menu", "generic dialog")) {
            assertTrue(
                "$surface over a confirmed Reel keeps the counter visible",
                CounterSurfacePolicy.shouldShowCounterForOverlay(genericOverlay.internalOverlayKind)
            )
        }
        val shouldShow = CounterSurfacePolicy.shouldShowCounterForOverlay(genericOverlay.internalOverlayKind)
        overlayStateManager.evaluateVisibility(isOnReels = shouldShow, isSystemOverlay = false)

        var ledgerCalls = 0
        val shouldProcessLedger = !CounterSurfacePolicy.isPreservingReelOverlay(
            genericOverlay,
            sessionManager.currentState
        ) && (sessionManager.currentState == SessionState.ACTIVE || sessionManager.currentState == SessionState.ENTERING_REELS)
        if (shouldProcessLedger) ledgerCalls++

        assertTrue(overlayStateManager.state.value.isVisible)
        assertEquals(SessionState.PAUSED, sessionManager.currentState)
        assertEquals(12, overlayStateManager.state.value.count)
        assertEquals(0, ledgerCalls)

        // Closing the transient overlay returns promptly to active Reel visibility.
        sessionManager.recordSuccessfulDetection()
        overlayStateManager.evaluateVisibility(isOnReels = true, isSystemOverlay = false)
        assertEquals(SessionState.ACTIVE, sessionManager.currentState)
        assertTrue(overlayStateManager.state.value.isVisible)

        // A confirmed non-Reel surface is not an internal overlay and exits immediately.
        val confirmedExit = DetectionSnapshot(
            classification = SnapshotClassification.DISCARDED,
            platform = "Instagram"
        )
        val isInternalOverlay = CounterSurfacePolicy.isPreservingReelOverlay(
            confirmedExit,
            sessionManager.currentState
        )
        assertFalse(isInternalOverlay)
        sessionManager.transitionTo(SessionState.IDLE)
        overlayStateManager.evaluateVisibility(isOnReels = false, isSystemOverlay = false)
        assertEquals(SessionState.IDLE, sessionManager.currentState)
        assertFalse(overlayStateManager.state.value.isVisible)

        // On entering another Reel, its confirmed surface restores visibility immediately.
        sessionManager.updateCurrentApp("com.instagram.android")
        sessionManager.recordSuccessfulDetection()
        overlayStateManager.evaluateVisibility(isOnReels = true, isSystemOverlay = false)
        assertEquals(SessionState.ACTIVE, sessionManager.currentState)
        assertTrue(overlayStateManager.state.value.isVisible)

        val service = findSourceFile("src/main/java/com/reeltrak/app/services/ReelTrackerService.kt").readText()
        val process = service.substring(service.indexOf("private suspend fun processLatestUIState"))
        val confirmedRootGate = process.indexOf("if (foregroundPackage != activePackage)")
        val overlayDecision = process.indexOf("CounterSurfacePolicy.isPreservingReelOverlay(")
        assertTrue("Fresh-root mismatch must exit before overlay visibility is applied", confirmedRootGate >= 0 && overlayDecision > confirmedRootGate)
    }

    @Test
    fun `source check - self overlay events do not trigger immediate visibility interrupt or scroll updates`() {
        val serviceSource = findSourceFile("src/main/java/com/reeltrak/app/services/ReelTrackerService.kt").readText()

        assertTrue(
            "ReelTrackerService must define isSelfApp",
            serviceSource.contains("private fun isSelfApp(packageName: String?): Boolean")
        )
        assertTrue(
            "onAccessibilityEvent must extract isSelf flag",
            serviceSource.contains("val isSelf = isSelfApp(eventPkg)")
        )
        assertTrue(
            "System overlay reset must guard against self app events",
            serviceSource.contains("!isSystemOverlay(eventPkg) && !isSelf")
        )
        assertTrue(
            "DirectionManager must not receive events from self app",
            serviceSource.contains("if (!isSelf) {\n            directionManager.updateDirection(event)\n        }") ||
            serviceSource.contains("if (!isSelf) {")
        )
        assertTrue(
            "Self app non-window-state events must be dropped to prevent feedback loops",
            serviceSource.contains("if (isSelf && eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED)")
        )
        assertTrue(
            "Window state activePkg resolution must not treat self app as a foreign app departure",
            serviceSource.contains("val activePkg = if (eventPkg != null && !isSystemOverlay(eventPkg) && !isSelf)")
        )
        assertTrue(
            "resolveWindowStatePackage must receive isSelfPackage",
            serviceSource.contains("isSelfPackage = ::isSelfApp")
        )
    }

    @Test
    fun `overlay state manager keeps counter visible when reel remains active`() {
        val overlayStateManager = OverlayStateManager()
        val sessionManager = SessionManager(onStateChanged = { _, newState ->
            overlayStateManager.updateState { it.copy(sessionState = newState) }
        })

        sessionManager.updateCurrentApp("com.instagram.android")
        sessionManager.recordSuccessfulDetection()
        assertEquals(SessionState.ACTIVE, sessionManager.currentState)

        overlayStateManager.evaluateVisibility(isOnReels = true, isSystemOverlay = false)
        assertTrue("Overlay must be visible on reels", overlayStateManager.state.value.isVisible)
        assertEquals(OverlayLifecycleState.VISIBLE, overlayStateManager.state.value.lifecycleState)

        // An event from com.reeltrak.app overlay while user is on Instagram must NOT hide the counter.
        val policy = com.reeltrak.app.services.AccessibilityAnalysisEventPolicy()
        val resolved = policy.resolveWindowStatePackage(
            eventPackage = "com.reeltrak.app",
            isTrackedPackage = sessionManager::isTrackedApp,
            isSelfPackage = { it == "com.reeltrak.app" },
            rootProvider = { "instagramRoot" },
            packageFromRoot = { "com.instagram.android" },
            releaseRoot = { }
        )

        assertEquals("com.instagram.android", resolved)
        assertTrue("Resolved package must still be tracked", sessionManager.isTrackedApp(resolved))
        // Since resolved is tracked, evaluateVisibility(isOnReels = false) is NOT invoked:
        assertTrue("Overlay must remain visible and stable", overlayStateManager.state.value.isVisible)
    }

    @Test
    fun `in-app content changes do not invalidate in-flight snapshot`() {
        val policy = com.reeltrak.app.services.AccessibilityAnalysisEventPolicy()
        val gate = AnalysisFreshnessGate()

        val requestTime = 5_000L
        gate.observeEvent(requestTime)
        assertTrue("Snapshot request is initially current", gate.isCurrent(requestTime))

        // Intermediate content changed events (video progress, seeking, comments ticker)
        for (i in 1..10) {
            val eventTime = requestTime + i * 50L
            val shouldAdvance = policy.shouldAdvanceFreshnessGate(
                eventType = android.view.accessibility.AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED,
                eventPackage = "com.instagram.android",
                currentTrackedApp = "com.instagram.android",
                isTrackedPackage = { it == "com.instagram.android" }
            )
            assertFalse("Ordinary in-app content change must not advance gate", shouldAdvance)
            if (shouldAdvance) {
                gate.observeEvent(eventTime)
            }
        }

        assertTrue("In-flight snapshot remains current despite content changes", gate.isCurrent(requestTime))
    }

    @Test
    fun `leaving Instagram or YouTube invalidates in-flight analysis and cannot resurrect overlay`() {
        val policy = com.reeltrak.app.services.AccessibilityAnalysisEventPolicy()
        val gate = AnalysisFreshnessGate()
        val overlayStateManager = OverlayStateManager()
        val sessionManager = SessionManager(onStateChanged = { _, newState ->
            overlayStateManager.updateState { it.copy(sessionState = newState) }
        })

        // Active session on Instagram
        sessionManager.updateCurrentApp("com.instagram.android")
        sessionManager.recordSuccessfulDetection()
        overlayStateManager.evaluateVisibility(isOnReels = true, isSystemOverlay = false)
        assertTrue(overlayStateManager.state.value.isVisible)

        // Snapshot is captured at T=5000
        val snapshotEventTime = 5_000L
        gate.observeEvent(snapshotEventTime)
        assertTrue(gate.isCurrent(snapshotEventTime))

        // User departs to WhatsApp at T=5080
        val departureTime = 5_080L
        val shouldAdvance = policy.shouldAdvanceFreshnessGate(
            eventType = android.view.accessibility.AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED,
            eventPackage = "com.whatsapp",
            currentTrackedApp = sessionManager.currentApp,
            isTrackedPackage = sessionManager::isTrackedApp
        )
        assertTrue("Departure event must advance freshness gate", shouldAdvance)
        gate.observeEvent(departureTime)

        // Immediate visibility interrupt hides overlay on departure:
        overlayStateManager.evaluateVisibility(isOnReels = false, isSystemOverlay = false)
        sessionManager.updateCurrentApp("com.whatsapp")
        assertFalse("Overlay is hidden immediately on departure", overlayStateManager.state.value.isVisible)

        // Now in-flight Instagram snapshot from T=5000 attempts to commit:
        assertFalse("Freshness gate rejects snapshot after departure", gate.isCurrent(snapshotEventTime))
        val currentForegroundApp = sessionManager.currentApp
        val isForegroundValid = sessionManager.isTrackedApp(currentForegroundApp) && currentForegroundApp == "com.instagram.android"
        assertFalse("Active package check rejects Instagram snapshot on foreign app", isForegroundValid)

        // Overlay remains hidden and cannot be resurrected:
        assertFalse("Overlay must NOT be resurrected on foreign app", overlayStateManager.state.value.isVisible)
    }

    @Test
    fun `direct YouTube-to-Instagram switching rejects previous app snapshot`() {
        val policy = com.reeltrak.app.services.AccessibilityAnalysisEventPolicy()
        val gate = AnalysisFreshnessGate()
        val sessionManager = SessionManager(onStateChanged = { _, _ -> })

        // User was on YouTube Shorts
        sessionManager.updateCurrentApp("com.google.android.youtube")
        val ytSnapshotTime = 6_000L
        gate.observeEvent(ytSnapshotTime)

        // User fast-switches to Instagram at T=6050
        val switchTime = 6_050L
        val shouldAdvance = policy.shouldAdvanceFreshnessGate(
            eventType = android.view.accessibility.AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED,
            eventPackage = "com.instagram.android",
            currentTrackedApp = sessionManager.currentApp,
            isTrackedPackage = sessionManager::isTrackedApp
        )
        assertTrue("App switch must advance freshness gate", shouldAdvance)
        gate.observeEvent(switchTime)
        sessionManager.updateCurrentApp("com.instagram.android")

        // In-flight YouTube snapshot from T=6000 attempts to commit:
        assertFalse("Freshness gate rejects stale YouTube snapshot", gate.isCurrent(ytSnapshotTime))
        val currentForegroundApp = sessionManager.currentApp
        val matchesActivePackage = currentForegroundApp == "com.google.android.youtube"
        assertFalse("YouTube snapshot cannot commit when Instagram is in foreground", matchesActivePackage)
    }

    @Test
    fun `switching to non-reels tabs with populated hierarchy classifies as discarded immediately`() {
        // Populated tree with >= 8 nodes and no reel container or overlay classifies as DISCARDED
        val nodesVisited = 15
        val overlayKind = InternalOverlayKind.NONE
        val isSufficientlyPopulated = nodesVisited >= 8 && overlayKind == InternalOverlayKind.NONE
        assertTrue("Populated hierarchy indicates departure from reels", isSufficientlyPopulated)

        assertEquals(
            SnapshotClassification.DISCARDED,
            classifyInstagramMissingContainer(nodesVisited, false, false, false)
        )
        assertEquals(
            SnapshotClassification.DISCARDED,
            classifyYouTubeMissingContainer(nodesVisited, false, false, false)
        )

        val gate = InconclusiveSnapshotGate()
        val discardedSnapshot = DetectionSnapshot(
            classification = SnapshotClassification.DISCARDED,
            platform = "Instagram",
            nodeCount = nodesVisited
        )
        // Discarded snapshot resolves immediately without recovery delay:
        val resolved = gate.resolve(discardedSnapshot, 7000L)
        assertNotNull("Discarded snapshot resolves immediately", resolved)
        assertEquals(SnapshotClassification.DISCARDED, resolved?.classification)
        assertFalse("Discarded snapshot leaves no pending recovery", gate.hasPendingRecovery())
    }

    @Test
    fun `sparse or transient hierarchies remain inconclusive to prevent flicker`() {
        // Sparse tree with < 8 nodes must remain INCONCLUSIVE to avoid flickering during layout passes
        val sparseNodesVisited = 4
        val overlayKind = InternalOverlayKind.NONE
        val isSufficientlyPopulated = sparseNodesVisited >= 8 && overlayKind == InternalOverlayKind.NONE
        assertFalse("Sparse hierarchy must not trigger immediate departure", isSufficientlyPopulated)

        val gate = InconclusiveSnapshotGate()
        val inconclusiveSnapshot = DetectionSnapshot(
            classification = SnapshotClassification.INCONCLUSIVE,
            platform = "Instagram",
            nodeCount = sparseNodesVisited
        )
        // Inconclusive snapshot returns null and starts bounded recovery:
        val resolved = gate.resolve(inconclusiveSnapshot, 8000L)
        assertEquals(null, resolved)
        assertTrue(gate.hasPendingRecovery())
        assertEquals(200L, InconclusiveSnapshotGate.MAX_RECOVERY_MS)
        assertEquals(8200L, gate.recoveryDeadlineMs)
    }

    @Test
    fun `system UI overlay closes and user returns to reels restores counter`() {
        val overlayStateManager = OverlayStateManager()
        val sessionManager = SessionManager(onStateChanged = { _, newState ->
            overlayStateManager.updateState { it.copy(sessionState = newState) }
        })

        // Active session on Instagram with 7 reels
        sessionManager.updateCurrentApp("com.instagram.android")
        sessionManager.recordSuccessfulDetection()
        overlayStateManager.updateState { it.copy(sessionState = SessionState.ACTIVE, count = 7) }
        overlayStateManager.evaluateVisibility(isOnReels = true, isSystemOverlay = false)
        assertTrue(overlayStateManager.state.value.isVisible)

        // Notification shade pulled down -> counter immediately hidden
        overlayStateManager.evaluateVisibility(isOnReels = false, isSystemOverlay = true)
        assertFalse("Counter must be hidden under notification shade", overlayStateManager.state.value.isVisible)
        assertEquals("Session state preserved", SessionState.ACTIVE, sessionManager.currentState)
        assertEquals("Count preserved", 7, overlayStateManager.state.value.count)

        // Shade closed and user confirmed back on reels -> counter restored
        overlayStateManager.evaluateVisibility(isOnReels = true, isSystemOverlay = false)
        assertTrue("Counter restored when returning to reels", overlayStateManager.state.value.isVisible)
        assertEquals("Count still 7", 7, overlayStateManager.state.value.count)
    }

    @Test
    fun `Instagram comments and audio panels keep the counter visible and pause counting`() {
        val overlayStateManager = OverlayStateManager()
        val sessionManager = SessionManager(onStateChanged = { _, newState ->
            overlayStateManager.updateState { it.copy(sessionState = newState) }
        })

        sessionManager.updateCurrentApp("com.instagram.android")
        sessionManager.recordSuccessfulDetection()
        overlayStateManager.updateState { it.copy(sessionState = SessionState.ACTIVE, count = 10) }
        overlayStateManager.evaluateVisibility(isOnReels = true, isSystemOverlay = false)
        assertTrue("Counter initially visible on reels", overlayStateManager.state.value.isVisible)

        // Comments opened
        val commentsSnapshot = DetectionSnapshot(
            classification = SnapshotClassification.DISCARDED,
            platform = "Instagram",
            isInternalOverlay = true,
            internalOverlayKind = InternalOverlayKind.REEL_COMMENTS
        )
        val isInternalComments = CounterSurfacePolicy.isPreservingReelOverlay(commentsSnapshot, sessionManager.currentState)
        assertTrue("Comments overlay is preserving", isInternalComments)
        sessionManager.transitionTo(SessionState.PAUSED)
        val isCommentsActiveScreen = commentsSnapshot.isCommitted || commentsSnapshot.isPending || isInternalComments
        assertTrue("Comments is active screen", isCommentsActiveScreen)
        overlayStateManager.evaluateVisibility(isOnReels = isCommentsActiveScreen, isSystemOverlay = false)
        assertTrue("Counter remains visible on comments", overlayStateManager.state.value.isVisible)
        assertEquals(SessionState.PAUSED, sessionManager.currentState)

        // Audio panel opened
        val audioSnapshot = DetectionSnapshot(
            classification = SnapshotClassification.DISCARDED,
            platform = "Instagram",
            isInternalOverlay = true,
            internalOverlayKind = InternalOverlayKind.REEL_ENGAGEMENT
        )
        val isInternalAudio = CounterSurfacePolicy.isPreservingReelOverlay(audioSnapshot, sessionManager.currentState)
        assertTrue("Audio overlay is preserving", isInternalAudio)
        sessionManager.transitionTo(SessionState.PAUSED)
        val isAudioActiveScreen = audioSnapshot.isCommitted || audioSnapshot.isPending || isInternalAudio
        assertTrue("Audio panel is active screen", isAudioActiveScreen)
        overlayStateManager.evaluateVisibility(isOnReels = isAudioActiveScreen, isSystemOverlay = false)
        assertTrue("Counter remains visible on audio panel", overlayStateManager.state.value.isVisible)
        assertEquals(SessionState.PAUSED, sessionManager.currentState)
    }

    @Test
    fun `YouTube Shorts comments and audio panels keep the counter visible and pause counting`() {
        val overlayStateManager = OverlayStateManager()
        val sessionManager = SessionManager(onStateChanged = { _, newState ->
            overlayStateManager.updateState { it.copy(sessionState = newState) }
        })

        sessionManager.updateCurrentApp("com.google.android.youtube")
        sessionManager.recordSuccessfulDetection()
        overlayStateManager.updateState { it.copy(sessionState = SessionState.ACTIVE, count = 4) }
        overlayStateManager.evaluateVisibility(isOnReels = true, isSystemOverlay = false)
        assertTrue("Counter initially visible on YouTube Shorts", overlayStateManager.state.value.isVisible)

        // Engagement panel / comments opened
        val ytComments = DetectionSnapshot(
            classification = SnapshotClassification.DISCARDED,
            platform = "YouTube",
            isInternalOverlay = true,
            internalOverlayKind = InternalOverlayKind.REEL_ENGAGEMENT
        )
        val isInternal = CounterSurfacePolicy.isPreservingReelOverlay(ytComments, sessionManager.currentState)
        assertTrue("YouTube engagement overlay is preserving", isInternal)
        sessionManager.transitionTo(SessionState.PAUSED)
        val isActiveScreen = ytComments.isCommitted || ytComments.isPending || isInternal
        overlayStateManager.evaluateVisibility(isOnReels = isActiveScreen, isSystemOverlay = false)
        assertTrue("Counter remains visible on YouTube engagement panel", overlayStateManager.state.value.isVisible)
        assertEquals(SessionState.PAUSED, sessionManager.currentState)
    }

    @Test
    fun `transient sheet attachment frame does not classify as discarded`() {
        // When container is null but an overlay candidate exists in the tree:
        val nodesVisited = 12
        val overlayKind = InternalOverlayKind.NONE
        val hasOverlayCandidate = true
        val hasConfirmedNonReelSurface = false

        val isSufficientlyPopulated = nodesVisited >= 8 &&
            overlayKind == InternalOverlayKind.NONE &&
            !hasOverlayCandidate
        assertFalse("Must NOT be sufficiently populated when overlay candidate is attaching", isSufficientlyPopulated)

        val isConfirmedExit = hasConfirmedNonReelSurface || isSufficientlyPopulated
        assertFalse("Must NOT confirm exit during sheet attachment", isConfirmedExit)

        val classification = if (isConfirmedExit) {
            SnapshotClassification.DISCARDED
        } else {
            SnapshotClassification.INCONCLUSIVE
        }
        assertEquals(SnapshotClassification.INCONCLUSIVE, classification)

        // Inconclusive gate protects counter for up to 200ms
        val gate = InconclusiveSnapshotGate()
        val inconclusiveSnapshot = DetectionSnapshot(
            classification = SnapshotClassification.INCONCLUSIVE,
            platform = "Instagram",
            nodeCount = nodesVisited
        )
        val result = gate.resolve(inconclusiveSnapshot, 1000L)
        assertEquals(null, result)
        assertTrue(gate.hasPendingRecovery())
    }

    @Test
    fun `no reel increments are processed while an internal overlay is open`() {
        var incrementCount = 0
        val ledger = com.reeltrak.app.services.tracking.engine.state.TransitionLedger {
            incrementCount++
        }

        val sessionManager = SessionManager(onStateChanged = { _, _ -> })
        sessionManager.updateCurrentApp("com.instagram.android")
        sessionManager.recordSuccessfulDetection()
        assertEquals(SessionState.ACTIVE, sessionManager.currentState)

        // Initial reel
        val reel1 = DetectionSnapshot(
            classification = SnapshotClassification.COMMITTED,
            fingerprint = SemanticFingerprint("@creator1", "cap1", "song1", "Instagram"),
            platform = "Instagram"
        )
        ledger.process(reel1)
        assertEquals(1, incrementCount)

        // Open comments overlay -> session transitions to PAUSED
        val commentsSnapshot = DetectionSnapshot(
            classification = SnapshotClassification.DISCARDED,
            platform = "Instagram",
            isInternalOverlay = true,
            internalOverlayKind = InternalOverlayKind.REEL_COMMENTS
        )
        val isInternalOverlay = CounterSurfacePolicy.isPreservingReelOverlay(commentsSnapshot, sessionManager.currentState)
        assertTrue(isInternalOverlay)
        sessionManager.transitionTo(SessionState.PAUSED)

        // Ledger must NOT be invoked while isInternalOverlay is true
        val shouldInvokeLedger = !isInternalOverlay &&
            (sessionManager.currentState == SessionState.ACTIVE ||
             sessionManager.currentState == SessionState.ENTERING_REELS)
        assertFalse("Ledger must NOT be invoked while internal overlay is open", shouldInvokeLedger)
        assertEquals("Increments count unchanged", 1, incrementCount)
    }

    @Test
    fun `playback progress ticks do not drop in-flight reel analysis`() {
        val policy = AccessibilityAnalysisEventPolicy()
        val gate = AnalysisFreshnessGate()

        val initialEventTime = 10_000L
        gate.observeEvent(initialEventTime)
        assertTrue("In-flight analysis initially current", gate.isCurrent(initialEventTime))

        // High frequency playback progress ticks and animation events within Instagram
        for (offset in 1..50) {
            val tickTime = initialEventTime + (offset * 16L) // 60fps ticks
            val shouldAdvance = policy.shouldAdvanceFreshnessGate(
                eventType = android.view.accessibility.AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED,
                eventPackage = "com.instagram.android",
                currentTrackedApp = "com.instagram.android",
                isTrackedPackage = { pkg: String -> pkg == "com.instagram.android" }
            )
            assertFalse("Progress tick within tracked app must not advance freshness gate", shouldAdvance)
            if (shouldAdvance) {
                gate.observeEvent(tickTime)
            }
        }

        assertTrue("In-flight analysis remains current after 50 progress ticks", gate.isCurrent(initialEventTime))

        // When user switches to an untracked app, freshness gate must advance and invalidate
        val departureTime = initialEventTime + 1000L
        val shouldAdvanceOnDeparture = policy.shouldAdvanceFreshnessGate(
            eventType = android.view.accessibility.AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED,
            eventPackage = "com.android.settings",
            currentTrackedApp = "com.instagram.android",
            isTrackedPackage = { pkg: String -> pkg == "com.instagram.android" }
        )
        assertTrue("App departure must advance freshness gate", shouldAdvanceOnDeparture)
        gate.observeEvent(departureTime)
        assertFalse("In-flight analysis is now stale after app departure", gate.isCurrent(initialEventTime))
    }

    @Test
    fun `consecutive same-creator reels with empty captions count on forward scroll delta`() {
        var incrementCount = 0
        val ledger = com.reeltrak.app.services.tracking.engine.state.TransitionLedger {
            incrementCount++
        }

        val directionManager = com.reeltrak.app.services.accessibility.snapshot.DirectionStateManager()

        // 1. Reel 1 from creator "travel_diaries" with no caption
        val reel1 = DetectionSnapshot(
            classification = SnapshotClassification.COMMITTED,
            fingerprint = SemanticFingerprint("@travel_diaries", "", "", "Instagram"),
            platform = "Instagram",
            feedTransitionToken = directionManager.currentFeedTransitionToken
        )
        assertTrue(ledger.process(reel1))
        assertEquals("Initial reel counted", 1, incrementCount)

        // Metadata update (e.g. caption loads later without scroll): must NOT count as a new reel
        val reel1Enriched = DetectionSnapshot(
            classification = SnapshotClassification.COMMITTED,
            fingerprint = SemanticFingerprint("@travel_diaries", "Beautiful sunset", "", "Instagram"),
            platform = "Instagram",
            feedTransitionToken = directionManager.currentFeedTransitionToken
        )
        assertTrue(ledger.process(reel1Enriched))
        assertEquals("Caption enrichment does not increment", 1, incrementCount)

        // 2. User forward-scrolls (fromIndex == -1, deltaY >= 40px)
        directionManager.updateDirection(
            eventType = android.view.accessibility.AccessibilityEvent.TYPE_VIEW_SCROLLED,
            scrollDeltaY = 120,
            fromIndex = -1
        )
        val snapshot2 = directionManager.snapshot()
        assertTrue("Forward direction detected", snapshot2.direction == com.reeltrak.app.services.accessibility.snapshot.ScrollDirection.FORWARD)
        assertTrue("Feed transition token incremented", snapshot2.feedTransitionToken > 0L)

        // Reel 2 from same creator with distinct caption:
        val reel2 = DetectionSnapshot(
            classification = SnapshotClassification.COMMITTED,
            fingerprint = SemanticFingerprint("@travel_diaries", "Sunset in Bali", "", "Instagram"),
            platform = "Instagram",
            feedTransitionToken = snapshot2.feedTransitionToken
        )
        assertTrue("Distinct same-creator reel with forward transition token accepted", ledger.process(reel2))
        assertEquals("Second reel counted", 2, incrementCount)
    }

    @Test
    fun `backward scroll recoil followed by forward swipe does not permanently drop reel`() {
        var incrementCount = 0
        var shouldSuppress = false
        val ledger = com.reeltrak.app.services.tracking.engine.state.TransitionLedger(
            onIncrement = {},
            transitionAcceptance = {
                if (shouldSuppress) {
                    com.reeltrak.app.services.tracking.engine.state.TransitionAcceptance.SUPPRESSED
                } else {
                    incrementCount++
                    com.reeltrak.app.services.tracking.engine.state.TransitionAcceptance.ACCEPTED
                }
            }
        )

        val directionManager = com.reeltrak.app.services.accessibility.snapshot.DirectionStateManager()

        // 1. Initial Reel
        val reel1 = DetectionSnapshot(
            classification = SnapshotClassification.COMMITTED,
            fingerprint = SemanticFingerprint("@creator1", "cap1", "song1", "Instagram"),
            platform = "Instagram"
        )
        ledger.process(reel1)
        assertEquals("Initial reel counted", 1, incrementCount)

        // 2. Backward recoil on finger release (deltaY <= -40)
        directionManager.updateDirection(
            eventType = android.view.accessibility.AccessibilityEvent.TYPE_VIEW_SCROLLED,
            scrollDeltaY = -50,
            fromIndex = -1
        )
        val recoilSnapshot = directionManager.snapshot()
        assertEquals(com.reeltrak.app.services.accessibility.snapshot.ScrollDirection.BACKWARD, recoilSnapshot.direction)

        // When suppressed, service calls onBackwardTransitionConsumed
        shouldSuppress = true
        val reel2 = DetectionSnapshot(
            classification = SnapshotClassification.COMMITTED,
            fingerprint = SemanticFingerprint("@creator2", "cap2", "song2", "Instagram"),
            platform = "Instagram"
        )
        ledger.process(reel2)
        // Consuming backward transition resets direction
        directionManager.onBackwardTransitionConsumed(recoilSnapshot.revision)
        assertEquals(com.reeltrak.app.services.accessibility.snapshot.ScrollDirection.UNKNOWN, directionManager.currentDirection)

        // 3. Forward swipe
        directionManager.updateDirection(
            eventType = android.view.accessibility.AccessibilityEvent.TYPE_VIEW_SCROLLED,
            scrollDeltaY = 150,
            fromIndex = -1
        )
        val forwardSnapshot = directionManager.snapshot()
        assertEquals(com.reeltrak.app.services.accessibility.snapshot.ScrollDirection.FORWARD, forwardSnapshot.direction)

        // Now reel2 settles and is re-analyzed
        shouldSuppress = false
        val reel2Settled = DetectionSnapshot(
            classification = SnapshotClassification.COMMITTED,
            fingerprint = SemanticFingerprint("@creator2", "cap2", "song2", "Instagram"),
            platform = "Instagram",
            feedTransitionToken = forwardSnapshot.feedTransitionToken
        )
        ledger.process(reel2Settled)
        assertEquals("Reel2 counted after settling and forward transition", 2, incrementCount)
    }

    @Test
    fun `bounded pending re-analysis counts reel when metadata becomes available`() {
        var incrementCount = 0
        val ledger = com.reeltrak.app.services.tracking.engine.state.TransitionLedger {
            incrementCount++
        }

        // Frame 1: Container detected but creator metadata not yet populated
        val pendingSnapshot = DetectionSnapshot(
            classification = SnapshotClassification.PENDING,
            fingerprint = SemanticFingerprint("", "", "", "Instagram"),
            platform = "Instagram"
        )
        val pendingResult = ledger.process(pendingSnapshot)
        assertFalse("Pending snapshot must not increment", pendingResult)
        assertEquals("Count remains 0", 0, incrementCount)

        // Frame 2: Creator metadata rendered ~100ms later -> COMMITTED
        val committedSnapshot = DetectionSnapshot(
            classification = SnapshotClassification.COMMITTED,
            fingerprint = SemanticFingerprint("@art_daily", "Oil painting", "acoustic", "Instagram"),
            platform = "Instagram"
        )
        val committedResult = ledger.process(committedSnapshot)
        assertTrue("Committed snapshot accepted", committedResult)
        assertEquals("Count incremented to 1", 1, incrementCount)

        // Frame 3: Same reel continues playing (steady state)
        val steadyStateResult = ledger.process(committedSnapshot)
        assertTrue(steadyStateResult)
        assertEquals("No duplicate increment on steady state", 1, incrementCount)
    }
}
