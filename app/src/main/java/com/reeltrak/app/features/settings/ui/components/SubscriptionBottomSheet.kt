package com.reeltrak.app.features.settings.ui.components

import androidx.compose.animation.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.reeltrak.app.core.ui.components.formatEpochDate
import com.reeltrak.app.core.ui.components.formatRemainingDurationText
import com.reeltrak.app.core.ui.theme.ReFocusBrandTheme
import com.reeltrak.app.core.ui.theme.ReFocusFloatingPillButton
import com.reeltrak.app.core.ui.theme.ReFocusTheme
import com.reeltrak.app.core.ui.theme.SoraFontFamily
import com.reeltrak.app.core.ui.theme.specularBorder
import com.reeltrak.app.core.ui.theme.tactilePress
import com.reeltrak.app.domain.models.AccessState
import com.reeltrak.app.domain.models.SubscriptionInfo
import com.reeltrak.app.domain.models.SubscriptionPlan
import com.reeltrak.app.domain.models.SubscriptionState
import com.reeltrak.app.domain.models.SubscriptionStatus
import com.reeltrak.app.domain.models.ThemeMode
import com.reeltrak.app.domain.repository.CouponValidationResult
import com.reeltrak.app.domain.services.CheckoutState
import kotlinx.coroutines.delay

/**
 * Ticks Premium Subscription Screen — Minimal, Clean & Native Android Paywall.
 *
 * Essential Subscription Experience:
 * - Header: Ticks Premium + Focus, without distraction.
 * - Trial Status: Compact single-row countdown.
 * - Membership Benefits: Clean list of 4 core capabilities without decorative illustrations.
 * - Pricing: Obvious hierarchy — Standard ₹39/month, or Promotional ₹19/month for 3 months with coupon.
 * - Coupon: Compact single-line code input and apply action.
 * - Primary CTA: Prominent, perfectly centered Subscribe button.
 * - Billing Disclosure: Clear, unobtrusive statement shown once.
 * - Reassurance: Simple cancellation and Razorpay security footer.
 *
 * Theme Integration:
 * - Automatically resolves and adapts to System, Light, and Dark modes.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SubscriptionBottomSheet(
    subscriptionState: SubscriptionState,
    checkoutState: CheckoutState,
    isRefreshing: Boolean,
    remainingDurationMs: Long = 0L,
    isCancelling: Boolean = false,
    couponCode: String = "",
    couponValidationResult: CouponValidationResult? = null,
    isValidatingCoupon: Boolean = false,
    onCouponCodeChange: (String) -> Unit = {},
    onApplyCoupon: (String) -> Unit = {},
    onRemoveCoupon: () -> Unit = {},
    onSubscribeClick: (SubscriptionPlan) -> Unit,
    onRefreshClick: () -> Unit,
    onCancelSubscriptionClick: () -> Unit = {},
    onRestorePurchasesClick: () -> Unit = {},
    onResetCheckout: () -> Unit = {},
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    // Smooth dismiss only after checkout successfully completes and is verified
    LaunchedEffect(checkoutState) {
        if (checkoutState is CheckoutState.Success) {
            delay(1200L)
            onDismiss()
        }
    }

    val isSystemDark = isSystemInDarkTheme()
    val isDark = when (themeMode) {
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
        ThemeMode.SYSTEM -> isSystemDark
    }

    ReFocusBrandTheme(darkTheme = isDark) {
        val colors = ReFocusTheme.colors

        ModalBottomSheet(
            onDismissRequest = {
                onResetCheckout()
                onDismiss()
            },
            sheetState = sheetState,
            containerColor = colors.canvas,
            dragHandle = { BottomSheetDefaults.DragHandle() },
            shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 24.dp, vertical = 6.dp)
                    .navigationBarsPadding()
            ) {
                when (subscriptionState) {
                    is SubscriptionState.Loading -> {
                        MinimalLoadingState()
                    }
                    is SubscriptionState.Error -> {
                        MinimalErrorBanner(
                            message = subscriptionState.message,
                            onRetry = onRefreshClick,
                            isRefreshing = isRefreshing
                        )
                        Spacer(modifier = Modifier.height(16.dp))
                        MinimalSubscriptionContent(
                            info = subscriptionState.fallbackInfo,
                            checkoutState = checkoutState,
                            isRefreshing = isRefreshing,
                            isCancelling = isCancelling,
                            remainingDurationMs = remainingDurationMs,
                            couponCode = couponCode,
                            couponValidationResult = couponValidationResult,
                            isValidatingCoupon = isValidatingCoupon,
                            onCouponCodeChange = onCouponCodeChange,
                            onApplyCoupon = onApplyCoupon,
                            onRemoveCoupon = onRemoveCoupon,
                            onSubscribeClick = onSubscribeClick,
                            onRefreshClick = onRefreshClick,
                            onCancelSubscriptionClick = onCancelSubscriptionClick,
                            onRestorePurchasesClick = onRestorePurchasesClick,
                            onResetCheckout = onResetCheckout
                        )
                    }
                    is SubscriptionState.Success -> {
                        MinimalSubscriptionContent(
                            info = subscriptionState.info,
                            checkoutState = checkoutState,
                            isRefreshing = isRefreshing,
                            isCancelling = isCancelling,
                            remainingDurationMs = remainingDurationMs,
                            couponCode = couponCode,
                            couponValidationResult = couponValidationResult,
                            isValidatingCoupon = isValidatingCoupon,
                            onCouponCodeChange = onCouponCodeChange,
                            onApplyCoupon = onApplyCoupon,
                            onRemoveCoupon = onRemoveCoupon,
                            onSubscribeClick = onSubscribeClick,
                            onRefreshClick = onRefreshClick,
                            onCancelSubscriptionClick = onCancelSubscriptionClick,
                            onRestorePurchasesClick = onRestorePurchasesClick,
                            onResetCheckout = onResetCheckout
                        )
                    }
                }

                Spacer(modifier = Modifier.height(20.dp))
            }

            if (checkoutState is CheckoutState.Success) {
                com.reeltrak.app.features.subscription.ui.TicksPremiumCelebrationOverlay(
                    modifier = Modifier.fillMaxSize(),
                    onDismiss = {
                        onResetCheckout()
                        onDismiss()
                    }
                )
            }
        }
    }
}

@Composable
private fun MinimalSubscriptionContent(
    info: SubscriptionInfo,
    checkoutState: CheckoutState,
    isRefreshing: Boolean,
    isCancelling: Boolean,
    remainingDurationMs: Long,
    couponCode: String = "",
    couponValidationResult: CouponValidationResult? = null,
    isValidatingCoupon: Boolean = false,
    onCouponCodeChange: (String) -> Unit = {},
    onApplyCoupon: (String) -> Unit = {},
    onRemoveCoupon: () -> Unit = {},
    onSubscribeClick: (SubscriptionPlan) -> Unit,
    onRefreshClick: () -> Unit,
    onCancelSubscriptionClick: () -> Unit,
    onRestorePurchasesClick: () -> Unit = {},
    onResetCheckout: () -> Unit
) {
    val colors = ReFocusTheme.colors
    var showCancelDialog by remember { mutableStateOf(false) }
    var selectedPlan by remember { mutableStateOf(SubscriptionPlan.MONTHLY) }

    val isTrial = info.accessState == AccessState.TRIAL || info.status == SubscriptionStatus.TRIAL
    val isActivePremium = info.isPremium && !isTrial
    val isExpired = !info.isUnlocked && (info.status == SubscriptionStatus.EXPIRED || info.status == SubscriptionStatus.HALTED || info.status == SubscriptionStatus.CANCELLED)

    val formattedEndDate = remember(info.currentPeriodEnd, info.trialEnd) {
        if (isTrial) {
            formatEpochDate(info.trialEnd)
        } else {
            formatEpochDate(info.currentPeriodEnd) ?: formatEpochDate(info.trialEnd)
        }
    }

    LaunchedEffect(info.cancelAtPeriodEnd) {
        if (info.cancelAtPeriodEnd) {
            showCancelDialog = false
        }
    }

    if (showCancelDialog) {
        CancelAutopayModal(
            endDateText = formattedEndDate,
            isCancelling = isCancelling,
            onConfirm = {
                onCancelSubscriptionClick()
            },
            onDismiss = { showCancelDialog = false }
        )
    }

    // 1. HEADER
    MinimalHeader(isActivePremium = isActivePremium)

    Spacer(modifier = Modifier.height(16.dp))

    // 2. TECHNICAL ALERT (if mandate is pending or payment halted)
    if (info.status == SubscriptionStatus.PENDING) {
        TechnicalAlertBlock(
            label = "MANDATE PENDING",
            message = "Your recurring mandate is being processed. Full access remains active.",
            isError = false
        )
        Spacer(modifier = Modifier.height(12.dp))
    } else if (info.status == SubscriptionStatus.HALTED) {
        TechnicalAlertBlock(
            label = "PAYMENT HALTED",
            message = "Monthly renewal was unsuccessful. Update payment method via UPI/card to resume full access.",
            isError = true
        )
        Spacer(modifier = Modifier.height(12.dp))
    }

    // 3. CHECKOUT STATUS MODULE (for active subscribers or pending/success notifications)
    if (isActivePremium || checkoutState is CheckoutState.MandatePending || checkoutState is CheckoutState.Success) {
        CheckoutStatusModule(
            checkoutState = checkoutState,
            onReset = onResetCheckout
        )
    }

    // 4. MAIN FLOW: ACTIVE vs SALES
    if (isActivePremium) {
        MinimalActiveMembershipModule(
            info = info,
            formattedEndDate = formattedEndDate,
            isRefreshing = isRefreshing,
            onRefreshClick = onRefreshClick,
            onRestoreClick = onRestorePurchasesClick,
            onCancelClick = { showCancelDialog = true },
            onRenewClick = { onSubscribeClick(SubscriptionPlan.MONTHLY) }
        )
    } else {
        MinimalSalesModule(
            isTrial = isTrial,
            isExpired = isExpired,
            isTrialEligible = info.isTrialEligible,
            remainingDurationMs = remainingDurationMs,
            checkoutState = checkoutState,
            selectedPlan = selectedPlan,
            onSelectPlan = { selectedPlan = it },
            couponCode = couponCode,
            couponValidationResult = couponValidationResult,
            isValidatingCoupon = isValidatingCoupon,
            onCouponCodeChange = onCouponCodeChange,
            onApplyCoupon = onApplyCoupon,
            onRemoveCoupon = onRemoveCoupon,
            onUpgradeClick = { onSubscribeClick(selectedPlan) },
            onRestorePurchasesClick = onRestorePurchasesClick
        )
    }

    Spacer(modifier = Modifier.height(20.dp))

    // 5. FOOTER
    Text(
        text = "Cancel anytime in Settings • Secure Razorpay checkout",
        style = TextStyle(
            fontFamily = SoraFontFamily,
            fontWeight = FontWeight.Normal,
            fontSize = 11.sp,
            color = colors.inkMuted
        ),
        textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth()
    )
}

/**
 * 1. Minimal Header:
 * Clean, centered Ticks Premium identity.
 */
@Composable
private fun MinimalHeader(isActivePremium: Boolean) {
    val colors = ReFocusTheme.colors

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = if (isActivePremium) "Ticks Premium Membership" else "Ticks Premium",
            style = TextStyle(
                fontFamily = SoraFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 24.sp,
                color = colors.inkPrimary
            ),
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = "Focus, without distraction.",
            style = TextStyle(
                fontFamily = SoraFontFamily,
                fontWeight = FontWeight.Normal,
                fontSize = 13.sp,
                color = colors.inkSecondary
            ),
            textAlign = TextAlign.Center
        )
    }
}

/**
 * 2. Sales & Upgrade Experience:
 * Compact Trial Banner -> 4 Benefits -> Clear Pricing -> Coupon -> Dynamic Breakdown -> CTA -> Single Billing Disclosure.
 */
@Composable
private fun MinimalSalesModule(
    isTrial: Boolean,
    isExpired: Boolean,
    isTrialEligible: Boolean = false,
    remainingDurationMs: Long,
    checkoutState: CheckoutState,
    selectedPlan: SubscriptionPlan = SubscriptionPlan.MONTHLY,
    onSelectPlan: (SubscriptionPlan) -> Unit = {},
    couponCode: String = "",
    couponValidationResult: CouponValidationResult? = null,
    isValidatingCoupon: Boolean = false,
    onCouponCodeChange: (String) -> Unit = {},
    onApplyCoupon: (String) -> Unit = {},
    onRemoveCoupon: () -> Unit = {},
    onUpgradeClick: () -> Unit,
    onRestorePurchasesClick: () -> Unit = {}
) {
    val colors = ReFocusTheme.colors
    val isCouponValid = couponValidationResult?.isValid == true

    Column(modifier = Modifier.fillMaxWidth()) {
        // A. COMPACT TRIAL / EXPIRY STATUS
        if (isTrial || isExpired) {
            CompactTrialStatus(
                remainingDurationMs = remainingDurationMs,
                isExpired = isExpired,
                isTrialEligible = isTrialEligible
            )
            Spacer(modifier = Modifier.height(18.dp))
        }

        // B. MEMBERSHIP BENEFITS: 4 Concise Features in a Simple Consistent List
        MinimalBenefitsList()

        Spacer(modifier = Modifier.height(18.dp))

        // C. PRICING: Clear, obvious hierarchy (Monthly & Yearly billing options)
        MinimalPricingRow(
            selectedPlan = selectedPlan,
            onSelectPlan = onSelectPlan,
            isCouponValid = isCouponValid,
            isTrialEligible = isTrialEligible
        )

        Spacer(modifier = Modifier.height(14.dp))

        // D. COMPACT COUPON INPUT
        MinimalCouponSection(
            couponCode = couponCode,
            couponValidationResult = couponValidationResult,
            isValidatingCoupon = isValidatingCoupon,
            selectedPlan = selectedPlan,
            onCouponCodeChange = onCouponCodeChange,
            onApplyCoupon = onApplyCoupon,
            onRemoveCoupon = onRemoveCoupon
        )

        Spacer(modifier = Modifier.height(14.dp))

        // Dynamic Payment Breakdown
        MinimalPaymentBreakdownCard(
            selectedPlan = selectedPlan,
            isCouponValid = isCouponValid,
            isTrialEligible = isTrialEligible
        )

        Spacer(modifier = Modifier.height(12.dp))

        // Inline Checkout Error Banner (if error occurred during checkout)
        if (checkoutState is CheckoutState.Error) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 12.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(colors.destructiveSubtle)
                    .padding(horizontal = 12.dp, vertical = 8.dp)
            ) {
                Text(
                    text = checkoutState.message,
                    style = TextStyle(
                        fontFamily = SoraFontFamily,
                        fontSize = 11.5.sp,
                        color = colors.destructive
                    )
                )
            }
        }

        // E. PROMINENT PRIMARY CTA
        val isProcessing = checkoutState is CheckoutState.CreatingOrder ||
                checkoutState is CheckoutState.CheckoutInProgress ||
                checkoutState is CheckoutState.Verifying

        val ctaText = when (checkoutState) {
            is CheckoutState.Success -> "Membership Activated"
            is CheckoutState.MandatePending -> "Mandate Authorized"
            is CheckoutState.Error -> "Retry Checkout"
            else -> if (isTrialEligible) {
                "Pay ₹2 for 7-Day Access"
            } else {
                if (selectedPlan == SubscriptionPlan.YEARLY) {
                    if (isCouponValid) "Subscribe Yearly — ₹249" else "Subscribe Yearly — ₹349"
                } else {
                    if (isCouponValid) "Subscribe Monthly — ₹19" else "Subscribe Monthly — ₹39"
                }
            }
        }

        val ctaLoadingText = when (checkoutState) {
            is CheckoutState.CreatingOrder -> "Creating order..."
            is CheckoutState.CheckoutInProgress -> "Opening payment..."
            is CheckoutState.Verifying -> "Verifying..."
            else -> "Processing..."
        }

        MinimalSubscriptionCta(
            text = ctaText,
            onClick = onUpgradeClick,
            isLoading = isProcessing,
            loadingText = ctaLoadingText,
            enabled = !isProcessing
        )

        Spacer(modifier = Modifier.height(10.dp))

        // F. ESSENTIAL BILLING DISCLOSURE (Shown once, readable & unobtrusive)
        val billingDisclosure = when {
            isTrialEligible -> {
                if (selectedPlan == SubscriptionPlan.YEARLY) {
                    if (isCouponValid) {
                        "Pay ₹2 today for 7 days introductory access. Renews at ₹249/year indefinitely through UPI AutoPay. Cancel anytime in Settings."
                    } else {
                        "Pay ₹2 today for 7 days introductory access. Renews at ₹349/year through UPI AutoPay. Cancel anytime in Settings."
                    }
                } else {
                    if (isCouponValid) {
                        "Pay ₹2 today for 7 days introductory access. Renews at ₹19/month for first 3 cycles, then ₹29/month through UPI AutoPay. Cancel anytime in Settings."
                    } else {
                        "Pay ₹2 today for 7 days introductory access. Renews at ₹39/month through UPI AutoPay. Cancel anytime in Settings."
                    }
                }
            }
            else -> {
                if (selectedPlan == SubscriptionPlan.YEARLY) {
                    if (isCouponValid) {
                        "Billed at ₹249 today for 1 year access, then ₹249/year indefinitely through AutoPay. Cancel anytime in Settings."
                    } else {
                        "Billed at ₹349 today for 1 year access, then ₹349/year through AutoPay. Cancel anytime in Settings."
                    }
                } else {
                    if (isCouponValid) {
                        "Billed at ₹19 today for 1 month access, then ₹19/mo for next 2 cycles and ₹29/mo thereafter through AutoPay. Cancel anytime in Settings."
                    } else {
                        "Billed at ₹39 today for 1 month access, then ₹39/month through AutoPay. Cancel anytime in Settings."
                    }
                }
            }
        }

        Text(
            text = billingDisclosure,
            style = TextStyle(
                fontFamily = SoraFontFamily,
                fontWeight = FontWeight.Normal,
                fontSize = 11.sp,
                color = colors.inkMuted,
                lineHeight = 15.sp
            ),
            textAlign = TextAlign.Center,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp)
        )

        Spacer(modifier = Modifier.height(6.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Center
        ) {
            TextButton(
                onClick = onRestorePurchasesClick,
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
            ) {
                Text(
                    text = "Already purchased? Restore purchases",
                    style = TextStyle(
                        fontFamily = SoraFontFamily,
                        fontSize = 11.sp,
                        color = colors.inkSecondary
                    )
                )
            }
        }
    }
}

/**
 * Dynamic Breakdown Card for MinimalSalesModule
 */
@Composable
private fun MinimalPaymentBreakdownCard(
    selectedPlan: SubscriptionPlan,
    isCouponValid: Boolean,
    isTrialEligible: Boolean
) {
    val colors = ReFocusTheme.colors
    val todayChargeText = if (isTrialEligible) {
        "₹2 (7-day intro access)"
    } else {
        if (selectedPlan == SubscriptionPlan.YEARLY) {
            if (isCouponValid) "₹249 (1-Year Access)" else "₹349 (1-Year Access)"
        } else {
            if (isCouponValid) "₹19 (First Cycle)" else "₹39 (1-Month Access)"
        }
    }

    val recurringLabel = if (isTrialEligible) "Recurring after 7 days" else "Next renewal"
    val recurringText = if (selectedPlan == SubscriptionPlan.YEARLY) {
        if (isCouponValid) "₹249/year indefinitely" else "₹349/year"
    } else {
        if (isCouponValid) {
            if (isTrialEligible) "₹19/mo (first 3 cycles), then ₹29/mo" else "₹19/mo (next 2 cycles), then ₹29/mo"
        } else "₹39/month"
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(colors.surfaceElevated)
            .border(BorderStroke(1.dp, colors.lineHairline), RoundedCornerShape(10.dp))
            .padding(12.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Immediate charge today",
                    style = TextStyle(
                        fontFamily = SoraFontFamily,
                        fontSize = 11.5.sp,
                        color = colors.inkSecondary
                    )
                )
                Text(
                    text = todayChargeText,
                    style = TextStyle(
                        fontFamily = SoraFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.5.sp,
                        color = if (colors.isDark) colors.accentLime else colors.accentLimeDark
                    )
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = recurringLabel,
                    style = TextStyle(
                        fontFamily = SoraFontFamily,
                        fontSize = 11.5.sp,
                        color = colors.inkSecondary
                    )
                )
                Text(
                    text = recurringText,
                    style = TextStyle(
                        fontFamily = SoraFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 12.sp,
                        color = colors.inkPrimary
                    )
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Billing method",
                    style = TextStyle(
                        fontFamily = SoraFontFamily,
                        fontSize = 11.sp,
                        color = colors.inkMuted
                    )
                )
                Text(
                    text = "AutoPay (UPI / Card)",
                    style = TextStyle(
                        fontFamily = SoraFontFamily,
                        fontSize = 11.sp,
                        color = colors.inkMuted
                    )
                )
            }
        }
    }
}

/**
 * Compact Trial Countdown or Expiry Notice.
 */
@Composable
private fun CompactTrialStatus(
    remainingDurationMs: Long,
    isExpired: Boolean,
    isTrialEligible: Boolean = false
) {
    val colors = ReFocusTheme.colors
    val durationText = if (remainingDurationMs > 0L) {
        formatRemainingDurationText(remainingDurationMs)
    } else "Trial ending"

    val bg = if (isExpired) colors.destructiveSubtle else colors.accentLimeSubtle
    val textColor = if (isExpired) colors.destructive else colors.inkPrimary

    val statusText = when {
        isExpired && !isTrialEligible -> "Subscription required to continue."
        isExpired -> "Trial expired. Subscribe to continue."
        else -> "$durationText remaining in your trial."
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(bg)
            .padding(horizontal = 12.dp, vertical = 8.dp)
    ) {
        Text(
            text = statusText,
            style = TextStyle(
                fontFamily = SoraFontFamily,
                fontWeight = FontWeight.Medium,
                fontSize = 12.sp,
                color = textColor
            ),
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

/**
 * Three concise, useful feature descriptions for Ticks Premium.
 */
@Composable
private fun MinimalBenefitsList() {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        BenefitRow(
            name = "Custom Daily Limits",
            description = "Personal reel limits with calm threshold alerts"
        )
        BenefitRow(
            name = "Strict Mode",
            description = "Enforce limits until midnight to avoid bypass"
        )
        BenefitRow(
            name = "Analytics & Backup",
            description = "Long-term trends and encrypted cloud sync"
        )
    }
}

@Composable
private fun BenefitRow(name: String, description: String) {
    val colors = ReFocusTheme.colors
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = Icons.Outlined.Check,
            contentDescription = null,
            tint = if (colors.isDark) colors.accentLime else colors.accentLimeDark,
            modifier = Modifier.size(15.dp)
        )
        Spacer(modifier = Modifier.width(10.dp))
        Text(
            text = name,
            style = TextStyle(
                fontFamily = SoraFontFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 13.sp,
                color = colors.inkPrimary
            )
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = "—",
            style = TextStyle(
                fontFamily = SoraFontFamily,
                fontWeight = FontWeight.Normal,
                fontSize = 12.sp,
                color = colors.inkMuted
            )
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = description,
            style = TextStyle(
                fontFamily = SoraFontFamily,
                fontWeight = FontWeight.Normal,
                fontSize = 12.sp,
                color = colors.inkSecondary
            )
        )
    }
}

/**
 * Clear Pricing Card with Monthly & Yearly options:
 * - Standard ₹39/month, or Promotional ₹19/month for 3 months (then ₹29/mo) with coupon.
 * - Standard ₹349/year, or Promotional ₹249/year indefinitely with coupon.
 */
@Composable
private fun MinimalPricingRow(
    selectedPlan: SubscriptionPlan,
    onSelectPlan: (SubscriptionPlan) -> Unit,
    isCouponValid: Boolean,
    isTrialEligible: Boolean = false
) {
    val colors = ReFocusTheme.colors

    val yearlySubtitle = if (isTrialEligible) {
        if (isCouponValid) "₹2 for 7 days, then ₹249/yr • AutoPay" else "₹2 for 7 days, then ₹349/year (~₹29/mo)"
    } else {
        if (isCouponValid) "₹249/yr indefinitely • AutoPay" else "₹349/year billed annually (~₹29/mo)"
    }

    val monthlySubtitle = if (isTrialEligible) {
        if (isCouponValid) "₹2 for 7 days, then ₹19/mo (3 cycles)" else "₹2 for 7 days, then ₹39/month"
    } else {
        if (isCouponValid) "₹19/mo for 3 mos, then ₹29/mo" else "₹39/month recurring AutoPay"
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // 1. YEARLY PLAN CARD (Best Value / Promo)
        val isYearly = selectedPlan == SubscriptionPlan.YEARLY
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(if (isYearly) colors.surfaceElevated else colors.canvas)
                .border(
                    BorderStroke(
                        if (isYearly) 1.5.dp else 1.dp,
                        if (isYearly) (if (colors.isDark) colors.accentLime else colors.accentLimeDark) else colors.lineHairline
                    ),
                    RoundedCornerShape(12.dp)
                )
                .clickable { onSelectPlan(SubscriptionPlan.YEARLY) }
                .padding(horizontal = 14.dp, vertical = 12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    RadioButton(
                        selected = isYearly,
                        onClick = { onSelectPlan(SubscriptionPlan.YEARLY) },
                        colors = RadioButtonDefaults.colors(
                            selectedColor = if (colors.isDark) colors.accentLime else colors.accentLimeDark,
                            unselectedColor = colors.inkMuted
                        )
                    )
                    Column {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = "Yearly Access",
                                style = TextStyle(fontFamily = SoraFontFamily, fontWeight = FontWeight.Bold, fontSize = 14.sp, color = colors.inkPrimary)
                            )
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(colors.accentLimeSubtle)
                                    .padding(horizontal = 5.dp, vertical = 2.dp)
                            ) {
                                Text(
                                    text = if (isCouponValid) "PROMO APPLIED" else "BEST VALUE",
                                    style = TextStyle(fontFamily = SoraFontFamily, fontWeight = FontWeight.Bold, fontSize = 9.sp, color = if (colors.isDark) colors.accentLime else colors.accentLimeDark)
                                )
                            }
                        }
                        Text(
                            text = yearlySubtitle,
                            style = TextStyle(fontFamily = SoraFontFamily, fontWeight = FontWeight.Normal, fontSize = 11.5.sp, color = colors.inkSecondary)
                        )
                    }
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = if (isCouponValid) "₹249" else "₹349",
                        style = TextStyle(fontFamily = SoraFontFamily, fontWeight = FontWeight.Bold, fontSize = 18.sp, color = colors.inkPrimary)
                    )
                    Text(
                        text = "/ year",
                        style = TextStyle(fontFamily = SoraFontFamily, fontWeight = FontWeight.Normal, fontSize = 10.5.sp, color = colors.inkMuted)
                    )
                }
            }
        }

        // 2. MONTHLY PLAN CARD
        val isMonthly = selectedPlan == SubscriptionPlan.MONTHLY
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(if (isMonthly) colors.surfaceElevated else colors.canvas)
                .border(
                    BorderStroke(
                        if (isMonthly) 1.5.dp else 1.dp,
                        if (isMonthly) (if (colors.isDark) colors.accentLime else colors.accentLimeDark) else colors.lineHairline
                    ),
                    RoundedCornerShape(12.dp)
                )
                .clickable { onSelectPlan(SubscriptionPlan.MONTHLY) }
                .padding(horizontal = 14.dp, vertical = 12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    RadioButton(
                        selected = isMonthly,
                        onClick = { onSelectPlan(SubscriptionPlan.MONTHLY) },
                        colors = RadioButtonDefaults.colors(
                            selectedColor = if (colors.isDark) colors.accentLime else colors.accentLimeDark,
                            unselectedColor = colors.inkMuted
                        )
                    )
                    Column {
                        Text(
                            text = "Monthly Plan",
                            style = TextStyle(fontFamily = SoraFontFamily, fontWeight = FontWeight.Bold, fontSize = 14.sp, color = colors.inkPrimary)
                        )
                        Text(
                            text = monthlySubtitle,
                            style = TextStyle(fontFamily = SoraFontFamily, fontWeight = FontWeight.Normal, fontSize = 11.5.sp, color = colors.inkSecondary)
                        )
                    }
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = if (isCouponValid) "₹19" else "₹39",
                        style = TextStyle(fontFamily = SoraFontFamily, fontWeight = FontWeight.Bold, fontSize = 18.sp, color = colors.inkPrimary)
                    )
                    Text(
                        text = "/ month",
                        style = TextStyle(fontFamily = SoraFontFamily, fontWeight = FontWeight.Normal, fontSize = 10.5.sp, color = colors.inkMuted)
                    )
                }
            }
        }
    }
}

/**
 * Compact coupon input row and applied state.
 */
@Composable
private fun MinimalCouponSection(
    couponCode: String,
    couponValidationResult: CouponValidationResult?,
    isValidatingCoupon: Boolean,
    selectedPlan: SubscriptionPlan = SubscriptionPlan.MONTHLY,
    onCouponCodeChange: (String) -> Unit,
    onApplyCoupon: (String) -> Unit,
    onRemoveCoupon: () -> Unit
) {
    val colors = ReFocusTheme.colors
    val isCouponApplied = couponValidationResult?.isValid == true
    val focusManager = LocalFocusManager.current

    Column(modifier = Modifier.fillMaxWidth()) {
        if (isCouponApplied) {
            val discountDetail = if (selectedPlan == SubscriptionPlan.YEARLY) {
                "₹249/yr indefinitely"
            } else {
                "₹19/mo for 3 cycles, then ₹29/mo"
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(colors.accentLimeSubtle)
                    .padding(horizontal = 12.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Coupon ${couponValidationResult?.code} applied ($discountDetail)",
                    style = TextStyle(
                        fontFamily = SoraFontFamily,
                        fontWeight = FontWeight.Medium,
                        fontSize = 12.sp,
                        color = if (colors.isDark) colors.accentLime else colors.accentLimeDark
                    )
                )
                TextButton(
                    onClick = onRemoveCoupon,
                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp)
                ) {
                    Text(
                        text = "Remove",
                        style = TextStyle(
                            fontFamily = SoraFontFamily,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 11.sp,
                            color = colors.destructive
                        )
                    )
                }
            }
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = couponCode,
                    onValueChange = { onCouponCodeChange(it.uppercase()) },
                    placeholder = {
                        Text(
                            text = "Coupon code",
                            style = TextStyle(
                                fontFamily = SoraFontFamily,
                                fontSize = 12.sp,
                                color = colors.inkMuted
                            )
                        )
                    },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = {
                        focusManager.clearFocus()
                        if (couponCode.isNotBlank()) onApplyCoupon(couponCode)
                    }),
                    textStyle = TextStyle(
                        fontFamily = SoraFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 12.sp,
                        color = colors.inkPrimary
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 52.dp),
                    shape = RoundedCornerShape(8.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = colors.surfaceElevated,
                        unfocusedContainerColor = colors.surfaceElevated,
                        focusedBorderColor = colors.accentLime,
                        unfocusedBorderColor = colors.lineHairline,
                        focusedTextColor = colors.inkPrimary,
                        unfocusedTextColor = colors.inkPrimary,
                        cursorColor = colors.accentLime
                    )
                )

                val isAlreadyApplied = couponValidationResult?.isValid == true && couponValidationResult.code == couponCode.trim().uppercase()
                Button(
                    onClick = {
                        focusManager.clearFocus()
                        onApplyCoupon(couponCode)
                    },
                    enabled = couponCode.isNotBlank() && !isValidatingCoupon && !isAlreadyApplied,
                    shape = RoundedCornerShape(8.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (colors.isDark) colors.surfaceElevated else colors.inkPrimary,
                        contentColor = if (colors.isDark) colors.inkPrimary else colors.textInverse,
                        disabledContainerColor = colors.surfaceElevated.copy(alpha = 0.5f),
                        disabledContentColor = colors.inkMuted
                    ),
                    border = BorderStroke(1.dp, if (couponCode.isNotBlank()) colors.lineHairline else Color.Transparent),
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    if (isValidatingCoupon) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(14.dp),
                            color = if (colors.isDark) colors.inkPrimary else colors.textInverse,
                            strokeWidth = 2.dp
                        )
                    } else {
                        Text(
                            text = "Apply",
                            style = TextStyle(
                                fontFamily = SoraFontFamily,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 12.sp
                            )
                        )
                    }
                }
            }

            if (couponValidationResult != null && !couponValidationResult.isValid) {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = couponValidationResult.error ?: "Invalid coupon code.",
                    style = TextStyle(
                        fontFamily = SoraFontFamily,
                        fontWeight = FontWeight.Normal,
                        fontSize = 11.sp,
                        color = colors.destructive
                    ),
                    modifier = Modifier.padding(start = 2.dp)
                )
            }
        }
    }
}

/**
 * Prominent, properly centered Start 7-Day Intro Access button.
 */
@Composable
private fun MinimalSubscriptionCta(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    isLoading: Boolean = false,
    loadingText: String = "Processing...",
    enabled: Boolean = true
) {
    val colors = ReFocusTheme.colors
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val pillShape = RoundedCornerShape(999.dp)

    val background = when {
        !enabled -> colors.accentLime.copy(alpha = 0.5f)
        isPressed -> colors.accentLimeDark
        else -> colors.accentLime
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(50.dp)
            .tactilePress(interactionSource = interactionSource, enabled = enabled && !isLoading)
            .clip(pillShape)
            .background(background)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                enabled = enabled && !isLoading,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        if (isLoading) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                CircularProgressIndicator(
                    modifier = Modifier.size(16.dp),
                    strokeWidth = 2.dp,
                    color = colors.textInverse
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = loadingText,
                    style = TextStyle(
                        fontFamily = SoraFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.sp,
                        color = colors.textInverse
                    )
                )
            }
        } else {
            Text(
                text = text,
                style = TextStyle(
                    fontFamily = SoraFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp,
                    color = colors.textInverse
                ),
                textAlign = TextAlign.Center
            )
        }
    }
}

/**
 * Clean Active Membership Status for Existing Subscribers.
 */
@Composable
private fun MinimalActiveMembershipModule(
    info: SubscriptionInfo,
    formattedEndDate: String?,
    isRefreshing: Boolean,
    onRefreshClick: () -> Unit,
    onRestoreClick: () -> Unit = {},
    onCancelClick: () -> Unit,
    onRenewClick: () -> Unit
) {
    val colors = ReFocusTheme.colors
    val isYearly = info.plan == SubscriptionPlan.YEARLY
    val periodSuffix = if (isYearly) "/year" else "/month"
    val renewalPrice = if (info.effectiveRenewalAmountPaise > 0L) {
        "₹${info.effectiveRenewalAmountPaise / 100}"
    } else if (isYearly) "₹349" else "₹39"

    val statusBadgeText = when {
        info.cancelAtPeriodEnd -> "CANCELLED"
        info.isIntroductoryAccess -> "7-DAY INTRO"
        else -> "ACTIVE"
    }

    val statusBadgeColor = when {
        info.cancelAtPeriodEnd -> colors.destructive
        info.isIntroductoryAccess -> (if (colors.isDark) colors.accentLime else colors.accentLimeDark)
        else -> (if (colors.isDark) colors.accentLime else colors.accentLimeDark)
    }

    val hasPromo = info.isCouponApplied ||
            (isYearly && info.effectiveRenewalAmountPaise == 24900L) ||
            (!isYearly && info.effectiveRenewalAmountPaise < 3900L)

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(colors.surfaceElevated)
            .border(BorderStroke(1.dp, colors.lineHairline), RoundedCornerShape(12.dp))
            .padding(16.dp)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "Ticks Premium • ${info.plan.displayName}",
                        style = TextStyle(
                            fontFamily = SoraFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp,
                            color = colors.inkPrimary
                        )
                    )
                    Text(
                        text = "Recurring AutoPay (UPI / Card)",
                        style = TextStyle(
                            fontFamily = SoraFontFamily,
                            fontWeight = FontWeight.Normal,
                            fontSize = 11.sp,
                            color = colors.inkMuted
                        )
                    )
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(4.dp))
                        .background(statusBadgeColor.copy(alpha = 0.15f))
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = statusBadgeText,
                        style = TextStyle(
                            fontFamily = SoraFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 10.sp,
                            color = statusBadgeColor
                        )
                    )
                }
            }

            if (hasPromo) {
                Spacer(modifier = Modifier.height(6.dp))
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(4.dp))
                        .background(colors.accentLimeSubtle)
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = "PROMOTIONAL RATE APPLIED",
                        style = TextStyle(
                            fontFamily = SoraFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 9.sp,
                            color = if (colors.isDark) colors.accentLime else colors.accentLimeDark
                        )
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            val renewalText = when {
                info.cancelAtPeriodEnd -> "Access active until $formattedEndDate. Will not renew."
                info.isIntroductoryAccess -> {
                    "Introductory access active. AutoPay renewal ($renewalPrice$periodSuffix) scheduled for ${formattedEndDate ?: "cycle end"}."
                }
                else -> "AutoPay renewal ($renewalPrice$periodSuffix) scheduled for ${formattedEndDate ?: "cycle end"}."
            }

            Text(
                text = renewalText,
                style = TextStyle(
                    fontFamily = SoraFontFamily,
                    fontWeight = FontWeight.Normal,
                    fontSize = 12.sp,
                    color = colors.inkSecondary
                )
            )

            Spacer(modifier = Modifier.height(14.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                ReFocusFloatingPillButton(
                    text = "Sync Status",
                    onClick = onRefreshClick,
                    enabled = !isRefreshing,
                    isLoading = isRefreshing,
                    modifier = Modifier.weight(1f)
                )

                if (info.cancelAtPeriodEnd) {
                    ReFocusFloatingPillButton(
                        text = "Renew Plan",
                        onClick = onRenewClick,
                        isSelected = true,
                        modifier = Modifier.weight(1f)
                    )
                } else if (!info.subscriptionId.isNullOrBlank()) {
                    ReFocusFloatingPillButton(
                        text = "Cancel Autopay",
                        onClick = onCancelClick,
                        isDestructive = true,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center
            ) {
                TextButton(
                    onClick = onRestoreClick,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = "Restore Purchases",
                        style = TextStyle(
                            fontFamily = SoraFontFamily,
                            fontSize = 11.sp,
                            color = colors.inkSecondary
                        )
                    )
                }
            }
        }
    }
}

@Composable
private fun TechnicalAlertBlock(
    label: String,
    message: String,
    isError: Boolean
) {
    val colors = ReFocusTheme.colors
    val borderColor = if (isError) colors.destructive else colors.warning
    val bg = if (isError) colors.destructiveSubtle else colors.warningSubtle

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(bg)
            .border(BorderStroke(1.dp, borderColor.copy(alpha = 0.35f)), RoundedCornerShape(8.dp))
            .padding(12.dp)
    ) {
        Column {
            Text(
                text = label,
                style = TextStyle(
                    fontFamily = SoraFontFamily,
                    fontWeight = FontWeight.Bold,
                    color = borderColor,
                    fontSize = 11.sp
                )
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = message,
                style = TextStyle(
                    fontFamily = SoraFontFamily,
                    fontWeight = FontWeight.Normal,
                    fontSize = 12.sp,
                    color = colors.inkSecondary
                )
            )
        }
    }
}

@Composable
private fun CheckoutStatusModule(checkoutState: CheckoutState, onReset: () -> Unit) {
    val colors = ReFocusTheme.colors

    AnimatedVisibility(visible = checkoutState is CheckoutState.Error) {
        val message = (checkoutState as? CheckoutState.Error)?.message
            ?: "We could not confirm payment. Check subscription status before retrying."
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 12.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(colors.destructiveSubtle)
                .border(BorderStroke(1.dp, colors.destructive), RoundedCornerShape(8.dp))
                .padding(12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = message,
                    style = TextStyle(
                        fontFamily = SoraFontFamily,
                        fontSize = 12.sp,
                        color = colors.inkSecondary
                    ),
                    modifier = Modifier.weight(1f)
                )
                TextButton(onClick = onReset) {
                    Text(
                        text = "Dismiss",
                        style = TextStyle(
                            fontFamily = SoraFontFamily,
                            fontSize = 11.sp,
                            color = colors.destructive
                        )
                    )
                }
            }
        }
    }

    AnimatedVisibility(visible = checkoutState is CheckoutState.MandatePending) {
        val message = (checkoutState as? CheckoutState.MandatePending)?.message
            ?: "Your mandate is authorized. Access activates once payment settles."
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 12.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(colors.accentLimeSubtle)
                .padding(12.dp)
        ) {
            Text(
                text = message,
                style = TextStyle(
                    fontFamily = SoraFontFamily,
                    fontSize = 12.sp,
                    color = colors.inkPrimary
                )
            )
        }
    }

    AnimatedVisibility(visible = checkoutState is CheckoutState.Success) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 12.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(colors.accentLimeSubtle)
                .padding(12.dp)
        ) {
            Text(
                text = "Monthly focus subscription active. Protection enabled.",
                style = TextStyle(
                    fontFamily = SoraFontFamily,
                    fontSize = 12.sp,
                    color = colors.inkPrimary
                )
            )
        }
    }
}

@Composable
private fun CancelAutopayModal(
    endDateText: String?,
    isCancelling: Boolean,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    val colors = ReFocusTheme.colors
    val modalShape = RoundedCornerShape(16.dp)

    Dialog(
        onDismissRequest = { if (!isCancelling) onDismiss() },
        properties = DialogProperties(
            dismissOnBackPress = !isCancelling,
            dismissOnClickOutside = !isCancelling,
            usePlatformDefaultWidth = false
        )
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .wrapContentHeight(),
            shape = modalShape,
            color = colors.surfaceContainer,
            tonalElevation = 6.dp,
            shadowElevation = 16.dp,
            border = specularBorder(strokeWidth = 1.dp, shape = modalShape)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = "Cancel Autopay?",
                    style = TextStyle(
                        fontFamily = SoraFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 18.sp,
                        color = colors.inkPrimary
                    )
                )

                Spacer(modifier = Modifier.height(10.dp))

                Text(
                    text = if (!endDateText.isNullOrBlank()) {
                        "Recurring charges will halt immediately. You retain access until $endDateText."
                    } else {
                        "Recurring charges will halt immediately. Access remains active until cycle ends."
                    },
                    style = TextStyle(
                        fontFamily = SoraFontFamily,
                        fontWeight = FontWeight.Normal,
                        fontSize = 12.sp,
                        lineHeight = 16.sp,
                        color = colors.inkSecondary
                    ),
                    textAlign = TextAlign.Center
                )

                Spacer(modifier = Modifier.height(18.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = onDismiss,
                        enabled = !isCancelling,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp),
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(1.dp, colors.lineHairline)
                    ) {
                        Text(
                            text = "Keep Plan",
                            style = TextStyle(
                                fontFamily = SoraFontFamily,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 12.sp,
                                color = colors.inkSecondary
                            )
                        )
                    }

                    Button(
                        onClick = onConfirm,
                        enabled = !isCancelling,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp),
                        shape = RoundedCornerShape(8.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = colors.destructive,
                            contentColor = colors.textInverse
                        )
                    ) {
                        if (isCancelling) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = colors.textInverse
                            )
                        } else {
                            Text(
                                text = "Cancel Autopay",
                                style = TextStyle(
                                    fontFamily = SoraFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.sp
                                )
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MinimalErrorBanner(
    message: String,
    onRetry: () -> Unit,
    isRefreshing: Boolean
) {
    val colors = ReFocusTheme.colors

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(colors.destructiveSubtle)
            .border(BorderStroke(1.dp, colors.destructive.copy(alpha = 0.5f)), RoundedCornerShape(8.dp))
            .padding(12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Connection issue",
                    style = TextStyle(
                        fontFamily = SoraFontFamily,
                        fontWeight = FontWeight.Bold,
                        color = colors.destructive,
                        fontSize = 11.sp
                    )
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = message,
                    style = TextStyle(
                        fontFamily = SoraFontFamily,
                        fontSize = 11.5.sp,
                        color = colors.inkSecondary
                    )
                )
            }
            IconButton(onClick = onRetry, enabled = !isRefreshing) {
                if (isRefreshing) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = colors.destructive
                    )
                } else {
                    Icon(
                        imageVector = Icons.Default.Refresh,
                        contentDescription = "Retry",
                        tint = colors.destructive
                    )
                }
            }
        }
    }
}

@Composable
private fun MinimalLoadingState() {
    val colors = ReFocusTheme.colors

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(200.dp),
        contentAlignment = Alignment.Center
    ) {
        CircularProgressIndicator(
            modifier = Modifier.size(28.dp),
            strokeWidth = 2.dp,
            color = colors.accentLimeDark
        )
    }
}
