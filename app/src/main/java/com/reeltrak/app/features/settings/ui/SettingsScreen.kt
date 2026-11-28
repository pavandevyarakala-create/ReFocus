package com.reeltrak.app.features.settings.ui

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.SmartDisplay
import androidx.compose.material.icons.outlined.Subscriptions
import androidx.compose.material.icons.outlined.Widgets
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material.icons.outlined.WaterDrop
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.reeltrak.app.core.auth.UserAuthData
import com.reeltrak.app.core.ui.components.ReFocusTopBar
import com.reeltrak.app.data.security.authorization.OperationalMode
import com.reeltrak.app.core.ui.theme.ReFocusBrandTheme
import com.reeltrak.app.core.ui.theme.ReFocusTheme
import com.reeltrak.app.domain.models.ThemeMode
import com.reeltrak.app.features.settings.ui.components.*
import com.reeltrak.app.features.settings.viewmodel.BackupUiState
import com.reeltrak.app.features.settings.viewmodel.RestoreUiState
import com.reeltrak.app.features.settings.viewmodel.SettingsViewModel

/**
 * Ticks Intentional Settings Screen.
 *
 * Design Language: "Ticks — Intentional Digital Discipline"
 * Principles:
 * - Unified Grouped Containers with 3D Specular Highlight Borders
 * - Squircle Icon Tiles & Indented Hairlines
 * - Less UI + Better Hierarchy + Generous Whitespace + Zero Redundant Settings
 * - Zero technical leakages
 */
@Composable
fun SettingsScreen(
    userData: UserAuthData,
    onSignOutClick: () -> Unit,
    onNavigateToLoginForUpgrade: () -> Unit = {},
    onNavigateToSubscription: () -> Unit = {},
    onNavigateToPrivacy: () -> Unit = {},
    onNavigateToTerms: () -> Unit = {},
    onReplayTour: () -> Unit = {},
    viewModel: SettingsViewModel
) {
    val scrollState = rememberScrollState()

    val notificationsEnabled by viewModel.notificationsEnabled.collectAsStateWithLifecycle()
    val remainingDurationMs by viewModel.remainingDurationMs.collectAsStateWithLifecycle()
    val accessState by viewModel.accessState.collectAsStateWithLifecycle()
    val subscriptionInfo by viewModel.subscriptionInfo.collectAsStateWithLifecycle()
    val hasActiveEntitlement by viewModel.hasActiveEntitlement.collectAsStateWithLifecycle()
    val backupUiState by viewModel.backupUiState.collectAsStateWithLifecycle()
    val lastBackupTime by viewModel.lastBackupTime.collectAsStateWithLifecycle()
    val isBackedUpToday by viewModel.isBackedUpToday.collectAsStateWithLifecycle()
    val isBackupRestricted by viewModel.isBackupRestricted.collectAsStateWithLifecycle()
    val nextEligibleBackupTimeMs by viewModel.nextEligibleBackupTimeMs.collectAsStateWithLifecycle()
    val restoreUiState by viewModel.restoreUiState.collectAsStateWithLifecycle()
    val isRefreshingSubscription by viewModel.isRefreshingSubscription.collectAsStateWithLifecycle()
    var showRestoreConfirmationDialog by remember { mutableStateOf(false) }

    var showDeleteAccountDialog by remember { mutableStateOf(false) }
    val isDeletingAccount by viewModel.isDeletingAccount.collectAsStateWithLifecycle()

    // Account Deletion Confirmation Dialog (7-day recovery grace period)
    if (showDeleteAccountDialog) {
        AccountDeletionDialog(
            isDeleting = isDeletingAccount,
            onDismiss = { showDeleteAccountDialog = false },
            onConfirmDelete = {
                viewModel.requestAccountDeletion(
                    onSuccess = {
                        showDeleteAccountDialog = false
                        onSignOutClick()
                    },
                    onFailure = {}
                )
            }
        )
    }

    // Restore Data Confirmation Dialog
    if (showRestoreConfirmationDialog) {
        RestoreConfirmationDialog(
            isRestoring = restoreUiState is RestoreUiState.InProgress,
            onDismiss = { showRestoreConfirmationDialog = false },
            onConfirmRestore = {
                showRestoreConfirmationDialog = false
                viewModel.restoreBackup()
            }
        )
    }

    val counterThemeMode by viewModel.counterThemeMode.collectAsStateWithLifecycle()
    val counterAppearance by viewModel.counterAppearance.collectAsStateWithLifecycle()
    val waterBubbleEnabled by viewModel.waterBubbleEnabled.collectAsStateWithLifecycle()
    var showCounterAppearance by remember { mutableStateOf(false) }
    val initialShortcut = (LocalContext.current as? android.app.Activity)?.intent?.getBooleanExtra("open_counter_appearance", false) == true
    LaunchedEffect(initialShortcut) { if (initialShortcut) showCounterAppearance = true }
    LaunchedEffect(Unit) {
        com.reeltrak.app.core.navigation.CounterNavigationChannel.openCounterAppearanceEvents.collect {
            showCounterAppearance = true
        }
    }
    val appThemeMode by viewModel.appThemeMode.collectAsStateWithLifecycle()
    val isInstagramTrackingEnabled by viewModel.isInstagramTrackingEnabled.collectAsStateWithLifecycle()
    val isYouTubeTrackingEnabled by viewModel.isYouTubeTrackingEnabled.collectAsStateWithLifecycle()
    val context = LocalContext.current

    ReFocusBrandTheme(themeMode = appThemeMode) {
        val colors = ReFocusTheme.colors

        Scaffold(
            containerColor = colors.canvas,
            contentWindowInsets = WindowInsets(0, 0, 0, 0)
        ) { paddingValues ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(paddingValues)
            ) {
                if (showCounterAppearance) {
                    CounterAppearanceSettingsScreen(
                        appearance = counterAppearance,
                        waterBubbleEnabled = waterBubbleEnabled,
                        onBack = { showCounterAppearance = false },
                        onAppearanceSelected = viewModel::setCounterAppearance,
                        onWaterBubbleChanged = viewModel::setWaterBubbleEnabled
                    )
                } else {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(scrollState)
                        .padding(top = ReFocusTheme.Dimens.TopBarContentTopOffset)
                ) {
                    // 1. Cinematic Profile & Identity Hero
                    AccountProfileCard(
                    userData = userData,
                    accessState = accessState,
                    subscriptionInfo = subscriptionInfo,
                    remainingDurationMs = remainingDurationMs,
                    onMembershipClick = { onNavigateToSubscription() }
                )

                Spacer(modifier = Modifier.height(20.dp))

                // 2. Dedicated Membership & Premium Surface
                SettingsSectionHeader(title = "MEMBERSHIP")
                Spacer(modifier = Modifier.height(6.dp))
                MembershipSurface(
                    accessState = accessState,
                    subscriptionInfo = subscriptionInfo,
                    remainingDurationMs = remainingDurationMs,
                    onManageOrUpgradeClick = { onNavigateToSubscription() }
                )

                // Subtle subscription sync option for self-service status recovery
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp, vertical = 4.dp),
                    contentAlignment = Alignment.Center
                ) {
                    TextButton(
                        onClick = {
                            viewModel.restorePurchases { success, message ->
                                Toast.makeText(
                                    context,
                                    message ?: if (success) "Subscription status updated." else "No active subscription found.",
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                        },
                        enabled = !isRefreshingSubscription,
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Sync,
                            contentDescription = null,
                            modifier = Modifier.size(15.dp),
                            tint = colors.textMuted
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (isRefreshingSubscription) "Syncing subscription..." else "Sync subscription status",
                            style = ReFocusTheme.Typography.SectionTitle.copy(
                                fontSize = 12.sp,
                                color = colors.textSecondary
                            )
                        )
                    }
                }

                Spacer(modifier = Modifier.height(20.dp))

                // 3. User Preferences (Unified Grouped Container)
                SettingsSectionHeader(title = "PREFERENCES")
                Spacer(modifier = Modifier.height(6.dp))
                SettingsGroupContainer {
                    // Dedicated In-Line App Appearance Control: [ Light ] [ Dark ]
                    AppearanceSettingControl(
                        title = "App Appearance",
                        subtitle = when (appThemeMode) {
                            ThemeMode.SYSTEM -> "Application • Follow device setting"
                            ThemeMode.LIGHT -> "Application • Light styling"
                            ThemeMode.DARK -> "Application • Dark styling"
                        },
                        icon = Icons.Outlined.Palette,
                        currentMode = appThemeMode,
                        onSelectMode = { viewModel.setAppThemeMode(it) },
                        showDivider = true
                    )

                    SettingsItemRow(
                        title = "Counter Appearance",
                        subtitle = when (counterAppearance) {
                            com.reeltrak.app.domain.models.CounterAppearance.LIGHT -> "Light"
                            com.reeltrak.app.domain.models.CounterAppearance.DARK -> "Dark"
                            com.reeltrak.app.domain.models.CounterAppearance.WATER_BUBBLE -> "Water Bubble / Glass"
                        },
                        icon = Icons.Outlined.Widgets,
                        onClick = { showCounterAppearance = true },
                        showDivider = true
                    )
                    // Platform Tracking: Instagram Reels
                    SettingsItemRow(
                        title = "Instagram Reels",
                        subtitle = "Track scroll sessions and count reels in Instagram",
                        icon = Icons.Outlined.SmartDisplay,
                        showDivider = true,
                        trailing = {
                            Switch(
                                checked = isInstagramTrackingEnabled,
                                onCheckedChange = { isChecked ->
                                    if (!isChecked && !isYouTubeTrackingEnabled) {
                                        Toast.makeText(
                                            context,
                                            "At least one platform must remain active for tracking.",
                                            Toast.LENGTH_SHORT
                                        ).show()
                                    } else {
                                        viewModel.setInstagramTrackingEnabled(isChecked)
                                    }
                                },
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = colors.textInverse,
                                    checkedTrackColor = colors.accentLime,
                                    uncheckedThumbColor = colors.textMuted,
                                    uncheckedTrackColor = colors.surfaceSoft
                                )
                            )
                        }
                    )

                    // Platform Tracking: YouTube Shorts
                    SettingsItemRow(
                        title = "YouTube Shorts",
                        subtitle = "Track scroll sessions and count shorts in YouTube",
                        icon = Icons.Outlined.Subscriptions,
                        showDivider = true,
                        trailing = {
                            Switch(
                                checked = isYouTubeTrackingEnabled,
                                onCheckedChange = { isChecked ->
                                    if (!isChecked && !isInstagramTrackingEnabled) {
                                        Toast.makeText(
                                            context,
                                            "At least one platform must remain active for tracking.",
                                            Toast.LENGTH_SHORT
                                        ).show()
                                    } else {
                                        viewModel.setYouTubeTrackingEnabled(isChecked)
                                    }
                                },
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = colors.textInverse,
                                    checkedTrackColor = colors.accentLime,
                                    uncheckedThumbColor = colors.textMuted,
                                    uncheckedTrackColor = colors.surfaceSoft
                                )
                            )
                        }
                    )

                    // Notifications Switch
                    SettingsItemRow(
                        title = "Notifications",
                        subtitle = "Daily progress alerts and limit warnings",
                        icon = Icons.Outlined.Notifications,
                        showDivider = true,
                        trailing = {
                            Switch(
                                checked = notificationsEnabled,
                                onCheckedChange = { viewModel.setNotificationsEnabled(it) },
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = colors.textInverse,
                                    checkedTrackColor = colors.accentLime,
                                    uncheckedThumbColor = colors.textMuted,
                                    uncheckedTrackColor = colors.surfaceSoft
                                )
                            )
                        }
                    )

                    // Feature Guide / Revisit Walkthrough
                    SettingsItemRow(
                        title = "Feature Guide",
                        subtitle = "Revisit the quick dashboard walkthrough anytime",
                        icon = Icons.Outlined.Security,
                        onClick = onReplayTour,
                        showDivider = false
                    )
                }

                Spacer(modifier = Modifier.height(28.dp))

                // 4. Cloud Data Backup & Restore
                SettingsSectionHeader(title = "BACKUP & RESTORE")
                Spacer(modifier = Modifier.height(6.dp))
                SettingsGroupContainer {
                    val isOperationInProgress = backupUiState is BackupUiState.InProgress || restoreUiState is RestoreUiState.InProgress

                    BackupSettingItem(
                        backupState = backupUiState,
                        lastBackupTimeMs = lastBackupTime,
                        isBackedUpToday = isBackupRestricted || isBackedUpToday,
                        nextEligibleTimeMs = nextEligibleBackupTimeMs,
                        isEntitled = hasActiveEntitlement,
                        enabled = !isOperationInProgress,
                        onBackupClick = {
                            if (hasActiveEntitlement) {
                                viewModel.performBackup()
                            } else {
                                onNavigateToSubscription()
                            }
                        },
                        showDivider = true
                    )

                    RestoreSettingItem(
                        restoreState = restoreUiState,
                        isEntitled = hasActiveEntitlement,
                        enabled = !isOperationInProgress,
                        onRestoreClick = {
                            if (hasActiveEntitlement) {
                                showRestoreConfirmationDialog = true
                            } else {
                                onNavigateToSubscription()
                            }
                        },
                        showDivider = false
                    )
                }

                Spacer(modifier = Modifier.height(28.dp))

                // 4. Privacy & Legal (Play Store compliance & security test assertion)
                SettingsSectionHeader(title = "PRIVACY & LEGAL")
                Spacer(modifier = Modifier.height(6.dp))
                SettingsGroupContainer {
                    SettingsItemRow(
                        title = "Privacy Policy",
                        subtitle = "Read our on-device processing and data policy",
                        icon = Icons.Outlined.Security,
                        onClick = onNavigateToPrivacy,
                        showDivider = true
                    )

                    SettingsItemRow(
                        title = "Terms of Service",
                        subtitle = "Review subscription and usage terms",
                        icon = Icons.Outlined.Description,
                        onClick = onNavigateToTerms,
                        showDivider = false
                    )
                }

                Spacer(modifier = Modifier.height(28.dp))

                // 5. Account Management
                SettingsSectionHeader(title = "ACCOUNT")
                Spacer(modifier = Modifier.height(6.dp))
                SettingsGroupContainer {
                    SettingsItemRow(
                        title = "Sign Out",
                        subtitle = "Safely end current session on this device",
                        icon = Icons.AutoMirrored.Outlined.Logout,
                        onClick = onSignOutClick,
                        showDivider = true
                    )

                    SettingsItemRow(
                        title = "Delete Account",
                        subtitle = "Schedule account deletion (7-day recovery grace period)",
                        icon = Icons.Outlined.DeleteOutline,
                        isDestructive = true,
                        onClick = { showDeleteAccountDialog = true },
                        showDivider = false
                    )
                }

                Spacer(modifier = Modifier.height(24.dp))

                // 7. Subtle technical metadata footer
                Text(
                    text = "v${com.reeltrak.app.BuildConfig.VERSION_NAME} • ticks",
                    style = ReFocusTheme.Typography.Metadata.copy(
                        color = colors.inkMuted,
                        fontSize = 11.sp
                    ),
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(modifier = Modifier.height(16.dp))
            }

                }

            if (!showCounterAppearance) ReFocusTopBar(
                title = "Settings",
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(
                        start = ReFocusTheme.Dimens.TopBarHorizontalMargin,
                        end = ReFocusTheme.Dimens.TopBarHorizontalMargin,
                        top = ReFocusTheme.Dimens.TopBarTopMargin
                    )
            )
        }
    }
}
}


@Composable
private fun CounterAppearanceSettingsScreen(
    appearance: com.reeltrak.app.domain.models.CounterAppearance,
    waterBubbleEnabled: Boolean,
    onBack: () -> Unit,
    onAppearanceSelected: (com.reeltrak.app.domain.models.CounterAppearance) -> Unit,
    onWaterBubbleChanged: (Boolean) -> Unit
) {
    val colors = ReFocusTheme.colors
    BackHandler(onBack = onBack)
    Column(
        Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp)
    ) {
        Spacer(Modifier.height(8.dp))
        TextButton(
            onClick = onBack,
            contentPadding = PaddingValues(horizontal = 4.dp, vertical = 8.dp),
            modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = "Back to Settings",
                tint = colors.accentText,
                modifier = Modifier.size(18.dp)
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = "Settings",
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                color = colors.accentText
            )
        }
        Spacer(Modifier.height(4.dp))
        Text("Counter Appearance", style = MaterialTheme.typography.headlineSmall, color = colors.inkPrimary)
        Spacer(Modifier.height(8.dp))
        Text("Choose how the floating counter looks.", color = colors.inkSecondary)
        Spacer(Modifier.height(22.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 12.dp),
            contentAlignment = Alignment.Center
        ) {
            val isDarkAppearance = appearance == com.reeltrak.app.domain.models.CounterAppearance.DARK
            val isGlassAppearance = appearance == com.reeltrak.app.domain.models.CounterAppearance.WATER_BUBBLE
            
            // Outer ambient glow if water bubble movement is active
            if (waterBubbleEnabled) {
                Box(
                    modifier = Modifier
                        .size(136.dp)
                        .clip(androidx.compose.foundation.shape.CircleShape)
                        .background(
                            androidx.compose.ui.graphics.Brush.radialGradient(
                                colors = listOf(
                                    if (isDarkAppearance) Color(0x4038BDF8) else Color(0x3038BDF8),
                                    Color.Transparent
                                )
                            )
                        )
                )
            }

            Surface(
                modifier = Modifier
                    .size(120.dp),
                shape = androidx.compose.foundation.shape.CircleShape,
                color = when {
                    isGlassAppearance -> Color(0x408DDFFF)
                    isDarkAppearance -> Color(0xFF1E2024)
                    else -> Color(0xFFF8F9FA)
                },
                border = androidx.compose.foundation.BorderStroke(
                    width = if (isGlassAppearance) 1.5.dp else 1.dp,
                    color = when {
                        isGlassAppearance -> Color.White.copy(alpha = 0.75f)
                        isDarkAppearance -> Color(0x33FFFFFF)
                        else -> Color(0x22000000)
                    }
                ),
                shadowElevation = if (isGlassAppearance) 4.dp else 8.dp
            ) {
                Box(contentAlignment = Alignment.Center) {
                    if (waterBubbleEnabled) {
                        // Fluid motion wave indicator
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(
                                    androidx.compose.ui.graphics.Brush.verticalGradient(
                                        colors = listOf(
                                            Color.White.copy(alpha = if (isDarkAppearance) 0.08f else 0.18f),
                                            if (isDarkAppearance) Color(0x2038BDF8) else Color(0x247DD3FC)
                                        )
                                    )
                                )
                        )
                    }
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = "Ticks",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = 1.sp,
                            color = when {
                                isDarkAppearance -> Color(0xFF94A3B8)
                                isGlassAppearance -> Color(0xFF0369A1)
                                else -> Color(0xFF64748B)
                            }
                        )
                        Text(
                            text = "24",
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 28.sp,
                            color = when {
                                isDarkAppearance -> Color.White
                                isGlassAppearance -> Color(0xFF0C4A6E)
                                else -> Color(0xFF0F172A)
                            }
                        )
                        if (waterBubbleEnabled) {
                            Text(
                                text = "Dynamic Water",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium,
                                color = if (isDarkAppearance) Color(0xFF38BDF8) else Color(0xFF0284C7)
                            )
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(22.dp))
        SettingsGroupContainer {
            listOf(
                com.reeltrak.app.domain.models.CounterAppearance.LIGHT to "Light",
                com.reeltrak.app.domain.models.CounterAppearance.DARK to "Dark",
                com.reeltrak.app.domain.models.CounterAppearance.WATER_BUBBLE to "Water Bubble / Glass"
            ).forEachIndexed { index, (option, label) ->
                val isWaterOption = (option == com.reeltrak.app.domain.models.CounterAppearance.WATER_BUBBLE)
                SettingsItemRow(
                    title = label,
                    subtitle = if (isWaterOption) "Translucent optical glass styling" else null,
                    onClick = {
                        onAppearanceSelected(option)
                    },
                    showDivider = index < 2,
                    trailing = {
                        RadioButton(
                            selected = appearance == option,
                            onClick = {
                                onAppearanceSelected(option)
                            }
                        )
                    }
                )
            }
            SettingsItemRow(
                title = "Water Bubble Movement",
                subtitle = "Liquid movement, deformation and droplets across all counter appearances",
                icon = Icons.Outlined.WaterDrop,
                onClick = {
                    onWaterBubbleChanged(!waterBubbleEnabled)
                },
                showDivider = false,
                trailing = {
                    Switch(
                        checked = waterBubbleEnabled,
                        onCheckedChange = { targetState ->
                            onWaterBubbleChanged(targetState)
                        }
                    )
                }
            )
        }
        Spacer(Modifier.height(104.dp))
    }
}
