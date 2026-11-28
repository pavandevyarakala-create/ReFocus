package com.reeltrak.app.features.subscription.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.rotate
import com.reeltrak.app.core.ui.theme.MotionTokens
import com.reeltrak.app.core.ui.theme.ReFocusTheme
import com.reeltrak.app.core.ui.theme.isReducedMotionPreferred
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

private data class CelebrationParticle(
    val initialXRatio: Float,
    val velocityX: Float,
    val velocityY: Float,
    val rotationSpeed: Float,
    val size: Float,
    val color: Color,
    val shapeType: Int // 0: rect, 1: circle, 2: streak
)

/**
 * Elegant, restrained canvas particle burst for coupon validation celebration.
 * Respects accessibility reduced-motion preferences.
 */
@Composable
fun CelebrationConfettiEffect(
    modifier: Modifier = Modifier,
    onAnimationEnd: () -> Unit = {}
) {
    val colors = ReFocusTheme.colors
    val reducedMotion = isReducedMotionPreferred()

    if (reducedMotion) {
        LaunchedEffect(Unit) {
            onAnimationEnd()
        }
        return
    }

    val progress = remember { Animatable(0f) }

    val palette = remember(colors) {
        listOf(
            colors.accent,
            Color(0xFF22C55E),
            Color(0xFFFFFFFF),
            Color(0xFFE2E8F0),
            Color(0xFF86EFAC)
        )
    }

    val particles = remember {
        val random = Random(42)
        List(40) {
            CelebrationParticle(
                initialXRatio = 0.35f + random.nextFloat() * 0.3f, // Concentrated near top center
                velocityX = (random.nextFloat() - 0.5f) * 600f,
                velocityY = -(200f + random.nextFloat() * 450f), // Upward initial burst
                rotationSpeed = (random.nextFloat() - 0.5f) * 720f,
                size = 6f + random.nextFloat() * 8f,
                color = palette[random.nextInt(palette.size)],
                shapeType = random.nextInt(3)
            )
        }
    }

    LaunchedEffect(Unit) {
        progress.animateTo(
            targetValue = 1f,
            animationSpec = tween(
                durationMillis = MotionTokens.DurationNarrative + 300,
                easing = LinearEasing
            )
        )
        onAnimationEnd()
    }

    Canvas(modifier = modifier.fillMaxSize()) {
        val p = progress.value
        if (p >= 1f) return@Canvas

        val gravity = 980f // downward acceleration
        val t = p * 1.2f // time parameter
        val width = size.width
        val height = size.height

        val globalAlpha = (1f - p).coerceIn(0f, 1f)

        particles.forEach { pt ->
            val startX = pt.initialXRatio * width
            val startY = height * 0.18f // originate around top card/coupon area

            val currentX = startX + pt.velocityX * t
            val currentY = startY + (pt.velocityY * t) + (0.5f * gravity * t * t)
            val currentRotation = pt.rotationSpeed * t

            val particleAlpha = (globalAlpha * (1f - (p * 0.4f))).coerceIn(0f, 1f)
            val renderColor = pt.color.copy(alpha = particleAlpha)

            rotate(degrees = currentRotation, pivot = Offset(currentX, currentY)) {
                when (pt.shapeType) {
                    0 -> {
                        // Confetti rectangle
                        drawRect(
                            color = renderColor,
                            topLeft = Offset(currentX - pt.size / 2, currentY - pt.size / 4),
                            size = androidx.compose.ui.geometry.Size(pt.size, pt.size * 0.5f)
                        )
                    }
                    1 -> {
                        // Particle circle
                        drawCircle(
                            color = renderColor,
                            radius = pt.size * 0.35f,
                            center = Offset(currentX, currentY)
                        )
                    }
                    else -> {
                        // Shimmer streak
                        drawLine(
                            color = renderColor,
                            start = Offset(currentX - pt.size * 0.6f, currentY),
                            end = Offset(currentX + pt.size * 0.6f, currentY),
                            strokeWidth = 2.5f
                        )
                    }
                }
            }
        }
    }
}
