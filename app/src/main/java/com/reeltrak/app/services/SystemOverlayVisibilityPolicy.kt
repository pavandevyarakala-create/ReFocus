package com.reeltrak.app.services

import android.view.accessibility.AccessibilityEvent

/** Small package/event decisions shared with regression tests. */
internal object SystemOverlayVisibilityPolicy {
    enum class GuardAnalysisDecision {
        CLEAR_AND_ANALYZE,
        KEEP_HIDDEN
    }

    /**
     * Identifies volume control panels, sliders, and audio overlays across Android versions
     * and OEM custom skins (AOSP, Samsung One UI, Xiaomi MIUI/HyperOS, Motorola Moto UI, etc.).
     */
    fun isVolumeOverlay(
        packageName: String?,
        className: CharSequence? = null,
        viewIdResourceName: String? = null,
        text: CharSequence? = null,
        contentDescription: CharSequence? = null,
        windowTitle: CharSequence? = null
    ): Boolean {
        if (packageName == null) return false
        val isSystemOrVolumePkg = packageName == "com.android.systemui" ||
                                  packageName == "android" ||
                                  packageName == "com.samsung.android.systemui" ||
                                  packageName == "com.motorola.systemui" ||
                                  packageName.contains("volume", ignoreCase = true) ||
                                  packageName.contains("audio", ignoreCase = true) ||
                                  packageName.contains("sound", ignoreCase = true)

        if (!isSystemOrVolumePkg) return false

        val combined = "${className ?: ""} ${viewIdResourceName ?: ""} ${text ?: ""} ${contentDescription ?: ""} ${windowTitle ?: ""}".lowercase()

        return combined.contains("volume") ||
               combined.contains("volumedialog") ||
               combined.contains("volumerow") ||
               combined.contains("volumeslider") ||
               combined.contains("volumepanel") ||
               combined.contains("volumecontrol") ||
               combined.contains("secvolume") ||
               combined.contains("miuivolume") ||
               combined.contains("motvolume") ||
               combined.contains("audio_volume") ||
               combined.contains("sound_volume") ||
               combined.contains("stream_volume") ||
               combined.contains("seek_bar") ||
               combined.contains("seekbar")
    }

    /**
     * Checks an AccessibilityEvent for volume overlay indicators.
     */
    fun isVolumeEvent(event: AccessibilityEvent?): Boolean {
        if (event == null) return false
        val pkg = event.packageName?.toString() ?: return false
        val cls = event.className
        val textStr = try { event.text.joinToString(" ") } catch (_: Exception) { null }
        val descStr = try { event.contentDescription } catch (_: Exception) { null }

        return isVolumeOverlay(
            packageName = pkg,
            className = cls,
            text = textStr,
            contentDescription = descStr
        )
    }

    fun shouldHandleSystemUiEvent(
        isSystemUiPackage: Boolean,
        isWindowStateChanged: Boolean,
        guardAlreadyActive: Boolean,
        isVolumeEvent: Boolean = false
    ): Boolean = isSystemUiPackage && !isVolumeEvent && (isWindowStateChanged || guardAlreadyActive)

    fun shouldHideForActiveRoot(
        activeRootPackage: String?,
        isSystemOverlayPackage: (String?) -> Boolean
    ): Boolean = shouldHideForActiveRoot(activeRootPackage, false, isSystemOverlayPackage)

    fun shouldHideForActiveRoot(
        activeRootPackage: String?,
        isVolumeOverlay: Boolean,
        isSystemOverlayPackage: (String?) -> Boolean
    ): Boolean = isSystemOverlayPackage(activeRootPackage) && !isVolumeOverlay

    /** A tracked-app event alone is insufficient; the active window/root must agree as well. */
    fun canClearGuardForTrackedForeground(
        activeWindowPackage: String?,
        isTrackedPackage: (String) -> Boolean
    ): Boolean = activeWindowPackage != null && isTrackedPackage(activeWindowPackage)

    /**
     * An analysis may recover a stale System UI guard only from a freshly read active root.
     * Unknown and System UI roots both remain blocked; event package names are not accepted here.
     */
    fun decideGuardedAnalysis(
        guardActive: Boolean,
        freshRootPackage: String?,
        isTrackedPackage: (String) -> Boolean
    ): GuardAnalysisDecision =
        if (guardActive && freshRootPackage != null && isTrackedPackage(freshRootPackage)) {
            GuardAnalysisDecision.CLEAR_AND_ANALYZE
        } else {
            GuardAnalysisDecision.KEEP_HIDDEN
        }

    /** Only a confirmed tracked foreground root may replace a stale session-app identity. */
    fun shouldReconcileTrackedApp(
        currentApp: String?,
        confirmedRootPackage: String?,
        isTrackedPackage: (String) -> Boolean
    ): Boolean = confirmedRootPackage != null &&
        isTrackedPackage(confirmedRootPackage) &&
        currentApp != confirmedRootPackage
}
