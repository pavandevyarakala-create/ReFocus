package com.reeltrak.app.features.subscription.ui

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.util.Log
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.reeltrak.app.core.ui.theme.ReFocusTheme
import com.reeltrak.app.core.ui.theme.SoraFontFamily
import com.reeltrak.app.core.ui.theme.isReducedMotionPreferred
import com.reeltrak.app.core.ui.theme.tactilePress
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.cos
import kotlin.math.sin

/**
 * Authentic, restrained celebration overlay for Ticks Premium unlock.
 *
 * Replaces generic AI badges, gold gradients and invented logos with:
 * - Real tick-mark chronometer animation (actual ticking motion).
 * - Central check/tick completion stroke.
 * - Lowercase "ticks premium" identity.
 * - Three genuine, useful feature descriptions.
 * - Smooth, non-blocking dismissal.
 */
@Composable
fun TicksPremiumCelebrationOverlay(
    modifier: Modifier = Modifier,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val colors = ReFocusTheme.colors
    val reducedMotion = isReducedMotionPreferred()

    val bgAlpha = remember { Animatable(0f) }
    val dialAlpha = remember { Animatable(0f) }
    val dialScale = remember { Animatable(if (reducedMotion) 1f else 0.85f) }
    val ticksProgress = remember { Animatable(if (reducedMotion) 1f else 0f) }
    val checkmarkProgress = remember { Animatable(if (reducedMotion) 1f else 0f) }
    val contentAlpha = remember { Animatable(0f) }
    val contentTranslateY = remember { Animatable(if (reducedMotion) 0f else 18f) }
    val buttonAlpha = remember { Animatable(0f) }

    LaunchedEffect(Unit) {
        if (reducedMotion) {
            bgAlpha.snapTo(1f)
            dialAlpha.snapTo(1f)
            contentAlpha.snapTo(1f)
            buttonAlpha.snapTo(1f)
            return@LaunchedEffect
        }

        // 1. Atmosphere fade in
        launch {
            bgAlpha.animateTo(1f, tween(300, easing = LinearEasing))
        }

        // 2. Dial reveal
        launch {
            dialAlpha.animateTo(1f, tween(350, easing = LinearOutSlowInEasing))
        }
        launch {
            dialScale.animateTo(1f, tween(400, easing = FastOutSlowInEasing))
        }

        // 3. Meaningful tick-mark motion: Radial precision ticks illuminate in sequence
        delay(150)
        launch {
            ticksProgress.animateTo(1f, tween(550, easing = FastOutSlowInEasing))
        }

        // 4. Central checkmark completion + subtle haptic
        delay(550)
        launch {
            checkmarkProgress.animateTo(1f, tween(320, easing = FastOutSlowInEasing))
        }
        performHapticFeedback(context)

        // 5. Typography and 3 feature points reveal
        delay(200)
        launch {
            contentAlpha.animateTo(1f, tween(350, easing = FastOutSlowInEasing))
        }
        launch {
            contentTranslateY.animateTo(0f, tween(350, easing = FastOutSlowInEasing))
        }

        // 6. Primary CTA button reveal
        delay(150)
        launch {
            buttonAlpha.animateTo(1f, tween(300, easing = FastOutSlowInEasing))
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .graphicsLayer { alpha = bgAlpha.value }
            .background(colors.background.copy(alpha = 0.96f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss
            ),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 24.dp, vertical = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Spacer(modifier = Modifier.height(12.dp))

            // Upper Center: Authentic Precision Chronometer Dial
            Box(
                modifier = Modifier
                    .size(110.dp)
                    .graphicsLayer {
                        alpha = dialAlpha.value
                        scaleX = dialScale.value
                        scaleY = dialScale.value
                    },
                contentAlignment = Alignment.Center
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val r = size.width / 2f
                    val tickCount = 24
                    val accentGreen = colors.accent
                    val trackTickColor = colors.border

                    // 24 Radial ticks around perimeter
                    for (i in 0 until tickCount) {
                        val angleDeg = i * (360f / tickCount) - 90f
                        val angleRad = Math.toRadians(angleDeg.toDouble())
                        val isQuarter = i % 6 == 0

                        val outerR = r - 4f
                        val innerR = if (isQuarter) r - 16f else r - 10f

                        val startX = (r + innerR * cos(angleRad)).toFloat()
                        val startY = (r + innerR * sin(angleRad)).toFloat()
                        val endX = (r + outerR * cos(angleRad)).toFloat()
                        val endY = (r + outerR * sin(angleRad)).toFloat()

                        val tickNormalized = i.toFloat() / tickCount.toFloat()
                        val isLit = ticksProgress.value >= tickNormalized

                        drawLine(
                            color = if (isLit) accentGreen else trackTickColor,
                            start = Offset(startX, startY),
                            end = Offset(endX, endY),
                            strokeWidth = if (isQuarter) 2.5f else 1.3f,
                            cap = StrokeCap.Round
                        )
                    }

                    // Inner circle boundary
                    drawCircle(
                        color = colors.borderSubtle,
                        radius = r * 0.58f,
                        style = Stroke(width = 1f)
                    )

                    // Animated Central Checkmark
                    if (checkmarkProgress.value > 0f) {
                        val checkPath = Path().apply {
                            moveTo(r * 0.72f, r * 1.02f)
                            lineTo(r * 0.92f, r * 1.22f)
                            lineTo(r * 1.32f, r * 0.78f)
                        }

                        val pathMeasure = PathMeasure()
                        pathMeasure.setPath(checkPath, false)
                        val totalLength = pathMeasure.length
                        val segment = Path()
                        pathMeasure.getSegment(0f, totalLength * checkmarkProgress.value, segment, true)

                        drawPath(
                            path = segment,
                            color = accentGreen,
                            style = Stroke(width = 3.5.dp.toPx(), cap = StrokeCap.Round)
                        )
                    }
                }
            }

            // Middle: Clear Heading, Natural Explanation & 3 Useful Feature Descriptions
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .fillMaxWidth()
                    .graphicsLayer {
                        alpha = contentAlpha.value
                        translationY = contentTranslateY.value
                    }
            ) {
                // Lowercase brand identity
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Text(
                        text = "ticks",
                        fontFamily = SoraFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 18.sp,
                        color = colors.textSecondary
                    )
                    Spacer(modifier = Modifier.width(5.dp))
                    Box(
                        modifier = Modifier
                            .size(5.dp)
                            .clip(RoundedCornerShape(1.dp))
                            .background(colors.accent)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "PREMIUM",
                        fontFamily = SoraFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.sp,
                        letterSpacing = 1.2.sp,
                        color = colors.accent
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))

                Text(
                    text = "Welcome to Premium",
                    fontFamily = SoraFontFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 24.sp,
                    color = colors.textPrimary,
                    textAlign = TextAlign.Center
                )

                Spacer(modifier = Modifier.height(6.dp))

                Text(
                    text = "Your attention is now protected. Daily limits and strict boundaries are fully active.",
                    fontFamily = SoraFontFamily,
                    fontSize = 13.5.sp,
                    lineHeight = 20.sp,
                    color = colors.textSecondary,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 16.dp)
                )

                Spacer(modifier = Modifier.height(24.dp))

                // Three Genuinely Useful Feature Descriptions
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    CelebrationFeatureRow(
                        icon = Icons.Outlined.Timer,
                        title = "Custom Daily Limits",
                        description = "Set your personal reel boundary on Instagram and YouTube"
                    )
                    CelebrationFeatureRow(
                        icon = Icons.Outlined.Lock,
                        title = "Strict Mode",
                        description = "Lock limits until midnight so you cannot bypass them"
                    )
                    CelebrationFeatureRow(
                        icon = Icons.Outlined.Sync,
                        title = "Analytics & Cloud Backup",
                        description = "Historical trends, streak tracking, and encrypted cloud sync"
                    )
                }
            }

            // Bottom CTA
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .graphicsLayer { alpha = buttonAlpha.value }
            ) {
                val buttonInteraction = remember { MutableInteractionSource() }
                Button(
                    onClick = onDismiss,
                    interactionSource = buttonInteraction,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.accent,
                        contentColor = colors.onAccent
                    ),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 52.dp)
                        .tactilePress(interactionSource = buttonInteraction)
                ) {
                    Text(
                        text = "Continue to Ticks",
                        fontFamily = SoraFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 15.sp,
                        color = colors.onAccent
                    )
                }
            }
        }
    }
}

@Composable
private fun CelebrationFeatureRow(
    icon: ImageVector,
    title: String,
    description: String
) {
    val colors = ReFocusTheme.colors

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(colors.surfaceElevated)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(CircleShape)
                .background(colors.accentSoft),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = colors.accent,
                modifier = Modifier.size(18.dp)
            )
        }

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                fontFamily = SoraFontFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 14.sp,
                color = colors.textPrimary
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = description,
                fontFamily = SoraFontFamily,
                fontSize = 12.sp,
                lineHeight = 16.sp,
                color = colors.textSecondary
            )
        }
    }
}

private fun performHapticFeedback(context: Context) {
    try {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val vibratorManager = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
            vibratorManager?.defaultVibrator?.vibrate(
                VibrationEffect.createPredefined(VibrationEffect.EFFECT_CLICK)
            )
        } else {
            @Suppress("DEPRECATION")
            val vibrator = context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            @Suppress("DEPRECATION")
            vibrator?.vibrate(35)
        }
    } catch (e: SecurityException) {
        // VIBRATE is declared in the manifest; this should not happen, but haptics
        // are cosmetic and must never crash the celebration flow.
        Log.w(HAPTIC_TAG, "Haptic feedback denied: ${e.javaClass.simpleName}")
    } catch (e: Exception) {
        Log.d(HAPTIC_TAG, "Haptic feedback unavailable: ${e.javaClass.simpleName}")
    }
}

private const val HAPTIC_TAG = "TicksCelebration"
