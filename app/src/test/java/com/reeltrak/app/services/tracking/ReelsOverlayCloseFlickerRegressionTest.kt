package com.reeltrak.app.services.tracking

import com.reeltrak.app.services.AnalysisFreshnessGate
import com.reeltrak.app.services.CounterSurfacePolicy
import com.reeltrak.app.services.overlay.OverlayLifecycleState
import com.reeltrak.app.services.overlay.OverlayStateManager
import com.reeltrak.app.services.tracking.engine.model.DetectionSnapshot
import com.reeltrak.app.services.tracking.engine.model.InternalOverlayKind
import com.reeltrak.app.services.tracking.engine.model.SemanticFingerprint
import com.reeltrak.app.services.tracking.engine.model.SnapshotClassification
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Regression test suite verifying that closing Instagram Reels comments, likes,
 * share, and other temporary bottom-sheets does NOT trigger an unnecessary
 * hide/show flicker on the floating counter, while genuine exits immediately
 * hide the counter.
 */
class ReelsOverlayCloseFlickerRegressionTest {

    private class PipelineHarness {
        val sessionManager = SessionManager(onStateChanged = { _, _ -> })
        val overlayStateManager = OverlayStateManager()
        val inconclusiveSnapshotGate = InconclusiveSnapshotGate()
        val freshnessGate = AnalysisFreshnessGate()
        var isScreenReady = true
        var isSystemOverlayActive = false

        init {
            sessionManager.updateCurrentApp("com.instagram.android")
        }

        fun processSnapshot(snapshot: DetectionSnapshot, eventTime: Long): Boolean {
            freshnessGate.observeEvent(eventTime)
            if (!freshnessGate.isCurrent(eventTime)) return false

            val isOverlayClosing = CounterSurfacePolicy.isOverlayClosingTransition(
                snapshot,
                sessionManager.currentState
            )
            val resolved = inconclusiveSnapshotGate.resolve(
                snapshot,
                eventTime,
                isClosingTransition = isOverlayClosing
            )
            if (resolved == null) {
                // Inconclusive or transient closing transition: preserve overlay visibility and arm bounded recovery
                return false
            }

            val isInternalOverlay = CounterSurfacePolicy.isPreservingReelOverlay(
                resolved,
                sessionManager.currentState
            )
            val isOverlayClosingTransition = CounterSurfacePolicy.isOverlayClosingTransition(
                resolved,
                sessionManager.currentState
            )

            val isActiveScreen = resolved.isCommitted || resolved.isPending || isInternalOverlay || isOverlayClosingTransition
            val shouldShowCounter = isActiveScreen &&
                (!isInternalOverlay || CounterSurfacePolicy.shouldShowCounterForOverlay(resolved.internalOverlayKind))

            if (resolved.isCommitted || resolved.isPending) {
                inconclusiveSnapshotGate.reset()
                sessionManager.recordSuccessfulDetection()
            } else if (isInternalOverlay) {
                inconclusiveSnapshotGate.reset()
                sessionManager.transitionTo(SessionState.PAUSED)
            } else if (isOverlayClosingTransition) {
                inconclusiveSnapshotGate.markInconclusive(eventTime)
            } else if (resolved.isDiscarded) {
                inconclusiveSnapshotGate.reset()
                sessionManager.transitionTo(SessionState.IDLE)
            }

            overlayStateManager.updateState {
                it.copy(
                    confidence = if (isActiveScreen) 100 else 0,
                    screenClassification = resolved.platform,
                    sessionState = sessionManager.currentState
                )
            }

            overlayStateManager.evaluateVisibility(
                isOnReels = shouldShowCounter && isScreenReady,
                isSystemOverlay = isSystemOverlayActive,
                isScreenReady = isScreenReady
            )

            return true
        }
    }

    private fun createCommittedReelSnapshot(creator: String = "reel_creator", caption: String = "Test caption") =
        DetectionSnapshot(
            classification = SnapshotClassification.COMMITTED,
            fingerprint = SemanticFingerprint(creator, caption, "Audio Track", "Instagram"),
            platform = "Instagram",
            nodeCount = 45,
            isInternalOverlay = false,
            internalOverlayKind = InternalOverlayKind.NONE,
            hasConfirmedNonReelSurface = false
        )

    private fun createInternalOverlaySnapshot(kind: InternalOverlayKind) =
        DetectionSnapshot(
            classification = SnapshotClassification.DISCARDED,
            fingerprint = SemanticFingerprint("", "", "", "Instagram"),
            platform = "Instagram",
            nodeCount = 20,
            isInternalOverlay = true,
            internalOverlayKind = kind,
            hasConfirmedNonReelSurface = false
        )

    private fun createClosingTransitionSnapshot(nodesVisited: Int = 12) =
        DetectionSnapshot(
            classification = SnapshotClassification.DISCARDED,
            fingerprint = SemanticFingerprint("", "", "", "Instagram"),
            platform = "Instagram",
            nodeCount = nodesVisited,
            isInternalOverlay = false,
            internalOverlayKind = InternalOverlayKind.NONE,
            hasConfirmedNonReelSurface = false
        )

    private fun createConfirmedExitSnapshot(nodeCount: Int = 30) =
        DetectionSnapshot(
            classification = SnapshotClassification.DISCARDED,
            fingerprint = SemanticFingerprint("", "", "", "Instagram"),
            platform = "Instagram",
            nodeCount = nodeCount,
            isInternalOverlay = false,
            internalOverlayKind = InternalOverlayKind.NONE,
            hasConfirmedNonReelSurface = true
        )

    @Test
    fun `scenario 1 - reel to comments opened to comments closed maintains continuous visibility without flicker`() {
        val harness = PipelineHarness()

        // 1. Reel active
        harness.processSnapshot(createCommittedReelSnapshot(), 1000L)
        assertEquals(SessionState.ACTIVE, harness.sessionManager.currentState)
        assertEquals(OverlayLifecycleState.VISIBLE, harness.overlayStateManager.state.value.lifecycleState)
        assertTrue(harness.overlayStateManager.state.value.isVisible)

        // 2. Comments opened
        harness.processSnapshot(createInternalOverlaySnapshot(InternalOverlayKind.REEL_COMMENTS), 1050L)
        assertEquals(SessionState.PAUSED, harness.sessionManager.currentState)
        assertEquals(OverlayLifecycleState.VISIBLE, harness.overlayStateManager.state.value.lifecycleState)
        assertTrue(harness.overlayStateManager.state.value.isVisible)

        // 3. Comments closed - transition frame with missing container and no overlay
        val closingSnapshot = createClosingTransitionSnapshot()
        assertTrue(CounterSurfacePolicy.isOverlayClosingTransition(closingSnapshot, harness.sessionManager.currentState))
        harness.processSnapshot(closingSnapshot, 1100L)

        // Must NOT hide! Continuous visibility preserved!
        assertEquals(SessionState.PAUSED, harness.sessionManager.currentState)
        assertEquals(OverlayLifecycleState.VISIBLE, harness.overlayStateManager.state.value.lifecycleState)
        assertTrue(harness.overlayStateManager.state.value.isVisible)

        // 4. Settled Reel reappears
        harness.processSnapshot(createCommittedReelSnapshot(), 1130L)
        assertEquals(SessionState.ACTIVE, harness.sessionManager.currentState)
        assertEquals(OverlayLifecycleState.VISIBLE, harness.overlayStateManager.state.value.lifecycleState)
        assertTrue(harness.overlayStateManager.state.value.isVisible)
    }

    @Test
    fun `scenario 2 - multiple accessibility events during comments closure are handled without flicker`() {
        val harness = PipelineHarness()

        // Reel -> Comments
        harness.processSnapshot(createCommittedReelSnapshot(), 1000L)
        harness.processSnapshot(createInternalOverlaySnapshot(InternalOverlayKind.REEL_COMMENTS), 1050L)

        // Event 1 during closure
        harness.processSnapshot(createClosingTransitionSnapshot(nodesVisited = 14), 1100L)
        assertEquals(SessionState.PAUSED, harness.sessionManager.currentState)
        assertTrue(harness.overlayStateManager.state.value.isVisible)
        assertTrue(harness.inconclusiveSnapshotGate.hasPendingRecovery())
        val initialDeadline = harness.inconclusiveSnapshotGate.recoveryDeadlineMs
        assertNotNull(initialDeadline)

        // Event 2 during closure (15ms later)
        harness.processSnapshot(createClosingTransitionSnapshot(nodesVisited = 10), 1115L)
        assertEquals(SessionState.PAUSED, harness.sessionManager.currentState)
        assertTrue(harness.overlayStateManager.state.value.isVisible)
        // Deadline must stay anchored to Event 1, not continuously extended
        assertEquals(initialDeadline, harness.inconclusiveSnapshotGate.recoveryDeadlineMs)

        // Event 3 during closure (30ms later)
        harness.processSnapshot(createClosingTransitionSnapshot(nodesVisited = 8), 1130L)
        assertEquals(SessionState.PAUSED, harness.sessionManager.currentState)
        assertTrue(harness.overlayStateManager.state.value.isVisible)
        assertEquals(initialDeadline, harness.inconclusiveSnapshotGate.recoveryDeadlineMs)

        // Settled Reel arrives
        harness.processSnapshot(createCommittedReelSnapshot(), 1150L)
        assertEquals(SessionState.ACTIVE, harness.sessionManager.currentState)
        assertTrue(harness.overlayStateManager.state.value.isVisible)
        assertFalse(harness.inconclusiveSnapshotGate.hasPendingRecovery())
    }

    @Test
    fun `scenario 3 - temporary INCONCLUSIVE snapshot during closure preserves visibility`() {
        val harness = PipelineHarness()

        harness.processSnapshot(createCommittedReelSnapshot(), 1000L)
        harness.processSnapshot(createInternalOverlaySnapshot(InternalOverlayKind.REEL_COMMENTS), 1050L)

        // Mid-closure incomplete tree yields INCONCLUSIVE
        val inconclusiveSnapshot = DetectionSnapshot(
            classification = SnapshotClassification.INCONCLUSIVE,
            fingerprint = SemanticFingerprint(),
            platform = "Instagram",
            nodeCount = 2,
            isInternalOverlay = false
        )
        harness.processSnapshot(inconclusiveSnapshot, 1100L)
        assertEquals(SessionState.PAUSED, harness.sessionManager.currentState)
        assertTrue(harness.overlayStateManager.state.value.isVisible)
        assertTrue(harness.inconclusiveSnapshotGate.hasPendingRecovery())

        // Reel settles
        harness.processSnapshot(createCommittedReelSnapshot(), 1140L)
        assertEquals(SessionState.ACTIVE, harness.sessionManager.currentState)
        assertTrue(harness.overlayStateManager.state.value.isVisible)
    }

    @Test
    fun `scenario 4 - older NON_REEL_SURFACE result arriving after newer REEL_SURFACE result is rejected by freshness gate`() {
        val harness = PipelineHarness()

        // Reel active at t=1200L
        harness.processSnapshot(createCommittedReelSnapshot(), 1200L)
        assertTrue(harness.overlayStateManager.state.value.isVisible)

        // Stale non-reel snapshot generated at t=1150L arriving late
        val staleNonReel = createConfirmedExitSnapshot()
        val processed = harness.processSnapshot(staleNonReel, 1150L)
        assertFalse("Stale snapshot must be rejected by freshness gate", processed)

        // Counter must remain visible on active Reel
        assertEquals(SessionState.ACTIVE, harness.sessionManager.currentState)
        assertTrue(harness.overlayStateManager.state.value.isVisible)
    }

    @Test
    fun `scenario 5 - multiple conflicting snapshots with different timestamps maintain consistency`() {
        val harness = PipelineHarness()

        harness.processSnapshot(createCommittedReelSnapshot("creator_1", "caption 1"), 1000L)
        assertEquals("Instagram", harness.overlayStateManager.state.value.screenClassification)

        // Newer snapshot with higher timestamp is accepted
        val newerSnapshot = createCommittedReelSnapshot("creator_2", "caption 2")
        harness.processSnapshot(newerSnapshot, 1100L)
        assertEquals(SessionState.ACTIVE, harness.sessionManager.currentState)

        // Out-of-order older snapshot with timestamp 1050L is rejected
        val outOfOrderSnapshot = createClosingTransitionSnapshot()
        val accepted = harness.processSnapshot(outOfOrderSnapshot, 1050L)
        assertFalse(accepted)
        assertEquals(SessionState.ACTIVE, harness.sessionManager.currentState)
        assertTrue(harness.overlayStateManager.state.value.isVisible)
    }

    @Test
    fun `scenario 6 - rapidly opening and closing comments preserves continuous visibility`() {
        val harness = PipelineHarness()
        harness.processSnapshot(createCommittedReelSnapshot(), 1000L)

        var time = 1010L
        for (cycle in 1..5) {
            // Open comments
            harness.processSnapshot(createInternalOverlaySnapshot(InternalOverlayKind.REEL_COMMENTS), time)
            assertEquals(SessionState.PAUSED, harness.sessionManager.currentState)
            assertTrue("Counter must stay visible when comments open (cycle $cycle)", harness.overlayStateManager.state.value.isVisible)
            time += 20L

            // Close comments (transient transition)
            harness.processSnapshot(createClosingTransitionSnapshot(), time)
            assertEquals(SessionState.PAUSED, harness.sessionManager.currentState)
            assertTrue("Counter must stay visible when comments close (cycle $cycle)", harness.overlayStateManager.state.value.isVisible)
            time += 20L

            // Reel settles
            harness.processSnapshot(createCommittedReelSnapshot(), time)
            assertEquals(SessionState.ACTIVE, harness.sessionManager.currentState)
            assertTrue("Counter must stay visible when reel settles (cycle $cycle)", harness.overlayStateManager.state.value.isVisible)
            time += 20L
        }
    }

    @Test
    fun `scenario 7 - reel to home feed immediately hides counter`() {
        val harness = PipelineHarness()
        harness.processSnapshot(createCommittedReelSnapshot(), 1000L)
        assertTrue(harness.overlayStateManager.state.value.isVisible)

        // Home feed detected (hasConfirmedNonReelSurface = true via feed_recycler)
        val homeFeedSnapshot = createConfirmedExitSnapshot()
        assertFalse(CounterSurfacePolicy.isOverlayClosingTransition(homeFeedSnapshot, harness.sessionManager.currentState))
        harness.processSnapshot(homeFeedSnapshot, 1050L)

        // Immediate hide
        assertEquals(SessionState.IDLE, harness.sessionManager.currentState)
        assertEquals(OverlayLifecycleState.HIDDEN, harness.overlayStateManager.state.value.lifecycleState)
        assertFalse(harness.overlayStateManager.state.value.isVisible)
    }

    @Test
    fun `scenario 8 - reel to explore immediately hides counter`() {
        val harness = PipelineHarness()
        harness.processSnapshot(createCommittedReelSnapshot(), 1000L)
        assertTrue(harness.overlayStateManager.state.value.isVisible)

        // Explore detected (search_grid)
        val exploreSnapshot = createConfirmedExitSnapshot()
        harness.processSnapshot(exploreSnapshot, 1050L)

        assertEquals(SessionState.IDLE, harness.sessionManager.currentState)
        assertEquals(OverlayLifecycleState.HIDDEN, harness.overlayStateManager.state.value.lifecycleState)
        assertFalse(harness.overlayStateManager.state.value.isVisible)
    }

    @Test
    fun `scenario 9 - reel to profile immediately hides counter`() {
        val harness = PipelineHarness()
        harness.processSnapshot(createCommittedReelSnapshot(), 1000L)
        assertTrue(harness.overlayStateManager.state.value.isVisible)

        // Profile detected (profile_pager)
        val profileSnapshot = createConfirmedExitSnapshot()
        harness.processSnapshot(profileSnapshot, 1050L)

        assertEquals(SessionState.IDLE, harness.sessionManager.currentState)
        assertEquals(OverlayLifecycleState.HIDDEN, harness.overlayStateManager.state.value.lifecycleState)
        assertFalse(harness.overlayStateManager.state.value.isVisible)
    }

    @Test
    fun `scenario 10 - reel to direct messages immediately hides counter`() {
        val harness = PipelineHarness()
        harness.processSnapshot(createCommittedReelSnapshot(), 1000L)
        assertTrue(harness.overlayStateManager.state.value.isVisible)

        // Direct Messages detected (direct_inbox)
        val dmSnapshot = createConfirmedExitSnapshot()
        harness.processSnapshot(dmSnapshot, 1050L)

        assertEquals(SessionState.IDLE, harness.sessionManager.currentState)
        assertEquals(OverlayLifecycleState.HIDDEN, harness.overlayStateManager.state.value.lifecycleState)
        assertFalse(harness.overlayStateManager.state.value.isVisible)
    }

    @Test
    fun `scenario 11 - reel to likes opened to likes closed maintains continuous visibility`() {
        val harness = PipelineHarness()

        // Reel active
        harness.processSnapshot(createCommittedReelSnapshot(), 1000L)
        assertTrue(harness.overlayStateManager.state.value.isVisible)

        // Likes sheet open (REEL_ENGAGEMENT)
        harness.processSnapshot(createInternalOverlaySnapshot(InternalOverlayKind.REEL_ENGAGEMENT), 1050L)
        assertEquals(SessionState.PAUSED, harness.sessionManager.currentState)
        assertTrue(harness.overlayStateManager.state.value.isVisible)

        // Likes sheet closing transition
        val closingSnapshot = createClosingTransitionSnapshot()
        assertTrue(CounterSurfacePolicy.isOverlayClosingTransition(closingSnapshot, harness.sessionManager.currentState))
        harness.processSnapshot(closingSnapshot, 1100L)

        // Continuous visibility preserved
        assertEquals(SessionState.PAUSED, harness.sessionManager.currentState)
        assertTrue(harness.overlayStateManager.state.value.isVisible)

        // Reel settled
        harness.processSnapshot(createCommittedReelSnapshot(), 1130L)
        assertEquals(SessionState.ACTIVE, harness.sessionManager.currentState)
        assertTrue(harness.overlayStateManager.state.value.isVisible)
    }

    @Test
    fun `scenario 12 - reel to share opened to share closed maintains continuous visibility`() {
        val harness = PipelineHarness()

        // Reel active
        harness.processSnapshot(createCommittedReelSnapshot(), 1000L)
        assertTrue(harness.overlayStateManager.state.value.isVisible)

        // Share modal open (GENERIC)
        harness.processSnapshot(createInternalOverlaySnapshot(InternalOverlayKind.GENERIC), 1050L)
        assertEquals(SessionState.PAUSED, harness.sessionManager.currentState)
        assertTrue(harness.overlayStateManager.state.value.isVisible)

        // Share modal closing transition
        val closingSnapshot = createClosingTransitionSnapshot()
        assertTrue(CounterSurfacePolicy.isOverlayClosingTransition(closingSnapshot, harness.sessionManager.currentState))
        harness.processSnapshot(closingSnapshot, 1100L)

        // Continuous visibility preserved
        assertEquals(SessionState.PAUSED, harness.sessionManager.currentState)
        assertTrue(harness.overlayStateManager.state.value.isVisible)

        // Reel settled
        harness.processSnapshot(createCommittedReelSnapshot(), 1130L)
        assertEquals(SessionState.ACTIVE, harness.sessionManager.currentState)
        assertTrue(harness.overlayStateManager.state.value.isVisible)
    }

    @Test
    fun `source check - closing transition logic present and properly structured in ReelTrackerService`() {
        val serviceFile = listOf(
            File("app/src/main/java/com/reeltrak/app/services/ReelTrackerService.kt"),
            File("src/main/java/com/reeltrak/app/services/ReelTrackerService.kt")
        ).firstOrNull { it.exists() } ?: error("ReelTrackerService.kt not found")

        val source = serviceFile.readText()
        assertTrue(
            "ReelTrackerService must evaluate isOverlayClosingTransition",
            source.contains("isOverlayClosingTransition") || source.contains("isOverlayClosing")
        )
        assertTrue(
            "ReelTrackerService must pass isClosingTransition to inconclusiveSnapshotGate.resolve",
            source.contains("isClosingTransition")
        )
        assertTrue(
            "CounterSurfacePolicy must define isOverlayClosingTransition",
            source.contains("CounterSurfacePolicy.isOverlayClosingTransition")
        )
    }
}
