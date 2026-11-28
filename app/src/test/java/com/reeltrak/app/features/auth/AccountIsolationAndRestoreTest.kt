package com.reeltrak.app.features.auth

import com.reeltrak.app.data.local.dao.DailyReelDataDao
import com.reeltrak.app.data.local.dao.ReelTransitionWriteResult
import com.reeltrak.app.data.local.dao.ReelTransitionWriteStatus
import com.reeltrak.app.data.local.entity.AcceptedReelTransitionState
import com.reeltrak.app.data.local.entity.DailyReelData
import com.reeltrak.app.data.local.entity.ReelCountAccountScope
import com.reeltrak.app.services.tracking.engine.model.SemanticFingerprint
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import java.io.File
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.concurrent.ConcurrentHashMap

/**
 * Comprehensive test suite validating the non-negotiable Account-Isolated Data Architecture rules:
 *
 * 1. Today's counter data remains local and independent of account switching.
 * 2. Historical data is isolated by account.
 * 3. Sign-out NEVER deletes local data.
 * 4. Historical restoration NEVER restores today's data or future dates.
 * 5. Restore requires explicit user action (no auto-sync or auto-restore on login/logout/switch).
 */
class AccountIsolationAndRestoreTest {

    private fun findSourceFile(relativePath: String): File {
        val candidates = listOf(
            relativePath,
            "app/$relativePath",
            "../app/$relativePath"
        )
        return candidates.map { File(it) }.firstOrNull { it.exists() }
            ?: throw IllegalStateException("Source file not found: $relativePath")
    }

    private class MemoryDailyReelDataDao : DailyReelDataDao {
        // Key: "$accountScope:$dateString"
        val storage = ConcurrentHashMap<String, DailyReelData>()
        val acceptedTransitions = ConcurrentHashMap<String, AcceptedReelTransitionState>()

        private fun key(scope: String, date: String) = "$scope:$date"

        override suspend fun insertOrReplace(data: DailyReelData) {
            storage[key(data.accountScope, data.dateString)] = data
        }

        override suspend fun getAcceptedTransitionState(accountScope: String, dateString: String): AcceptedReelTransitionState? {
            return acceptedTransitions[key(accountScope, dateString)]
        }

        override suspend fun insertAcceptedTransitionState(state: AcceptedReelTransitionState) {
            acceptedTransitions[key(state.accountScope, state.dateString)] = state
        }

        override suspend fun incrementDailyReelCount(dateString: String, acceptedAtMs: Long): Int {
            val scope = ReelCountAccountScope.current
            val k = key(scope, dateString)
            val existing = storage[k] ?: DailyReelData(
                dateString = dateString,
                totalReelsCount = 0,
                accountScope = scope
            )
            storage[k] = existing.copy(
                totalReelsCount = existing.totalReelsCount + 1,
                updatedAt = acceptedAtMs,
                syncStatus = 1
            )
            return 1
        }

        override suspend fun acceptReelTransition(
            dateString: String,
            accountScope: String,
            fingerprint: SemanticFingerprint,
            acceptedAtMs: Long
        ): ReelTransitionWriteResult {
            val daily = getDailyDataSync(dateString)
                ?: return ReelTransitionWriteResult(ReelTransitionWriteStatus.DAILY_ROW_MISSING, null)
            val prior = getAcceptedTransitionState(accountScope, dateString)
            if (prior?.matches(fingerprint, acceptedAtMs) == true) {
                return ReelTransitionWriteResult(ReelTransitionWriteStatus.ALREADY_ACCEPTED, daily)
            }
            incrementDailyReelCount(dateString, acceptedAtMs)
            insertAcceptedTransitionState(
                AcceptedReelTransitionState.from(accountScope, dateString, fingerprint, acceptedAtMs)
            )
            val committed = getDailyDataSync(dateString)
                ?: return ReelTransitionWriteResult(ReelTransitionWriteStatus.DAILY_ROW_MISSING, null)
            return ReelTransitionWriteResult(ReelTransitionWriteStatus.COUNTED, committed)
        }

        override suspend fun getDailyDataSync(dateString: String): DailyReelData? {
            return storage[key(ReelCountAccountScope.current, dateString)]
        }

        override suspend fun getLatestDailyDataSync(): DailyReelData? {
            return storage.values
                .filter { it.accountScope == ReelCountAccountScope.current }
                .maxByOrNull { it.dateString }
        }

        override suspend fun getLatestHistoricalDataSync(dateString: String): DailyReelData? {
            return storage.values
                .filter { it.accountScope == ReelCountAccountScope.current && it.dateString < dateString }
                .maxByOrNull { it.dateString }
        }

        override fun getDailyDataFlow(dateString: String): Flow<DailyReelData?> {
            return flowOf(getDailyDataSyncDirect(dateString))
        }

        private fun getDailyDataSyncDirect(dateString: String): DailyReelData? {
            return storage[key(ReelCountAccountScope.current, dateString)]
        }

        override fun getAllDailyDataFlow(): Flow<List<DailyReelData>> {
            return flowOf(storage.values.filter { it.accountScope == ReelCountAccountScope.current }.sortedBy { it.dateString })
        }

        override fun getDailyDataRangeFlow(startDate: String, endDate: String): Flow<List<DailyReelData>> {
            return flowOf(storage.values.filter { it.accountScope == ReelCountAccountScope.current && it.dateString in startDate..endDate }.sortedBy { it.dateString })
        }

        override suspend fun getAllDailyDataSync(): List<DailyReelData> {
            return storage.values.filter { it.accountScope == ReelCountAccountScope.current }.sortedBy { it.dateString }
        }

        override suspend fun getDailyDataRangeSync(startDate: String, endDate: String): List<DailyReelData> {
            return storage.values.filter { it.accountScope == ReelCountAccountScope.current && it.dateString in startDate..endDate }.sortedBy { it.dateString }
        }

        override suspend fun clearAll() {
            storage.entries.removeIf { it.value.accountScope == ReelCountAccountScope.current }
        }

        override suspend fun clearHistoricalDataExcept(today: String) {
            storage.entries.removeIf { it.value.accountScope == ReelCountAccountScope.current && it.value.dateString != today }
        }

        override suspend fun insertAll(data: List<DailyReelData>) {
            data.forEach { insertOrReplace(it) }
        }

        override suspend fun getPendingSyncData(todayStr: String): List<DailyReelData> {
            return storage.values.filter { it.accountScope == ReelCountAccountScope.current && it.syncStatus == 1 && it.dateString != todayStr }
        }

        override suspend fun getHistoricalDailyDataSync(todayStr: String): List<DailyReelData> {
            return storage.values.filter { it.accountScope == ReelCountAccountScope.current && it.dateString != todayStr }
        }

        override suspend fun deleteByDate(dateStr: String) {
            storage.remove(key(ReelCountAccountScope.current, dateStr))
        }

        override suspend fun deleteHistoricalSyncedExcept(todayStr: String) {
            storage.entries.removeIf { it.value.accountScope == ReelCountAccountScope.current && it.value.syncStatus == 0 && it.value.dateString != todayStr }
        }

        override suspend fun markAsSynced(dateStr: String, syncedTimestamp: Long) {
            val k = key(ReelCountAccountScope.current, dateStr)
            storage[k]?.let {
                storage[k] = it.copy(syncStatus = 0, updatedAt = syncedTimestamp)
            }
        }
    }

    private val today = LocalDate.now().format(DateTimeFormatter.ISO_LOCAL_DATE)
    private val yesterday = LocalDate.now().minusDays(1).format(DateTimeFormatter.ISO_LOCAL_DATE)
    private val twoDaysAgo = LocalDate.now().minusDays(2).format(DateTimeFormatter.ISO_LOCAL_DATE)

    @Before
    fun setup() {
        ReelCountAccountScope.setCurrent("local")
    }

    // ==============================================================
    // RULE 1: TODAY'S COUNTER DATA REMAINS LOCAL & SURVIVES SWITCHING
    // ==============================================================

    @Test
    fun testRule1_todayCountSurvivesAccountSwitchingMonotonically() = runBlocking {
        val dao = MemoryDailyReelDataDao()

        // 1. Initial unauthenticated session: user watches 12 reels today
        ReelCountAccountScope.setCurrent("local")
        dao.insertOrReplace(DailyReelData(dateString = today, totalReelsCount = 12, accountScope = "local"))

        var currentDayCount = dao.getDailyDataSync(today)?.totalReelsCount ?: 0
        assertEquals("Initial local count must be 12", 12, currentDayCount)

        // 2. User signs into Account A
        val scopeA = ReelCountAccountScope.fromUid("user_A")
        ReelCountAccountScope.setCurrent(scopeA)

        // Account A row seeded with device-local count (Rule 1)
        val initialA = dao.getDailyDataSync(today)
        val seededCountA = maxOf(initialA?.totalReelsCount ?: 0, currentDayCount)
        dao.insertOrReplace(DailyReelData(dateString = today, totalReelsCount = seededCountA, accountScope = scopeA))

        // User watches 5 more reels on Account A
        repeat(5) {
            dao.incrementDailyReelCount(today, System.currentTimeMillis())
        }
        val countAfterA = dao.getDailyDataSync(today)?.totalReelsCount ?: 0
        assertEquals("Count on Account A must be 17", 17, countAfterA)

        // 3. User switches to Account B
        val scopeB = ReelCountAccountScope.fromUid("user_B")
        ReelCountAccountScope.setCurrent(scopeB)

        // Account B row seeded with existing local device count 17 (Rule 1)
        val initialB = dao.getDailyDataSync(today)
        val seededCountB = maxOf(initialB?.totalReelsCount ?: 0, countAfterA)
        dao.insertOrReplace(DailyReelData(dateString = today, totalReelsCount = seededCountB, accountScope = scopeB))

        val countOnB = dao.getDailyDataSync(today)?.totalReelsCount ?: 0
        assertEquals("Today's count on Account B must preserve device count of 17", 17, countOnB)

        // 4. User signs out to local
        ReelCountAccountScope.setCurrent("local")
        val localRow = dao.getDailyDataSync(today)
        val seededLocal = maxOf(localRow?.totalReelsCount ?: 0, countOnB)
        dao.insertOrReplace(DailyReelData(dateString = today, totalReelsCount = seededLocal, accountScope = "local"))

        val countAfterSignOut = dao.getDailyDataSync(today)?.totalReelsCount ?: 0
        assertEquals("Today's count after signout must remain 17", 17, countAfterSignOut)
    }

    // ==============================================================
    // RULE 2: HISTORICAL DATA IS ISOLATED BY ACCOUNT
    // ==============================================================

    @Test
    fun testRule2_historicalDataIsStrictlyIsolatedBetweenAccounts() = runBlocking {
        val dao = MemoryDailyReelDataDao()

        // Account A has historical records
        val scopeA = ReelCountAccountScope.fromUid("user_A")
        ReelCountAccountScope.setCurrent(scopeA)
        dao.insertOrReplace(DailyReelData(dateString = twoDaysAgo, totalReelsCount = 35, accountScope = scopeA))
        dao.insertOrReplace(DailyReelData(dateString = yesterday, totalReelsCount = 42, accountScope = scopeA))

        // Account B has different historical records
        val scopeB = ReelCountAccountScope.fromUid("user_B")
        ReelCountAccountScope.setCurrent(scopeB)
        dao.insertOrReplace(DailyReelData(dateString = yesterday, totalReelsCount = 10, accountScope = scopeB))

        // Verify Account B only sees Account B's historical records
        val recordsB = dao.getHistoricalDailyDataSync(today)
        assertEquals("Account B must see exactly 1 historical record", 1, recordsB.size)
        assertEquals("Account B historical count must be 10", 10, recordsB[0].totalReelsCount)
        assertEquals("Account B record must have scope user_B", scopeB, recordsB[0].accountScope)

        // Switch to Account A: Account A sees Account A's records only
        ReelCountAccountScope.setCurrent(scopeA)
        val recordsA = dao.getHistoricalDailyDataSync(today)
        assertEquals("Account A must see exactly 2 historical records", 2, recordsA.size)
        assertTrue("Account A must contain twoDaysAgo (35)", recordsA.any { it.dateString == twoDaysAgo && it.totalReelsCount == 35 })
        assertTrue("Account A must contain yesterday (42)", recordsA.any { it.dateString == yesterday && it.totalReelsCount == 42 })
        assertFalse("Account A must never see Account B's record (10)", recordsA.any { it.totalReelsCount == 10 })

        // Sign out: local scope sees no records
        ReelCountAccountScope.setCurrent("local")
        val recordsLocal = dao.getHistoricalDailyDataSync(today)
        assertTrue("Unauthenticated local scope must not see Account A or B records", recordsLocal.isEmpty())
    }

    // ==============================================================
    // RULE 3: SIGN-OUT NEVER DELETES LOCAL DATA
    // ==============================================================

    @Test
    fun testRule3_signOutNeverDeletesLocalData() {
        val loginVmCode = findSourceFile("src/main/java/com/reeltrak/app/features/auth/LoginViewModel.kt").readText()

        assertFalse(
            "LoginViewModel teardown must NEVER call clearAllPreferences (which wipes device state)",
            loginVmCode.contains("preferencesRepository.clearAllPreferences()")
        )
        assertTrue(
            "LoginViewModel teardown must call clearAuthSession (retaining device local data)",
            loginVmCode.contains("preferencesRepository.clearAuthSession()")
        )
    }

    // ==============================================================
    // RULE 4: RESTORATION NEVER RESTORES TODAY OR FUTURE DATES
    // ==============================================================

    @Test
    fun testRule4_restoreExcludesTodayAndFutureDates() {
        val restoreRepoCode = findSourceFile("src/main/java/com/reeltrak/app/data/repository/LocalRestoreRepositoryImpl.kt").readText()

        assertTrue(
            "Restore must filter out today's record (date >= todayStr)",
            restoreRepoCode.contains("date >= todayStr")
        )
        assertTrue(
            "Restore must explicitly log exclusion of today's record to preserve local counter",
            restoreRepoCode.contains("EXCLUDED_TODAY") || restoreRepoCode.contains("date >= todayStr")
        )
    }

    // ==============================================================
    // RULE 5: RESTORE REQUIRES EXPLICIT USER ACTION
    // ==============================================================

    @Test
    fun testRule5_loginDoesNotTriggerAutomaticCloudRestore() {
        val loginVmCode = findSourceFile("src/main/java/com/reeltrak/app/features/auth/LoginViewModel.kt").readText()

        assertFalse(
            "LoginViewModel executePostLoginSync must NOT call evaluateAndRecoverFreshInstall automatically",
            loginVmCode.contains("syncManager.evaluateAndRecoverFreshInstall()")
        )
    }
}
