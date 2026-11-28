package com.reeltrak.app.services.notifications

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class SituationalNotificationEngineTest {

    @Test
    fun `critical restriction notification bypasses global cooldown and deduplicates by event id`() {
        var now = 1_000_000L
        val store = InMemoryNotificationStateStore()
        store.setLastGlobalNotificationMs(now - 60_000L) // within 15m global cooldown
        val engine = SituationalNotificationEngine(store, nowProvider = { now }, todayProvider = { "2026-11-26" })

        val ctx = ScrollingNotificationContext(
            isCurrentlyViewing = false,
            isStrictModeEnabled = true,
            continuousViewingMs = 20 * 60_000L,
            viewingLimitMs = 20 * 60_000L,
            dailyScrollingMs = 20 * 60_000L,
            dailySessionsCount = 1,
            timeSinceLastSessionMs = 0L,
            isRestrictionActive = true,
            restrictionEventId = "eject_1"
        )

        val first = engine.evaluate(ctx)
        assertNotNull(first)
        assertEquals(NotificationScenario.RESTRICTION_ACTIVATED, first?.scenario)
        assertEquals(NotificationPriority.CRITICAL, first?.priority)

        // Duplicate same event id must be suppressed
        val duplicate = engine.evaluate(ctx)
        assertNull(duplicate)
    }

    @Test
    fun `non-critical notifications are suppressed when user is not currently viewing`() {
        val store = InMemoryNotificationStateStore()
        val engine = SituationalNotificationEngine(store, nowProvider = { 10_000_000L }, todayProvider = { "2026-11-26" })

        val ctx = ScrollingNotificationContext(
            isCurrentlyViewing = false,
            isStrictModeEnabled = false,
            continuousViewingMs = 15 * 60_000L,
            viewingLimitMs = 20 * 60_000L,
            dailyScrollingMs = 50 * 60_000L,
            dailySessionsCount = 3,
            timeSinceLastSessionMs = 60_000L,
            isRestrictionActive = false
        )

        assertNull(engine.evaluate(ctx))
    }

    @Test
    fun `strict mode off recommends enabling strict mode when daily scrolling is high`() {
        val store = InMemoryNotificationStateStore()
        val engine = SituationalNotificationEngine(store, nowProvider = { 10_000_000L }, todayProvider = { "2026-11-26" })

        val ctx = ScrollingNotificationContext(
            isCurrentlyViewing = true,
            isStrictModeEnabled = false,
            continuousViewingMs = 5 * 60_000L,
            viewingLimitMs = 20 * 60_000L,
            dailyScrollingMs = 40 * 60_000L,
            dailySessionsCount = 2,
            timeSinceLastSessionMs = 10 * 60_000L,
            isRestrictionActive = false
        )

        val decision = engine.evaluate(ctx)
        assertNotNull(decision)
        assertEquals(NotificationScenario.STRICT_MODE_OFF_RECOMMENDATION, decision?.scenario)
    }

    @Test
    fun `global cooldown prevents notification spam`() {
        var now = 10_000_000L
        val store = InMemoryNotificationStateStore()
        val engine = SituationalNotificationEngine(store, nowProvider = { now }, todayProvider = { "2026-11-26" })

        val ctx = ScrollingNotificationContext(
            isCurrentlyViewing = true,
            isStrictModeEnabled = true,
            continuousViewingMs = 17 * 60_000L,
            viewingLimitMs = 20 * 60_000L,
            dailyScrollingMs = 17 * 60_000L,
            dailySessionsCount = 1,
            timeSinceLastSessionMs = 0L,
            isRestrictionActive = false
        )

        assertNotNull(engine.evaluate(ctx))
        now += 5 * 60_000L // 5 minutes later (< 15m global cooldown)
        assertNull(engine.evaluate(ctx))
    }

    @Test
    fun `youtube shorts and instagram reels restriction notifications are independent`() {
        val store = InMemoryNotificationStateStore()
        val engine = SituationalNotificationEngine(store, nowProvider = { 10_000_000L }, todayProvider = { "2026-11-26" })

        val igCtx = ScrollingNotificationContext(
            platform = NotificationPlatform.INSTAGRAM_REELS,
            isCurrentlyViewing = false,
            isStrictModeEnabled = true,
            continuousViewingMs = 20 * 60_000L,
            viewingLimitMs = 20 * 60_000L,
            dailyScrollingMs = 20 * 60_000L,
            dailySessionsCount = 1,
            timeSinceLastSessionMs = 0L,
            isRestrictionActive = true,
            restrictionEventId = "eject_shared_id"
        )

        val ytCtx = igCtx.copy(platform = NotificationPlatform.YOUTUBE_SHORTS)

        val igDecision = engine.evaluate(igCtx)
        val ytDecision = engine.evaluate(ytCtx)

        assertNotNull(igDecision)
        assertNotNull(ytDecision)
        assertEquals("INSTAGRAM_REELS_restriction_eject_shared_id", igDecision?.eventKey)
        assertEquals("YOUTUBE_SHORTS_restriction_eject_shared_id", ytDecision?.eventKey)
    }
}
