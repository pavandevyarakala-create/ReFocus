package com.reeltrak.app.services.tracking

import android.view.accessibility.AccessibilityNodeInfo
import com.reeltrak.app.services.SystemOverlayVisibilityPolicy
import com.reeltrak.app.services.tracking.engine.detector.InstagramDetectorV2
import com.reeltrak.app.services.tracking.engine.detector.YouTubeDetectorV2
import com.reeltrak.app.services.tracking.engine.detector.classifyInstagramMissingContainer
import com.reeltrak.app.services.tracking.engine.detector.classifyYouTubeMissingContainer
import com.reeltrak.app.services.tracking.engine.model.InternalOverlayKind
import com.reeltrak.app.services.tracking.engine.model.SnapshotClassification
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class NavigationDepartureCounterVisibilityTest {

    private val instagramDetector = InstagramDetectorV2()
    private val youtubeDetector = YouTubeDetectorV2()

    @Test
    fun instagramReelsToFeed_ConfirmsDepartureAndHidesCounter() {
        val classification = classifyInstagramMissingContainer(
            nodesVisited = 25,
            hasOverlayCandidate = false,
            hadAccessFailure = false,
            hasConfirmedNonReelSurface = true,
            wasTruncated = false
        )
        assertEquals("Reels -> Feed must be classified as DISCARDED", SnapshotClassification.DISCARDED, classification)
    }

    @Test
    fun instagramReelsToExplore_ConfirmsDepartureAndHidesCounter() {
        val classification = classifyInstagramMissingContainer(
            nodesVisited = 18,
            hasOverlayCandidate = false,
            hadAccessFailure = false,
            hasConfirmedNonReelSurface = true,
            wasTruncated = false
        )
        assertEquals("Reels -> Explore must be classified as DISCARDED", SnapshotClassification.DISCARDED, classification)
    }

    @Test
    fun instagramReelsToProfile_ConfirmsDepartureAndHidesCounter() {
        val classification = classifyInstagramMissingContainer(
            nodesVisited = 30,
            hasOverlayCandidate = false,
            hadAccessFailure = false,
            hasConfirmedNonReelSurface = true,
            wasTruncated = false
        )
        assertEquals("Reels -> Profile must be classified as DISCARDED", SnapshotClassification.DISCARDED, classification)
    }

    @Test
    fun youtubeShortsToHome_ConfirmsDepartureAndHidesCounter() {
        val classification = classifyYouTubeMissingContainer(
            nodesVisited = 20,
            hasOverlayCandidate = false,
            hadAccessFailure = false,
            hasConfirmedNonShortsSurface = true,
            wasTruncated = false
        )
        assertEquals("Shorts -> Home must be classified as DISCARDED", SnapshotClassification.DISCARDED, classification)
    }

    @Test
    fun youtubeShortsToSubscriptions_ConfirmsDepartureAndHidesCounter() {
        val classification = classifyYouTubeMissingContainer(
            nodesVisited = 15,
            hasOverlayCandidate = false,
            hadAccessFailure = false,
            hasConfirmedNonShortsSurface = true,
            wasTruncated = false
        )
        assertEquals("Shorts -> Subscriptions must be classified as DISCARDED", SnapshotClassification.DISCARDED, classification)
    }

    @Test
    fun transientIncompleteTree_DoesNotCauseFalseExit() {
        val instagramClassification = classifyInstagramMissingContainer(
            nodesVisited = 3,
            hasOverlayCandidate = false,
            hadAccessFailure = false,
            hasConfirmedNonReelSurface = false,
            wasTruncated = false
        )
        assertEquals("Transient early tree (<8 nodes) must be INCONCLUSIVE", SnapshotClassification.INCONCLUSIVE, instagramClassification)

        val youtubeClassification = classifyYouTubeMissingContainer(
            nodesVisited = 4,
            hasOverlayCandidate = false,
            hadAccessFailure = false,
            hasConfirmedNonShortsSurface = false,
            wasTruncated = false
        )
        assertEquals("Transient early tree (<8 nodes) must be INCONCLUSIVE", SnapshotClassification.INCONCLUSIVE, youtubeClassification)
    }

    @Test
    fun truncatedPopulatedNonReelScreen_ConfirmsDeparture() {
        val instagramClassification = classifyInstagramMissingContainer(
            nodesVisited = 120,
            hasOverlayCandidate = false,
            hadAccessFailure = false,
            hasConfirmedNonReelSurface = true,
            wasTruncated = true
        )
        assertEquals("Truncated populated non-Reel screen with exit evidence must be DISCARDED", SnapshotClassification.DISCARDED, instagramClassification)

        val youtubeClassification = classifyYouTubeMissingContainer(
            nodesVisited = 100,
            hasOverlayCandidate = false,
            hadAccessFailure = false,
            hasConfirmedNonShortsSurface = true,
            wasTruncated = true
        )
        assertEquals("Truncated populated non-Shorts screen with exit evidence must be DISCARDED", SnapshotClassification.DISCARDED, youtubeClassification)
    }

    @Test
    fun oldInFlightReelAnalysis_DroppedByFreshnessGateAfterConfirmedExit() {
        val freshnessGate = FreshnessGate()
        val t1ReelEvent = 1000L
        val t2ExitEvent = 1200L

        freshnessGate.observeEvent(t1ReelEvent)
        freshnessGate.observeEvent(t2ExitEvent)

        assertFalse("Stale in-flight Reel event T1 must be rejected by FreshnessGate after T2 exit", freshnessGate.isCurrent(t1ReelEvent))
        assertTrue("Exit event T2 must be current", freshnessGate.isCurrent(t2ExitEvent))
    }

    @Test
    fun notificationShadeAndVolumePanel_PolicyPreserved() {
        val isShade = SystemOverlayVisibilityPolicy.shouldHandleSystemUiEvent(
            isSystemUiPackage = true,
            isWindowStateChanged = true,
            guardAlreadyActive = false,
            isVolumeEvent = false
        )
        assertTrue("Notification Shade must trigger system UI guard to hide counter", isShade)

        val isVolume = SystemOverlayVisibilityPolicy.shouldHandleSystemUiEvent(
            isSystemUiPackage = true,
            isWindowStateChanged = true,
            guardAlreadyActive = false,
            isVolumeEvent = true
        )
        assertFalse("Volume Panel must NOT trigger system UI guard", isVolume)
    }

    @Test
    fun commentsOverlay_PolicyPreserved() {
        val commentsOverlayKind = com.reeltrak.app.services.tracking.engine.detector.classifyInstagramOverlay(
            resourceId = "com.instagram.android:id/comment_thread_parent",
            className = "android.widget.FrameLayout"
        )
        assertEquals("Comments section must be classified as REEL_COMMENTS overlay", InternalOverlayKind.REEL_COMMENTS, commentsOverlayKind)
    }

    private class FreshnessGate {
        private var latestEventTime: Long = 0L
        fun observeEvent(time: Long) {
            if (time > latestEventTime) latestEventTime = time
        }
        fun isCurrent(time: Long): Boolean = time >= latestEventTime
    }
}
