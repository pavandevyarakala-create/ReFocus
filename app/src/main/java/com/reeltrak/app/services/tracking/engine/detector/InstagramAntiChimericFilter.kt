package com.reeltrak.app.services.tracking.engine.detector

/**
 * BrainPal-parity anti-chimeric filter for Instagram Reels.
 *
 * Instagram's ViewPager2 recycles views asynchronously: when swiping to a new reel,
 * the container view changes before the caption TextView binds the new content.
 * This filter prevents hybrid (chimeric) identities from being treated as genuine transitions
 * while ensuring that consecutive reels with identical captions (from different creators)
 * or empty captions are never falsely blocked.
 */
class InstagramAntiChimericFilter(
    private val stabilityThresholdMs: Long = 0L,
    private val timeProvider: () -> Long = { android.os.SystemClock.elapsedRealtime() }
) {
    private var lastConfirmedKey: String? = null
    private var lastConfirmedCreator: String? = null
    private var lastConfirmedCaption: String? = null
    private var candidateKey: String? = null
    private var candidateFirstSeenMs: Long = 0L

    enum class FilterResult {
        ACCEPTED_IMMEDIATE,    // Both creator and caption changed, or creator changed, or cold start
        ACCEPTED_STABILIZED,   // Hybrid signature held stable
        SUPPRESSED_PENDING,    // Hybrid signature pending
        ENRICHED_SAME_REEL,    // Same creator/key, caption progressively loaded
        SAME_REEL              // Completely identical signature
    }

    fun inspect(key: String, creator: String, caption: String): FilterResult {
        val now = timeProvider()
        val keyMatches = key == lastConfirmedKey
        val creatorMatches = creator.isNotBlank() && creator.equals(lastConfirmedCreator, ignoreCase = true)
        val captionMatches = caption.isNotBlank() && caption.equals(lastConfirmedCaption, ignoreCase = true)

        // 1. Completely identical reel
        if (keyMatches && creatorMatches && captionMatches) {
            candidateKey = null
            return FilterResult.SAME_REEL
        }

        // 2. Progressive caption enrichment: same creator, old caption was blank, new caption arrived
        if ((keyMatches || creatorMatches) && lastConfirmedCaption.isNullOrBlank() && caption.isNotBlank()) {
            lastConfirmedCaption = caption
            lastConfirmedKey = key
            candidateKey = null
            return FilterResult.ENRICHED_SAME_REEL
        }

        // 3. Creator changed: genuine transition to new reel! Accept immediately regardless of caption.
        if (creator.isNotBlank() && lastConfirmedCreator != null && !creatorMatches) {
            lastConfirmedKey = key
            lastConfirmedCreator = creator
            lastConfirmedCaption = caption
            candidateKey = null
            return FilterResult.ACCEPTED_IMMEDIATE
        }

        // 4. Cold start
        if (lastConfirmedKey == null && lastConfirmedCreator == null) {
            lastConfirmedKey = key
            lastConfirmedCreator = creator
            lastConfirmedCaption = caption
            candidateKey = null
            return FilterResult.ACCEPTED_IMMEDIATE
        }

        // 5. Empty caption: cannot be a lingering caption from prior reel
        if (caption.isBlank() && !keyMatches) {
            lastConfirmedKey = key
            lastConfirmedCreator = creator
            lastConfirmedCaption = caption
            candidateKey = null
            return FilterResult.ACCEPTED_IMMEDIATE
        }

        // 6. Chimeric hybrid: Container key changed, but creator/caption matches previous reel
        if (stabilityThresholdMs > 0L && !keyMatches && (creatorMatches || captionMatches)) {
            if (key != candidateKey) {
                candidateKey = key
                candidateFirstSeenMs = now
                return FilterResult.SUPPRESSED_PENDING
            }

            if (now - candidateFirstSeenMs < stabilityThresholdMs) {
                return FilterResult.SUPPRESSED_PENDING
            }

            // Held stable for >= stabilityThresholdMs
            lastConfirmedKey = key
            lastConfirmedCreator = creator
            lastConfirmedCaption = caption
            candidateKey = null
            return FilterResult.ACCEPTED_STABILIZED
        }

        // Structural confirmation / Immediate acceptance
        lastConfirmedKey = key
        lastConfirmedCreator = creator
        lastConfirmedCaption = caption
        candidateKey = null
        return FilterResult.ACCEPTED_IMMEDIATE
    }

    fun reset() {
        lastConfirmedKey = null
        lastConfirmedCreator = null
        lastConfirmedCaption = null
        candidateKey = null
    }
}
