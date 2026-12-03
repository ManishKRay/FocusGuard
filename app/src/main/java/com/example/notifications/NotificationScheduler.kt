package com.example.notifications

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import com.example.R
import java.util.Calendar

/**
 * Schedules offline-first daily focus reminders, allowance-ended lock alerts,
 * and lock/cooldown phase transition alerts across Android 7.0 (API 24) through Android 16 (API 36).
 */
class NotificationScheduler(private val context: Context) {

    fun ensureChannelsCreated() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            ?: return

        val reminderChannel = NotificationChannel(
            CHANNEL_REMINDERS,
            context.getString(R.string.channel_reminders_name),
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = context.getString(R.string.channel_reminders_desc)
        }

        val lockEventsChannel = NotificationChannel(
            CHANNEL_LOCK_EVENTS,
            context.getString(R.string.channel_lock_events_name),
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = context.getString(R.string.channel_lock_events_desc)
        }

        val monitorChannel = NotificationChannel(
            CHANNEL_MONITOR,
            "Active Guard Monitor",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Persistent status while FocusGuard enforces active app timers and locks."
            setShowBadge(false)
        }

        nm.createNotificationChannel(reminderChannel)
        nm.createNotificationChannel(lockEventsChannel)
        nm.createNotificationChannel(monitorChannel)
    }

    fun scheduleDailyReminder(hour: Int, minute: Int) {
        ensureChannelsCreated()
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val intent = Intent(context, FocusGuardReminderReceiver::class.java).apply {
            action = FocusGuardReminderReceiver.ACTION_DAILY_REMINDER
        }
        val pi = PendingIntent.getBroadcast(
            context,
            REQ_DAILY_REMINDER,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val cal = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE, minute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            if (timeInMillis <= System.currentTimeMillis()) {
                add(Calendar.DAY_OF_YEAR, 1)
            }
        }

        alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, cal.timeInMillis, pi)
    }

    fun cancelDailyReminder() {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val intent = Intent(context, FocusGuardReminderReceiver::class.java).apply {
            action = FocusGuardReminderReceiver.ACTION_DAILY_REMINDER
        }
        val pi = PendingIntent.getBroadcast(
            context,
            REQ_DAILY_REMINDER,
            intent,
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        ) ?: return
        alarmManager.cancel(pi)
    }

    fun scheduleLockTransitionAlerts(
        packageName: String,
        appName: String,
        allowanceEndTimeMillis: Long,
        lockEndTimeMillis: Long,
        cooldownEndTimeMillis: Long
    ) {
        ensureChannelsCreated()
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val baseCode = (packageName.hashCode() and 0x0FFF) * 3 + 1000
        val now = System.currentTimeMillis()

        if (allowanceEndTimeMillis > now) {
            val allowEndIntent = Intent(context, FocusGuardReminderReceiver::class.java).apply {
                action = FocusGuardReminderReceiver.ACTION_ALLOWANCE_ENDED
                putExtra(FocusGuardReminderReceiver.EXTRA_APP_NAME, appName)
            }
            val allowPi = PendingIntent.getBroadcast(
                context,
                baseCode,
                allowEndIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, allowanceEndTimeMillis, allowPi)
        }

        if (lockEndTimeMillis > now) {
            val cooldownIntent = Intent(context, FocusGuardReminderReceiver::class.java).apply {
                action = FocusGuardReminderReceiver.ACTION_COOLDOWN_STARTED
                putExtra(FocusGuardReminderReceiver.EXTRA_APP_NAME, appName)
            }
            val cooldownPi = PendingIntent.getBroadcast(
                context,
                baseCode + 1,
                cooldownIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, lockEndTimeMillis, cooldownPi)
        }

        if (cooldownEndTimeMillis > now) {
            val unlockedIntent = Intent(context, FocusGuardReminderReceiver::class.java).apply {
                action = FocusGuardReminderReceiver.ACTION_LOCK_COMPLETED
                putExtra(FocusGuardReminderReceiver.EXTRA_APP_NAME, appName)
            }
            val unlockedPi = PendingIntent.getBroadcast(
                context,
                baseCode + 2,
                unlockedIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, cooldownEndTimeMillis, unlockedPi)
        }
    }

    fun sendImmediateNudge(streakDays: Int) {
        ensureChannelsCreated()
        FocusGuardReminderReceiver.postNotification(
            context = context,
            channelId = CHANNEL_REMINDERS,
            notificationId = NOTIF_ID_TEST,
            title = if (streakDays > 0) "Day $streakDays Focus Streak Alive" else "Protect Your Evening Focus",
            message = if (streakDays > 0) {
                "Great consistency! Lock distracting games or social apps tonight to extend your streak."
            } else {
                "Start a timed lock or usage timer to reclaim calm, distraction-free time."
            }
        )
    }

    companion object {
        const val CHANNEL_REMINDERS = "focusguard_reminders"
        const val CHANNEL_LOCK_EVENTS = "focusguard_lock_events"
        const val CHANNEL_MONITOR = "focusguard_active_monitor"
        private const val REQ_DAILY_REMINDER = 4001
        private const val NOTIF_ID_TEST = 5001
    }
}
