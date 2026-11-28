package com.reeltrak.app.core.navigation

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Regression Test Suite for:
 * - BUG-003: Android Back Button Navigation in MainScreen
 * - BUG-004: Onboarding reachability and first-launch state
 */
class NavigationAndOnboardingRegressionTest {

    @Test
    fun mainScreenImplementsBackHandlerToReturnToDashboard() {
        val screenPath = "src/main/java/com/reeltrak/app/features/main/ui/MainScreen.kt"
        val file = listOf(File(screenPath), File("app/$screenPath"), File("../app/$screenPath"))
            .firstOrNull { it.exists() } ?: throw IllegalStateException("MainScreen.kt not found")
        val content = file.readText()

        // BUG-003: Verify BackHandler is present and conditional on currentPage != 0
        assertTrue("MainScreen must import BackHandler", content.contains("androidx.activity.compose.BackHandler"))
        assertTrue(
            "BackHandler must be enabled only when pagerState.currentPage != 0",
            content.contains("BackHandler(enabled = pagerState.currentPage != 0)")
        )
        assertTrue(
            "BackHandler must scroll back to page 0 (Dashboard)",
            content.contains("pagerState.scrollToPage(0)")
        )
    }

    @Test
    fun rootNavigationConnectsOnboardingAndPreservesStartFlows() {
        val navPath = "src/main/java/com/reeltrak/app/core/navigation/RootNavigation.kt"
        val file = listOf(File(navPath), File("app/$navPath"), File("../app/$navPath"))
            .firstOrNull { it.exists() } ?: throw IllegalStateException("RootNavigation.kt not found")
        val content = file.readText()

        // BUG-004: Verify Onboarding route is declared and connected in NavHost
        assertTrue("RootNavigation must handle Routes.ONBOARDING", content.contains("Routes.ONBOARDING"))
        assertTrue("RootNavigation must embed OnboardingScreen", content.contains("OnboardingScreen"))
        assertTrue(
            "Onboarding completion must navigate to main and pop up to onboarding inclusively",
            content.contains("popUpTo(Routes.ONBOARDING) { inclusive = true }")
        )
        assertTrue(
            "RootNavigation must inspect isOnboardingNeeded() on startup",
            content.contains("viewModel.isOnboardingNeeded()")
        )
    }

    @Test
    fun onboardingViewModelSetsFirstRunDateOnSetupComplete() {
        val vmPath = "src/main/java/com/reeltrak/app/features/onboarding/viewmodel/OnboardingViewModel.kt"
        val file = listOf(File(vmPath), File("app/$vmPath"), File("../app/$vmPath"))
            .firstOrNull { it.exists() } ?: throw IllegalStateException("OnboardingViewModel.kt not found")
        val content = file.readText()

        // BUG-004: When daily intent is saved during onboarding, firstRunDate must be set
        assertTrue(
            "OnboardingViewModel must persist firstRunDate upon saving daily intent",
            content.contains("preferencesRepository.setFirstRunDate")
        )
    }

    @Test
    fun loginViewModelEvaluatesOnboardingNeedCorrectly() {
        val vmPath = "src/main/java/com/reeltrak/app/features/auth/LoginViewModel.kt"
        val file = listOf(File(vmPath), File("app/$vmPath"), File("../app/$vmPath"))
            .firstOrNull { it.exists() } ?: throw IllegalStateException("LoginViewModel.kt not found")
        val content = file.readText()

        assertTrue(
            "LoginViewModel must implement isOnboardingNeeded()",
            content.contains("suspend fun isOnboardingNeeded(): Boolean")
        )
        assertTrue(
            "isOnboardingNeeded must check installation marker",
            content.contains("installationStateManager.hasInstallationMarker()")
        )
        assertTrue(
            "isOnboardingNeeded must check isAppUpdateOverExistingInstall",
            content.contains("installationStateManager.isAppUpdateOverExistingInstall()")
        )
        assertTrue(
            "isOnboardingNeeded must check firstRunDate for existing app updates",
            content.contains("firstRunDate")
        )
        assertTrue(
            "isOnboardingNeeded must check defaultDailyLimit and dailyIntent for existing app updates",
            content.contains("defaultDailyLimit") && content.contains("dailyIntent")
        )
        assertFalse(
            "isOnboardingNeeded must NOT depend on remote Firestore queries",
            content.contains("Firebase.firestore")
        )
    }

    @Test
    fun installationStateManagerManagesMarkerInNoBackupFilesDir() {
        val path = "src/main/java/com/reeltrak/app/core/installation/InstallationStateManager.kt"
        val file = listOf(File(path), File("app/$path"), File("../app/$path"))
            .firstOrNull { it.exists() } ?: throw IllegalStateException("InstallationStateManager.kt not found")
        val content = file.readText()

        assertTrue(
            "InstallationStateManager must store marker in noBackupFilesDir to survive updates and prevent backup restore",
            content.contains("context.noBackupFilesDir")
        )
        assertTrue(
            "InstallationStateManager must provide hasInstallationMarker()",
            content.contains("fun hasInstallationMarker(): Boolean")
        )
        assertTrue(
            "InstallationStateManager must provide markInstallationCompleted()",
            content.contains("fun markInstallationCompleted()")
        )
        assertTrue(
            "InstallationStateManager must provide isAppUpdateOverExistingInstall()",
            content.contains("fun isAppUpdateOverExistingInstall(): Boolean")
        )
        assertTrue(
            "InstallationStateManager must compare lastUpdateTime and firstInstallTime",
            content.contains("lastUpdate - firstInstall")
        )
    }

    @Test
    fun testLocalFirstTourCompletion_doesNotQueryRemoteFirestore() {
        val repoPath = "src/main/java/com/reeltrak/app/data/repository/OnboardingRepositoryImpl.kt"
        val file = listOf(File(repoPath), File("app/$repoPath"), File("../app/$repoPath"))
            .firstOrNull { it.exists() } ?: throw IllegalStateException("OnboardingRepositoryImpl.kt not found")
        val content = file.readText()

        assertFalse(
            "OnboardingRepositoryImpl must not query remote onboarding/tour document",
            content.contains("collection(\"onboarding\")")
        )
    }

    @Test
    fun testMainScreenTourWelcomeDialog_scrollsPagerAndDoesNotCrashNavGraph() {
        val screenPath = "src/main/java/com/reeltrak/app/features/main/ui/MainScreen.kt"
        val file = listOf(File(screenPath), File("app/$screenPath"), File("../app/$screenPath"))
            .firstOrNull { it.exists() } ?: throw IllegalStateException("MainScreen.kt not found")
        val content = file.readText()

        // Verify TourWelcomeDialog does NOT attempt to navigate bottomNavController to DASHBOARD
        assertFalse(
            "TourWelcomeDialog.onStartTour must NOT call bottomNavController.navigate(Routes.DASHBOARD) which causes IllegalArgumentException",
            content.contains("bottomNavController.navigate(Routes.DASHBOARD)")
        )
        // Verify onStartTour scrolls pagerState to 0 and starts the tourCoordinator
        assertTrue(
            "TourWelcomeDialog.onStartTour must trigger tourCoordinator.startTour()",
            content.contains("tourCoordinator.startTour()")
        )
        assertTrue(
            "TourWelcomeDialog.onStartTour must scroll pagerState to 0",
            content.contains("pagerState.scrollToPage(0)")
        )
    }

    @Test
    fun rootNavigationDirectsFreshInstallToOnboardingBeforeLogin() {
        val navPath = "src/main/java/com/reeltrak/app/core/navigation/RootNavigation.kt"
        val file = listOf(File(navPath), File("app/$navPath"), File("../app/$navPath"))
            .firstOrNull { it.exists() } ?: throw IllegalStateException("RootNavigation.kt not found")
        val content = file.readText()

        // Critical bug fix: Onboarding must be selected when onboardingNeeded is true, NOT bypassed to login
        assertTrue(
            "RootNavigation must inspect isOnboardingNeededFlow for fast-path local resolution",
            content.contains("viewModel.isOnboardingNeededFlow")
        )
        assertTrue(
            "RootNavigation must route to Routes.ONBOARDING when onboarding is needed",
            content.contains("isOnboardingNeeded == true") && content.contains("Routes.ONBOARDING")
        )
        assertTrue(
            "Onboarding completion must route unauthenticated users to login",
            content.contains("val target = if (authState == StartupAuthState.AUTHENTICATED || authState == StartupAuthState.FREE_MODE)") &&
            content.contains("\"login\"")
        )
    }

    @Test
    fun testLocalOnlyOnboarding_hasZeroNetworkAndExcludesBackup() {
        val prefsPath = "src/main/java/com/reeltrak/app/data/repository/PreferencesRepositoryImpl.kt"
        val prefsFile = listOf(File(prefsPath), File("app/$prefsPath"), File("../app/$prefsPath"))
            .firstOrNull { it.exists() } ?: throw IllegalStateException("PreferencesRepositoryImpl.kt not found")
        val prefsContent = prefsFile.readText()

        assertTrue(
            "PreferencesRepositoryImpl must exclude has_completed_onboarding from backup export",
            prefsContent.contains("key.name != HAS_COMPLETED_ONBOARDING_KEY.name")
        )
        assertTrue(
            "PreferencesRepositoryImpl must exclude onboarding_step from backup export",
            prefsContent.contains("key.name != ONBOARDING_STEP_KEY.name")
        )
        assertTrue(
            "PreferencesRepositoryImpl must isolate onboarding preferences in noBackupFilesDir",
            prefsContent.contains("context.noBackupFilesDir")
        )

        val mainActivityPath = "src/main/java/com/reeltrak/app/MainActivity.kt"
        val mainActivityFile = listOf(File(mainActivityPath), File("app/$mainActivityPath"), File("../app/$mainActivityPath"))
            .firstOrNull { it.exists() } ?: throw IllegalStateException("MainActivity.kt not found")
        val mainActivityContent = mainActivityFile.readText()

        assertTrue(
            "MainActivity must dismiss splash immediately for onboarding without waiting for auth state",
            mainActivityContent.contains("if (isOnboardingNeeded == true)") &&
            mainActivityContent.contains("isSplashActive = false")
        )

        // Verify Android Auto Backup & Data Extraction rules
        val backupRulesFile = listOf(
            File("src/main/res/xml/backup_rules.xml"),
            File("app/src/main/res/xml/backup_rules.xml"),
            File("../app/src/main/res/xml/backup_rules.xml")
        ).firstOrNull { it.exists() } ?: throw IllegalStateException("backup_rules.xml not found")
        val backupRulesContent = backupRulesFile.readText()
        assertTrue("backup_rules.xml must exclude onboarding_prefs", backupRulesContent.contains("onboarding_prefs"))
        assertTrue("backup_rules.xml must include database domain", backupRulesContent.contains("<include domain=\"database\""))

        val dataExtractionRulesFile = listOf(
            File("src/main/res/xml/data_extraction_rules.xml"),
            File("app/src/main/res/xml/data_extraction_rules.xml"),
            File("../app/src/main/res/xml/data_extraction_rules.xml")
        ).firstOrNull { it.exists() } ?: throw IllegalStateException("data_extraction_rules.xml not found")
        val dataExtractionContent = dataExtractionRulesFile.readText()
        assertTrue("data_extraction_rules.xml must exclude onboarding_prefs for cloud-backup", dataExtractionContent.contains("onboarding_prefs"))
        assertTrue("data_extraction_rules.xml must include database domain for cloud-backup", dataExtractionContent.contains("<include domain=\"database\""))
    }

    @Test
    fun onboardingViewModelManagesStepsAndCompletion() {
        val vmPath = "src/main/java/com/reeltrak/app/features/onboarding/viewmodel/OnboardingViewModel.kt"
        val file = listOf(File(vmPath), File("app/$vmPath"), File("../app/$vmPath"))
            .firstOrNull { it.exists() } ?: throw IllegalStateException("OnboardingViewModel.kt not found")
        val content = file.readText()

        assertTrue(
            "OnboardingViewModel must expose savedStep",
            content.contains("val savedStep: Flow<Int>")
        )
        assertTrue(
            "OnboardingViewModel must provide updateStep",
            content.contains("fun updateStep(step: Int)")
        )
        assertTrue(
            "OnboardingViewModel must set hasCompletedOnboarding on finish",
            content.contains("preferencesRepository.setHasCompletedOnboarding(true)")
        )
    }
}
