package com.reeltrak.app.data.repository

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.reeltrak.app.domain.repository.PreferencesRepository
import com.reeltrak.app.data.local.entity.ReelCountAccountScope
import com.reeltrak.app.data.security.authorization.AppAuthorizationManager
import com.reeltrak.app.core.installation.InstallationStateManager
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

val Context.dataStore by preferencesDataStore(name = "settings")

@Singleton
class PreferencesRepositoryImpl @Inject constructor(
    @ApplicationContext private val context: Context,
    private val appAuthorizationManagerLazy: dagger.Lazy<AppAuthorizationManager>? = null,
    private val installationStateManager: InstallationStateManager? = null
) : PreferencesRepository {

    internal var authorizationManagerOverride: AppAuthorizationManager? = null
    private val effectiveAuthManager: AppAuthorizationManager?
        get() = authorizationManagerOverride ?: appAuthorizationManagerLazy?.get()


    private val DAILY_INTENT_KEY = intPreferencesKey("daily_intent")
    private val FIRST_RUN_DATE_KEY = longPreferencesKey("first_run_date")
    private val GOAL_SET_DATE_KEY = longPreferencesKey("goal_set_date")
    private val DAILY_LIMIT_LOCKED_KEY = booleanPreferencesKey("daily_limit_locked")
    private val STRICT_MODE_LOCKED_KEY = booleanPreferencesKey("strict_mode_locked")
    private val LAST_STRICT_MODE_OFF_DATE_KEY = stringPreferencesKey("last_strict_mode_off_date")
    private val LAST_LOCK_EPOCH_DAY_KEY = longPreferencesKey("last_lock_epoch_day")

    private val DEFAULT_DAILY_LIMIT_KEY = intPreferencesKey("default_daily_limit")
    private val LAST_LIMIT_CHANGE_DATE_KEY = longPreferencesKey("last_limit_change_date")
    private val LAST_DAILY_SUMMARY_DATE_KEY = longPreferencesKey("last_daily_summary_date")

    private fun scopedIntKey(scope: String, name: String) = intPreferencesKey("account_${scope}_$name")
    private fun scopedLongKey(scope: String, name: String) = longPreferencesKey("account_${scope}_$name")
    private fun scopedBooleanKey(scope: String, name: String) = booleanPreferencesKey("account_${scope}_$name")
    private fun scopedStringKey(scope: String, name: String) = stringPreferencesKey("account_${scope}_$name")
    
    private val NOTIFICATIONS_ENABLED_KEY = booleanPreferencesKey("notifications_enabled")
    private val THEME_MODE_KEY = stringPreferencesKey("theme_mode")
    private val COUNTER_THEME_MODE_KEY = stringPreferencesKey("counter_theme_mode")
    private val COUNTER_APPEARANCE_KEY = stringPreferencesKey("counter_appearance")
    private val HAS_SEEN_STRICT_MODE_ONBOARDING_KEY = booleanPreferencesKey("has_seen_strict_mode_onboarding")
    private val STRICT_MODE_COMMITTED_KEY = booleanPreferencesKey("strict_mode_committed")
    private val STRICT_MODE_SCROLLING_LIMIT_MIN_KEY = intPreferencesKey("strict_mode_scrolling_limit_min")
    private val STRICT_MODE_COOLDOWN_MIN_KEY = intPreferencesKey("strict_mode_cooldown_min")
    private val INSTAGRAM_TRACKING_KEY = booleanPreferencesKey("instagram_tracking_enabled")
    private val YOUTUBE_TRACKING_KEY = booleanPreferencesKey("youtube_tracking_enabled")
    private val WATER_BUBBLE_ENABLED_KEY = booleanPreferencesKey("water_bubble_enabled")
    private val IS_DAILY_LIMIT_ENABLED_KEY = booleanPreferencesKey("is_daily_limit_enabled")
    private val STRICT_MODE_AUTO_DAILY_KEY = booleanPreferencesKey("strict_mode_auto_daily")
    
    private val BADGE_7_UNLOCK_TIME_KEY = longPreferencesKey("badge_7_unlock_time")
    private val BADGE_30_UNLOCK_TIME_KEY = longPreferencesKey("badge_30_unlock_time")
    private val BADGE_50_UNLOCK_TIME_KEY = longPreferencesKey("badge_50_unlock_time")
    private val BADGE_100_UNLOCK_TIME_KEY = longPreferencesKey("badge_100_unlock_time")
    private val BADGE_365_UNLOCK_TIME_KEY = longPreferencesKey("badge_365_unlock_time")

    private val BADGE_7_DIALOG_SHOWN_KEY = booleanPreferencesKey("badge_7_dialog_shown")
    private val BADGE_30_DIALOG_SHOWN_KEY = booleanPreferencesKey("badge_30_dialog_shown")
    private val BADGE_50_DIALOG_SHOWN_KEY = booleanPreferencesKey("badge_50_dialog_shown")
    private val BADGE_100_DIALOG_SHOWN_KEY = booleanPreferencesKey("badge_100_dialog_shown")
    private val BADGE_365_DIALOG_SHOWN_KEY = booleanPreferencesKey("badge_365_dialog_shown")

    // Authentication (Non-sensitive Identity Cache)
    private val AUTH_EMAIL_KEY = stringPreferencesKey("auth_email")
    private val AUTH_DISPLAY_NAME_KEY = stringPreferencesKey("auth_display_name")
    private val AUTH_PROFILE_PICTURE_URI_KEY = stringPreferencesKey("auth_profile_picture_uri")
    private val LEGACY_AUTH_ID_TOKEN_KEY = stringPreferencesKey("auth_id_token")

    private val HAS_MIGRATED_TO_SERVER_KEY = booleanPreferencesKey("has_migrated_to_server")
    private val HAS_COMPLETED_TOUR_KEY = booleanPreferencesKey("has_completed_tour")
    private val HAS_COMPLETED_ONBOARDING_KEY = booleanPreferencesKey("has_completed_onboarding")
    private val ONBOARDING_STEP_KEY = intPreferencesKey("onboarding_step")
    private val LAST_BACKUP_TIME_KEY = longPreferencesKey("last_backup_time")
    private val CURRENT_BACKUP_REQUEST_ID_KEY = stringPreferencesKey("current_backup_request_id")
    private val CURRENT_RESTORE_REQUEST_ID_KEY = stringPreferencesKey("current_restore_request_id")
    private val LAST_RESTORE_TIME_KEY = longPreferencesKey("last_restore_time")
    private val LAST_BACKUP_STATUS_KEY = stringPreferencesKey("last_backup_status")
    private val KEY_IS_FREE_MODE = booleanPreferencesKey("is_free_mode")

    override val lastBackupTime: Flow<Long> = context.dataStore.data
        .map { preferences -> preferences[LAST_BACKUP_TIME_KEY] ?: 0L }
        .distinctUntilChanged()

    override suspend fun setLastBackupTime(time: Long) {
        context.dataStore.edit { preferences ->
            preferences[LAST_BACKUP_TIME_KEY] = time
        }
    }

    override val currentBackupRequestId: Flow<String?> = context.dataStore.data
        .map { preferences -> preferences[CURRENT_BACKUP_REQUEST_ID_KEY] }
        .distinctUntilChanged()

    override suspend fun setCurrentBackupRequestId(requestId: String?) {
        context.dataStore.edit { preferences ->
            if (requestId != null) {
                preferences[CURRENT_BACKUP_REQUEST_ID_KEY] = requestId
            } else {
                preferences.remove(CURRENT_BACKUP_REQUEST_ID_KEY)
            }
        }
    }

    override val currentRestoreRequestId: Flow<String?> = context.dataStore.data
        .map { preferences -> preferences[CURRENT_RESTORE_REQUEST_ID_KEY] }
        .distinctUntilChanged()

    override suspend fun setCurrentRestoreRequestId(requestId: String?) {
        context.dataStore.edit { preferences ->
            if (requestId != null) {
                preferences[CURRENT_RESTORE_REQUEST_ID_KEY] = requestId
            } else {
                preferences.remove(CURRENT_RESTORE_REQUEST_ID_KEY)
            }
        }
    }

    override val lastRestoreTime: Flow<Long> = context.dataStore.data
        .map { preferences -> preferences[LAST_RESTORE_TIME_KEY] ?: 0L }
        .distinctUntilChanged()

    override suspend fun setLastRestoreTime(time: Long) {
        context.dataStore.edit { preferences ->
            preferences[LAST_RESTORE_TIME_KEY] = time
        }
    }

    override val lastBackupStatus: Flow<String?> = context.dataStore.data
        .map { preferences -> preferences[LAST_BACKUP_STATUS_KEY] }
        .distinctUntilChanged()

    override suspend fun setLastBackupStatus(status: String?) {
        context.dataStore.edit { preferences ->
            if (status != null) {
                preferences[LAST_BACKUP_STATUS_KEY] = status
            } else {
                preferences.remove(LAST_BACKUP_STATUS_KEY)
            }
        }
    }

    override val hasCompletedTour: Flow<Boolean> = context.dataStore.data
        .map { preferences -> preferences[HAS_COMPLETED_TOUR_KEY] ?: false }
        .distinctUntilChanged()

    override suspend fun setHasCompletedTour(completed: Boolean) {
        context.dataStore.edit { preferences ->
            preferences[HAS_COMPLETED_TOUR_KEY] = completed
        }
    }

    private val onboardingDataStore: DataStore<Preferences> by lazy {
        PreferenceDataStoreFactory.create(
            produceFile = { File(context.noBackupFilesDir, "onboarding_prefs.preferences_pb") }
        )
    }

    override val hasCompletedOnboarding: Flow<Boolean> = onboardingDataStore.data
        .map { preferences -> preferences[HAS_COMPLETED_ONBOARDING_KEY] ?: false }
        .distinctUntilChanged()

    override suspend fun setHasCompletedOnboarding(completed: Boolean) {
        onboardingDataStore.edit { preferences ->
            preferences[HAS_COMPLETED_ONBOARDING_KEY] = completed
        }
        if (completed) {
            installationStateManager?.markInstallationCompleted()
        }
    }

    override val onboardingStep: Flow<Int> = onboardingDataStore.data
        .map { preferences -> preferences[ONBOARDING_STEP_KEY] ?: 0 }
        .distinctUntilChanged()

    override suspend fun setOnboardingStep(step: Int) {
        onboardingDataStore.edit { preferences ->
            preferences[ONBOARDING_STEP_KEY] = step
        }
    }

    override val dailyIntent: Flow<Int> = context.dataStore.data
        .map { preferences -> preferences[DAILY_INTENT_KEY] ?: 0 }
        .distinctUntilChanged()

    override suspend fun setDailyIntent(intent: Int) {
        val authMgr = effectiveAuthManager
        if (authMgr != null && !authMgr.getOperationalMode().isEntitled) {
            android.util.Log.w("PreferencesRepo", "setDailyIntent rejected: Daily Limit is a Trial/Premium-only feature. Current mode: ${authMgr.getOperationalMode()}")
            return
        }
        context.dataStore.edit { preferences ->
            preferences[DAILY_INTENT_KEY] = intent
        }
    }


    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    override val isStrictModeLocked: Flow<Boolean> = ReelCountAccountScope.currentFlow.flatMapLatest { scope ->
        context.dataStore.data.map { preferences -> preferences[scopedBooleanKey(scope, "strict_mode_locked")] ?: preferences[STRICT_MODE_LOCKED_KEY] ?: false }
    }.distinctUntilChanged()

    override suspend fun setStrictModeLocked(locked: Boolean) {
        val key = scopedBooleanKey(ReelCountAccountScope.current, "strict_mode_locked")
        context.dataStore.edit { preferences -> preferences[key] = locked }
    }

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    override val lastStrictModeOffDate: Flow<String?> = ReelCountAccountScope.currentFlow.flatMapLatest { scope ->
        context.dataStore.data.map { preferences -> preferences[scopedStringKey(scope, "last_strict_mode_off_date")] ?: preferences[LAST_STRICT_MODE_OFF_DATE_KEY] }
    }.distinctUntilChanged()

    override suspend fun setLastStrictModeOffDate(date: String) {
        val key = scopedStringKey(ReelCountAccountScope.current, "last_strict_mode_off_date")
        context.dataStore.edit { preferences -> preferences[key] = date }
    }

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    override val lastLockEpochDay: Flow<Long> = ReelCountAccountScope.currentFlow.flatMapLatest { scope ->
        context.dataStore.data.map { preferences -> preferences[scopedLongKey(scope, "last_lock_epoch_day")] ?: preferences[LAST_LOCK_EPOCH_DAY_KEY] ?: 0L }
    }.distinctUntilChanged()

    override suspend fun setLastLockEpochDay(day: Long) {
        val key = scopedLongKey(ReelCountAccountScope.current, "last_lock_epoch_day")
        context.dataStore.edit { preferences -> preferences[key] = day }
    }

    override val firstRunDate: Flow<Long> = context.dataStore.data
        .map { preferences ->
            preferences[FIRST_RUN_DATE_KEY] ?: 0L
        }
        .distinctUntilChanged()

    override suspend fun setFirstRunDate(date: Long) {
        context.dataStore.edit { preferences ->
            preferences[FIRST_RUN_DATE_KEY] = date
        }
    }

    override val goalSetDate: Flow<Long> = context.dataStore.data
        .map { preferences ->
            preferences[GOAL_SET_DATE_KEY] ?: 0L
        }
        .distinctUntilChanged()

    override suspend fun setGoalSetDate(date: Long) {
        context.dataStore.edit { preferences ->
            preferences[GOAL_SET_DATE_KEY] = date
        }
    }

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    override val isDailyLimitLocked: Flow<Boolean> = ReelCountAccountScope.currentFlow.flatMapLatest { scope ->
        context.dataStore.data.map { preferences -> preferences[scopedBooleanKey(scope, "daily_limit_locked")] ?: preferences[DAILY_LIMIT_LOCKED_KEY] ?: false }
    }.distinctUntilChanged()

    override suspend fun setDailyLimitLocked(locked: Boolean) {
        val key = scopedBooleanKey(ReelCountAccountScope.current, "daily_limit_locked")
        context.dataStore.edit { preferences -> preferences[key] = locked }
    }

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    override val defaultDailyLimit: Flow<Int> = ReelCountAccountScope.currentFlow
        .flatMapLatest { scope ->
            context.dataStore.data.map { preferences ->
                preferences[scopedIntKey(scope, "default_daily_limit")] ?: preferences[DEFAULT_DAILY_LIMIT_KEY] ?: -1
            }
        }
        .distinctUntilChanged()

    override suspend fun setDefaultDailyLimit(limit: Int) {
        val authMgr = effectiveAuthManager
        if (authMgr != null && !authMgr.getOperationalMode().isEntitled) {
            android.util.Log.w("PreferencesRepo", "setDefaultDailyLimit rejected: Daily Limit is a Trial/Premium-only feature. Current mode: ${authMgr.getOperationalMode()}")
            return
        }
        val key = scopedIntKey(ReelCountAccountScope.current, "default_daily_limit")
        context.dataStore.edit { preferences ->
            preferences[key] = limit
        }
    }

    override suspend fun setDefaultDailyLimitForScope(accountScope: String, limit: Int) {
        val authMgr = effectiveAuthManager
        if (authMgr != null && !authMgr.getOperationalMode().isEntitled) {
            android.util.Log.w("PreferencesRepo", "setDefaultDailyLimitForScope rejected: daily limit is not entitled")
            return
        }
        val key = scopedIntKey(accountScope, "default_daily_limit")
        context.dataStore.edit { preferences -> preferences[key] = limit }
    }

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    override val lastLimitChangeDate: Flow<Long> = ReelCountAccountScope.currentFlow.flatMapLatest { scope ->
        context.dataStore.data.map { preferences -> preferences[scopedLongKey(scope, "last_limit_change_date")] ?: preferences[LAST_LIMIT_CHANGE_DATE_KEY] ?: 0L }
    }.distinctUntilChanged()

    override suspend fun setLastLimitChangeDate(date: Long) {
        val key = scopedLongKey(ReelCountAccountScope.current, "last_limit_change_date")
        context.dataStore.edit { preferences -> preferences[key] = date }
    }

    override val lastDailySummaryDate: Flow<Long> = context.dataStore.data
        .map { preferences ->
            preferences[LAST_DAILY_SUMMARY_DATE_KEY] ?: 0L
        }.distinctUntilChanged()

    override suspend fun setLastDailySummaryDate(date: Long) {
        context.dataStore.edit { preferences ->
            preferences[LAST_DAILY_SUMMARY_DATE_KEY] = date
        }
    }

    override val notificationsEnabled: Flow<Boolean> = context.dataStore.data
        .map { preferences ->
            preferences[NOTIFICATIONS_ENABLED_KEY] ?: true // Default true
        }.distinctUntilChanged()

    override suspend fun setNotificationsEnabled(enabled: Boolean) {
        context.dataStore.edit { preferences ->
            preferences[NOTIFICATIONS_ENABLED_KEY] = enabled
        }
    }

    override val counterThemeMode: Flow<com.reeltrak.app.domain.models.ThemeMode> = context.dataStore.data
        .map { preferences ->
            when (preferences[COUNTER_THEME_MODE_KEY]) {
                com.reeltrak.app.domain.models.ThemeMode.LIGHT.name -> com.reeltrak.app.domain.models.ThemeMode.LIGHT
                com.reeltrak.app.domain.models.ThemeMode.DARK.name -> com.reeltrak.app.domain.models.ThemeMode.DARK
                else -> com.reeltrak.app.domain.models.ThemeMode.LIGHT
            }
        }.distinctUntilChanged()

    override suspend fun setCounterThemeMode(mode: com.reeltrak.app.domain.models.ThemeMode) {
        context.dataStore.edit { preferences ->
            preferences[COUNTER_THEME_MODE_KEY] = mode.name
        }
    }

    override val counterAppearance: Flow<com.reeltrak.app.domain.models.CounterAppearance> = context.dataStore.data
        .map { preferences ->
            val raw = preferences[COUNTER_APPEARANCE_KEY]
            if (raw != null) {
                try {
                    com.reeltrak.app.domain.models.CounterAppearance.valueOf(raw)
                } catch (e: Exception) {
                    com.reeltrak.app.domain.models.CounterAppearance.LIGHT
                }
            } else {
                when (preferences[COUNTER_THEME_MODE_KEY]) {
                    com.reeltrak.app.domain.models.ThemeMode.DARK.name -> com.reeltrak.app.domain.models.CounterAppearance.DARK
                    else -> com.reeltrak.app.domain.models.CounterAppearance.LIGHT
                }
            }
        }.distinctUntilChanged()

    override suspend fun setCounterAppearance(appearance: com.reeltrak.app.domain.models.CounterAppearance) {
        context.dataStore.edit { preferences ->
            preferences[COUNTER_APPEARANCE_KEY] = appearance.name
            preferences[COUNTER_THEME_MODE_KEY] = if (appearance == com.reeltrak.app.domain.models.CounterAppearance.DARK) {
                com.reeltrak.app.domain.models.ThemeMode.DARK.name
            } else {
                com.reeltrak.app.domain.models.ThemeMode.LIGHT.name
            }
        }
    }

    override val hasSeenStrictModeOnboarding: Flow<Boolean> = context.dataStore.data
        .map { it[HAS_SEEN_STRICT_MODE_ONBOARDING_KEY] ?: false }
        .distinctUntilChanged()

    override suspend fun setHasSeenStrictModeOnboarding(hasSeen: Boolean) {
        context.dataStore.edit { it[HAS_SEEN_STRICT_MODE_ONBOARDING_KEY] = hasSeen }
    }

    override val isStrictModeCommitted: Flow<Boolean> = context.dataStore.data
        .map { prefs ->
            prefs[STRICT_MODE_COMMITTED_KEY] ?: (prefs[HAS_SEEN_STRICT_MODE_ONBOARDING_KEY] == true || prefs[STRICT_MODE_LOCKED_KEY] == true)
        }
        .distinctUntilChanged()

    override val strictModeScrollingLimitMinutes: Flow<Int> = context.dataStore.data
        .map { (it[STRICT_MODE_SCROLLING_LIMIT_MIN_KEY] ?: 20).coerceIn(5, 60) }
        .distinctUntilChanged()

    override val strictModeCooldownMinutes: Flow<Int> = context.dataStore.data
        .map { prefs ->
            val defaultCooldown = if (prefs[STRICT_MODE_COMMITTED_KEY] == true) 30 else 20
            (prefs[STRICT_MODE_COOLDOWN_MIN_KEY] ?: defaultCooldown).coerceIn(5, 180)
        }
        .distinctUntilChanged()

    override suspend fun saveStrictModeCommitment(scrollingLimitMinutes: Int, cooldownMinutes: Int) {
        val validScrolling = scrollingLimitMinutes.coerceIn(5, 60)
        val validCooldown = cooldownMinutes.coerceIn(5, 180)
        context.dataStore.edit { prefs ->
            if (prefs[STRICT_MODE_COMMITTED_KEY] == true) {
                return@edit // One-time commitment: never overwrite once committed
            }
            prefs[STRICT_MODE_SCROLLING_LIMIT_MIN_KEY] = validScrolling
            prefs[STRICT_MODE_COOLDOWN_MIN_KEY] = validCooldown
            prefs[STRICT_MODE_COMMITTED_KEY] = true
            prefs[HAS_SEEN_STRICT_MODE_ONBOARDING_KEY] = true
        }
    }

    override suspend fun migrateLegacyStrictModeCommitmentIfNeeded() {
        context.dataStore.edit { prefs ->
            if (prefs[STRICT_MODE_COMMITTED_KEY] == null &&
                (prefs[HAS_SEEN_STRICT_MODE_ONBOARDING_KEY] == true || prefs[STRICT_MODE_LOCKED_KEY] == true)
            ) {
                prefs[STRICT_MODE_SCROLLING_LIMIT_MIN_KEY] = 20
                prefs[STRICT_MODE_COOLDOWN_MIN_KEY] = 20
                prefs[STRICT_MODE_COMMITTED_KEY] = true
            }
        }
    }

    override val appThemeMode: Flow<com.reeltrak.app.domain.models.ThemeMode> = context.dataStore.data
        .map { preferences ->
            when (preferences[THEME_MODE_KEY]) {
                com.reeltrak.app.domain.models.ThemeMode.DARK.name -> com.reeltrak.app.domain.models.ThemeMode.DARK
                com.reeltrak.app.domain.models.ThemeMode.SYSTEM.name -> com.reeltrak.app.domain.models.ThemeMode.SYSTEM
                else -> com.reeltrak.app.domain.models.ThemeMode.LIGHT
            }
        }.distinctUntilChanged()

    override suspend fun setAppThemeMode(mode: com.reeltrak.app.domain.models.ThemeMode) {
        context.dataStore.edit { preferences ->
            preferences[THEME_MODE_KEY] = mode.name
        }
    }

    override val isInstagramTrackingEnabled: Flow<Boolean> = context.dataStore.data.map { it[INSTAGRAM_TRACKING_KEY] ?: true }.distinctUntilChanged()
    override suspend fun setInstagramTrackingEnabled(enabled: Boolean) {
        context.dataStore.edit { it[INSTAGRAM_TRACKING_KEY] = enabled }
    }

    override val isYouTubeTrackingEnabled: Flow<Boolean> = context.dataStore.data.map { it[YOUTUBE_TRACKING_KEY] ?: true }.distinctUntilChanged()
    override suspend fun setYouTubeTrackingEnabled(enabled: Boolean) {
        context.dataStore.edit { it[YOUTUBE_TRACKING_KEY] = enabled }
    }

    override val waterBubbleEnabled: Flow<Boolean> = context.dataStore.data.map { it[WATER_BUBBLE_ENABLED_KEY] ?: false }.distinctUntilChanged()
    override suspend fun setWaterBubbleEnabled(enabled: Boolean) {
        context.dataStore.edit { it[WATER_BUBBLE_ENABLED_KEY] = enabled }
    }

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    override val isDailyLimitEnabled: Flow<Boolean> = ReelCountAccountScope.currentFlow.flatMapLatest { scope ->
        context.dataStore.data.map { preferences ->
            val scopedPref = preferences[scopedBooleanKey(scope, "is_daily_limit_enabled")]
            val globalPref = preferences[IS_DAILY_LIMIT_ENABLED_KEY]
            if (scopedPref != null) {
                scopedPref
            } else if (globalPref != null) {
                globalPref
            } else {
                // If this is an existing user who previously had a configured limit > 0, preserve their limit
                val existingLimit = preferences[scopedIntKey(scope, "default_daily_limit")] ?: preferences[DEFAULT_DAILY_LIMIT_KEY] ?: -1
                if (existingLimit > 0) true else false
            }
        }
    }.distinctUntilChanged()

    override suspend fun setDailyLimitEnabled(enabled: Boolean) {
        val key = scopedBooleanKey(ReelCountAccountScope.current, "is_daily_limit_enabled")
        context.dataStore.edit { preferences ->
            preferences[key] = enabled
            preferences[IS_DAILY_LIMIT_ENABLED_KEY] = enabled
        }
    }

    override suspend fun setDailyLimitEnabledForScope(accountScope: String, enabled: Boolean) {
        val key = scopedBooleanKey(accountScope, "is_daily_limit_enabled")
        context.dataStore.edit { preferences ->
            preferences[key] = enabled
        }
    }

    private fun isExistingUserOrInstall(preferences: Preferences, scope: String): Boolean {
        // Lifecycle and onboarding markers indicating an existing installation or user history
        val firstRun = preferences[FIRST_RUN_DATE_KEY] ?: 0L
        if (firstRun > 0L) return true
        if (preferences[HAS_COMPLETED_ONBOARDING_KEY] == true) return true
        if (preferences[HAS_SEEN_STRICT_MODE_ONBOARDING_KEY] == true) return true
        if (preferences[HAS_COMPLETED_TOUR_KEY] == true) return true
        if (preferences[scopedBooleanKey(scope, "strict_mode_locked")] != null) return true
        if (preferences[STRICT_MODE_LOCKED_KEY] != null) return true
        if (preferences[LAST_STRICT_MODE_OFF_DATE_KEY] != null) return true
        if (preferences[LAST_LOCK_EPOCH_DAY_KEY] != null) return true
        if (preferences[scopedLongKey(scope, "last_lock_epoch_day")] != null) return true
        if (installationStateManager?.isAppUpdateOverExistingInstall() == true) return true
        if (installationStateManager?.hasInstallationMarker() == true) return true
        return false
    }

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    override val isStrictModeAutoDailyEnabled: Flow<Boolean> = ReelCountAccountScope.currentFlow.flatMapLatest { scope ->
        context.dataStore.data.map { preferences ->
            val scopedVal = preferences[scopedBooleanKey(scope, "strict_mode_auto_daily")]
            val globalVal = preferences[STRICT_MODE_AUTO_DAILY_KEY]
            if (scopedVal != null) {
                scopedVal
            } else if (globalVal != null) {
                globalVal
            } else {
                // On fresh installation, Strict Mode auto-activation is OFF by default.
                // For existing users with prior history (regardless of whether a Daily Limit was ever set),
                // preserve their prior automatic Strict Mode activation behavior.
                isExistingUserOrInstall(preferences, scope)
            }
        }
    }.distinctUntilChanged()

    override suspend fun setStrictModeAutoDailyEnabled(enabled: Boolean) {
        val key = scopedBooleanKey(ReelCountAccountScope.current, "strict_mode_auto_daily")
        context.dataStore.edit { preferences ->
            preferences[key] = enabled
            preferences[STRICT_MODE_AUTO_DAILY_KEY] = enabled
        }
    }

    override suspend fun setStrictModeAutoDailyEnabledForScope(accountScope: String, enabled: Boolean) {
        val key = scopedBooleanKey(accountScope, "strict_mode_auto_daily")
        context.dataStore.edit { preferences ->
            preferences[key] = enabled
        }
    }

    override val badge7UnlockTime: Flow<Long> = context.dataStore.data.map { it[BADGE_7_UNLOCK_TIME_KEY] ?: 0L }.distinctUntilChanged()
    override val badge30UnlockTime: Flow<Long> = context.dataStore.data.map { it[BADGE_30_UNLOCK_TIME_KEY] ?: 0L }.distinctUntilChanged()
    override val badge50UnlockTime: Flow<Long> = context.dataStore.data.map { it[BADGE_50_UNLOCK_TIME_KEY] ?: 0L }.distinctUntilChanged()
    override val badge100UnlockTime: Flow<Long> = context.dataStore.data.map { it[BADGE_100_UNLOCK_TIME_KEY] ?: 0L }.distinctUntilChanged()
    override val badge365UnlockTime: Flow<Long> = context.dataStore.data.map { it[BADGE_365_UNLOCK_TIME_KEY] ?: 0L }.distinctUntilChanged()

    override val badge7DialogShown: Flow<Boolean> = context.dataStore.data.map { it[BADGE_7_DIALOG_SHOWN_KEY] ?: false }.distinctUntilChanged()
    override val badge30DialogShown: Flow<Boolean> = context.dataStore.data.map { it[BADGE_30_DIALOG_SHOWN_KEY] ?: false }.distinctUntilChanged()
    override val badge50DialogShown: Flow<Boolean> = context.dataStore.data.map { it[BADGE_50_DIALOG_SHOWN_KEY] ?: false }.distinctUntilChanged()
    override val badge100DialogShown: Flow<Boolean> = context.dataStore.data.map { it[BADGE_100_DIALOG_SHOWN_KEY] ?: false }.distinctUntilChanged()
    override val badge365DialogShown: Flow<Boolean> = context.dataStore.data.map { it[BADGE_365_DIALOG_SHOWN_KEY] ?: false }.distinctUntilChanged()

    override suspend fun setBadgeUnlockTime(milestone: Int, time: Long) {
        context.dataStore.edit { preferences ->
            when (milestone) {
                7 -> preferences[BADGE_7_UNLOCK_TIME_KEY] = time
                30 -> preferences[BADGE_30_UNLOCK_TIME_KEY] = time
                50 -> preferences[BADGE_50_UNLOCK_TIME_KEY] = time
                100 -> preferences[BADGE_100_UNLOCK_TIME_KEY] = time
                365 -> preferences[BADGE_365_UNLOCK_TIME_KEY] = time
            }
        }
    }

    override suspend fun setBadgeDialogShown(milestone: Int, shown: Boolean) {
        context.dataStore.edit { preferences ->
            when (milestone) {
                7 -> preferences[BADGE_7_DIALOG_SHOWN_KEY] = shown
                30 -> preferences[BADGE_30_DIALOG_SHOWN_KEY] = shown
                50 -> preferences[BADGE_50_DIALOG_SHOWN_KEY] = shown
                100 -> preferences[BADGE_100_DIALOG_SHOWN_KEY] = shown
                365 -> preferences[BADGE_365_DIALOG_SHOWN_KEY] = shown
            }
        }
    }

    override val authSession: Flow<com.reeltrak.app.core.auth.UserAuthData?> = context.dataStore.data.map { preferences ->
        val email = preferences[AUTH_EMAIL_KEY]
        if (!email.isNullOrBlank()) {
            com.reeltrak.app.core.auth.UserAuthData(
                email = email,
                displayName = preferences[AUTH_DISPLAY_NAME_KEY] ?: "",
                profilePictureUri = preferences[AUTH_PROFILE_PICTURE_URI_KEY] ?: ""
            )
        } else {
            null
        }
    }.distinctUntilChanged()

    override suspend fun saveAuthSession(userData: com.reeltrak.app.core.auth.UserAuthData) {
        context.dataStore.edit { preferences ->
            // Migration: proactively remove any legacy auth_id_token
            preferences.remove(LEGACY_AUTH_ID_TOKEN_KEY)
            preferences[AUTH_EMAIL_KEY] = userData.email
            preferences[AUTH_DISPLAY_NAME_KEY] = userData.displayName
            preferences[AUTH_PROFILE_PICTURE_URI_KEY] = userData.profilePictureUri
        }
    }

    override suspend fun clearAuthSession() {
        context.dataStore.edit { preferences ->
            preferences.remove(LEGACY_AUTH_ID_TOKEN_KEY)
            preferences.remove(AUTH_EMAIL_KEY)
            preferences.remove(AUTH_DISPLAY_NAME_KEY)
            preferences.remove(AUTH_PROFILE_PICTURE_URI_KEY)
            preferences.remove(LAST_BACKUP_TIME_KEY)
            preferences.remove(CURRENT_BACKUP_REQUEST_ID_KEY)
            preferences.remove(CURRENT_RESTORE_REQUEST_ID_KEY)
            preferences.remove(LAST_RESTORE_TIME_KEY)
            preferences.remove(LAST_BACKUP_STATUS_KEY)
        }
    }

    override suspend fun clearAllPreferences() {
        context.dataStore.edit { preferences ->
            val activeBackupId = preferences[CURRENT_BACKUP_REQUEST_ID_KEY]
            val activeRestoreId = preferences[CURRENT_RESTORE_REQUEST_ID_KEY]
            val accountSettings = preferences.asMap()
                .filterKeys { it.name.startsWith("account_") }
            preferences.clear()
            // Preserve active in-flight recovery identifiers across preference resets
            if (activeBackupId != null) {
                preferences[CURRENT_BACKUP_REQUEST_ID_KEY] = activeBackupId
            }
            if (activeRestoreId != null) {
                preferences[CURRENT_RESTORE_REQUEST_ID_KEY] = activeRestoreId
            }
            accountSettings.forEach { (key, value) ->
                when (value) {
                    is Int -> preferences[intPreferencesKey(key.name)] = value
                    is Long -> preferences[longPreferencesKey(key.name)] = value
                    is Boolean -> preferences[booleanPreferencesKey(key.name)] = value
                    is String -> preferences[stringPreferencesKey(key.name)] = value
                }
            }
        }
    }

    override val isFreeMode: Flow<Boolean> = context.dataStore.data.map { preferences ->
        preferences[KEY_IS_FREE_MODE] ?: false
    }.distinctUntilChanged()

    override suspend fun setFreeMode(enabled: Boolean) {
        context.dataStore.edit { preferences ->
            preferences[KEY_IS_FREE_MODE] = enabled
        }
    }

    override val hasMigratedToServer: Flow<Boolean> = context.dataStore.data.map { preferences ->
        preferences[HAS_MIGRATED_TO_SERVER_KEY] ?: false
    }.distinctUntilChanged()

    override suspend fun setHasMigratedToServer(migrated: Boolean) {
        context.dataStore.edit { preferences ->
            preferences[HAS_MIGRATED_TO_SERVER_KEY] = migrated
        }
    }

    override suspend fun getAllPreferencesSync(): Map<String, Any> {
        val prefs = context.dataStore.data.first()
        val result = mutableMapOf<String, Any>()
        val accountScopedExportKeys = setOf(
            DEFAULT_DAILY_LIMIT_KEY.name,
            DAILY_LIMIT_LOCKED_KEY.name,
            STRICT_MODE_LOCKED_KEY.name,
            LAST_STRICT_MODE_OFF_DATE_KEY.name,
            LAST_LOCK_EPOCH_DAY_KEY.name,
            LAST_LIMIT_CHANGE_DATE_KEY.name
        )
        
        for ((key, value) in prefs.asMap()) {
            // Skip auth identity and legacy token keys
            if (key.name != LEGACY_AUTH_ID_TOKEN_KEY.name && 
                key.name != AUTH_EMAIL_KEY.name && 
                key.name != AUTH_DISPLAY_NAME_KEY.name && 
                key.name != AUTH_PROFILE_PICTURE_URI_KEY.name &&
                key.name != HAS_COMPLETED_ONBOARDING_KEY.name &&
                key.name != ONBOARDING_STEP_KEY.name &&
                key.name != HAS_COMPLETED_TOUR_KEY.name &&
                !key.name.startsWith("account_") &&
                key.name !in accountScopedExportKeys) {
                result[key.name] = value
            }
        }
        val scope = ReelCountAccountScope.current
        (prefs[scopedIntKey(scope, "default_daily_limit")] ?: prefs[DEFAULT_DAILY_LIMIT_KEY])?.let { result[DEFAULT_DAILY_LIMIT_KEY.name] = it }
        (prefs[scopedBooleanKey(scope, "daily_limit_locked")] ?: prefs[DAILY_LIMIT_LOCKED_KEY])?.let { result[DAILY_LIMIT_LOCKED_KEY.name] = it }
        (prefs[scopedBooleanKey(scope, "strict_mode_locked")] ?: prefs[STRICT_MODE_LOCKED_KEY])?.let { result[STRICT_MODE_LOCKED_KEY.name] = it }
        (prefs[scopedStringKey(scope, "last_strict_mode_off_date")] ?: prefs[LAST_STRICT_MODE_OFF_DATE_KEY])?.let { result[LAST_STRICT_MODE_OFF_DATE_KEY.name] = it }
        (prefs[scopedLongKey(scope, "last_lock_epoch_day")] ?: prefs[LAST_LOCK_EPOCH_DAY_KEY])?.let { result[LAST_LOCK_EPOCH_DAY_KEY.name] = it }
        (prefs[scopedLongKey(scope, "last_limit_change_date")] ?: prefs[LAST_LIMIT_CHANGE_DATE_KEY])?.let { result[LAST_LIMIT_CHANGE_DATE_KEY.name] = it }
        return result
    }

    override suspend fun restorePreferences(cloudData: Map<String, Any>) {
        context.dataStore.edit { preferences ->
            cloudData.forEach { (keyName, value) ->
                when (keyName) {
                    "daily_intent", "default_daily_limit" -> {
                        val key = if (keyName == "default_daily_limit") {
                            scopedIntKey(ReelCountAccountScope.current, "default_daily_limit")
                        } else {
                            intPreferencesKey(keyName)
                        }
                        preferences[key] = (value as? Number)?.toInt() ?: 0
                    }
                    "first_run_date", "goal_set_date", "last_lock_epoch_day", 
                    "last_limit_change_date", "last_daily_summary_date",
                    "badge_7_unlock_time", "badge_30_unlock_time", "badge_50_unlock_time", 
                    "badge_100_unlock_time", "badge_365_unlock_time" -> {
                        val key = if (keyName == "last_lock_epoch_day" || keyName == "last_limit_change_date") {
                            scopedLongKey(ReelCountAccountScope.current, keyName)
                        } else {
                            longPreferencesKey(keyName)
                        }
                        preferences[key] = (value as? Number)?.toLong() ?: 0L
                    }
                    "daily_limit_locked", "strict_mode_locked",
                    "badge_7_dialog_shown", "badge_30_dialog_shown", "badge_50_dialog_shown", 
                    "badge_100_dialog_shown", "badge_365_dialog_shown" -> {
                        val key = if (keyName == "daily_limit_locked" || keyName == "strict_mode_locked") {
                            scopedBooleanKey(ReelCountAccountScope.current, keyName)
                        } else {
                            booleanPreferencesKey(keyName)
                        }
                        preferences[key] = value as? Boolean ?: false
                    }
                    "theme_mode" -> {
                        preferences[THEME_MODE_KEY] = value as? String ?: ""
                    }
                    "counter_appearance" -> {
                        (value as? String)?.let { preferences[COUNTER_APPEARANCE_KEY] = it }
                    }
                    "counter_theme_mode" -> {
                        (value as? String)?.let { preferences[COUNTER_THEME_MODE_KEY] = it }
                    }
                    "instagram_tracking_enabled" -> {
                        preferences[INSTAGRAM_TRACKING_KEY] = value as? Boolean ?: true
                    }
                    "youtube_tracking_enabled" -> {
                        preferences[YOUTUBE_TRACKING_KEY] = value as? Boolean ?: true
                    }
                    "water_bubble_enabled" -> {
                        preferences[WATER_BUBBLE_ENABLED_KEY] = value as? Boolean ?: false
                    }
                    "is_daily_limit_enabled" -> {
                        preferences[IS_DAILY_LIMIT_ENABLED_KEY] = value as? Boolean ?: true
                    }
                    "last_strict_mode_off_date" -> {
                        preferences[scopedStringKey(ReelCountAccountScope.current, keyName)] = value as? String ?: ""
                    }
                }
            }
        }
    }
}
