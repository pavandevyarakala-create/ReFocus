package com.reeltrak.app.features.dashboard.ui.components

import android.provider.Settings
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.reeltrak.app.core.ui.theme.ReFocusColors
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Context-aware interaction states for the Daily Limit companion avatar.
 */
enum class DailyLimitAvatarState {
    /** Daily Limit disabled: resting or sleeping animation */
    DISABLED_RESTING,

    /** Daily Limit enabled, no limit configured: gentle thinking or planning animation */
    NO_LIMIT_PLANNING,

    /** Entering or editing a limit: writing, typing, or calculating animation */
    EDITING_CALCULATING,

    /** Limit successfully saved: brief celebratory animation, then return to idle */
    SAVED_CELEBRATION,

    /** Daily Limit active with a saved limit: calm, focused, reassuring idle animation */
    ACTIVE_IDLE,

    /** Limit reached or Strict Mode active: resolute guardian stance with shield protection */
    LOCKED_FOCUSED
}

/**
 * Premium 3D-styled companion avatar for the Daily Limit card.
 *
 * Rendered using multi-layered radial lighting, contact shadows, glass reflections,
 * and a perspective orbital ring inspired by Re:Focus's brand design language.
 *
 * Maintains a compact ~38dp footprint without increasing card height or overlapping controls,
 * with context-aware expressive personality and graceful reduced-motion support.
 */
@Composable
fun DailyLimitAvatar(
    avatarState: DailyLimitAvatarState,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val isReducedMotion = remember {
        try {
            Settings.Global.getFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1.0f
            ) == 0f
        } catch (_: Exception) {
            false
        }
    }

    val infiniteTransition = rememberInfiniteTransition(label = "DailyLimitAvatarLoop")

    // 1. Subtle idle/resting vertical breathing motion
    val breatheOffset by if (isReducedMotion) remember { mutableFloatStateOf(0f) } else {
        infiniteTransition.animateFloat(
            initialValue = -1.2f,
            targetValue = 1.2f,
            animationSpec = infiniteRepeatable(
                animation = tween(2000, easing = EaseInOutSine),
                repeatMode = RepeatMode.Reverse
            ),
            label = "breathe"
        )
    }

    // 2. Natural organic eye blink for active idle & locked focused
    val blinkFraction by if (isReducedMotion) remember { mutableFloatStateOf(1f) } else {
        infiniteTransition.animateFloat(
            initialValue = 1f,
            targetValue = 0f,
            animationSpec = infiniteRepeatable(
                animation = keyframes {
                    durationMillis = 3600
                    1f at 0
                    1f at 3350
                    0.05f at 3450
                    1f at 3530
                    1f at 3600
                },
                repeatMode = RepeatMode.Restart
            ),
            label = "blink"
        )
    }

    // 3. Inquisitive head tilt for NO_LIMIT_PLANNING
    val thinkingTilt by if (isReducedMotion) remember { mutableFloatStateOf(-5f) } else {
        infiniteTransition.animateFloat(
            initialValue = -6f,
            targetValue = 2f,
            animationSpec = infiniteRepeatable(
                animation = tween(2200, easing = EaseInOutSine),
                repeatMode = RepeatMode.Reverse
            ),
            label = "thinkingTilt"
        )
    }

    val thoughtDotStep by if (isReducedMotion) remember { mutableFloatStateOf(1f) } else {
        infiniteTransition.animateFloat(
            initialValue = 0f,
            targetValue = 3f,
            animationSpec = infiniteRepeatable(
                animation = tween(1600, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "thoughtDotStep"
        )
    }

    // 4. Calculating / typing pulse & gyro rotation for EDITING_CALCULATING
    val calculatingPulse by if (isReducedMotion) remember { mutableFloatStateOf(0.5f) } else {
        infiniteTransition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(550, easing = EaseInOutCubic),
                repeatMode = RepeatMode.Reverse
            ),
            label = "calculatingPulse"
        )
    }

    val calculatingRotation by if (isReducedMotion) remember { mutableFloatStateOf(45f) } else {
        infiniteTransition.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(2800, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "calculatingRotation"
        )
    }

    // 5. Shield guard breathing pulse for LOCKED_FOCUSED
    val shieldPulse by if (isReducedMotion) remember { mutableFloatStateOf(1f) } else {
        infiniteTransition.animateFloat(
            initialValue = 0.85f,
            targetValue = 1.05f,
            animationSpec = infiniteRepeatable(
                animation = tween(1400, easing = EaseInOutSine),
                repeatMode = RepeatMode.Reverse
            ),
            label = "shieldPulse"
        )
    }

    // 6. Sleeping floating "z" for DISABLED_RESTING
    val sleepingZProgress by if (isReducedMotion) remember { mutableFloatStateOf(0.4f) } else {
        infiniteTransition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(2600, easing = EaseOutQuad),
                repeatMode = RepeatMode.Restart
            ),
            label = "sleepingZ"
        )
    }

    // 7. One-shot celebration hop & starburst for SAVED_CELEBRATION
    val celebrationProgress = remember { Animatable(0f) }
    LaunchedEffect(avatarState) {
        if (avatarState == DailyLimitAvatarState.SAVED_CELEBRATION) {
            celebrationProgress.snapTo(0f)
            if (!isReducedMotion) {
                celebrationProgress.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(900, easing = EaseOutBack)
                )
            } else {
                celebrationProgress.snapTo(1f)
            }
        }
    }

    val primaryAccent = ReFocusColors.accent
    val isDark = ReFocusColors.isDark

    val rotationAngle = when (avatarState) {
        DailyLimitAvatarState.NO_LIMIT_PLANNING -> thinkingTilt
        DailyLimitAvatarState.DISABLED_RESTING -> 4f
        else -> 0f
    }

    val verticalTranslation = when (avatarState) {
        DailyLimitAvatarState.SAVED_CELEBRATION -> -4.5f * (1f - celebrationProgress.value)
        DailyLimitAvatarState.DISABLED_RESTING -> breatheOffset * 0.4f
        DailyLimitAvatarState.LOCKED_FOCUSED -> breatheOffset * 0.5f
        else -> breatheOffset
    }

    val avatarScale = when (avatarState) {
        DailyLimitAvatarState.SAVED_CELEBRATION -> 1f + 0.12f * (1f - (celebrationProgress.value - 0.5f).let { if (it > 0) it * 2f else 0f })
        DailyLimitAvatarState.DISABLED_RESTING -> 0.96f
        else -> 1f
    }

    Box(
        modifier = modifier
            .size(38.dp)
            .graphicsLayer {
                rotationZ = rotationAngle
                translationY = verticalTranslation
                scaleX = avatarScale
                scaleY = avatarScale
            }
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val cx = size.width / 2f
            val cy = size.height * 0.47f
            val headRadius = size.minDimension * 0.32f

            // 1. Ambient Ground / Contact Shadow
            drawContactShadow(
                cx = cx,
                cy = size.height * 0.88f,
                radius = headRadius,
                avatarState = avatarState,
                celebrationProgress = celebrationProgress.value
            )

            // 2. Back Half of 3D Orbital Focus Ring (drawn behind head)
            drawOrbitalRingSegment(
                cx = cx,
                cy = cy,
                headRadius = headRadius,
                avatarState = avatarState,
                accent = primaryAccent,
                calcRotation = calculatingRotation,
                shieldPulse = shieldPulse,
                isFront = false
            )

            // 3. Antenna Stem & 3D Node
            draw3DAntenna(
                cx = cx,
                cy = cy,
                headRadius = headRadius,
                accent = primaryAccent,
                avatarState = avatarState,
                isDark = isDark
            )

            // 4. Dimensional 3D Sphere Body
            draw3DSphereBody(
                cx = cx,
                cy = cy,
                headRadius = headRadius,
                avatarState = avatarState,
                accent = primaryAccent,
                isDark = isDark
            )

            // 5. Embedded Recessed Glass Visor Plate
            drawRecessedVisor(
                cx = cx,
                cy = cy + headRadius * 0.06f,
                headRadius = headRadius,
                avatarState = avatarState,
                accent = primaryAccent,
                isDark = isDark
            )

            // 6. Contextual Eyes and Personality Badges
            val visorCenterY = cy + headRadius * 0.06f
            when (avatarState) {
                DailyLimitAvatarState.ACTIVE_IDLE -> {
                    draw3DActiveIdleEyes(cx, visorCenterY, blinkFraction, primaryAccent)
                }
                DailyLimitAvatarState.NO_LIMIT_PLANNING -> {
                    draw3DPlanningEyes(cx, visorCenterY, primaryAccent)
                    drawThoughtHologram(cx + headRadius * 0.85f, cy - headRadius * 0.9f, thoughtDotStep, primaryAccent)
                }
                DailyLimitAvatarState.EDITING_CALCULATING -> {
                    draw3DCalculatingEyes(cx, visorCenterY, calculatingPulse, primaryAccent)
                    drawCalculatingSparkle(cx + headRadius * 0.82f, cy + 1f, calculatingPulse, primaryAccent)
                }
                DailyLimitAvatarState.SAVED_CELEBRATION -> {
                    draw3DCelebrationEyes(cx, visorCenterY, primaryAccent)
                    drawCelebrationBurst(cx, cy, headRadius, celebrationProgress.value, primaryAccent)
                }
                DailyLimitAvatarState.LOCKED_FOCUSED -> {
                    draw3DLockedGuardianEyes(cx, visorCenterY, shieldPulse, primaryAccent)
                }
                DailyLimitAvatarState.DISABLED_RESTING -> {
                    draw3DSleepingEyes(cx, visorCenterY)
                    drawSleepingZFloat(cx + headRadius * 0.75f, cy - headRadius * 0.6f, sleepingZProgress)
                }
            }

            // 7. Front Half of 3D Orbital Focus Ring (drawn in front of head)
            drawOrbitalRingSegment(
                cx = cx,
                cy = cy,
                headRadius = headRadius,
                avatarState = avatarState,
                accent = primaryAccent,
                calcRotation = calculatingRotation,
                shieldPulse = shieldPulse,
                isFront = true
            )
        }
    }
}

/**
 * Soft ambient contact shadow below the avatar with perspective squash.
 */
private fun DrawScope.drawContactShadow(
    cx: Float,
    cy: Float,
    radius: Float,
    avatarState: DailyLimitAvatarState,
    celebrationProgress: Float
) {
    val heightMultiplier = when (avatarState) {
        DailyLimitAvatarState.SAVED_CELEBRATION -> 0.35f * (1f - celebrationProgress * 0.5f)
        DailyLimitAvatarState.DISABLED_RESTING -> 0.48f
        else -> 0.40f
    }
    val shadowWidth = radius * 1.55f
    val shadowHeight = radius * heightMultiplier
    val alpha = when (avatarState) {
        DailyLimitAvatarState.SAVED_CELEBRATION -> 0.22f * (1f - celebrationProgress * 0.4f)
        DailyLimitAvatarState.DISABLED_RESTING -> 0.25f
        else -> 0.38f
    }

    val shadowBrush = Brush.radialGradient(
        colors = listOf(Color.Black.copy(alpha = alpha), Color.Transparent),
        center = Offset(cx, cy),
        radius = shadowWidth / 2f
    )

    drawOval(
        brush = shadowBrush,
        topLeft = Offset(cx - shadowWidth / 2f, cy - shadowHeight / 2f),
        size = Size(shadowWidth, shadowHeight)
    )
}

/**
 * 3D spherical head with directional top-left key lighting, ambient occlusion,
 * bounce rim reflection, and specular highlight.
 */
private fun DrawScope.draw3DSphereBody(
    cx: Float,
    cy: Float,
    headRadius: Float,
    avatarState: DailyLimitAvatarState,
    accent: Color,
    isDark: Boolean
) {
    // 1. Primary spherical volume gradient (light source angled at top-left)
    val lightSource = Offset(cx - headRadius * 0.35f, cy - headRadius * 0.38f)
    val sphereGradient = if (isDark) {
        Brush.radialGradient(
            colors = listOf(
                Color(0xFF384355), // Top-left specular diffuse highlight
                Color(0xFF222935), // Midtone surface
                Color(0xFF13171F), // Shadow core
                Color(0xFF0D0F14)  // Outer dark ambient occlusion
            ),
            center = lightSource,
            radius = headRadius * 1.45f
        )
    } else {
        Brush.radialGradient(
            colors = listOf(
                Color(0xFFFFFFFF),
                Color(0xFFE9EDF2),
                Color(0xFFCBD3DC),
                Color(0xFFA6B0BC)
            ),
            center = lightSource,
            radius = headRadius * 1.45f
        )
    }

    drawCircle(
        brush = sphereGradient,
        radius = headRadius,
        center = Offset(cx, cy)
    )

    // 2. Subtle bottom bounce reflection (gives believable ground bounce depth)
    val bounceColor = if (avatarState == DailyLimitAvatarState.LOCKED_FOCUSED) {
        accent.copy(alpha = 0.25f)
    } else if (avatarState == DailyLimitAvatarState.SAVED_CELEBRATION) {
        accent.copy(alpha = 0.3f)
    } else {
        accent.copy(alpha = 0.12f)
    }

    val bounceBrush = Brush.verticalGradient(
        colors = listOf(Color.Transparent, bounceColor),
        startY = cy + headRadius * 0.2f,
        endY = cy + headRadius
    )
    drawCircle(
        brush = bounceBrush,
        radius = headRadius,
        center = Offset(cx, cy)
    )

    // 3. Crisp dimensional outer rim stroke
    val rimColor = when (avatarState) {
        DailyLimitAvatarState.LOCKED_FOCUSED -> accent.copy(alpha = 0.8f)
        DailyLimitAvatarState.SAVED_CELEBRATION -> accent
        DailyLimitAvatarState.ACTIVE_IDLE -> accent.copy(alpha = 0.45f)
        DailyLimitAvatarState.EDITING_CALCULATING -> accent.copy(alpha = 0.65f)
        DailyLimitAvatarState.NO_LIMIT_PLANNING -> Color(0xFF6B7280).copy(alpha = 0.35f)
        DailyLimitAvatarState.DISABLED_RESTING -> Color(0xFF4B5563).copy(alpha = 0.25f)
    }
    drawCircle(
        color = rimColor,
        radius = headRadius,
        center = Offset(cx, cy),
        style = Stroke(width = 1.1.dp.toPx())
    )

    // 4. Glossy Specular Sheen (top-left glass glint)
    val specularCenter = Offset(cx - headRadius * 0.36f, cy - headRadius * 0.38f)
    val specularRadius = headRadius * 0.45f
    val specularBrush = Brush.radialGradient(
        colors = listOf(
            Color.White.copy(alpha = if (isDark) 0.55f else 0.85f),
            Color.White.copy(alpha = 0f)
        ),
        center = specularCenter,
        radius = specularRadius
    )
    drawCircle(
        brush = specularBrush,
        radius = specularRadius,
        center = specularCenter
    )
}

/**
 * 3D tilted orbital focus ring inspired by Re:Focus's circular logo.
 * Tilted in 3D perspective so back half passes behind the head and front half passes in front.
 */
private fun DrawScope.drawOrbitalRingSegment(
    cx: Float,
    cy: Float,
    headRadius: Float,
    avatarState: DailyLimitAvatarState,
    accent: Color,
    calcRotation: Float,
    shieldPulse: Float,
    isFront: Boolean
) {
    val ringRadiusX = headRadius + 3.2.dp.toPx()
    val ringRadiusY = ringRadiusX * 0.46f // perspective foreshortening

    val tiltAngle = when (avatarState) {
        DailyLimitAvatarState.EDITING_CALCULATING -> -22f + (calcRotation % 360f) * 0.1f
        DailyLimitAvatarState.LOCKED_FOCUSED -> 0f // locked level shield barrier
        DailyLimitAvatarState.DISABLED_RESTING -> -12f
        else -> -20f
    }

    val alpha = when (avatarState) {
        DailyLimitAvatarState.LOCKED_FOCUSED -> 0.85f * shieldPulse.coerceIn(0.6f, 1f)
        DailyLimitAvatarState.SAVED_CELEBRATION -> 0.95f
        DailyLimitAvatarState.EDITING_CALCULATING -> 0.8f
        DailyLimitAvatarState.ACTIVE_IDLE -> 0.6f
        DailyLimitAvatarState.NO_LIMIT_PLANNING -> 0.35f
        DailyLimitAvatarState.DISABLED_RESTING -> 0.18f
    }

    val ringColor = when (avatarState) {
        DailyLimitAvatarState.DISABLED_RESTING -> Color(0xFF6B7280).copy(alpha = alpha)
        DailyLimitAvatarState.NO_LIMIT_PLANNING -> Color(0xFF9CA3AF).copy(alpha = alpha)
        else -> accent.copy(alpha = alpha)
    }

    // Front half: angles 0 to 180 (lower arc, facing viewer)
    // Back half: angles 180 to 360 (upper arc, behind sphere)
    val startAngle = if (isFront) 10f else 190f
    val sweepAngle = 160f

    rotate(degrees = tiltAngle, pivot = Offset(cx, cy)) {
        drawArc(
            color = ringColor,
            startAngle = startAngle,
            sweepAngle = sweepAngle,
            useCenter = false,
            topLeft = Offset(cx - ringRadiusX, cy - ringRadiusY),
            size = Size(ringRadiusX * 2, ringRadiusY * 2),
            style = Stroke(
                width = if (avatarState == DailyLimitAvatarState.LOCKED_FOCUSED) 1.6.dp.toPx() else 1.25.dp.toPx(),
                cap = StrokeCap.Round
            )
        )

        // Highlight bead revolving on the orbital ring during calculation or active idle
        if (isFront && (avatarState == DailyLimitAvatarState.EDITING_CALCULATING || avatarState == DailyLimitAvatarState.ACTIVE_IDLE)) {
            val beadFraction = if (avatarState == DailyLimitAvatarState.EDITING_CALCULATING) {
                ((calcRotation % 180f) / 180f)
            } else {
                0.5f
            }
            val beadAngleRad = (startAngle + sweepAngle * beadFraction) * (PI / 180f).toFloat()
            val beadX = cx + cos(beadAngleRad) * ringRadiusX
            val beadY = cy + sin(beadAngleRad) * ringRadiusY

            drawCircle(
                color = Color.White.copy(alpha = 0.9f),
                radius = 1.1.dp.toPx(),
                center = Offset(beadX, beadY)
            )
        }
    }
}

/**
 * Sleek metallic top antenna with a 3D glass jewel node.
 */
private fun DrawScope.draw3DAntenna(
    cx: Float,
    cy: Float,
    headRadius: Float,
    accent: Color,
    avatarState: DailyLimitAvatarState,
    isDark: Boolean
) {
    val stemStart = Offset(cx, cy - headRadius + 0.5f)
    val stemEnd = Offset(cx, cy - headRadius - 2.8.dp.toPx())

    // Stem with metallic gradient
    drawLine(
        brush = Brush.verticalGradient(
            colors = listOf(
                if (isDark) Color(0xFF6B7280) else Color(0xFF9CA3AF),
                if (isDark) Color(0xFF374151) else Color(0xFF6B7280)
            ),
            startY = stemEnd.y,
            endY = stemStart.y
        ),
        start = stemStart,
        end = stemEnd,
        strokeWidth = 1.25.dp.toPx(),
        cap = StrokeCap.Round
    )

    // Node: 3D illuminated pearl sphere
    val nodeRadius = 1.5.dp.toPx()
    val nodeLightSource = Offset(stemEnd.x - nodeRadius * 0.35f, stemEnd.y - nodeRadius * 0.35f)

    val nodeColor = when (avatarState) {
        DailyLimitAvatarState.LOCKED_FOCUSED -> accent
        DailyLimitAvatarState.SAVED_CELEBRATION -> accent
        DailyLimitAvatarState.ACTIVE_IDLE -> accent
        DailyLimitAvatarState.EDITING_CALCULATING -> accent
        DailyLimitAvatarState.NO_LIMIT_PLANNING -> Color(0xFF9CA3AF)
        DailyLimitAvatarState.DISABLED_RESTING -> Color(0xFF4B5563)
    }

    val nodeBrush = Brush.radialGradient(
        colors = listOf(
            Color.White.copy(alpha = 0.9f),
            nodeColor,
            nodeColor.copy(alpha = 0.7f)
        ),
        center = nodeLightSource,
        radius = nodeRadius * 1.5f
    )

    drawCircle(
        brush = nodeBrush,
        radius = nodeRadius,
        center = stemEnd
    )
}

/**
 * Curved recessed dark-glass visor plate embedded in the front face of the head.
 */
private fun DrawScope.drawRecessedVisor(
    cx: Float,
    cy: Float,
    headRadius: Float,
    avatarState: DailyLimitAvatarState,
    accent: Color,
    isDark: Boolean
) {
    val visorWidth = headRadius * 1.32f
    val visorHeight = headRadius * 0.82f
    val cornerRadius = CornerRadius(visorHeight / 2f, visorHeight / 2f)

    val visorRect = RoundRect(
        left = cx - visorWidth / 2f,
        top = cy - visorHeight / 2f,
        right = cx + visorWidth / 2f,
        bottom = cy + visorHeight / 2f,
        cornerRadius = cornerRadius
    )

    val visorPath = Path().apply {
        addRoundRect(visorRect)
    }

    // 1. Visor dark glass base (obsidian tint)
    val visorBg = if (isDark) {
        Brush.verticalGradient(
            colors = listOf(Color(0xFF0A0D12), Color(0xFF050608)),
            startY = cy - visorHeight / 2f,
            endY = cy + visorHeight / 2f
        )
    } else {
        Brush.verticalGradient(
            colors = listOf(Color(0xFF1E242C), Color(0xFF11141A)),
            startY = cy - visorHeight / 2f,
            endY = cy + visorHeight / 2f
        )
    }
    drawPath(visorPath, brush = visorBg)

    // 2. Visor inner high-tech edge bevel
    val rimColor = when (avatarState) {
        DailyLimitAvatarState.LOCKED_FOCUSED -> accent.copy(alpha = 0.45f)
        DailyLimitAvatarState.SAVED_CELEBRATION -> accent.copy(alpha = 0.5f)
        else -> Color(0xFF2C3542).copy(alpha = 0.7f)
    }
    drawPath(
        visorPath,
        color = rimColor,
        style = Stroke(width = 0.9.dp.toPx())
    )

    // 3. Subtle glass glint line across the top half of the visor
    val glintPath = Path().apply {
        moveTo(cx - visorWidth * 0.35f, cy - visorHeight * 0.28f)
        lineTo(cx + visorWidth * 0.35f, cy - visorHeight * 0.28f)
    }
    drawPath(
        glintPath,
        color = Color.White.copy(alpha = 0.14f),
        style = Stroke(width = 0.8.dp.toPx(), cap = StrokeCap.Round)
    )
}

/**
 * Lively, awake eyes with 3D depth glow and organic micro-blinking.
 */
private fun DrawScope.draw3DActiveIdleEyes(
    cx: Float,
    cy: Float,
    blinkFraction: Float,
    accent: Color
) {
    val eyeSpacing = 3.8.dp.toPx()
    val eyeWidth = 2.2.dp.toPx()
    val fullEyeHeight = 3.6.dp.toPx()
    val eyeHeight = fullEyeHeight * blinkFraction.coerceAtLeast(0.08f)

    listOf(cx - eyeSpacing, cx + eyeSpacing).forEach { eyeX ->
        // Soft LED glow aura
        drawOval(
            color = accent.copy(alpha = 0.28f),
            topLeft = Offset(eyeX - eyeWidth * 0.8f, cy - eyeHeight * 0.8f),
            size = Size(eyeWidth * 1.6f, eyeHeight * 1.6f)
        )
        // Core glowing eye
        drawOval(
            color = accent,
            topLeft = Offset(eyeX - eyeWidth / 2f, cy - eyeHeight / 2f),
            size = Size(eyeWidth, eyeHeight)
        )
        // Specular eye gloss glint
        if (blinkFraction > 0.65f) {
            drawCircle(
                color = Color.White.copy(alpha = 0.9f),
                radius = 0.65.dp.toPx(),
                center = Offset(eyeX + 0.45.dp.toPx(), cy - 0.65.dp.toPx())
            )
        }
    }
}

/**
 * Inquisitive eyes looking up & sideways with thinking expression.
 */
private fun DrawScope.draw3DPlanningEyes(
    cx: Float,
    cy: Float,
    accent: Color
) {
    val eyeSpacing = 3.8.dp.toPx()
    val eyeRadius = 1.45.dp.toPx()
    val lookOffset = Offset(0.9.dp.toPx(), -1.1.dp.toPx())

    listOf(cx - eyeSpacing, cx + eyeSpacing).forEach { eyeX ->
        val center = Offset(eyeX, cy) + lookOffset
        drawCircle(
            color = accent.copy(alpha = 0.25f),
            radius = eyeRadius * 1.6f,
            center = center
        )
        drawCircle(
            color = accent,
            radius = eyeRadius,
            center = center
        )
        drawCircle(
            color = Color.White.copy(alpha = 0.9f),
            radius = 0.5.dp.toPx(),
            center = center + Offset(0.35.dp.toPx(), -0.35.dp.toPx())
        )
    }
}

/**
 * Holographic thought particles floating upward during limit planning.
 */
private fun DrawScope.drawThoughtHologram(
    x: Float,
    y: Float,
    dotStep: Float,
    accent: Color
) {
    val dots = listOf(
        Offset(x, y),
        Offset(x + 2.4.dp.toPx(), y - 2.2.dp.toPx()),
        Offset(x + 5.2.dp.toPx(), y - 4.6.dp.toPx())
    )
    dots.forEachIndexed { index, offset ->
        val alpha = if (dotStep >= index.toFloat()) 0.85f else 0.22f
        val radius = (0.9f + index * 0.35f).dp.toPx()
        drawCircle(
            color = accent.copy(alpha = alpha * 0.4f),
            radius = radius * 1.5f,
            center = offset
        )
        drawCircle(
            color = accent.copy(alpha = alpha),
            radius = radius,
            center = offset
        )
    }
}

/**
 * Focused, analytical scanning eyes tracking horizontally during number input.
 */
private fun DrawScope.draw3DCalculatingEyes(
    cx: Float,
    cy: Float,
    pulse: Float,
    accent: Color
) {
    val eyeSpacing = 4.0.dp.toPx()
    val eyeWidth = 2.6.dp.toPx()
    val eyeHeight = 3.5.dp.toPx()
    val trackingX = (pulse - 0.5f) * 1.1.dp.toPx()

    listOf(cx - eyeSpacing, cx + eyeSpacing).forEach { eyeX ->
        drawOval(
            color = accent.copy(alpha = 0.3f),
            topLeft = Offset(eyeX - eyeWidth * 0.75f, cy - eyeHeight * 0.75f),
            size = Size(eyeWidth * 1.5f, eyeHeight * 1.5f)
        )
        drawOval(
            color = accent,
            topLeft = Offset(eyeX - eyeWidth / 2f, cy - eyeHeight / 2f),
            size = Size(eyeWidth, eyeHeight)
        )
        drawCircle(
            color = Color.White.copy(alpha = 0.92f),
            radius = 0.75.dp.toPx(),
            center = Offset(eyeX + trackingX, cy - 0.3.dp.toPx())
        )
    }
}

/**
 * Subtle arithmetic sparkle indicator (+) pulsing during calculation.
 */
private fun DrawScope.drawCalculatingSparkle(
    x: Float,
    y: Float,
    pulse: Float,
    accent: Color
) {
    val size = 2.4.dp.toPx()
    val alpha = 0.4f + pulse * 0.55f

    drawLine(
        color = accent.copy(alpha = alpha),
        start = Offset(x - size, y),
        end = Offset(x + size, y),
        strokeWidth = 1.1.dp.toPx(),
        cap = StrokeCap.Round
    )
    drawLine(
        color = accent.copy(alpha = alpha),
        start = Offset(x, y - size),
        end = Offset(x, y + size),
        strokeWidth = 1.1.dp.toPx(),
        cap = StrokeCap.Round
    )
}

/**
 * Cheerful joyful eyes (^ ^) celebrating a saved limit.
 */
private fun DrawScope.draw3DCelebrationEyes(
    cx: Float,
    cy: Float,
    accent: Color
) {
    val eyeSpacing = 3.8.dp.toPx()
    val arcWidth = 3.0.dp.toPx()
    val strokeWidth = 1.45.dp.toPx()

    listOf(cx - eyeSpacing, cx + eyeSpacing).forEach { eyeX ->
        val path = Path().apply {
            moveTo(eyeX - arcWidth / 2f, cy + 0.6.dp.toPx())
            quadraticBezierTo(eyeX, cy - 2.0.dp.toPx(), eyeX + arcWidth / 2f, cy + 0.6.dp.toPx())
        }
        drawPath(path, color = accent.copy(alpha = 0.35f), style = Stroke(width = strokeWidth * 1.8f, cap = StrokeCap.Round))
        drawPath(path, color = accent, style = Stroke(width = strokeWidth, cap = StrokeCap.Round))
    }
}

/**
 * Multi-directional radiant celebration starburst particles.
 */
private fun DrawScope.drawCelebrationBurst(
    cx: Float,
    cy: Float,
    radius: Float,
    progress: Float,
    accent: Color
) {
    if (progress <= 0f) return
    val burstDistance = radius + (3.5.dp.toPx() + progress * 6.5.dp.toPx())
    val alpha = (1f - progress).coerceIn(0f, 1f)
    val angles = listOf(-45f, 45f, 135f, 225f)

    angles.forEach { angleDeg ->
        val rad = angleDeg * (PI / 180f).toFloat()
        val sx = cx + cos(rad) * burstDistance
        val sy = cy + sin(rad) * burstDistance
        val sparkleSize = (2f * (1f - progress * 0.45f)).dp.toPx()

        drawLine(
            color = accent.copy(alpha = alpha),
            start = Offset(sx - sparkleSize, sy),
            end = Offset(sx + sparkleSize, sy),
            strokeWidth = 1.0.dp.toPx(),
            cap = StrokeCap.Round
        )
        drawLine(
            color = accent.copy(alpha = alpha),
            start = Offset(sx, sy - sparkleSize),
            end = Offset(sx, sy + sparkleSize),
            strokeWidth = 1.0.dp.toPx(),
            cap = StrokeCap.Round
        )
    }
}

/**
 * Resolute guardian visor for Strict Mode and Limit Reached.
 * Confident, focused gaze with a protective horizontal shield beam.
 */
private fun DrawScope.draw3DLockedGuardianEyes(
    cx: Float,
    cy: Float,
    shieldPulse: Float,
    accent: Color
) {
    val beamWidth = 9.0.dp.toPx()
    val beamHeight = 2.4.dp.toPx()

    // Protective visor core glow beam
    drawOval(
        color = accent.copy(alpha = 0.32f * shieldPulse.coerceIn(0.7f, 1f)),
        topLeft = Offset(cx - beamWidth * 0.6f, cy - beamHeight * 0.8f),
        size = Size(beamWidth * 1.2f, beamHeight * 1.6f)
    )

    // Solid steady horizontal visor slit
    drawRoundRect(
        color = accent,
        topLeft = Offset(cx - beamWidth / 2f, cy - beamHeight / 2f),
        size = Size(beamWidth, beamHeight),
        cornerRadius = CornerRadius(beamHeight / 2f, beamHeight / 2f)
    )

    // Two vigilant micro-pupil foci within the visor bar
    val pupilSpacing = 3.6.dp.toPx()
    listOf(cx - pupilSpacing, cx + pupilSpacing).forEach { px ->
        drawCircle(
            color = Color.White.copy(alpha = 0.95f),
            radius = 0.7.dp.toPx(),
            center = Offset(px, cy)
        )
    }
}

/**
 * Peaceful sleeping eyes (crescent arcs).
 */
private fun DrawScope.draw3DSleepingEyes(
    cx: Float,
    cy: Float
) {
    val eyeSpacing = 3.8.dp.toPx()
    val arcWidth = 2.8.dp.toPx()
    val strokeWidth = 1.2.dp.toPx()
    val sleepColor = Color(0xFF6B7280).copy(alpha = 0.7f)

    listOf(cx - eyeSpacing, cx + eyeSpacing).forEach { eyeX ->
        val path = Path().apply {
            moveTo(eyeX - arcWidth / 2f, cy - 0.4.dp.toPx())
            quadraticBezierTo(eyeX, cy + 1.6.dp.toPx(), eyeX + arcWidth / 2f, cy - 0.4.dp.toPx())
        }
        drawPath(path, color = sleepColor, style = Stroke(width = strokeWidth, cap = StrokeCap.Round))
    }
}

/**
 * Drifting sleeping 'Z' with sinusoidal sway.
 */
private fun DrawScope.drawSleepingZFloat(
    x: Float,
    y: Float,
    progress: Float
) {
    val zX = x + sin(progress * PI.toFloat() * 2f) * 1.2.dp.toPx()
    val zY = y - progress * 7.5.dp.toPx()
    val alpha = (sin(progress * PI.toFloat())).coerceIn(0f, 0.85f)
    val zSize = 2.2.dp.toPx()
    val strokeColor = Color(0xFF9CA3AF).copy(alpha = alpha)

    val zPath = Path().apply {
        moveTo(zX - zSize, zY - zSize)
        lineTo(zX + zSize, zY - zSize)
        lineTo(zX - zSize, zY + zSize)
        lineTo(zX + zSize, zY + zSize)
    }
    drawPath(zPath, color = strokeColor, style = Stroke(width = 1.1.dp.toPx(), cap = StrokeCap.Round))
}
