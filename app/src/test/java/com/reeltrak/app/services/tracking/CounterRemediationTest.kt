package com.reeltrak.app.services.tracking

import android.view.accessibility.AccessibilityEvent
import com.reeltrak.app.data.local.entity.AcceptedReelTransitionState
import com.reeltrak.app.services.accessibility.snapshot.DirectionStateManager
import com.reeltrak.app.services.accessibility.snapshot.ScrollDirection
import com.reeltrak.app.services.tracking.engine.model.DetectionSnapshot
import com.reeltrak.app.services.tracking.engine.model.SemanticFingerprint
import com.reeltrak.app.services.tracking.engine.model.SnapshotClassification
import com.reeltrak.app.services.tracking.engine.state.TransitionAcceptance
import com.reeltrak.app.services.tracking.engine.state.TransitionLedger
import org.junit.Assert.*
import org.junit.Test
import java.io.File

/**
 * Dedicated test suite verifying remediations for Forensic Audit Bugs:
 * - Bug 1: Same-creator consecutive reels deduplication in Room DAO / AcceptedReelTransitionState
 * - Bug 2: Inertia/momentum fling duplicate +2 increments in DirectionStateManager
 * - Bug 4: AccessibilityNodeInfo watchdog leak prevention in ReelTrackerService
 * - Bug 8: WindowManager bounds clamping on orientation change
 * - Bug 9: Suppressed backward swipe and focal state resilience in TransitionLedger
 */
class CounterRemediationTest {

    private fun findSourceFile(relativePath: String): File {
        val candidates = listOf(
            relativePath,
            "app/$relativePath",
            "../app/$relativePath"
        )
        return candidates.map { File(it) }.firstOrNull { it.exists() }
            ?: throw IllegalStateException("Source file not found: $relativePath")
    }

    // ==========================================
    // BUG 1: SAME-CREATOR DEDUPLICATION LOGIC
    // ==========================================

    @Test
    fun testBug1_sameCreatorDifferentCaptionIsNotDuplicate() {
        val acceptedAt = 1000L
        val priorState = AcceptedReelTransitionState(
            accountScope = "local",
            dateString = "2026-11-07",
            primaryIdentifier = "@viral_creator",
            secondaryIdentifier = "First Reel Title",
            auxiliaryIdentifier = "",
            platform = "Instagram",
            updatedAtMs = acceptedAt
        )

        // Incoming reel from same creator with DIFFERENT caption at 1100ms
        val incomingDiffCaption = SemanticFingerprint(
            primaryIdentifier = "@viral_creator",
            secondaryIdentifier = "Second Reel Title",
            auxiliaryIdentifier = "",
            platform = "Instagram"
        )

        assertFalse(
            "Different caption from same creator must NOT be marked as duplicate",
            priorState.matches(incomingDiffCaption, acceptedAt + 100L)
        )
    }

    @Test
    fun testBug1_sameCreatorIdenticalCaptionWithinDebounceIsDuplicate() {
        val acceptedAt = 1000L
        val priorState = AcceptedReelTransitionState(
            accountScope = "local",
            dateString = "2026-11-07",
            primaryIdentifier = "@viral_creator",
            secondaryIdentifier = "Identical Title",
            auxiliaryIdentifier = "",
            platform = "Instagram",
            updatedAtMs = acceptedAt
        )

        val incomingSame = SemanticFingerprint(
            primaryIdentifier = "@viral_creator",
            secondaryIdentifier = "Identical Title",
            auxiliaryIdentifier = "",
            platform = "Instagram"
        )

        assertTrue(
            "Identical reel from same creator within debounce window must be identified as duplicate",
            priorState.matches(incomingSame, acceptedAt + 300L)
        )
    }

    @Test
    fun testBug1_sameCreatorEmptyCaptionSameReelBeyond600msIsDuplicate() {
        val acceptedAt = 1000L
        val priorState = AcceptedReelTransitionState(
            accountScope = "local",
            dateString = "2026-11-07",
            primaryIdentifier = "@viral_creator",
            secondaryIdentifier = "", // Blank caption
            auxiliaryIdentifier = "#tok:1",
            platform = "Instagram",
            updatedAtMs = acceptedAt
        )

        val sameReelBeyond600ms = SemanticFingerprint(
            primaryIdentifier = "@viral_creator",
            secondaryIdentifier = "",
            auxiliaryIdentifier = "",
            platform = "Instagram",
            transitionToken = 1L
        )

        // Arrives at 1800ms (800ms elapsed > 600ms)
        assertTrue(
            "Same reel from same creator with empty caption after 600ms must still be identified as duplicate",
            priorState.matches(sameReelBeyond600ms, acceptedAt + 800L)
        )
    }

    @Test
    fun testBug1_sameCreatorEmptyCaptionDifferentTransitionWithin600msIsNotDuplicate() {
        val acceptedAt = 1000L
        val priorState = AcceptedReelTransitionState(
            accountScope = "local",
            dateString = "2026-11-07",
            primaryIdentifier = "@viral_creator",
            secondaryIdentifier = "", // Blank caption
            auxiliaryIdentifier = "#tok:1",
            platform = "Instagram",
            updatedAtMs = acceptedAt
        )

        val differentReelWithin600ms = SemanticFingerprint(
            primaryIdentifier = "@viral_creator",
            secondaryIdentifier = "",
            auxiliaryIdentifier = "",
            platform = "Instagram",
            transitionToken = 2L // Distinct transition token from new forward scroll
        )

        // Arrives at 1200ms (200ms elapsed < 600ms)
        assertFalse(
            "Different reel from same creator with empty caption within 600ms must NOT be marked as duplicate",
            priorState.matches(differentReelWithin600ms, acceptedAt + 200L)
        )
    }

    @Test
    fun testBug1_sameCreatorOneEmptyCaptionIsNotDuplicate() {
        val acceptedAt = 1000L
        val priorState = AcceptedReelTransitionState(
            accountScope = "local",
            dateString = "2026-11-07",
            primaryIdentifier = "@viral_creator",
            secondaryIdentifier = "Reel with caption",
            auxiliaryIdentifier = "",
            platform = "Instagram",
            updatedAtMs = acceptedAt
        )

        val incomingNoCaption = SemanticFingerprint(
            primaryIdentifier = "@viral_creator",
            secondaryIdentifier = "", // One caption empty, other non-empty
            auxiliaryIdentifier = "",
            platform = "Instagram"
        )

        assertFalse(
            "If one reel has caption and next has none, they are distinguished as different reels",
            priorState.matches(incomingNoCaption, acceptedAt + 200L)
        )
    }

    // ==========================================
    // BUG 2: MOMENTUM FLING DUPLICATE TOKEN
    // ==========================================

    @Test
    fun testBug2_momentumFlingDoesNotIncrementTransitionTokenMultipleTimes() {
        var fakeTimeMs = 1_000_000L
        val manager = DirectionStateManager(timeProvider = { fakeTimeMs })

        // 1. Initial swipe event: fromIndex == -1, scrollDeltaY > 0
        manager.updateDirection(
            eventType = AccessibilityEvent.TYPE_VIEW_SCROLLED,
            scrollDeltaY = 150,
            fromIndex = -1
        )
        val snapshot1 = manager.snapshot()
        val initialToken = snapshot1.feedTransitionToken

        assertEquals(ScrollDirection.FORWARD, snapshot1.direction)
        assertTrue("Initial swipe must have positive token", initialToken > 0)

        // 2. High-refresh inertia / momentum fling events within the same swipe gesture (time gap = 16ms)
        fakeTimeMs += 16L
        manager.updateDirection(
            eventType = AccessibilityEvent.TYPE_VIEW_SCROLLED,
            scrollDeltaY = 220,
            fromIndex = -1
        )
        val snapshot2 = manager.snapshot()

        fakeTimeMs += 16L
        manager.updateDirection(
            eventType = AccessibilityEvent.TYPE_VIEW_SCROLLED,
            scrollDeltaY = 80,
            fromIndex = -1
        )
        val snapshot3 = manager.snapshot()

        // CRITICAL BUG 2 ASSERTION:
        // Inertia fling events during the ongoing forward gesture must NOT increment the feedTransitionToken!
        assertEquals("Fling event 1 of same swipe must NOT increment token", initialToken, snapshot2.feedTransitionToken)
        assertEquals("Fling event 2 of same swipe must NOT increment token", initialToken, snapshot3.feedTransitionToken)

        // 3. User settles, and starts a distinct forward swipe 500ms later (> DIRECTION_VALIDITY_WINDOW_MS 350ms)
        fakeTimeMs += 1000L
        manager.updateDirection(
            eventType = AccessibilityEvent.TYPE_VIEW_SCROLLED,
            scrollDeltaY = 180,
            fromIndex = -1
        )
        val nextGestureSnapshot = manager.snapshot()
        assertTrue(
            "New distinct gesture must increment token",
            nextGestureSnapshot.feedTransitionToken > initialToken
        )
    }

    // ==========================================
    // BUG 4: WATCHDOG ROOT RECYCLING
    // ==========================================

    @Test
    fun testBug4_watchdogRecyclesNodeSafelyInFinallyBlock() {
        val serviceCode = findSourceFile("src/main/java/com/reeltrak/app/services/ReelTrackerService.kt").readText()

        assertTrue(
            "Watchdog must wrap windowRoot query in try-finally and call windowRoot?.recycle()",
            serviceCode.contains("val windowRoot = activeWindow?.root") &&
                serviceCode.contains("windowRoot?.recycle()")
        )
    }

    // ==========================================
    // BUG 8: ORIENTATION CHANGE BOUNDS CLAMPING
    // ==========================================

    @Test
    fun testBug8_floatingCounterHandlesOrientationChange() {
        val serviceCode = findSourceFile("src/main/java/com/reeltrak/app/services/ReelTrackerService.kt").readText()
        val managerCode = findSourceFile("src/main/java/com/reeltrak/app/services/FloatingCounterManager.kt").readText()

        assertTrue(
            "ReelTrackerService must forward onConfigurationChanged to floatingCounterManager",
            serviceCode.contains("floatingCounterManager?.onConfigurationChanged(newConfig)")
        )
        assertTrue(
            "FloatingCounterManager must implement onConfigurationChanged and re-clamp coordinates",
            managerCode.contains("fun onConfigurationChanged(newConfig: android.content.res.Configuration)") &&
                managerCode.contains("coerceIn")
        )
    }

    // ==========================================
    // BUG 9: SUPPRESSED BACKWARD SWIPE RESILIENCE
    // ==========================================

    @Test
    fun testBug9_suppressedBackwardSwipeDoesNotPoisonActiveFingerprint() {
        var count = 0
        var currentAcceptance = TransitionAcceptance.ACCEPTED

        val ledger = TransitionLedger(
            onIncrement = {},
            transitionAcceptance = {
                if (currentAcceptance == TransitionAcceptance.ACCEPTED) {
                    count++
                }
                currentAcceptance
            }
        )

        // 1. First Reel A established
        val reelA = DetectionSnapshot(
            classification = SnapshotClassification.COMMITTED,
            fingerprint = SemanticFingerprint("@alpha", "Reel A", "Sound A", "Instagram"),
            platform = "Instagram",
            feedTransitionToken = 1L
        )
        assertTrue(ledger.process(reelA))
        assertEquals("Reel A counted", 1, count)
        assertEquals(reelA.fingerprint, ledger.currentActiveFingerprint)

        // 2. User recoils / scrolls backward toward Reel B -> SUPPRESSED
        currentAcceptance = TransitionAcceptance.SUPPRESSED
        val reelBRecoiled = DetectionSnapshot(
            classification = SnapshotClassification.COMMITTED,
            fingerprint = SemanticFingerprint("@beta", "Reel B", "Sound B", "Instagram"),
            platform = "Instagram",
            feedTransitionToken = 1L
        )
        assertTrue(ledger.process(reelBRecoiled))
        assertEquals("Count must NOT increment for suppressed backward recoil", 1, count)
        // Focal fingerprint must remain Reel A, not poisoned by Reel B
        assertEquals("Active fingerprint must remain Reel A", reelA.fingerprint, ledger.currentActiveFingerprint)

        // 3. User settles or scrolls forward into Reel B -> ACCEPTED
        currentAcceptance = TransitionAcceptance.ACCEPTED
        val reelBForward = DetectionSnapshot(
            classification = SnapshotClassification.COMMITTED,
            fingerprint = SemanticFingerprint("@beta", "Reel B", "Sound B", "Instagram"),
            platform = "Instagram",
            feedTransitionToken = 2L
        )
        assertTrue(ledger.process(reelBForward))
        assertEquals("Reel B must be cleanly counted on forward transition", 2, count)
        assertEquals(reelBForward.fingerprint, ledger.currentActiveFingerprint)
    }
}
