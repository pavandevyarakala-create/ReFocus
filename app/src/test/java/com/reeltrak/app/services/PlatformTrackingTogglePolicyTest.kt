package com.reeltrak.app.services

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlatformTrackingTogglePolicyTest {
    private val isSystemOverlay: (String?) -> Boolean = { it == "com.android.systemui" || it == "android" }

    @Test
    fun `enabled tracked foreground requests fresh analysis`() {
        assertEquals(
            EnableRootAction.ANALYZE,
            PlatformTrackingTogglePolicy.decideEnableRootAction(
                isEnabled = true,
                targetPackage = "com.instagram.android",
                rootPackage = "com.instagram.android",
                isSystemOverlay = isSystemOverlay
            )
        )
    }

    @Test
    fun `settings foreground waits for tracked return without analyzing a background app`() {
        for (settingsPackage in listOf("com.reeltrak.app", "com.android.settings")) {
            assertEquals(
                EnableRootAction.WAIT_FOR_TRACKED_RETURN,
                PlatformTrackingTogglePolicy.decideEnableRootAction(
                    isEnabled = true,
                    targetPackage = "com.instagram.android",
                    rootPackage = settingsPackage,
                    isSystemOverlay = isSystemOverlay
                )
            )
        }
    }

    @Test
    fun `null and system roots receive only bounded retries`() {
        for (rootPackage in listOf(null, "com.android.systemui")) {
            assertEquals(
                EnableRootAction.RETRY_ROOT,
                PlatformTrackingTogglePolicy.decideEnableRootAction(
                    isEnabled = true,
                    targetPackage = "com.google.android.youtube",
                    rootPackage = rootPackage,
                    isSystemOverlay = isSystemOverlay
                )
            )
        }
    }

    @Test
    fun `disabled state aborts enable analysis and invalidates delayed disable after rapid on`() {
        assertEquals(
            EnableRootAction.ABORT_DISABLED,
            PlatformTrackingTogglePolicy.decideEnableRootAction(
                isEnabled = false,
                targetPackage = "com.instagram.android",
                rootPackage = "com.instagram.android",
                isSystemOverlay = isSystemOverlay
            )
        )
        assertTrue(PlatformTrackingTogglePolicy.shouldApplyDisable(isCurrentlyEnabled = false))
        assertFalse(PlatformTrackingTogglePolicy.shouldApplyDisable(isCurrentlyEnabled = true))
    }
}
