package com.reeltrak.app.services.notifications

import android.content.Context
import android.content.SharedPreferences
import dagger.hilt.android.qualifiers.ApplicationContext
import java.time.LocalDate
import javax.inject.Inject
import javax.inject.Singleton

enum class NotificationPriority {
    LOW,
    MEDIUM,
    HIGH,
    CRITICAL
}

enum class NotificationScenario(val priority: NotificationPriority) {
    SCROLLING_JUST_STARTED(NotificationPriority.LOW),
    HEALTHY_SCROLLING(NotificationPriority.LOW),
    RETURNING_AFTER_BREAK(NotificationPriority.LOW),
    IMPROVING_HABITS(NotificationPriority.LOW),
    STRICT_MODE_ON_ALIGNMENT(NotificationPriority.LOW),
    MODERATE_SCROLLING(NotificationPriority.MEDIUM),
    DAILY_SCROLLING_EXCESSIVE(NotificationPriority.MEDIUM),
    REPEATED_SESSIONS(NotificationPriority.MEDIUM),
    STRICT_MODE_OFF_RECOMMENDATION(NotificationPriority.MEDIUM),
    EXTENDED_SCROLLING(NotificationPriority.HIGH),
    APPROACHING_DOOMSCROLLING(NotificationPriority.HIGH),
    RESTRICTION_ACTIVATED(NotificationPriority.CRITICAL)
}

enum class NotificationPlatform(val contentLabel: String) {
    INSTAGRAM_REELS("Reels"),
    YOUTUBE_SHORTS("Shorts")
}

data class ScrollingNotificationContext(
    val platform: NotificationPlatform = NotificationPlatform.INSTAGRAM_REELS,
    val isCurrentlyViewing: Boolean,
    val isStrictModeEnabled: Boolean,
    val continuousViewingMs: Long,
    val viewingLimitMs: Long,
    val dailyScrollingMs: Long,
    val previousDayScrollingMs: Long = 0L,
    val dailySessionsCount: Int,
    val timeSinceLastSessionMs: Long,
    val isRestrictionActive: Boolean,
    val restrictionEventId: String? = null
)

data class NotificationDecision(
    val scenario: NotificationScenario,
    val priority: NotificationPriority,
    val title: String,
    val message: String,
    val eventKey: String
)

interface NotificationStateStore {
    fun getLastGlobalNotificationMs(): Long
    fun setLastGlobalNotificationMs(timestampMs: Long)
    fun getLastScenarioNotificationMs(scenario: NotificationScenario): Long
    fun setLastScenarioNotificationMs(scenario: NotificationScenario, timestampMs: Long)
    fun hasDeliveredToday(key: String, today: String): Boolean
    fun markDeliveredToday(key: String, today: String)
    fun hasDeliveredEvent(eventKey: String): Boolean
    fun markDeliveredEvent(eventKey: String)
}

class InMemoryNotificationStateStore : NotificationStateStore {
    private var lastGlobalMs: Long = 0L
    private val scenarioMs = mutableMapOf<NotificationScenario, Long>()
    private val deliveredToday = mutableMapOf<String, MutableSet<String>>()
    private val deliveredEvents = mutableSetOf<String>()

    override fun getLastGlobalNotificationMs(): Long = lastGlobalMs
    override fun setLastGlobalNotificationMs(timestampMs: Long) { lastGlobalMs = timestampMs }
    override fun getLastScenarioNotificationMs(scenario: NotificationScenario): Long = scenarioMs[scenario] ?: 0L
    override fun setLastScenarioNotificationMs(scenario: NotificationScenario, timestampMs: Long) {
        scenarioMs[scenario] = timestampMs
    }
    override fun hasDeliveredToday(key: String, today: String): Boolean =
        deliveredToday[today]?.contains(key) == true
    override fun markDeliveredToday(key: String, today: String) {
        deliveredToday.getOrPut(today) { mutableSetOf() }.add(key)
    }
    override fun hasDeliveredEvent(eventKey: String): Boolean = deliveredEvents.contains(eventKey)
    override fun markDeliveredEvent(eventKey: String) { deliveredEvents.add(eventKey) }
}

@Singleton
class SharedPreferencesNotificationStateStore @Inject constructor(
    @ApplicationContext context: Context
) : NotificationStateStore {
    private val prefs: SharedPreferences =
        context.getSharedPreferences("situational_notification_state_prefs", Context.MODE_PRIVATE)

    override fun getLastGlobalNotificationMs(): Long = prefs.getLong("last_global_ms", 0L)
    override fun setLastGlobalNotificationMs(timestampMs: Long) {
        prefs.edit().putLong("last_global_ms", timestampMs).apply()
    }

    override fun getLastScenarioNotificationMs(scenario: NotificationScenario): Long =
        prefs.getLong("scenario_${scenario.name}_ms", 0L)

    override fun setLastScenarioNotificationMs(scenario: NotificationScenario, timestampMs: Long) {
        prefs.edit().putLong("scenario_${scenario.name}_ms", timestampMs).apply()
    }

    override fun hasDeliveredToday(key: String, today: String): Boolean =
        prefs.getString("today_date", null) == today &&
            (prefs.getStringSet("today_keys", emptySet())?.contains(key) == true)

    override fun markDeliveredToday(key: String, today: String) {
        val currentDate = prefs.getString("today_date", null)
        val existing = if (currentDate == today) {
            prefs.getStringSet("today_keys", emptySet())?.toMutableSet() ?: mutableSetOf()
        } else {
            mutableSetOf()
        }
        existing.add(key)
        prefs.edit()
            .putString("today_date", today)
            .putStringSet("today_keys", existing)
            .apply()
    }

    override fun hasDeliveredEvent(eventKey: String): Boolean =
        prefs.getStringSet("delivered_events", emptySet())?.contains(eventKey) == true

    override fun markDeliveredEvent(eventKey: String) {
        val existing = prefs.getStringSet("delivered_events", emptySet())?.toMutableSet() ?: mutableSetOf()
        existing.add(eventKey)
        prefs.edit().putStringSet("delivered_events", existing).apply()
    }
}

/**
 * Central decision engine for intelligent, situational scrolling notifications.
 * Enforces priority ordering, global/per-scenario cooldowns, and duplicate prevention.
 */
class SituationalNotificationEngine(
    private val stateStore: NotificationStateStore,
    private val nowProvider: () -> Long = { System.currentTimeMillis() },
    private val todayProvider: () -> String = { LocalDate.now().toString() }
) {
    companion object {
        const val GLOBAL_COOLDOWN_MS = 15 * 60 * 1000L // 15 minutes
        const val SCENARIO_COOLDOWN_MS = 45 * 60 * 1000L // 45 minutes
        const val REPEATED_SESSION_GAP_MS = 5 * 60 * 1000L // 5 minutes
        const val RETURN_AFTER_BREAK_GAP_MS = 30 * 60 * 1000L // 30 minutes
    }

    fun evaluate(ctx: ScrollingNotificationContext): NotificationDecision? {
        val now = nowProvider()
        val today = todayProvider()

        val label = ctx.platform.contentLabel
        val prefix = ctx.platform.name

        // Critical enforcement notification: never suppressed by ordinary reminder cooldowns,
        // but deduplicated per restrictionEventId.
        if (ctx.isRestrictionActive && ctx.isStrictModeEnabled) {
            val eventKey = "${prefix}_restriction_${ctx.restrictionEventId ?: today}"
            if (!stateStore.hasDeliveredEvent(eventKey)) {
                stateStore.markDeliveredEvent(eventKey)
                stateStore.setLastScenarioNotificationMs(NotificationScenario.RESTRICTION_ACTIVATED, now)
                return NotificationDecision(
                    scenario = NotificationScenario.RESTRICTION_ACTIVATED,
                    priority = NotificationPriority.CRITICAL,
                    title = "Break time",
                    message = "You've been scrolling $label for a while. Time for a proper break.",
                    eventKey = eventKey
                )
            }
            return null
        }

        // Do not send non-critical reminders if user has already stopped scrolling.
        if (!ctx.isCurrentlyViewing) {
            return null
        }

        // Respect global cooldown for non-critical notifications.
        val lastGlobal = stateStore.getLastGlobalNotificationMs()
        if (lastGlobal > 0L && (now - lastGlobal) < GLOBAL_COOLDOWN_MS) {
            return null
        }

        val candidates = mutableListOf<NotificationDecision>()
        val progress = if (ctx.viewingLimitMs > 0L) {
            ctx.continuousViewingMs.toFloat() / ctx.viewingLimitMs.toFloat()
        } else 0f

        if (ctx.isStrictModeEnabled && progress >= 0.80f) {
            candidates.add(
                NotificationDecision(
                    scenario = NotificationScenario.APPROACHING_DOOMSCROLLING,
                    priority = NotificationPriority.HIGH,
                    title = "Heads up",
                    message = "You're getting close to needing a break.",
                    eventKey = "approaching_$today"
                )
            )
        } else if (ctx.continuousViewingMs >= 12 * 60 * 1000L) {
            candidates.add(
                NotificationDecision(
                    scenario = NotificationScenario.EXTENDED_SCROLLING,
                    priority = NotificationPriority.HIGH,
                    title = "Still scrolling?",
                    message = "You've been here a while. Maybe take a breather.",
                    eventKey = "extended_$today"
                )
            )
        }

        if (!ctx.isStrictModeEnabled && ctx.dailyScrollingMs >= 35 * 60 * 1000L) {
            candidates.add(
                NotificationDecision(
                    scenario = NotificationScenario.STRICT_MODE_OFF_RECOMMENDATION,
                    priority = NotificationPriority.MEDIUM,
                    title = "Scrolling is adding up",
                    message = "Reels has been getting a lot of your time today. Maybe turn Strict Mode on.",
                    eventKey = "strict_off_rec_$today"
                )
            )
        }

        if (ctx.dailyScrollingMs >= 45 * 60 * 1000L) {
            candidates.add(
                NotificationDecision(
                    scenario = NotificationScenario.DAILY_SCROLLING_EXCESSIVE,
                    priority = NotificationPriority.MEDIUM,
                    title = "A lot of Reels today",
                    message = "Reels has been getting a lot of your time today.",
                    eventKey = "daily_excessive_$today"
                )
            )
        }

        if (ctx.dailySessionsCount >= 4 && ctx.timeSinceLastSessionMs in 1L..REPEATED_SESSION_GAP_MS) {
            candidates.add(
                NotificationDecision(
                    scenario = NotificationScenario.REPEATED_SESSIONS,
                    priority = NotificationPriority.MEDIUM,
                    title = "Back again?",
                    message = "Back on Reels already? Take a second to reset.",
                    eventKey = "repeated_$today"
                )
            )
        }

        if (ctx.continuousViewingMs in (6 * 60 * 1000L)..(11 * 60 * 1000L)) {
            candidates.add(
                NotificationDecision(
                    scenario = NotificationScenario.MODERATE_SCROLLING,
                    priority = NotificationPriority.MEDIUM,
                    title = "Quick check-in",
                    message = "A little scroll turned into a whole session.",
                    eventKey = "moderate_$today"
                )
            )
        }

        if (ctx.previousDayScrollingMs > 20 * 60 * 1000L &&
            ctx.dailyScrollingMs < (ctx.previousDayScrollingMs * 0.7).toLong() &&
            ctx.dailySessionsCount >= 2
        ) {
            candidates.add(
                NotificationDecision(
                    scenario = NotificationScenario.IMPROVING_HABITS,
                    priority = NotificationPriority.LOW,
                    title = "Nice pace",
                    message = "Less scrolling today. Keep that energy.",
                    eventKey = "improving_$today"
                )
            )
        }

        if (ctx.timeSinceLastSessionMs >= RETURN_AFTER_BREAK_GAP_MS && ctx.continuousViewingMs < 60_000L) {
            candidates.add(
                NotificationDecision(
                    scenario = NotificationScenario.RETURNING_AFTER_BREAK,
                    priority = NotificationPriority.LOW,
                    title = "Reels again?",
                    message = "Reels again? Keep it intentional.",
                    eventKey = "return_break_$today"
                )
            )
        }

        val chosen = candidates
            .sortedByDescending { it.priority.ordinal }
            .firstOrNull { candidate ->
                val lastScenario = stateStore.getLastScenarioNotificationMs(candidate.scenario)
                val cooldownOk = lastScenario == 0L || (now - lastScenario) >= SCENARIO_COOLDOWN_MS
                val notDeliveredToday = !stateStore.hasDeliveredToday(candidate.scenario.name, today)
                cooldownOk && notDeliveredToday
            } ?: return null

        stateStore.setLastGlobalNotificationMs(now)
        stateStore.setLastScenarioNotificationMs(chosen.scenario, now)
        stateStore.markDeliveredToday(chosen.scenario.name, today)
        return chosen
    }
}
