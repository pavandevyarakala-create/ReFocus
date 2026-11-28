package com.reeltrak.app.features.onboarding.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.reeltrak.app.data.security.authorization.AppAuthorizationManager
import com.reeltrak.app.domain.repository.PreferencesRepository
import com.reeltrak.app.features.onboarding.model.ScrollingProjection
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class OnboardingViewModel @Inject constructor(
    private val preferencesRepository: PreferencesRepository,
    private val appAuthorizationManagerLazy: dagger.Lazy<AppAuthorizationManager>? = null
) : ViewModel() {

    val savedStep: Flow<Int> = preferencesRepository.onboardingStep

    private val _dailyMinutes = MutableStateFlow(90) // Default 1-2 hours (90 mins)
    val dailyMinutes: StateFlow<Int> = _dailyMinutes.asStateFlow()

    private val _selectedGoals = MutableStateFlow<Set<String>>(emptySet())
    val selectedGoals: StateFlow<Set<String>> = _selectedGoals.asStateFlow()

    private val _explorePremiumSelected = MutableStateFlow(false)
    val explorePremiumSelected: StateFlow<Boolean> = _explorePremiumSelected.asStateFlow()

    fun updateStep(step: Int) {
        viewModelScope.launch {
            preferencesRepository.setOnboardingStep(step)
        }
    }

    fun setDailyMinutes(minutes: Int) {
        _dailyMinutes.value = minutes.coerceIn(5, 720)
    }

    fun toggleGoal(goal: String) {
        val current = _selectedGoals.value.toMutableSet()
        if (current.contains(goal)) {
            current.remove(goal)
        } else {
            current.add(goal)
        }
        _selectedGoals.value = current
    }

    fun setExplorePremium(selected: Boolean) {
        _explorePremiumSelected.value = selected
    }

    fun saveDailyIntent(intent: Int) {
        viewModelScope.launch {
            val authMgr = appAuthorizationManagerLazy?.get()
            if (authMgr == null || authMgr.getOperationalMode().isEntitled) {
                preferencesRepository.setDailyIntent(intent)
                preferencesRepository.setDefaultDailyLimit(intent)
            }
        }
    }

    fun completeOnboarding(intent: Int = 0, explorePremium: Boolean = false) {
        viewModelScope.launch {
            _explorePremiumSelected.value = explorePremium
            val authMgr = appAuthorizationManagerLazy?.get()
            if (intent > 0 && (authMgr == null || authMgr.getOperationalMode().isEntitled)) {
                preferencesRepository.setDailyIntent(intent)
                preferencesRepository.setDefaultDailyLimit(intent)
                preferencesRepository.setDailyLimitEnabled(true)
            } else {
                // Fresh install: limits and strict mode are OFF by default
                preferencesRepository.setDailyLimitEnabled(false)
            }
            if (preferencesRepository.firstRunDate.first() == 0L) {
                preferencesRepository.setFirstRunDate(System.currentTimeMillis())
                preferencesRepository.setStrictModeAutoDailyEnabled(false)
            }
            preferencesRepository.setOnboardingStep(0)
            preferencesRepository.setHasCompletedOnboarding(true)
        }
    }
}
