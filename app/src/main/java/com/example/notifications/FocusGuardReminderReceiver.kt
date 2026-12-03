package com.example.notifications

import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import com.example.MainActivity
import com.example.R
import com.example.enforcement.ProtectionStatusChecker
import com.example.security.CryptoManager
import com.example.security.SecurityPrefs

class FocusGuardReminderReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        val scheduler = NotificationScheduler(context)
        scheduler.ensureChannelsCreated()

        when (action) {
            ACTION_DAILY_REMINDER -> {
                val prefs = SecurityPrefs(context, CryptoManager())
                postNotification(
                    context = context,
                    channelId = NotificationScheduler.CHANNEL_REMINDERS,
                    notificationId = 5100,
                    title = "Daily Focus Check-In",
                    message = "Stay intentional tonight. Lock high-distraction apps early and keep your streak growing."
                )
                if (prefs.isDailyReminderEnabled()) {
                    scheduler.scheduleDailyReminder(prefs.getReminderHour(), prefs.getReminderMinute())
                }
            }
            ACTION_ALLOWANCE_ENDED -> {
                val appName = intent.getStringExtra(EXTRA_APP_NAME) ?: "Your app"
                postNotification(
                    context = context,
                    channelId = NotificationScheduler.CHANNEL_LOCK_EVENTS,
                    notificationId = 5150 + appName.hashCode(),
                    title = "$appName Usage Timer Ended",
                    message = "Allowed usage time is up. $appName is now strictly locked until the timer & cooldown expire."
                )
            }
            ACTION_COOLDOWN_STARTED -> {
                val appName = intent.getStringExtra(EXTRA_APP_NAME) ?: "Your app"
                postNotification(
                    context = context,
                    channelId = NotificationScheduler.CHANNEL_LOCK_EVENTS,
                    notificationId = 5200 + appName.hashCode(),
                    title = "$appName Entered Mandatory Cooldown",
                    message = "Main lock finished. Mandatory cooldown is now running to help prevent impulsive re-opening."
                )
            }
            ACTION_LOCK_COMPLETED -> {
                val appName = intent.getStringExtra(EXTRA_APP_NAME) ?: "Your app"
                postNotification(
                    context = context,
                    channelId = NotificationScheduler.CHANNEL_LOCK_EVENTS,
                    notificationId = 5300 + appName.hashCode(),
                    title = "Focus Session Complete",
                    message = "$appName lock & mandatory cooldown officially expired. Your focus streak has been credited!"
                )
            }
        }
    }

    companion object {
        const val ACTION_DAILY_REMINDER = "com.example.action.DAILY_REMINDER"
        const val ACTION_ALLOWANCE_ENDED = "com.example.action.ALLOWANCE_ENDED"
        const val ACTION_COOLDOWN_STARTED = "com.example.action.COOLDOWN_STARTED"
        const val ACTION_LOCK_COMPLETED = "com.example.action.LOCK_COMPLETED"
        const val EXTRA_APP_NAME = "extra_app_name"

        fun postNotification(
            context: Context,
            channelId: String,
            notificationId: Int,
            title: String,
            message: String
        ) {
            if (!ProtectionStatusChecker.isNotificationPermissionGranted(context)) return
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                ?: return

            val openAppIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val contentPendingIntent = PendingIntent.getActivity(
                context,
                notificationId,
                openAppIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val notification = NotificationCompat.Builder(context, channelId)
                .setSmallIcon(R.mipmap.ic_launcher)
                .setContentTitle(title)
                .setContentText(message)
                .setStyle(NotificationCompat.BigTextStyle().bigText(message))
                .setAutoCancel(true)
                .setContentIntent(contentPendingIntent)
                .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                .build()

            nm.notify(notificationId, notification)
        }
    }
}
