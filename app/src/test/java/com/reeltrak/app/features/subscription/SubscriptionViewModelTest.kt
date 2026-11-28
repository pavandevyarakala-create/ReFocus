package com.reeltrak.app.features.subscription

import com.reeltrak.app.data.security.SubscriptionTimeAuthority
import com.reeltrak.app.data.security.authorization.AppAuthorizationManager
import com.reeltrak.app.data.security.authorization.AppIntegrityManager
import com.reeltrak.app.data.security.authorization.AuthorizationToken
import com.reeltrak.app.data.security.authorization.OperationalMode
import com.reeltrak.app.domain.managers.SubscriptionManager
import com.reeltrak.app.domain.models.AccessState
import com.reeltrak.app.domain.models.SubscriptionInfo
import com.reeltrak.app.domain.models.SubscriptionPlan
import com.reeltrak.app.domain.models.SubscriptionState
import com.reeltrak.app.domain.repository.CouponValidationResult
import com.reeltrak.app.domain.repository.SubscriptionRepository
import com.reeltrak.app.domain.services.CheckoutState
import com.reeltrak.app.domain.services.SubscriptionPurchaseService
import com.reeltrak.app.features.subscription.viewmodel.SubscriptionUiMode
import com.reeltrak.app.features.subscription.viewmodel.SubscriptionViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SubscriptionViewModelTest {

    private lateinit var fakeRepo: FakeSubscriptionRepository
    private lateinit var fakePurchaseService: FakePurchaseService
    private lateinit var fakeAuthManager: FakeAuthManager
    private lateinit var subscriptionManager: SubscriptionManager

    private class FakePurchaseService : SubscriptionPurchaseService {
        private val _state = MutableStateFlow<CheckoutState>(CheckoutState.Idle)
        override val checkoutState: StateFlow<CheckoutState> = _state.asStateFlow()

        var lastInitiatedPlan: SubscriptionPlan? = null
        var lastInitiatedCoupon: String? = null
        var initiateCallCount = 0

        override suspend fun initiatePurchase(plan: SubscriptionPlan, couponCode: String?) {
            initiateCallCount++
            lastInitiatedPlan = plan
            lastInitiatedCoupon = couponCode
        }

        override fun resetCheckoutState() {
            _state.value = CheckoutState.Idle
        }

        override fun preload() {}
    }

    private class FakeTimeAuthority : SubscriptionTimeAuthority() {
        override fun getAuthoritativeSubscriptionTime(): Pair<Long, Boolean> = Pair(1756720800000L, true)
        override fun isWithinOfflineLease(lastServerSyncTimeMs: Long): Boolean = true
    }

    private class FakeIntegrityManager : AppIntegrityManager(null) {
        override fun isAppIntegrityValid(): Boolean = true
        override fun getIntegrityDigest(): String = "test_digest"
        override fun getTamperDetails(): String? = null
    }

    private class FakeAuthManager(
        repo: SubscriptionRepository,
        timeAuthority: SubscriptionTimeAuthority,
        integrity: AppIntegrityManager,
        var operationalMode: OperationalMode = OperationalMode.PREMIUM
    ) : AppAuthorizationManager(repo, timeAuthority, integrity, null) {
        override fun getOperationalMode(info: SubscriptionInfo?): OperationalMode = operationalMode
    }

    private class FakeSubscriptionRepository : SubscriptionRepository {
        val stateFlow = MutableStateFlow<SubscriptionState>(SubscriptionState.Success(SubscriptionInfo()))
        val infoFlow = MutableStateFlow(SubscriptionInfo())
        val accessFlow = MutableStateFlow(AccessState.LOCKED)
        val isUnlockedFlow = MutableStateFlow(false)

        override val subscriptionState = stateFlow
        override val subscriptionInfo = infoFlow
        override val accessState = accessFlow
        override val isAppUnlocked = isUnlockedFlow
        override val isPremium = isUnlockedFlow

        var couponResultToReturn: Result<CouponValidationResult> = Result.success(
            CouponValidationResult(isValid = true, code = "TEST")
        )

        var couponValidationCallCount = 0
        var restoreCallCount = 0

        override suspend fun ensureSubscription(): Result<Unit> = Result.success(Unit)
        override suspend fun getSubscriptionInfoSync(): SubscriptionInfo = infoFlow.value
        override suspend fun refreshSubscription(): Result<SubscriptionInfo> = Result.success(infoFlow.value)
        override suspend fun cancelSubscription(): Result<Unit> = Result.success(Unit)
        override suspend fun restoreSubscription(): Result<SubscriptionInfo> {
            restoreCallCount++
            return Result.success(infoFlow.value)
        }
        override suspend fun syncIfStale(minIntervalMs: Long): Result<SubscriptionInfo>? = null
        override suspend fun fetchAuthorizationLease(): Result<AuthorizationToken> =
            Result.failure(Exception("Not implemented"))
        override suspend fun validateCoupon(code: String): Result<CouponValidationResult> {
            couponValidationCallCount++
            return couponResultToReturn
        }
    }

    @Before
    fun setUp() {
        fakeRepo = FakeSubscriptionRepository()
        fakePurchaseService = FakePurchaseService()
        val timeAuthority = FakeTimeAuthority()
        val integrity = FakeIntegrityManager()
        fakeAuthManager = FakeAuthManager(fakeRepo, timeAuthority, integrity, OperationalMode.PREMIUM)
        subscriptionManager = SubscriptionManager(fakeRepo, timeAuthority)
    }

    @Test
    fun defaultSelectedPlan_isYearly() {
        val viewModel = SubscriptionViewModel(subscriptionManager, fakePurchaseService, fakeAuthManager)
        assertEquals(SubscriptionPlan.YEARLY, viewModel.selectedPlan.value)
    }

    @Test
    fun selectPlan_updatesSelectedPlan() {
        val viewModel = SubscriptionViewModel(subscriptionManager, fakePurchaseService, fakeAuthManager)
        viewModel.selectPlan(SubscriptionPlan.MONTHLY)
        assertEquals(SubscriptionPlan.MONTHLY, viewModel.selectedPlan.value)

        viewModel.selectPlan(SubscriptionPlan.YEARLY)
        assertEquals(SubscriptionPlan.YEARLY, viewModel.selectedPlan.value)
    }

    @Test
    fun onCouponCodeChanged_updatesInput() {
        val viewModel = SubscriptionViewModel(subscriptionManager, fakePurchaseService, fakeAuthManager)
        viewModel.onCouponCodeChanged("promo2026")
        assertEquals("promo2026", viewModel.couponCodeInput.value)
    }

    @Test
    fun validateCoupon_success_setsResultAndShowsCelebration() = runBlocking {
        fakeRepo.couponResultToReturn = Result.success(
            CouponValidationResult(
                isValid = true,
                code = "SAVEBIG",
                message = "Applied!",
                introductoryAmountPaise = 1900,
                renewalAmountPaise = 2900,
                standardAmountPaise = 3900,
                yearlyIntroAmountPaise = 24900,
                yearlyRenewalAmountPaise = 29900,
                yearlyStandardAmountPaise = 34900
            )
        )
        val viewModel = SubscriptionViewModel(subscriptionManager, fakePurchaseService, fakeAuthManager)
        viewModel.onCouponCodeChanged("SAVEBIG")
        viewModel.validateCoupon()

        // Wait a brief moment for coroutine if dispatched on Main/unconfined in Robolectric
        org.robolectric.shadows.ShadowLooper.idleMainLooper()

        assertNotNull(viewModel.couponValidationResult.value)
        assertTrue(viewModel.couponValidationResult.value!!.isValid)
        assertTrue(viewModel.showCelebration.value)

        viewModel.dismissCelebration()
        assertFalse(viewModel.showCelebration.value)
    }

    @Test
    fun validateCoupon_invalid_setsFailureResultWithoutCelebration() = runBlocking {
        fakeRepo.couponResultToReturn = Result.success(
            CouponValidationResult(
                isValid = false,
                code = "BADCODE",
                message = "Invalid or expired coupon"
            )
        )
        val viewModel = SubscriptionViewModel(subscriptionManager, fakePurchaseService, fakeAuthManager)
        viewModel.onCouponCodeChanged("BADCODE")
        viewModel.validateCoupon()

        org.robolectric.shadows.ShadowLooper.idleMainLooper()

        assertNotNull(viewModel.couponValidationResult.value)
        assertFalse(viewModel.couponValidationResult.value!!.isValid)
        assertFalse(viewModel.showCelebration.value)
    }

    @Test
    fun initiatePurchase_authenticated_callsInitiatePurchase_withSelectedPlanAndCoupon() = runBlocking {
        fakeRepo.couponResultToReturn = Result.success(
            CouponValidationResult(isValid = true, code = "SPECIAL50")
        )
        val viewModel = SubscriptionViewModel(subscriptionManager, fakePurchaseService, fakeAuthManager)
        viewModel.selectPlan(SubscriptionPlan.YEARLY)
        viewModel.onCouponCodeChanged("SPECIAL50")
        viewModel.validateCoupon()

        org.robolectric.shadows.ShadowLooper.idleMainLooper()

        var requireSignInTriggered = false
        viewModel.initiatePurchase(onRequireSignIn = { requireSignInTriggered = true })

        org.robolectric.shadows.ShadowLooper.idleMainLooper()

        assertFalse(requireSignInTriggered)
        assertEquals(1, fakePurchaseService.initiateCallCount)
        assertEquals(SubscriptionPlan.YEARLY, fakePurchaseService.lastInitiatedPlan)
        assertEquals("SPECIAL50", fakePurchaseService.lastInitiatedCoupon)
    }

    @Test
    fun initiatePurchase_unauthenticatedFree_triggersRequireSignIn() {
        fakeAuthManager.operationalMode = OperationalMode.UNAUTHENTICATED_FREE
        val viewModel = SubscriptionViewModel(subscriptionManager, fakePurchaseService, fakeAuthManager)

        var requireSignInTriggered = false
        viewModel.initiatePurchase(onRequireSignIn = { requireSignInTriggered = true })

        assertTrue(requireSignInTriggered)
        assertEquals(0, fakePurchaseService.initiateCallCount)
    }

    @Test
    fun uiMode_whenUnauthenticatedFree_isUnauthenticatedFree() {
        fakeAuthManager.operationalMode = OperationalMode.UNAUTHENTICATED_FREE
        val viewModel = SubscriptionViewModel(subscriptionManager, fakePurchaseService, fakeAuthManager)
        assertEquals(SubscriptionUiMode.UnauthenticatedFree, viewModel.uiMode.value)
    }

    @Test
    fun validateCoupon_duplicateSubmission_isSuppressed() = runBlocking {
        fakeRepo.couponResultToReturn = Result.success(
            CouponValidationResult(isValid = true, code = "SAVE10")
        )
        val viewModel = SubscriptionViewModel(subscriptionManager, fakePurchaseService, fakeAuthManager)
        viewModel.onCouponCodeChanged("SAVE10")
        viewModel.validateCoupon()
        org.robolectric.shadows.ShadowLooper.idleMainLooper()
        assertEquals(1, fakeRepo.couponValidationCallCount)

        // Attempt second validation with identical already-validated code
        viewModel.validateCoupon()
        org.robolectric.shadows.ShadowLooper.idleMainLooper()
        assertEquals(1, fakeRepo.couponValidationCallCount) // Duplicate call suppressed
    }

    @Test
    fun removeCoupon_resetsCouponInputValidationResultAndCelebration() = runBlocking {
        fakeRepo.couponResultToReturn = Result.success(
            CouponValidationResult(isValid = true, code = "PROMO19")
        )
        val viewModel = SubscriptionViewModel(subscriptionManager, fakePurchaseService, fakeAuthManager)
        viewModel.onCouponCodeChanged("PROMO19")
        viewModel.validateCoupon()
        org.robolectric.shadows.ShadowLooper.idleMainLooper()

        assertTrue(viewModel.couponValidationResult.value!!.isValid)
        assertTrue(viewModel.showCelebration.value)

        viewModel.removeCoupon()
        assertEquals("", viewModel.couponCodeInput.value)
        assertNull(viewModel.couponValidationResult.value)
        assertFalse(viewModel.showCelebration.value)
    }

    @Test
    fun restorePurchases_callsRepositoryAndInvokesCallback() = runBlocking {
        fakeRepo.infoFlow.value = SubscriptionInfo(
            status = com.reeltrak.app.domain.models.SubscriptionStatus.ACTIVE,
            accessState = AccessState.ACTIVE,
            plan = SubscriptionPlan.YEARLY
        )
        val viewModel = SubscriptionViewModel(subscriptionManager, fakePurchaseService, fakeAuthManager)

        var callbackSuccess: Boolean? = null
        var callbackMessage: String? = null
        viewModel.restorePurchases { success, msg ->
            callbackSuccess = success
            callbackMessage = msg
        }
        org.robolectric.shadows.ShadowLooper.idleMainLooper()

        assertEquals(1, fakeRepo.restoreCallCount)
        assertTrue(callbackSuccess == true)
        assertEquals("Purchases restored successfully.", callbackMessage)
    }

    @Test
    fun pricingBreakdown_reflectsPlanAndCouponDiscount() {
        val stdMonthly = SubscriptionInfo(
            plan = SubscriptionPlan.MONTHLY,
            appliedCouponCode = null
        )
        assertEquals(3900L, stdMonthly.effectiveRenewalAmountPaise)

        val promoMonthlyEarly = SubscriptionInfo(
            plan = SubscriptionPlan.MONTHLY,
            appliedCouponCode = "PROMO19",
            renewalCount = 0
        )
        assertEquals(1900L, promoMonthlyEarly.effectiveRenewalAmountPaise)

        val promoMonthlyLater = SubscriptionInfo(
            plan = SubscriptionPlan.MONTHLY,
            appliedCouponCode = "PROMO19",
            renewalCount = 3
        )
        assertEquals(2900L, promoMonthlyLater.effectiveRenewalAmountPaise)

        val stdYearly = SubscriptionInfo(
            plan = SubscriptionPlan.YEARLY,
            appliedCouponCode = null
        )
        assertEquals(34900L, stdYearly.effectiveRenewalAmountPaise)

        val promoYearly = SubscriptionInfo(
            plan = SubscriptionPlan.YEARLY,
            appliedCouponCode = "PROMOYEAR"
        )
        assertEquals(24900L, promoYearly.effectiveRenewalAmountPaise)
    }
}
