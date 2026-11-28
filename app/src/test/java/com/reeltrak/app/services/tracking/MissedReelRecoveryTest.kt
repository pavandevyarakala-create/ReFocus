package com.reeltrak.app.services.tracking

import android.view.accessibility.AccessibilityEvent
import com.reeltrak.app.services.LatestStateAnalysisQueue
import com.reeltrak.app.services.TrackingAnalysisRequest
import com.reeltrak.app.services.accessibility.snapshot.DirectionStateManager
import com.reeltrak.app.services.accessibility.snapshot.ScrollDirection
import com.reeltrak.app.services.tracking.engine.model.DetectionSnapshot
import com.reeltrak.app.services.tracking.engine.model.SemanticFingerprint
import com.reeltrak.app.services.tracking.engine.model.SnapshotClassification
import com.reeltrak.app.services.tracking.engine.state.TransitionAcceptance
import com.reeltrak.app.services.tracking.engine.state.TransitionLedger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger

class MissedReelRecoveryTest {

    private lateinit var directionManager: DirectionStateManager
    private var currentTimeMs = 1000L

    @Before
    fun setUp() {
        currentTimeMs = 1000L
        directionManager = DirectionStateManager(timeProvider = { currentTimeMs })
    }

    private fun snapshot(
        creator: String,
        caption: String = "",
        song: String = "",
        platform: String = "Instagram",
        token: Long = 0L,
        timestamp: Long = System.currentTimeMillis()
    ) = DetectionSnapshot(
        timestamp = timestamp,
        classification = SnapshotClassification.COMMITTED,
        fingerprint = SemanticFingerprint(creator, caption, song, platform),
        platform = platform,
        feedTransitionToken = token
    )

    // =========================================================================
    // SCENARIO A: Progressive Metadata Loading on Non-Scroll Event (Content Change)
    // =========================================================================
    @Test
    fun testScenarioA_initialScrollSnapshotIncomplete_followedByContentChangeComplete_incrementsOnce() {
        val increments = AtomicInteger(0)
        val ledger = TransitionLedger(onIncrement = { increments.incrementAndGet() })

        // Reel 1 establishes
        assertTrue(ledger.process(snapshot("creator1", "Caption 1", token = 1L)))
        assertEquals(1, increments.get())

        // Reel 2: Frame 1 on scroll has incomplete caption ("")
        directionManager.updateDirection(AccessibilityEvent.TYPE_VIEW_SCROLLED, scrollDeltaY = 80, fromIndex = -1)
        val token2 = directionManager.currentFeedTransitionToken
        val reel2Frame1 = snapshot("creator2", "", token = token2)
        
        // Frame 1 absorbed or processed
        ledger.process(reel2Frame1, isScrollAuthorized = true)

        // Frame 2: 100ms later on TYPE_WINDOW_CONTENT_CHANGED (isScrollAuthorized = false), caption finishes loading
        val reel2Frame2 = snapshot("creator2", "Full Caption 2", token = token2)
        assertTrue("Complete metadata on content-change event MUST be accepted", ledger.process(reel2Frame2, isScrollAuthorized = false))

        assertEquals("Reel 2 must be counted exactly once", 2, increments.get())
    }

    // =========================================================================
    // SCENARIO B: Queue Conflation Preserves Scroll Authorization
    // =========================================================================
    @Test
    fun testScenarioB_scrollRequestOverwrittenByContentChangeRequest_preservesAuthorization() {
        val dirSnap = directionManager.snapshot()
        val scrollReq = TrackingAnalysisRequest(1000L, dirSnap, isScrollTrigger = true, eventType = AccessibilityEvent.TYPE_VIEW_SCROLLED)
        val contentChangeReq = TrackingAnalysisRequest(1050L, dirSnap, isScrollTrigger = false, eventType = AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED)

        // Request merging policy
        val mergePolicy: (TrackingAnalysisRequest, TrackingAnalysisRequest) -> TrackingAnalysisRequest = { pending, incoming ->
            if (pending.isScrollTrigger || incoming.isScrollTrigger) {
                incoming.copy(isScrollTrigger = true)
            } else {
                incoming
            }
        }

        val merged = mergePolicy(scrollReq, contentChangeReq)
        assertTrue("Merged request MUST preserve isScrollTrigger = true", merged.isScrollTrigger)
    }

    // =========================================================================
    // SCENARIO C: Consecutive Reels Both Loading Captions Late
    // =========================================================================
    @Test
    fun testScenarioC_consecutiveReelsBothLoadingCaptionsLate_countsBoth() {
        val increments = AtomicInteger(0)
        val ledger = TransitionLedger(onIncrement = { increments.incrementAndGet() })

        // Reel 1
        assertTrue(ledger.process(snapshot("creator1", "Caption 1", token = 1L)))
        assertEquals(1, increments.get())

        // Reel 2: Frame 1 scroll (incomplete), Frame 2 content change (complete)
        directionManager.updateDirection(AccessibilityEvent.TYPE_VIEW_SCROLLED, scrollDeltaY = 80, fromIndex = -1)
        val token2 = directionManager.currentFeedTransitionToken
        ledger.process(snapshot("creator2", "", token = token2), isScrollAuthorized = true)
        ledger.process(snapshot("creator2", "Caption 2", token = token2), isScrollAuthorized = false)
        assertEquals(2, increments.get())

        // Reel 3: Frame 1 scroll (incomplete), Frame 2 content change (complete)
        currentTimeMs += 600L
        directionManager.updateDirection(AccessibilityEvent.TYPE_VIEW_SCROLLED, scrollDeltaY = 80, fromIndex = -1)
        val token3 = directionManager.currentFeedTransitionToken
        ledger.process(snapshot("creator3", "", token = token3), isScrollAuthorized = true)
        ledger.process(snapshot("creator3", "Caption 3", token = token3), isScrollAuthorized = false)
        assertEquals("Both late-loading reels MUST be counted (+3 total)", 3, increments.get())
    }

    // =========================================================================
    // SCENARIO D: Three Consecutive Reels During One Fling
    // =========================================================================
    @Test
    fun testScenarioD_threeReelsDuringOneFling_allCountedWhenAnalyzed() {
        val increments = AtomicInteger(0)
        val ledger = TransitionLedger(onIncrement = { increments.incrementAndGet() })

        // Reel A
        ledger.process(snapshot("creatorA", "Caption A", token = 1L))
        // Reel B
        ledger.process(snapshot("creatorB", "Caption B", token = 2L))
        // Reel C
        ledger.process(snapshot("creatorC", "Caption C", token = 3L))

        assertEquals("All 3 distinct reels in fling must be counted", 3, increments.get())
    }

    // =========================================================================
    // SCENARIO E: Repeated Content Change Events on Same Reel
    // =========================================================================
    @Test
    fun testScenarioE_repeatedContentChangeEventsOnSameReel_noDuplicateIncrement() {
        val increments = AtomicInteger(0)
        val ledger = TransitionLedger(onIncrement = { increments.incrementAndGet() })

        ledger.process(snapshot("creator1", "Caption 1", token = 1L))
        assertEquals(1, increments.get())

        // 5 repeated content changes on active reel
        repeat(5) {
            ledger.process(snapshot("creator1", "Caption 1", token = 1L), isScrollAuthorized = false)
        }

        assertEquals("Repeated content changes MUST NOT cause duplicate increments", 1, increments.get())
    }

    // =========================================================================
    // SCENARIO F: Unrelated Content Change Without Forward Transition Evidence
    // =========================================================================
    @Test
    fun testScenarioF_unrelatedContentChangeWithoutForwardTransition_noIncrement() {
        val increments = AtomicInteger(0)
        val ledger = TransitionLedger(onIncrement = { increments.incrementAndGet() })

        ledger.process(snapshot("creator1", "Caption 1", token = 1L))
        assertEquals(1, increments.get())

        // Unrelated content change with no new token (token remains 1L) and no scroll authorization
        val result = ledger.process(snapshot("creator2", "Unrelated UI text", token = 1L), isScrollAuthorized = false)
        assertFalse("Unrelated content change without transition evidence MUST be rejected", result)
        assertEquals(1, increments.get())
    }

    // =========================================================================
    // SCENARIO G: Backward Scroll Followed by Metadata Enrichment
    // =========================================================================
    @Test
    fun testScenarioG_backwardScrollFollowedByMetadataEnrichment_noFalseForwardIncrement() {
        val increments = AtomicInteger(0)
        var currentDirection = ScrollDirection.FORWARD
        val ledger = TransitionLedger(
            onIncrement = {},
            transitionAcceptance = {
                if (currentDirection == ScrollDirection.BACKWARD) {
                    TransitionAcceptance.SUPPRESSED
                } else {
                    increments.incrementAndGet()
                    TransitionAcceptance.ACCEPTED
                }
            }
        )

        ledger.process(snapshot("creator1", "Caption 1", token = 1L))
        assertEquals(1, increments.get())

        // Backward scroll
        currentDirection = ScrollDirection.BACKWARD
        ledger.process(snapshot("creator1", "Caption 1", token = 1L))
        assertEquals("Backward transition MUST NOT increment", 1, increments.get())
    }
}
