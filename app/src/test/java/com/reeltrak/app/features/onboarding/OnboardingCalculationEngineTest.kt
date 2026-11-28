package com.reeltrak.app.features.onboarding

import com.reeltrak.app.features.onboarding.model.ScrollingProjection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OnboardingCalculationEngineTest {

    @Test
    fun testTwoHoursDaily_matchesSpecificationExactly() {
        // Daily: 2 hours (120 minutes)
        // Weekly: 14 hours
        // Monthly: 60 hours
        // Yearly: 730 hours
        // Equivalent full days: 30.4 days
        // 5-Year: 3,650 hours
        val projection = ScrollingProjection.calculate(120)

        assertEquals(120, projection.dailyMinutes)
        assertEquals(14.0, projection.weeklyHours, 0.001)
        assertEquals(60.0, projection.monthlyHours, 0.001)
        assertEquals(730.0, projection.yearlyHours, 0.001)
        assertEquals(30.4, projection.equivalentFullDays, 0.05)
        assertEquals(3650.0, projection.fiveYearHours, 0.001)

        assertEquals("2 hours", projection.formattedDaily)
        assertEquals("14", projection.formattedWeeklyHours)
        assertEquals("60", projection.formattedMonthlyHours)
        assertEquals("730", projection.formattedYearlyHours)
        assertEquals("30.4", projection.formattedEquivalentDays)
        assertEquals("3,650", projection.formattedFiveYearHours)
    }

    @Test
    fun testUnderThirtyMinutes_twentyMinutes() {
        val projection = ScrollingProjection.calculate(20)

        // 20 mins daily = 0.333 hrs
        // Weekly: 20 * 7 / 60 = 2.333 hrs
        // Yearly: 20 * 365 / 60 = 121.67 hrs
        // Equivalent full days: 121.67 / 24 = 5.07 days (~5.1 days)
        assertEquals(20, projection.dailyMinutes)
        assertEquals("20 mins", projection.formattedDaily)
        assertTrue(projection.weeklyHours > 2.3 && projection.weeklyHours < 2.4)
        assertTrue(projection.yearlyHours > 121.0 && projection.yearlyHours < 122.0)
        assertEquals("5.1", projection.formattedEquivalentDays)
    }

    @Test
    fun testThirtyToSixtyMinutes_fortyFiveMinutes() {
        val projection = ScrollingProjection.calculate(45)

        // 45 mins daily = 0.75 hrs
        // Weekly: 45 * 7 / 60 = 5.25 hrs
        // Monthly: 45 * 30 / 60 = 22.5 hrs
        // Yearly: 45 * 365 / 60 = 273.75 hrs
        // Equivalent full days: 273.75 / 24 = 11.4 days
        assertEquals(45, projection.dailyMinutes)
        assertEquals("45 mins", projection.formattedDaily)
        assertEquals(5.25, projection.weeklyHours, 0.001)
        assertEquals(22.5, projection.monthlyHours, 0.001)
        assertEquals(273.75, projection.yearlyHours, 0.001)
        assertEquals("11.4", projection.formattedEquivalentDays)
        assertEquals("1,368", projection.formattedFiveYearHours)
    }

    @Test
    fun testOneToTwoHours_ninetyMinutes() {
        val projection = ScrollingProjection.calculate(90)

        // 90 mins daily = 1.5 hrs
        // Weekly: 1.5 * 7 = 10.5 hrs
        // Monthly: 1.5 * 30 = 45 hrs
        // Yearly: 1.5 * 365 = 547.5 hrs
        // Equivalent full days: 547.5 / 24 = 22.8 days
        assertEquals(90, projection.dailyMinutes)
        assertEquals("1h 30m", projection.formattedDaily)
        assertEquals(10.5, projection.weeklyHours, 0.001)
        assertEquals(45.0, projection.monthlyHours, 0.001)
        assertEquals(547.5, projection.yearlyHours, 0.001)
        assertEquals("22.8", projection.formattedEquivalentDays)
        assertEquals("2,737", projection.formattedFiveYearHours)
    }

    @Test
    fun testThreePlusHours_twoHundredTenMinutes() {
        val projection = ScrollingProjection.calculate(210)

        // 210 mins daily = 3.5 hrs
        // Weekly: 3.5 * 7 = 24.5 hrs
        // Monthly: 3.5 * 30 = 105 hrs
        // Yearly: 3.5 * 365 = 1277.5 hrs
        // Equivalent full days: 1277.5 / 24 = 53.2 days
        assertEquals(210, projection.dailyMinutes)
        assertEquals("3h 30m", projection.formattedDaily)
        assertEquals(24.5, projection.weeklyHours, 0.001)
        assertEquals(105.0, projection.monthlyHours, 0.001)
        assertEquals(1277.5, projection.yearlyHours, 0.001)
        assertEquals("53.2", projection.formattedEquivalentDays)
        assertEquals("6,387", projection.formattedFiveYearHours)
    }

    @Test
    fun testCustomDuration_coercesMinimum() {
        val projection = ScrollingProjection.calculate(1)
        assertEquals(5, projection.dailyMinutes)
        assertEquals("5 mins", projection.formattedDaily)
    }
}
