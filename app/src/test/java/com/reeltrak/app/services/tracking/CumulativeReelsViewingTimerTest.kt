package com.reeltrak.app.services.tracking

import com.reeltrak.app.services.tracking.engine.model.DetectionSnapshot
import com.reeltrak.app.services.tracking.engine.model.InternalOverlayKind
import com.reeltrak.app.services.tracking.engine.model.SemanticFingerprint
import com.reeltrak.app.services.tracking.engine.model.SnapshotClassification
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger

/**
 * Comprehensive test suite verifying all behaviors for:
 * 1. Active Timer and Break Timer
 * 2. Pending Ejection on Reel Boundary
 * 3. Post-Ejection Cooldown Timer
 * 4. Motivational Cooldown Notifications
 * 5. Persistence, Process Death, and Reboot Recovery
 */
class CumulativeReelsViewingTimerTest {

    class TestReelsTimerClock(
        var elapsed: Long = 100_000L,
        var currentMs: Long = 1_700_000_000_000L
    ) : ReelsTimerClock {
        override fun elapsedRealtime(): Long = elapsed
        override fun currentTimeMillis(): Long = currentMs

        fun advance(durationMs: Long) {
            elapsed += durationMs
            currentMs += durationMs
        }

        fun simulateReboot(uptimeMs: Long = 5_000L, clockAdvanceMs: Long = 30_000L) {
            elapsed = uptimeMs
            currentMs += clockAdvanceMs
        }
    }

    class TestNotificationDispatcher : CooldownNotificationDispatcher {
        val dispatched = mutableListOf<String>()
        var introductoryCount = 0
        val motivationalIndices = mutableListOf<Int>()

        override fun showIntroductoryNotification() {
            dispatched.add("INTRO")
            introductoryCount++
        }

        override fun showMotivationalNotification(index: Int) {
            dispatched.add("MOTIVATIONAL_$index")
            motivationalIndices.add(index)
        }

        fun clear() {
            dispatched.clear()
            introductoryCount = 0
            motivationalIndices.clear()
        }
    }

    private lateinit var testClock: TestReelsTimerClock
    private lateinit var persistenceStore: InMemoryReelsTimerStore
    private lateinit var scope: CoroutineScope
    private val ejectionCount = AtomicInteger(0)
    private lateinit var notificationDispatcher: TestNotificationDispatcher
    private lateinit var manager: CumulativeReelsViewingTimerManager

    @Before
    fun setUp() {
        testClock = TestReelsTimerClock()
        persistenceStore = InMemoryReelsTimerStore()
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        ejectionCount.set(0)
        notificationDispatcher = TestNotificationDispatcher()

        manager = CumulativeReelsViewingTimerManager(
            clock = testClock,
            persistenceStore = persistenceStore,
            coroutineScope = scope,
            notificationDispatcher = notificationDispatcher,
            onTriggerEjection = {
                ejectionCount.incrementAndGet()
            }
        )
        manager.setStrictModeEnabled(true)
    }

    @After
    fun tearDown() {
        scope.cancel()
    }

    // ==========================================
    // 1. ACTIVE TIMER AND BREAK TIMER
    // ==========================================

    @Test
    fun freshReelsSessionStartsAtZero() {
        assertEquals(0L, manager.getAccumulatedViewingTimeMs())
        assertFalse(manager.isEjectionPending())
        assertFalse(manager.isEjectionRequiredOrInCooldown())
        assertFalse(manager.isCooldownActive())
    }

    @Test
    fun activeViewingAccumulatesCorrectlyToExactly20Minutes() {
        manager.onReelsViewerActive()
        testClock.advance(5 * 60 * 1000L) // 5 minutes
        assertEquals(300_000L, manager.getAccumulatedViewingTimeMs())

        manager.onReelsViewerActive()
        testClock.advance(15 * 60 * 1000L) // 15 more minutes -> 20:00 total
        manager.onReelsViewerActive()

        assertEquals(1_200_000L, manager.getAccumulatedViewingTimeMs())
        assertTrue(manager.isEjectionPending())
        // Viewing time remains capped at exactly 20 minutes
        testClock.advance(2 * 60 * 1000L)
        manager.onReelsViewerActive()
        assertEquals(1_200_000L, manager.getAccumulatedViewingTimeMs())
    }

    @Test
    fun leavingReelsPausesAccumulation() {
        manager.onReelsViewerActive()
        testClock.advance(5 * 60 * 1000L) // 5 minutes
        manager.onNonReelsSurface(confirmedExit = true)

        assertEquals(300_000L, manager.getAccumulatedViewingTimeMs())

        // While away, accumulated time does not increase
        testClock.advance(3 * 60 * 1000L)
        assertEquals(300_000L, manager.getAccumulatedViewingTimeMs())
    }

    @Test
    fun returningBefore10MinutesResumesAccumulation() {
        manager.onReelsViewerActive()
        testClock.advance(5 * 60 * 1000L) // 5 minutes
        manager.onNonReelsSurface(confirmedExit = true)

        testClock.advance(9 * 60 * 1000L + 59 * 1000L) // 9m 59s away (< 10m)
        manager.onReelsViewerActive()

        assertEquals(300_000L, manager.getAccumulatedViewingTimeMs())

        testClock.advance(2 * 60 * 1000L)
        assertEquals(420_000L, manager.getAccumulatedViewingTimeMs())
    }

    @Test
    fun returningAtExactly10MinutesResetsAccumulation() {
        manager.onReelsViewerActive()
        testClock.advance(15 * 60 * 1000L) // 15 minutes
        manager.onNonReelsSurface(confirmedExit = true)

        // Away for exactly 10 minutes (600,000 ms)
        testClock.advance(10 * 60 * 1000L)
        manager.onReelsViewerActive()

        // Reset to 0
        assertEquals(0L, manager.getAccumulatedViewingTimeMs())
    }

    @Test
    fun temporaryAccessibilityEventLossDoesNotCreateFalseExit() {
        manager.onReelsViewerActive()
        testClock.advance(12 * 60 * 1000L) // 12 minutes
        assertEquals(720_000L, manager.getAccumulatedViewingTimeMs())

        // Inconclusive gap of 200 ms without non-reels surface confirmation
        testClock.advance(200L)

        manager.onReelsViewerActive()
        assertTrue(manager.getAccumulatedViewingTimeMs() >= 720_000L)
    }

    @Test
    fun internalOverlaysDoNotIncorrectlyResetAccumulatedTime() {
        manager.onReelsViewerActive()
        testClock.advance(8 * 60 * 1000L) // 8 minutes

        // User opens comments (internal overlay)
        manager.onInternalOverlayActive()
        assertEquals(480_000L, manager.getAccumulatedViewingTimeMs())

        testClock.advance(3 * 60 * 1000L)
        // Viewing time paused while in comments
        assertEquals(480_000L, manager.getAccumulatedViewingTimeMs())

        // Comments closed, back to Reel viewer
        manager.onReelsViewerActive()
        assertEquals(480_000L, manager.getAccumulatedViewingTimeMs())

        testClock.advance(2 * 60 * 1000L)
        assertEquals(600_000L, manager.getAccumulatedViewingTimeMs())
    }

    @Test
    fun screenOffDoesNotAccumulateViewingTime() {
        manager.onReelsViewerActive()
        testClock.advance(5 * 60 * 1000L) // 5 minutes

        // Screen turned off / locked
        manager.onScreenStateChanged(isInteractiveAndUnlocked = false)
        assertEquals(300_000L, manager.getAccumulatedViewingTimeMs())

        testClock.advance(4 * 60 * 1000L)
        // Locked time did not accumulate
        assertEquals(300_000L, manager.getAccumulatedViewingTimeMs())

        manager.onScreenStateChanged(isInteractiveAndUnlocked = true)
        manager.onReelsViewerActive()
        // Resumes without corruption
        assertEquals(300_000L, manager.getAccumulatedViewingTimeMs())
    }

    @Test
    fun screenOffFor10MinutesOrMoreResetsAccumulatedTime() {
        manager.onReelsViewerActive()
        testClock.advance(5 * 60 * 1000L) // 5 minutes
        manager.onScreenStateChanged(isInteractiveAndUnlocked = false)

        testClock.advance(10 * 60 * 1000L) // 10 minutes away
        manager.onScreenStateChanged(isInteractiveAndUnlocked = true)
        manager.onReelsViewerActive()

        // 10 minutes break resets to 0
        assertEquals(0L, manager.getAccumulatedViewingTimeMs())
    }

    @Test
    fun rapidTransitionsDoNotCorruptState() {
        for (i in 1..50) {
            manager.onReelsViewerActive()
            testClock.advance(50L)
            manager.onInternalOverlayActive()
            testClock.advance(50L)
            manager.onReelsViewerActive()
            testClock.advance(50L)
        }
        // State remains coherent and accumulated time is bounded
        assertTrue(manager.getAccumulatedViewingTimeMs() > 0L)
        assertFalse(manager.isCooldownActive())
    }

    // ==========================================
    // 2. PENDING EJECTION
    // ==========================================

    @Test
    fun reaching20MinutesImmediatelyTriggersEjectionCallback() {
        manager.onReelsViewerActive()
        testClock.advance(20 * 60 * 1000L)
        manager.onReelsViewerActive()

        // 20 minutes reached -> triggers viewing-limit ejection callback
        assertEquals(1, ejectionCount.get())
        assertTrue(manager.isEjectionRequiredOrInCooldown())
        // Cooldown has not begun yet; starts only when ejection is actually executed
        assertFalse(manager.isCooldownActive())
    }

    @Test
    fun viewingLimitCallbackExecutesAtThreshold() {
        manager.onReelsViewerActive()
        testClock.advance(20 * 60 * 1000L)
        manager.onReelsViewerActive()

        assertEquals(1, ejectionCount.get())
        assertTrue(manager.isEjectionRequiredOrInCooldown())

        // Additional events for the same session do not duplicate ejections while already triggered
        testClock.advance(10 * 1000L)
        manager.onReelsViewerActive()
        assertEquals(1, ejectionCount.get())
    }

    @Test
    fun duplicateEventsDoNotTriggerMultipleEjections() {
        manager.onReelsViewerActive()
        testClock.advance(20 * 60 * 1000L)
        manager.onReelsViewerActive()
        assertEquals(1, ejectionCount.get())

        // Multiple rapid events
        manager.onReelsViewerActive()
        manager.onReelsViewerActive()
        assertEquals(1, ejectionCount.get())
    }

    @Test
    fun nonReelsSurfacesDoNotTriggerEjection() {
        manager.onReelsViewerActive()
        testClock.advance(15 * 60 * 1000L) // 15 minutes (< 20m)
        manager.onReelsViewerActive()

        // Non-reels surface (Home feed, Explore, DMs) does not trigger ejection
        manager.onNonReelsSurface(confirmedExit = true)
        assertEquals(0, ejectionCount.get())
        assertFalse(manager.isEjectionRequiredOrInCooldown())
    }

    @Test
    fun leavingAndReturningBefore10MinutesPreservesAccumulatedTime() {
        manager.onReelsViewerActive()
        testClock.advance(15 * 60 * 1000L) // 15 minutes
        manager.onNonReelsSurface(confirmedExit = true)
        testClock.advance(4 * 60 * 1000L) // 4 minutes away

        // Returns to Reels
        manager.onReelsViewerActive()
        assertEquals(15 * 60 * 1000L, manager.getAccumulatedViewingTimeMs())
        assertEquals(0, ejectionCount.get())

        // 5 more minutes completes the 20 minutes
        testClock.advance(5 * 60 * 1000L)
        manager.onReelsViewerActive()
        assertEquals(1, ejectionCount.get())
        assertTrue(manager.isEjectionRequiredOrInCooldown())
    }

    @Test
    fun tenMinuteBreakResetClearsViewingTime() {
        manager.onReelsViewerActive()
        testClock.advance(15 * 60 * 1000L)
        manager.onNonReelsSurface(confirmedExit = true)
        testClock.advance(10 * 60 * 1000L) // 10 minutes away

        // Returns to Reels after 10m reset
        manager.onReelsViewerActive()

        // Timer reset to 0
        assertEquals(0L, manager.getAccumulatedViewingTimeMs())
        assertEquals(0, ejectionCount.get())
    }

    @Test
    fun timerStateSurvivesProcessAndServiceRecreation() {
        manager.onReelsViewerActive()
        testClock.advance(15 * 60 * 1000L)
        manager.onReelsViewerActive()

        manager.onDestroy()

        // Recreate manager
        val recreatedManager = CumulativeReelsViewingTimerManager(
            clock = testClock,
            persistenceStore = persistenceStore,
            coroutineScope = scope,
            notificationDispatcher = notificationDispatcher,
            onTriggerEjection = { ejectionCount.incrementAndGet() }
        )
        recreatedManager.setStrictModeEnabled(true)

        // State is safely recovered!
        assertEquals(15 * 60 * 1000L, recreatedManager.getAccumulatedViewingTimeMs())
        assertEquals(0, ejectionCount.get())

        // 5 more minutes completes 20 minutes
        recreatedManager.onReelsViewerActive()
        testClock.advance(5 * 60 * 1000L)
        recreatedManager.onReelsViewerActive()
        assertEquals(1, ejectionCount.get())
        assertTrue(recreatedManager.isEjectionRequiredOrInCooldown())
    }

    @Test
    fun cooldownBeginsOnlyOnActualEjection() {
        manager.onReelsViewerActive()
        testClock.advance(20 * 60 * 1000L)
        manager.onReelsViewerActive()

        // Limit reached, ejection callback fired
        assertEquals(1, ejectionCount.get())
        assertTrue(manager.isEjectionRequiredOrInCooldown())

        // Cooldown has NOT begun until actual ejection action executes
        assertFalse(manager.isCooldownActive())

        // Service executes actual ejection action
        manager.onEjectionTriggered()

        // NOW cooldown begins exactly once!
        assertTrue(manager.isCooldownActive())
        assertEquals(0L, manager.getAccumulatedViewingTimeMs())
    }

    // ==========================================
    // 3. COOLDOWN
    // ==========================================

    @Test
    fun reEntryDuringCooldownIsBlocked() {
        manager.onReelsViewerActive()
        testClock.advance(20 * 60 * 1000L)
        manager.onReelsViewerActive()
        manager.onReelIncrement()
        manager.onEjectionTriggered()

        assertTrue(manager.isCooldownActive())
        val ejectionsBefore = ejectionCount.get()

        // Attempting to enter Reels during cooldown triggers immediate ejection
        manager.onReelsViewerActive()
        assertEquals(ejectionsBefore + 1, ejectionCount.get())
    }

    @Test
    fun repeatedAttemptsDoNotExtendCooldown() {
        manager.onReelsViewerActive()
        testClock.advance(20 * 60 * 1000L)
        manager.onReelsViewerActive()
        manager.onReelIncrement()
        manager.onEjectionTriggered()

        // Advance 10 minutes into the 20-minute cooldown
        testClock.advance(10 * 60 * 1000L)

        // Multiple entry attempts
        manager.onNonReelsSurface(confirmedExit = true)
        manager.onReelsViewerActive()
        manager.onNonReelsSurface(confirmedExit = true)
        manager.onReelsViewerActive()

        // Remaining cooldown is still exactly 10 minutes
        testClock.advance(10 * 60 * 1000L + 1000L) // 20m 1s total
        assertFalse(manager.isCooldownActive())
    }

    @Test
    fun cooldownSurvivesProcessDeath() {
        manager.onReelsViewerActive()
        testClock.advance(20 * 60 * 1000L)
        manager.onReelsViewerActive()
        manager.onReelIncrement()
        manager.onEjectionTriggered()

        testClock.advance(5 * 60 * 1000L) // 5 minutes in

        manager.onDestroy()

        val recreated = CumulativeReelsViewingTimerManager(
            clock = testClock,
            persistenceStore = persistenceStore,
            coroutineScope = scope,
            notificationDispatcher = notificationDispatcher,
            onTriggerEjection = { ejectionCount.incrementAndGet() }
        )
        recreated.setStrictModeEnabled(true)

        assertTrue(recreated.isCooldownActive())

        // 14 minutes later: still active
        testClock.advance(14 * 60 * 1000L)
        assertTrue(recreated.isCooldownActive())

        // 2 more minutes: expired
        testClock.advance(2 * 60 * 1000L)
        assertFalse(recreated.isCooldownActive())
    }

    @Test
    fun cooldownSurvivesReboot() {
        manager.onReelsViewerActive()
        testClock.advance(20 * 60 * 1000L)
        manager.onReelsViewerActive()
        manager.onReelIncrement()
        manager.onEjectionTriggered()

        testClock.advance(5 * 60 * 1000L) // 5m in

        // Simulate reboot
        testClock.simulateReboot(uptimeMs = 10_000L, clockAdvanceMs = 30_000L)

        val postBoot = CumulativeReelsViewingTimerManager(
            clock = testClock,
            persistenceStore = persistenceStore,
            coroutineScope = scope,
            notificationDispatcher = notificationDispatcher,
            onTriggerEjection = { ejectionCount.incrementAndGet() }
        )
        postBoot.setStrictModeEnabled(true)

        assertTrue(postBoot.isCooldownActive())
    }

    @Test
    fun expiredCooldownStartsAFreshSession() {
        manager.onReelsViewerActive()
        testClock.advance(20 * 60 * 1000L)
        manager.onReelsViewerActive()
        manager.onReelIncrement()
        manager.onEjectionTriggered()

        // Wait out 20 minutes
        testClock.advance(20 * 60 * 1000L + 1000L)
        assertFalse(manager.isCooldownActive())

        // Fresh session starts at 0
        manager.onReelsViewerActive()
        assertEquals(0L, manager.getAccumulatedViewingTimeMs())
        testClock.advance(3 * 60 * 1000L)
        assertEquals(180_000L, manager.getAccumulatedViewingTimeMs())
    }

    @Test
    fun cooldownExpirationWhileServiceIsInactiveIsHandledCorrectly() {
        manager.onReelsViewerActive()
        testClock.advance(20 * 60 * 1000L)
        manager.onReelsViewerActive()
        manager.onReelIncrement()
        manager.onEjectionTriggered()
        manager.onDestroy()

        // Service inactive for 45 minutes (> 20 minutes cooldown)
        testClock.advance(45 * 60 * 1000L)

        val freshServiceManager = CumulativeReelsViewingTimerManager(
            clock = testClock,
            persistenceStore = persistenceStore,
            coroutineScope = scope,
            notificationDispatcher = notificationDispatcher,
            onTriggerEjection = { ejectionCount.incrementAndGet() }
        )
        freshServiceManager.setStrictModeEnabled(true)

        assertFalse(freshServiceManager.isCooldownActive())
        assertFalse(freshServiceManager.isEjectionRequiredOrInCooldown())
        assertEquals(0L, freshServiceManager.getAccumulatedViewingTimeMs())
    }

    // ==========================================
    // 4. MOTIVATIONAL NOTIFICATIONS
    // ==========================================

    @Test
    fun firstGenuineAttemptDisplaysIntroductoryNotification() {
        manager.onReelsViewerActive()
        testClock.advance(20 * 60 * 1000L)
        manager.onReelsViewerActive()
        manager.onReelIncrement()
        manager.onEjectionTriggered()

        notificationDispatcher.clear()

        // User is ejected outside Reels
        manager.onNonReelsSurface(confirmedExit = true)

        // Attempt 1 during cooldown
        manager.onReelsViewerActive()

        assertEquals(1, notificationDispatcher.introductoryCount)
        assertEquals(listOf("INTRO"), notificationDispatcher.dispatched)
    }

    @Test
    fun secondAttemptDisplaysMotivationalMessage1() {
        manager.onReelsViewerActive()
        testClock.advance(20 * 60 * 1000L)
        manager.onReelsViewerActive()
        manager.onReelIncrement()
        manager.onEjectionTriggered()

        notificationDispatcher.clear()

        // Attempt 1
        manager.onNonReelsSurface(confirmedExit = true)
        manager.onReelsViewerActive()

        // Ejected and leaves
        manager.onNonReelsSurface(confirmedExit = true)

        // Attempt 2
        manager.onReelsViewerActive()

        assertEquals(listOf("INTRO", "MOTIVATIONAL_0"), notificationDispatcher.dispatched)
    }

    @Test
    fun subsequentAttemptsRotateThroughAllFiveMessagesAndWrapAround() {
        manager.onReelsViewerActive()
        testClock.advance(20 * 60 * 1000L)
        manager.onReelsViewerActive()
        manager.onReelIncrement()
        manager.onEjectionTriggered()

        notificationDispatcher.clear()

        // Attempt 1 -> INTRO
        manager.onNonReelsSurface(confirmedExit = true)
        manager.onReelsViewerActive()

        // Attempt 2 -> 0
        manager.onNonReelsSurface(confirmedExit = true)
        manager.onReelsViewerActive()

        // Attempt 3 -> 1
        manager.onNonReelsSurface(confirmedExit = true)
        manager.onReelsViewerActive()

        // Attempt 4 -> 2
        manager.onNonReelsSurface(confirmedExit = true)
        manager.onReelsViewerActive()

        // Attempt 5 -> 3
        manager.onNonReelsSurface(confirmedExit = true)
        manager.onReelsViewerActive()

        // Attempt 6 -> 4
        manager.onNonReelsSurface(confirmedExit = true)
        manager.onReelsViewerActive()

        // Attempt 7 -> wraps to 0
        manager.onNonReelsSurface(confirmedExit = true)
        manager.onReelsViewerActive()

        // Attempt 8 -> 1
        manager.onNonReelsSurface(confirmedExit = true)
        manager.onReelsViewerActive()

        val expected = listOf(
            "INTRO",
            "MOTIVATIONAL_0",
            "MOTIVATIONAL_1",
            "MOTIVATIONAL_2",
            "MOTIVATIONAL_3",
            "MOTIVATIONAL_4",
            "MOTIVATIONAL_0",
            "MOTIVATIONAL_1"
        )
        assertEquals(expected, notificationDispatcher.dispatched)
    }

    @Test
    fun noConsecutiveDuplicateMessages() {
        manager.onReelsViewerActive()
        testClock.advance(20 * 60 * 1000L)
        manager.onReelsViewerActive()
        manager.onReelIncrement()
        manager.onEjectionTriggered()

        notificationDispatcher.clear()

        for (i in 1..12) {
            manager.onNonReelsSurface(confirmedExit = true)
            manager.onReelsViewerActive()
        }

        // Verify no two adjacent messages are identical
        for (i in 0 until notificationDispatcher.dispatched.size - 1) {
            val curr = notificationDispatcher.dispatched[i]
            val next = notificationDispatcher.dispatched[i + 1]
            assertFalse("Found consecutive duplicate at index $i: $curr == $next", curr == next)
        }
    }

    @Test
    fun sequencePersistsAcrossProcessRecreation() {
        manager.onReelsViewerActive()
        testClock.advance(20 * 60 * 1000L)
        manager.onReelsViewerActive()
        manager.onReelIncrement()
        manager.onEjectionTriggered()

        notificationDispatcher.clear()

        // Attempt 1 (INTRO)
        manager.onNonReelsSurface(confirmedExit = true)
        manager.onReelsViewerActive()

        // Attempt 2 (MOTIVATIONAL_0)
        manager.onNonReelsSurface(confirmedExit = true)
        manager.onReelsViewerActive()

        manager.onDestroy()

        // Recreate manager
        val recreatedDispatcher = TestNotificationDispatcher()
        val recreatedManager = CumulativeReelsViewingTimerManager(
            clock = testClock,
            persistenceStore = persistenceStore,
            coroutineScope = scope,
            notificationDispatcher = recreatedDispatcher,
            onTriggerEjection = { ejectionCount.incrementAndGet() }
        )
        recreatedManager.setStrictModeEnabled(true)

        // Attempt 3 on new process should be MOTIVATIONAL_1
        recreatedManager.onNonReelsSurface(confirmedExit = true)
        recreatedManager.onReelsViewerActive()

        assertEquals(listOf("MOTIVATIONAL_1"), recreatedDispatcher.dispatched)
    }

    @Test
    fun newCooldownResetsSequenceToIntroductory() {
        manager.onReelsViewerActive()
        testClock.advance(20 * 60 * 1000L)
        manager.onReelsViewerActive()
        manager.onReelIncrement()
        manager.onEjectionTriggered()

        // Cooldown 1: Attempt 1 (INTRO), Attempt 2 (0), Attempt 3 (1)
        manager.onNonReelsSurface(confirmedExit = true)
        manager.onReelsViewerActive()
        manager.onNonReelsSurface(confirmedExit = true)
        manager.onReelsViewerActive()
        manager.onNonReelsSurface(confirmedExit = true)
        manager.onReelsViewerActive()

        // Cooldown 1 expires
        testClock.advance(20 * 60 * 1000L + 1000L)
        assertFalse(manager.isCooldownActive())

        notificationDispatcher.clear()

        // Fresh session: watches 20 min and ejects again
        manager.onReelsViewerActive()
        testClock.advance(20 * 60 * 1000L)
        manager.onReelsViewerActive()
        manager.onReelIncrement()
        manager.onEjectionTriggered()

        assertTrue(manager.isCooldownActive())

        // Cooldown 2: First attempt MUST display INTRO again!
        manager.onNonReelsSurface(confirmedExit = true)
        manager.onReelsViewerActive()

        assertEquals(listOf("INTRO"), notificationDispatcher.dispatched)
    }

    @Test
    fun duplicateAccessibilityEventsProduceOnlyOneNotificationPerAttempt() {
        manager.onReelsViewerActive()
        testClock.advance(20 * 60 * 1000L)
        manager.onReelsViewerActive()
        manager.onReelIncrement()
        manager.onEjectionTriggered()

        notificationDispatcher.clear()

        manager.onNonReelsSurface(confirmedExit = true)

        // 10 duplicate accessibility events during the single entry attempt
        for (i in 1..10) {
            manager.onReelsViewerActive()
            testClock.advance(20L)
        }

        // Only ONE notification sent for this entire entry attempt
        assertEquals(1, notificationDispatcher.dispatched.size)
        assertEquals("INTRO", notificationDispatcher.dispatched[0])
    }

    @Test
    fun continuousBlockedAttemptDoesNotGenerateNotificationSpam() {
        manager.onReelsViewerActive()
        testClock.advance(20 * 60 * 1000L)
        manager.onReelsViewerActive()
        manager.onReelIncrement()
        manager.onEjectionTriggered()

        notificationDispatcher.clear()

        manager.onNonReelsSurface(confirmedExit = true)

        // First event of attempt
        manager.onReelsViewerActive()
        assertEquals(1, notificationDispatcher.dispatched.size)

        // User is still blocked on the same screen (e.g. repeated back attempts without exiting)
        manager.onCooldownEntryAttempt()
        manager.onCooldownEntryAttempt()
        manager.onReelsViewerActive()

        // Notification count remains exactly 1!
        assertEquals(1, notificationDispatcher.dispatched.size)
    }

    @Test
    fun distinctNewEntryAttemptGeneratesTheNextMessage() {
        manager.onReelsViewerActive()
        testClock.advance(20 * 60 * 1000L)
        manager.onReelsViewerActive()
        manager.onReelIncrement()
        manager.onEjectionTriggered()

        notificationDispatcher.clear()

        // Attempt 1
        manager.onNonReelsSurface(confirmedExit = true)
        manager.onReelsViewerActive()
        assertEquals(listOf("INTRO"), notificationDispatcher.dispatched)

        // Distinct genuine exit
        manager.onNonReelsSurface(confirmedExit = true)
        testClock.advance(10_000L)

        // Attempt 2
        manager.onReelsViewerActive()
        assertEquals(listOf("INTRO", "MOTIVATIONAL_0"), notificationDispatcher.dispatched)
    }

    @Test
    fun trailingEventsDuringEjectionDoNotPrematurelyTriggerNotification() {
        manager.onReelsViewerActive()
        testClock.advance(20 * 60 * 1000L)
        manager.onReelsViewerActive()
        manager.onReelIncrement()
        manager.onEjectionTriggered()

        notificationDispatcher.clear()

        // Screen is still on Reels for several accessibility events while ejection back action executes
        manager.onReelsViewerActive()
        manager.onCooldownEntryAttempt()
        manager.onReelsViewerActive()

        // No notification should be dispatched during the ejection process itself!
        assertTrue(notificationDispatcher.dispatched.isEmpty())
        assertFalse(manager.isIntroductoryNotificationShown())

        // User now genuinely leaves Reels (e.g. lands on Home Feed or Launcher)
        manager.onNonReelsSurface(confirmedExit = true)

        // First genuine attempt to reopen Reels after exit
        manager.onReelsViewerActive()

        // Now the introductory notification is dispatched!
        assertEquals(listOf("INTRO"), notificationDispatcher.dispatched)
        assertTrue(manager.isIntroductoryNotificationShown())
    }

    @Test
    fun serviceRecreationWithTransitoryDisabledStatePreservesCooldownAndSequence() {
        manager.onReelsViewerActive()
        testClock.advance(20 * 60 * 1000L)
        manager.onReelsViewerActive()
        manager.onReelIncrement()
        manager.onEjectionTriggered()

        // First attempt (INTRO)
        manager.onNonReelsSurface(confirmedExit = true)
        manager.onReelsViewerActive()
        // Second attempt (MOTIVATIONAL_0)
        manager.onNonReelsSurface(confirmedExit = true)
        manager.onReelsViewerActive()

        manager.onDestroy()

        // Service restart: New manager created
        val recreatedDispatcher = TestNotificationDispatcher()
        val recreatedManager = CumulativeReelsViewingTimerManager(
            clock = testClock,
            persistenceStore = persistenceStore,
            coroutineScope = scope,
            notificationDispatcher = recreatedDispatcher,
            onTriggerEjection = { ejectionCount.incrementAndGet() }
        )

        // Simulating the startup transitory state when stats are null: setStrictModeEnabled(false) called when already disabled
        recreatedManager.setStrictModeEnabled(false)

        // Day stats load, strict mode activated
        recreatedManager.setStrictModeEnabled(true)

        assertTrue("Cooldown must remain active across service recreation", recreatedManager.isCooldownActive())
        assertTrue("Introductory notification must remain marked as shown", recreatedManager.isIntroductoryNotificationShown())
        assertEquals("Next motivational index must be preserved", 1, recreatedManager.getNextMotivationalIndex())

        // Next re-entry attempt on recreated service should be MOTIVATIONAL_1
        recreatedManager.onNonReelsSurface(confirmedExit = true)
        recreatedManager.onReelsViewerActive()

        assertEquals(listOf("MOTIVATIONAL_1"), recreatedDispatcher.dispatched)
    }

    @Test
    fun notificationFailureNeverAllowsReelsAccess() {
        var failingDispatcherCount = 0
        val throwingDispatcher = object : CooldownNotificationDispatcher {
            override fun showIntroductoryNotification() {
                failingDispatcherCount++
                throw RuntimeException("Simulated notification service failure")
            }
            override fun showMotivationalNotification(index: Int) {
                failingDispatcherCount++
                throw RuntimeException("Simulated notification service failure")
            }
        }

        var ejectionTriggered = false
        val failingManager = CumulativeReelsViewingTimerManager(
            clock = testClock,
            persistenceStore = InMemoryReelsTimerStore(),
            coroutineScope = scope,
            notificationDispatcher = throwingDispatcher,
            onTriggerEjection = { ejectionTriggered = true }
        )
        failingManager.setStrictModeEnabled(true)

        // Enter cooldown
        failingManager.onReelsViewerActive()
        testClock.advance(20 * 60 * 1000L)
        failingManager.onReelsViewerActive()
        failingManager.onReelIncrement()
        failingManager.onEjectionTriggered()

        assertTrue(failingManager.isCooldownActive())

        // Exit reels
        failingManager.onNonReelsSurface(confirmedExit = true)
        ejectionTriggered = false

        // Re-enter reels: notification dispatcher throws exception
        failingManager.onReelsViewerActive()

        // Notification was attempted
        assertEquals(1, failingDispatcherCount)

        // Strict mode enforcement was NOT bypassed: ejection was STILL triggered and cooldown remains active
        assertTrue("Ejection must be triggered even if notification fails", ejectionTriggered)
        assertTrue("Cooldown must remain active even if notification fails", failingManager.isCooldownActive())
        assertTrue("Ejection must be required during cooldown", failingManager.isEjectionRequiredOrInCooldown())
    }
}
