package com.reeltrak.app.services.tracking

import android.view.accessibility.AccessibilityEvent
import com.reeltrak.app.data.local.entity.AcceptedReelTransitionState
import com.reeltrak.app.services.accessibility.snapshot.DirectionStateManager
import com.reeltrak.app.services.accessibility.snapshot.ScrollDirection
import com.reeltrak.app.services.tracking.engine.model.DetectionSnapshot
import com.reeltrak.app.services.tracking.engine.model.SemanticFingerprint
import com.reeltrak.app.services.tracking.engine.model.SnapshotClassification
import com.reeltrak.app.services.tracking.engine.state.TransitionLedger
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

class FlingSnapRecoilAndTokenLifecycleTest {

    private lateinit var directionManager: DirectionStateManager
    private var currentTimeMs = 1000L

    @Before
    fun setUp() {
        currentTimeMs = 1000L
        directionManager = DirectionStateManager(timeProvider = { currentTimeMs })
    }

    // =========================================================================
    // 1. RECOIL SEQUENCES (P0 FAILURE REPRODUCTION)
    // =========================================================================

    @Test
    fun testSequence1_plus80_minus60_plus60_producesOneToken() {
        // Step 1: Forward drag +80px
        directionManager.updateDirection(AccessibilityEvent.TYPE_VIEW_SCROLLED, scrollDeltaY = 80, fromIndex = -1)
        val token1 = directionManager.currentFeedTransitionToken
        assertEquals("Token must be 1 after initial drag", 1L, token1)

        // Step 2: Fling overshoot recoil -60px
        directionManager.updateDirection(AccessibilityEvent.TYPE_VIEW_SCROLLED, scrollDeltaY = -60, fromIndex = -1)
        assertEquals("Token must NOT advance on recoil", 1L, directionManager.currentFeedTransitionToken)
        assertEquals("Direction remains FORWARD during gesture recoil", ScrollDirection.FORWARD, directionManager.currentDirection)

        // Step 3: Fling settling +60px
        directionManager.updateDirection(AccessibilityEvent.TYPE_VIEW_SCROLLED, scrollDeltaY = 60, fromIndex = -1)
        assertEquals("Token must remain 1 after settling", 1L, directionManager.currentFeedTransitionToken)
    }

    @Test
    fun testSequence2_plus80_minus100_plus60_producesOneToken() {
        directionManager.updateDirection(AccessibilityEvent.TYPE_VIEW_SCROLLED, scrollDeltaY = 80, fromIndex = -1)
        assertEquals(1L, directionManager.currentFeedTransitionToken)

        directionManager.updateDirection(AccessibilityEvent.TYPE_VIEW_SCROLLED, scrollDeltaY = -100, fromIndex = -1)
        assertEquals(1L, directionManager.currentFeedTransitionToken)

        directionManager.updateDirection(AccessibilityEvent.TYPE_VIEW_SCROLLED, scrollDeltaY = 60, fromIndex = -1)
        assertEquals(1L, directionManager.currentFeedTransitionToken)
    }

    @Test
    fun testSequence3_plus80_minus180_plus60_producesOneToken() {
        // ORIGINAL P0 FAILURE REPRODUCTION: -180px fling recoil must NOT reset gesture or double token
        directionManager.updateDirection(AccessibilityEvent.TYPE_VIEW_SCROLLED, scrollDeltaY = 80, fromIndex = -1)
        assertEquals(1L, directionManager.currentFeedTransitionToken)

        // Fling overshoot recoil -180px
        directionManager.updateDirection(AccessibilityEvent.TYPE_VIEW_SCROLLED, scrollDeltaY = -180, fromIndex = -1)
        assertEquals("Token must NOT advance on -180px recoil", 1L, directionManager.currentFeedTransitionToken)

        // Fling settling +60px
        directionManager.updateDirection(AccessibilityEvent.TYPE_VIEW_SCROLLED, scrollDeltaY = 60, fromIndex = -1)
        assertEquals("Token must remain 1 after -180px recoil settling", 1L, directionManager.currentFeedTransitionToken)
    }

    @Test
    fun testSequence4_plus80_minus250_plus60_producesOneToken() {
        directionManager.updateDirection(AccessibilityEvent.TYPE_VIEW_SCROLLED, scrollDeltaY = 80, fromIndex = -1)
        assertEquals(1L, directionManager.currentFeedTransitionToken)

        directionManager.updateDirection(AccessibilityEvent.TYPE_VIEW_SCROLLED, scrollDeltaY = -250, fromIndex = -1)
        assertEquals(1L, directionManager.currentFeedTransitionToken)

        directionManager.updateDirection(AccessibilityEvent.TYPE_VIEW_SCROLLED, scrollDeltaY = 60, fromIndex = -1)
        assertEquals(1L, directionManager.currentFeedTransitionToken)
    }

    @Test
    fun testSequence5_plus80_minus180_minus220_plus60_producesOneToken() {
        // Multiple recoil pulses during high-speed fling
        directionManager.updateDirection(AccessibilityEvent.TYPE_VIEW_SCROLLED, scrollDeltaY = 80, fromIndex = -1)
        assertEquals(1L, directionManager.currentFeedTransitionToken)

        directionManager.updateDirection(AccessibilityEvent.TYPE_VIEW_SCROLLED, scrollDeltaY = -180, fromIndex = -1)
        assertEquals(1L, directionManager.currentFeedTransitionToken)

        directionManager.updateDirection(AccessibilityEvent.TYPE_VIEW_SCROLLED, scrollDeltaY = -220, fromIndex = -1)
        assertEquals(1L, directionManager.currentFeedTransitionToken)

        directionManager.updateDirection(AccessibilityEvent.TYPE_VIEW_SCROLLED, scrollDeltaY = 60, fromIndex = -1)
        assertEquals(1L, directionManager.currentFeedTransitionToken)
    }

    // =========================================================================
    // 2. ROOM IDEMPOTENCY & SCENARIO TESTING (NO TIME DEBOUNCE)
    // =========================================================================

    @Test
    fun testRoom_sameCreatorBlankCaptionsSameReel_tokenUnchanged_isDuplicate() {
        val prior = AcceptedReelTransitionState("local", "2026-11-08", "Instagram", "@creator", "", "#tok:1", 1000L)
        val sameReel = SemanticFingerprint("@creator", "", "", "Instagram", transitionToken = 1L)

        assertTrue("Same gesture token for same reel must match as duplicate", prior.matches(sameReel, 1050L))
    }

    @Test
    fun testRoom_sameCreatorBlankCaptionsDifferentReels_100msApart_isNotDuplicate() {
        val prior = AcceptedReelTransitionState("local", "2026-11-08", "Instagram", "@creator", "", "#tok:1", 1000L)
        val reel2 = SemanticFingerprint("@creator", "", "", "Instagram", transitionToken = 2L)

        assertFalse("Token 2 > 1 at 100ms apart MUST evaluate as a new reel", prior.matches(reel2, 1100L))
    }

    @Test
    fun testRoom_sameCreatorBlankCaptionsDifferentReels_500msApart_isNotDuplicate() {
        val prior = AcceptedReelTransitionState("local", "2026-11-08", "Instagram", "@creator", "", "#tok:1", 1000L)
        val reel2 = SemanticFingerprint("@creator", "", "", "Instagram", transitionToken = 2L)

        assertFalse("Token 2 > 1 at 500ms apart MUST evaluate as a new reel", prior.matches(reel2, 1500L))
    }

    @Test
    fun testRoom_sameCreatorBlankCaptionsDifferentReels_1400msApart_isNotDuplicate() {
        val prior = AcceptedReelTransitionState("local", "2026-11-08", "Instagram", "@creator", "", "#tok:1", 1000L)
        val reel2 = SemanticFingerprint("@creator", "", "", "Instagram", transitionToken = 2L)

        assertFalse("Token 2 > 1 at 1400ms apart MUST evaluate as a new reel", prior.matches(reel2, 2400L))
    }

    @Test
    fun testRoom_sameCreatorBlankCaptionsDifferentReels_1600msApart_isNotDuplicate() {
        val prior = AcceptedReelTransitionState("local", "2026-11-08", "Instagram", "@creator", "", "#tok:1", 1000L)
        val reel2 = SemanticFingerprint("@creator", "", "", "Instagram", transitionToken = 2L)

        assertFalse("Token 2 > 1 at 1600ms apart MUST evaluate as a new reel", prior.matches(reel2, 2600L))
    }

    @Test
    fun testRoom_differentCreatorsIdenticalAudio_isNotDuplicate() {
        val prior = AcceptedReelTransitionState("local", "2026-11-08", "Instagram", "@creatorA", "", "Song A#tok:1", 1000L)
        val reelB = SemanticFingerprint("@creatorB", "", "Song A", "Instagram", transitionToken = 2L)

        assertFalse("Different creators sharing audio MUST evaluate as a new reel", prior.matches(reelB, 1100L))
    }

    @Test
    fun testRoom_sameReelDelayedCaptionEnrichment_isDuplicate() {
        val prior = AcceptedReelTransitionState("local", "2026-11-08", "Instagram", "@creator", "", "#tok:1", 1000L)
        val enriched = SemanticFingerprint("@creator", "Loaded caption!", "", "Instagram", transitionToken = 1L)

        assertTrue("Delayed caption enrichment on same reel MUST match as duplicate", prior.matches(enriched, 1100L))
    }
}
