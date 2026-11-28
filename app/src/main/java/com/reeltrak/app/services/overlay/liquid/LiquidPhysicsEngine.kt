package com.reeltrak.app.services.overlay.liquid

import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Unified liquid physics engine combining drag gestures, WindowManager snapping,
 * release momentum, mass-spring harmonic settling, and edge impact shockwaves.
 */
class LiquidPhysicsEngine(
    private val springStiffness: Float = 240f,
    private val springDamping: Float = 22f,
    private val maxDeformation: Float = 0.42f,
    private val velocitySensitivity: Float = 0.00030f,
    private val smoothingAlpha: Float = 0.35f
) {
    private var smoothedVx = 0f
    private var smoothedVy = 0f
    private var currentDeformation = 0f
    private var deformationVelocity = 0f
    private var targetDeformation = 0f
    private var currentAngleRad = 0f
    private var targetAngleRad = 0f
    private var impactEnergy = 0f
    private var opticalPhase = 0f

    private var isDragging = false
    private var isSnapping = false

    private var lastWindowX: Float? = null
    private var lastWindowY: Float? = null

    /**
     * Resets all internal physical states to resting equilibrium.
     */
    fun reset() {
        smoothedVx = 0f
        smoothedVy = 0f
        currentDeformation = 0f
        deformationVelocity = 0f
        targetDeformation = 0f
        currentAngleRad = 0f
        targetAngleRad = 0f
        impactEnergy = 0f
        isDragging = false
        isSnapping = false
        lastWindowX = null
        lastWindowY = null
    }

    /**
     * Invoked when touch pointer engages with the overlay surface.
     */
    fun onPointerDown() {
        isDragging = true
        isSnapping = false
    }

    /**
     * Invoked during active user drag gesture.
     *
     * @param dxPx Raw horizontal translation in pixels.
     * @param dyPx Raw vertical translation in pixels.
     * @param dtSeconds Elapsed time since previous movement event in seconds.
     */
    fun onPointerDrag(dxPx: Float, dyPx: Float, dtSeconds: Float) {
        isDragging = true
        val safeDt = dtSeconds.coerceIn(0.001f, 0.050f)
        val rawVx = dxPx / safeDt
        val rawVy = dyPx / safeDt

        // Exponential smoothing filter to prevent high-frequency touch jitter
        smoothedVx = smoothingAlpha * rawVx + (1f - smoothingAlpha) * smoothedVx
        smoothedVy = smoothingAlpha * rawVy + (1f - smoothingAlpha) * smoothedVy

        val speed = sqrt(smoothedVx * smoothedVx + smoothedVy * smoothedVy)
        if (speed > 10f) {
            targetAngleRad = atan2(smoothedVy, smoothedVx)
            if (currentDeformation == 0f && deformationVelocity == 0f) {
                currentAngleRad = targetAngleRad
            }
            targetDeformation = (speed * velocitySensitivity).coerceIn(0f, maxDeformation)
        }
    }

    /**
     * Invoked upon touch release. Preserves velocity momentum so deformation
     * does not abruptly reset to zero.
     */
    fun onPointerRelease() {
        isDragging = false
        targetDeformation = 0f
    }

    /**
     * Invoked when the WindowManager snap animation commences or changes coordinates.
     */
    fun onWindowPositionUpdate(currentX: Int, currentY: Int, dtSeconds: Float) {
        val prevX = lastWindowX
        val prevY = lastWindowY
        lastWindowX = currentX.toFloat()
        lastWindowY = currentY.toFloat()

        if (prevX != null && prevY != null && !isDragging) {
            isSnapping = true
            val safeDt = dtSeconds.coerceIn(0.001f, 0.050f)
            val snapVx = (currentX - prevX) / safeDt
            val snapVy = (currentY - prevY) / safeDt

            smoothedVx = smoothingAlpha * snapVx + (1f - smoothingAlpha) * smoothedVx
            smoothedVy = smoothingAlpha * snapVy + (1f - smoothingAlpha) * smoothedVy

            val speed = sqrt(smoothedVx * smoothedVx + smoothedVy * smoothedVy)
            if (speed > 15f) {
                targetAngleRad = atan2(smoothedVy, smoothedVx)
                if (currentDeformation == 0f && deformationVelocity == 0f) {
                    currentAngleRad = targetAngleRad
                }
                targetDeformation = (speed * velocitySensitivity * 1.15f).coerceIn(0f, maxDeformation)
            }
        }
    }

    val currentVelocityX: Float get() = smoothedVx
    val currentVelocityY: Float get() = smoothedVy

    /**
     * Invoked when the overlay impacts a screen boundary (e.g. at the conclusion of snap).
     */
    fun onEdgeCollision(impactVx: Float = smoothedVx, impactVy: Float = smoothedVy) {
        isSnapping = false
        val impactSpeed = sqrt(impactVx * impactVx + impactVy * impactVy)
        impactEnergy = (impactSpeed / 1200f).coerceIn(0.2f, 1.0f)
        // Set an instantaneous impulse in deformation spring velocity
        deformationVelocity = (impactEnergy * 3.5f).coerceAtMost(5.0f)
        targetDeformation = 0f
    }

    /**
     * Advances the physics simulation by [deltaTimeSeconds] and returns the current state.
     */
    fun update(deltaTimeSeconds: Float): LiquidPhysicsState {
        val dt = deltaTimeSeconds.coerceIn(0.001f, 0.040f)

        // 1. Angular smoothing towards target trajectory
        val angleDiff = normalizeAngleDiff(targetAngleRad - currentAngleRad)
        currentAngleRad += angleDiff * (1f - exp(-16f * dt))

        // 2. Damped mass-spring oscillator for deformation
        // F = -k*(x - x_target) - c*v
        val springForce = (targetDeformation - currentDeformation) * springStiffness - deformationVelocity * springDamping
        deformationVelocity += springForce * dt
        currentDeformation = (currentDeformation + deformationVelocity * dt).coerceIn(0f, maxDeformation)

        // 3. Velocity decay when neither dragging nor snapping
        if (!isDragging && !isSnapping) {
            val frictionFactor = exp(-7.5f * dt)
            smoothedVx *= frictionFactor
            smoothedVy *= frictionFactor
        }

        // 4. Exponential decay of boundary impact shockwave
        if (impactEnergy > 0.001f) {
            impactEnergy *= exp(-6.5f * dt)
            if (impactEnergy < 0.001f) impactEnergy = 0f
        }

        val speed = sqrt(smoothedVx * smoothedVx + smoothedVy * smoothedVy)

        // 5. Monotonically increasing optical phase for fluid shimmer & caustics
        opticalPhase += dt * (0.85f + speed * 0.0008f)

        // 6. Volume-preserving stretch & squash
        val parallelScale = 1f + currentDeformation
        val perpendicularScale = 1f / sqrt(max(0.1f, parallelScale))

        // 7. Activity determination for battery/idle throttling
        val isActivelyMoving = isDragging || isSnapping ||
            currentDeformation > 0.003f ||
            speed > 5f ||
            impactEnergy > 0.005f ||
            kotlin.math.abs(deformationVelocity) > 0.005f

        // If settled, clamp values exactly to rest to allow complete sleep
        if (!isActivelyMoving) {
            currentDeformation = 0f
            deformationVelocity = 0f
            smoothedVx = 0f
            smoothedVy = 0f
            impactEnergy = 0f
        }

        return LiquidPhysicsState(
            deformation = currentDeformation,
            parallelScale = parallelScale,
            perpendicularScale = perpendicularScale,
            angleRad = currentAngleRad,
            velocityX = smoothedVx,
            velocityY = smoothedVy,
            speed = speed,
            impactEnergy = impactEnergy,
            opticalPhase = opticalPhase,
            isActivelyMoving = isActivelyMoving
        )
    }

    private fun normalizeAngleDiff(diff: Float): Float {
        var d = diff
        while (d > PI.toFloat()) d -= 2f * PI.toFloat()
        while (d < -PI.toFloat()) d += 2f * PI.toFloat()
        return d
    }
}
