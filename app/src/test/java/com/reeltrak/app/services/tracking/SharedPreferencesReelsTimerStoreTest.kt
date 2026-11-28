package com.reeltrak.app.services.tracking

import android.app.Application
import android.content.Context
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class SharedPreferencesReelsTimerStoreTest {

    private lateinit var context: Context
    private lateinit var store: SharedPreferencesReelsTimerStore

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        store = SharedPreferencesReelsTimerStore(context, "test_reels_timer_prefs")
        store.clearState()
    }

    @Test
    fun returnsNullWhenNoStatePersisted() {
        assertNull(store.loadState())
    }

    @Test
    fun savingAndRestoringAccumulatedViewingTime() {
        val state = ReelsTimerPersistedState(
            accumulatedViewingTimeMs = 450_000L,
            lastActiveRealtimeMs = 120_000L,
            lastActiveWallClockMs = 1_700_000_100_000L
        )
        store.saveState(state)

        val restored = store.loadState()
        assertNotNull(restored)
        assertEquals(450_000L, restored!!.accumulatedViewingTimeMs)
        assertEquals(120_000L, restored.lastActiveRealtimeMs)
        assertEquals(1_700_000_100_000L, restored.lastActiveWallClockMs)
        assertNull(restored.breakStartRealtimeMs)
        assertNull(restored.breakStartWallClockMs)
        assertFalse(restored.cooldownActive)
    }

    @Test
    fun savingAndRestoringBreakTimestamps() {
        val state = ReelsTimerPersistedState(
            accumulatedViewingTimeMs = 600_000L,
            lastActiveRealtimeMs = 200_000L,
            lastActiveWallClockMs = 1_700_000_200_000L,
            breakStartRealtimeMs = 200_000L,
            breakStartWallClockMs = 1_700_000_200_000L,
            lastBootAnchorMs = 1_700_000_000_000L
        )
        store.saveState(state)

        val restored = store.loadState()
        assertNotNull(restored)
        assertEquals(600_000L, restored!!.accumulatedViewingTimeMs)
        assertEquals(200_000L, restored.breakStartRealtimeMs)
        assertEquals(1_700_000_200_000L, restored.breakStartWallClockMs)
        assertEquals(1_700_000_000_000L, restored.lastBootAnchorMs)
    }

    @Test
    fun savingAndRestoringCooldownState() {
        val state = ReelsTimerPersistedState(
            accumulatedViewingTimeMs = 0L,
            lastActiveRealtimeMs = 1_200_000L,
            lastActiveWallClockMs = 1_700_001_200_000L,
            cooldownActive = true,
            cooldownStartRealtimeMs = 1_200_000L,
            cooldownStartWallClockMs = 1_700_001_200_000L,
            cooldownDeadlineRealtimeMs = 2_400_000L,
            cooldownDeadlineWallClockMs = 1_700_002_400_000L,
            lastBootAnchorMs = 1_700_000_000_000L
        )
        store.saveState(state)

        val restored = store.loadState()
        assertNotNull(restored)
        assertTrue(restored!!.cooldownActive)
        assertEquals(1_200_000L, restored.cooldownStartRealtimeMs)
        assertEquals(1_700_001_200_000L, restored.cooldownStartWallClockMs)
        assertEquals(2_400_000L, restored.cooldownDeadlineRealtimeMs)
        assertEquals(1_700_002_400_000L, restored.cooldownDeadlineWallClockMs)
    }

    @Test
    fun clearingPersistedStateWhenStrictModeDisabled() {
        val state = ReelsTimerPersistedState(
            accumulatedViewingTimeMs = 900_000L,
            lastActiveRealtimeMs = 500_000L,
            lastActiveWallClockMs = 1_700_000_500_000L,
            cooldownActive = true
        )
        store.saveState(state)
        assertNotNull(store.loadState())

        store.clearState()
        assertNull(store.loadState())
    }

    @Test
    fun recoveryAcrossSimulatedReboot() {
        // First boot saves cooldown
        val initialStore = SharedPreferencesReelsTimerStore(context, "reboot_simulation_prefs")
        val state = ReelsTimerPersistedState(
            accumulatedViewingTimeMs = 0L,
            lastActiveRealtimeMs = 1_200_000L,
            lastActiveWallClockMs = 1_700_001_200_000L,
            cooldownActive = true,
            cooldownStartRealtimeMs = 1_200_000L,
            cooldownStartWallClockMs = 1_700_001_200_000L,
            cooldownDeadlineRealtimeMs = 2_400_000L,
            cooldownDeadlineWallClockMs = 1_700_002_400_000L,
            lastBootAnchorMs = 1_700_000_000_000L
        )
        initialStore.saveState(state)

        // New process/boot reopens SharedPreferences instance
        val newBootStore = SharedPreferencesReelsTimerStore(context, "reboot_simulation_prefs")
        val restored = newBootStore.loadState()
        assertNotNull(restored)
        assertTrue(restored!!.cooldownActive)
        assertEquals(1_700_001_200_000L, restored.cooldownStartWallClockMs)
        assertEquals(1_700_002_400_000L, restored.cooldownDeadlineWallClockMs)
    }

    @Test
    fun missingOrMalformedPersistedValuesHandledSafely() {
        // Manually write incomplete keys to SharedPreferences
        val prefs = context.getSharedPreferences("malformed_test_prefs", Context.MODE_PRIVATE)
        prefs.edit()
            .putLong("accumulated_viewing_time_ms", 300_000L)
            // Notice: break and cooldown keys are deliberately omitted
            .commit()

        val malformedStore = SharedPreferencesReelsTimerStore(context, "malformed_test_prefs")
        val restored = malformedStore.loadState()
        assertNotNull(restored)
        assertEquals(300_000L, restored!!.accumulatedViewingTimeMs)
        assertFalse(restored.ejectionPending)
        assertFalse(restored.cooldownIntroductoryShown)
        assertEquals(0, restored.cooldownMotivationalIndex)
    }

    @Test
    fun savingAndRestoringPendingEjectionAndNotificationSequence() {
        val state = ReelsTimerPersistedState(
            accumulatedViewingTimeMs = 1_200_000L,
            lastActiveRealtimeMs = 1_200_000L,
            lastActiveWallClockMs = 1_700_001_200_000L,
            ejectionPending = true,
            cooldownIntroductoryShown = true,
            cooldownMotivationalIndex = 3
        )
        store.saveState(state)

        val restored = store.loadState()
        assertNotNull(restored)
        assertTrue(restored!!.ejectionPending)
        assertTrue(restored.cooldownIntroductoryShown)
        assertEquals(3, restored.cooldownMotivationalIndex)
    }
}
