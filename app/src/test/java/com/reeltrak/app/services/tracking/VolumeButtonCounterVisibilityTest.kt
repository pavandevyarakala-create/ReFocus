package com.reeltrak.app.services.tracking

import android.view.accessibility.AccessibilityEvent
import com.reeltrak.app.services.SystemOverlayVisibilityPolicy
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class VolumeButtonCounterVisibilityTest {

    @Test
    fun isVolumeOverlayIdentifiesVolumeControlKeywords() {
        val volumePackages = listOf("com.android.systemui", "android", "com.samsung.android.systemui", "com.motorola.systemui")
        val volumeClasses = listOf("android.widget.SeekBar", "com.android.systemui.volume.VolumeDialogImpl", "VolumePanel", "VolumeSeekBar")
        val volumeViewIds = listOf("com.android.systemui:id/volume_dialog", "volume_row", "sec_volume_slider", "miui_volume_panel")

        for (pkg in volumePackages) {
            for (cls in volumeClasses) {
                for (id in volumeViewIds) {
                    assertTrue(
                        "Should identify volume overlay for pkg=$pkg, cls=$cls, id=$id",
                        SystemOverlayVisibilityPolicy.isVolumeOverlay(
                            packageName = pkg,
                            className = cls,
                            viewIdResourceName = id
                        )
                    )
                }
            }
        }
    }

    @Test
    fun volumeButtonAccessibilityEventDoesNotTriggerSystemUiHide() {
        val volumeEvent = AccessibilityEvent.obtain(AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED).apply {
            packageName = "com.android.systemui"
            className = "com.android.systemui.volume.VolumeDialogImpl"
        }

        val isVolume = SystemOverlayVisibilityPolicy.isVolumeEvent(volumeEvent)
        assertTrue("Event must be identified as volume event", isVolume)

        val shouldHandleAsHidingOverlay = SystemOverlayVisibilityPolicy.shouldHandleSystemUiEvent(
            isSystemUiPackage = true,
            isWindowStateChanged = true,
            guardAlreadyActive = false,
            isVolumeEvent = isVolume
        )

        assertFalse("Volume button events must NOT trigger System UI overlay hiding", shouldHandleAsHidingOverlay)
    }

    @Test
    fun volumeOverlayDoesNotHideActiveRoot() {
        val shouldHideNormalSystemUi = SystemOverlayVisibilityPolicy.shouldHideForActiveRoot(
            activeRootPackage = "com.android.systemui",
            isSystemOverlayPackage = { it == "com.android.systemui" },
            isVolumeOverlay = false
        )
        assertTrue("Normal System UI (shade) must hide counter", shouldHideNormalSystemUi)

        val shouldHideVolumeOverlay = SystemOverlayVisibilityPolicy.shouldHideForActiveRoot(
            activeRootPackage = "com.android.systemui",
            isSystemOverlayPackage = { it == "com.android.systemui" },
            isVolumeOverlay = true
        )
        assertFalse("Volume Overlay must NOT hide counter", shouldHideVolumeOverlay)
    }

    @Test
    fun repeatedVolumePressesKeepCounterVisible() {
        for (pressCount in 1..20) {
            val event = AccessibilityEvent.obtain(AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED).apply {
                packageName = "com.android.systemui"
                className = "android.widget.SeekBar"
                contentDescription = "Media Volume"
            }

            val isVolume = SystemOverlayVisibilityPolicy.isVolumeEvent(event)
            assertTrue("Press $pressCount: Must be identified as volume event", isVolume)

            val shouldHide = SystemOverlayVisibilityPolicy.shouldHandleSystemUiEvent(
                isSystemUiPackage = true,
                isWindowStateChanged = false,
                guardAlreadyActive = false,
                isVolumeEvent = isVolume
            )
            assertFalse("Press $pressCount: Counter must remain visible during volume press", shouldHide)
        }
    }

    @Test
    fun fullScreenNotificationShadeHidesCounterWhileVolumeOverlayDoesNot() {
        // 1. Volume Overlay event
        val volumeEvent = AccessibilityEvent.obtain(AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED).apply {
            packageName = "com.android.systemui"
            className = "com.android.systemui.volume.VolumeDialogImpl"
        }
        val isVol = SystemOverlayVisibilityPolicy.isVolumeEvent(volumeEvent)
        assertFalse(
            "Volume Overlay must NOT trigger system UI hide",
            SystemOverlayVisibilityPolicy.shouldHandleSystemUiEvent(true, true, false, isVolumeEvent = isVol)
        )

        // 2. Notification Shade event (non-volume System UI)
        val shadeEvent = AccessibilityEvent.obtain(AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED).apply {
            packageName = "com.android.systemui"
            className = "com.android.systemui.statusbar.phone.NotificationPanelView"
        }
        val isShadeVol = SystemOverlayVisibilityPolicy.isVolumeEvent(shadeEvent)
        assertTrue(
            "Notification Shade MUST trigger system UI hide",
            SystemOverlayVisibilityPolicy.shouldHandleSystemUiEvent(true, true, false, isVolumeEvent = isShadeVol)
        )
    }
}
