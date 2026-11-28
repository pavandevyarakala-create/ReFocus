package com.reeltrak.app.features.dashboard.ui.components

import androidx.compose.animation.core.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlin.math.cos
import kotlin.math.sin
import com.reeltrak.app.core.ui.theme.ReFocusColorPalette
import com.reeltrak.app.core.ui.theme.ReFocusTheme
import com.reeltrak.app.core.ui.theme.SoraFontFamily
import com.reeltrak.app.core.ui.theme.tactilePress

/**
 * Authentic Horological Milestone Badges for Ticks.
 *
 * Uses strict brand colors (Green #1DB954, tiered surfaces, white/grey typography)
 * and genuine precision tick marks without arbitrary gold, pink, blue or purple graphics.
 */
@Composable
fun AchievementBadge(
    milestone: Int,
    isUnlocked: Boolean,
    modifier: Modifier = Modifier,
    size: Dp = 80.dp
) {
    val colors = ReFocusTheme.colors
    // Restraint principle: calm horological dial without idle breathing loops
    val rotation = 0f

    val appliedModifier = if (isUnlocked) {
        Modifier.size(size)
    } else {
        Modifier
            .size(size)
            .blur(1.5.dp)
            .graphicsLayer { alpha = 0.35f }
    }

    Box(contentAlignment = Alignment.Center, modifier = modifier.size(size)) {
        Box(modifier = appliedModifier) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val badgeRadius = size.toPx() / 2f
                val center = Offset(badgeRadius, badgeRadius)

                when (milestone) {
                    0 -> drawSeedlingBadge(center, badgeRadius, colors)
                    7 -> drawFocusedBadge(center, badgeRadius, rotation, colors)
                    30 -> drawConsistentBadge(center, badgeRadius, rotation, colors)
                    50 -> drawDisciplinedBadge(center, badgeRadius, colors)
                    100 -> drawMasterBadge(center, badgeRadius, rotation, colors)
                    365 -> drawLegendBadge(center, badgeRadius, rotation, colors)
                    else -> drawSeedlingBadge(center, badgeRadius, colors)
                }
            }
        }

        if (!isUnlocked) {
            Surface(
                shape = CircleShape,
                color = colors.scrim.copy(alpha = 0.75f),
                modifier = Modifier.size(size * 0.44f)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Default.Lock,
                        contentDescription = "Locked Milestone",
                        tint = colors.textPrimary,
                        modifier = Modifier.size(size * 0.22f)
                    )
                }
            }
        }
    }
}

private fun DrawScope.drawSeedlingBadge(center: Offset, radius: Float, colors: ReFocusColorPalette) {
    // Outer tick ring
    drawCircle(
        color = colors.border,
        radius = radius - 2f,
        style = Stroke(width = 1.5f),
        center = center
    )
    // Dark surface backing
    drawCircle(
        color = colors.surfaceElevated,
        radius = radius * 0.88f,
        center = center
    )
    // 12 precision ticks
    for (i in 0 until 12) {
        val angle = Math.toRadians((i * 30.0) - 90.0)
        val outer = radius - 4f
        val inner = if (i % 3 == 0) radius - 10f else radius - 7f
        drawLine(
            color = if (i % 3 == 0) colors.accent else colors.border,
            start = Offset((center.x + inner * cos(angle)).toFloat(), (center.y + inner * sin(angle)).toFloat()),
            end = Offset((center.x + outer * cos(angle)).toFloat(), (center.y + outer * sin(angle)).toFloat()),
            strokeWidth = if (i % 3 == 0) 2f else 1.2f,
            cap = StrokeCap.Round
        )
    }
    // Clean sprout / leaf
    val leafPath = Path().apply {
        moveTo(center.x, center.y + radius * 0.35f)
        cubicTo(
            center.x - radius * 0.38f, center.y,
            center.x - radius * 0.22f, center.y - radius * 0.42f,
            center.x, center.y - radius * 0.42f
        )
        cubicTo(
            center.x + radius * 0.22f, center.y - radius * 0.42f,
            center.x + radius * 0.38f, center.y,
            center.x, center.y + radius * 0.35f
        )
        close()
    }
    drawPath(
        path = leafPath,
        color = colors.accent
    )
    // Stem hairline
    drawLine(
        color = colors.surface,
        start = Offset(center.x, center.y + radius * 0.32f),
        end = Offset(center.x, center.y - radius * 0.28f),
        strokeWidth = 2f,
        cap = StrokeCap.Round
    )
}

private fun DrawScope.drawFocusedBadge(center: Offset, radius: Float, rotation: Float, colors: ReFocusColorPalette) {
    // Outer chronometer bezel
    drawCircle(
        color = colors.accent.copy(alpha = 0.5f),
        radius = radius - 2f,
        style = Stroke(width = 1.5f),
        center = center
    )
    drawCircle(
        color = colors.surfaceElevated,
        radius = radius * 0.88f,
        center = center
    )
    // 7 distinct focal ticks around the rim
    for (i in 0 until 7) {
        val angle = Math.toRadians((i * (360.0 / 7.0)) - 90.0)
        val outer = radius - 4f
        val inner = radius - 11f
        drawLine(
            color = colors.accent,
            start = Offset((center.x + inner * cos(angle)).toFloat(), (center.y + inner * sin(angle)).toFloat()),
            end = Offset((center.x + outer * cos(angle)).toFloat(), (center.y + outer * sin(angle)).toFloat()),
            strokeWidth = 2.2f,
            cap = StrokeCap.Round
        )
    }
    // Subtle rotating focus reticle
    rotate(rotation, pivot = center) {
        val tickLen = radius * 0.2f
        val margin = radius * 0.28f
        drawLine(
            color = colors.accent,
            start = Offset(center.x, center.y - margin),
            end = Offset(center.x, center.y - margin - tickLen),
            strokeWidth = 2f,
            cap = StrokeCap.Round
        )
        drawLine(
            color = colors.accent,
            start = Offset(center.x, center.y + margin),
            end = Offset(center.x, center.y + margin + tickLen),
            strokeWidth = 2f,
            cap = StrokeCap.Round
        )
        drawLine(
            color = colors.accent,
            start = Offset(center.x - margin, center.y),
            end = Offset(center.x - margin - tickLen, center.y),
            strokeWidth = 2f,
            cap = StrokeCap.Round
        )
        drawLine(
            color = colors.accent,
            start = Offset(center.x + margin, center.y),
            end = Offset(center.x + margin + tickLen, center.y),
            strokeWidth = 2f,
            cap = StrokeCap.Round
        )
    }
    // Center focus pip
    drawCircle(
        color = colors.accent,
        radius = radius * 0.16f,
        center = center
    )
}

private fun DrawScope.drawConsistentBadge(center: Offset, radius: Float, rotation: Float, colors: ReFocusColorPalette) {
    // 30 radial ticks for 30 days
    drawCircle(
        color = colors.border,
        radius = radius - 2f,
        style = Stroke(width = 1.2f),
        center = center
    )
    drawCircle(
        color = colors.surfaceElevated,
        radius = radius * 0.88f,
        center = center
    )
    for (i in 0 until 30) {
        val angle = Math.toRadians((i * 12.0) - 90.0)
        val isMajor = i % 5 == 0
        val outer = radius - 4f
        val inner = if (isMajor) radius - 11f else radius - 7f
        drawLine(
            color = if (isMajor) colors.accent else colors.border,
            start = Offset((center.x + inner * cos(angle)).toFloat(), (center.y + inner * sin(angle)).toFloat()),
            end = Offset((center.x + outer * cos(angle)).toFloat(), (center.y + outer * sin(angle)).toFloat()),
            strokeWidth = if (isMajor) 2f else 1f,
            cap = StrokeCap.Round
        )
    }
    // Dual interlocking circles (Consistency emblem)
    val ringR = radius * 0.22f
    drawCircle(
        color = colors.accent,
        radius = ringR,
        center = Offset(center.x - ringR * 0.55f, center.y),
        style = Stroke(width = 2.2f)
    )
    drawCircle(
        color = colors.textPrimary,
        radius = ringR,
        center = Offset(center.x + ringR * 0.55f, center.y),
        style = Stroke(width = 2.2f)
    )
}

private fun DrawScope.drawDisciplinedBadge(center: Offset, radius: Float, colors: ReFocusColorPalette) {
    // 50-tick cadence dial
    drawCircle(
        color = colors.accent,
        radius = radius - 2f,
        style = Stroke(width = 1.5f),
        center = center
    )
    drawCircle(
        color = colors.surfaceElevated,
        radius = radius * 0.88f,
        center = center
    )
    for (i in 0 until 50) {
        val angle = Math.toRadians((i * 7.2) - 90.0)
        val isMajor = i % 10 == 0
        val outer = radius - 4f
        val inner = if (isMajor) radius - 12f else radius - 7f
        drawLine(
            color = if (isMajor) colors.accent else colors.border,
            start = Offset((center.x + inner * cos(angle)).toFloat(), (center.y + inner * sin(angle)).toFloat()),
            end = Offset((center.x + outer * cos(angle)).toFloat(), (center.y + outer * sin(angle)).toFloat()),
            strokeWidth = if (isMajor) 2.2f else 1f,
            cap = StrokeCap.Round
        )
    }
    // Disciplined diamond emblem
    val diamondPath = Path().apply {
        moveTo(center.x, center.y - radius * 0.32f)
        lineTo(center.x + radius * 0.28f, center.y)
        lineTo(center.x, center.y + radius * 0.32f)
        lineTo(center.x - radius * 0.28f, center.y)
        close()
    }
    drawPath(
        path = diamondPath,
        color = colors.accent.copy(alpha = 0.2f)
    )
    drawPath(
        path = diamondPath,
        color = colors.accent,
        style = Stroke(width = 2.2f)
    )
    drawCircle(
        color = colors.textPrimary,
        radius = radius * 0.08f,
        center = center
    )
}

private fun DrawScope.drawMasterBadge(center: Offset, radius: Float, rotation: Float, colors: ReFocusColorPalette) {
    // Dual concentric precision chronometer rims
    drawCircle(
        color = colors.accent,
        radius = radius - 2f,
        style = Stroke(width = 2f),
        center = center
    )
    drawCircle(
        color = colors.border,
        radius = radius - 6f,
        style = Stroke(width = 1f),
        center = center
    )
    drawCircle(
        color = colors.surfaceElevated,
        radius = radius * 0.84f,
        center = center
    )
    // 100 ticks (represented by 25 high-density radial indicators)
    for (i in 0 until 25) {
        val angle = Math.toRadians((i * (360.0 / 25.0)) - 90.0)
        val outer = radius - 8f
        val inner = radius - 14f
        drawLine(
            color = if (i % 5 == 0) colors.accent else colors.border,
            start = Offset((center.x + inner * cos(angle)).toFloat(), (center.y + inner * sin(angle)).toFloat()),
            end = Offset((center.x + outer * cos(angle)).toFloat(), (center.y + outer * sin(angle)).toFloat()),
            strokeWidth = if (i % 5 == 0) 2.2f else 1.2f,
            cap = StrokeCap.Round
        )
    }
    // Master central hex-star geometry
    val rHex = radius * 0.28f
    rotate(rotation * 0.5f, pivot = center) {
        for (a in listOf(0f, 60f)) {
            val triPath = Path().apply {
                val rad0 = Math.toRadians(a.toDouble() - 90.0)
                val rad1 = Math.toRadians(a.toDouble() + 120.0 - 90.0)
                val rad2 = Math.toRadians(a.toDouble() + 240.0 - 90.0)
                moveTo((center.x + rHex * cos(rad0)).toFloat(), (center.y + rHex * sin(rad0)).toFloat())
                lineTo((center.x + rHex * cos(rad1)).toFloat(), (center.y + rHex * sin(rad1)).toFloat())
                lineTo((center.x + rHex * cos(rad2)).toFloat(), (center.y + rHex * sin(rad2)).toFloat())
                close()
            }
            drawPath(
                path = triPath,
                color = colors.accent,
                style = Stroke(width = 2f)
            )
        }
    }
    drawCircle(
        color = colors.textPrimary,
        radius = radius * 0.08f,
        center = center
    )
}

private fun DrawScope.drawLegendBadge(center: Offset, radius: Float, rotation: Float, colors: ReFocusColorPalette) {
    // Grand 365-day chronometer dial
    drawCircle(
        color = colors.accent,
        radius = radius - 2f,
        style = Stroke(width = 2.5f),
        center = center
    )
    drawCircle(
        color = colors.surfaceElevated,
        radius = radius * 0.86f,
        center = center
    )
    // 36 precision ticks
    for (i in 0 until 36) {
        val angle = Math.toRadians((i * 10.0) - 90.0)
        val isQuarter = i % 9 == 0
        val outer = radius - 4f
        val inner = if (isQuarter) radius - 15f else radius - 8f
        drawLine(
            color = if (isQuarter) colors.accent else colors.border,
            start = Offset((center.x + inner * cos(angle)).toFloat(), (center.y + inner * sin(angle)).toFloat()),
            end = Offset((center.x + outer * cos(angle)).toFloat(), (center.y + outer * sin(angle)).toFloat()),
            strokeWidth = if (isQuarter) 2.5f else 1.2f,
            cap = StrokeCap.Round
        )
    }
    // Crown laurel arc
    val arcR = radius * 0.32f
    drawArc(
        color = colors.accent,
        startAngle = 135f,
        sweepAngle = 270f,
        useCenter = false,
        topLeft = Offset(center.x - arcR, center.y - arcR),
        size = Size(arcR * 2f, arcR * 2f),
        style = Stroke(width = 2.5f, cap = StrokeCap.Round)
    )
    // Center Legend pip
    drawCircle(
        color = colors.textPrimary,
        radius = radius * 0.12f,
        center = center
    )
}

@Composable
fun CelebrationDialog(
    milestone: Int,
    onDismiss: () -> Unit,
    onViewCollection: () -> Unit
) {
    val colors = ReFocusTheme.colors
    val badgeName = when (milestone) {
        0 -> "Seedling"
        7 -> "Focused"
        30 -> "Consistent"
        50 -> "Disciplined"
        100 -> "Master"
        365 -> "Legend"
        else -> "Seedling"
    }

    val motivationMsg = when (milestone) {
        0 -> "Welcome to your digital wellbeing journey. You have begun your streak."
        7 -> "7 days of intentional scrolling. You've established your foundation."
        30 -> "30 days of consistency. Focusing has become a disciplined daily habit."
        50 -> "50 days reached. Your boundaries are steady and deliberate."
        100 -> "100 days of mindful control. A masterclass in digital discipline."
        365 -> "A full year of intentional attention. Exceptional achievement."
        else -> "Every tick counts. Continue growing your streak."
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Card(
            modifier = Modifier
                .fillMaxWidth(0.86f)
                .wrapContentHeight()
                .border(1.dp, colors.border, RoundedCornerShape(20.dp)),
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // Eyebrow
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(5.dp)
                            .background(colors.accent, RoundedCornerShape(1.dp))
                    )
                    Text(
                        text = "MILESTONE REACHED",
                        fontFamily = SoraFontFamily,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.accent,
                        letterSpacing = 1.2.sp
                    )
                }

                Spacer(modifier = Modifier.height(18.dp))

                AchievementBadge(
                    milestone = milestone,
                    isUnlocked = true,
                    size = 110.dp
                )

                Spacer(modifier = Modifier.height(18.dp))

                Text(
                    text = badgeName,
                    fontFamily = SoraFontFamily,
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = if (milestone > 0) "$milestone Day Streak" else "Beginner Level",
                    fontFamily = SoraFontFamily,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Spacer(modifier = Modifier.height(10.dp))

                Text(
                    text = motivationMsg,
                    fontFamily = SoraFontFamily,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    lineHeight = 18.sp,
                    modifier = Modifier.padding(horizontal = 8.dp)
                )

                Spacer(modifier = Modifier.height(24.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    val historyInteraction = remember { MutableInteractionSource() }
                    val continueInteraction = remember { MutableInteractionSource() }

                    OutlinedButton(
                        onClick = onViewCollection,
                        interactionSource = historyInteraction,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .tactilePress(interactionSource = historyInteraction),
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, colors.border)
                    ) {
                        Text(
                            text = "History",
                            fontFamily = SoraFontFamily,
                            fontWeight = FontWeight.Medium,
                            fontSize = 13.sp,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    Button(
                        onClick = onDismiss,
                        interactionSource = continueInteraction,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .tactilePress(interactionSource = continueInteraction),
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = colors.accent,
                            contentColor = colors.onAccent
                        )
                    ) {
                        Text(
                            text = "Continue",
                            fontFamily = SoraFontFamily,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.sp
                        )
                    }
                }
            }
        }
    }
}
