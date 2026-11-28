package com.reeltrak.app.core.ui.theme

import android.provider.Settings
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode

/**
 * Brand-aligned motion curves and transition tokens for Re:Focus.
 * Incorporates Material 3 expressive easing and respects user/system reduced-motion settings.
 */
object MotionTokens {
    // Standard M3 / Custom Brand Easing Curves
    val EmphasizedDecelerate: Easing = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1.0f)
    val EmphasizedAccelerate: Easing = CubicBezierEasing(0.3f, 0.0f, 0.8f, 0.15f)
    val SmoothSpringDecel: Easing = CubicBezierEasing(0.16f, 1.0f, 0.3f, 1.0f)
    val SnappyOvershoot: Easing = CubicBezierEasing(0.34f, 1.3f, 0.64f, 1.0f)
    val StandardDecelerate: Easing = FastOutSlowInEasing
    val GentleFloat: Easing = LinearOutSlowInEasing

    // Durations (in milliseconds)
    const val DurationInstant = 150
    const val DurationQuick = 250
    const val DurationMedium = 400
    const val DurationLong = 600
    const val DurationNarrative = 900
}

/**
 * Composition local to explicitly override or query whether reduced-motion is requested.
 */
val LocalReducedMotion = compositionLocalOf { false }

@Composable
fun isReducedMotionPreferred(): Boolean {
    if (LocalInspectionMode.current) return false
    if (LocalReducedMotion.current) return true
    val context = LocalContext.current
    return try {
        Settings.Global.getFloat(
            context.contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            1.0f
        ) == 0f
    } catch (_: Exception) {
        false
    }
}
