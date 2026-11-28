package com.reeltrak.app.services.tracking.engine.state

import android.os.SystemClock
import com.reeltrak.app.services.tracking.engine.model.SemanticFingerprint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * BrainPal-parity 750ms dwell validation engine.
 *
 * Implements the exact dwell mechanism of BrainPal's uj.z and uj.c0:
 * - delay(750L) countdown before committing a reel.
 * - Atomic state transitions (IDLE -> STAGING -> COMMITTING -> COMMITTED)
 *   preventing race conditions at the commit boundary.
 * - During COMMITTING, arrival of a newer candidate CANNOT abort the in-flight
 *   Room database transaction or prevent post-commit cache insertion.
 * - Abandoned candidates (< 750ms) are cancelled without database or cache mutation.
 */
class DwellValidationEngine(
    val dwellThresholdMs: Long = 750L,
    private val scope: CoroutineScope,
    private val onCommit: suspend (candidate: SemanticFingerprint) -> Boolean
) {
    enum class State {
        IDLE,
        STAGING,
        COMMITTING,
        COMMITTED
    }

    private val lock = Any()
    var state = State.IDLE
        private set
    private var currentGeneration = 0L
    private var stagedFingerprint: SemanticFingerprint? = null
    private var activeJob: Job? = null

    val currentStaged: SemanticFingerprint?
        get() = synchronized(lock) { stagedFingerprint }

    /**
     * Stages a candidate for 750ms dwell validation.
     * Returns true if a new countdown was started, false if already staging or committing this candidate.
     */
    fun stage(candidate: SemanticFingerprint): Boolean = synchronized(lock) {
        // If already staging or committing this exact candidate, keep running
        val current = stagedFingerprint
        if (current != null && current.isSameAs(candidate) && (state == State.STAGING || state == State.COMMITTING)) {
            return false
        }

        // Cancel prior countdown if still in STAGING
        if (state == State.STAGING) {
            activeJob?.cancel()
        }

        val generation = ++currentGeneration
        stagedFingerprint = candidate
        state = State.STAGING

        // Fast-path for testing if dwellThresholdMs is 0
        if (dwellThresholdMs <= 0L) {
            state = State.COMMITTING
            activeJob = scope.launch(Dispatchers.Default) {
                val toCommit = synchronized(lock) { stagedFingerprint ?: candidate }
                var success = false
                try {
                    withContext(NonCancellable) {
                        success = onCommit(toCommit)
                    }
                } finally {
                    synchronized(lock) {
                        if (currentGeneration == generation) {
                            state = if (success) State.COMMITTED else State.IDLE
                            stagedFingerprint = null
                        }
                    }
                }
            }
            return true
        }

        activeJob = scope.launch(Dispatchers.Default) {
            delay(dwellThresholdMs)

            // ATOMIC CLAIM: Transition from STAGING to COMMITTING
            val claimed = synchronized(lock) {
                if (state == State.STAGING && currentGeneration == generation) {
                    state = State.COMMITTING
                    true
                } else {
                    false
                }
            }

            if (!claimed) return@launch // Preempted by a newer candidate while sleeping

            // EXECUTE PERSISTENCE (Protected from coroutine cancellation)
            val toCommit = synchronized(lock) { stagedFingerprint ?: candidate }
            var success = false
            try {
                withContext(NonCancellable) {
                    success = onCommit(toCommit)
                }
            } finally {
                synchronized(lock) {
                    if (currentGeneration == generation) {
                        state = if (success) State.COMMITTED else State.IDLE
                        stagedFingerprint = null
                    }
                }
            }
        }
        return true
    }

    /**
     * Progressively enriches active candidate metadata (e.g. caption arrived after 200ms)
     * without resetting the 750ms dwell timer or incrementing generation tokens.
     */
    fun updateEnrichedCandidate(enriched: SemanticFingerprint) = synchronized(lock) {
        val current = stagedFingerprint
        if (current != null && (state == State.STAGING || state == State.COMMITTING)) {
            if (current.primaryIdentifier.equals(enriched.primaryIdentifier, ignoreCase = true)) {
                stagedFingerprint = enriched
            }
        }
    }

    /**
     * Cancels active countdown on quick swipe, exit, or pause.
     * If already in COMMITTING, allows database write to complete cleanly.
     */
    fun cancel() = synchronized(lock) {
        if (state == State.COMMITTING) {
            currentGeneration++
            return
        }
        currentGeneration++
        activeJob?.cancel()
        activeJob = null
        stagedFingerprint = null
        state = State.IDLE
    }
}
