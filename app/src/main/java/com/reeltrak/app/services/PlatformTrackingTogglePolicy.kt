package com.reeltrak.app.services

internal enum class EnableRootAction {
    ANALYZE,
    RETRY_ROOT,
    WAIT_FOR_TRACKED_RETURN,
    ABORT_DISABLED
}

/** Policy for choosing whether a platform-enable callback may enqueue current-window analysis. */
internal object PlatformTrackingTogglePolicy {
    fun decideEnableRootAction(
        isEnabled: Boolean,
        targetPackage: String,
        rootPackage: String?,
        isSystemOverlay: (String?) -> Boolean
    ): EnableRootAction = when {
        !isEnabled -> EnableRootAction.ABORT_DISABLED
        rootPackage == targetPackage -> EnableRootAction.ANALYZE
        rootPackage == null || isSystemOverlay(rootPackage) -> EnableRootAction.RETRY_ROOT
        else -> EnableRootAction.WAIT_FOR_TRACKED_RETURN
    }

    fun shouldApplyDisable(isCurrentlyEnabled: Boolean): Boolean = !isCurrentlyEnabled
}
