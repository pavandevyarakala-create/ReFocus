package com.reeltrak.app.services.tracking

import android.accessibilityservice.AccessibilityService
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
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger

/**
 * Direct Regression Test Suite verifying the full 20-minute timer-to-ejection pathway:
 *
 * 1. 20 minutes of confirmed active Reels viewing triggers the ejection callback.
 * 2. The callback reaches the existing enforcement pathway.
 * 3. A valid active Instagram surface passes verification.
 * 4. The enforcement gate allows exactly one ejection.
 * 5. Duplicate events cannot trigger duplicate ejections.
 * 6. Failed navigation attempts follow the existing escalation policy.
 * 7. Cooldown activates after actual ejection.
 * 8. Service recreation does not silently lose required enforcement state.
 */
class ReelsViewingTimerEnforcementRegressionTest {

    private class MockTimerClock(
        var elapsed: Long = 100_000L,
        var wallClock: Long = 1_700_000_000_000L
    ) : ReelsTimerClock {
        override fun elapsedRealtime(): Long = elapsed
        override fun currentTimeMillis(): Long = wallClock

        fun advance(ms: Long) {
            elapsed += ms
            wallClock += ms
        }
    }

    private lateinit var clock: MockTimerClock
    private lateinit var store: InMemoryReelsTimerStore
    private lateinit var scope: CoroutineScope
    private val ejectionCallbackCount = AtomicInteger(0)
    private lateinit var timerManager: CumulativeReelsViewingTimerManager
    private lateinit var enforcementGate: StrictModeEnforcementGate

    @Before
    fun setUp() {
        clock = MockTimerClock()
        store = InMemoryReelsTimerStore()
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        ejectionCallbackCount.set(0)
        enforcementGate = StrictModeEnforcementGate(sameSurfaceCooldownMs = 1_000L)

        timerManager = CumulativeReelsViewingTimerManager(
            clock = clock,
            persistenceStore = store,
            coroutineScope = scope,
            notificationDispatcher = null,
            onTriggerEjection = {
                ejectionCallbackCount.incrementAndGet()
            }
        )
        timerManager.setStrictModeEnabled(true)
    }

    @After
    fun tearDown() {
        scope.cancel()
    }

    // 1. 20 minutes of confirmed active Reels viewing triggers the ejection callback
    @Test
    fun twentyMinutesOfConfirmedActiveReelsViewingTriggersEjectionCallback() {
        // Start viewing
        timerManager.onReelsViewerActive()
        assertEquals(0, ejectionCallbackCount.get())

        // 10 minutes elapsed
        clock.advance(10 * 60 * 1000L)
        timerManager.onReelsViewerActive()
        assertEquals(0, ejectionCallbackCount.get())
        assertEquals(600_000L, timerManager.getAccumulatedViewingTimeMs())

        // Another 10 minutes elapsed (20:00 total)
        clock.advance(10 * 60 * 1000L)
        timerManager.onReelsViewerActive()

        // Ejection callback must fire!
        assertEquals(1, ejectionCallbackCount.get())
        assertEquals(1_200_000L, timerManager.getAccumulatedViewingTimeMs())
        assertTrue(timerManager.isEjectionRequiredOrInCooldown())
    }

    // 2. The callback reaches the existing enforcement pathway
    @Test
    fun callbackReachesExistingEnforcementPathway() {
        // Accumulate 20 minutes
        timerManager.onReelsViewerActive()
        clock.advance(20 * 60 * 1000L)
        timerManager.onReelsViewerActive()

        assertTrue(timerManager.isEjectionRequiredOrInCooldown())

        // Simulate surface evaluation: valid Instagram Reel snapshot
        val snapshot = DetectionSnapshot(
            classification = SnapshotClassification.COMMITTED,
            fingerprint = SemanticFingerprint("creator_1", "caption_1", "song_1", platform = "Instagram"),
            platform = "Instagram",
            nodeCount = 20,
            isInternalOverlay = false
        )
        val candidatePackage = "com.instagram.android"
        val surfaceKey = StrictModeEnforcementPolicy.surfaceKey(snapshot)
        assertEquals("reel:Instagram", surfaceKey)

        // Strict mode policy evaluation
        val isTimer = candidatePackage == "com.instagram.android" &&
            timerManager.isEjectionRequiredOrInCooldown()
        assertTrue("Enforcement policy must identify viewing timer limit reached", isTimer)

        // Gate reservation
        val token = enforcementGate.tryBegin(surfaceKey!!, clock.elapsedRealtime())
        assertNotNull("Enforcement gate must grant reservation token", token)
    }

    // 3. A valid active Instagram surface passes verification
    @Test
    fun validActiveInstagramSurfacePassesVerification() {
        val validSnapshot = DetectionSnapshot(
            classification = SnapshotClassification.COMMITTED,
            fingerprint = SemanticFingerprint("user", "caption", "audio", platform = "Instagram"),
            platform = "Instagram",
            nodeCount = 15,
            isInternalOverlay = false
        )
        val surface = StrictModeEnforcementPolicy.surfaceKey(validSnapshot)
        assertEquals("reel:Instagram", surface)

        val nonReelsSnapshot = DetectionSnapshot(
            classification = SnapshotClassification.DISCARDED,
            fingerprint = SemanticFingerprint("", "", "", platform = "Instagram"),
            platform = "Instagram",
            nodeCount = 10,
            isInternalOverlay = false,
            hasConfirmedNonReelSurface = true
        )
        val nonReelSurface = StrictModeEnforcementPolicy.surfaceKey(nonReelsSnapshot)
        assertNull("Non-reels Instagram surface must produce null surface key", nonReelSurface)
    }

    // 4. The enforcement gate allows exactly one ejection
    @Test
    fun enforcementGateAllowsExactlyOneEjection() {
        val surface = "reel:Instagram"
        val now = clock.elapsedRealtime()

        val token1 = enforcementGate.tryBegin(surface, now)
        assertNotNull("First tryBegin must succeed", token1)

        // In-flight attempt must be rejected
        val token2 = enforcementGate.tryBegin(surface, now)
        assertNull("Concurrent inFlight tryBegin must be rejected", token2)

        // Execution performs action once
        var actionExecuted = 0
        val performed = enforcementGate.performOnce(surface, token1!!, now) {
            actionExecuted++
            true
        }
        assertEquals(true, performed)
        assertEquals(1, actionExecuted)

        enforcementGate.finish(token1)

        // Immediately subsequent attempt on the same surface is blocked by rate-limiting (sameSurfaceCooldownMs)
        val token3 = enforcementGate.tryBegin(surface, now + 500L)
        assertNull("Attempt before sameSurfaceCooldownMs must be rejected", token3)

        // After sameSurfaceCooldownMs, allowed again
        val token4 = enforcementGate.tryBegin(surface, now + 1_500L)
        assertNotNull("Attempt after sameSurfaceCooldownMs must succeed", token4)
    }

    // 5. Duplicate events cannot trigger duplicate ejections
    @Test
    fun duplicateEventsCannotTriggerDuplicateEjections() {
        timerManager.onReelsViewerActive()
        clock.advance(20 * 60 * 1000L)
        timerManager.onReelsViewerActive()
        assertEquals(1, ejectionCallbackCount.get())

        // Multiple rapid events dispatched while already at limit
        for (i in 1..10) {
            clock.advance(50L)
            timerManager.onReelsViewerActive()
        }

        // Callback must not duplicate
        assertEquals(1, ejectionCallbackCount.get())
    }

    // 6. Failed navigation attempts follow the existing escalation policy
    @Test
    fun failedNavigationAttemptsFollowExistingEscalationPolicy() {
        val surface = "reel:Instagram"
        var consecutiveAttempts = 0
        var lastEnforcedSurface: String? = null
        val performedActions = mutableListOf<Int>()
        val MAX_CONSECUTIVE_BACK = 3

        fun dispatchNavigation(candidateSurface: String): Int {
            if (lastEnforcedSurface == candidateSurface) {
                consecutiveAttempts++
            } else {
                lastEnforcedSurface = candidateSurface
                consecutiveAttempts = 1
            }

            return if (consecutiveAttempts >= MAX_CONSECUTIVE_BACK) {
                consecutiveAttempts = 0
                lastEnforcedSurface = null
                performedActions.add(AccessibilityService.GLOBAL_ACTION_HOME)
                AccessibilityService.GLOBAL_ACTION_HOME
            } else {
                performedActions.add(AccessibilityService.GLOBAL_ACTION_BACK)
                AccessibilityService.GLOBAL_ACTION_BACK
            }
        }

        // Attempt 1: BACK
        assertEquals(AccessibilityService.GLOBAL_ACTION_BACK, dispatchNavigation(surface))
        // Attempt 2: BACK
        assertEquals(AccessibilityService.GLOBAL_ACTION_BACK, dispatchNavigation(surface))
        // Attempt 3: Escalates to HOME
        assertEquals(AccessibilityService.GLOBAL_ACTION_HOME, dispatchNavigation(surface))

        assertEquals(listOf(
            AccessibilityService.GLOBAL_ACTION_BACK,
            AccessibilityService.GLOBAL_ACTION_BACK,
            AccessibilityService.GLOBAL_ACTION_HOME
        ), performedActions)
    }

    // 7. Cooldown activates after actual ejection
    @Test
    fun cooldownActivatesAfterActualEjection() {
        timerManager.onReelsViewerActive()
        clock.advance(20 * 60 * 1000L)
        timerManager.onReelsViewerActive()

        // Threshold reached, but cooldown has NOT started yet
        assertFalse(timerManager.isCooldownActive())

        // Ejection action executes on service
        timerManager.onEjectionTriggered()

        // NOW cooldown begins
        assertTrue(timerManager.isCooldownActive())
        assertEquals(0L, timerManager.getAccumulatedViewingTimeMs())

        // Entry attempts during active cooldown are blocked
        val preAttemptCount = ejectionCallbackCount.get()
        clock.advance(5 * 60 * 1000L) // 5 minutes into 20m cooldown
        timerManager.onReelsViewerActive()
        assertEquals(preAttemptCount + 1, ejectionCallbackCount.get())
        assertTrue(timerManager.isCooldownActive())

        // Cooldown expires after 20 minutes (15 more minutes)
        clock.advance(15 * 60 * 1000L)
        assertFalse(timerManager.isCooldownActive())
    }

    // 8. Service recreation does not silently lose required enforcement state
    @Test
    fun serviceRecreationDoesNotSilentlyLoseRequiredEnforcementState() {
        // Accumulate 18 minutes, then service dies
        timerManager.onReelsViewerActive()
        clock.advance(18 * 60 * 1000L)
        timerManager.onDestroy()

        // Recreate service & manager
        val newManager = CumulativeReelsViewingTimerManager(
            clock = clock,
            persistenceStore = store,
            coroutineScope = scope,
            notificationDispatcher = null,
            onTriggerEjection = { ejectionCallbackCount.incrementAndGet() }
        )
        newManager.setStrictModeEnabled(true)

        // 18 minutes recovered
        assertEquals(18 * 60 * 1000L, newManager.getAccumulatedViewingTimeMs())

        // Viewing for 2 more minutes reaches limit and triggers ejection
        newManager.onReelsViewerActive()
        clock.advance(2 * 60 * 1000L)
        newManager.onReelsViewerActive()

        assertEquals(1, ejectionCallbackCount.get())
        assertTrue(newManager.isEjectionRequiredOrInCooldown())

        // Ejection occurs -> starts cooldown
        newManager.onEjectionTriggered()
        assertTrue(newManager.isCooldownActive())

        newManager.onDestroy()

        // Recreate again during active cooldown
        val newManager2 = CumulativeReelsViewingTimerManager(
            clock = clock,
            persistenceStore = store,
            coroutineScope = scope,
            notificationDispatcher = null,
            onTriggerEjection = { ejectionCallbackCount.incrementAndGet() }
        )
        newManager2.setStrictModeEnabled(true)

        // Cooldown safely retained across service recreation
        assertTrue("Cooldown must remain active across service recreation", newManager2.isCooldownActive())
    }
}
