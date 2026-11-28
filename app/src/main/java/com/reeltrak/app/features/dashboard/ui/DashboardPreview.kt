package com.reeltrak.app.features.dashboard.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.reeltrak.app.core.ui.components.TicksTopBar
import com.reeltrak.app.core.ui.theme.GenesisTheme
import com.reeltrak.app.core.ui.theme.ReFocusBrandTheme
import com.reeltrak.app.core.ui.theme.TicksTheme
import com.reeltrak.app.domain.models.StrictModeDailyState
import com.reeltrak.app.domain.models.ThemeMode
import com.reeltrak.app.features.dashboard.ui.components.DailyLimitCard
import com.reeltrak.app.features.dashboard.ui.components.HeroProgressCard
import com.reeltrak.app.features.dashboard.ui.components.StrictModeCard
import com.reeltrak.app.features.dashboard.ui.components.TodaysStatusCard
import com.reeltrak.app.features.dashboard.viewmodel.DashboardViewModel.StreakStats

@Composable
fun DashboardPreviewContent(
    isDark: Boolean = false,
    currentReels: Int = 42,
    dailyIntent: Int = 150,
    currentStreak: Int = 14
) {
    val themeMode = if (isDark) ThemeMode.DARK else ThemeMode.LIGHT
    ReFocusBrandTheme(themeMode = themeMode) {
        val colors = TicksTheme.colors
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(colors.background)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Spacer(modifier = Modifier.height(68.dp))

                // 1. Hero Progress Anchor Card
                HeroProgressCard(
                    dailyIntentProvider = { dailyIntent },
                    currentReelsProvider = { currentReels },
                    streakStatsProvider = {
                        StreakStats(
                            currentStreak = currentStreak,
                            disciplineLevel = "Disciplined"
                        )
                    },
                    isEntitled = true,
                    onStreakClick = {}
                )

                // 2. Daily Limit Setting & Stepper Card
                DailyLimitCard(
                    isLimitEnabled = true,
                    currentLimit = dailyIntent,
                    isStrictModeActive = false,
                    isEntitled = true,
                    isLoading = false
                )

                // 3. Strict Mode Enforcement Card
                StrictModeCard(
                    dailyState = StrictModeDailyState.ACTIVE_INTERACTIVE,
                    isEntitled = true,
                    isDailyLimitEnabled = true,
                    isLoading = false
                )

                // 4. Cadence & Daily Status Summary Card
                TodaysStatusCard(
                    dailyIntentProvider = { dailyIntent },
                    currentReelsProvider = { currentReels },
                    streakStatsProvider = {
                        StreakStats(
                            currentStreak = currentStreak,
                            disciplineLevel = "Disciplined"
                        )
                    }
                )

                Spacer(modifier = Modifier.height(24.dp))
            }

            // Top Bar
            TicksTopBar(
                title = "Dashboard",
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp)
            )
        }
    }
}

@Preview(name = "Ticks Dashboard — Light Mode", showBackground = true, backgroundColor = 0xFFF8F9FA)
@Composable
fun DashboardPreviewLight() {
    DashboardPreviewContent(isDark = false)
}

@Preview(name = "Ticks Dashboard — Dark Mode", showBackground = true, backgroundColor = 0xFF121212)
@Composable
fun DashboardPreviewDark() {
    DashboardPreviewContent(isDark = true)
}

val DashboardLightComposable: @Composable () -> Unit = { DashboardPreviewLight() }
val DashboardDarkComposable: @Composable () -> Unit = { DashboardPreviewDark() }
