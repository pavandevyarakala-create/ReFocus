package com.reeltrak.app.core.navigation

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.reeltrak.app.features.auth.LoginViewModel
import com.reeltrak.app.features.auth.StartupAuthState
import com.reeltrak.app.features.auth.ui.LoginScreen
import androidx.compose.runtime.rememberCoroutineScope
import com.reeltrak.app.features.legal.ui.PrivacyPolicyScreen
import com.reeltrak.app.features.legal.ui.TermsAndConditionsScreen
import com.reeltrak.app.features.main.ui.MainScreen
import com.reeltrak.app.features.onboarding.ui.OnboardingScreen
import com.reeltrak.app.features.onboarding.ui.PermissionSetupScreen
import kotlinx.coroutines.launch

@Composable
fun RootNavigation(
    navController: NavHostController = rememberNavController(),
    viewModel: LoginViewModel = hiltViewModel()
) {
    val authState by viewModel.startupAuthState.collectAsStateWithLifecycle()
    val isOnboardingNeeded by viewModel.isOnboardingNeededFlow.collectAsStateWithLifecycle()
    val resolvedStartDestination = remember { mutableStateOf<String?>(null) }
    val coroutineScope = rememberCoroutineScope()

    // 1. Local-first immediate resolution:
    // If onboarding is needed, route to ONBOARDING immediately without waiting for auth state or network.
    LaunchedEffect(isOnboardingNeeded) {
        if (resolvedStartDestination.value == null && isOnboardingNeeded == true) {
            resolvedStartDestination.value = Routes.ONBOARDING
        }
    }

    // 2. Returning users: wait for auth verification to resolve between main (Dashboard) and login.
    LaunchedEffect(authState, isOnboardingNeeded) {
        if (resolvedStartDestination.value == null) {
            if (isOnboardingNeeded == true) {
                resolvedStartDestination.value = Routes.ONBOARDING
            } else if (isOnboardingNeeded == false && authState != StartupAuthState.CHECKING) {
                resolvedStartDestination.value = if (authState == StartupAuthState.AUTHENTICATED || authState == StartupAuthState.FREE_MODE) {
                    "main"
                } else {
                    "login"
                }
            }
        }
    }

    val startDest = resolvedStartDestination.value
    if (startDest == null) {
        // While AUTH_CHECKING, keep a clean placeholder covered by the splash screen.
        // Do NOT render NavHost or expose LoginScreen until verification has definitively finished.
        Box(modifier = Modifier.fillMaxSize())
    } else {
        NavHost(
            navController = navController,
            startDestination = startDest
        ) {
        composable("login") {
            LoginScreen(
                onNavigateToMain = {
                    coroutineScope.launch {
                        val pendingSub = viewModel.consumePendingSubscriptionAfterLogin()
                        val dest = if (viewModel.isOnboardingNeeded()) {
                            Routes.ONBOARDING
                        } else if (pendingSub) {
                            Routes.SUBSCRIPTION
                        } else {
                            "main"
                        }
                        navController.navigate(dest) {
                            popUpTo("login") { inclusive = true }
                            launchSingleTop = true
                        }
                    }
                },
                onNavigateToPrivacy = {
                    navController.navigate(Routes.PRIVACY_POLICY)
                },
                onNavigateToTerms = {
                    navController.navigate(Routes.TERMS_AND_CONDITIONS)
                },
                viewModel = viewModel
            )
        }

        composable(Routes.ONBOARDING) {
            val isUserAuthenticated = authState == StartupAuthState.AUTHENTICATED
            OnboardingScreen(
                isAuthenticated = isUserAuthenticated,
                onSetupComplete = { explorePremium ->
                    if (explorePremium) {
                        viewModel.setPendingSubscriptionAfterLogin(true)
                        val target = if (isUserAuthenticated) {
                            Routes.SUBSCRIPTION
                        } else {
                            "login"
                        }
                        navController.navigate(target) {
                            popUpTo(Routes.ONBOARDING) { inclusive = true }
                            launchSingleTop = true
                        }
                    } else {
                        val target = if (authState == StartupAuthState.AUTHENTICATED || authState == StartupAuthState.FREE_MODE) {
                            Routes.PERMISSION_SETUP
                        } else {
                            "login"
                        }
                        navController.navigate(target) {
                            popUpTo(Routes.ONBOARDING) { inclusive = true }
                            launchSingleTop = true
                        }
                    }
                }
            )
        }

        composable(Routes.PERMISSION_SETUP) {
            PermissionSetupScreen(
                onComplete = {
                    navController.navigate("main") {
                        popUpTo(Routes.PERMISSION_SETUP) { inclusive = true }
                        launchSingleTop = true
                    }
                }
            )
        }
        
        composable("main") {
            MainScreen(
                onNavigateToLogin = {
                    viewModel.resetState()
                    navController.navigate("login") {
                        popUpTo("main") { inclusive = true }
                    }
                },
                onNavigateToLoginForUpgrade = {
                    viewModel.resetState()
                    navController.navigate("login")
                },
                onNavigateToSubscription = {
                    navController.navigate(Routes.SUBSCRIPTION)
                },
                onNavigateToPrivacy = {
                    navController.navigate(Routes.PRIVACY_POLICY)
                },
                onNavigateToTerms = {
                    navController.navigate(Routes.TERMS_AND_CONDITIONS)
                },
                viewModel = viewModel
            )
        }

        composable(Routes.SUBSCRIPTION) {
            com.reeltrak.app.features.subscription.ui.SubscriptionScreen(
                onNavigateBack = {
                    if (!navController.popBackStack()) {
                        navController.navigate("main") {
                            popUpTo(0) { inclusive = true }
                        }
                    }
                },
                onNavigateToLogin = {
                    viewModel.setPendingSubscriptionAfterLogin(true)
                    navController.navigate("login")
                }
            )
        }

        composable(Routes.PRIVACY_POLICY) {
            PrivacyPolicyScreen(
                onNavigateBack = {
                    navController.popBackStack()
                }
            )
        }

        composable(Routes.TERMS_AND_CONDITIONS) {
            TermsAndConditionsScreen(
                onNavigateBack = {
                    navController.popBackStack()
                }
            )
        }
    }
}
}
