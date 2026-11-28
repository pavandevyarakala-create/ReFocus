package com.reeltrak.app.services

/** Bounded motion response for deforming the complete floating counter capsule. */
internal object CounterDropletPhysics {
    data class Motion(val energy: Float, val directionX: Float, val directionY: Float)

    fun motion(
        dxPx: Float,
        dyPx: Float,
        elapsedMs: Long,
        previousSpeedDpPerSecond: Float,
        density: Float
    ): Motion {
        val distancePx = kotlin.math.sqrt(dxPx * dxPx + dyPx * dyPx)
        if (distancePx <= 0f) return Motion(0f, 0f, 0f)

        val safeDensity = density.coerceAtLeast(.1f)
        val speed = distancePx / elapsedMs.coerceAtLeast(1L) * 1000f / safeDensity
        val acceleration = ((speed - previousSpeedDpPerSecond) / elapsedMs.coerceAtLeast(1L) * 1000f)
            .coerceAtLeast(0f)
        val energy = (speed / 1800f + acceleration / 18000f).coerceIn(.06f, .72f)
        return Motion(energy, dxPx / distancePx, dyPx / distancePx)
    }
}
