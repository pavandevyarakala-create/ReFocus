package com.reeltrak.app.core.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.DateRange
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.reeltrak.app.core.ui.theme.ReFocusColors
import com.reeltrak.app.core.ui.theme.ReFocusFloatingPillCta
import com.reeltrak.app.core.ui.theme.ReFocusTheme
import com.reeltrak.app.core.ui.theme.specularBorder

enum class LockedFeature(
    val title: String,
    val icon: ImageVector,
    val subtitle: String,
    val description: String,
    val highlights: List<String>
) {
    ANALYTICS(
        title = "Analytics",
        icon = Icons.Outlined.BarChart,
        subtitle = "Detailed Usage Insights",
        description = "Understand your scrolling habits with daily averages, lifetime metrics, and weekly activity charts.",
        highlights = listOf(
            "Lifetime reels watched and daily rolling averages",
            "Weekly activity patterns and trends",
            "Highest single day and historical comparisons"
        )
    ),
    CALENDAR(
        title = "Calendar & Streaks",
        icon = Icons.Outlined.DateRange,
        subtitle = "Streaks and Habit Calendar",
        description = "Track your daily consistency, build streaks, and celebrate steady progress over time.",
        highlights = listOf(
            "Full monthly habit calendar and activity grid",
            "Continuous focus streaks and milestone tracking",
            "Achievement badges (7, 30, 50, 100, 365 Days)"
        )
    )
}

/**
 * Editorial Locked Feature Screen.
 *
 * Rendered when a non-entitled (Free) user views the Analytics or Calendar tabs.
 *
 * CRITICAL ACCESS & PRIVACY RULE:
 * This composable receives ZERO analytics or calendar data and triggers ZERO repository/network fetches.
 * It strictly displays an intentional, premium upgrade invitation adhering to the Ticks Light aesthetic.
 */
@Composable
fun LockedFeatureScreen(
    feature: LockedFeature,
    onUpgradeClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = ReFocusTheme.colors
    val containerShape = RoundedCornerShape(24.dp)

    Surface(
        modifier = modifier.fillMaxSize(),
        color = ReFocusColors.background
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(
                        start = 24.dp,
                        end = 24.dp,
                        top = ReFocusTheme.Dimens.TopBarContentTopOffset,
                        bottom = 24.dp
                    ),
                verticalArrangement = Arrangement.SpaceBetween,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    // Feature Hero Container
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .shadow(
                                elevation = 2.dp,
                                shape = containerShape,
                                ambientColor = colors.shadowAmbient,
                                spotColor = colors.shadowSpot
                            )
                            .clip(containerShape)
                            .background(colors.surface)
                            .border(specularBorder(strokeWidth = 1.dp, shape = containerShape), containerShape)
                            .padding(24.dp)
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            // Subdued Premium Pill inside Card
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(colors.accentSoft)
                                    .border(1.dp, colors.accent.copy(alpha = 0.25f), RoundedCornerShape(999.dp))
                                    .padding(horizontal = 12.dp, vertical = 5.dp)
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        imageVector = Icons.Default.Lock,
                                        contentDescription = null,
                                        tint = colors.accentText,
                                        modifier = Modifier.size(12.dp)
                                    )
                                    Spacer(modifier = Modifier.width(5.dp))
                                    Text(
                                        text = "Ticks Premium",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = colors.accentText
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.height(18.dp))

                            // Icon Disk with subtle accent aura
                            Box(
                                modifier = Modifier
                                    .size(64.dp)
                                    .clip(CircleShape)
                                    .background(colors.accentSoft)
                                    .border(1.dp, colors.accent.copy(alpha = 0.35f), CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = feature.icon,
                                    contentDescription = null,
                                    tint = colors.accentText,
                                    modifier = Modifier.size(32.dp)
                                )
                            }

                            Spacer(modifier = Modifier.height(18.dp))

                            Text(
                                text = feature.subtitle,
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                textAlign = TextAlign.Center,
                                color = colors.textPrimary
                            )

                            Spacer(modifier = Modifier.height(8.dp))

                            Text(
                                text = feature.description,
                                style = MaterialTheme.typography.bodyMedium,
                                textAlign = TextAlign.Center,
                                lineHeight = 22.sp,
                                color = colors.textSecondary
                            )

                            Spacer(modifier = Modifier.height(24.dp))

                            // Highlight checklist
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                feature.highlights.forEach { highlight ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(20.dp)
                                                .clip(CircleShape)
                                                .background(colors.accentSoft),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Check,
                                                contentDescription = null,
                                                tint = colors.accentText,
                                                modifier = Modifier.size(13.dp)
                                            )
                                        }
                                        Spacer(modifier = Modifier.width(12.dp))
                                        Text(
                                            text = highlight,
                                            style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.5.sp),
                                            fontWeight = FontWeight.Medium,
                                            color = colors.textPrimary
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(24.dp))

                // Bottom Action Area
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    ReFocusFloatingPillCta(
                        text = "Unlock with Premium",
                        icon = Icons.Default.Lock,
                        onClick = onUpgradeClick,
                        modifier = Modifier.fillMaxWidth()
                    )

                    Spacer(modifier = Modifier.height(10.dp))

                    Text(
                        text = "7-day intro access for ₹2 • Cancel anytime",
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.textMuted,
                        textAlign = TextAlign.Center
                    )
                }
            }

            ReFocusTopBar(
                title = feature.title,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(
                        start = ReFocusTheme.Dimens.TopBarHorizontalMargin,
                        end = ReFocusTheme.Dimens.TopBarHorizontalMargin,
                        top = ReFocusTheme.Dimens.TopBarTopMargin
                    )
            )
        }
    }
}
