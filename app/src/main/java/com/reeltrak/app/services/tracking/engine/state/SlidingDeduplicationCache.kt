package com.reeltrak.app.services.tracking.engine.state

import android.os.SystemClock

/**
 * BrainPal-parity 5-minute sliding deduplication cache.
 *
 * Implements the exact behavior of BrainPal's j2.i.q():
 * - 300,000ms sliding inactivity window.
 * - Repeated encounters refresh the timestamp.
 * - Active focal tracking is decoupled from committed history so that an
 *   abandoned candidate (< 750ms dwell) never suppresses its own revisit.
 * - Only successfully committed transitions are recorded in committedHistory.
 */
class SlidingDeduplicationCache(
    private val windowDurationMs: Long = 300_000L, // 5 minutes
    private val timeProvider: () -> Long = { SystemClock.elapsedRealtime() }
) {
    private val lock = Any()
    private val committedHistory = LinkedHashMap<String, Long>()
    var activeFocalKey: String? = null
        private set

    enum class EvaluationResult {
        COUNT,                  // Not in 5-minute history; eligible for dwell staging
        SKIP_CURRENT_VIDEO,     // Recomposition / same video currently active in focus
        SKIP_RECENTLY_COUNTED   // Seen and committed within the last 5 minutes
    }

    /**
     * Evaluates a reel identity against active focal state and committed history.
     * Does NOT insert into committedHistory! Insertion happens only on commit.
     */
    fun evaluate(key: String): EvaluationResult = synchronized(lock) {
        val now = timeProvider()
        pruneExpiredLocked(now)

        if (key == activeFocalKey) {
            committedHistory[key]?.let { committedHistory[key] = now } // Refresh if in history
            return EvaluationResult.SKIP_CURRENT_VIDEO
        }

        if (committedHistory.containsKey(key)) {
            committedHistory[key] = now // Refresh sliding inactivity window
            activeFocalKey = key
            return EvaluationResult.SKIP_RECENTLY_COUNTED
        }

        return EvaluationResult.COUNT
    }

    /**
     * Records a candidate as successfully committed.
     * Called strictly after Room database commit completes.
     */
    fun recordCommitted(key: String, committedAtMs: Long = timeProvider()) = synchronized(lock) {
        committedHistory[key] = committedAtMs
        activeFocalKey = key
    }

    /**
     * Updates active focal key without inserting into committed history
     * (e.g. for skipped recent videos or initial focal tracking).
     */
    fun updateActiveFocal(key: String?) = synchronized(lock) {
        activeFocalKey = key
    }

    fun seedFromDurableState(lastAcceptedKey: String, acceptedAtMs: Long) = synchronized(lock) {
        committedHistory[lastAcceptedKey] = acceptedAtMs
        activeFocalKey = lastAcceptedKey
    }

    fun evict(key: String) = synchronized(lock) {
        committedHistory.remove(key)
        if (activeFocalKey == key) {
            activeFocalKey = null
        }
    }

    fun containsKey(key: String): Boolean = synchronized(lock) {
        pruneExpiredLocked(timeProvider())
        committedHistory.containsKey(key)
    }

    val historySize: Int
        get() = synchronized(lock) {
            pruneExpiredLocked(timeProvider())
            committedHistory.size
        }

    private fun pruneExpiredLocked(now: Long) {
        val iterator = committedHistory.entries.iterator()
        while (iterator.hasNext()) {
            val entry = iterator.next()
            if (now - entry.value > windowDurationMs) {
                iterator.remove()
            }
        }
    }

    fun clear() = synchronized(lock) {
        committedHistory.clear()
        activeFocalKey = null
    }
}
