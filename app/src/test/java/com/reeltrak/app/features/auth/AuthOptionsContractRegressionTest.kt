package com.reeltrak.app.features.auth

import com.reeltrak.app.core.auth.UserAuthData
import com.reeltrak.app.data.security.authorization.OperationalMode
import com.reeltrak.app.domain.models.AccessState
import com.reeltrak.app.domain.models.AccountStatus
import com.reeltrak.app.domain.repository.PreferencesRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Regression test suite verifying that:
 * 1. Email login and password inputs are completely removed from LoginScreen.
 * 2. LoginScreen offers exactly:
 *    - Option 1: Continue with Google
 *    - Option 2: Continue for Free
 * 3. LoginViewModel has completely removed signInWithEmailPassword while preserving
 *    Google Sign-In, Firebase session persistence, and Free Mode handling.
 * 4. Guest mode and conversion to Google retain local data integrity.
 */
class AuthOptionsContractRegressionTest {

    private fun findSourceFile(relativePath: String): File {
        val candidates = listOf(
            File(relativePath),
            File("app/$relativePath"),
            File("../app/$relativePath")
        )
        return candidates.firstOrNull { it.exists() }
            ?: throw AssertionError("Source file not found at: $relativePath")
    }

    @Test
    fun testLoginScreen_EmailLoginCompletelyRemoved() {
        val file = findSourceFile("src/main/java/com/reeltrak/app/features/auth/ui/LoginScreen.kt")
        val content = file.readText()

        assertFalse("LoginScreen must NOT contain 'Sign in with email'", content.contains("Sign in with email"))
        assertFalse("LoginScreen must NOT contain showEmailForm", content.contains("showEmailForm"))
        assertFalse("LoginScreen must NOT contain signInWithEmailPassword", content.contains("signInWithEmailPassword"))
        assertFalse("LoginScreen must NOT contain passwordVisible", content.contains("passwordVisible"))
        assertFalse("LoginScreen must NOT contain KeyboardType.Password", content.contains("KeyboardType.Password"))
        assertFalse("LoginScreen must NOT contain PasswordVisualTransformation", content.contains("PasswordVisualTransformation"))
        assertFalse("LoginScreen must NOT contain Forgot Password", content.contains("Forgot Password", ignoreCase = true))
        assertFalse("LoginScreen must NOT contain Reset Password", content.contains("Reset Password", ignoreCase = true))
    }

    @Test
    fun testLoginScreen_OnlyOffersGoogleAndContinueForFree() {
        val file = findSourceFile("src/main/java/com/reeltrak/app/features/auth/ui/LoginScreen.kt")
        val content = file.readText()

        // Option 1: Continue with Google
        assertTrue("LoginScreen must include GoogleSignInButton", content.contains("GoogleSignInButton("))
        assertTrue("LoginScreen must invoke viewModel.signIn", content.contains("viewModel.signIn("))

        // Option 2: Continue for Free
        assertTrue("LoginScreen must offer Continue for Free", content.contains("Continue for Free"))
        assertTrue("LoginScreen must invoke viewModel.continueAsFree()", content.contains("viewModel.continueAsFree()"))

        // Terms of Service and Privacy Policy
        assertTrue("LoginScreen must include Terms of Service", content.contains("Terms of Service"))
        assertTrue("LoginScreen must include Privacy Policy", content.contains("Privacy Policy"))
    }

    @Test
    fun testLoginViewModel_RemovesEmailAuth_PreservesGoogleAndFreeMode() {
        val file = findSourceFile("src/main/java/com/reeltrak/app/features/auth/LoginViewModel.kt")
        val content = file.readText()

        assertFalse("LoginViewModel must NOT declare signInWithEmailPassword", content.contains("fun signInWithEmailPassword"))
        assertFalse("LoginViewModel must NOT call signInWithEmailAndPassword", content.contains("signInWithEmailAndPassword"))

        // Google Sign-In and Free Mode preserved
        assertTrue("LoginViewModel must preserve fun signIn", content.contains("fun signIn("))
        assertTrue("LoginViewModel must preserve fun continueAsFree", content.contains("fun continueAsFree("))
        assertTrue("LoginViewModel must preserve StartupAuthState.AUTHENTICATED", content.contains("StartupAuthState.AUTHENTICATED"))
        assertTrue("LoginViewModel must preserve StartupAuthState.FREE_MODE", content.contains("StartupAuthState.FREE_MODE"))
        assertTrue("LoginViewModel must preserve saveAuthSession", content.contains("preferencesRepository.saveAuthSession(userData)"))

        // Verify clearPendingSubscriptionAfterLogin does NOT have recursive call to itself
        val clearMethodRegex = Regex("fun clearPendingSubscriptionAfterLogin\\(\\)\\s*\\{([\\s\\S]*?)\\}")
        val clearMethodMatch = clearMethodRegex.find(content)
        assertNotNull("clearPendingSubscriptionAfterLogin must be present in LoginViewModel", clearMethodMatch)
        val body = clearMethodMatch!!.groupValues[1]
        assertFalse(
            "clearPendingSubscriptionAfterLogin must NOT call itself recursively",
            body.contains("clearPendingSubscriptionAfterLogin()")
        )
        assertTrue(
            "clearPendingSubscriptionAfterLogin must update _pendingSubscriptionAfterLogin.value",
            body.contains("_pendingSubscriptionAfterLogin.value = false")
        )
    }

    private class FakeTestPreferencesRepository : PreferencesRepository {
        val _isFreeMode = MutableStateFlow(false)
        val _authSession = MutableStateFlow<UserAuthData?>(null)
        val _firstRunDate = MutableStateFlow(0L)
        val _defaultDailyLimit = MutableStateFlow(-1)
        val _dailyIntent = MutableStateFlow(0)
        val _hasMigratedToServer = MutableStateFlow(false)

        override val isFreeMode: Flow<Boolean> = _isFreeMode
        override suspend fun setFreeMode(enabled: Boolean) { _isFreeMode.value = enabled }

        override val authSession: Flow<UserAuthData?> = _authSession
        override suspend fun saveAuthSession(userData: UserAuthData) { _authSession.value = userData }
        override suspend fun clearAuthSession() { _authSession.value = null }

        override suspend fun clearAllPreferences() {
            _isFreeMode.value = false
            _authSession.value = null
            _firstRunDate.value = 0L
            _defaultDailyLimit.value = -1
            _dailyIntent.value = 0
            _hasMigratedToServer.value = false
        }

        override val firstRunDate: Flow<Long> = _firstRunDate
        override suspend fun setFirstRunDate(date: Long) { _firstRunDate.value = date }

        override val defaultDailyLimit: Flow<Int> = _defaultDailyLimit
        override suspend fun setDefaultDailyLimit(limit: Int) { _defaultDailyLimit.value = limit }

        override val dailyIntent: Flow<Int> = _dailyIntent
        override suspend fun setDailyIntent(intent: Int) { _dailyIntent.value = intent }

        override val hasMigratedToServer: Flow<Boolean> = _hasMigratedToServer
        override suspend fun setHasMigratedToServer(migrated: Boolean) { _hasMigratedToServer.value = migrated }

        // Stubs for remaining unused preferences
        override val goalSetDate: Flow<Long> = MutableStateFlow(0L)
        override val isStrictModeLocked: Flow<Boolean> = MutableStateFlow(false)
        override val lastStrictModeOffDate: Flow<String?> = MutableStateFlow(null)
        override val isDailyLimitLocked: Flow<Boolean> = MutableStateFlow(false)
        override val lastLockEpochDay: Flow<Long> = MutableStateFlow(0L)
        override val lastLimitChangeDate: Flow<Long> = MutableStateFlow(0L)
        override val lastDailySummaryDate: Flow<Long> = MutableStateFlow(0L)
        override val notificationsEnabled: Flow<Boolean> = MutableStateFlow(true)
        override val badge7UnlockTime: Flow<Long> = MutableStateFlow(0L)
        override val badge30UnlockTime: Flow<Long> = MutableStateFlow(0L)
        override val badge50UnlockTime: Flow<Long> = MutableStateFlow(0L)
        override val badge100UnlockTime: Flow<Long> = MutableStateFlow(0L)
        override val badge365UnlockTime: Flow<Long> = MutableStateFlow(0L)
        override val badge7DialogShown: Flow<Boolean> = MutableStateFlow(false)
        override val badge30DialogShown: Flow<Boolean> = MutableStateFlow(false)
        override val badge50DialogShown: Flow<Boolean> = MutableStateFlow(false)
        override val badge100DialogShown: Flow<Boolean> = MutableStateFlow(false)
        override val badge365DialogShown: Flow<Boolean> = MutableStateFlow(false)
        override suspend fun setBadgeUnlockTime(milestone: Int, time: Long) {}
        override suspend fun setBadgeDialogShown(milestone: Int, shown: Boolean) {}
        override suspend fun setLastLimitChangeDate(date: Long) {}
        override suspend fun setLastDailySummaryDate(date: Long) {}
        override suspend fun setGoalSetDate(date: Long) {}
        override suspend fun setStrictModeLocked(locked: Boolean) {}
        override suspend fun setLastStrictModeOffDate(date: String) {}
        override suspend fun setDailyLimitLocked(locked: Boolean) {}
        override suspend fun setLastLockEpochDay(day: Long) {}
        override suspend fun setNotificationsEnabled(enabled: Boolean) {}
        override val counterThemeMode: Flow<com.reeltrak.app.domain.models.ThemeMode> =
            MutableStateFlow(com.reeltrak.app.domain.models.ThemeMode.LIGHT)
        override suspend fun setCounterThemeMode(mode: com.reeltrak.app.domain.models.ThemeMode) {}
        private val _appThemeMode = MutableStateFlow(com.reeltrak.app.domain.models.ThemeMode.LIGHT)
        override val appThemeMode: Flow<com.reeltrak.app.domain.models.ThemeMode> = _appThemeMode
        override suspend fun setAppThemeMode(mode: com.reeltrak.app.domain.models.ThemeMode) { _appThemeMode.value = mode }
        private val _isInstagramTrackingEnabled = MutableStateFlow(true)
        override val isInstagramTrackingEnabled: Flow<Boolean> = _isInstagramTrackingEnabled
        override suspend fun setInstagramTrackingEnabled(enabled: Boolean) { _isInstagramTrackingEnabled.value = enabled }
        private val _isYouTubeTrackingEnabled = MutableStateFlow(true)
        override val isYouTubeTrackingEnabled: Flow<Boolean> = _isYouTubeTrackingEnabled
        override suspend fun setYouTubeTrackingEnabled(enabled: Boolean) { _isYouTubeTrackingEnabled.value = enabled }
        override val hasCompletedTour: Flow<Boolean> = MutableStateFlow(false)
        override suspend fun setHasCompletedTour(completed: Boolean) {}
        override val lastBackupTime: Flow<Long> = MutableStateFlow(0L)
        override suspend fun setLastBackupTime(time: Long) {}
        override suspend fun getAllPreferencesSync(): Map<String, Any> = emptyMap()
        override suspend fun restorePreferences(cloudData: Map<String, Any>) {}
    }

    @Test
    fun testGuestModeToGoogleConversionLifecycle() = runBlocking {
        val prefs = FakeTestPreferencesRepository()

        // 1. User enters via "Continue for Free"
        prefs.setFreeMode(true)
        assertTrue("isFreeMode must be true in Free Mode", prefs.isFreeMode.first())
        assertNull("AuthSession must be null for guest user", prefs.authSession.first())

        // Free mode users are strictly unentitled
        val freeOperationalMode = OperationalMode.UNAUTHENTICATED_FREE
        assertFalse("Guest user must not have premium entitlement", freeOperationalMode.isEntitled)

        // 2. User later signs in via Google
        val googleUser = UserAuthData(
            email = "user@gmail.com",
            displayName = "Google User",
            profilePictureUri = "https://lh3.googleusercontent.com/avatar"
        )
        prefs.saveAuthSession(googleUser)
        prefs.setFreeMode(false)

        assertFalse("isFreeMode must be cleared after Google sign-in", prefs.isFreeMode.first())
        assertEquals("user@gmail.com", prefs.authSession.first()?.email)
        assertEquals("Google User", prefs.authSession.first()?.displayName)

        // 3. User signs out
        prefs.clearAllPreferences()
        assertFalse(prefs.isFreeMode.first())
        assertNull(prefs.authSession.first())
    }
}
