package com.reeltrak.app.core.installation

import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class InstallationStateManager @Inject constructor(
    @ApplicationContext private val context: Context
) {
    companion object {
        private const val TAG = "InstallationState"
        const val INSTALLATION_MARKER_FILE = "installation_completed.marker"
    }

    private val markerFile: File
        get() = File(context.noBackupFilesDir, INSTALLATION_MARKER_FILE)

    @Volatile
    private var cachedHasMarker: Boolean? = null

    @Volatile
    private var cachedIsAppUpdate: Boolean? = null

    /**
     * Checks if the physical installation marker exists in noBackupFilesDir.
     * Note: Android OS guarantees that files in getNoBackupFilesDir() are NEVER backed up
     * by Android Auto Backup or Google Cloud Backup and are NEVER transferred via
     * device-to-device transfer. They are automatically destroyed on uninstall or Clear Data.
     */
    fun hasInstallationMarker(): Boolean {
        cachedHasMarker?.let { return it }
        val exists = markerFile.exists()
        if (exists) {
            cachedHasMarker = true
        }
        return exists
    }

    /**
     * Creates the installation marker in noBackupFilesDir, certifying that this installation
     * lifecycle has either completed or verified onboarding.
     */
    fun markInstallationCompleted() {
        try {
            val file = markerFile
            if (!file.exists()) {
                file.parentFile?.mkdirs()
                file.createNewFile()
                Log.d(TAG, "Installation marker created successfully at ${file.absolutePath}")
            }
            cachedHasMarker = true
        } catch (e: Exception) {
            Log.e(TAG, "Failed to create installation marker", e)
        }
    }

    /**
     * Checks if this launch is an update over an existing application installation.
     * When an APK is updated in-place without uninstalling, PackageManager.lastUpdateTime
     * is significantly newer than PackageManager.firstInstallTime (e.g. > 3000ms).
     * On a fresh installation or an uninstall-and-reinstall, firstInstallTime and lastUpdateTime
     * are set to the same timestamp by the Android framework.
     */
    fun isAppUpdateOverExistingInstall(): Boolean {
        cachedIsAppUpdate?.let { return it }
        val isUpdate = try {
            val packageInfo: PackageInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.packageManager.getPackageInfo(context.packageName, PackageManager.PackageInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.getPackageInfo(context.packageName, 0)
            }
            val firstInstall = packageInfo.firstInstallTime
            val lastUpdate = packageInfo.lastUpdateTime
            val diff = lastUpdate - firstInstall
            Log.d(TAG, "Package times: firstInstall=$firstInstall, lastUpdate=$lastUpdate, diff=$diff")
            diff > 3000L
        } catch (e: Exception) {
            Log.w(TAG, "Could not determine package install/update times", e)
            false
        }
        cachedIsAppUpdate = isUpdate
        return isUpdate
    }
}
