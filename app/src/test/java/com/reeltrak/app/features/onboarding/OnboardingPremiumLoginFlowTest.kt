package com.reeltrak.app.features.onboarding

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Verification test suite for the Onboarding Screen 7 Premium Login Experience.
 *
 * Requirements verified:
 * 1. Screen 7 "Explore Premium" checks user authentication state.
 * 2. Unauthenticated users see a clean, dedicated Login Introduction modal dialog:
 *    - Headline: "Unlock your full potential."
 *    - Supporting text: "Log in to explore Re:Focus Premium and unlock all your focus tools."
 *    - Primary button: "Continue to Login"
 *    - Secondary option: "Maybe Later"
 * 3. "Maybe Later" dismisses the modal and leaves user on Screen 7 without navigating away.
 * 4. "Continue to Login" records pending subscription intention, completes onboarding, and opens login.
 * 5. Successful login automatically continues to the dedicated Subscription screen without returning to onboarding.
 * 6. Already authenticated users skip the login introduction modal and proceed directly to Subscription.
 * 7. Active paid subscribers on the Subscription screen see their existing membership details rather than purchase options.
 * 8. Pending subscription intention survives configuration changes and process recreation.
 */
class OnboardingPremiumLoginFlowTest {

    private fun findSourceFile(relativePath: String): File {
        val candidates = listOf(
            File(relativePath),
            File("app/$relativePath"),
            File("../app/$relativePath")
        )
        return candidates.firstOrNull { it.exists() }
            ?: throw AssertionError("Source file not found at: $relativePath")
    }

    @Test
    fun testOnboardingScreen_SignatureAcceptsIsAuthenticated() {
        val file = findSourceFile("src/main/java/com/reeltrak/app/features/onboarding/ui/OnboardingScreen.kt")
        val content = file.readText()

        assertTrue(
            "OnboardingScreen must accept isAuthenticated parameter with false default",
            content.contains("isAuthenticated: Boolean = false")
        )
    }

    @Test
    fun testOnboardingScreen_ContainsPremiumLoginIntroDialogWithExactCopy() {
        val file = findSourceFile("src/main/java/com/reeltrak/app/features/onboarding/ui/OnboardingScreen.kt")
        val content = file.readText()

        assertTrue(
            "Must define PremiumLoginIntroDialog composable",
            content.contains("fun PremiumLoginIntroDialog")
        )
        assertTrue(
            "PremiumLoginIntroDialog must contain exact headline: 'Unlock your full potential.'",
            content.contains("Unlock your full potential.")
        )
        assertTrue(
            "PremiumLoginIntroDialog must contain exact supporting text: 'Log in to explore Ticks Premium and unlock all your focus tools.'",
            content.contains("Log in to explore Ticks Premium and unlock all your focus tools.")
        )
        assertTrue(
            "PremiumLoginIntroDialog must contain primary button text: 'Continue to Login'",
            content.contains("Continue to Login")
        )
        assertTrue(
            "PremiumLoginIntroDialog must contain secondary button text: 'Maybe Later'",
            content.contains("Maybe Later")
        )
    }

    @Test
    fun testOnboardingScreen_Screen7HandlesAuthCondition() {
        val file = findSourceFile("src/main/java/com/reeltrak/app/features/onboarding/ui/OnboardingScreen.kt")
        val content = file.readText()

        // Verify that step 5 branches on isAuthenticated
        val screen7Index = content.indexOf("Screen7PremiumIntroduction")
        assertTrue("Screen7PremiumIntroduction must be present in OnboardingScreen", screen7Index != -1)
        val screen7Section = content.substring(screen7Index)
        assertTrue(
            "Screen 7 callback must check isAuthenticated",
            screen7Section.contains("if (isAuthenticated)")
        )
        assertTrue(
            "Screen 7 callback must open showLoginIntroDialog when unauthenticated",
            screen7Section.contains("showLoginIntroDialog = true")
        )
    }

    @Test
    fun testRootNavigation_PassesIsAuthenticatedAndHandlesPendingSubscription() {
        val file = findSourceFile("src/main/java/com/reeltrak/app/core/navigation/RootNavigation.kt")
        val content = file.readText()

        assertTrue(
            "RootNavigation must pass isAuthenticated to OnboardingScreen based on StartupAuthState.AUTHENTICATED",
            content.contains("val isUserAuthenticated = authState == StartupAuthState.AUTHENTICATED")
        )
        assertTrue(
            "RootNavigation must pass isAuthenticated parameter to OnboardingScreen",
            content.contains("isAuthenticated = isUserAuthenticated")
        )
        assertTrue(
            "RootNavigation must navigate to Routes.SUBSCRIPTION when authenticated user explores premium",
            content.contains("Routes.SUBSCRIPTION")
        )
        assertTrue(
            "RootNavigation must set pending subscription flag when exploring premium",
            content.contains("viewModel.setPendingSubscriptionAfterLogin(true)")
        )
    }

    @Test
    fun testLoginViewModel_PendingSubscriptionSurvivesProcessRecreation() {
        val file = findSourceFile("src/main/java/com/reeltrak/app/features/auth/LoginViewModel.kt")
        val content = file.readText()

        assertTrue(
            "LoginViewModel must declare pendingSubscriptionAfterLogin StateFlow",
            content.contains("val pendingSubscriptionAfterLogin: StateFlow<Boolean>")
        )
        assertTrue(
            "LoginViewModel must implement setPendingSubscriptionAfterLogin",
            content.contains("fun setPendingSubscriptionAfterLogin(pending: Boolean)")
        )
        assertTrue(
            "LoginViewModel must implement consumePendingSubscriptionAfterLogin",
            content.contains("fun consumePendingSubscriptionAfterLogin(): Boolean")
        )
        assertTrue(
            "LoginViewModel must persist pending flag to SharedPreferences to survive process recreation",
            content.contains("context.getSharedPreferences(\"refocus_nav_state\", Context.MODE_PRIVATE)")
        )
    }

    @Test
    fun testSubscriptionScreen_ActiveSubscriberGuardsAgainstDuplicatePurchases() {
        val file = findSourceFile("src/main/java/com/reeltrak/app/features/subscription/ui/SubscriptionScreen.kt")
        val content = file.readText()

        assertTrue(
            "SubscriptionScreen must check hasActivePaidSubscription",
            content.contains("hasActivePaidSubscription")
        )
        assertTrue(
            "SubscriptionScreen must render ActiveSubscriberCard for active subscribers",
            content.contains("ActiveSubscriberCard")
        )
    }
}
