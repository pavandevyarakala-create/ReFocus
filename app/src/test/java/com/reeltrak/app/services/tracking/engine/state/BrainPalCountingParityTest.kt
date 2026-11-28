package com.reeltrak.app.services.tracking.engine.state

import com.reeltrak.app.services.tracking.engine.detector.InstagramAntiChimericFilter
import com.reeltrak.app.services.tracking.engine.model.DetectionSnapshot
import com.reeltrak.app.services.tracking.engine.model.SemanticFingerprint
import com.reeltrak.app.services.tracking.engine.model.SnapshotClassification
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger

class BrainPalCountingParityTest {

    private fun snapshot(
        creator: String,
        caption: String = "caption_$creator",
        platform: String = "Instagram",
        timestamp: Long = 1_000L,
        classification: SnapshotClassification = SnapshotClassification.COMMITTED,
        transitionToken: Long = 1L
    ) = DetectionSnapshot(
        timestamp = timestamp,
        classification = classification,
        fingerprint = SemanticFingerprint(
            primaryIdentifier = creator,
            secondaryIdentifier = caption,
            auxiliaryIdentifier = "audio_$creator",
            platform = platform,
            transitionToken = transitionToken
        ),
        platform = platform,
        feedTransitionToken = transitionToken
    )

    // =========================================================================
    // Scenario 1: Rapid fling (< 50ms dwell cancels without count)
    // =========================================================================
    @Test
    fun `rapid fling cancels before dwell threshold without incrementing count`() = runBlocking {
        val counts = AtomicInteger(0)
        val ledger = TransitionLedger(
            onIncrement = { counts.incrementAndGet() },
            coroutineScope = this,
            dwellThresholdMs = 60L
        )

        // User flings rapidly: Reel A for 20ms, Reel B for 20ms, Reel C for 20ms
        ledger.process(snapshot("creatorA", timestamp = 100L))
        delay(20L)
        assertEquals(0, counts.get())

        ledger.process(snapshot("creatorB", timestamp = 300L))
        delay(20L)
        assertEquals(0, counts.get())

        ledger.process(snapshot("creatorC", timestamp = 500L))
        delay(20L)
        assertEquals(0, counts.get())

        // None dwelled for >= 60ms
        assertEquals(0, counts.get())
        ledger.cancelActiveDwell()
    }

    // =========================================================================
    // Scenario 2: Legitimate view (>= dwell threshold commits exactly once)
    // =========================================================================
    @Test
    fun `legitimate view for dwell threshold commits exactly once`() = runBlocking {
        val counts = AtomicInteger(0)
        val ledger = TransitionLedger(
            onIncrement = { counts.incrementAndGet() },
            coroutineScope = this,
            dwellThresholdMs = 50L
        )

        ledger.process(snapshot("creatorA", timestamp = 100L))
        delay(15L)
        assertEquals(0, counts.get())

        delay(60L) // > 50ms elapsed
        assertEquals(1, counts.get())
        assertEquals("creatorA", ledger.currentActiveFingerprint?.primaryIdentifier)
    }

    // =========================================================================
    // Scenario 3: Cancelled candidate revisited (< 5m) counts without false suppression
    // =========================================================================
    @Test
    fun `abandoned candidate revisited later counts normally without false suppression`() = runBlocking {
        val counts = AtomicInteger(0)
        val ledger = TransitionLedger(
            onIncrement = { counts.incrementAndGet() },
            coroutineScope = this,
            dwellThresholdMs = 50L
        )

        // 1. Reel A abandoned at 20ms (< 50ms)
        ledger.process(snapshot("creatorA", timestamp = 100L))
        delay(20L)
        assertEquals(0, counts.get())

        // 2. Reel B watched for 70ms -> commits Reel B
        ledger.process(snapshot("creatorB", timestamp = 400L))
        delay(70L)
        assertEquals(1, counts.get())
        assertEquals("creatorB", ledger.currentActiveFingerprint?.primaryIdentifier)

        // 3. User swipes back to Reel A and watches for 70ms
        ledger.process(snapshot("creatorA", timestamp = 1500L))
        delay(70L)
        // Reel A was never committed in step 1, so it MUST now be committed!
        assertEquals(2, counts.get())
        assertEquals("creatorA", ledger.currentActiveFingerprint?.primaryIdentifier)
    }

    // =========================================================================
    // Scenario 4: 5-minute sliding deduplication suppresses back-scrolls and slides
    // =========================================================================
    @Test
    fun `sliding deduplication suppresses revisit within 5 minutes and slides window`() {
        var currentTime = 1_000L
        val cache = SlidingDeduplicationCache(
            windowDurationMs = 300_000L,
            timeProvider = { currentTime }
        )

        val key = "Instagram:creatorA:caption_creatorA"

        // Initially not in cache
        assertEquals(SlidingDeduplicationCache.EvaluationResult.COUNT, cache.evaluate(key))

        // Record commit at T=1,000
        cache.recordCommitted(key, committedAtMs = currentTime)
        assertEquals(SlidingDeduplicationCache.EvaluationResult.SKIP_CURRENT_VIDEO, cache.evaluate(key))

        // Move to Reel B at T=10,000
        currentTime = 10_000L
        cache.updateActiveFocal("Instagram:creatorB:caption_creatorB")

        // Revisit Reel A at T=200,000 (after 3.3 minutes; within 5 min window)
        currentTime = 200_000L
        assertEquals(SlidingDeduplicationCache.EvaluationResult.SKIP_RECENTLY_COUNTED, cache.evaluate(key))

        // Move to Reel C at T=210,000
        currentTime = 210_000L
        cache.updateActiveFocal("Instagram:creatorC:caption_creatorC")

        // Revisit Reel A at T=450,000 (250s after T=200,000; total 449s since original commit)
        // Because the window slided at T=200,000, 450,000 - 200,000 = 250,000 <= 300,000 -> Still suppressed!
        currentTime = 450_000L
        assertEquals(SlidingDeduplicationCache.EvaluationResult.SKIP_RECENTLY_COUNTED, cache.evaluate(key))
    }

    // =========================================================================
    // Scenario 5: 5-minute sliding deduplication expires after inactivity
    // =========================================================================
    @Test
    fun `sliding deduplication expires after 5 minutes of inactivity`() {
        var currentTime = 1_000L
        val cache = SlidingDeduplicationCache(
            windowDurationMs = 300_000L,
            timeProvider = { currentTime }
        )

        val key = "Instagram:creatorA:caption_creatorA"
        cache.recordCommitted(key, committedAtMs = currentTime)
        cache.updateActiveFocal("Instagram:other:other")

        // 5 minutes and 1 millisecond later
        currentTime = 301_002L
        assertEquals(SlidingDeduplicationCache.EvaluationResult.COUNT, cache.evaluate(key))
    }

    private fun InstagramAntiChimericFilter.shouldAccept(creator: String, caption: String, key: Long): Boolean {
        val result = inspect(key.toString(), creator, caption)
        return result == InstagramAntiChimericFilter.FilterResult.ACCEPTED_IMMEDIATE ||
               result == InstagramAntiChimericFilter.FilterResult.ACCEPTED_STABILIZED
    }

    // =========================================================================
    // Scenario 6: Instagram chimeric ViewPager recycling suppressed for 1000ms
    // =========================================================================
    @Test
    fun `instagram anti-chimeric filter suppresses ViewPager recycling artifacts for 1000ms`() {
        var now = 10_000L
        val filter = InstagramAntiChimericFilter(
            stabilityThresholdMs = 1000L,
            timeProvider = { now }
        )

        // Reel A with container node hash 111, caption "Funny Cat Video"
        assertTrue(filter.shouldAccept("creatorA", "Funny Cat Video", 111L))

        // ViewPager recyclerview reuse: Container node flips to 222, but caption is still "Funny Cat Video"
        now = 10_300L // 300ms later (transient recycling bounce)
        assertFalse(
            "Recycling container change with same caption must be suppressed within 1000ms",
            filter.shouldAccept("creatorA", "Funny Cat Video", 222L)
        )

        // After 1000ms stability window passes (seen at 10_300L, 1050ms later is 11_350L):
        now = 11_350L
        assertTrue(
            "After 1000ms stable display, candidate must be accepted",
            filter.shouldAccept("creatorA", "Funny Cat Video", 222L)
        )
    }

    // =========================================================================
    // Scenario 7: Consecutive identical captions from different creators bypass chimeric filter
    // =========================================================================
    @Test
    fun `consecutive identical captions from different creators bypass chimeric gate`() {
        var now = 10_000L
        val filter = InstagramAntiChimericFilter(
            stabilityThresholdMs = 1000L,
            timeProvider = { now }
        )

        // Creator A posts common audio caption "#viral"
        assertTrue(filter.shouldAccept("creatorA", "#viral", 111L))

        // Immediately (50ms later) Creator B also has caption "#viral"
        now = 10_050L
        assertTrue(
            "Different creator must bypass chimeric filter immediately",
            filter.shouldAccept("creatorB", "#viral", 222L)
        )
    }

    // =========================================================================
    // Scenario 8: Progressive caption enrichment in-place without restarting dwell
    // =========================================================================
    @Test
    fun `progressive caption loading enriches candidate without resetting dwell timer`() = runBlocking {
        val counts = AtomicInteger(0)
        val ledger = TransitionLedger(
            onIncrement = { counts.incrementAndGet() },
            coroutineScope = this,
            dwellThresholdMs = 60L
        )

        // 1. Initial snapshot arrives with empty caption
        ledger.process(snapshot("creatorA", caption = "", timestamp = 100L))
        delay(25L) // 25ms elapsed

        // 2. Caption arrives at 25ms (enrichment of same reel)
        ledger.process(snapshot("creatorA", caption = "Full caption text", timestamp = 400L))

        // 3. At 60ms from start (giving 60ms more for CI/dispatcher scheduling margin), candidate MUST commit!
        delay(60L)
        assertEquals(1, counts.get())
        assertEquals("Full caption text", ledger.currentActiveFingerprint?.secondaryIdentifier)
    }

    // =========================================================================
    // Scenario 9: Concurrency safety at commit boundary
    // =========================================================================
    @Test
    fun `arrival of newer candidate during commit does not invalidate previous write`() = runBlocking {
        val committedReels = java.util.Collections.synchronizedList(mutableListOf<String>())
        val ledger = TransitionLedger(
            onIncrement = {},
            candidateTransitionAcceptance = { candidate: SemanticFingerprint ->
                committedReels.add(candidate.primaryIdentifier)
                TransitionAcceptance.ACCEPTED
            },
            coroutineScope = this,
            dwellThresholdMs = 40L
        )

        // Reel A stages at T=0
        ledger.process(snapshot("creatorA", timestamp = 0L))
        delay(55L) // Reel A enters COMMITTING and commits

        // Reel B arrives immediately
        ledger.process(snapshot("creatorB", timestamp = 751L))
        delay(55L) // Reel B commits

        assertEquals(listOf("creatorA", "creatorB"), committedReels.toList())
    }

    // =========================================================================
    // Scenario 10: Discarded snapshots (e.g. comments open) do not clear active or double-count
    // =========================================================================
    @Test
    fun `discarded snapshots preserve active reel and prevent duplicate counts on resume`() = runBlocking {
        val counts = AtomicInteger(0)
        val ledger = TransitionLedger(
            onIncrement = { counts.incrementAndGet() },
            coroutineScope = this,
            dwellThresholdMs = 40L
        )

        // 1. Reel A watched and committed
        ledger.process(snapshot("creatorA", timestamp = 100L))
        delay(70L)
        assertEquals(1, counts.get())

        // 2. User opens comments sheet -> DISCARDED snapshot
        val discarded = snapshot("creatorA", timestamp = 900L, classification = SnapshotClassification.DISCARDED)
        assertTrue(ledger.process(discarded))

        // Active fingerprint must still be creatorA
        assertEquals("creatorA", ledger.currentActiveFingerprint?.primaryIdentifier)

        // 3. User closes comments sheet -> COMMITTED snapshot for creatorA
        ledger.process(snapshot("creatorA", timestamp = 1500L))
        delay(70L)

        // Must NOT double count
        assertEquals(1, counts.get())
    }

    // =========================================================================
    // Scenario 11: Pending snapshots are ignored without state mutation
    // =========================================================================
    @Test
    fun `pending snapshots do not stage or increment`() = runBlocking {
        val counts = AtomicInteger(0)
        val ledger = TransitionLedger(
            onIncrement = { counts.incrementAndGet() },
            coroutineScope = this,
            dwellThresholdMs = 40L
        )

        val pending = snapshot("creatorA", timestamp = 100L, classification = SnapshotClassification.PENDING)
        assertFalse(ledger.process(pending))
        delay(50L)

        assertEquals(0, counts.get())
        assertNull(ledger.currentActiveFingerprint)
    }

    // =========================================================================
    // Scenario 12: Advertisement counting parity (normal dwell counts like regular reel)
    // =========================================================================
    @Test
    fun `advertisement candidate counts normally when dwell threshold is satisfied`() = runBlocking {
        val counts = AtomicInteger(0)
        val ledger = TransitionLedger(
            onIncrement = { counts.incrementAndGet() },
            coroutineScope = this,
            dwellThresholdMs = 40L
        )

        // Ad with sponsored sponsor text and install caption
        val adSnapshot = snapshot("Sponsored Brand", caption = "Install app now", timestamp = 100L)
        ledger.process(adSnapshot)
        delay(70L)

        // BrainPal parity: satisfies dwell and dedup -> counted!
        assertEquals(1, counts.get())
        assertEquals("Sponsored Brand", ledger.currentActiveFingerprint?.primaryIdentifier)
    }

    // =========================================================================
    // Scenario 13: Stale snapshot arriving out of order is rejected
    // =========================================================================
    @Test
    fun `stale snapshot arriving with older timestamp is rejected`() {
        val counts = AtomicInteger(0)
        val ledger = TransitionLedger(
            onIncrement = { counts.incrementAndGet() },
            coroutineScope = null,
            dwellThresholdMs = 0L // synchronous
        )

        assertTrue(ledger.process(snapshot("creatorA", timestamp = 5_000L)))
        assertEquals(1, counts.get())

        // Stale snapshot with timestamp 3000L < 5000L
        assertFalse(ledger.process(snapshot("creatorB", timestamp = 3_000L)))
        assertEquals(1, counts.get())
        assertEquals("creatorA", ledger.currentActiveFingerprint?.primaryIdentifier)
    }

    // =========================================================================
    // Scenario 14: Incomplete fingerprint without creator is rejected
    // =========================================================================
    @Test
    fun `incomplete fingerprint missing creator is rejected`() {
        val counts = AtomicInteger(0)
        val ledger = TransitionLedger(onIncrement = { counts.incrementAndGet() })

        val incomplete = snapshot("", caption = "orphan caption")
        assertFalse(ledger.process(incomplete))
        assertEquals(0, counts.get())
    }

    // =========================================================================
    // Scenario 15: Non-scroll transition without scroll authorization is rejected
    // =========================================================================
    @Test
    fun `transition without scroll authorization is rejected on genuine reel change`() {
        val counts = AtomicInteger(0)
        val ledger = TransitionLedger(onIncrement = { counts.incrementAndGet() })

        // Cold start establishes Reel A
        assertTrue(ledger.process(snapshot("creatorA", timestamp = 100L)))
        assertEquals(1, counts.get())

        // Transition to Reel B with isScrollAuthorized = false
        assertFalse(ledger.process(snapshot("creatorB", timestamp = 200L), isScrollAuthorized = false))
        assertEquals(1, counts.get())
        assertEquals("creatorA", ledger.currentActiveFingerprint?.primaryIdentifier)
    }

    // =========================================================================
    // Scenario 16: Monotonic counting of 10 sequential reels
    // =========================================================================
    @Test
    fun `sequential viewing of 10 reels produces exactly 10 counts`() = runBlocking {
        val counts = AtomicInteger(0)
        val ledger = TransitionLedger(
            onIncrement = { counts.incrementAndGet() },
            coroutineScope = this,
            dwellThresholdMs = 20L
        )

        for (i in 1..10) {
            ledger.process(snapshot("creator_$i", timestamp = i * 1_000L))
            delay(50L)
            assertEquals(i, counts.get())
        }

        assertEquals(10, counts.get())
    }
}
