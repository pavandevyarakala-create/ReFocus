package com.reeltrak.app.features.dashboard.ui.components

import androidx.compose.animation.*
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.reeltrak.app.core.ui.components.TicksCard
import com.reeltrak.app.core.ui.components.TicksMetricDisplay
import com.reeltrak.app.core.ui.components.TicksStatusBadge
import com.reeltrak.app.core.ui.theme.TicksTheme
import com.reeltrak.app.features.dashboard.viewmodel.DashboardViewModel.StreakStats

/**
 * HeroProgressCard — Primary Anchor of the Ticks Dashboard.
 *
 * Implements the refined Ticks minimal premium design language:
 * - Editorial numerical typography using tabular figures (tnum).
 * - Meaningful status indicator showing active tracking status without alarmist elements.
 * - Clean streak presentation with independent milestone badge (including Seedling).
 * - Balanced spacing and layout with all progress bars and "Limit Exceeded" elements removed.
 * - Preserves all existing parameters, callbacks, and underlying tracking logic.
 */
@Composable
fun HeroProgressCard(
    dailyIntentProvider: () -> Int,
    currentReelsProvider: () -> Int,
    streakStatsProvider: () -> StreakStats = { StreakStats() },
    isLimitLocked: Boolean = false,
    isSaving: Boolean = false,
    isEntitled: Boolean = true,
    isDailyLimitEnabled: Boolean = true,
    isStrictModeOn: Boolean = false,
    onToggleDailyLimit: (Boolean) -> Unit = {},
    onSaveGoal: (Int) -> Unit = {},
    onDailyLimitLockedClick: () -> Unit = {},
    onStreakClick: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val dailyIntent = dailyIntentProvider()
    val currentReels = currentReelsProvider()
    val streakStats = streakStatsProvider()
    val colors = TicksTheme.colors

    val isNotSet = dailyIntent == -1
    val isNoLimit = dailyIntent <= 0

    val isOverLimit = !isNoLimit && currentReels > dailyIntent
    val progressFraction = if (!isNoLimit && dailyIntent > 0) {
        (currentReels.toFloat() / dailyIntent.toFloat()).coerceAtLeast(0f)
    } else {
        0f
    }
    val isNearLimit = !isNoLimit && !isOverLimit && progressFraction >= 0.85f
    val remainingReels = if (!isNoLimit && dailyIntent > 0) (dailyIntent - currentReels).coerceAtLeast(0) else 0

    // Status indicator badge: The "Limit Exceeded" and "Open Tracking" clutter elements are removed from presentation
    val statusText = when {
        isOverLimit -> null // "Limit Exceeded" presentation element removed
        isNotSet || isNoLimit -> null // "Open Tracking" clutter badge removed to keep card clean and minimal
        isNearLimit -> "$remainingReels remaining"
        currentReels == 0 -> "Clean Slate"
        else -> null
    }

    val statusColor = when {
        isNearLimit -> colors.warning
        isNoLimit -> colors.textSecondary
        else -> colors.accent
    }

    val statusBgColor = when {
        isNearLimit -> colors.warning.copy(alpha = 0.12f)
        isNoLimit -> colors.surfaceSoft
        else -> colors.accentSoft
    }

    // Subtitle text: clean informative context without technical jargon or alarmist wording
    val subtitleText = when {
        isNoLimit -> if (currentReels == 0) "No reels scrolled yet today. Fresh start." else "$currentReels scrolled today • Scroll at your own pace"
        currentReels == 0 -> "No reels scrolled yet today. Fresh start."
        isOverLimit -> if (dailyIntent > 0) "$currentReels reels scrolled today" else "Active daily tracking"
        isNearLimit -> "Approaching daily threshold • Caution advised"
        else -> "$remainingReels reels remaining before daily cutoff"
    }

    // Determine current level badge milestone. Seedling (Beginner) is displayed as an independent badge (milestone 0)
    val earnedMilestone = when {
        streakStats.disciplineLevel == "Legend" || streakStats.currentStreak >= 365 || streakStats.badge365UnlockTime > 0L -> 365
        streakStats.disciplineLevel == "Master" || streakStats.currentStreak >= 100 || streakStats.badge100UnlockTime > 0L -> 100
        streakStats.disciplineLevel == "Disciplined" || streakStats.currentStreak >= 50 || streakStats.badge50UnlockTime > 0L -> 50
        streakStats.disciplineLevel == "Consistent" || streakStats.currentStreak >= 30 || streakStats.badge30UnlockTime > 0L -> 30
        streakStats.disciplineLevel == "Focused" || streakStats.currentStreak >= 7 || streakStats.badge7UnlockTime > 0L -> 7
        else -> 0 // Seedling (Beginner level badge)
    }

    TicksCard(
        modifier = modifier.fillMaxWidth(),
        isElevated = true,
        contentPadding = PaddingValues(20.dp)
    ) {
        // Upper Section: Header Row with Section Label & Status Badge
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "Today's scrolling",
                style = TicksTheme.Typography.SectionHeader,
                color = colors.textSecondary
            )

            if (statusText != null) {
                TicksStatusBadge(
                    text = statusText,
                    statusColor = statusColor,
                    backgroundColor = statusBgColor
                )
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        // Hero Metric Row
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            TicksMetricDisplay(
                value = "$currentReels",
                unit = if (currentReels == 1) "reel" else "reels",
                denominator = if (!isNoLimit) "$dailyIntent" else null,
                valueColor = colors.textPrimary
            )

            Text(
                text = subtitleText,
                style = TicksTheme.Typography.BodySmall,
                color = colors.textSecondary
            )
        }

        Spacer(modifier = Modifier.height(18.dp))

        HorizontalDivider(
            color = colors.divider,
            thickness = 1.dp
        )

        Spacer(modifier = Modifier.height(14.dp))

        // Lower Section: Current Streak & Independent Milestone Badge (including Seedling)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(TicksTheme.Dimens.ShapeSm)
                .clickable(onClick = onStreakClick)
                .padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = "Current streak",
                    style = TicksTheme.Typography.SectionHeader,
                    color = colors.textSecondary
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    androidx.compose.animation.AnimatedContent(
                        targetState = streakStats.currentStreak,
                        transitionSpec = {
                            (androidx.compose.animation.slideInVertically(
                                initialOffsetY = { fullHeight -> (fullHeight * 0.35f).toInt() },
                                animationSpec = androidx.compose.animation.core.tween(220)
                            ) + androidx.compose.animation.fadeIn(
                                animationSpec = androidx.compose.animation.core.tween(220)
                            )).togetherWith(
                                androidx.compose.animation.slideOutVertically(
                                    targetOffsetY = { fullHeight -> (-fullHeight * 0.35f).toInt() },
                                    animationSpec = androidx.compose.animation.core.tween(220)
                                ) + androidx.compose.animation.fadeOut(
                                    animationSpec = androidx.compose.animation.core.tween(120)
                                )
                            )
                        },
                        label = "streakCountAnim",
                        modifier = Modifier.alignByBaseline()
                    ) { count ->
                        Text(
                            text = "$count",
                            style = TicksTheme.Typography.NumberMedium.copy(fontSize = 24.sp),
                            color = colors.textPrimary
                        )
                    }
                    Text(
                        text = if (streakStats.currentStreak == 1) "day" else "days",
                        style = TicksTheme.Typography.BodyMedium,
                        color = colors.textSecondary,
                        modifier = Modifier.alignByBaseline()
                    )
                }
            }

            AchievementBadge(
                milestone = earnedMilestone,
                isUnlocked = true,
                size = 48.dp
            )
        }
    }
}
