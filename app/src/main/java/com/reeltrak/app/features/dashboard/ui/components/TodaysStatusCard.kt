package com.reeltrak.app.features.dashboard.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.reeltrak.app.core.ui.theme.ReFocusColors
import com.reeltrak.app.core.ui.theme.ReFocusTheme
import com.reeltrak.app.features.dashboard.viewmodel.DashboardViewModel.StreakStats
import com.reeltrak.app.services.tracking.AntiDoomscrollingUiState
import kotlin.math.cos
import kotlin.math.sin

enum class ActivityPlatform(val displayName: String, val contentLabel: String) {
    INSTAGRAM_REELS("Instagram Reels", "Reels"),
    YOUTUBE_SHORTS("YouTube Shorts", "Shorts")
}

@Composable
fun TodaysStatusCard(
    dailyIntentProvider: () -> Int,
    currentReelsProvider: () -> Int,
    streakStatsProvider: () -> StreakStats = { StreakStats() },
    isStrictModeActive: Boolean = false,
    antiDoomscrollingState: AntiDoomscrollingUiState = AntiDoomscrollingUiState(),
    youtubeShortsState: AntiDoomscrollingUiState = AntiDoomscrollingUiState(),
    modifier: Modifier = Modifier
) {
    val isDark = ReFocusTheme.colors.isDark
    var selectedPlatform by remember { mutableStateOf(ActivityPlatform.INSTAGRAM_REELS) }
    val activeState = if (selectedPlatform == ActivityPlatform.INSTAGRAM_REELS) {
        antiDoomscrollingState
    } else {
        youtubeShortsState
    }

    Surface(
        onClick = {
            selectedPlatform = if (selectedPlatform == ActivityPlatform.INSTAGRAM_REELS) {
                ActivityPlatform.YOUTUBE_SHORTS
            } else {
                ActivityPlatform.INSTAGRAM_REELS
            }
        },
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = ReFocusColors.surface,
        border = BorderStroke(
            width = 1.dp,
            color = if (isDark) ReFocusColors.borderSubtle else ReFocusColors.divider
        )
    ) {
        AnimatedContent(
            targetState = Pair(isStrictModeActive, selectedPlatform),
            transitionSpec = { fadeIn(tween(250)) togetherWith fadeOut(tween(200)) },
            label = "strict_mode_card_transition"
        ) { (strictActive, platform) ->
            if (strictActive) {
                StrictModeClockContent(state = activeState, platform = platform)
            } else {
                DailyScrollingActivityContent(state = activeState, platform = platform)
            }
        }
    }
}

@Composable
private fun StrictModeClockContent(
    state: AntiDoomscrollingUiState,
    platform: ActivityPlatform = ActivityPlatform.INSTAGRAM_REELS
) {
    val isRestricted = state.isCooldownActive || state.isEjectionPending
    val limitMs = state.viewingTimeLimitMs.coerceAtLeast(1L)
    val rawProgress = if (isRestricted) {
        1f
    } else {
        (state.accumulatedViewingTimeMs.toFloat() / limitMs.toFloat()).coerceIn(0f, 1f)
    }

    val animatedProgress by animateFloatAsState(
        targetValue = rawProgress,
        animationSpec = tween(durationMillis = 450, easing = LinearEasing),
        label = "clock_hand_progress"
    )

    val ringColor by animateColorAsState(
        targetValue = when {
            isRestricted -> ReFocusColors.error
            rawProgress >= 0.75f -> ReFocusColors.warning
            else -> ReFocusColors.accent
        },
        animationSpec = tween(300),
        label = "clock_ring_color"
    )

    val statusTitle = when {
        isRestricted -> "Break Enforced"
        rawProgress >= 0.75f -> "Slow Down"
        state.isCurrentlyViewing || rawProgress > 0f -> "Session Active"
        else -> "Strict Mode Ready"
    }

    val statusMessage = when {
        isRestricted -> "You're locked out of ${platform.contentLabel} for a bit. Time for a break."
        rawProgress >= 0.75f -> "You've been scrolling ${platform.contentLabel} for a while. Keep going and you'll need a break."
        state.isCurrentlyViewing || rawProgress > 0f -> "Keep your ${platform.contentLabel} scrolling intentional."
        else -> "${platform.displayName} • Strict Mode is watching."
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(20.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        MinimalAntiDoomscrollingClock(
            progress = animatedProgress,
            isRestricted = isRestricted,
            accentColor = ringColor,
            modifier = Modifier.size(64.dp)
        )

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = statusTitle,
                style = MaterialTheme.typography.titleMedium.copy(
                    fontWeight = FontWeight.SemiBold
                ),
                color = if (isRestricted) ReFocusColors.error else ReFocusColors.textPrimary
            )
            Text(
                text = statusMessage,
                style = MaterialTheme.typography.bodySmall,
                color = ReFocusColors.textSecondary
            )
        }
    }
}

@Composable
private fun MinimalAntiDoomscrollingClock(
    progress: Float,
    isRestricted: Boolean,
    accentColor: Color,
    modifier: Modifier = Modifier
) {
    val trackColor = ReFocusColors.surfaceElevated
    val handColor = if (isRestricted) ReFocusColors.error else accentColor
    val tickColor = ReFocusColors.textSecondary.copy(alpha = 0.45f)

    Box(
        modifier = modifier,
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val strokeWidth = 5.dp.toPx()
            val radius = (size.minDimension - strokeWidth) / 2f
            val center = Offset(size.width / 2f, size.height / 2f)

            // Base circular track
            drawCircle(
                color = trackColor,
                radius = radius,
                center = center,
                style = Stroke(width = strokeWidth)
            )

            // Progress arc starting from 12 o'clock (-90 deg)
            drawArc(
                color = accentColor.copy(alpha = if (isRestricted) 0.35f else 0.85f),
                startAngle = -90f,
                sweepAngle = progress * 360f,
                useCenter = false,
                style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
            )

            // Subtle 12 o'clock tick mark (no numbers)
            val tickStart = Offset(center.x, center.y - radius + strokeWidth * 0.6f)
            val tickEnd = Offset(center.x, center.y - radius + strokeWidth * 1.4f)
            drawLine(
                color = tickColor,
                start = tickStart,
                end = tickEnd,
                strokeWidth = 2.dp.toPx(),
                cap = StrokeCap.Round
            )

            // Clock hand starting at 12 o'clock (-90 deg)
            val angleRad = Math.toRadians((progress * 360.0) - 90.0)
            val handLength = radius * 0.62f
            val handEnd = Offset(
                x = center.x + (handLength * cos(angleRad)).toFloat(),
                y = center.y + (handLength * sin(angleRad)).toFloat()
            )
            drawLine(
                color = handColor,
                start = center,
                end = handEnd,
                strokeWidth = 2.5.dp.toPx(),
                cap = StrokeCap.Round
            )

            // Center pivot dot
            drawCircle(
                color = handColor,
                radius = 3.dp.toPx(),
                center = center
            )
        }

        if (isRestricted) {
            Icon(
                imageVector = Icons.Default.Lock,
                contentDescription = "Restricted",
                tint = ReFocusColors.error.copy(alpha = 0.25f),
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@Composable
private fun DailyScrollingActivityContent(
    state: AntiDoomscrollingUiState,
    platform: ActivityPlatform = ActivityPlatform.INSTAGRAM_REELS
) {
    val totalMs = state.dailyScrollingDurationMs.coerceAtLeast(0L)
    val totalMinutes = totalMs / 60_000L

    val recommendation: String? = when {
        totalMinutes >= 60L -> "A lot of ${platform.contentLabel} today. Maybe give yourself a break."
        totalMinutes >= 30L -> "You've been spending a lot of time on ${platform.contentLabel} today. Time to take back control."
        totalMinutes >= 15L -> "Your ${platform.contentLabel} scrolling time is adding up. Maybe turn Strict Mode on."
        else -> null
    }

    val durationText = formatDuration(totalMs)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = ReFocusColors.accentSoft,
                modifier = Modifier.size(48.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Default.Schedule,
                        contentDescription = "Daily Scrolling Activity",
                        tint = ReFocusColors.accent,
                        modifier = Modifier.size(24.dp)
                    )
                }
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Today's ${platform.displayName}",
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontWeight = FontWeight.SemiBold
                    ),
                    color = ReFocusColors.textPrimary
                )
                Text(
                    text = if (state.isCurrentlyViewing) "Live session in progress" else "Cumulative ${platform.contentLabel} time today",
                    style = MaterialTheme.typography.bodySmall,
                    color = ReFocusColors.textSecondary
                )
            }

            Text(
                text = durationText,
                style = MaterialTheme.typography.titleMedium.copy(
                    fontWeight = FontWeight.Bold
                ),
                color = ReFocusColors.textPrimary
            )
        }

        if (recommendation != null) {
            HorizontalDivider(
                color = ReFocusColors.divider,
                thickness = 1.dp
            )
            Text(
                text = recommendation,
                style = MaterialTheme.typography.bodySmall,
                color = if (totalMinutes >= 30L) ReFocusColors.warning else ReFocusColors.textSecondary
            )
        }
    }
}

private fun formatDuration(durationMs: Long): String {
    val totalSeconds = (durationMs / 1000L).coerceAtLeast(0L)
    val hours = totalSeconds / 3600L
    val minutes = (totalSeconds % 3600L) / 60L
    val seconds = totalSeconds % 60L
    return when {
        hours > 0L -> String.format("%dh %02dm", hours, minutes)
        else -> String.format("%dm %02ds", minutes, seconds)
    }
}
