package com.reeltrak.app.features.dashboard.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.*
import androidx.compose.foundation.background
import androidx.compose.material3.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.reeltrak.app.features.dashboard.ui.components.*
import com.reeltrak.app.features.dashboard.viewmodel.DashboardViewModel
import com.reeltrak.app.domain.models.StrictModeDailyState

import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.reeltrak.app.core.tour.LocalTourCoordinator
import com.reeltrak.app.core.tour.TourTargets
import com.reeltrak.app.core.tour.tourTarget

import android.widget.Toast
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalContext
import com.reeltrak.app.core.ui.components.DailyLimitEntitlementDialog
import com.reeltrak.app.core.ui.components.TicksTopBar
import com.reeltrak.app.core.ui.theme.ReFocusColors
import com.reeltrak.app.core.ui.theme.ReFocusTheme
import com.reeltrak.app.data.security.authorization.OperationalMode

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DashboardScreen(
    viewModel: DashboardViewModel = hiltViewModel(),
    onStreakClick: () -> Unit = {},
    onOpenSubscription: () -> Unit = {},
    onNavigateToLoginForUpgrade: () -> Unit = {},
    onProfileClick: () -> Unit = {},
    userProfilePictureUri: String? = null,
    userDisplayName: String? = null
) {
    val context = LocalContext.current

    val isAppUnlocked by viewModel.isAppUnlocked.collectAsStateWithLifecycle()
    val operationalMode by viewModel.operationalMode.collectAsStateWithLifecycle()
    val isDailyLimitEntitled by viewModel.isDailyLimitEntitled.collectAsStateWithLifecycle()

    var showDailyLimitEntitlementDialog by remember { mutableStateOf(false) }

    val dailyIntentState = viewModel.dailyIntent.collectAsStateWithLifecycle()
    val reelsScrolledTodayState = viewModel.reelsScrolledToday.collectAsStateWithLifecycle()
    
    val isStrictMode: Boolean? by viewModel.isStrictModeEnabled.collectAsStateWithLifecycle()
    val isStrictModeLocked by viewModel.isStrictModeLocked.collectAsStateWithLifecycle()
    val isStrictModeCommitted by viewModel.isStrictModeCommitted.collectAsStateWithLifecycle()
    val strictModeDailyState by viewModel.strictModeDailyState.collectAsStateWithLifecycle()
    val isDailyLimitToggledOn by viewModel.isDailyLimitToggledOn.collectAsStateWithLifecycle()
    val configuredDailyLimit by viewModel.configuredDailyLimit.collectAsStateWithLifecycle()
    val isStrictModeActive = (isStrictMode == true) && (strictModeDailyState == StrictModeDailyState.REACTIVATED_LOCKED || strictModeDailyState == StrictModeDailyState.ACTIVE_INTERACTIVE)
    val isStrictModeAutoDaily by viewModel.isStrictModeAutoDaily.collectAsStateWithLifecycle()
    val antiDoomscrollingState by viewModel.antiDoomscrollingState.collectAsStateWithLifecycle()
    val youtubeShortsAntiDoomscrollingState by viewModel.youtubeShortsAntiDoomscrollingState.collectAsStateWithLifecycle()

    var showStrictModeInfoDialog by remember { mutableStateOf(false) }
    var showDailyLimitExplanation by remember { mutableStateOf(false) }
    var showStrictModeExplanation by remember { mutableStateOf(false) }
    var showStrictModeMiniOnboarding by remember { mutableStateOf(false) }
    var showAutoDailyFeedback by remember { mutableStateOf<Boolean?>(null) }
    val streakStats by viewModel.streakStats.collectAsStateWithLifecycle()

    val tourCoordinator = LocalTourCoordinator.current

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ReFocusColors.background)
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            contentPadding = PaddingValues(top = ReFocusTheme.Dimens.TopBarContentTopOffset, bottom = ReFocusTheme.Dimens.ScreenBottomContentPadding)
        ) {
            item {
                HeroProgressCard(
                    dailyIntentProvider = { dailyIntentState.value }, 
                    currentReelsProvider = { reelsScrolledTodayState.value },
                    streakStatsProvider = { streakStats },
                    onStreakClick = onStreakClick,
                    modifier = Modifier.tourTarget(TourTargets.HERO_PROGRESS_CARD, tourCoordinator)
                )
            }
            item {
                DailyLimitCard(
                    isLimitEnabled = isDailyLimitToggledOn,
                    currentLimit = configuredDailyLimit,
                    isStrictModeActive = isStrictModeActive,
                    isEntitled = isDailyLimitEntitled,
                    isLoading = isAppUnlocked && (isStrictMode == null),
                    onCardClick = {
                        showDailyLimitExplanation = true
                    },
                    onToggleLimit = { enabled ->
                        viewModel.toggleDailyLimit(enabled) { success ->
                            if (!success && isStrictModeActive) {
                                Toast.makeText(context, "Daily Limit cannot be turned off while Strict Mode is active.", Toast.LENGTH_SHORT).show()
                            }
                        }
                    },
                    onSaveLimit = { newGoal ->
                        if (!isDailyLimitEntitled) {
                            showDailyLimitEntitlementDialog = true
                            return@DailyLimitCard
                        }
                        if (isStrictModeActive) {
                            Toast.makeText(context, "Daily Limit is locked by Strict Mode until tomorrow.", Toast.LENGTH_SHORT).show()
                            return@DailyLimitCard
                        }

                        viewModel.confirmAndSetDailyGoal(newGoal) { success ->
                            if (success) {
                                Toast.makeText(context, "Daily Limit updated to $newGoal reels!", Toast.LENGTH_SHORT).show()
                            } else {
                                Toast.makeText(context, "Could not update Daily Limit. Please try again.", Toast.LENGTH_SHORT).show()
                            }
                        }
                    },
                    onLockedClick = {
                        if (!isDailyLimitEntitled) {
                            showDailyLimitEntitlementDialog = true
                        } else if (isStrictModeActive) {
                            Toast.makeText(context, "Daily Limit is locked by Strict Mode until tomorrow.", Toast.LENGTH_SHORT).show()
                        }
                    }
                )
            }
            item {
                StrictModeCard(
                    dailyState = strictModeDailyState,
                    isEntitled = isAppUnlocked,
                    isDailyLimitEnabled = isDailyLimitToggledOn,
                    isLoading = isAppUnlocked && (isStrictMode == null),
                    isAutoDailyEnabled = isStrictModeAutoDaily,
                    onToggleAutoDaily = { enabled ->
                        viewModel.toggleStrictModeAutoDaily(enabled)
                        showAutoDailyFeedback = enabled
                    },
                    onCardClick = {
                        showStrictModeExplanation = true
                    },
                    onTurnOffClick = {
                        if (!isAppUnlocked) {
                            showStrictModeInfoDialog = true
                            return@StrictModeCard
                        }
                        if (strictModeDailyState.isLocked) {
                            Toast.makeText(context, "Strict Mode can only be turned off once per day. Locked until tomorrow.", Toast.LENGTH_SHORT).show()
                            return@StrictModeCard
                        }
                        viewModel.setStrictMode(false) { success ->
                            if (success) {
                                Toast.makeText(context, "Strict Mode turned off for today. You can turn it back on once.", Toast.LENGTH_SHORT).show()
                            } else {
                                Toast.makeText(context, "Strict Mode can only be turned off once per day. Locked until tomorrow.", Toast.LENGTH_SHORT).show()
                            }
                        }
                    },
                    onReactivateClick = {
                        if (!isAppUnlocked) {
                            showStrictModeInfoDialog = true
                            return@StrictModeCard
                        }
                        if (!isStrictModeCommitted) {
                            showStrictModeMiniOnboarding = true
                            return@StrictModeCard
                        }
                        if (!isDailyLimitToggledOn) {
                            Toast.makeText(context, "Turn on Daily Limit first before enabling Strict Mode.", Toast.LENGTH_SHORT).show()
                            return@StrictModeCard
                        }
                        viewModel.setStrictMode(true) { success ->
                            if (success) {
                                Toast.makeText(context, "Strict Mode enabled and locked until tomorrow.", Toast.LENGTH_SHORT).show()
                            }
                        }
                    },
                    onLockedCardClick = {
                        if (!isAppUnlocked) {
                            showStrictModeInfoDialog = true
                        } else if (strictModeDailyState.isLocked) {
                            Toast.makeText(context, "Strict Mode can only be turned off once per day. Locked until tomorrow.", Toast.LENGTH_SHORT).show()
                        }
                    },
                    onDisabledClick = {
                        Toast.makeText(context, "Turn on Daily Limit first before enabling Strict Mode.", Toast.LENGTH_SHORT).show()
                    },
                    modifier = Modifier.tourTarget(TourTargets.STRICT_MODE_CARD, tourCoordinator)
                )
            }
            item {
                TodaysStatusCard(
                    dailyIntentProvider = { dailyIntentState.value },
                    currentReelsProvider = { reelsScrolledTodayState.value },
                    streakStatsProvider = { streakStats },
                    isStrictModeActive = isStrictModeActive,
                    antiDoomscrollingState = antiDoomscrollingState,
                    youtubeShortsState = youtubeShortsAntiDoomscrollingState,
                    modifier = Modifier.tourTarget(TourTargets.LIVE_TODAYS_STATUS, tourCoordinator)
                )
            }
        }

        TicksTopBar(
            title = "Dashboard",
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(
                    start = ReFocusTheme.Dimens.TopBarHorizontalMargin,
                    end = ReFocusTheme.Dimens.TopBarHorizontalMargin,
                    top = ReFocusTheme.Dimens.TopBarTopMargin
                )
        )
    }
    
    // --- Confirmation Dialogs ---

    if (showDailyLimitEntitlementDialog) {
        val isUnauthenticated = operationalMode == OperationalMode.UNAUTHENTICATED_FREE
        DailyLimitEntitlementDialog(
            isUnauthenticated = isUnauthenticated,
            onDismiss = {
                showDailyLimitEntitlementDialog = false
            },
            onPrimaryAction = {
                showDailyLimitEntitlementDialog = false
                if (isUnauthenticated) {
                    onNavigateToLoginForUpgrade()
                } else {
                    onOpenSubscription()
                }
            }
        )
    }

    val pendingBadge by viewModel.pendingCelebrationBadge.collectAsStateWithLifecycle()
    pendingBadge?.let { milestone ->
        CelebrationDialog(
            milestone = milestone,
            onDismiss = {
                viewModel.dismissCelebration(milestone)
            },
            onViewCollection = {
                viewModel.dismissCelebration(milestone)
                onStreakClick()
            }
        )
    }

    if (showStrictModeInfoDialog) {
        val isUnauthenticated = operationalMode == OperationalMode.UNAUTHENTICATED_FREE
        StrictModeInfoDialog(
            onDismissRequest = { showStrictModeInfoDialog = false },
            onGetPremiumClick = {
                showStrictModeInfoDialog = false
                if (isUnauthenticated) {
                    onNavigateToLoginForUpgrade()
                } else {
                    onOpenSubscription()
                }
            }
        )
    }

    if (showDailyLimitExplanation) {
        FeatureExplanationDialog(
            title = "Your scroll, your rules.",
            description = "Set a daily reels limit and Ticks will keep an eye on your scrolling. Once you hit your limit, you'll get a heads-up so you can decide when it's time to log off.",
            icon = Icons.Outlined.Timer,
            extraTip = "Setting a limit helps you stay intentional without having to cut yourself off cold turkey.",
            onDismiss = { showDailyLimitExplanation = false }
        )
    }

    if (showStrictModeExplanation) {
        FeatureExplanationDialog(
            title = "Time to lock in.",
            description = "Strict Mode takes things up a notch. It helps you stick to your scrolling goals by making it harder to ignore your limits and fall back into endless scrolling.",
            icon = Icons.Outlined.Lock,
            extraTip = "Automatic Daily Activation: Tap the circular checkbox on the card to have Strict Mode turn on automatically every morning so you stay locked in effortlessly.",
            onDismiss = { showStrictModeExplanation = false }
        )
    }

    if (showStrictModeMiniOnboarding) {
        StrictModeMiniOnboardingSheet(
            dailyLimit = configuredDailyLimit,
            isDailyLimitEnabled = isDailyLimitToggledOn,
            onDismissRequest = { showStrictModeMiniOnboarding = false },
            onConfigureDailyLimit = {
                showStrictModeMiniOnboarding = false
                Toast.makeText(context, "Set your daily Reels limit above, then tap Strict Mode again.", Toast.LENGTH_LONG).show()
            },
            onConfirmActivate = { scrollingMinutes, cooldownMinutes ->
                showStrictModeMiniOnboarding = false
                viewModel.completeStrictModeOnboarding(scrollingMinutes, cooldownMinutes) { success ->
                    if (success) {
                        Toast.makeText(context, "Strict Mode activated!", Toast.LENGTH_SHORT).show()
                    }
                }
            }
        )
    }

    showAutoDailyFeedback?.let { isEnabled ->
        StrictModeAutoDailyFeedbackDialog(
            isEnabled = isEnabled,
            onDismiss = { showAutoDailyFeedback = null }
        )
    }
}

