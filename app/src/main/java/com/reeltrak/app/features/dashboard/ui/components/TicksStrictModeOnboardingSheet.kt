package com.reeltrak.app.features.dashboard.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.Block
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.reeltrak.app.core.ui.theme.MotionTokens
import com.reeltrak.app.core.ui.theme.ReFocusColors
import com.reeltrak.app.core.ui.theme.SoraFontFamily
import com.reeltrak.app.core.ui.theme.isReducedMotionPreferred
import kotlinx.coroutines.delay

/**
 * Interactive, Gen-Z friendly information sheet for Ticks Strict Mode.
 * Communicates one clear message: Strict Mode helps you beat doomscrolling
 * and stick to your screen-time goals.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TicksStrictModeOnboardingSheet(
    isEntitled: Boolean,
    onDismissRequest: () -> Unit,
    onEnableStrictMode: () -> Unit,
    onGetPremiumClick: () -> Unit,
    sheetState: SheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
) {
    val reducedMotion = isReducedMotionPreferred()
    val scrollState = rememberScrollState()

    ModalBottomSheet(
        onDismissRequest = onDismissRequest,
        sheetState = sheetState,
        containerColor = ReFocusColors.background,
        dragHandle = null,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(scrollState)
                .padding(horizontal = 24.dp, vertical = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Top bar with pill badge & close button
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = CircleShape,
                    color = ReFocusColors.accent.copy(alpha = 0.12f),
                    border = BorderStroke(1.dp, ReFocusColors.accent.copy(alpha = 0.25f))
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Lock,
                            contentDescription = null,
                            tint = ReFocusColors.accent,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = "STRICT MODE",
                            fontFamily = SoraFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 11.sp,
                            letterSpacing = 0.8.sp,
                            color = ReFocusColors.accent
                        )
                    }
                }

                IconButton(
                    onClick = onDismissRequest,
                    modifier = Modifier.size(36.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Close",
                        tint = ReFocusColors.textSecondary
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Animated Hero Illustration
            StrictModeHeroVisual(reducedMotion = reducedMotion)

            Spacer(modifier = Modifier.height(20.dp))

            // Headline
            Text(
                text = "Your scrolling habits?\nWe're keeping them in check.",
                fontFamily = SoraFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 24.sp,
                lineHeight = 30.sp,
                color = ReFocusColors.textPrimary,
                textAlign = TextAlign.Center
            )

            Spacer(modifier = Modifier.height(10.dp))

            // Supporting text
            Text(
                text = "Say goodbye to endless scrolling. Strict Mode helps you stop doomscrolling, stick to your screen-time limits, and avoid falling into the 'just 5 more minutes' trap.",
                fontSize = 14.sp,
                lineHeight = 21.sp,
                color = ReFocusColors.textSecondary,
                textAlign = TextAlign.Center
            )

            Spacer(modifier = Modifier.height(22.dp))

            // 4 concise, scannable feature cards
            val features = remember {
                listOf(
                    StrictFeatureItem(
                        icon = Icons.Outlined.Block,
                        title = "No more endless scrolling",
                        subtitle = "Break free from the scroll rabbit hole.",
                        accent = Color(0xFFEF4444)
                    ),
                    StrictFeatureItem(
                        icon = Icons.Outlined.Timer,
                        title = "Stay within your limits",
                        subtitle = "Don't let 'just 5 more minutes' turn into an hour.",
                        accent = Color(0xFFF59E0B)
                    ),
                    StrictFeatureItem(
                        icon = Icons.Outlined.NotificationsActive,
                        title = "Less mindless scrolling",
                        subtitle = "Get nudged when you're spending too much time on distracting apps.",
                        accent = Color(0xFF3B82F6)
                    ),
                    StrictFeatureItem(
                        icon = Icons.Outlined.Shield,
                        title = "Stay in control",
                        subtitle = "Build better screen habits without constantly fighting yourself.",
                        accent = Color(0xFF10B981)
                    )
                )
            }

            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                features.forEachIndexed { index, item ->
                    StrictModeFeatureCard(
                        item = item,
                        index = index,
                        reducedMotion = reducedMotion
                    )
                }
            }

            Spacer(modifier = Modifier.height(20.dp))

            // Closing line
            Text(
                text = "Your time is yours. Don't let the scroll steal it.",
                fontFamily = SoraFontFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 14.sp,
                color = ReFocusColors.textPrimary,
                textAlign = TextAlign.Center
            )

            Spacer(modifier = Modifier.height(16.dp))

            // Primary CTA
            Button(
                onClick = {
                    if (isEntitled) {
                        onEnableStrictMode()
                    } else {
                        onGetPremiumClick()
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp),
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = ReFocusColors.accent,
                    contentColor = Color.White
                )
            ) {
                Text(
                    text = if (isEntitled) "Let's lock in" else "Unlock Strict Mode",
                    fontFamily = SoraFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp
                )
                Spacer(modifier = Modifier.width(8.dp))
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
            }

            Spacer(modifier = Modifier.height(8.dp))
        }
    }
}

private data class StrictFeatureItem(
    val icon: ImageVector,
    val title: String,
    val subtitle: String,
    val accent: Color
)

@Composable
private fun StrictModeHeroVisual(reducedMotion: Boolean) {
    val infiniteTransition = rememberInfiniteTransition(label = "strict_hero")
    val pulse by infiniteTransition.animateFloat(
        initialValue = 0.94f,
        targetValue = 1.06f,
        animationSpec = infiniteRepeatable(
            animation = tween(1800, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse"
    )
    val sweep by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(6000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "sweep"
    )

    val effectiveScale = if (reducedMotion) 1f else pulse

    Box(
        modifier = Modifier
            .size(120.dp)
            .clip(CircleShape)
            .background(
                Brush.radialGradient(
                    colors = listOf(
                        ReFocusColors.accent.copy(alpha = 0.22f),
                        ReFocusColors.accent.copy(alpha = 0.04f),
                        Color.Transparent
                    )
                )
            ),
        contentAlignment = Alignment.Center
    ) {
        val accentColor = ReFocusColors.accent
        Canvas(modifier = Modifier.size(104.dp)) {
            val strokeWidth = 3.dp.toPx()
            drawCircle(
                color = accentColor.copy(alpha = 0.18f),
                style = Stroke(width = strokeWidth)
            )
            if (!reducedMotion) {
                drawArc(
                    brush = Brush.sweepGradient(
                        colors = listOf(
                            Color.Transparent,
                            accentColor,
                            Color.Transparent
                        )
                    ),
                    startAngle = sweep,
                    sweepAngle = 110f,
                    useCenter = false,
                    style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
                )
            }
        }

        Surface(
            modifier = Modifier
                .size(64.dp)
                .scale(effectiveScale),
            shape = CircleShape,
            color = ReFocusColors.accent.copy(alpha = 0.16f),
            border = BorderStroke(1.5.dp, ReFocusColors.accent.copy(alpha = 0.5f))
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Outlined.Shield,
                    contentDescription = "Strict Mode Protection",
                    tint = ReFocusColors.accent,
                    modifier = Modifier.size(32.dp)
                )
            }
        }
    }
}

@Composable
private fun StrictModeFeatureCard(
    item: StrictFeatureItem,
    index: Int,
    reducedMotion: Boolean
) {
    val alpha = remember { Animatable(if (reducedMotion) 1f else 0f) }
    LaunchedEffect(Unit) {
        if (!reducedMotion) {
            delay(index * 60L)
            alpha.animateTo(1f, tween(280))
        }
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = ReFocusColors.surfaceElevated.copy(alpha = 0.45f * alpha.value),
        border = BorderStroke(1.dp, ReFocusColors.border.copy(alpha = 0.5f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(item.accent.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = item.icon,
                    contentDescription = null,
                    tint = item.accent,
                    modifier = Modifier.size(20.dp)
                )
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.title,
                    fontFamily = SoraFontFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 14.sp,
                    color = ReFocusColors.textPrimary
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = item.subtitle,
                    fontSize = 12.5.sp,
                    lineHeight = 17.sp,
                    color = ReFocusColors.textSecondary
                )
            }
        }
    }
}
