package com.reeltrak.app.services.tracking

import android.util.Log
import com.reeltrak.app.data.security.authorization.AuthorizationToken

enum class SessionState {
    IDLE,
    ENTERING_REELS,
    ACTIVE,
    PAUSED,
    EXITING,
    DESTROYED
}

/**
 * Finite State Machine managing the Reel session lifecycle.
 *
 * F-008 lock discipline: state is mutated under [lock], but [onStateChanged] is NEVER
 * invoked while [lock] is held. Transitions are recorded in [pendingNotifications] under
 * the lock and delivered afterwards, in the exact order the state changed, by a single
 * draining thread at a time. This removes the ABBA deadlock with TransitionLedger
 * (ledger lock -> incrementReel vs. session lock -> onStateChanged -> ledger.clearActive).
 */
class SessionManager(
    private val onStateChanged: (SessionState, SessionState) -> Unit,
    private val timeProvider: () -> Long = { System.currentTimeMillis() }
) {

    private val lock = Any()

    /** Transitions awaiting delivery to [onStateChanged]; guarded by [lock]. */
    private val pendingNotifications = ArrayDeque<Pair<SessionState, SessionState>>()

    /** True while some thread is delivering [pendingNotifications]; guarded by [lock]. */
    private var dispatching = false

    @Volatile
    var currentState: SessionState = SessionState.IDLE
        private set

    @Volatile
    var currentApp: String? = null
        private set

    @Volatile
    var sessionStartTime: Long = 0L
        private set

    @Volatile
    var reelsCount: Int = 0
        private set

    @Volatile
    var activeAuthorizationToken: AuthorizationToken? = null
        private set

    fun transitionTo(newState: SessionState) {
        synchronized(lock) {
            transitionToLocked(newState)
        }
        dispatchPendingNotifications()
    }

    /** Mutates state and queues the notification. Caller must hold [lock]. */
    private fun transitionToLocked(newState: SessionState) {
        if (currentState == newState) return

        Log.d("SessionDebug", "[Session] Transition: $currentState -> $newState")
        val oldState = currentState
        val now = timeProvider()

        currentState = newState

        when (newState) {
            SessionState.ENTERING_REELS -> {
                sessionStartTime = now
                reelsCount = 0
            }
            SessionState.IDLE, SessionState.DESTROYED -> {
                currentApp = null
                reelsCount = 0
                sessionStartTime = 0L
            }
            else -> {}
        }

        pendingNotifications.addLast(oldState to newState)
    }

    /**
     * Delivers queued transitions with no SessionManager lock held. Only one thread drains
     * at a time so listeners observe transitions in state order. A transition requested
     * from inside a listener (re-entrant) is queued and delivered by the same loop after the
     * current listener returns.
     */
    private fun dispatchPendingNotifications() {
        synchronized(lock) {
            if (dispatching || pendingNotifications.isEmpty()) return
            dispatching = true
        }
        var finishedNormally = false
        try {
            while (true) {
                val next = synchronized(lock) {
                    val item = pendingNotifications.removeFirstOrNull()
                    if (item == null) dispatching = false
                    item
                } ?: break
                try {
                    onStateChanged(next.first, next.second)
                } catch (failure: Exception) {
                    Log.e("SessionDebug", "[Session] onStateChanged(${next.first} -> ${next.second}) failed", failure)
                }
            }
            finishedNormally = true
        } finally {
            if (!finishedNormally) {
                synchronized(lock) { dispatching = false }
            }
        }
    }

    private var consecutiveNullAppCount = 0

    fun updateCurrentApp(packageName: String?) {
        synchronized(lock) {
            updateCurrentAppLocked(packageName)
        }
        dispatchPendingNotifications()
    }

    private fun updateCurrentAppLocked(packageName: String?) {
        if (packageName == null) {
            consecutiveNullAppCount++
            // BUG-G01: Transient null active window protection
            // A temporary null root during window transitions must not immediately destroy an active session.
            // Distinguish transient unavailability from persistent exit.
            if (consecutiveNullAppCount >= 2 && currentState != SessionState.IDLE) {
                Log.d("SessionDebug", "[Session] Confirmed app exit on persistent null window -> IDLE")
                transitionToLocked(SessionState.IDLE)
                currentApp = null
            }
            return
        }

        consecutiveNullAppCount = 0

        if (currentApp != packageName) {
            Log.d("SessionDebug", "[Session] App Changed: $currentApp -> $packageName")

            // If switching away from an active session, end and persist it BEFORE updating currentApp
            if (currentState == SessionState.ACTIVE ||
                currentState == SessionState.ENTERING_REELS ||
                currentState == SessionState.PAUSED ||
                currentState == SessionState.EXITING) {
                transitionToLocked(SessionState.IDLE)
            }

            currentApp = packageName
            if (!isTrackedApp(packageName)) {
                if (currentState != SessionState.IDLE) {
                    transitionToLocked(SessionState.IDLE)
                }
            }
        }
    }

    fun recordSuccessfulDetection() {
        synchronized(lock) {
            recordSuccessfulDetectionLocked()
        }
        dispatchPendingNotifications()
    }

    private fun recordSuccessfulDetectionLocked() {
        val now = timeProvider()
        if (currentState == SessionState.ENTERING_REELS) {
            transitionToLocked(SessionState.ACTIVE)
        } else if (currentState == SessionState.IDLE) {
            // Cold start detection jump: initialize session timers
            sessionStartTime = now
            reelsCount = 0
            transitionToLocked(SessionState.ACTIVE)
        } else if (currentState == SessionState.PAUSED || currentState == SessionState.EXITING) {
            transitionToLocked(SessionState.ACTIVE)
        }
    }

    fun updateAuthorization(token: AuthorizationToken?) {
        synchronized(lock) {
            activeAuthorizationToken = token
            if (token == null && currentState != SessionState.IDLE) {
                Log.d("SessionDebug", "[Session] Authorization revoked. Forcing IDLE.")
                transitionToLocked(SessionState.IDLE)
            }
        }
        dispatchPendingNotifications()
    }

    fun incrementReel(token: AuthorizationToken? = null) {
        synchronized(lock) {
            if (token != null) {
                activeAuthorizationToken = token
            }
            reelsCount++
            recordSuccessfulDetectionLocked()
        }
        dispatchPendingNotifications()
    }

    fun resetSessionCount() {
        synchronized(lock) {
            Log.d("SessionDebug", "[Session] Daily Reset: reelsCount reset to 0")
            reelsCount = 0
            sessionStartTime = timeProvider()
        }
    }

    companion object {
        private val TRACKED_PACKAGES = setOf(
            "com.instagram.android",
            "com.google.android.youtube",
            "com.zhiliaoapp.musically"
        )
    }

    fun isTrackedApp(packageName: String?): Boolean {
        return packageName != null && packageName in TRACKED_PACKAGES
    }
}
