package com.reeltrak.app.core.update

import android.app.Activity
import com.google.android.play.core.install.model.UpdateAvailability

/**
 * Pure update-policy decisions (F-012), kept free of Play Core objects so they
 * can be unit tested directly.
 *
 * Policy:
 * - Only a Play update whose `updatePriority()` is >= [MANDATORY_UPDATE_PRIORITY]
 *   (and allows IMMEDIATE) is mandatory and locks the app.
 * - Any other available update is [AppUpdateStatus.UPDATE_AVAILABLE]: the app
 *   stays usable, reel counting continues, and the overlay shows "UPDATE".
 * - Cancelling or failing a non-mandatory flow never locks the app.
 * - Reel counting is never gated on update state (see ReelTrackerService).
 */
object AppUpdatePolicy {

    /** Play Console in-app update priority (0..5) at or above which an update is mandatory. */
    const val MANDATORY_UPDATE_PRIORITY = 4

    fun isMandatory(updatePriority: Int, isImmediateAllowed: Boolean): Boolean =
        isImmediateAllowed && updatePriority >= MANDATORY_UPDATE_PRIORITY

    /** States in which the full-app [com.reeltrak.app.features.update.ui.MandatoryUpdateScreen] is shown. */
    fun isAppLocked(status: AppUpdateStatus): Boolean =
        status == AppUpdateStatus.UPDATE_REQUIRED ||
            status == AppUpdateStatus.UPDATE_FAILED ||
            status == AppUpdateStatus.UPDATE_IN_PROGRESS

    /** Any pending update (mandatory or not): drives the floating counter "UPDATE" label. */
    fun isUpdatePending(status: AppUpdateStatus): Boolean =
        status != AppUpdateStatus.UPDATE_NOT_REQUIRED

    /**
     * Maps a Google Play update check to the app status.
     *
     * @param availability Play `UpdateAvailability` value
     * @param current the status before this check (a mandatory lock persists until
     *   Play confirms there is no update)
     */
    fun resolveStatus(
        availability: Int,
        isImmediateAllowed: Boolean,
        updatePriority: Int,
        current: AppUpdateStatus
    ): AppUpdateStatus {
        val mandatory = isMandatory(updatePriority, isImmediateAllowed)
        return when (availability) {
            UpdateAvailability.UPDATE_NOT_AVAILABLE -> AppUpdateStatus.UPDATE_NOT_REQUIRED
            UpdateAvailability.DEVELOPER_TRIGGERED_UPDATE_IN_PROGRESS ->
                if (mandatory || isAppLocked(current)) AppUpdateStatus.UPDATE_IN_PROGRESS
                else AppUpdateStatus.UPDATE_AVAILABLE
            UpdateAvailability.UPDATE_AVAILABLE ->
                when {
                    mandatory -> AppUpdateStatus.UPDATE_REQUIRED
                    // A mandatory lock already in force is never downgraded by a later check.
                    isAppLocked(current) -> current
                    else -> AppUpdateStatus.UPDATE_AVAILABLE
                }
            else -> // UNKNOWN: keep a mandatory lock, otherwise do not invent an update.
                if (isAppLocked(current)) current else AppUpdateStatus.UPDATE_NOT_REQUIRED
        }
    }

    /**
     * Status after the Play update flow returns.
     * A mandatory flow that is cancelled or fails stays locked ([AppUpdateStatus.UPDATE_FAILED]);
     * a non-mandatory flow returns to the unlocked [AppUpdateStatus.UPDATE_AVAILABLE].
     */
    fun statusAfterFlowResult(resultCode: Int, flowWasMandatory: Boolean): AppUpdateStatus = when {
        resultCode == Activity.RESULT_OK ->
            if (flowWasMandatory) AppUpdateStatus.UPDATE_IN_PROGRESS else AppUpdateStatus.UPDATE_AVAILABLE
        flowWasMandatory -> AppUpdateStatus.UPDATE_FAILED
        else -> AppUpdateStatus.UPDATE_AVAILABLE
    }
}
