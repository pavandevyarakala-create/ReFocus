package com.reeltrak.app.core.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.reeltrak.app.core.ui.theme.GenesisTheme
import com.reeltrak.app.core.ui.theme.SoraFontFamily
import com.reeltrak.app.core.ui.theme.TicksTheme
import com.reeltrak.app.core.ui.theme.tactilePress

/**
 * TicksCard — Baseline Card Surface.
 *
 * Implements a quiet, premium physical container:
 * - Subtle specular border hairline.
 * - Layered ambient and contact drop shadows.
 * - Optional chronometer tick notch on the upper edge.
 */
@Composable
fun TicksCard(
    modifier: Modifier = Modifier,
    shape: Shape = TicksTheme.Dimens.ShapeCard,
    isElevated: Boolean = false,
    showTickNotch: Boolean = false,
    onClick: (() -> Unit)? = null,
    border: BorderStroke? = null,
    contentPadding: PaddingValues = PaddingValues(TicksTheme.Dimens.CardPadding),
    content: @Composable ColumnScope.() -> Unit
) {
    val colors = TicksTheme.colors
    val interactionSource = remember { MutableInteractionSource() }

    val backgroundColor = if (isElevated) colors.surfaceElevated else colors.surface
    val effectiveBorder = border ?: BorderStroke(
        width = TicksTheme.Dimens.HairlineWidth,
        color = colors.border
    )

    val shadowElevation = if (isElevated) TicksTheme.Dimens.ElevationLow else TicksTheme.Dimens.ElevationLow

    Box(
        modifier = modifier
            .fillMaxWidth()
            .shadow(
                elevation = shadowElevation,
                shape = shape,
                ambientColor = colors.shadowAmbient,
                spotColor = colors.shadowSpot
            )
            .clip(shape)
            .background(backgroundColor)
            .border(effectiveBorder, shape)
            .then(
                if (onClick != null) {
                    Modifier
                        .tactilePress(interactionSource = interactionSource)
                        .clickable(
                            interactionSource = interactionSource,
                            indication = null,
                            onClick = onClick
                        )
                } else {
                    Modifier
                }
            )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(contentPadding)
        ) {
            content()
        }

        // Optional upper-edge precision chronometer tick notch
        if (showTickNotch) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .width(18.dp)
                    .height(2.5.dp)
                    .clip(RoundedCornerShape(bottomStart = 2.dp, bottomEnd = 2.dp))
                    .background(colors.accent.copy(alpha = 0.85f))
            )
        }
    }
}

/**
 * TicksTopBar — Floating Persistent Navigation Header.
 *
 * Left: Screen Name / Back navigation.
 * Right: "Ticks" brand identifier with an active cadence pip.
 */
@Composable
fun TicksTopBar(
    title: String,
    modifier: Modifier = Modifier,
    onBackClick: (() -> Unit)? = null,
    trailingContent: (@Composable () -> Unit)? = null
) {
    val colors = TicksTheme.colors
    val shape = TicksTheme.Dimens.TopBarShape

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(TicksTheme.Dimens.TopBarHeight)
            .shadow(
                elevation = TicksTheme.Dimens.ElevationMedium,
                shape = shape,
                ambientColor = colors.shadowAmbient.copy(alpha = 0.12f),
                spotColor = colors.shadowSpot.copy(alpha = 0.12f)
            )
            .clip(shape)
            .background(colors.surface)
            .border(TicksTheme.Dimens.HairlineSubtle, shape)
            .padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            // LEFT: Back button + Title
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (onBackClick != null) {
                    IconButton(
                        onClick = onBackClick,
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back",
                            tint = colors.textPrimary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                Text(
                    text = title,
                    style = TicksTheme.Typography.CardTitle.copy(
                        fontWeight = FontWeight.SemiBold,
                        color = colors.textPrimary
                    )
                )
            }

            // RIGHT: Trailing action OR "Ticks" brand wordmark with horology pip
            if (trailingContent != null) {
                trailingContent()
            } else {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(5.dp)
                            .clip(RoundedCornerShape(1.dp))
                            .background(colors.accent)
                    )
                    Text(
                        text = "ticks",
                        style = TicksTheme.Typography.SectionHeader.copy(
                            letterSpacing = 0.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.textSecondary
                        )
                    )
                }
            }
        }
    }
}

/**
 * TicksMetricDisplay — Expressive Numerical Presentation.
 *
 * Renders counts, hours, streaks, and targets with tabular figures to eliminate text jitter.
 */
@Composable
fun TicksMetricDisplay(
    value: String,
    modifier: Modifier = Modifier,
    denominator: String? = null,
    unit: String? = null,
    valueStyle: androidx.compose.ui.text.TextStyle = TicksTheme.Typography.NumberHero,
    valueColor: Color = TicksTheme.colors.textPrimary
) {
    val colors = TicksTheme.colors

    Row(
        modifier = modifier,
        verticalAlignment = Alignment.Bottom,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        AnimatedContent(
            targetState = value,
            transitionSpec = {
                (slideInVertically(
                    initialOffsetY = { fullHeight -> (fullHeight * 0.35f).toInt() },
                    animationSpec = tween(durationMillis = TicksTheme.Motion.DurationFast, easing = TicksTheme.Motion.EaseOut)
                ) + fadeIn(
                    animationSpec = tween(durationMillis = TicksTheme.Motion.DurationFast)
                )).togetherWith(
                    slideOutVertically(
                        targetOffsetY = { fullHeight -> (-fullHeight * 0.35f).toInt() },
                        animationSpec = tween(durationMillis = TicksTheme.Motion.DurationFast, easing = TicksTheme.Motion.EaseIn)
                    ) + fadeOut(
                        animationSpec = tween(durationMillis = TicksTheme.Motion.DurationInstant)
                    )
                )
            },
            label = "ticksMetricAnim",
            modifier = Modifier.align(Alignment.Bottom)
        ) { animatedValue ->
            Text(
                text = animatedValue,
                style = valueStyle,
                color = valueColor
            )
        }

        if (!denominator.isNullOrBlank()) {
            Text(
                text = "/ $denominator",
                style = TicksTheme.Typography.NumberDenominator,
                color = colors.textMuted,
                modifier = Modifier
                    .align(Alignment.Bottom)
                    .padding(bottom = 6.dp)
            )
        }

        if (!unit.isNullOrBlank()) {
            Text(
                text = unit,
                style = TicksTheme.Typography.BodyMedium.copy(
                    fontWeight = FontWeight.Medium,
                    color = colors.textSecondary
                ),
                modifier = Modifier
                    .align(Alignment.Bottom)
                    .padding(start = 2.dp, bottom = 6.dp)
            )
        }
    }
}

/**
 * TicksProgressBar — Precision Linear Cadence Bar.
 *
 * Visualizes progress toward daily limit with subtle tick marks dividing quadrants (25%, 50%, 75%, 100%).
 */
@Composable
fun TicksProgressBar(
    progressFraction: Float,
    modifier: Modifier = Modifier,
    isOverLimit: Boolean = false,
    height: Dp = 8.dp
) {
    val colors = TicksTheme.colors
    val clampedFraction = progressFraction.coerceIn(0f, 1f)

    val animatedFraction by animateFloatAsState(
        targetValue = clampedFraction,
        animationSpec = tween(durationMillis = 400, easing = FastOutSlowInEasing),
        label = "ticksProgressAnim"
    )

    val fillColor = when {
        isOverLimit -> colors.warning
        progressFraction >= 0.85f -> colors.warning
        else -> colors.progress
    }

    val trackColor = colors.progressTrack
    val tickColor = colors.borderSubtle

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .clip(RoundedCornerShape(999.dp))
            .background(trackColor)
    ) {
        // Active filled progress
        Box(
            modifier = Modifier
                .fillMaxHeight()
                .fillMaxWidth(animatedFraction)
                .clip(RoundedCornerShape(999.dp))
                .background(fillColor)
        )

        // Precision tick indices drawn on top of the track (at 25%, 50%, 75%)
        Canvas(modifier = Modifier.fillMaxSize()) {
            val markWidth = 1.dp.toPx()
            val markYStart = 0f
            val markYEnd = size.height

            listOf(0.25f, 0.5f, 0.7f, 0.75f).forEach { fraction ->
                val x = size.width * fraction
                drawLine(
                    color = tickColor,
                    start = Offset(x, markYStart),
                    end = Offset(x, markYEnd),
                    strokeWidth = markWidth
                )
            }
        }
    }
}

/**
 * TicksButton — High-Tactile Primary / Secondary Button.
 *
 * Implements smooth spring compression, loading states, and high-contrast typography.
 */
@Composable
fun TicksButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    isPrimary: Boolean = true,
    isLoading: Boolean = false,
    enabled: Boolean = true,
    icon: ImageVector? = null,
    height: Dp = 50.dp
) {
    val colors = TicksTheme.colors
    val interactionSource = remember { MutableInteractionSource() }
    val shape = TicksTheme.Dimens.ShapeSm

    val containerColor = when {
        !enabled -> colors.surfaceSoft
        isPrimary -> colors.accent
        else -> colors.surfaceElevated
    }

    val contentColor = when {
        !enabled -> colors.textDisabled
        isPrimary -> colors.textInverse
        else -> colors.textPrimary
    }

    val borderStroke = when {
        !enabled -> BorderStroke(TicksTheme.Dimens.HairlineWidth, colors.borderSubtle)
        isPrimary -> null
        else -> BorderStroke(TicksTheme.Dimens.HairlineWidth, colors.border)
    }

    Box(
        modifier = modifier
            .height(height)
            .shadow(
                elevation = if (enabled && isPrimary) TicksTheme.Dimens.ElevationLow else 0.dp,
                shape = shape,
                ambientColor = colors.shadowAmbient,
                spotColor = colors.shadowSpot
            )
            .clip(shape)
            .background(containerColor)
            .then(if (borderStroke != null) Modifier.border(borderStroke, shape) else Modifier)
            .tactilePress(interactionSource = interactionSource, enabled = enabled && !isLoading)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                enabled = enabled && !isLoading,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        AnimatedContent(
            targetState = isLoading,
            transitionSpec = { fadeIn(tween(150)) togetherWith fadeOut(tween(150)) },
            label = "ticksButtonState"
        ) { loading ->
            if (loading) {
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    strokeWidth = 2.dp,
                    color = contentColor
                )
            } else {
                Row(
                    modifier = Modifier.padding(horizontal = 18.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    if (icon != null) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = contentColor,
                            modifier = Modifier.size(17.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                    }
                    Text(
                        text = text,
                        style = TicksTheme.Typography.Button,
                        color = contentColor,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }
    }
}

/**
 * TicksPillButton — Slim Capsule Button.
 */
@Composable
fun TicksPillButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    isSelected: Boolean = false,
    icon: ImageVector? = null,
    height: Dp = 38.dp
) {
    val colors = TicksTheme.colors
    val interactionSource = remember { MutableInteractionSource() }
    val shape = TicksTheme.Dimens.ShapePill

    val backgroundColor = if (isSelected) colors.accentSoft else colors.surfaceElevated
    val contentColor = if (isSelected) colors.textPrimary else colors.textSecondary
    val borderColor = if (isSelected) colors.accent else colors.border

    Box(
        modifier = modifier
            .height(height)
            .clip(shape)
            .background(backgroundColor)
            .border(BorderStroke(TicksTheme.Dimens.HairlineWidth, borderColor), shape)
            .tactilePress(interactionSource = interactionSource)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            )
            .padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = contentColor,
                    modifier = Modifier.size(14.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
            }
            Text(
                text = text,
                style = TicksTheme.Typography.ButtonCompact.copy(
                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium
                ),
                color = contentColor
            )
        }
    }
}

/**
 * TicksStepper — Precision Stepper for adjusting limits.
 *
 * Minus / Plus tactile action buttons flanking a tabular figure.
 */
@Composable
fun TicksStepper(
    value: Int,
    onValueChange: (Int) -> Unit,
    modifier: Modifier = Modifier,
    step: Int = 10,
    minValue: Int = 10,
    maxValue: Int = 2000,
    isLocked: Boolean = false,
    unit: String = "reels"
) {
    val colors = TicksTheme.colors
    val shape = TicksTheme.Dimens.ShapeSm

    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Minus Button
        IconButton(
            onClick = {
                if (!isLocked && value - step >= minValue) {
                    onValueChange(value - step)
                }
            },
            enabled = !isLocked && value > minValue,
            modifier = Modifier
                .size(48.dp)
                .clip(shape)
                .background(if (!isLocked && value > minValue) colors.surfaceSoft else colors.surfaceRecessed)
                .border(TicksTheme.Dimens.HairlineSubtle, shape)
        ) {
            Icon(
                imageVector = Icons.Default.Remove,
                contentDescription = "Decrease limit",
                tint = if (!isLocked && value > minValue) colors.textPrimary else colors.textDisabled,
                modifier = Modifier.size(18.dp)
            )
        }

        // Numerical Value Display
        Box(
            modifier = Modifier
                .height(48.dp)
                .widthIn(min = 96.dp)
                .clip(shape)
                .background(colors.surfaceRecessed)
                .border(TicksTheme.Dimens.HairlineSubtle, shape)
                .padding(horizontal = 14.dp),
            contentAlignment = Alignment.Center
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                if (isLocked) {
                    Icon(
                        imageVector = Icons.Default.Lock,
                        contentDescription = "Locked",
                        tint = colors.textMuted,
                        modifier = Modifier.size(13.dp)
                    )
                }

                Text(
                    text = "$value",
                    style = TicksTheme.Typography.NumberMedium.copy(fontSize = 18.sp),
                    color = if (isLocked) colors.textMuted else colors.textPrimary,
                    textAlign = TextAlign.Center
                )
                Text(
                    text = unit,
                    style = TicksTheme.Typography.Caption,
                    color = colors.textMuted
                )
            }
        }

        // Plus Button
        IconButton(
            onClick = {
                if (!isLocked && value + step <= maxValue) {
                    onValueChange(value + step)
                }
            },
            enabled = !isLocked && value < maxValue,
            modifier = Modifier
                .size(48.dp)
                .clip(shape)
                .background(if (!isLocked && value < maxValue) colors.surfaceSoft else colors.surfaceRecessed)
                .border(TicksTheme.Dimens.HairlineSubtle, shape)
        ) {
            Icon(
                imageVector = Icons.Default.Add,
                contentDescription = "Increase limit",
                tint = if (!isLocked && value < maxValue) colors.textPrimary else colors.textDisabled,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

/**
 * TicksStatusBadge — Semantic Status Pill.
 */
@Composable
fun TicksStatusBadge(
    text: String,
    modifier: Modifier = Modifier,
    statusColor: Color = TicksTheme.colors.accent,
    backgroundColor: Color = TicksTheme.colors.accentSoft,
    borderColor: Color = TicksTheme.colors.accent.copy(alpha = 0.3f),
    leadingIcon: ImageVector? = null
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(999.dp))
            .background(backgroundColor)
            .border(BorderStroke(1.dp, borderColor), RoundedCornerShape(999.dp))
            .padding(horizontal = 10.dp, vertical = 4.dp),
        contentAlignment = Alignment.Center
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            if (leadingIcon != null) {
                Icon(
                    imageVector = leadingIcon,
                    contentDescription = null,
                    tint = statusColor,
                    modifier = Modifier.size(12.dp)
                )
            } else {
                Box(
                    modifier = Modifier
                        .size(5.dp)
                        .clip(CircleShape)
                        .background(statusColor)
                )
            }

            Text(
                text = text,
                style = TicksTheme.Typography.Caption.copy(
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 0.4.sp
                ),
                color = statusColor
            )
        }
    }
}

// -------------------------------------------------------------------------------------------------
// COMPOSE PREVIEWS (Light & Dark Theme Verification)
// -------------------------------------------------------------------------------------------------

@Preview(name = "Ticks Design System — Light Mode", showBackground = true, backgroundColor = 0xFFF8F9FA)
@Composable
fun TicksComponentsPreviewLight() {
    GenesisTheme(darkTheme = false) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            TicksTopBar(title = "Dashboard Preview")

            TicksCard(showTickNotch = true) {
                Text(
                    text = "TODAY'S CADENCE",
                    style = TicksTheme.Typography.SectionHeader,
                    color = TicksTheme.colors.textSecondary
                )
                Spacer(modifier = Modifier.height(6.dp))
                TicksMetricDisplay(
                    value = "42",
                    denominator = "100",
                    unit = "reels"
                )
                Spacer(modifier = Modifier.height(14.dp))
                TicksProgressBar(progressFraction = 0.42f)
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TicksStatusBadge(text = "Active Cadence")
                TicksPillButton(text = "Option A", isSelected = true, onClick = {})
                TicksPillButton(text = "Option B", isSelected = false, onClick = {})
            }

            TicksStepper(
                value = 100,
                onValueChange = {}
            )

            TicksButton(
                text = "Confirm Choice",
                isPrimary = true,
                onClick = {}
            )
        }
    }
}

@Preview(name = "Ticks Design System — Dark Mode", showBackground = true, backgroundColor = 0xFF121212)
@Composable
fun TicksComponentsPreviewDark() {
    GenesisTheme(darkTheme = true) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            TicksTopBar(title = "Dashboard Preview")

            TicksCard(showTickNotch = true) {
                Text(
                    text = "TODAY'S CADENCE",
                    style = TicksTheme.Typography.SectionHeader,
                    color = TicksTheme.colors.textSecondary
                )
                Spacer(modifier = Modifier.height(6.dp))
                TicksMetricDisplay(
                    value = "85",
                    denominator = "100",
                    unit = "reels"
                )
                Spacer(modifier = Modifier.height(14.dp))
                TicksProgressBar(progressFraction = 0.85f)
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TicksStatusBadge(text = "Active Cadence")
                TicksPillButton(text = "Option A", isSelected = true, onClick = {})
                TicksPillButton(text = "Option B", isSelected = false, onClick = {})
            }

            TicksStepper(
                value = 100,
                onValueChange = {}
            )

            TicksButton(
                text = "Confirm Choice",
                isPrimary = true,
                onClick = {}
            )
        }
    }
}
