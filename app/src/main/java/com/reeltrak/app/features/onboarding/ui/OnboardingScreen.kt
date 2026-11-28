package com.reeltrak.app.features.onboarding.ui

import android.Manifest
import android.content.Intent
import android.content.res.Configuration
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.DrawableRes
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.reeltrak.app.R
import com.reeltrak.app.core.permission.PermissionSetupManager
import com.reeltrak.app.core.permission.PermissionState
import com.reeltrak.app.core.ui.theme.GenesisTheme
import com.reeltrak.app.core.ui.theme.MotionTokens
import com.reeltrak.app.core.ui.theme.ReFocusTheme
import com.reeltrak.app.core.ui.theme.SoraFontFamily
import com.reeltrak.app.features.onboarding.model.ScrollingProjection
import com.reeltrak.app.features.onboarding.viewmodel.OnboardingViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun OnboardingScreen(
    isAuthenticated: Boolean = false,
    onSetupComplete: (explorePremium: Boolean) -> Unit,
    viewModel: OnboardingViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val colors = ReFocusTheme.colors
    val reducedMotion = isSystemReducedMotion()

    val initialStep by viewModel.savedStep.collectAsState(initial = 0)
    var currentStep by remember(initialStep) { mutableIntStateOf(initialStep.coerceAtMost(5)) }
    val totalSteps = 6

    LaunchedEffect(currentStep) {
        viewModel.updateStep(currentStep)
    }

    // Interactive habit inputs
    val dailyMinutes by viewModel.dailyMinutes.collectAsState()
    val selectedGoals by viewModel.selectedGoals.collectAsState()

    // Live permission capabilities
    var isOverlayGranted by remember { mutableStateOf(Settings.canDrawOverlays(context)) }
    var isAccessibilityGranted by remember {
        mutableStateOf(PermissionSetupManager.getAccessibilityServiceState(context) == PermissionState.GRANTED)
    }
    var isNotificationGranted by remember {
        mutableStateOf(PermissionSetupManager.getNotificationPermissionState(context) == PermissionState.GRANTED)
    }

    var showAccessibilityDisclosureDialog by remember { mutableStateOf(false) }
    var showFreeConfirmationDialog by remember { mutableStateOf(false) }
    var showLoginIntroDialog by rememberSaveable { mutableStateOf(false) }

    val isAndroid13Plus = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU

    // Refresh permissions on resume
    val refreshPermissions = {
        isOverlayGranted = Settings.canDrawOverlays(context)
        isAccessibilityGranted = PermissionSetupManager.getAccessibilityServiceState(context) == PermissionState.GRANTED
        isNotificationGranted = PermissionSetupManager.getNotificationPermissionState(context) == PermissionState.GRANTED
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                refreshPermissions()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    val notificationLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) {
        refreshPermissions()
    }

    BackHandler(enabled = currentStep > 0) {
        currentStep -= 1
    }

    Scaffold(
        containerColor = colors.background,
        contentColor = colors.textPrimary,
        topBar = {
            if (currentStep > 0) {
                OnboardingTopBar(
                    currentStep = currentStep,
                    totalSteps = totalSteps,
                    onBack = { currentStep -= 1 },
                    onSkip = if (currentStep == 3) {
                        { currentStep = 4 } // Skip Screen 4 (Goals) directly to Screen 5
                    } else null
                )
            }
        }
    ) { paddingValues ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
        ) {
            // Direction-aware screen transition with brand motion curves
            AnimatedContent(
                targetState = currentStep,
                transitionSpec = {
                    if (reducedMotion) {
                        fadeIn(animationSpec = tween(MotionTokens.DurationInstant)) togetherWith
                                fadeOut(animationSpec = tween(MotionTokens.DurationInstant))
                    } else if (targetState > initialState) {
                        // Forward: incoming slides from right with spring decel; outgoing slides to left with decel
                        (slideInHorizontally(
                            initialOffsetX = { fullWidth -> (fullWidth * 0.14f).toInt() },
                            animationSpec = tween(
                                durationMillis = MotionTokens.DurationMedium,
                                easing = MotionTokens.SmoothSpringDecel
                            )
                        ) + fadeIn(
                            animationSpec = tween(
                                durationMillis = MotionTokens.DurationMedium,
                                easing = MotionTokens.SmoothSpringDecel
                            )
                        )).togetherWith(
                            slideOutHorizontally(
                                targetOffsetX = { fullWidth -> (-fullWidth * 0.12f).toInt() },
                                animationSpec = tween(
                                    durationMillis = MotionTokens.DurationQuick,
                                    easing = MotionTokens.EmphasizedAccelerate
                                )
                            ) + fadeOut(
                                animationSpec = tween(
                                    durationMillis = MotionTokens.DurationQuick,
                                    easing = MotionTokens.EmphasizedAccelerate
                                )
                            )
                        )
                    } else {
                        // Backward: incoming slides from left; outgoing slides to right
                        (slideInHorizontally(
                            initialOffsetX = { fullWidth -> (-fullWidth * 0.14f).toInt() },
                            animationSpec = tween(
                                durationMillis = MotionTokens.DurationMedium,
                                easing = MotionTokens.SmoothSpringDecel
                            )
                        ) + fadeIn(
                            animationSpec = tween(
                                durationMillis = MotionTokens.DurationMedium,
                                easing = MotionTokens.SmoothSpringDecel
                            )
                        )).togetherWith(
                            slideOutHorizontally(
                                targetOffsetX = { fullWidth -> (fullWidth * 0.12f).toInt() },
                                animationSpec = tween(
                                    durationMillis = MotionTokens.DurationQuick,
                                    easing = MotionTokens.EmphasizedAccelerate
                                )
                            ) + fadeOut(
                                animationSpec = tween(
                                    durationMillis = MotionTokens.DurationQuick,
                                    easing = MotionTokens.EmphasizedAccelerate
                                )
                            )
                        )
                    }
                },
                label = "OnboardingStepContent",
                modifier = Modifier.fillMaxSize()
            ) { step ->
                when (step) {
                    0 -> Screen1TheHook(
                        onContinue = { currentStep = 1 }
                    )
                    1 -> Screen2HabitSelection(
                        selectedMinutes = dailyMinutes,
                        onSelectMinutes = { viewModel.setDailyMinutes(it) },
                        onContinue = { currentStep = 2 }
                    )
                    2 -> Screen3TheRealization(
                        dailyMinutes = dailyMinutes,
                        onContinue = { currentStep = 3 }
                    )
                    3 -> Screen4MakeItPersonal(
                        selectedGoals = selectedGoals,
                        onToggleGoal = { viewModel.toggleGoal(it) },
                        onContinue = { currentStep = 4 }
                    )
                    4 -> Screen5IntroduceReFocus(
                        onContinue = { currentStep = 5 }
                    )
                    5 -> Screen7PremiumIntroduction(
                        onExplorePremium = {
                            if (isAuthenticated) {
                                viewModel.completeOnboarding(intent = 0, explorePremium = true)
                                onSetupComplete(true)
                            } else {
                                showLoginIntroDialog = true
                            }
                        },
                        onContinueWithFree = {
                            showFreeConfirmationDialog = true
                        }
                    )
                }
            }
        }
    }

    // Accessibility Disclosure Dialog
    if (showAccessibilityDisclosureDialog) {
        val openSettingsInteractionSource = remember { MutableInteractionSource() }
        val cancelInteractionSource = remember { MutableInteractionSource() }

        AlertDialog(
            onDismissRequest = { showAccessibilityDisclosureDialog = false },
            containerColor = colors.surfaceElevated,
            title = {
                Text(
                    text = "Accessibility Permission",
                    fontFamily = SoraFontFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 18.sp,
                    color = colors.textPrimary
                )
            },
            text = {
                Text(
                    text = "Ticks uses the Android Accessibility Service strictly on your device to detect short-form video transitions in Instagram and YouTube.\n\n" +
                            "• Zero audio or video recording\n" +
                            "• Zero keystroke or password tracking\n" +
                            "• Zero personal data uploaded or shared\n\n" +
                            "Enable Ticks in the Accessibility settings screen that opens next.",
                    fontFamily = SoraFontFamily,
                    fontWeight = FontWeight.Normal,
                    fontSize = 14.sp,
                    lineHeight = 20.sp,
                    color = colors.textSecondary
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showAccessibilityDisclosureDialog = false
                        PermissionSetupManager.openAccessibilitySettings(context)
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.accent,
                        contentColor = colors.onAccent
                    ),
                    shape = RoundedCornerShape(10.dp),
                    interactionSource = openSettingsInteractionSource,
                    modifier = Modifier
                        .defaultMinSize(minHeight = 48.dp)
                        .onboardingTactilePress(interactionSource = openSettingsInteractionSource)
                ) {
                    Text("Open Settings", fontFamily = SoraFontFamily, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showAccessibilityDisclosureDialog = false },
                    interactionSource = cancelInteractionSource,
                    modifier = Modifier.onboardingTactilePress(interactionSource = cancelInteractionSource)
                ) {
                    Text("Cancel", fontFamily = SoraFontFamily, color = colors.textMuted)
                }
            }
        )
    }

    // Free Confirmation Dialog
    if (showFreeConfirmationDialog) {
        val startUsingInteractionSource = remember { MutableInteractionSource() }

        AlertDialog(
            onDismissRequest = { showFreeConfirmationDialog = false },
            containerColor = colors.surfaceElevated,
            title = {
                Text(
                    text = "That's completely fine.",
                    fontFamily = SoraFontFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 20.sp,
                    color = colors.textPrimary
                )
            },
            text = {
                Text(
                    text = "You can still use Ticks to count your reels automatically with the floating counter. Premium features are here whenever you need them.",
                    fontFamily = SoraFontFamily,
                    fontWeight = FontWeight.Normal,
                    fontSize = 15.sp,
                    lineHeight = 22.sp,
                    color = colors.textSecondary
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showFreeConfirmationDialog = false
                        viewModel.completeOnboarding(intent = 0, explorePremium = false)
                        onSetupComplete(false)
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.accent,
                        contentColor = colors.onAccent
                    ),
                    shape = RoundedCornerShape(10.dp),
                    interactionSource = startUsingInteractionSource,
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp)
                        .onboardingTactilePress(interactionSource = startUsingInteractionSource)
                ) {
                    Text(
                        "Start using ticks",
                        fontFamily = SoraFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 15.sp
                    )
                }
            }
        )
    }

    // Premium Login Intro Dialog (Shown when unauthenticated user clicks Explore Premium)
    if (showLoginIntroDialog) {
        PremiumLoginIntroDialog(
            onContinueToLogin = {
                showLoginIntroDialog = false
                viewModel.completeOnboarding(intent = 0, explorePremium = true)
                onSetupComplete(true)
            },
            onDismiss = {
                showLoginIntroDialog = false
            }
        )
    }
}

@Composable
private fun PremiumLoginIntroDialog(
    onContinueToLogin: () -> Unit,
    onDismiss: () -> Unit
) {
    val colors = ReFocusTheme.colors
    val continueInteractionSource = remember { MutableInteractionSource() }
    val maybeLaterInteractionSource = remember { MutableInteractionSource() }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.surfaceElevated,
        shape = RoundedCornerShape(24.dp),
        tonalElevation = 6.dp,
        icon = {
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .background(
                        color = colors.accent.copy(alpha = 0.12f),
                        shape = CircleShape
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Outlined.Lock,
                    contentDescription = null,
                    tint = colors.accent,
                    modifier = Modifier.size(28.dp)
                )
            }
        },
        title = {
            Text(
                text = "Unlock your full potential.",
                fontFamily = SoraFontFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 20.sp,
                textAlign = TextAlign.Center,
                color = colors.textPrimary,
                modifier = Modifier.fillMaxWidth()
            )
        },
        text = {
            Text(
                text = "Log in to explore Ticks Premium and unlock all your focus tools.",
                fontFamily = SoraFontFamily,
                fontWeight = FontWeight.Normal,
                fontSize = 14.sp,
                lineHeight = 20.sp,
                textAlign = TextAlign.Center,
                color = colors.textSecondary,
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Button(
                    onClick = onContinueToLogin,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.accent,
                        contentColor = colors.onAccent
                    ),
                    shape = RoundedCornerShape(12.dp),
                    interactionSource = continueInteractionSource,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .onboardingTactilePress(interactionSource = continueInteractionSource)
                ) {
                    Text(
                        text = "Continue to Login",
                        fontFamily = SoraFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 15.sp
                    )
                }

                Spacer(modifier = Modifier.height(6.dp))

                TextButton(
                    onClick = onDismiss,
                    interactionSource = maybeLaterInteractionSource,
                    modifier = Modifier
                        .fillMaxWidth()
                        .onboardingTactilePress(interactionSource = maybeLaterInteractionSource)
                ) {
                    Text(
                        text = "Maybe Later",
                        fontFamily = SoraFontFamily,
                        fontWeight = FontWeight.Medium,
                        fontSize = 14.sp,
                        color = colors.textMuted
                    )
                }
            }
        },
        dismissButton = null
    )
}

// ---------------------------------------------------------------------------
// TOP PROGRESS BAR & NAVIGATION
// ---------------------------------------------------------------------------

@Composable
private fun OnboardingTopBar(
    currentStep: Int,
    totalSteps: Int,
    onBack: () -> Unit,
    onSkip: (() -> Unit)? = null
) {
    val colors = ReFocusTheme.colors
    val backInteractionSource = remember { MutableInteractionSource() }
    val skipInteractionSource = remember { MutableInteractionSource() }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = 16.dp, vertical = 8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            IconButton(
                onClick = onBack,
                interactionSource = backInteractionSource,
                modifier = Modifier
                    .size(48.dp)
                    .onboardingTactilePress(interactionSource = backInteractionSource)
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Back",
                    tint = colors.textSecondary
                )
            }

            if (onSkip != null) {
                TextButton(
                    onClick = onSkip,
                    interactionSource = skipInteractionSource,
                    modifier = Modifier
                        .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                        .onboardingTactilePress(interactionSource = skipInteractionSource)
                ) {
                    Text(
                        text = "Skip",
                        fontFamily = SoraFontFamily,
                        fontWeight = FontWeight.Medium,
                        fontSize = 14.sp,
                        color = colors.textMuted
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        // Segmented step indicators (7 segments) with smooth color interpolation
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            for (i in 1 until totalSteps) {
                val isActive = i <= currentStep
                val segmentColor by animateColorAsState(
                    targetValue = if (isActive) colors.accent else colors.surfaceElevated,
                    animationSpec = tween(
                        durationMillis = MotionTokens.DurationMedium,
                        easing = MotionTokens.SmoothSpringDecel
                    ),
                    label = "segmentColor$i"
                )
                val segmentHeight by animateDpAsState(
                    targetValue = if (i == currentStep) 3.5.dp else 3.dp,
                    animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                    label = "segmentHeight$i"
                )

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(segmentHeight)
                        .clip(RoundedCornerShape(2.dp))
                        .background(segmentColor)
                )
            }
        }
    }
}

@Composable
private fun OnboardingIllustrationCard(
    @DrawableRes drawableRes: Int,
    contentDescription: String,
    modifier: Modifier = Modifier
) {
    val colors = ReFocusTheme.colors
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 190.dp, max = 320.dp),
        shape = RoundedCornerShape(24.dp),
        color = colors.surface,
        border = BorderStroke(1.dp, colors.border)
    ) {
        Image(
            painter = painterResource(id = drawableRes),
            contentDescription = contentDescription,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxSize()
                .clip(RoundedCornerShape(24.dp))
        )
    }
}

@Composable
private fun DelayedOnboardingNextButton(
    stepKey: Int,
    text: String,
    onClick: () -> Unit,
    delayMillis: Long = 2500L
) {
    val colors = ReFocusTheme.colors
    var isButtonReady by remember(stepKey) { mutableStateOf(false) }

    LaunchedEffect(stepKey) {
        isButtonReady = false
        delay(delayMillis)
        isButtonReady = true
    }

    val alpha by animateFloatAsState(
        targetValue = if (isButtonReady) 1f else 0f,
        animationSpec = tween(durationMillis = 350),
        label = "main_onboarding_delayed_next_alpha"
    )

    Button(
        onClick = onClick,
        enabled = isButtonReady,
        colors = ButtonDefaults.buttonColors(
            containerColor = colors.accent,
            contentColor = colors.onAccent
        ),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier
            .fillMaxWidth()
            .height(54.dp)
            .alpha(alpha)
    ) {
        Text(
            text = text,
            fontFamily = SoraFontFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 15.sp
        )
        Spacer(modifier = Modifier.width(8.dp))
        Icon(
            imageVector = Icons.AutoMirrored.Filled.ArrowForward,
            contentDescription = null,
            modifier = Modifier.size(18.dp)
        )
    }
}

@Composable
private fun ReelsTimePassingVisual(
    modifier: Modifier = Modifier
) {
    val colors = ReFocusTheme.colors
    Canvas(modifier = modifier.size(160.dp)) {
        val w = size.width
        val h = size.height
        val stroke = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round)

        // Minimal phone outline on the left
        val phoneW = w * 0.42f
        val phoneH = h * 0.72f
        val phoneLeft = w * 0.08f
        val phoneTop = (h - phoneH) / 2f
        drawRoundRect(
            color = colors.surface,
            topLeft = Offset(phoneLeft, phoneTop),
            size = androidx.compose.ui.geometry.Size(phoneW, phoneH),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(14.dp.toPx())
        )
        drawRoundRect(
            color = colors.border,
            topLeft = Offset(phoneLeft, phoneTop),
            size = androidx.compose.ui.geometry.Size(phoneW, phoneH),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(14.dp.toPx()),
            style = stroke
        )
        // Reel play triangle inside phone
        val cx = phoneLeft + phoneW / 2f
        val cy = phoneTop + phoneH / 2f
        val r = 10.dp.toPx()
        val playPath = Path().apply {
            moveTo(cx - r * 0.4f, cy - r * 0.6f)
            lineTo(cx + r * 0.7f, cy)
            lineTo(cx - r * 0.4f, cy + r * 0.6f)
            close()
        }
        drawPath(path = playPath, color = colors.accent)

        // Minimal clock face on the right
        val clockRadius = w * 0.24f
        val clockCenter = Offset(w * 0.72f, h * 0.5f)
        drawCircle(
            color = colors.surface,
            radius = clockRadius,
            center = clockCenter
        )
        drawCircle(
            color = colors.accent,
            radius = clockRadius,
            center = clockCenter,
            style = stroke
        )
        // Clock hands showing time passing
        drawLine(
            color = colors.textPrimary,
            start = clockCenter,
            end = Offset(clockCenter.x, clockCenter.y - clockRadius * 0.55f),
            strokeWidth = 3.dp.toPx(),
            cap = StrokeCap.Round
        )
        drawLine(
            color = colors.accent,
            start = clockCenter,
            end = Offset(clockCenter.x + clockRadius * 0.62f, clockCenter.y + clockRadius * 0.25f),
            strokeWidth = 2.5.dp.toPx(),
            cap = StrokeCap.Round
        )
    }
}

// ---------------------------------------------------------------------------
// SCREEN 1 — AWARENESS
// ---------------------------------------------------------------------------

@Composable
private fun Screen1TheHook(
    onContinue: () -> Unit
) {
    val colors = ReFocusTheme.colors

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 20.dp),
        horizontalAlignment = Alignment.Start
    ) {
        Spacer(modifier = Modifier.weight(0.6f))

        Box(
            modifier = Modifier.fillMaxWidth(),
            contentAlignment = Alignment.Center
        ) {
            ReelsTimePassingVisual()
        }

        Spacer(modifier = Modifier.height(32.dp))

        Text(
            text = "See where your reels time goes",
            fontFamily = SoraFontFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 28.sp,
            lineHeight = 34.sp,
            color = colors.textPrimary
        )

        Spacer(modifier = Modifier.height(12.dp))

        Text(
            text = "Short reels are easy to keep watching. A few minutes here and there can quickly turn into more time than you meant to spend.",
            fontFamily = SoraFontFamily,
            fontWeight = FontWeight.Normal,
            fontSize = 15.sp,
            lineHeight = 23.sp,
            color = colors.textSecondary
        )

        Spacer(modifier = Modifier.weight(1f))
        Spacer(modifier = Modifier.height(24.dp))

        DelayedOnboardingNextButton(
            stepKey = 0,
            text = "Next",
            onClick = onContinue
        )
    }
}

@Composable
private fun ReelPauseFocalGraphic(modifier: Modifier = Modifier) {
    val colors = ReFocusTheme.colors
    val reducedMotion = isSystemReducedMotion()
    val infiniteTransition = rememberInfiniteTransition(label = "ReelPauseFocal")

    val pulse by if (reducedMotion) {
        remember { mutableFloatStateOf(0.5f) }
    } else {
        infiniteTransition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(3600, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "pulse"
        )
    }

    Box(
        modifier = modifier,
        contentAlignment = Alignment.Center
    ) {
        // Subtle ambient glow behind the frame
        Canvas(modifier = Modifier.fillMaxSize()) {
            val center = Offset(size.width / 2f, size.height / 2f)
            val glowRadius = size.minDimension * 0.52f
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        colors.accent.copy(alpha = 0.14f + 0.06f * pulse),
                        colors.accent.copy(alpha = 0.02f),
                        Color.Transparent
                    ),
                    center = center,
                    radius = glowRadius
                ),
                radius = glowRadius,
                center = center
            )
        }

        // Minimal 9:16 reel frame silhouette
        Box(
            modifier = Modifier
                .width(124.dp)
                .height(196.dp)
                .clip(RoundedCornerShape(24.dp))
                .background(colors.surfaceElevated)
                .border(
                    width = 1.dp,
                    color = colors.border,
                    shape = RoundedCornerShape(24.dp)
                ),
            contentAlignment = Alignment.Center
        ) {
            // Crisp pause bars inside an accent ring
            Canvas(modifier = Modifier.size(56.dp)) {
                val strokeWidth = 2.5.dp.toPx()
                drawCircle(
                    color = colors.accent.copy(alpha = 0.16f),
                    radius = size.minDimension / 2f
                )
                drawCircle(
                    color = colors.accent,
                    radius = size.minDimension / 2f - strokeWidth / 2f,
                    style = Stroke(width = strokeWidth)
                )

                val barWidth = 4.dp.toPx()
                val barHeight = 16.dp.toPx()
                val barGap = 5.dp.toPx()
                val centerX = size.width / 2f
                val centerY = size.height / 2f

                drawLine(
                    color = colors.accent,
                    start = Offset(centerX - barGap, centerY - barHeight / 2f),
                    end = Offset(centerX - barGap, centerY + barHeight / 2f),
                    strokeWidth = barWidth,
                    cap = StrokeCap.Round
                )
                drawLine(
                    color = colors.accent,
                    start = Offset(centerX + barGap, centerY - barHeight / 2f),
                    end = Offset(centerX + barGap, centerY + barHeight / 2f),
                    strokeWidth = barWidth,
                    cap = StrokeCap.Round
                )
            }
        }
    }
}

@Composable
private fun TimeFlowGraphic(modifier: Modifier = Modifier) {
    val colors = ReFocusTheme.colors
    val reducedMotion = isSystemReducedMotion()
    val infiniteTransition = rememberInfiniteTransition(label = "MomentAccumulation")

    val phase by if (reducedMotion) {
        remember { mutableFloatStateOf(0.5f) }
    } else {
        infiniteTransition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(3800, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "phase"
        )
    }

    val glowPulse by if (reducedMotion) {
        remember { mutableFloatStateOf(0.20f) }
    } else {
        infiniteTransition.animateFloat(
            initialValue = 0.16f,
            targetValue = 0.26f,
            animationSpec = infiniteRepeatable(
                animation = tween(2200, easing = MotionTokens.SmoothSpringDecel),
                repeatMode = RepeatMode.Reverse
            ),
            label = "glowPulse"
        )
    }

    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height

        // Upper origin point: Where fleeting moments begin
        val topX = w * 0.5f
        val topY = h * 0.12f

        // Lower reservoir center: Where time accumulates into a large vessel
        val bottomCenterX = w * 0.5f
        val bottomCenterY = h * 0.76f
        val reservoirRadiusX = w * 0.38f
        val reservoirHeight = h * 0.38f

        // Soft ambient glow in the accumulation basin with gentle pulse
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    colors.accent.copy(alpha = glowPulse),
                    Color.Transparent
                ),
                center = Offset(bottomCenterX, bottomCenterY),
                radius = reservoirRadiusX * 1.35f
            )
        )

        // Draw hour glass / funnel silhouette guides (thin subtle lines)
        val funnelPath = Path().apply {
            moveTo(w * 0.28f, topY)
            lineTo(w * 0.72f, topY)
            cubicTo(w * 0.65f, h * 0.35f, w * 0.55f, h * 0.42f, w * 0.52f, h * 0.46f)
            lineTo(w * 0.52f, h * 0.54f)
            cubicTo(w * 0.56f, h * 0.60f, bottomCenterX + reservoirRadiusX, h * 0.68f, bottomCenterX + reservoirRadiusX, bottomCenterY)
            cubicTo(bottomCenterX + reservoirRadiusX, bottomCenterY + reservoirHeight * 0.5f, bottomCenterX - reservoirRadiusX, bottomCenterY + reservoirHeight * 0.5f, bottomCenterX - reservoirRadiusX, bottomCenterY)
            cubicTo(bottomCenterX - reservoirRadiusX, h * 0.68f, w * 0.44f, h * 0.60f, w * 0.48f, h * 0.54f)
            lineTo(w * 0.48f, h * 0.46f)
            cubicTo(w * 0.45f, h * 0.42f, w * 0.35f, h * 0.35f, w * 0.28f, topY)
            close()
        }
        drawPath(
            path = funnelPath,
            color = colors.border.copy(alpha = 0.4f),
            style = Stroke(width = 1.dp.toPx(), cap = StrokeCap.Round)
        )

        // Stream of dropping moments falling from top to the neck
        val dropCount = 9
        for (i in 0 until dropCount) {
            val progress = (phase + (i.toFloat() / dropCount)) % 1f
            // Gravity acceleration through the neck
            val easedProgress = if (progress < 0.5f) {
                progress * progress * 2f
            } else {
                0.5f + (progress - 0.5f) * 1.0f
            }.coerceIn(0f, 1f)

            val dropY = topY + easedProgress * (bottomCenterY - topY)
            val spreadFactor = if (progress < 0.45f) {
                // Converging toward neck
                (1f - progress / 0.45f) * 24.dp.toPx()
            } else if (progress in 0.45f..0.55f) {
                // Neck constriction
                2.dp.toPx()
            } else {
                // Spreading into the accumulation pool
                ((progress - 0.55f) / 0.45f) * 40.dp.toPx()
            }
            val dropX = topX + kotlin.math.sin(i * 1.7 + progress * Math.PI * 2).toFloat() * spreadFactor

            val alpha = when {
                progress < 0.15f -> progress / 0.15f
                progress > 0.85f -> (1f - progress) / 0.15f
                else -> 1f
            }

            drawCircle(
                color = colors.accent.copy(alpha = (alpha * 0.9f).coerceIn(0f, 1f)),
                radius = (2.2f + (i % 3) * 0.8f).dp.toPx(),
                center = Offset(dropX, dropY)
            )
        }

        // Concentrated time pool in the lower chamber showing physical accumulation
        val poolFillLevel = 0.35f + kotlin.math.sin(phase * Math.PI * 2).toFloat() * 0.05f
        val poolTopY = bottomCenterY + (1f - poolFillLevel) * 20.dp.toPx()
        val poolWidth = reservoirRadiusX * 1.4f

        drawRoundRect(
            brush = Brush.verticalGradient(
                colors = listOf(
                    colors.accent.copy(alpha = 0.45f),
                    colors.accent.copy(alpha = 0.85f)
                ),
                startY = poolTopY - 10.dp.toPx(),
                endY = bottomCenterY + 28.dp.toPx()
            ),
            topLeft = Offset(bottomCenterX - poolWidth * 0.5f, poolTopY),
            size = androidx.compose.ui.geometry.Size(poolWidth, (bottomCenterY + 28.dp.toPx() - poolTopY).coerceAtLeast(10f)),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(16.dp.toPx(), 16.dp.toPx())
        )

        // Glowing Core Symbolizing Accumulated Hours
        drawCircle(
            color = Color.White.copy(alpha = 0.9f),
            radius = 3.dp.toPx(),
            center = Offset(bottomCenterX, poolTopY + 8.dp.toPx())
        )
    }
}

// ---------------------------------------------------------------------------
// SCREEN 2 — UNDERSTAND THE USER'S HABITS (COMPACT 2-COLUMN GRID, NO SCROLL)
// ---------------------------------------------------------------------------

@Composable
private fun Screen2HabitSelection(
    selectedMinutes: Int,
    onSelectMinutes: (Int) -> Unit,
    onContinue: () -> Unit
) {
    val colors = ReFocusTheme.colors
    var isCustomMode by remember { mutableStateOf(false) }
    var customSliderMinutes by remember { mutableFloatStateOf(selectedMinutes.toFloat().coerceIn(15f, 360f)) }
    val continueInteractionSource = remember { MutableInteractionSource() }

    val headerEntrance = rememberStaggeredEntrance(delayMillis = 0, durationMillis = 300, offsetDistanceDp = 12.dp)
    val row1Entrance = rememberStaggeredEntrance(delayMillis = 70, durationMillis = 350, offsetDistanceDp = 14.dp)
    val row2Entrance = rememberStaggeredEntrance(delayMillis = 130, durationMillis = 350, offsetDistanceDp = 14.dp)
    val row3Entrance = rememberStaggeredEntrance(delayMillis = 190, durationMillis = 350, offsetDistanceDp = 14.dp)
    val buttonEntrance = rememberStaggeredEntrance(delayMillis = 260, durationMillis = 350, offsetDistanceDp = 12.dp)

    // Clean 2x2 grid presets + Custom toggle
    val gridPresets = listOf(
        20 to "Under 30m",
        45 to "30–60m",
        90 to "1–2 hrs",
        150 to "2–3 hrs"
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 24.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(bottom = 12.dp)
        ) {
            Column(modifier = Modifier.onboardingEntrance(headerEntrance)) {
                Text(
                    text = "Your daily reels habit",
                    fontFamily = SoraFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 24.sp,
                    lineHeight = 30.sp,
                    color = colors.textPrimary
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "Pick how long you usually spend on reels each day, and choose what you would rather make time for.",
                    fontFamily = SoraFontFamily,
                    fontWeight = FontWeight.Normal,
                    fontSize = 14.sp,
                    lineHeight = 20.sp,
                    color = colors.textSecondary
                )
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = "Daily Screen Time",
                    fontFamily = SoraFontFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 24.sp,
                    lineHeight = 30.sp,
                    color = colors.textPrimary,
                    letterSpacing = (-0.01).sp
                )

                Spacer(modifier = Modifier.height(4.dp))

                Text(
                    text = "How much time do you spend on Reels and Shorts each day?",
                    fontFamily = SoraFontFamily,
                    fontWeight = FontWeight.Normal,
                    fontSize = 14.sp,
                    lineHeight = 20.sp,
                    color = colors.textSecondary
                )
            }

            Spacer(modifier = Modifier.height(16.dp))

            // 2x2 Compact Grid of Presets with smooth row entrance staggers
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .onboardingEntrance(row1Entrance),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                val p0 = gridPresets[0]
                HabitCompactTile(
                    label = p0.second,
                    dailySub = "~${p0.first}m/day",
                    isSelected = !isCustomMode && selectedMinutes == p0.first,
                    onClick = {
                        isCustomMode = false
                        onSelectMinutes(p0.first)
                    },
                    modifier = Modifier.weight(1f)
                )

                val p1 = gridPresets[1]
                HabitCompactTile(
                    label = p1.second,
                    dailySub = "~${p1.first}m/day",
                    isSelected = !isCustomMode && selectedMinutes == p1.first,
                    onClick = {
                        isCustomMode = false
                        onSelectMinutes(p1.first)
                    },
                    modifier = Modifier.weight(1f)
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .onboardingEntrance(row2Entrance),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                val p2 = gridPresets[2]
                HabitCompactTile(
                    label = p2.second,
                    dailySub = "~1.5h/day",
                    isSelected = !isCustomMode && selectedMinutes == p2.first,
                    onClick = {
                        isCustomMode = false
                        onSelectMinutes(p2.first)
                    },
                    modifier = Modifier.weight(1f)
                )

                val p3 = gridPresets[3]
                HabitCompactTile(
                    label = p3.second,
                    dailySub = "~2.5h/day",
                    isSelected = !isCustomMode && selectedMinutes == p3.first,
                    onClick = {
                        isCustomMode = false
                        onSelectMinutes(p3.first)
                    },
                    modifier = Modifier.weight(1f)
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            // 3+ Hours / Custom Choice Row
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .onboardingEntrance(row3Entrance),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                HabitCompactTile(
                    label = "3+ hours",
                    dailySub = "~3.5h/day",
                    isSelected = !isCustomMode && selectedMinutes == 210,
                    onClick = {
                        isCustomMode = false
                        onSelectMinutes(210)
                    },
                    modifier = Modifier.weight(1f)
                )

                HabitCompactTile(
                    label = if (isCustomMode) ScrollingProjection.formatMinutes(customSliderMinutes.toInt()) else "Custom",
                    dailySub = if (isCustomMode) "Adjust slider" else "Set specific time",
                    isSelected = isCustomMode,
                    onClick = {
                        isCustomMode = true
                        onSelectMinutes(customSliderMinutes.toInt())
                    },
                    modifier = Modifier.weight(1f)
                )
            }

            // Inline Compact Slider with seamless animated expand/collapse
            AnimatedVisibility(
                visible = isCustomMode,
                enter = expandVertically(
                    animationSpec = tween(MotionTokens.DurationMedium, easing = MotionTokens.SmoothSpringDecel)
                ) + fadeIn(
                    animationSpec = tween(MotionTokens.DurationQuick)
                ),
                exit = shrinkVertically(
                    animationSpec = tween(MotionTokens.DurationQuick, easing = MotionTokens.EmphasizedAccelerate)
                ) + fadeOut(
                    animationSpec = tween(MotionTokens.DurationInstant)
                )
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 12.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(colors.surfaceElevated)
                        .border(BorderStroke(1.dp, colors.borderSubtle), RoundedCornerShape(12.dp))
                        .padding(horizontal = 14.dp, vertical = 10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Daily estimate",
                            fontFamily = SoraFontFamily,
                            fontSize = 12.sp,
                            color = colors.textSecondary
                        )
                        Text(
                            text = ScrollingProjection.formatMinutes(customSliderMinutes.toInt()),
                            fontFamily = SoraFontFamily,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 14.sp,
                            color = colors.accent
                        )
                    }

                    Slider(
                        value = customSliderMinutes,
                        onValueChange = {
                            customSliderMinutes = it
                            onSelectMinutes(it.toInt())
                        },
                        valueRange = 15f..360f,
                        steps = 22,
                        colors = SliderDefaults.colors(
                            thumbColor = colors.accent,
                            activeTrackColor = colors.accent,
                            inactiveTrackColor = colors.border
                        )
                    )
                }
            }
        }

        // Fixed Bottom Section
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 12.dp)
                .onboardingEntrance(buttonEntrance)
        ) {
            Button(
                onClick = onContinue,
                colors = ButtonDefaults.buttonColors(
                    containerColor = colors.accent,
                    contentColor = colors.onAccent
                ),
                shape = RoundedCornerShape(14.dp),
                interactionSource = continueInteractionSource,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 52.dp)
                    .onboardingTactilePress(interactionSource = continueInteractionSource)
            ) {
                Text(
                    text = "See my time projection",
                    fontFamily = SoraFontFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 15.sp
                )
                Spacer(modifier = Modifier.width(8.dp))
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@Composable
private fun HabitCompactTile(
    label: String,
    dailySub: String,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = ReFocusTheme.colors
    val interactionSource = remember { MutableInteractionSource() }

    val backgroundColor by animateColorAsState(
        targetValue = if (isSelected) colors.surfaceElevated else colors.surface,
        animationSpec = tween(durationMillis = MotionTokens.DurationQuick, easing = MotionTokens.SmoothSpringDecel),
        label = "habitTileBg"
    )
    val borderColor by animateColorAsState(
        targetValue = if (isSelected) colors.accent else colors.border,
        animationSpec = tween(durationMillis = MotionTokens.DurationQuick, easing = MotionTokens.SmoothSpringDecel),
        label = "habitTileBorder"
    )
    val subTextColor by animateColorAsState(
        targetValue = if (isSelected) colors.accentText else colors.textMuted,
        animationSpec = tween(durationMillis = MotionTokens.DurationQuick, easing = MotionTokens.SmoothSpringDecel),
        label = "habitTileSubText"
    )

    Box(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 58.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(backgroundColor)
            .border(
                BorderStroke(
                    width = if (isSelected) 1.5.dp else 1.dp,
                    color = borderColor
                ),
                RoundedCornerShape(12.dp)
            )
            .onboardingTactilePress(interactionSource = interactionSource, pressedScale = 0.98f)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            )
            .padding(horizontal = 12.dp, vertical = 8.dp),
        contentAlignment = Alignment.CenterStart
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(
                    text = label,
                    fontFamily = SoraFontFamily,
                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                    fontSize = 13.sp,
                    color = colors.textPrimary
                )
                Text(
                    text = dailySub,
                    fontFamily = SoraFontFamily,
                    fontSize = 11.sp,
                    color = subTextColor
                )
            }

            AnimatedVisibility(
                visible = isSelected,
                enter = scaleIn(spring(dampingRatio = 0.6f, stiffness = Spring.StiffnessMediumLow)) + fadeIn(tween(150)),
                exit = scaleOut(tween(100)) + fadeOut(tween(100))
            ) {
                Box(
                    modifier = Modifier
                        .size(16.dp)
                        .clip(CircleShape)
                        .background(colors.accent),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Check,
                        contentDescription = null,
                        tint = colors.onAccent,
                        modifier = Modifier.size(10.dp)
                    )
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// SCREEN 3 — THE REALIZATION (HIGH-IMPACT, TWO KEY FIGURES, ZERO SCROLL)
// ---------------------------------------------------------------------------

@Composable
private fun Screen3TheRealization(
    dailyMinutes: Int,
    onContinue: () -> Unit
) {
    val colors = ReFocusTheme.colors
    val reducedMotion = isSystemReducedMotion()
    val projection = remember(dailyMinutes) { ScrollingProjection.calculate(dailyMinutes) }
    val continueInteractionSource = remember { MutableInteractionSource() }

    val headerEntrance = rememberStaggeredEntrance(delayMillis = 0, durationMillis = 300, offsetDistanceDp = 12.dp)
    val heroEntrance = rememberStaggeredEntrance(delayMillis = 80, durationMillis = 450, offsetDistanceDp = 18.dp)
    val monthEntrance = rememberStaggeredEntrance(delayMillis = 180, durationMillis = 400, offsetDistanceDp = 16.dp)
    val yearEntrance = rememberStaggeredEntrance(delayMillis = 240, durationMillis = 400, offsetDistanceDp = 16.dp)
    val reflectionEntrance = rememberStaggeredEntrance(delayMillis = 320, durationMillis = 350, offsetDistanceDp = 12.dp)
    val buttonEntrance = rememberStaggeredEntrance(delayMillis = 400, durationMillis = 350, offsetDistanceDp = 12.dp)

    // Coordinated numerical count-up animations for actual calculated user statistics
    val targetYearlyHours = projection.yearlyHours.toFloat()
    val targetMonthlyHours = projection.monthlyHours.toFloat()
    val targetDays = projection.equivalentFullDays.toFloat()

    val animatedYearly = remember { Animatable(0f) }
    val animatedMonthly = remember { Animatable(0f) }
    val animatedDays = remember { Animatable(0f) }

    LaunchedEffect(targetYearlyHours, targetMonthlyHours, targetDays, reducedMotion) {
        if (reducedMotion) {
            animatedYearly.snapTo(targetYearlyHours)
            animatedMonthly.snapTo(targetMonthlyHours)
            animatedDays.snapTo(targetDays)
        } else {
            launch {
                animatedYearly.animateTo(
                    targetValue = targetYearlyHours,
                    animationSpec = tween(durationMillis = 850, easing = MotionTokens.SmoothSpringDecel)
                )
            }
            launch {
                animatedMonthly.animateTo(
                    targetValue = targetMonthlyHours,
                    animationSpec = tween(durationMillis = 750, easing = MotionTokens.SmoothSpringDecel)
                )
            }
            launch {
                animatedDays.animateTo(
                    targetValue = targetDays,
                    animationSpec = tween(durationMillis = 850, easing = MotionTokens.SmoothSpringDecel)
                )
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 24.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(bottom = 12.dp)
        ) {
            // Header
            Column(modifier = Modifier.onboardingEntrance(headerEntrance)) {
                Text(
                    text = "The True Cost of Scrolling",
                    fontFamily = SoraFontFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 24.sp,
                    lineHeight = 30.sp,
                    color = colors.textPrimary,
                    letterSpacing = (-0.01).sp
                )

                Spacer(modifier = Modifier.height(4.dp))

                Text(
                    text = "Based on your daily estimate of ${projection.formattedDaily}:",
                    fontFamily = SoraFontFamily,
                    fontWeight = FontWeight.Normal,
                    fontSize = 14.sp,
                    color = colors.textSecondary
                )
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Primary Emotional Impact Hero Card with subtle entrance
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .onboardingEntrance(heroEntrance)
                    .clip(RoundedCornerShape(16.dp))
                    .background(colors.surfaceElevated)
                    .border(
                        BorderStroke(1.dp, colors.accent.copy(alpha = 0.35f)),
                        RoundedCornerShape(16.dp)
                    )
                    .padding(20.dp)
            ) {
                Column {
                    Text(
                        text = "YOU ARE GIVING AWAY",
                        fontFamily = SoraFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 11.sp,
                        letterSpacing = 0.12.sp,
                        color = colors.accent
                    )

                    Spacer(modifier = Modifier.height(8.dp))

                    AnimatedContent(
                        targetState = projection.humanRelatableYearlyImpact,
                        transitionSpec = {
                            (fadeIn(animationSpec = tween(MotionTokens.DurationMedium, easing = MotionTokens.SmoothSpringDecel)) +
                                    slideInVertically(initialOffsetY = { it / 3 })).togetherWith(
                                fadeOut(animationSpec = tween(MotionTokens.DurationInstant))
                            )
                        },
                        label = "HeroImpactTransition"
                    ) { impactText ->
                        Text(
                            text = impactText,
                            fontFamily = SoraFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 28.sp,
                            lineHeight = 34.sp,
                            color = colors.textPrimary,
                            letterSpacing = (-0.02).sp
                        )
                    }

                    Spacer(modifier = Modifier.height(4.dp))

                    Text(
                        text = "of continuous waking hours every single year.",
                        fontFamily = SoraFontFamily,
                        fontWeight = FontWeight.Normal,
                        fontSize = 13.sp,
                        color = colors.textSecondary
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Two Key Figures Comparison (Month vs Year) with synchronized counting animation
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Monthly Impact Tile
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .onboardingEntrance(monthEntrance)
                        .clip(RoundedCornerShape(12.dp))
                        .background(colors.surface)
                        .border(BorderStroke(1.dp, colors.border), RoundedCornerShape(12.dp))
                        .padding(14.dp)
                ) {
                    Column {
                        Text(
                            text = "EVERY MONTH",
                            fontFamily = SoraFontFamily,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 10.sp,
                            letterSpacing = 0.08.sp,
                            color = colors.textMuted
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        val monthlyHoursText = remember(animatedMonthly.value) {
                            ScrollingProjection.formatHours(animatedMonthly.value.toDouble())
                        }
                        Text(
                            text = "$monthlyHoursText hrs",
                            fontFamily = SoraFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 22.sp,
                            color = colors.textPrimary
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = "spent on feeds",
                            fontFamily = SoraFontFamily,
                            fontSize = 11.sp,
                            color = colors.textMuted
                        )
                    }
                }

                // Yearly Impact Tile
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .onboardingEntrance(yearEntrance)
                        .clip(RoundedCornerShape(12.dp))
                        .background(colors.surface)
                        .border(BorderStroke(1.dp, colors.border), RoundedCornerShape(12.dp))
                        .padding(14.dp)
                ) {
                    Column {
                        Text(
                            text = "EVERY YEAR",
                            fontFamily = SoraFontFamily,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 10.sp,
                            letterSpacing = 0.08.sp,
                            color = colors.textMuted
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "${animatedYearly.value.toInt()} hrs",
                            fontFamily = SoraFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 22.sp,
                            color = colors.accent
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        val daysText = remember(animatedDays.value) {
                            ScrollingProjection.formatEquivalentDays(animatedDays.value.toDouble())
                        }
                        Text(
                            text = "≈ $daysText full 24h days",
                            fontFamily = SoraFontFamily,
                            fontSize = 11.sp,
                            color = colors.textMuted
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Honest Non-Judgmental Reflection
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .onboardingEntrance(reflectionEntrance)
                    .clip(RoundedCornerShape(12.dp))
                    .background(colors.surfaceElevated.copy(alpha = 0.6f))
                    .border(BorderStroke(1.dp, colors.border), RoundedCornerShape(12.dp))
                    .padding(12.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Lightbulb,
                        contentDescription = null,
                        tint = colors.accent,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = "Even saving 30 minutes a day gives you back over a week of intentional time every year.",
                        fontFamily = SoraFontFamily,
                        fontWeight = FontWeight.Normal,
                        fontSize = 12.sp,
                        lineHeight = 17.sp,
                        color = colors.textSecondary
                    )
                }
            }
        }

        // Fixed Continue Button
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 12.dp)
                .onboardingEntrance(buttonEntrance)
        ) {
            Button(
                onClick = onContinue,
                colors = ButtonDefaults.buttonColors(
                    containerColor = colors.accent,
                    contentColor = colors.onAccent
                ),
                shape = RoundedCornerShape(14.dp),
                interactionSource = continueInteractionSource,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 52.dp)
                    .onboardingTactilePress(interactionSource = continueInteractionSource)
            ) {
                Text(
                    text = "Continue",
                    fontFamily = SoraFontFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 15.sp
                )
                Spacer(modifier = Modifier.width(8.dp))
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@Composable
private fun ProjectionStatTile(
    title: String,
    value: String,
    modifier: Modifier = Modifier
) {
    val colors = ReFocusTheme.colors

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(colors.surface)
            .border(BorderStroke(1.dp, colors.border), RoundedCornerShape(12.dp))
            .padding(14.dp)
    ) {
        Column {
            Text(
                text = title,
                fontFamily = SoraFontFamily,
                fontWeight = FontWeight.Medium,
                fontSize = 12.sp,
                color = colors.textMuted
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = value,
                fontFamily = SoraFontFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 16.sp,
                color = colors.textPrimary
            )
        }
    }
}

// ---------------------------------------------------------------------------
// SCREEN 4 — MAKE IT PERSONAL (COMPACT 2-COLUMN GRID, ZERO SCROLL)
// ---------------------------------------------------------------------------

@Composable
private fun Screen4MakeItPersonal(
    selectedGoals: Set<String>,
    onToggleGoal: (String) -> Unit,
    onContinue: () -> Unit
) {
    val colors = ReFocusTheme.colors
    val continueInteractionSource = remember { MutableInteractionSource() }

    val headerEntrance = rememberStaggeredEntrance(delayMillis = 0, durationMillis = 300, offsetDistanceDp = 12.dp)
    val row1Entrance = rememberStaggeredEntrance(delayMillis = 70, durationMillis = 350, offsetDistanceDp = 14.dp)
    val row2Entrance = rememberStaggeredEntrance(delayMillis = 130, durationMillis = 350, offsetDistanceDp = 14.dp)
    val row3Entrance = rememberStaggeredEntrance(delayMillis = 190, durationMillis = 350, offsetDistanceDp = 14.dp)
    val reflectionEntrance = rememberStaggeredEntrance(delayMillis = 260, durationMillis = 350, offsetDistanceDp = 12.dp)
    val buttonEntrance = rememberStaggeredEntrance(delayMillis = 340, durationMillis = 350, offsetDistanceDp = 12.dp)

    val goalOptions = listOf(
        "focus" to ("Focus better" to Icons.Outlined.CenterFocusStrong),
        "learning" to ("Learn things" to Icons.Outlined.AutoStories),
        "myself" to ("Time for self" to Icons.Outlined.SelfImprovement),
        "people" to ("Be with people" to Icons.Outlined.People),
        "offline" to ("Time offline" to Icons.Outlined.Forest),
        "awareness" to ("More mindful" to Icons.Outlined.Visibility)
    )

    val reflectionMessage = when {
        selectedGoals.contains("learning") -> "More time to build skills and read."
        selectedGoals.contains("focus") -> "Clearer mornings and deep daily focus."
        selectedGoals.contains("myself") -> "Intentional calm time to recharge."
        selectedGoals.contains("people") -> "Full presence with those who matter."
        selectedGoals.contains("offline") -> "Space away from algorithmic feeds."
        selectedGoals.contains("awareness") -> "Clear boundaries whenever you scroll."
        else -> "Choose what you'd love to reclaim time for."
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 24.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(bottom = 12.dp)
        ) {
            Column(modifier = Modifier.onboardingEntrance(headerEntrance)) {
                Text(
                    text = "Your daily reels habit",
                    fontFamily = SoraFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 24.sp,
                    lineHeight = 30.sp,
                    color = colors.textPrimary
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "Pick how long you usually spend on reels each day, and choose what you would rather make time for.",
                    fontFamily = SoraFontFamily,
                    fontWeight = FontWeight.Normal,
                    fontSize = 14.sp,
                    lineHeight = 20.sp,
                    color = colors.textSecondary
                )
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = "Reclaim Your Hours",
                    fontFamily = SoraFontFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 24.sp,
                    lineHeight = 30.sp,
                    color = colors.textPrimary,
                    letterSpacing = (-0.01).sp
                )

                Spacer(modifier = Modifier.height(4.dp))

                Text(
                    text = "What would you rather invest that time into?",
                    fontFamily = SoraFontFamily,
                    fontWeight = FontWeight.Normal,
                    fontSize = 14.sp,
                    color = colors.textSecondary
                )
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Compact 2-column Grid of 6 Goals with staggered rows
            val rowEntrances = listOf(row1Entrance, row2Entrance, row3Entrance)
            for (row in 0 until 3) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .onboardingEntrance(rowEntrances[row]),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    val itemLeft = goalOptions[row * 2]
                    val isSelectedLeft = selectedGoals.contains(itemLeft.first)
                    GoalCompactTile(
                        label = itemLeft.second.first,
                        icon = itemLeft.second.second,
                        isSelected = isSelectedLeft,
                        onClick = { onToggleGoal(itemLeft.first) },
                        modifier = Modifier.weight(1f)
                    )

                    val itemRight = goalOptions[row * 2 + 1]
                    val isSelectedRight = selectedGoals.contains(itemRight.first)
                    GoalCompactTile(
                        label = itemRight.second.first,
                        icon = itemRight.second.second,
                        isSelected = isSelectedRight,
                        onClick = { onToggleGoal(itemRight.first) },
                        modifier = Modifier.weight(1f)
                    )
                }
                if (row < 2) {
                    Spacer(modifier = Modifier.height(10.dp))
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Dynamic Tailored Reflection Box with smooth cross-dissolve/slide
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .onboardingEntrance(reflectionEntrance)
                    .clip(RoundedCornerShape(12.dp))
                    .background(colors.surfaceElevated)
                    .border(BorderStroke(1.dp, colors.accent.copy(alpha = 0.3f)), RoundedCornerShape(12.dp))
                    .padding(horizontal = 14.dp, vertical = 10.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.CheckCircle,
                        contentDescription = null,
                        tint = colors.accent,
                        modifier = Modifier.size(16.dp)
                    )
                    AnimatedContent(
                        targetState = reflectionMessage,
                        transitionSpec = {
                            (slideInVertically(
                                initialOffsetY = { it / 2 },
                                animationSpec = tween(MotionTokens.DurationQuick, easing = MotionTokens.SmoothSpringDecel)
                            ) + fadeIn(
                                animationSpec = tween(MotionTokens.DurationQuick)
                            )).togetherWith(
                                slideOutVertically(
                                    targetOffsetY = { -it / 2 },
                                    animationSpec = tween(MotionTokens.DurationInstant)
                                ) + fadeOut(
                                    animationSpec = tween(MotionTokens.DurationInstant)
                                )
                            )
                        },
                        label = "ReflectionMessageTransition"
                    ) { message ->
                        Text(
                            text = message,
                            fontFamily = SoraFontFamily,
                            fontWeight = FontWeight.Medium,
                            fontSize = 13.sp,
                            color = colors.accent
                        )
                    }
                }
            }
        }

        // Fixed Continue Button
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 12.dp)
                .onboardingEntrance(buttonEntrance)
        ) {
            Button(
                onClick = onContinue,
                colors = ButtonDefaults.buttonColors(
                    containerColor = colors.accent,
                    contentColor = colors.onAccent
                ),
                shape = RoundedCornerShape(14.dp),
                interactionSource = continueInteractionSource,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 52.dp)
                    .onboardingTactilePress(interactionSource = continueInteractionSource)
            ) {
                Text(
                    text = "Continue",
                    fontFamily = SoraFontFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 15.sp
                )
                Spacer(modifier = Modifier.width(8.dp))
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@Composable
private fun GoalCompactTile(
    label: String,
    icon: ImageVector,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = ReFocusTheme.colors
    val interactionSource = remember { MutableInteractionSource() }

    val backgroundColor by animateColorAsState(
        targetValue = if (isSelected) colors.surfaceElevated else colors.surface,
        animationSpec = tween(durationMillis = MotionTokens.DurationQuick, easing = MotionTokens.SmoothSpringDecel),
        label = "goalTileBg"
    )
    val borderColor by animateColorAsState(
        targetValue = if (isSelected) colors.accent else colors.border,
        animationSpec = tween(durationMillis = MotionTokens.DurationQuick, easing = MotionTokens.SmoothSpringDecel),
        label = "goalTileBorder"
    )
    val iconColor by animateColorAsState(
        targetValue = if (isSelected) colors.accentText else colors.textSecondary,
        animationSpec = tween(durationMillis = MotionTokens.DurationQuick, easing = MotionTokens.SmoothSpringDecel),
        label = "goalIconColor"
    )
    val iconScale by animateFloatAsState(
        targetValue = if (isSelected) 1.10f else 1.0f,
        animationSpec = spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessMediumLow),
        label = "goalIconScale"
    )

    Box(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(backgroundColor)
            .border(
                BorderStroke(
                    width = if (isSelected) 1.5.dp else 1.dp,
                    color = borderColor
                ),
                RoundedCornerShape(12.dp)
            )
            .onboardingTactilePress(interactionSource = interactionSource, pressedScale = 0.98f)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            )
            .padding(horizontal = 12.dp, vertical = 8.dp),
        contentAlignment = Alignment.CenterStart
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = iconColor,
                modifier = Modifier
                    .size(18.dp)
                    .graphicsLayer {
                        scaleX = iconScale
                        scaleY = iconScale
                    }
            )

            Text(
                text = label,
                fontFamily = SoraFontFamily,
                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                fontSize = 13.sp,
                color = colors.textPrimary,
                modifier = Modifier.weight(1f)
            )

            AnimatedVisibility(
                visible = isSelected,
                enter = scaleIn(spring(dampingRatio = 0.6f, stiffness = Spring.StiffnessMediumLow)) + fadeIn(tween(150)),
                exit = scaleOut(tween(100)) + fadeOut(tween(100))
            ) {
                Box(
                    modifier = Modifier
                        .size(16.dp)
                        .clip(CircleShape)
                        .background(colors.accent),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Check,
                        contentDescription = null,
                        tint = colors.onAccent,
                        modifier = Modifier.size(10.dp)
                    )
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// SCREEN 5 — INTRODUCE Ticks (COMPACT DEMO, ZERO SCROLL)
// ---------------------------------------------------------------------------

@Composable
private fun Screen5IntroduceReFocus(
    onContinue: () -> Unit
) {
    val colors = ReFocusTheme.colors
    val continueInteractionSource = remember { MutableInteractionSource() }

    val headerEntrance = rememberStaggeredEntrance(delayMillis = 0, durationMillis = 300, offsetDistanceDp = 12.dp)
    val cardEntrance = rememberStaggeredEntrance(delayMillis = 80, durationMillis = 450, offsetDistanceDp = 18.dp)
    val feature1Entrance = rememberStaggeredEntrance(delayMillis = 200, durationMillis = 350, offsetDistanceDp = 14.dp)
    val feature2Entrance = rememberStaggeredEntrance(delayMillis = 270, durationMillis = 350, offsetDistanceDp = 14.dp)
    val feature3Entrance = rememberStaggeredEntrance(delayMillis = 340, durationMillis = 350, offsetDistanceDp = 14.dp)
    val buttonEntrance = rememberStaggeredEntrance(delayMillis = 420, durationMillis = 350, offsetDistanceDp = 12.dp)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 24.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(bottom = 12.dp)
        ) {
            Column(modifier = Modifier.onboardingEntrance(headerEntrance)) {
                Text(
                    text = "Beyond passive tracking",
                    fontFamily = SoraFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 24.sp,
                    lineHeight = 30.sp,
                    color = colors.textPrimary,
                    letterSpacing = (-0.01).sp
                )

                Spacer(modifier = Modifier.height(6.dp))

                Text(
                    text = "Ordinary trackers only show you the damage afterward. REEL pairs a live floating counter with Strict Mode to actively step in when you're stuck scrolling.",
                    fontFamily = SoraFontFamily,
                    fontWeight = FontWeight.Normal,
                    fontSize = 14.sp,
                    lineHeight = 20.sp,
                    color = colors.textSecondary
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Realistic Live Floating Counter Demonstration (Compact 140dp) with subtle floating levitation
            Box(modifier = Modifier.onboardingEntrance(cardEntrance)) {
                FloatingCounterPreviewCard()
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Compact Feature Points with Icons and staggered entrances
            Box(modifier = Modifier.onboardingEntrance(feature1Entrance)) {
                CounterFeatureRow(
                    icon = Icons.Outlined.Visibility,
                    title = "Silent Reel Counter",
                    description = "Gently counts swipes in real time without blocking your screen."
                )
            }
            Spacer(modifier = Modifier.height(8.dp))

            Box(modifier = Modifier.onboardingEntrance(feature2Entrance)) {
                CounterFeatureRow(
                    icon = Icons.Outlined.Smartphone,
                    title = "Instagram & YouTube Shorts",
                    description = "Recognizes supported feeds on device with zero setup."
                )
            }
            Spacer(modifier = Modifier.height(8.dp))

            Box(modifier = Modifier.onboardingEntrance(feature3Entrance)) {
                CounterFeatureRow(
                    icon = Icons.Outlined.Lock,
                    title = "100% Private & Local",
                    description = "No audio or video recording, no cloud tracking, completely offline."
                )
            }
        }

        // Fixed Continue Button
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 12.dp)
                .onboardingEntrance(buttonEntrance)
        ) {
            Button(
                onClick = onContinue,
                colors = ButtonDefaults.buttonColors(
                    containerColor = colors.accent,
                    contentColor = colors.onAccent
                ),
                shape = RoundedCornerShape(14.dp),
                interactionSource = continueInteractionSource,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 52.dp)
                    .onboardingTactilePress(interactionSource = continueInteractionSource)
            ) {
                Text(
                    text = "Continue",
                    fontFamily = SoraFontFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 15.sp
                )
                Spacer(modifier = Modifier.width(8.dp))
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@Composable
private fun FloatingCounterPreviewCard() {
    val colors = ReFocusTheme.colors
    val reducedMotion = isSystemReducedMotion()

    // Smooth counter increment animation (12 -> 13 -> 14 -> 12...)
    var demoCount by remember { mutableIntStateOf(12) }
    LaunchedEffect(Unit) {
        while (true) {
            kotlinx.coroutines.delay(2400)
            demoCount = if (demoCount >= 14) 12 else demoCount + 1
        }
    }

    // Gentle tactile pulse on the counter pill on each increment
    val pulseAnim = remember { Animatable(1f) }
    LaunchedEffect(demoCount) {
        if (!reducedMotion) {
            pulseAnim.snapTo(1.05f)
            pulseAnim.animateTo(
                targetValue = 1f,
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioMediumBouncy,
                    stiffness = Spring.StiffnessMediumLow
                )
            )
        }
    }

    // Subtle physical levitation drift for floating demonstration
    val infiniteTransition = rememberInfiniteTransition(label = "FloatingLevitation")
    val floatOffset by if (reducedMotion) {
        remember { mutableFloatStateOf(0f) }
    } else {
        infiniteTransition.animateFloat(
            initialValue = -2.5f,
            targetValue = 2.5f,
            animationSpec = infiniteRepeatable(
                animation = tween(2200, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "floatOffset"
        )
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(140.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(Color(0xFF141414)) // Cinematic dark reel canvas
            .border(BorderStroke(1.dp, colors.border), RoundedCornerShape(16.dp))
            .padding(14.dp)
    ) {
        // Simulated Reel Side-rail (Like, Comment, Share, Audio)
        Column(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 6.dp, bottom = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(Icons.Outlined.FavoriteBorder, contentDescription = null, tint = Color.White.copy(alpha = 0.7f), modifier = Modifier.size(18.dp))
            Icon(Icons.Outlined.ChatBubbleOutline, contentDescription = null, tint = Color.White.copy(alpha = 0.7f), modifier = Modifier.size(18.dp))
            Icon(Icons.Outlined.Share, contentDescription = null, tint = Color.White.copy(alpha = 0.7f), modifier = Modifier.size(18.dp))
        }

        // Simulated user tag at bottom left
        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(start = 12.dp, bottom = 12.dp)
        ) {
            Box(
                modifier = Modifier
                    .width(80.dp)
                    .height(8.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(Color.White.copy(alpha = 0.35f))
            )
            Spacer(modifier = Modifier.height(6.dp))
            Box(
                modifier = Modifier
                    .width(130.dp)
                    .height(6.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(Color.White.copy(alpha = 0.2f))
            )
        }

        // The Floating Counter Pill in action with organic levitation and tactile increment pulse!
        Box(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(top = 10.dp, end = 10.dp)
                .graphicsLayer {
                    translationY = floatOffset.dp.toPx()
                    scaleX = pulseAnim.value
                    scaleY = pulseAnim.value
                }
                .clip(RoundedCornerShape(20.dp))
                .background(Color(0xEE1E1E1E))
                .border(BorderStroke(1.dp, colors.accent.copy(alpha = 0.6f)), RoundedCornerShape(20.dp))
                .padding(horizontal = 14.dp, vertical = 7.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // Accent dot with subtle momentary highlight on reel increment
                val dotScale by animateFloatAsState(
                    targetValue = if (pulseAnim.value > 1.01f) 1.3f else 1f,
                    animationSpec = spring(dampingRatio = 0.5f),
                    label = "dotScale"
                )
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .graphicsLayer {
                            scaleX = dotScale
                            scaleY = dotScale
                        }
                        .clip(CircleShape)
                        .background(colors.accent)
                )
                AnimatedContent(
                    targetState = demoCount,
                    transitionSpec = {
                        (slideInVertically(
                            initialOffsetY = { it },
                            animationSpec = tween(MotionTokens.DurationQuick, easing = MotionTokens.SmoothSpringDecel)
                        ) + fadeIn(
                            animationSpec = tween(MotionTokens.DurationQuick)
                        )).togetherWith(
                            slideOutVertically(
                                targetOffsetY = { -it },
                                animationSpec = tween(MotionTokens.DurationInstant)
                            ) + fadeOut(
                                animationSpec = tween(MotionTokens.DurationInstant)
                            )
                        )
                    },
                    label = "CounterNumber"
                ) { count ->
                    Text(
                        text = "$count reels",
                        fontFamily = SoraFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.sp,
                        color = Color.White
                    )
                }
            }
        }
    }
}

@Composable
private fun CounterFeatureRow(
    icon: ImageVector,
    title: String,
    description: String
) {
    val colors = ReFocusTheme.colors

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.Top
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(CircleShape)
                .background(colors.surfaceElevated)
                .border(BorderStroke(1.dp, colors.border), CircleShape),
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
                fontSize = 15.sp,
                color = colors.textPrimary
            )
            Spacer(modifier = Modifier.height(3.dp))
            Text(
                text = description,
                fontFamily = SoraFontFamily,
                fontWeight = FontWeight.Normal,
                fontSize = 13.sp,
                lineHeight = 18.sp,
                color = colors.textSecondary
            )
        }
    }
}

// ---------------------------------------------------------------------------
// SCREEN 6 — PERMISSION SETUP (COMPACT CARDS, ZERO SCROLL)
// ---------------------------------------------------------------------------

@Composable
private fun Screen6PermissionSetup(
    isOverlayGranted: Boolean,
    isAccessibilityGranted: Boolean,
    isNotificationGranted: Boolean,
    isAndroid13Plus: Boolean,
    onEnableOverlay: () -> Unit,
    onEnableAccessibility: () -> Unit,
    onRequestNotification: () -> Unit,
    onContinue: () -> Unit
) {
    val colors = ReFocusTheme.colors
    val continueInteractionSource = remember { MutableInteractionSource() }

    val headerEntrance = rememberStaggeredEntrance(delayMillis = 0, durationMillis = 300, offsetDistanceDp = 12.dp)
    val card1Entrance = rememberStaggeredEntrance(delayMillis = 80, durationMillis = 350, offsetDistanceDp = 14.dp)
    val card2Entrance = rememberStaggeredEntrance(delayMillis = 150, durationMillis = 350, offsetDistanceDp = 14.dp)
    val card3Entrance = rememberStaggeredEntrance(delayMillis = 220, durationMillis = 350, offsetDistanceDp = 14.dp)
    val buttonEntrance = rememberStaggeredEntrance(delayMillis = 300, durationMillis = 350, offsetDistanceDp = 12.dp)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 24.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(bottom = 12.dp)
        ) {
            Column(modifier = Modifier.onboardingEntrance(headerEntrance)) {
                Text(
                    text = "Your daily reels habit",
                    fontFamily = SoraFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 24.sp,
                    lineHeight = 30.sp,
                    color = colors.textPrimary
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "Pick how long you usually spend on reels each day, and choose what you would rather make time for.",
                    fontFamily = SoraFontFamily,
                    fontWeight = FontWeight.Normal,
                    fontSize = 14.sp,
                    lineHeight = 20.sp,
                    color = colors.textSecondary
                )
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = "Device Permissions",
                    fontFamily = SoraFontFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 24.sp,
                    lineHeight = 30.sp,
                    color = colors.textPrimary,
                    letterSpacing = (-0.01).sp
                )

                Spacer(modifier = Modifier.height(4.dp))

                Text(
                    text = "Ticks operates 100% on device. No media capture or data uploads.",
                    fontFamily = SoraFontFamily,
                    fontWeight = FontWeight.Normal,
                    fontSize = 14.sp,
                    color = colors.textSecondary
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            // 1. Overlay Permission Card (Compact)
            Box(modifier = Modifier.onboardingEntrance(card1Entrance)) {
                PermissionCardCompact(
                    title = "Display Over Apps",
                    description = "Shows the floating counter pill over Instagram & Shorts.",
                    isGranted = isOverlayGranted,
                    actionLabel = "Allow",
                    onAction = onEnableOverlay
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            // 2. Accessibility Permission Card (Compact)
            Box(modifier = Modifier.onboardingEntrance(card2Entrance)) {
                PermissionCardCompact(
                    title = "Accessibility Service",
                    description = "Silently counts swipes on device. Zero data recorded.",
                    isGranted = isAccessibilityGranted,
                    actionLabel = "Enable",
                    onAction = onEnableAccessibility
                )
            }

            if (isAndroid13Plus) {
                Spacer(modifier = Modifier.height(8.dp))

                // 3. Notification Permission Card (Compact)
                Box(modifier = Modifier.onboardingEntrance(card3Entrance)) {
                    PermissionCardCompact(
                        title = "Helpful Reminders",
                        description = "Gentle nudges to help you stay on track with your screen-time goals.",
                        isGranted = isNotificationGranted,
                        actionLabel = "Allow",
                        onAction = onRequestNotification
                    )
                }
            }
        }

        // Fixed Continue Button
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 12.dp)
                .onboardingEntrance(buttonEntrance)
        ) {
            Button(
                onClick = onContinue,
                colors = ButtonDefaults.buttonColors(
                    containerColor = colors.accent,
                    contentColor = colors.onAccent
                ),
                shape = RoundedCornerShape(14.dp),
                interactionSource = continueInteractionSource,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 52.dp)
                    .onboardingTactilePress(interactionSource = continueInteractionSource)
            ) {
                AnimatedContent(
                    targetState = isOverlayGranted && isAccessibilityGranted,
                    transitionSpec = {
                        (fadeIn(animationSpec = tween(MotionTokens.DurationQuick)) +
                                slideInVertically(initialOffsetY = { it / 2 })).togetherWith(
                            fadeOut(animationSpec = tween(MotionTokens.DurationInstant))
                        )
                    },
                    label = "ContinueButtonText"
                ) { allGranted ->
                    Text(
                        text = if (allGranted) "Continue" else "Continue anyway",
                        fontFamily = SoraFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 15.sp
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@Composable
private fun PermissionCardCompact(
    title: String,
    description: String,
    isGranted: Boolean,
    actionLabel: String,
    onAction: () -> Unit
) {
    val colors = ReFocusTheme.colors

    val borderColor by animateColorAsState(
        targetValue = if (isGranted) colors.accent.copy(alpha = 0.5f) else colors.border,
        animationSpec = tween(durationMillis = MotionTokens.DurationQuick, easing = MotionTokens.SmoothSpringDecel),
        label = "permBorderColor"
    )

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(colors.surfaceElevated)
            .border(
                BorderStroke(1.dp, borderColor),
                RoundedCornerShape(12.dp)
            )
            .padding(horizontal = 14.dp, vertical = 10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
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
                    fontWeight = FontWeight.Normal,
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                    color = colors.textSecondary
                )
            }

            AnimatedContent(
                targetState = isGranted,
                transitionSpec = {
                    (scaleIn(spring(dampingRatio = 0.65f, stiffness = Spring.StiffnessMediumLow)) +
                            fadeIn(tween(150))).togetherWith(
                        scaleOut(tween(100)) + fadeOut(tween(100))
                    )
                },
                label = "PermissionCardState"
            ) { granted ->
                if (granted) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(colors.accent.copy(alpha = 0.15f))
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Check,
                            contentDescription = null,
                            tint = colors.accentText,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = "Enabled",
                            fontFamily = SoraFontFamily,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 12.sp,
                            color = colors.accentText
                        )
                    }
                } else {
                    val actionInteractionSource = remember { MutableInteractionSource() }
                    Button(
                        onClick = onAction,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = colors.surface,
                            contentColor = colors.accentText
                        ),
                        border = BorderStroke(1.dp, colors.accent.copy(alpha = 0.6f)),
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                        interactionSource = actionInteractionSource,
                        modifier = Modifier
                            .defaultMinSize(minHeight = 48.dp)
                            .onboardingTactilePress(interactionSource = actionInteractionSource, pressedScale = 0.96f)
                    ) {
                        Text(
                            text = actionLabel,
                            fontFamily = SoraFontFamily,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 12.sp
                        )
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// SCREEN 7 — PREMIUM INTRODUCTION (COMPACT, ZERO SCROLL)
// ---------------------------------------------------------------------------

@Composable
private fun Screen7PremiumIntroduction(
    onExplorePremium: () -> Unit,
    onContinueWithFree: () -> Unit
) {
    val colors = ReFocusTheme.colors
    val exploreInteractionSource = remember { MutableInteractionSource() }
    val freeInteractionSource = remember { MutableInteractionSource() }

    val headerEntrance = rememberStaggeredEntrance(delayMillis = 0, durationMillis = 300, offsetDistanceDp = 12.dp)
    val tile1Entrance = rememberStaggeredEntrance(delayMillis = 80, durationMillis = 350, offsetDistanceDp = 14.dp)
    val tile2Entrance = rememberStaggeredEntrance(delayMillis = 150, durationMillis = 350, offsetDistanceDp = 14.dp)
    val tile3Entrance = rememberStaggeredEntrance(delayMillis = 220, durationMillis = 350, offsetDistanceDp = 14.dp)
    val tile4Entrance = rememberStaggeredEntrance(delayMillis = 290, durationMillis = 350, offsetDistanceDp = 14.dp)
    val buttonsEntrance = rememberStaggeredEntrance(delayMillis = 370, durationMillis = 350, offsetDistanceDp = 12.dp)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 24.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(bottom = 12.dp)
        ) {
            Column(modifier = Modifier.onboardingEntrance(headerEntrance)) {
                Text(
                    text = "Take Back Control",
                    fontFamily = SoraFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 24.sp,
                    lineHeight = 30.sp,
                    color = colors.textPrimary,
                    letterSpacing = (-0.01).sp
                )

                Spacer(modifier = Modifier.height(6.dp))

                Text(
                    text = "Track your reels automatically with Free, or unlock Strict Mode and daily limits with Premium.",
                    fontFamily = SoraFontFamily,
                    fontWeight = FontWeight.Normal,
                    fontSize = 14.sp,
                    lineHeight = 20.sp,
                    color = colors.textSecondary
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            // 4 Compact Premium Benefit Rows with staggered cascading entrances
            Box(modifier = Modifier.onboardingEntrance(tile1Entrance)) {
                PremiumBenefitTile(
                    icon = Icons.Outlined.Timer,
                    title = "Daily Reel Limits",
                    description = "Choose your daily boundary and stick to healthy stopping points."
                )
            }
            Spacer(modifier = Modifier.height(8.dp))

            Box(modifier = Modifier.onboardingEntrance(tile2Entrance)) {
                PremiumBenefitTile(
                    icon = Icons.Outlined.NotificationsActive,
                    title = "Mindful Check-ins",
                    description = "Gentle nudges that help you pause before a quick break turns into an hour."
                )
            }
            Spacer(modifier = Modifier.height(8.dp))

            Box(modifier = Modifier.onboardingEntrance(tile3Entrance)) {
                PremiumBenefitTile(
                    icon = Icons.Outlined.LockClock,
                    title = "Strict Mode",
                    description = "Automatically interrupts doomscrolling and enforces cooldown breaks when you hit your limit."
                )
            }
            Spacer(modifier = Modifier.height(8.dp))

            Box(modifier = Modifier.onboardingEntrance(tile4Entrance)) {
                PremiumBenefitTile(
                    icon = Icons.Outlined.Insights,
                    title = "Detailed Analytics",
                    description = "Trends, streaks, and progress reports across Instagram and YouTube."
                )
            }
        }

        // Two distinct paths: Explore Premium vs Continue with Free with tactile spring presses
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 12.dp)
                .onboardingEntrance(buttonsEntrance),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Button(
                onClick = onExplorePremium,
                colors = ButtonDefaults.buttonColors(
                    containerColor = colors.accent,
                    contentColor = colors.onAccent
                ),
                shape = RoundedCornerShape(14.dp),
                interactionSource = exploreInteractionSource,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 52.dp)
                    .onboardingTactilePress(interactionSource = exploreInteractionSource)
            ) {
                Text(
                    text = "Explore Premium",
                    fontFamily = SoraFontFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 15.sp
                )
                Spacer(modifier = Modifier.width(8.dp))
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
            }

            Spacer(modifier = Modifier.height(4.dp))

            TextButton(
                onClick = onContinueWithFree,
                interactionSource = freeInteractionSource,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .onboardingTactilePress(interactionSource = freeInteractionSource)
            ) {
                Text(
                    text = "Continue with Free",
                    fontFamily = SoraFontFamily,
                    fontWeight = FontWeight.Medium,
                    fontSize = 14.sp,
                    color = colors.textSecondary
                )
            }
        }
    }
}

@Composable
private fun PremiumBenefitTile(
    icon: ImageVector,
    title: String,
    description: String
) {
    val colors = ReFocusTheme.colors
    val interactionSource = remember { MutableInteractionSource() }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(colors.surfaceElevated)
            .border(BorderStroke(1.dp, colors.border), RoundedCornerShape(12.dp))
            .onboardingTactilePress(interactionSource = interactionSource, pressedScale = 0.99f)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = {}
            )
            .padding(horizontal = 14.dp, vertical = 10.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = colors.accent,
                modifier = Modifier.size(20.dp)
            )
            Column {
                Text(
                    text = title,
                    fontFamily = SoraFontFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.sp,
                    color = colors.textPrimary
                )
                Spacer(modifier = Modifier.height(1.dp))
                Text(
                    text = description,
                    fontFamily = SoraFontFamily,
                    fontWeight = FontWeight.Normal,
                    fontSize = 11.sp,
                    lineHeight = 15.sp,
                    color = colors.textSecondary
                )
            }
        }
    }
}

// ---------------------------------------------------------------------------
// SCREEN PREVIEWS (LIGHT & DARK THEMES)
// ---------------------------------------------------------------------------

@Preview(name = "Screen 1 - Hook - Dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun PreviewScreen1Dark() {
    GenesisTheme(darkTheme = true) {
        Surface(color = ReFocusTheme.colors.background) {
            Screen1TheHook(onContinue = {})
        }
    }
}

@Preview(name = "Screen 1 - Hook - Light", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_NO)
@Composable
private fun PreviewScreen1Light() {
    GenesisTheme(darkTheme = false) {
        Surface(color = ReFocusTheme.colors.background) {
            Screen1TheHook(onContinue = {})
        }
    }
}

@Preview(name = "Screen 2 - Habits - Dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun PreviewScreen2Dark() {
    GenesisTheme(darkTheme = true) {
        Surface(color = ReFocusTheme.colors.background) {
            Screen2HabitSelection(selectedMinutes = 90, onSelectMinutes = {}, onContinue = {})
        }
    }
}

@Preview(name = "Screen 2 - Habits - Light", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_NO)
@Composable
private fun PreviewScreen2Light() {
    GenesisTheme(darkTheme = false) {
        Surface(color = ReFocusTheme.colors.background) {
            Screen2HabitSelection(selectedMinutes = 90, onSelectMinutes = {}, onContinue = {})
        }
    }
}

@Preview(name = "Screen 3 - Realization - Dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun PreviewScreen3Dark() {
    GenesisTheme(darkTheme = true) {
        Surface(color = ReFocusTheme.colors.background) {
            Screen3TheRealization(dailyMinutes = 120, onContinue = {})
        }
    }
}

@Preview(name = "Screen 3 - Realization - Light", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_NO)
@Composable
private fun PreviewScreen3Light() {
    GenesisTheme(darkTheme = false) {
        Surface(color = ReFocusTheme.colors.background) {
            Screen3TheRealization(dailyMinutes = 120, onContinue = {})
        }
    }
}

@Preview(name = "Screen 4 - Personal - Dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun PreviewScreen4Dark() {
    GenesisTheme(darkTheme = true) {
        Surface(color = ReFocusTheme.colors.background) {
            Screen4MakeItPersonal(selectedGoals = setOf("learning", "focus"), onToggleGoal = {}, onContinue = {})
        }
    }
}

@Preview(name = "Screen 4 - Personal - Light", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_NO)
@Composable
private fun PreviewScreen4Light() {
    GenesisTheme(darkTheme = false) {
        Surface(color = ReFocusTheme.colors.background) {
            Screen4MakeItPersonal(selectedGoals = setOf("learning", "focus"), onToggleGoal = {}, onContinue = {})
        }
    }
}

@Preview(name = "Screen 5 - Counter - Dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun PreviewScreen5Dark() {
    GenesisTheme(darkTheme = true) {
        Surface(color = ReFocusTheme.colors.background) {
            Screen5IntroduceReFocus(onContinue = {})
        }
    }
}

@Preview(name = "Screen 5 - Counter - Light", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_NO)
@Composable
private fun PreviewScreen5Light() {
    GenesisTheme(darkTheme = false) {
        Surface(color = ReFocusTheme.colors.background) {
            Screen5IntroduceReFocus(onContinue = {})
        }
    }
}

@Preview(name = "Screen 6 - Permissions - Dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun PreviewScreen6Dark() {
    GenesisTheme(darkTheme = true) {
        Surface(color = ReFocusTheme.colors.background) {
            Screen6PermissionSetup(
                isOverlayGranted = true,
                isAccessibilityGranted = false,
                isNotificationGranted = false,
                isAndroid13Plus = true,
                onEnableOverlay = {},
                onEnableAccessibility = {},
                onRequestNotification = {},
                onContinue = {}
            )
        }
    }
}

@Preview(name = "Screen 6 - Permissions - Light", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_NO)
@Composable
private fun PreviewScreen6Light() {
    GenesisTheme(darkTheme = false) {
        Surface(color = ReFocusTheme.colors.background) {
            Screen6PermissionSetup(
                isOverlayGranted = false,
                isAccessibilityGranted = false,
                isNotificationGranted = false,
                isAndroid13Plus = true,
                onEnableOverlay = {},
                onEnableAccessibility = {},
                onRequestNotification = {},
                onContinue = {}
            )
        }
    }
}

@Preview(name = "Screen 7 - Premium - Dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun PreviewScreen7Dark() {
    GenesisTheme(darkTheme = true) {
        Surface(color = ReFocusTheme.colors.background) {
            Screen7PremiumIntroduction(onExplorePremium = {}, onContinueWithFree = {})
        }
    }
}

@Preview(name = "Screen 7 - Premium - Light", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_NO)
@Composable
private fun PreviewScreen7Light() {
    GenesisTheme(darkTheme = false) {
        Surface(color = ReFocusTheme.colors.background) {
            Screen7PremiumIntroduction(onExplorePremium = {}, onContinueWithFree = {})
        }
    }
}

@Preview(name = "Premium Login Intro Dialog - Dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun PreviewPremiumLoginIntroDialogDark() {
    GenesisTheme(darkTheme = true) {
        PremiumLoginIntroDialog(onContinueToLogin = {}, onDismiss = {})
    }
}

@Preview(name = "Premium Login Intro Dialog - Light", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_NO)
@Composable
private fun PreviewPremiumLoginIntroDialogLight() {
    GenesisTheme(darkTheme = false) {
        PremiumLoginIntroDialog(onContinueToLogin = {}, onDismiss = {})
    }
}
