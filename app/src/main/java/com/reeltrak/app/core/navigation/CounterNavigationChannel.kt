package com.reeltrak.app.core.navigation

import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow

object CounterNavigationChannel {
    private val _openCounterAppearanceEvents = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val openCounterAppearanceEvents = _openCounterAppearanceEvents.asSharedFlow()

    fun triggerOpenCounterAppearance() {
        _openCounterAppearanceEvents.tryEmit(Unit)
    }
}
