package com.reeltrak.app.features.subscription.ui

import androidx.compose.animation.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.CardGiftcard
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material.icons.outlined.Verified
import androidx.compose.material3.*
import androidx.compose.runtime.*
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.reeltrak.app.core.ui.theme.ReFocusTheme
import com.reeltrak.app.core.ui.theme.SoraFontFamily
import com.reeltrak.app.domain.models.AccessState
import com.reeltrak.app.domain.models.SubscriptionInfo
import com.reeltrak.app.domain.models.SubscriptionPlan
import com.reeltrak.app.domain.models.SubscriptionStatus
import com.reeltrak.app.domain.repository.CouponValidationResult
import com.reeltrak.app.domain.services.CheckoutState
import com.reeltrak.app.features.subscription.viewmodel.SubscriptionUiMode
import com.reeltrak.app.features.subscription.viewmodel.SubscriptionViewModel
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Ticks Subscription / Plan Selection Screen.
 *
 * Implements a minimal, balanced, premium single-screen layout:
 * - Fits within one standard mobile viewport without vertical scrolling.
 * - Clean plan cards with consistent dimensions and immediate price differentiation.
 * - Essential key benefits arranged in a compact, readable layout.
 * - Single-line authoritative billing disclosure.
 * - Preserves all existing checkout, coupon, Razorpay, and subscription logic.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SubscriptionScreen(
    onNavigateBack: () -> Unit,
    onNavigateToLogin: () -> Unit,
    viewModel: SubscriptionViewModel = hiltViewModel()
) {
    val colors = ReFocusTheme.colors
    val subscriptionInfo by viewModel.subscriptionInfo.collectAsStateWithLifecycle()
    val accessState by viewModel.accessState.collectAsStateWithLifecycle()
    val checkoutState by viewModel.checkoutState.collectAsStateWithLifecycle()
    val selectedPlan by viewModel.selectedPlan.collectAsStateWithLifecycle()
    val couponCodeInput by viewModel.couponCodeInput.collectAsStateWithLifecycle()
    val couponValidationResult by viewModel.couponValidationResult.collectAsStateWithLifecycle()
    val isValidatingCoupon by viewModel.isValidatingCoupon.collectAsStateWithLifecycle()
    val showCelebration by viewModel.showCelebration.collectAsStateWithLifecycle()
    val isRestoringPurchases by viewModel.isRestoringPurchases.collectAsStateWithLifecycle()
    val uiMode by viewModel.uiMode.collectAsStateWithLifecycle()
    val actionErrorMessage by viewModel.actionErrorMessage.collectAsStateWithLifecycle()

    val focusManager = LocalFocusManager.current
    val coroutineScope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    var showCancelConfirmDialog by remember { mutableStateOf(false) }

    // Active paid subscriber check (prevents duplicate purchases)
    val hasActivePaidSubscription = subscriptionInfo.status == SubscriptionStatus.ACTIVE &&
            subscriptionInfo.currentPeriodEnd != null &&
            subscriptionInfo.currentPeriodEnd!! > System.currentTimeMillis()

    Scaffold(
        containerColor = colors.background,
        contentColor = colors.textPrimary,
        snackbarHost = {
            SnackbarHost(
                hostState = snackbarHostState,
                snackbar = { data ->
                    Snackbar(
                        snackbarData = data,
                        containerColor = colors.surfaceElevated,
                        contentColor = colors.textPrimary,
                        actionColor = colors.accent,
                        shape = RoundedCornerShape(8.dp)
                    )
                }
            )
        },
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = if (hasActivePaidSubscription) "Membership" else "Premium",
                        fontFamily = SoraFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 17.sp,
                        color = colors.textPrimary
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back",
                            tint = colors.textPrimary
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = colors.background
                )
            )
        }
    ) { paddingValues ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                if (hasActivePaidSubscription) {
                    // Active Subscriber Management View (Clean horizontal card)
                    ActiveSubscriberCard(
                        subscriptionInfo = subscriptionInfo,
                        isRestoring = isRestoringPurchases,
                        onSyncClick = { viewModel.refreshSubscription() },
                        onRestoreClick = {
                            viewModel.restorePurchases { success, msg ->
                                coroutineScope.launch {
                                    snackbarHostState.showSnackbar(msg ?: if (success) "Subscription status updated." else "No active subscription found.")
                                }
                            }
                        },
                        onCancelClick = { showCancelConfirmDialog = true }
                    )
                } else {
                    // Single-Screen Plan Selection Offer View
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        // 1. Clean Header
                        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = "ticks",
                                    fontFamily = SoraFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 20.sp,
                                    color = colors.textPrimary
                                )
                                Box(
                                    modifier = Modifier
                                        .size(5.dp)
                                        .clip(RoundedCornerShape(1.dp))
                                        .background(colors.accent)
                                )
                                Text(
                                    text = "premium",
                                    fontFamily = SoraFontFamily,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 15.sp,
                                    color = colors.accentText
                                )
                            }
                            Text(
                                text = "Set intentional daily boundaries for Instagram and YouTube feeds.",
                                fontFamily = SoraFontFamily,
                                fontSize = 12.5.sp,
                                lineHeight = 18.sp,
                                color = colors.textSecondary
                            )
                        }

                        // 2. Three Genuinely Useful Features
                        MembershipKeyFeatures()

                        // 3. Plan Selection Cards (Consistent, balanced dimensions)
                        PlanSelectionCards(
                            selectedPlan = selectedPlan,
                            onSelectPlan = viewModel::selectPlan,
                            couponResult = couponValidationResult
                        )

                        // 4. Compact Inline Coupon Input / Applied Badge
                        CompactCouponSection(
                            couponInput = couponCodeInput,
                            onCouponChanged = viewModel::onCouponCodeChanged,
                            onApplyCoupon = {
                                focusManager.clearFocus()
                                viewModel.validateCoupon()
                            },
                            onRemoveCoupon = viewModel::removeCoupon,
                            validationResult = couponValidationResult,
                            isValidating = isValidatingCoupon
                        )

                        // 5. Single-Line Authoritative Billing Summary
                        SingleLineBillingSummary(
                            selectedPlan = selectedPlan,
                            couponResult = couponValidationResult
                        )

                        // Inline Checkout Error Banner
                        if (checkoutState is CheckoutState.Error) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(colors.error.copy(alpha = 0.12f))
                                    .border(BorderStroke(1.dp, colors.error.copy(alpha = 0.35f)), RoundedCornerShape(8.dp))
                                    .padding(horizontal = 10.dp, vertical = 6.dp)
                            ) {
                                Text(
                                    text = (checkoutState as CheckoutState.Error).message,
                                    fontFamily = SoraFontFamily,
                                    fontSize = 11.5.sp,
                                    color = colors.error,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }

                    // Bottom Purchase CTA & Reassurance
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 8.dp, bottom = 4.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        val isCreatingOrder = checkoutState is CheckoutState.CreatingOrder
                        val isVerifying = checkoutState is CheckoutState.Verifying
                        val isCheckoutActive = checkoutState is CheckoutState.CheckoutInProgress

                        Button(
                            onClick = {
                                viewModel.initiatePurchase(
                                    onRequireSignIn = onNavigateToLogin
                                )
                            },
                            enabled = !isCreatingOrder && !isVerifying && !isCheckoutActive,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = colors.accent,
                                contentColor = colors.onAccent
                            ),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 50.dp)
                        ) {
                            if (isCreatingOrder || isVerifying) {
                                CircularProgressIndicator(
                                    color = colors.onAccent,
                                    modifier = Modifier.size(20.dp),
                                    strokeWidth = 2.dp
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = if (isCreatingOrder) "Starting checkout..." else "Confirming...",
                                    fontFamily = SoraFontFamily,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 14.sp
                                )
                            } else {
                                Text(
                                    text = if (uiMode is SubscriptionUiMode.UnauthenticatedFree) {
                                        "Sign In to Subscribe"
                                    } else {
                                        "Start 7-Day Access for ₹2"
                                    },
                                    fontFamily = SoraFontFamily,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 15.sp
                                )
                            }
                        }

                        // Footer Reassurance
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Text(
                                text = "AutoPay via Razorpay",
                                fontFamily = SoraFontFamily,
                                fontSize = 11.sp,
                                color = colors.textMuted
                            )
                            Text(
                                text = "  •  ",
                                fontFamily = SoraFontFamily,
                                fontSize = 11.sp,
                                color = colors.textMuted
                            )
                            Text(
                                text = if (isRestoringPurchases) "Restoring..." else "Restore purchases",
                                fontFamily = SoraFontFamily,
                                fontSize = 11.sp,
                                color = colors.accent,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier.clickable(enabled = !isRestoringPurchases) {
                                    viewModel.restorePurchases { success, msg ->
                                        coroutineScope.launch {
                                            snackbarHostState.showSnackbar(msg ?: if (success) "Subscription status updated." else "No active subscription found.")
                                        }
                                    }
                                }
                            )
                        }
                    }
                }
            }

            // Confetti celebration overlay on successful coupon validation
            if (showCelebration) {
                CelebrationConfettiEffect(
                    modifier = Modifier.fillMaxSize(),
                    onAnimationEnd = viewModel::dismissCelebration
                )
            }

            // High-End Legendary Achievement Celebration on Genuine Purchase Success
            if (checkoutState is CheckoutState.Success) {
                TicksPremiumCelebrationOverlay(
                    modifier = Modifier.fillMaxSize(),
                    onDismiss = {
                        viewModel.resetCheckout()
                        onNavigateBack()
                    }
                )
            }
        }
    }

    // Cancellation confirmation dialog
    if (showCancelConfirmDialog) {
        AlertDialog(
            onDismissRequest = { showCancelConfirmDialog = false },
            containerColor = colors.surfaceElevated,
            title = {
                Text(
                    text = "Cancel Subscription?",
                    fontFamily = SoraFontFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 17.sp,
                    color = colors.textPrimary
                )
            },
            text = {
                Text(
                    text = "You will keep your premium features until the end of your billing cycle. Afterward, your account returns to Ticks Free.",
                    fontFamily = SoraFontFamily,
                    fontSize = 13.5.sp,
                    lineHeight = 19.sp,
                    color = colors.textSecondary
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showCancelConfirmDialog = false
                        viewModel.cancelSubscription { _, msg ->
                            if (!msg.isNullOrBlank()) {
                                coroutineScope.launch {
                                    snackbarHostState.showSnackbar(msg)
                                }
                            }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.error,
                        contentColor = Color.White
                    ),
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Text("Confirm Cancellation", fontFamily = SoraFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                }
            },
            dismissButton = {
                TextButton(onClick = { showCancelConfirmDialog = false }) {
                    Text("Keep Subscription", fontFamily = SoraFontFamily, color = colors.textSecondary, fontSize = 13.sp)
                }
            }
        )
    }

    // Error and Checkout State Feedback
    val errorToShow = actionErrorMessage ?: (checkoutState as? CheckoutState.Error)?.message
    LaunchedEffect(errorToShow) {
        if (errorToShow != null) {
            snackbarHostState.showSnackbar(errorToShow)
            viewModel.clearActionError()
        }
    }

    LaunchedEffect(checkoutState) {
        when (val state = checkoutState) {
            is CheckoutState.Success -> {
                snackbarHostState.showSnackbar(state.message)
            }
            is CheckoutState.MandatePending -> {
                snackbarHostState.showSnackbar(state.message)
            }
            else -> {}
        }
    }
}

/**
 * Three genuinely useful feature descriptions for Ticks Premium.
 */
@Composable
private fun MembershipKeyFeatures() {
    val colors = ReFocusTheme.colors

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(colors.surfaceElevated)
            .border(BorderStroke(1.dp, colors.borderSubtle), RoundedCornerShape(10.dp))
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        MembershipFeatureItem(
            icon = Icons.Outlined.Timer,
            title = "Custom Daily Limits",
            description = "Set your personal daily reel count and receive calm threshold alerts."
        )
        HorizontalDivider(color = colors.borderSubtle, thickness = 0.5.dp)
        MembershipFeatureItem(
            icon = Icons.Outlined.Lock,
            title = "Strict Mode",
            description = "Lock limits until midnight so you cannot bypass them when willpower fades."
        )
        HorizontalDivider(color = colors.borderSubtle, thickness = 0.5.dp)
        MembershipFeatureItem(
            icon = Icons.Outlined.Sync,
            title = "Analytics & Cloud Backup",
            description = "Long-term trends, streak milestones, and encrypted automatic cloud backup."
        )
    }
}

@Composable
private fun MembershipFeatureItem(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    description: String
) {
    val colors = ReFocusTheme.colors

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(
            modifier = Modifier
                .size(28.dp)
                .clip(CircleShape)
                .background(colors.accentSoft),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = colors.accent,
                modifier = Modifier.size(15.dp)
            )
        }

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                fontFamily = SoraFontFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 12.5.sp,
                color = colors.textPrimary
            )
            Text(
                text = description,
                fontFamily = SoraFontFamily,
                fontSize = 11.sp,
                lineHeight = 14.sp,
                color = colors.textSecondary
            )
        }
    }
}

/**
 * Clean, modern plan selection cards with consistent dimensions and clear hierarchy.
 */
@Composable
private fun PlanSelectionCards(
    selectedPlan: SubscriptionPlan,
    onSelectPlan: (SubscriptionPlan) -> Unit,
    couponResult: CouponValidationResult?
) {
    val colors = ReFocusTheme.colors
    val hasValidCoupon = couponResult?.isValid == true

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        // Yearly Plan Card (Recommended / Best Value)
        val isYearlySelected = selectedPlan == SubscriptionPlan.YEARLY
        Card(
            colors = CardDefaults.cardColors(
                containerColor = if (isYearlySelected) colors.surfaceElevated else colors.surface
            ),
            shape = RoundedCornerShape(12.dp),
            border = BorderStroke(
                if (isYearlySelected) 1.5.dp else 1.dp,
                if (isYearlySelected) colors.accent else colors.border
            ),
            modifier = Modifier
                .fillMaxWidth()
                .clickable { onSelectPlan(SubscriptionPlan.YEARLY) }
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    RadioButton(
                        selected = isYearlySelected,
                        onClick = { onSelectPlan(SubscriptionPlan.YEARLY) },
                        colors = RadioButtonDefaults.colors(
                            selectedColor = colors.accent,
                            unselectedColor = colors.textMuted
                        )
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = "Yearly Access",
                                fontFamily = SoraFontFamily,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 14.5.sp,
                                color = colors.textPrimary
                            )
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(colors.accent.copy(alpha = 0.15f))
                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                            ) {
                                Text(
                                    text = if (hasValidCoupon) "Promo" else "Best value",
                                    fontFamily = SoraFontFamily,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 11.sp,
                                    color = colors.accentText
                                )
                            }
                        }
                        Text(
                            text = if (hasValidCoupon) "₹249/yr indefinitely • Save ₹100" else "₹349/year • ~₹29/month",
                            fontFamily = SoraFontFamily,
                            fontSize = 12.sp,
                            color = colors.textSecondary
                        )
                    }
                }

                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = if (hasValidCoupon) "₹249" else "₹349",
                        fontFamily = SoraFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 17.sp,
                        color = colors.textPrimary
                    )
                    Text(
                        text = "/year",
                        fontFamily = SoraFontFamily,
                        fontSize = 10.5.sp,
                        color = colors.textMuted
                    )
                }
            }
        }

        // Monthly Plan Card
        val isMonthlySelected = selectedPlan == SubscriptionPlan.MONTHLY
        Card(
            colors = CardDefaults.cardColors(
                containerColor = if (isMonthlySelected) colors.surfaceElevated else colors.surface
            ),
            shape = RoundedCornerShape(12.dp),
            border = BorderStroke(
                if (isMonthlySelected) 1.5.dp else 1.dp,
                if (isMonthlySelected) colors.accent else colors.border
            ),
            modifier = Modifier
                .fillMaxWidth()
                .clickable { onSelectPlan(SubscriptionPlan.MONTHLY) }
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    RadioButton(
                        selected = isMonthlySelected,
                        onClick = { onSelectPlan(SubscriptionPlan.MONTHLY) },
                        colors = RadioButtonDefaults.colors(
                            selectedColor = colors.accent,
                            unselectedColor = colors.textMuted
                        )
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "Monthly Plan",
                            fontFamily = SoraFontFamily,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 14.5.sp,
                            color = colors.textPrimary
                        )
                        Text(
                            text = if (hasValidCoupon) "₹19/mo (3 cycles), then ₹29/mo" else "₹39/month • Cancel anytime",
                            fontFamily = SoraFontFamily,
                            fontSize = 12.sp,
                            color = colors.textSecondary
                        )
                    }
                }

                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = if (hasValidCoupon) "₹19" else "₹39",
                        fontFamily = SoraFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 17.sp,
                        color = colors.textPrimary
                    )
                    Text(
                        text = "/month",
                        fontFamily = SoraFontFamily,
                        fontSize = 10.5.sp,
                        color = colors.textMuted
                    )
                }
            }
        }
    }
}

/**
 * Compact Single-Line Billing Summary — Replaces bulky authorization card.
 */
@Composable
private fun SingleLineBillingSummary(
    selectedPlan: SubscriptionPlan,
    couponResult: CouponValidationResult?
) {
    val colors = ReFocusTheme.colors
    val hasValidCoupon = couponResult?.isValid == true

    val recurringNote = if (selectedPlan == SubscriptionPlan.YEARLY) {
        if (hasValidCoupon) "Renews ₹249/yr" else "Renews ₹349/yr"
    } else {
        if (hasValidCoupon) "Renews ₹19/mo" else "Renews ₹39/mo"
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(colors.accent.copy(alpha = 0.08f))
            .padding(horizontal = 8.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = "₹2 for 7 days  •  $recurringNote  •  Cancel anytime",
            fontFamily = SoraFontFamily,
            fontWeight = FontWeight.Medium,
            fontSize = 11.5.sp,
            color = colors.accentText,
            textAlign = TextAlign.Center
        )
    }
}

/**
 * Compact Inline Coupon Section.
 */
@Composable
private fun CompactCouponSection(
    couponInput: String,
    onCouponChanged: (String) -> Unit,
    onApplyCoupon: () -> Unit,
    onRemoveCoupon: () -> Unit,
    validationResult: CouponValidationResult?,
    isValidating: Boolean
) {
    val colors = ReFocusTheme.colors

    if (validationResult?.isValid == true) {
        // Applied state badge
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .background(colors.surfaceElevated)
                .border(BorderStroke(1.dp, colors.accent.copy(alpha = 0.5f)), RoundedCornerShape(8.dp))
                .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.CardGiftcard,
                    contentDescription = null,
                    tint = colors.accentText,
                    modifier = Modifier.size(15.dp)
                )
                Text(
                    text = "Coupon ${validationResult.code} applied",
                    fontFamily = SoraFontFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 12.sp,
                    color = colors.accentText
                )
            }
            IconButton(
                onClick = onRemoveCoupon,
                modifier = Modifier.size(48.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.Close,
                    contentDescription = "Remove coupon",
                    tint = colors.textSecondary,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    } else {
        // Single compact row input
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            androidx.compose.foundation.text.BasicTextField(
                value = couponInput,
                onValueChange = onCouponChanged,
                singleLine = true,
                textStyle = androidx.compose.ui.text.TextStyle(
                    fontFamily = SoraFontFamily,
                    fontSize = 12.5.sp,
                    color = colors.textPrimary
                ),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { onApplyCoupon() }),
                decorationBox = { innerTextField ->
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(colors.surface, RoundedCornerShape(8.dp))
                            .border(BorderStroke(1.dp, colors.border), RoundedCornerShape(8.dp))
                            .padding(horizontal = 12.dp),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        if (couponInput.isEmpty()) {
                            Text(
                                "Promo code (optional)",
                                fontFamily = SoraFontFamily,
                                fontSize = 12.sp,
                                color = colors.textMuted
                            )
                        }
                        innerTextField()
                    }
                },
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
            )

            Button(
                onClick = onApplyCoupon,
                enabled = couponInput.isNotBlank() && !isValidating,
                colors = ButtonDefaults.buttonColors(
                    containerColor = colors.surfaceElevated,
                    contentColor = colors.textPrimary
                ),
                border = BorderStroke(1.dp, colors.border),
                shape = RoundedCornerShape(8.dp),
                contentPadding = PaddingValues(horizontal = 14.dp),
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                if (isValidating) {
                    CircularProgressIndicator(
                        color = colors.accent,
                        modifier = Modifier.size(14.dp),
                        strokeWidth = 2.dp
                    )
                } else {
                    Text(
                        "Apply",
                        fontFamily = SoraFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 12.sp,
                        color = colors.textPrimary
                    )
                }
            }
        }

        if (validationResult?.isValid == false) {
            Text(
                text = validationResult.error ?: "Invalid coupon code.",
                fontFamily = SoraFontFamily,
                fontSize = 11.sp,
                color = colors.error,
                modifier = Modifier.padding(start = 4.dp, top = 2.dp)
            )
        }
    }
}

/**
 * ActiveSubscriberCard — Redesigned horizontal, clutter-free membership card.
 */
@Composable
private fun ActiveSubscriberCard(
    subscriptionInfo: SubscriptionInfo,
    isRestoring: Boolean,
    onSyncClick: () -> Unit,
    onRestoreClick: () -> Unit,
    onCancelClick: () -> Unit
) {
    val colors = ReFocusTheme.colors
    val endDateStr = remember(subscriptionInfo.currentPeriodEnd) {
        subscriptionInfo.currentPeriodEnd?.let {
            SimpleDateFormat("MMMM dd, yyyy", Locale.getDefault()).format(Date(it))
        } ?: "Active"
    }

    val isYearly = subscriptionInfo.plan == SubscriptionPlan.YEARLY
    val periodSuffix = if (isYearly) "/year" else "/month"
    val renewalPrice = if (subscriptionInfo.effectiveRenewalAmountPaise > 0L) {
        "₹${subscriptionInfo.effectiveRenewalAmountPaise / 100}"
    } else if (isYearly) "₹349" else "₹39"

    val statusBadgeText = when {
        subscriptionInfo.cancelAtPeriodEnd -> "CANCELLED"
        subscriptionInfo.isIntroductoryAccess -> "7-DAY INTRO"
        else -> "ACTIVE"
    }

    val statusBadgeColor = when {
        subscriptionInfo.cancelAtPeriodEnd -> colors.error
        else -> colors.accent
    }

    Card(
        colors = CardDefaults.cardColors(containerColor = colors.surfaceElevated),
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, colors.accent.copy(alpha = 0.35f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Header Row: Plan Identity & Status Pill
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(colors.accent.copy(alpha = 0.15f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Verified,
                            contentDescription = null,
                            tint = colors.accent,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                        Text(
                            text = "Ticks Premium • ${subscriptionInfo.plan.displayName}",
                            fontFamily = SoraFontFamily,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 15.sp,
                            color = colors.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "AutoPay (UPI / Card)",
                            fontFamily = SoraFontFamily,
                            fontSize = 11.5.sp,
                            color = colors.textMuted
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(4.dp))
                        .background(statusBadgeColor.copy(alpha = 0.15f))
                        .padding(horizontal = 8.dp, vertical = 3.dp)
                ) {
                    Text(
                        text = statusBadgeText,
                        fontFamily = SoraFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 10.sp,
                        color = statusBadgeColor,
                        maxLines = 1
                    )
                }
            }

            // Membership Details: Clean Horizontal Inset
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(colors.surface)
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (subscriptionInfo.cancelAtPeriodEnd) "ACCESS UNTIL" else "NEXT RENEWAL",
                        fontFamily = SoraFontFamily,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.textMuted,
                        maxLines = 1
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = endDateStr,
                        fontFamily = SoraFontFamily,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        color = colors.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = "RATE",
                        fontFamily = SoraFontFamily,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.textMuted,
                        maxLines = 1
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "$renewalPrice$periodSuffix",
                        fontFamily = SoraFontFamily,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = colors.textPrimary,
                        maxLines = 1
                    )
                }
            }

            // Action Buttons
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onSyncClick,
                    shape = RoundedCornerShape(8.dp),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.textPrimary),
                    border = BorderStroke(1.dp, colors.border),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(38.dp)
                ) {
                    Text("Sync Status", fontFamily = SoraFontFamily, fontSize = 12.sp)
                }

                OutlinedButton(
                    onClick = onRestoreClick,
                    enabled = !isRestoring,
                    shape = RoundedCornerShape(8.dp),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.textPrimary),
                    border = BorderStroke(1.dp, colors.border),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(38.dp)
                ) {
                    Text(
                        text = if (isRestoring) "Restoring..." else "Restore",
                        fontFamily = SoraFontFamily,
                        fontSize = 12.sp
                    )
                }
            }

            if (!subscriptionInfo.cancelAtPeriodEnd) {
                OutlinedButton(
                    onClick = onCancelClick,
                    shape = RoundedCornerShape(8.dp),
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = colors.error
                    ),
                    border = BorderStroke(1.dp, colors.error.copy(alpha = 0.4f)),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(38.dp)
                ) {
                    Text("Cancel Subscription", fontFamily = SoraFontFamily, fontSize = 12.sp)
                }
            }
        }
    }
}
