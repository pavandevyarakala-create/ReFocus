package com.reeltrak.app.services.overlay

import android.util.Log
import com.reeltrak.app.BuildConfig
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import com.reeltrak.app.services.tracking.SessionState

enum class OverlayLifecycleState {
    NOT_CREATED,
    ATTACHING,
    VISIBLE,
    HIDDEN,
    DESTROYED
}

/**
 * Pure data class representing the complete UI state of the floating overlay.
 * Everything is immutable and updated via copy().
 */
@androidx.compose.runtime.Immutable
data class OverlayState(
    val lifecycleState: OverlayLifecycleState = OverlayLifecycleState.NOT_CREATED,
    val isVisible: Boolean = false, // Keep for Compose backward compatibility, but driven by lifecycleState
    val count: Int = 0,
    val confidence: Int = 0,
    val currentApp: String? = null,
    val isOverLimit: Boolean = false,
    val sessionDurationMs: Long = 0L,
    val opacity: Float = 1.0f,
    val xOffset: Int = 0,
    val yOffset: Int = 50,
    val lastUpdateTimestamp: Long = 0L,
    val currentDateEpochDay: Long = 0L,
    val screenClassification: String = "Unknown",
    // Live Session Sync fields
    val currentSessionReels: Int = 0,
    val sessionStartTime: Long = 0L,
    val sessionState: SessionState = SessionState.IDLE,
    val dailyGoal: Int = 0,
    /** Any Play update pending (mandatory or not): the counter shows "UPDATE"; counting continues. */
    val isUpdateAvailable: Boolean = false,
    val counterThemeMode: com.reeltrak.app.domain.models.ThemeMode = com.reeltrak.app.domain.models.ThemeMode.LIGHT,
    val counterAppearance: com.reeltrak.app.domain.models.CounterAppearance = com.reeltrak.app.domain.models.CounterAppearance.LIGHT,
    val waterBubbleEnabled: Boolean = false
)

/**
 * Single source of truth for the Overlay's StateFlow.
 * Completely independent of WindowManager or Accessibility logic.
 */
class OverlayStateManager {
    private val _state = MutableStateFlow(OverlayState())
    val state: StateFlow<OverlayState> = _state.asStateFlow()

    private val lock = Any()
    private var batchDepth = 0
    private var batchedState: OverlayState? = null

    fun beginBatch() {
        synchronized(lock) {
            if (batchDepth == 0) batchedState = _state.value
            batchDepth++
        }
    }

    fun endBatch() {
        synchronized(lock) {
            batchDepth--
            if (batchDepth <= 0) {
                batchDepth = 0
                batchedState?.let { finalState ->
                    if (_state.value != finalState) {
                        if (BuildConfig.DEBUG && _state.value.count != finalState.count) {
                            Log.d(
                                "COUNTER_DIAG",
                                "[POINT_3_STATE_EMITTED] Batched OverlayState count changed: ${_state.value.count} -> ${finalState.count}, isVisible=${finalState.isVisible}, thread=${Thread.currentThread().name}"
                            )
                        }
                        _state.value = finalState
                    }
                }
                batchedState = null
            }
        }
    }

    fun updateState(updater: (OverlayState) -> OverlayState) {
        synchronized(lock) {
            if (batchDepth > 0) {
                batchedState = updater(batchedState!!)
            } else {
                val currentState = _state.value
                val newState = updater(currentState)
                if (currentState != newState) {
                    if (BuildConfig.DEBUG && currentState.count != newState.count) {
                        Log.d(
                            "COUNTER_DIAG",
                            "[POINT_3_STATE_EMITTED] OverlayState count changed: ${currentState.count} -> ${newState.count}, isVisible=${newState.isVisible}, thread=${Thread.currentThread().name}"
                        )
                    }
                    _state.value = newState
                }
            }
        }
    }
    
    /**
     * The SINGLE SOURCE OF TRUTH for determining visibility.
     * Evaluates all current state conditions and computes the final lifecycle state.
     */
    fun evaluateVisibility(isOnReels: Boolean, isSystemOverlay: Boolean, isScreenReady: Boolean = true) {
        synchronized(lock) {
            var decision = false
            updateState { currentState ->
                // FAIL-SAFE: If the screen is not ready (locked/off), we MUST hide, 
                // regardless of what the detector thinks.
                if (!isScreenReady) {
                    decision = false
                    return@updateState currentState.copy(
                        lifecycleState = OverlayLifecycleState.HIDDEN,
                        isVisible = false
                    )
                }

                // Normal Counter Logic
                val shouldShowCounter = isOnReels && !isSystemOverlay && 
                                       (currentState.sessionState == SessionState.ACTIVE || currentState.sessionState == SessionState.ENTERING_REELS || currentState.sessionState == SessionState.PAUSED)
                decision = shouldShowCounter
                
                val newLifecycleState = if (shouldShowCounter) {
                    OverlayLifecycleState.VISIBLE
                } else {
                    OverlayLifecycleState.HIDDEN
                }
                
                currentState.copy(
                    lifecycleState = newLifecycleState,
                    isVisible = shouldShowCounter
                )
            }
            if (BuildConfig.DEBUG) {
                Log.d(
                    "COUNTER_VISIBILITY",
                    "t=${android.os.SystemClock.elapsedRealtime()} stage=visibility_decision " +
                        "isOnReels=$isOnReels isSystemOverlay=$isSystemOverlay isScreenReady=$isScreenReady " +
                        "session=${_state.value.sessionState} show=$decision lifecycle=${_state.value.lifecycleState}"
                )
            }
        }
    }
    
    fun reset() {
        synchronized(lock) {
            _state.value = OverlayState()
        }
    }
}
