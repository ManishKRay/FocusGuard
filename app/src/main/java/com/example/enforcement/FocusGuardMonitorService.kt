package com.example.enforcement

import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.data.LockEnforcementStore
import com.example.data.LockPhase
import com.example.data.UsageStatsHelper
import com.example.notifications.NotificationScheduler

/**
 * Dual-engine fallback foreground monitor service backed by UsageStatsManager.
 *
 * Ensures timed locks, mandatory cooldowns, and allowance-timer cutoffs still enforce
 * in real time even on Android 13–15 / Xiaomi HyperOS devices where Restricted Settings
 * temporarily blocks Accessibility Service!
 */
class FocusGuardMonitorService : Service() {

    private val handler = Handler(Looper.getMainLooper())
    private var lastForegroundPkg = ""
    private var lastInterceptElapsed = 0L
    private var lastInterceptPkg = ""

    private val pollRunnable = object : Runnable {
        override fun run() {
            val activeStates = LockEnforcementStore.getAllActiveStates(this@FocusGuardMonitorService)
            val blockSettings = LockEnforcementStore.shouldBlockSystemSettingsAccess(this@FocusGuardMonitorService)
            if (activeStates.isEmpty() && !blockSettings) {
                stopSelf()
                return
            }

            val fgPkg = detectForegroundPackage()
            if (fgPkg.isNotEmpty() && fgPkg != packageName) {
                val blocked = LockEnforcementStore.getBlockingRestriction(this@FocusGuardMonitorService, fgPkg)
                if (blocked != null) {
                    val now = SystemClock.elapsedRealtime()
                    if (fgPkg != lastInterceptPkg || now - lastInterceptElapsed > 1500L) {
                        lastInterceptPkg = fgPkg
                        lastInterceptElapsed = now
                        val attempts = LockEnforcementStore.recordBlockedAttempt(this@FocusGuardMonitorService, fgPkg)
                        launchOverlay(
                            mode = LockOverlayActivity.MODE_APP_BLOCKED,
                            packageName = fgPkg,
                            appName = blocked.rule.appName,
                            phaseName = blocked.phase.name,
                            remainingMs = blocked.remainingPhaseMillis,
                            totalRemainingMs = blocked.totalRemainingMillis,
                            blockedAttempts = attempts
                        )
                    }
                } else if (blockSettings && isSettingsOrInstallerPackage(fgPkg)) {
                    val now = SystemClock.elapsedRealtime()
                    if (now - lastInterceptElapsed > 1000L) {
                        lastInterceptElapsed = now
                        lastInterceptPkg = fgPkg
                        val primary = LockEnforcementStore.getPrimaryActiveRestriction(this@FocusGuardMonitorService)
                        launchOverlay(
                            mode = LockOverlayActivity.MODE_ANTI_TAMPER,
                            packageName = fgPkg,
                            appName = "System Settings",
                            phaseName = primary?.phase?.name ?: LockPhase.LOCKED.name,
                            remainingMs = primary?.remainingPhaseMillis ?: 0L,
                            totalRemainingMs = primary?.totalRemainingMillis ?: 0L,
                            blockedAttempts = primary?.rule?.blockedAttempts ?: 0
                        )
                    }
                } else if (isInstallerPackage(fgPkg) &&
                    LockEnforcementStore.shouldBlockSystemTampering(this@FocusGuardMonitorService)
                ) {
                    // Fallback anti-uninstall interception when Package Installer opens during active lock
                    val now = SystemClock.elapsedRealtime()
                    if (now - lastInterceptElapsed > 1200L) {
                        lastInterceptElapsed = now
                        lastInterceptPkg = fgPkg
                        val primary = LockEnforcementStore.getPrimaryActiveRestriction(this@FocusGuardMonitorService)
                        launchOverlay(
                            mode = LockOverlayActivity.MODE_ANTI_TAMPER,
                            packageName = primary?.rule?.packageName ?: packageName,
                            appName = primary?.rule?.appName ?: "Active Lock",
                            phaseName = primary?.phase?.name ?: LockPhase.LOCKED.name,
                            remainingMs = primary?.remainingPhaseMillis ?: 0L,
                            totalRemainingMs = primary?.totalRemainingMillis ?: 0L,
                            blockedAttempts = primary?.rule?.blockedAttempts ?: 0
                        )
                    }
                }
            }

            handler.postDelayed(this, POLL_INTERVAL_MS)
        }
    }

    override fun onCreate() {
        super.onCreate()
        isRunning = true
        NotificationScheduler(this).ensureChannelsCreated()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val notification = buildNotification()
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                startForeground(
                    NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
                )
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
        } catch (_: Exception) {
            stopSelf()
            return START_NOT_STICKY
        }

        handler.removeCallbacks(pollRunnable)
        handler.post(pollRunnable)
        return START_STICKY
    }

    override fun onDestroy() {
        isRunning = false
        handler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun detectForegroundPackage(): String {
        if (!UsageStatsHelper(this).isUsageAccessGranted()) return lastForegroundPkg
        val usm = getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager ?: return lastForegroundPkg
        val now = System.currentTimeMillis()
        return try {
            val events = usm.queryEvents(now - 8_000L, now)
            val event = UsageEvents.Event()
            var latestPkg = lastForegroundPkg
            while (events.hasNextEvent()) {
                events.getNextEvent(event)
                val isForegroundEvent = event.eventType == UsageEvents.Event.MOVE_TO_FOREGROUND ||
                    (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
                        event.eventType == UsageEvents.Event.ACTIVITY_RESUMED)
                if (isForegroundEvent && !event.packageName.isNullOrBlank()) {
                    latestPkg = event.packageName
                }
            }
            lastForegroundPkg = latestPkg
            latestPkg
        } catch (_: Exception) {
            lastForegroundPkg
        }
    }

    private fun isInstallerPackage(pkg: String): Boolean {
        val lower = pkg.lowercase()
        return lower.contains("packageinstaller")
    }

    private fun isSettingsOrInstallerPackage(pkg: String): Boolean {
        val lower = pkg.lowercase()
        return lower == "com.android.settings" ||
            lower.endsWith(".settings") ||
            lower.contains("packageinstaller") ||
            lower == "com.miui.securitycenter"
    }

    private fun launchOverlay(
        mode: String,
        packageName: String,
        appName: String,
        phaseName: String,
        remainingMs: Long,
        totalRemainingMs: Long,
        blockedAttempts: Int
    ) {
        val intent = Intent(this, LockOverlayActivity::class.java).apply {
            addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP or
                    Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS
            )
            putExtra(LockOverlayActivity.EXTRA_MODE, mode)
            putExtra(LockOverlayActivity.EXTRA_PACKAGE_NAME, packageName)
            putExtra(LockOverlayActivity.EXTRA_APP_NAME, appName)
            putExtra(LockOverlayActivity.EXTRA_PHASE, phaseName)
            putExtra(LockOverlayActivity.EXTRA_REMAINING_MS, remainingMs)
            putExtra(LockOverlayActivity.EXTRA_TOTAL_REMAINING_MS, totalRemainingMs)
            putExtra(LockOverlayActivity.EXTRA_BLOCKED_ATTEMPTS, blockedAttempts)
        }
        startActivity(intent)
    }

    private fun buildNotification(): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pi = PendingIntent.getActivity(
            this,
            9001,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val count = LockEnforcementStore.getAllActiveStates(this).size
        return NotificationCompat.Builder(this, NotificationScheduler.CHANNEL_MONITOR)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("FocusGuard Shield Active")
            .setContentText("Monitoring $count active timer${if (count == 1) "" else "s"} & anti-tamper guard")
            .setOngoing(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(pi)
            .build()
    }

    companion object {
        private const val NOTIFICATION_ID = 7011
        private const val POLL_INTERVAL_MS = 750L

        @Volatile
        var isRunning: Boolean = false
            private set

        fun syncRunningState(context: Context, monitorEnabled: Boolean) {
            val shouldRun = monitorEnabled &&
                UsageStatsHelper(context).isUsageAccessGranted() &&
                (LockEnforcementStore.hasAnyActiveRestriction(context) ||
                    LockEnforcementStore.isBlockSystemSettingsEnabled(context))
            if (shouldRun) {
                start(context)
            } else if (isRunning) {
                stop(context)
            }
        }

        fun start(context: Context) {
            val intent = Intent(context.applicationContext, FocusGuardMonitorService::class.java)
            try {
                ContextCompat.startForegroundService(context.applicationContext, intent)
            } catch (_: Exception) {
                // Ignore background FGS restriction if app isn't foregrounded yet
            }
        }

        fun stop(context: Context) {
            val intent = Intent(context.applicationContext, FocusGuardMonitorService::class.java)
            context.applicationContext.stopService(intent)
        }
    }
}
