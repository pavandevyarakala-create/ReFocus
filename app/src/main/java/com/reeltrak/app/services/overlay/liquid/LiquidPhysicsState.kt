package com.reeltrak.app.services.overlay.liquid

/**
 * Immutable state representing the physical and optical properties of the liquid droplet.
 *
 * @property deformation Scalar deformation amount in [0f, 0.45f].
 * @property parallelScale Stretch factor along the travel/velocity vector (1.0 + deformation).
 * @property perpendicularScale Volume-preserving compression factor (1.0 / sqrt(1.0 + deformation)).
 * @property angleRad Direction of movement/deformation in radians.
 * @property velocityX Instantaneous smoothed velocity X in px/s.
 * @property velocityY Instantaneous smoothed velocity Y in px/s.
 * @property speed Instantaneous smoothed speed in px/s.
 * @property impactEnergy Edge collision / boundary impact energy in [0f, 1f].
 * @property opticalPhase Monotonically advancing optical time parameter for fluid shimmer.
 * @property isActivelyMoving True when the droplet is actively being dragged, snapping, or settling.
 */
data class LiquidPhysicsState(
    val deformation: Float = 0f,
    val parallelScale: Float = 1f,
    val perpendicularScale: Float = 1f,
    val angleRad: Float = 0f,
    val velocityX: Float = 0f,
    val velocityY: Float = 0f,
    val speed: Float = 0f,
    val impactEnergy: Float = 0f,
    val opticalPhase: Float = 0f,
    val isActivelyMoving: Boolean = false
) {
    companion object {
        val REST = LiquidPhysicsState()
    }
}
