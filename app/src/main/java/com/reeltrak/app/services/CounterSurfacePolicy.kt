package com.reeltrak.app.services

import com.reeltrak.app.services.tracking.SessionState
import com.reeltrak.app.services.tracking.engine.model.DetectionSnapshot
import com.reeltrak.app.services.tracking.engine.model.InternalOverlayKind

/** Determines whether a detected internal overlay still represents active reel content. */
internal object CounterSurfacePolicy {
    /**
     * This policy is applied only after a fresh active-root read confirms the same tracked app.
     * Any in-app transient overlay therefore keeps the counter visible while pausing counting;
     * a confirmed non-Reel surface follows the normal exit path instead.
     */
    private val overlayCounterVisibility = mapOf(
        InternalOverlayKind.NONE to true,
        InternalOverlayKind.REEL_COMMENTS to true,
        InternalOverlayKind.REEL_ENGAGEMENT to true,
        InternalOverlayKind.GENERIC to true
    )

    fun isPreservingReelOverlay(snapshot: DetectionSnapshot, sessionState: SessionState): Boolean =
        snapshot.isInternalOverlay &&
            (sessionState == SessionState.ACTIVE || sessionState == SessionState.PAUSED)

    fun isOverlayClosingTransition(snapshot: DetectionSnapshot, sessionState: SessionState): Boolean =
        sessionState == SessionState.PAUSED &&
            !snapshot.isInternalOverlay &&
            !snapshot.hasConfirmedNonReelSurface &&
            !snapshot.isCommitted &&
            !snapshot.isPending

    fun shouldShowCounterForOverlay(kind: InternalOverlayKind): Boolean =
        overlayCounterVisibility[kind] ?: false
}
