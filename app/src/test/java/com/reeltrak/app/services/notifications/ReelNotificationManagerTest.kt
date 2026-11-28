package com.reeltrak.app.services.notifications

import android.app.Application
import android.app.NotificationManager
import android.content.Context
import com.reeltrak.app.core.auth.UserAuthData
import com.reeltrak.app.domain.models.ThemeMode
import com.reeltrak.app.domain.repository.PreferencesRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.util.concurrent.ConcurrentHashMap

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class ReelNotificationManagerTest {

    private class FakePreferencesRepository : PreferencesRepository {
        val prefs = ConcurrentHashMap<String, Any>()

        private val _defaultDailyLimit = MutableStateFlow(-1)
        override val defaultDailyLimit: Flow<Int> = _defaultDailyLimit
        override suspend fun setDefaultDailyLimit(limit: Int) { _defaultDailyLimit.value = limit; prefs["default_limit"] = limit }

        private val _lastLimitChangeDate = MutableStateFlow(0L)
        override val lastLimitChangeDate: Flow<Long> = _lastLimitChangeDate
        override suspend fun setLastLimitChangeDate(date: Long) { _lastLimitChangeDate.value = date; prefs["last_limit_change_date"] = date }

        private val _isDailyLimitLocked = MutableStateFlow(false)
        override val isDailyLimitLocked: Flow<Boolean> = _isDailyLimitLocked
        override suspend fun setDailyLimitLocked(locked: Boolean) { _isDailyLimitLocked.value = locked; prefs["is_daily_limit_locked"] = locked }

        private val _lastLockEpochDay = MutableStateFlow(0L)
        override val lastLockEpochDay: Flow<Long> = _lastLockEpochDay
        override suspend fun setLastLockEpochDay(day: Long) { _lastLockEpochDay.value = day; prefs["last_lock_epoch_day"] = day }

        private val _isStrictModeLocked = MutableStateFlow(false)
        override val isStrictModeLocked: Flow<Boolean> = _isStrictModeLocked
        override suspend fun setStrictModeLocked(locked: Boolean) { _isStrictModeLocked.value = locked; prefs["is_strict_mode_locked"] = locked }

        private val _lastStrictModeOffDate = MutableStateFlow<String?>(null)
        override val lastStrictModeOffDate: Flow<String?> = _lastStrictModeOffDate
        override suspend fun setLastStrictModeOffDate(date: String) { _lastStrictModeOffDate.value = date; prefs["last_strict_mode_off_date"] = date }

        private val _dailyIntent = MutableStateFlow(0)
        override val dailyIntent: Flow<Int> = _dailyIntent
        override suspend fun setDailyIntent(intent: Int) { _dailyIntent.value = intent; prefs["daily_intent"] = intent }

        override val firstRunDate: Flow<Long> = MutableStateFlow(0L)
        override suspend fun setFirstRunDate(date: Long) {}
        override val goalSetDate: Flow<Long> = MutableStateFlow(0L)
        override suspend fun setGoalSetDate(date: Long) {}
        private val _notificationsEnabled = MutableStateFlow(true)
        override val notificationsEnabled: Flow<Boolean> = _notificationsEnabled
        override suspend fun setNotificationsEnabled(enabled: Boolean) { _notificationsEnabled.value = enabled }
        override val lastDailySummaryDate: Flow<Long> = MutableStateFlow(0L)
        override suspend fun setLastDailySummaryDate(date: Long) {}
        override val counterThemeMode: Flow<ThemeMode> = MutableStateFlow(ThemeMode.DARK)
        override suspend fun setCounterThemeMode(mode: ThemeMode) {}
        private val _appThemeMode = MutableStateFlow(ThemeMode.LIGHT)
        override val appThemeMode: Flow<ThemeMode> = _appThemeMode
        override suspend fun setAppThemeMode(mode: ThemeMode) { _appThemeMode.value = mode }
        private val _isInstagramTrackingEnabled = MutableStateFlow(true)
        override val isInstagramTrackingEnabled: Flow<Boolean> = _isInstagramTrackingEnabled
        override suspend fun setInstagramTrackingEnabled(enabled: Boolean) { _isInstagramTrackingEnabled.value = enabled }
        private val _isYouTubeTrackingEnabled = MutableStateFlow(true)
        override val isYouTubeTrackingEnabled: Flow<Boolean> = _isYouTubeTrackingEnabled
        override suspend fun setYouTubeTrackingEnabled(enabled: Boolean) { _isYouTubeTrackingEnabled.value = enabled }
        override val authSession: Flow<UserAuthData?> = MutableStateFlow(null)
        override suspend fun saveAuthSession(userData: UserAuthData) {}
        override suspend fun clearAuthSession() {}
        override suspend fun clearAllPreferences() { prefs.clear() }
        override val isFreeMode: Flow<Boolean> = MutableStateFlow(false)
        override suspend fun setFreeMode(enabled: Boolean) {}
        override val hasMigratedToServer: Flow<Boolean> = MutableStateFlow(false)
        override suspend fun setHasMigratedToServer(migrated: Boolean) {}
        override val hasCompletedTour: Flow<Boolean> = MutableStateFlow(true)
        override suspend fun setHasCompletedTour(completed: Boolean) {}
        override val lastBackupTime: Flow<Long> = MutableStateFlow(0L)
        override suspend fun setLastBackupTime(time: Long) {}
        override val badge7UnlockTime: Flow<Long> = MutableStateFlow(0L)
        override val badge30UnlockTime: Flow<Long> = MutableStateFlow(0L)
        override val badge50UnlockTime: Flow<Long> = MutableStateFlow(0L)
        override val badge100UnlockTime: Flow<Long> = MutableStateFlow(0L)
        override val badge365UnlockTime: Flow<Long> = MutableStateFlow(0L)
        override val badge7DialogShown: Flow<Boolean> = MutableStateFlow(false)
        override val badge30DialogShown: Flow<Boolean> = MutableStateFlow(false)
        override val badge50DialogShown: Flow<Boolean> = MutableStateFlow(false)
        override val badge100DialogShown: Flow<Boolean> = MutableStateFlow(false)
        override val badge365DialogShown: Flow<Boolean> = MutableStateFlow(false)
        override suspend fun setBadgeUnlockTime(milestone: Int, time: Long) {}
        override suspend fun setBadgeDialogShown(milestone: Int, shown: Boolean) {}
        override suspend fun getAllPreferencesSync(): Map<String, Any> = prefs
        override suspend fun restorePreferences(cloudData: Map<String, Any>) { prefs.putAll(cloudData) }
    }

    private lateinit var context: Context
    private lateinit var fakePrefsRepo: FakePreferencesRepository
    private lateinit var notificationManager: ReelNotificationManager
    private lateinit var sysNotificationManager: NotificationManager

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        val app = context as Application
        shadowOf(app).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        sysNotificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        sysNotificationManager.deleteNotificationChannel(ReelNotificationManager.CHANNEL_ID_COOLDOWN)
        sysNotificationManager.cancelAll()
        fakePrefsRepo = FakePreferencesRepository()
        notificationManager = ReelNotificationManager(context, fakePrefsRepo)
    }

    @org.junit.After
    fun tearDown() {
        sysNotificationManager.deleteNotificationChannel(ReelNotificationManager.CHANNEL_ID_COOLDOWN)
        sysNotificationManager.cancelAll()
    }

    @Test
    fun dedicatedCooldownNotificationChannelIsCreated() {
        val channel = sysNotificationManager.getNotificationChannel(ReelNotificationManager.CHANNEL_ID_COOLDOWN)
        assertNotNull(channel)
        assertEquals(NotificationManager.IMPORTANCE_HIGH, channel.importance)
        assertEquals("Mindful reminders", channel.name.toString())
    }

    @Test
    fun introductoryNotificationContentMatchesSpecification() {
        sysNotificationManager.cancelAll()
        notificationManager.showCooldownMotivationalNotification(isIntroductory = true, motivationalIndex = 0)

        val shadow = shadowOf(sysNotificationManager)
        val notification = shadow.allNotifications.single()
        val shadowNotification = shadowOf(notification)

        assertEquals("You're About to Doomscroll!", shadowNotification.contentTitle)
        assertEquals("Pause for a moment. Is this really how you want to spend your time?", shadowNotification.contentText)
    }

    @Test
    fun motivationalMessagesMatchExactSpecifications() {
        val expectedMessages = listOf(
            "You opened this app for a reason. Don't lose yourself in endless scrolling.",
            "Your time is precious. Is this really how you want to spend it?",
            "One more scroll can become an hour. Take control of your attention.",
            "The life you want is outside this screen. Go live it.",
            "You deserve a break from scrolling. Give your mind some peace."
        )

        for (i in expectedMessages.indices) {
            sysNotificationManager.cancelAll()
            notificationManager.showCooldownMotivationalNotification(isIntroductory = false, motivationalIndex = i)
            val shadow = shadowOf(sysNotificationManager)
            val notification = shadow.allNotifications.single()
            val shadowNotification = shadowOf(notification)

            assertEquals("You're About to Doomscroll!", shadowNotification.contentTitle)
            assertEquals(expectedMessages[i], shadowNotification.contentText)
        }
    }

    @Test
    fun wrapAroundMotivationalMessageIndex() {
        sysNotificationManager.cancelAll()
        // Index 5 wraps to 0
        notificationManager.showCooldownMotivationalNotification(isIntroductory = false, motivationalIndex = 5)
        val shadow = shadowOf(sysNotificationManager)
        val notification = shadow.allNotifications.single()
        val shadowNotification = shadowOf(notification)

        assertEquals("You opened this app for a reason. Don't lose yourself in endless scrolling.", shadowNotification.contentText)
    }

    @Test
    fun notificationsDisabledAtChannelLevelDoesNotCrash() {
        val channel = sysNotificationManager.getNotificationChannel(ReelNotificationManager.CHANNEL_ID_COOLDOWN)
        channel.importance = NotificationManager.IMPORTANCE_NONE
        sysNotificationManager.createNotificationChannel(channel)

        // Should return cleanly without throwing any exception
        notificationManager.showCooldownMotivationalNotification(isIntroductory = true, motivationalIndex = 0)
    }

    @Test
    fun notificationFailureDoesNotThrow() {
        // Safe execution even under exceptional conditions
        notificationManager.showCooldownMotivationalNotification(isIntroductory = false, motivationalIndex = -1)
    }

    @Test
    fun subsequentNotificationsDoNotOverwritePreviousNotifications() {
        sysNotificationManager.cancelAll()
        notificationManager.showCooldownMotivationalNotification(isIntroductory = true, motivationalIndex = 0)
        notificationManager.showCooldownMotivationalNotification(isIntroductory = false, motivationalIndex = 0)
        notificationManager.showCooldownMotivationalNotification(isIntroductory = false, motivationalIndex = 1)
        notificationManager.showCooldownMotivationalNotification(isIntroductory = false, motivationalIndex = 2)

        val shadow = shadowOf(sysNotificationManager)
        assertEquals(4, shadow.allNotifications.size)
    }

    @Test
    fun serviceRecreationPreservesUniqueNotificationIdsAndDoesNotOverwritePreviousNotifications() {
        sysNotificationManager.cancelAll()

        // 1. Posts multiple cooldown notifications
        notificationManager.showCooldownMotivationalNotification(isIntroductory = true, motivationalIndex = 0)
        notificationManager.showCooldownMotivationalNotification(isIntroductory = false, motivationalIndex = 0)
        notificationManager.showCooldownMotivationalNotification(isIntroductory = false, motivationalIndex = 1)

        val shadow = shadowOf(sysNotificationManager)
        assertEquals(3, shadow.allNotifications.size)

        // 2. Simulates manager/service recreation (new instance with the same context and shared preferences)
        val recreatedManager = ReelNotificationManager(context, fakePrefsRepo)

        // 3. Posts another notification with the recreated manager
        recreatedManager.showCooldownMotivationalNotification(isIntroductory = false, motivationalIndex = 2)

        // 4. Verifies that the new notification does not replace any previous notification
        assertEquals(4, shadow.allNotifications.size)
    }

    @Test
    fun permissionDeniedDoesNotCrashAndSkipsNotification() {
        val app = context as Application
        shadowOf(app).denyPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        val notificationsBefore = shadowOf(sysNotificationManager).allNotifications.size
        notificationManager.showCooldownMotivationalNotification(isIntroductory = true, motivationalIndex = 0)
        val notificationsAfter = shadowOf(sysNotificationManager).allNotifications.size
        assertEquals(notificationsBefore, notificationsAfter)
    }
}
