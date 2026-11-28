package com.reeltrak.app.services.tracking.engine.detector

/**
 * Lightweight, platform-agnostic representation of an accessibility node
 * collected during bounded container extraction.
 */
data class AdNodeContext(
    val text: String = "",
    val contentDescription: String = "",
    val viewIdResourceName: String = "",
    val isClickable: Boolean = false,
    val isVisibleToUser: Boolean = true
)

enum class AdConfidence {
    NONE,
    LOW,
    HIGH
}

data class AdClassificationResult(
    val isAd: Boolean,
    val confidence: AdConfidence = AdConfidence.NONE,
    val reason: String = ""
)

/**
 * Shared advertisement classification helpers for Instagram Reels and YouTube Shorts.
 * Designed to operate on already-extracted, bounded container nodes without extra tree traversals.
 */
object AdClassifier {

    private val WHITESPACE_REGEX = Regex("\\s+")
    private val PUNCTUATION_SPLIT_REGEX = Regex("[\\s·•|,;:\\-–—()\\[\\]]+")

    private val INSTAGRAM_CTA_LABELS = setOf(
        "shop now",
        "install",
        "learn more",
        "sign up",
        "download now"
    )

    private val YOUTUBE_CTA_LABELS = setOf(
        "shop now",
        "visit site",
        "install",
        "order now",
        "learn more",
        "sign up",
        "get offer",
        "download now"
    )

    private val CAPTION_OR_COMMENT_RES_ID_HINTS = listOf(
        "caption", "comment", "music", "sound", "audio", "title_text", "shorts_title", "reel_title"
    )

    private val AD_RES_ID_HINTS = listOf(
        "ad_badge", "ad_label", "ad_cta", "ads_", "sponsored", "paid_partnership", "promoted"
    )

    fun normalizeText(raw: String?): String {
        if (raw.isNullOrBlank()) return ""
        return raw.trim().lowercase().replace(WHITESPACE_REGEX, " ")
    }

    private fun isCaptionOrMetadataNode(resId: String): Boolean {
        if (resId.isEmpty()) return false
        val lower = resId.lowercase()
        return CAPTION_OR_COMMENT_RES_ID_HINTS.any { lower.contains(it) }
    }

    private fun hasAdResourceId(resId: String): Boolean {
        if (resId.isEmpty()) return false
        val lower = resId.lowercase()
        return AD_RES_ID_HINTS.any { lower.contains(it) }
    }

    /**
     * Checks if normalized text represents an explicit standalone "Ad" label
     * (e.g. "ad", "ad · 0:15", "ad • visit site") rather than a word inside a sentence.
     */
    private fun isExplicitAdBadgeText(normalized: String): Boolean {
        if (normalized.isEmpty()) return false
        if (normalized == "ad" || normalized == "sponsored" || normalized == "sponsored ad") return true
        val tokens = normalized.split(PUNCTUATION_SPLIT_REGEX).filter { it.isNotEmpty() }
        if (tokens.isEmpty()) return false
        // Standalone "ad" at the start of a badge like "ad · 0:15" or "ad • mybrand"
        if (tokens[0] == "ad" && tokens.size <= 4) return true
        return false
    }

    fun classifyInstagramAd(
        containerDescription: String?,
        nodes: List<AdNodeContext>
    ): AdClassificationResult {
        val normContainerDesc = normalizeText(containerDescription)
        if (normContainerDesc.contains("sponsored reel by")) {
            return AdClassificationResult(
                isAd = true,
                confidence = AdConfidence.HIGH,
                reason = "container_desc:sponsored_reel_by"
            )
        }

        var hasAdLabel = false
        var hasCtaButton = false
        var hasAdResId = false
        var matchedReason = ""

        for (node in nodes) {
            if (!node.isVisibleToUser) continue
            val resId = node.viewIdResourceName
            if (isCaptionOrMetadataNode(resId)) continue

            if (hasAdResourceId(resId)) {
                hasAdResId = true
                if (matchedReason.isEmpty()) matchedReason = "resId:$resId"
            }

            val normText = normalizeText(node.text)
            val normDesc = normalizeText(node.contentDescription)

            for (candidate in listOf(normText, normDesc)) {
                if (candidate.isEmpty()) continue
                if (candidate.contains("sponsored reel by") ||
                    candidate == "sponsored" ||
                    candidate.contains("paid partnership")
                ) {
                    return AdClassificationResult(
                        isAd = true,
                        confidence = AdConfidence.HIGH,
                        reason = "explicit_label:$candidate"
                    )
                }
                if (isExplicitAdBadgeText(candidate)) {
                    hasAdLabel = true
                    if (matchedReason.isEmpty()) matchedReason = "ad_badge:$candidate"
                }
                if (INSTAGRAM_CTA_LABELS.contains(candidate) &&
                    (node.isClickable || resId.contains("button", ignoreCase = true) || resId.contains("cta", ignoreCase = true))
                ) {
                    hasCtaButton = true
                    if (matchedReason.isEmpty()) matchedReason = "cta:$candidate"
                }
            }
        }

        return when {
            hasAdLabel && (hasCtaButton || hasAdResId) ->
                AdClassificationResult(isAd = true, confidence = AdConfidence.HIGH, reason = matchedReason)
            hasAdLabel ->
                AdClassificationResult(isAd = true, confidence = AdConfidence.HIGH, reason = matchedReason)
            hasCtaButton && hasAdResId ->
                AdClassificationResult(isAd = true, confidence = AdConfidence.HIGH, reason = matchedReason)
            else ->
                AdClassificationResult(isAd = false, confidence = AdConfidence.NONE)
        }
    }

    fun classifyYouTubeShortsAd(
        containerDescription: String?,
        nodes: List<AdNodeContext>
    ): AdClassificationResult {
        val normContainerDesc = normalizeText(containerDescription)
        if (normContainerDesc.contains("sponsored") || isExplicitAdBadgeText(normContainerDesc)) {
            return AdClassificationResult(
                isAd = true,
                confidence = AdConfidence.HIGH,
                reason = "container_desc:$normContainerDesc"
            )
        }

        var hasAdLabel = false
        var hasCtaButton = false
        var hasAdResId = false
        var matchedReason = ""

        for (node in nodes) {
            if (!node.isVisibleToUser) continue
            val resId = node.viewIdResourceName
            if (isCaptionOrMetadataNode(resId)) continue

            if (hasAdResourceId(resId)) {
                hasAdResId = true
                if (matchedReason.isEmpty()) matchedReason = "resId:$resId"
            }

            val normText = normalizeText(node.text)
            val normDesc = normalizeText(node.contentDescription)

            for (candidate in listOf(normText, normDesc)) {
                if (candidate.isEmpty()) continue
                if (candidate == "sponsored" || candidate.contains("sponsored ad")) {
                    return AdClassificationResult(
                        isAd = true,
                        confidence = AdConfidence.HIGH,
                        reason = "explicit_label:$candidate"
                    )
                }
                if (isExplicitAdBadgeText(candidate)) {
                    hasAdLabel = true
                    if (matchedReason.isEmpty()) matchedReason = "ad_badge:$candidate"
                }
                if (YOUTUBE_CTA_LABELS.contains(candidate) &&
                    (node.isClickable || resId.contains("button", ignoreCase = true) || resId.contains("cta", ignoreCase = true))
                ) {
                    hasCtaButton = true
                    if (matchedReason.isEmpty()) matchedReason = "cta:$candidate"
                }
            }
        }

        return when {
            hasAdLabel && (hasCtaButton || hasAdResId) ->
                AdClassificationResult(isAd = true, confidence = AdConfidence.HIGH, reason = matchedReason)
            hasAdLabel ->
                AdClassificationResult(isAd = true, confidence = AdConfidence.HIGH, reason = matchedReason)
            hasCtaButton && hasAdResId ->
                AdClassificationResult(isAd = true, confidence = AdConfidence.HIGH, reason = matchedReason)
            else ->
                AdClassificationResult(isAd = false, confidence = AdConfidence.NONE)
        }
    }
}
