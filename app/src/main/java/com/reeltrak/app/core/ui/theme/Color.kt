package com.reeltrak.app.core.ui.theme

import androidx.compose.ui.graphics.Color

/**
 * Re:Focus Core Brand Color Primitives.
 *
 * Brand Palette (Spotify-inspired Direction):
 * - Primary Green: #1DB954
 * - Deep Black: #121212
 * - Pure White: #FFFFFF
 * - Secondary Grey: #B3B3B3
 * - Dark Surface: #181818
 * - Elevated Dark Surface: #242424
 *
 * Light Theme: Clean neutral off-white foundations with near-black typography and brand green accents.
 * Dark Theme: Deep black #121212 foundations with tiered dark surfaces, white typography, and purposeful green highlights.
 */

// --- Signature Brand Accent (Green #1DB954) ---
val ReFocusGreenPrimary = Color(0xFF1DB954)          // Primary Brand Green #1DB954
val ReFocusGreenPressed = Color(0xFF1AA34A)          // Tactile Pressed Green
val ReFocusGreenHover = Color(0xFF1ED760)            // Luminous Hover Green
val ReFocusGreenSoftLight = Color(0xFFE8F8EE)        // Soft Green Container (Light)
val ReFocusGreenSoftDark = Color(0xFF0F381E)         // Soft Green Container (Dark)
val ReFocusGreenDark = Color(0xFF147A38)             // Deep Green for light-mode text & contrast
val ReFocusGreenHighlight = Color(0xFF1ED760)        // Luminous Green for dark-mode text & edges
val ReFocusGreenGradientStart = Color(0xFF1ED760)    // Gradient top light
val ReFocusGreenGradientEnd = Color(0xFF1DB954)      // Gradient bottom shade

// Backward-compatible alias mappings for existing code
val ReFocusLimePrimary = ReFocusGreenPrimary
val ReFocusLimePressed = ReFocusGreenPressed
val ReFocusLimeHover = ReFocusGreenHover
val ReFocusLimeSoftLight = ReFocusGreenSoftLight
val ReFocusLimeSoftDark = ReFocusGreenSoftDark
val ReFocusLimeDark = ReFocusGreenDark
val ReFocusLimeHighlight = ReFocusGreenHighlight
val ReFocusLimeGradientStart = ReFocusGreenGradientStart
val ReFocusLimeGradientEnd = ReFocusGreenGradientEnd

// --- Light Theme Material Hierarchy ---
val ReFocusLightBackground = Color(0xFFF8F9FA)      // Clean neutral off-white background
val ReFocusLightSurface = Color(0xFFFFFFFF)         // Pure Surface
val ReFocusLightSurfaceElevated = Color(0xFFF1F3F5) // Elevated Surface
val ReFocusLightSurfaceFloating = Color(0xFFFFFFFF) // Floating Surface
val ReFocusLightSurfaceSoft = Color(0xFFE9ECEF)     // Soft Surface / Chip Background
val ReFocusLightSurfaceStrong = Color(0xFFDEE2E6)   // Strong Contrast Surface
val ReFocusLightSurfaceRecessed = Color(0xFFF1F3F5) // Recessed Sunken Surface
val ReFocusLightBorder = Color(0xFFE5E7EB)          // Primary Border / Divider
val ReFocusLightBorderSubtle = Color(0xFFF0F2F5)    // Subtle Hairline

val ReFocusLightTextPrimary = Color(0xFF121212)     // Near-Black Typography #121212
val ReFocusLightTextSecondary = Color(0xFF5E5E5E)   // Medium Slate Grey
val ReFocusLightTextMuted = Color(0xFF8C8C8C)       // Muted Caption Neutral
val ReFocusLightTextDisabled = Color(0xFFBBBBBB)    // Disabled Text

// --- Dark Theme Material Hierarchy (Spotify-inspired) ---
val ReFocusDarkBackground = Color(0xFF121212)       // Deep Black Background #121212
val ReFocusDarkSurface = Color(0xFF181818)          // Level 1: Dark Surface #181818
val ReFocusDarkSurfaceElevated = Color(0xFF242424)  // Level 2: Elevated Surface #242424
val ReFocusDarkSurfaceFloating = Color(0xFF2A2A2A)  // Level 3: Floating Dock/Modal Surface
val ReFocusDarkSurfaceStrong = Color(0xFF333333)    // Level 4: Strong Surface
val ReFocusDarkSurfaceSoft = Color(0xFF1E1E1E)      // Soft Neutral Surface / Chip
val ReFocusDarkSurfaceRecessed = Color(0xFF0D0D0D)  // Recessed Sunken Surface
val ReFocusDarkBorder = Color(0xFF2E2E2E)           // Primary Border
val ReFocusDarkBorderSubtle = Color(0xFF222222)     // Subtle Hairline

val ReFocusDarkTextPrimary = Color(0xFFFFFFFF)      // Pure White #FFFFFF
val ReFocusDarkTextSecondary = Color(0xFFB3B3B3)    // Secondary Grey #B3B3B3
val ReFocusDarkTextMuted = Color(0xFF727272)        // Muted Slate Neutral
val ReFocusDarkTextDisabled = Color(0xFF4D4D4D)     // Disabled Text

// --- Semantic Warning (Restrained Warm Ember / Terracotta) ---
// Communicates "attention / limit reached" — NOT an emergency error!
val ReFocusWarningLightAccent = Color(0xFFC86D3B)   // Muted terracotta/ember
val ReFocusWarningLightSoft = Color(0xFFFDF3EC)     // Warm ivory/peach-tinted container
val ReFocusWarningLightBorder = Color(0xFFF4D6C3)   // Soft terracotta border
val ReFocusWarningLightText = Color(0xFF78351B)     // Deep warm red-brown text

val ReFocusWarningDarkAccent = Color(0xFFDE8B6F)    // Restrained muted coral/terracotta
val ReFocusWarningDarkSoft = Color(0xFF261815)      // Dark warm ember-brown container
val ReFocusWarningDarkBorder = Color(0xFF452A23)    // Subtle ember border
val ReFocusWarningDarkText = Color(0xFFF5CEBF)      // Soft warm peach text

// --- Semantic Error / Destructive (Restrained Warm Rose-Crimson) ---
// Communicates true errors / destructive operations
val ReFocusErrorLightAccent = Color(0xFFC94D50)     // Restrained warm crimson rose
val ReFocusErrorLightSoft = Color(0xFFFDF0EE)       // Soft blush neutral container
val ReFocusErrorLightBorder = Color(0xFFF7D2CF)     // Soft crimson border
val ReFocusErrorLightText = Color(0xFF7A2426)       // Deep dark crimson text

val ReFocusErrorDarkAccent = Color(0xFFE06D70)      // Luminous restrained rose
val ReFocusErrorDarkSoft = Color(0xFF261416)        // Dark wine-tinted container
val ReFocusErrorDarkBorder = Color(0xFF481F24)      // Dark wine border
val ReFocusErrorDarkText = Color(0xFFF7CFD1)        // Soft pale rose text

// --- Semantic Success (Calm Sage / Forest Green) ---
val ReFocusSuccessLightAccent = Color(0xFF4E8C43)   // Calm forest green
val ReFocusSuccessLightSoft = Color(0xFFEBF4E8)     // Soft sage container
val ReFocusSuccessLightBorder = Color(0xFFD0E6CA)   // Soft sage border
val ReFocusSuccessLightText = Color(0xFF285721)     // Deep forest text

val ReFocusSuccessDarkAccent = Color(0xFF75C96B)    // Luminous balanced green
val ReFocusSuccessDarkSoft = Color(0xFF172616)      // Dark forest container
val ReFocusSuccessDarkBorder = Color(0xFF294427)    // Dark forest border
val ReFocusSuccessDarkText = Color(0xFFBDE8B6)      // Soft sage text

// --- Semantic Info (Restrained Slate Blue) ---
val ReFocusInfoLightAccent = Color(0xFF3D86A3)      // Restrained slate blue
val ReFocusInfoLightSoft = Color(0xFFEDF6FA)        // Soft slate container
val ReFocusInfoLightBorder = Color(0xFFCDE5F0)      // Soft slate border
val ReFocusInfoLightText = Color(0xFF1B4F63)        // Deep slate text

val ReFocusInfoDarkAccent = Color(0xFF65B8D8)       // Luminous slate blue
val ReFocusInfoDarkSoft = Color(0xFF14222B)         // Dark slate container
val ReFocusInfoDarkBorder = Color(0xFF213A4A)       // Dark slate border
val ReFocusInfoDarkText = Color(0xFFBFE0EE)         // Soft slate text

// --- Streaks / Gamification (Warm Flame) ---
val ReFocusFlameLight = Color(0xFFD96B27)           // Disciplined warm flame
val ReFocusFlameLightGlow = Color(0xFFFDF1E8)       // Soft amber-peach glow
val ReFocusFlameDark = Color(0xFFE0783E)            // Warm ember flame
val ReFocusFlameDarkGlow = Color(0xFF281A14)        // Dark ember glow

// --- Backward-Compatible Legacy Genesis Color Aliases ---
val GenesisPrimary = ReFocusLightTextPrimary
val GenesisPrimaryHover = Color(0xFF1F2328)
val GenesisSecondary = ReFocusLimePrimary
val GenesisNeutral = ReFocusLightTextMuted
val GenesisBackground = ReFocusLightBackground
val GenesisSurface = ReFocusLightSurface
val GenesisTextPrimary = ReFocusLightTextPrimary
val GenesisTextSecondary = ReFocusLightTextSecondary
val GenesisBorder = ReFocusLightBorder
val GenesisSuccess = ReFocusSuccessDarkAccent
val GenesisWarning = ReFocusWarningLightAccent
val GenesisError = ReFocusErrorLightAccent
