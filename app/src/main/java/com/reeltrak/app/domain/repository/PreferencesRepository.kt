package com.reeltrak.app.domain.repository

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

interface PreferencesRepository {
    val dailyIntent: Flow<Int>
    val firstRunDate: Flow<Long>
    val goalSetDate: Flow<Long>
    val isStrictModeLocked: Flow<Boolean>
    val lastStrictModeOffDate: Flow<String?>
    val isDailyLimitLocked: Flow<Boolean>
    val lastLockEpochDay: Flow<Long>
    val isDailyLimitEnabled: Flow<Boolean> get() = kotlinx.coroutines.flow.flowOf(true)
    val isStrictModeAutoDailyEnabled: Flow<Boolean> get() = kotlinx.coroutines.flow.flowOf(true)

    val defaultDailyLimit: Flow<Int>
    val lastLimitChangeDate: Flow<Long>
    val lastDailySummaryDate: Flow<Long>
    
    val notificationsEnabled: Flow<Boolean>
    
    val badge7UnlockTime: Flow<Long>
    val badge30UnlockTime: Flow<Long>
    val badge50UnlockTime: Flow<Long>
    val badge100UnlockTime: Flow<Long>
    val badge365UnlockTime: Flow<Long>
    
    val badge7DialogShown: Flow<Boolean>
    val badge30DialogShown: Flow<Boolean>
    val badge50DialogShown: Flow<Boolean>
    val badge100DialogShown: Flow<Boolean>
    val badge365DialogShown: Flow<Boolean>
    
    suspend fun setBadgeUnlockTime(milestone: Int, time: Long)
    suspend fun setBadgeDialogShown(milestone: Int, shown: Boolean)

    suspend fun setDefaultDailyLimit(limit: Int)
    suspend fun setDefaultDailyLimitForScope(accountScope: String, limit: Int) {
        setDefaultDailyLimit(limit)
    }
    suspend fun setDailyLimitEnabled(enabled: Boolean) {}
    suspend fun setDailyLimitEnabledForScope(accountScope: String, enabled: Boolean) {
        setDailyLimitEnabled(enabled)
    }
    suspend fun setStrictModeAutoDailyEnabled(enabled: Boolean) {}
    suspend fun setStrictModeAutoDailyEnabledForScope(accountScope: String, enabled: Boolean) {
        setStrictModeAutoDailyEnabled(enabled)
    }
    suspend fun setLastLimitChangeDate(date: Long)
    suspend fun setLastDailySummaryDate(date: Long)
    
    suspend fun setDailyIntent(intent: Int)
    suspend fun setFirstRunDate(date: Long)
    suspend fun setGoalSetDate(date: Long)
    suspend fun setStrictModeLocked(locked: Boolean)
    suspend fun setLastStrictModeOffDate(date: String)
    suspend fun setDailyLimitLocked(locked: Boolean)
    suspend fun setLastLockEpochDay(day: Long)

    suspend fun setNotificationsEnabled(enabled: Boolean)

    val counterThemeMode: Flow<com.reeltrak.app.domain.models.ThemeMode>
    suspend fun setCounterThemeMode(mode: com.reeltrak.app.domain.models.ThemeMode)

    val counterAppearance: Flow<com.reeltrak.app.domain.models.CounterAppearance>
        get() = counterThemeMode.map { if (it == com.reeltrak.app.domain.models.ThemeMode.DARK) com.reeltrak.app.domain.models.CounterAppearance.DARK else com.reeltrak.app.domain.models.CounterAppearance.LIGHT }
    suspend fun setCounterAppearance(appearance: com.reeltrak.app.domain.models.CounterAppearance) {
        setCounterThemeMode(if (appearance == com.reeltrak.app.domain.models.CounterAppearance.DARK) com.reeltrak.app.domain.models.ThemeMode.DARK else com.reeltrak.app.domain.models.ThemeMode.LIGHT)
    }
    val hasSeenStrictModeOnboarding: Flow<Boolean> get() = kotlinx.coroutines.flow.flowOf(false)
    suspend fun setHasSeenStrictModeOnboarding(hasSeen: Boolean) {}

    val isStrictModeCommitted: Flow<Boolean> get() = kotlinx.coroutines.flow.flowOf(false)
    val strictModeScrollingLimitMinutes: Flow<Int> get() = kotlinx.coroutines.flow.flowOf(20)
    val strictModeCooldownMinutes: Flow<Int> get() = kotlinx.coroutines.flow.flowOf(30)
    suspend fun saveStrictModeCommitment(scrollingLimitMinutes: Int, cooldownMinutes: Int) {}
    suspend fun migrateLegacyStrictModeCommitmentIfNeeded() {}
    val waterBubbleEnabled: Flow<Boolean> get() = kotlinx.coroutines.flow.flowOf(false)
    suspend fun setWaterBubbleEnabled(enabled: Boolean) {}

    val appThemeMode: Flow<com.reeltrak.app.domain.models.ThemeMode> get() = kotlinx.coroutines.flow.flowOf(com.reeltrak.app.domain.models.ThemeMode.SYSTEM)
    suspend fun setAppThemeMode(mode: com.reeltrak.app.domain.models.ThemeMode) {}

    val isInstagramTrackingEnabled: Flow<Boolean> get() = kotlinx.coroutines.flow.flowOf(true)
    suspend fun setInstagramTrackingEnabled(enabled: Boolean) {}

    val isYouTubeTrackingEnabled: Flow<Boolean> get() = kotlinx.coroutines.flow.flowOf(true)
    suspend fun setYouTubeTrackingEnabled(enabled: Boolean) {}

    val authSession: Flow<com.reeltrak.app.core.auth.UserAuthData?>
    suspend fun saveAuthSession(userData: com.reeltrak.app.core.auth.UserAuthData)
    suspend fun clearAuthSession()
    suspend fun clearAllPreferences()

    val isFreeMode: Flow<Boolean>
    suspend fun setFreeMode(enabled: Boolean)

    val hasMigratedToServer: Flow<Boolean>
    suspend fun setHasMigratedToServer(migrated: Boolean)

    val hasCompletedTour: Flow<Boolean>
    suspend fun setHasCompletedTour(completed: Boolean)

    val hasCompletedOnboarding: Flow<Boolean> get() = kotlinx.coroutines.flow.flowOf(false)
    suspend fun setHasCompletedOnboarding(completed: Boolean) {}

    val onboardingStep: Flow<Int> get() = kotlinx.coroutines.flow.flowOf(0)
    suspend fun setOnboardingStep(step: Int) {}

    val lastBackupTime: Flow<Long>
    suspend fun setLastBackupTime(time: Long)

    val currentBackupRequestId: Flow<String?> get() = kotlinx.coroutines.flow.flowOf(null)
    suspend fun setCurrentBackupRequestId(requestId: String?) {}

    val currentRestoreRequestId: Flow<String?> get() = kotlinx.coroutines.flow.flowOf(null)
    suspend fun setCurrentRestoreRequestId(requestId: String?) {}

    val lastRestoreTime: Flow<Long> get() = kotlinx.coroutines.flow.flowOf(0L)
    suspend fun setLastRestoreTime(time: Long) {}

    val lastBackupStatus: Flow<String?> get() = kotlinx.coroutines.flow.flowOf(null)
    suspend fun setLastBackupStatus(status: String?) {}

    suspend fun getAllPreferencesSync(): Map<String, Any>
    suspend fun restorePreferences(cloudData: Map<String, Any>)
}
