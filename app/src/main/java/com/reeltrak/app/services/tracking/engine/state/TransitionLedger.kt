package com.reeltrak.app.services.tracking.engine.state



import android.content.Context

import android.util.Log

import com.reeltrak.app.services.tracking.engine.model.DetectionSnapshot

import com.reeltrak.app.services.tracking.engine.model.SemanticFingerprint



/**

 * Storage contract for persisting and restoring the rolling history of recognized reel identities

 * across accessibility service destruction, process death, and service restarts.

 */

interface HistoryStore {

    fun loadHistory(): List<SemanticFingerprint>

    fun saveHistory(history: List<SemanticFingerprint>)

    fun clearHistory()

    fun loadActiveFingerprint(): SemanticFingerprint? = null

    fun saveActiveFingerprint(fingerprint: SemanticFingerprint?) {}

    fun clearActiveFingerprint() {}

}



/** Result of synchronously deciding whether a candidate transition may be consumed. */

enum class TransitionAcceptance {

    ACCEPTED,

    /** Room already committed this same active fingerprint before an interrupted ledger commit. */

    ALREADY_ACCEPTED,

    SUPPRESSED,

    REJECTED

}



/**

 * Android SharedPreferences implementation of [HistoryStore].

 * Persists up to 10 reliable reel identities as a JSON array in private app preferences.

 * Only reliable identities possessing creator AND caption/audio are persisted in history; creator-only

 * identities are never persisted in history across service restarts, but active focal identity is

 * preserved separately to prevent duplicate counts on restart.

 */

class SharedPreferencesHistoryStore(

    private val context: Context,

    private val prefsName: String = PREFS_NAME

) : HistoryStore {

    companion object {

        const val PREFS_NAME = "reel_dedup_history_prefs"

        private const val KEY_HISTORY = "history_entries"

        private const val KEY_ACTIVE_FOCAL = "active_focal_entry"

    }



    override fun loadHistory(): List<SemanticFingerprint> {

        try {

            val prefs = context.getSharedPreferences(prefsName, Context.MODE_PRIVATE)

            val jsonString = prefs.getString(KEY_HISTORY, null) ?: return emptyList()

            val jsonArray = org.json.JSONArray(jsonString)

            val result = mutableListOf<SemanticFingerprint>()

            for (i in 0 until jsonArray.length()) {

                val obj = jsonArray.getJSONObject(i)

                val creator = obj.optString("creator", "")

                val caption = obj.optString("caption", "")

                val audio = obj.optString("audio", "")

                val platform = obj.optString("platform", "")

                val fp = SemanticFingerprint(creator, caption, audio, platform)

                if (fp.isReliableForPersistence) {

                    result.add(fp)

                }

            }

            return result.takeLast(TransitionLedger.MAX_HISTORY_SIZE)

        } catch (e: Exception) {

            Log.e("V3_Engine", "Failed to load history from SharedPreferences", e)

            return emptyList()

        }

    }



    override fun saveHistory(history: List<SemanticFingerprint>) {

        try {

            val reliableEntries = history.filter { it.isReliableForPersistence }

                .takeLast(TransitionLedger.MAX_HISTORY_SIZE)



            val jsonArray = org.json.JSONArray()

            for (fp in reliableEntries) {

                val obj = org.json.JSONObject()

                obj.put("creator", fp.primaryIdentifier)

                obj.put("caption", fp.secondaryIdentifier)

                obj.put("audio", fp.auxiliaryIdentifier)

                obj.put("platform", fp.platform)

                jsonArray.put(obj)

            }

            val prefs = context.getSharedPreferences(prefsName, Context.MODE_PRIVATE)

            prefs.edit().putString(KEY_HISTORY, jsonArray.toString()).apply()

        } catch (e: Exception) {

            Log.e("V3_Engine", "Failed to save history to SharedPreferences", e)

        }

    }



    override fun clearHistory() {

        try {

            val prefs = context.getSharedPreferences(prefsName, Context.MODE_PRIVATE)

            prefs.edit().remove(KEY_HISTORY).apply()

        } catch (e: Exception) {

            Log.e("V3_Engine", "Failed to clear history from SharedPreferences", e)

        }

    }



    override fun loadActiveFingerprint(): SemanticFingerprint? {

        try {

            val prefs = context.getSharedPreferences(prefsName, Context.MODE_PRIVATE)

            val jsonString = prefs.getString(KEY_ACTIVE_FOCAL, null) ?: return null

            val obj = org.json.JSONObject(jsonString)

            val creator = obj.optString("creator", "")

            val caption = obj.optString("caption", "")

            val audio = obj.optString("audio", "")

            val platform = obj.optString("platform", "")

            if (creator.isBlank() && caption.isBlank() && audio.isBlank()) return null

            return SemanticFingerprint(creator, caption, audio, platform)

        } catch (e: Exception) {

            Log.e("V3_Engine", "Failed to load active fingerprint from SharedPreferences", e)

            return null

        }

    }



    override fun saveActiveFingerprint(fingerprint: SemanticFingerprint?) {

        try {

            val prefs = context.getSharedPreferences(prefsName, Context.MODE_PRIVATE)

            if (fingerprint == null || fingerprint.isEmpty) {

                prefs.edit().remove(KEY_ACTIVE_FOCAL).apply()

            } else {

                val obj = org.json.JSONObject()

                obj.put("creator", fingerprint.primaryIdentifier)

                obj.put("caption", fingerprint.secondaryIdentifier)

                obj.put("audio", fingerprint.auxiliaryIdentifier)

                obj.put("platform", fingerprint.platform)

                prefs.edit().putString(KEY_ACTIVE_FOCAL, obj.toString()).apply()

            }

        } catch (e: Exception) {

            Log.e("V3_Engine", "Failed to save active fingerprint to SharedPreferences", e)

        }

    }



    override fun clearActiveFingerprint() {

        try {

            val prefs = context.getSharedPreferences(prefsName, Context.MODE_PRIVATE)

            prefs.edit().remove(KEY_ACTIVE_FOCAL).apply()

        } catch (e: Exception) {

            Log.e("V3_Engine", "Failed to clear active fingerprint from SharedPreferences", e)

        }

    }

}



/**

 * The V3 Deterministic Transition Ledger with 10-Identity Rolling History and Persistence.

 * Completely replaces the heuristic-driven State Machine.

 * Operates EXCLUSIVELY on COMMITTED snapshots.

 *

 * Maintains a history of the 10 most recently recognized unique reel identities,

 * separate from the currently active reel.

 *

 * NOTE: The history is intentionally bounded at 10 identities. Once an identity

 * is evicted, revisiting that reel may result in another count.

 */

class TransitionLedger(
    private val onIncrement: () -> Unit
) {
    var coroutineScope: kotlinx.coroutines.CoroutineScope? = null
        private set
    var dwellThresholdMs: Long = 0L
        private set
    var deduplicationWindowMs: Long = 300_000L
        private set

    var onHistoricalMatch: (() -> Unit)? = null

    @Volatile
    var transitionAcceptance: (() -> TransitionAcceptance)? = null
        private set

    @Volatile
    var candidateTransitionAcceptance: ((SemanticFingerprint) -> TransitionAcceptance)? = null
        private set

    @Volatile
    var onTransitionCommitted: ((TransitionAcceptance) -> Unit)? = null
        private set

    private var historyStore: HistoryStore? = null

    val slidingDeduplicationCache = SlidingDeduplicationCache(deduplicationWindowMs)

    private var dwellValidationEngine: DwellValidationEngine? = null

    constructor(
        onIncrement: () -> Unit,
        historyStore: HistoryStore?
    ) : this(onIncrement) {
        this.historyStore = historyStore
        restoreHistoryFromStore()
    }

    constructor(
        onIncrement: () -> Unit,
        onHistoricalMatch: (() -> Unit)? = null,
        historyStore: HistoryStore? = null,
        transitionAcceptance: () -> TransitionAcceptance,
        onTransitionCommitted: ((TransitionAcceptance) -> Unit)? = null
    ) : this(onIncrement) {
        this.onHistoricalMatch = onHistoricalMatch
        this.historyStore = historyStore
        this.transitionAcceptance = transitionAcceptance
        this.onTransitionCommitted = onTransitionCommitted
        restoreHistoryFromStore()
    }

    constructor(
        onIncrement: () -> Unit,
        onHistoricalMatch: (() -> Unit)?,
        historyStore: HistoryStore? = null
    ) : this(onIncrement) {
        this.onHistoricalMatch = onHistoricalMatch
        this.historyStore = historyStore
        restoreHistoryFromStore()
    }

    constructor(
        onIncrement: () -> Unit,
        onHistoricalMatch: (() -> Unit)? = null,
        historyStore: HistoryStore? = null,
        transitionAcceptance: (() -> TransitionAcceptance)? = null,
        candidateTransitionAcceptance: ((SemanticFingerprint) -> TransitionAcceptance)? = null,
        onTransitionCommitted: ((TransitionAcceptance) -> Unit)? = null,
        coroutineScope: kotlinx.coroutines.CoroutineScope? = null,
        dwellThresholdMs: Long = 0L,
        deduplicationWindowMs: Long = 300_000L
    ) : this(onIncrement) {
        this.onHistoricalMatch = onHistoricalMatch
        this.historyStore = historyStore
        this.transitionAcceptance = transitionAcceptance
        this.candidateTransitionAcceptance = candidateTransitionAcceptance
        this.onTransitionCommitted = onTransitionCommitted
        this.coroutineScope = coroutineScope
        this.dwellThresholdMs = dwellThresholdMs
        this.deduplicationWindowMs = deduplicationWindowMs
        if (coroutineScope != null) {
            this.dwellValidationEngine = DwellValidationEngine(
                dwellThresholdMs = dwellThresholdMs,
                scope = coroutineScope,
                onCommit = ::executeCommit
            )
        }
        restoreHistoryFromStore()
    }

    companion object {
        const val MAX_HISTORY_SIZE = 10
    }

    private val lock = Any()

    /**
     * The identity of the currently active focal reel.
     */
    private var activeFingerprint: SemanticFingerprint? = null

    /**
     * Monotonic timestamp tracking the most recently accepted committed snapshot.
     * Prevents stale snapshots arriving out of order from corrupting active state.
     */
    private var lastProcessedTimestamp: Long = 0L
    private var lastConsumedFeedTransitionToken: Long = 0L

    val latestProcessedTimestamp: Long
        get() = synchronized(lock) { lastProcessedTimestamp }

    val currentConsumedFeedTransitionToken: Long
        get() = synchronized(lock) { lastConsumedFeedTransitionToken }

    /**
     * The 10 most recently recognized unique reel identities, separate from [activeFingerprint].
     * Preserved across temporary app switches, screen pauses, internal overlays, and service restarts.
     */
    private val history = java.util.ArrayDeque<SemanticFingerprint>(MAX_HISTORY_SIZE)

    private fun restoreHistoryFromStore() {
        historyStore?.let { store ->
            val loaded = store.loadHistory()
            val restoredActive = store.loadActiveFingerprint()
            synchronized(lock) {
                if (restoredActive != null && !restoredActive.isEmpty) {
                    activeFingerprint = restoredActive
                    slidingDeduplicationCache.updateActiveFocal(restoredActive.deduplicationKey)
                    Log.d("V3_Engine", "TransitionLedger restored active focal identity: $restoredActive")
                }
                for (fp in loaded.takeLast(MAX_HISTORY_SIZE)) {
                    if (fp.isReliableForPersistence && history.none { it.matchesHistorical(fp) }) {
                        history.addLast(fp)
                        slidingDeduplicationCache.recordCommitted(fp.deduplicationKey)
                    }
                }
                if (history.isNotEmpty()) {
                    Log.d("V3_Engine", "TransitionLedger restored ${history.size} historical identities from persistent storage.")
                }
            }
        }
    }

    /**
     * Evaluates a snapshot and deterministically decides if a physical transition occurred.
     * 
     * @return true if the snapshot was processed (COMMITTED or DISCARDED),
     *         false if it was ignored (PENDING) or its increment was rejected.
     */
    fun process(snapshot: DetectionSnapshot, isScrollAuthorized: Boolean = true): Boolean {
        Log.d("V3_Engine", "Ledger.process(platform=${snapshot.platform}, state=${snapshot.classification})")
        if (snapshot.isDiscarded) {
            Log.d("V3_Engine", "  REJECTED: Snapshot is DISCARDED (Overlays or non-Reels)")
            return true
        }

        if (snapshot.isPending) {
            Log.d("V3_Engine", "  PENDING: Snapshot is PENDING (Missing metadata)")
            return false
        }

        val rawIncoming = snapshot.fingerprint
        if (rawIncoming.isEmpty || rawIncoming.primaryIdentifier.isBlank()) {
            Log.d("V3_Engine", "  REJECTED: Incomplete fingerprint (Missing creator)")
            return false
        }
        val incoming = if (rawIncoming.platform.isEmpty() && snapshot.platform.isNotEmpty() && snapshot.platform != "Unknown") {
            rawIncoming.copy(platform = snapshot.platform, transitionToken = snapshot.feedTransitionToken)
        } else {
            rawIncoming.copy(transitionToken = snapshot.feedTransitionToken)
        }

        synchronized(lock) {
            val dwellEngine = dwellValidationEngine
            if (snapshot.timestamp > 0L && lastProcessedTimestamp > 0L && snapshot.timestamp < lastProcessedTimestamp) {
                Log.w("V3_Engine", "  REJECTED: Stale snapshot (${snapshot.timestamp} < $lastProcessedTimestamp)")
                return false
            }

            val currentActive = activeFingerprint

            // 1. Cold start / initial focal reel
            if (currentActive == null) {
                // If a dwell countdown is already running for the initial reel, absorb or enrich it
                val staged = dwellEngine?.currentStaged
                if (staged != null && staged.isSameAs(incoming)) {
                    lastProcessedTimestamp = maxOf(lastProcessedTimestamp, snapshot.timestamp)
                    val enriched = staged.enrichWith(incoming)
                    dwellEngine.updateEnrichedCandidate(enriched)
                    return true
                }

                // Check if this reel is recognized in 10-entry history
                val matchedHistorical = history.firstOrNull { incoming.matchesHistorical(it) }

                if (matchedHistorical != null) {
                    val enriched = matchedHistorical.enrichWith(incoming)
                    Log.d("V3_Engine", "  RE-ESTABLISHED: Known reel from history -> $enriched")
                    activeFingerprint = enriched
                    slidingDeduplicationCache.updateActiveFocal(enriched.deduplicationKey)
                    lastProcessedTimestamp = maxOf(lastProcessedTimestamp, snapshot.timestamp)
                    saveActiveFingerprintLocked(enriched)
                    updateHistoryEntryLocked(matchedHistorical, enriched)
                    notifyHistoricalMatch()
                    return true
                }

                // If dwell validation engine is configured, stage candidate for dwell validation!
                if (dwellEngine != null && dwellThresholdMs > 0L) {
                    val storedFp = incoming.copy(transitionToken = snapshot.feedTransitionToken)
                    dwellEngine.stage(storedFp)
                    lastProcessedTimestamp = maxOf(lastProcessedTimestamp, snapshot.timestamp)
                    return true
                }

                // Immediate mode (synchronous testing)
                val acceptance = acceptCandidateTransition(incoming) ?: return false
                if (acceptance == TransitionAcceptance.SUPPRESSED) {
                    Log.d("V3_Engine", "  SUPPRESSED: Transition suppressed without mutating active focal fingerprint -> $incoming")
                    notifyTransitionCommitted(acceptance)
                    return true
                }

                Log.d("V3_Engine", "  ACCEPTED: Initial Reel Established -> $incoming")
                lastConsumedFeedTransitionToken = maxOf(lastConsumedFeedTransitionToken, snapshot.feedTransitionToken)
                val storedFp = incoming.copy(transitionToken = snapshot.feedTransitionToken)
                activeFingerprint = storedFp
                lastProcessedTimestamp = maxOf(lastProcessedTimestamp, snapshot.timestamp)
                saveActiveFingerprintLocked(storedFp)
                addToHistoryLocked(storedFp)
                slidingDeduplicationCache.recordCommitted(storedFp.deduplicationKey)
                notifyTransitionCommitted(acceptance)
                return true
            }

            // 2. Active Reel Match: Snapshot belongs to the same physical reel currently in focus
            if (currentActive.isSameAs(incoming)) {
                lastProcessedTimestamp = maxOf(lastProcessedTimestamp, snapshot.timestamp)
                val enriched = currentActive.enrichWith(incoming)
                if (enriched != currentActive) {
                    activeFingerprint = enriched
                    saveActiveFingerprintLocked(enriched)
                    updateHistoryEntryLocked(currentActive, enriched)
                    slidingDeduplicationCache.updateActiveFocal(enriched.deduplicationKey)
                    Log.d("V3_Engine", "  ENRICHED: Active reel metadata enriched -> $enriched")
                } else {
                    Log.d("V3_Engine", "  REJECTED: Same Fingerprint as active. (Still on same reel)")
                }
                dwellEngine?.updateEnrichedCandidate(enriched)
                return true
            }

            // 3. Rolling History Match: Check if user swiped backward or returned to a previously counted reel
            val matchedHistorical = history.firstOrNull { incoming.matchesHistorical(it) }

            if (matchedHistorical != null) {
                // Cancel pending dwell for any uncommitted candidate since user moved to a historical reel
                dwellEngine?.cancel()

                lastProcessedTimestamp = maxOf(lastProcessedTimestamp, snapshot.timestamp)
                val enriched = matchedHistorical.enrichWith(incoming)
                activeFingerprint = enriched
                slidingDeduplicationCache.updateActiveFocal(enriched.deduplicationKey)
                saveActiveFingerprintLocked(enriched)
                updateHistoryEntryLocked(matchedHistorical, enriched)
                lastConsumedFeedTransitionToken = maxOf(lastConsumedFeedTransitionToken, snapshot.feedTransitionToken)
                Log.d("V3_Engine", "  REVISIT: Reel matched in deduplication history -> $enriched. Focal updated without increment.")
                notifyHistoricalMatch()
                return true
            }

            // 4. Genuine New Reel Transition Detected!
            val isForwardGestureActive = isScrollAuthorized ||
                (snapshot.feedTransitionToken > 0L && snapshot.feedTransitionToken > lastConsumedFeedTransitionToken)

            if (!isForwardGestureActive) {
                Log.d("V3_Engine", "  REJECTED: Transition authorization denied; no active forward gesture or unconsumed transition token.")
                return false
            }

            Log.d("V3_Engine", "  ACCEPTED: Deterministic Transition Detected!")
            Log.d("V3_Engine", "    From: $currentActive")
            Log.d("V3_Engine", "    To:   $incoming")
            if (com.reeltrak.app.BuildConfig.DEBUG) {
                Log.d("COUNTER_DIAG", "[POINT_1_TRANSITION_ACCEPTED] Platform=${snapshot.platform}, from=$currentActive, to=$incoming, thread=${Thread.currentThread().name}")
            }

            // If dwell validation engine is configured, stage candidate for 750ms dwell validation!
            if (dwellEngine != null && dwellThresholdMs > 0L) {
                val storedFp = incoming.copy(transitionToken = snapshot.feedTransitionToken)
                dwellEngine.stage(storedFp)
                lastProcessedTimestamp = maxOf(lastProcessedTimestamp, snapshot.timestamp)
                return true
            }

            // Immediate mode (synchronous testing)
            val acceptance = acceptCandidateTransition(incoming) ?: return false
            if (acceptance == TransitionAcceptance.SUPPRESSED) {
                Log.d("V3_Engine", "  SUPPRESSED: Transition suppressed without mutating active focal fingerprint -> $incoming")
                notifyTransitionCommitted(acceptance)
                return true
            }

            lastConsumedFeedTransitionToken = maxOf(lastConsumedFeedTransitionToken, snapshot.feedTransitionToken)
            val storedFp = incoming.copy(transitionToken = snapshot.feedTransitionToken)
            activeFingerprint = storedFp
            lastProcessedTimestamp = maxOf(lastProcessedTimestamp, snapshot.timestamp)
            saveActiveFingerprintLocked(storedFp)
            addToHistoryLocked(storedFp)
            slidingDeduplicationCache.recordCommitted(storedFp.deduplicationKey)
            notifyTransitionCommitted(acceptance)
            return true
        }
    }

    private suspend fun executeCommit(candidate: SemanticFingerprint): Boolean {
        val acceptance = acceptCandidateTransition(candidate) ?: return false
        if (acceptance == TransitionAcceptance.SUPPRESSED) {
            Log.d("V3_Engine", "  SUPPRESSED: Transition suppressed during dwell commit -> $candidate")
            notifyTransitionCommitted(acceptance)
            return true
        }

        synchronized(lock) {
            lastConsumedFeedTransitionToken = maxOf(lastConsumedFeedTransitionToken, candidate.transitionToken)
            activeFingerprint = candidate
            saveActiveFingerprintLocked(candidate)
            addToHistoryLocked(candidate)
            slidingDeduplicationCache.recordCommitted(candidate.deduplicationKey)
        }
        notifyTransitionCommitted(acceptance)
        return true
    }

    private fun acceptCandidateTransition(candidate: SemanticFingerprint? = null): TransitionAcceptance? {
        val acceptance = (if (candidate != null) candidateTransitionAcceptance?.invoke(candidate) else null)
            ?: transitionAcceptance?.invoke()
            ?: run {
                onIncrement()
                return TransitionAcceptance.ACCEPTED
            }
        return acceptance.takeUnless { it == TransitionAcceptance.REJECTED }
    }

    private fun notifyTransitionCommitted(acceptance: TransitionAcceptance) {
        try {
            onTransitionCommitted?.invoke(acceptance)
        } catch (failure: Exception) {
            Log.e("V3_Engine", "Post-commit transition callback failed; transition remains consumed", failure)
        }
    }

    private fun saveActiveFingerprintLocked(fingerprint: SemanticFingerprint?) {
        try {
            historyStore?.saveActiveFingerprint(fingerprint)
        } catch (failure: Exception) {
            Log.e("V3_Engine", "Failed to persist active fingerprint", failure)
        }
    }

    private fun notifyHistoricalMatch() {
        try {
            onHistoricalMatch?.invoke()
        } catch (failure: Exception) {
            Log.e("V3_Engine", "Historical-match callback failed", failure)
        }
    }

    private fun addToHistoryLocked(fingerprint: SemanticFingerprint) {
        if (history.size >= MAX_HISTORY_SIZE) {
            val evicted = history.removeFirst()
            slidingDeduplicationCache.evict(evicted.deduplicationKey)
            Log.d("V3_Engine", "  EVICTED: Oldest history entry evicted -> $evicted")
        }
        history.addLast(fingerprint)
        persistHistoryLocked()
    }

    private fun updateHistoryEntryLocked(oldEntry: SemanticFingerprint, newEntry: SemanticFingerprint) {
        if (history.isEmpty()) return
        val list = history.toList()
        history.clear()
        for (item in list) {
            if (item == oldEntry || item.matchesHistorical(oldEntry)) {
                history.addLast(newEntry)
            } else {
                history.addLast(item)
            }
        }
        persistHistoryLocked()
    }

    private fun persistHistoryLocked() {
        try {
            historyStore?.saveHistory(history.filter { it.isReliableForPersistence })
        } catch (e: Exception) {
            Log.e("V3_Engine", "Failed to persist history to HistoryStore", e)
        }
    }

    fun cancelActiveDwell() {
        dwellValidationEngine?.cancel()
    }

    /**
     * Unlatches the active focal reel while PRESERVING the 10-entry rolling history and sliding cache.
     * Used when the user temporarily leaves the Reels surface (e.g. app switch, screen off, feed,
     * or service recreation).
     */
    fun clearActive() {
        cancelActiveDwell()
        synchronized(lock) {
            Log.d("V3_Engine", "Ledger: Clearing active focal reel (history preserved).")
            lastConsumedFeedTransitionToken = 0L
            activeFingerprint = null
            lastProcessedTimestamp = 0L
            slidingDeduplicationCache.updateActiveFocal(null)
            try {
                historyStore?.clearActiveFingerprint()
            } catch (e: Exception) {
                Log.e("V3_Engine", "Failed to clear active fingerprint", e)
            }
        }
    }

    /**
     * Full reset of active focal reel AND history.
     * Clears in-memory history, sliding cache, and persistent storage.
     */
    fun resetFull() {
        reset(clearHistory = true)
    }

    /**
     * Resets active state. Preserves history by default for transient lifecycle pauses,
     * or fully resets if [clearHistory] is true.
     */
    fun reset(clearHistory: Boolean = false) {
        cancelActiveDwell()
        synchronized(lock) {
            lastConsumedFeedTransitionToken = 0L
            activeFingerprint = null
            lastProcessedTimestamp = 0L
            slidingDeduplicationCache.updateActiveFocal(null)
            try {
                historyStore?.clearActiveFingerprint()
            } catch (e: Exception) {
                Log.e("V3_Engine", "Failed to clear active fingerprint", e)
            }
            if (clearHistory) {
                history.clear()
                slidingDeduplicationCache.clear()
                try {
                    historyStore?.clearHistory()
                } catch (e: Exception) {
                    Log.e("V3_Engine", "Failed to clear persistent history", e)
                }
            }
        }
    }

    /**
     * Direct inspection of the active focal fingerprint for testing and diagnostics.
     */
    val currentActiveFingerprint: SemanticFingerprint?
        get() = synchronized(lock) { activeFingerprint }

    /**
     * Direct inspection of the currently staging candidate in DwellValidationEngine.
     */
    val currentStagedCandidate: SemanticFingerprint?
        get() = dwellValidationEngine?.currentStaged

    /**
     * Direct snapshot of the 10-entry rolling history for testing and diagnostics.
     */
    val historySnapshot: List<SemanticFingerprint>
        get() = synchronized(lock) { history.toList() }
}
