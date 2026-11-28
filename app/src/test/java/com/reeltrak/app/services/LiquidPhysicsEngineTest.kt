package com.reeltrak.app.services

import com.reeltrak.app.services.overlay.liquid.LiquidGlassRenderer
import com.reeltrak.app.services.overlay.liquid.LiquidPhysicsEngine
import com.reeltrak.app.services.overlay.liquid.LiquidPhysicsState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs

class LiquidPhysicsEngineTest {

    @Test
    fun `stationary liquid remains stable at equilibrium`() {
        val engine = LiquidPhysicsEngine()
        val state = engine.update(0.016f)

        assertEquals(0f, state.deformation, 0.0001f)
        assertEquals(1f, state.parallelScale, 0.0001f)
        assertEquals(1f, state.perpendicularScale, 0.0001f)
        assertEquals(0f, state.speed, 0.0001f)
        assertEquals(0f, state.impactEnergy, 0.0001f)
        assertFalse(state.isActivelyMoving)
    }

    @Test
    fun `horizontal drag produces horizontal deformation and aligned angle`() {
        val engine = LiquidPhysicsEngine()
        engine.onPointerDown()

        // Drag 25px horizontally over 16ms
        engine.onPointerDrag(dxPx = 25f, dyPx = 0f, dtSeconds = 0.016f)
        val state = engine.update(0.016f)

        assertTrue(state.speed > 0f)
        assertTrue(state.deformation > 0f)
        assertTrue(state.parallelScale > 1f)
        assertTrue(state.perpendicularScale < 1f)
        assertTrue(abs(state.angleRad) < 0.15f) // Close to 0 radians (horizontal right)
        assertTrue(state.isActivelyMoving)
    }

    @Test
    fun `vertical drag produces vertical deformation and aligned angle`() {
        val engine = LiquidPhysicsEngine()
        engine.onPointerDown()

        // Drag 25px vertically downward over 16ms
        engine.onPointerDrag(dxPx = 0f, dyPx = 25f, dtSeconds = 0.016f)
        val state = engine.update(0.016f)

        assertTrue(state.speed > 0f)
        assertTrue(state.deformation > 0f)
        assertTrue(state.parallelScale > 1f)
        assertTrue(state.perpendicularScale < 1f)
        // PI / 2 radians corresponds to downward vertical travel
        assertEquals(PI.toFloat() / 2f, state.angleRad, 0.25f)
        assertTrue(state.isActivelyMoving)
    }

    @Test
    fun `volume conservation maintains consistent 3D volume approximately 1`() {
        val engine = LiquidPhysicsEngine()
        engine.onPointerDown()
        engine.onPointerDrag(dxPx = 30f, dyPx = 10f, dtSeconds = 0.016f)
        val state = engine.update(0.016f)

        // Volume of an ellipsoid is proportional to sx * sy * sz
        // In our 2D cross-section with symmetry perpendicular: parallelScale * perpendicularScale^2 = 1.0
        val effectiveVolume = state.parallelScale * (state.perpendicularScale * state.perpendicularScale)
        assertEquals(1f, effectiveVolume, 0.05f)
    }

    @Test
    fun `rapid direction changes do not cause instability or jitter`() {
        val engine = LiquidPhysicsEngine()
        engine.onPointerDown()

        // Simulate rapid alternating drag
        for (i in 0 until 10) {
            val dir = if (i % 2 == 0) 20f else -20f
            engine.onPointerDrag(dxPx = dir, dyPx = 0f, dtSeconds = 0.016f)
            val state = engine.update(0.016f)
            assertTrue(state.deformation <= 0.45f)
            assertTrue(state.deformation >= 0f)
            assertFalse(state.deformation.isNaN())
        }
    }

    @Test
    fun `release preserves momentum and does not immediately drop to zero deformation`() {
        val engine = LiquidPhysicsEngine()
        engine.onPointerDown()
        repeat(5) {
            engine.onPointerDrag(dxPx = 35f, dyPx = 0f, dtSeconds = 0.016f)
            engine.update(0.016f)
        }
        val draggingState = engine.update(0.016f)
        assertTrue(draggingState.deformation > 0.05f)

        // Release finger
        engine.onPointerRelease()
        val immediatelyAfterRelease = engine.update(0.016f)

        // Deformation should still be present due to physical momentum
        assertTrue(immediatelyAfterRelease.deformation > 0.01f)
        assertTrue(immediatelyAfterRelease.isActivelyMoving)
    }

    @Test
    fun `damped mass-spring settling eventually reaches rest equilibrium`() {
        val engine = LiquidPhysicsEngine()
        engine.onPointerDown()
        engine.onPointerDrag(dxPx = 40f, dyPx = 0f, dtSeconds = 0.016f)
        engine.update(0.016f)
        engine.onPointerRelease()

        // Advance 2 seconds (120 frames at 60fps)
        var finalState = LiquidPhysicsState.REST
        for (i in 0 until 120) {
            finalState = engine.update(0.016f)
        }

        // Settles to stable rest state
        assertEquals(0f, finalState.deformation, 0.001f)
        assertEquals(0f, finalState.speed, 0.001f)
        assertFalse(finalState.isActivelyMoving)
    }

    @Test
    fun `edge snapping updates velocity and deformation during trajectory`() {
        val engine = LiquidPhysicsEngine()

        // Simulate WindowManager ValueAnimator moving from x=100 to x=300
        engine.onWindowPositionUpdate(currentX = 100, currentY = 200, dtSeconds = 0.016f)
        engine.onWindowPositionUpdate(currentX = 150, currentY = 200, dtSeconds = 0.016f)
        val state = engine.update(0.016f)

        assertTrue(state.speed > 0f)
        assertTrue(state.deformation > 0f)
        assertTrue(state.isActivelyMoving)
    }

    @Test
    fun `edge collision produces boundary impact energy and rebound impulse`() {
        val engine = LiquidPhysicsEngine()

        engine.onEdgeCollision(impactVx = 800f, impactVy = 0f)
        val state = engine.update(0.016f)

        assertTrue(state.impactEnergy > 0.2f)
        assertTrue(state.isActivelyMoving)
    }

    @Test
    fun `deformation remains strictly clamped within safe limits`() {
        val engine = LiquidPhysicsEngine(maxDeformation = 0.42f)
        engine.onPointerDown()

        // Simulate massive extreme gesture: 5000px in 16ms
        engine.onPointerDrag(dxPx = 5000f, dyPx = 5000f, dtSeconds = 0.016f)
        for (i in 0 until 10) {
            val state = engine.update(0.016f)
            assertTrue(state.deformation <= 0.42f)
            assertTrue(state.deformation >= 0f)
        }
    }

    @Test
    fun `reset returns engine to pristine rest state`() {
        val engine = LiquidPhysicsEngine()
        engine.onPointerDown()
        engine.onPointerDrag(dxPx = 50f, dyPx = 50f, dtSeconds = 0.016f)
        engine.update(0.016f)

        engine.reset()
        val state = engine.update(0.016f)

        assertEquals(0f, state.deformation, 0.0001f)
        assertEquals(0f, state.speed, 0.0001f)
        assertEquals(0f, state.impactEnergy, 0.0001f)
        assertFalse(state.isActivelyMoving)
    }

    @Test
    fun `renderer initializes safely and falls back cleanly without crash`() {
        val renderer = LiquidGlassRenderer()
        // Must not throw on instantiation
        // On unit test JVM, AGSL may or may not be available depending on Robolectric/SDK mock,
        // but isUsingAgsl will either be true or false without unhandled exceptions.
        assertFalse(renderer.isUsingAgsl && android.os.Build.VERSION.SDK_INT < 33)
    }
}
