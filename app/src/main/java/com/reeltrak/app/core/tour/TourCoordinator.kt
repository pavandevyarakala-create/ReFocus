package com.reeltrak.app.core.tour

import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.Modifier
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Target UI element IDs used throughout the guided onboarding tour.
 */
object TourTargets {
    const val HERO_PROGRESS_CARD = "hero_progress_card"
    const val STRICT_MODE_CARD = "strict_mode_card"
    const val LIVE_TODAYS_STATUS = "todays_status_card"
    const val ANALYTICS_TAB = "nav_analytics_tab"
    const val CALENDAR_TAB = "nav_calendar_tab"
    const val SETTINGS_TAB = "nav_settings_tab"
}

/**
 * Preferred position of the tooltip relative to the target element.
 */
enum class TooltipPosition {
    ABOVE,
    BELOW,
    AUTO
}

/**
 * Defines a step in the onboarding tour.
 */
data class TourStep(
    val id: String,
    val targetId: String,
    val title: String,
    val description: String,
    val targetScreenRoute: String,
    val preferredPosition: TooltipPosition = TooltipPosition.AUTO
)

/**
 * Centralized coordinator for the App Tour state and element coordinate registry.
 */
class TourCoordinator {

    private val _targetBounds = mutableMapOf<String, Rect>()
    private val _boundsVersion = MutableStateFlow(0)
    val boundsVersion: StateFlow<Int> = _boundsVersion.asStateFlow()

    private val _isTourActive = MutableStateFlow(false)
    val isTourActive: StateFlow<Boolean> = _isTourActive.asStateFlow()

    private val _currentStepIndex = MutableStateFlow(0)
    val currentStepIndex: StateFlow<Int> = _currentStepIndex.asStateFlow()

    val steps: List<TourStep> = listOf(
        TourStep(
            id = "reel_counter_limit",
            targetId = TourTargets.HERO_PROGRESS_CARD,
            title = "Your Scroll, Your Rules",
            description = "Track your scrolled reels in real time. Set a daily goal whenever you're ready to keep scrolling in check.",
            targetScreenRoute = "dashboard",
            preferredPosition = TooltipPosition.BELOW
        ),
        TourStep(
            id = "strict_mode",
            targetId = TourTargets.STRICT_MODE_CARD,
            title = "Time to Lock In",
            description = "Strict Mode takes things up a notch. It closes reel feeds when you hit your limit so you don't scroll on autopilot.",
            targetScreenRoute = "dashboard",
            preferredPosition = TooltipPosition.BELOW
        ),
        TourStep(
            id = "today_status",
            targetId = TourTargets.LIVE_TODAYS_STATUS,
            title = "Platform Breakdown",
            description = "A quick check on your scrolling pace across Instagram and YouTube.",
            targetScreenRoute = "dashboard",
            preferredPosition = TooltipPosition.ABOVE
        ),
        TourStep(
            id = "analytics",
            targetId = TourTargets.ANALYTICS_TAB,
            title = "Scroll Insights",
            description = "Discover your lifetime reels, daily averages, and habits as you take control of your time.",
            targetScreenRoute = "dashboard", // Highlights the bottom nav tab
            preferredPosition = TooltipPosition.ABOVE
        ),
        TourStep(
            id = "calendar_history",
            targetId = TourTargets.CALENDAR_TAB,
            title = "Streaks & Milestones",
            description = "Hit your scrolling goals to build your streak and unlock milestone badges.",
            targetScreenRoute = "dashboard", // Highlights the bottom nav tab
            preferredPosition = TooltipPosition.ABOVE
        ),
        TourStep(
            id = "settings",
            targetId = TourTargets.SETTINGS_TAB,
            title = "Your Preferences",
            description = "Tune notifications, customize appearance, or replay this guide anytime.",
            targetScreenRoute = "dashboard", // Highlights the bottom nav tab
            preferredPosition = TooltipPosition.ABOVE
        )
    )

    fun registerTarget(targetId: String, bounds: Rect) {
        if (_targetBounds[targetId] == bounds) return
        _targetBounds[targetId] = bounds
        if (_isTourActive.value) {
            _boundsVersion.value += 1
        }
    }

    fun getTargetBounds(targetId: String): Rect? {
        return _targetBounds[targetId]
    }

    fun startTour() {
        _currentStepIndex.value = 0
        _isTourActive.value = true
    }

    fun nextStep() {
        if (_currentStepIndex.value < steps.size - 1) {
            _currentStepIndex.value += 1
        } else {
            endTour()
        }
    }

    fun previousStep() {
        if (_currentStepIndex.value > 0) {
            _currentStepIndex.value -= 1
        }
    }

    fun endTour() {
        _isTourActive.value = false
        _currentStepIndex.value = 0
    }
}

val LocalTourCoordinator = staticCompositionLocalOf<TourCoordinator?> { null }

/**
 * Modifier to register an element's bounds with the tour coordinator.
 */
fun Modifier.tourTarget(targetId: String, coordinator: TourCoordinator?): Modifier {
    if (coordinator == null) return this
    return this.onGloballyPositioned { coordinates ->
        val bounds = coordinates.boundsInRoot()
        if (bounds.width > 0 && bounds.height > 0) {
            coordinator.registerTarget(targetId, bounds)
        }
    }
}
