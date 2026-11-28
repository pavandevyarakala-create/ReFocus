package com.reeltrak.app.services.notifications

import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import androidx.core.app.NotificationCompat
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
class DoomscrollEjectionNotificationTest {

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
        sysNotificationManager.deleteNotificationChannel(ReelNotificationManager.CHANNEL_ID_EJECTION)
        sysNotificationManager.cancelAll()
        fakePrefsRepo = FakePreferencesRepository()
        notificationManager = ReelNotificationManager(context, fakePrefsRepo)
    }

    @org.junit.After
    fun tearDown() {
        sysNotificationManager.deleteNotificationChannel(ReelNotificationManager.CHANNEL_ID_EJECTION)
        sysNotificationManager.cancelAll()
    }

    @Test
    fun ejectionChannelIsCreatedWithHighImportanceAndLockscreenVisibility() {
        val channel = sysNotificationManager.getNotificationChannel(ReelNotificationManager.CHANNEL_ID_EJECTION)
        assertNotNull(channel)
        assertEquals(NotificationManager.IMPORTANCE_HIGH, channel.importance)
        assertEquals("Doomscroll Ejection Alerts", channel.name.toString())
        assertTrue(channel.shouldVibrate())
    }

    @Test
    fun doomscrollEjectionNotificationContentAndPriorityMatchSpecification() {
        sysNotificationManager.cancelAll()
        val ejectionId = "ejection_timer_test_1001"
        notificationManager.showEjectionNotification(EjectionType.DOOMSCROLL_LIMIT, ejectionId)

        val shadow = shadowOf(sysNotificationManager)
        val notification = shadow.allNotifications.single()
        val shadowNotification = shadowOf(notification)

        assertEquals("Doomscrolling Interrupted!", shadowNotification.contentTitle)
        assertEquals(
            "You've been pulled out of endless scrolling. Take a moment to refocus and get back to what matters.",
            shadowNotification.contentText
        )
        assertEquals(NotificationCompat.PRIORITY_HIGH, notification.priority)
        assertEquals(NotificationCompat.VISIBILITY_PUBLIC, notification.visibility)
        assertNotNull(notification.contentIntent)
    }

    @Test
    fun dailyLimitEjectionNotificationContentMatchesSpecification() {
        sysNotificationManager.cancelAll()
        val ejectionId = "ejection_daily_test_1002"
        notificationManager.showEjectionNotification(EjectionType.DAILY_LIMIT, ejectionId)

        val shadow = shadowOf(sysNotificationManager)
        val notification = shadow.allNotifications.single()
        val shadowNotification = shadowOf(notification)

        assertEquals("Daily Limit Reached!", shadowNotification.contentTitle)
        assertEquals(
            "You've reached your daily limit for scrolling. Take a moment to refocus and get back to what matters.",
            shadowNotification.contentText
        )
    }

    @Test
    fun idempotencyPreventsDuplicateNotificationsForSameEjectionId() {
        sysNotificationManager.cancelAll()
        val ejectionId = "ejection_timer_same_event_2001"

        notificationManager.showEjectionNotification(EjectionType.DOOMSCROLL_LIMIT, ejectionId)
        notificationManager.showEjectionNotification(EjectionType.DOOMSCROLL_LIMIT, ejectionId)
        notificationManager.showEjectionNotification(EjectionType.DOOMSCROLL_LIMIT, ejectionId)

        val shadow = shadowOf(sysNotificationManager)
        assertEquals("Should only deliver exactly 1 notification per unique ejectionId", 1, shadow.allNotifications.size)
    }

    @Test
    fun distinctEjectionIdsDeliverSeparateNotifications() {
        sysNotificationManager.cancelAll()

        notificationManager.showEjectionNotification(EjectionType.DOOMSCROLL_LIMIT, "ejection_event_1")
        notificationManager.showEjectionNotification(EjectionType.DAILY_LIMIT, "ejection_event_2")

        val shadow = shadowOf(sysNotificationManager)
        assertEquals(2, shadow.allNotifications.size)
    }

    @Test
    fun processDeathRecoveryDeliversUnnotifiedPendingEjection() {
        sysNotificationManager.cancelAll()
        val pendingId = "ejection_unnotified_crash_3001"

        // Simulate event persistence right before process death (e.g. killed before notify finishes)
        notificationManager.recordPendingEjection(EjectionType.DOOMSCROLL_LIMIT, pendingId)

        // Simulate process restart (new instance initialized with same preferences)
        val recreatedManager = ReelNotificationManager(context, fakePrefsRepo)

        val shadow = shadowOf(sysNotificationManager)
        assertEquals(1, shadow.allNotifications.size)
        val recoveredNotif = shadowOf(shadow.allNotifications.single())
        assertEquals("Doomscrolling Interrupted!", recoveredNotif.contentTitle)
    }

    @Test
    fun processDeathRecoveryDeliversMultipleDistinctPendingEjectionsInQueue() {
        sysNotificationManager.cancelAll()

        // Simulate multiple distinct ejection events saved in persistent queue before process death
        notificationManager.recordPendingEjection(EjectionType.DOOMSCROLL_LIMIT, "ejection_queue_1")
        notificationManager.recordPendingEjection(EjectionType.DAILY_LIMIT, "ejection_queue_2")
        notificationManager.recordPendingEjection(EjectionType.DOOMSCROLL_LIMIT, "ejection_queue_3")

        // Simulate process restart (new instance initialized with same preferences)
        val recreatedManager = ReelNotificationManager(context, fakePrefsRepo)

        val shadow = shadowOf(sysNotificationManager)
        assertEquals("All distinct pending ejection events in queue must be recovered and delivered", 3, shadow.allNotifications.size)
    }

    @Test
    fun permissionDeniedHandlesGracefullyWithoutCrash() {
        val app = context as Application
        shadowOf(app).denyPermissions(android.Manifest.permission.POST_NOTIFICATIONS)

        val beforeCount = shadowOf(sysNotificationManager).allNotifications.size
        notificationManager.showEjectionNotification(EjectionType.DOOMSCROLL_LIMIT, "ejection_denied_test")
        val afterCount = shadowOf(sysNotificationManager).allNotifications.size

        assertEquals(beforeCount, afterCount)
    }

    @Test
    fun channelDisabledHandlesGracefullyWithoutCrash() {
        val channel = sysNotificationManager.getNotificationChannel(ReelNotificationManager.CHANNEL_ID_EJECTION)
        channel.importance = NotificationManager.IMPORTANCE_NONE
        sysNotificationManager.createNotificationChannel(channel)

        notificationManager.showEjectionNotification(EjectionType.DOOMSCROLL_LIMIT, "ejection_disabled_channel")
    }

    @Test
    fun malformedQueueEntriesHandledSafelyAndCleanedUp() {
        sysNotificationManager.cancelAll()
        val prefs = context.getSharedPreferences("reel_notification_manager_prefs", Context.MODE_PRIVATE)

        // Inject malformed strings into the queue set along with a valid one
        prefs.edit().putStringSet(
            ReelNotificationManager.KEY_PENDING_EJECTION_QUEUE,
            setOf("corrupt_entry_no_pipe", "", "valid_id_999|DOOMSCROLL_LIMIT|1700000000000")
        ).apply()

        // Recreate manager to trigger recovery
        val recreatedManager = ReelNotificationManager(context, fakePrefsRepo)

        val shadow = shadowOf(sysNotificationManager)
        assertEquals("Valid entry must recover while malformed entries are discarded safely", 1, shadow.allNotifications.size)
        val notif = shadowOf(shadow.allNotifications.single())
        assertEquals("Doomscrolling Interrupted!", notif.contentTitle)
    }

    @Test
    fun retryRecoveryWhenPermissionReGranted() {
        val app = context as Application
        shadowOf(app).denyPermissions(android.Manifest.permission.POST_NOTIFICATIONS)

        sysNotificationManager.cancelAll()
        notificationManager.showEjectionNotification(EjectionType.DOOMSCROLL_LIMIT, "ejection_perm_retry")

        // 0 notifications while denied
        assertEquals(0, shadowOf(sysNotificationManager).allNotifications.size)

        // Permission re-granted later by user
        shadowOf(app).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)

        // Recovery triggered (e.g. app resume or service reconnection)
        notificationManager.checkAndRecoverPendingEjectionNotification()

        // Delivered now that permission is granted
        assertEquals(1, shadowOf(sysNotificationManager).allNotifications.size)
    }

    @Test
    fun notifiedSetBoundedSizeCleanup() {
        sysNotificationManager.cancelAll()

        // Post 105 distinct ejection notifications
        for (i in 1..105) {
            notificationManager.showEjectionNotification(EjectionType.DOOMSCROLL_LIMIT, "ejection_bounded_$i")
        }

        val prefs = context.getSharedPreferences("reel_notification_manager_prefs", Context.MODE_PRIVATE)
        val notifiedSet = prefs.getStringSet(ReelNotificationManager.KEY_NOTIFIED_EJECTION_IDS, emptySet()) ?: emptySet()

        // Size must be bounded to at most 100 entries
        assertTrue("Notified set size must be bounded (<= 100)", notifiedSet.size <= 100)
    }
}
