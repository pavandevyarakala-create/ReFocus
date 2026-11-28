package com.reeltrak.app.services.tracking.engine.core

import android.view.accessibility.AccessibilityNodeInfo
import com.reeltrak.app.services.tracking.engine.model.DetectionSnapshot

/**
 * Interface for platform-specific detection logic (Instagram, YouTube, etc.)
 */
interface IReelDetector {
    val platformName: String
    
    /**
     * Identifies the current Reel and evaluates the environment.
     */
    fun analyze(rootNode: AccessibilityNodeInfo): DetectionSnapshot

    /**
     * Allows a detector to report a confirmed Reel/Short surface before extracting metadata.
     */
    suspend fun analyzeWithSurfaceConfirmation(
        rootNode: AccessibilityNodeInfo,
        onSurfaceConfirmed: suspend () -> Unit
    ): DetectionSnapshot = analyzeWithSurfaceConfirmation(rootNode, onSurfaceConfirmed, null)

    /**
     * Allows a detector to report a confirmed Reel/Short surface before extracting metadata,
     * or report early confirmation of a non-Reels surface to trigger immediate dismissal.
     * Implementations that cannot split those phases retain the normal synchronous behavior.
     */
    suspend fun analyzeWithSurfaceConfirmation(
        rootNode: AccessibilityNodeInfo,
        onSurfaceConfirmed: suspend () -> Unit,
        onNonReelSurfaceConfirmed: (suspend () -> Unit)?
    ): DetectionSnapshot = analyze(rootNode)
    
    /**
     * Checks if a given package belongs to this detector.
     */
    fun supports(packageName: String): Boolean
}
