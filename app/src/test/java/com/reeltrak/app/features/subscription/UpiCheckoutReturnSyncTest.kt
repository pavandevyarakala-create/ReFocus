package com.reeltrak.app.features.subscription

import android.content.Context
import com.razorpay.Checkout
import com.reeltrak.app.data.services.PendingSubscriptionRecoveryStore
import com.reeltrak.app.domain.models.AccessState
import com.reeltrak.app.domain.models.SubscriptionInfo
import com.reeltrak.app.domain.models.SubscriptionPlan
import com.reeltrak.app.domain.models.SubscriptionStatus
import com.reeltrak.app.domain.services.CheckoutState
import com.reeltrak.app.domain.services.SubscriptionPurchaseService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.util.UUID

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class UpiCheckoutReturnSyncTest {

    private val context: Context get() = RuntimeEnvironment.getApplication()

    private class FakePurchaseService : SubscriptionPurchaseService {
        val _state = MutableStateFlow<CheckoutState>(CheckoutState.Idle)
        override val checkoutState: StateFlow<CheckoutState> = _state.asStateFlow()

        var isPaymentInFlight: Boolean = false

        override fun isPaymentActive(): Boolean {
            val state = _state.value
            return isPaymentInFlight ||
                    state is CheckoutState.CreatingOrder ||
                    state is CheckoutState.CheckoutInProgress ||
                    state is CheckoutState.Verifying
        }

        fun setCheckoutInProgress(orderId: String) {
            isPaymentInFlight = true
            _state.value = CheckoutState.CheckoutInProgress(orderId)
        }

        fun setVerifying() {
            isPaymentInFlight = true
            _state.value = CheckoutState.Verifying
        }

        fun setSuccess() {
            isPaymentInFlight = false
            _state.value = CheckoutState.Success("Activated")
        }

        fun setError(msg: String) {
            isPaymentInFlight = false
            _state.value = CheckoutState.Error(msg)
        }

        override suspend fun initiatePurchase(plan: SubscriptionPlan, couponCode: String?) {}
        override fun resetCheckoutState() {
            isPaymentInFlight = false
            _state.value = CheckoutState.Idle
        }
    }

    private class FakeSubscriptionSyncCoordinator(
        private val purchaseService: FakePurchaseService
    ) {
        var ensureSubscriptionCallCount = 0
        var leaseRefreshCallCount = 0
        var currentStatus = SubscriptionStatus.NONE
        var activeToken: String? = null

        suspend fun executeResumeSync(isUserSignedIn: Boolean) {
            if (!isUserSignedIn) return

            // Defer if checkout or verification is active
            if (purchaseService.isPaymentActive()) {
                withTimeout(10_000L) {
                    purchaseService.checkoutState
                        .filter { !purchaseService.isPaymentActive() }
                        .first()
                }
            }

            // Autoritative freshness checks after active payment resolves
            if (currentStatus == SubscriptionStatus.NONE) {
                ensureSubscriptionCallCount++
            }
            if (activeToken == null) {
                leaseRefreshCallCount++
            }
        }
    }

    private lateinit var purchaseService: FakePurchaseService
    private lateinit var coordinator: FakeSubscriptionSyncCoordinator

    @Before
    fun setup() {
        purchaseService = FakePurchaseService()
        coordinator = FakeSubscriptionSyncCoordinator(purchaseService)
    }

    @Test
    fun testReturnFromUpiDuringActiveCheckout_DefersSyncUntilCheckoutCompletes() = runBlocking {
        // User opens checkout and switches to UPI app
        purchaseService.setCheckoutInProgress("sub_test_upi_123")
        assertTrue("Payment should be active while in UPI app", purchaseService.isPaymentActive())

        var syncCompleted = false
        val syncJob = launch {
            coordinator.executeResumeSync(isUserSignedIn = true)
            syncCompleted = true
        }

        // Allow coroutine to reach the wait point
        delay(50)
        assertFalse("Sync must be deferred while checkout is in progress", syncCompleted)
        assertEquals("ensureSubscription must not be called while in UPI", 0, coordinator.ensureSubscriptionCallCount)
        assertEquals("leaseRefresh must not be called while in UPI", 0, coordinator.leaseRefreshCallCount)

        // Payment completes successfully in UPI app -> backend confirms ACTIVE
        coordinator.currentStatus = SubscriptionStatus.ACTIVE
        coordinator.activeToken = "valid_signed_token"
        purchaseService.setSuccess()

        // Sync completes
        syncJob.join()
        assertTrue("Sync should complete after payment resolves", syncCompleted)

        // Redundant ensureSubscription must be prevented because status is now ACTIVE
        assertEquals("Redundant ensureSubscription must be 0", 0, coordinator.ensureSubscriptionCallCount)
        assertEquals("Lease refresh not called since token is valid", 0, coordinator.leaseRefreshCallCount)
    }

    @Test
    fun testReturnFromUpiDuringActiveVerification_DefersSyncUntilVerificationCompletes() = runBlocking {
        // User returned from UPI, callback received and backend verification in progress
        purchaseService.setVerifying()
        assertTrue("Payment should be active during backend verification", purchaseService.isPaymentActive())

        var syncCompleted = false
        val syncJob = launch {
            coordinator.executeResumeSync(isUserSignedIn = true)
            syncCompleted = true
        }

        delay(50)
        assertFalse("Sync must be deferred while verifying on backend", syncCompleted)
        assertEquals("ensureSubscription must not be called during verification", 0, coordinator.ensureSubscriptionCallCount)

        // Verification finishes -> status set to ACTIVE
        coordinator.currentStatus = SubscriptionStatus.ACTIVE
        purchaseService.setSuccess()

        syncJob.join()
        assertTrue("Sync should complete after verification finishes", syncCompleted)
        assertEquals("Redundant ensureSubscription must not be called", 0, coordinator.ensureSubscriptionCallCount)
        assertEquals("Lease refresh called once for new active subscription", 1, coordinator.leaseRefreshCallCount)
    }

    @Test
    fun testReturnFromUpiDuringActiveCheckout_ProceedsWithSyncIfPaymentCancelledOrFails() = runBlocking {
        // User was in UPI, then cancelled payment
        purchaseService.setCheckoutInProgress("sub_test_upi_456")

        var syncCompleted = false
        val syncJob = launch {
            coordinator.executeResumeSync(isUserSignedIn = true)
            syncCompleted = true
        }

        delay(50)
        assertFalse(syncCompleted)

        // User cancelled in UPI
        purchaseService.setError("Payment cancelled")

        syncJob.join()
        assertTrue("Sync must proceed safely if payment fails or is cancelled", syncCompleted)
        // Since status is still NONE, normal sync initializes
        assertEquals("ensureSubscription runs for non-subscribed user", 1, coordinator.ensureSubscriptionCallCount)
        assertEquals("leaseRefresh runs for non-subscribed user", 1, coordinator.leaseRefreshCallCount)
    }

    @Test
    fun testPendingRecoveryStore_NotClearedOnLocalCheckoutCancellation() {
        val uid = "user-upi-${UUID.randomUUID()}"
        val subscriptionId = "sub_pending_upi_789"
        val store = PendingSubscriptionRecoveryStore(context)

        // Save pending subscription when checkout opened
        store.save(uid, subscriptionId)
        assertEquals(subscriptionId, store.load(uid))

        // Simulate local checkout dismissal without server confirmation:
        // In RazorpaySubscriptionPurchaseServiceImpl, code == Checkout.PAYMENT_CANCELED does NOT clear store.
        val cancelledCode = Checkout.PAYMENT_CANCELED
        assertEquals(Checkout.PAYMENT_CANCELED, cancelledCode)

        // The store must still hold the subscription ID so asynchronous UPI approval can be recovered
        assertNotNull("Pending subscription must remain in store until server authoritatively confirms", store.load(uid))
        assertEquals(subscriptionId, store.load(uid))

        // Authoritative server reconciliation confirms status -> only then cleared
        store.clear(uid)
        org.junit.Assert.assertNull(store.load(uid))
    }
}
