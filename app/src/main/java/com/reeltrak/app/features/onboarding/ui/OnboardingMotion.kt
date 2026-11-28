package com.reeltrak.app.features.onboarding.ui

import android.provider.Settings
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.reeltrak.app.core.ui.theme.MotionTokens
import com.reeltrak.app.core.ui.theme.isReducedMotionPreferred

/**
 * Checks whether reduced motion is requested either via composition local or Android system settings.
 */
@Composable
fun isSystemReducedMotion(): Boolean {
    if (isReducedMotionPreferred()) return true
    val context = LocalContext.current
    return remember(context) {
        try {
            val scale = Settings.Global.getFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1.0f
            )
            scale == 0f
        } catch (_: Exception) {
            false
        }
    }
}

/**
 * Reusable staggered entrance state for onboarding elements.
 * Produces alpha and translationY offsets animated with brand-aligned easing.
 */
@Composable
fun rememberStaggeredEntrance(
    delayMillis: Int,
    durationMillis: Int = MotionTokens.DurationMedium,
    offsetDistanceDp: Dp = 16.dp
): EntranceMotionState {
    val reducedMotion = isSystemReducedMotion()
    val progress = remember { Animatable(if (reducedMotion) 1f else 0f) }

    LaunchedEffect(reducedMotion) {
        if (!reducedMotion) {
            if (delayMillis > 0) {
                kotlinx.coroutines.delay(delayMillis.toLong())
            }
            progress.animateTo(
                targetValue = 1f,
                animationSpec = tween(
                    durationMillis = durationMillis,
                    easing = MotionTokens.SmoothSpringDecel
                )
            )
        } else {
            progress.snapTo(1f)
        }
    }

    return remember(progress.value, offsetDistanceDp, reducedMotion) {
        EntranceMotionState(
            alpha = progress.value,
            offsetY = if (reducedMotion) 0f else (1f - progress.value) * offsetDistanceDp.value
        )
    }
}

data class EntranceMotionState(
    val alpha: Float,
    val offsetY: Float
)

/**
 * Modifier to apply staggered entrance motion using graphicsLayer (prevents relayout/recomposition).
 */
fun Modifier.onboardingEntrance(motionState: EntranceMotionState): Modifier {
    return this.graphicsLayer {
        alpha = motionState.alpha
        translationY = motionState.offsetY * density
    }
}

/**
 * Tactile spring press feedback for buttons, tiles and interactive surfaces.
 */
@Composable
fun Modifier.onboardingTactilePress(
    interactionSource: MutableInteractionSource,
    pressedScale: Float = 0.97f,
    pressedAlpha: Float = 0.92f,
    enabled: Boolean = true
): Modifier {
    if (!enabled) return this
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed) pressedScale else 1f,
        animationSpec = spring(
            stiffness = Spring.StiffnessMediumLow,
            dampingRatio = Spring.DampingRatioMediumBouncy
        ),
        label = "onboardingPressScale"
    )
    val alpha by animateFloatAsState(
        targetValue = if (isPressed) pressedAlpha else 1f,
        animationSpec = tween(durationMillis = MotionTokens.DurationInstant),
        label = "onboardingPressAlpha"
    )
    return this.graphicsLayer {
        scaleX = scale
        scaleY = scale
        this.alpha = alpha
    }
}
