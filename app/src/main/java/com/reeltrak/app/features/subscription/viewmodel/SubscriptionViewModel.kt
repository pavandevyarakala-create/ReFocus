package com.reeltrak.app.features.subscription.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.reeltrak.app.data.security.authorization.AppAuthorizationManager
import com.reeltrak.app.data.security.authorization.OperationalMode
import com.reeltrak.app.domain.managers.SubscriptionManager
import com.reeltrak.app.domain.models.AccessState
import com.reeltrak.app.domain.models.SubscriptionInfo
import com.reeltrak.app.domain.models.SubscriptionPlan
import com.reeltrak.app.domain.models.SubscriptionState
import com.reeltrak.app.domain.repository.CouponValidationResult
import com.reeltrak.app.domain.services.CheckoutState
import com.reeltrak.app.domain.services.SubscriptionPurchaseService
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

sealed interface SubscriptionUiMode {
    object Authenticated : SubscriptionUiMode
    object UnauthenticatedFree : SubscriptionUiMode
}

@HiltViewModel
class SubscriptionViewModel @Inject constructor(
    private val subscriptionManager: SubscriptionManager,
    private val purchaseService: SubscriptionPurchaseService,
    private val appAuthorizationManager: AppAuthorizationManager
) : ViewModel() {

    val subscriptionState: StateFlow<SubscriptionState> = subscriptionManager.state
    val subscriptionInfo: StateFlow<SubscriptionInfo> = subscriptionManager.subscriptionInfo
    val accessState: StateFlow<AccessState> = subscriptionManager.accessState
    val checkoutState: StateFlow<CheckoutState> = purchaseService.checkoutState

    private val _selectedPlan = MutableStateFlow<SubscriptionPlan>(SubscriptionPlan.YEARLY)
    val selectedPlan: StateFlow<SubscriptionPlan> = _selectedPlan.asStateFlow()

    private val _couponCodeInput = MutableStateFlow("")
    val couponCodeInput: StateFlow<String> = _couponCodeInput.asStateFlow()

    private val _couponValidationResult = MutableStateFlow<CouponValidationResult?>(null)
    val couponValidationResult: StateFlow<CouponValidationResult?> = _couponValidationResult.asStateFlow()

    private val _isValidatingCoupon = MutableStateFlow(false)
    val isValidatingCoupon: StateFlow<Boolean> = _isValidatingCoupon.asStateFlow()

    private val _isRestoringPurchases = MutableStateFlow(false)
    val isRestoringPurchases: StateFlow<Boolean> = _isRestoringPurchases.asStateFlow()

    private val _showCelebration = MutableStateFlow(false)
    val showCelebration: StateFlow<Boolean> = _showCelebration.asStateFlow()

    private val _actionErrorMessage = MutableStateFlow<String?>(null)
    val actionErrorMessage: StateFlow<String?> = _actionErrorMessage.asStateFlow()

    val uiMode: StateFlow<SubscriptionUiMode> = MutableStateFlow(
        if (appAuthorizationManager.getOperationalMode() == OperationalMode.UNAUTHENTICATED_FREE) {
            SubscriptionUiMode.UnauthenticatedFree
        } else {
            SubscriptionUiMode.Authenticated
        }
    ).asStateFlow()

    init {
        purchaseService.preload()
    }

    fun selectPlan(plan: SubscriptionPlan) {
        _selectedPlan.value = plan
    }

    fun onCouponCodeChanged(input: String) {
        _couponCodeInput.value = input
        if (_couponValidationResult.value != null) {
            _couponValidationResult.value = null
            _showCelebration.value = false
        }
        _actionErrorMessage.value = null
    }

    fun validateCoupon() {
        val code = _couponCodeInput.value.trim().uppercase()
        if (code.isBlank() || _isValidatingCoupon.value) return

        // Prevent duplicate validation if already successfully validated for this code
        if (_couponValidationResult.value?.isValid == true && _couponValidationResult.value?.code == code) {
            return
        }

        if (appAuthorizationManager.getOperationalMode() == OperationalMode.UNAUTHENTICATED_FREE) {
            _actionErrorMessage.value = "Sign in to apply promotional coupons."
            return
        }

        viewModelScope.launch {
            _isValidatingCoupon.value = true
            _actionErrorMessage.value = null
            val result = subscriptionManager.validateCoupon(code)
            _isValidatingCoupon.value = false

            result.onSuccess { res ->
                _couponValidationResult.value = res
                if (res.isValid) {
                    _showCelebration.value = true
                }
            }.onFailure { err ->
                _couponValidationResult.value = CouponValidationResult(
                    isValid = false,
                    code = code,
                    error = err.localizedMessage ?: "Failed to validate coupon"
                )
            }
        }
    }

    fun restorePurchases(onComplete: (Boolean, String?) -> Unit) {
        if (appAuthorizationManager.getOperationalMode() == OperationalMode.UNAUTHENTICATED_FREE) {
            onComplete(false, "Please sign in to restore purchases.")
            return
        }
        if (_isRestoringPurchases.value) return

        viewModelScope.launch {
            _isRestoringPurchases.value = true
            val result = subscriptionManager.restoreSubscription()
            _isRestoringPurchases.value = false
            result.fold(
                onSuccess = { info ->
                    val isRestored = info.isUnlocked
                    val msg = if (isRestored) "Purchases restored successfully." else "No active subscription found to restore."
                    onComplete(isRestored, msg)
                },
                onFailure = { error ->
                    onComplete(false, error.message ?: "Failed to restore purchases.")
                }
            )
        }
    }

    fun refreshSubscription() {
        if (appAuthorizationManager.getOperationalMode() == OperationalMode.UNAUTHENTICATED_FREE) return
        viewModelScope.launch {
            subscriptionManager.refreshSubscription(forceServer = true)
        }
    }

    fun removeCoupon() {
        _couponCodeInput.value = ""
        _couponValidationResult.value = null
        _showCelebration.value = false
    }

    fun dismissCelebration() {
        _showCelebration.value = false
    }

    fun clearActionError() {
        _actionErrorMessage.value = null
    }

    fun initiatePurchase(onRequireSignIn: () -> Unit) {
        if (appAuthorizationManager.getOperationalMode() == OperationalMode.UNAUTHENTICATED_FREE) {
            onRequireSignIn()
            return
        }

        val plan = _selectedPlan.value
        val validCoupon = _couponValidationResult.value?.takeIf { it.isValid }?.code
        viewModelScope.launch {
            try {
                purchaseService.initiatePurchase(plan, validCoupon)
            } catch (e: Exception) {
                _actionErrorMessage.value = e.localizedMessage ?: "Failed to start checkout"
            }
        }
    }

    fun cancelSubscription(onComplete: (Boolean, String?) -> Unit) {
        viewModelScope.launch {
            val result = subscriptionManager.cancelSubscription()
            result.onSuccess {
                onComplete(true, "Subscription will cancel at end of billing period.")
            }.onFailure { err ->
                onComplete(false, err.localizedMessage ?: "Failed to cancel subscription.")
            }
        }
    }

    fun resetCheckout() {
        purchaseService.resetCheckoutState()
    }
}
