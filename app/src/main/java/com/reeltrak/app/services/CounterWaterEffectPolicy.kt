package com.reeltrak.app.services

import com.reeltrak.app.domain.models.CounterAppearance

/** Resolves the optional liquid treatment independently from the saved Light/Dark appearance. */
internal object CounterWaterEffectPolicy {
    fun shouldRenderWaterSurface(enabled: Boolean, appearance: CounterAppearance): Boolean =
        enabled || appearance == CounterAppearance.WATER_BUBBLE

    fun shouldAnimateWater(enabled: Boolean, appearance: CounterAppearance): Boolean =
        enabled && shouldRenderWaterSurface(enabled, appearance)
}
