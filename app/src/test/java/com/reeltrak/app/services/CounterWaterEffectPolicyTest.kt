package com.reeltrak.app.services

import com.reeltrak.app.domain.models.CounterAppearance
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CounterWaterEffectPolicyTest {
    @Test
    fun `capsule deformation responds more to faster motion`() {
        val slow = CounterDropletPhysics.motion(4f, 0f, 16L, 200f, 1f)
        val fast = CounterDropletPhysics.motion(24f, 0f, 16L, 200f, 1f)

        assertTrue(fast.energy > slow.energy)
        assertTrue(fast.energy <= .72f)
        assertTrue(fast.directionX > .99f)
    }

    @Test
    fun `acceleration increases stretch and stationary input does not impart motion`() {
        val accelerating = CounterDropletPhysics.motion(12f, 0f, 16L, 100f, 1f)
        val steady = CounterDropletPhysics.motion(12f, 0f, 16L, 750f, 1f)
        val stopped = CounterDropletPhysics.motion(0f, 0f, 16L, 750f, 1f)

        assertTrue(accelerating.energy > steady.energy)
        assertEquals(0f, stopped.energy, 0f)
    }

    @Test
    fun `movement toggle immediately enables water surface and animation`() {
        assertTrue(CounterWaterEffectPolicy.shouldRenderWaterSurface(true, CounterAppearance.LIGHT))
        assertTrue(CounterWaterEffectPolicy.shouldAnimateWater(true, CounterAppearance.LIGHT))
    }

    @Test
    fun `disabling movement restores selected light or dark surface`() {
        for (appearance in listOf(CounterAppearance.LIGHT, CounterAppearance.DARK)) {
            assertFalse(CounterWaterEffectPolicy.shouldRenderWaterSurface(false, appearance))
            assertFalse(CounterWaterEffectPolicy.shouldAnimateWater(false, appearance))
        }
    }

    @Test
    fun `water bubble appearance can remain static when movement is disabled`() {
        assertTrue(CounterWaterEffectPolicy.shouldRenderWaterSurface(false, CounterAppearance.WATER_BUBBLE))
        assertFalse(CounterWaterEffectPolicy.shouldAnimateWater(false, CounterAppearance.WATER_BUBBLE))
    }
}
