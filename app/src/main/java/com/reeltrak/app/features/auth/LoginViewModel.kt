package com.reeltrak.app.features.auth



import android.content.Context

import android.net.ConnectivityManager

import android.net.NetworkCapabilities

import android.util.Log

import androidx.lifecycle.ViewModel

import androidx.lifecycle.viewModelScope

import com.google.firebase.Firebase

import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.auth
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull

import com.reeltrak.app.core.auth.GoogleAuthException

import com.reeltrak.app.core.auth.GoogleAuthManager

import com.reeltrak.app.core.auth.UserAuthData

import com.reeltrak.app.core.sync.SyncManager

import com.reeltrak.app.domain.models.AccessState

import com.reeltrak.app.domain.models.AccountStatus

import com.reeltrak.app.domain.repository.AccountRepository

import com.reeltrak.app.domain.repository.PreferencesRepository

import dagger.hilt.android.lifecycle.HiltViewModel

import dagger.hilt.android.qualifiers.ApplicationContext

import kotlinx.coroutines.Dispatchers

import kotlinx.coroutines.GlobalScope

import kotlinx.coroutines.Job

import kotlinx.coroutines.NonCancellable

import kotlinx.coroutines.delay

import kotlinx.coroutines.flow.MutableStateFlow

import kotlinx.coroutines.flow.StateFlow

import kotlinx.coroutines.flow.asStateFlow

import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn

import kotlinx.coroutines.launch

import java.time.LocalDate

import java.time.format.DateTimeFormatter

import javax.inject.Inject



import com.reeltrak.app.core.di.ApplicationScope

import com.reeltrak.app.core.di.IoDispatcher

import kotlinx.coroutines.CoroutineDispatcher

import kotlinx.coroutines.CoroutineScope

import kotlinx.coroutines.withContext

import java.util.concurrent.atomic.AtomicBoolean

import androidx.work.WorkManager



enum class StartupAuthState {

    CHECKING,

    AUTHENTICATED,

    FREE_MODE,

    UNAUTHENTICATED

}



sealed class LoginState {

    object Checking : LoginState()

    object Idle : LoginState()

    object Loading : LoginState()

    object AccountRestricted : LoginState()

    object AccountDeleted : LoginState()

    data class PendingDeletion(val userData: UserAuthData, val deletionScheduledFor: Long?) : LoginState()

    data class Success(val userData: UserAuthData) : LoginState()

    object FreeMode : LoginState()

    data class Error(val message: String) : LoginState()

}



@HiltViewModel

class LoginViewModel @Inject constructor(

    @ApplicationContext private val context: Context,

    private val googleAuthManager: GoogleAuthManager,

    private val accountRepository: AccountRepository,

    private val preferencesRepository: PreferencesRepository,

    private val syncManager: SyncManager,

    private val subscriptionManager: com.reeltrak.app.domain.managers.SubscriptionManager,

    private val database: com.reeltrak.app.data.local.database.ReelTrakDatabase,

    private val dayManager: com.reeltrak.app.services.tracking.DayManager,

    private val installationStateManager: com.reeltrak.app.core.installation.InstallationStateManager,

    @ApplicationScope private val applicationScope: CoroutineScope,

    @IoDispatcher private val ioDispatcher: CoroutineDispatcher

) : ViewModel() {



    private val isSigningOut = AtomicBoolean(false)



    private val _startupAuthState = MutableStateFlow<StartupAuthState>(StartupAuthState.CHECKING)

    val startupAuthState: StateFlow<StartupAuthState> = _startupAuthState.asStateFlow()

    private val _isOnboardingNeededFlow = MutableStateFlow<Boolean?>(null)
    val isOnboardingNeededFlow: StateFlow<Boolean?> = _isOnboardingNeededFlow.asStateFlow()



    private val _uiState = MutableStateFlow<LoginState>(LoginState.Checking)

    val uiState: StateFlow<LoginState> = _uiState.asStateFlow()



    private val _pendingSubscriptionAfterLogin = MutableStateFlow(false)

    val pendingSubscriptionAfterLogin: StateFlow<Boolean> = _pendingSubscriptionAfterLogin.asStateFlow()



    private val _showLogoutDialog = MutableStateFlow(false)

    val showLogoutDialog: StateFlow<Boolean> = _showLogoutDialog.asStateFlow()



    private val _showOfflineWarning = MutableStateFlow(false)

    val showOfflineWarning: StateFlow<Boolean> = _showOfflineWarning.asStateFlow()



    private val _isSyncingBeforeLogout = MutableStateFlow(false)

    val isSyncingBeforeLogout: StateFlow<Boolean> = _isSyncingBeforeLogout.asStateFlow()



    private val _logoutSyncError = MutableStateFlow<String?>(null)

    val logoutSyncError: StateFlow<String?> = _logoutSyncError.asStateFlow()



    private val _logoutCountdown = MutableStateFlow(10)

    val logoutCountdown: StateFlow<Int> = _logoutCountdown.asStateFlow()



    private var countdownJob: Job? = null

    private var syncBeforeLogoutJob: Job? = null



    private fun cancelPendingSyncWork() {

        try {

            WorkManager.getInstance(context).cancelUniqueWork("FirebaseSync")

        } catch (e: Exception) {

            Log.w("AuthCrashDebug", "Failed to cancel FirebaseSync work", e)

        }

    }



    private suspend fun performSecureTeardown(@Suppress("UNUSED_PARAMETER") todayStr: String) {

        cancelPendingSyncWork()

        subscriptionManager.getAppAuthorizationManager()?.revokeAuthorization(

            com.reeltrak.app.data.security.authorization.AuthorizationLockReason.NO_AUTHENTICATED_ACCOUNT

        )

        dayManager.switchAccountScope(null)

        preferencesRepository.clearAuthSession()

        dayManager.resetAccountSession()

        clearPendingSubscriptionAfterLogin()

        googleAuthManager.signOut()

    }



    private suspend fun performGhostSessionCleanup() {

        cancelPendingSyncWork()

        subscriptionManager.getAppAuthorizationManager()?.revokeAuthorization(

            com.reeltrak.app.data.security.authorization.AuthorizationLockReason.NO_AUTHENTICATED_ACCOUNT

        )

        dayManager.switchAccountScope(null)

        preferencesRepository.clearAuthSession()

        dayManager.resetAccountSession()

        clearPendingSubscriptionAfterLogin()

        googleAuthManager.signOut()

    }



    private fun isNetworkAvailable(): Boolean {

        val connectivityManager = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager

        val network = connectivityManager?.activeNetwork ?: return false

        val capabilities = connectivityManager.getNetworkCapabilities(network) ?: return false

        return capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)

    }



    init {
        viewModelScope.launch(ioDispatcher) {
            _pendingSubscriptionAfterLogin.value = try {
                context.getSharedPreferences("refocus_nav_state", Context.MODE_PRIVATE)
                    .getBoolean("pending_subscription_after_login", false)
            } catch (_: Exception) {
                false
            }
        }

        viewModelScope.launch(ioDispatcher) {
            preferencesRepository.hasCompletedOnboarding.collect { completed ->
                _isOnboardingNeededFlow.value = if (completed) false else isOnboardingNeeded()
            }
        }

        viewModelScope.launch(ioDispatcher) {

            combine(

                preferencesRepository.authSession,

                preferencesRepository.isFreeMode

            ) { userData, isFree ->

                userData to isFree

            }.collect { (userData, isFree) ->

                if (userData != null) {

                    val currentUi = _uiState.value

                    if (currentUi is LoginState.Success && currentUi.userData.email == userData.email) {

                        Log.d("SUB_DEBUG_AUTH", "User session already active; skipping redundant init check")

                        return@collect

                    }



                    val firebaseUser = awaitFirebaseUserWithGrace()



                    Log.d("SUB_DEBUG_AUTH", "Session restoration check: Firebase user available=${firebaseUser != null}")

                    if (firebaseUser != null) {

                        dayManager.switchAccountScope(firebaseUser.uid)

                        val cachedAccessInfo = accountRepository.getCachedAccountAccessInfo(firebaseUser.uid)

                        if (cachedAccessInfo != null && cachedAccessInfo.accountStatus != AccountStatus.ACTIVE) {

                            applySessionAccessStatus(cachedAccessInfo, userData)

                        } else {

                            // Optimistically restore UI from valid Firebase session + cache while verifying server status concurrently

                            Log.i("RESTORE_TRACE", "app_start")

                            Log.d("SUB_DEBUG_AUTH", "Session restored from local cache; verifying server status & entitlement in background")

                            _uiState.value = LoginState.Success(userData)

                            _startupAuthState.value = StartupAuthState.AUTHENTICATED

                            applicationScope.launch(ioDispatcher) {

                                val accessInfoResult = accountRepository.checkAccountAccessInfo(firebaseUser.uid)

                                val serverInfo = accessInfoResult.getOrNull()

                                if (serverInfo != null && serverInfo.accountStatus != AccountStatus.ACTIVE) {

                                    applySessionAccessStatus(serverInfo, userData)

                                }

                            }

                            applicationScope.launch(ioDispatcher) {

                                executePostLoginSync(firebaseUser.uid)

                            }

                        }

                    } else {

                        // Ghost session: local data exists but Firebase is signed out.

                        Log.w("AuthCrashDebug", "Ghost session detected. Firebase is not authenticated. Preserving local preferences.")

                        applicationScope.launch(ioDispatcher) {

                            withContext(NonCancellable) {

                                performGhostSessionCleanup()

                            }

                        }

                        if (isFree) {

                            Log.i("LoginViewModel", "Restoring deliberate Free Mode state from preferences (ghost session cleaned)")

                            _uiState.value = LoginState.FreeMode

                            _startupAuthState.value = StartupAuthState.FREE_MODE

                        } else {

                            _uiState.value = LoginState.Idle

                            _startupAuthState.value = StartupAuthState.UNAUTHENTICATED

                        }

                    }

                } else if (isFree) {

                    Log.i("LoginViewModel", "Restoring deliberate Free Mode state from preferences")

                    _uiState.value = LoginState.FreeMode

                    _startupAuthState.value = StartupAuthState.FREE_MODE

                } else {

                    _uiState.value = LoginState.Idle

                    _startupAuthState.value = StartupAuthState.UNAUTHENTICATED

                }

            }

        }

    }



    private suspend fun awaitFirebaseUserWithGrace(): FirebaseUser? {
        Firebase.auth.currentUser?.let { return it }
        return withTimeoutOrNull(450L) {
            callbackFlow<FirebaseUser?> {
                val auth = Firebase.auth
                val listener = FirebaseAuth.AuthStateListener { firebaseAuth ->
                    firebaseAuth.currentUser?.let { trySend(it) }
                }
                auth.addAuthStateListener(listener)
                auth.currentUser?.let { trySend(it) }
                awaitClose { auth.removeAuthStateListener(listener) }
            }.firstOrNull { it != null }
        } ?: Firebase.auth.currentUser
    }

    private fun applySessionAccessStatus(
        accessInfo: com.reeltrak.app.domain.models.AccountAccessInfo,
        userData: UserAuthData
    ) {
        when (accessInfo.accountStatus) {
            AccountStatus.RESTRICTED -> {
                Log.w("MasterAccess", "Saved session rejected: account is RESTRICTED.")
                applicationScope.launch(ioDispatcher) {
                    withContext(NonCancellable) {
                        val todayStr = LocalDate.now().format(DateTimeFormatter.ISO_LOCAL_DATE)
                        performSecureTeardown(todayStr)
                    }
                }
                _uiState.value = LoginState.AccountRestricted
                _startupAuthState.value = StartupAuthState.UNAUTHENTICATED
            }
            AccountStatus.DELETED -> {
                Log.w("MasterAccess", "Saved session rejected: account is DELETED.")
                applicationScope.launch(ioDispatcher) {
                    withContext(NonCancellable) {
                        val todayStr = LocalDate.now().format(DateTimeFormatter.ISO_LOCAL_DATE)
                        performSecureTeardown(todayStr)
                    }
                }
                _uiState.value = LoginState.AccountDeleted
                _startupAuthState.value = StartupAuthState.UNAUTHENTICATED
            }
            AccountStatus.PENDING_DELETION -> {
                Log.w("MasterAccess", "Saved session detected PENDING_DELETION.")
                _uiState.value = LoginState.PendingDeletion(userData, accessInfo.deletionScheduledFor)
                _startupAuthState.value = StartupAuthState.UNAUTHENTICATED
            }
            AccountStatus.ACTIVE -> Unit
        }
    }

    private val isPostLoginSyncRunning = java.util.concurrent.atomic.AtomicBoolean(false)

    private var lastSignInTapTimestampMs: Long = 0L



    private suspend fun executePostLoginSync(uid: String) {

        if (!isPostLoginSyncRunning.compareAndSet(false, true)) {

            Log.d("AUTH_PERF", "[AUTH_PERF] Post-login sync already in progress, skipping duplicate call")

            return

        }

        val t0 = android.os.SystemClock.elapsedRealtime()

        val tapTimestampMs = lastSignInTapTimestampMs

        try {

            Log.d("AUTH_PERF", "[AUTH_PERF] executePostLoginSync started")

            Log.i("RESTORE_TRACE", "entitlement_check_start")

            val tSubStart = android.os.SystemClock.elapsedRealtime()

            val accessState = try {

                subscriptionManager.ensureAndAwaitEntitlement()

            } catch (e: Exception) {

                Log.w("AuthCrashDebug", "Failed to ensure and await entitlement during login sync: ${e.message}", e)

                subscriptionManager.currentAccessState()

            }

            val tSubDone = android.os.SystemClock.elapsedRealtime()

            Log.d("AUTH_PERF", "[AUTH_PERF] Stage 6 (Subscription & authorization checks): ${tSubDone - tSubStart}ms (accessState=$accessState)")



            Log.i("RESTORE_TRACE", "entitlement=$accessState")

            val isEntitled = accessState == AccessState.TRIAL || accessState == AccessState.ACTIVE

            Log.i("RESTORE_TRACE", "cloud_sync_allowed=$isEntitled")



            if (isEntitled) {

                // Strict Non-Negotiable Rule 5 & Part 5:

                // Signing in must NOT automatically restore historical data.

                // Historical backups are restored ONLY on explicit user action (e.g. Settings -> Restore).

                val tSyncStart = android.os.SystemClock.elapsedRealtime()

                val restoredGoal = preferencesRepository.defaultDailyLimit.first()

                if (restoredGoal > 0) {

                    dayManager.restoreActiveDailyLimit(restoredGoal)

                }

                val tSyncDone = android.os.SystemClock.elapsedRealtime()

                Log.d("AUTH_PERF", "[AUTH_PERF] Stage 7c (Local preferences active): ${tSyncDone - tSyncStart}ms")

            }

            val totalFinished = android.os.SystemClock.elapsedRealtime()

            val totalPipelineStr = if (tapTimestampMs > 0L) " (Total end-to-end sign-in pipeline: ${totalFinished - tapTimestampMs}ms)" else ""

            Log.d("AUTH_PERF", "[AUTH_PERF] executePostLoginSync finished in ${totalFinished - t0}ms total$totalPipelineStr")

        } finally {

            isPostLoginSyncRunning.set(false)

        }

    }



    fun signIn(

        activityContext: Context? = null,

        tapTimestampMs: Long = android.os.SystemClock.elapsedRealtime()

    ) {

        if (_uiState.value is LoginState.Loading) {

            Log.d("LoginViewModel", "Sign in already in progress, ignoring duplicate tap")

            return

        }



        lastSignInTapTimestampMs = tapTimestampMs



        if (!isNetworkAvailable()) {

            _uiState.value = LoginState.Error("No internet connection. Please check your network and try again.")

            return

        }



        viewModelScope.launch {

            val t0 = tapTimestampMs

            Log.d("AUTH_PERF", "[AUTH_PERF] Google Sign-In initiated")

            try {

                _uiState.value = LoginState.Loading

                val contextToUse = activityContext ?: context

                googleAuthManager.signIn(contextToUse, t0).fold(

                    onSuccess = { userData ->

                        val tAuth = android.os.SystemClock.elapsedRealtime()

                        Log.d("AUTH_PERF", "[AUTH_PERF] Google + Firebase Auth succeeded in ${tAuth - t0}ms")

                        val firebaseUid = Firebase.auth.currentUser?.uid

                        if (firebaseUid != null) {

                            dayManager.switchAccountScope(firebaseUid)

                            val tAccountStart = android.os.SystemClock.elapsedRealtime()

                            val accessInfoResult = accountRepository.checkAccountAccessInfo(firebaseUid)

                            val tAccountDone = android.os.SystemClock.elapsedRealtime()

                            if (accessInfoResult.isFailure) {

                                val err = accessInfoResult.exceptionOrNull()

                                val errClass = err?.javaClass?.simpleName ?: "Unknown"

                                val errCode = (err as? com.google.firebase.firestore.FirebaseFirestoreException)?.code?.name ?: "N/A"

                                Log.e("MasterAccess", "Google login account-access check failed: type=$errClass, code=$errCode")

                                Log.d("AUTH_PERF", "[AUTH_PERF] Stage 5 (Account/profile data resolution): FAILED after ${tAccountDone - tAccountStart}ms (fail-closed)")

                                _uiState.value = LoginState.Error("Unable to verify account access. Please check your internet connection and try again.")

                                return@fold

                            }

                            val accessInfo = accessInfoResult.getOrThrow()

                            Log.d("AUTH_PERF", "[AUTH_PERF] Stage 5 (Account/profile data resolution): ${tAccountDone - tAccountStart}ms (status=${accessInfo.accountStatus})")

                            when (accessInfo.accountStatus) {

                                AccountStatus.RESTRICTED -> {

                                    Log.w("MasterAccess", "Login rejected: account is RESTRICTED.")

                                    applicationScope.launch(ioDispatcher) {

                                        withContext(NonCancellable) {

                                            val todayStr = LocalDate.now().format(DateTimeFormatter.ISO_LOCAL_DATE)

                                            performSecureTeardown(todayStr)

                                        }

                                    }

                                    _uiState.value = LoginState.AccountRestricted

                                    return@fold

                                }

                                AccountStatus.DELETED -> {

                                    Log.w("MasterAccess", "Login rejected: account is DELETED.")

                                    applicationScope.launch(ioDispatcher) {

                                        withContext(NonCancellable) {

                                            val todayStr = LocalDate.now().format(DateTimeFormatter.ISO_LOCAL_DATE)

                                            performSecureTeardown(todayStr)

                                        }

                                    }

                                    _uiState.value = LoginState.AccountDeleted

                                    return@fold

                                }

                                AccountStatus.PENDING_DELETION -> {

                                    Log.w("MasterAccess", "Login detected PENDING_DELETION.")

                                    _uiState.value = LoginState.PendingDeletion(userData, accessInfo.deletionScheduledFor)

                                    return@fold

                                }

                                AccountStatus.ACTIVE -> {

                                    // Proceed to normal flow below

                                }

                            }

                        } else {

                            Log.d("AUTH_PERF", "[AUTH_PERF] Stage 5 (Account/profile data resolution): skipped, no UID")

                        }



                        // Immediate transition to Success state navigates to Dashboard immediately

                        val tNavStart = android.os.SystemClock.elapsedRealtime()

                        _uiState.value = LoginState.Success(userData)

                        _startupAuthState.value = StartupAuthState.AUTHENTICATED

                        val tNavDone = android.os.SystemClock.elapsedRealtime()

                        Log.d("AUTH_PERF", "[AUTH_PERF] Stage 7a (UI navigation to Success state): ${tNavDone - tNavStart}ms (Total tap-to-dashboard time: ${tNavDone - t0}ms)")



                        val tSave = android.os.SystemClock.elapsedRealtime()

                        preferencesRepository.saveAuthSession(userData)

                        preferencesRepository.setFreeMode(false)

                        Log.d("AUTH_PERF", "[AUTH_PERF] Stage 7b (Auth session saved): ${android.os.SystemClock.elapsedRealtime() - tSave}ms")



                        val currentUid = Firebase.auth.currentUser?.uid ?: ""

                        Log.d("SUB_DEBUG_AUTH", "Google sign-in succeeded")



                        // Run non-critical cloud restoration concurrently in background

                        applicationScope.launch(ioDispatcher) {

                            executePostLoginSync(currentUid)

                        }

                    },

                    onFailure = { throwable ->

                        when (throwable) {

                            is GoogleAuthException.UserCancelled -> {

                                // User simply cancelled the account picker; revert to Idle without showing an error banner

                                Log.d("AuthCrashDebug", "User cancelled Google Sign In")

                                _uiState.value = LoginState.Idle

                            }

                            is GoogleAuthException.NoAccountsAvailable -> {

                                Log.w("AuthCrashDebug", "No Google accounts available on device")

                                _uiState.value = LoginState.Error("No Google account found on this device. Please add an account in Android Settings.")

                            }

                            is GoogleAuthException.NetworkError -> {

                Log.e("AuthCrashDebug", "Network error during Google Sign In: ${throwable.javaClass.simpleName}")

                                _uiState.value = LoginState.Error("Network error. Please check your internet connection and try again.")

                            }

                            is GoogleAuthException.ConfigurationError -> {

                Log.e("AuthCrashDebug", "Configuration error during Google Sign In: ${throwable.javaClass.simpleName}")

                                _uiState.value = LoginState.Error("Google Play Services is updating or unavailable. Please try again.")

                            }

                            is GoogleAuthException.FirebaseAuthFailed -> {

                Log.e("AuthCrashDebug", "Firebase auth failed during Google Sign In: ${throwable.javaClass.simpleName}")

                                _uiState.value = LoginState.Error(throwable.message ?: "Authentication failed. Please try again.")

                            }

                            else -> {

                Log.e("AuthCrashDebug", "LoginViewModel: Sign in failed: ${throwable.javaClass.simpleName}")

                                _uiState.value = LoginState.Error(throwable.message?.takeIf { it.isNotBlank() } ?: "Sign in failed. Please try again.")

                            }

                        }

                    }

                )

            } catch (e: Exception) {

                Log.e("AuthCrashDebug", "LoginViewModel: Unexpected exception during sign in: ${e.javaClass.simpleName}")

                _uiState.value = LoginState.Error("An unexpected error occurred during sign in.")

            }

        }

    }







    fun restoreAccount(userData: UserAuthData) {

        viewModelScope.launch {

            val t0 = android.os.SystemClock.elapsedRealtime()

            Log.d("AUTH_PERF", "[AUTH_PERF] restoreAccount initiated")

            _uiState.value = LoginState.Loading

            val cancelResult = accountRepository.cancelAccountDeletion()

            cancelResult.fold(

                onSuccess = {

                    val newUid = Firebase.auth.currentUser?.uid ?: ""

                    dayManager.switchAccountScope(newUid)

                    _uiState.value = LoginState.Success(userData)

                    _startupAuthState.value = StartupAuthState.AUTHENTICATED

                    Log.d("AUTH_PERF", "[AUTH_PERF] Account restored, navigated in ${android.os.SystemClock.elapsedRealtime() - t0}ms")



                    preferencesRepository.saveAuthSession(userData)

                    preferencesRepository.setFreeMode(false)



                    applicationScope.launch(ioDispatcher) {

                        executePostLoginSync(newUid)

                    }

                },

                onFailure = { error ->

                    Log.e("MasterAccess", "Failed to cancel deletion: ${error.javaClass.simpleName}")

                    if (error.message?.contains("410") == true) {

                        applicationScope.launch(ioDispatcher) {

                            withContext(NonCancellable) {

                                val todayStr = LocalDate.now().format(DateTimeFormatter.ISO_LOCAL_DATE)

                                performSecureTeardown(todayStr)

                            }

                        }

                        _uiState.value = LoginState.AccountDeleted

                    } else {

                        _uiState.value = LoginState.Error("Failed to restore account. Please try again.")

                    }

                }

            )

        }

    }



    fun keepScheduledDeletion() {

        applicationScope.launch(ioDispatcher) {

            try {

                withContext(NonCancellable) {

                    val todayStr = LocalDate.now().format(DateTimeFormatter.ISO_LOCAL_DATE)

                    performSecureTeardown(todayStr)

                }

            } catch (e: Exception) {

                Log.w("MasterAccess", "Error signing out on keepScheduledDeletion: ${e.javaClass.simpleName}")

            } finally {

                _uiState.value = LoginState.Idle

                _startupAuthState.value = StartupAuthState.UNAUTHENTICATED

            }

        }

    }



    fun dismissDeletedState() {

        applicationScope.launch(ioDispatcher) {

            try {

                withContext(NonCancellable) {

                    val todayStr = LocalDate.now().format(DateTimeFormatter.ISO_LOCAL_DATE)

                    performSecureTeardown(todayStr)

                }

            } catch (e: Exception) {

                Log.w("MasterAccess", "Error signing out deleted user: ${e.javaClass.simpleName}")

            } finally {

                _uiState.value = LoginState.Idle

                _startupAuthState.value = StartupAuthState.UNAUTHENTICATED

            }

        }

    }



    fun initiateLogout() {

        // Prevent opening duplicate dialog or re-triggering during active flow

        if (_showLogoutDialog.value || isSigningOut.get()) {

            Log.d("AuthCrashDebug", "Logout flow already active, ignoring duplicate initiateLogout call")

            return

        }



        _logoutSyncError.value = null

        _showOfflineWarning.value = false

        _showLogoutDialog.value = true

        _logoutCountdown.value = 10



        // 1. Authoritative 10-second countdown loop (strictly one countdown)

        countdownJob?.cancel()

        countdownJob = viewModelScope.launch {

            for (i in 10 downTo 1) {

                _logoutCountdown.value = i

                delay(1000)

            }

            _logoutCountdown.value = 0

        }



        // 2. Strict manual-only policy: Never automatically upload habit data to the cloud on sign-out.

        // In-memory tracking is flushed directly to local Room DB to preserve local persistence.

        _isSyncingBeforeLogout.value = false

        syncBeforeLogoutJob?.cancel()

        syncBeforeLogoutJob = viewModelScope.launch {

            try {

                dayManager.flushPendingWritesSuspend()

            } catch (e: Exception) {

                Log.w("AuthCrashDebug", "Failed to flush pending writes before logout", e)

            }

        }

    }



    fun retryLogoutSync() {

        _logoutSyncError.value = null

        _showOfflineWarning.value = false

        initiateLogout()

    }



    fun cancelLogout() {

        _showLogoutDialog.value = false

        _showOfflineWarning.value = false

        _logoutSyncError.value = null

        countdownJob?.cancel()

        countdownJob = null

        _logoutCountdown.value = 10

    }



    fun signOut() {

        // Enforce the full 10-second requirement at ViewModel level

        if (_logoutCountdown.value > 0) {

            Log.w("AuthCrashDebug", "signOut rejected: countdown still active (${_logoutCountdown.value}s remaining)")

            return

        }



        if (!isSigningOut.compareAndSet(false, true)) {

            Log.d("AuthCrashDebug", "Sign out already in progress, skipping duplicate call")

            return

        }



        _showLogoutDialog.value = false

        countdownJob?.cancel()

        countdownJob = null



        Log.d("SUB_DEBUG_AUTH", "signOut() initiated")



        applicationScope.launch(ioDispatcher) {

            try {

                // Ensure local memory writes are flushed to disk before teardown

                syncBeforeLogoutJob?.join()

                dayManager.flushPendingWritesSuspend()



                withContext(NonCancellable) {

                    val todayStr = LocalDate.now().format(DateTimeFormatter.ISO_LOCAL_DATE)

                    performSecureTeardown(todayStr)

                    _uiState.value = LoginState.Idle

                    _startupAuthState.value = StartupAuthState.UNAUTHENTICATED

                }

            } catch (e: Exception) {

                Log.e("AuthCrashDebug", "LoginViewModel: Unexpected exception during sign out: ${e.javaClass.simpleName}")

                _uiState.value = LoginState.Error("An error occurred during sign out.")

            } finally {

                isSigningOut.set(false)

            }

        }

    }



    fun dismissRestrictedState() {

        applicationScope.launch(ioDispatcher) {

            try {

                withContext(NonCancellable) {

                    val todayStr = LocalDate.now().format(DateTimeFormatter.ISO_LOCAL_DATE)

                    performSecureTeardown(todayStr)

                }

            } catch (e: Exception) {

                Log.w("MasterAccess", "Error signing out restricted user: ${e.javaClass.simpleName}")

            } finally {

                _uiState.value = LoginState.Idle

                _startupAuthState.value = StartupAuthState.UNAUTHENTICATED

            }

        }

    }



    fun resetState() {

        _uiState.value = LoginState.Idle

    }



    fun setPendingSubscriptionAfterLogin(pending: Boolean) {
        _pendingSubscriptionAfterLogin.value = pending
        try {
            context.getSharedPreferences("refocus_nav_state", Context.MODE_PRIVATE)
                .edit()
                .putBoolean("pending_subscription_after_login", pending)
                .apply()
        } catch (_: Exception) {}
    }

    fun consumePendingSubscriptionAfterLogin(): Boolean {
        val memoryVal = _pendingSubscriptionAfterLogin.value
        val diskVal = try {
            context.getSharedPreferences("refocus_nav_state", Context.MODE_PRIVATE)
                .getBoolean("pending_subscription_after_login", false)
        } catch (_: Exception) { false }
        val wasPending = memoryVal || diskVal
        clearPendingSubscriptionAfterLogin()
        try {
            context.getSharedPreferences("refocus_nav_state", Context.MODE_PRIVATE)
                .edit()
                .remove("pending_subscription_after_login")
                .apply()
        } catch (_: Exception) {}
        return wasPending
    }

    fun clearPendingSubscriptionAfterLogin() {
        _pendingSubscriptionAfterLogin.value = false
        try {
            context.getSharedPreferences("refocus_nav_state", Context.MODE_PRIVATE)
                .edit()
                .remove("pending_subscription_after_login")
                .apply()
        } catch (_: Exception) {}
    }



    fun continueAsFree() {

        Log.i("LoginViewModel", "User opted to continue in deliberate Free Mode")

        clearPendingSubscriptionAfterLogin()

        _uiState.value = LoginState.FreeMode

        _startupAuthState.value = StartupAuthState.FREE_MODE

        viewModelScope.launch {

            preferencesRepository.setFreeMode(true)

        }

    }



    suspend fun isOnboardingNeeded(): Boolean {
        // 1. If explicitly completed in this local installation, onboarding is never needed
        val hasCompleted = preferencesRepository.hasCompletedOnboarding.first()
        if (hasCompleted) return false

        // 2. If the physical installation marker exists in noBackupFilesDir, onboarding was completed
        if (installationStateManager.hasInstallationMarker()) {
            return false
        }

        // 3. Existing installation updated to a newer APK:
        // When updating an existing APK in-place, lastUpdateTime > firstInstallTime.
        // If it's an update AND user has existing local data (firstRunDate > 0 or Room DB data or defaultLimit set),
        // then this is an existing user updating their app. Mark completed and return false.
        val isUpdate = installationStateManager.isAppUpdateOverExistingInstall()
        val firstRun = preferencesRepository.firstRunDate.first()
        val defaultLimit = preferencesRepository.defaultDailyLimit.first()
        val intent = preferencesRepository.dailyIntent.first()
        val hasLocalDbData = try {
            database.dailyReelDataDao.getLatestDailyDataSync() != null
        } catch (_: Exception) {
            false
        }

        if (isUpdate && (firstRun > 0L || hasLocalDbData || defaultLimit > 0 || intent > 0)) {
            Log.d("OnboardingNav", "Existing user update detected (isUpdate=true, hasExistingData=true). Skipping onboarding.")
            preferencesRepository.setHasCompletedOnboarding(true)
            installationStateManager.markInstallationCompleted()
            return false
        }

        // 4. Fresh installation, uninstall & reinstall, or cleared app data:
        // Even if Android Auto Backup restored the Room database or user preferences,
        // this installation has not completed onboarding.
        // Therefore, ALWAYS show onboarding!
        Log.d("OnboardingNav", "Fresh installation / reinstall detected. Onboarding is required.")
        return true
    }
}
