package com.reeltrak.app.services

import android.accessibilityservice.AccessibilityService
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.PowerManager
import android.app.KeyguardManager
import androidx.core.content.ContextCompat
import com.reeltrak.app.domain.repository.PreferencesRepository
import com.reeltrak.app.services.overlay.OverlayStateManager

import com.reeltrak.app.data.security.authorization.AppAuthorizationManager
import com.reeltrak.app.data.security.authorization.AuthorizationState
import com.reeltrak.app.data.local.entity.ReelCountAccountScope
import com.reeltrak.app.services.tracking.SessionManager
import com.reeltrak.app.services.tracking.SessionState
import com.reeltrak.app.services.tracking.InconclusiveSnapshotGate
import com.reeltrak.app.services.tracking.StrictModeEnforcementGate
import com.reeltrak.app.services.tracking.StrictModeEnforcementPolicy
import com.reeltrak.app.services.tracking.CumulativeReelsViewingTimerManager
import com.reeltrak.app.services.tracking.SharedPreferencesReelsTimerStore
import com.reeltrak.app.services.tracking.engine.detector.InstagramDetectorV2
import com.reeltrak.app.services.tracking.engine.detector.YouTubeDetectorV2
import com.reeltrak.app.services.tracking.engine.state.SharedPreferencesHistoryStore
import com.reeltrak.app.services.tracking.engine.state.TransitionLedger
import com.reeltrak.app.services.tracking.engine.state.TransitionAcceptance
import com.reeltrak.app.services.tracking.engine.core.IReelDetector
import com.reeltrak.app.services.tracking.engine.model.DetectionSnapshot
import com.reeltrak.app.services.tracking.engine.model.SemanticFingerprint
import com.reeltrak.app.services.tracking.engine.model.InternalOverlayKind
import com.reeltrak.app.services.accessibility.snapshot.DirectionStateManager
import com.reeltrak.app.services.accessibility.snapshot.DirectionStateSnapshot
import com.reeltrak.app.services.accessibility.snapshot.ScrollDirection
import java.util.UUID
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject

@AndroidEntryPoint
class ReelTrackerService : AccessibilityService() {

    @Inject
    lateinit var preferencesRepository: PreferencesRepository

    @Inject
    lateinit var dayManager: com.reeltrak.app.services.tracking.DayManager

    @Inject
    lateinit var syncManager: com.reeltrak.app.core.sync.SyncManager

    @Inject
    lateinit var subscriptionManager: com.reeltrak.app.domain.managers.SubscriptionManager

    @Inject
    lateinit var accountRepository: com.reeltrak.app.domain.repository.AccountRepository

    @Inject
    lateinit var appAuthorizationManager: AppAuthorizationManager

    @Inject
    lateinit var inAppUpdateManager: com.reeltrak.app.core.update.InAppUpdateManager

    @Inject
    lateinit var notificationManager: com.reeltrak.app.services.notifications.ReelNotificationManager

    @Inject
    lateinit var antiDoomscrollingStateHolder: com.reeltrak.app.services.tracking.AntiDoomscrollingStateHolder

    @Inject
    lateinit var youtubeShortsAntiDoomscrollingStateHolder: com.reeltrak.app.services.tracking.YouTubeShortsAntiDoomscrollingStateHolder

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var processingQueue: LatestStateAnalysisQueue<TrackingAnalysisRequest>? = null
    private val detectorAnalysis = SerializedDetectorAnalysis()
    private val analysisFreshnessGate = AnalysisFreshnessGate()
    private val inconclusiveSnapshotGate = InconclusiveSnapshotGate()
    @Volatile private var transitionDirectionForLedger: DirectionStateSnapshot? = null
    @Volatile private var transitionSnapshotForLedger: DetectionSnapshot? = null
    @Volatile private var transitionCandidateForLedger: SemanticFingerprint? = null

    @Inject
    lateinit var overlayStateManager: OverlayStateManager

    private lateinit var sessionManager: SessionManager
    private val pipelineMutex = kotlinx.coroutines.sync.Mutex()
    private val directionManager = DirectionStateManager()

    // --- V3 ENGINE ---
    private val transitionLedger by lazy {
        TransitionLedger(
            onIncrement = {},
            onHistoricalMatch = {
                val direction = transitionDirectionForLedger
                if (direction?.direction == ScrollDirection.BACKWARD) {
                    Log.d("ReelTrakEngine", "Backward scroll consumed on historical match.")
                    directionManager.onBackwardTransitionConsumed(direction.revision)
                }
            },
            historyStore = SharedPreferencesHistoryStore(this),
            transitionAcceptance = ::incrementProductionCount,
            candidateTransitionAcceptance = ::incrementProductionCountForCandidate,
            onTransitionCommitted = ::applyCommittedTransition,
            coroutineScope = serviceScope,
            dwellThresholdMs = 0L
        )
    }
    private val detectors = listOf<IReelDetector>(
        InstagramDetectorV2(),
        YouTubeDetectorV2()
    )

    @Volatile
    private var isInstagramTrackingEnabled: Boolean = true

    @Volatile
    private var isYouTubeTrackingEnabled: Boolean = true

    private fun findActiveDetector(packageName: String?): IReelDetector? {
        if (packageName.isNullOrBlank()) return null
        return detectors.find { detector ->
            val isEnabled = when (detector) {
                is InstagramDetectorV2 -> isInstagramTrackingEnabled
                is YouTubeDetectorV2 -> isYouTubeTrackingEnabled
                else -> true
            }
            isEnabled && detector.supports(packageName)
        }
    }

    private fun isPlatformTrackingEnabled(packageName: String): Boolean = when (packageName) {
        "com.instagram.android" -> isInstagramTrackingEnabled
        "com.google.android.youtube" -> isYouTubeTrackingEnabled
        else -> true
    }

    private fun handlePlatformDisabled(packageName: String) {
        serviceScope.launch {
            pipelineMutex.withLock {
                // OFF work is asynchronous; a quick subsequent ON invalidates stale OFF work.
                if (!PlatformTrackingTogglePolicy.shouldApplyDisable(isPlatformTrackingEnabled(packageName))) {
                    return@withLock
                }
                val currentTracked = sessionManager.currentApp
                val activeRoot = try { rootInActiveWindow } catch (_: Exception) { null }
                val activePackage = try {
                    activeRoot?.packageName?.toString()
                } catch (_: Exception) {
                    null
                } finally {
                    try { activeRoot?.recycle() } catch (_: Exception) { }
                }
                if (currentTracked == packageName || activePackage == packageName) {
                    inconclusiveSnapshotGate.reset()
                    clearInconclusiveHide()
                    strictEnforcementGate.observe(null)
                    cancelStrictEnforcementCycle(resetGate = true)
                    sessionManager.transitionTo(SessionState.IDLE)
                    overlayStateManager.evaluateVisibility(
                        isOnReels = false,
                        isSystemOverlay = false,
                        isScreenReady = isScreenInteractiveAndUnlocked()
                    )
                }
            }
        }
    }

    private fun handlePlatformEnabled(packageName: String) {
        serviceScope.launch {
            repeat(PLATFORM_ENABLE_ROOT_RETRIES + 1) { attempt ->
                if (!isPlatformTrackingEnabled(packageName)) return@launch
                val root = try { rootInActiveWindow } catch (_: Exception) { null }
                val rootPackage = try {
                    root?.packageName?.toString()
                } catch (_: Exception) {
                    null
                } finally {
                    try { root?.recycle() } catch (_: Exception) { }
                }
                when (PlatformTrackingTogglePolicy.decideEnableRootAction(
                    isEnabled = isPlatformTrackingEnabled(packageName),
                    targetPackage = packageName,
                    rootPackage = rootPackage,
                    isSystemOverlay = ::isSystemOverlay
                )) {
                    EnableRootAction.ANALYZE -> {
                        pipelineMutex.withLock {
                            if (!isPlatformTrackingEnabled(packageName)) return@withLock
                            // Disabled handling can have ended the prior session and cleared
                            // currentApp. The root read above confirmed this app is foreground.
                            sessionManager.updateCurrentApp(packageName)
                            val now = android.os.SystemClock.elapsedRealtime()
                            analysisFreshnessGate.observeEvent(now)
                            processingQueue?.request(TrackingAnalysisRequest(now, directionManager.snapshot()))
                        }
                        return@launch
                    }
                    EnableRootAction.RETRY_ROOT -> {
                        if (attempt < PLATFORM_ENABLE_ROOT_RETRIES) {
                            delay(PLATFORM_ENABLE_ROOT_RETRY_DELAY_MS)
                        }
                    }
                    EnableRootAction.WAIT_FOR_TRACKED_RETURN,
                    EnableRootAction.ABORT_DISABLED -> return@launch
                }
            }
        }
    }
    // -----------------

    private var floatingCounterManager: FloatingCounterManager? = null

    private var hideJob: Job? = null
    private var watchdogJob: Job? = null
    private var overlaySyncJob: Job? = null
    private var inconclusiveHideJob: Job? = null
    private var pendingReanalysisJob: Job? = null
    private var consecutivePendingCount = 0
    private val MAX_PENDING_REANALYSIS_ATTEMPTS = 2
    private val MAX_YOUTUBE_STABILITY_ATTEMPTS = 3
    private val PENDING_REANALYSIS_DELAY_MS = 120L
    private val PLATFORM_ENABLE_ROOT_RETRIES = 2
    private val PLATFORM_ENABLE_ROOT_RETRY_DELAY_MS = 40L
    private val SYSTEM_UI_ROOT_RETRIES = 2
    private val SYSTEM_UI_ROOT_RETRY_DELAY_MS = 40L
    @Volatile private var strictEnforcementJob: Job? = null
    @Volatile private var strictModeRecheckJob: Job? = null
    private val strictEnforcementGate = com.reeltrak.app.services.tracking.StrictModeEnforcementGate()
    internal val reelsViewingTimerManager: CumulativeReelsViewingTimerManager by lazy {
        CumulativeReelsViewingTimerManager(
            persistenceStore = SharedPreferencesReelsTimerStore(this),
            coroutineScope = serviceScope,
            notificationDispatcher = object : com.reeltrak.app.services.tracking.CooldownNotificationDispatcher {
                override fun showIntroductoryNotification() {
                    notificationManager.showCooldownMotivationalNotification(isIntroductory = true, motivationalIndex = 0)
                }
                override fun showMotivationalNotification(index: Int) {
                    notificationManager.showCooldownMotivationalNotification(isIntroductory = false, motivationalIndex = index)
                }
                override fun showEjectionNotification(ejectionType: com.reeltrak.app.services.notifications.EjectionType, ejectionId: String) {
                    notificationManager.showEjectionNotification(ejectionType, ejectionId)
                }
            },
            stateHolder = antiDoomscrollingStateHolder,
            onTriggerEjection = {
                evaluateCurrentStrictModeSurface()
            }
        )
    }
    internal val youtubeShortsViewingTimerManager: CumulativeReelsViewingTimerManager by lazy {
        CumulativeReelsViewingTimerManager(
            persistenceStore = SharedPreferencesReelsTimerStore(this, "strict_mode_youtube_shorts_viewing_timer_prefs"),
            coroutineScope = serviceScope,
            notificationDispatcher = object : com.reeltrak.app.services.tracking.CooldownNotificationDispatcher {
                override fun showIntroductoryNotification() {
                    notificationManager.showCooldownMotivationalNotification(isIntroductory = true, motivationalIndex = 0)
                }
                override fun showMotivationalNotification(index: Int) {
                    notificationManager.showCooldownMotivationalNotification(isIntroductory = false, motivationalIndex = index)
                }
                override fun showEjectionNotification(ejectionType: com.reeltrak.app.services.notifications.EjectionType, ejectionId: String) {
                    notificationManager.showEjectionNotification(ejectionType, ejectionId)
                }
            },
            stateHolder = youtubeShortsAntiDoomscrollingStateHolder,
            onTriggerEjection = {
                evaluateCurrentStrictModeSurface()
            }
        )
    }
    private var lastToastTimeMs = -1L
    private var consecutiveEnforcementAttempts = 0
    private var lastEnforcedSurface: String? = null
    private val TOAST_COOLDOWN_MS = 4_000L
    private val MAX_CONSECUTIVE_BACK_ATTEMPTS = 3

    private var lastScrollFromIndex = -1
    private var wasOverlayOpenLastFrame = false
    private var ytLastSeenFingerprint: SemanticFingerprint? = null
    private var ytStableCount = 0
    private var ytStabilityJob: Job? = null
    private val SCROLL_SETTLING_DELAY_MS = 80L

    @Volatile private var lastEventProcessingTime = 0L
    @Volatile private var lastConfirmedExitTimeMs = 0L
    @Volatile private var isSystemOverlayActive = false
    private val systemOverlayGuardLock = Any()
    private val EVENT_DEBOUNCE_MS = 50L
    private val analysisEventPolicy = AccessibilityAnalysisEventPolicy(EVENT_DEBOUNCE_MS)
    private var lastProcessedDateString: String? = null

    @Volatile private var isStrictModeEnabledCached = false
    @Volatile private var isStrictModeEnforcedInCurrentSession = false
    @Volatile private var isDailyLimitEnabledCached = true

    // Screen state receiver

    private val screenStateReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                Intent.ACTION_SCREEN_OFF -> {
                    Log.d("ReelTrakEngine", "Screen OFF: Forcing INSTANT hide")
                    cancelStrictEnforcementCycle(resetGate = true)
                    reelsViewingTimerManager.onScreenStateChanged(isInteractiveAndUnlocked = false)
                    // IMMEDIATE INTERRUPT: Bypass all queues and locks to hide the window
                    overlayStateManager.updateState { it.copy(isVisible = false, lifecycleState = com.reeltrak.app.services.overlay.OverlayLifecycleState.HIDDEN) }
                    forceVisibilityEvaluation()
                }
                Intent.ACTION_SCREEN_ON, Intent.ACTION_USER_PRESENT -> {
                    Log.d("ReelTrakEngine", "Screen state changed: ${intent.action}")
                    val isReady = isScreenInteractiveAndUnlocked()
                    reelsViewingTimerManager.onScreenStateChanged(isInteractiveAndUnlocked = isReady)
                    forceVisibilityEvaluation()
                    if (isReady) evaluateCurrentStrictModeSurface()
                }
            }
        }
    }

    private fun isScreenInteractiveAndUnlocked(): Boolean {
        val powerManager = getSystemService(Context.POWER_SERVICE) as PowerManager
        val keyguardManager = getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager
        return powerManager.isInteractive && !keyguardManager.isKeyguardLocked
    }

    private fun forceVisibilityEvaluation() {
        val isActive = sessionManager.currentState == SessionState.ACTIVE || sessionManager.currentState == SessionState.ENTERING_REELS || sessionManager.currentState == SessionState.PAUSED
        val isScreenReady = isScreenInteractiveAndUnlocked()

        // If the screen is off or locked, we MUST hide the widget
        if (!isScreenReady) {
            overlayStateManager.evaluateVisibility(isOnReels = false, isSystemOverlay = false, isScreenReady = false)
            if (sessionManager.currentState != SessionState.IDLE) {
                sessionManager.transitionTo(SessionState.IDLE)
            }
        }
    }

    private fun ensureFloatingCounterAttached(resetRetryWindow: Boolean = false) {
        try {
            val manager = floatingCounterManager ?: FloatingCounterManager(
                context = this,
                stateFlow = overlayStateManager.state
            ).also { floatingCounterManager = it }
            if (resetRetryWindow) {
                manager.allowRetryAfterLifecycle()
            } else {
                manager.attach()
            }
        } catch (failure: Exception) {
            // Overlay creation/attachment is best-effort and must never abort event analysis/counting.
            Log.e("OverlayDebug", "Unable to initialize floating counter manager; a later lifecycle/event may retry", failure)
        }
    }

    override fun onCreate() {
        super.onCreate()
        Log.d("STARTUP_DEBUG", "ReelTrackerService: onCreate() called")

        sessionManager = SessionManager(
            onStateChanged = { oldState, newState ->
                handleSessionStateChange(oldState, newState)
            }
        )
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        cancelStrictEnforcementCycle(resetGate = true)
        Log.d("STARTUP_DEBUG", "ReelTrackerService: onServiceConnected() SUCCESS")

        notificationManager.checkAndRecoverPendingEjectionNotification()

        // Reuse an existing manager on repeated connection callbacks. A fresh lifecycle
        // connection reopens the manager's bounded retry window if earlier addView attempts failed.
        ensureFloatingCounterAttached(resetRetryWindow = true)

        // --- Unified Day & Stats Sync ---
        serviceScope.launch {
            combine(
                dayManager.currentDayStats.filterNotNull(),
                subscriptionManager.hasActiveEntitlement
            ) { stats, isEntitled ->
                stats to isEntitled
            }.collect { (stats, isEntitled) ->
                pipelineMutex.withLock {
                    val totalToday = stats.totalReelsCount
                    val currentGoal = if (isEntitled) stats.dailyGoal else 0
                    if (com.reeltrak.app.BuildConfig.DEBUG) {
                        Log.d("COUNTER_DIAG", "[POINT_3_STATE_HOLDER_UPDATE] Updating overlayStateManager count=$totalToday, dailyGoal=$currentGoal, isEntitled=$isEntitled, thread=${Thread.currentThread().name}")
                    }
                    val dateStr = stats.dateString
                    val isDateChanged = lastProcessedDateString != null && dateStr != lastProcessedDateString

                    overlayStateManager.updateState { currentState ->
                        val resolvedCount = if (isDateChanged) totalToday else maxOf(currentState.count, totalToday)
                        currentState.copy(
                            count = resolvedCount,
                            isOverLimit = (currentGoal > 0 && resolvedCount >= currentGoal),
                            dailyGoal = currentGoal
                        )
                    }

                    if (!isStrictModeEnabledCached && isDailyLimitEnabledCached && currentGoal > 0 && totalToday > currentGoal) {
                        notificationManager.showStrictModeOffDailyLimitNotification()
                    }

                    if (isDateChanged) {
                         sessionManager.resetSessionCount()
                         transitionLedger.clearActive()
                         ytStableCount = 0
                         ytLastSeenFingerprint = null
                         ytStabilityJob?.cancel()
                    }
                    lastProcessedDateString = dateStr
                }
            }
        }

        // Observe Strict Mode preference (Strict Mode is strictly restricted to Active Premium / Active Trial users)
        serviceScope.launch {
            combine(
                dayManager.currentDayStats.filterNotNull(),
                subscriptionManager.hasActiveEntitlement
            ) { stats, isEntitled ->
                isEntitled && stats.isStrictModeOn
            }.collect { isStrict ->
                isStrictModeEnabledCached = isStrict
                Log.i("ReelsTimerEnforcement", "[STRICT_MODE_STATE] Collected isStrict=$isStrict, isEntitled=${subscriptionManager.hasActiveEntitlementNow()}")
                reelsViewingTimerManager.setStrictModeEnabled(isStrict)
                youtubeShortsViewingTimerManager.setStrictModeEnabled(isStrict)
                if (isStrict && subscriptionManager.hasActiveEntitlementNow()) {
                    evaluateCurrentStrictModeSurface()
                }
            }
        }

        // Observe Strict Mode custom scrolling & cooldown limits
        serviceScope.launch {
            combine(
                preferencesRepository.strictModeScrollingLimitMinutes,
                preferencesRepository.strictModeCooldownMinutes
            ) { scrollingMin, cooldownMin ->
                scrollingMin to cooldownMin
            }.collect { (scrollingMin, cooldownMin) ->
                reelsViewingTimerManager.updateLimits(scrollingMin, cooldownMin)
                youtubeShortsViewingTimerManager.updateLimits(scrollingMin, cooldownMin)
            }
        }

        // Observe Daily Limit enabled preference
        serviceScope.launch {
            preferencesRepository.isDailyLimitEnabled.collect { isEnabled ->
                isDailyLimitEnabledCached = isEnabled
            }
        }

        // Observe Counter Theme Mode preference
        serviceScope.launch {
            preferencesRepository.counterThemeMode.collect { mode ->
                pipelineMutex.withLock {
                    overlayStateManager.updateState { currentState ->
                        currentState.copy(counterThemeMode = mode)
                    }
                }
            }
        }

        serviceScope.launch {
            preferencesRepository.counterAppearance.collect { appearance ->
                overlayStateManager.updateState { it.copy(counterAppearance = appearance) }
            }
        }
        serviceScope.launch {
            preferencesRepository.waterBubbleEnabled.collect { enabled ->
                overlayStateManager.updateState { it.copy(waterBubbleEnabled = enabled) }
            }
        }

        // Observe Platform Tracking preferences
        serviceScope.launch {
            preferencesRepository.isInstagramTrackingEnabled.collect { enabled ->
                val changed = isInstagramTrackingEnabled != enabled
                isInstagramTrackingEnabled = enabled
                if (changed) {
                    if (!enabled) {
                        handlePlatformDisabled("com.instagram.android")
                    } else {
                        handlePlatformEnabled("com.instagram.android")
                    }
                }
            }
        }
        serviceScope.launch {
            preferencesRepository.isYouTubeTrackingEnabled.collect { enabled ->
                val changed = isYouTubeTrackingEnabled != enabled
                isYouTubeTrackingEnabled = enabled
                if (changed) {
                    if (!enabled) {
                        handlePlatformDisabled("com.google.android.youtube")
                    } else {
                        handlePlatformEnabled("com.google.android.youtube")
                    }
                }
            }
        }

        // Observe App Update availability from Google Play (display only: the
        // floating counter shows "UPDATE"; counting continues - F-012).
        serviceScope.launch {
            inAppUpdateManager.isUpdateAvailable.collect { isAvailable ->
                pipelineMutex.withLock {
                    overlayStateManager.updateState { currentState ->
                        currentState.copy(isUpdateAvailable = isAvailable)
                    }
                }
            }
        }

        // Observe Master Account Status (ACTIVE / RESTRICTED)
        serviceScope.launch {
            accountRepository.accountStatus.collect { status ->
                if (status == com.reeltrak.app.domain.models.AccountStatus.RESTRICTED) {
                    Log.w("ReelTrakEngine", "MASTER_ACCESS: Account is RESTRICTED. Force-hiding floating counter.")
                    overlayStateManager.evaluateVisibility(
                        isOnReels = false,
                        isSystemOverlay = false,
                        isScreenReady = false
                    )
                }
            }
        }

        // Observe Multi-Factor Cryptographic Authorization State transitions
        serviceScope.launch {
            appAuthorizationManager.authorizationState.collect { authState ->
                val targetUid = when (authState) {
                    is AuthorizationState.Authorized -> authState.token.uid
                    is AuthorizationState.FinalSyncGrace -> authState.token.uid
                    else -> appAuthorizationManager.currentUidProvider()
                }
                val expectedScope = ReelCountAccountScope.fromUid(targetUid)
                if (ReelCountAccountScope.current != expectedScope) {
                    Log.i("ReelTrakEngine", "Auto-synchronizing DayManager account scope: current=${ReelCountAccountScope.current}, target=$expectedScope")
                    try {
                        dayManager.switchAccountScope(targetUid)
                    } catch (e: Exception) {
                        Log.e("ReelTrakEngine", "Failed background account scope sync", e)
                    }
                }
                if (authState is AuthorizationState.Authorized) {
                    sessionManager.updateAuthorization(authState.token)
                } else if (authState is AuthorizationState.Tampered) {
                    Log.w("ReelTrakEngine", "AUTHORIZATION_GATE: State is tampered ($authState). Forcing session IDLE, hiding overlay, and draining event queue.")
                    pipelineMutex.withLock {
                        sessionManager.updateAuthorization(null)
                        overlayStateManager.evaluateVisibility(
                            isOnReels = false,
                            isSystemOverlay = false,
                            isScreenReady = false
                        )
                        processingQueue?.clearPending()
                    }
                } else if (authState is AuthorizationState.Locked) {
                    sessionManager.updateAuthorization(null)
                }
            }
        }

        val screenFilter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_USER_PRESENT)
        }
        ContextCompat.registerReceiver(
            this,
            screenStateReceiver,
            screenFilter,
            ContextCompat.RECEIVER_EXPORTED
        )

        // One conflated consumer serializes every tree read and retains the newest pending state.
        val queue = processingQueue ?: LatestStateAnalysisQueue<TrackingAnalysisRequest>(
            scope = serviceScope,
            minimumIntervalMs = 0L,
            retryDelayMs = 25L,
            onFailure = { failure ->
                if (failure == null) {
                    Log.e("PipelineAudit", "Accessibility analysis retry exhausted")
                } else {
                    Log.e("PipelineAudit", "Accessibility analysis failed; retrying once", failure)
                }
            },
            merge = { pending, incoming ->
                if (pending.isScrollTrigger || incoming.isScrollTrigger) {
                    // Retain scroll authorization from the pending or incoming scroll event,
                    // while adopting the newer eventTime or direction if applicable.
                    incoming.copy(
                        isScrollTrigger = true,
                        scrollDeltaY = if (incoming.scrollDeltaY != 0) incoming.scrollDeltaY else pending.scrollDeltaY,
                        fromIndex = if (incoming.fromIndex != -1) incoming.fromIndex else pending.fromIndex
                    )
                } else {
                    incoming
                }
            },
            analyze = ::processLatestUIState
        ).also { processingQueue = it }
        queue.start()
        val initialEventTime = android.os.SystemClock.elapsedRealtime()
        analysisFreshnessGate.observeEvent(initialEventTime)
        queue.request(TrackingAnalysisRequest(
            initialEventTime,
            directionManager.snapshot()
        ))

        if (com.reeltrak.app.BuildConfig.DEBUG) {
            Log.d("OverlayDebug", "OverlayService started (onServiceConnected)")
        }
    }


    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (com.reeltrak.app.BuildConfig.DEBUG) {
            Log.d("PipelineAudit", "1. onAccessibilityEvent received")
        }
        if (event == null) return

        val eventPkg = event.packageName?.toString()
        if (com.reeltrak.app.BuildConfig.DEBUG) {
            Log.d(
                "COUNTER_VISIBILITY",
                "t=${android.os.SystemClock.elapsedRealtime()} stage=accessibility_event " +
                    "eventPackage=$eventPkg eventType=${event.eventType} currentApp=${sessionManager.currentApp} " +
                    "session=${sessionManager.currentState} systemUiGuard=$isSystemOverlayActive"
            )
        }

        // A System UI window can cover a still-valid Reel. Hide immediately while preserving the
        // session and count; queued analyses are rejected by the guard below.
        val isSystemUi = eventPkg != null && isSystemOverlay(eventPkg)
        val isWindowState = event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
        val isVolumeEvent = SystemOverlayVisibilityPolicy.isVolumeEvent(event)
        val isSystemOverlayEvent = SystemOverlayVisibilityPolicy.shouldHandleSystemUiEvent(
            isSystemUiPackage = isSystemUi,
            isWindowStateChanged = isWindowState,
            guardAlreadyActive = isSystemOverlayActive,
            isVolumeEvent = isVolumeEvent
        )

        if (isSystemOverlayEvent) {
            val activeWindowPackage = readActiveWindowPackage()
            if (SystemOverlayVisibilityPolicy.canClearGuardForTrackedForeground(
                    activeWindowPackage = activeWindowPackage,
                    isTrackedPackage = sessionManager::isTrackedApp
                )) {
                // A System UI callback can also report the dismissal edge. The active window is
                // authoritative: if it has returned to Instagram/YouTube, allow fresh analysis.
                setSystemOverlayGuard(false)
                Log.d(
                    "COUNTER_VISIBILITY",
                    "t=${android.os.SystemClock.elapsedRealtime()} stage=system_ui_event_on_tracked_window " +
                        "eventPackage=$eventPkg activeWindowPackage=$activeWindowPackage"
                )
            } else {
                setSystemOverlayGuard(true)
                overlayStateManager.evaluateVisibility(
                    isOnReels = false,
                    isSystemOverlay = true,
                    isScreenReady = isScreenInteractiveAndUnlocked()
                )
                Log.d(
                    "COUNTER_VISIBILITY",
                    "t=${android.os.SystemClock.elapsedRealtime()} stage=system_ui_event_hidden " +
                        "eventPackage=$eventPkg activeWindowPackage=$activeWindowPackage " +
                        "session=${sessionManager.currentState}"
                )
                return
            }
        }

        val isSelf = isSelfApp(eventPkg)

        if (isSystemOverlayActive && eventPkg != null && sessionManager.isTrackedApp(eventPkg)) {
            val activeWindowPackage = readActiveWindowPackage()
            if (SystemOverlayVisibilityPolicy.canClearGuardForTrackedForeground(
                    activeWindowPackage = activeWindowPackage,
                    isTrackedPackage = sessionManager::isTrackedApp
                )) {
                setSystemOverlayGuard(false)
                Log.d(
                    "COUNTER_VISIBILITY",
                    "t=${android.os.SystemClock.elapsedRealtime()} stage=system_ui_guard_cleared " +
                        "eventPackage=$eventPkg activeWindowPackage=$activeWindowPackage"
                )
            } else if (com.reeltrak.app.BuildConfig.DEBUG) {
                Log.d(
                    "COUNTER_VISIBILITY",
                    "t=${android.os.SystemClock.elapsedRealtime()} stage=system_ui_guard_retained " +
                        "eventPackage=$eventPkg activeWindowPackage=$activeWindowPackage"
                )
            }
        }

        // Internal overlay events (Compose layout passes, redraws, touches on the counter)
        // must not alter feed scroll direction.
        if (!isSelf) {
            directionManager.updateDirection(event)
        }

        val eventType = event.eventType
        if (!analysisEventPolicy.isRelevant(eventType)) return

        // Internal overlay non-window-state events (e.g. content change, view focused)
        // do not represent external feed mutations; ignore them to prevent feedback loops.
        if (isSelf && eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            return
        }

        val directionSnapshot = directionManager.snapshot()

        // Attachment retries are isolated from analysis. The manager catches and records its own
        // WindowManager failures; the counting queue below continues independently.
        ensureFloatingCounterAttached()

        val now = android.os.SystemClock.elapsedRealtime()
        val isCriticalEvent = eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
        val isBusy = processingQueue?.isProcessing == true
        val isScroll = (eventType == AccessibilityEvent.TYPE_VIEW_SCROLLED)

        if (analysisEventPolicy.shouldDeferFocusEvent(eventType, now)) {
            scheduleOverlaySynchronization(isScrollTrigger = isScroll)
            return
        }

        if (!isCriticalEvent && isBusy && now - lastEventProcessingTime < EVENT_DEBOUNCE_MS) {
            scheduleOverlaySynchronization(isScrollTrigger = isScroll)
            return // Skip processing to save CPU and maintain 60fps
        }

        lastEventProcessingTime = now
        if (analysisEventPolicy.shouldAdvanceFreshnessGate(
                eventType = eventType,
                eventPackage = eventPkg,
                currentTrackedApp = sessionManager.currentApp,
                isTrackedPackage = sessionManager::isTrackedApp,
                isSelfPackage = ::isSelfApp,
                isSystemOverlay = ::isSystemOverlay
            )) {
            analysisFreshnessGate.observeEvent(now)
        }

        // Unconditionally update session app if it was a window state change
        // We do this immediately on the binder thread to prevent missing fast app switches
        if (eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            val activePkg = if (eventPkg != null && !isSystemOverlay(eventPkg) && !isSelf) {
                // A non-system, non-self window-state event names the newly foreground app. It is stronger
                // departure evidence than a possibly stale active-root result.
                eventPkg
            } else {
                analysisEventPolicy.resolveWindowStatePackage(
                    eventPackage = eventPkg,
                    isTrackedPackage = sessionManager::isTrackedApp,
                    isSelfPackage = ::isSelfApp,
                    rootProvider = { rootInActiveWindow },
                    packageFromRoot = { it.packageName?.toString() },
                    releaseRoot = { it.recycle() }
                )
            }

            // IMMEDIATE VISIBILITY INTERRUPT:
            // If we are definitely NOT in a tracked app, hide the overlay immediately
            // on the Binder thread to ensure <100ms response.
            if (activePkg != null && !sessionManager.isTrackedApp(activePkg)) {
                overlayStateManager.evaluateVisibility(
                    isOnReels = false,
                    isSystemOverlay = false,
                    isScreenReady = isScreenInteractiveAndUnlocked()
                )
                strictEnforcementGate.observe(null)
                cancelStrictEnforcementCycle(resetGate = false)
                reelsViewingTimerManager.onNonReelsSurface(confirmedExit = true)
                processingQueue?.clearPending()
            }

            if (activePkg != null && activePkg != "com.instagram.android") {
                reelsViewingTimerManager.onNonReelsSurface(confirmedExit = true)
            }

            if (activePkg != null) {
                serviceScope.launch {
                    pipelineMutex.withLock {
                        Log.d("PipelineAudit", "updateCurrentApp: $activePkg")
                        sessionManager.updateCurrentApp(activePkg)
                    }
                }
            }

            if (activePkg != null && !sessionManager.isTrackedApp(activePkg)) {
                return
            }

            // If the window state event originated from our own overlay, the active app has already
            // been verified/updated above; skip queueing redundant analysis.
            if (isSelf) {
                return
            }
        }

        val fromIndex = try { event.fromIndex } catch (_: Throwable) { -1 }
        val scrollDeltaY = try {
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) event.scrollDeltaY else 0
        } catch (_: Throwable) { 0 }

        if (fromIndex != -1) {
            lastScrollFromIndex = fromIndex
        }

        // Keep the latest requested UI state; the single consumer serializes tree analysis.
        if (com.reeltrak.app.BuildConfig.DEBUG) {
            Log.d("PipelineAudit", "2. Analysis request $now (isScroll=$isScroll, eventType=$eventType)")
        }
        processingQueue?.request(
            TrackingAnalysisRequest(now, directionSnapshot).copy(
                isScrollTrigger = isScroll,
                eventType = eventType,
                fromIndex = fromIndex,
                scrollDeltaY = scrollDeltaY
            )
        )
    }

    private fun isSelfApp(packageName: String?): Boolean {
        if (packageName == null) return false
        return packageName == this.packageName
    }

    /** Read the active service root first, then fall back to a focused/active window root. */
    private fun readActiveRoot(): AccessibilityNodeInfo? {
        // rootInActiveWindow is the same source used for the detector tree and is often fresher
        // than a retained AccessibilityWindowInfo root after shade dismissal.
        val serviceRoot = try { rootInActiveWindow } catch (_: Exception) { null }
        if (serviceRoot != null) return serviceRoot

        val activeWindow = try {
            windows.firstOrNull { it.isFocused } ?: windows.firstOrNull { it.isActive }
        } catch (_: Exception) {
            null
        }

        if (activeWindow != null) {
            val windowRoot = try {
                activeWindow.root
            } catch (_: Exception) {
                null
            }
            if (windowRoot != null) return windowRoot
        }

        return null
    }

    private fun isVolumeOverlayWindow(
        window: android.view.accessibility.AccessibilityWindowInfo?,
        windowsList: List<android.view.accessibility.AccessibilityWindowInfo>? = null
    ): Boolean {
        if (window == null) return false
        val windowRoot = try { window.root } catch (_: Exception) { null }
        val pkg = try { windowRoot?.packageName?.toString() } catch (_: Exception) { null }
        val cls = try { windowRoot?.className?.toString() } catch (_: Exception) { null }
        val title = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.N) {
            try { window.title?.toString() } catch (_: Exception) { null }
        } else null

        val isVolumeByKeyword = SystemOverlayVisibilityPolicy.isVolumeOverlay(
            packageName = pkg,
            className = cls,
            windowTitle = title
        )
        if (windowRoot != null) {
            try { windowRoot.recycle() } catch (_: Exception) {}
        }
        if (isVolumeByKeyword) return true

        if (windowsList != null) {
            val hasTrackedAppWindow = try {
                windowsList.any { w ->
                    w.type == android.view.accessibility.AccessibilityWindowInfo.TYPE_APPLICATION &&
                    try {
                        val appRoot = w.root
                        val appPkg = appRoot?.packageName?.toString()
                        try { appRoot?.recycle() } catch (_: Exception) {}
                        appPkg != null && sessionManager.isTrackedApp(appPkg)
                    } catch (_: Exception) { false }
                }
            } catch (_: Exception) { false }

            if (hasTrackedAppWindow) {
                val bounds = android.graphics.Rect()
                try { window.getBoundsInScreen(bounds) } catch (_: Exception) {}
                val displayMetrics = resources.displayMetrics
                val screenWidth = displayMetrics.widthPixels
                val screenHeight = displayMetrics.heightPixels

                if (bounds.width() > 0 && bounds.height() > 0 &&
                    (bounds.width() < (screenWidth * 0.85) || bounds.height() < (screenHeight * 0.85))) {
                    return true
                }
            }
        }

        return false
    }

    private fun readActiveWindowPackage(): String? {
        val windowsList = try { windows } catch (_: Exception) { null }
        val appWindowPackage = try {
            windowsList?.firstOrNull { it.type == android.view.accessibility.AccessibilityWindowInfo.TYPE_APPLICATION }
                ?.let { appWin ->
                    val root = appWin.root
                    val pkg = root?.packageName?.toString()
                    try { root?.recycle() } catch (_: Exception) {}
                    pkg
                }
        } catch (_: Exception) { null }

        val activeWindow = try {
            windowsList?.firstOrNull { it.isFocused } ?: windowsList?.firstOrNull { it.isActive }
        } catch (_: Exception) {
            null
        }
        val windowRoot = try {
            activeWindow?.root
        } catch (_: Exception) {
            null
        }
        val activeWindowPackage = if (windowRoot != null) {
            try {
                windowRoot.packageName?.toString()
            } catch (_: Exception) {
                null
            } finally {
                try { windowRoot.recycle() } catch (_: Exception) { }
            }
        } else null

        if (activeWindowPackage != null && isSystemOverlay(activeWindowPackage)) {
            val isVolume = isVolumeOverlayWindow(activeWindow, windowsList)
            if (isVolume && appWindowPackage != null && sessionManager.isTrackedApp(appWindowPackage)) {
                return appWindowPackage
            }
        }

        if (activeWindowPackage != null) return activeWindowPackage

        val root = try { rootInActiveWindow } catch (_: Exception) { null } ?: return null
        return try {
            root.packageName?.toString()
        } catch (_: Exception) {
            null
        } finally {
            try { root.recycle() } catch (_: Exception) { }
        }
    }

    private fun isSystemOverlay(packageName: String?): Boolean {
        if (packageName == null) return false
        return packageName == "com.android.systemui" ||
               packageName.contains("inputmethod", ignoreCase = true) ||
               packageName == "android" ||
               isMotorolaSystemOverlay(packageName)
    }

    private fun isMotorolaSystemOverlay(packageName: String): Boolean {
        return packageName == "com.motorola.gamemode" ||
               packageName == "com.motorola.actions" ||
               packageName == "com.motorola.gesture" ||
               packageName == "com.motorola.motocare" ||
               packageName.startsWith("com.motorola.systemui")
    }

    private fun setSystemOverlayGuard(active: Boolean) {
        synchronized(systemOverlayGuardLock) {
            isSystemOverlayActive = active
        }
    }

    private fun scheduleInconclusiveHide() {
        if (inconclusiveHideJob?.isActive == true) return
        val deadline = inconclusiveSnapshotGate.recoveryDeadlineMs ?: return
        inconclusiveHideJob = serviceScope.launch {
            val remaining = (deadline - android.os.SystemClock.elapsedRealtime()).coerceAtLeast(0L)
            delay(remaining)
            pipelineMutex.withLock {
                if (!inconclusiveSnapshotGate.hasPendingRecovery()) return@withLock
                if (isSystemOverlayActive) return@withLock
                if (!isScreenInteractiveAndUnlocked()) {
                    inconclusiveSnapshotGate.reset()
                    return@withLock
                }

                // Recheck foreground ownership at the deadline. Null/incomplete trees get this
                // single bounded recovery window; a different confirmed app is handled immediately.
                val root = try { rootInActiveWindow } catch (_: Exception) { null }
                val foregroundPackage = try {
                    root?.packageName?.toString()
                } finally {
                    try { root?.recycle() } catch (_: Exception) { }
                }
                if (foregroundPackage == null || sessionManager.isTrackedApp(foregroundPackage)) {
                    inconclusiveSnapshotGate.reset()
                    sessionManager.transitionTo(SessionState.IDLE)
                    overlayStateManager.evaluateVisibility(
                        isOnReels = false,
                        isSystemOverlay = false,
                        isScreenReady = isScreenInteractiveAndUnlocked()
                    )
                } else if (!isSystemOverlay(foregroundPackage)) {
                    inconclusiveSnapshotGate.reset()
                    sessionManager.updateCurrentApp(foregroundPackage)
                    overlayStateManager.evaluateVisibility(
                        isOnReels = false,
                        isSystemOverlay = false,
                        isScreenReady = isScreenInteractiveAndUnlocked()
                    )
                }
            }
        }
    }

    private fun clearInconclusiveHide() {
        inconclusiveHideJob?.cancel()
        inconclusiveHideJob = null
    }

    private suspend fun showConfirmedReelSurface(
        activePackage: String,
        eventTime: Long,
        detector: IReelDetector
    ) {
        pipelineMutex.withLock {
            if (!analysisFreshnessGate.isCurrent(eventTime) || eventTime < lastEventProcessingTime || eventTime < lastConfirmedExitTimeMs) {
                return@withLock
            }
            if (findActiveDetector(activePackage) !== detector) return@withLock

            val freshRoot = try { readActiveRoot() } catch (_: Exception) { null } ?: return@withLock
            val freshPackage = try {
                freshRoot.packageName?.toString()
            } catch (_: Exception) {
                null
            }
            try { freshRoot.recycle() } catch (_: Exception) { }

            if (isSystemOverlay(freshPackage)) {
                setSystemOverlayGuard(true)
                overlayStateManager.evaluateVisibility(
                    isOnReels = false,
                    isSystemOverlay = true,
                    isScreenReady = isScreenInteractiveAndUnlocked()
                )
                return@withLock
            }
            if (freshPackage != activePackage || !sessionManager.isTrackedApp(freshPackage)) return@withLock

            val guardAllowsSurface = synchronized(systemOverlayGuardLock) {
                if (isSystemOverlayActive) isSystemOverlayActive = false
                !isSystemOverlayActive
            }
            if (!guardAllowsSurface) return@withLock
            if (SystemOverlayVisibilityPolicy.shouldReconcileTrackedApp(
                    currentApp = sessionManager.currentApp,
                    confirmedRootPackage = freshPackage,
                    isTrackedPackage = sessionManager::isTrackedApp
                )
            ) {
                sessionManager.updateCurrentApp(freshPackage)
            }

            // A positive spatial anchor is sufficient to show the counter. Metadata remains
            // responsible for COMMITTED/PENDING and ledger eligibility after this callback.
            sessionManager.recordSuccessfulDetection()
            overlayStateManager.updateState {
                it.copy(confidence = 100, screenClassification = detector.platformName)
            }
            val isScreenReady = isScreenInteractiveAndUnlocked()
            overlayStateManager.evaluateVisibility(
                isOnReels = isScreenReady,
                isSystemOverlay = false,
                isScreenReady = isScreenReady
            )
            if (com.reeltrak.app.BuildConfig.DEBUG) {
                Log.d(
                    "COUNTER_VISIBILITY",
                    "t=${android.os.SystemClock.elapsedRealtime()} stage=surface_anchor_visible " +
                        "activeRootPackage=$freshPackage eventTime=$eventTime session=${sessionManager.currentState}"
                )
            }
        }
    }

    private suspend fun hideConfirmedNonReelSurface(
        activePackage: String,
        eventTime: Long,
        detector: IReelDetector
    ) {
        pipelineMutex.withLock {
            if (!analysisFreshnessGate.isCurrent(eventTime) || eventTime < lastEventProcessingTime || eventTime < lastConfirmedExitTimeMs) {
                return@withLock
            }
            if (findActiveDetector(activePackage) !== detector) return@withLock

            lastConfirmedExitTimeMs = maxOf(lastConfirmedExitTimeMs, eventTime)
            lastEventProcessingTime = maxOf(lastEventProcessingTime, eventTime)
            inconclusiveSnapshotGate.reset()
            clearInconclusiveHide()
            consecutivePendingCount = 0
            pendingReanalysisJob?.cancel()
            pendingReanalysisJob = null

            if (activePackage == "com.instagram.android") {
                reelsViewingTimerManager.onNonReelsSurface(confirmedExit = true)
            }

            sessionManager.transitionTo(SessionState.IDLE)
            overlayStateManager.updateState {
                it.copy(
                    confidence = 0,
                    screenClassification = detector.platformName
                )
            }
            overlayStateManager.evaluateVisibility(
                isOnReels = false,
                isSystemOverlay = false,
                isScreenReady = isScreenInteractiveAndUnlocked()
            )
            if (com.reeltrak.app.BuildConfig.DEBUG) {
                Log.d(
                    "COUNTER_VISIBILITY",
                    "t=${android.os.SystemClock.elapsedRealtime()} stage=confirmed_non_reel_surface_hidden " +
                        "activeRootPackage=$activePackage eventTime=$eventTime session=${sessionManager.currentState}"
                )
            }
        }
    }

    private suspend fun processLatestUIState(request: TrackingAnalysisRequest): Boolean {
            val eventTime = request.eventTime
            if (com.reeltrak.app.BuildConfig.DEBUG) {
                Log.d("PipelineAudit", "4. processLatestUIState entered for $eventTime (isScroll=${request.isScrollTrigger})")
            }

            // Scroll settling delay (historical 80ms baseline):
            // Allows the ViewPager2/RecyclerView to settle before capturing rootInActiveWindow.
            if (request.isScrollTrigger) {
                val now = android.os.SystemClock.elapsedRealtime()
                val elapsed = now - eventTime
                if (elapsed in 0 until SCROLL_SETTLING_DELAY_MS) {
                    delay(SCROLL_SETTLING_DELAY_MS - elapsed)
                }
            }

            // Throttling: If this event arrived while we were already processing a more recent one,
            // we can safely skip it to maintain performance and avoid redundant BFS walks.
            if (!analysisFreshnessGate.isCurrent(eventTime)) {
                if (com.reeltrak.app.BuildConfig.DEBUG) {
                    Log.d("PipelineAudit", "Skipping stale event: $eventTime < $lastEventProcessingTime")
                }
                return true
            }

            val tBeforeRoot = android.os.SystemClock.elapsedRealtime()
            var rootNode = try { rootInActiveWindow } catch (e: Exception) { null } ?: try { readActiveRoot() } catch (e: Exception) { null }
            var retryCount = 0
            while (rootNode == null && retryCount < 2) {
                retryCount++
                delay(40)
                rootNode = try { rootInActiveWindow } catch (e: Exception) { null } ?: try { readActiveRoot() } catch (e: Exception) { null }
            }
            if (rootNode == null) {
                inconclusiveSnapshotGate.markInconclusive(eventTime)
                scheduleInconclusiveHide()
                return false
            }
            val rootNodeIdentity = System.identityHashCode(rootNode)
            if (com.reeltrak.app.BuildConfig.DEBUG) {
                Log.d("PipelineAudit", "5. rootNode acquired [id: $rootNodeIdentity] (retries: $retryCount)")
            }
            val tAfterRoot = android.os.SystemClock.elapsedRealtime()

            // Record IPC latency for diagnostic monitoring
            com.reeltrak.app.services.accessibility.DiagnosticsManager.recordRootIpcDuration(tAfterRoot - tBeforeRoot, false)

            try {
                var activePackage = rootNode.packageName?.toString() ?: ""
                if (com.reeltrak.app.BuildConfig.DEBUG) {
                    Log.d(
                        "COUNTER_VISIBILITY",
                        "t=${android.os.SystemClock.elapsedRealtime()} stage=active_root " +
                            "activeRootPackage=$activePackage currentApp=${sessionManager.currentApp} " +
                            "session=${sessionManager.currentState} systemUiGuard=$isSystemOverlayActive"
                    )
                }
                val isVolumeRoot = SystemOverlayVisibilityPolicy.isVolumeOverlay(
                    packageName = activePackage,
                    className = rootNode.className,
                    contentDescription = rootNode.contentDescription
                ) || (isSystemOverlay(activePackage) && sessionManager.currentApp != null && sessionManager.isTrackedApp(sessionManager.currentApp!!))

                if (SystemOverlayVisibilityPolicy.shouldHideForActiveRoot(
                        activePackage,
                        isVolumeRoot,
                        ::isSystemOverlay
                    ) && !isSystemOverlayActive) {
                    setSystemOverlayGuard(true)
                    overlayStateManager.evaluateVisibility(
                        isOnReels = false,
                        isSystemOverlay = true,
                        isScreenReady = isScreenInteractiveAndUnlocked()
                    )
                    Log.d(
                        "COUNTER_VISIBILITY",
                        "t=${android.os.SystemClock.elapsedRealtime()} stage=active_system_root_hidden " +
                            "activeRootPackage=$activePackage currentApp=${sessionManager.currentApp} " +
                            "session=${sessionManager.currentState} systemUiGuard=$isSystemOverlayActive"
                    )
                    return true
                }

                // A guard can outlive a shade/Quick Settings transition if the focused-window
                // lookup was stale. Retry fresh focused/active roots a bounded number of times,
                // then reconcile the session app and clear the guard only after a second root
                // confirmation while holding the guard lock.
                if (isSystemOverlayActive) {
                    if (sessionManager.isTrackedApp(activePackage)) {
                        setSystemOverlayGuard(false)
                        Log.d(
                            "COUNTER_VISIBILITY",
                            "t=${android.os.SystemClock.elapsedRealtime()} stage=system_ui_guard_cleared_from_active_root " +
                                "activeRootPackage=$activePackage session=${sessionManager.currentState}"
                        )
                    } else {
                        var recoveredRoot: AccessibilityNodeInfo? = null
                    var recoveredPackage: String? = null
                    var lastObservedPackage: String? = null
                    for (attempt in 0..SYSTEM_UI_ROOT_RETRIES) {
                        val candidateRoot = try { readActiveRoot() } catch (_: Exception) { null }
                        val candidatePackage = try {
                            candidateRoot?.packageName?.toString()
                        } catch (_: Exception) {
                            null
                        }
                        lastObservedPackage = candidatePackage
                        if (SystemOverlayVisibilityPolicy.decideGuardedAnalysis(
                                guardActive = true,
                                freshRootPackage = candidatePackage,
                                isTrackedPackage = sessionManager::isTrackedApp
                            ) == SystemOverlayVisibilityPolicy.GuardAnalysisDecision.CLEAR_AND_ANALYZE
                        ) {
                            val confirmed = pipelineMutex.withLock {
                                synchronized(systemOverlayGuardLock) {
                                    val finalRoot = try { readActiveRoot() } catch (_: Exception) { null }
                                    val finalPackage = try {
                                        finalRoot?.packageName?.toString()
                                    } catch (_: Exception) {
                                        null
                                    }
                                    if (finalPackage != null && sessionManager.isTrackedApp(finalPackage)) {
                                        // Reconcile the session against the same confirmed root
                                        // before releasing the guard or allowing detector work.
                                        sessionManager.updateCurrentApp(finalPackage)
                                        isSystemOverlayActive = false
                                        recoveredPackage = finalPackage
                                        finalRoot
                                    } else {
                                        try { finalRoot?.recycle() } catch (_: Exception) { }
                                        null
                                    }
                                }
                            }
                            if (confirmed != null) {
                                if (candidateRoot !== confirmed) {
                                    try { candidateRoot?.recycle() } catch (_: Exception) { }
                                }
                                recoveredRoot = confirmed
                                break
                            }
                        }
                        try { candidateRoot?.recycle() } catch (_: Exception) { }
                        if (attempt < SYSTEM_UI_ROOT_RETRIES) delay(SYSTEM_UI_ROOT_RETRY_DELAY_MS)
                    }

                    val usableRecoveredRoot = recoveredRoot
                    val usableRecoveredPackage = recoveredPackage
                    if (usableRecoveredRoot != null && usableRecoveredPackage != null) {
                        if (usableRecoveredRoot !== rootNode) {
                            try { rootNode.recycle() } catch (_: Exception) { }
                            rootNode = usableRecoveredRoot
                        }
                        activePackage = usableRecoveredPackage
                        if (com.reeltrak.app.BuildConfig.DEBUG) {
                            Log.d(
                                "COUNTER_VISIBILITY",
                                "t=${android.os.SystemClock.elapsedRealtime()} stage=system_ui_guard_recovered_from_fresh_root " +
                                    "activeRootPackage=$activePackage session=${sessionManager.currentState}"
                            )
                        }
                    } else {
                        overlayStateManager.evaluateVisibility(
                            isOnReels = false,
                            isSystemOverlay = true,
                            isScreenReady = isScreenInteractiveAndUnlocked()
                        )
                        if (com.reeltrak.app.BuildConfig.DEBUG) {
                            Log.d(
                                "COUNTER_VISIBILITY",
                                "t=${android.os.SystemClock.elapsedRealtime()} stage=analysis_blocked_by_system_ui " +
                                    "activeRootPackage=$activePackage freshRootPackage=$lastObservedPackage " +
                                    "session=${sessionManager.currentState}"
                            )
                        }
                        return true
                    }
                    }
                }

                // The root selected for detection is the foreground authority for this request.
                // Reconcile stale/null session identity under the mutex before later mismatch gates.
                if (sessionManager.isTrackedApp(activePackage)) {
                    val reconciled = pipelineMutex.withLock {
                        if (isSystemOverlayActive) {
                            false
                        } else {
                            if (SystemOverlayVisibilityPolicy.shouldReconcileTrackedApp(
                                    currentApp = sessionManager.currentApp,
                                    confirmedRootPackage = activePackage,
                                    isTrackedPackage = sessionManager::isTrackedApp
                                )
                            ) {
                                sessionManager.updateCurrentApp(activePackage)
                            }
                            true
                        }
                    }
                    if (!reconciled) return true
                }
                // Lifecycle 2: V3 Engine Pipeline
                val detector = findActiveDetector(activePackage)
                Log.d("STARTUP_DEBUG", "ReelTrackerService: activePackage='$activePackage', matchedDetector=${detector?.javaClass?.simpleName}")
                if (detector != null) {
                    // Performing BFS analysis
                    val detectedSnapshot = detectorAnalysis.run {
                        detector.analyzeWithSurfaceConfirmation(
                            rootNode = rootNode,
                            onSurfaceConfirmed = {
                                showConfirmedReelSurface(activePackage, eventTime, detector)
                            },
                            onNonReelSurfaceConfirmed = {
                                hideConfirmedNonReelSurface(activePackage, eventTime, detector)
                            }
                        )
                    }
                        .copy(feedTransitionToken = request.direction.feedTransitionToken)
                        .copy(inForwardGesture = request.direction.inForwardGesture)
                    // A repeated read of the same event is not independent departure evidence.
                    val isOverlayClosing = CounterSurfacePolicy.isOverlayClosingTransition(
                        detectedSnapshot,
                        sessionManager.currentState
                    )
                    val snapshot = inconclusiveSnapshotGate.resolve(
                        detectedSnapshot,
                        eventTime,
                        isClosingTransition = isOverlayClosing
                    )
                    if (snapshot == null) {
                        scheduleInconclusiveHide()
                        return false
                    }
                    clearInconclusiveHide()
                    Log.d("STARTUP_DEBUG", "ReelTrackerService: snapshot produced: platform=${snapshot.platform}, classification=${snapshot.classification}, isInternalOverlay=${snapshot.isInternalOverlay}")
                    if (com.reeltrak.app.BuildConfig.DEBUG) {
                        Log.d(
                            "COUNTER_VISIBILITY",
                            "t=${android.os.SystemClock.elapsedRealtime()} stage=detector_result " +
                                "activeRootPackage=$activePackage classification=${snapshot.classification} " +
                                "overlayKind=${snapshot.internalOverlayKind} currentApp=${sessionManager.currentApp} " +
                                "session=${sessionManager.currentState} systemUiGuard=$isSystemOverlayActive"
                        )
                    }

                    pipelineMutex.withLock {
                        // Drop a result if a newer event arrived while its root/tree was being read.
                        if (!analysisFreshnessGate.isCurrent(eventTime) || eventTime < lastConfirmedExitTimeMs) return true
                        if (findActiveDetector(activePackage) !== detector) return true

                        // Metadata extraction can outlast a foreground switch. Reconfirm the root
                        // before applying visibility, then reconcile the session identity under
                        // this mutex so an earlier asynchronous window-state update cannot reject
                        // a valid snapshot from the current tracked app.
                        var foregroundPackage = activePackage
                        val isSnapshotDemonstrablyValid = !isSystemOverlayActive &&
                            sessionManager.currentApp == activePackage &&
                            (snapshot.isCommitted || snapshot.isPending || snapshot.isInternalOverlay || snapshot.hasConfirmedNonReelSurface)

                        if (!isSnapshotDemonstrablyValid) {
                            var confirmedRoot = try { readActiveRoot() } catch (_: Exception) { null }

                        var rootReadAttempt = 0
                        while (confirmedRoot == null && rootReadAttempt < SYSTEM_UI_ROOT_RETRIES) {
                            rootReadAttempt++
                            delay(SYSTEM_UI_ROOT_RETRY_DELAY_MS)
                            confirmedRoot = try { readActiveRoot() } catch (_: Exception) { null }
                        }
                        val confirmedPackage = try {
                            confirmedRoot?.packageName?.toString()
                        } catch (_: Exception) {
                            null
                        } finally {
                            try { confirmedRoot?.recycle() } catch (_: Exception) { }
                        }
                        if (confirmedPackage == null) return true
                        if (isSystemOverlay(confirmedPackage)) {
                            setSystemOverlayGuard(true)
                            overlayStateManager.evaluateVisibility(
                                isOnReels = false,
                                isSystemOverlay = true,
                                isScreenReady = isScreenInteractiveAndUnlocked()
                            )
                            return true
                        }
                        foregroundPackage = confirmedPackage
                        }
                        val guardAllowsAnalysis = synchronized(systemOverlayGuardLock) {
                            if (!isSystemOverlayActive) {
                                true
                            } else {
                                // A System UI event may have arrived during metadata extraction.
                                // Re-read under the guard lock; only a tracked root can recover it.
                                val guardRoot = try { readActiveRoot() } catch (_: Exception) { null }
                                val guardPackage = try {
                                    guardRoot?.packageName?.toString()
                                } catch (_: Exception) {
                                    null
                                } finally {
                                    try { guardRoot?.recycle() } catch (_: Exception) { }
                                }
                                if (guardPackage != null && sessionManager.isTrackedApp(guardPackage)) {
                                    foregroundPackage = guardPackage
                                    isSystemOverlayActive = false
                                    true
                                } else {
                                    false
                                }
                            }
                        }
                        if (!guardAllowsAnalysis) {
                            overlayStateManager.evaluateVisibility(
                                isOnReels = false,
                                isSystemOverlay = true,
                                isScreenReady = isScreenInteractiveAndUnlocked()
                            )
                            return true
                        }
                        if (foregroundPackage != activePackage) {
                            if (sessionManager.isTrackedApp(foregroundPackage)) {
                                sessionManager.updateCurrentApp(foregroundPackage)
                                val now = android.os.SystemClock.elapsedRealtime()
                                analysisFreshnessGate.observeEvent(now)
                                processingQueue?.request(TrackingAnalysisRequest(now, directionManager.snapshot()))
                            } else {
                                sessionManager.updateCurrentApp(foregroundPackage)
                                overlayStateManager.evaluateVisibility(
                                    isOnReels = false,
                                    isSystemOverlay = false,
                                    isScreenReady = isScreenInteractiveAndUnlocked()
                                )
                            }
                            return true
                        }
                        if (!sessionManager.isTrackedApp(foregroundPackage)) return true
                        if (SystemOverlayVisibilityPolicy.shouldReconcileTrackedApp(
                                currentApp = sessionManager.currentApp,
                                confirmedRootPackage = foregroundPackage,
                                isTrackedPackage = sessionManager::isTrackedApp
                            )
                        ) {
                            sessionManager.updateCurrentApp(foregroundPackage)
                        }

                        if (isSystemOverlayActive) return true

                        val currentForegroundApp = sessionManager.currentApp
                        if (currentForegroundApp != null && (currentForegroundApp != activePackage || !sessionManager.isTrackedApp(currentForegroundApp))) {
                            return true
                        }

                        // --- VISIBILITY HARDENING: Internal Overlay Logic ---
                        // Rule 1: We are "Active" if COMMITTED, PENDING, or an INTERNAL_OVERLAY (but only if already in a session).
                        val isInternalOverlay = CounterSurfacePolicy.isPreservingReelOverlay(
                            snapshot,
                            sessionManager.currentState
                        )

                        val isOverlayClosingTransition = CounterSurfacePolicy.isOverlayClosingTransition(
                            snapshot,
                            sessionManager.currentState
                        )

                        val isActiveScreen = snapshot.isCommitted || snapshot.isPending || isInternalOverlay || isOverlayClosingTransition || snapshot.isExcludedAd
                        val shouldShowCounter = isActiveScreen &&
                            (!isInternalOverlay || CounterSurfacePolicy.shouldShowCounterForOverlay(snapshot.internalOverlayKind))

                        val isInstagram = snapshot.platform == "Instagram" && activePackage == "com.instagram.android"
                        // 1. First record detection so SessionManager transitions to ACTIVE
                        if (snapshot.isCommitted || snapshot.isPending) {
                            inconclusiveSnapshotGate.reset()
                            clearInconclusiveHide()
                            sessionManager.recordSuccessfulDetection()
                            if (isInstagram && isScreenInteractiveAndUnlocked()) {
                                Log.i("ReelsTimerEnforcement", "[POSITIVE_REELS_DETECTION] Positive Instagram Reels detection (committed=${snapshot.isCommitted}, pending=${snapshot.isPending})")
                                reelsViewingTimerManager.onReelsViewerActive()
                                antiDoomscrollingStateHolder.onDailyViewingStarted()
                            } else if (snapshot.platform == "YouTube" && isScreenInteractiveAndUnlocked()) {
                                youtubeShortsViewingTimerManager.onReelsViewerActive()
                                youtubeShortsAntiDoomscrollingStateHolder.onDailyViewingStarted()
                            }
                        } else if (isInternalOverlay) {
                            inconclusiveSnapshotGate.reset()
                            clearInconclusiveHide()
                            // Keep session alive but block counting
                            sessionManager.transitionTo(SessionState.PAUSED)
                            ytStableCount = 0
                            ytStabilityJob?.cancel()
                            if (isInstagram) {
                                reelsViewingTimerManager.onInternalOverlayActive()
                            } else if (snapshot.platform == "YouTube") {
                                youtubeShortsViewingTimerManager.onInternalOverlayActive()
                            }
                        } else if (isOverlayClosingTransition) {
                            // Overlay closing transition: screen is restoring Reel surface. Retain PAUSED state.
                            inconclusiveSnapshotGate.markInconclusive(eventTime)
                            scheduleInconclusiveHide()
                        } else if (snapshot.isExcludedAd) {
                            // User is still on the Reels/Shorts surface viewing an advertisement.
                            // Preserve active session and counter visibility, but do not count the ad.
                            inconclusiveSnapshotGate.reset()
                            clearInconclusiveHide()
                            ytStableCount = 0
                            ytLastSeenFingerprint = null
                            ytStabilityJob?.cancel()
                            if (sessionManager.currentState != SessionState.ACTIVE) {
                                sessionManager.transitionTo(SessionState.ACTIVE)
                            }
                        } else if (snapshot.isDiscarded) {
                            if (snapshot.hasConfirmedNonReelSurface) {
                                lastConfirmedExitTimeMs = maxOf(lastConfirmedExitTimeMs, eventTime)
                            }
                            inconclusiveSnapshotGate.reset()
                            clearInconclusiveHide()
                            // We are in Instagram/YouTube but NOT on a Reel or an Internal Overlay (e.g. Feed)
                            // Transition to IDLE to hide widget and end session.
                            sessionManager.transitionTo(SessionState.IDLE)
                            ytStableCount = 0
                            ytLastSeenFingerprint = null
                            ytStabilityJob?.cancel()
                            if (isInstagram) {
                                reelsViewingTimerManager.onNonReelsSurface(confirmedExit = snapshot.hasConfirmedNonReelSurface || snapshot.isDiscarded)
                                if (snapshot.hasConfirmedNonReelSurface || snapshot.isDiscarded) {
                                    antiDoomscrollingStateHolder.onDailyViewingPaused()
                                }
                            } else if (snapshot.platform == "YouTube") {
                                youtubeShortsViewingTimerManager.onNonReelsSurface(confirmedExit = snapshot.hasConfirmedNonReelSurface || snapshot.isDiscarded)
                                if (snapshot.hasConfirmedNonReelSurface || snapshot.isDiscarded) {
                                    youtubeShortsAntiDoomscrollingStateHolder.onDailyViewingPaused()
                                }
                            }
                        }

                        // Bounded re-analysis for PENDING snapshots (metadata delayed)
                        if (snapshot.isPending) {
                            if (consecutivePendingCount < MAX_PENDING_REANALYSIS_ATTEMPTS) {
                                consecutivePendingCount++
                                pendingReanalysisJob?.cancel()
                                val wasScrollAuthorized = request.isScrollTrigger || request.direction.inForwardGesture
                                val pendingDirection = request.direction
                                pendingReanalysisJob = serviceScope.launch(Dispatchers.Default) {
                                    delay(PENDING_REANALYSIS_DELAY_MS)
                                    val now = android.os.SystemClock.elapsedRealtime()
                                    processingQueue?.request(
                                        TrackingAnalysisRequest(
                                            eventTime = now,
                                            direction = pendingDirection,
                                            isScrollTrigger = wasScrollAuthorized
                                        )
                                    )
                                }
                            }
                        } else if (snapshot.isCommitted || (snapshot.isDiscarded && !isOverlayClosingTransition)) {
                            consecutivePendingCount = 0
                            pendingReanalysisJob?.cancel()
                            pendingReanalysisJob = null
                        }

                        // 2. Update Global Overlay State
                        overlayStateManager.updateState {
                            it.copy(
                                confidence = if (isActiveScreen) 100 else 0,
                                screenClassification = snapshot.platform
                            )
                        }

                        // 3. Evaluate Overlay Visibility (Will now see SessionState.ACTIVE or PAUSED)
                        val isScreenReady = isScreenInteractiveAndUnlocked()
                        Log.d("STARTUP_DEBUG", "ReelTrackerService: evaluating visibility shouldShowCounter=${shouldShowCounter && isScreenReady}, sessionState=${sessionManager.currentState}, isScreenReady=$isScreenReady")
                        overlayStateManager.evaluateVisibility(
                            isOnReels = shouldShowCounter && isScreenReady,
                            isSystemOverlay = (activePackage == "com.android.systemui" && !isVolumeRoot),
                            isScreenReady = isScreenReady
                        )

                        // 4. Drive the Transition Ledger
                        // Rule 2: NEVER process increments while in an internal overlay.
                        if (!isInternalOverlay &&
                            (sessionManager.currentState == SessionState.ACTIVE ||
                             sessionManager.currentState == SessionState.ENTERING_REELS)) {
                            if (com.reeltrak.app.BuildConfig.DEBUG) {
                                Log.d("PipelineAudit", "8. Ledger invoked")
                            }

                            // YouTube Shorts two-sample stability confirmation:
                            // Require two consecutive evaluations with matching signatures before confirming a new transition.
                            val isYouTube = snapshot.platform == "YouTube" || activePackage.contains("youtube", ignoreCase = true)
                            val isYouTubeAuthorized = if (isYouTube && request.isScrollTrigger) {
                                val currentFp = snapshot.fingerprint
                                val lastSeen = ytLastSeenFingerprint
                                val isValidCandidate = !currentFp.isEmpty && currentFp.primaryIdentifier.isNotBlank()
                                if (lastSeen == null || !currentFp.isSameAs(lastSeen)) {
                                    ytLastSeenFingerprint = currentFp
                                    ytStableCount = 1
                                    Log.d("ReelCounter-Debug", "YouTube Shorts stabilizing (sample 1) for ${currentFp.primaryIdentifier}")
                                    if (transitionLedger.currentActiveFingerprint != null || snapshot.isPending || !isValidCandidate) {
                                        scheduleYouTubeStabilityCheck(currentFp, request.direction)
                                    }
                                    val initialAllowed = transitionLedger.currentActiveFingerprint == null && isValidCandidate && snapshot.isCommitted
                                    com.reeltrak.app.services.tracking.engine.detector.YouTubeDiagnostics.logTransitionValidation(
                                        initialAllowed,
                                        if (initialAllowed) "Initial YouTube Short established" else "Sample 1 stabilizing; scheduling check"
                                    )
                                    initialAllowed
                                } else {
                                    ytStableCount++
                                    Log.d("ReelCounter-Debug", "YouTube Shorts stable (sample $ytStableCount) for ${currentFp.primaryIdentifier}")
                                    val isStable = ytStableCount >= 2 && isValidCandidate && snapshot.isCommitted
                                    if (!isStable && ytStableCount < MAX_YOUTUBE_STABILITY_ATTEMPTS && (snapshot.isPending || !isValidCandidate)) {
                                        scheduleYouTubeStabilityCheck(currentFp, request.direction)
                                    }
                                    com.reeltrak.app.services.tracking.engine.detector.YouTubeDiagnostics.logTransitionValidation(
                                        isStable,
                                        if (isStable) "Sample $ytStableCount stable & committed" else "Sample $ytStableCount not yet committed or invalid"
                                    )
                                    isStable
                                }
                            } else if (isYouTube) {
                                false
                            } else {
                                true
                            }

                            val isScrollAuthorized = if (isYouTube) {
                                request.isScrollTrigger && isYouTubeAuthorized
                            } else {
                                request.isScrollTrigger
                            }

                            transitionDirectionForLedger = request.direction
                            transitionSnapshotForLedger = snapshot
                            try {
                                // transitionLedger.process(snapshot)
                                transitionLedger.process(snapshot, isScrollAuthorized = isScrollAuthorized)
                            } finally {
                                transitionDirectionForLedger = null
                                transitionSnapshotForLedger = null
                            }
                        }

                        evaluateStrictModeForSnapshot(snapshot, activePackage)

                        // Record that we have successfully analyzed up to this event time
                        lastEventProcessingTime = maxOf(lastEventProcessingTime, eventTime)
                    }
                } else {
                    inconclusiveSnapshotGate.reset()
                    clearInconclusiveHide()
                    strictEnforcementGate.observe(null)
                    cancelStrictEnforcementCycle(resetGate = false)
                    reelsViewingTimerManager.onNonReelsSurface(confirmedExit = true)
                    pipelineMutex.withLock {
                        if (!analysisFreshnessGate.isCurrent(eventTime)) return true
                        lastConfirmedExitTimeMs = maxOf(lastConfirmedExitTimeMs, eventTime)
                        // Not a supported app. Ensure session transitions to IDLE and overlay is hidden.
                        if (!isSystemOverlay(activePackage)) {
                            sessionManager.updateCurrentApp(activePackage)
                        }
                        overlayStateManager.evaluateVisibility(isOnReels = false, isSystemOverlay = false, isScreenReady = isScreenInteractiveAndUnlocked())
                    }
                }

            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("PipelineAudit", "Pipeline analysis error: ${e.javaClass.simpleName}")
                return false
            } finally {
                val preRecycleIdentity = System.identityHashCode(rootNode)
                if (com.reeltrak.app.BuildConfig.DEBUG) {
                    Log.d("PipelineAudit", "9. Executing finally block, recycling rootNode [id: $preRecycleIdentity]")
                }
                try {
                    rootNode.recycle()
                } catch (e: Exception) {
                    Log.e("PipelineAudit", "rootNode.recycle() error: ${e.javaClass.simpleName}")
                }
            }
            return true
    }

    private fun scheduleYouTubeStabilityCheck(targetFp: SemanticFingerprint, direction: DirectionStateSnapshot) {
        ytStabilityJob?.cancel()
        ytStabilityJob = serviceScope.launch(Dispatchers.Default) {
            delay(SCROLL_SETTLING_DELAY_MS)
            val now = android.os.SystemClock.elapsedRealtime()
            processingQueue?.request(
                TrackingAnalysisRequest(
                    eventTime = now,
                    direction = direction,
                    isScrollTrigger = true
                )
            )
        }
    }


    private fun strictModeAuthorizedNow(): Boolean {
        val entitled = subscriptionManager.hasActiveEntitlementNow()
        val authorized = entitled && (isStrictModeEnforcedInCurrentSession || isStrictModeEnabledCached)
        return authorized
    }

    private fun strictLimitReachedNow(): Boolean {
        val state = overlayStateManager.state.value
        return isDailyLimitEnabledCached && state.dailyGoal > 0 && state.count >= state.dailyGoal
    }

    private fun evaluateStrictModeForSnapshot(snapshot: DetectionSnapshot, activePackage: String) {
        val inReelSession = sessionManager.currentState == SessionState.ACTIVE ||
            sessionManager.currentState == SessionState.PAUSED
        val surface = if (snapshot.isInternalOverlay && !inReelSession) null
            else StrictModeEnforcementPolicy.surfaceKey(snapshot)
        Log.i("ReelsTimerEnforcement", "[SURFACE_DETECTED] package=$activePackage, surface=$surface, platform=${snapshot.platform}, committed=${snapshot.isCommitted}, pending=${snapshot.isPending}, internalOverlay=${snapshot.isInternalOverlay}")
        if (surface == null) {
            // Generic dialogs in a Reel session are not departure; unrelated overlays are.
            if (!snapshot.isInternalOverlay || !inReelSession) {
                strictEnforcementGate.observe(null)
                cancelStrictEnforcementCycle(resetGate = true)
            }
            return
        }
        val shouldEnforce = strictModeShouldEnforce(snapshot)
        Log.i("ReelsTimerEnforcement", "[STRICT_MODE_DECISION] surface=$surface, shouldEnforce=$shouldEnforce, authorized=${strictModeAuthorizedNow()}")
        if (shouldEnforce) {
            enforceStrictMode(surface, activePackage)
        }
    }

    private fun strictModeShouldEnforce(snapshot: DetectionSnapshot): Boolean {
        val state = overlayStateManager.state.value
        val isDailyLimit = StrictModeEnforcementPolicy.shouldEnforce(
            isEntitled = subscriptionManager.hasActiveEntitlementNow(),
            isStrictModeActive = isStrictModeEnforcedInCurrentSession || isStrictModeEnabledCached,
            dailyGoal = if (isDailyLimitEnabledCached) state.dailyGoal else 0,
            count = state.count,
            snapshot = snapshot,
            isReelSessionActive = sessionManager.currentState == SessionState.ACTIVE ||
                sessionManager.currentState == SessionState.PAUSED
        )
        val isViewingTimer = strictModeAuthorizedNow() &&
            snapshot.platform == "Instagram" &&
            reelsViewingTimerManager.isEjectionRequiredOrInCooldown() &&
            (snapshot.isCommitted || snapshot.isPending || StrictModeEnforcementPolicy.surfaceKey(snapshot) != null)

        return isDailyLimit || isViewingTimer
    }

    private fun evaluateCurrentStrictModeSurface() {
        val isDaily = strictLimitReachedNow()
        val isTimer = strictModeAuthorizedNow() && reelsViewingTimerManager.isEjectionRequiredOrInCooldown()
        Log.i("ReelsTimerEnforcement", "[EVALUATE_SURFACE] evaluateCurrentStrictModeSurface: isDaily=$isDaily, isTimer=$isTimer, authorized=${strictModeAuthorizedNow()}, isInteractiveAndUnlocked=${isScreenInteractiveAndUnlocked()}")
        if (!isScreenInteractiveAndUnlocked() || !strictModeAuthorizedNow() || (!isDaily && !isTimer)) return

        serviceScope.launch(Dispatchers.Main) {
            val root = try { rootInActiveWindow } catch (e: Exception) {
                Log.w("ReelsTimerEnforcement", "[WINDOW_VERIFICATION] rootInActiveWindow threw on Main: ${e.message}")
                null
            }
            if (root == null) {
                Log.w("ReelsTimerEnforcement", "[WINDOW_VERIFICATION] rootInActiveWindow returned null on Main; retrying in 200ms")
                serviceScope.launch(Dispatchers.Main) {
                    delay(200L)
                    if (!isScreenInteractiveAndUnlocked()) return@launch
                    val retryRoot = try { rootInActiveWindow } catch (_: Exception) { null } ?: run {
                        Log.w("ReelsTimerEnforcement", "[WINDOW_VERIFICATION] Retry rootInActiveWindow also returned null")
                        return@launch
                    }
                    try {
                        val packageName = retryRoot.packageName?.toString()?.takeIf { it.isNotBlank() } ?: return@launch
                        val detector = findActiveDetector(packageName) ?: run {
                            strictEnforcementGate.observe(null)
                            return@launch
                        }
                        val snapshot = withContext(Dispatchers.Default) {
                            detectorAnalysis.run { detector.analyze(retryRoot) }
                        }
                        Log.i("ReelsTimerEnforcement", "[EVALUATE_SURFACE_RETRY] Analyzed retry snapshot: platform=${snapshot.platform}, committed=${snapshot.isCommitted}, pending=${snapshot.isPending}, surfaceKey=${StrictModeEnforcementPolicy.surfaceKey(snapshot)}")
                        evaluateStrictModeForSnapshot(snapshot, packageName)
                    } catch (e: Exception) {
                        Log.e("ReelsTimerEnforcement", "Retry fresh enforcement evaluation failed: ${e.message}", e)
                    } finally {
                        try { retryRoot.recycle() } catch (_: Exception) {}
                    }
                }
                return@launch
            }
            try {
                val packageName = root.packageName?.toString()?.takeIf { it.isNotBlank() } ?: return@launch
                val detector = findActiveDetector(packageName)
                if (detector == null) {
                    strictEnforcementGate.observe(null)
                    return@launch
                }
                val snapshot = withContext(Dispatchers.Default) {
                    detectorAnalysis.run { detector.analyze(root) }
                }
                Log.i("ReelsTimerEnforcement", "[EVALUATE_SURFACE] Analyzed snapshot: platform=${snapshot.platform}, committed=${snapshot.isCommitted}, pending=${snapshot.isPending}, surfaceKey=${StrictModeEnforcementPolicy.surfaceKey(snapshot)}")
                evaluateStrictModeForSnapshot(snapshot, packageName)
            } catch (e: Exception) {
                Log.e("ReelsTimerEnforcement", "Fresh enforcement evaluation failed: ${e.message}", e)
            } finally {
                try { root.recycle() } catch (_: Exception) {}
            }
        }
    }

    private fun enforceStrictMode(candidateSurface: String, candidatePackage: String) {
        val activeTimerManager = when (candidatePackage) {
            "com.instagram.android" -> reelsViewingTimerManager
            "com.google.android.youtube" -> youtubeShortsViewingTimerManager
            else -> null
        }
        val isDaily = strictLimitReachedNow()
        val isTimer = strictModeAuthorizedNow() &&
            activeTimerManager != null &&
            activeTimerManager.isEjectionRequiredOrInCooldown()
        Log.i("ReelsTimerEnforcement", "[ENFORCE_REQUEST] candidateSurface=$candidateSurface, candidatePackage=$candidatePackage, isDaily=$isDaily, isTimer=$isTimer, authorized=${strictModeAuthorizedNow()}")
        if (!strictModeAuthorizedNow() || (!isDaily && !isTimer)) return

        // Trigger cooldown re-entry notification BEFORE any rate-limiting gate check or early return,
        // strictly for positively confirmed Reels/Shorts player surfaces (never on comments or engagement).
        if (isTimer && activeTimerManager != null && activeTimerManager.isCooldownActive() &&
            (candidateSurface == "reel:Instagram" || candidateSurface == "reel:YouTube")
        ) {
            Log.i("ReelsTimerEnforcement", "[REENTRY_ATTEMPT_DETECTED] Re-entry attempt detected during active cooldown on $candidateSurface")
            activeTimerManager.onCooldownEntryAttempt()
        }

        val now = android.os.SystemClock.elapsedRealtime()
        val token = strictEnforcementGate.tryBegin(candidateSurface, now)
        if (token == null) {
            Log.w("ReelsTimerEnforcement", "[GATE_RESERVATION] strictEnforcementGate.tryBegin REJECTED for surface $candidateSurface (already inFlight or rate limited)")
            return
        }
        Log.i("ReelsTimerEnforcement", "[GATE_RESERVATION] strictEnforcementGate.tryBegin SUCCEEDED with token $token for surface $candidateSurface")

        var jobLaunched = false
        try {
            strictEnforcementJob = serviceScope.launch(Dispatchers.Main) {
                try {
                    val isDailyNow = strictLimitReachedNow()
                    val isTimerNow = strictModeAuthorizedNow() &&
                        activeTimerManager != null &&
                        activeTimerManager.isEjectionRequiredOrInCooldown()
                    if (!strictModeAuthorizedNow() || (!isDailyNow && !isTimerNow)) {
                        Log.w("ReelsTimerEnforcement", "[ENFORCE_ABORT] Condition no longer valid (isDaily=$isDailyNow, isTimer=$isTimerNow, authorized=${strictModeAuthorizedNow()})")
                        return@launch
                    }

                    // Check active foreground package on Main thread
                    val foregroundRoot = try { rootInActiveWindow } catch (e: Exception) {
                        Log.w("ReelsTimerEnforcement", "[WINDOW_VERIFICATION] foreground root query threw: ${e.message}")
                        null
                    }
                    val currentForegroundPackage = try {
                        foregroundRoot?.packageName?.toString() ?: sessionManager.currentApp
                    } finally {
                        try { foregroundRoot?.recycle() } catch (_: Exception) {}
                    }

                    Log.i("ReelsTimerEnforcement", "[WINDOW_VERIFICATION] currentForegroundPackage=$currentForegroundPackage, candidatePackage=$candidatePackage")
                    if (currentForegroundPackage != null && currentForegroundPackage != candidatePackage && !isSystemOverlay(currentForegroundPackage)) {
                        Log.w("ReelsTimerEnforcement", "[ENFORCE_ABORT] User left candidate package ($candidatePackage != $currentForegroundPackage)")
                        return@launch
                    }

                    var escalatedToHome = false
                    val performed = strictEnforcementGate.performOnce(
                        candidateSurface,
                        token,
                        android.os.SystemClock.elapsedRealtime()
                    ) {
                        val actionNow = android.os.SystemClock.elapsedRealtime()
                        val isCooldown = activeTimerManager?.isCooldownActive() == true
                        if (!isCooldown && (lastToastTimeMs == -1L || actionNow - lastToastTimeMs >= TOAST_COOLDOWN_MS)) {
                            lastToastTimeMs = actionNow
                            val message = if (isDailyNow) {
                                "Daily limit reached. Focus mode is on."
                            } else {
                                "Viewing time limit reached. Focus mode is on."
                            }
                            android.widget.Toast.makeText(
                                this@ReelTrackerService,
                                message,
                                android.widget.Toast.LENGTH_SHORT
                            ).show()
                        }

                        if (lastEnforcedSurface == candidateSurface) {
                            consecutiveEnforcementAttempts++
                        } else {
                            lastEnforcedSurface = candidateSurface
                            consecutiveEnforcementAttempts = 1
                        }

                        val actionResult: Boolean
                        if (consecutiveEnforcementAttempts >= MAX_CONSECUTIVE_BACK_ATTEMPTS) {
                            Log.w("ReelsTimerEnforcement", "[HOME_ESCALATION] Consecutive BACK attempts reached ($consecutiveEnforcementAttempts >= $MAX_CONSECUTIVE_BACK_ATTEMPTS); escalating to GLOBAL_ACTION_HOME")
                            consecutiveEnforcementAttempts = 0
                            lastEnforcedSurface = null
                            escalatedToHome = true
                            actionResult = performGlobalAction(GLOBAL_ACTION_HOME)
                            Log.i("ReelsTimerEnforcement", "[HOME_ESCALATION] Escalated GLOBAL_ACTION_HOME executed, result=$actionResult")
                        } else {
                            Log.i("ReelsTimerEnforcement", "[EJECTION_ACTION_ATTEMPTED] Dispatching GLOBAL_ACTION_BACK (attempt $consecutiveEnforcementAttempts) on surface $candidateSurface")
                            actionResult = performGlobalAction(GLOBAL_ACTION_BACK)
                            Log.i("ReelsTimerEnforcement", "[BACK_ACTION_RESULT] GLOBAL_ACTION_BACK executed, result=$actionResult")
                        }

                        val ejectionId = "ejection_${if (isTimerNow) "timer" else "daily"}_${System.currentTimeMillis()}"

                        // Dispatch ejection notification only on initial ejection, not during active cooldown
                        // (cooldown re-entry already dispatches a motivational notification via onCooldownEntryAttempt).
                        if (!isCooldown) {
                            val ejectionType = if (isTimerNow) {
                                com.reeltrak.app.services.notifications.EjectionType.DOOMSCROLL_LIMIT
                            } else {
                                com.reeltrak.app.services.notifications.EjectionType.DAILY_LIMIT
                            }

                            notificationManager.recordPendingEjection(ejectionType, ejectionId)
                            notificationManager.showEjectionNotification(ejectionType, ejectionId)
                        }

                        if (isTimerNow && actionResult) {
                            activeTimerManager?.onEjectionTriggered(ejectionId)
                            Log.i("ReelsTimerEnforcement", "[COOLDOWN_ACTIVATION] onEjectionTriggered($ejectionId) executed after successful navigation action. isCooldownActive=${activeTimerManager?.isCooldownActive()}")
                        }

                        actionResult
                    }

                    Log.i("ReelsTimerEnforcement", "[ENFORCE_PERFORMED] performOnce returned $performed, escalatedToHome=$escalatedToHome")
                    if (performed != true) {
                        Log.w("ReelsTimerEnforcement", "[PERFORM_REJECTED] Navigation action was rejected or not performed; waiting for fresh surface")
                    }

                    strictModeRecheckJob?.cancel()
                    if (!escalatedToHome) {
                        strictModeRecheckJob = serviceScope.launch(Dispatchers.Default) {
                            delay(strictEnforcementGate.sameSurfaceCooldownMs)
                            strictModeRecheckJob = null
                            if (!isScreenInteractiveAndUnlocked()) return@launch
                            evaluateCurrentStrictModeSurface()
                        }
                    } else {
                        strictModeRecheckJob = null
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.e("ReelsTimerEnforcement", "[ENFORCE_CYCLE_ERROR] Enforcement cycle failed: ${e.message}", e)
                } finally {
                    strictEnforcementGate.finish(token)
                }
            }
            jobLaunched = true
        } finally {
            if (!jobLaunched) {
                strictEnforcementGate.finish(token)
            }
        }
    }

    private fun cancelStrictEnforcementCycle(resetGate: Boolean) {
        strictEnforcementJob?.cancel()
        strictEnforcementJob = null
        strictModeRecheckJob?.cancel()
        strictModeRecheckJob = null
        if (resetGate) {
            strictEnforcementGate.reset()
            consecutiveEnforcementAttempts = 0
            lastEnforcedSurface = null
        }
    }

    private fun incrementProductionCount(): TransitionAcceptance {
        // F-012: reel counting is never gated on app-update state. An available or
        // mandatory update only changes what the overlay displays ("UPDATE").
        // Forward-only counting: a deliberate backward-scroll suppression consumes the
        // transition just as it did before, but does not dispatch a daily/session increment.
        if (transitionDirectionForLedger?.direction == ScrollDirection.BACKWARD) {
            Log.d("ReelTrakEngine", "Increment suppressed: Backward scroll detected.")
            return TransitionAcceptance.SUPPRESSED
        }
        val mode = appAuthorizationManager.getOperationalMode()
        if (mode == com.reeltrak.app.data.security.authorization.OperationalMode.LOCKED_OR_EXPIRED) {
            Log.w("ReelTrakEngine", "incrementProductionCount blocked: App is locked or tampered.")
            return TransitionAcceptance.REJECTED
        }
        val token = appAuthorizationManager.activeToken
        val candidate = transitionCandidateForLedger
        val fingerprint = candidate ?: run {
            val snapshot = transitionSnapshotForLedger ?: return TransitionAcceptance.REJECTED
            val rawFingerprint = snapshot.fingerprint
            if (rawFingerprint.platform.isEmpty() && snapshot.platform.isNotEmpty() && snapshot.platform != "Unknown") {
                rawFingerprint.copy(platform = snapshot.platform, transitionToken = snapshot.feedTransitionToken)
            } else {
                rawFingerprint.copy(transitionToken = snapshot.feedTransitionToken)
            }
        }
        val durableAcceptance = dayManager.acceptReelTransition(fingerprint, token)
        if (durableAcceptance == com.reeltrak.app.services.tracking.ReelCountAcceptance.REJECTED) {
            Log.w("ReelTrakEngine", "incrementProductionCount rejected by DayManager; transition remains uncommitted.")
            return TransitionAcceptance.REJECTED
        }

        if (durableAcceptance == com.reeltrak.app.services.tracking.ReelCountAcceptance.ALREADY_ACCEPTED) {
            Log.i("ReelTrakEngine", "Transition was already durably accepted by Room; committing ledger state without another count.")
            return TransitionAcceptance.ALREADY_ACCEPTED
        }

        if (com.reeltrak.app.BuildConfig.DEBUG) {
            Log.d("COUNTER_DIAG", "[POINT_1_INCREMENT_DISPATCHED] Legitimate reel increment dispatched, sessionReelsBefore=${sessionManager.reelsCount}, thread=${Thread.currentThread().name}")
        }
        // DayManager returns only after the Room count and idempotency marker commit atomically.
        return TransitionAcceptance.ACCEPTED
    }

    private fun incrementProductionCountForCandidate(candidate: SemanticFingerprint): TransitionAcceptance {
        transitionCandidateForLedger = candidate
        try {
            return incrementProductionCount()
        } finally {
            transitionCandidateForLedger = null
        }
    }

    private fun applyCommittedTransition(acceptance: TransitionAcceptance) {
        if (acceptance == TransitionAcceptance.SUPPRESSED) {
            transitionDirectionForLedger?.let { directionManager.onBackwardTransitionConsumed(it.revision) }
            scheduleOverlaySynchronization()
            return
        }
        if (acceptance == TransitionAcceptance.ALREADY_ACCEPTED) return
        check(acceptance == TransitionAcceptance.ACCEPTED)

        val token = appAuthorizationManager.activeToken
        try {
            sessionManager.incrementReel(token)
            val isInstagram = transitionSnapshotForLedger?.platform == "Instagram" ||
                sessionManager.currentApp == "com.instagram.android"
            val isYouTube = transitionSnapshotForLedger?.platform == "YouTube" ||
                sessionManager.currentApp == "com.google.android.youtube"

            if (isInstagram) {
                reelsViewingTimerManager.onReelIncrement()
            } else if (isYouTube) {
                youtubeShortsViewingTimerManager.onReelIncrement()
            }
            // Update the session and optimistic overlay only after the ledger commits the accepted
            // transition. If this post-commit work fails, the ledger remains consumed to avoid a
            // duplicate DayManager enqueue on the next accessibility event.
            overlayStateManager.updateState { currentState ->
                val newCount = currentState.count + 1
                val synchronizedCount = dayManager.currentDayStats.value?.totalReelsCount ?: newCount
                val isEntitled = subscriptionManager.hasActiveEntitlementNow()
                val effectiveGoal = if (isEntitled) currentState.dailyGoal else 0
                currentState.copy(
                    count = synchronizedCount,
                    isOverLimit = (isDailyLimitEnabledCached && effectiveGoal > 0 && synchronizedCount >= effectiveGoal),
                    dailyGoal = effectiveGoal
                )
            }
            if (isYouTube) {
                com.reeltrak.app.services.tracking.engine.detector.YouTubeDiagnostics.logCountIncrement(
                    overlayStateManager.state.value.count
                )
            }
        } catch (failure: Exception) {
            Log.e("ReelTrakEngine", "Count was accepted by DayManager but session/overlay update failed; not retrying to avoid a duplicate.", failure)
        }
        Log.d("PipelineAudit", "incrementProductionCount called. New reelsCount=${sessionManager.reelsCount}")
    }

    private fun handleSessionStateChange(oldState: SessionState, newState: SessionState) {
        Log.d("SessionDebug", "handleSessionStateChange: $oldState -> $newState")
        Log.d("STARTUP_DEBUG", "ReelTrackerService.handleSessionStateChange: $oldState -> $newState")
        overlayStateManager.updateState {
            it.copy(
                sessionState = newState,
                sessionStartTime = sessionManager.sessionStartTime,
                currentApp = sessionManager.currentApp,
                currentSessionReels = sessionManager.reelsCount
            )
        }

        when (newState) {
            SessionState.ENTERING_REELS -> {
                // Overlay is permanently attached; its visibility is driven by Compose state.
            }
            SessionState.ACTIVE -> {
                hideJob?.cancel()
                overlayStateManager.updateState {
                    it.copy(currentApp = sessionManager.currentApp)
                }

                // Freeze Strict Mode enforcement for the duration of this session
                isStrictModeEnforcedInCurrentSession = isStrictModeEnabledCached && subscriptionManager.hasActiveEntitlementNow()

                startWatchdog()
            }
            SessionState.EXITING -> {
                stopWatchdog()
                overlayStateManager.evaluateVisibility(isOnReels = false, isSystemOverlay = false, isScreenReady = isScreenInteractiveAndUnlocked())
            }
            SessionState.IDLE -> {
                stopWatchdog()
                pendingReanalysisJob?.cancel()
                pendingReanalysisJob = null
                consecutivePendingCount = 0

                lastScrollFromIndex = -1
                wasOverlayOpenLastFrame = false
                ytStableCount = 0
                ytLastSeenFingerprint = null
                ytStabilityJob?.cancel()
                directionManager.reset()

                hideJob?.cancel()
                overlayStateManager.evaluateVisibility(isOnReels = false, isSystemOverlay = false, isScreenReady = isScreenInteractiveAndUnlocked())

                transitionLedger.clearActive()
            }
            SessionState.DESTROYED -> {
                // Clear active focal reel reference while preserving 10-entry deduplication history
                // in persistent storage across service recreation.
                transitionLedger.clearActive()
                // Destroy synchronously to guarantee execution before serviceScope is cancelled
                // (onDestroy runs on the companion thread)
                try {
                    floatingCounterManager?.destroy()
                } catch (e: Exception) {
                    Log.e("ReelTrakEngine", "Error destroying floating counter: ${e.message}")
                }
                floatingCounterManager = null
            }
            else -> {}
        }
    }



    private fun startWatchdog() {
        stopWatchdog()
        watchdogJob = serviceScope.launch {
            // Give the system a brief moment to settle before the first check
            delay(250)
            var consecutiveNullWatchdogCount = 0
            while (isActive) {
                try {
                    pipelineMutex.withLock {
                        val rootNode = rootInActiveWindow
                        try {
                            val activeWindow = windows.firstOrNull { it.isFocused || it.isActive }
                            val windowRoot = activeWindow?.root
                            val activePackage = try {
                                rootNode?.packageName?.toString() ?: windowRoot?.packageName?.toString()
                            } finally {
                                windowRoot?.recycle()
                            }

                            // Check if we are still in a tracked app or system overlay
                            val isTracked = sessionManager.isTrackedApp(activePackage)
                            val isSystemOverlay = isSystemOverlay(activePackage)
                            val isSelfApp = activePackage == packageName

                            if (activePackage == null) {
                                consecutiveNullWatchdogCount++
                                if (consecutiveNullWatchdogCount >= 2) {
                                    sessionManager.updateCurrentApp(null)
                                    overlayStateManager.evaluateVisibility(isOnReels = false, isSystemOverlay = false, isScreenReady = isScreenInteractiveAndUnlocked())
                                }
                            } else {
                                consecutiveNullWatchdogCount = 0
                                if (!isTracked && !isSystemOverlay && !isSelfApp) {
                                    Log.w("ReelCounter-Debug", "[Watchdog] Inconsistency detected! Overlay is active but foreground app is $activePackage. Synchronizing state.")
                                    // Force state synchronization
                                    sessionManager.updateCurrentApp(activePackage)
                                    overlayStateManager.evaluateVisibility(isOnReels = false, isSystemOverlay = false, isScreenReady = isScreenInteractiveAndUnlocked())
                                }
                            }
                        } finally {
                            rootNode?.recycle()
                        }
                    }
                } catch (e: Exception) {
                    // Ignore exceptions
                }
                // Check every 300ms while active to ensure fast response when user backgrounds app
                delay(300)
            }
        }
    }

    private fun stopWatchdog() {
        watchdogJob?.cancel()
        watchdogJob = null
    }

    override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
        super.onConfigurationChanged(newConfig)
        floatingCounterManager?.onConfigurationChanged(newConfig)
    }

    override fun onDestroy() {
        super.onDestroy()
        Log.d("OverlayDebug", "OverlayService destroyed")
        cancelStrictEnforcementCycle(resetGate = true)
        try {
            reelsViewingTimerManager.onDestroy()
        antiDoomscrollingStateHolder.onDailyViewingPaused()
        youtubeShortsViewingTimerManager.onDestroy()
        youtubeShortsAntiDoomscrollingStateHolder.onDailyViewingPaused()
        } catch (_: Exception) { }
        try {
            unregisterReceiver(screenStateReceiver)
        } catch (e: Exception) { }

        sessionManager.transitionTo(SessionState.DESTROYED)
        processingQueue?.close()
        processingQueue = null
        serviceScope.cancel()
    }

    override fun onInterrupt() {
        cancelStrictEnforcementCycle(resetGate = true)
        pendingReanalysisJob?.cancel()
        pendingReanalysisJob = null
        consecutivePendingCount = 0
        serviceScope.launch {
            pipelineMutex.withLock {
                sessionManager.transitionTo(SessionState.IDLE)
                transitionLedger.clearActive()
                directionManager.reset()
            }
        }
    }

    private fun scheduleOverlaySynchronization() {
        scheduleOverlaySynchronization(isScrollTrigger = false)
    }

    private fun scheduleOverlaySynchronization(isScrollTrigger: Boolean) {
        overlaySyncJob?.cancel()
        val directionSnapshot = directionManager.snapshot()
        val shouldAuthorizeScroll = isScrollTrigger || directionSnapshot.inForwardGesture
        overlaySyncJob = serviceScope.launch(Dispatchers.Default) {
            delay(EVENT_DEBOUNCE_MS + 20L)
            // Route the fallback through the same single consumer as ordinary event triggers.
            // If analysis is still running, the conflated queue retains this latest-state request.
            val now = android.os.SystemClock.elapsedRealtime()
            if (now - lastEventProcessingTime >= EVENT_DEBOUNCE_MS) {
                processingQueue?.request(TrackingAnalysisRequest(now, directionSnapshot, shouldAuthorizeScroll))
            }
        }
    }
}
