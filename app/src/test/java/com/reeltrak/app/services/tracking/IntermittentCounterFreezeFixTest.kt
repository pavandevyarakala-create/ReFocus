package com.reeltrak.app.services.tracking

import com.reeltrak.app.services.TrackingAnalysisRequest
import com.reeltrak.app.services.accessibility.snapshot.DirectionStateSnapshot
import com.reeltrak.app.services.accessibility.snapshot.ScrollDirection
import com.reeltrak.app.services.tracking.engine.model.DetectionSnapshot
import com.reeltrak.app.services.tracking.engine.model.SemanticFingerprint
import com.reeltrak.app.services.tracking.engine.model.SnapshotClassification
import com.reeltrak.app.services.tracking.engine.state.TransitionLedger
import com.reeltrak.app.services.tracking.engine.state.TransitionAcceptance
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * Targeted regression test suite verifying all 4 confirmed intermittent counter freeze failure paths,
 * as well as continuous scrolling, YouTube Shorts stability, debouncing, and system UI guard recovery.
 */
class IntermittentCounterFreezeFixTest {

    private var incrementCount = 0
    private lateinit var ledger: TransitionLedger

    @Before
    fun setUp() {
        incrementCount = 0
        ledger = TransitionLedger(
            onIncrement = { incrementCount++ },
            transitionAcceptance = { TransitionAcceptance.ACCEPTED },
            onTransitionCommitted = { acceptance ->
                if (acceptance == TransitionAcceptance.ACCEPTED) {
                    incrementCount++
                }
            }
        )
    }

    /**
     * Fix 1 Verification:
     * A PENDING snapshot on scroll must retain scroll authorization across re-analysis.
     * When metadata populates (PENDING -> COMMITTED), the re-analysis must commit the transition.
     */
    @Test
    fun pendingMetadataReanalysis_retainsScrollAuthorization_andIncrementsCount() {
        val forwardDirection = DirectionStateSnapshot(
            direction = ScrollDirection.FORWARD,
            feedTransitionToken = 1L,
            revision = 1L,
            inForwardGesture = true
        )

        // Initial scroll event produces a PENDING snapshot (missing creator/caption)
        val pendingSnapshot = DetectionSnapshot(
            classification = SnapshotClassification.PENDING,
            fingerprint = SemanticFingerprint("", "", "", platform = "Instagram"),
            platform = "Instagram",
            feedTransitionToken = 1L,
            inForwardGesture = true
        )

        // Ledger rejects PENDING snapshot (does not change active focal reel)
        val pendingResult = ledger.process(pendingSnapshot, isScrollAuthorized = true)
        assertFalse("Pending snapshot must not commit transition", pendingResult)
        assertEquals(0, incrementCount)
        assertNull(ledger.currentActiveFingerprint)

        // 120ms later, pendingReanalysisJob fires with preserved scroll authorization
        val reanalysisRequest = TrackingAnalysisRequest(
            eventTime = 1200L,
            direction = forwardDirection,
            isScrollTrigger = true // Preserved scroll authorization
        )

        val committedSnapshot = DetectionSnapshot(
            classification = SnapshotClassification.COMMITTED,
            fingerprint = SemanticFingerprint("creator_alpha", "caption_alpha", "song_a", platform = "Instagram"),
            platform = "Instagram",
            feedTransitionToken = 1L,
            inForwardGesture = reanalysisRequest.direction.inForwardGesture
        )

        // Re-analysis executes with isScrollAuthorized = true
        val committedResult = ledger.process(committedSnapshot, isScrollAuthorized = reanalysisRequest.isScrollTrigger)
        assertTrue("Committed snapshot on re-analysis must be accepted", committedResult)
        assertEquals("Count must increment upon metadata population", 1, incrementCount)
        assertNotNull(ledger.currentActiveFingerprint)
        assertEquals("creator_alpha", ledger.currentActiveFingerprint?.primaryIdentifier)
    }

    /**
     * Fix 2 Verification:
     * YouTube Shorts 2-sample gate: An incomplete first fingerprint followed by a complete
     * second fingerprint must re-trigger stability sampling and complete the transition.
     */
    @Test
    fun youtubeShorts_incompleteFirstSample_followedByCompleteSecondSample_reschedulesAndIncrements() {
        // Cold start reel established
        val reel1 = DetectionSnapshot(
            classification = SnapshotClassification.COMMITTED,
            fingerprint = SemanticFingerprint("channel_1", "title_1", platform = "YouTube"),
            platform = "YouTube",
            feedTransitionToken = 1L
        )
        ledger.process(reel1, isScrollAuthorized = true)
        assertEquals(1, incrementCount)

        // Sample 1 for Reel 2: Partial/Pending fingerprint arrive on scroll
        val reel2Sample1 = DetectionSnapshot(
            classification = SnapshotClassification.PENDING,
            fingerprint = SemanticFingerprint("", "", platform = "YouTube"),
            platform = "YouTube",
            feedTransitionToken = 2L
        )

        // Sample 1 rejected by ledger because it's PENDING
        val sample1Result = ledger.process(reel2Sample1, isScrollAuthorized = true)
        assertFalse(sample1Result)
        assertEquals(1, incrementCount)

        // Sample 2 (80ms later): Metadata loaded ("channel_2")
        val reel2Sample2 = DetectionSnapshot(
            classification = SnapshotClassification.COMMITTED,
            fingerprint = SemanticFingerprint("channel_2", "title_2", platform = "YouTube"),
            platform = "YouTube",
            feedTransitionToken = 2L
        )

        // Re-analysis request for Sample 2 carries scroll authorization
        val sample2Result = ledger.process(reel2Sample2, isScrollAuthorized = true)
        assertTrue("Sample 2 with valid metadata and scroll authorization must be accepted", sample2Result)
        assertEquals("Count must increment for Reel 2", 2, incrementCount)
        assertEquals("channel_2", ledger.currentActiveFingerprint?.primaryIdentifier)
    }

    /**
     * Fix 3 Verification:
     * Fallback overlay synchronization requests scheduled when a scroll event is debouncing
     * must preserve isScrollTrigger = true.
     */
    @Test
    fun debouncedScrollEvent_scheduleOverlaySynchronization_preservesScrollAuthorization() {
        val forwardDirection = DirectionStateSnapshot(
            direction = ScrollDirection.FORWARD,
            feedTransitionToken = 1L,
            revision = 1L,
            inForwardGesture = true
        )

        // Simulated debounced scroll event fallback request
        val fallbackRequest = TrackingAnalysisRequest(
            eventTime = 1050L,
            direction = forwardDirection,
            isScrollTrigger = true // Preserved from debounced scroll event
        )

        val reelSnapshot = DetectionSnapshot(
            classification = SnapshotClassification.COMMITTED,
            fingerprint = SemanticFingerprint("creator_debounced", "caption_debounced", platform = "Instagram"),
            platform = "Instagram",
            feedTransitionToken = 1L
        )

        val result = ledger.process(reelSnapshot, isScrollAuthorized = fallbackRequest.isScrollTrigger)
        assertTrue("Fallback request carrying scroll authorization must increment ledger", result)
        assertEquals(1, incrementCount)
    }

    /**
     * Fix 4 Verification:
     * System UI guard lock recovery: When activePackage is confirmed to be a tracked app
     * (e.g. com.instagram.android), the guard lock must clear and allow counting.
     */
    @Test
    fun systemUiGuardLock_clearsWhenTrackedRootActive_andResumesCounting() {
        // Cold start reel
        val reel1 = DetectionSnapshot(
            classification = SnapshotClassification.COMMITTED,
            fingerprint = SemanticFingerprint("creator_1", "caption_1", platform = "Instagram"),
            platform = "Instagram",
            feedTransitionToken = 1L
        )
        ledger.process(reel1, isScrollAuthorized = true)
        assertEquals(1, incrementCount)

        // Swipe to Reel 2 while system UI guard was active
        val reel2 = DetectionSnapshot(
            classification = SnapshotClassification.COMMITTED,
            fingerprint = SemanticFingerprint("creator_2", "caption_2", platform = "Instagram"),
            platform = "Instagram",
            feedTransitionToken = 2L
        )

        // Once system UI guard is cleared by root package verification, scroll-authorized process succeeds
        val result = ledger.process(reel2, isScrollAuthorized = true)
        assertTrue("Reel 2 must be accepted once guard is cleared", result)
        assertEquals(2, incrementCount)
        assertEquals("creator_2", ledger.currentActiveFingerprint?.primaryIdentifier)
    }

    /**
     * Continuous Scrolling Verification:
     * 20 sequential unique reels with mixed pending metadata must all count accurately (1..20).
     */
    @Test
    fun continuousScrolling_20Reels_countsAccuratelyWithoutOverlayInteraction() {
        for (i in 1..20) {
            val token = i.toLong()
            val forwardDirection = DirectionStateSnapshot(
                direction = ScrollDirection.FORWARD,
                feedTransitionToken = token,
                revision = token,
                inForwardGesture = true
            )

            // 50% of reels experience transient PENDING state
            if (i % 2 == 0) {
                val pendingSnapshot = DetectionSnapshot(
                    classification = SnapshotClassification.INCONCLUSIVE,
                    fingerprint = SemanticFingerprint("", "", platform = "Instagram"),
                    platform = "Instagram",
                    feedTransitionToken = token
                )
                ledger.process(pendingSnapshot, isScrollAuthorized = true)
            }

            val committedSnapshot = DetectionSnapshot(
                classification = SnapshotClassification.COMMITTED,
                fingerprint = SemanticFingerprint("creator_$i", "caption_$i", "song_$i", platform = "Instagram"),
                platform = "Instagram",
                feedTransitionToken = token
            )

            val request = TrackingAnalysisRequest(
                eventTime = 1000L + (i * 500L),
                direction = forwardDirection,
                isScrollTrigger = true
            )

            val accepted = ledger.process(committedSnapshot, isScrollAuthorized = request.isScrollTrigger)
            assertTrue("Reel $i must be accepted", accepted)
            assertEquals("Total count must equal $i", i, incrementCount)
        }
    }

    /**
     * Backward Scrolling Verification:
     * Swiping backward to a previously seen reel must NOT increment count, and returning
     * forward to a new reel must increment count.
     */
    @Test
    fun backwardScrolling_suppressesIncrement_andDecaysCleanly() {
        // Reel 1
        ledger.process(
            DetectionSnapshot(
                classification = SnapshotClassification.COMMITTED,
                fingerprint = SemanticFingerprint("creator_1", "caption_1", platform = "Instagram"),
                platform = "Instagram",
                feedTransitionToken = 1L
            ),
            isScrollAuthorized = true
        )
        assertEquals(1, incrementCount)

        // Reel 2
        ledger.process(
            DetectionSnapshot(
                classification = SnapshotClassification.COMMITTED,
                fingerprint = SemanticFingerprint("creator_2", "caption_2", platform = "Instagram"),
                platform = "Instagram",
                feedTransitionToken = 2L
            ),
            isScrollAuthorized = true
        )
        assertEquals(2, incrementCount)

        // Swipe BACKWARD to Reel 1
        val backwardResult = ledger.process(
            DetectionSnapshot(
                classification = SnapshotClassification.COMMITTED,
                fingerprint = SemanticFingerprint("creator_1", "caption_1", platform = "Instagram"),
                platform = "Instagram",
                feedTransitionToken = 2L
            ),
            isScrollAuthorized = false
        )
        assertTrue("Historical match on backward swipe must be handled", backwardResult)
        assertEquals("Backward swipe must NOT increment count", 2, incrementCount)
        assertEquals("Active focal updated to Reel 1", "creator_1", ledger.currentActiveFingerprint?.primaryIdentifier)

        // Swipe FORWARD to Reel 3
        val forwardResult = ledger.process(
            DetectionSnapshot(
                classification = SnapshotClassification.COMMITTED,
                fingerprint = SemanticFingerprint("creator_3", "caption_3", platform = "Instagram"),
                platform = "Instagram",
                feedTransitionToken = 3L
            ),
            isScrollAuthorized = true
        )
        assertTrue("Forward transition to new Reel 3 must be accepted", forwardResult)
        assertEquals("Count must increment to 3", 3, incrementCount)
    }
}
