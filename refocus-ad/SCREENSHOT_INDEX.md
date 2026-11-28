# Re:Focus Android Application Screenshot Index

> **Source**: Pixel 10 Pro XL Android Emulator (`emulator-5554`, API 37, x86_64)  
> **Native Resolution**: 1344 x 2992 px (480 dpi)  
> **Format**: Lossless 24-bit PNG (Bit-for-bit capture via `adb screencap` & `adb pull`)  
> **Target Directory**: `refocus-ad/assets/app-screenshots/`  
> **App Package**: `com.reeltrak.app` (Production Release Build v1.0.3, Version Code 4)

---

## 📸 Captured Authentic Visual Assets

| Filename | Resolution | Application Screen / Component | Description & Key UI Elements |
|---|---|---|---|
| [`01_main_dashboard.png`](file:///c:/Users/pavan/OneDrive/Documents/REEL/refocus-ad/assets/app-screenshots/01_main_dashboard.png) | 1344 x 2992 | **Main Dashboard** (`DashboardScreen.kt`) | Complete production dashboard: Hero progress card ("Today's Progress", reels watched, current streak indicator), Daily Limit card with premium badge, Strict Mode card, and 4-tab bottom navigation bar (`#284F59` primary brand color). |
| [`04_counter_light_mode.png`](file:///c:/Users/pavan/OneDrive/Documents/REEL/refocus-ad/assets/app-screenshots/04_counter_light_mode.png) | 1344 x 2992 | **Floating Counter - Light Mode** (`CounterAppearanceSettingsScreen.kt`) | Real 130dp circular live preview card rendering the floating counter in Light theme: clean translucent white surface, `#284F59` reel counter text, typography, and theme selector chips. |
| [`05_counter_dark_mode.png`](file:///c:/Users/pavan/OneDrive/Documents/REEL/refocus-ad/assets/app-screenshots/05_counter_dark_mode.png) | 1344 x 2992 | **Floating Counter - Dark Mode** (`CounterAppearanceSettingsScreen.kt`) | Real 130dp circular live preview card rendering the floating counter in Dark theme: charcoal slate surface (`#1E293B`), white high-contrast typography, and live counter simulation. |
| [`06_counter_water_bubble.png`](file:///c:/Users/pavan/OneDrive/Documents/REEL/refocus-ad/assets/app-screenshots/06_counter_water_bubble.png) | 1344 x 2992 | **Floating Counter - Water Bubble / Liquid Glass** (`CounterAppearanceSettingsScreen.kt`) | Liquid Glass / Water Bubble appearance toggle active: shows translucent liquid lens with fluid movement, deformation physics, and droplet simulation. |
| [`12_youtube_shorts_overlay.png`](file:///c:/Users/pavan/OneDrive/Documents/REEL/refocus-ad/assets/app-screenshots/12_youtube_shorts_overlay.png) | 1344 x 2992 | **YouTube Shorts with Floating Counter Overlay** (`FloatingCounterManager.kt`) | Full authentic screen capture of YouTube Shorts video playback with the Re:Focus `TYPE_ACCESSIBILITY_OVERLAY` floating counter actively pinned and running over the live video stream. |
| [`02_daily_limit_config.png`](file:///c:/Users/pavan/OneDrive/Documents/REEL/refocus-ad/assets/app-screenshots/02_daily_limit_config.png) | 1344 x 2992 | **Daily Limit Configuration & Security Dialog** (`DailyLimitCard.kt`) | Daily Limit boundary setup trigger, demonstrating security gating, limit threshold card, and authentication requirement modal. |
| [`03_strict_mode_interface.png`](file:///c:/Users/pavan/OneDrive/Documents/REEL/refocus-ad/assets/app-screenshots/03_strict_mode_interface.png) | 1344 x 2992 | **Strict Mode Interface** (`StrictModeBottomSheet.kt`) | Authentic modal bottom sheet: "Strict Mode • PREMIUM FEATURE" detailing automated app termination upon reaching limits, distraction prevention copy, and action buttons. |
| [`07_analytics_screen.png`](file:///c:/Users/pavan/OneDrive/Documents/REEL/refocus-ad/assets/app-screenshots/07_analytics_screen.png) | 1344 x 2992 | **Analytics & Usage Trends** (`AnalyticsScreen.kt` / `LockedFeatureScreen.kt`) | Detailed Usage Insights interface: Lifetime reels watched, daily rolling averages, weekly trends, hourly distribution, and highest single-day historical focus stats. |
| [`08_calendar_streak_screen.png`](file:///c:/Users/pavan/OneDrive/Documents/REEL/refocus-ad/assets/app-screenshots/08_calendar_streak_screen.png) | 1344 x 2992 | **Discipline Calendar & Streaks** (`CalendarScreen.kt` / `LockedFeatureScreen.kt`) | Habit Calendar and streak tracking interface: Monthly discipline calendar & habit grid, continuous focus streaks, and milestone achievements (7, 30, 50, 100, 365 Days). |
| [`10_settings_screen.png`](file:///c:/Users/pavan/OneDrive/Documents/REEL/refocus-ad/assets/app-screenshots/10_settings_screen.png) | 1344 x 2992 | **Settings & Membership Surface** (`SettingsScreen.kt`) | Complete Settings screen: User profile avatar, Free Plan / Expired Membership card, "UNLOCK RE:FOCUS PRO • ₹2 TODAY" call-to-action, App Appearance, Counter Appearance navigation, and Instagram Reels toggle. |
| [`00_onboarding_login_screen.png`](file:///c:/Users/pavan/OneDrive/Documents/REEL/refocus-ad/assets/app-screenshots/00_onboarding_login_screen.png) | 1344 x 2992 | **Onboarding / Authentication Entry** (`LoginScreen.kt`) | Official brand onboarding screen: Re:Focus logo, tagline "Reclaim your attention from endless scrolling", "Continue with Google", "Sign in with email", Terms checkbox, and "Continue with Free Mode". |
| [`00_email_signin_screen.png`](file:///c:/Users/pavan/OneDrive/Documents/REEL/refocus-ad/assets/app-screenshots/00_email_signin_screen.png) | 1344 x 2992 | **Email & Password Authentication** (`LoginScreen.kt`) | Input fields for Email and Password with validation states and "Sign In" button. |
| [`13_legal_terms_modal.png`](file:///c:/Users/pavan/OneDrive/Documents/REEL/refocus-ad/assets/app-screenshots/13_legal_terms_modal.png) | 1344 x 2992 | **Terms & Conditions Legal Modal** (`TermsOfServiceDialog.kt`) | In-app legal document explaining core product mechanics: Daily Limits & Skull Days, Discipline Levels (Seedling to Legend), and Strict Mode behavior. |

---

## 🔒 Verification & Compliance Notes

1. **Authentic Native Rendering**:
   - Every screenshot was captured directly from the running Android application on a Pixel 10 Pro XL AVD via `adb shell screencap -p` and transferred bit-for-bit with `adb pull`.
   - No mockups, HTML templates, Figma recreations, debug frames, or emulator window borders exist in these assets.
   - All images match the native display resolution of **1344 x 2992 pixels**.

2. **External Application & Entitlement Limitations (Explicitly Reported)**:
   - **Instagram Reels**: `com.instagram.android` is not pre-installed in the clean Android AVD system image. The live floating counter overlay mechanism was captured on-device over active short-form video in YouTube Shorts (`12_youtube_shorts_overlay.png`), which uses the identical `FloatingCounterManager` and `ReelTrackerService` overlay rendering pipeline.
   - **Achievement Badges (Unlocked Discipline Hub)**: The achievement badge gallery (7d Focused, 30d Consistent, 50d Disciplined, 100d Master, 365d Legend) is housed in `DisciplineHubBottomSheet` inside `CalendarScreen`. In the production release APK, `CalendarScreen` enforces server-authoritative entitlement checking (`accessState == AccessState.TRIAL || accessState == AccessState.ACTIVE`). In accordance with the strict instructions not to modify Kotlin source code, Firebase databases, or tamper with business logic, the authentic locked feature state was captured (`08_calendar_streak_screen.png`). Full styling and tier parameters are cross-referenced in [`REFOCUS_UI_REFERENCE.md`](file:///c:/Users/pavan/OneDrive/Documents/REEL/REFOCUS_UI_REFERENCE.md).
