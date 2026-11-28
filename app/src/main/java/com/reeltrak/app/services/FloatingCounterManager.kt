package com.reeltrak.app.services

import android.animation.PropertyValuesHolder
import android.animation.ValueAnimator
import android.content.Context
import android.content.Intent
import android.graphics.PixelFormat
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.util.Log
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import android.view.WindowManager
import android.view.animation.OvershootInterpolator
import androidx.compose.animation.*
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.unit.IntOffset
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import com.reeltrak.app.BuildConfig
import com.reeltrak.app.services.overlay.liquid.LiquidPhysicsEngine
import com.reeltrak.app.services.overlay.liquid.LiquidPhysicsState
import com.reeltrak.app.services.overlay.liquid.LiquidGlassRenderer
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import androidx.compose.runtime.withFrameNanos
import com.reeltrak.app.core.ui.theme.ReFocusColors
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.reeltrak.app.core.ui.theme.GenesisTheme
import com.reeltrak.app.services.overlay.OverlayLifecycleState
import com.reeltrak.app.services.overlay.OverlayAttachmentRetryPolicy
import com.reeltrak.app.services.overlay.OverlayState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

class FloatingCounterManager(
    private val context: Context,
    private val stateFlow: StateFlow<OverlayState>,
    var snapThresholdDp: Float = DEFAULT_SNAP_THRESHOLD_DP
) : LifecycleOwner, ViewModelStoreOwner, SavedStateRegistryOwner {

    companion object {
        const val DEFAULT_SNAP_THRESHOLD_DP = 32f

        data class SnapPositionResult(
            val targetX: Int,
            val targetSnap: String,
            val isSnapped: Boolean
        )

        fun calculateTargetPosition(
            currentX: Int,
            viewWidth: Int,
            screenWidth: Int,
            snapThresholdPx: Int
        ): SnapPositionResult {
            val maxX = screenWidth - viewWidth
            if (snapThresholdPx <= 0) {
                val clampedX = currentX.coerceIn(0, Math.max(0, maxX))
                return SnapPositionResult(clampedX, "CUSTOM", isSnapped = false)
            }

            val leftSnapX = -(viewWidth * 0.35f).toInt()
            val centerSnapX = maxX / 2
            val rightSnapX = maxX + (viewWidth * 0.35f).toInt()

            val distLeft = if (currentX <= 0) 0 else currentX
            val distRight = if (currentX >= maxX) 0 else maxX - currentX
            val distCenter = Math.abs(currentX - centerSnapX)

            val isNearLeft = distLeft <= snapThresholdPx
            val isNearCenter = distCenter <= snapThresholdPx
            val isNearRight = distRight <= snapThresholdPx

            return when {
                isNearLeft && (!isNearCenter || distLeft <= distCenter) && (!isNearRight || distLeft <= distRight) -> {
                    SnapPositionResult(leftSnapX, "LEFT", isSnapped = true)
                }
                isNearRight && (!isNearCenter || distRight <= distCenter) && (!isNearLeft || distRight <= distLeft) -> {
                    SnapPositionResult(rightSnapX, "RIGHT", isSnapped = true)
                }
                isNearCenter -> {
                    SnapPositionResult(centerSnapX, "CENTER", isSnapped = true)
                }
                else -> {
                    val clampedX = currentX.coerceIn(0, Math.max(0, maxX))
                    SnapPositionResult(clampedX, "CUSTOM", isSnapped = false)
                }
            }
        }

        fun calculateNormalizedCoordinates(
            targetX: Int,
            targetY: Int,
            targetSnap: String,
            viewWidth: Int,
            viewHeight: Int,
            screenWidth: Int,
            screenHeight: Int,
            safeTopInset: Int,
            safeBottomInset: Int
        ): Pair<Float, Float> {
            val maxX = screenWidth - viewWidth
            val normX = if (maxX > 0) {
                when (targetSnap) {
                    "LEFT" -> 0f
                    "RIGHT" -> 1f
                    "CENTER" -> 0.5f
                    else -> (targetX.toFloat() / maxX.toFloat()).coerceIn(0f, 1f)
                }
            } else 0.5f

            val maxY = screenHeight - viewHeight - safeBottomInset
            val availableY = Math.max(1, maxY - safeTopInset)
            val normY = ((targetY - safeTopInset).toFloat() / availableY.toFloat()).coerceIn(0f, 1f)

            return Pair(normX, normY)
        }

        fun restorePositionFromNormalized(
            savedSnap: String,
            savedNormX: Float,
            savedNormY: Float,
            fallbackX: Int?,
            fallbackY: Int?,
            viewWidth: Int,
            viewHeight: Int,
            screenWidth: Int,
            screenHeight: Int,
            safeTopInset: Int,
            safeBottomInset: Int
        ): Pair<Int, Int> {
            val maxX = screenWidth - viewWidth
            val leftSnapX = -(viewWidth * 0.35f).toInt()
            val rightSnapX = maxX + (viewWidth * 0.35f).toInt()
            val centerSnapX = maxX / 2

            val restoredX = when (savedSnap) {
                "LEFT" -> leftSnapX
                "RIGHT" -> rightSnapX
                "CENTER" -> centerSnapX
                else -> {
                    if (savedNormX in 0f..1f && maxX > 0) {
                        (savedNormX * maxX).toInt().coerceIn(0, Math.max(0, maxX))
                    } else if (fallbackX != null) {
                        fallbackX.coerceIn(0, Math.max(0, maxX))
                    } else {
                        centerSnapX
                    }
                }
            }

            val maxY = screenHeight - viewHeight - safeBottomInset
            val availableY = Math.max(1, maxY - safeTopInset)

            val restoredY = if (savedNormY in 0f..1f) {
                (safeTopInset + savedNormY * availableY).toInt().coerceIn(safeTopInset, Math.max(safeTopInset, maxY))
            } else if (fallbackY != null) {
                fallbackY.coerceIn(safeTopInset, Math.max(safeTopInset, maxY))
            } else {
                safeTopInset
            }

            return Pair(restoredX, restoredY)
        }
    }

    private val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private var composeView: ComposeView? = null
    
    private val lifecycleRegistry = LifecycleRegistry(this)
    private val savedStateRegistryController = SavedStateRegistryController.create(this)
    private val store = ViewModelStore()
    
    override val lifecycle: Lifecycle get() = lifecycleRegistry
    override val savedStateRegistry: SavedStateRegistry get() = savedStateRegistryController.savedStateRegistry
    override val viewModelStore: ViewModelStore get() = store
    
    @Volatile
    private var isDestroyed = false

    private val attachmentPolicy = OverlayAttachmentRetryPolicy()
    private val mainHandler = Handler(Looper.getMainLooper())
    @Volatile private var attachRequestPending = false
    private var pendingAttachRunnable: Runnable? = null

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var stateCollectorJob: Job? = null
    private var windowOffsetCollectorJob: Job? = null

    private val windowOffsetFlow = MutableStateFlow<Pair<Int, Int>?>(null)
    private val liquidPhysicsEngine = LiquidPhysicsEngine()
    private var snapAnimator: ValueAnimator? = null
    val snapStateFlow = MutableStateFlow("CENTER")
    private var accumulatedInwardDrag = 0f

    init {
        savedStateRegistryController.performAttach()
        savedStateRegistryController.performRestore(null)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_CREATE)
    }

    private data class ScreenDimensions(val width: Int, val height: Int)

    private fun getScreenDimensions(): ScreenDimensions {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val bounds = windowManager.currentWindowMetrics.bounds
            ScreenDimensions(bounds.width(), bounds.height())
        } else {
            @Suppress("DEPRECATION")
            val display = windowManager.defaultDisplay
            val point = android.graphics.Point()
            @Suppress("DEPRECATION")
            display.getSize(point)
            ScreenDimensions(point.x, point.y)
        }
    }

    private fun getSafeTopInset(density: Float, extraPadding: Int = (-4 * density).toInt()): Int {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val insets = windowManager.currentWindowMetrics.windowInsets.getInsetsIgnoringVisibility(
                WindowInsets.Type.statusBars() or WindowInsets.Type.displayCutout()
            )
            val top = insets.top
            if (top > 0) top + extraPadding else (24 * density).toInt() + extraPadding
        } else {
            val resourceId = context.resources.getIdentifier("status_bar_height", "dimen", "android")
            if (resourceId > 0) {
                context.resources.getDimensionPixelSize(resourceId) + extraPadding
            } else {
                (24 * density).toInt() + extraPadding
            }
        }
    }

    private fun getSafeBottomInset(density: Float, extraPadding: Int = (16 * density).toInt()): Int {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val insets = windowManager.currentWindowMetrics.windowInsets.getInsetsIgnoringVisibility(
                WindowInsets.Type.navigationBars() or WindowInsets.Type.displayCutout()
            )
            val bottom = insets.bottom
            if (bottom > 0) bottom + extraPadding else extraPadding
        } else {
            val resourceId = context.resources.getIdentifier("navigation_bar_height", "dimen", "android")
            val navBottom = if (resourceId > 0) context.resources.getDimensionPixelSize(resourceId) else 0
            navBottom + extraPadding
        }
    }

    private fun saveWindowPosition() {
        val view = composeView ?: return
        val params = view.layoutParams as? WindowManager.LayoutParams ?: return
        
        val density = context.resources.displayMetrics.density
        val extraPadding = (-4 * density).toInt()
        val screenDimensions = getScreenDimensions()
        val safeTopInset = getSafeTopInset(density, extraPadding)
        val safeBottomInset = getSafeBottomInset(density)
        val maxX = screenDimensions.width - view.width
        val maxYVal = screenDimensions.height - view.height - safeBottomInset
        
        val currentPos = windowOffsetFlow.value ?: Pair(params.x, params.y)
        val currentX = currentPos.first
        val currentY = currentPos.second
        val clampedY = currentY.coerceIn(safeTopInset, Math.max(safeTopInset, maxYVal))
        
        val snapThresholdPx = (snapThresholdDp * density).toInt()
        
        val snapResult = calculateTargetPosition(
            currentX = currentX,
            viewWidth = view.width,
            screenWidth = screenDimensions.width,
            snapThresholdPx = snapThresholdPx
        )
        
        val targetX = snapResult.targetX
        val targetSnap = snapResult.targetSnap
        
        snapStateFlow.value = targetSnap
        
        animateToPosition(targetX, clampedY)
        
        val (normX, normY) = calculateNormalizedCoordinates(
            targetX = targetX,
            targetY = clampedY,
            targetSnap = targetSnap,
            viewWidth = view.width,
            viewHeight = view.height,
            screenWidth = screenDimensions.width,
            screenHeight = screenDimensions.height,
            safeTopInset = safeTopInset,
            safeBottomInset = safeBottomInset
        )
        
        val prefs = context.getSharedPreferences("overlay_prefs", Context.MODE_PRIVATE)
        prefs.edit()
            .putString("overlay_snap", targetSnap)
            .putInt("overlay_x", targetX)
            .putInt("overlay_y", clampedY)
            .putFloat("overlay_norm_x", normX)
            .putFloat("overlay_norm_y", normY)
            .putInt("overlay_last_view_width", view.width)
            .apply()
    }

    private fun animateToPosition(targetX: Int, targetY: Int) {
        val view = composeView ?: return
        val params = view.layoutParams as? WindowManager.LayoutParams ?: return
        
        snapAnimator?.cancel()
        
        val currentPos = windowOffsetFlow.value ?: Pair(params.x, params.y)
        val startX = currentPos.first
        val startY = currentPos.second
        
        if (startX == targetX && startY == targetY) {
            params.x = targetX
            params.y = targetY
            try {
                windowManager.updateViewLayout(view, params)
            } catch (e: WindowManager.BadTokenException) {
                Log.e("OverlayDebug", "[FloatingCounterManager] Overlay attachment failed due to invalid token or missing overlay permission: ${e.message}", e)
                attachmentPolicy.attachmentFailed(SystemClock.elapsedRealtime())
                releaseViewAfterFailedAttachment()
            } catch (e: Exception) { }
            return
        }
        
        val pvhX = PropertyValuesHolder.ofInt("x", startX, targetX)
        val pvhY = PropertyValuesHolder.ofInt("y", startY, targetY)
        
        var lastAnimUptime = SystemClock.uptimeMillis()
        var hasTriggeredEdgeCollision = false
        var capturedCollisionVx = 0f
        var capturedCollisionVy = 0f

        snapAnimator = ValueAnimator.ofPropertyValuesHolder(pvhX, pvhY).apply {
            duration = 240
            interpolator = OvershootInterpolator(0.7f)
            addUpdateListener { animator ->
                val curX = animator.getAnimatedValue("x") as Int
                val curY = animator.getAnimatedValue("y") as Int
                val now = SystemClock.uptimeMillis()
                val dt = ((now - lastAnimUptime).coerceAtLeast(1L)) / 1000f
                lastAnimUptime = now
                liquidPhysicsEngine.onWindowPositionUpdate(curX, curY, dt)
                windowOffsetFlow.value = Pair(curX, curY)

                val currentVx = liquidPhysicsEngine.currentVelocityX
                val currentVy = liquidPhysicsEngine.currentVelocityY

                // Detect boundary collision moment when window reaches or crosses targetX
                val reachedBoundary = if (targetX >= startX) curX >= targetX else curX <= targetX
                if (!hasTriggeredEdgeCollision && reachedBoundary) {
                    hasTriggeredEdgeCollision = true
                    capturedCollisionVx = currentVx
                    capturedCollisionVy = currentVy
                    liquidPhysicsEngine.onEdgeCollision(capturedCollisionVx, capturedCollisionVy)
                } else if (!hasTriggeredEdgeCollision) {
                    capturedCollisionVx = currentVx
                    capturedCollisionVy = currentVy
                }
            }
            addListener(object : android.animation.AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: android.animation.Animator) {
                    if (!hasTriggeredEdgeCollision) {
                        hasTriggeredEdgeCollision = true
                        liquidPhysicsEngine.onEdgeCollision(capturedCollisionVx, capturedCollisionVy)
                    }
                }
            })
            start()
        }
    }

    @Synchronized
    fun attach() {
        Log.d("OverlayDebug", "[FloatingCounterManager] attach() called.")
        if (isDestroyed || attachRequestPending || attachmentPolicy.state == OverlayAttachmentRetryPolicy.State.ATTACHING) return
        if (attachmentPolicy.state == OverlayAttachmentRetryPolicy.State.ATTACHED && composeView != null) return
        if (!Settings.canDrawOverlays(context)) {
            Log.w("OverlayDebug", "[FloatingCounterManager] Overlay permission not granted; skipping attach.")
            detach()
            return
        }

        attachRequestPending = true
        val attachRunnable = Runnable {
            synchronized(this) {
                attachRequestPending = false
                pendingAttachRunnable = null
            }
            if (isDestroyed) return@Runnable
            if (!Settings.canDrawOverlays(context)) {
                Log.w("OverlayDebug", "[FloatingCounterManager] Overlay permission revoked before attach; detaching.")
                detach()
                return@Runnable
            }
            try {
                if (attachmentPolicy.state == OverlayAttachmentRetryPolicy.State.ATTACHED) {
                    if (composeView != null) return@Runnable
                    releaseViewAfterFailedAttachment()
                    attachmentPolicy.windowDetached()
                }
                if (!attachmentPolicy.beginAttempt(SystemClock.elapsedRealtime())) return@Runnable
                
                composeView = ComposeView(context).apply {
                    setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
                    setViewTreeLifecycleOwner(this@FloatingCounterManager)
                    setViewTreeSavedStateRegistryOwner(this@FloatingCounterManager)
                    setViewTreeViewModelStoreOwner(this@FloatingCounterManager)
                    addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
                        override fun onViewAttachedToWindow(v: View) {}
                        override fun onViewDetachedFromWindow(v: View) {
                            synchronized(this@FloatingCounterManager) {
                                attachmentPolicy.windowDetached()
                            }
                        }
                    })
                    
                    setContent {
                        val state by stateFlow.collectAsState()
                        val snapState by snapStateFlow.collectAsState()

                        val isCounterDark = when (state.counterAppearance) {
                            com.reeltrak.app.domain.models.CounterAppearance.DARK -> true
                            com.reeltrak.app.domain.models.CounterAppearance.LIGHT -> false
                            com.reeltrak.app.domain.models.CounterAppearance.WATER_BUBBLE -> {
                                when (state.counterThemeMode) {
                                    com.reeltrak.app.domain.models.ThemeMode.LIGHT -> false
                                    com.reeltrak.app.domain.models.ThemeMode.DARK -> true
                                    com.reeltrak.app.domain.models.ThemeMode.SYSTEM -> androidx.compose.foundation.isSystemInDarkTheme()
                                }
                            }
                        }

                        GenesisTheme(darkTheme = isCounterDark) {
                            Surface(color = Color.Transparent) {
                                FloatingIcon(
                                    state = state,
                                    snapState = snapState,
                                    liquidPhysicsEngine = liquidPhysicsEngine,
                                    onDrag = { dx, dy ->
                                        snapAnimator?.cancel()
                                        val view = composeView ?: return@FloatingIcon
                                        val params = view.layoutParams as? WindowManager.LayoutParams ?: return@FloatingIcon
                                        
                                        val density = context.resources.displayMetrics.density
                                        val extraPadding = (-4 * density).toInt()
                                        val screenDimensions = getScreenDimensions()
                                        val safeTopInset = getSafeTopInset(density, extraPadding)
                                        val safeBottomInset = getSafeBottomInset(density)
                                        
                                        val maxX = screenDimensions.width - view.width
                                        val maxYVal = screenDimensions.height - view.height - safeBottomInset
                                        
                                        val leftSnapX = -(view.width * 0.35f).toInt()
                                        val rightSnapX = maxX + (view.width * 0.35f).toInt()
                                        
                                        val currentPos = windowOffsetFlow.value ?: Pair(params.x, params.y)
                                        val newX = (currentPos.first + dx.toInt()).coerceIn(leftSnapX, rightSnapX)
                                        val newY = (currentPos.second + dy.toInt()).coerceIn(safeTopInset, Math.max(safeTopInset, maxYVal))
                                        
                                        // When dragged away from docked edges into the screen body, update snapState to CUSTOM
                                        if (snapStateFlow.value == "LEFT" && newX > 0) {
                                            snapStateFlow.value = "CUSTOM"
                                        } else if (snapStateFlow.value == "RIGHT" && newX < maxX) {
                                            snapStateFlow.value = "CUSTOM"
                                        }
                                        
                                        windowOffsetFlow.value = Pair(newX, newY)
                                    },
                                    onDragEnd = {
                                        saveWindowPosition()
                                    }
                                )
                            }
                        }
                    }
                }
                
                val layoutFlag = WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                val density = context.resources.displayMetrics.density
                
                val prefs = context.getSharedPreferences("overlay_prefs", Context.MODE_PRIVATE)
                val savedSnap = prefs.getString("overlay_snap", "CENTER") ?: "CENTER"
                val savedNormX = if (prefs.contains("overlay_norm_x")) prefs.getFloat("overlay_norm_x", -1f) else -1f
                val savedNormY = if (prefs.contains("overlay_norm_y")) prefs.getFloat("overlay_norm_y", -1f) else -1f
                val savedX = if (prefs.contains("overlay_x")) prefs.getInt("overlay_x", 0) else null
                val savedY = if (prefs.contains("overlay_y")) prefs.getInt("overlay_y", 0) else null
                
                snapStateFlow.value = savedSnap
                
                val screenDimensions = getScreenDimensions()
                val screenWidth = screenDimensions.width
                val screenHeight = screenDimensions.height

                val estimatedWidth = (75 * density).toInt()
                val estimatedHeight = (50 * density).toInt()
                val lastViewWidth = prefs.getInt("overlay_last_view_width", estimatedWidth)

                val safeTopInset = getSafeTopInset(density, (-4 * density).toInt())
                val safeBottomInset = getSafeBottomInset(density)

                val (finalX, finalY) = restorePositionFromNormalized(
                    savedSnap = savedSnap,
                    savedNormX = savedNormX,
                    savedNormY = savedNormY,
                    fallbackX = savedX,
                    fallbackY = savedY,
                    viewWidth = lastViewWidth,
                    viewHeight = estimatedHeight,
                    screenWidth = screenWidth,
                    screenHeight = screenHeight,
                    safeTopInset = safeTopInset,
                    safeBottomInset = safeBottomInset
                )
                
                val params = WindowManager.LayoutParams(
                    WindowManager.LayoutParams.WRAP_CONTENT,
                    WindowManager.LayoutParams.WRAP_CONTENT,
                    layoutFlag,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or 
                    WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                    WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                    WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
                    PixelFormat.TRANSLUCENT
                ).apply {
                    gravity = Gravity.TOP or Gravity.START
                    x = finalX
                    y = finalY
                }
                
                windowManager.addView(composeView, params)
                
                // Binary Visibility Controller & Samsung Display Synchronizer:
                // Instantly sync View visibility with state, and force a ViewRootImpl traversal
                // (invalidate) when state changes while visible.
                // On Samsung One UI, non-focused accessibility overlay windows have their display list
                // update/VSYNC throttled by the compositor if no touch events or View traversals occur.
                stateCollectorJob?.cancel()
                stateCollectorJob = scope.launch {
                    var lastRenderedCount: Int? = null
                    var lastRenderedThemeMode: com.reeltrak.app.domain.models.ThemeMode? = null
                    var lastRenderedUpdateAvailable: Boolean? = null
                    var lastRenderedVisibility: Boolean? = null

                    stateFlow.collect { state ->
                        val isVisible = state.lifecycleState == OverlayLifecycleState.VISIBLE
                        composeView?.let { view ->
                            val visibilityChanged = (lastRenderedVisibility != isVisible)
                            if (visibilityChanged) {
                                view.visibility = if (isVisible) View.VISIBLE else View.GONE
                                lastRenderedVisibility = isVisible
                            }

                            if (isVisible) {
                                val countChanged = lastRenderedCount != null && lastRenderedCount != state.count
                                val themeChanged = lastRenderedThemeMode != null && lastRenderedThemeMode != state.counterThemeMode
                                val updateChanged = lastRenderedUpdateAvailable != null && lastRenderedUpdateAvailable != state.isUpdateAvailable

                                if (countChanged || themeChanged || updateChanged) {
                                    val digitCountChanged = lastRenderedCount != null &&
                                        (lastRenderedCount.toString().length != state.count.toString().length)

                                    if (BuildConfig.DEBUG) {
                                        Log.d(
                                            "COUNTER_DIAG",
                                            "[POINT_4_UI_CONSUMED] State consumed: count=${state.count} (prev=$lastRenderedCount), theme=${state.counterThemeMode}, updateAvailable=${state.isUpdateAvailable}, invalidate=true, requestLayout=$digitCountChanged"
                                        )
                                    }
                                    // Always invalidate so ViewRootImpl performs performDraw() on Samsung One UI
                                    view.invalidate()

                                    // Only request layout pass if dimensions could genuinely change
                                    // (e.g. digit count expanded 9->10, or theme/update state changed)
                                    if (digitCountChanged || themeChanged || updateChanged) {
                                        view.requestLayout()
                                    }
                                } else if (lastRenderedCount == null && BuildConfig.DEBUG) {
                                    Log.d(
                                        "COUNTER_DIAG",
                                        "[POINT_4_UI_CONSUMED] Initial state consumed: count=${state.count}, theme=${state.counterThemeMode}"
                                    )
                                }
                            }
                        }
                        lastRenderedCount = state.count
                        lastRenderedThemeMode = state.counterThemeMode
                        lastRenderedUpdateAvailable = state.isUpdateAvailable
                    }
                }
                
                windowOffsetCollectorJob?.cancel()
                windowOffsetCollectorJob = scope.launch {
                    windowOffsetFlow.collect { offset ->
                        if (offset != null) {
                            val view = composeView ?: return@collect
                            val lp = view.layoutParams as? WindowManager.LayoutParams ?: return@collect
                            lp.x = offset.first
                            lp.y = offset.second
                            try {
                                windowManager.updateViewLayout(view, lp)
                            } catch (e: WindowManager.BadTokenException) {
                Log.e("OverlayDebug", "[FloatingCounterManager] Overlay attachment failed due to invalid token or missing overlay permission: ${e.message}", e)
                attachmentPolicy.attachmentFailed(SystemClock.elapsedRealtime())
                releaseViewAfterFailedAttachment()
            } catch (e: Exception) { }
                        }
                    }
                }
                
                lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_START)
                lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
                attachmentPolicy.attachmentSucceeded()
                
            } catch (e: WindowManager.BadTokenException) {
                Log.e("OverlayDebug", "[FloatingCounterManager] Overlay attachment failed due to invalid token or missing overlay permission: ${e.message}", e)
                attachmentPolicy.attachmentFailed(SystemClock.elapsedRealtime())
                releaseViewAfterFailedAttachment()
            } catch (e: Exception) {
                Log.e("OverlayDebug", "[FloatingCounterManager] Overlay attachment failed; a later eligible event may retry: ${e.message}", e)
                attachmentPolicy.attachmentFailed(SystemClock.elapsedRealtime())
                releaseViewAfterFailedAttachment()
            }
        }
        pendingAttachRunnable = attachRunnable
        mainHandler.post(attachRunnable)
    }

    /** Reopens the bounded retry window when Android reconnects the accessibility service. */
    fun allowRetryAfterLifecycle() {
        attachmentPolicy.allowLifecycleRetry()
        attach()
    }

    private fun releaseViewAfterFailedAttachment() {
        stateCollectorJob?.cancel()
        stateCollectorJob = null
        windowOffsetCollectorJob?.cancel()
        windowOffsetCollectorJob = null
        composeView?.let { view ->
            try {
                if (view.isAttachedToWindow) {
                    view.visibility = View.GONE
                    windowManager.removeView(view)
                }
            } catch (cleanupFailure: Exception) {
                Log.e("OverlayDebug", "Failed to remove partially attached overlay view", cleanupFailure)
            } finally {
                composeView = null
            }
        }
    }
    
    fun detachForLifecycle() {
        if (isDestroyed) return
        detach()
    }

    @Synchronized
    private fun detach() {
        Log.d("OverlayDebug", "[FloatingCounterManager] detach() called.")
        pendingAttachRunnable?.let(mainHandler::removeCallbacks)
        pendingAttachRunnable = null
        attachRequestPending = false
        attachmentPolicy.detached()
        stateCollectorJob?.cancel()
        stateCollectorJob = null
        windowOffsetCollectorJob?.cancel()
        windowOffsetCollectorJob = null
        snapAnimator?.cancel()
        snapAnimator = null
        composeView?.let { view ->
            try {
                // Safety: Force GONE before removal
                view.visibility = View.GONE
                if (view.isAttachedToWindow) windowManager.removeView(view)
            } catch (e: WindowManager.BadTokenException) {
                Log.e("OverlayDebug", "[FloatingCounterManager] Overlay attachment failed due to invalid token or missing overlay permission: ${e.message}", e)
                attachmentPolicy.attachmentFailed(SystemClock.elapsedRealtime())
                releaseViewAfterFailedAttachment()
            } catch (e: Exception) {
                Log.e("OverlayDebug", "[FloatingCounterManager] Error detaching counter: ${e.message}", e)
            } finally {
                composeView = null
            }
        }
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_PAUSE)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_STOP)
    }
    
    fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
        val view = composeView ?: return
        if (view.isAttachedToWindow) {
            val params = view.layoutParams as? WindowManager.LayoutParams ?: return
            val density = context.resources.displayMetrics.density
            val screenDimensions = getScreenDimensions()
            val safeTopInset = getSafeTopInset(density, (-4 * density).toInt())
            val safeBottomInset = getSafeBottomInset(density)
            
            val prefs = context.getSharedPreferences("overlay_prefs", Context.MODE_PRIVATE)
            val currentSnap = snapStateFlow.value
            val savedNormX = if (prefs.contains("overlay_norm_x")) prefs.getFloat("overlay_norm_x", -1f) else -1f
            val savedNormY = if (prefs.contains("overlay_norm_y")) prefs.getFloat("overlay_norm_y", -1f) else -1f
            
            val (newX, newY) = restorePositionFromNormalized(
                savedSnap = currentSnap,
                savedNormX = savedNormX,
                savedNormY = savedNormY,
                fallbackX = params.x,
                fallbackY = params.y,
                viewWidth = view.width,
                viewHeight = view.height,
                screenWidth = screenDimensions.width,
                screenHeight = screenDimensions.height,
                safeTopInset = safeTopInset,
                safeBottomInset = safeBottomInset
            )
            
            if (newX != params.x || newY != params.y) {
                params.x = newX
                params.y = newY
                windowOffsetFlow.value = Pair(newX, newY)
                try {
                    windowManager.updateViewLayout(view, params)
                } catch (e: WindowManager.BadTokenException) {
                Log.e("OverlayDebug", "[FloatingCounterManager] Overlay attachment failed due to invalid token or missing overlay permission: ${e.message}", e)
                attachmentPolicy.attachmentFailed(SystemClock.elapsedRealtime())
                releaseViewAfterFailedAttachment()
            } catch (e: Exception) { }
            }
        }
    }

    fun destroy() {
        isDestroyed = true
        attachmentPolicy.destroy()
        detach()
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_DESTROY)
        store.clear()
        scope.cancel()
    }
}

internal const val FLOATING_COUNTER_UPDATE_LABEL = "UPDATE"

/**
 * F-012: primary text on the floating counter. When any Play update is pending the
 * counter shows "UPDATE" instead of the number; counting itself continues underneath.
 */
internal fun floatingCounterPrimaryText(isUpdateAvailable: Boolean, count: Int): String =
    if (isUpdateAvailable) FLOATING_COUNTER_UPDATE_LABEL else count.toString()

internal fun counterWidthDpForCount(count: Int): Int = when {
    count < 10 -> 66
    count < 100 -> 74
    count < 1000 -> 84
    else -> 96
}

@Composable
fun FloatingIcon(
    state: OverlayState,
    snapState: String,
    liquidPhysicsEngine: LiquidPhysicsEngine = remember { LiquidPhysicsEngine() },
    onOpenAppearance: () -> Unit = {},
    onDrag: (Float, Float) -> Unit,
    onDragEnd: () -> Unit
) {
    if (BuildConfig.DEBUG) {
        Log.d(
            "COUNTER_DIAG",
            "[POINT_5_RECOMPOSE] FloatingIcon recomposed with count=${state.count}, snapState=$snapState, thread=${Thread.currentThread().name}"
        )
    }

    val context = LocalContext.current
    var isDragging by remember { mutableStateOf(false) }

    val isWaterAppearance = CounterWaterEffectPolicy.shouldRenderWaterSurface(
        state.waterBubbleEnabled,
        state.counterAppearance
    )
    val animateWater = CounterWaterEffectPolicy.shouldAnimateWater(
        state.waterBubbleEnabled,
        state.counterAppearance
    )

    val liquidGlassRenderer = remember { LiquidGlassRenderer() }
    var physicsState by remember { mutableStateOf(LiquidPhysicsState.REST) }
    val physicsWakeChannel = remember { kotlinx.coroutines.channels.Channel<Unit>(kotlinx.coroutines.channels.Channel.CONFLATED) }

    LaunchedEffect(snapState) {
        physicsWakeChannel.trySend(Unit)
    }

    LaunchedEffect(state.waterBubbleEnabled, isDragging, state.isVisible, animateWater) {
        if (!state.isVisible || !animateWater) return@LaunchedEffect
        var lastNanos = 0L
        var restingTicks = 0
        while (isActive) {
            withFrameNanos { frameNanos ->
                val dt = if (lastNanos == 0L) 0.016f else ((frameNanos - lastNanos) / 1_000_000_000f).coerceIn(0.001f, 0.040f)
                lastNanos = frameNanos
                physicsState = liquidPhysicsEngine.update(dt)
            }
            if (!isDragging && !physicsState.isActivelyMoving) {
                restingTicks++
                if (restingTicks < 60) {
                    // Resting: reduce frame rate (~15 FPS) for subtle resting optical caustics
                    delay(66L)
                } else {
                    // Fully settled: suspend cleanly until pointer interaction or snap change
                    physicsState = LiquidPhysicsState.REST
                    physicsWakeChannel.receive()
                    restingTicks = 0
                    lastNanos = 0L
                }
            } else {
                restingTicks = 0
            }
        }
    }

    val currentReels = state.count
    val isLimitSet = state.dailyGoal > 0
    val dailyGoal = if (isLimitSet) state.dailyGoal else 1
    
    val progress = if (isLimitSet) currentReels.toFloat() / dailyGoal.toFloat() else 0f
    val isOverLimit = if (isLimitSet) progress >= 1f else false
    
    val startColor = ReFocusColors.counterSurface
    val targetWarning = ReFocusColors.counterSurfaceOverLimit
    
    val cappedProgress = progress.coerceIn(0f, 1f)
    
    val backgroundColor = when {
        state.isUpdateAvailable -> ReFocusColors.errorSoft
        isOverLimit -> ReFocusColors.counterSurfaceOverLimit
        progress > 0.5f -> lerp(startColor, targetWarning, (cappedProgress - 0.5f) * 2f)
        else -> startColor
    }
    
    val isWaterBubbleAppearance = state.counterAppearance == com.reeltrak.app.domain.models.CounterAppearance.WATER_BUBBLE
    val containerColor = if (isWaterBubbleAppearance) Color.Transparent else backgroundColor.copy(alpha = 1.0f)
    val borderColor = when {
        state.isUpdateAvailable -> ReFocusColors.error.copy(alpha = 0.8f)
        isOverLimit -> ReFocusColors.counterBorderOverLimit
        progress >= 0.9f -> ReFocusColors.error.copy(alpha = 0.75f)
        progress >= 0.75f -> ReFocusColors.warning.copy(alpha = 0.75f)
        else -> if (isWaterBubbleAppearance) Color.White.copy(alpha = 0.6f) else ReFocusColors.counterBorder
    }
    val cardBorder = if (isWaterBubbleAppearance) BorderStroke(1.dp, Color.White.copy(alpha = 0.5f)) else BorderStroke(1.dp, borderColor)
    val cardElevation = if (isWaterBubbleAppearance) 4.dp else 7.dp

    val contentColor = when {
        state.isUpdateAvailable -> ReFocusColors.error
        isOverLimit -> ReFocusColors.warningText
        else -> ReFocusColors.counterTextPrimary
    }
    val labelColor = when {
        state.isUpdateAvailable -> ReFocusColors.error
        isOverLimit -> ReFocusColors.warningText
        else -> ReFocusColors.counterTextSecondary
    }

    val contentOffset by androidx.compose.animation.core.animateDpAsState(
        targetValue = when (snapState) {
            "LEFT" -> 10.dp
            "RIGHT" -> (-10).dp
            else -> 0.dp
        },
        animationSpec = androidx.compose.animation.core.tween(durationMillis = 300, easing = androidx.compose.animation.core.FastOutSlowInEasing),
        label = "content_shift"
    )

    val reelsLabelAlpha by androidx.compose.animation.core.animateFloatAsState(
        targetValue = if (snapState == "LEFT" || snapState == "RIGHT") 0f else 0.7f,
        animationSpec = androidx.compose.animation.core.tween(durationMillis = 300),
        label = "label_alpha"
    )

    val yOffset by androidx.compose.animation.core.animateDpAsState(
        targetValue = if (snapState == "LEFT" || snapState == "RIGHT") (-5).dp else 0.dp,
        animationSpec = androidx.compose.animation.core.tween(durationMillis = 300),
        label = "y_offset"
    )

    val targetWidthDp = if (state.isUpdateAvailable) {
        96
    } else {
        counterWidthDpForCount(state.count)
    }
    val counterWidth by androidx.compose.animation.core.animateDpAsState(
        targetValue = targetWidthDp.dp,
        animationSpec = androidx.compose.animation.core.tween(
            durationMillis = 200,
            easing = androidx.compose.animation.core.FastOutSlowInEasing
        ),
        label = "counter_width"
    )
    
    Card(
        modifier = Modifier
            .padding(12.dp)
            .width(counterWidth)
            .clip(CircleShape)
            .drawBehind {
                if (isWaterBubbleAppearance) {
                    liquidGlassRenderer.draw(
                        drawScope = this@drawBehind,
                        physicsState = if (animateWater) physicsState else LiquidPhysicsState.REST
                    )
                } else if (animateWater) {
                    liquidGlassRenderer.draw(
                        drawScope = this@drawBehind,
                        physicsState = physicsState,
                        baseTint = if (state.counterAppearance == com.reeltrak.app.domain.models.CounterAppearance.DARK) Color(0x3038BDF8) else Color(0x2038BDF8)
                    )
                }
            }
            .drawWithContent {
                if (BuildConfig.DEBUG) {
                    Log.d(
                        "COUNTER_DIAG",
                        "[POINT_5_DRAW] FloatingIcon drawWithContent executed for count=${state.count}"
                    )
                }
                drawContent()
            }
            .pointerInput(Unit) {
                val touchSlop = 8.dp.toPx()
                val tapTimeout = 300L
                
                awaitPointerEventScope {
                    while (true) {
                        val down = awaitFirstDown()
                        if (BuildConfig.DEBUG) {
                            Log.d(
                                "COUNTER_DIAG",
                                "[POINT_6_TOUCH_EVENT] Touch down detected at pos=${down.position}, current count=${state.count}"
                            )
                        }
                        liquidPhysicsEngine.onPointerDown()
                        physicsWakeChannel.trySend(Unit)
                        val startTime = System.currentTimeMillis()
                        val startPos = down.position
                        var previousMotionTime = down.uptimeMillis
                        var isDrag = false
                        var clickCancelled = false
                        
                        do {
                            val event = awaitPointerEvent()
                            val pointerChange = event.changes.firstOrNull() ?: break
                            
                            if (pointerChange.pressed) {
                                val currentPos = pointerChange.position
                                val dist = (currentPos - startPos).getDistance()
                                if (dist > touchSlop) {
                                    isDrag = true
                                    clickCancelled = true
                                    isDragging = true
                                    val dragAmount = currentPos - pointerChange.previousPosition
                                    val elapsed = (pointerChange.uptimeMillis - previousMotionTime).coerceAtLeast(1L)
                                    val dtSeconds = elapsed / 1000f

                                    if (animateWater && dragAmount.getDistance() > 0f) {
                                        liquidPhysicsEngine.onPointerDrag(dragAmount.x, dragAmount.y, dtSeconds)
                                        physicsWakeChannel.trySend(Unit)
                                        previousMotionTime = pointerChange.uptimeMillis
                                    }

                                    if (BuildConfig.DEBUG) {
                                        Log.d(
                                            "COUNTER_DIAG",
                                            "[POINT_6_DRAG_EVENT] Drag event detected, dragAmount=($dragAmount), current count=${state.count}"
                                        )
                                    }
                                    onDrag(dragAmount.x, dragAmount.y)
                                    pointerChange.consume()
                                }
                                if (System.currentTimeMillis() - startTime > tapTimeout) {
                                    clickCancelled = true
                                }
                            } else {
                                if (!clickCancelled && !isDrag) {
                                    val duration = System.currentTimeMillis() - startTime
                                    val finalPos = pointerChange.position
                                    val finalDist = (finalPos - startPos).getDistance()
                                    if (duration < tapTimeout && finalDist < touchSlop) {
                                        val intent = Intent(context, com.reeltrak.app.MainActivity::class.java).apply {
                                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                                            putExtra("open_counter_appearance", true)
                                        }
                                        context.startActivity(intent)
                                    }
                                }
                                if (isDrag) {
                                    isDragging = false
                                    liquidPhysicsEngine.onPointerRelease()
                                    physicsWakeChannel.trySend(Unit)
                                    onDragEnd()
                                }
                                break
                            }
                        } while (true)
                    }
                }
            },
        shape = CircleShape,
        colors = CardDefaults.cardColors(containerColor = containerColor),
        border = cardBorder,
        elevation = CardDefaults.cardElevation(defaultElevation = cardElevation)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .offset {
                    val lagXPx = if (animateWater && isWaterAppearance) {
                        (-physicsState.velocityX * 0.0006f).coerceIn(-1.5f, 1.5f).dp.roundToPx()
                    } else 0
                    val lagYPx = if (animateWater && isWaterAppearance) {
                        (-physicsState.velocityY * 0.0006f).coerceIn(-1.5f, 1.5f).dp.roundToPx()
                    } else 0
                    IntOffset(
                        x = contentOffset.roundToPx() + lagXPx,
                        y = yOffset.roundToPx() + lagYPx
                    )
                }
                .padding(vertical = 7.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            if (state.isUpdateAvailable) {
                Text(
                    text = "ticks", 
                    style = MaterialTheme.typography.labelSmall, 
                    color = contentColor.copy(alpha = reelsLabelAlpha), 
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.0.sp,
                    fontSize = 8.sp
                )
                Text(
                    text = floatingCounterPrimaryText(isUpdateAvailable = true, count = state.count),
                    style = MaterialTheme.typography.titleMedium, 
                    fontSize = 14.sp,
                    color = contentColor, 
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 0.5.sp
                )
            } else {
                Text(
                    text = if (isOverLimit) "LIMIT" else "REELS", 
                    style = MaterialTheme.typography.labelSmall, 
                    color = labelColor.copy(alpha = reelsLabelAlpha), 
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.0.sp,
                    fontSize = 8.sp
                )
                AnimatedContent(
                    targetState = state.count,
                    transitionSpec = {
                        (slideInVertically(
                            initialOffsetY = { fullHeight -> (fullHeight * 0.35f).toInt() },
                            animationSpec = tween(durationMillis = 200)
                        ) + fadeIn(
                            animationSpec = tween(durationMillis = 200)
                        )).togetherWith(
                            slideOutVertically(
                                targetOffsetY = { fullHeight -> (-fullHeight * 0.35f).toInt() },
                                animationSpec = tween(durationMillis = 200)
                            ) + fadeOut(
                                animationSpec = tween(durationMillis = 100)
                            )
                        )
                    },
                    label = "floatingCounterAnim"
                ) { count ->
                    Text(
                        text = floatingCounterPrimaryText(isUpdateAvailable = false, count = count),
                        style = MaterialTheme.typography.titleLarge, 
                        fontSize = 22.sp,
                        color = contentColor, 
                        fontWeight = FontWeight.ExtraBold
                    )
                }
            }
        }
    }
}
