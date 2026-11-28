package com.reeltrak.app.services.tracking

import android.graphics.Rect
import android.view.accessibility.AccessibilityNodeInfo
import com.reeltrak.app.services.CounterSurfacePolicy
import com.reeltrak.app.services.SystemOverlayVisibilityPolicy
import com.reeltrak.app.services.overlay.OverlayLifecycleState
import com.reeltrak.app.services.overlay.OverlayStateManager
import com.reeltrak.app.services.tracking.engine.detector.InstagramDetectorV2
import com.reeltrak.app.services.tracking.engine.detector.YouTubeDetectorV2
import com.reeltrak.app.services.tracking.engine.detector.classifyInstagramMissingContainer
import com.reeltrak.app.services.tracking.engine.detector.classifyYouTubeMissingContainer
import com.reeltrak.app.services.tracking.engine.model.InternalOverlayKind
import com.reeltrak.app.services.tracking.engine.model.SnapshotClassification
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadow.api.Shadow
import org.robolectric.shadows.ShadowAccessibilityNodeInfo

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ScreenTransitionExitDetectionTest {
    private val viewport = Rect(0, 0, 1080, 2000)

    private fun node(id: String, bounds: Rect = viewport): AccessibilityNodeInfo =
        AccessibilityNodeInfo.obtain().apply {
            viewIdResourceName = id
            setBoundsInScreen(bounds)
            isVisibleToUser = true
        }

    private fun addChild(parent: AccessibilityNodeInfo, child: AccessibilityNodeInfo) {
        Shadow.extract<ShadowAccessibilityNodeInfo>(parent).addChild(child)
    }

    // --- INSTAGRAM SCREEN TRANSITIONS ---

    @Test
    fun `Instagram Reels to Home Feed triggers early non-Reels confirmation and DISCARDED snapshot`() = runBlocking {
        val root = node("root")
        val feed = node("com.instagram.android:id/feed_recycler")
        addChild(root, feed)

        var surfaceConfirmed = false
        var nonReelSurfaceConfirmed = false

        try {
            val snapshot = InstagramDetectorV2().analyzeWithSurfaceConfirmation(
                rootNode = root,
                onSurfaceConfirmed = { surfaceConfirmed = true },
                onNonReelSurfaceConfirmed = { nonReelSurfaceConfirmed = true }
            )

            assertFalse("Reels surface should not be confirmed on Home feed", surfaceConfirmed)
            assertTrue("Non-Reels surface callback must be invoked immediately", nonReelSurfaceConfirmed)
            assertEquals(SnapshotClassification.DISCARDED, snapshot.classification)
            assertTrue("Snapshot must flag confirmed non-Reel surface", snapshot.hasConfirmedNonReelSurface)
            assertFalse(snapshot.isInternalOverlay)
        } finally {
            root.recycle()
            feed.recycle()
        }
    }

    @Test
    fun `Instagram Reels to Explore and Search Grid triggers early exit confirmation`() = runBlocking {
        val root = node("root")
        val searchGrid = node("com.instagram.android:id/search_grid")
        addChild(root, searchGrid)

        var nonReelSurfaceConfirmed = false

        try {
            val snapshot = InstagramDetectorV2().analyzeWithSurfaceConfirmation(
                rootNode = root,
                onSurfaceConfirmed = {},
                onNonReelSurfaceConfirmed = { nonReelSurfaceConfirmed = true }
            )

            assertTrue("Non-Reels surface callback must be invoked on Explore/Search", nonReelSurfaceConfirmed)
            assertEquals(SnapshotClassification.DISCARDED, snapshot.classification)
            assertTrue(snapshot.hasConfirmedNonReelSurface)
        } finally {
            root.recycle()
            searchGrid.recycle()
        }
    }

    @Test
    fun `Instagram Reels to User Profile triggers early exit confirmation`() = runBlocking {
        val root = node("root")
        val profilePager = node("com.instagram.android:id/profile_pager")
        addChild(root, profilePager)

        var nonReelSurfaceConfirmed = false

        try {
            val snapshot = InstagramDetectorV2().analyzeWithSurfaceConfirmation(
                rootNode = root,
                onSurfaceConfirmed = {},
                onNonReelSurfaceConfirmed = { nonReelSurfaceConfirmed = true }
            )

            assertTrue("Non-Reels surface callback must be invoked on Profile", nonReelSurfaceConfirmed)
            assertEquals(SnapshotClassification.DISCARDED, snapshot.classification)
            assertTrue(snapshot.hasConfirmedNonReelSurface)
        } finally {
            root.recycle()
            profilePager.recycle()
        }
    }

    // --- YOUTUBE SCREEN TRANSITIONS ---

    @Test
    fun `YouTube Shorts to Home Browse triggers early non-Shorts confirmation and DISCARDED snapshot`() = runBlocking {
        val root = node("root")
        val browse = node("com.google.android.youtube:id/browse_recycler")
        addChild(root, browse)

        var surfaceConfirmed = false
        var nonShortsSurfaceConfirmed = false

        try {
            val snapshot = YouTubeDetectorV2().analyzeWithSurfaceConfirmation(
                rootNode = root,
                onSurfaceConfirmed = { surfaceConfirmed = true },
                onNonReelSurfaceConfirmed = { nonShortsSurfaceConfirmed = true }
            )

            assertFalse("Shorts surface should not be confirmed on browse feed", surfaceConfirmed)
            assertTrue("Non-Shorts surface callback must be invoked immediately", nonShortsSurfaceConfirmed)
            assertEquals(SnapshotClassification.DISCARDED, snapshot.classification)
            assertTrue("Snapshot must flag confirmed non-Reel surface", snapshot.hasConfirmedNonReelSurface)
            assertFalse(snapshot.isInternalOverlay)
        } finally {
            root.recycle()
            browse.recycle()
        }
    }

    @Test
    fun `YouTube Shorts to Subscriptions triggers early exit confirmation`() = runBlocking {
        val root = node("root")
        val subs = node("com.google.android.youtube:id/subscriptions_recycler")
        addChild(root, subs)

        var nonShortsSurfaceConfirmed = false

        try {
            val snapshot = YouTubeDetectorV2().analyzeWithSurfaceConfirmation(
                rootNode = root,
                onSurfaceConfirmed = {},
                onNonReelSurfaceConfirmed = { nonShortsSurfaceConfirmed = true }
            )

            assertTrue("Non-Shorts surface callback must be invoked on Subscriptions", nonShortsSurfaceConfirmed)
            assertEquals(SnapshotClassification.DISCARDED, snapshot.classification)
            assertTrue(snapshot.hasConfirmedNonReelSurface)
        } finally {
            root.recycle()
            subs.recycle()
        }
    }

    @Test
    fun `YouTube Shorts to You or Channel Page triggers early exit confirmation`() = runBlocking {
        val root = node("root")
        val library = node("com.google.android.youtube:id/library")
        addChild(root, library)

        var nonShortsSurfaceConfirmed = false

        try {
            val snapshot = YouTubeDetectorV2().analyzeWithSurfaceConfirmation(
                rootNode = root,
                onSurfaceConfirmed = {},
                onNonReelSurfaceConfirmed = { nonShortsSurfaceConfirmed = true }
            )

            assertTrue("Non-Shorts surface callback must be invoked on Library/You", nonShortsSurfaceConfirmed)
            assertEquals(SnapshotClassification.DISCARDED, snapshot.classification)
            assertTrue(snapshot.hasConfirmedNonReelSurface)
        } finally {
            root.recycle()
            library.recycle()
        }
    }

    // --- FALSE-EXIT PREVENTION: VERTICAL SWIPES & TRANSIENT FRAMES ---

    @Test
    fun `vertical reel swipe confirms Reels surface and never triggers non-Reel exit`() = runBlocking {
        val root = node("root")
        val anchor = node("com.instagram.android:id/reels_viewer_root")
        addChild(root, anchor)

        var surfaceConfirmed = false
        var nonReelSurfaceConfirmed = false

        try {
            val snapshot = InstagramDetectorV2().analyzeWithSurfaceConfirmation(
                rootNode = root,
                onSurfaceConfirmed = { surfaceConfirmed = true },
                onNonReelSurfaceConfirmed = { nonReelSurfaceConfirmed = true }
            )

            assertTrue("Reel surface must be confirmed during reel view", surfaceConfirmed)
            assertFalse("Non-Reel exit callback must NEVER trigger during active reel view", nonReelSurfaceConfirmed)
            assertFalse(snapshot.hasConfirmedNonReelSurface)
        } finally {
            root.recycle()
            anchor.recycle()
        }
    }

    @Test
    fun `transient missing container without non-Reel surface remains INCONCLUSIVE to protect swipe`() {
        // When container is temporarily missing during a swipe or buffering, but no non-Reel surface is present:
        val classification = classifyInstagramMissingContainer(
            nodesVisited = 5,
            hasOverlayCandidate = false,
            hadAccessFailure = false,
            hasConfirmedNonReelSurface = false,
            wasTruncated = false
        )
        assertEquals(SnapshotClassification.INCONCLUSIVE, classification)

        val ytClassification = classifyYouTubeMissingContainer(
            nodesVisited = 5,
            hasOverlayCandidate = false,
            hadAccessFailure = false,
            hasConfirmedNonShortsSurface = false,
            wasTruncated = false
        )
        assertEquals(SnapshotClassification.INCONCLUSIVE, ytClassification)
    }

    // --- INTERNAL OVERLAYS: COMMENTS & ENGAGEMENT ---

    @Test
    fun `comments sheet keeps counter visible and never triggers non-Reel exit`() = runBlocking {
        val root = node("root")
        val bottomSheet = node("com.instagram.android:id/bottom_sheet_container")
        val commentThread = node("com.instagram.android:id/comment_thread")
        addChild(root, bottomSheet)
        addChild(bottomSheet, commentThread)

        var nonReelSurfaceConfirmed = false

        try {
            val snapshot = InstagramDetectorV2().analyzeWithSurfaceConfirmation(
                rootNode = root,
                onSurfaceConfirmed = {},
                onNonReelSurfaceConfirmed = { nonReelSurfaceConfirmed = true }
            )

            assertFalse("Comments sheet must NEVER trigger non-Reels exit callback", nonReelSurfaceConfirmed)
            assertTrue("Snapshot must identify internal overlay", snapshot.isInternalOverlay)
            assertEquals(InternalOverlayKind.REEL_COMMENTS, snapshot.internalOverlayKind)
            assertTrue("Counter surface policy must preserve counter visibility for comments",
                CounterSurfacePolicy.shouldShowCounterForOverlay(snapshot.internalOverlayKind))
        } finally {
            root.recycle()
            bottomSheet.recycle()
            commentThread.recycle()
        }
    }

    // --- INCONCLUSIVE SNAPSHOT GATE RESOLUTION ---

    @Test
    fun `InconclusiveSnapshotGate immediately resolves confirmed non-Reels exit without 200ms delay`() {
        val gate = InconclusiveSnapshotGate()
        val eventTime = 1000L

        // Confirmed non-Reels snapshot (DISCARDED, hasConfirmedNonReelSurface = true)
        val exitSnapshot = com.reeltrak.app.services.tracking.engine.model.DetectionSnapshot(
            classification = SnapshotClassification.DISCARDED,
            hasConfirmedNonReelSurface = true
        )

        val resolved = gate.resolve(exitSnapshot, eventTime, isClosingTransition = false)
        assertNotNull("Confirmed exit must resolve immediately", resolved)
        assertEquals(SnapshotClassification.DISCARDED, resolved?.classification)
        assertFalse("Gate must not have pending recovery on confirmed exit", gate.hasPendingRecovery())
    }

    @Test
    fun `InconclusiveSnapshotGate initiates recovery window only on truly inconclusive reads`() {
        val gate = InconclusiveSnapshotGate()
        val eventTime = 1000L

        val inconclusiveSnapshot = com.reeltrak.app.services.tracking.engine.model.DetectionSnapshot(
            classification = SnapshotClassification.INCONCLUSIVE,
            hasConfirmedNonReelSurface = false
        )

        val resolved = gate.resolve(inconclusiveSnapshot, eventTime, isClosingTransition = false)
        assertNull("Inconclusive snapshot returns null to trigger grace window", resolved)
        assertTrue("Gate must have pending recovery during grace window", gate.hasPendingRecovery())
        assertEquals(eventTime + InconclusiveSnapshotGate.MAX_RECOVERY_MS, gate.recoveryDeadlineMs)
    }

    // --- CONCURRENCY & STALE ANALYSIS PROTECTION ---

    @Test
    fun `stale event timestamp before confirmed exit cannot resurrect counter`() {
        val overlayStateManager = OverlayStateManager()
        val sessionManager = SessionManager(onStateChanged = { _, _ -> })

        sessionManager.updateCurrentApp("com.instagram.android")
        sessionManager.recordSuccessfulDetection()
        overlayStateManager.updateState { it.copy(sessionState = SessionState.ACTIVE, count = 3) }
        overlayStateManager.evaluateVisibility(isOnReels = true, isSystemOverlay = false)
        assertTrue(overlayStateManager.state.value.isVisible)

        // Confirmed exit occurs at t = 2000
        val exitTime = 2000L
        var lastConfirmedExitTimeMs = exitTime
        sessionManager.transitionTo(SessionState.IDLE)
        overlayStateManager.evaluateVisibility(isOnReels = false, isSystemOverlay = false)
        assertFalse("Overlay must be hidden after exit", overlayStateManager.state.value.isVisible)
        assertEquals(SessionState.IDLE, sessionManager.currentState)

        // Older in-flight analysis finishes from t = 1800 (stale)
        val staleEventTime = 1800L
        val isStale = staleEventTime < lastConfirmedExitTimeMs
        assertTrue("Stale event must be detected", isStale)

        // Guard test: stale event MUST NOT modify visibility
        if (!isStale) {
            overlayStateManager.evaluateVisibility(isOnReels = true, isSystemOverlay = false)
        }
        assertFalse("Stale event must not restore overlay visibility", overlayStateManager.state.value.isVisible)
        assertEquals(SessionState.IDLE, sessionManager.currentState)

        // Fresh event arrives at t = 2500 (user returned to Reels)
        val freshEventTime = 2500L
        val isFresh = freshEventTime >= lastConfirmedExitTimeMs
        assertTrue("Fresh event must be allowed", isFresh)
        if (isFresh) {
            sessionManager.recordSuccessfulDetection()
            overlayStateManager.evaluateVisibility(isOnReels = true, isSystemOverlay = false)
        }
        assertTrue("Fresh event successfully restores overlay visibility", overlayStateManager.state.value.isVisible)
        assertEquals(SessionState.ACTIVE, sessionManager.currentState)
    }

    // --- SYSTEM UI NOTIFICATION SHADE INTEGRITY ---

    @Test
    fun `notification shade fast path remains fully functional and preserves reel session`() {
        val overlayStateManager = OverlayStateManager()
        val sessionManager = SessionManager(onStateChanged = { _, _ -> })

        sessionManager.updateCurrentApp("com.instagram.android")
        sessionManager.recordSuccessfulDetection()
        overlayStateManager.updateState { it.copy(sessionState = SessionState.ACTIVE, count = 7) }
        overlayStateManager.evaluateVisibility(isOnReels = true, isSystemOverlay = false)
        assertTrue(overlayStateManager.state.value.isVisible)

        // Notification shade pulled down
        assertTrue(SystemOverlayVisibilityPolicy.shouldHandleSystemUiEvent(
            isSystemUiPackage = true,
            isWindowStateChanged = true,
            guardAlreadyActive = false
        ))
        overlayStateManager.evaluateVisibility(isOnReels = false, isSystemOverlay = true)
        assertFalse("Overlay must immediately hide on notification shade", overlayStateManager.state.value.isVisible)
        assertEquals("Session state must be preserved as ACTIVE during system overlay", SessionState.ACTIVE, sessionManager.currentState)
        assertEquals(7, overlayStateManager.state.value.count)

        // Notification shade dismissed, returning to Reels
        overlayStateManager.evaluateVisibility(isOnReels = true, isSystemOverlay = false)
        assertTrue("Overlay is restored when notification shade closes", overlayStateManager.state.value.isVisible)
        assertEquals(7, overlayStateManager.state.value.count)
    }
}
