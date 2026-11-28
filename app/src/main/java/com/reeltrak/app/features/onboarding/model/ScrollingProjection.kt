package com.reeltrak.app.features.onboarding.model

import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Locale

/**
 * Deterministic local calculation engine for estimated scrolling time projections.
 *
 * All formulas run 100% offline and use standard calendar multipliers:
 * - Weekly: dailyMinutes * 7 / 60
 * - Monthly: dailyMinutes * 30 / 60
 * - Yearly: dailyMinutes * 365 / 60
 * - Equivalent full 24-hour days: yearlyHours / 24
 * - 5-Year Horizon: yearlyHours * 5
 */
data class ScrollingProjection(
    val dailyMinutes: Int,
    val weeklyHours: Double,
    val monthlyHours: Double,
    val yearlyHours: Double,
    val equivalentFullDays: Double,
    val fiveYearHours: Double
) {
    val formattedDaily: String
        get() = formatMinutes(dailyMinutes)

    val formattedWeeklyHours: String
        get() = formatHours(weeklyHours)

    val formattedMonthlyHours: String
        get() = formatHours(monthlyHours)

    val formattedYearlyHours: String
        get() = formatWholeNumber(yearlyHours.toInt())

    val formattedEquivalentDays: String
        get() {
            val symbols = DecimalFormatSymbols(Locale.US)
            val df = DecimalFormat("#,##0.0", symbols)
            return df.format(equivalentFullDays)
        }

    val formattedFiveYearHours: String
        get() = formatWholeNumber(fiveYearHours.toInt())

    /**
     * Converts calculated annual full days into a natural, relatable human expression.
     * e.g.
     * - 5.1 days -> "Almost 1 whole week"
     * - 7 days -> "1 whole week"
     * - 11.4 days -> "Nearly 2 whole weeks"
     * - 14 days -> "2 whole weeks"
     * - 22.8 days -> "Over 3 whole weeks"
     * - 30.4 days -> "1 whole month"
     * - 53.2 days -> "Nearly 2 whole months"
     * - 90 days -> "3 whole months"
     */
    val humanRelatableYearlyImpact: String
        get() {
            val days = equivalentFullDays
            return when {
                days < 6.0 -> "Almost 1 whole week"
                days in 6.0..8.5 -> "1 whole week"
                days in 8.6..12.5 -> "Nearly 2 whole weeks"
                days in 12.6..16.5 -> "2 whole weeks"
                days in 16.6..20.5 -> "Nearly 3 whole weeks"
                days in 20.6..25.5 -> "Over 3 whole weeks"
                days in 25.6..35.5 -> "1 whole month"
                days in 35.6..45.5 -> "About 1.5 months"
                days in 45.6..65.5 -> "Nearly 2 whole months"
                days in 65.6..95.5 -> "Over 2 whole months"
                days in 95.6..125.5 -> "3 whole months"
                days in 125.6..185.5 -> "About half a year"
                else -> "${formatEquivalentDays(days)} days"
            }
        }

    companion object {
        fun formatEquivalentDays(days: Double): String {
            val symbols = DecimalFormatSymbols(Locale.US)
            val df = DecimalFormat("#,##0.0", symbols)
            return df.format(days)
        }
        fun calculate(dailyMinutes: Int): ScrollingProjection {
            val boundedMinutes = dailyMinutes.coerceAtLeast(5)
            val dailyHours = boundedMinutes / 60.0
            val weeklyHours = (boundedMinutes * 7.0) / 60.0
            val monthlyHours = (boundedMinutes * 30.0) / 60.0
            val yearlyHours = (boundedMinutes * 365.0) / 60.0
            val equivalentFullDays = yearlyHours / 24.0
            val fiveYearHours = yearlyHours * 5.0

            return ScrollingProjection(
                dailyMinutes = boundedMinutes,
                weeklyHours = weeklyHours,
                monthlyHours = monthlyHours,
                yearlyHours = yearlyHours,
                equivalentFullDays = equivalentFullDays,
                fiveYearHours = fiveYearHours
            )
        }

        fun formatMinutes(minutes: Int): String {
            return if (minutes < 60) {
                "$minutes mins"
            } else {
                val hrs = minutes / 60
                val remainingMins = minutes % 60
                if (remainingMins == 0) {
                    if (hrs == 1) "1 hour" else "$hrs hours"
                } else {
                    "${hrs}h ${remainingMins}m"
                }
            }
        }

        fun formatHours(hours: Double): String {
            val symbols = DecimalFormatSymbols(Locale.US)
            return if (hours % 1.0 == 0.0) {
                val df = DecimalFormat("#,##0", symbols)
                df.format(hours)
            } else {
                val df = DecimalFormat("#,##0.0", symbols)
                df.format(hours)
            }
        }

        fun formatWholeNumber(value: Int): String {
            val symbols = DecimalFormatSymbols(Locale.US)
            val df = DecimalFormat("#,##0", symbols)
            return df.format(value)
        }
    }
}
