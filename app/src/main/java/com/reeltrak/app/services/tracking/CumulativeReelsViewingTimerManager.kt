package com.reeltrak.app.services.tracking

import android.content.Context
import android.content.SharedPreferences
import android.os.SystemClock
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Clock abstraction to facilitate deterministic unit testing with monotonic and wall-clock times.
 */
interface ReelsTimerClock {
    fun elapsedRealtime(): Long
    fun currentTimeMillis(): Long
}

object DefaultReelsTimerClock : ReelsTimerClock {
    override fun elapsedRealtime(): Long {
        return try {
            SystemClock.elapsedRealtime()
        } catch (_: Throwable) {
            0L
        }
    }

    override fun currentTimeMillis(): Long = System.currentTimeMillis()
}

/**
 * Interface for dispatching motivational cooldown notifications and ejection notifications.
 */
interface CooldownNotificationDispatcher {
    fun showIntroductoryNotification()
    fun showMotivationalNotification(index: Int)
    fun showEjectionNotification(ejectionType: com.reeltrak.app.services.notifications.EjectionType, ejectionId: String) {
        // Default no-op for mock compatibility
    }
}

/**
 * Minimal state persisted for recovery across process death and device restart.
 */
data class ReelsTimerPersistedState(
    val accumulatedViewingTimeMs: Long = 0L,
    val lastActiveRealtimeMs: Long = 0L,
    val lastActiveWallClockMs: Long = 0L,
    val breakStartRealtimeMs: Long? = null,
    val breakStartWallClockMs: Long? = null,
    val cooldownActive: Boolean = false,
    val cooldownStartRealtimeMs: Long? = null,
    val cooldownStartWallClockMs: Long? = null,
    val cooldownDeadlineRealtimeMs: Long? = null,
    val cooldownDeadlineWallClockMs: Long? = null,
    val lastBootAnchorMs: Long = 0L,
    val ejectionPending: Boolean = false,
    val cooldownIntroductoryShown: Boolean = false,
    val cooldownMotivationalIndex: Int = 0
)

/**
 * Persistence store abstraction.
 */
interface ReelsTimerPersistenceStore {
    fun saveState(state: ReelsTimerPersistedState)
    fun loadState(): ReelsTimerPersistedState?
    fun clearState()
}

/**
 * In-memory implementation of [ReelsTimerPersistenceStore] for testing.
 */
class InMemoryReelsTimerStore : ReelsTimerPersistenceStore {
    private var currentState: ReelsTimerPersistedState? = null

    override fun saveState(state: ReelsTimerPersistedState) {
        currentState = state.copy()
    }

    override fun loadState(): ReelsTimerPersistedState? = currentState?.copy()

    override fun clearState() {
        currentState = null
    }
}

/**
 * SharedPreferences implementation of [ReelsTimerPersistenceStore].
 */
class SharedPreferencesReelsTimerStore(
    context: Context,
    prefsName: String = PREFS_NAME
) : ReelsTimerPersistenceStore {
    companion object {
        const val PREFS_NAME = "strict_mode_reels_viewing_timer_prefs"
        private const val KEY_ACCUMULATED_MS = "accumulated_viewing_time_ms"
        private const val KEY_LAST_ACTIVE_REALTIME = "last_active_realtime_ms"
        private const val KEY_LAST_ACTIVE_WALL = "last_active_wall_ms"
        private const val KEY_BREAK_START_REALTIME = "break_start_realtime_ms"
        private const val KEY_BREAK_START_WALL = "break_start_wall_ms"
        private const val KEY_COOLDOWN_ACTIVE = "cooldown_active"
        private const val KEY_COOLDOWN_START_REALTIME = "cooldown_start_realtime_ms"
        private const val KEY_COOLDOWN_START_WALL = "cooldown_start_wall_ms"
        private const val KEY_COOLDOWN_DEADLINE_REALTIME = "cooldown_deadline_realtime_ms"
        private const val KEY_COOLDOWN_DEADLINE_WALL = "cooldown_deadline_wall_ms"
        private const val KEY_BOOT_ANCHOR = "last_boot_anchor_ms"
        private const val KEY_EJECTION_PENDING = "ejection_pending"
        private const val KEY_COOLDOWN_INTRO_SHOWN = "cooldown_intro_shown"
        private const val KEY_COOLDOWN_MOTIVATIONAL_INDEX = "cooldown_motivational_index"
    }

    private val prefs: SharedPreferences = context.getSharedPreferences(prefsName, Context.MODE_PRIVATE)

    override fun saveState(state: ReelsTimerPersistedState) {
        prefs.edit()
            .putLong(KEY_ACCUMULATED_MS, state.accumulatedViewingTimeMs)
            .putLong(KEY_LAST_ACTIVE_REALTIME, state.lastActiveRealtimeMs)
            .putLong(KEY_LAST_ACTIVE_WALL, state.lastActiveWallClockMs)
            .apply {
                if (state.breakStartRealtimeMs != null) putLong(KEY_BREAK_START_REALTIME, state.breakStartRealtimeMs)
                else remove(KEY_BREAK_START_REALTIME)

                if (state.breakStartWallClockMs != null) putLong(KEY_BREAK_START_WALL, state.breakStartWallClockMs)
                else remove(KEY_BREAK_START_WALL)

                putBoolean(KEY_COOLDOWN_ACTIVE, state.cooldownActive)

                if (state.cooldownStartRealtimeMs != null) putLong(KEY_COOLDOWN_START_REALTIME, state.cooldownStartRealtimeMs)
                else remove(KEY_COOLDOWN_START_REALTIME)

                if (state.cooldownStartWallClockMs != null) putLong(KEY_COOLDOWN_START_WALL, state.cooldownStartWallClockMs)
                else remove(KEY_COOLDOWN_START_WALL)

                if (state.cooldownDeadlineRealtimeMs != null) putLong(KEY_COOLDOWN_DEADLINE_REALTIME, state.cooldownDeadlineRealtimeMs)
                else remove(KEY_COOLDOWN_DEADLINE_REALTIME)

                if (state.cooldownDeadlineWallClockMs != null) putLong(KEY_COOLDOWN_DEADLINE_WALL, state.cooldownDeadlineWallClockMs)
                else remove(KEY_COOLDOWN_DEADLINE_WALL)

                putLong(KEY_BOOT_ANCHOR, state.lastBootAnchorMs)
                putBoolean(KEY_EJECTION_PENDING, state.ejectionPending)
                putBoolean(KEY_COOLDOWN_INTRO_SHOWN, state.cooldownIntroductoryShown)
                putInt(KEY_COOLDOWN_MOTIVATIONAL_INDEX, state.cooldownMotivationalIndex)
            }
            .apply()
    }

    override fun loadState(): ReelsTimerPersistedState? {
        if (!prefs.contains(KEY_ACCUMULATED_MS) && !prefs.contains(KEY_COOLDOWN_ACTIVE) && !prefs.contains(KEY_EJECTION_PENDING)) {
            return null
        }
        val accumulated = prefs.getLong(KEY_ACCUMULATED_MS, 0L)
        val lastActiveRealtime = prefs.getLong(KEY_LAST_ACTIVE_REALTIME, 0L)
        val lastActiveWall = prefs.getLong(KEY_LAST_ACTIVE_WALL, 0L)
        val breakRealtime = if (prefs.contains(KEY_BREAK_START_REALTIME)) prefs.getLong(KEY_BREAK_START_REALTIME, 0L) else null
        val breakWall = if (prefs.contains(KEY_BREAK_START_WALL)) prefs.getLong(KEY_BREAK_START_WALL, 0L) else null
        val cooldownActive = prefs.getBoolean(KEY_COOLDOWN_ACTIVE, false)
        val cooldownStartRealtime = if (prefs.contains(KEY_COOLDOWN_START_REALTIME)) prefs.getLong(KEY_COOLDOWN_START_REALTIME, 0L) else null
        val cooldownStartWall = if (prefs.contains(KEY_COOLDOWN_START_WALL)) prefs.getLong(KEY_COOLDOWN_START_WALL, 0L) else null
        val cooldownDeadlineRealtime = if (prefs.contains(KEY_COOLDOWN_DEADLINE_REALTIME)) prefs.getLong(KEY_COOLDOWN_DEADLINE_REALTIME, 0L) else null
        val cooldownDeadlineWall = if (prefs.contains(KEY_COOLDOWN_DEADLINE_WALL)) prefs.getLong(KEY_COOLDOWN_DEADLINE_WALL, 0L) else null
        val bootAnchor = prefs.getLong(KEY_BOOT_ANCHOR, 0L)
        val ejectionPending = prefs.getBoolean(KEY_EJECTION_PENDING, false)
        val cooldownIntroShown = prefs.getBoolean(KEY_COOLDOWN_INTRO_SHOWN, false)
        val cooldownMotivationalIndex = prefs.getInt(KEY_COOLDOWN_MOTIVATIONAL_INDEX, 0)

        return ReelsTimerPersistedState(
            accumulatedViewingTimeMs = accumulated,
            lastActiveRealtimeMs = lastActiveRealtime,
            lastActiveWallClockMs = lastActiveWall,
            breakStartRealtimeMs = breakRealtime,
            breakStartWallClockMs = breakWall,
            cooldownActive = cooldownActive,
            cooldownStartRealtimeMs = cooldownStartRealtime,
            cooldownStartWallClockMs = cooldownStartWall,
            cooldownDeadlineRealtimeMs = cooldownDeadlineRealtime,
            cooldownDeadlineWallClockMs = cooldownDeadlineWall,
            lastBootAnchorMs = bootAnchor,
            ejectionPending = ejectionPending,
            cooldownIntroductoryShown = cooldownIntroShown,
            cooldownMotivationalIndex = cooldownMotivationalIndex
        )
    }

    override fun clearState() {
        prefs.edit().clear().apply()
    }
}

/**
 * Manages the Cumulative Reels Viewing Timer, Break Timer, and Post-Ejection Cooldown Timer under Strict Mode.
 *
 * Rules:
 * - Active Reels Viewing Timer: accumulates actual viewing time on Instagram Reels (limit = 20 minutes = 1,200,000 ms).
 * - Break Timer: starts upon leaving Reels. Returning within < 10 minutes preserves accumulated viewing time.
 *   Being away for >= 10 minutes (600,000 ms) resets accumulated viewing time to zero and clears pending ejection.
 * - Pending Ejection: reaching 20:00 does not immediately eject; allows finishing the current Reel and ejects
 *   at the next genuine Reel increment/transition.
 * - Post-Ejection Cooldown: 20-minute (1,200,000 ms) restriction starting on actual ejection.
 *   Attempts to enter Reels during cooldown are blocked.
 * - Motivational Cooldown Notifications: displayed when the user attempts to enter Reels during active cooldown,
 *   rotating through 5 messages after an initial introductory alert.
 * - Operates ONLY when Strict Mode is enabled.
 */
class CumulativeReelsViewingTimerManager(
    private val clock: ReelsTimerClock = DefaultReelsTimerClock,
    private val persistenceStore: ReelsTimerPersistenceStore,
    private val coroutineScope: CoroutineScope,
    private val notificationDispatcher: CooldownNotificationDispatcher? = null,
    private val stateHolder: PlatformAntiDoomscrollingStateHolder? = null,
    private val onTriggerEjection: () -> Unit
) {
    companion object {
        const val VIEWING_TIME_LIMIT_MS = 20 * 60 * 1000L  // 20 minutes (1,200,000 ms)
        const val BREAK_LIMIT_MS = 10 * 60 * 1000L          // 10 minutes (600,000 ms)
        const val COOLDOWN_LIMIT_MS = 20 * 60 * 1000L       // 20 minutes (1,200,000 ms)
        private const val TAG = "ReelsTimerEnforcement"

        fun calculateInactivityResetMinutes(scrollingMinutes: Int, cooldownMinutes: Int): Int {
            return minOf(60, maxOf(15, scrollingMinutes + cooldownMinutes))
        }
    }

    @Volatile
    private var viewingTimeLimitMs: Long = VIEWING_TIME_LIMIT_MS

    @Volatile
    private var breakLimitMs: Long = BREAK_LIMIT_MS

    @Volatile
    private var cooldownLimitMs: Long = COOLDOWN_LIMIT_MS

    fun updateLimits(scrollingLimitMinutes: Int, cooldownMinutes: Int) {
        val validScrolling = scrollingLimitMinutes.coerceIn(5, 60)
        val validCooldown = cooldownMinutes.coerceIn(5, 180)
        val resetMin = calculateInactivityResetMinutes(validScrolling, validCooldown)
        synchronized(lock) {
            viewingTimeLimitMs = validScrolling * 60_000L
            cooldownLimitMs = validCooldown * 60_000L
            breakLimitMs = resetMin * 60_000L
            notifyStateHolderLocked()
        }
    }

    private val lock = Any()

    @Volatile
    var isStrictModeEnabled: Boolean = false
        private set

    @Volatile
    private var isCurrentlyViewing: Boolean = false

    @Volatile
    private var accumulatedViewingTimeMs: Long = 0L

    @Volatile
    private var currentViewingSessionStartRealtimeMs: Long = 0L

    @Volatile
    private var breakStartRealtimeMs: Long? = null

    @Volatile
    private var breakStartWallClockMs: Long? = null

    @Volatile
    private var isEjectionPending: Boolean = false

    @Volatile
    private var isBoundaryEjectionArmed: Boolean = false

    @Volatile
    private var cooldownActive: Boolean = false

    @Volatile
    private var cooldownStartRealtimeMs: Long? = null

    @Volatile
    private var cooldownStartWallClockMs: Long? = null

    @Volatile
    private var cooldownDeadlineRealtimeMs: Long? = null

    @Volatile
    private var cooldownDeadlineWallClockMs: Long? = null

    @Volatile
    private var cooldownIntroductoryShown: Boolean = false

    @Volatile
    private var cooldownMotivationalIndex: Int = 0

    @Volatile
    private var hasExitedSinceLastCooldownAttempt: Boolean = false

    @Volatile
    private var hasTriggeredViewingLimitEjection: Boolean = false

    @Volatile
    private var lastKnownRealtimeMs: Long = 0L

    @Volatile
    private var lastKnownWallClockMs: Long = 0L

    @Volatile
    private var lastBootAnchorMs: Long = 0L

    private var ejectionJob: Job? = null
    private var breakJob: Job? = null
    private var cooldownJob: Job? = null

    init {
        loadPersistedState()
    }

    /**
     * Toggles Strict Mode.
     * When Strict Mode is disabled, safely cleans up all temporary state.
     * When enabled, starts fresh (if toggled from disabled) or retains valid session across process recovery.
     */
    fun setStrictModeEnabled(enabled: Boolean) = synchronized(lock) {
        Log.i(TAG, "[STRICT_MODE_TOGGLED] setStrictModeEnabled: $enabled (was $isStrictModeEnabled)")
        if (isStrictModeEnabled == enabled) return
        if (!enabled) {
            isStrictModeEnabled = false
            cancelScheduledJobsLocked()
            isCurrentlyViewing = false
            accumulatedViewingTimeMs = 0L
            isEjectionPending = false
            isBoundaryEjectionArmed = false
            breakStartRealtimeMs = null
            breakStartWallClockMs = null
            cooldownActive = false
            cooldownStartRealtimeMs = null
            cooldownStartWallClockMs = null
            cooldownDeadlineRealtimeMs = null
            cooldownDeadlineWallClockMs = null
            cooldownIntroductoryShown = false
            cooldownMotivationalIndex = 0
            hasExitedSinceLastCooldownAttempt = false
            hasTriggeredViewingLimitEjection = false
            persistenceStore.clearState()
        } else {
            isStrictModeEnabled = true
            if (lastKnownRealtimeMs == 0L) {
                val nowElapsed = clock.elapsedRealtime()
                val nowWall = clock.currentTimeMillis()
                lastKnownRealtimeMs = nowElapsed
                lastKnownWallClockMs = nowWall
                lastBootAnchorMs = nowWall - nowElapsed
                persistCurrentStateLocked()
            }
        }
    }

    /**
     * Called when the Instagram Reels viewer is positively identified as active and visible.
     */
    fun onReelsViewerActive() = synchronized(lock) {
        if (!isStrictModeEnabled) return

        val nowElapsed = clock.elapsedRealtime()
        val nowWall = clock.currentTimeMillis()

        // 1. If currently in active cooldown, block entry immediately and dispatch notification.
        if (isCooldownActiveLocked(nowElapsed, nowWall)) {
            Log.i(TAG, "[COOLDOWN_ACTIVE] Entry attempt blocked during active cooldown! Triggering ejection.")
            handleCooldownEntryAttemptLocked()
            onTriggerEjection()
            return
        }

        // 2. Check if returning from a break.
        if (breakStartRealtimeMs != null || breakStartWallClockMs != null) {
            val breakDuration = calculateBreakDuration(nowElapsed, nowWall)
            Log.i(TAG, "[BREAK_TIMER] Returning from break. Duration away: ${breakDuration}ms (limit: ${breakLimitMs}ms)")
            if (breakDuration >= breakLimitMs) {
                // Break of 10 minutes or more resets accumulated viewing time and clears pending ejection.
                Log.i(TAG, "[BREAK_RESET] Break of 10+ minutes detected (${breakDuration}ms); resetting accumulated viewing time from ${accumulatedViewingTimeMs}ms to 0ms")
                accumulatedViewingTimeMs = 0L
                isEjectionPending = false
                isBoundaryEjectionArmed = false
                hasTriggeredViewingLimitEjection = false
            } else {
                Log.i(TAG, "[BREAK_RESUME] Returning within 10 minutes (${breakDuration}ms); resuming accumulated viewing time of ${accumulatedViewingTimeMs}ms")
            }
            breakStartRealtimeMs = null
            breakStartWallClockMs = null
            breakJob?.cancel()
            breakJob = null
        }

        // 3. Accumulate active viewing time.
        if (!isCurrentlyViewing) {
            isCurrentlyViewing = true
            currentViewingSessionStartRealtimeMs = nowElapsed
            lastKnownRealtimeMs = nowElapsed
            lastKnownWallClockMs = nowWall
            lastBootAnchorMs = nowWall - nowElapsed
            Log.i(TAG, "[VIEWING_SESSION_STARTED] Started viewing Reels at elapsed=${nowElapsed}ms, accumulated=${accumulatedViewingTimeMs}ms")
            if (accumulatedViewingTimeMs >= viewingTimeLimitMs) {
                Log.i(TAG, "[THRESHOLD_REACHED] Viewing started but accumulated viewing time already at limit (${accumulatedViewingTimeMs}ms); triggering ejection")
                if (!hasTriggeredViewingLimitEjection) {
                    hasTriggeredViewingLimitEjection = true
                    Log.i(TAG, "[EJECTION_CALLBACK_INVOKED] onTriggerEjection() invoked")
                    onTriggerEjection()
                }
            } else {
                scheduleEjectionTimerLocked()
            }
        } else {
            val delta = (nowElapsed - currentViewingSessionStartRealtimeMs).coerceAtLeast(0L)
            currentViewingSessionStartRealtimeMs = nowElapsed
            lastKnownRealtimeMs = nowElapsed
            lastKnownWallClockMs = nowWall

            accumulatedViewingTimeMs += delta
            Log.i(TAG, "[VIEWING_TIME_ACCUMULATED] accumulated=${accumulatedViewingTimeMs}ms / ${viewingTimeLimitMs}ms (${accumulatedViewingTimeMs / 1000}s / ${viewingTimeLimitMs / 1000}s), delta=${delta}ms")

            if (accumulatedViewingTimeMs >= viewingTimeLimitMs) {
                accumulatedViewingTimeMs = viewingTimeLimitMs
                isEjectionPending = true
                ejectionJob?.cancel()
                ejectionJob = null
                persistCurrentStateLocked()
                Log.i(TAG, "[THRESHOLD_REACHED] 20-minute active viewing limit (1,200,000 ms) reached during viewing!")
                if (!hasTriggeredViewingLimitEjection) {
                    hasTriggeredViewingLimitEjection = true
                    Log.i(TAG, "[EJECTION_CALLBACK_INVOKED] onTriggerEjection() invoked")
                    onTriggerEjection()
                }
            } else {
                scheduleEjectionTimerLocked()
            }
        }
    }

    /**
     * Called when an internal overlay (e.g. Comments or Engagement sheet) is active.
     * Pauses active viewing time without treating it as a confirmed app departure.
     */
    fun onInternalOverlayActive() = synchronized(lock) {
        if (!isStrictModeEnabled) return
        pauseActiveViewingLocked()
    }

    /**
     * Called when non-Reels surface (e.g. Home Feed, Direct Messages, other app) is detected.
     */
    fun onNonReelsSurface(confirmedExit: Boolean = true) = synchronized(lock) {
        if (!isStrictModeEnabled) return
        pauseActiveViewingLocked()
        if (cooldownActive && confirmedExit) {
            if (!hasExitedSinceLastCooldownAttempt) {
                Log.i(TAG, "[REELS_EXIT_DETECTED] Genuine Reels exit detected during cooldown. Ready for next re-entry attempt.")
            }
            hasExitedSinceLastCooldownAttempt = true
        }
    }

    /**
     * Called when screen state changes (screen off / keyguard locked).
     */
    fun onScreenStateChanged(isInteractiveAndUnlocked: Boolean) = synchronized(lock) {
        if (!isStrictModeEnabled) return
        if (!isInteractiveAndUnlocked) {
            pauseActiveViewingLocked()
        }
    }

    /**
     * Called when a genuine Reel boundary/increment is positively detected and confirmed.
     * If ejection is pending, this triggers immediate ejection before the next Reel can be watched.
     */
    fun onReelIncrement() = synchronized(lock) {
        if (!isStrictModeEnabled) return
        if (cooldownActive) return
        Log.i(TAG, "[REEL_INCREMENT] Genuine Reel increment confirmed. isEjectionPending=$isEjectionPending, accumulatedMs=$accumulatedViewingTimeMs")
        if (!isEjectionPending) return

        // The current Reel has finished! Arm boundary ejection and trigger ejection immediately.
        isEjectionPending = false
        isBoundaryEjectionArmed = true
        persistCurrentStateLocked()
        Log.i(TAG, "[EJECTION_CALLBACK_INVOKED] onTriggerEjection() invoked from onReelIncrement")
        onTriggerEjection()
    }

    /**
     * Called when an entry attempt occurs during cooldown.
     * Handles notification dispatch with deduplication for consecutive events.
     */
    fun onCooldownEntryAttempt() = synchronized(lock) {
        if (!isStrictModeEnabled) return
        val nowElapsed = clock.elapsedRealtime()
        val nowWall = clock.currentTimeMillis()
        if (isCooldownActiveLocked(nowElapsed, nowWall)) {
            handleCooldownEntryAttemptLocked()
        }
    }

    private fun handleCooldownEntryAttemptLocked() {
        Log.i(TAG, "[REENTRY_ATTEMPT_DETECTED] Re-entry attempt detected during active cooldown. hasExitedSinceLastAttempt=$hasExitedSinceLastCooldownAttempt")
        if (!hasExitedSinceLastCooldownAttempt) {
            // Continuous blocked attempt or duplicate accessibility event loop: debounce.
            Log.d(TAG, "[DEBOUNCE] Debounced re-entry event during cooldown (has not exited since last attempt)")
            return
        }

        hasExitedSinceLastCooldownAttempt = false

        if (!cooldownIntroductoryShown) {
            cooldownIntroductoryShown = true
            persistCurrentStateLocked()
            Log.i(TAG, "[NOTIFICATION_SELECTION] Introductory notification selected")
            try {
                notificationDispatcher?.showIntroductoryNotification()
            } catch (e: Throwable) {
                Log.e(TAG, "[NOTIFICATION_DISPATCH_ERROR] notificationDispatcher.showIntroductoryNotification failed: ${e.message}", e)
            }
        } else {
            val messageIndex = cooldownMotivationalIndex
            cooldownMotivationalIndex = (cooldownMotivationalIndex + 1) % 5
            persistCurrentStateLocked()
            Log.i(TAG, "[NOTIFICATION_SELECTION] Motivational message index selected: $messageIndex")
            try {
                notificationDispatcher?.showMotivationalNotification(messageIndex)
            } catch (e: Throwable) {
                Log.e(TAG, "[NOTIFICATION_DISPATCH_ERROR] notificationDispatcher.showMotivationalNotification failed: ${e.message}", e)
            }
        }
    }

    /**
     * Pauses active viewing and starts the break timer.
     */
    private fun pauseActiveViewingLocked() {
        if (!isCurrentlyViewing) return

        val nowElapsed = clock.elapsedRealtime()
        val nowWall = clock.currentTimeMillis()
        val delta = (nowElapsed - currentViewingSessionStartRealtimeMs).coerceAtLeast(0L)

        if (!isEjectionPending) {
            accumulatedViewingTimeMs += delta
            if (accumulatedViewingTimeMs >= viewingTimeLimitMs) {
                accumulatedViewingTimeMs = viewingTimeLimitMs
                isEjectionPending = true
            }
        } else {
            accumulatedViewingTimeMs = viewingTimeLimitMs
        }

        isCurrentlyViewing = false
        ejectionJob?.cancel()
        ejectionJob = null

        breakStartRealtimeMs = nowElapsed
        breakStartWallClockMs = nowWall
        lastKnownRealtimeMs = nowElapsed
        lastKnownWallClockMs = nowWall
        lastBootAnchorMs = nowWall - nowElapsed

        Log.i(TAG, "[ACTIVE_VIEWING_PAUSED] Active viewing paused at accumulated=${accumulatedViewingTimeMs}ms, break timer started at elapsed=${nowElapsed}ms")
        persistCurrentStateLocked()
        scheduleBreakResetTimerLocked()
        if (isEjectionPending && !cooldownActive) {
            onTriggerEjection()
            if (!cooldownActive) {
                onEjectionTriggered()
            }
        }
    }

    /**
     * Called by the service when an ejection action was executed.
     * Starts the 20-minute cooldown exactly once and dispatches the ejection notification.
     */
    fun onEjectionTriggered(ejectionId: String? = null): Unit = synchronized(lock) {
        if (!isStrictModeEnabled) return@synchronized
        val nowElapsed = clock.elapsedRealtime()
        val nowWall = clock.currentTimeMillis()
        val safeEjectionId = ejectionId ?: "ejection_timer_${nowWall}"
        if (!cooldownActive) {
            startCooldownLocked(nowElapsed, nowWall, safeEjectionId)
        } else {
            try {
                notificationDispatcher?.showEjectionNotification(
                    com.reeltrak.app.services.notifications.EjectionType.DOOMSCROLL_LIMIT,
                    safeEjectionId
                )
            } catch (e: Throwable) {
                Log.e(TAG, "[NOTIFICATION_DISPATCH_ERROR] notificationDispatcher.showEjectionNotification failed: ${e.message}", e)
            }
        }
    }

    private fun startCooldownLocked(nowElapsed: Long, nowWall: Long, ejectionId: String? = null) {
        ejectionJob?.cancel()
        ejectionJob = null
        breakJob?.cancel()
        breakJob = null

        isEjectionPending = false
        isBoundaryEjectionArmed = false
        cooldownActive = true
        cooldownStartRealtimeMs = nowElapsed
        cooldownDeadlineRealtimeMs = nowElapsed + cooldownLimitMs
        cooldownStartWallClockMs = nowWall
        cooldownDeadlineWallClockMs = nowWall + cooldownLimitMs

        accumulatedViewingTimeMs = 0L
        isCurrentlyViewing = false
        breakStartRealtimeMs = null
        breakStartWallClockMs = null
        lastKnownRealtimeMs = nowElapsed
        lastKnownWallClockMs = nowWall
        lastBootAnchorMs = nowWall - nowElapsed

        // New cooldown period begins: reset notification sequence
        cooldownIntroductoryShown = false
        cooldownMotivationalIndex = 0
        hasExitedSinceLastCooldownAttempt = false
        hasTriggeredViewingLimitEjection = false

        Log.i(TAG, "[COOLDOWN_ACTIVATION] Cooldown activated: startElapsed=$nowElapsed, deadlineElapsed=$cooldownDeadlineRealtimeMs, deadlineWall=$cooldownDeadlineWallClockMs, duration=${cooldownLimitMs}ms")
        persistCurrentStateLocked()
        scheduleCooldownExpirationTimerLocked()

        val safeEjectionId = ejectionId ?: "ejection_timer_${nowWall}"
        try {
            notificationDispatcher?.showEjectionNotification(
                com.reeltrak.app.services.notifications.EjectionType.DOOMSCROLL_LIMIT,
                safeEjectionId
            )
        } catch (e: Throwable) {
            Log.e(TAG, "[NOTIFICATION_DISPATCH_ERROR] notificationDispatcher.showEjectionNotification failed: ${e.message}", e)
        }
    }

    /**
     * Returns true if ejection is required (boundary ejection is armed, viewing limit reached, or currently in active cooldown).
     */
    fun isEjectionRequiredOrInCooldown(): Boolean = synchronized(lock) {
        if (!isStrictModeEnabled) return false
        val nowElapsed = clock.elapsedRealtime()
        val nowWall = clock.currentTimeMillis()

        if (isCooldownActiveLocked(nowElapsed, nowWall)) return true
        if (accumulatedViewingTimeMs >= viewingTimeLimitMs) return true
        if (isBoundaryEjectionArmed) return true

        return false
    }

    /**
     * Returns true if active viewing threshold (20:00) has been reached and ejection is pending at the next Reel boundary.
     */
    fun isEjectionPending(): Boolean = synchronized(lock) {
        if (!isStrictModeEnabled) return false
        return isEjectionPending
    }

    /**
     * Checks if cooldown is currently active.
     */
    fun isCooldownActive(): Boolean = synchronized(lock) {
        if (!isStrictModeEnabled) return false
        val nowElapsed = clock.elapsedRealtime()
        val nowWall = clock.currentTimeMillis()
        return isCooldownActiveLocked(nowElapsed, nowWall)
    }

    private fun isCooldownActiveLocked(nowElapsed: Long, nowWall: Long): Boolean {
        if (!cooldownActive) return false
        val remaining = calculateRemainingCooldownMs(nowElapsed, nowWall)
        if (remaining <= 0L) {
            expireCooldownLocked()
            return false
        }
        return true
    }

    /**
     * Calculates the remaining cooldown duration in milliseconds.
     * Uses monotonic elapsedRealtime during the same boot, and wall-clock time across reboot
     * so that legitimate elapsed time while powered off counts toward cooldown.
     */
    private fun calculateRemainingCooldownMs(nowElapsed: Long, nowWall: Long): Long {
        if (!cooldownActive) return 0L
        val startRealtime = cooldownStartRealtimeMs ?: nowElapsed
        val deadlineRealtime = cooldownDeadlineRealtimeMs ?: (startRealtime + cooldownLimitMs)
        val startWall = cooldownStartWallClockMs ?: nowWall
        val deadlineWall = cooldownDeadlineWallClockMs ?: (startWall + cooldownLimitMs)

        val rebootDetected = hasRebooted(nowElapsed, nowWall)
        if (!rebootDetected) {
            // Same boot session: monotonic time is authoritative and immune to wall-clock changes.
            return (deadlineRealtime - nowElapsed).coerceAtLeast(0L)
        }

        // Cross-boot calculation:
        val wallElapsed = nowWall - startWall
        if (wallElapsed < 0L || startWall <= 0L) {
            // Backward clock rollback or inconsistent timestamp detected: fail safe, maintain cooldown
            val elapsedInPrev = (lastKnownRealtimeMs - startRealtime).coerceAtLeast(0L)
            val remainingMonotonic = (cooldownLimitMs - (elapsedInPrev + nowElapsed)).coerceAtLeast(0L)
            return if (remainingMonotonic > 0L) remainingMonotonic else cooldownLimitMs
        }

        val elapsedInPrevBoot = (lastKnownRealtimeMs - startRealtime).coerceAtLeast(0L)
        val totalMonotonic = elapsedInPrevBoot + nowElapsed
        val remainingMonotonic = (cooldownLimitMs - totalMonotonic).coerceAtLeast(0L)
        val remainingWall = (deadlineWall - nowWall).coerceAtLeast(0L)

        // Cooldown expires when either wall-clock deadline is reached or total monotonic uptime reaches limit
        return minOf(remainingMonotonic, remainingWall)
    }

    private fun expireCooldownLocked() {
        cooldownActive = false
        cooldownStartRealtimeMs = null
        cooldownStartWallClockMs = null
        cooldownDeadlineRealtimeMs = null
        cooldownDeadlineWallClockMs = null
        accumulatedViewingTimeMs = 0L
        isEjectionPending = false
        isBoundaryEjectionArmed = false
        cooldownIntroductoryShown = false
        cooldownMotivationalIndex = 0
        hasExitedSinceLastCooldownAttempt = false
        hasTriggeredViewingLimitEjection = false
        cooldownJob?.cancel()
        cooldownJob = null
        persistCurrentStateLocked()
    }

    fun getAccumulatedViewingTimeMs(): Long = synchronized(lock) {
        if (!isStrictModeEnabled) return 0L
        if (isEjectionPending) return viewingTimeLimitMs
        return if (isCurrentlyViewing) {
            val nowElapsed = clock.elapsedRealtime()
            minOf(
                accumulatedViewingTimeMs + (nowElapsed - currentViewingSessionStartRealtimeMs).coerceAtLeast(0L),
                viewingTimeLimitMs
            )
        } else {
            minOf(accumulatedViewingTimeMs, viewingTimeLimitMs)
        }
    }

    fun getBreakDurationMs(): Long = synchronized(lock) {
        if (breakStartRealtimeMs == null && breakStartWallClockMs == null) return 0L
        val nowElapsed = clock.elapsedRealtime()
        val nowWall = clock.currentTimeMillis()
        return calculateBreakDuration(nowElapsed, nowWall)
    }

    fun getNextMotivationalIndex(): Int = synchronized(lock) {
        cooldownMotivationalIndex
    }

    fun isIntroductoryNotificationShown(): Boolean = synchronized(lock) {
        cooldownIntroductoryShown
    }

    private fun calculateBreakDuration(nowElapsed: Long, nowWall: Long): Long {
        val startRealtime = breakStartRealtimeMs ?: return 0L
        val startWall = breakStartWallClockMs ?: nowWall

        val rebootDetected = hasRebooted(nowElapsed, nowWall)
        return if (!rebootDetected) {
            (nowElapsed - startRealtime).coerceAtLeast(0L)
        } else {
            val wallDelta = (nowWall - startWall).coerceAtLeast(0L)
            maxOf(nowElapsed, wallDelta)
        }
    }

    private fun hasRebooted(nowElapsed: Long, nowWall: Long): Boolean {
        if (lastKnownRealtimeMs > 0L && nowElapsed < lastKnownRealtimeMs) {
            return true
        }
        return false
    }

    private fun scheduleEjectionTimerLocked() {
        ejectionJob?.cancel()
        val remainingMs = (viewingTimeLimitMs - accumulatedViewingTimeMs).coerceAtLeast(0L)
        if (remainingMs <= 0L) {
            Log.i(TAG, "[THRESHOLD_REACHED] remainingMs <= 0L; triggering ejection immediately")
            if (!hasTriggeredViewingLimitEjection) {
                hasTriggeredViewingLimitEjection = true
                Log.i(TAG, "[EJECTION_CALLBACK_INVOKED] onTriggerEjection() invoked")
                onTriggerEjection()
            }
            return
        }
        Log.d(TAG, "[TIMER_SCHEDULED] Scheduling ejection timer in ${remainingMs}ms (${remainingMs / 1000}s)")
        ejectionJob = coroutineScope.launch {
            delay(remainingMs)
            var shouldTrigger = false
            synchronized(lock) {
                if (isCurrentlyViewing && isStrictModeEnabled) {
                    val nowElapsed = clock.elapsedRealtime()
                    val nowWall = clock.currentTimeMillis()
                    val delta = (nowElapsed - currentViewingSessionStartRealtimeMs).coerceAtLeast(0L)
                    accumulatedViewingTimeMs = minOf(accumulatedViewingTimeMs + delta, viewingTimeLimitMs)
                    if (accumulatedViewingTimeMs >= viewingTimeLimitMs) {
                        accumulatedViewingTimeMs = viewingTimeLimitMs
                        isEjectionPending = true
                        ejectionJob?.cancel()
                        ejectionJob = null
                        persistCurrentStateLocked()
                        shouldTrigger = true
                    }
                }
            }
            if (shouldTrigger) {
                Log.i(TAG, "[THRESHOLD_REACHED] Ejection timer delay ($remainingMs ms) elapsed; viewing threshold reached!")
                if (!hasTriggeredViewingLimitEjection) {
                    hasTriggeredViewingLimitEjection = true
                    Log.i(TAG, "[EJECTION_CALLBACK_INVOKED] onTriggerEjection() invoked from timer coroutine")
                    onTriggerEjection()
                }
            }
        }
    }

    private fun scheduleBreakResetTimerLocked() {
        breakJob?.cancel()
        val nowElapsed = clock.elapsedRealtime()
        val nowWall = clock.currentTimeMillis()
        val alreadyAway = calculateBreakDuration(nowElapsed, nowWall)
        val remainingTo10Min = (breakLimitMs - alreadyAway).coerceAtLeast(0L)

        if (remainingTo10Min <= 0L) {
            accumulatedViewingTimeMs = 0L
            isEjectionPending = false
            isBoundaryEjectionArmed = false
            breakStartRealtimeMs = null
            breakStartWallClockMs = null
            persistCurrentStateLocked()
            return
        }

        breakJob = coroutineScope.launch {
            delay(remainingTo10Min)
            synchronized(lock) {
                if (breakStartRealtimeMs != null && !isCurrentlyViewing) {
                    val nowE = clock.elapsedRealtime()
                    val nowW = clock.currentTimeMillis()
                    val currentBreakDuration = calculateBreakDuration(nowE, nowW)
                    if (currentBreakDuration >= breakLimitMs) {
                        accumulatedViewingTimeMs = 0L
                        isEjectionPending = false
                        isBoundaryEjectionArmed = false
                        breakStartRealtimeMs = null
                        breakStartWallClockMs = null
                        persistCurrentStateLocked()
                    }
                }
            }
        }
    }

    private fun scheduleCooldownExpirationTimerLocked() {
        cooldownJob?.cancel()
        val nowElapsed = clock.elapsedRealtime()
        val nowWall = clock.currentTimeMillis()
        val remaining = calculateRemainingCooldownMs(nowElapsed, nowWall)

        if (remaining <= 0L) {
            expireCooldownLocked()
            return
        }

        cooldownJob = coroutineScope.launch {
            delay(remaining)
            synchronized(lock) {
                if (cooldownActive) {
                    val nowE = clock.elapsedRealtime()
                    val nowW = clock.currentTimeMillis()
                    if (!isCooldownActiveLocked(nowE, nowW)) {
                        expireCooldownLocked()
                    }
                }
            }
        }
    }

    private fun persistCurrentStateLocked() {
        val state = ReelsTimerPersistedState(
            accumulatedViewingTimeMs = accumulatedViewingTimeMs,
            lastActiveRealtimeMs = lastKnownRealtimeMs,
            lastActiveWallClockMs = lastKnownWallClockMs,
            breakStartRealtimeMs = breakStartRealtimeMs,
            breakStartWallClockMs = breakStartWallClockMs,
            cooldownActive = cooldownActive,
            cooldownStartRealtimeMs = cooldownStartRealtimeMs,
            cooldownStartWallClockMs = cooldownStartWallClockMs,
            cooldownDeadlineRealtimeMs = cooldownDeadlineRealtimeMs,
            cooldownDeadlineWallClockMs = cooldownDeadlineWallClockMs,
            lastBootAnchorMs = lastBootAnchorMs,
            ejectionPending = isEjectionPending,
            cooldownIntroductoryShown = cooldownIntroductoryShown,
            cooldownMotivationalIndex = cooldownMotivationalIndex
        )
        Log.d(TAG, "[PERSISTENCE_SAVED] Persisted state: accumulatedMs=${state.accumulatedViewingTimeMs}, cooldownActive=${state.cooldownActive}, ejectionPending=${state.ejectionPending}, deadline=${state.cooldownDeadlineRealtimeMs}")
        persistenceStore.saveState(state)
        notifyStateHolderLocked()
    }

    private fun notifyStateHolderLocked() {
        val nowElapsed = clock.elapsedRealtime()
        val nowWall = clock.currentTimeMillis()
        val currentAccumulated = if (isCurrentlyViewing) {
            accumulatedViewingTimeMs + (nowElapsed - currentViewingSessionStartRealtimeMs).coerceAtLeast(0L)
        } else {
            accumulatedViewingTimeMs
        }
        stateHolder?.updateFromTimerManager(
            isStrictModeActive = isStrictModeEnabled,
            accumulatedViewingTimeMs = currentAccumulated,
            isCurrentlyViewing = isCurrentlyViewing,
            isCooldownActive = isCooldownActiveLocked(nowElapsed, nowWall),
            isEjectionPending = isEjectionPending,
            cooldownStartWallClockMs = cooldownStartWallClockMs,
            viewingTimeLimitMs = viewingTimeLimitMs
        )
    }

    private fun loadPersistedState() = synchronized(lock) {
        val state = persistenceStore.loadState() ?: return
        Log.i(TAG, "[LOAD_PERSISTED_STATE] Loaded: accumulatedMs=${state.accumulatedViewingTimeMs}, cooldownActive=${state.cooldownActive}, ejectionPending=${state.ejectionPending}, deadline=${state.cooldownDeadlineRealtimeMs}")
        lastBootAnchorMs = state.lastBootAnchorMs
        lastKnownRealtimeMs = state.lastActiveRealtimeMs
        lastKnownWallClockMs = state.lastActiveWallClockMs

        val nowElapsed = clock.elapsedRealtime()
        val nowWall = clock.currentTimeMillis()

        if (state.cooldownActive) {
            cooldownActive = true
            cooldownStartRealtimeMs = state.cooldownStartRealtimeMs
            cooldownStartWallClockMs = state.cooldownStartWallClockMs
            cooldownDeadlineRealtimeMs = state.cooldownDeadlineRealtimeMs
            cooldownDeadlineWallClockMs = state.cooldownDeadlineWallClockMs
            cooldownIntroductoryShown = state.cooldownIntroductoryShown
            cooldownMotivationalIndex = state.cooldownMotivationalIndex
            hasExitedSinceLastCooldownAttempt = true
            accumulatedViewingTimeMs = 0L
            isEjectionPending = false
            isBoundaryEjectionArmed = false

            val rebootDetected = hasRebooted(nowElapsed, nowWall)
            if (rebootDetected) {
                val remaining = calculateRemainingCooldownMs(nowElapsed, nowWall)
                if (remaining <= 0L) {
                    lastKnownRealtimeMs = nowElapsed
                    lastKnownWallClockMs = nowWall
                    lastBootAnchorMs = nowWall - nowElapsed
                    expireCooldownLocked()
                    return
                } else {
                    // Update monotonic anchor to current boot so subsequent checks in this boot use monotonic clock
                    cooldownStartRealtimeMs = nowElapsed
                    cooldownDeadlineRealtimeMs = nowElapsed + remaining
                    lastKnownRealtimeMs = nowElapsed
                    lastKnownWallClockMs = nowWall
                    lastBootAnchorMs = nowWall - nowElapsed
                    persistCurrentStateLocked()
                    scheduleCooldownExpirationTimerLocked()
                    return
                }
            }

            if (!isCooldownActiveLocked(nowElapsed, nowWall)) {
                expireCooldownLocked()
            } else {
                scheduleCooldownExpirationTimerLocked()
            }
            return
        }

        if (state.breakStartRealtimeMs != null || state.breakStartWallClockMs != null) {
            breakStartRealtimeMs = state.breakStartRealtimeMs
            breakStartWallClockMs = state.breakStartWallClockMs
            val breakDuration = calculateBreakDuration(nowElapsed, nowWall)
            if (breakDuration >= breakLimitMs) {
                accumulatedViewingTimeMs = 0L
                isEjectionPending = false
                isBoundaryEjectionArmed = false
                breakStartRealtimeMs = null
                breakStartWallClockMs = null
                persistCurrentStateLocked()
            } else {
                accumulatedViewingTimeMs = state.accumulatedViewingTimeMs
                isEjectionPending = state.ejectionPending
                val rebootDetected = hasRebooted(nowElapsed, nowWall)
                if (rebootDetected) {
                    // Re-anchor break to current boot so subsequent checks in this boot use monotonic clock
                    breakStartRealtimeMs = nowElapsed - breakDuration
                    lastKnownRealtimeMs = nowElapsed
                    lastKnownWallClockMs = nowWall
                    lastBootAnchorMs = nowWall - nowElapsed
                    persistCurrentStateLocked()
                }
                scheduleBreakResetTimerLocked()
            }
        } else {
            accumulatedViewingTimeMs = state.accumulatedViewingTimeMs
            isEjectionPending = state.ejectionPending
        }
    }

    private fun cancelScheduledJobsLocked() {
        ejectionJob?.cancel()
        ejectionJob = null
        breakJob?.cancel()
        breakJob = null
        cooldownJob?.cancel()
        cooldownJob = null
    }

    fun onDestroy() = synchronized(lock) {
        cancelScheduledJobsLocked()
        if (isCurrentlyViewing) {
            val nowElapsed = clock.elapsedRealtime()
            val nowWall = clock.currentTimeMillis()
            val delta = (nowElapsed - currentViewingSessionStartRealtimeMs).coerceAtLeast(0L)
            if (!isEjectionPending) {
                accumulatedViewingTimeMs += delta
                if (accumulatedViewingTimeMs >= viewingTimeLimitMs) {
                    accumulatedViewingTimeMs = viewingTimeLimitMs
                    isEjectionPending = true
                }
            } else {
                accumulatedViewingTimeMs = viewingTimeLimitMs
            }
            isCurrentlyViewing = false
            breakStartRealtimeMs = nowElapsed
            breakStartWallClockMs = nowWall
            lastKnownRealtimeMs = nowElapsed
            lastKnownWallClockMs = nowWall
        }
        persistCurrentStateLocked()
    }
}
