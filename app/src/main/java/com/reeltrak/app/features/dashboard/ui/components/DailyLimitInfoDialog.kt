package com.reeltrak.app.features.dashboard.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.reeltrak.app.core.ui.theme.ReFocusColors

enum class DailyLimitInfoType(val title: String) {
    LIMIT_SAVED("Daily Limit Saved"),
    STRICT_MODE_ENABLED("Strict Mode Enabled"),
    DAILY_LIMIT_REQUIRED("Daily Limit Required")
}

@Composable
fun DailyLimitInfoDialog(
    type: DailyLimitInfoType,
    onDismissRequest: () -> Unit
) {
    Dialog(
        onDismissRequest = onDismissRequest,
        properties = DialogProperties(
            dismissOnBackPress = true,
            dismissOnClickOutside = true
        )
    ) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = ReFocusColors.surface,
            border = BorderStroke(1.dp, ReFocusColors.border),
            tonalElevation = 0.dp,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                val icon = when (type) {
                    DailyLimitInfoType.LIMIT_SAVED -> Icons.Outlined.Check
                    DailyLimitInfoType.STRICT_MODE_ENABLED -> Icons.Outlined.Lock
                    DailyLimitInfoType.DAILY_LIMIT_REQUIRED -> Icons.Outlined.Info
                }
                val title = type.title

                // Header Icon Container
                Box(
                    modifier = Modifier
                        .size(52.dp)
                        .clip(CircleShape)
                        .background(ReFocusColors.accent.copy(alpha = 0.12f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = title,
                        tint = ReFocusColors.accent,
                        modifier = Modifier.size(26.dp)
                    )
                }

                Spacer(modifier = Modifier.height(16.dp))

                // Title
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleLarge.copy(
                        fontWeight = FontWeight.Bold,
                        fontSize = 20.sp
                    ),
                    color = ReFocusColors.textPrimary,
                    textAlign = TextAlign.Center
                )

                Spacer(modifier = Modifier.height(14.dp))

                // Content
                when (type) {
                    DailyLimitInfoType.DAILY_LIMIT_REQUIRED -> {
                        Text(
                            text = "Turn on your daily limit first before enabling Strict Mode.",
                            style = MaterialTheme.typography.bodyMedium.copy(
                                fontSize = 14.sp,
                                lineHeight = 20.sp
                            ),
                            color = ReFocusColors.textSecondary,
                            textAlign = TextAlign.Center
                        )
                    }
                    DailyLimitInfoType.LIMIT_SAVED,
                    DailyLimitInfoType.STRICT_MODE_ENABLED -> {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            DialogRuleRow(
                                title = "Once per day",
                                description = "Your daily limit can be updated once each day."
                            )
                            DialogRuleRow(
                                title = "Flexible when off",
                                description = "You can toggle your daily limit freely whenever Strict Mode is off."
                            )
                            DialogRuleRow(
                                title = "Strict Mode lock",
                                description = "When Strict Mode is on, your daily limit is locked in place until tomorrow."
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(24.dp))

                // Primary CTA button
                Button(
                    onClick = onDismissRequest,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ReFocusColors.accent,
                        contentColor = ReFocusColors.onAccent
                    )
                ) {
                    Text(
                        text = "Got it",
                        style = MaterialTheme.typography.labelLarge.copy(
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp
                        )
                    )
                }
            }
        }
    }
}

@Composable
private fun DialogRuleRow(
    title: String,
    description: String
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Box(
            modifier = Modifier
                .padding(top = 5.dp)
                .size(6.dp)
                .clip(CircleShape)
                .background(ReFocusColors.accent)
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelMedium.copy(
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp
                ),
                color = ReFocusColors.textPrimary
            )
            Spacer(modifier = Modifier.height(1.dp))
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall.copy(
                    fontSize = 12.sp,
                    lineHeight = 16.sp
                ),
                color = ReFocusColors.textSecondary
            )
        }
    }
}
