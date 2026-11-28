package com.reeltrak.app.services.tracking.engine.detector

import android.graphics.Rect
import android.view.accessibility.AccessibilityNodeInfo
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadow.api.Shadow
import org.robolectric.shadows.ShadowAccessibilityNodeInfo

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SurfaceConfirmationRegressionTest {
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

    @Test
    fun `Instagram anchor confirms visible surface before metadata remains pending`() = runBlocking {
        val root = node("root")
        val anchor = node("com.instagram.android:id/reels_viewer_root")
        addChild(root, anchor)
        var surfaceConfirmed = false

        try {
            val snapshot = InstagramDetectorV2().analyzeWithSurfaceConfirmation(
                rootNode = root,
                onSurfaceConfirmed = {
                    surfaceConfirmed = true
                }
            )

            assertTrue("The anchored surface is reported before metadata extraction completes", surfaceConfirmed)
            assertEquals(com.reeltrak.app.services.tracking.engine.model.SnapshotClassification.PENDING, snapshot.classification)
            assertTrue("No creator metadata means the existing commit criteria still reject this snapshot", snapshot.fingerprint.primaryIdentifier.isBlank())
        } finally {
            root.recycle()
            anchor.recycle()
        }
    }

    @Test
    fun `YouTube anchor confirms visible surface before metadata remains pending`() = runBlocking {
        val root = node("root")
        val recycler = node("com.google.android.youtube:id/reel_recycler")
        val activeShort = node("com.google.android.youtube:id/shorts_item")
        addChild(root, recycler)
        addChild(recycler, activeShort)
        var surfaceConfirmed = false

        try {
            val snapshot = YouTubeDetectorV2().analyzeWithSurfaceConfirmation(
                rootNode = root,
                onSurfaceConfirmed = {
                    surfaceConfirmed = true
                }
            )

            assertTrue("The anchored surface is reported before metadata extraction completes", surfaceConfirmed)
            assertEquals(com.reeltrak.app.services.tracking.engine.model.SnapshotClassification.PENDING, snapshot.classification)
            assertTrue("No creator metadata means the existing commit criteria still reject this snapshot", snapshot.fingerprint.primaryIdentifier.isBlank())
        } finally {
            root.recycle()
            recycler.recycle()
            activeShort.recycle()
        }
    }
}
