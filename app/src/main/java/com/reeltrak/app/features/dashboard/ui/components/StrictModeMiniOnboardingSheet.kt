package com.reeltrak.app.features.dashboard.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.SheetState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.reeltrak.app.R
import com.reeltrak.app.core.ui.theme.ReFocusColors
import com.reeltrak.app.core.ui.theme.SoraFontFamily
import kotlinx.coroutines.delay

object StrictModeDurationValidator {
    const val MIN_SCROLLING_MINUTES = 5
    const val MAX_SCROLLING_MINUTES = 60
    const val DEFAULT_SCROLLING_MINUTES = 20

    const val MIN_COOLDOWN_MINUTES = 5
    const val MAX_COOLDOWN_MINUTES = 180
    const val DEFAULT_COOLDOWN_MINUTES = 30

    fun validateScrollingMinutes(input: String): Int? {
        val value = input.trim().toIntOrNull() ?: return null
        return if (value in MIN_SCROLLING_MINUTES..MAX_SCROLLING_MINUTES) value else null
    }

    fun validateCooldownMinutes(input: String): Int? {
        val value = input.trim().toIntOrNull() ?: return null
        return if (value in MIN_COOLDOWN_MINUTES..MAX_COOLDOWN_MINUTES) value else null
    }

    fun canProceedWithScrollingInput(input: String): Boolean =
        validateScrollingMinutes(input) != null

    fun canProceedWithCooldownInput(input: String): Boolean =
        validateCooldownMinutes(input) != null
}

private const val INFO_SCREEN_NEXT_DELAY_MS = 2500L

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StrictModeMiniOnboardingSheet(
    dailyLimit: Int,
    isDailyLimitEnabled: Boolean,
    onDismissRequest: () -> Unit,
    onConfigureDailyLimit: () -> Unit,
    onConfirmActivate: (scrollingMinutes: Int, cooldownMinutes: Int) -> Unit,
    sheetState: SheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
) {
    var currentStep by remember { mutableIntStateOf(0) }

    // Mandatory manual entry: starts empty so user must type a valid duration
    var scrollingInputText by remember { mutableStateOf("") }
    var scrollingMinutes by remember { mutableIntStateOf(StrictModeDurationValidator.DEFAULT_SCROLLING_MINUTES) }

    var cooldownInputText by remember { mutableStateOf("") }
    var cooldownMinutes by remember { mutableIntStateOf(StrictModeDurationValidator.DEFAULT_COOLDOWN_MINUTES) }

    val totalSteps = 6

    ModalBottomSheet(
        onDismissRequest = onDismissRequest,
        sheetState = sheetState,
        containerColor = ReFocusColors.background,
        dragHandle = null,
        shape = RoundedCornerShape(0.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .imePadding()
                .padding(horizontal = 24.dp, vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Top bar: Back button (if step > 0), step progress dots, Close button
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (currentStep > 0) {
                    IconButton(
                        onClick = { currentStep = (currentStep - 1).coerceAtLeast(0) },
                        modifier = Modifier.size(40.dp)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back",
                            tint = ReFocusColors.textSecondary
                        )
                    }
                } else {
                    Spacer(modifier = Modifier.size(40.dp))
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    repeat(totalSteps) { index ->
                        val isActive = index <= currentStep
                        Box(
                            modifier = Modifier
                                .height(4.dp)
                                .width(if (index == currentStep) 24.dp else 12.dp)
                                .clip(CircleShape)
                                .background(
                                    if (isActive) ReFocusColors.accent
                                    else ReFocusColors.border
                                )
                        )
                    }
                }

                IconButton(
                    onClick = onDismissRequest,
                    modifier = Modifier.size(40.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Close",
                        tint = ReFocusColors.textSecondary
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            AnimatedContent(
                targetState = currentStep,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                transitionSpec = {
                    val forward = targetState > initialState
                    val enter = slideInHorizontally(tween(280)) { if (forward) it / 3 else -it / 3 } + fadeIn(tween(280))
                    val exit = slideOutHorizontally(tween(220)) { if (forward) -it / 3 else it / 3 } + fadeOut(tween(220))
                    enter togetherWith exit
                },
                label = "strict_mode_story_transition"
            ) { step ->
                when (step) {
                    0 -> Story1EndlessScrolling(
                        stepKey = step,
                        onNext = { currentStep = 1 }
                    )
                    1 -> Story2MonitoringReels(
                        stepKey = step,
                        onNext = { currentStep = 2 }
                    )
                    2 -> Story3ChooseTriggerTime(
                        inputText = scrollingInputText,
                        onInputChange = { text ->
                            val filtered = text.filter { it.isDigit() }.take(3)
                            scrollingInputText = filtered
                            StrictModeDurationValidator.validateScrollingMinutes(filtered)?.let {
                                scrollingMinutes = it
                            }
                        },
                        onNext = {
                            StrictModeDurationValidator.validateScrollingMinutes(scrollingInputText)?.let {
                                scrollingMinutes = it
                                currentStep = 3
                            }
                        }
                    )
                    3 -> Story4LimitReachedAndBlocked(
                        stepKey = step,
                        scrollingMinutes = scrollingMinutes,
                        onNext = { currentStep = 4 }
                    )
                    4 -> Story5TheCooldown(
                        inputText = cooldownInputText,
                        onInputChange = { text ->
                            val filtered = text.filter { it.isDigit() }.take(3)
                            cooldownInputText = filtered
                            StrictModeDurationValidator.validateCooldownMinutes(filtered)?.let {
                                cooldownMinutes = it
                            }
                        },
                        onNext = {
                            StrictModeDurationValidator.validateCooldownMinutes(cooldownInputText)?.let {
                                cooldownMinutes = it
                                currentStep = 5
                            }
                        }
                    )
                    5 -> Story6TakeControl(
                        dailyLimit = dailyLimit,
                        scrollingMinutes = scrollingMinutes,
                        cooldownMinutes = cooldownMinutes,
                        onActivate = { onConfirmActivate(scrollingMinutes, cooldownMinutes) }
                    )
                }
            }
        }
    }
}

@Composable
private fun StoryIllustrationCard(
    @DrawableRes drawableRes: Int,
    contentDescription: String,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 200.dp, max = 340.dp),
        shape = RoundedCornerShape(24.dp),
        color = ReFocusColors.surface,
        border = BorderStroke(1.dp, ReFocusColors.border)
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
private fun Story1EndlessScrolling(
    stepKey: Int,
    onNext: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        StoryIllustrationCard(
            drawableRes = R.drawable.strict_mode_story_1_thief,
            contentDescription = "A tired person lying down and scrolling reels on a phone",
            modifier = Modifier.weight(1f, fill = false)
        )
        Spacer(modifier = Modifier.height(24.dp))
        Text(
            text = "The Trap",
            fontFamily = SoraFontFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 24.sp,
            color = ReFocusColors.textPrimary,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(12.dp))
        Text(
            text = "You open Reels for a two-minute break. Twenty minutes later, you're still swiping without noticing where the time went.",
            style = MaterialTheme.typography.bodyLarge,
            color = ReFocusColors.textSecondary,
            textAlign = TextAlign.Center,
            lineHeight = 24.sp
        )
        Spacer(modifier = Modifier.weight(1f))
        Spacer(modifier = Modifier.height(20.dp))
        DelayedStoryNextButton(
            stepKey = stepKey,
            text = "Next",
            onClick = onNext
        )
    }
}

@Composable
private fun Story2MonitoringReels(
    stepKey: Int,
    onNext: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        StoryIllustrationCard(
            drawableRes = R.drawable.strict_mode_story_2_police,
            contentDescription = "A focused character checking a stopwatch while monitoring reels scrolling",
            modifier = Modifier.weight(1f, fill = false)
        )
        Spacer(modifier = Modifier.height(24.dp))
        Text(
            text = "Why Limits Alone Aren't Enough",
            fontFamily = SoraFontFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 24.sp,
            color = ReFocusColors.textPrimary,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(12.dp))
        Text(
            text = "Knowing you should stop doesn't always make you stop. Strict Mode steps in for you when willpower runs low.",
            style = MaterialTheme.typography.bodyLarge,
            color = ReFocusColors.textSecondary,
            textAlign = TextAlign.Center,
            lineHeight = 24.sp
        )
        Spacer(modifier = Modifier.weight(1f))
        Spacer(modifier = Modifier.height(20.dp))
        DelayedStoryNextButton(
            stepKey = stepKey,
            text = "Next",
            onClick = onNext
        )
    }
}

@Composable
private fun Story3ChooseTriggerTime(
    inputText: String,
    onInputChange: (String) -> Unit,
    onNext: () -> Unit
) {
    val isValid = StrictModeDurationValidator.canProceedWithScrollingInput(inputText)
    val showError = inputText.isNotEmpty() && !isValid
    val focusManager = LocalFocusManager.current

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        StoryIllustrationCard(
            drawableRes = R.drawable.strict_mode_story_3_trigger_time,
            contentDescription = "A character pointing toward a stopwatch to set the trigger time",
            modifier = Modifier.weight(1f, fill = false)
        )
        Spacer(modifier = Modifier.height(20.dp))
        Text(
            text = "Set Your Trigger Time",
            fontFamily = SoraFontFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 24.sp,
            color = ReFocusColors.textPrimary,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(10.dp))
        Text(
            text = "Enter the maximum minutes you want to spend scrolling reels before Strict Mode steps in and blocks access.",
            style = MaterialTheme.typography.bodyMedium,
            color = ReFocusColors.textSecondary,
            textAlign = TextAlign.Center,
            lineHeight = 22.sp
        )
        Spacer(modifier = Modifier.height(20.dp))

        OutlinedTextField(
            value = inputText,
            onValueChange = onInputChange,
            label = { Text("Trigger time (minutes)") },
            placeholder = { Text("e.g. 20") },
            singleLine = true,
            isError = showError,
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Number,
                imeAction = ImeAction.Done
            ),
            keyboardActions = KeyboardActions(onDone = { focusManager.clearFocus() }),
            supportingText = {
                Text(
                    text = if (showError) {
                        "Enter a whole number between ${StrictModeDurationValidator.MIN_SCROLLING_MINUTES} and ${StrictModeDurationValidator.MAX_SCROLLING_MINUTES} minutes"
                    } else {
                        "Allowed range: ${StrictModeDurationValidator.MIN_SCROLLING_MINUTES}–${StrictModeDurationValidator.MAX_SCROLLING_MINUTES} minutes"
                    }
                )
            },
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = ReFocusColors.accent,
                unfocusedBorderColor = ReFocusColors.border,
                focusedTextColor = ReFocusColors.textPrimary,
                unfocusedTextColor = ReFocusColors.textPrimary
            ),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth()
        )

        Spacer(modifier = Modifier.weight(1f))
        Spacer(modifier = Modifier.height(20.dp))
        PrimaryStoryButton(
            text = "Continue",
            enabled = isValid,
            onClick = {
                focusManager.clearFocus()
                onNext()
            }
        )
    }
}

@Composable
private fun Story4LimitReachedAndBlocked(
    stepKey: Int,
    scrollingMinutes: Int,
    onNext: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        StoryIllustrationCard(
            drawableRes = R.drawable.strict_mode_story_4_caught,
            contentDescription = "The stopwatch reaches the limit and reels scrolling is stopped",
            modifier = Modifier.weight(1f, fill = false)
        )
        Spacer(modifier = Modifier.height(24.dp))
        Text(
            text = "The Interruption",
            fontFamily = SoraFontFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 24.sp,
            color = ReFocusColors.textPrimary,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(12.dp))
        Text(
            text = "When you hit your $scrollingMinutes-minute scroll window or your daily reel limit, REEL automatically exits the feed for you.",
            style = MaterialTheme.typography.bodyLarge,
            color = ReFocusColors.textSecondary,
            textAlign = TextAlign.Center,
            lineHeight = 24.sp
        )
        Spacer(modifier = Modifier.weight(1f))
        Spacer(modifier = Modifier.height(20.dp))
        DelayedStoryNextButton(
            stepKey = stepKey,
            text = "Next",
            onClick = onNext
        )
    }
}

@Composable
private fun Story5TheCooldown(
    inputText: String,
    onInputChange: (String) -> Unit,
    onNext: () -> Unit
) {
    val isValid = StrictModeDurationValidator.canProceedWithCooldownInput(inputText)
    val showError = inputText.isNotEmpty() && !isValid
    val focusManager = LocalFocusManager.current

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        StoryIllustrationCard(
            drawableRes = R.drawable.strict_mode_story_5_cooldown,
            contentDescription = "Waiting behind cartoon bars until the cooldown timer finishes",
            modifier = Modifier.weight(1f, fill = false)
        )
        Spacer(modifier = Modifier.height(20.dp))
        Text(
            text = "Set Your Cooldown",
            fontFamily = SoraFontFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 24.sp,
            color = ReFocusColors.textPrimary,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(10.dp))
        Text(
            text = "Once reels are blocked, you must wait until this cooldown period ends before you can open reels again.",
            style = MaterialTheme.typography.bodyMedium,
            color = ReFocusColors.textSecondary,
            textAlign = TextAlign.Center,
            lineHeight = 22.sp
        )
        Spacer(modifier = Modifier.height(20.dp))

        OutlinedTextField(
            value = inputText,
            onValueChange = onInputChange,
            label = { Text("Cooldown (minutes)") },
            placeholder = { Text("e.g. 30") },
            singleLine = true,
            isError = showError,
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Number,
                imeAction = ImeAction.Done
            ),
            keyboardActions = KeyboardActions(onDone = { focusManager.clearFocus() }),
            supportingText = {
                Text(
                    text = if (showError) {
                        "Enter a whole number between ${StrictModeDurationValidator.MIN_COOLDOWN_MINUTES} and ${StrictModeDurationValidator.MAX_COOLDOWN_MINUTES} minutes"
                    } else {
                        "Allowed range: ${StrictModeDurationValidator.MIN_COOLDOWN_MINUTES}–${StrictModeDurationValidator.MAX_COOLDOWN_MINUTES} minutes"
                    }
                )
            },
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = ReFocusColors.accent,
                unfocusedBorderColor = ReFocusColors.border,
                focusedTextColor = ReFocusColors.textPrimary,
                unfocusedTextColor = ReFocusColors.textPrimary
            ),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth()
        )

        Spacer(modifier = Modifier.weight(1f))
        Spacer(modifier = Modifier.height(20.dp))
        PrimaryStoryButton(
            text = "Continue",
            enabled = isValid,
            onClick = {
                focusManager.clearFocus()
                onNext()
            }
        )
    }
}

@Composable
private fun Story6TakeControl(
    dailyLimit: Int,
    scrollingMinutes: Int,
    cooldownMinutes: Int,
    onActivate: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        StoryIllustrationCard(
            drawableRes = R.drawable.strict_mode_story_6_control,
            contentDescription = "Both characters relaxed and positive away from endless reels",
            modifier = Modifier.weight(1f, fill = false)
        )
        Spacer(modifier = Modifier.height(20.dp))
        Text(
            text = "Your Commitment",
            fontFamily = SoraFontFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 24.sp,
            color = ReFocusColors.textPrimary,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = "Taking a long enough break resets your scroll window, while brief exits keep your timer running. Reopening Reels during cooldown triggers enforcement again.",
            style = MaterialTheme.typography.bodyMedium,
            color = ReFocusColors.textSecondary,
            textAlign = TextAlign.Center,
            lineHeight = 21.sp
        )
        Spacer(modifier = Modifier.height(16.dp))

        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            color = ReFocusColors.surface,
            border = BorderStroke(1.dp, ReFocusColors.border)
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                CommitmentSummaryRow(label = "Daily Reels limit", value = "$dailyLimit Reels / day")
                CommitmentSummaryRow(label = "Scroll window", value = "$scrollingMinutes minutes")
                CommitmentSummaryRow(label = "Cooldown break", value = "$cooldownMinutes minutes")
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        Text(
            text = "Your scroll window and cooldown are locked in once activated. You can turn Strict Mode off once per day; turning it back on locks it until tomorrow.",
            style = MaterialTheme.typography.bodySmall,
            color = ReFocusColors.warning,
            textAlign = TextAlign.Center,
            lineHeight = 18.sp
        )

        Spacer(modifier = Modifier.weight(1f))
        Spacer(modifier = Modifier.height(16.dp))
        PrimaryStoryButton(text = "Activate Strict Mode", onClick = onActivate)
    }
}

@Composable
private fun DelayedStoryNextButton(
    stepKey: Int,
    text: String,
    onClick: () -> Unit,
    delayMillis: Long = INFO_SCREEN_NEXT_DELAY_MS
) {
    var isButtonReady by remember(stepKey) { mutableStateOf(false) }

    LaunchedEffect(stepKey) {
        isButtonReady = false
        delay(delayMillis)
        isButtonReady = true
    }

    val alpha by animateFloatAsState(
        targetValue = if (isButtonReady) 1f else 0f,
        animationSpec = tween(durationMillis = 350),
        label = "delayed_next_button_alpha"
    )

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .alpha(alpha)
    ) {
        PrimaryStoryButton(
            text = text,
            enabled = isButtonReady,
            onClick = onClick
        )
    }
}

@Composable
private fun CommitmentSummaryRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = ReFocusColors.textSecondary
        )
        Text(
            text = value,
            fontFamily = SoraFontFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = 15.sp,
            color = ReFocusColors.textPrimary
        )
    }
}

@Composable
private fun PrimaryStoryButton(
    text: String,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier
            .fillMaxWidth()
            .height(52.dp),
        shape = RoundedCornerShape(16.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = ReFocusColors.accent,
            contentColor = ReFocusColors.background
        )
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
