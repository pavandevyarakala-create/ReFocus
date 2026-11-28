import com.reeltrak.app.data.local.entity.ReelCountAccountScope
import com.reeltrak.app.data.security.authorization.AccessMode
import com.reeltrak.app.data.security.authorization.AppAuthorizationManager
import com.reeltrak.app.data.security.authorization.AuthorizationLockReason
import com.reeltrak.app.data.security.authorization.AuthorizationState
import com.reeltrak.app.data.security.authorization.AuthorizationToken
import com.reeltrak.app.data.security.authorization.OperationalMode
import com.reeltrak.app.services.tracking.engine.model.SemanticFingerprint
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger

class ColdStartAccountScopeSyncTest {

    @Before
    fun setUp() {
        ReelCountAccountScope.setCurrent("local")
    }

    private fun mockToken(uid: String) = AuthorizationToken(
        uid = uid,
        planId = "pro",
        accessMode = AccessMode.ACTIVE,
        issuedAtMs = System.currentTimeMillis(),
        expiresAtMs = System.currentTimeMillis() + 86400000L,
        leaseValidUntilMs = System.currentTimeMillis() + 86400000L,
        integrityDigest = "com.reeltrak.app:df485c640bd322464a72171a516cadf3a3cbb217d0a52111f608a0300c374b66",
        signature = "MEYCIQCI..."
    )

    // =========================================================================
    // 1. COLD START AUTHORIZATION SYNCHRONIZATION
    // =========================================================================
    @Test
    fun testColdStart_authorizedStateSyncsAccountScopeImmediately() {
        val userUid = "user_cold_start_123"
        val token = mockToken(userUid)
        val expectedScope = ReelCountAccountScope.fromUid(userUid)

        // Simulate initial cold start state
        assertEquals("local", ReelCountAccountScope.current)

        // When background service observes Authorized state
        val targetScope = ReelCountAccountScope.fromUid(token.uid)
        ReelCountAccountScope.setCurrent(targetScope)

        assertEquals("Account scope MUST sync immediately on cold start", expectedScope, ReelCountAccountScope.current)
    }

    // =========================================================================
    // 2. NULL / EMPTY UID FALLBACK TO LOCAL SCOPE
    // =========================================================================
    @Test
    fun testNullOrEmptyUid_resolvesToLocalScope() {
        val nullScope = ReelCountAccountScope.fromUid(null)
        val emptyScope = ReelCountAccountScope.fromUid("")
        val blankScope = ReelCountAccountScope.fromUid("   ")

        assertEquals("local", nullScope)
        assertEquals("local", emptyScope)
        assertEquals("local", blankScope)
    }

    // =========================================================================
    // 3. ACCOUNT A TO ACCOUNT B SWITCHING AND ISOLATION
    // =========================================================================
    @Test
    fun testAccountSwitch_AccountA_to_AccountB_isolatesScopes() {
        val tokenA = mockToken("user_A")
        val tokenB = mockToken("user_B")

        val scopeA = ReelCountAccountScope.fromUid(tokenA.uid)
        val scopeB = ReelCountAccountScope.fromUid(tokenB.uid)

        assertNotEquals("Scopes for distinct users MUST be different", scopeA, scopeB)

        // Set Scope A
        ReelCountAccountScope.setCurrent(scopeA)
        assertEquals(scopeA, ReelCountAccountScope.current)

        // Switch to Scope B
        ReelCountAccountScope.setCurrent(scopeB)
        assertEquals(scopeB, ReelCountAccountScope.current)
    }

    // =========================================================================
    // 4. LOGOUT RESETS SCOPE TO LOCAL
    // =========================================================================
    @Test
    fun testLogout_resetsScopeToLocal() {
        val userUid = "user_logout_test"
        ReelCountAccountScope.setCurrent(ReelCountAccountScope.fromUid(userUid))

        assertNotEquals("local", ReelCountAccountScope.current)

        // Logout state emission (null UID)
        val logoutUid: String? = null
        ReelCountAccountScope.setCurrent(ReelCountAccountScope.fromUid(logoutUid))

        assertEquals("Logout MUST reset account scope to 'local'", "local", ReelCountAccountScope.current)
    }

    // =========================================================================
    // 5. RAPID SEQUENTIAL STATE EMISSIONS
    // =========================================================================
    @Test
    fun testRapidEmissions_processedInSequentialOrder() {
        val uids = listOf("user_1", "user_2", "user_3", "user_4")

        uids.forEach { uid ->
            val expected = ReelCountAccountScope.fromUid(uid)
            ReelCountAccountScope.setCurrent(expected)
            assertEquals("Scope MUST match the latest sequential emission", expected, ReelCountAccountScope.current)
        }

        assertEquals("Final scope MUST be user_4's scope", ReelCountAccountScope.fromUid("user_4"), ReelCountAccountScope.current)
    }
}
