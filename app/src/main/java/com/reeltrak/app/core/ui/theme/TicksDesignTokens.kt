package com.reeltrak.app.core.ui.theme

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp

/**
 * Ticks Design System — Core Tokens & Specifications.
 *
 * Brand Identity: "Make every tick count."
 * Aesthetic Pillars:
 * - Minimal, quiet luxury, editorial clarity.
 * - Restrained precision with subtle tick marks and tabular numbers.
 * - Zero decorative clutter; maximum legibility and calm ergonomics.
 * - Strict preservation of existing authoritative color tokens (100% theme parity).
 */
object TicksTheme {

    /**
     * Authoritative color palette derived directly from the application's
     * existing theme configuration. Fully supports Light, Dark, and System modes.
     */
    val colors: ReFocusColorPalette
        @Composable
        @ReadOnlyComposable
        get() = ReFocusTheme.colors

    /**
     * Precision typography system designed for Ticks.
     * Incorporates tabular figures (`tnum`) for numerical displays to prevent layout jitter.
     */
    object Typography {
        // Tabular Figures for numerical counters, meters, and clocks
        val NumberHero = TextStyle(
            fontFamily = SoraFontFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = 44.sp,
            lineHeight = 48.sp,
            letterSpacing = (-0.02).em,
            fontFeatureSettings = "tnum"
        )

        val NumberLarge = TextStyle(
            fontFamily = SoraFontFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = 36.sp,
            lineHeight = 40.sp,
            letterSpacing = (-0.02).em,
            fontFeatureSettings = "tnum"
        )

        val NumberMedium = TextStyle(
            fontFamily = SoraFontFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = 26.sp,
            lineHeight = 30.sp,
            letterSpacing = (-0.01).em,
            fontFeatureSettings = "tnum"
        )

        val NumberSmall = TextStyle(
            fontFamily = SoraFontFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = 20.sp,
            lineHeight = 24.sp,
            fontFeatureSettings = "tnum"
        )

        val NumberDenominator = TextStyle(
            fontFamily = SoraFontFamily,
            fontWeight = FontWeight.Medium,
            fontSize = 17.sp,
            lineHeight = 22.sp,
            fontFeatureSettings = "tnum"
        )

        // Editorial Titles & Headings
        val ScreenTitle = TextStyle(
            fontFamily = SoraFontFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = 24.sp,
            lineHeight = 30.sp,
            letterSpacing = (-0.02).sp
        )

        val Headline = TextStyle(
            fontFamily = SoraFontFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = 19.sp,
            lineHeight = 25.sp,
            letterSpacing = (-0.01).sp
        )

        val CardTitle = TextStyle(
            fontFamily = SoraFontFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = 16.sp,
            lineHeight = 22.sp,
            letterSpacing = 0.sp
        )

        val SectionHeader = TextStyle(
            fontFamily = SoraFontFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = 12.sp,
            lineHeight = 16.sp,
            letterSpacing = 1.2.sp
        )

        val EyebrowTag = TextStyle(
            fontFamily = SoraFontFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = 11.sp,
            lineHeight = 14.sp,
            letterSpacing = 1.4.sp
        )

        // Body, Descriptions & Metadata
        val BodyLarge = TextStyle(
            fontFamily = SoraFontFamily,
            fontWeight = FontWeight.Normal,
            fontSize = 15.sp,
            lineHeight = 22.sp,
            letterSpacing = 0.sp
        )

        val BodyMedium = TextStyle(
            fontFamily = SoraFontFamily,
            fontWeight = FontWeight.Normal,
            fontSize = 14.sp,
            lineHeight = 20.sp,
            letterSpacing = 0.sp
        )

        val BodySmall = TextStyle(
            fontFamily = SoraFontFamily,
            fontWeight = FontWeight.Normal,
            fontSize = 12.5.sp,
            lineHeight = 17.sp,
            letterSpacing = 0.1.sp
        )

        val Caption = TextStyle(
            fontFamily = SoraFontFamily,
            fontWeight = FontWeight.Normal,
            fontSize = 11.sp,
            lineHeight = 15.sp,
            letterSpacing = 0.2.sp
        )

        val Button = TextStyle(
            fontFamily = SoraFontFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = 14.sp,
            letterSpacing = 0.4.sp
        )

        val ButtonCompact = TextStyle(
            fontFamily = SoraFontFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = 12.sp,
            letterSpacing = 0.6.sp
        )
    }

    /**
     * Consistent spatial and geometric dimension system.
     */
    object Dimens {
        // Corner Radii
        val RadiusXs = 6.dp
        val RadiusSm = 10.dp
        val RadiusMd = 16.dp
        val RadiusCard = 20.dp
        val RadiusHero = 24.dp
        val RadiusPill = 999.dp

        // Shapes
        val ShapeXs = RoundedCornerShape(RadiusXs)
        val ShapeSm = RoundedCornerShape(RadiusSm)
        val ShapeMd = RoundedCornerShape(RadiusMd)
        val ShapeCard = RoundedCornerShape(RadiusCard)
        val ShapeHero = RoundedCornerShape(RadiusHero)
        val ShapePill = RoundedCornerShape(RadiusPill)

        // Paddings & Layout Offsets
        val ScreenHorizontalPadding: Dp = 18.dp
        val CardPadding: Dp = 20.dp
        val CardPaddingCompact: Dp = 14.dp
        val SectionSpacing: Dp = 18.dp
        val ElementSpacing: Dp = 12.dp
        val MicroSpacing: Dp = 6.dp

        // Hairlines & Tick Dimensions
        val HairlineWidth: Dp = 1.dp
        val DividerWidth: Dp = 0.5.dp
        val TickMarkWidth: Dp = 1.5.dp
        val TickMarkHeight: Dp = 6.dp

        // Floating Top Bar Specs
        val TopBarHeight: Dp = 52.dp
        val TopBarRadius: Dp = 18.dp
        val TopBarShape = RoundedCornerShape(TopBarRadius)
        val TopBarTopMargin: Dp = 8.dp
        val TopBarHorizontalMargin: Dp = 16.dp
        val TopBarContentTopOffset: Dp = 72.dp
        val ScreenBottomContentPadding: Dp = 24.dp

        // Elevation Specs
        val ElevationFlat: Dp = 0.dp
        val ElevationLow: Dp = 2.dp
        val ElevationMedium: Dp = 4.dp
        val ElevationFloating: Dp = 8.dp
        val ElevationDock: Dp = 16.dp

        val Hairline: BorderStroke
            @Composable
            @ReadOnlyComposable
            get() = BorderStroke(HairlineWidth, colors.border)

        val HairlineSubtle: BorderStroke
            @Composable
            @ReadOnlyComposable
            get() = BorderStroke(HairlineWidth, colors.borderSubtle)
    }

    /**
     * Calibrated motion easing curves and spring physics.
     * Avoids excessive bounce, prioritizing intentional, responsive horological feel.
     */
    object Motion {
        // Durations in milliseconds
        const val DurationInstant = 120
        const val DurationFast = 220
        const val DurationMedium = 350
        const val DurationGentle = 500
        const val DurationNarrative = 750

        // Easing curves
        val EaseOut = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1.0f)
        val EaseIn = CubicBezierEasing(0.3f, 0.0f, 0.8f, 0.15f)
        val EaseInOut = FastOutSlowInEasing
        val SteadyCadence = LinearOutSlowInEasing

        // Precise tactile spring specs
        val SpringTactilePress = spring<Float>(
            stiffness = Spring.StiffnessMedium,
            dampingRatio = Spring.DampingRatioNoBouncy
        )

        val SpringSmoothSlide = spring<Float>(
            stiffness = Spring.StiffnessLow,
            dampingRatio = Spring.DampingRatioNoBouncy
        )
    }
}
