package com.reeltrak.app.core.permission

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PermissionSetupManagerTest {

    @Test
    fun `android 13 plus requires notifications in addition to overlay and accessibility`() {
        assertFalse(
            PermissionSetupManager.areCoreRequirementsSatisfied(
                overlayState = PermissionState.GRANTED,
                accessibilityState = PermissionState.GRANTED,
                notificationState = PermissionState.NOT_GRANTED
            )
        )

        assertTrue(
            PermissionSetupManager.areCoreRequirementsSatisfied(
                overlayState = PermissionState.GRANTED,
                accessibilityState = PermissionState.GRANTED,
                notificationState = PermissionState.GRANTED
            )
        )
    }

    @Test
    fun `below android 13 treats NOT_APPLICABLE notifications as satisfied`() {
        assertTrue(
            PermissionSetupManager.areCoreRequirementsSatisfied(
                overlayState = PermissionState.GRANTED,
                accessibilityState = PermissionState.GRANTED,
                notificationState = PermissionState.NOT_APPLICABLE
            )
        )
    }

    @Test
    fun `missing overlay or accessibility fails even when notifications are granted`() {
        assertFalse(
            PermissionSetupManager.areCoreRequirementsSatisfied(
                overlayState = PermissionState.NOT_GRANTED,
                accessibilityState = PermissionState.GRANTED,
                notificationState = PermissionState.GRANTED
            )
        )

        assertFalse(
            PermissionSetupManager.areCoreRequirementsSatisfied(
                overlayState = PermissionState.GRANTED,
                accessibilityState = PermissionState.NOT_GRANTED,
                notificationState = PermissionState.GRANTED
            )
        )
    }
}
