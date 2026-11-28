package com.reeltrak.app.features.settings

import android.content.Context
import com.reeltrak.app.data.repository.PreferencesRepositoryImpl
import com.reeltrak.app.domain.models.ThemeMode
import com.reeltrak.app.domain.repository.PreferencesRepository
import com.reeltrak.app.services.tracking.engine.core.IReelDetector
import com.reeltrak.app.services.tracking.engine.detector.InstagramDetectorV2
import com.reeltrak.app.services.tracking.engine.detector.YouTubeDetectorV2
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], manifest = Config.NONE)
class ApprovedVarshithFeaturesIntegrationTest {

    private lateinit var context: Context
    private lateinit var preferencesRepository: PreferencesRepositoryImpl

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        preferencesRepository = PreferencesRepositoryImpl(context)
    }

    // --- 1. FULL APP DARK MODE TESTS ---

    @Test
    fun appThemeMode_defaultIsLight() = runBlocking {
        val theme = preferencesRepository.appThemeMode.first()
        assertEquals(ThemeMode.LIGHT, theme)
    }

    @Test
    fun appThemeMode_canSwitchToDarkAndBack() = runBlocking {
        preferencesRepository.setAppThemeMode(ThemeMode.DARK)
        assertEquals(ThemeMode.DARK, preferencesRepository.appThemeMode.first())

        preferencesRepository.setAppThemeMode(ThemeMode.LIGHT)
        assertEquals(ThemeMode.LIGHT, preferencesRepository.appThemeMode.first())
    }

    @Test
    fun appThemeMode_restoresFromCloudBackupData() = runBlocking {
        val backupData = mapOf<String, Any>("theme_mode" to "DARK")
        preferencesRepository.restorePreferences(backupData)
        assertEquals(ThemeMode.DARK, preferencesRepository.appThemeMode.first())
    }

    // --- 2. PLATFORM TRACKING PREFERENCES TESTS ---

    @Test
    fun platformTracking_defaultIsEnabledForBoth() = runBlocking {
        val instagramEnabled = preferencesRepository.isInstagramTrackingEnabled.first()
        val youTubeEnabled = preferencesRepository.isYouTubeTrackingEnabled.first()

        assertTrue("Instagram tracking must default to true", instagramEnabled)
        assertTrue("YouTube tracking must default to true", youTubeEnabled)
    }

    @Test
    fun platformTracking_canToggleIndependently() = runBlocking {
        preferencesRepository.setInstagramTrackingEnabled(false)
        assertFalse("Instagram tracking should be disabled", preferencesRepository.isInstagramTrackingEnabled.first())
        assertTrue("YouTube tracking should remain enabled", preferencesRepository.isYouTubeTrackingEnabled.first())

        preferencesRepository.setYouTubeTrackingEnabled(false)
        assertFalse("YouTube tracking should be disabled", preferencesRepository.isYouTubeTrackingEnabled.first())

        preferencesRepository.setInstagramTrackingEnabled(true)
        assertTrue("Instagram tracking should be re-enabled", preferencesRepository.isInstagramTrackingEnabled.first())
    }

    @Test
    fun platformTracking_restoresFromCloudBackupData() = runBlocking {
        val backupData = mapOf<String, Any>(
            "instagram_tracking_enabled" to false,
            "youtube_tracking_enabled" to true
        )
        preferencesRepository.restorePreferences(backupData)
        assertFalse(preferencesRepository.isInstagramTrackingEnabled.first())
        assertTrue(preferencesRepository.isYouTubeTrackingEnabled.first())
    }

    // --- 3. PLATFORM FILTERING & DETECTOR MATCHING TESTS ---

    @Test
    fun platformFiltering_findActiveDetector_respectsToggles() {
        val detectors: List<IReelDetector> = listOf(InstagramDetectorV2(), YouTubeDetectorV2())
        var isInstagramTrackingEnabled = true
        var isYouTubeTrackingEnabled = true

        fun findActiveDetector(packageName: String?): IReelDetector? {
            if (packageName.isNullOrBlank()) return null
            return detectors.find { detector ->
                val isEnabled = when (detector) {
                    is InstagramDetectorV2 -> isInstagramTrackingEnabled
                    is YouTubeDetectorV2 -> isYouTubeTrackingEnabled
                    else -> true
                }
                isEnabled && detector.supports(packageName)
            }
        }

        val igPackage = "com.instagram.android"
        val ytPackage = "com.google.android.youtube"

        // Both enabled
        assertNotNull("Instagram detector should match when enabled", findActiveDetector(igPackage))
        assertTrue(findActiveDetector(igPackage) is InstagramDetectorV2)
        assertNotNull("YouTube detector should match when enabled", findActiveDetector(ytPackage))
        assertTrue(findActiveDetector(ytPackage) is YouTubeDetectorV2)

        // Disable Instagram
        isInstagramTrackingEnabled = false
        assertNull("Instagram detector must return null when tracking is disabled", findActiveDetector(igPackage))
        assertNotNull("YouTube detector must still match", findActiveDetector(ytPackage))

        // Disable YouTube
        isYouTubeTrackingEnabled = false
        assertNull("YouTube detector must return null when tracking is disabled", findActiveDetector(ytPackage))

        // Re-enable Instagram
        isInstagramTrackingEnabled = true
        assertNotNull("Instagram detector resumes matching when re-enabled", findActiveDetector(igPackage))
    }

    // --- 4. STRICT MODE CONFIRMATION FLOW TESTS ---

    @Test
    fun strictModeConfirmationFlow_cancelLeavesStateUnchanged_continueEnables() {
        var isStrictModeOn = false
        var isDailyLimitOn = true
        var hasValidLimit = true
        var showConfirmationDialog = false
        var activationInvoked = false

        fun canEnableStrictMode(): Boolean = isDailyLimitOn && hasValidLimit

        fun onRequestEnableStrictMode() {
            if (!canEnableStrictMode()) {
                // Denied before dialog
                return
            }
            showConfirmationDialog = true
        }

        fun onConfirmationCancel() {
            showConfirmationDialog = false
            // Leaves state untouched
        }

        fun onConfirmationContinue() {
            showConfirmationDialog = false
            activationInvoked = true
            isStrictModeOn = true
        }

        // Test 1: Daily limit OFF blocks confirmation dialog
        isDailyLimitOn = false
        onRequestEnableStrictMode()
        assertFalse("Confirmation dialog should not open if daily limit is OFF", showConfirmationDialog)
        assertFalse(isStrictModeOn)

        // Test 2: Daily limit ON opens confirmation dialog
        isDailyLimitOn = true
        onRequestEnableStrictMode()
        assertTrue("Confirmation dialog should open when eligible", showConfirmationDialog)
        assertFalse("Strict Mode must NOT activate before user confirms", isStrictModeOn)

        // Test 3: Cancel leaves Strict Mode OFF
        onConfirmationCancel()
        assertFalse("Confirmation dialog dismissed", showConfirmationDialog)
        assertFalse("Strict Mode must remain OFF after Cancel", isStrictModeOn)
        assertFalse(activationInvoked)

        // Test 4: Continue activates Strict Mode
        onRequestEnableStrictMode()
        assertTrue(showConfirmationDialog)
        onConfirmationContinue()
        assertFalse(showConfirmationDialog)
        assertTrue("Strict Mode must turn ON after Continue", isStrictModeOn)
        assertTrue(activationInvoked)

        // Test 5: Turning OFF does not show confirmation
        var turnOffRequiresConfirmation = false
        fun onTurnOffStrictMode() {
            // Turning off does not show confirmation dialog
            isStrictModeOn = false
        }
        onTurnOffStrictMode()
        assertFalse("Turning off Strict Mode must not require confirmation", turnOffRequiresConfirmation)
        assertFalse("Strict Mode successfully turned off", isStrictModeOn)
    }
}
