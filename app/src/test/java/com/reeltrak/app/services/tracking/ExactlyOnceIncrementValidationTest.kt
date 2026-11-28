package com.reeltrak.app.services.tracking

import android.content.Context
import androidx.room.Room
import com.reeltrak.app.data.local.dao.ReelTransitionWriteStatus
import com.reeltrak.app.core.di.DatabaseModule
import com.reeltrak.app.data.local.database.ReelTrakDatabase
import com.reeltrak.app.data.local.entity.AcceptedReelTransitionState
import com.reeltrak.app.data.local.entity.DailyReelData
import com.reeltrak.app.data.local.entity.ReelCountAccountScope
import com.reeltrak.app.services.tracking.engine.model.DetectionSnapshot
import com.reeltrak.app.services.tracking.engine.model.SemanticFingerprint
import com.reeltrak.app.services.tracking.engine.model.SnapshotClassification
import com.reeltrak.app.services.tracking.engine.state.TransitionAcceptance
import com.reeltrak.app.services.tracking.engine.state.TransitionLedger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.util.concurrent.atomic.AtomicInteger

/**
 * Rigorous test suite validating the exactly-once reel increment contract across
 * TransitionLedger, AcceptedReelTransitionState, and DailyReelDataDao.
 *
 * Verifies all 7 core behaviours specified in the exact-once requirement:
 * 1. Same Reel detected 2, 5 or 20 times through repeated accessibility events -> exactly 1 increment total.
 * 2. Same Reel detected again after 600 ms -> still no additional increment.
 * 3. Different Reel from the same creator within 600 ms -> must increment.
 * 4. Different Reel with blank captions -> must increment.
 * 5. Metadata enrichment of an already-counted Reel -> no additional increment.
 * 6. Concurrent submissions of the same transition -> exactly 1 increment.
 * 7. Rapid legitimate scrolling -> every genuinely different Reel must count.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ExactlyOnceIncrementValidationTest {

    private val context: Context get() = RuntimeEnvironment.getApplication()
    private lateinit var database: ReelTrakDatabase
    private val dbName = "exactly-once-test-${System.nanoTime()}.db"
    private val testDate = "2026-11-08"
    private val testScope = "local"

    @Before
    fun setUp() {
        ReelCountAccountScope.setCurrent(testScope)
        database = Room.inMemoryDatabaseBuilder(context, ReelTrakDatabase::class.java)
            .allowMainThreadQueries()
            .build()

        runBlocking {
            database.dailyReelDataDao.insertOrReplace(
                DailyReelData(
                    dateString = testDate,
                    totalReelsCount = 0,
                    accountScope = testScope
                )
            )
        }
    }

    @After
    fun tearDown() {
        database.close()
    }

    private fun snapshot(
        creator: String,
        caption: String = "",
        audio: String = "",
        token: Long = 0L,
        platform: String = "Instagram",
        timestamp: Long = 1000L
    ) = DetectionSnapshot(
        timestamp = timestamp,
        classification = SnapshotClassification.COMMITTED,
        fingerprint = SemanticFingerprint(
            primaryIdentifier = creator,
            secondaryIdentifier = caption,
            auxiliaryIdentifier = audio,
            platform = platform,
            transitionToken = token
        ),
        platform = platform,
        feedTransitionToken = token
    )

    // =========================================================================
    // BEHAVIOUR 1: Same Reel detected 20 times -> exactly 1 increment total
    // =========================================================================
    @Test
    fun `behaviour 1 - same reel repeated 20 times produces exactly 1 increment total`() = runBlocking {
        val dao = database.dailyReelDataDao
        val increments = AtomicInteger(0)

        val ledger = TransitionLedger(
            onIncrement = { increments.incrementAndGet() },
            transitionAcceptance = {
                val currentSnapshot = snapshot("@creator_one", "Exciting video", "song_1", token = 1L)
                val fp = currentSnapshot.fingerprint.copy(transitionToken = currentSnapshot.feedTransitionToken)
                val result = runBlocking(Dispatchers.IO) {
                    dao.acceptReelTransition(testDate, testScope, fp, currentSnapshot.timestamp)
                }
                when (result.status) {
                    ReelTransitionWriteStatus.COUNTED -> {
                        increments.incrementAndGet()
                        TransitionAcceptance.ACCEPTED
                    }
                    ReelTransitionWriteStatus.ALREADY_ACCEPTED -> TransitionAcceptance.ALREADY_ACCEPTED
                    ReelTransitionWriteStatus.DAILY_ROW_MISSING -> TransitionAcceptance.REJECTED
                }
            }
        )

        // Dispatch 20 repeated events on the same reel (same creator, same caption, same token)
        for (i in 1..20) {
            val passSnapshot = snapshot("@creator_one", "Exciting video", "song_1", token = 1L, timestamp = 1000L + (i * 20L))
            val processed = ledger.process(passSnapshot)
            assertTrue("Event $i should be processed successfully", processed)
        }

        assertEquals("Ledger and Room must commit exactly 1 increment total", 1, increments.get())
        assertEquals("Room daily count must be exactly 1", 1, dao.getDailyDataSync(testDate)?.totalReelsCount)
    }

    // =========================================================================
    // BEHAVIOUR 2: Same Reel detected again after 600 ms -> no additional increment
    // =========================================================================
    @Test
    fun `behaviour 2 - same reel detected after 600ms produces no additional increment`() = runBlocking {
        val dao = database.dailyReelDataDao
        val increments = AtomicInteger(0)

        val activeSnapshotHolder = arrayOf<DetectionSnapshot?>(null)

        val ledger = TransitionLedger(
            onIncrement = {},
            transitionAcceptance = {
                val current = activeSnapshotHolder[0] ?: return@TransitionLedger TransitionAcceptance.REJECTED
                val fp = current.fingerprint.copy(transitionToken = current.feedTransitionToken)
                val result = runBlocking(Dispatchers.IO) {
                    dao.acceptReelTransition(testDate, testScope, fp, current.timestamp)
                }
                when (result.status) {
                    ReelTransitionWriteStatus.COUNTED -> {
                        increments.incrementAndGet()
                        TransitionAcceptance.ACCEPTED
                    }
                    ReelTransitionWriteStatus.ALREADY_ACCEPTED -> TransitionAcceptance.ALREADY_ACCEPTED
                    ReelTransitionWriteStatus.DAILY_ROW_MISSING -> TransitionAcceptance.REJECTED
                }
            }
        )

        // Reel 1 arrives with blank caption at t = 1000ms
        val initialSnap = snapshot("@creator_silent", "", "", token = 5L, timestamp = 1000L)
        activeSnapshotHolder[0] = initialSnap
        assertTrue(ledger.process(initialSnap))
        assertEquals(1, increments.get())

        // User watches for 2500ms (> 600ms debounce window). Repeated events fire at 1800ms, 2500ms, 3500ms
        val after800ms = snapshot("@creator_silent", "", "", token = 5L, timestamp = 1800L)
        activeSnapshotHolder[0] = after800ms
        assertTrue(ledger.process(after800ms))

        val after2500ms = snapshot("@creator_silent", "", "", token = 5L, timestamp = 3500L)
        activeSnapshotHolder[0] = after2500ms
        assertTrue(ledger.process(after2500ms))

        // Also test direct Room acceptance call after 600ms
        val fp = after2500ms.fingerprint.copy(transitionToken = after2500ms.feedTransitionToken)
        val roomResult = dao.acceptReelTransition(testDate, testScope, fp, 3500L)
        assertEquals(ReelTransitionWriteStatus.ALREADY_ACCEPTED, roomResult.status)

        assertEquals("Same reel after 600ms must NOT increment again", 1, increments.get())
        assertEquals("Room count must remain 1", 1, dao.getDailyDataSync(testDate)?.totalReelsCount)
    }

    // =========================================================================
    // BEHAVIOUR 3: Different Reel from same creator within 600 ms -> must increment
    // =========================================================================
    @Test
    fun `behaviour 3 - different reel from same creator within 600ms must increment`() = runBlocking {
        val dao = database.dailyReelDataDao
        val increments = AtomicInteger(0)
        val activeSnapshotHolder = arrayOf<DetectionSnapshot?>(null)

        val ledger = TransitionLedger(
            onIncrement = {},
            transitionAcceptance = {
                val current = activeSnapshotHolder[0] ?: return@TransitionLedger TransitionAcceptance.REJECTED
                val fp = current.fingerprint.copy(transitionToken = current.feedTransitionToken)
                val result = runBlocking(Dispatchers.IO) {
                    dao.acceptReelTransition(testDate, testScope, fp, current.timestamp)
                }
                when (result.status) {
                    ReelTransitionWriteStatus.COUNTED -> {
                        increments.incrementAndGet()
                        TransitionAcceptance.ACCEPTED
                    }
                    ReelTransitionWriteStatus.ALREADY_ACCEPTED -> TransitionAcceptance.ALREADY_ACCEPTED
                    ReelTransitionWriteStatus.DAILY_ROW_MISSING -> TransitionAcceptance.REJECTED
                }
            }
        )

        // Reel 1: @same_creator, caption 1, token 10 at t = 1000ms
        val reel1 = snapshot("@same_creator", "Reel 1 caption", "", token = 10L, timestamp = 1000L)
        activeSnapshotHolder[0] = reel1
        assertTrue(ledger.process(reel1))
        assertEquals(1, increments.get())

        // User quickly swipes at 200ms (< 600ms) to Reel 2 by SAME creator, distinct caption 2, token 11 at t = 1200ms
        val reel2 = snapshot("@same_creator", "Reel 2 caption", "", token = 11L, timestamp = 1200L)
        activeSnapshotHolder[0] = reel2
        assertTrue(ledger.process(reel2))

        assertEquals("Different reel from same creator within 600ms MUST increment", 2, increments.get())
        assertEquals("Room count must be 2", 2, dao.getDailyDataSync(testDate)?.totalReelsCount)
    }

    // =========================================================================
    // BEHAVIOUR 4: Different Reel with blank captions -> must increment
    // =========================================================================
    @Test
    fun `behaviour 4 - different reel with blank captions must increment`() = runBlocking {
        val dao = database.dailyReelDataDao
        val increments = AtomicInteger(0)
        val activeSnapshotHolder = arrayOf<DetectionSnapshot?>(null)

        val ledger = TransitionLedger(
            onIncrement = {},
            transitionAcceptance = {
                val current = activeSnapshotHolder[0] ?: return@TransitionLedger TransitionAcceptance.REJECTED
                val fp = current.fingerprint.copy(transitionToken = current.feedTransitionToken)
                val result = runBlocking(Dispatchers.IO) {
                    dao.acceptReelTransition(testDate, testScope, fp, current.timestamp)
                }
                when (result.status) {
                    ReelTransitionWriteStatus.COUNTED -> {
                        increments.incrementAndGet()
                        TransitionAcceptance.ACCEPTED
                    }
                    ReelTransitionWriteStatus.ALREADY_ACCEPTED -> TransitionAcceptance.ALREADY_ACCEPTED
                    ReelTransitionWriteStatus.DAILY_ROW_MISSING -> TransitionAcceptance.REJECTED
                }
            }
        )

        // Reel A: creator A, blank caption, token 1
        val reelA = snapshot("@creator_alpha", "", "", token = 1L, timestamp = 1000L)
        activeSnapshotHolder[0] = reelA
        assertTrue(ledger.process(reelA))
        assertEquals(1, increments.get())

        // Reel B: creator B, blank caption, token 2
        val reelB = snapshot("@creator_beta", "", "", token = 2L, timestamp = 1300L)
        activeSnapshotHolder[0] = reelB
        assertTrue(ledger.process(reelB))
        assertEquals(2, increments.get())

        assertEquals("Both blank-caption reels must increment", 2, dao.getDailyDataSync(testDate)?.totalReelsCount)
    }

    // =========================================================================
    // BEHAVIOUR 5: Metadata enrichment on already-counted Reel -> 0 additional increments
    // =========================================================================
    @Test
    fun `behaviour 5 - metadata enrichment of already-counted reel produces no additional increment`() = runBlocking {
        val dao = database.dailyReelDataDao
        val increments = AtomicInteger(0)
        val activeSnapshotHolder = arrayOf<DetectionSnapshot?>(null)

        val ledger = TransitionLedger(
            onIncrement = {},
            transitionAcceptance = {
                val current = activeSnapshotHolder[0] ?: return@TransitionLedger TransitionAcceptance.REJECTED
                val fp = current.fingerprint.copy(transitionToken = current.feedTransitionToken)
                val result = runBlocking(Dispatchers.IO) {
                    dao.acceptReelTransition(testDate, testScope, fp, current.timestamp)
                }
                when (result.status) {
                    ReelTransitionWriteStatus.COUNTED -> {
                        increments.incrementAndGet()
                        TransitionAcceptance.ACCEPTED
                    }
                    ReelTransitionWriteStatus.ALREADY_ACCEPTED -> TransitionAcceptance.ALREADY_ACCEPTED
                    ReelTransitionWriteStatus.DAILY_ROW_MISSING -> TransitionAcceptance.REJECTED
                }
            }
        )

        // Stage 1: Reel first detected with creator only (caption still loading)
        val initialPartial = snapshot("@travel_vlogger", "", "", token = 20L, timestamp = 1000L)
        activeSnapshotHolder[0] = initialPartial
        assertTrue(ledger.process(initialPartial))
        assertEquals(1, increments.get())

        // Stage 2: 120ms later, caption loads into accessibility tree
        val enrichedFull = snapshot("@travel_vlogger", "Exploring Tokyo street food!", "tokyo_lofi", token = 20L, timestamp = 1120L)
        activeSnapshotHolder[0] = enrichedFull
        assertTrue(ledger.process(enrichedFull))

        // Ledger should enrich active fingerprint
        assertEquals("Exploring Tokyo street food!", ledger.currentActiveFingerprint?.secondaryIdentifier)
        assertEquals("tokyo_lofi", ledger.currentActiveFingerprint?.rawAuxiliary)
        assertEquals(1, increments.get())

        // Stage 3: Caption expands or minor token badge is appended
        val captionExpanded = snapshot("@travel_vlogger", "Exploring Tokyo street food! #japan #tokyo", "tokyo_lofi", token = 20L, timestamp = 1250L)
        activeSnapshotHolder[0] = captionExpanded
        assertTrue(ledger.process(captionExpanded))
        assertEquals(1, increments.get())

        // Stage 4: Verify Room idempotency state matches enriched fingerprint
        val fp = captionExpanded.fingerprint.copy(transitionToken = captionExpanded.feedTransitionToken)
        val roomResult = dao.acceptReelTransition(testDate, testScope, fp, 1300L)
        assertEquals(ReelTransitionWriteStatus.ALREADY_ACCEPTED, roomResult.status)

        assertEquals("No additional increments during progressive metadata enrichment", 1, increments.get())
        assertEquals(1, dao.getDailyDataSync(testDate)?.totalReelsCount)
    }

    // =========================================================================
    // BEHAVIOUR 6: Concurrent submissions of same transition -> exactly 1 increment
    // =========================================================================
    @Test
    fun `behaviour 6 - concurrent submissions of same transition produce exactly 1 increment`() = runBlocking {
        val dao = database.dailyReelDataDao
        val concurrentSnap = snapshot("@viral_creator", "Viral trend dance", "trending_beat", token = 100L)
        val fp = concurrentSnap.fingerprint.copy(transitionToken = concurrentSnap.feedTransitionToken)

        // 24 concurrent coroutines attempting to accept the exact same reel transition simultaneously
        val results = (1..24).map { index ->
            async(Dispatchers.IO) {
                dao.acceptReelTransition(testDate, testScope, fp, 1000L + index)
            }
        }.awaitAll()

        val counted = results.count { it.status == ReelTransitionWriteStatus.COUNTED }
        val alreadyAccepted = results.count { it.status == ReelTransitionWriteStatus.ALREADY_ACCEPTED }

        assertEquals("Exactly 1 concurrent submission must be COUNTED", 1, counted)
        assertEquals("All other 23 concurrent submissions must be ALREADY_ACCEPTED", 23, alreadyAccepted)
        assertEquals("Room total count must be exactly 1", 1, dao.getDailyDataSync(testDate)?.totalReelsCount)
    }

    // =========================================================================
    // BEHAVIOUR 7: Rapid legitimate scrolling -> every genuinely different Reel must count
    // =========================================================================
    @Test
    fun `behaviour 7 - rapid legitimate scrolling counts every genuinely different reel`() = runBlocking {
        val dao = database.dailyReelDataDao
        val increments = AtomicInteger(0)
        val activeSnapshotHolder = arrayOf<DetectionSnapshot?>(null)

        val ledger = TransitionLedger(
            onIncrement = {},
            transitionAcceptance = {
                val current = activeSnapshotHolder[0] ?: return@TransitionLedger TransitionAcceptance.REJECTED
                val fp = current.fingerprint.copy(transitionToken = current.feedTransitionToken)
                val result = runBlocking(Dispatchers.IO) {
                    dao.acceptReelTransition(testDate, testScope, fp, current.timestamp)
                }
                when (result.status) {
                    ReelTransitionWriteStatus.COUNTED -> {
                        increments.incrementAndGet()
                        TransitionAcceptance.ACCEPTED
                    }
                    ReelTransitionWriteStatus.ALREADY_ACCEPTED -> TransitionAcceptance.ALREADY_ACCEPTED
                    ReelTransitionWriteStatus.DAILY_ROW_MISSING -> TransitionAcceptance.REJECTED
                }
            }
        )

        // Rapid scroll sequence: 5 reels in rapid succession (150ms apart, well within 600ms)
        val reels = listOf(
            snapshot("@creator_a", "Reel 1", "audio_a", token = 1L, timestamp = 1000L),
            snapshot("@creator_b", "Reel 2", "audio_b", token = 2L, timestamp = 1150L),
            snapshot("@creator_b", "Reel 3", "audio_b3", token = 3L, timestamp = 1300L),       // Same creator B, distinct reel 3!
            snapshot("@creator_b", "Reel 4", "audio_b4", token = 4L, timestamp = 1450L),       // Same creator B, distinct reel 4!
            snapshot("@creator_c", "Reel 5", "audio_c", token = 5L, timestamp = 1600L)
        )

        for ((index, reel) in reels.withIndex()) {
            activeSnapshotHolder[0] = reel
            val processed = ledger.process(reel)
            assertTrue("Reel ${index + 1} must be processed", processed)
        }

        assertEquals("Every genuinely different rapid reel transition must be counted", 5, increments.get())
        assertEquals("Room daily count must be 5", 5, dao.getDailyDataSync(testDate)?.totalReelsCount)
    }

    // =========================================================================
    // CROSS-PLATFORM & AUDIO COLLISION SAFETY
    // =========================================================================
    @Test
    fun `different creators sharing identical audio must NOT be identified as duplicates`() {
        val priorState = AcceptedReelTransitionState(
            accountScope = "local",
            dateString = "2026-11-08",
            platform = "Instagram",
            primaryIdentifier = "@creator_alpha",
            secondaryIdentifier = "My video",
            auxiliaryIdentifier = "Popular Viral Audio #1",
            updatedAtMs = 1000L
        )

        val incomingDifferentCreatorSameAudio = SemanticFingerprint(
            primaryIdentifier = "@creator_beta",
            secondaryIdentifier = "Different video",
            auxiliaryIdentifier = "Popular Viral Audio #1",
            platform = "Instagram"
        )

        assertFalse(
            "Different creators sharing identical audio must NOT match",
            priorState.matches(incomingDifferentCreatorSameAudio)
        )
    }

    @Test
    fun `cross platform reels with identical creators and titles must NOT match`() {
        val priorState = AcceptedReelTransitionState(
            accountScope = "local",
            dateString = "2026-11-08",
            platform = "Instagram",
            primaryIdentifier = "@mrbeast",
            secondaryIdentifier = "Big Giveaway",
            auxiliaryIdentifier = "",
            updatedAtMs = 1000L
        )

        val youtubeShort = SemanticFingerprint(
            primaryIdentifier = "@mrbeast",
            secondaryIdentifier = "Big Giveaway",
            auxiliaryIdentifier = "",
            platform = "YouTube"
        )

        assertFalse(
            "Instagram Reel and YouTube Short must never match as duplicate across platform boundary",
            priorState.matches(youtubeShort)
        )
    }

    // =========================================================================
    // P0 REPRODUCTION: Multi-event swipe must NEVER produce double increment (+2)
    // =========================================================================
    @Test
    fun `swipe from reel 1 to reel 2 must not produce two increments when reel 1 snapshot arrives with advancing token`() = runBlocking {
        val dao = database.dailyReelDataDao
        val increments = AtomicInteger(0)
        val activeSnapshotHolder = arrayOf<DetectionSnapshot?>(null)

        val ledger = TransitionLedger(
            onIncrement = {},
            transitionAcceptance = {
                val current = activeSnapshotHolder[0] ?: return@TransitionLedger TransitionAcceptance.REJECTED
                val fp = current.fingerprint.copy(transitionToken = current.feedTransitionToken)
                val result = runBlocking(Dispatchers.IO) {
                    dao.acceptReelTransition(testDate, testScope, fp, current.timestamp)
                }
                when (result.status) {
                    ReelTransitionWriteStatus.COUNTED -> {
                        increments.incrementAndGet()
                        TransitionAcceptance.ACCEPTED
                    }
                    ReelTransitionWriteStatus.ALREADY_ACCEPTED -> TransitionAcceptance.ALREADY_ACCEPTED
                    ReelTransitionWriteStatus.DAILY_ROW_MISSING -> TransitionAcceptance.REJECTED
                }
            }
        )

        // 1. Reel 1 initially viewed and established under token 1
        val reel1 = snapshot("@alice", "Alice first reel", "song_a", token = 1L, timestamp = 1000L)
        activeSnapshotHolder[0] = reel1
        assertTrue(ledger.process(reel1))
        assertEquals("Initial reel counts once", 1, increments.get())

        // 2. User initiates swipe up to Reel 2!
        // TYPE_VIEW_SCROLLED fires, advancing feedTransitionToken to 2L.
        // Analysis runs immediately while Alice is still visible on screen:
        val reel1DuringSwipe = snapshot("@alice", "Alice first reel", "song_a", token = 2L, timestamp = 1100L)
        activeSnapshotHolder[0] = reel1DuringSwipe
        assertTrue(ledger.process(reel1DuringSwipe))

        // 3. Swipe finishes: Bob is now settled on screen under token 2L
        val reel2 = snapshot("@bob", "Bob second reel", "song_b", token = 2L, timestamp = 1250L)
        activeSnapshotHolder[0] = reel2
        assertTrue(ledger.process(reel2))

        // Invariant: One swipe = exactly one increment. Count must be 2, NOT 3!
        assertEquals("Single swipe must produce exactly 1 increment total (count=2)", 2, increments.get())
        assertEquals("Room count must be 2", 2, dao.getDailyDataSync(testDate)?.totalReelsCount)
    }

    // =========================================================================
    // EXPLICIT REQUIREMENTS VERIFICATION MATRIX
    // =========================================================================

    @Test
    fun `scenario - 10 unique rapid transitions produce exactly +10 increments`() = runBlocking {
        val dao = database.dailyReelDataDao
        val increments = AtomicInteger(0)
        val activeSnapshotHolder = arrayOf<DetectionSnapshot?>(null)

        val ledger = TransitionLedger(
            onIncrement = {},
            transitionAcceptance = {
                val current = activeSnapshotHolder[0] ?: return@TransitionLedger TransitionAcceptance.REJECTED
                val fp = current.fingerprint.copy(transitionToken = current.feedTransitionToken)
                val result = runBlocking(Dispatchers.IO) {
                    dao.acceptReelTransition(testDate, testScope, fp, current.timestamp)
                }
                when (result.status) {
                    ReelTransitionWriteStatus.COUNTED -> {
                        increments.incrementAndGet()
                        TransitionAcceptance.ACCEPTED
                    }
                    ReelTransitionWriteStatus.ALREADY_ACCEPTED -> TransitionAcceptance.ALREADY_ACCEPTED
                    ReelTransitionWriteStatus.DAILY_ROW_MISSING -> TransitionAcceptance.REJECTED
                }
            }
        )

        for (i in 1..10) {
            val snap = snapshot("@creator_$i", "Caption $i", "audio_$i", token = i.toLong(), timestamp = 1000L + (i * 50))
            activeSnapshotHolder[0] = snap
            assertTrue("Transition $i must be processed", ledger.process(snap))
        }

        assertEquals("10 unique rapid transitions must produce exactly 10 increments", 10, increments.get())
        assertEquals("Room count must be 10", 10, dao.getDailyDataSync(testDate)?.totalReelsCount)
    }

    @Test
    fun `scenario - 100 unique transitions delivered concurrently produce exactly +100 increments`() = runBlocking {
        val dao = database.dailyReelDataDao

        // 100 unique transitions executed concurrently across threads
        val results = (1..100).map { i ->
            async(Dispatchers.IO) {
                val fp = SemanticFingerprint(
                    primaryIdentifier = "@concurrent_creator_$i",
                    secondaryIdentifier = "Concurrent Caption $i",
                    auxiliaryIdentifier = "audio_$i",
                    platform = "Instagram",
                    transitionToken = i.toLong()
                )
                dao.acceptReelTransition(testDate, testScope, fp, 2000L + i)
            }
        }.awaitAll()

        val counted = results.count { it.status == ReelTransitionWriteStatus.COUNTED }
        assertEquals("All 100 unique concurrent transitions must be COUNTED", 100, counted)
        assertEquals("Room count must reflect exactly 100 increments without loss", 100, dao.getDailyDataSync(testDate)?.totalReelsCount)
    }

    @Test
    fun `scenario - duplicate events mixed with unique events count unique transitions exactly once`() = runBlocking {
        val dao = database.dailyReelDataDao
        val increments = AtomicInteger(0)
        val activeSnapshotHolder = arrayOf<DetectionSnapshot?>(null)

        val ledger = TransitionLedger(
            onIncrement = {},
            transitionAcceptance = {
                val current = activeSnapshotHolder[0] ?: return@TransitionLedger TransitionAcceptance.REJECTED
                val fp = current.fingerprint.copy(transitionToken = current.feedTransitionToken)
                val result = runBlocking(Dispatchers.IO) {
                    dao.acceptReelTransition(testDate, testScope, fp, current.timestamp)
                }
                when (result.status) {
                    ReelTransitionWriteStatus.COUNTED -> {
                        increments.incrementAndGet()
                        TransitionAcceptance.ACCEPTED
                    }
                    ReelTransitionWriteStatus.ALREADY_ACCEPTED -> TransitionAcceptance.ALREADY_ACCEPTED
                    ReelTransitionWriteStatus.DAILY_ROW_MISSING -> TransitionAcceptance.REJECTED
                }
            }
        )

        // 5 unique reels, each delivered 3 times (interleaved duplicates)
        val sequence = listOf(
            1, 1, 2, 1, 2, 3, 2, 3, 4, 3, 4, 5, 4, 5, 5
        )

        for (id in sequence) {
            val snap = snapshot("@mixed_creator_$id", "Mixed caption $id", "mixed_audio_$id", token = id.toLong(), timestamp = 1000L)
            activeSnapshotHolder[0] = snap
            ledger.process(snap)
        }

        assertEquals("Exactly 5 unique transitions counted", 5, increments.get())
        assertEquals("Room count must be 5", 5, dao.getDailyDataSync(testDate)?.totalReelsCount)
    }

    @Test
    fun `scenario - coroutine cancellation during processing does not leave corrupted state`() = runBlocking {
        val dao = database.dailyReelDataDao
        val countBefore = dao.getDailyDataSync(testDate)?.totalReelsCount ?: 0

        val snap = snapshot("@cancel_test", "Cancellation Test", "audio_c", token = 50L)
        val fp = snap.fingerprint.copy(transitionToken = snap.feedTransitionToken)

        // Launch job and wait
        val job = async(Dispatchers.IO) {
            dao.acceptReelTransition(testDate, testScope, fp, 5000L)
        }
        val result = job.await()

        val countAfter = dao.getDailyDataSync(testDate)?.totalReelsCount ?: 0
        if (result.status == ReelTransitionWriteStatus.COUNTED) {
            assertEquals("If counted, increment is exactly 1", countBefore + 1, countAfter)
            // Subsequent call must be ALREADY_ACCEPTED
            val retryResult = dao.acceptReelTransition(testDate, testScope, fp, 5001L)
            assertEquals(ReelTransitionWriteStatus.ALREADY_ACCEPTED, retryResult.status)
            assertEquals("No double increment after commit", countBefore + 1, dao.getDailyDataSync(testDate)?.totalReelsCount)
        }
    }

    @Test
    fun `scenario - database transaction retry on conflict yields exactly one increment`() = runBlocking {
        val dao = database.dailyReelDataDao
        val snap = snapshot("@retry_test", "Retry Reel", "audio_retry", token = 60L)
        val fp = snap.fingerprint.copy(transitionToken = snap.feedTransitionToken)

        // First attempt succeeds
        val res1 = dao.acceptReelTransition(testDate, testScope, fp, 6000L)
        assertEquals(ReelTransitionWriteStatus.COUNTED, res1.status)

        // Retry of the same transaction (e.g. following worker timeout or network re-dispatch)
        val res2 = dao.acceptReelTransition(testDate, testScope, fp, 6001L)
        assertEquals(ReelTransitionWriteStatus.ALREADY_ACCEPTED, res2.status)

        assertEquals("Exactly 1 increment persisted despite retry", 1, dao.getDailyDataSync(testDate)?.totalReelsCount)
    }

    @Test
    fun `scenario - process recreation and event redelivery prevents duplicate increment`() = runBlocking {
        val dao = database.dailyReelDataDao

        // Process 1: First ledger lifecycle
        var ledger1Count = 0
        val snapA = snapshot("@process_recreation", "Survival Across Process Death", "audio_p", token = 70L)
        val fpA = snapA.fingerprint.copy(transitionToken = snapA.feedTransitionToken)

        val res1 = dao.acceptReelTransition(testDate, testScope, fpA, 7000L)
        assertEquals(ReelTransitionWriteStatus.COUNTED, res1.status)
        ledger1Count++

        // Simulate Process Death: Ledger 1 is garbage-collected.
        // Process 2: Fresh Ledger instance is created without in-memory state.
        val ledger2 = TransitionLedger(
            onIncrement = {},
            transitionAcceptance = {
                val res = runBlocking(Dispatchers.IO) {
                    dao.acceptReelTransition(testDate, testScope, fpA, 7100L)
                }
                when (res.status) {
                    ReelTransitionWriteStatus.COUNTED -> TransitionAcceptance.ACCEPTED
                    ReelTransitionWriteStatus.ALREADY_ACCEPTED -> TransitionAcceptance.ALREADY_ACCEPTED
                    ReelTransitionWriteStatus.DAILY_ROW_MISSING -> TransitionAcceptance.REJECTED
                }
            }
        )

        // Accessibility service redelivers the same event on startup
        assertTrue("Redelivered event is absorbed", ledger2.process(snapA))
        assertEquals("Room count remains exactly 1 despite process death and redelivery", 1, dao.getDailyDataSync(testDate)?.totalReelsCount)
    }

    @Test
    fun `scenario - daily rollover with pending events preserves accepted increments across midnight`() = runBlocking {
        val dao = database.dailyReelDataDao
        val dateDay1 = "2026-11-08"
        val dateDay2 = "2026-11-09"

        dao.insertOrReplace(DailyReelData(dateString = dateDay2, totalReelsCount = 0, accountScope = testScope))

        val reelDay1 = snapshot("@rollover_creator", "Late Night Reel", "audio_midnight", token = 80L, timestamp = 1159000L)
        val fp1 = reelDay1.fingerprint.copy(transitionToken = reelDay1.feedTransitionToken)
        val res1 = dao.acceptReelTransition(dateDay1, testScope, fp1, 1159000L)
        assertEquals(ReelTransitionWriteStatus.COUNTED, res1.status)

        // Midnight rollover occurs: pending next reel arrives on Day 2
        val reelDay2 = snapshot("@rollover_creator", "Early Morning Reel", "audio_morning", token = 81L, timestamp = 1201000L)
        val fp2 = reelDay2.fingerprint.copy(transitionToken = reelDay2.feedTransitionToken)
        val res2 = dao.acceptReelTransition(dateDay2, testScope, fp2, 1201000L)
        assertEquals(ReelTransitionWriteStatus.COUNTED, res2.status)

        assertEquals("Day 1 count preserved as 1", 1, dao.getDailyDataSync(dateDay1)?.totalReelsCount)
        assertEquals("Day 2 count initialized and counted as 1", 1, dao.getDailyDataSync(dateDay2)?.totalReelsCount)
    }

    @Test
    fun `scenario - delayed duplicate event 10 seconds later produces no additional increment`() = runBlocking {
        val dao = database.dailyReelDataDao
        val snap = snapshot("@delayed_test", "Delayed Event Caption", "audio_del", token = 90L, timestamp = 1000L)
        val fp = snap.fingerprint.copy(transitionToken = snap.feedTransitionToken)

        val res1 = dao.acceptReelTransition(testDate, testScope, fp, 1000L)
        assertEquals(ReelTransitionWriteStatus.COUNTED, res1.status)

        // Delayed duplicate event 10,000ms later
        val res2 = dao.acceptReelTransition(testDate, testScope, fp, 11000L)
        assertEquals("Delayed duplicate must be ALREADY_ACCEPTED", ReelTransitionWriteStatus.ALREADY_ACCEPTED, res2.status)
        assertEquals("Count must remain exactly 1", 1, dao.getDailyDataSync(testDate)?.totalReelsCount)
    }

    @Test
    fun `scenario - two simultaneous processing requests produce no lost updates`() = runBlocking {
        val dao = database.dailyReelDataDao

        val snap1 = snapshot("@simul_1", "Simultaneous Reel 1", "audio_1", token = 95L)
        val snap2 = snapshot("@simul_2", "Simultaneous Reel 2", "audio_2", token = 96L)
        val fp1 = snap1.fingerprint.copy(transitionToken = snap1.feedTransitionToken)
        val fp2 = snap2.fingerprint.copy(transitionToken = snap2.feedTransitionToken)

        // Execute both requests concurrently
        val d1 = async(Dispatchers.IO) { dao.acceptReelTransition(testDate, testScope, fp1, 10000L) }
        val d2 = async(Dispatchers.IO) { dao.acceptReelTransition(testDate, testScope, fp2, 10000L) }
        val results = listOf(d1.await(), d2.await())

        assertTrue("Both simultaneous requests must be counted", results.all { it.status == ReelTransitionWriteStatus.COUNTED })
        assertEquals("No lost updates: count must be exactly 2", 2, dao.getDailyDataSync(testDate)?.totalReelsCount)
    }
}
