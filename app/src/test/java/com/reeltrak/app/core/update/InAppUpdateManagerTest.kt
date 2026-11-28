package com.reeltrak.app.core.update

import android.app.Activity
import com.google.android.play.core.install.model.ActivityResult
import com.google.android.play.core.install.model.UpdateAvailability
import com.reeltrak.app.services.overlay.OverlayState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class InAppUpdateManagerTest {

    @Test
    fun testAppUpdateStatus_enumContainsAllRequiredStates() {
        val states = AppUpdateStatus.values().map { it.name }
        assertTrue(states.contains("UPDATE_NOT_REQUIRED"))
        assertTrue(states.contains("UPDATE_AVAILABLE"))
        assertTrue(states.contains("UPDATE_REQUIRED"))
        assertTrue(states.contains("UPDATE_IN_PROGRESS"))
        assertTrue(states.contains("UPDATE_FAILED"))
    }

    @Test
    fun testOverlayState_isUpdateAvailableDefaultsToFalse() {
        val defaultState = OverlayState()
        assertFalse("OverlayState.isUpdateAvailable must default to false", defaultState.isUpdateAvailable)

        val updatedState = defaultState.copy(isUpdateAvailable = true)
        assertTrue("OverlayState.isUpdateAvailable can be updated to true", updatedState.isUpdateAvailable)
    }

    // --- F-012: priority-gated mandatory updates ------------------------------

    @Test
    fun `normal-priority available update does not lock the app`() {
        for (priority in 0..3) {
            val status = AppUpdatePolicy.resolveStatus(
                availability = UpdateAvailability.UPDATE_AVAILABLE,
                isImmediateAllowed = true,
                updatePriority = priority,
                current = AppUpdateStatus.UPDATE_NOT_REQUIRED
            )
            assertEquals("priority $priority must be optional", AppUpdateStatus.UPDATE_AVAILABLE, status)
            assertFalse("priority $priority must not lock the app", AppUpdatePolicy.isAppLocked(status))
            assertTrue("priority $priority must still be shown as pending", AppUpdatePolicy.isUpdatePending(status))
        }
    }

    @Test
    fun `high-priority update (updatePriority at least 4) triggers the mandatory flow`() {
        for (priority in 4..5) {
            val status = AppUpdatePolicy.resolveStatus(
                availability = UpdateAvailability.UPDATE_AVAILABLE,
                isImmediateAllowed = true,
                updatePriority = priority,
                current = AppUpdateStatus.UPDATE_NOT_REQUIRED
            )
            assertEquals(AppUpdateStatus.UPDATE_REQUIRED, status)
            assertTrue("priority $priority must lock the app", AppUpdatePolicy.isAppLocked(status))
        }
        assertEquals(4, AppUpdatePolicy.MANDATORY_UPDATE_PRIORITY)
    }

    @Test
    fun `high-priority update without IMMEDIATE support is not forced`() {
        val status = AppUpdatePolicy.resolveStatus(
            availability = UpdateAvailability.UPDATE_AVAILABLE,
            isImmediateAllowed = false,
            updatePriority = 5,
            current = AppUpdateStatus.UPDATE_NOT_REQUIRED
        )
        assertEquals(AppUpdateStatus.UPDATE_AVAILABLE, status)
        assertFalse(AppUpdatePolicy.isAppLocked(status))
    }

    @Test
    fun `existing mandatory lock is kept until Play reports no update`() {
        val stillLocked = AppUpdatePolicy.resolveStatus(
            UpdateAvailability.UPDATE_AVAILABLE, true, 0, AppUpdateStatus.UPDATE_FAILED
        )
        assertTrue(AppUpdatePolicy.isAppLocked(stillLocked))

        val unknownKeepsLock = AppUpdatePolicy.resolveStatus(
            UpdateAvailability.UNKNOWN, true, 0, AppUpdateStatus.UPDATE_REQUIRED
        )
        assertEquals(AppUpdateStatus.UPDATE_REQUIRED, unknownKeepsLock)

        val cleared = AppUpdatePolicy.resolveStatus(
            UpdateAvailability.UPDATE_NOT_AVAILABLE, true, 5, AppUpdateStatus.UPDATE_FAILED
        )
        assertEquals(AppUpdateStatus.UPDATE_NOT_REQUIRED, cleared)
        assertFalse(AppUpdatePolicy.isUpdatePending(cleared))
    }

    @Test
    fun `in-progress developer-triggered update locks only when mandatory`() {
        assertEquals(
            AppUpdateStatus.UPDATE_IN_PROGRESS,
            AppUpdatePolicy.resolveStatus(UpdateAvailability.DEVELOPER_TRIGGERED_UPDATE_IN_PROGRESS, true, 4, AppUpdateStatus.UPDATE_NOT_REQUIRED)
        )
        assertEquals(
            AppUpdateStatus.UPDATE_AVAILABLE,
            AppUpdatePolicy.resolveStatus(UpdateAvailability.DEVELOPER_TRIGGERED_UPDATE_IN_PROGRESS, true, 1, AppUpdateStatus.UPDATE_AVAILABLE)
        )
    }

    @Test
    fun `unknown availability does not invent an update`() {
        assertEquals(
            AppUpdateStatus.UPDATE_NOT_REQUIRED,
            AppUpdatePolicy.resolveStatus(UpdateAvailability.UNKNOWN, true, 5, AppUpdateStatus.UPDATE_NOT_REQUIRED)
        )
    }

    @Test
    fun testLockState_enforcedOnlyOnMandatoryStates() {
        assertFalse("UPDATE_NOT_REQUIRED must not lock the app", AppUpdatePolicy.isAppLocked(AppUpdateStatus.UPDATE_NOT_REQUIRED))
        assertFalse("UPDATE_AVAILABLE must not lock the app", AppUpdatePolicy.isAppLocked(AppUpdateStatus.UPDATE_AVAILABLE))
        assertTrue("UPDATE_REQUIRED must lock the app", AppUpdatePolicy.isAppLocked(AppUpdateStatus.UPDATE_REQUIRED))
        assertTrue("UPDATE_IN_PROGRESS must lock the app", AppUpdatePolicy.isAppLocked(AppUpdateStatus.UPDATE_IN_PROGRESS))
        assertTrue("UPDATE_FAILED must lock the app", AppUpdatePolicy.isAppLocked(AppUpdateStatus.UPDATE_FAILED))
    }

    @Test
    fun `cancelling or failing a mandatory update keeps the app locked`() {
        for (code in listOf(Activity.RESULT_CANCELED, ActivityResult.RESULT_IN_APP_UPDATE_FAILED, 999)) {
            val status = AppUpdatePolicy.statusAfterFlowResult(code, flowWasMandatory = true)
            assertEquals(AppUpdateStatus.UPDATE_FAILED, status)
            assertTrue(AppUpdatePolicy.isAppLocked(status))
        }
    }

    @Test
    fun `cancelling or failing a non-mandatory update leaves the app unlocked`() {
        for (code in listOf(Activity.RESULT_CANCELED, ActivityResult.RESULT_IN_APP_UPDATE_FAILED, 999, Activity.RESULT_OK)) {
            val status = AppUpdatePolicy.statusAfterFlowResult(code, flowWasMandatory = false)
            assertEquals(AppUpdateStatus.UPDATE_AVAILABLE, status)
            assertFalse("resultCode $code must not lock the app", AppUpdatePolicy.isAppLocked(status))
        }
    }

    @Test
    fun testUpdateCheckCooldownLogic() {
        val cooldownMs = 15 * 60 * 1000L
        fun shouldSkipCheck(
            lastCheckMs: Long,
            nowMs: Long,
            currentStatus: AppUpdateStatus,
            force: Boolean
        ): Boolean {
            if (force) return false
            if (currentStatus == AppUpdateStatus.UPDATE_REQUIRED || currentStatus == AppUpdateStatus.UPDATE_IN_PROGRESS) return false
            return lastCheckMs > 0L && (nowMs - lastCheckMs) < cooldownMs
        }

        assertFalse(shouldSkipCheck(0L, 1000L, AppUpdateStatus.UPDATE_NOT_REQUIRED, false))
        assertTrue(shouldSkipCheck(1000L, 5000L, AppUpdateStatus.UPDATE_NOT_REQUIRED, false))
        assertFalse(shouldSkipCheck(1000L, 1000L + cooldownMs + 1L, AppUpdateStatus.UPDATE_NOT_REQUIRED, false))
        assertFalse(shouldSkipCheck(1000L, 5000L, AppUpdateStatus.UPDATE_NOT_REQUIRED, true))
        assertFalse(shouldSkipCheck(1000L, 5000L, AppUpdateStatus.UPDATE_REQUIRED, false))
        assertFalse(shouldSkipCheck(1000L, 5000L, AppUpdateStatus.UPDATE_IN_PROGRESS, false))
    }
}
