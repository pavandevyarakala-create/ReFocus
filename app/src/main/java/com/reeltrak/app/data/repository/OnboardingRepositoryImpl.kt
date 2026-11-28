package com.reeltrak.app.data.repository

import android.content.Context
import android.util.Log
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.preferencesDataStore
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import com.reeltrak.app.domain.repository.AccountRepository
import com.reeltrak.app.domain.repository.OnboardingRepository
import com.reeltrak.app.domain.repository.PreferencesRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

private val Context.onboardingDataStore by preferencesDataStore(name = "onboarding_prefs")

@Singleton
class OnboardingRepositoryImpl @Inject constructor(
    @ApplicationContext private val context: Context,
    private val firestore: FirebaseFirestore,
    private val preferencesRepository: PreferencesRepository,
    private val accountRepository: AccountRepository
) : OnboardingRepository {

    private val TAG = "OnboardingRepo"

    companion object {
        private val FEATURE_GUIDE_COMPLETED_KEY = booleanPreferencesKey("feature_guide_completed_device")
    }

    /**
     * Fresh-install evaluation of whether the user has completed or skipped the Feature Guide.
     *
     * Invariant:
     * - Every fresh installation triggers the Feature Guide, regardless of Google sign-in vs Guest.
     * - Does NOT depend on account age, creation date, firstRunDate, or defaultDailyLimit.
     * - Once completed, it is persisted locally and does not repeatedly appear on every app open.
     */
    override suspend fun isAppTourCompleted(userId: String?): Boolean = withContext(Dispatchers.IO) {
        val data = context.onboardingDataStore.data.first()

        // 1. Check local device installation preference
        val deviceCompleted = data[FEATURE_GUIDE_COMPLETED_KEY]
        if (deviceCompleted == true) {
            return@withContext true
        }

        // 2. Check account-scoped key if user is signed in
        val uid = userId ?: Firebase.auth.currentUser?.uid
        if (!uid.isNullOrBlank()) {
            val accountKey = booleanPreferencesKey("app_tour_completed_$uid")
            if (data[accountKey] == true) {
                return@withContext true
            }
        }

        // Fresh installation without completed feature guide
        return@withContext false
    }

    override suspend fun setAppTourCompleted(userId: String?, completed: Boolean): Unit = withContext(Dispatchers.IO) {
        try {
            context.onboardingDataStore.edit { preferences ->
                preferences[FEATURE_GUIDE_COMPLETED_KEY] = completed
                val uid = userId ?: Firebase.auth.currentUser?.uid
                if (!uid.isNullOrBlank()) {
                    val accountKey = booleanPreferencesKey("app_tour_completed_$uid")
                    preferences[accountKey] = completed
                }
            }
            Log.d(TAG, "Saved feature guide status locally: $completed")
        } catch (e: Exception) {
            Log.e(TAG, "Failed to save feature guide preference locally: ${e.javaClass.simpleName}")
        }
    }
}
