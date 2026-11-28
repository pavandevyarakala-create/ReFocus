package com.reeltrak.app.services.tracking.engine.detector

import android.view.accessibility.AccessibilityNodeInfo
import com.reeltrak.app.services.tracking.engine.core.IReelDetector
import com.reeltrak.app.services.tracking.engine.model.DetectionSnapshot
import com.reeltrak.app.services.tracking.engine.model.InternalOverlayKind
import com.reeltrak.app.services.tracking.engine.model.SemanticFingerprint
import com.reeltrak.app.services.tracking.engine.model.SnapshotClassification
import android.util.Log

internal fun classifyInstagramOverlay(
    resourceId: String,
    className: String,
    hasCommentThreadDescendant: Boolean = false,
    hasLikesSurfaceDescendant: Boolean = false,
    isVisibleToUser: Boolean = true
): InternalOverlayKind = when {
    !isVisibleToUser -> InternalOverlayKind.NONE
    resourceId.contains("comment", ignoreCase = true) -> InternalOverlayKind.REEL_COMMENTS
    isInstagramLikesSurfaceIdentifier(resourceId) -> InternalOverlayKind.REEL_ENGAGEMENT
    resourceId.contains("clips_audio", ignoreCase = true) ||
        resourceId.contains("audio_pivot", ignoreCase = true) ||
        resourceId.contains("music_pivot", ignoreCase = true) ||
        resourceId.contains("audio_page", ignoreCase = true) ||
        resourceId.contains("sound_page", ignoreCase = true) ||
        resourceId.contains("sound_pivot", ignoreCase = true) -> InternalOverlayKind.REEL_ENGAGEMENT
    resourceId.contains("bottom_sheet_container", ignoreCase = true) ->
        when {
            hasCommentThreadDescendant -> InternalOverlayKind.REEL_COMMENTS
            hasLikesSurfaceDescendant -> InternalOverlayKind.REEL_ENGAGEMENT
            else -> InternalOverlayKind.GENERIC
        }
    className.contains("Dialog", ignoreCase = true) || className.contains("PopupWindow", ignoreCase = true) ->
        InternalOverlayKind.GENERIC
    else -> InternalOverlayKind.NONE
}

internal fun isInstagramLikesSurfaceIdentifier(resourceId: String): Boolean =
    listOf("likers_list", "likes_list", "liked_by", "likers_sheet", "likes_sheet", "reel_likes")
        .any { resourceId.contains(it, ignoreCase = true) }

internal fun classifyInstagramMissingContainer(
    nodesVisited: Int,
    hasOverlayCandidate: Boolean,
    hadAccessFailure: Boolean,
    hasConfirmedNonReelSurface: Boolean,
    wasTruncated: Boolean = false
): SnapshotClassification {
    if (hasConfirmedNonReelSurface) return SnapshotClassification.DISCARDED
    if (hadAccessFailure || wasTruncated) return SnapshotClassification.INCONCLUSIVE
    if (nodesVisited >= 8 && !hasOverlayCandidate) return SnapshotClassification.DISCARDED

    return SnapshotClassification.INCONCLUSIVE
}

class InstagramDetectorV2 : IReelDetector {
    override val platformName = "Instagram"
    val antiChimericFilter = InstagramAntiChimericFilter()

    companion object {
        private val USERNAME_CLEAN_REGEX = Regex("^[\\s\\d.,:/KkMmBb-]+$")
        private val GENERIC_UI_WORDS = setOf(
            "share", "remix", "audio", "save", "saved", "like", "liked",
            "comment", "comments", "sponsored", "suggested", "shop", "install",
            "subscribe", "subscribed", "join", "more", "report"
        )
    }

    override fun supports(packageName: String): Boolean {
        return packageName == "com.instagram.android"
    }

    private data class DiscoveryResult(
        val container: AccessibilityNodeInfo? = null,
        val overlayKind: InternalOverlayKind = InternalOverlayKind.NONE,
        val nodesVisited: Int = 0,
        val wasTruncated: Boolean = false,
        val hasConfirmedNonReelSurface: Boolean = false,
        val hasOverlayCandidate: Boolean = false,
        val hadAccessFailure: Boolean = false
    )

    private data class SheetDescendantEvidence(
        val hasCommentThread: Boolean,
        val hasLikesSurface: Boolean
    )

    private data class DiscoveryPass(val result: DiscoveryResult?)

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
            (result?.hasConfirmedNonReelSurface == true || snapshot.isDiscarded)) {
            try {
                onNonReelSurfaceConfirmed?.invoke()
            } catch (_: Throwable) { }
        }
        return snapshot
    }

    private fun discover(rootNode: AccessibilityNodeInfo): DiscoveryPass {
        // --- PASS 1: Targeted Anchor Discovery with Spatial Filtering ---
        val screenBounds = android.graphics.Rect()
        try {
            rootNode.getBoundsInScreen(screenBounds)
        } catch (_: Exception) {
            return DiscoveryPass(null)
        }
        val viewportCenterY = screenBounds.centerY()
        val viewportCenterX = screenBounds.centerX()

        val MAX_SHALLOW_NODES = 100
        val MAX_RECOVERY_DISCOVERY_NODES = 200
        val firstDiscovery = findReelContainer(rootNode, viewportCenterX, viewportCenterY, MAX_SHALLOW_NODES)
        val discovery = if (firstDiscovery.container == null &&
            firstDiscovery.overlayKind == InternalOverlayKind.NONE &&
            firstDiscovery.wasTruncated &&
            !firstDiscovery.hasConfirmedNonReelSurface) {
            findReelContainer(rootNode, viewportCenterX, viewportCenterY, MAX_RECOVERY_DISCOVERY_NODES)
        } else {
            firstDiscovery
        }
        return DiscoveryPass(discovery)
    }

    private fun completeAnalysis(rootNode: AccessibilityNodeInfo, pass: DiscoveryPass): DetectionSnapshot {
        val discovery = pass.result ?: return inconclusiveSnapshot(nodeCount = 0)

        if (discovery.overlayKind != InternalOverlayKind.NONE) {
            return DetectionSnapshot(
                classification = SnapshotClassification.DISCARDED,
                fingerprint = SemanticFingerprint("", "", ""),
                platform = platformName,
                nodeCount = discovery.nodesVisited,
                isInternalOverlay = true,
                internalOverlayKind = discovery.overlayKind
            )
        }

        val containerNode = discovery.container
        if (containerNode == null) {
            // A missing anchor can mean either a confirmed non-Reel screen or a transiently
            // incomplete accessibility hierarchy. Access failures must not count as positive
            // evidence that the tree was sufficiently populated to confirm an exit.
            val classification = classifyInstagramMissingContainer(
                nodesVisited = discovery.nodesVisited,
                hasOverlayCandidate = discovery.hasOverlayCandidate,
                hadAccessFailure = discovery.hadAccessFailure,
                hasConfirmedNonReelSurface = discovery.hasConfirmedNonReelSurface,
                wasTruncated = discovery.wasTruncated
            )
            return DetectionSnapshot(
                classification = classification,
                fingerprint = SemanticFingerprint("", "", "", platform = platformName),
                platform = platformName,
                nodeCount = discovery.nodesVisited,
                isInternalOverlay = false,
                hasConfirmedNonReelSurface = discovery.hasConfirmedNonReelSurface
            )
        }

        // --- PASS 2: Subtree BFS Extraction ---
        var creator = ""
        var hasReliableCreator = false
        var caption = ""
        var song = ""
        val adNodes = mutableListOf<AdNodeContext>()
        val MAX_EXTRACTION_NODES = 200
        val containerDesc = try {
            containerNode.contentDescription?.toString()?.trim()
        } catch (_: Exception) {
            null
        }
        val containerKey = try {
            val desc = containerDesc ?: ""
            if (desc.isNotBlank()) {
                desc
            } else {
                val viewId = containerNode.viewIdResourceName ?: "clips_pager"
                val bounds = android.graphics.Rect().also { containerNode.getBoundsInScreen(it) }
                "container_${viewId}_${bounds.width()}x${bounds.height()}_${containerNode.childCount}"
            }
        } catch (_: Exception) {
            "container_fallback"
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
                    val rawDesc = node.contentDescription?.toString() ?: ""
                    if (node.isVisibleToUser && (rawText.isNotBlank() || rawDesc.isNotBlank() || resId.isNotBlank())) {
                        adNodes.add(
                            AdNodeContext(
                                text = rawText,
                                contentDescription = rawDesc,
                                viewIdResourceName = resId,
                                isClickable = node.isClickable,
                                isVisibleToUser = node.isVisibleToUser
                            )
                        )
                    }
                    val isExplicitUserView = resId.contains("user_name", ignoreCase = true) ||
                        resId.contains("username", ignoreCase = true)
                    val explicitDesc = if (isExplicitUserView && rawText.isBlank()) {
                        val desc = node.contentDescription?.toString()?.trim() ?: ""
                        if (desc.isNotBlank() && !desc.contains("\n")) {
                            if (desc.contains("'s profile picture", ignoreCase = true)) {
                                desc.substringBefore("'s profile picture").trim().removePrefix("@")
                            } else if (desc.startsWith("Profile picture of ", ignoreCase = true)) {
                                desc.substringAfter("Profile picture of ").trim().removePrefix("@")
                            } else if (!desc.contains(" ")) {
                                desc.removePrefix("@")
                            } else ""
                        } else ""
                    } else ""
                    val text = rawText.ifBlank { explicitDesc }

                    if (node.isVisibleToUser && text.isNotBlank()) {
                        val isExplicitUsername = resId.contains("user_name", ignoreCase = true) ||
                            resId.contains("username", ignoreCase = true)
                        val parentNode = try { node.parent } catch (_: Exception) { null }
                        val isParentClickable = try {
                            parentNode?.isClickable == true
                        } finally {
                            try { parentNode?.recycle() } catch (_: Throwable) {}
                        }
                        val isFallbackUsername = !hasReliableCreator && text.length in 3..30 &&
                            !text.contains(" ") && !text.contains("\n") &&
                            (node.isClickable || isParentClickable) &&
                            !text.matches(USERNAME_CLEAN_REGEX) &&
                            !text.equals("Follow", ignoreCase = true) &&
                            !text.equals("Following", ignoreCase = true) &&
                            !GENERIC_UI_WORDS.contains(text.trim().lowercase()) &&
                            !resId.contains("caption", ignoreCase = true) &&
                            !resId.contains("music", ignoreCase = true) &&
                            !resId.contains("sound", ignoreCase = true)
                        if (isExplicitUsername) {
                            creator = text
                            hasReliableCreator = true
                        } else if (isFallbackUsername && creator.isBlank()) {
                            creator = text
                        }
                        if (resId.contains("caption", ignoreCase = true) &&
                            (caption.isBlank() || text.length > caption.length)) caption = text
                        if (resId.contains("music_title", ignoreCase = true)) song = text
                    }
                    creator.isNotBlank() && caption.isNotBlank() && song.isNotBlank()
                },
                recycle = { it.recycle() }
            )
        } finally {
            if (containerNode !== rootNode) try { containerNode.recycle() } catch (_: Throwable) {}
        }
        val nodesVisited = extraction.nodesVisited

        val adResult = AdClassifier.classifyInstagramAd(containerDesc, adNodes)
        if (adResult.isAd) {
            Log.d("InstagramDebug", "Ad excluded: reason=${adResult.reason}, nodes=$nodesVisited")
            return DetectionSnapshot(
                classification = SnapshotClassification.DISCARDED,
                fingerprint = SemanticFingerprint("", "", "", platform = platformName),
                platform = platformName,
                nodeCount = nodesVisited,
                isInternalOverlay = false,
                isExcludedAd = true
            )
        }

        val normalizedCaption = normalizeCaption(caption)
        val chimericResult = if (creator.isNotBlank()) {
            antiChimericFilter.inspect(containerKey, creator, normalizedCaption)
        } else {
            InstagramAntiChimericFilter.FilterResult.SUPPRESSED_PENDING
        }
        val classification = when (chimericResult) {
            InstagramAntiChimericFilter.FilterResult.SUPPRESSED_PENDING -> SnapshotClassification.PENDING
            else -> if (creator.isNotBlank()) SnapshotClassification.COMMITTED else SnapshotClassification.PENDING
        }

        if (com.reeltrak.app.BuildConfig.DEBUG) {
            Log.d("REEL_TRACE", "[TRACE_CHIMERIC] containerKey=$containerKey creator='$creator' result=$chimericResult")
            Log.d("REEL_TRACE", "[TRACE_DETECTOR] platform=Instagram creator='$creator' caption='$normalizedCaption' classification=$classification")
        }

        val snapshot = DetectionSnapshot(
            classification = classification,
            fingerprint = SemanticFingerprint(creator, normalizedCaption, song, platform = platformName),
            platform = platformName,
            nodeCount = nodesVisited,
            isInternalOverlay = false
        )

        Log.d("InstagramDebug", "Analyze: creator='$creator', caption='$caption' (norm='$normalizedCaption'), song='$song', classification=$classification, nodes=$nodesVisited")
        return snapshot
    }

    private fun isConfirmedNonReelIdentifier(resId: String, text: String = "", desc: String = ""): Boolean {
        val combined = "$resId $text $desc".lowercase()
        if (combined.isBlank()) return false
        return combined.contains("feed") ||
            combined.contains("mainfeed") ||
            combined.contains("newsfeed") ||
            combined.contains("profile") ||
            combined.contains("self_profile") ||
            combined.contains("user_profile") ||
            combined.contains("search") ||
            combined.contains("explore") ||
            combined.contains("direct") ||
            combined.contains("inbox") ||
            combined.contains("thread") ||
            combined.contains("messages") ||
            combined.contains("notification") ||
            combined.contains("activity_center") ||
            combined.contains("tab_bar") ||
            combined.contains("bottom_navigation") ||
            combined.contains("action_bar") ||
            combined.contains("toolbar") ||
            combined.contains("stories_tray") ||
            combined.contains("story_tray")
    }

    private fun isOverlayCandidateIdentifier(resId: String, className: String): Boolean {
        if (resId.isEmpty() && className.isEmpty()) return false
        return resId.contains("bottom_sheet", ignoreCase = true) ||
            resId.contains("comment", ignoreCase = true) ||
            isInstagramLikesSurfaceIdentifier(resId) ||
            resId.contains("clips_audio", ignoreCase = true) ||
            resId.contains("audio_pivot", ignoreCase = true) ||
            resId.contains("music_pivot", ignoreCase = true) ||
            resId.contains("audio_page", ignoreCase = true) ||
            resId.contains("sound_page", ignoreCase = true) ||
            resId.contains("sound_pivot", ignoreCase = true) ||
            className.contains("Dialog", ignoreCase = true) ||
            className.contains("PopupWindow", ignoreCase = true)
    }

    private fun findReelContainer(
        root: AccessibilityNodeInfo,
        centerX: Int,
        centerY: Int,
        maxShallowNodes: Int
    ): DiscoveryResult {
        val nodeBounds = android.graphics.Rect()
        var container: AccessibilityNodeInfo? = null
        var overlayKind = InternalOverlayKind.NONE
        var hasConfirmedNonReelSurface = false
        var hasOverlayCandidate = false
        val traversal = boundedAccessibilityBreadthFirst(
            root = root,
            maxNodes = maxShallowNodes,
            childCount = { it.childCount },
            childAt = { node, index -> node.getChild(index) },
            inspect = { node ->
                val resId = node.viewIdResourceName ?: ""
                val className = node.className?.toString() ?: ""

                if (isOverlayCandidateIdentifier(resId, className)) {
                    hasOverlayCandidate = true
                }

                // 1. Detect Overlay (Immediate pause signal)
                val isBottomSheet = resId.contains("bottom_sheet_container", ignoreCase = true)
                val isOverlayCandidate = if (isBottomSheet) {
                    node.isVisibleToUser && node.childCount > 0
                } else {
                    node.isVisibleToUser
                }
                if (isOverlayCandidate) {
                    val sheetEvidence = if (isBottomSheet) findSheetDescendantEvidence(node)
                        else SheetDescendantEvidence(false, false)
                    overlayKind = classifyInstagramOverlay(
                        resId,
                        className,
                        hasCommentThreadDescendant = sheetEvidence.hasCommentThread,
                        hasLikesSurfaceDescendant = sheetEvidence.hasLikesSurface
                    )
                    if (overlayKind != InternalOverlayKind.NONE) return@boundedAccessibilityBreadthFirst true
                }

                node.getBoundsInScreen(nodeBounds)
                val nodeText = node.text?.toString() ?: ""
                val nodeDesc = node.contentDescription?.toString() ?: ""
                // A specific, visible content surface covering the viewport center is evidence;
                // generic navigation/action-bar IDs and hidden retained nodes are not.
                if (node.isVisibleToUser && nodeBounds.contains(centerX, centerY) &&
                    isConfirmedNonReelIdentifier(resId, nodeText, nodeDesc)) {
                    hasConfirmedNonReelSurface = true
                }
                val isCentered = nodeBounds.contains(centerX, centerY)
                if (isCentered && (resId.contains("reels_viewer_root") || resId.contains("clips_viewer"))) {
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
            hasConfirmedNonReelSurface = hasConfirmedNonReelSurface,
            hasOverlayCandidate = hasOverlayCandidate,
            hadAccessFailure = traversal.hadAccessFailure
        )
    }

    private fun findSheetDescendantEvidence(subtreeRoot: AccessibilityNodeInfo): SheetDescendantEvidence {
        var hasCommentThread = false
        var hasLikesSurface = false
        boundedAccessibilityBreadthFirst(
            root = subtreeRoot,
            maxNodes = 100,
            childCount = { it.childCount },
            childAt = { node, index -> node.getChild(index) },
            inspect = { node ->
                val id = node.viewIdResourceName ?: ""
                if (node.isVisibleToUser) {
                    if (id.contains("comment_thread", ignoreCase = true)) hasCommentThread = true
                    if (isInstagramLikesSurfaceIdentifier(id)) hasLikesSurface = true
                }
                hasCommentThread || hasLikesSurface
            },
            recycle = { it.recycle() }
        )
        return SheetDescendantEvidence(hasCommentThread, hasLikesSurface)
    }

    private fun inconclusiveSnapshot(nodeCount: Int) = DetectionSnapshot(
        classification = SnapshotClassification.INCONCLUSIVE,
        fingerprint = SemanticFingerprint("", "", ""),
        platform = platformName,
        nodeCount = nodeCount,
        isInternalOverlay = false
    )

    internal fun normalizeCaption(caption: String): String =
        CaptionNormalizer.normalize(caption)
}
