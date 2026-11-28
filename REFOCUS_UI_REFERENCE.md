# Re:Focus Android Application — Production UI Audit & Specification Reference
> **Purpose**: Authoritative, read-only UI reference manual for creating professional product advertisements and motion graphics in **Givemotion**.  
> **Source Codebase Verification**: 100% verified against original production Kotlin/Jetpack Compose source files. Zero assumptions, zero invented statistics.

---

## 1. Executive Summary & Brand Identity

### Brand Essence
- **Application Name**: Re:Focus (display package: `com.reeltrak.app`, brand author: `by FOCRAMEX`)
- **Brand Philosophy**: *"Intentional Digital Discipline"* — Reclaim attention and focus from short-form video algorithms (Instagram Reels & YouTube Shorts).
- **Core Design Language**: Hardware-inspired physical precision meets high-end editorial product aesthetics.
  - Neutral ivory canvas (Light) and deep near-black charcoal (Dark).
  - Signature Muted Lime (`#B8D94E`) accent representing clarity, active focus, and digital restraint.
  - Restrained warm ember / terracotta warnings (not alarming red errors) for limit thresholds.
  - 3D physical specular highlight bevels, recessed socket surfaces, and ambient radial glow backdrops.
  - Global geometric typography powered strictly by the **Sora** typeface family.

---

## 2. Global Design System & Theme Audit

### 2.1 File Locations
- **Colors**: `app/src/main/java/com/reeltrak/app/core/ui/theme/Color.kt`
- **Design Tokens & Theme Provider**: `app/src/main/java/com/reeltrak/app/core/ui/theme/ReFocusDesignTokens.kt`
- **Material Theme & Window Insets**: `app/src/main/java/com/reeltrak/app/core/ui/theme/Theme.kt`
- **Typography & Font Family**: `app/src/main/java/com/reeltrak/app/core/ui/theme/Type.kt`
- **Reusable Controls**: `app/src/main/java/com/reeltrak/app/core/ui/theme/ReFocusControls.kt`
- **Floating Nav Dock**: `app/src/main/java/com/reeltrak/app/core/ui/theme/ReFocusFloatingNavDock.kt`
- **Top Bar**: `app/src/main/java/com/reeltrak/app/core/ui/components/ReFocusTopBar.kt`

---

### 2.2 Color Palette Specifications

#### Brand Accent System (Lime)
| Token Name | Hex Code | Compose Color | Role / Usage |
| :--- | :--- | :--- | :--- |
| `ReFocusLimePrimary` | `#B8D94E` | `Color(0xFFB8D94E)` | Primary brand accent; active indicators, progress bars, active buttons |
| `ReFocusLimePressed` | `#A2C23B` | `Color(0xFFA2C23B)` | Tactile pressed button state |
| `ReFocusLimeHover` | `#9FBD39` | `Color(0xFF9FBD39)` | Hover / dark lime state |
| `ReFocusLimeSoftLight` | `#EEF3D8` | `Color(0xFFEEF3D8)` | Soft container / chip background in Light Mode |
| `ReFocusLimeSoftDark` | `#283116` | `Color(0xFF283116)` | Soft container in Dark Mode |
| `ReFocusLimeDark` | `#607615` | `Color(0xFF607615)` | High-contrast text & borders on light surfaces |
| `ReFocusLimeHighlight` | `#C2E057` | `Color(0xFFC2E057)` | Luminous top edge highlights in Dark Mode |
| `ReFocusLimeGradientStart` | `#C2E057` | `Color(0xFFC2E057)` | Top gradient light |
| `ReFocusLimeGradientEnd` | `#B0D244` | `Color(0xFFB0D244)` | Bottom gradient shade |

#### Light Mode Neutral Foundations
| Token Name | Hex Code | Compose Color | Role / Usage |
| :--- | :--- | :--- | :--- |
| `ReFocusLightBackground` | `#F7F6F0` | `Color(0xFFF7F6F0)` | Level 0 App Canvas (Warm Ivory) |
| `ReFocusLightSurface` | `#FFFFFF` | `Color(0xFFFFFFFF)` | Level 1 Primary Surface / Main Cards |
| `ReFocusLightSurfaceElevated` | `#FCFBF7` | `Color(0xFFFCFBF7)` | Level 2 Elevated Surface / Inset cards |
| `ReFocusLightSurfaceFloating` | `#FFFFFF` | `Color(0xFFFFFFFF)` | Level 3 Floating Surface |
| `ReFocusLightSurfaceSoft` | `#EFEEE7` | `Color(0xFFEFEEE7)` | Chip background / soft socket surface |
| `ReFocusLightSurfaceStrong` | `#E6E4DA` | `Color(0xFFE6E4DA)` | Level 4 Strong contrast surface |
| `ReFocusLightSurfaceRecessed` | `#ECEAE2` | `Color(0xFFECEAE2)` | Sunken sockets, inputs, icon frames |
| `ReFocusLightBorder` | `#E1DFD6` | `Color(0xFFE1DFD6)` | Primary hairline border (1dp) |
| `ReFocusLightBorderSubtle` | `#ECEAE2` | `Color(0xFFECEAE2)` | Subtle internal dividers (0.5dp) |
| `ReFocusLightTextPrimary` | `#151619` | `Color(0xFF151619)` | High-emphasis rich deep charcoal |
| `ReFocusLightTextSecondary` | `#666A6A` | `Color(0xFF666A6A)` | Medium-emphasis slate charcoal |
| `ReFocusLightTextMuted` | `#929590` | `Color(0xFF929590)` | Captions, metadata, inactive labels |
| `ReFocusLightTextDisabled` | `#B5B7B2` | `Color(0xFFB5B7B2)` | Disabled element text |

#### Dark Mode Neutral Foundations
| Token Name | Hex Code | Compose Color | Role / Usage |
| :--- | :--- | :--- | :--- |
| `ReFocusDarkBackground` | `#090A0C` | `Color(0xFF090A0C)` | Level 0 App Canvas (Deep Near-Black) |
| `ReFocusDarkSurface` | `#111316` | `Color(0xFF111316)` | Level 1 Primary Surface / Cards |
| `ReFocusDarkSurfaceElevated` | `#181B1F` | `Color(0xFF181B1F)` | Level 2 Elevated nested surfaces |
| `ReFocusDarkSurfaceFloating` | `#1F2328` | `Color(0xFF1F2328)` | Level 3 Floating dock & floating counter |
| `ReFocusDarkSurfaceStrong` | `#252A30` | `Color(0xFF252A30)` | Level 4 Contrast container |
| `ReFocusDarkSurfaceSoft` | `#15181D` | `Color(0xFF15181D)` | Soft neutral chip container |
| `ReFocusDarkSurfaceRecessed` | `#0D0F11` | `Color(0xFF0D0F11)` | Sunken socket & track inputs |
| `ReFocusDarkBorder` | `#2B3037` | `Color(0xFF2B3037)` | Primary dark hairline border (1dp) |
| `ReFocusDarkBorderSubtle` | `#1F2329` | `Color(0xFF1F2329)` | Subtle internal separators |
| `ReFocusDarkTextPrimary` | `#F5F4EE` | `Color(0xFFF5F4EE)` | Warm ivory-white headline text |
| `ReFocusDarkTextSecondary` | `#A8AAA9` | `Color(0xFFA8AAA9)` | Neutral silver secondary text |
| `ReFocusDarkTextMuted` | `#73777A` | `Color(0xFF73777A)` | Muted slate caption text |
| `ReFocusDarkTextDisabled` | `#4A4E53` | `Color(0xFF4A4E53)` | Disabled state text |

#### Semantic Status Colors
| Semantic State | Light Accent | Light Soft Container | Dark Accent | Dark Soft Container |
| :--- | :--- | :--- | :--- | :--- |
| **Warning / Limit** | `#C86D3B` (Terracotta) | `#FDF3EC` (Warm Peach) | `#DE8B6F` (Coral Ember) | `#261815` (Dark Ember) |
| **Error / Destructive** | `#C94D50` (Crimson Rose) | `#FDF0EE` (Blush) | `#E06D70` (Rose) | `#261416` (Wine) |
| **Success / Within Limit** | `#4E8C43` (Forest Green) | `#EBF4E8` (Soft Sage) | `#75C96B` (Luminous Sage) | `#172616` (Dark Forest) |
| **Info** | `#3D86A3` (Slate Blue) | `#EDF6FA` (Soft Slate) | `#65B8D8` (Luminous Slate) | `#14222B` (Dark Slate) |
| **Streak Flame** | `#D96B27` (Warm Flame) | `#FDF1E8` (Amber Glow) | `#E0783E` (Ember Flame) | `#281A14` (Dark Ember) |

#### Depth, Shadows & Specular Bevels
- `shadowAmbient`: Light `Color(0x12151619)`, Dark `Color(0x66000000)`
- `shadowSpot`: Light `Color(0x18151619)`, Dark `Color(0x66000000)`
- `shadowAccent`: Light `Color(0x30B8D94E)`, Dark `Color(0x2EB8D94E)`
- `specularHighlight`: Light `Color(0x80FFFFFF)`, Dark `Color(0x22FFFFFF)`
- `glowLime`: Light `Color(0x1EB8D94E)`, Dark `Color(0x2EB8D94E)`
- `scrim`: Light `Color(0x66000000)`, Dark `Color(0xB3000000)`

---

### 2.3 Typography System (`Type.kt`)
The app uses Google's geometric **Sora** typeface family across all screens:
- Fonts loaded: `sora_regular.ttf` (400), `sora_medium.ttf` (500), `sora_semibold.ttf` (600), `sora_bold.ttf` (700).

| Style Name | Font Size | Line Height | Weight | Letter Spacing | Applied To |
| :--- | :--- | :--- | :--- | :--- | :--- |
| `displayLarge` | 40 sp | 46 sp | SemiBold (600) | -0.02 em | Main Counter Big Metric (Dashboard Hero: 38sp/42lh) |
| `displayMedium` | 32 sp | 38 sp | SemiBold (600) | -0.02 em | Editorial Metrics |
| `displaySmall` | 28 sp | 34 sp | SemiBold (600) | -0.01 em | Editorial Screen Sub-headers |
| `headlineLarge` | 24 sp | 30 sp | SemiBold (600) | -0.01 em | Paywall Title, Splash Wordmark |
| `headlineMedium` | 20 sp | 26 sp | SemiBold (600) | 0 sp | Streak counts, Achievement modal titles |
| `headlineSmall` | 18 sp | 24 sp | SemiBold (600) | 0 sp | Section card titles |
| `titleLarge` | 17 sp | 22 sp | SemiBold (600) | 0 sp | Dialog titles, Card titles |
| `titleMedium` | 15 sp | 20 sp | Medium (500) | 0 sp | Card headers, Setting titles |
| `titleSmall` | 14 sp | 18 sp | Medium (500) | 0 sp | Secondary card headers |
| `bodyLarge` | 15 sp | 22 sp | Normal (400) | 0 sp | Long-form reading, explanations |
| `bodyMedium` | 13.5 sp | 19 sp | Normal (400) | 0 sp | Primary card subtitles, list labels |
| `bodySmall` | 12 sp | 16 sp | Normal (400) | 0 sp | Captions, card micro-copy |
| `labelLarge` | 13.5 sp | 18 sp | SemiBold (600) | 0.01 em | Interactive button text |
| `labelMedium` | 12 sp | 16 sp | Medium (500) | 0.01 em | Chip tags, metadata |
| `labelSmall` | 10.5 sp | 14 sp | Medium (500) | 0.02 em | Micro tags, uppercase subheaders |
| `BrandTag` | 11 sp | — | SemiBold (600) | 1.2 sp | Monospace brand labels (`RE:FOCUS`) |
| `TopBarPageTitle`| 15 sp | — | SemiBold (600) | -0.2 sp | Persistent Top Bar page name |
| `TopBarBrandName`| 14 sp | — | Medium (500) | 0.2 sp | Persistent Top Bar right label |

---

### 2.4 Dimension & Shape Tokens (`ReFocusDesignTokens.kt`)
- `RadiusXs`: `6.dp` (Small tags, Lock badges)
- `RadiusSm`: `12.dp` (Surface chips, Icon sockets)
- `RadiusMd`: `18.dp` (Medium cards)
- `RadiusLg`: `24.dp` (Primary feature cards, Dialogs)
- `RadiusPill`: `999.dp` (Floating CTAs, Navigation dock, Segmented bars)
- `TopBarHeight`: `50.dp`
- `TopBarRadius`: `16.dp`
- `TopBarHorizontalMargin`: `16.dp`
- `TopBarTopMargin`: `8.dp`
- `TopBarContentTopOffset`: `70.dp` (Ensures scrollable content never collides with floating top bar)
- `ScreenBottomContentPadding`: `16.dp`
- `HairlineWidth`: `1.dp`
- `DividerWidth`: `0.5.dp`
- `BrandDotSize`: `6.dp` (or `5.dp` in Top Bar) with `1.5.dp` corner radius.

---

### 2.5 Reusable Core Components

#### 1. `ReFocusTopBar`
- **Structure**: Floating persistent pill surface pinned to `Alignment.TopCenter`.
- **Dimensions**: `height = 50.dp`, `shape = RoundedCornerShape(16.dp)`, `padding = 18.dp` horizontal.
- **Left Content**: Page title (e.g., `"Dashboard"`, `"Analytics"`, `"Calendar"`, `"Settings"`) in `TopBarPageTitle` (15sp SemiBold).
- **Right Content**: `5.dp` square dot (`ReFocusColors.accent` `#B8D94E`, 1dp radius) + `"Re:Focus"` in `TopBarBrandName` (14sp Medium).

#### 2. `ReFocusFloatingNavDock`
- **Structure**: Layered floating capsule dock anchored to bottom navigation bars.
- **Dimensions**: `max-width = 480.dp`, `height = 66.dp`, `shape = RoundedCornerShape(999.dp)`.
- **Depth Stack**:
  1. Ambient diffuse shadow (`elevation = 16.dp`)
  2. Tight contact shadow (`elevation = 4.dp`)
  3. Material background gradient (`#1F2328` -> `#111316` Dark, `#FFFFFF` -> `#F7F6F0` Light)
  4. Top specular highlight bevel border (`1.dp`)
- **Active Sliding Indicator**:
  - Elevated capsule (`height = 100%`, `padding = 3.dp`, `elevation = 6.dp`).
  - Luminous gradient: `accentHighlight` (`#C2E057`) -> `accentPressed` (`#A2C23B`).
  - Gliding animation: `tween(durationMillis = 220, easing = FastOutSlowInEasing)`. Zero bounce.
  - Text & Icon on active capsule: High-contrast charcoal (`#151619`) in both Light & Dark modes.
- **Four Tabs**:
  1. `Dashboard`: `Icons.Filled.Home` / `Icons.Outlined.Home`
  2. `Analytics`: `Icons.Filled.BarChart` / `Icons.Outlined.BarChart` (Includes lock badge if unpaid)
  3. `Calendar`: `Icons.Filled.DateRange` / `Icons.Outlined.DateRange` (Includes lock badge if unpaid)
  4. `Settings`: `Icons.Filled.Settings` / `Icons.Outlined.Settings`

#### 3. `ReFocusFloatingPillCta`
- **Height**: `56.dp`
- **Geometry**: `RoundedCornerShape(999.dp)`
- **Color**: Signature Lime (`#B8D94E`), pressed darker lime (`#9FBD39`).
- **Text**: `12.sp`, `FontWeight.Bold`, letter spacing `1.3.sp`, uppercase.
- **Interactive State**: Tactile press scale down to `0.97f` via `spring(stiffness = Spring.StiffnessMediumLow)`.
- **Elevation**: Dynamically shifts `12.dp` (Dark) / `8.dp` (Light) -> `3.dp` (pressed) -> `0.dp` (disabled).

#### 4. `FocusAperture3D`
- **Geometry**: Physical circular camera iris reticle.
- **Layers**:
  1. Ambient radial back-glow (`alpha = 0.35f`).
  2. Outer precision calibration ring (`1.5f` stroke, dashed ticks `4f, 6f`).
  3. Middle metallic beveled ring (`3.5f` stroke linear specular gradient).
  4. Inner depth recess radial gradient.
  5. Glowing iris focal core (`#B8D94E`).
  6. Precision center crosshairs (`1.5f` stroke, `StrokeCap.Round`).

---

## 3. Application Navigation & Architecture

```
[Cold Start]
     │
     ▼
[MainActivity.kt] ──► [ReFocusSplashScreen.kt] (1950ms hold, 300ms fade)
     │
     ├──► [Core Requirements Check] (PermissionSetupManager)
     │         │
     │         ├── FALSE ──► [PermissionSetupWizardScreen.kt]
     │         │                  ├── Overlay Permission (Settings.canDrawOverlays)
     │         │                  ├── Accessibility Service (ReelDetectionService)
     │         │                  └── POST_NOTIFICATIONS (Android 13+)
     │         └── TRUE
     │              │
     ▼              ▼
[RootNavigation.kt]
     ├── "login" ──────► [LoginScreen.kt] (Google One-Tap / Firebase Auth / Consent)
     ├── "onboarding" ─► [OnboardingScreen.kt] (Daily Intent Keypad 0-999)
     └── "main" ───────► [MainScreen.kt]
                              │
                              ├── AccessState == INITIALIZING ─► Neutral "Checking subscription..." spinner
                              └── AccessState Resolved
                                       │
                                       ▼
                       HorizontalPager (4 Pages)
               ┌───────────────┬────────────────┬────────────────┬──────────────┐
               ▼               ▼                ▼                ▼
            Page 0          Page 1           Page 2           Page 3
        [Dashboard]       [Analytics]      [Calendar]       [Settings]
       DashboardScreen   AnalyticsScreen  CalendarScreen  SettingsScreen
                               │                │
                        (If locked)      (If locked)
                               │                │
                               ▼                ▼
                      LockedFeatureScreen LockedFeatureScreen
```

---

## 4. Screen-by-Screen Visual & Functional Audit

---

### Screen 1: Splash Screen
- **Source File**: `app/src/main/java/com/reeltrak/app/features/splash/ui/ReFocusSplashScreen.kt`
- **Background Color**: `#FCF4E9` (Warm Ivory Cream)
- **Primary Content Color**: `#302516` (Deep Warm Espresso Charcoal)

#### Visual Elements & Layout
- **Center Icon & Wordmark**: Positioned at exact screen center, offset vertically by `-24.dp` for optical balance.
- **Icon Container**: `72.dp x 72.dp`.
  - `ic_refocus_clock`: Crescent moon clock at top right.
  - `ic_refocus_figure`: Dynamic leaping human figure reaching toward the clock.
- **Wordmark**: `ic_refocus_wordmark`, height `22.dp`, padded `12.dp` to the right of the icon.
- **Footer Subtitle**: Pinned to bottom with `80.dp` bottom padding from navigation bar:
  - `"by "` in Sora Normal, `11.sp`, color `#302516` at `45%` opacity, letter spacing `1.2.sp`.
  - `"FOCRAMEX"` in Sora SemiBold, `12.sp`, color `#302516` at `85%` opacity, letter spacing `3.0.sp`.

#### Exact Animation Choreography
1. **Frame 0 (0ms)**: Canvas displays `#FCF4E9`. Footer `"by FOCRAMEX"` is fully stationary and visible immediately.
2. **0ms – 480ms**: Crescent Moon Clock scales from `0.75f -> 1.0f` and fades `0 -> 1.0` with `TransformOrigin(0.85f, 0.15f)` (easing: `FastOutSlowInEasing`).
3. **160ms – 680ms**: Leaping figure sweeps upward from `offset = (-10dp, +16dp)` to `(0dp, 0dp)` with `scale = 0.92f -> 1.0f` and `alpha = 0 -> 1.0` using `OvershootInterpolator(1.15f)`.
4. **540ms – 880ms**: Re:Focus wordmark slides horizontally from `+20.dp -> 0.dp` and fades `0 -> 1.0` (`FastOutSlowInEasing`, duration `340ms`).
5. **880ms – 1950ms**: Complete official logo holds statically for ~1.07 seconds.
6. **1950ms**: `onSplashFinished()` fires, transitioning to main app via `fadeOut(tween(300))`.

---

### Screen 2: Permission Setup Wizard
- **Source File**: `app/src/main/java/com/reeltrak/app/features/permission/ui/PermissionSetupWizardScreen.kt`
- **Background**: `MaterialTheme.colorScheme.background` (`#F7F6F0` Light / `#090A0C` Dark)

#### Visual Structure
- **Header Icon**: `56.dp` Circle disc with `Icons.Default.Security` (`28.dp`). Color: `ReFocusColors.success` (`#4E8C43`) if satisfied, else primary.
- **Title**: `"Set up Re:Focus"` (24sp Bold, letter spacing `-0.5sp`).
- **Subtitle**: `"Allow the permissions below so Re:Focus can track your short-form video usage."` (14sp Normal, textSecondary).
- **Permission Rows**:
  1. **Display over other apps**: `Icons.Default.Layers` — `"Shows floating counter bubble over video feeds."`
  2. **Accessibility**: `Icons.Default.AccessibilityNew` — `"Detects Reels and Shorts to count video transitions."`
  3. **Notifications (Android 13+)**: `Icons.Default.Notifications` — `"Daily limit alerts and streak milestone reminders."`
- **Trailing Action on Rows**: Tactile pill button `"Enable"` (`ReFocusColors.accent`) -> changes to `"✓ Allowed"` when granted.
- **Bottom CTA**: `"Continue to Re:Focus"` (Height `50.dp`, `RoundedCornerShape(12.dp)`).
- **Secondary Action**: `"Setting greyed out? Allow restricted settings"` text button.

---

### Screen 3: Login Screen
- **Source File**: `app/src/main/java/com/reeltrak/app/features/auth/ui/LoginScreen.kt`
- **App Icon**: `ic_refocus_icon.png` (`72.dp`, `RoundedCornerShape(18.dp)`).
- **Title**: `"Re:Focus"` (Sora Bold 28sp).
- **Tagline**: `"Reclaim your attention from endless scrolling."`
- **Primary CTA**: `GoogleSignInButton` (`height = 50.dp`, white/surface background, Google 4-color `G` icon, `"Continue with Google"` in 14sp SemiBold).
- **Consent Checkbox**: Explicit checkbox with clickable links to Privacy Policy and Terms of Service.
- **Account State Handlers**:
  - `AccountRestrictedScreen`: Displayed if account status is marked restricted.
  - `PendingDeletionDialog`: Displays 7-day cancellation grace period with `"Restore Account"` or `"Keep Scheduled & Sign Out"`.

---

### Screen 4: Onboarding Screen
- **Source File**: `app/src/main/java/com/reeltrak/app/features/onboarding/ui/OnboardingScreen.kt`
- **Header**: `"Set Your Daily Intent"` (24sp Bold).
- **Subtitle**: `"How many reels maximum?"`
- **Big Display**: Big centered number (default `"0"`, 64sp Bold, `primary` color).
- **Keypad Matrix**: 4x3 grid of `80.dp` square buttons with numeric keys:
  - Row 1: `1`, `2`, `3`
  - Row 2: `4`, `5`, `6`
  - Row 3: `7`, `8`, `9`
  - Row 4: `C` (Clear to 0), `0`, `OK` (Save intent & complete onboarding).

---

### Screen 5: Main Dashboard Screen
- **Source File**: `app/src/main/java/com/reeltrak/app/features/dashboard/ui/DashboardScreen.kt`
- **Layout**: Full-screen vertical `LazyColumn`, `horizontalPadding = 16.dp`, `verticalSpacing = 16.dp`, `topPadding = 70.dp` (under `ReFocusTopBar`), `bottomPadding = 16.dp`.

#### Component 5.1: Hero Progress Card (`HeroProgressCard.kt`)
- **Card Styling**: `RoundedCornerShape(24.dp)`, `surface` container (`#FFFFFF` Light / `#111316` Dark), shadow `2.dp`.
- **Top Section**:
  - Label: `"Today's Progress"` (Sora SemiBold, 12sp, letter spacing 0.5sp, color: `textSecondary`).
  - Metric Row:
    - Counter value: e.g. `"42"` (Sora SemiBold, `38.sp`, line height `42.sp`, color: `textPrimary`).
    - Denominator: `"/ 200"` (Sora Normal, `18.sp`, color: `textMuted`, displayed only when limit > 0).
  - Pluralized Subtitle: `"Reel Watched"` (if count == 1) or `"Reels Watched"` (Sora Medium, `13.5.sp`, color: `textSecondary`).
- **Divider Section / Bottom Row**:
  - Clickable streak container (`RoundedCornerShape(12.dp)`).
  - Left column:
    - Label: `"Current Streak"` (Sora SemiBold, 12sp, `textSecondary`).
    - Number + Unit: e.g. `"14"` (24sp SemiBold `textPrimary`) + `"Days"` (15sp Medium `textSecondary`).
  - Right item: `AchievementBadge` (`size = 48.dp`) displaying user's current earned milestone badge (7, 30, 50, 100, or 365 days).
  - Interactive Action: Tap navigates directly to Calendar / Streaks tab (Page 2).

#### Component 5.2: Daily Limit Card (`DailyLimitCard.kt`)
- **Card Styling**: `RoundedCornerShape(16.dp)`, border `1.dp` (`ReFocusColors.border`), shadow `2.dp`.
- **Collapsed Row**:
  - Title: `"Daily Limit"` (15sp Bold, `textPrimary`).
  - Badges (if applicable):
    - `PREMIUM`: Accent container (`12%` alpha lime), border `25%` lime, text `9.sp` Bold.
    - `LOCKED`: Surface strong container, `Icons.Outlined.Lock` (10dp), text `9.sp` Bold.
  - Subtitle:
    - If not entitled: `"Set scrolling boundaries • Premium feature"`
    - If Strict Mode active: `"Locked by Strict Mode • Resets tomorrow"`
    - If toggle OFF: `"Off • No limit enforced"`
    - If toggle ON: `"Active • {limit} reels daily target"`
    - If invalid: `"Enter 1 to 10,000 reels"`
  - Switch: Custom styled Material3 switch (Lime track/thumb when checked). Locked to `true` (disabled) when Strict Mode is active.
- **Expanded Section** (revealed with `fadeIn() + expandVertically()` when toggle is ON):
  - Horizontal separator: `1.dp` `borderSubtle`.
  - Label: `"Daily Target:"` (13.5sp Medium `textSecondary`).
  - Input Box: `width = 76.dp`, `height = 40.dp`, `RoundedCornerShape(10.dp)`.
    - Centered numeric `BasicTextField` (max 5 digits, 1 to 10,000). Font: 15sp Bold.
    - Active focus border: `1.5.dp` Lime highlight with lime glow shadow.
  - Action Button: `height = 40.dp`, `RoundedCornerShape(10.dp)`:
    - State A (Saved/Unchanged): Surface strong background with `Icons.Outlined.Check` (13dp) + `"Saved"`.
    - State B (Locked): Surface strong with `Icons.Outlined.Lock` + `"Locked"`.
    - State C (Modified & Valid): Tactile gradient button (Lime highlight -> Lime pressed) with `"Save Limit"` (12.5sp Bold text in `#151619`).
    - State D (Invalid): Disabled border with error text.

#### Component 5.3: Strict Mode Card (`StrictModeCard.kt`)
- **Card Styling**: `RoundedCornerShape(16.dp)`, border `1.dp` `border`, shadow `2.dp`.
- **Title**: `"Strict Mode"` (15sp Bold).
- **Subtitles according to Daily Lifecycle State (`StrictModeDailyState`)**:
  - `ACTIVE_INTERACTIVE`: `"Enforcement active • You can turn this off once today"` (Color: Lime accent)
  - `DISABLED_TODAY`: `"Off for today • Toggle to enable (will lock)"` (Color: Warning text `#C86D3B`)
  - `REACTIVATED_LOCKED`: `"Enforcement active • Locked until tomorrow"` (Color: `textMuted`, Locked badge shown)
  - Limit OFF: `"Requires Daily Limit • Turn on limit first"`
  - Free User: `"Auto-closes apps at limit • Premium feature"`
- **Switch Logic**:
  - When in `REACTIVATED_LOCKED`: Switch is locked ON (disabled). Tapping anywhere on card triggers Toast: *"Strict Mode can only be turned off once per day. Locked until tomorrow."*
  - Requires Daily Limit: If Daily Limit toggle is off, tapping triggers: *"Turn on Daily Limit first before enabling Strict Mode."*

#### Component 5.4: Today's Status Card (`TodaysStatusCard.kt`)
- **Card Styling**: `RoundedCornerShape(20.dp)`, shadow `2.dp`.
- **Top Row**:
  - Status Icon Container: `44.dp x 44.dp`, `RoundedCornerShape(12.dp)`.
  - Content animates dynamically via `AnimatedContent` (`fadeIn + scaleIn`):

| Ratio (Count / Limit) | Status Title | Subtitle | Icon | Accent Color | Container Color |
| :--- | :--- | :--- | :--- | :--- | :--- |
| **No Limit Set** | `"Limit Not Set"` | `"Set a daily limit to track progress"` | `Warning` | `info` (`#3D86A3`) | `infoSoft` (`#EDF6FA`) |
| **No Limit Mode** | `"No Limit Mode"` | `"Open tracking active"` | `CheckCircle` | `accent` (`#B8D94E`) | `accentSoft` |
| **Count == 0** | `"Fresh Start"` | `"Zero reels watched today"` | `Bedtime` | `accent` (`#B8D94E`) | `accentSoft` |
| **< 25%** | `"Excellent Control"` | `"Well within daily limit"` | `CheckCircle` | `success` (`#4E8C43`) | `successSoft` |
| **25% – 50%** | `"On Track"` | `"Pacing well within limit"` | `SentimentSatisfied` | `accent` (`#B8D94E`) | `accentSoft` |
| **50% – 75%** | `"Stay Focused"` | `"Past halfway mark for today"` | `DirectionsRun` | `info` (`#3D86A3`) | `infoSoft` |
| **75% – 99%** | `"Approaching Limit"`| `"{remaining} reels remaining"` | `Speed` | `warning` (`#C86D3B`) | `warningSoft` |
| **100% Exact** | `"Limit Reached"` | `"Daily limit reached"` | `Warning` | `warning` (`#C86D3B`) | `warningSoft` |
| **> 100% (Over)** | `"Limit Reached"` | `"+{overage} over daily limit"` | `Warning` | `warning` (`#C86D3B`) | `warningSoft` |

- **Remaining Counter Inset**: `RoundedCornerShape(12.dp)`, `surfaceElevated` background. Displays `"Remaining Today"` on left, `"{remaining} Reels"` on right (Sora SemiBold 13.5sp).
- **Bottom Helper Note**: Single responsive line of guidance, e.g.:
  - *"Healthy pacing. Well within your daily target."*
  - *"Approaching limit. Mind your remaining reels."*
  - *"Limit reached. Close reel apps to protect focus."*

---

### Screen 6: Floating Counter Overlay / HUD
- **Source File**: `app/src/main/java/com/reeltrak/app/services/FloatingCounterManager.kt`
- **Render Mode**: Standalone Android Accessibility Window (`WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY`).
- **Surface Geometry**: Perfect Circle / Oval (`CircleShape`), padding `12.dp`.

#### 6.1 Appearances & Visual Render Modes
1. **Light Mode**:
   - Background: `ReFocusColors.counterSurface` (`#FFFFFF`).
   - Border: `1.dp` `ReFocusColors.counterBorder` (`#E1DFD6`).
   - Text Primary: `#151619` (Charcoal).
   - Text Label: `#666A6A` (Slate).
   - Elevation: `7.dp`.
2. **Dark Mode**:
   - Background: `ReFocusDarkColors.counterSurface` (`#1F2328`).
   - Border: `1.dp` `ReFocusDarkColors.counterBorder` (`#2B3037`).
   - Text Primary: `#F5F4EE` (Warm White).
   - Text Label: `#A8AAA9` (Silver).
   - Elevation: `7.dp`.
3. **Water Bubble / Liquid Glass Mode**:
   - Container color: `Color.Transparent`. Elevation: `0.dp`. Border: None.
   - Background Canvas: Rendered via `LiquidGlassRenderer` backed by `LiquidPhysicsEngine`:
     - **Android 13+ (API 33+)**: AGSL `RuntimeShader` (`LiquidGlassShaderRenderer.kt`) with 3D analytical ellipsoidal normals ($N_x, N_y, N_z$), volume-preserving squish & stretch aligned with drag velocity vector, thin-film optical path difference (OPD) iridescence simulating soap bubble colors, dynamic RGB chromatic dispersion at curved boundary, and impact ripple shockwaves on release/snap.
     - **Android 8.0–12L (API 26–32)**: Hardware-accelerated Canvas fallback (`LiquidGlassCanvasRenderer.kt`) with velocity-rotated ellipse scaling, multi-stop iridescent linear gradient (`#22FF9ED2` rose, `#187BE6FF` cyan, `#20FFFB9E` gold, `#1694FFDE` aquamarine), dynamic upper-left specular reflection, and rim bounce highlights.
     - Resting tick rate: Scales down to ~15 FPS after dragging stops, and settles completely to conserve GPU cycles.

#### 6.2 Dynamic Threshold Color Interpolation
- When `progress <= 0.5f`: Background remains clean neutral `counterSurface`.
- When `0.5f < progress < 1.0f`: Dynamically interpolates via `lerp(counterSurface, counterSurfaceOverLimit, (progress - 0.5f) * 2f)` — shifting gently from neutral to warm ember peach.
- When `progress >= 1.0f` (Limit Reached):
  - Container: `counterSurfaceOverLimit` (`#FDF3EC` Light / `#261815` Dark).
  - Border: `counterBorderOverLimit` (`#F4D6C3` Light / `#452A23` Dark).
  - Text Primary & Label: `warningText` (`#78351B` Light / `#F5CEBF` Dark).
- When Mandatory Update Required:
  - Label: `"RE:FOCUS"` (`8.sp` Bold).
  - Value: `"UPDATE"` (`14.sp` ExtraBold in error rose color).

#### 6.3 Dragging, Docking & Snapping Mechanics
- **Interaction**:
  - Tap (< 300ms, < 8dp motion): Launches `MainActivity` with `open_counter_appearance = true`, opening Settings directly to Counter Appearance preview!
  - Drag (> 8dp motion): Directly updates window coordinates with pointer input.
- **Snapping Positions**:
  - `LEFT`: Snaps to `-(viewWidth * 0.35f)`. Content slides `+10.dp` rightward, label `"REELS"` fades out (`alpha = 0f`), number offsets `-5.dp`.
  - `RIGHT`: Snaps to `screenWidth - viewWidth + (viewWidth * 0.35f)`. Content slides `-10.dp` leftward, label `"REELS"` fades out (`alpha = 0f`), number offsets `-5.dp`.
  - `CENTER`: Snaps to `(screenWidth - viewWidth) / 2`. Full label `"REELS"` visible (`alpha = 0.7f`).
  - `CUSTOM`: Freely positioned anywhere within safe window insets.

#### 6.4 Platform Tracking UI & Strict Mode Enforcement
- **Instagram Reels**: Detected via `InstagramDetectorV2.kt` (`com.instagram.android`). Confirms container `clips_video_container`, tracks reel caption hash and author node, ignores chimeric ads / comment sheets / likes lists.
- **YouTube Shorts**: Detected via `YouTubeDetectorV2.kt` (`com.google.android.youtube`). Tracks shorts reel player, reel engagement panels, reel comments.
- **Strict Mode Enforcement in Action**:
  - When limit is reached and Strict Mode is enabled:
    1. Shows Android Toast: *"Daily Reel limit reached. Strict Mode is active."*
    2. Accessibility service performs `GLOBAL_ACTION_BACK` to back out of the video feed.
    3. If user repeatedly re-enters (`MAX_CONSECUTIVE_BACK_ATTEMPTS`), service escalates to `GLOBAL_ACTION_HOME`, forcefully ejecting the user back to the Android home screen!

---

### Screen 7: Analytics Screen
- **Source File**: `app/src/main/java/com/reeltrak/app/features/analytics/ui/AnalyticsScreen.kt`
- **Access Rule**: Entitled users only (`TRIAL` or `ACTIVE`). Non-entitled users see `LockedFeatureScreen(ANALYTICS)`.

#### Visual Structure
- **Header**: `ReFocusTopBar(title = "Analytics")`.
- **Top Summary Cards (Row of 2)**:
  - Card 1: `"Lifetime Reels"` (Title: 12sp Bold Lime, Metric: 28sp Black e.g. `"1,248"`). Container: `RoundedCornerShape(22.dp)`, `surfaceElevated`.
  - Card 2: `"Daily Average"` (Title: 12sp Bold Lime, Metric: 28sp Black e.g. `"34"`).
- **Weekly Activity Graph (`WeeklyActivityGraph.kt`)**:
  - Card: `height = 320.dp`, `RoundedCornerShape(24.dp)`, shadow `2.dp`, border `1.dp`.
  - Card Header: `"Last 7 Days"` (Title Medium Bold).
  - Selected Day Chip: Displays `"{count} Reels"` in `accentSoft` pill when a bar is tapped.
  - Y-Axis: Adaptive 5-step ceiling (e.g. 0, 20, 40, 60, 80, 100), width `28.dp`.
  - Grid: 6 subtle horizontal lines (`ReFocusColors.chartGrid`).
  - Bars (7 items): Width `55%` of column, rounded top corners (`6.dp`).
    - Gradient fill: `ReFocusColors.chart` (`#B8D94E`) top to `45%` alpha bottom.
    - Animation: `animateFloatAsState(tween(800))` height expansion.
    - Selected state: White/charcoal border (`1.5.dp`), lime highlight backdrop.
  - X-Axis Labels: `"Today"` or date format `"dd/MM"` (e.g. `"12/11"`).
- **Detailed Insights Grid (5 Rows x 2 Columns = 10 Metric Cards)**:
  - Container: `RoundedCornerShape(16.dp)`, `surface` container, shadow `1.dp`.
  - Cards:
    1. `"Current Streak"`: e.g. `"14 Days"`
    2. `"Longest Streak"`: e.g. `"28 Days"`
    3. `"Highest Single Day"`: e.g. `"142"` (`Icons.Default.ArrowUpward`, warning color)
    4. `"Lowest Single Day"`: e.g. `"6"` (`Icons.Default.ArrowDownward`, success color)
    5. `"Weekly Total"`: e.g. `"245"`
    6. `"Weekly Trend"`: e.g. `"Stable"` / `"Improving"` (`Icons.Default.TrendingUp`, lime)
    7. `"Success Rate"`: e.g. `"85%"`
    8. `"Days Tracked"`: e.g. `"36"`
    9. `"Limits Followed"`: e.g. `"31"` (success color)
    10. `"Limits Crossed"`: e.g. `"5"` (warning color)

---

### Screen 8: Calendar & Streaks Screen
- **Source File**: `app/src/main/java/com/reeltrak/app/features/analytics/ui/CalendarScreen.kt`
- **Access Rule**: Entitled users only (`TRIAL` or `ACTIVE`). Non-entitled users see `LockedFeatureScreen(CALENDAR)`.

#### Visual Structure
- **Header**: `ReFocusTopBar(title = "Calendar")`.
- **Editorial Streak Hero**:
  - Monospace Subtitle: `"CURRENT FOCUS STREAK"` (Sora Bold 11sp, letter spacing 1.2sp, color: Lime).
  - Dominant Metric: e.g. `"14"` (Sora Black `54.sp`, line height `56.sp`) + `" days"` (20sp Bold `textSecondary`).
  - Pulsating Flame Disc: `64.dp` circle with warm ember flame icon (`Icons.Default.LocalFireDepartment`, `38.dp`). Infinite scale animation `1.0f -> 1.15f` (reverse tween 1000ms).
- **Discipline Standing Inset**:
  - Container: `RoundedCornerShape(14.dp)`, `surfaceElevated`.
  - Header: `Icons.Default.EmojiEvents` + `"Level: {disciplineLevel}"` (e.g. `"Disciplined"`). Right text: `"Discipline Hub ›"`.
  - Linear Progress: `height = 5.dp`, CircleShape, Lime progress on sunken track.
  - Caption: `"Next milestone at {milestone} days (Best: {longest}d)"`.
- **Goal Calendar Grid (`GoalCalendar.kt`)**:
  - Card: `RoundedCornerShape(22.dp)`, shadow `3.dp`.
  - Month Header: `< November 2026 >` with chevron buttons.
  - Weekday Header: `Mon  Tue  Wed  Thu  Fri  Sat  Sun` (11sp SemiBold).
  - Calendar Day Cells: 7x6 aspect-ratio 1:1 grid:
    - Today cell: `1.5.dp` Lime border.
    - Selected cell: `2.dp` High-contrast charcoal border.
    - Color Coding Formula:
      - Within Limit: Dynamic gradient from `accentDark` (`#607615`) to `accent` (`#B8D94E`) based on % of daily goal used.
      - Grace Zone Breach: Warning/Error half-alpha (`#C94D50` at 50%).
      - Drifted Day (Exceeded limit & grace): Full Error Rose (`#C94D50` Light / `#E06D70` Dark).
      - Unrestricted Day (No limit set): Warning Terracotta (`#C86D3B` Light / `#DE8B6F` Dark).
  - Color Legend: Horizontal indicators for `0% → 100%`, `Grace`, `Drifted`, and `Unrestricted`.
- **Stats Row**:
  - Left: `"SUCCESS DAYS"` (Big number, e.g. `"28"`, `textPrimary`).
  - Middle Divider: `1.dp x 32.dp`.
  - Right: `"DRIFTED DAYS"` (Big number, e.g. `"3"`, Error color if > 0).
- **Success Timeline**: 14 horizontal pill segments representing the last 14 days.
- **Discipline Hub Bottom Sheet (`DisciplineHubBottomSheet`)**:
  - Modal bottom sheet displaying detailed standings, "How Streaks Work" bullet points, 6-level progression stepper (Seedling -> Focused 7d -> Consistent 30d -> Disciplined 50d -> Master 100d -> Legend 365d), and Badge Collection grid.

#### Component 8.1: Achievement Badges (`AchievementBadge.kt`)
Five custom vector badges drawn entirely on Compose `Canvas` with continuous rotation and pulse animations:
1. **7 Days — "Focused" (Seedling Badge)**:
   - Gold metallic sweep gradient ring (`#FFD700`, `#FFA500`).
   - Deep forest green fill (`#1B5E20`).
   - Vibrant dual-leaf path with fresh green gradient (`#4CAF50` -> `#81C784`) and gold center rib.
2. **30 Days — "Consistent" (Focus Crosshair Badge)**:
   - Silver metallic outer border (`#B0BEC5`, `#ECEFF1`).
   - Deep metallic blue inner core (`#1565C0` -> `#0D47A1`).
   - Four rotating cyan crosshair ticks (`#80D8FF`, 8-second continuous 360° rotation).
   - Luminous crystal cyan center core (`#00E5FF` -> `#00B0FF`).
3. **50 Days — "Disciplined" (Diamond Shield Badge)**:
   - Royal purple outer disc (`#311B92`).
   - Faceted diamond shield path with magenta-purple gradient (`#E040FB` -> `#7B1FA2`).
   - Gold inner diamond core (`#FFD700` -> `#FF9100`).
4. **100 Days — "Master" (Laurel Wreath & Crown Badge)**:
   - Rich gold outer ring (`#FFD700`, `#FFA500`).
   - Deep crimson inner center (`#880E4F`).
   - Rotating 8-leaf laurel wreath in glowing gold (`#FFEA00`).
   - Central 3-pointed royal master crown in radiant gold gradient (`#FFEA00` -> `#FF9100`).
5. **365 Days — "Legend" (Cosmic Nebula Badge)**:
   - Cosmic nebula sweep gradient outer ring (`#00E5FF` cyan to `#D500F9` electric magenta).
   - Deep space dark core (`#0A0E29`).
   - Rotating celestial constellation lines with 5 white star vertices (`#6600E5FF`).
   - Glowing pink galaxy core (`#FF4081`) with pure white singularity center.

#### Component 8.2: Milestone Celebration Dialog (`CelebrationDialog`)
- Modal card (`RoundedCornerShape(28.dp)`), `2.dp` lime border.
- **Background**: `ConfettiAnimation` with 24 falling/spreading circular confetti particles colored across Re:Focus brand colors (`#B8D94E`, `#D96B27`, `#4E8C43`, `#C86D3B`).
- **Badge**: Hero badge at `size = 140.dp`.
- **Labels**: `"ACHIEVEMENT UNLOCKED"` (12sp Bold Lime) -> `"{Badge Name}"` (24sp Black) -> `"{N} Day Streak"` (16sp SemiBold).
- **Actions**: `"Collection"` (Outlined) and `"Continue"` (Solid Button).

---

### Screen 9: Settings Screen
- **Source File**: `app/src/main/java/com/reeltrak/app/features/settings/ui/SettingsScreen.kt`
- **Header**: `ReFocusTopBar(title = "Settings")`.

#### Visual Sections (Unified Grouped Containers, `RoundedCornerShape(20.dp)`)
1. **Account Profile Hero (`AccountProfileCard.kt`)**:
   - Ambient radial lime studio glow (`glowAlpha = 0.25f` Dark / `0.12f` Light).
   - `84.dp` squircle avatar (`RoundedCornerShape(26.dp)`) with Google profile photo or initial.
   - User Name (20sp Bold) + User Email (13sp secondary).
   - Understated membership pill: Green/Lime dot + `"PRO MEMBER"` / `"7-DAY TRIAL"` / `"FREE PLAN"`.
2. **Membership Surface (`MembershipSurface.kt`)**:
   - Header: `"MEMBERSHIP"`.
   - Card: Pro features subtle top lime edge hairline.
   - Pro State: Active pill with glowing green pip + `"RE:FOCUS PRO // ACTIVE"`. Inset card showing `"NEXT RENEWAL"` date and `"₹29 / mo"`. Button: `"Manage Membership"`.
   - Free / Trial State: Displays remaining duration (e.g. `"5 days 14 hours remaining"`). Button: Physically raised tactile pill CTA `"LOCK IN PRO • ₹2 TODAY"`.
   - Self-service recovery: `"Sync subscription status"` text button.
3. **Preferences Section (`SettingsGroupContainer`)**:
   - Header: `"PREFERENCES"`.
   - **App Appearance (`AppearanceSettingControl.kt`)**:
     - In-line segmented pill bar: `[ System ] [ Light ] [ Dark ]` (`height = 46.dp`, sunken recessed track). Active segment elevates with lime highlight.
   - **Counter Appearance Item**:
     - Subtitle reflects chosen mode: `"Light"`, `"Dark"`, or `"Water Bubble / Glass"`.
     - Tapping opens `CounterAppearanceSettingsScreen`:
       - Shows circular live preview (`height = 130.dp`) with `"REELS / 24"`.
       - Radio list: Light, Dark, Water Bubble / Glass.
       - Switch: `"Enable Water Bubble"` (liquid movement, deformation and droplets).
   - **Instagram Reels**: Switch toggle (Default: ON). Subtitle: *"Track scroll sessions and count reels in Instagram"*.
   - **YouTube Shorts**: Switch toggle (Default: ON). Subtitle: *"Track scroll sessions and count shorts in YouTube"*.
   - *Guardrail*: Toast prevents turning both off: *"At least one platform must remain active for tracking."*
   - **Notifications**: Switch toggle for daily alerts and limit warnings.
4. **Backup & Restore Section**:
   - Header: `"BACKUP & RESTORE"`.
   - **Back Up Data (`BackupSettingItem.kt`)**:
     - Subtitle shows last backup timestamp or next eligible time (1 backup allowed per 24h).
     - Trailing button: `"Back Up Now"` -> Circular progress -> `"✓ Saved"`.
   - **Restore Data (`RestoreSettingItem.kt`)**:
     - Trailing button: `"Restore"` -> Triggers confirmation dialog -> `"✓ Restored"`.
5. **Privacy & Legal Section**:
   - Header: `"PRIVACY & LEGAL"`.
   - `"Privacy Policy"` -> In-app reader with on-device processing guarantees.
   - `"Terms of Service"` -> Subscription and auto-renewal terms.
6. **Account Section**:
   - Header: `"ACCOUNT"`.
   - `"Sign Out"` (`Icons.AutoMirrored.Outlined.Logout`).
   - `"Delete Account"` (`Icons.Outlined.DeleteOutline`, destructive rose styling, schedules 7-day deletion grace period).
7. **Footer**:
   - Centered micro-caption: `"v1.0.1 • Re:Focus"`.

---

### Screen 10: Subscription Paywall & Locked States

#### 10.1 Paywall Modal (`SubscriptionBottomSheet.kt`)
- **Presentation**: `ModalBottomSheet` with drag handle, `RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)`.
- **Header**:
  - Title: `"Re:Focus PRO"` (24sp Bold).
  - Subtitle: `"Focus, without distraction."` (13sp Normal).
- **Trial Status Banner** (compact peach/lime box):
  - e.g. `"6 days 22 hours remaining in your trial."`
- **4 Membership Benefits** (clean, unbloated checklist with lime checkmarks):
  1. **Feed Interruption** — *Halts reels when limit is reached*
  2. **Anti-Bypass Lock** — *Strict limits enforced until midnight*
  3. **Session Tracking** — *Accurate reel count and time tracking*
  4. **Cloud Continuity** — *Syncs limits and focus data safely*
- **Pricing Card**:
  - Left column: `"₹2"` (28sp Bold) / `"for 7 days"` (12.5sp Medium).
  - Right column: `"₹29/month"` (14sp SemiBold, crossed out to `"₹19/month"` if coupon is applied) / `"from day 8"`.
- **Coupon Row**: Compact inline input field with `"Apply"` button.
- **Primary CTA**: Prominent Floating Pill (`height = 56.dp`, Lime background, dark text):
  - Text: `"Start 7-Day Intro Access"` (or `"Renew Membership"`).
- **Billing Disclosure**:
  - *"₹2 charged today for 7 days. Renews automatically at ₹29/month thereafter. Cancel anytime in Settings before day 8."*
- **Trust Reassurance**:
  - *"Cancel anytime in Settings • Secure Razorpay checkout"*

#### 10.2 Full-Screen Locked App Shell (`LockedAppScreen.kt`)
- Rendered when subscription has halted or trial has completely expired.
- Header: Brand tag (`RE:FOCUS` with lime dot) + `"ACCESS LOCKED"` badge.
- Center Motif: 3D `FocusAperture3D` (`88.dp`) with ambient ember glow.
- Headline: `"Discipline Reclaimed."` (28sp Editorial Header).
- Subtitle: *"Your trial period has concluded. Start introductory access to keep automatic feed halting and unhackable limits."*
- Plan Card: Monthly Autopay ₹2 / 7 days, then ₹29/mo.
- CTA: `"START 7-DAY INTRO ACCESS • ₹2 TODAY"`.
- Secondary Action: `"Settings & Account"` button.

---

### Screen 11: Guided Onboarding Tour Overlay
- **Source File**: `app/src/main/java/com/reeltrak/app/features/tour/ui/TourOverlay.kt`
- **Trigger**: Appears on first login for new accounts (`TourWelcomeDialog` -> `"Start Tour"`).
- **Visual Presentation**:
  - Dynamic full-screen dark scrim cutout (`ClipOp.Difference` with `70%` black).
  - Smooth spring-animated spotlight rectangle following target coordinates (`dampingRatio = 0.85f, stiffness = Spring.StiffnessMediumLow`).
  - Breathing specular highlight border around the focused component (`tween(1200ms)`).
  - Floating card tooltip positioned above or below target with connecting arrow.
  - Buttons: `"Back"` (if step > 0), `"Next"` (or `"Finish"`), and `"Skip"`.
- **Tour Steps Sequence**:
  1. Target: `HERO_PROGRESS_CARD` — *"Reel Counter & Daily Limit"*
  2. Target: `STRICT_MODE_CARD` — *"Strict Mode"*
  3. Target: `LIVE_TODAYS_STATUS` — *"Today's Status & Feeds"*
  4. Target: `ANALYTICS_TAB` (Dock) — *"Analytics & Trends"*
  5. Target: `CALENDAR_TAB` (Dock) — *"Habit Calendar & Streaks"*
  6. Target: `SETTINGS_TAB` (Dock) — *"Settings & Subscription"*

---

## 5. Verified Implemented Features vs Assumptions Matrix

| Feature / UI Element | Code Status | Verification Detail | Givemotion Ad Recommendation |
| :--- | :--- | :--- | :--- |
| **Instagram Reels Tracking** | **ACTIVE** | `InstagramDetectorV2.kt` tracks reel containers, captions & authors | **Showcase heroically**: Real overlay floating on Instagram Reels feed |
| **YouTube Shorts Tracking** | **ACTIVE** | `YouTubeDetectorV2.kt` tracks YouTube shorts player surfaces | **Showcase heroically**: Real overlay floating on YouTube Shorts |
| **TikTok Tracking** | **NOT IMPLEMENTED** | `AppBreakdownList.kt` had dead mock rows; TikTok is not in tracking service | **DO NOT INCLUDE TIKTOK** in advertisement |
| **Floating Counter Overlay** | **ACTIVE** | Runs via Accessibility Overlay in Light, Dark & Water Bubble modes | **Core visual hero**: Demonstrate dragging, snapping & live counts |
| **Water Bubble Liquid Motion** | **ACTIVE** | AGSL Shader & Canvas with volume preservation, iridescence & ripples | **Stunning motion visual**: Highlight tactile glass droplet aesthetic |
| **Dynamic Warning Color Shift** | **ACTIVE** | `lerp` from surface to ember peach starting at 50% of limit | **High-tension scene**: Counter turning ember as limit approaches |
| **Strict Mode Auto-Eject** | **ACTIVE** | Dispatches `GLOBAL_ACTION_BACK` then escalates to `GLOBAL_ACTION_HOME` | **Key value prop**: Show phone auto-closing reels app when limit hits |
| **Strict Mode 1-Change/Day** | **ACTIVE** | State `REACTIVATED_LOCKED` locks switch until midnight reset | **Trust & discipline**: Emphasize unhackable, unbypassable commitment |
| **Daily Limit Input Range** | **ACTIVE** | Enforces 1 to 10,000 reels; saves to Room database & DataStore | **Demo in UI**: User setting goal to 50 reels |
| **Achievement Badges (5 tiers)**| **ACTIVE** | 5 custom Canvas-drawn badges (7d, 30d, 50d, 100d, 365d) | **Gamification appeal**: Render high-res 3D/vector badges & confetti |
| **7-Day History Graph** | **ACTIVE** | Adaptive 7-day bar chart with animated height expansion | **Editorial appeal**: Clean lime bar chart reflecting discipline |
| **Discipline Levels (6 tiers)** | **ACTIVE** | Seedling, Focused, Consistent, Disciplined, Master, Legend | **Identity progression**: "Become a Legend of your own focus" |
| **Introductory Pricing Offer** | **ACTIVE** | ₹2 for 7 days, then ₹29/month via Razorpay (Coupon: ₹19/mo) | **Exact CTA**: "Start 7-day intro access for ₹2" |

---

## 6. Givemotion Advertisement Recreation Blueprint

### 6.1 Recommended Ad Storyboard & Flow (30–45s)

```
[00:00 - 00:06] THE PROBLEM: THE ENDLESS SCROLL TRAP
Visual: Fast-paced doomscrolling on Instagram Reels and YouTube Shorts.
Motion: Repetitive flick gestures, hypnotic motion blur, time slipping away.
Copy: "Lost in the scroll again?"

[00:06 - 00:12] THE ARRIVAL: RE:FOCUS INTRO
Visual: Splash sequence. Crescent clock reveals at top right, leaping figure sweeps upward with overshoot inertia.
Wordmark: "Re:Focus" fades in.
Tagline: "Intentional Digital Discipline."

[00:12 - 00:20] THE LIVE COUNTER: AWARENESS IN REAL TIME
Visual: Instagram Reels feed with the floating Water Bubble HUD docked at the edge.
Motion: User swipes a reel -> Counter dynamically increments: 22... 23... 24...
Aesthetic: Iridescent soap bubble shimmer, fluid wobble lag on drag, snapping smoothly to screen edge.
Copy: "Track every single reel you watch. In real time."

[00:20 - 00:28] THE MOMENT OF TRUTH: WARNING & STRICT MODE
Visual: Counter reaches limit (e.g. 50/50).
Transition: HUD transforms into warm ember terracotta.
Action: User attempts to scroll -> Strict Mode triggers!
Motion: Screen instantly backs out (`GLOBAL_ACTION_BACK`) and returns to home screen (`GLOBAL_ACTION_HOME`).
Copy: "Daily limit reached. Strict Mode locked until tomorrow. No bypasses."

[00:28 - 00:36] THE REWARD: STREAKS, CALENDAR & BADGES
Visual: Quick transition into the App Dashboard & Calendar.
Elements:
- 38sp Counter: "50 / 50 Reels Watched"
- Pulsating Streak Flame: "14 Days Current Streak"
- 3D Achievement Badges revolving: 7d Focused Seedling, 30d Consistent Target, 50d Shield.
- Confetti explosion: "ACHIEVEMENT UNLOCKED — CONSISTENT"
Copy: "Build unstoppable discipline. One streak at a time."

[00:36 - 00:42] THE CALL TO ACTION: CLEAR OFFER
Visual: Re:Focus PRO Paywall / Locked App Shell with 3D Focus Aperture.
Pricing Pill: "Start 7-Day Intro Access • ₹2 Today"
Footer: "Then ₹29/month • Cancel anytime in Settings"
Final Logo: "Re:Focus — by FOCRAMEX"
```

---

### 6.2 Animation & Motion Curves Extracted from Production Source

| Animation Purpose | Source Parameter / Curve | Givemotion / CSS Equivalent | Duration |
| :--- | :--- | :--- | :--- |
| **Figure Splash Sweep** | `OvershootInterpolator(1.15f)` | `cubic-bezier(0.175, 0.885, 0.32, 1.15)` | 520 ms |
| **Clock Splash Reveal** | `FastOutSlowInEasing` | `cubic-bezier(0.4, 0.0, 0.2, 1.0)` | 480 ms |
| **Wordmark Splash Slide** | `FastOutSlowInEasing` | `cubic-bezier(0.4, 0.0, 0.2, 1.0)` | 340 ms |
| **Dock Indicator Gliding** | `tween(220, FastOutSlowInEasing)` | `cubic-bezier(0.4, 0.0, 0.2, 1.0)` | 220 ms |
| **Button Tactile Press** | `spring(StiffnessMediumLow, MediumBouncy)` | Scale `1.0 -> 0.97`, Alpha `1.0 -> 0.92` | ~120 ms |
| **Weekly Graph Bars** | `tween(800, LinearOutSlowIn)` | `cubic-bezier(0.0, 0.0, 0.2, 1.0)` | 800 ms |
| **Streak Flame Pulse** | `infiniteRepeatable(tween(1000), Reverse)` | Scale `1.0 -> 1.15` ease-in-out loop | 1000 ms loop |
| **Badge 360° Rotation** | `infiniteRepeatable(tween(8000), Linear)` | Continuous 360° rotation | 8000 ms loop |
| **Confetti Burst** | `tween(2000, LinearEasing)` | Radial dispersion + gravity fall | 2000 ms loop |
| **Spotlight Target Move** | `spring(dampingRatio = 0.85f, stiffness = 400f)` | Overdamped smooth tracking spring | ~300 ms |

---

### 6.3 Exact Assets & Vector References
- **Splash Moon Clock**: `app/src/main/res/drawable/ic_refocus_clock.png`
- **Splash Leaping Figure**: `app/src/main/res/drawable/ic_refocus_figure.png`
- **Splash Wordmark**: `app/src/main/res/drawable/ic_refocus_wordmark.png`
- **App Icon**: `app/src/main/res/drawable/ic_refocus_icon.png`
- **Font Files**:
  - `app/src/main/res/font/sora_regular.ttf`
  - `app/src/main/res/font/sora_medium.ttf`
  - `app/src/main/res/font/sora_semibold.ttf`
  - `app/src/main/res/font/sora_bold.ttf`

---

## 7. Conclusion & Next Steps
This document is the verified single source of truth for the Re:Focus Android user interface.  
All screen compositions, hex codes, typography parameters, motion curves, and operational rules in this specification reflect the genuine production codebase. No application logic, Kotlin files, or Gradle configurations were modified during this audit.
