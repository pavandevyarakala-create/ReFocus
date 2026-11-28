package com.reeltrak.app.features.dashboard.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.reeltrak.app.core.ui.theme.ReFocusColors
import com.reeltrak.app.domain.models.StrictModeDailyState

@Composable
fun StrictModeCard(
    dailyState: StrictModeDailyState,
    isEntitled: Boolean = true,
    isDailyLimitEnabled: Boolean = true,
    isLoading: Boolean = false,
    isAutoDailyEnabled: Boolean = false,
    onToggleAutoDaily: (Boolean) -> Unit = {},
    onCardClick: () -> Unit = {},
    onTurnOffClick: () -> Unit = {},
    onReactivateClick: () -> Unit = {},
    onLockedCardClick: () -> Unit = {},
    onDisabledClick: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val strictCardShape = RoundedCornerShape(16.dp)
    Card(
        modifier = modifier
            .fillMaxWidth()
            .shadow(
                elevation = 2.dp,
                shape = strictCardShape,
                ambientColor = ReFocusColors.shadowAmbient,
                spotColor = ReFocusColors.shadowSpot
            )
            .clickable(enabled = !isLoading) {
                if (!isEntitled) {
                    onLockedCardClick()
                } else {
                    onCardClick()
                }
            },
        shape = strictCardShape,
        colors = CardDefaults.cardColors(containerColor = ReFocusColors.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        border = BorderStroke(1.dp, ReFocusColors.border)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 13.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 12.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "Strict Mode",
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp
                        ),
                        color = ReFocusColors.textPrimary
                    )

                    if (!isEntitled) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(ReFocusColors.accent.copy(alpha = 0.12f))
                                .border(BorderStroke(1.dp, ReFocusColors.accent.copy(alpha = 0.25f)), RoundedCornerShape(6.dp))
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Outlined.Lock,
                                    contentDescription = "Premium feature",
                                    modifier = Modifier.size(11.dp),
                                    tint = ReFocusColors.accentText
                                )
                                Spacer(modifier = Modifier.width(3.dp))
                                Text(
                                    text = "Premium",
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold
                                    ),
                                    color = ReFocusColors.accentText
                                )
                            }
                        }
                    } else if (dailyState == StrictModeDailyState.REACTIVATED_LOCKED) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(ReFocusColors.surfaceStrong)
                                .border(BorderStroke(1.dp, ReFocusColors.border), RoundedCornerShape(6.dp))
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Outlined.Lock,
                                    contentDescription = "Locked for today",
                                    modifier = Modifier.size(11.dp),
                                    tint = ReFocusColors.textSecondary
                                )
                                Spacer(modifier = Modifier.width(3.dp))
                                Text(
                                    text = "Locked",
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold
                                    ),
                                    color = ReFocusColors.textSecondary
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(2.dp))

                val subtitle = when {
                    !isEntitled -> "Auto-closes apps at limit • Premium feature"
                    isLoading -> "Loading..."
                    dailyState == StrictModeDailyState.REACTIVATED_LOCKED -> "Enforcement active • Locked until tomorrow"
                    dailyState == StrictModeDailyState.DISABLED_TODAY -> "Off for today • Toggle to enable (will lock)"
                    else -> "Enforcement active • You can turn this off once today"
                }

                val subtitleColor = when {
                    !isEntitled -> ReFocusColors.textMuted
                    dailyState == StrictModeDailyState.REACTIVATED_LOCKED -> ReFocusColors.textMuted
                    dailyState == StrictModeDailyState.DISABLED_TODAY -> ReFocusColors.warningText
                    else -> if (ReFocusColors.isDark) ReFocusColors.accentHighlight else ReFocusColors.accentDark
                }

                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall.copy(
                        fontSize = 11.5.sp,
                        lineHeight = 15.sp
                    ),
                    color = subtitleColor
                )
            }

            // Right side control: Lock indicator for free users, or daily lifecycle controls for entitled users
            if (!isEntitled) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(ReFocusColors.surfaceStrong)
                        .border(BorderStroke(1.dp, ReFocusColors.border), RoundedCornerShape(8.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Lock,
                        contentDescription = "Strict Mode locked. Tap to view details.",
                        modifier = Modifier.size(16.dp),
                        tint = ReFocusColors.textMuted
                    )
                }
            } else {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    CircularCheckbox(
                        checked = isAutoDailyEnabled,
                        onCheckedChange = onToggleAutoDaily,
                        enabled = !isLoading
                    )

                    when (dailyState) {
                        StrictModeDailyState.ACTIVE_INTERACTIVE -> {
                            Switch(
                                checked = true,
                                onCheckedChange = { onTurnOffClick() },
                                enabled = !isLoading,
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = ReFocusColors.textInverse,
                                    checkedTrackColor = ReFocusColors.accent,
                                    checkedBorderColor = ReFocusColors.accent
                                )
                            )
                        }

                        StrictModeDailyState.DISABLED_TODAY -> {
                            Switch(
                                checked = false,
                                onCheckedChange = { if (it) onReactivateClick() },
                                enabled = !isLoading,
                                colors = SwitchDefaults.colors(
                                    uncheckedThumbColor = ReFocusColors.textMuted,
                                    uncheckedTrackColor = ReFocusColors.surfaceSoft,
                                    uncheckedBorderColor = ReFocusColors.border
                                )
                            )
                        }

                        StrictModeDailyState.REACTIVATED_LOCKED -> {
                            Switch(
                                checked = true,
                                onCheckedChange = {},
                                enabled = false,
                                colors = SwitchDefaults.colors(
                                    disabledCheckedThumbColor = ReFocusColors.textInverse.copy(alpha = 0.85f),
                                    disabledCheckedTrackColor = ReFocusColors.accent.copy(alpha = 0.55f),
                                    disabledCheckedBorderColor = ReFocusColors.border
                                )
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Minimalist circular checkbox controlling the daily automatic activation of Strict Mode.
 * Keep visually subtle and consistent with the design system.
 */
@Composable
fun CircularCheckbox(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    val checkColor = ReFocusColors.accent
    val borderColor = if (checked) checkColor else ReFocusColors.border
    val bgColor = if (checked) checkColor else Color.Transparent

    Box(
        modifier = modifier
            .size(48.dp)
            .clip(CircleShape)
            .clickable(
                enabled = enabled,
                role = Role.Checkbox,
                onClickLabel = "Toggle daily automatic Strict Mode activation"
            ) { onCheckedChange(!checked) }
            .semantics(mergeDescendants = true) {
                stateDescription = if (checked) "Daily auto-activation enabled" else "Daily auto-activation disabled"
            },
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .size(22.dp)
                .clip(CircleShape)
                .background(bgColor)
                .border(BorderStroke(1.5.dp, borderColor), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            if (checked) {
                Icon(
                    imageVector = Icons.Outlined.Check,
                    contentDescription = null,
                    tint = ReFocusColors.onAccent,
                    modifier = Modifier.size(14.dp)
                )
            }
        }
    }
}

/**
 * Backward-compatible overload for StrictModeCard.
 */
@Composable
fun StrictModeCard(
    isStrictModeEnabled: Boolean,
    isLocked: Boolean,
    isEntitled: Boolean = true,
    isDailyLimitEnabled: Boolean = true,
    isLoading: Boolean = false,
    isAutoDailyEnabled: Boolean = false,
    onToggleAutoDaily: (Boolean) -> Unit = {},
    onCardClick: () -> Unit = {},
    onToggleStrictMode: (Boolean) -> Unit = {},
    onLockedCardClick: () -> Unit = {},
    onDisabledClick: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val dailyState = when {
        isLocked && isStrictModeEnabled -> StrictModeDailyState.REACTIVATED_LOCKED
        !isStrictModeEnabled -> StrictModeDailyState.DISABLED_TODAY
        else -> StrictModeDailyState.ACTIVE_INTERACTIVE
    }

    StrictModeCard(
        dailyState = dailyState,
        isEntitled = isEntitled,
        isDailyLimitEnabled = isDailyLimitEnabled,
        isLoading = isLoading,
        isAutoDailyEnabled = isAutoDailyEnabled,
        onToggleAutoDaily = onToggleAutoDaily,
        onCardClick = onCardClick,
        onTurnOffClick = { onToggleStrictMode(false) },
        onReactivateClick = { onToggleStrictMode(true) },
        onLockedCardClick = onLockedCardClick,
        onDisabledClick = onDisabledClick,
        modifier = modifier
    )
}
