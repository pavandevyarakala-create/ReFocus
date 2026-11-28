package com.reeltrak.app.services.notifications

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.util.Log
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.reeltrak.app.MainActivity
import com.reeltrak.app.R
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton
import com.reeltrak.app.domain.repository.PreferencesRepository

enum class EjectionType {
    DOOMSCROLL_LIMIT,
    DAILY_LIMIT
}

@Singleton
class ReelNotificationManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val preferencesRepository: PreferencesRepository
) {

    private val notificationManager = NotificationManagerCompat.from(context)
    private var notificationsEnabled = true
    private val notificationPrefs: SharedPreferences = context.getSharedPreferences(NOTIFICATION_PREFS, Context.MODE_PRIVATE)
    private val cooldownNotificationIdCounter: java.util.concurrent.atomic.AtomicInteger

    companion object {
        private const val NOTIFICATION_PREFS = "reel_notification_manager_prefs"
        private const val KEY_NEXT_COOLDOWN_NOTIFICATION_ID = "next_cooldown_notification_id"

        // Channel V2 identifiers to migrate from older low-importance/non-vibrating system channel registrations
        const val CHANNEL_ID_LIMITS = "channel_limits_v2"
        const val CHANNEL_ID_STREAKS = "channel_streaks_v2"
        const val CHANNEL_ID_SUMMARY = "channel_summary_v2"
        const val CHANNEL_ID_COOLDOWN = "channel_cooldown_reminders_v2"
        const val CHANNEL_ID_EJECTION = "channel_ejection_v2"

        const val NOTIFICATION_ID_LIMIT_WARNING = 1001
        const val NOTIFICATION_ID_LIMIT_REACHED = 1002
        const val NOTIFICATION_ID_STREAK = 1003
        const val NOTIFICATION_ID_SUMMARY = 1004
        const val NOTIFICATION_ID_ACHIEVEMENT = 1005
        const val NOTIFICATION_ID_INACTIVITY = 1006
        const val NOTIFICATION_ID_STRICT_OFF_DAILY_LIMIT = 1007
        const val NOTIFICATION_ID_COOLDOWN_BASE = 2000
        const val NOTIFICATION_ID_EJECTION_BASE = 3000

        const val KEY_LAST_NOTIFIED_EJECTION_ID = "last_notified_ejection_id"
        const val KEY_NOTIFIED_EJECTION_IDS = "notified_ejection_ids_set"
        const val KEY_PENDING_EJECTION_QUEUE = "pending_ejection_queue_set"
        const val KEY_PENDING_EJECTION_ID = "pending_ejection_id"
        const val KEY_PENDING_EJECTION_TYPE = "pending_ejection_type"
        const val KEY_PENDING_EJECTION_TIMESTAMP = "pending_ejection_timestamp"

        const val DOOMSCROLL_INTRODUCTORY_TITLE = "You're About to Doomscroll!"
        const val DOOMSCROLL_INTRODUCTORY_MESSAGE = "Pause for a moment. Is this really how you want to spend your time?"

        val COOLDOWN_MOTIVATIONAL_MESSAGES = listOf(
            "You opened this app for a reason. Don't lose yourself in endless scrolling.",
            "Your time is precious. Is this really how you want to spend it?",
            "One more scroll can become an hour. Take control of your attention.",
            "The life you want is outside this screen. Go live it.",
            "You deserve a break from scrolling. Give your mind some peace."
        )
    }

    init {
        val initialId = notificationPrefs.getInt(KEY_NEXT_COOLDOWN_NOTIFICATION_ID, NOTIFICATION_ID_COOLDOWN_BASE)
        cooldownNotificationIdCounter = java.util.concurrent.atomic.AtomicInteger(maxOf(NOTIFICATION_ID_COOLDOWN_BASE, initialId))
        createChannels()
        checkAndRecoverPendingEjectionNotification()
        CoroutineScope(Dispatchers.IO).launch {
            preferencesRepository.notificationsEnabled.collect { isEnabled ->
                notificationsEnabled = isEnabled
            }
        }
    }

    private fun getNextCooldownNotificationId(): Int = synchronized(notificationPrefs) {
        val id = cooldownNotificationIdCounter.getAndIncrement()
        notificationPrefs.edit().putInt(KEY_NEXT_COOLDOWN_NOTIFICATION_ID, cooldownNotificationIdCounter.get()).apply()
        id
    }

    private fun createChannels() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        // Clean up legacy v1 channels if present so Android system settings migrate cleanly to V2 high-importance channels
        val legacyChannelIds = listOf("channel_limits", "channel_streaks", "channel_summary", "channel_cooldown_reminders", "channel_ejection")
        for (oldId in legacyChannelIds) {
            try {
                if (manager.getNotificationChannel(oldId) != null) {
                    manager.deleteNotificationChannel(oldId)
                    Log.i("ReelNotificationManager", "Migrated and deleted legacy notification channel: $oldId")
                }
            } catch (e: Exception) {
                Log.w("ReelNotificationManager", "Could not delete legacy channel $oldId: ${e.message}")
            }
        }

        val defaultSoundUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
        val vibrationPattern = longArrayOf(0L, 250L, 250L, 250L)
        val audioAttributes = AudioAttributes.Builder()
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .setUsage(AudioAttributes.USAGE_NOTIFICATION)
            .build()

        val limitsChannel = NotificationChannel(
            CHANNEL_ID_LIMITS,
            "Daily limits and progress",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Alerts as you approach or reach your daily reel limit"
            enableVibration(true)
            setVibrationPattern(vibrationPattern)
            setSound(defaultSoundUri, audioAttributes)
            enableLights(true)
            setShowBadge(true)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        }

        val streaksChannel = NotificationChannel(
            CHANNEL_ID_STREAKS,
            "Streaks and milestones",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Updates for streak progress and milestone badges"
            enableVibration(true)
            setVibrationPattern(vibrationPattern)
            setSound(defaultSoundUri, audioAttributes)
            enableLights(true)
            setShowBadge(true)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        }

        val summaryChannel = NotificationChannel(
            CHANNEL_ID_SUMMARY,
            "Daily summary and reset",
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = "Morning updates when your daily counter resets"
            enableVibration(true)
            setSound(defaultSoundUri, audioAttributes)
        }

        val cooldownChannel = NotificationChannel(
            CHANNEL_ID_COOLDOWN,
            "Mindful reminders",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Mindful reminders when attempting to scroll"
            enableVibration(true)
            setVibrationPattern(vibrationPattern)
            setSound(defaultSoundUri, audioAttributes)
            enableLights(true)
            setShowBadge(true)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        }

        val ejectionChannel = NotificationChannel(
            CHANNEL_ID_EJECTION,
            "Doomscroll Ejection Alerts",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Alerts when you are pulled out of endless scrolling or daily limits"
            enableVibration(true)
            setVibrationPattern(vibrationPattern)
            setSound(defaultSoundUri, audioAttributes)
            enableLights(true)
            setShowBadge(true)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        }

        manager.createNotificationChannel(limitsChannel)
        manager.createNotificationChannel(streaksChannel)
        manager.createNotificationChannel(summaryChannel)
        manager.createNotificationChannel(cooldownChannel)
        manager.createNotificationChannel(ejectionChannel)
        Log.d("ReelNotificationManager", "Notification channels v2 created with IMPORTANCE_HIGH and sound/vibration")
    }

    private fun getPendingIntent(): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
        }
        return PendingIntent.getActivity(
            context,
            1,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    /**
     * Submits a notification while executing and logging all 8 required Android presentation diagnostics:
     * 1. Trigger condition reached
     * 2. Function called
     * 3. POST_NOTIFICATIONS permission status
     * 4. Channel ID used
     * 5. Actual runtime channel importance
     * 6. App & system notification enablement status
     * 7. Submission status to Android OS
     * 8. Exception/failure details
     *
     * Returns true if successfully submitted to Android; false otherwise.
     */
    private fun submitNotificationWithDiagnostics(
        notificationType: String,
        notificationId: Int,
        channelId: String,
        builder: NotificationCompat.Builder
    ): Boolean {
        Log.i("ReelNotificationManager", "[DIAGNOSTIC] 1. Trigger condition reached for '$notificationType'")
        Log.i("ReelNotificationManager", "[DIAGNOSTIC] 2. Notification function called: id=$notificationId, type='$notificationType'")

        val hasPostPermission = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            androidx.core.content.ContextCompat.checkSelfPermission(
                context,
                android.Manifest.permission.POST_NOTIFICATIONS
            ) == android.content.pm.PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
        Log.i("ReelNotificationManager", "[DIAGNOSTIC] 3. Required POST_NOTIFICATIONS permission granted: $hasPostPermission")

        Log.i("ReelNotificationManager", "[DIAGNOSTIC] 4. Channel ID being used: '$channelId'")

        var actualChannelImportance = -1
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val sysManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            var channel = sysManager.getNotificationChannel(channelId)
            if (channel == null) {
                createChannels()
                channel = sysManager.getNotificationChannel(channelId)
            }
            actualChannelImportance = channel?.importance ?: -1
        }
        Log.i("ReelNotificationManager", "[DIAGNOSTIC] 5. Actual runtime channel importance: $actualChannelImportance (High=${NotificationManager.IMPORTANCE_HIGH})")

        val isAppNotifEnabled = notificationManager.areNotificationsEnabled()
        val isAppPrefEnabled = notificationsEnabled
        Log.i("ReelNotificationManager", "[DIAGNOSTIC] 6. Notifications enabled: appPref=$isAppPrefEnabled, systemEnabled=$isAppNotifEnabled")

        if (!hasPostPermission) {
            Log.w("ReelNotificationManager", "[DIAGNOSTIC_FAILURE] Notification '$notificationType' skipped: POST_NOTIFICATIONS permission missing")
            return false
        }

        if (!isAppPrefEnabled || !isAppNotifEnabled) {
            Log.w("ReelNotificationManager", "[DIAGNOSTIC_FAILURE] Notification '$notificationType' skipped: notifications disabled (appPref=$isAppPrefEnabled, sys=$isAppNotifEnabled)")
            return false
        }

        if (actualChannelImportance == NotificationManager.IMPORTANCE_NONE) {
            Log.w("ReelNotificationManager", "[DIAGNOSTIC_FAILURE] Notification '$notificationType' skipped: channel '$channelId' blocked by user in system settings (IMPORTANCE_NONE)")
            return false
        }

        return try {
            val notification = builder.build()
            notificationManager.notify(notificationId, notification)
            Log.i("ReelNotificationManager", "[DIAGNOSTIC_SUCCESS] 7. Notification '$notificationType' successfully submitted to Android: id=$notificationId, channel='$channelId'")
            true
        } catch (e: SecurityException) {
            Log.e("ReelNotificationManager", "[DIAGNOSTIC_FAILURE] 8. SecurityException submitting '$notificationType': ${e.message}", e)
            false
        } catch (e: Throwable) {
            Log.e("ReelNotificationManager", "[DIAGNOSTIC_FAILURE] 8. Exception submitting '$notificationType': ${e.message}", e)
            false
        }
    }

    fun showProgressMilestoneNotification(percentage: Int, reelsRemaining: Int) {
        val title: String
        val message: String

        when (percentage) {
            25 -> {
                title = "Checking in on your scroll"
                message = "You've been scrolling for a bit. Maybe slow down."
            }
            50 -> {
                title = "Halfway through your limit"
                message = "Take a second. Do you actually want to keep scrolling?"
            }
            75 -> {
                title = "Getting close to your limit"
                message = "You're getting close to your screen time limit. Take a moment to check in with yourself."
            }
            90 -> {
                title = "Nearly at your limit"
                message = "Just a few reels left. Is it worth continuing?"
            }
            else -> {
                title = "Daily limit notice"
                message = "You're getting close to your daily limit. Consider taking a break."
            }
        }

        val defaultSound = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
        val vibrationPattern = longArrayOf(0L, 250L, 250L, 250L)

        val builder = NotificationCompat.Builder(context, CHANNEL_ID_LIMITS)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(message)
            .setStyle(NotificationCompat.BigTextStyle().bigText(message))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setDefaults(NotificationCompat.DEFAULT_ALL)
            .setVibrate(vibrationPattern)
            .setSound(defaultSound)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setContentIntent(getPendingIntent())
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setAutoCancel(true)

        submitNotificationWithDiagnostics("ProgressMilestone_${percentage}%", NOTIFICATION_ID_LIMIT_WARNING, CHANNEL_ID_LIMITS, builder)
    }

    fun showStrictModeOffDailyLimitNotification() {
        val today = java.time.LocalDate.now().toString()
        val notifPrefs = context.getSharedPreferences("reel_notif_prefs", Context.MODE_PRIVATE)
        val lastSentDate = notifPrefs.getString("last_strict_off_daily_limit_notif_date", null)
        if (lastSentDate == today) {
            return
        }

        val title = "Daily limit reached!"
        val message = "You've crossed your daily Reels limit. Turn on Strict Mode to help yourself stay in control."

        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra("open_strict_mode", true)
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            NOTIFICATION_ID_STRICT_OFF_DAILY_LIMIT,
            intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val defaultSound = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
        val vibrationPattern = longArrayOf(0L, 250L, 150L, 250L)

        val builder = NotificationCompat.Builder(context, CHANNEL_ID_LIMITS)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(message)
            .setStyle(NotificationCompat.BigTextStyle().bigText(message))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setDefaults(NotificationCompat.DEFAULT_ALL)
            .setVibrate(vibrationPattern)
            .setSound(defaultSound)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setContentIntent(pendingIntent)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setAutoCancel(true)

        notifPrefs.edit().putString("last_strict_off_daily_limit_notif_date", today).apply()
        submitNotificationWithDiagnostics("StrictModeOffDailyLimit", NOTIFICATION_ID_STRICT_OFF_DAILY_LIMIT, CHANNEL_ID_LIMITS, builder)
    }

    fun showLimitReachedNotification() {
        val title = "Daily limit reached"
        val message = "You've reached your limit. Time to call it a day."

        val defaultSound = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
        val vibrationPattern = longArrayOf(0L, 250L, 250L, 250L)

        val builder = NotificationCompat.Builder(context, CHANNEL_ID_LIMITS)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(message)
            .setStyle(NotificationCompat.BigTextStyle().bigText(message))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setDefaults(NotificationCompat.DEFAULT_ALL)
            .setVibrate(vibrationPattern)
            .setSound(defaultSound)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setContentIntent(getPendingIntent())
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setAutoCancel(true)

        submitNotificationWithDiagnostics("LimitReached", NOTIFICATION_ID_LIMIT_REACHED, CHANNEL_ID_LIMITS, builder)
    }

    fun showStreakMilestoneNotification(milestone: Int) {
        val title = "Streak milestone"
        val message = "Another day, nice. You've reached a ${milestone}-day streak."

        val defaultSound = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
        val vibrationPattern = longArrayOf(0L, 250L, 250L, 250L)

        val builder = NotificationCompat.Builder(context, CHANNEL_ID_STREAKS)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(message)
            .setStyle(NotificationCompat.BigTextStyle().bigText(message))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setDefaults(NotificationCompat.DEFAULT_ALL)
            .setVibrate(vibrationPattern)
            .setSound(defaultSound)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setContentIntent(getPendingIntent())
            .setCategory(NotificationCompat.CATEGORY_EVENT)
            .setAutoCancel(true)

        submitNotificationWithDiagnostics("StreakMilestone_${milestone}", NOTIFICATION_ID_STREAK, CHANNEL_ID_STREAKS, builder)
    }

    fun showAchievementUnlockedNotification(badgeName: String, milestone: Int) {
        val title = "Achievement unlocked"
        val message = "You earned the $badgeName badge for $milestone days of mindful scrolling."

        val defaultSound = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
        val vibrationPattern = longArrayOf(0L, 250L, 250L, 250L)

        val builder = NotificationCompat.Builder(context, CHANNEL_ID_STREAKS)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(message)
            .setStyle(NotificationCompat.BigTextStyle().bigText(message))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setDefaults(NotificationCompat.DEFAULT_ALL)
            .setVibrate(vibrationPattern)
            .setSound(defaultSound)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setContentIntent(getPendingIntent())
            .setCategory(NotificationCompat.CATEGORY_EVENT)
            .setAutoCancel(true)

        submitNotificationWithDiagnostics("AchievementUnlocked_${badgeName}", NOTIFICATION_ID_ACHIEVEMENT, CHANNEL_ID_STREAKS, builder)
    }

    fun showDailySummaryNotification(savedStreak: Boolean) {
        val title = if (savedStreak) "Counter reset" else "Fresh start"
        val message = if (savedStreak) {
            "You kept it in check yesterday. Your daily count is reset for today."
        } else {
            "A new day has started. Your counter is ready."
        }

        val builder = NotificationCompat.Builder(context, CHANNEL_ID_SUMMARY)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(message)
            .setStyle(NotificationCompat.BigTextStyle().bigText(message))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setContentIntent(getPendingIntent())
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setAutoCancel(true)

        submitNotificationWithDiagnostics("DailySummary", NOTIFICATION_ID_SUMMARY, CHANNEL_ID_SUMMARY, builder)
    }

    fun showInactivityCheckInNotification() {
        val title = "Check in with your day"
        val message = "Whenever you're ready, see how today's scrolling is tracking."

        val builder = NotificationCompat.Builder(context, CHANNEL_ID_SUMMARY)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(message)
            .setStyle(NotificationCompat.BigTextStyle().bigText(message))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setContentIntent(getPendingIntent())
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setAutoCancel(true)

        submitNotificationWithDiagnostics("InactivityCheckIn", NOTIFICATION_ID_INACTIVITY, CHANNEL_ID_SUMMARY, builder)
    }

    /**
     * Shows a motivational notification when the user attempts to enter Instagram Reels during active cooldown.
     * Always uses Android system notifications on the dedicated channel.
     * Never reveals or mentions 20 minutes, cooldown, restrictions, or timer thresholds.
     */
    fun showCooldownMotivationalNotification(isIntroductory: Boolean, motivationalIndex: Int) {
        val title = DOOMSCROLL_INTRODUCTORY_TITLE
        val message = if (isIntroductory) {
            DOOMSCROLL_INTRODUCTORY_MESSAGE
        } else {
            val safeIndex = ((motivationalIndex % COOLDOWN_MOTIVATIONAL_MESSAGES.size) + COOLDOWN_MOTIVATIONAL_MESSAGES.size) % COOLDOWN_MOTIVATIONAL_MESSAGES.size
            COOLDOWN_MOTIVATIONAL_MESSAGES[safeIndex]
        }

        val notificationId = getNextCooldownNotificationId()
        val defaultSound = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
        val vibrationPattern = longArrayOf(0L, 250L, 250L, 250L)

        val builder = NotificationCompat.Builder(context, CHANNEL_ID_COOLDOWN)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(message)
            .setStyle(NotificationCompat.BigTextStyle().bigText(message))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setDefaults(NotificationCompat.DEFAULT_ALL)
            .setVibrate(vibrationPattern)
            .setSound(defaultSound)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setContentIntent(getPendingIntent())
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setAutoCancel(true)

        submitNotificationWithDiagnostics("CooldownMotivational_${if (isIntroductory) "Intro" else "Msg"}", notificationId, CHANNEL_ID_COOLDOWN, builder)
    }

    /**
     * Persists a pending ejection event in the persistent pending queue so multiple distinct
     * ejection events cannot overwrite each other prior to notification recovery.
     */
    fun recordPendingEjection(type: EjectionType, ejectionId: String) {
        synchronized(notificationPrefs) {
            val notifiedSet = notificationPrefs.getStringSet(KEY_NOTIFIED_EJECTION_IDS, emptySet()) ?: emptySet()
            if (notifiedSet.contains(ejectionId)) return

            val pendingSet = HashSet(notificationPrefs.getStringSet(KEY_PENDING_EJECTION_QUEUE, emptySet()) ?: emptySet())
            val entry = "$ejectionId|${type.name}|${System.currentTimeMillis()}"
            if (pendingSet.none { it.startsWith("$ejectionId|") }) {
                pendingSet.add(entry)
                notificationPrefs.edit().putStringSet(KEY_PENDING_EJECTION_QUEUE, pendingSet).apply()
            }
        }
    }

    /**
     * Checks the persistent ejection event queue for any un-notified ejection events
     * (e.g. from process termination or app recreation) and attempts delivery for each.
     * Safely ignores and cleans up any malformed or corrupted entries.
     */
    fun checkAndRecoverPendingEjectionNotification() {
        val pendingEntries = synchronized(notificationPrefs) {
            (notificationPrefs.getStringSet(KEY_PENDING_EJECTION_QUEUE, emptySet()) ?: emptySet()).toList()
        }
        val legacyId = synchronized(notificationPrefs) { notificationPrefs.getString(KEY_PENDING_EJECTION_ID, null) }
        val legacyTypeStr = synchronized(notificationPrefs) { notificationPrefs.getString(KEY_PENDING_EJECTION_TYPE, null) }

        if (pendingEntries.isEmpty() && legacyId == null) return

        Log.i("ReelNotificationManager", "[EJECTION_NOTIFICATION_RECOVERY] Found ${pendingEntries.size} queued events (legacyId=$legacyId) to recover")

        // 1. Recover legacy single slot if present
        if (legacyId != null && legacyTypeStr != null) {
            val legacyType = try { EjectionType.valueOf(legacyTypeStr) } catch (_: Exception) { EjectionType.DOOMSCROLL_LIMIT }
            showEjectionNotification(legacyType, legacyId)
        }

        // 2. Recover persistent queue with corruption safety
        val corruptEntries = mutableListOf<String>()
        for (entry in pendingEntries) {
            val parts = entry.split("|")
            if (parts.size >= 2 && parts[0].isNotBlank()) {
                val ejectionId = parts[0]
                val typeStr = parts[1]
                val type = try { EjectionType.valueOf(typeStr) } catch (_: Exception) { EjectionType.DOOMSCROLL_LIMIT }

                val notifiedSet = synchronized(notificationPrefs) {
                    notificationPrefs.getStringSet(KEY_NOTIFIED_EJECTION_IDS, emptySet()) ?: emptySet()
                }
                if (!notifiedSet.contains(ejectionId)) {
                    Log.i("ReelNotificationManager", "[EJECTION_NOTIFICATION_RECOVERY] Recovering queued ejection event: id=$ejectionId, type=$type")
                    showEjectionNotification(type, ejectionId)
                } else {
                    synchronized(notificationPrefs) {
                        val currentPending = HashSet(notificationPrefs.getStringSet(KEY_PENDING_EJECTION_QUEUE, emptySet()) ?: emptySet())
                        currentPending.removeAll { it.startsWith("$ejectionId|") }
                        notificationPrefs.edit().putStringSet(KEY_PENDING_EJECTION_QUEUE, currentPending).apply()
                    }
                }
            } else {
                corruptEntries.add(entry)
            }
        }

        if (corruptEntries.isNotEmpty()) {
            synchronized(notificationPrefs) {
                val currentPending = HashSet(notificationPrefs.getStringSet(KEY_PENDING_EJECTION_QUEUE, emptySet()) ?: emptySet())
                currentPending.removeAll(corruptEntries.toSet())
                notificationPrefs.edit().putStringSet(KEY_PENDING_EJECTION_QUEUE, currentPending).apply()
                Log.w("ReelNotificationManager", "[EJECTION_NOTIFICATION_CLEANUP] Cleaned up ${corruptEntries.size} malformed pending queue entries")
            }
        }
    }

    /**
     * Immediately posts a high-priority ejection notification explaining that the user
     * has been pulled out of endless scrolling. Guaranteed to be recreation-safe,
     * queue-persisted, and strictly idempotent.
     */
    fun showEjectionNotification(type: EjectionType, ejectionId: String) {
        val notifiedSet = synchronized(notificationPrefs) {
            notificationPrefs.getStringSet(KEY_NOTIFIED_EJECTION_IDS, emptySet()) ?: emptySet()
        }
        val lastNotified = synchronized(notificationPrefs) { notificationPrefs.getString(KEY_LAST_NOTIFIED_EJECTION_ID, null) }

        if (notifiedSet.contains(ejectionId) || ejectionId == lastNotified) {
            Log.i("ReelNotificationManager", "[EJECTION_NOTIFICATION_SKIP] Already notified for ejectionId: $ejectionId")
            synchronized(notificationPrefs) {
                val currentPending = HashSet(notificationPrefs.getStringSet(KEY_PENDING_EJECTION_QUEUE, emptySet()) ?: emptySet())
                if (currentPending.removeIf { it.startsWith("$ejectionId|") }) {
                    notificationPrefs.edit().putStringSet(KEY_PENDING_EJECTION_QUEUE, currentPending).apply()
                }
            }
            return
        }

        // Record in pending queue before attempting notification delivery
        recordPendingEjection(type, ejectionId)

        val title = if (type == EjectionType.DAILY_LIMIT) "Daily Limit Reached!" else "Doomscrolling Interrupted!"
        val message = if (type == EjectionType.DAILY_LIMIT) {
            "You've reached your daily limit for scrolling. Take a moment to refocus and get back to what matters."
        } else {
            "You've been pulled out of endless scrolling. Take a moment to refocus and get back to what matters."
        }

        val notificationId = NOTIFICATION_ID_EJECTION_BASE + ((ejectionId.hashCode() and 0x7FFFFFFF) % 1000)
        val defaultSound = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
        val vibrationPattern = longArrayOf(0L, 250L, 250L, 250L)

        val builder = NotificationCompat.Builder(context, CHANNEL_ID_EJECTION)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(message)
            .setStyle(NotificationCompat.BigTextStyle().bigText(message))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setDefaults(NotificationCompat.DEFAULT_ALL)
            .setVibrate(vibrationPattern)
            .setSound(defaultSound)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setWhen(System.currentTimeMillis())
            .setShowWhen(true)
            .setContentIntent(getPendingIntent())
            .setAutoCancel(true)

        val isPosted = submitNotificationWithDiagnostics("Ejection_${type.name}", notificationId, CHANNEL_ID_EJECTION, builder)

        if (isPosted) {
            // MARK COMPLETE ONLY AFTER SUCCESSFUL NOTIFICATION POSTING
            synchronized(notificationPrefs) {
                val currentNotified = HashSet(notificationPrefs.getStringSet(KEY_NOTIFIED_EJECTION_IDS, emptySet()) ?: emptySet())
                currentNotified.add(ejectionId)

                // Limit size of notified history set to last 100 IDs
                if (currentNotified.size > 100) {
                    val trimmed = currentNotified.toList().takeLast(80).toSet()
                    currentNotified.clear()
                    currentNotified.addAll(trimmed)
                }

                val currentPending = HashSet(notificationPrefs.getStringSet(KEY_PENDING_EJECTION_QUEUE, emptySet()) ?: emptySet())
                currentPending.removeAll { it.startsWith("$ejectionId|") }

                notificationPrefs.edit()
                    .putStringSet(KEY_NOTIFIED_EJECTION_IDS, currentNotified)
                    .putStringSet(KEY_PENDING_EJECTION_QUEUE, currentPending)
                    .putString(KEY_LAST_NOTIFIED_EJECTION_ID, ejectionId)
                    .remove(KEY_PENDING_EJECTION_ID)
                    .remove(KEY_PENDING_EJECTION_TYPE)
                    .remove(KEY_PENDING_EJECTION_TIMESTAMP)
                    .apply()
            }
        }
    }

    fun showSituationalNotification(decision: NotificationDecision) {
        if (!notificationsEnabled && decision.priority != NotificationPriority.CRITICAL) return
        val channelId = when (decision.priority) {
            NotificationPriority.CRITICAL -> CHANNEL_ID_EJECTION
            NotificationPriority.HIGH, NotificationPriority.MEDIUM -> CHANNEL_ID_LIMITS
            NotificationPriority.LOW -> CHANNEL_ID_SUMMARY
        }
        val priority = when (decision.priority) {
            NotificationPriority.CRITICAL, NotificationPriority.HIGH -> NotificationCompat.PRIORITY_HIGH
            NotificationPriority.MEDIUM -> NotificationCompat.PRIORITY_DEFAULT
            NotificationPriority.LOW -> NotificationCompat.PRIORITY_LOW
        }
        val defaultSound = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
        val vibrationPattern = longArrayOf(0L, 250L, 250L, 250L)

        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            decision.scenario.ordinal,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val builder = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(decision.title)
            .setContentText(decision.message)
            .setStyle(NotificationCompat.BigTextStyle().bigText(decision.message))
            .setPriority(priority)
            .setDefaults(NotificationCompat.DEFAULT_ALL)
            .setVibrate(vibrationPattern)
            .setSound(defaultSound)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)

        val notificationId = 4000 + decision.scenario.ordinal
        submitNotificationWithDiagnostics("Situational_${decision.scenario.name}", notificationId, channelId, builder)
    }
}
