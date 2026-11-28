package com.reeltrak.app.features.onboarding.ui

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.AccessibilityNew
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.reeltrak.app.core.permission.PermissionSetupManager
import com.reeltrak.app.core.permission.PermissionState
import com.reeltrak.app.core.ui.theme.ReFocusTheme
import com.reeltrak.app.core.ui.theme.SoraFontFamily

/**
 * Post-login / Continue-Free interactive Permission Setup mini-onboarding.
 * Introduces required Android permissions in simple, human language after
 * the user has already committed to using Ticks.
 */
@Composable
fun PermissionSetupScreen(
    onComplete: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val colors = ReFocusTheme.colors

    var step by remember { mutableIntStateOf(0) } // 0 = Welcome, 1 = Permissions, 2 = Complete

    var isOverlayGranted by remember { mutableStateOf(Settings.canDrawOverlays(context)) }
    var isAccessibilityGranted by remember {
        mutableStateOf(PermissionSetupManager.getAccessibilityServiceState(context) == PermissionState.GRANTED)
    }
    var isNotificationGranted by remember {
        mutableStateOf(PermissionSetupManager.getNotificationPermissionState(context) == PermissionState.GRANTED)
    }
    var hasRequestedNotification by remember {
        mutableStateOf(PermissionSetupManager.hasRequestedNotificationPermission(context))
    }
    val isAndroid13Plus = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU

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
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val notificationLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        PermissionSetupManager.markNotificationPermissionRequested(context)
        hasRequestedNotification = true
        refreshPermissions()
    }

    val totalPermissions = if (isAndroid13Plus) 3 else 2
    val grantedCount = listOfNotNull(
        isAccessibilityGranted,
        isOverlayGranted,
        if (isAndroid13Plus) isNotificationGranted else null
    ).count { it }
    val essentialReady = isAccessibilityGranted && isOverlayGranted && (!isAndroid13Plus || isNotificationGranted)

    Scaffold(
        containerColor = colors.background,
        contentColor = colors.textPrimary
    ) { paddingValues ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            AnimatedContent(
                targetState = step,
                transitionSpec = {
                    fadeIn(tween(260)) togetherWith fadeOut(tween(200))
                },
                label = "PermissionSetupStep"
            ) { currentStep ->
                when (currentStep) {
                    0 -> SetupWelcomeStep(
                        onStart = { step = 1 }
                    )
                    1 -> SetupPermissionsStep(
                        isAccessibilityGranted = isAccessibilityGranted,
                        isOverlayGranted = isOverlayGranted,
                        isNotificationGranted = isNotificationGranted,
                        isAndroid13Plus = isAndroid13Plus,
                        grantedCount = grantedCount,
                        totalCount = totalPermissions,
                        essentialReady = essentialReady,
                        onEnableAccessibility = {
                            context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                        },
                        onEnableOverlay = {
                            context.startActivity(
                                Intent(
                                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                    Uri.parse("package:${context.packageName}")
                                )
                            )
                        },
                        onEnableNotifications = {
                            if (isAndroid13Plus) {
                                val activity = context as? android.app.Activity
                                val canShowRationale = activity != null &&
                                    androidx.core.app.ActivityCompat.shouldShowRequestPermissionRationale(
                                        activity,
                                        Manifest.permission.POST_NOTIFICATIONS
                                    )
                                if (hasRequestedNotification && !canShowRationale) {
                                    PermissionSetupManager.openNotificationSettings(context)
                                } else {
                                    notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                }
                            }
                        },
                        onContinue = { step = 2 }
                    )
                    else -> SetupCompleteStep(
                        onEnterDashboard = onComplete
                    )
                }
            }
        }
    }
}

@Composable
private fun SetupWelcomeStep(
    onStart: () -> Unit
) {
    val colors = ReFocusTheme.colors
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 24.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.SpaceBetween,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Spacer(modifier = Modifier.height(12.dp))

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.Center
        ) {
            Surface(
                modifier = Modifier.size(96.dp),
                shape = CircleShape,
                color = colors.accent.copy(alpha = 0.14f),
                border = BorderStroke(1.5.dp, colors.accent.copy(alpha = 0.4f))
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Outlined.Shield,
                        contentDescription = null,
                        tint = colors.accent,
                        modifier = Modifier.size(44.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(28.dp))

            Text(
                text = "Let's get your\nprotection ready.",
                fontFamily = SoraFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 28.sp,
                lineHeight = 34.sp,
                color = colors.textPrimary,
                textAlign = TextAlign.Center
            )

            Spacer(modifier = Modifier.height(12.dp))

            Text(
                text = "Just a few quick steps will help Ticks understand your usage and protect you from endless scrolling.",
                fontSize = 15.sp,
                lineHeight = 22.sp,
                color = colors.textSecondary,
                textAlign = TextAlign.Center
            )
        }

        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Button(
                onClick = onStart,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp),
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = colors.accent,
                    contentColor = Color.White
                )
            ) {
                Text(
                    text = "Activate Protection",
                    fontFamily = SoraFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.5.sp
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
private fun SetupPermissionsStep(
    isAccessibilityGranted: Boolean,
    isOverlayGranted: Boolean,
    isNotificationGranted: Boolean,
    isAndroid13Plus: Boolean,
    grantedCount: Int,
    totalCount: Int,
    essentialReady: Boolean,
    onEnableAccessibility: () -> Unit,
    onEnableOverlay: () -> Unit,
    onEnableNotifications: () -> Unit,
    onContinue: () -> Unit
) {
    val colors = ReFocusTheme.colors
    val progress by animateFloatAsState(
        targetValue = if (totalCount > 0) grantedCount.toFloat() / totalCount else 1f,
        animationSpec = tween(350),
        label = "setup_progress"
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 24.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Setup your protection",
                    fontFamily = SoraFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 22.sp,
                    color = colors.textPrimary
                )
                Text(
                    text = "$grantedCount of $totalCount ready",
                    fontFamily = SoraFontFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 12.5.sp,
                    color = colors.accent
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            LinearProgressIndicator(
                progress = { progress },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(CircleShape),
                color = colors.accent,
                trackColor = colors.surfaceElevated.copy(alpha = 0.5f),
                strokeCap = StrokeCap.Round
            )

            Spacer(modifier = Modifier.height(20.dp))

            PermissionStepCard(
                icon = Icons.Outlined.AccessibilityNew,
                title = "Accessibility Service",
                badge = "Essential",
                description = "Helps Ticks detect the interactions needed for its protection features.",
                isGranted = isAccessibilityGranted,
                onAction = onEnableAccessibility
            )

            Spacer(modifier = Modifier.height(12.dp))

            PermissionStepCard(
                icon = Icons.Outlined.Layers,
                title = "Display Over Other Apps",
                badge = "Essential",
                description = "Allows important protection screens to appear when needed.",
                isGranted = isOverlayGranted,
                onAction = onEnableOverlay
            )

            if (isAndroid13Plus) {
                Spacer(modifier = Modifier.height(12.dp))
                PermissionStepCard(
                    icon = Icons.Outlined.NotificationsActive,
                    title = "Notifications",
                    badge = "Optional",
                    description = "Lets Ticks send helpful reminders and alerts.",
                    isGranted = isNotificationGranted,
                    onAction = onEnableNotifications
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        Button(
            onClick = onContinue,
            modifier = Modifier
                .fillMaxWidth()
                .height(54.dp),
            shape = RoundedCornerShape(16.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = colors.accent,
                contentColor = Color.White
            )
        ) {
            Text(
                text = if (essentialReady) "Continue" else "Continue anyway",
                fontFamily = SoraFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 15.5.sp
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

@Composable
private fun PermissionStepCard(
    icon: ImageVector,
    title: String,
    badge: String,
    description: String,
    isGranted: Boolean,
    onAction: () -> Unit
) {
    val colors = ReFocusTheme.colors
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = if (isGranted) colors.accent.copy(alpha = 0.08f) else colors.surfaceElevated.copy(alpha = 0.4f),
        border = BorderStroke(
            1.dp,
            if (isGranted) colors.accent.copy(alpha = 0.45f) else colors.border.copy(alpha = 0.5f)
        )
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(colors.accent.copy(alpha = 0.14f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (isGranted) Icons.Default.Check else icon,
                            contentDescription = null,
                            tint = colors.accent,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Column {
                        Text(
                            text = title,
                            fontFamily = SoraFontFamily,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 15.sp,
                            color = colors.textPrimary
                        )
                        Text(
                            text = if (isGranted) "Active" else badge,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Medium,
                            color = if (isGranted) colors.accent else colors.textSecondary
                        )
                    }
                }

                if (!isGranted) {
                    OutlinedButton(
                        onClick = onAction,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, colors.accent.copy(alpha = 0.5f))
                    ) {
                        Text(
                            text = "Enable",
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.accent
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            Text(
                text = description,
                fontSize = 13.sp,
                lineHeight = 18.sp,
                color = colors.textSecondary
            )
        }
    }
}

@Composable
private fun SetupCompleteStep(
    onEnterDashboard: () -> Unit
) {
    val colors = ReFocusTheme.colors
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 24.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.SpaceBetween,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Spacer(modifier = Modifier.height(12.dp))

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.Center
        ) {
            Surface(
                modifier = Modifier.size(96.dp),
                shape = CircleShape,
                color = Color(0xFF10B981).copy(alpha = 0.14f),
                border = BorderStroke(1.5.dp, Color(0xFF10B981).copy(alpha = 0.45f))
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Default.Check,
                        contentDescription = null,
                        tint = Color(0xFF10B981),
                        modifier = Modifier.size(44.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(28.dp))

            Text(
                text = "You're all set!",
                fontFamily = SoraFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 28.sp,
                color = colors.textPrimary,
                textAlign = TextAlign.Center
            )

            Spacer(modifier = Modifier.height(10.dp))

            Text(
                text = "Your Ticks protection is ready. Start building healthier screen habits, one day at a time.",
                fontSize = 15.sp,
                lineHeight = 22.sp,
                color = colors.textSecondary,
                textAlign = TextAlign.Center
            )
        }

        Button(
            onClick = onEnterDashboard,
            modifier = Modifier
                .fillMaxWidth()
                .height(54.dp),
            shape = RoundedCornerShape(16.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = colors.accent,
                contentColor = Color.White
            )
        ) {
            Text(
                text = "Enter Dashboard",
                fontFamily = SoraFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 15.5.sp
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
