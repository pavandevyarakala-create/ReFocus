package com.reeltrak.app.core.update

import android.app.Activity
import android.content.Context
import android.util.Log
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.IntentSenderRequest
import com.google.android.play.core.appupdate.AppUpdateInfo
import com.google.android.play.core.appupdate.AppUpdateManager
import com.google.android.play.core.appupdate.AppUpdateManagerFactory
import com.google.android.play.core.appupdate.AppUpdateOptions
import com.google.android.play.core.install.model.ActivityResult
import com.google.android.play.core.install.model.AppUpdateType
import com.google.android.play.core.install.model.UpdateAvailability
import com.google.android.play.core.ktx.requestAppUpdateInfo
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Centralized manager for Google Play In-App Updates API.
 *
 * Requirements enforced:
 * - Google Play is the sole source of truth for version detection (NO Firebase/Remote Config).
 * - F-012: only updates with Play `updatePriority() >= 4` are mandatory (see [AppUpdatePolicy]).
 *   Normal updates are UPDATE_AVAILABLE: the app stays usable and counting continues.
 * - A mandatory lock (UPDATE_REQUIRED / UPDATE_FAILED) cannot be bypassed by cancellation or
 *   failure; cancelling a non-mandatory flow leaves the app unlocked.
 * - Resumes DEVELOPER_TRIGGERED_UPDATE_IN_PROGRESS upon onResume / foreground transition.
 * - Safe handling of sideloaded / debug development builds without false crashes.
 */
@Singleton
class InAppUpdateManager @Inject constructor(
    @ApplicationContext private val context: Context
) {
    companion object {
        private const val TAG = "InAppUpdateManager"
        private const val UPDATE_CHECK_COOLDOWN_MS = 15 * 60 * 1000L // 15 minutes cooldown
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val appUpdateManager: AppUpdateManager = AppUpdateManagerFactory.create(context)

    private val _updateStatus = MutableStateFlow(AppUpdateStatus.UPDATE_NOT_REQUIRED)
    val updateStatus: StateFlow<AppUpdateStatus> = _updateStatus.asStateFlow()

    /** True only for a mandatory (priority >= 4) update: the full-app lock. (F-012) */
    val isUpdateRequired: StateFlow<Boolean> = _updateStatus
        .map { AppUpdatePolicy.isAppLocked(it) }
        .stateIn(scope, SharingStarted.Eagerly, false)

    /** True for any pending update, mandatory or not: drives the overlay "UPDATE" label. */
    val isUpdateAvailable: StateFlow<Boolean> = _updateStatus
        .map { AppUpdatePolicy.isUpdatePending(it) }
        .stateIn(scope, SharingStarted.Eagerly, false)

    /** Whether the most recently launched Play update flow was for a mandatory update. */
    @Volatile
    private var activeFlowMandatory: Boolean = false

    val currentInstalledVersionCode: Long = try {
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
            context.packageManager.getPackageInfo(context.packageName, 0).longVersionCode
        } else {
            @Suppress("DEPRECATION")
            context.packageManager.getPackageInfo(context.packageName, 0).versionCode.toLong()
        }
    } catch (e: Exception) {
        1L
    }

    private var cachedAppUpdateInfo: AppUpdateInfo? = null
    @Volatile
    private var lastUpdateCheckTimestampMs: Long = 0L

    private val updateCheckMutex = Mutex()

    /**
     * Checks Google Play for pending immediate updates.
     * Google Play is the sole authority for update availability.
     * Enforces single-flight concurrency via [updateCheckMutex] and throttles
     * checks by [UPDATE_CHECK_COOLDOWN_MS] unless [force] is true.
     */
    suspend fun checkForUpdate(force: Boolean = false): AppUpdateStatus = withContext(Dispatchers.IO) {
        updateCheckMutex.withLock {
            val currentElapsed = android.os.SystemClock.elapsedRealtime()
            val currentStatus = _updateStatus.value
            if (!force &&
                currentStatus != AppUpdateStatus.UPDATE_REQUIRED &&
                currentStatus != AppUpdateStatus.UPDATE_IN_PROGRESS &&
                lastUpdateCheckTimestampMs > 0L &&
                (currentElapsed - lastUpdateCheckTimestampMs) < UPDATE_CHECK_COOLDOWN_MS
            ) {
                Log.d(TAG, "Skipping Google Play update check (cooldown active: ${currentElapsed - lastUpdateCheckTimestampMs}ms < ${UPDATE_CHECK_COOLDOWN_MS}ms)")
                return@withContext currentStatus
            }

            try {
                Log.d(TAG, "Requesting AppUpdateInfo from Google Play (installed versionCode: $currentInstalledVersionCode)...")
                val info = appUpdateManager.requestAppUpdateInfo()
                lastUpdateCheckTimestampMs = android.os.SystemClock.elapsedRealtime()
                cachedAppUpdateInfo = info

                val availability = info.updateAvailability()
                val isImmediateAllowed = info.isUpdateTypeAllowed(AppUpdateType.IMMEDIATE)
                val priority = info.updatePriority()

                Log.d(TAG, "Play updateAvailability: $availability, isImmediateAllowed: $isImmediateAllowed, updatePriority: $priority, availableVersionCode: ${info.availableVersionCode()}, installedVersionCode: $currentInstalledVersionCode")

                // F-012: only updatePriority >= 4 locks the app; other updates are non-blocking.
                _updateStatus.value = AppUpdatePolicy.resolveStatus(
                    availability = availability,
                    isImmediateAllowed = isImmediateAllowed,
                    updatePriority = priority,
                    current = _updateStatus.value
                )
            } catch (e: Exception) {
                Log.w(TAG, "Failed to query Google Play AppUpdateInfo: ${e.message}")
                // Development / debug safety:
                // Sideloaded or local debug builds may throw InstallException (e.g., app not owned or store unavailable).
                // Do NOT lock the app permanently on initial check if Google Play cannot provide update info.
                // If already locked in UPDATE_REQUIRED / UPDATE_FAILED, remain locked.
            }
            _updateStatus.value
        }
    }

    /**
     * Starts the official Google Play Immediate Update flow using ActivityResultLauncher.
     */
    fun startImmediateUpdate(
        activity: Activity,
        launcher: ActivityResultLauncher<IntentSenderRequest>
    ): Boolean {
        val info = cachedAppUpdateInfo
        if (info == null) {
            Log.w(TAG, "Cannot start update: cachedAppUpdateInfo is null. Refreshing...")
            scope.launch {
                checkForUpdate(force = true)
                val refreshed = cachedAppUpdateInfo
                if (refreshed != null && refreshed.isUpdateTypeAllowed(AppUpdateType.IMMEDIATE)) {
                    val mandatory = isMandatory(refreshed)
                    val options = AppUpdateOptions.newBuilder(AppUpdateType.IMMEDIATE).build()
                    try {
                        activeFlowMandatory = mandatory
                        appUpdateManager.startUpdateFlowForResult(refreshed, launcher, options)
                        if (mandatory) _updateStatus.value = AppUpdateStatus.UPDATE_IN_PROGRESS
                    } catch (e: Exception) {
                        Log.e(TAG, "Error starting immediate update after refresh: ${e.message}", e)
                        _updateStatus.value = AppUpdatePolicy.statusAfterFlowResult(ActivityResult.RESULT_IN_APP_UPDATE_FAILED, mandatory)
                    }
                } else if (AppUpdatePolicy.isAppLocked(_updateStatus.value)) {
                    // Mandatory lock stays in force when the flow cannot be started.
                    _updateStatus.value = AppUpdateStatus.UPDATE_FAILED
                }
            }
            return false
        }

        val mandatory = isMandatory(info)
        return try {
            val options = AppUpdateOptions.newBuilder(AppUpdateType.IMMEDIATE).build()
            activeFlowMandatory = mandatory
            val launched = appUpdateManager.startUpdateFlowForResult(info, launcher, options)
            // Only a mandatory flow locks the app while in progress (F-012).
            if (mandatory) _updateStatus.value = AppUpdateStatus.UPDATE_IN_PROGRESS
            Log.d(TAG, "startUpdateFlowForResult result: $launched (mandatory=$mandatory)")
            launched
        } catch (e: Exception) {
            Log.e(TAG, "Error starting immediate update: ${e.message}", e)
            _updateStatus.value = AppUpdatePolicy.statusAfterFlowResult(ActivityResult.RESULT_IN_APP_UPDATE_FAILED, mandatory)
            false
        }
    }

    private fun isMandatory(info: AppUpdateInfo): Boolean =
        AppUpdatePolicy.isMandatory(info.updatePriority(), info.isUpdateTypeAllowed(AppUpdateType.IMMEDIATE)) ||
            AppUpdatePolicy.isAppLocked(_updateStatus.value)

    /**
     * Handles Activity Result from the Google Play In-App Update flow.
     */
    fun handleActivityResult(resultCode: Int) {
        val mandatory = activeFlowMandatory
        Log.d(TAG, "handleActivityResult with resultCode: $resultCode (mandatory=$mandatory)")
        if (resultCode == Activity.RESULT_OK) {
            Log.i(TAG, "Update flow finished with RESULT_OK. Play Store will restart the application.")
        } else if (mandatory) {
            Log.w(TAG, "Mandatory update flow not completed (resultCode=$resultCode). Keeping update lock.")
        } else {
            Log.i(TAG, "Optional update flow not completed (resultCode=$resultCode). App stays unlocked.")
        }
        // F-012: only a mandatory flow stays locked after cancel/failure.
        _updateStatus.value = AppUpdatePolicy.statusAfterFlowResult(resultCode, mandatory)
    }

    /**
     * Resumes an in-progress immediate update if the user returns to the app while an update is pending.
     */
    fun resumeImmediateUpdateIfInProgress(
        activity: Activity,
        launcher: ActivityResultLauncher<IntentSenderRequest>
    ) {
        scope.launch {
            updateCheckMutex.withLock {
                val currentElapsed = android.os.SystemClock.elapsedRealtime()
                val currentStatus = _updateStatus.value
                if (currentStatus == AppUpdateStatus.UPDATE_NOT_REQUIRED &&
                    lastUpdateCheckTimestampMs > 0L &&
                    (currentElapsed - lastUpdateCheckTimestampMs) < UPDATE_CHECK_COOLDOWN_MS
                ) {
                    return@withLock
                }
                try {
                    val info = appUpdateManager.requestAppUpdateInfo()
                    lastUpdateCheckTimestampMs = android.os.SystemClock.elapsedRealtime()
                    cachedAppUpdateInfo = info
                    val resolved = AppUpdatePolicy.resolveStatus(
                        availability = info.updateAvailability(),
                        isImmediateAllowed = info.isUpdateTypeAllowed(AppUpdateType.IMMEDIATE),
                        updatePriority = info.updatePriority(),
                        current = _updateStatus.value
                    )
                    _updateStatus.value = resolved
                    if (info.updateAvailability() == UpdateAvailability.DEVELOPER_TRIGGERED_UPDATE_IN_PROGRESS) {
                        // Play requires an in-progress IMMEDIATE flow to be resumed; it only
                        // locks the app if it is mandatory (resolved == UPDATE_IN_PROGRESS).
                        Log.i(TAG, "DEVELOPER_TRIGGERED_UPDATE_IN_PROGRESS detected on resume. Resuming update flow (status=$resolved).")
                        activeFlowMandatory = resolved == AppUpdateStatus.UPDATE_IN_PROGRESS
                        val options = AppUpdateOptions.newBuilder(AppUpdateType.IMMEDIATE).build()
                        appUpdateManager.startUpdateFlowForResult(info, launcher, options)
                    }
                } catch (e: Exception) {
                    Log.w(TAG, "Error during resume update check: ${e.message}")
                }
            }
        }
    }
}
