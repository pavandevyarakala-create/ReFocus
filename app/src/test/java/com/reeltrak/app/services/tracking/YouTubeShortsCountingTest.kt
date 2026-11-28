package com.reeltrak.app.services.tracking

import android.content.Context
import android.os.Build
import com.reeltrak.app.services.tracking.engine.detector.YouTubeDetectorV2
import com.reeltrak.app.services.tracking.engine.detector.classifyYouTubeOverlay
import com.reeltrak.app.services.tracking.engine.detector.isYouTubeLikesSurfaceIdentifier
import com.reeltrak.app.services.tracking.engine.model.DetectionSnapshot
import com.reeltrak.app.services.tracking.engine.model.InternalOverlayKind
import com.reeltrak.app.services.tracking.engine.model.SemanticFingerprint
import com.reeltrak.app.services.tracking.engine.model.SnapshotClassification
import com.reeltrak.app.services.tracking.engine.state.TransitionLedger
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [Build.VERSION_CODES.R])
class YouTubeShortsCountingTest {

    private lateinit var context: Context
    private lateinit var detector: YouTubeDetectorV2

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        detector = YouTubeDetectorV2()
    }

    private fun makeSnapshot(
        creator: String,
        caption: String,
        audio: String = "",
        classification: SnapshotClassification = SnapshotClassification.COMMITTED,
        isOverlay: Boolean = false,
        overlayKind: InternalOverlayKind = InternalOverlayKind.NONE
    ) = DetectionSnapshot(
        classification = classification,
        fingerprint = SemanticFingerprint(creator, caption, audio, platform = "YouTube"),
        platform = "YouTube",
        nodeCount = 20,
        isInternalOverlay = isOverlay,
        internalOverlayKind = overlayKind
    )

    @Test
    fun youtubeDetectorSupportsYouTubePackageOnly() {
        assertTrue(detector.supports("com.google.android.youtube"))
        assertFalse(detector.supports("com.instagram.android"))
        assertFalse(detector.supports("com.facebook.katana"))
    }

    @Test
    fun initialShortsDetectionEstablishesBaselineAndCountsFirstReel() {
        var incrementCount = 0
        val ledger = TransitionLedger(onIncrement = { incrementCount++ })

        val short1 = makeSnapshot("@creator1", "First YouTube Short")
        val processed = ledger.process(short1, isScrollAuthorized = true)

        assertTrue(processed)
        assertEquals("Initial Short establishes baseline and counts first reel", 1, incrementCount)
        assertNotNull(ledger.currentActiveFingerprint)
        assertEquals("@creator1", ledger.currentActiveFingerprint?.primaryIdentifier)
    }

    @Test
    fun nextShortTransitionIncrementsExactlyOnce() {
        var incrementCount = 0
        val ledger = TransitionLedger(onIncrement = { incrementCount++ })

        // Establish baseline (count = 1)
        val short1 = makeSnapshot("@creator1", "First YouTube Short")
        ledger.process(short1, isScrollAuthorized = true)
        assertEquals(1, incrementCount)

        // Move to second Short (count = 2)
        val short2 = makeSnapshot("@creator2", "Second YouTube Short")
        val processed = ledger.process(short2, isScrollAuthorized = true)

        assertTrue(processed)
        assertEquals("Transitioning to new Short must increment count by 1", 2, incrementCount)
        assertEquals("@creator2", ledger.currentActiveFingerprint?.primaryIdentifier)
    }

    @Test
    fun rapidForwardSwipesIncrementForEveryDistinctShort() {
        var incrementCount = 0
        val ledger = TransitionLedger(onIncrement = { incrementCount++ })

        // Establish baseline (count = 1)
        ledger.process(makeSnapshot("@creator1", "Short 1"), isScrollAuthorized = true)

        // Rapid swipes for 5 new Shorts
        for (i in 2..6) {
            val short = makeSnapshot("@creator$i", "Short $i")
            ledger.process(short, isScrollAuthorized = true)
        }

        assertEquals("6 distinct Shorts must produce exactly 6 counts", 6, incrementCount)
    }

    @Test
    fun backwardSwipesUpdateActiveFocalWithoutDoubleCounting() {
        var incrementCount = 0
        val ledger = TransitionLedger(onIncrement = { incrementCount++ })

        val short1 = makeSnapshot("@creator1", "Short 1")
        val short2 = makeSnapshot("@creator2", "Short 2")

        ledger.process(short1, isScrollAuthorized = true) // count = 1
        ledger.process(short2, isScrollAuthorized = true) // count = 2
        assertEquals(2, incrementCount)

        // Swipe backward to short1
        val processedRevisit = ledger.process(short1, isScrollAuthorized = true)
        assertTrue(processedRevisit)
        assertEquals("Revisiting short 1 in history must NOT increment count further", 2, incrementCount)
        assertEquals("@creator1", ledger.currentActiveFingerprint?.primaryIdentifier)
    }

    @Test
    fun commentButtonsOnActionBarAreNotMisclassifiedAsOpenOverlay() {
        // Test that "comment_button" on the Short action bar is classified as NONE, not REEL_COMMENTS
        val overlayKind = classifyYouTubeOverlay("com.google.android.youtube:id/comment_button")
        assertEquals("Action bar comment_button is NOT an open overlay sheet", InternalOverlayKind.NONE, overlayKind)

        val likeOverlayKind = classifyYouTubeOverlay("com.google.android.youtube:id/like_button")
        assertEquals("Action bar like_button is NOT an open overlay sheet", InternalOverlayKind.NONE, likeOverlayKind)
    }

    @Test
    fun actualCommentsEngagementSheetIsRecognizedAsInternalOverlay() {
        val commentsSheetKind = classifyYouTubeOverlay("com.google.android.youtube:id/comments_sheet")
        assertEquals(InternalOverlayKind.REEL_COMMENTS, commentsSheetKind)

        val engagementPanelKind = classifyYouTubeOverlay("com.google.android.youtube:id/engagement_panel")
        assertEquals(InternalOverlayKind.REEL_ENGAGEMENT, engagementPanelKind)
    }

    @Test
    fun likesSurfaceIdentifiersAreRecognized() {
        assertTrue(isYouTubeLikesSurfaceIdentifier("likers_list"))
        assertTrue(isYouTubeLikesSurfaceIdentifier("likes_panel"))
        assertFalse(isYouTubeLikesSurfaceIdentifier("comment_button"))
    }

    @Test
    fun pendingSnapshotsDoNotIncrementCount() {
        var incrementCount = 0
        val ledger = TransitionLedger(onIncrement = { incrementCount++ })

        ledger.process(makeSnapshot("@creator1", "Short 1"), isScrollAuthorized = true)
        assertEquals(1, incrementCount)

        val pendingSnapshot = makeSnapshot(
            creator = "",
            caption = "",
            classification = SnapshotClassification.PENDING
        )
        val processed = ledger.process(pendingSnapshot, isScrollAuthorized = true)

        assertFalse("Pending snapshot must be rejected by ledger", processed)
        assertEquals("Pending snapshot must not increment count", 1, incrementCount)
    }

    @Test
    fun instagramAndYouTubeSnapshotsDoNotCrossContaminate() {
        val ytFp = SemanticFingerprint("@creator1", "YouTube Short", "", platform = "YouTube")
        val igFp = SemanticFingerprint("@creator1", "Instagram Reel", "", platform = "Instagram")

        assertFalse("Same handle across YouTube and Instagram must not match as identical", ytFp.isSameAs(igFp))
        assertFalse("Same handle across YouTube and Instagram must not match in history", ytFp.matchesHistorical(igFp))
    }
}
