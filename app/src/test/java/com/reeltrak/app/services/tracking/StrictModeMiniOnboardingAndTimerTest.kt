package com.reeltrak.app.services.tracking

import com.reeltrak.app.features.dashboard.ui.components.StrictModeDurationValidator
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StrictModeMiniOnboardingAndTimerTest {

    private class FakeClock(
        var elapsedMs: Long = 10_000L,
        var wallMs: Long = 1_700_000_000_000L
    ) : ReelsTimerClock {
        override fun elapsedRealtime(): Long = elapsedMs
        override fun currentTimeMillis(): Long = wallMs
    }

    @Test
    fun `scrolling limit validation enforces 5 to 60 minutes`() {
        assertNull(StrictModeDurationValidator.validateScrollingMinutes("4"))
        assertNull(StrictModeDurationValidator.validateScrollingMinutes("61"))
        assertNull(StrictModeDurationValidator.validateScrollingMinutes("abc"))
        assertNull(StrictModeDurationValidator.validateScrollingMinutes(""))
        assertEquals(5, StrictModeDurationValidator.validateScrollingMinutes("5"))
        assertEquals(20, StrictModeDurationValidator.validateScrollingMinutes("20"))
        assertEquals(60, StrictModeDurationValidator.validateScrollingMinutes("60"))
    }

    @Test
    fun `cooldown duration validation enforces 5 to 180 minutes`() {
        assertNull(StrictModeDurationValidator.validateCooldownMinutes("4"))
        assertNull(StrictModeDurationValidator.validateCooldownMinutes("181"))
        assertNull(StrictModeDurationValidator.validateCooldownMinutes("12.5"))
        assertEquals(5, StrictModeDurationValidator.validateCooldownMinutes("5"))
        assertEquals(30, StrictModeDurationValidator.validateCooldownMinutes("30"))
        assertEquals(180, StrictModeDurationValidator.validateCooldownMinutes("180"))
    }

    @Test
    fun `inactivity reset formula clamps between 15 and 60 minutes`() {
        assertEquals(15, CumulativeReelsViewingTimerManager.calculateInactivityResetMinutes(5, 5))
        assertEquals(15, CumulativeReelsViewingTimerManager.calculateInactivityResetMinutes(5, 10))
        assertEquals(50, CumulativeReelsViewingTimerManager.calculateInactivityResetMinutes(20, 30))
        assertEquals(60, CumulativeReelsViewingTimerManager.calculateInactivityResetMinutes(30, 45))
        assertEquals(60, CumulativeReelsViewingTimerManager.calculateInactivityResetMinutes(60, 180))
    }

    @Test
    fun `timer manager uses dynamic scrolling limit and triggers ejection`() {
        val clock = FakeClock()
        val store = InMemoryReelsTimerStore()
        var ejected = false
        val manager = CumulativeReelsViewingTimerManager(
            clock = clock,
            persistenceStore = store,
            coroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined),
            onTriggerEjection = { ejected = true }
        )
        manager.updateLimits(scrollingLimitMinutes = 10, cooldownMinutes = 15)
        manager.setStrictModeEnabled(true)

        manager.onReelsViewerActive()
        // Advance 9 minutes -> not ejected yet
        clock.elapsedMs += 9 * 60_000L
        clock.wallMs += 9 * 60_000L
        manager.onNonReelsSurface()
        assertFalse(ejected)
        assertEquals(9 * 60_000L, manager.getAccumulatedViewingTimeMs())

        // Advance 10 minutes away (< 25 min inactivity reset) -> accumulated time preserved
        clock.elapsedMs += 10 * 60_000L
        clock.wallMs += 10 * 60_000L
        manager.onReelsViewerActive()
        assertEquals(9 * 60_000L, manager.getAccumulatedViewingTimeMs())

        // Advance 1 more minute -> reaches 10 min limit -> triggers ejection & 15 min cooldown
        clock.elapsedMs += 60_000L
        clock.wallMs += 60_000L
        manager.onNonReelsSurface(true)
        assertTrue(ejected)
        assertTrue(manager.isCooldownActive())
    }

    @Test
    fun `midnight transition does not reset accumulated viewing time or cooldown`() {
        val clock = FakeClock(
            elapsedMs = 10_000L,
            wallMs = 1_700_006_340_000L // 23:59:00 UTC-ish
        )
        val store = InMemoryReelsTimerStore()
        val manager = CumulativeReelsViewingTimerManager(
            clock = clock,
            persistenceStore = store,
            coroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined),
            onTriggerEjection = {}
        )
        manager.updateLimits(scrollingLimitMinutes = 20, cooldownMinutes = 30)
        manager.setStrictModeEnabled(true)

        manager.onReelsViewerActive()
        // Scroll 12 minutes across midnight (wall clock crosses 00:00, elapsed +12 min)
        clock.elapsedMs += 12 * 60_000L
        clock.wallMs += 12 * 60_000L
        manager.onNonReelsSurface(true)

        // Accumulated time must remain 12 minutes
        assertEquals(12 * 60_000L, manager.getAccumulatedViewingTimeMs())
    }

    @Test
    fun `mandatory manual trigger time entry blocks empty and invalid inputs`() {
        assertFalse(StrictModeDurationValidator.canProceedWithScrollingInput(""))
        assertFalse(StrictModeDurationValidator.canProceedWithScrollingInput("   "))
        assertFalse(StrictModeDurationValidator.canProceedWithScrollingInput("0"))
        assertFalse(StrictModeDurationValidator.canProceedWithScrollingInput("4"))
        assertFalse(StrictModeDurationValidator.canProceedWithScrollingInput("61"))
        assertFalse(StrictModeDurationValidator.canProceedWithScrollingInput("abc"))
        assertTrue(StrictModeDurationValidator.canProceedWithScrollingInput("5"))
        assertTrue(StrictModeDurationValidator.canProceedWithScrollingInput("20"))
        assertTrue(StrictModeDurationValidator.canProceedWithScrollingInput("60"))
    }

    @Test
    fun `mandatory manual cooldown entry blocks empty and invalid inputs`() {
        assertFalse(StrictModeDurationValidator.canProceedWithCooldownInput(""))
        assertFalse(StrictModeDurationValidator.canProceedWithCooldownInput("   "))
        assertFalse(StrictModeDurationValidator.canProceedWithCooldownInput("0"))
        assertFalse(StrictModeDurationValidator.canProceedWithCooldownInput("4"))
        assertFalse(StrictModeDurationValidator.canProceedWithCooldownInput("181"))
        assertFalse(StrictModeDurationValidator.canProceedWithCooldownInput("12.5"))
        assertTrue(StrictModeDurationValidator.canProceedWithCooldownInput("5"))
        assertTrue(StrictModeDurationValidator.canProceedWithCooldownInput("30"))
        assertTrue(StrictModeDurationValidator.canProceedWithCooldownInput("180"))
    }
}
