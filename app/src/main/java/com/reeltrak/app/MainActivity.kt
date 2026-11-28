package com.reeltrak.app

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.navigation.compose.rememberNavController
import com.razorpay.PaymentData
import com.razorpay.PaymentResultWithDataListener
import com.reeltrak.app.core.navigation.RootNavigation
import com.reeltrak.app.domain.managers.SubscriptionManager
import com.reeltrak.app.features.auth.LoginViewModel
import com.reeltrak.app.features.auth.StartupAuthState
import dagger.Lazy
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity(), PaymentResultWithDataListener {
    
    @Inject
    lateinit var subscriptionManager: Lazy<SubscriptionManager>

    @Inject
    lateinit var razorpayPurchaseService: com.reeltrak.app.data.services.RazorpaySubscriptionPurchaseServiceImpl

    @Inject
    lateinit var inAppUpdateManager: com.reeltrak.app.core.update.InAppUpdateManager

    @Inject
    lateinit var preferencesRepository: com.reeltrak.app.domain.repository.PreferencesRepository

    @Inject
    lateinit var dayManager: Lazy<com.reeltrak.app.services.tracking.DayManager>

    @Inject
    lateinit var reelNotificationManager: Lazy<com.reeltrak.app.services.notifications.ReelNotificationManager>

    private var subscriptionSyncJob: Job? = null

    private val updateLauncher = registerForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        inAppUpdateManager.handleActivityResult(result.resultCode)
    }

    override fun onPaymentSuccess(razorpayPaymentId: String?, paymentData: PaymentData?) {
        razorpayPurchaseService.onPaymentSuccess(razorpayPaymentId, paymentData)
    }

    override fun onPaymentError(code: Int, response: String?, paymentData: PaymentData?) {
        razorpayPurchaseService.onPaymentError(code, response, paymentData)
    }

    override fun onStart() {
        super.onStart()
        android.util.Log.d("STARTUP_DEBUG", "MainActivity: onStart() called")
        razorpayPurchaseService.attachActivity(this)
    }

    override fun onPause() {
        super.onPause()
        android.util.Log.d("STARTUP_DEBUG", "MainActivity: onPause() called")
    }

    override fun onStop() {
        super.onStop()
        android.util.Log.d("STARTUP_DEBUG", "MainActivity: onStop() called")
    }

    override fun onDestroy() {
        super.onDestroy()
        android.util.Log.d("STARTUP_DEBUG", "MainActivity: onDestroy() called")
        subscriptionSyncJob?.cancel()
        subscriptionSyncJob = null
        razorpayPurchaseService.detachActivity()
    }

    override fun onResume() {
        super.onResume()
        val uid = com.google.firebase.auth.FirebaseAuth.getInstance().currentUser?.uid
        android.util.Log.d("STARTUP_DEBUG", "MainActivity: onResume() called. signedIn=${!uid.isNullOrBlank()}")
        razorpayPurchaseService.attachActivity(this)
        razorpayPurchaseService.onActivityResumed()

        inAppUpdateManager.resumeImmediateUpdateIfInProgress(this, updateLauncher)
        lifecycleScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            dayManager.get().checkDayTransition()
            inAppUpdateManager.checkForUpdate()
            try {
                reelNotificationManager.get().checkAndRecoverPendingEjectionNotification()
            } catch (_: Throwable) {}
        }

        subscriptionSyncJob?.cancel()
        subscriptionSyncJob = lifecycleScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            val currentUser = com.google.firebase.auth.FirebaseAuth.getInstance().currentUser
            if (currentUser == null) {
                android.util.Log.d("STARTUP_DEBUG", "MainActivity: onResume() skipping subscription sync (user not signed in)")
                return@launch
            }

            if (razorpayPurchaseService.isPaymentOrVerificationActive()) {
                android.util.Log.d("STARTUP_DEBUG", "MainActivity: onResume() checkout or verification is active; deferring subscription sync")
                try {
                    withTimeout(60_000L) {
                        razorpayPurchaseService.checkoutState
                            .filter { !razorpayPurchaseService.isPaymentOrVerificationActive() }
                            .first()
                    }
                    android.util.Log.d("STARTUP_DEBUG", "MainActivity: onResume() payment/verification finished; resuming deferred background sync")
                } catch (timeout: TimeoutCancellationException) {
                    android.util.Log.w("STARTUP_DEBUG", "MainActivity: onResume() timed out awaiting checkout/verification; proceeding with sync safety check")
                }
            }

            val activeUser = com.google.firebase.auth.FirebaseAuth.getInstance().currentUser
            if (activeUser == null) {
                android.util.Log.d("STARTUP_DEBUG", "MainActivity: onResume() skipping deferred subscription sync (user signed out)")
                return@launch
            }

            android.util.Log.d("STARTUP_DEBUG", "MainActivity: onResume() triggering background freshness checks")
            val currentStatus = subscriptionManager.get().currentStatus()
            if (currentStatus == com.reeltrak.app.domain.models.SubscriptionStatus.NONE) {
                subscriptionManager.get().ensureSubscription()
            }
            // Validate locally during normal app use; eliminate routine 30s polling on resume.
            // Only request/refresh cryptographic lease when missing or expired.
            val activeToken = subscriptionManager.get().getActiveAuthorizationToken()
            val authManager = subscriptionManager.get().getAppAuthorizationManager()
            if (activeToken == null || (authManager != null && !authManager.verifyToken(activeToken))) {
                subscriptionManager.get().refreshAuthorizationLease()
            }
        }
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.getBooleanExtra("open_counter_appearance", false)) {
            com.reeltrak.app.core.navigation.CounterNavigationChannel.triggerOpenCounterAppearance()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        if (intent?.getBooleanExtra("open_counter_appearance", false) == true) {
            com.reeltrak.app.core.navigation.CounterNavigationChannel.triggerOpenCounterAppearance()
        }
        val uid = com.google.firebase.auth.FirebaseAuth.getInstance().currentUser?.uid
        android.util.Log.d("STARTUP_DEBUG", "MainActivity: onCreate() called. savedInstanceState=${savedInstanceState != null}, signedIn=${!uid.isNullOrBlank()}")
        razorpayPurchaseService.attachActivity(this)

        lifecycleScope.launch {
            preferencesRepository.hasCompletedOnboarding.collect { completed ->
                if (completed) {
                    inAppUpdateManager.checkForUpdate()
                }
            }
        }
        
        setContent {
            val updateStatus by inAppUpdateManager.updateStatus.collectAsStateWithLifecycle()
            // F-012: full-app lock only for mandatory (Play priority >= 4) updates.
            // UPDATE_AVAILABLE (normal priority) leaves the app usable.
            val isUpdateRequired = com.reeltrak.app.core.update.AppUpdatePolicy.isAppLocked(updateStatus)
            
            val loginViewModel: LoginViewModel = hiltViewModel()
            val authState by loginViewModel.startupAuthState.collectAsStateWithLifecycle()
            val isOnboardingNeeded by loginViewModel.isOnboardingNeededFlow.collectAsStateWithLifecycle()

            var isSplashAnimationFinished by androidx.compose.runtime.remember {
                androidx.compose.runtime.mutableStateOf(false)
            }
            var isSplashActive by androidx.compose.runtime.saveable.rememberSaveable {
                androidx.compose.runtime.mutableStateOf(true)
            }
            var shouldWarmUpApp by androidx.compose.runtime.remember {
                androidx.compose.runtime.mutableStateOf(true)
            }

            LaunchedEffect(isOnboardingNeeded) {
                if (isOnboardingNeeded == false) {
                    razorpayPurchaseService.preload(this@MainActivity)
                }
            }

            // Splash stays active as the visual cover until:
            // 1. Fresh installation: Logo animation finishes -> instantly show Onboarding (zero auth delay).
            // 2. Returning installation: Logo animation finishes AND background auth has resolved -> show Dashboard/Login.
            LaunchedEffect(isSplashAnimationFinished, authState, isOnboardingNeeded) {
                if (isSplashAnimationFinished) {
                    if (isOnboardingNeeded == true) {
                        isSplashActive = false
                    } else if (authState != StartupAuthState.CHECKING) {
                        isSplashActive = false
                    }
                }
            }
            
            val appThemeMode by preferencesRepository.appThemeMode.collectAsStateWithLifecycle(initialValue = com.reeltrak.app.domain.models.ThemeMode.SYSTEM)
            val isSystemDark = androidx.compose.foundation.isSystemInDarkTheme()
            val isAppDark = when (appThemeMode) {
                com.reeltrak.app.domain.models.ThemeMode.DARK -> true
                com.reeltrak.app.domain.models.ThemeMode.LIGHT -> false
                com.reeltrak.app.domain.models.ThemeMode.SYSTEM -> isSystemDark
            }
            
            com.reeltrak.app.core.ui.theme.GenesisTheme(darkTheme = isAppDark) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    if (isUpdateRequired) {
                        com.reeltrak.app.features.update.ui.MandatoryUpdateScreen(
                            updateStatus = updateStatus,
                            onUpdateClicked = {
                                inAppUpdateManager.startImmediateUpdate(this@MainActivity, updateLauncher)
                            }
                        )
                    } else {
                        androidx.compose.foundation.layout.Box(modifier = Modifier.fillMaxSize()) {
                            if (shouldWarmUpApp) {
                                val navController = rememberNavController()
                                RootNavigation(
                                    navController = navController,
                                    viewModel = loginViewModel
                                )
                            }

                            androidx.compose.animation.AnimatedVisibility(
                                visible = isSplashActive,
                                enter = androidx.compose.animation.EnterTransition.None,
                                exit = androidx.compose.animation.fadeOut(
                                    animationSpec = androidx.compose.animation.core.tween(durationMillis = 150)
                                )
                            ) {
                                com.reeltrak.app.features.splash.ui.ReFocusSplashScreen(
                                    onSplashFinished = { isSplashAnimationFinished = true }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
