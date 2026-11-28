package com.reeltrak.app.services.tracking.engine.detector

import android.util.Log
import android.view.accessibility.AccessibilityNodeInfo
import com.reeltrak.app.services.tracking.engine.core.IReelDetector
import com.reeltrak.app.services.tracking.engine.model.DetectionSnapshot
import com.reeltrak.app.services.tracking.engine.model.InternalOverlayKind
import com.reeltrak.app.services.tracking.engine.model.SemanticFingerprint
import com.reeltrak.app.services.tracking.engine.model.SnapshotClassification

internal object YouTubeDiagnostics {
    fun logPackageDetection(pkg: String) {
        Log.i("YouTubeDiagnostics", "[YOUTUBE_DIAGNOSTIC] Package detected: pkg=$pkg")
    }

    fun logClassification(
        classification: SnapshotClassification,
        isOverlay: Boolean,
        overlayKind: InternalOverlayKind,
        nodeCount: Int,
        hasConfirmedNonShortsSurface: Boolean
    ) {
        Log.i(
            "YouTubeDiagnostics",
            "[YOUTUBE_DIAGNOSTIC] Shorts classification: result=$classification, isOverlay=$isOverlay, overlayKind=$overlayKind, nodes=$nodeCount, nonShortsSurface=$hasConfirmedNonShortsSurface"
        )
    }

    fun logScrollEventReceived(eventType: Int, fromIndex: Int) {
        Log.i("YouTubeDiagnostics", "[YOUTUBE_DIAGNOSTIC] Scroll event received: eventType=$eventType, fromIndex=$fromIndex")
    }

    fun logTransitionValidation(isValid: Boolean, reason: String) {
        if (isValid) {
            Log.i("YouTubeDiagnostics", "[YOUTUBE_DIAGNOSTIC] Transition validation SUCCESS: $reason")
        } else {
            Log.w("YouTubeDiagnostics", "[YOUTUBE_DIAGNOSTIC] Transition validation REJECTED: $reason")
        }
    }

    fun logCountIncrement(newCount: Int) {
        Log.i("YouTubeDiagnostics", "[YOUTUBE_DIAGNOSTIC] Counter incremented: newCount=$newCount")
    }
}

internal fun classifyYouTubeOverlay(
    resourceId: String,
    hasEngagementPanelDescendant: Boolean = false,
    hasLikesSurfaceDescendant: Boolean = false,
    isVisibleToUser: Boolean = true
): InternalOverlayKind {
    if (!isVisibleToUser) return InternalOverlayKind.NONE
    val lower = resourceId.lowercase()

    // On-screen action bar buttons (comment_button, like_button) on YouTube Shorts are NOT overlays
    if (lower.contains("button") || lower.contains("icon") || lower.contains("count")) {
        if (!lower.contains("bottom_sheet") && !lower.contains("dialog")) {
            return InternalOverlayKind.NONE
        }
    }

    return when {
        lower.contains("engagement_panel") -> InternalOverlayKind.REEL_ENGAGEMENT
        lower.contains("comments_sheet") || lower.contains("comment_section") ||
            lower.contains("comments_list") || lower.contains("comment_composer") -> InternalOverlayKind.REEL_COMMENTS
        lower.contains("comment") && !lower.contains("button") && !lower.contains("icon") && !lower.contains("count") -> InternalOverlayKind.REEL_COMMENTS
        isYouTubeLikesSurfaceIdentifier(resourceId) -> InternalOverlayKind.REEL_ENGAGEMENT
        lower.contains("sound_page") || lower.contains("audio_pivot") ||
            lower.contains("music_pivot") || lower.contains("pivot_header") ||
            lower.contains("shorts_audio_pivot") -> InternalOverlayKind.REEL_ENGAGEMENT
        lower.contains("bottom_sheet") ->
            if (hasEngagementPanelDescendant || hasLikesSurfaceDescendant) {
                InternalOverlayKind.REEL_ENGAGEMENT
            } else {
                InternalOverlayKind.GENERIC
            }
        lower.contains("dialog_container") -> InternalOverlayKind.GENERIC
        else -> InternalOverlayKind.NONE
    }
}

internal fun isYouTubeLikesSurfaceIdentifier(resourceId: String): Boolean =
    listOf("likers_list", "likes_list", "liked_by", "likes_panel", "like_details")
        .any { resourceId.contains(it, ignoreCase = true) }

internal fun classifyYouTubeMissingContainer(
    nodesVisited: Int,
    hasOverlayCandidate: Boolean,
    hadAccessFailure: Boolean,
    hasConfirmedNonShortsSurface: Boolean,
    wasTruncated: Boolean = false
): SnapshotClassification {
    if (hasConfirmedNonShortsSurface) return SnapshotClassification.DISCARDED
    if (hadAccessFailure || wasTruncated) return SnapshotClassification.INCONCLUSIVE
    if (nodesVisited >= 8 && !hasOverlayCandidate) return SnapshotClassification.DISCARDED

    return SnapshotClassification.INCONCLUSIVE
}

class YouTubeDetectorV2 : IReelDetector {
    override val platformName = "YouTube"

    companion object {
        private val USERNAME_CLEAN_REGEX = Regex("^[\\s\\d.,:/KkMmBb+-]+$")
        private val GENERIC_SHORTS_ACTIONS = setOf(
            "subscribe", "subscribed", "join", "share", "remix", "comment", "comments",
            "like", "likes", "dislike", "dislikes", "reply", "replies", "search", "shorts",
            "sound", "music", "audio", "create", "more", "save", "clip", "report",
            "download", "thanks", "live", "analytics", "pause", "play"
        )
    }

    override fun supports(packageName: String): Boolean {
        val matches = packageName == "com.google.android.youtube"
        if (matches) {
            YouTubeDiagnostics.logPackageDetection(packageName)
        }
        return matches
    }

    private data class DiscoveryResult(
        val container: AccessibilityNodeInfo? = null,
        val overlayKind: InternalOverlayKind = InternalOverlayKind.NONE,
        val nodesVisited: Int = 0,
        val wasTruncated: Boolean = false,
        val hasConfirmedNonShortsSurface: Boolean = false,
        val hasOverlayCandidate: Boolean = false,
        val hadAccessFailure: Boolean = false
    )

    private data class DiscoveryPass(
        val screenBounds: android.graphics.Rect?,
        val result: DiscoveryResult?
    )

    override fun analyze(rootNode: AccessibilityNodeInfo): DetectionSnapshot =
        completeAnalysis(rootNode, discover(rootNode))

    override suspend fun analyzeWithSurfaceConfirmation(
        rootNode: AccessibilityNodeInfo,
        onSurfaceConfirmed: suspend () -> Unit,
        onNonReelSurfaceConfirmed: (suspend () -> Unit)?
    ): DetectionSnapshot {
        val pass = discover(rootNode)
        val result = pass.result
        if (result?.container != null && result.overlayKind == InternalOverlayKind.NONE) {
            try {
                onSurfaceConfirmed()
            } catch (failure: Throwable) {
                if (result.container !== rootNode) {
                    try { result.container.recycle() } catch (_: Throwable) { }
                }
                throw failure
            }
        }
        val snapshot = completeAnalysis(rootNode, pass)
        if (result?.container == null && !snapshot.isInternalOverlay &&
            (result?.hasConfirmedNonShortsSurface == true || snapshot.isDiscarded)) {
            try {
                onNonReelSurfaceConfirmed?.invoke()
            } catch (_: Throwable) { }
        }
        return snapshot
    }

    private fun discover(rootNode: AccessibilityNodeInfo): DiscoveryPass {
        val screenBounds = android.graphics.Rect()
        try {
            rootNode.getBoundsInScreen(screenBounds)
        } catch (_: Exception) {
            return DiscoveryPass(null, null)
        }
        val viewportCenterY = screenBounds.centerY()
        val viewportCenterX = screenBounds.centerX()

        val MAX_SHALLOW_NODES = 100
        val MAX_RECOVERY_DISCOVERY_NODES = 200
        val firstDiscovery = findReelContainer(rootNode, viewportCenterX, viewportCenterY, MAX_SHALLOW_NODES, screenBounds)
        val discovery = if (firstDiscovery.container == null &&
            firstDiscovery.overlayKind == InternalOverlayKind.NONE &&
            firstDiscovery.wasTruncated &&
            !firstDiscovery.hasConfirmedNonShortsSurface) {
            findReelContainer(rootNode, viewportCenterX, viewportCenterY, MAX_RECOVERY_DISCOVERY_NODES, screenBounds)
        } else {
            firstDiscovery
        }
        return DiscoveryPass(screenBounds, discovery)
    }

    private fun completeAnalysis(rootNode: AccessibilityNodeInfo, pass: DiscoveryPass): DetectionSnapshot {
        val screenBounds = pass.screenBounds ?: return inconclusiveSnapshot(nodeCount = 0)
        val discovery = pass.result ?: return inconclusiveSnapshot(nodeCount = 0)

        if (discovery.overlayKind != InternalOverlayKind.NONE) {
            val snapshot = DetectionSnapshot(
                classification = SnapshotClassification.DISCARDED,
                fingerprint = SemanticFingerprint("", "", "", platform = platformName),
                platform = platformName,
                nodeCount = discovery.nodesVisited,
                isInternalOverlay = true,
                internalOverlayKind = discovery.overlayKind
            )
            YouTubeDiagnostics.logClassification(
                classification = snapshot.classification,
                isOverlay = true,
                overlayKind = discovery.overlayKind,
                nodeCount = discovery.nodesVisited,
                hasConfirmedNonShortsSurface = false
            )
            return snapshot
        }

        val containerNode = discovery.container
        if (containerNode == null) {
            val classification = classifyYouTubeMissingContainer(
                nodesVisited = discovery.nodesVisited,
                hasOverlayCandidate = discovery.hasOverlayCandidate,
                hadAccessFailure = discovery.hadAccessFailure,
                hasConfirmedNonShortsSurface = discovery.hasConfirmedNonShortsSurface,
                wasTruncated = discovery.wasTruncated
            )
            val snapshot = DetectionSnapshot(
                classification = classification,
                fingerprint = SemanticFingerprint("", "", "", platform = platformName),
                platform = platformName,
                nodeCount = discovery.nodesVisited,
                isInternalOverlay = false,
                hasConfirmedNonReelSurface = discovery.hasConfirmedNonShortsSurface
            )
            YouTubeDiagnostics.logClassification(
                classification = snapshot.classification,
                isOverlay = false,
                overlayKind = InternalOverlayKind.NONE,
                nodeCount = discovery.nodesVisited,
                hasConfirmedNonShortsSurface = discovery.hasConfirmedNonShortsSurface
            )
            return snapshot
        }

        // --- PASS 2: Metadata Extraction (Targeted to Active Visible Short) ---
        var creator = ""
        var hasReliableCreator = false
        var caption = ""
        var song = ""
        val adNodes = mutableListOf<AdNodeContext>()
        val MAX_EXTRACTION_NODES = 200
        val nodeBounds = android.graphics.Rect()
        val containerDesc = try {
            containerNode.contentDescription?.toString()?.trim()
        } catch (_: Exception) {
            null
        }

        val extraction = try {
            boundedAccessibilityBreadthFirst(
                root = containerNode,
                maxNodes = MAX_EXTRACTION_NODES,
                childCount = { it.childCount },
                childAt = { node, index -> node.getChild(index) },
                inspect = { node ->
                    val resId = node.viewIdResourceName ?: ""
                    val rawText = node.text?.toString() ?: ""
                    val isExplicitChannelView = resId.contains("channel_name", ignoreCase = true) ||
                        resId.contains("channel_title", ignoreCase = true) ||
                        resId.contains("creator", ignoreCase = true) ||
                        resId.contains("owner_title", ignoreCase = true) ||
                        resId.contains("channel_handle", ignoreCase = true) ||
                        resId.contains("uploader_name", ignoreCase = true) ||
                        resId.contains("author", ignoreCase = true)

                    val explicitDesc = if (isExplicitChannelView && rawText.isBlank()) {
                        val desc = node.contentDescription?.toString()?.trim() ?: ""
                        if (desc.startsWith("Go to channel ", ignoreCase = true)) {
                            desc.substringAfter("Go to channel ").trim()
                        } else if (desc.isNotBlank() && !desc.contains("\n") && !desc.contains(" ")) {
                            desc.removePrefix("@")
                        } else ""
                    } else ""
                    val text = rawText.ifBlank { explicitDesc }

                    node.getBoundsInScreen(nodeBounds)
                    val isInViewport = nodeBounds.isEmpty ||
                        (nodeBounds.bottom > screenBounds.top && nodeBounds.top < screenBounds.bottom)

                    if (node.isVisibleToUser && isInViewport && (rawText.isNotBlank() || !node.contentDescription.isNullOrBlank() || resId.isNotBlank())) {
                        adNodes.add(
                            AdNodeContext(
                                text = rawText,
                                contentDescription = node.contentDescription?.toString() ?: "",
                                viewIdResourceName = resId,
                                isClickable = node.isClickable,
                                isVisibleToUser = node.isVisibleToUser
                            )
                        )
                    }
                    if (node.isVisibleToUser && isInViewport && text.isNotBlank()) {
                        val isExplicitChannel = isExplicitChannelView

                        val isHandleChannel = !hasReliableCreator && text.startsWith("@") &&
                            !text.contains(" ") && !resId.contains("caption", ignoreCase = true) &&
                            !resId.contains("music", ignoreCase = true) && !resId.contains("sound", ignoreCase = true)

                        val isCandidateChannel = !hasReliableCreator && creator.isBlank() &&
                            isValidChannelCandidate(text, resId, node)

                        if (isExplicitChannel) {
                            creator = text
                            hasReliableCreator = true
                        } else if (isHandleChannel && (!hasReliableCreator || creator.isBlank())) {
                            creator = text
                            hasReliableCreator = true
                        } else if (isCandidateChannel && creator.isBlank()) {
                            creator = text
                        }

                        if ((resId.contains("video_caption", ignoreCase = true) ||
                             resId.contains("title_text", ignoreCase = true) ||
                             resId.contains("shorts_title", ignoreCase = true) ||
                             resId.contains("reel_title", ignoreCase = true)) &&
                            (caption.isBlank() || text.length > caption.length)) {
                            caption = text
                        }

                        if (resId.contains("sound_metadata", ignoreCase = true) ||
                            resId.contains("audio_title", ignoreCase = true) ||
                            resId.contains("music_title", ignoreCase = true)) {
                            song = text
                        }
                    }
                    creator.isNotBlank() && caption.isNotBlank() && song.isNotBlank()
                },
                recycle = { it.recycle() }
            )
        } finally {
            if (containerNode !== rootNode) try { containerNode.recycle() } catch (_: Throwable) {}
        }
        val nodesVisited = extraction.nodesVisited

        val adResult = AdClassifier.classifyYouTubeShortsAd(containerDesc, adNodes)
        if (adResult.isAd) {
            val snapshot = DetectionSnapshot(
                classification = SnapshotClassification.DISCARDED,
                fingerprint = SemanticFingerprint("", "", "", platform = platformName),
                platform = platformName,
                nodeCount = nodesVisited,
                isInternalOverlay = false,
                isExcludedAd = true
            )
            YouTubeDiagnostics.logClassification(
                classification = snapshot.classification,
                isOverlay = false,
                overlayKind = InternalOverlayKind.NONE,
                nodeCount = nodesVisited,
                hasConfirmedNonShortsSurface = false
            )
            return snapshot
        }

        val classification = if (creator.isNotBlank()) {
            SnapshotClassification.COMMITTED
        } else if (caption.isNotBlank() || song.isNotBlank()) {
            creator = caption.take(30).ifBlank { song.take(30) }
            SnapshotClassification.COMMITTED
        } else {
            SnapshotClassification.PENDING
        }

        val normalizedCaption = normalizeCaption(caption)

        val snapshot = DetectionSnapshot(
            classification = classification,
            fingerprint = SemanticFingerprint(creator, normalizedCaption, song, platform = platformName),
            platform = platformName,
            nodeCount = nodesVisited,
            isInternalOverlay = false
        )

        YouTubeDiagnostics.logClassification(
            classification = snapshot.classification,
            isOverlay = false,
            overlayKind = InternalOverlayKind.NONE,
            nodeCount = nodesVisited,
            hasConfirmedNonShortsSurface = false
        )

        return snapshot
    }

    private fun isConfirmedNonShortsIdentifier(resId: String, text: String = "", desc: String = ""): Boolean {
        val combined = "$resId $text $desc".lowercase()
        if (combined.isBlank()) return false

        // Shorts/Reels UI elements are never non-Shorts surfaces
        if (combined.contains("shorts") || combined.contains("reel")) return false

        // Non-Shorts surfaces in YouTube: Browse feed, Subscriptions, Library, Search, Watch player, Channel Header
        return combined.contains("browse") ||
            combined.contains("feed") ||
            combined.contains("home") ||
            combined.contains("subscriptions") ||
            combined.contains("library") ||
            combined.contains("search") ||
            combined.contains("results") ||
            combined.contains("watch_panel") ||
            combined.contains("watch_player") ||
            combined.contains("watch_while") ||
            combined.contains("player_view") ||
            combined.contains("channel_header") ||
            combined.contains("channel_page") ||
            combined.contains("channel_about") ||
            combined.contains("bottom_navigation") ||
            combined.contains("tab_bar") ||
            combined.contains("action_bar") ||
            combined.contains("toolbar")
    }

    private fun isValidChannelCandidate(text: String, resId: String, node: AccessibilityNodeInfo): Boolean {
        val trimmed = text.trim()
        if (trimmed.length !in 2..40 || trimmed.contains("\n")) return false
        if (trimmed.matches(USERNAME_CLEAN_REGEX)) return false
        val lower = trimmed.lowercase()
        if (GENERIC_SHORTS_ACTIONS.contains(lower)) return false
        if (lower.startsWith("http://") || lower.startsWith("https://")) return false
        if (resId.contains("caption", ignoreCase = true) ||
            resId.contains("music", ignoreCase = true) ||
            resId.contains("sound", ignoreCase = true) ||
            resId.contains("button", ignoreCase = true) ||
            resId.contains("badge", ignoreCase = true)) {
            return false
        }

        val isSelfClickable = node.isClickable
        val parentNode = try { node.parent } catch (_: Throwable) { null }
        val isParentClickable = parentNode?.isClickable ?: false
        try { parentNode?.recycle() } catch (_: Throwable) {}
        return isSelfClickable || isParentClickable
    }

    private fun isOverlayCandidateIdentifier(resId: String): Boolean {
        if (resId.isEmpty()) return false
        val lower = resId.lowercase()
        if (lower.contains("button") || lower.contains("icon") || lower.contains("count")) {
            if (!lower.contains("bottom_sheet") && !lower.contains("dialog")) {
                return false
            }
        }
        return lower.contains("engagement_panel") ||
            lower.contains("comments_sheet") ||
            lower.contains("comment_section") ||
            isYouTubeLikesSurfaceIdentifier(resId) ||
            lower.contains("sound_page") ||
            lower.contains("audio_pivot") ||
            lower.contains("music_pivot") ||
            lower.contains("pivot_header") ||
            lower.contains("shorts_audio_pivot") ||
            lower.contains("bottom_sheet") ||
            lower.contains("dialog_container")
    }

    private fun findReelContainer(
        root: AccessibilityNodeInfo,
        centerX: Int,
        centerY: Int,
        maxShallowNodes: Int,
        screenBounds: android.graphics.Rect
    ): DiscoveryResult {
        val nodeBounds = android.graphics.Rect()
        var container: AccessibilityNodeInfo? = null
        var overlayKind = InternalOverlayKind.NONE
        var hasConfirmedNonShortsSurface = false
        var hasOverlayCandidate = false

        val traversal = boundedAccessibilityBreadthFirst(
            root = root,
            maxNodes = maxShallowNodes,
            childCount = { it.childCount },
            childAt = { node, index -> node.getChild(index) },
            inspect = { node ->
                val resId = node.viewIdResourceName ?: ""

                if (isOverlayCandidateIdentifier(resId)) {
                    hasOverlayCandidate = true
                }

                // 1. Detect Overlay
                val isVisible = node.isVisibleToUser
                val hasEngagementPanelDescendant = isVisible && resId.contains("bottom_sheet", ignoreCase = true) &&
                    containsEngagementPanel(node)
                overlayKind = classifyYouTubeOverlay(
                    resId,
                    hasEngagementPanelDescendant,
                    isVisibleToUser = isVisible
                )
                if (overlayKind != InternalOverlayKind.NONE) return@boundedAccessibilityBreadthFirst true

                node.getBoundsInScreen(nodeBounds)
                val nodeText = node.text?.toString() ?: ""
                val nodeDesc = node.contentDescription?.toString() ?: ""

                if (node.isVisibleToUser && nodeBounds.contains(centerX, centerY) &&
                    isConfirmedNonShortsIdentifier(resId, nodeText, nodeDesc)) {
                    hasConfirmedNonShortsSurface = true
                }

                // 2. Detect Reel Container with Viewport-Aware Selection
                val isRecyclerOrViewer = resId.contains("reel_recycler") ||
                    resId.contains("shorts_viewer") ||
                    resId.contains("shorts_container", ignoreCase = true) ||
                    resId.contains("shorts_player_container", ignoreCase = true) ||
                    resId.contains("shorts_video_container", ignoreCase = true) ||
                    resId.contains("reel_container", ignoreCase = true) ||
                    resId.contains("reel_view_pager", ignoreCase = true) ||
                    resId.contains("shorts_pager", ignoreCase = true) ||
                    resId.contains("shorts_surface", ignoreCase = true)

                val isSinglePlayer = resId.contains("shorts_player") ||
                    resId.contains("reel_player", ignoreCase = true) ||
                    resId.contains("reel_item_by_index", ignoreCase = true) ||
                    resId.contains("player_view_container", ignoreCase = true) ||
                    resId.contains("shorts_layout", ignoreCase = true) ||
                    resId.contains("reel_layout", ignoreCase = true)

                if (isRecyclerOrViewer) {
                    val childBounds = android.graphics.Rect()
                    var bestChild: AccessibilityNodeInfo? = null
                    var bestScore = -1
                    var bestOverlap = -1

                    for (i in 0 until node.childCount) {
                        val child = node.getChild(i) ?: continue
                        var keepChild = false
                        try {
                            child.getBoundsInScreen(childBounds)
                            val containsCenter = childBounds.contains(centerX, centerY)
                            val spansVerticalCenter = childBounds.top <= centerY && childBounds.bottom >= centerY &&
                                childBounds.width() > 0 && childBounds.height() > 0
                            val overlapTop = maxOf(childBounds.top, screenBounds.top)
                            val overlapBottom = minOf(childBounds.bottom, screenBounds.bottom)
                            val verticalOverlap = maxOf(0, overlapBottom - overlapTop)

                            val score = when {
                                containsCenter -> 3
                                spansVerticalCenter -> 2
                                verticalOverlap > screenBounds.height() / 4 -> 1
                                else -> 0
                            }

                            if (score > bestScore || (score == bestScore && verticalOverlap > bestOverlap)) {
                                bestChild?.let { try { it.recycle() } catch (_: Throwable) {} }
                                bestChild = child
                                bestScore = score
                                bestOverlap = verticalOverlap
                                keepChild = true
                            }
                        } catch (_: Exception) { }
                        if (!keepChild) try { child.recycle() } catch (_: Throwable) {}
                    }
                    val centeredChild = bestChild
                    if (centeredChild != null && bestScore > 0) {
                        container = centeredChild
                        true
                    } else if (node.childCount == 0 && nodeBounds.contains(centerX, centerY)) {
                        container = node
                        true
                    } else false
                } else if (isSinglePlayer && nodeBounds.contains(centerX, centerY)) {
                    container = node
                    true
                } else if (containsShortsControls(node) && nodeBounds.contains(centerX, centerY) && node.childCount > 0) {
                    container = node
                    true
                } else false
            },
            retainMatchedNode = { it === container },
            recycle = { it.recycle() }
        )
        return DiscoveryResult(
            container = container,
            overlayKind = overlayKind,
            nodesVisited = traversal.nodesVisited,
            wasTruncated = traversal.wasTruncated,
            hasConfirmedNonShortsSurface = hasConfirmedNonShortsSurface,
            hasOverlayCandidate = hasOverlayCandidate,
            hadAccessFailure = traversal.hadAccessFailure
        )
    }

    private fun containsShortsControls(subtreeRoot: AccessibilityNodeInfo): Boolean {
        var found = false
        boundedAccessibilityBreadthFirst(
            root = subtreeRoot,
            maxNodes = 60,
            childCount = { it.childCount },
            childAt = { node, index -> node.getChild(index) },
            inspect = { node ->
                val id = node.viewIdResourceName?.lowercase() ?: ""
                val desc = node.contentDescription?.toString()?.lowercase() ?: ""
                if (id.contains("shorts_action_bar") || id.contains("reel_action_bar") ||
                    id.contains("sound_metadata") || id.contains("shorts_channel_title") ||
                    id.contains("reel_channel_title") || desc.contains("go to channel")) {
                    found = true
                }
                found
            },
            recycle = { it.recycle() }
        )
        return found
    }

    private fun containsEngagementPanel(subtreeRoot: AccessibilityNodeInfo): Boolean {
        var found = false
        boundedAccessibilityBreadthFirst(
            root = subtreeRoot,
            maxNodes = 100,
            childCount = { it.childCount },
            childAt = { node, index -> node.getChild(index) },
            inspect = { node ->
                found = node.isVisibleToUser && node.viewIdResourceName?.let { id ->
                    id.contains("engagement_panel", ignoreCase = true) ||
                        id.contains("comments_sheet", ignoreCase = true) ||
                        id.contains("comment_section", ignoreCase = true) ||
                        isYouTubeLikesSurfaceIdentifier(id) ||
                        id.contains("sound_page", ignoreCase = true) ||
                        id.contains("audio_pivot", ignoreCase = true)
                } == true
                found
            },
            recycle = { it.recycle() }
        )
        return found
    }

    internal fun normalizeCaption(caption: String): String =
        CaptionNormalizer.normalize(caption)

    private fun inconclusiveSnapshot(nodeCount: Int) = DetectionSnapshot(
        classification = SnapshotClassification.INCONCLUSIVE,
        fingerprint = SemanticFingerprint("", "", "", platform = platformName),
        platform = platformName,
        nodeCount = nodeCount,
        isInternalOverlay = false
    )
}
