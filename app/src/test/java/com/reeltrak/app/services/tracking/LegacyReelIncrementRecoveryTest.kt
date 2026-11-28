package com.reeltrak.app.services.tracking

import android.view.accessibility.AccessibilityEvent
import com.reeltrak.app.services.accessibility.snapshot.DirectionStateManager
import com.reeltrak.app.services.accessibility.snapshot.ScrollDirection
import com.reeltrak.app.services.tracking.engine.model.DetectionSnapshot
import com.reeltrak.app.services.tracking.engine.model.InternalOverlayKind
import com.reeltrak.app.services.tracking.engine.model.SemanticFingerprint
import com.reeltrak.app.services.tracking.engine.model.SnapshotClassification
import com.reeltrak.app.services.tracking.engine.state.TransitionAcceptance
import com.reeltrak.app.services.tracking.engine.state.TransitionLedger
import org.junit.Assert.*
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger

/**
 * Validates the recovered legacy event-scoped increment architecture:
 * 1. ONLY AccessibilityEvent.TYPE_VIEW_SCROLLED (4096) is allowed to authorize a reel counter increment.
 * 2. TYPE_WINDOW_CONTENT_CHANGED (2048) and TYPE_WINDOW_STATE_CHANGED (32) must NEVER authorize increments.
 * 3. Section 2 (Active Reel Match) in TransitionLedger NEVER authorizes increments.
 * 4. Backward scrolls are strictly suppressed from incrementing.
 * 5. YouTube Shorts two-sample stability confirmation prevents transient/preloaded frame counting.
 * 6. Rapid consecutive forward swipes through 10 distinct reels all count exactly once (+10 total).
 * 7. Comments overlay open and close produces zero additional increments.
 */
class LegacyReelIncrementRecoveryTest {

    private fun committedReel(
        creator: String,
        caption: String = "",
        audio: String = "",
        token: Long = 0L,
        platform: String = "Instagram",
        timestamp: Long = 1000L,
        isOverlay: Boolean = false,
        overlayKind: InternalOverlayKind = InternalOverlayKind.NONE
    ) = DetectionSnapshot(
        timestamp = timestamp,
        classification = if (isOverlay) SnapshotClassification.DISCARDED else SnapshotClassification.COMMITTED,
        fingerprint = SemanticFingerprint(
            primaryIdentifier = creator,
            secondaryIdentifier = caption,
            auxiliaryIdentifier = audio,
            platform = platform,
            transitionToken = token
        ),
        platform = platform,
        isInternalOverlay = isOverlay,
        internalOverlayKind = overlayKind,
        feedTransitionToken = token
    )

    @Test
    fun `requirement 1 - only scroll-authorized evaluations can increment in section 4`() {
        val increments = AtomicInteger(0)
        val ledger = TransitionLedger(
            onIncrement = { increments.incrementAndGet() }
        )

        // Initial Reel establishes baseline
        val reel1 = committedReel("@creator1", "First reel", "audio1")
        assertTrue("Initial reel establishes focal identity", ledger.process(reel1, isScrollAuthorized = false))
        assertEquals("Initial cold start establishes count = 1", 1, increments.get())
        assertEquals("@creator1", ledger.currentActiveFingerprint?.primaryIdentifier)

        // Non-scroll event (e.g. TYPE_WINDOW_CONTENT_CHANGED) arrives showing Reel 2
        // Because isScrollAuthorized = false, Section 4 MUST reject authorization!
        val reel2 = committedReel("@creator2", "Second reel", "audio2")
        val contentChangeResult = ledger.process(reel2, isScrollAuthorized = false)
        assertFalse("Non-scroll event must NOT authorize transition increment", contentChangeResult)
        assertEquals("Increment count must remain 1", 1, increments.get())
        assertEquals("Focal identity must remain Reel 1", "@creator1", ledger.currentActiveFingerprint?.primaryIdentifier)

        // Now settled scroll event (TYPE_VIEW_SCROLLED) arrives with isScrollAuthorized = true
        val scrollResult = ledger.process(reel2, isScrollAuthorized = true)
        assertTrue("Scroll event must authorize transition increment", scrollResult)
        assertEquals("Increment count must advance to 2", 2, increments.get())
        assertEquals("Focal identity must advance to Reel 2", "@creator2", ledger.currentActiveFingerprint?.primaryIdentifier)
    }

    @Test
    fun `requirement 2 - content changes on active reel never authorize increments`() {
        val increments = AtomicInteger(0)
        val ledger = TransitionLedger(
            onIncrement = { increments.incrementAndGet() }
        )

        // Cold start establishes Reel 1
        val reel1 = committedReel("@creator1", "Initial caption", "audio1")
        assertTrue(ledger.process(reel1))
        assertEquals(1, increments.get())

        // 50 consecutive TYPE_WINDOW_CONTENT_CHANGED events on Reel 1 (video ticks, caption expansion, dynamic badges)
        for (i in 1..50) {
            val pass = committedReel("@creator1", "Initial caption expanded #tag$i", "audio1", timestamp = 1000L + i * 20)
            assertTrue("Event $i should be absorbed as active reel", ledger.process(pass, isScrollAuthorized = false))
        }

        assertEquals("Exactly 1 increment total despite 50 content change events", 1, increments.get())
    }

    @Test
    fun `requirement 3 - section 2 active reel match never increments even with advanced token and blank caption`() {
        val increments = AtomicInteger(0)
        val ledger = TransitionLedger(
            onIncrement = { increments.incrementAndGet() }
        )

        // Reel 1: uncaptioned reel, token 1
        val reel1 = committedReel("@creator_blank", "", "", token = 1L)
        assertTrue(ledger.process(reel1))
        assertEquals(1, increments.get())

        // User touches screen and drags 40px: DirectionStateManager advances feedTransitionToken to 2,
        // but the screen still displays Reel 1!
        val dragFrame = committedReel("@creator_blank", "", "", token = 2L)
        assertTrue("Active reel match absorbs snapshot", ledger.process(dragFrame, isScrollAuthorized = true))

        assertEquals("Section 2 MUST NEVER increment on active reel match", 1, increments.get())
    }

    @Test
    fun `requirement 4 - backward scroll is suppressed and does not increment`() {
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

        // Reel 1 establishes
        val reel1 = committedReel("@creator1", "Reel 1")
        assertTrue(ledger.process(reel1))
        assertEquals(1, increments.get())

        // Reel 2 on forward scroll
        val reel2 = committedReel("@creator2", "Reel 2")
        assertTrue(ledger.process(reel2))
        assertEquals(2, increments.get())

        // User scrolls backward to Reel 1
        currentDirection = ScrollDirection.BACKWARD
        assertTrue("Backward navigation should be processed and suppressed", ledger.process(reel1))
        assertEquals("Count must NOT increment on backward scroll", 2, increments.get())
    }

    @Test
    fun `requirement 5 - comments overlay open and close produces zero additional increments`() {
        val increments = AtomicInteger(0)
        val ledger = TransitionLedger(
            onIncrement = { increments.incrementAndGet() }
        )

        // Reel 1
        val reel1 = committedReel("@creator1", "Reel 1", "audio1")
        assertTrue(ledger.process(reel1))
        assertEquals(1, increments.get())

        // Comments sheet opens: snapshot is DISCARDED
        val commentsOverlay = committedReel(
            "@creator1", "Reel 1", "audio1",
            isOverlay = true,
            overlayKind = InternalOverlayKind.REEL_COMMENTS
        )
        assertTrue("Discarded snapshot is ignored by ledger", ledger.process(commentsOverlay))
        assertEquals(1, increments.get())

        // Comments sheet closes: Reel 1 is revealed again
        val reel1Restored = committedReel("@creator1", "Reel 1", "audio1", timestamp = 2500L)
        assertTrue("Restored Reel 1 is absorbed by Section 2", ledger.process(reel1Restored, isScrollAuthorized = false))
        assertEquals("Count must remain 1 after comments close", 1, increments.get())
    }

    @Test
    fun `requirement 6 - rapid swipes through 10 distinct reels all count exactly once`() {
        val increments = AtomicInteger(0)
        val ledger = TransitionLedger(
            onIncrement = { increments.incrementAndGet() }
        )

        for (i in 1..10) {
            val reel = committedReel("@distinct_creator_$i", "Caption $i", "Audio $i", token = i.toLong(), timestamp = 1000L + i * 150)
            assertTrue("Reel $i must be accepted", ledger.process(reel, isScrollAuthorized = true))
        }

        assertEquals("Rapid swipes through 10 reels must increment exactly 10 times", 10, increments.get())
    }

    @Test
    fun `requirement 7 - YouTube Shorts requires two consecutive matching evaluations to confirm transition`() {
        // Model the YouTube Shorts two-sample stability state machine restored in ReelTrackerService
        var ytStableCount = 0
        var ytLastSeenFingerprint: SemanticFingerprint? = null
        val increments = AtomicInteger(0)
        val ledger = TransitionLedger(
            onIncrement = { increments.incrementAndGet() }
        )

        fun processYouTubeEvaluation(snapshot: DetectionSnapshot, isScroll: Boolean): Boolean {
            val isYouTubeAuthorized = if (isScroll) {
                val currentFp = snapshot.fingerprint
                val lastSeen = ytLastSeenFingerprint
                if (lastSeen == null || !currentFp.isSameAs(lastSeen)) {
                    ytLastSeenFingerprint = currentFp
                    ytStableCount = 1
                    // Cold start exception: initial short can establish
                    ledger.currentActiveFingerprint == null
                } else {
                    ytStableCount++
                    ytStableCount >= 2
                }
            } else {
                false
            }

            return ledger.process(snapshot, isScrollAuthorized = isScroll && isYouTubeAuthorized)
        }

        // Short 1: Cold start establishes
        val short1 = committedReel("@yt_channel_1", "Short 1 title", platform = "YouTube")
        assertTrue(processYouTubeEvaluation(short1, isScroll = true))
        assertEquals(1, increments.get())

        // Swipe forward: Short 2 appears for Sample 1
        val short2 = committedReel("@yt_channel_2", "Short 2 title", platform = "YouTube")
        assertFalse("Sample 1 of new YouTube Short must NOT authorize increment yet", processYouTubeEvaluation(short2, isScroll = true))
        assertEquals("Count remains 1 while stabilizing", 1, increments.get())

        // Sample 2 of Short 2 arrives (matching signature confirmed)
        assertTrue("Sample 2 confirms stability and authorizes increment", processYouTubeEvaluation(short2, isScroll = true))
        assertEquals("Count advances to 2 after 2-sample stability confirmed", 2, increments.get())

        // Transient preloaded frame of Short 3 flashes for only 1 sample during fling, then user swipes past to Short 4
        val preloadedShort3 = committedReel("@yt_channel_3_preloaded", "Short 3 preloaded", platform = "YouTube")
        assertFalse("Preloaded frame sample 1 must NOT increment", processYouTubeEvaluation(preloadedShort3, isScroll = true))
        assertEquals("Count remains 2 (preloaded frame was not counted)", 2, increments.get())

        // User lands on Short 4: Sample 1 arrives
        val short4 = committedReel("@yt_channel_4", "Short 4 title", platform = "YouTube")
        assertFalse("Sample 1 of Short 4 stabilizing", processYouTubeEvaluation(short4, isScroll = true))
        assertEquals(2, increments.get())

        // Short 4 Sample 2 arrives
        assertTrue("Sample 2 of Short 4 confirms transition", processYouTubeEvaluation(short4, isScroll = true))
        assertEquals("Short 4 counted: total count = 3", 3, increments.get())
    }
}
