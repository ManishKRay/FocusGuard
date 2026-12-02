package com.example.enforcement

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.data.LockEnforcementStore
import com.example.notifications.NotificationScheduler
import com.example.security.CryptoManager
import com.example.security.SecurityPrefs

/**
 * Re-anchors tamper-resistant timers on device reboot and system clock changes,
 * and re-arms daily reminder alarms.
 */
class BootAndTimeReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        when (action) {
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED -> {
                LockEnforcementStore.adjustForClockChange(context)
            }
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_LOCKED_BOOT_COMPLETED -> {
                LockEnforcementStore.reanchorAfterBoot(context)
                val prefs = SecurityPrefs(context, CryptoManager())
                if (prefs.isDailyReminderEnabled()) {
                    NotificationScheduler(context).scheduleDailyReminder(
                        hour = prefs.getReminderHour(),
                        minute = prefs.getReminderMinute()
                    )
                }
            }
        }
    }
}
