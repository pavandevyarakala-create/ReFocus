package com.reeltrak.app.features.settings

import android.content.Context
import androidx.datastore.preferences.core.edit
import com.reeltrak.app.data.repository.PreferencesRepositoryImpl
import com.reeltrak.app.data.repository.dataStore
import com.reeltrak.app.domain.models.CounterAppearance
import com.reeltrak.app.domain.models.ThemeMode
import com.reeltrak.app.services.CounterWaterEffectPolicy
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], manifest = Config.NONE)
class CounterAppearanceAndStrictModeTest {

    private lateinit var context: Context
    private lateinit var preferencesRepository: PreferencesRepositoryImpl

    @Before
    fun setUp() = runBlocking {
        context = RuntimeEnvironment.getApplication()
        context.dataStore.edit { it.clear() }
        preferencesRepository = PreferencesRepositoryImpl(context)
    }

    @Test
    fun counterAppearance_persistsWaterBubbleIndependently() = runBlocking {
        // Initial state
        preferencesRepository.setWaterBubbleEnabled(false)
        assertFalse(preferencesRepository.waterBubbleEnabled.first())

        // Select Water Bubble / Glass appearance
        preferencesRepository.setCounterAppearance(CounterAppearance.WATER_BUBBLE)
        val selectedAppearance = preferencesRepository.counterAppearance.first()

        // 1. Water Bubble appearance must persist as WATER_BUBBLE
        assertEquals(CounterAppearance.WATER_BUBBLE, selectedAppearance)

        // 2. Water bubble movement toggle must NOT automatically turn on
        assertFalse("Movement toggle must not turn on when selecting Water Bubble appearance", preferencesRepository.waterBubbleEnabled.first())
    }

    @Test
    fun counterAppearance_and_waterBubbleMovement_haveIndependentState() = runBlocking {
        // Step 1: Set Dark appearance and enable movement
        preferencesRepository.setCounterAppearance(CounterAppearance.DARK)
        preferencesRepository.setWaterBubbleEnabled(true)
        assertEquals(CounterAppearance.DARK, preferencesRepository.counterAppearance.first())
        assertTrue(preferencesRepository.waterBubbleEnabled.first())

        // Step 2: Switch appearance to Light -> movement toggle remains TRUE
        preferencesRepository.setCounterAppearance(CounterAppearance.LIGHT)
        assertEquals(CounterAppearance.LIGHT, preferencesRepository.counterAppearance.first())
        assertTrue("Movement toggle must remain true when switching to Light", preferencesRepository.waterBubbleEnabled.first())

        // Step 3: Switch appearance to Water Bubble -> movement toggle remains TRUE
        preferencesRepository.setCounterAppearance(CounterAppearance.WATER_BUBBLE)
        assertEquals(CounterAppearance.WATER_BUBBLE, preferencesRepository.counterAppearance.first())
        assertTrue("Movement toggle must remain true when switching to Water Bubble", preferencesRepository.waterBubbleEnabled.first())

        // Step 4: Toggle movement off -> appearance remains Water Bubble
        preferencesRepository.setWaterBubbleEnabled(false)
        assertFalse(preferencesRepository.waterBubbleEnabled.first())
        assertEquals(CounterAppearance.WATER_BUBBLE, preferencesRepository.counterAppearance.first())
    }

    @Test
    fun waterBubbleMovement_globalBehaviorAcrossAllAppearances() {
        // When enabled: all appearances animate water
        for (appearance in CounterAppearance.values()) {
            assertTrue("shouldRenderWaterSurface must be true for $appearance when movement is enabled",
                CounterWaterEffectPolicy.shouldRenderWaterSurface(true, appearance))
            assertTrue("shouldAnimateWater must be true for $appearance when movement is enabled",
                CounterWaterEffectPolicy.shouldAnimateWater(true, appearance))
        }

        // When disabled: only WATER_BUBBLE renders static water/glass surface; no appearance animates
        for (appearance in CounterAppearance.values()) {
            assertFalse("shouldAnimateWater must be false for $appearance when movement is disabled",
                CounterWaterEffectPolicy.shouldAnimateWater(false, appearance))
        }
        assertTrue(CounterWaterEffectPolicy.shouldRenderWaterSurface(false, CounterAppearance.WATER_BUBBLE))
        assertFalse(CounterWaterEffectPolicy.shouldRenderWaterSurface(false, CounterAppearance.LIGHT))
        assertFalse(CounterWaterEffectPolicy.shouldRenderWaterSurface(false, CounterAppearance.DARK))
    }

    @Test
    fun strictModeOnboarding_persistsSeenState() = runBlocking {
        // Initial state is false
        assertFalse(preferencesRepository.hasSeenStrictModeOnboarding.first())

        // Mark seen
        preferencesRepository.setHasSeenStrictModeOnboarding(true)
        assertTrue(preferencesRepository.hasSeenStrictModeOnboarding.first())
    }

    @Test
    fun freshInstall_bothDailyLimitAndStrictModeAutoDailyAreOffByDefault() = runBlocking {
        // Pristine fresh installation (no preferences set)
        assertFalse("Daily limit must be OFF by default on fresh install", preferencesRepository.isDailyLimitEnabled.first())
        assertFalse("Strict Mode auto-activation must be OFF by default on fresh install", preferencesRepository.isStrictModeAutoDailyEnabled.first())
    }

    @Test
    fun existingUser_withoutDailyLimit_preservesStrictModeAutoDaily() = runBlocking {
        // An existing user with onboarding history but who NEVER configured a daily limit (e.g. limit is 0 / -1)
        preferencesRepository.setFirstRunDate(1700000000000L)
        preferencesRepository.setHasCompletedOnboarding(true)

        // Verify Daily Limit is OFF because none was configured
        assertFalse("Daily limit should remain unenabled when no limit was configured", preferencesRepository.isDailyLimitEnabled.first())

        // Strict Mode auto-activation must be preserved as TRUE for existing user
        assertTrue("Existing user must NOT lose Strict Mode auto-daily activation preference even without a Daily Limit",
            preferencesRepository.isStrictModeAutoDailyEnabled.first())
    }

    @Test
    fun strictModeAutoDaily_and_dailyLimit_areCompletelyIndependent() = runBlocking {
        // 1. User enables Strict Mode auto-activation without configuring a Daily Limit
        preferencesRepository.setStrictModeAutoDailyEnabled(true)
        assertTrue("Strict Mode auto-activation must be enabled", preferencesRepository.isStrictModeAutoDailyEnabled.first())
        assertFalse("Daily Limit must remain disabled when only Strict Mode auto-activation was toggled", preferencesRepository.isDailyLimitEnabled.first())

        // 2. User subsequently enables Daily Limit
        preferencesRepository.setDailyLimitEnabled(true)
        assertTrue("Daily Limit should now be enabled", preferencesRepository.isDailyLimitEnabled.first())
        assertTrue("Strict Mode auto-activation should still remain enabled", preferencesRepository.isStrictModeAutoDailyEnabled.first())

        // 3. User disables Daily Limit
        preferencesRepository.setDailyLimitEnabled(false)
        assertFalse("Daily Limit is now disabled", preferencesRepository.isDailyLimitEnabled.first())
        assertTrue("Strict Mode auto-activation must remain intact after disabling Daily Limit", preferencesRepository.isStrictModeAutoDailyEnabled.first())

        // 4. User disables Strict Mode auto-activation
        preferencesRepository.setStrictModeAutoDailyEnabled(false)
        assertFalse("Strict Mode auto-activation is now disabled", preferencesRepository.isStrictModeAutoDailyEnabled.first())
        assertFalse("Daily Limit remains unaffected", preferencesRepository.isDailyLimitEnabled.first())
    }

    @Test
    fun explicitStrictModeAutoDaily_false_isPreservedEvenForExistingUserWithLimit() = runBlocking {
        // User has existing history and a configured limit > 0
        preferencesRepository.setFirstRunDate(1700000000000L)
        preferencesRepository.setDefaultDailyLimit(100)
        preferencesRepository.setDailyLimitEnabled(true)

        // But user explicitly turned OFF Strict Mode auto-daily activation
        preferencesRepository.setStrictModeAutoDailyEnabled(false)

        assertFalse("Explicitly disabled auto-daily preference must NOT be overwritten by existing-user fallback",
            preferencesRepository.isStrictModeAutoDailyEnabled.first())
        assertTrue("Daily Limit should remain enabled", preferencesRepository.isDailyLimitEnabled.first())
    }

    @Test
    fun existingUserDetection_doesNotInferFromDailyLimitAlone() = runBlocking {
        // Verify that having no daily limit configured does not prevent existing-user status
        // when other lifecycle signals (like tour completion or strict mode lock) exist
        preferencesRepository.setHasCompletedTour(true)
        assertTrue("Tour completion certifies existing install, preserving auto-strict",
            preferencesRepository.isStrictModeAutoDailyEnabled.first())
        assertFalse("Daily limit must not be enabled without a limit",
            preferencesRepository.isDailyLimitEnabled.first())
    }
}
