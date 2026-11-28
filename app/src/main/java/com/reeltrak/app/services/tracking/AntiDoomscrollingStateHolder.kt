package com.reeltrak.app.services.tracking

import android.content.Context
import android.content.SharedPreferences
import android.os.SystemClock
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.time.LocalDate
import javax.inject.Inject
import javax.inject.Singleton

data class AntiDoomscrollingUiState(
    val isStrictModeActive: Boolean = false,
    val accumulatedViewingTimeMs: Long = 0L,
    val viewingTimeLimitMs: Long = CumulativeReelsViewingTimerManager.VIEWING_TIME_LIMIT_MS,
    val isCurrentlyViewing: Boolean = false,
    val isCooldownActive: Boolean = false,
    val isEjectionPending: Boolean = false,
    val cooldownStartWallClockMs: Long? = null,
    val dailyScrollingDurationMs: Long = 0L,
    val dailySessionsCount: Int = 0
)

/**
 * Base state holder for live Anti-Doomscrolling timer state and daily cumulative scrolling
 * duration for a single platform. Each platform subclass uses isolated SharedPreferences.
 */
open class PlatformAntiDoomscrollingStateHolder(
    private val context: Context,
    dailyPrefsName: String,
    private val timerPrefsName: String
) {
    companion object {
        private const val KEY_DATE = "daily_date"
        private const val KEY_DAILY_DURATION_MS = "daily_duration_ms"
        private const val KEY_DAILY_SESSIONS_COUNT = "daily_sessions_count"
        private const val KEY_LAST_SESSION_END_WALL_MS = "last_session_end_wall_ms"
    }

    private val dailyPrefs: SharedPreferences =
        context.getSharedPreferences(dailyPrefsName, Context.MODE_PRIVATE)

    private val lock = Any()
    private var activeDailySessionStartElapsedMs: Long? = null

    private val _uiState = MutableStateFlow(loadInitialState())
    val uiState: StateFlow<AntiDoomscrollingUiState> = _uiState.asStateFlow()

    private fun loadInitialState(): AntiDoomscrollingUiState {
        val timerStore = SharedPreferencesReelsTimerStore(context, timerPrefsName)
        val persisted = timerStore.loadState()
        val (dailyDuration, dailySessions) = loadDailyStatsLocked()

        val nowElapsed = try {
            SystemClock.elapsedRealtime()
        } catch (_: Throwable) {
            0L
        }
        val cooldownActive = persisted?.cooldownActive == true &&
            (persisted.cooldownDeadlineRealtimeMs == null || nowElapsed < persisted.cooldownDeadlineRealtimeMs)

        return AntiDoomscrollingUiState(
            accumulatedViewingTimeMs = persisted?.accumulatedViewingTimeMs ?: 0L,
            isCooldownActive = cooldownActive,
            isEjectionPending = persisted?.ejectionPending ?: false,
            cooldownStartWallClockMs = persisted?.cooldownStartWallClockMs,
            dailyScrollingDurationMs = dailyDuration,
            dailySessionsCount = dailySessions
        )
    }

    private fun loadDailyStatsLocked(): Pair<Long, Int> {
        val today = LocalDate.now().toString()
        val savedDate = dailyPrefs.getString(KEY_DATE, null)
        if (savedDate != today) {
            dailyPrefs.edit()
                .putString(KEY_DATE, today)
                .putLong(KEY_DAILY_DURATION_MS, 0L)
                .putInt(KEY_DAILY_SESSIONS_COUNT, 0)
                .apply()
            return 0L to 0
        }
        val duration = dailyPrefs.getLong(KEY_DAILY_DURATION_MS, 0L)
        val sessions = dailyPrefs.getInt(KEY_DAILY_SESSIONS_COUNT, 0)
        return duration to sessions
    }

    fun updateFromTimerManager(
        isStrictModeActive: Boolean,
        accumulatedViewingTimeMs: Long,
        isCurrentlyViewing: Boolean,
        isCooldownActive: Boolean,
        isEjectionPending: Boolean,
        cooldownStartWallClockMs: Long?,
        viewingTimeLimitMs: Long = CumulativeReelsViewingTimerManager.VIEWING_TIME_LIMIT_MS
    ) {
        synchronized(lock) {
            val (dailyDuration, dailySessions) = loadDailyStatsLocked()
            val liveDailyDuration = dailyDuration + (activeDailySessionStartElapsedMs?.let {
                (SystemClock.elapsedRealtime() - it).coerceAtLeast(0L)
            } ?: 0L)

            _uiState.update {
                it.copy(
                    isStrictModeActive = isStrictModeActive,
                    accumulatedViewingTimeMs = accumulatedViewingTimeMs,
                    viewingTimeLimitMs = viewingTimeLimitMs,
                    isCurrentlyViewing = isCurrentlyViewing,
                    isCooldownActive = isCooldownActive,
                    isEjectionPending = isEjectionPending,
                    cooldownStartWallClockMs = cooldownStartWallClockMs,
                    dailyScrollingDurationMs = liveDailyDuration,
                    dailySessionsCount = dailySessions
                )
            }
        }
    }

    fun onDailyViewingStarted(nowElapsedMs: Long = SystemClock.elapsedRealtime()) {
        synchronized(lock) {
            val (dailyDuration, dailySessions) = loadDailyStatsLocked()
            if (activeDailySessionStartElapsedMs == null) {
                activeDailySessionStartElapsedMs = nowElapsedMs
                val newSessions = dailySessions + 1
                dailyPrefs.edit()
                    .putInt(KEY_DAILY_SESSIONS_COUNT, newSessions)
                    .apply()
                _uiState.update {
                    it.copy(
                        isCurrentlyViewing = true,
                        dailyScrollingDurationMs = dailyDuration,
                        dailySessionsCount = newSessions
                    )
                }
            }
        }
    }

    fun onDailyViewingPaused(nowElapsedMs: Long = SystemClock.elapsedRealtime(), nowWallMs: Long = System.currentTimeMillis()) {
        synchronized(lock) {
            val startElapsed = activeDailySessionStartElapsedMs ?: return
            activeDailySessionStartElapsedMs = null
            val sessionDelta = (nowElapsedMs - startElapsed).coerceAtLeast(0L)
            val (dailyDuration, dailySessions) = loadDailyStatsLocked()
            val updatedDuration = dailyDuration + sessionDelta
            dailyPrefs.edit()
                .putLong(KEY_DAILY_DURATION_MS, updatedDuration)
                .putLong(KEY_LAST_SESSION_END_WALL_MS, nowWallMs)
                .apply()
            _uiState.update {
                it.copy(
                    isCurrentlyViewing = false,
                    dailyScrollingDurationMs = updatedDuration,
                    dailySessionsCount = dailySessions
                )
            }
        }
    }

    fun getCurrentDailyDurationMs(nowElapsedMs: Long = SystemClock.elapsedRealtime()): Long {
        synchronized(lock) {
            val (dailyDuration, _) = loadDailyStatsLocked()
            val activeDelta = activeDailySessionStartElapsedMs?.let {
                (nowElapsedMs - it).coerceAtLeast(0L)
            } ?: 0L
            return dailyDuration + activeDelta
        }
    }

    fun getLastSessionEndWallMs(): Long {
        return dailyPrefs.getLong(KEY_LAST_SESSION_END_WALL_MS, 0L)
    }
}

@Singleton
class AntiDoomscrollingStateHolder @Inject constructor(
    @ApplicationContext context: Context
) : PlatformAntiDoomscrollingStateHolder(
    context = context,
    dailyPrefsName = "daily_scrolling_activity_prefs",
    timerPrefsName = SharedPreferencesReelsTimerStore.PREFS_NAME
)

@Singleton
class YouTubeShortsAntiDoomscrollingStateHolder @Inject constructor(
    @ApplicationContext context: Context
) : PlatformAntiDoomscrollingStateHolder(
    context = context,
    dailyPrefsName = "youtube_shorts_daily_scrolling_activity_prefs",
    timerPrefsName = "strict_mode_youtube_shorts_viewing_timer_prefs"
)
