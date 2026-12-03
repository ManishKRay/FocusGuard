package com.example.enforcement

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.example.data.LockEnforcementStore
import com.example.data.LockPhase

/**
 * Primary real-time app blocker, mid-session allowance-cutoff engine, and anti-uninstall guard.
 *
 * 1. Immediately intercepts any foreground launch of an app in LOCKED or COOLDOWN phase.
 * 2. Runs a 1-second active-allowance watchdog so the EXACT second a user's Allowed Usage Timer
 *    expires while they are inside the app, they are kicked out to LockOverlayActivity immediately.
 * 3. Scans ALL accessibility windows across stock Android, Xiaomi HyperOS/MIUI, Samsung OneUI,
 *    OnePlus/OPPO, Vivo, and Huawei to strictly block App Info, Force Stop, Clear Data,
 *    Uninstall dialogs, Device Admin deactivation, and Accessibility service disabling.
 */
class FocusGuardAccessibilityService : AccessibilityService() {

    private var lastInterceptElapsed = 0L
    private var lastInterceptPkg = ""
    @Volatile
    private var currentForegroundPkg = ""

    private val handler = Handler(Looper.getMainLooper())
    private val allowanceWatchdog = object : Runnable {
        override fun run() {
            val fg = currentForegroundPkg
            if (fg.isNotEmpty() && fg != packageName) {
                val blocked = LockEnforcementStore.getBlockingRestriction(this@FocusGuardAccessibilityService, fg)
                if (blocked != null) {
                    val nowElapsed = SystemClock.elapsedRealtime()
                    if (fg != lastInterceptPkg || nowElapsed - lastInterceptElapsed > 1500L) {
                        lastInterceptPkg = fg
                        lastInterceptElapsed = nowElapsed
                        val attempts = LockEnforcementStore.recordBlockedAttempt(this@FocusGuardAccessibilityService, fg)
                        enforceBlock(
                            mode = LockOverlayActivity.MODE_APP_BLOCKED,
                            packageName = fg,
                            appName = blocked.rule.appName,
                            phaseName = blocked.phase.name,
                            remainingPhaseMs = blocked.remainingPhaseMillis,
                            totalRemainingMs = blocked.totalRemainingMillis,
                            blockedAttempts = attempts
                        )
                    }
                }
            }

            // Keep ticking at 1s only while at least one ALLOWANCE timer is active
            val hasAllowance = LockEnforcementStore
                .getAllActiveStates(this@FocusGuardAccessibilityService)
                .any { it.phase == LockPhase.ALLOWANCE }
            if (hasAllowance) {
                handler.postDelayed(this, 1000L)
            }
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        scheduleAllowanceWatchdogIfNeeded()
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        val pkg = event.packageName?.toString() ?: return
        if (pkg == packageName || pkg == "com.android.systemui") return

        if (event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            currentForegroundPkg = pkg
        }

        // Keep mid-session cutoff watchdog armed whenever any app is in ALLOWANCE
        scheduleAllowanceWatchdogIfNeeded()

        // 1. Real-time app blocking (LOCKED or COOLDOWN; ALLOWANCE apps pass through until expired)
        val restriction = LockEnforcementStore.getBlockingRestriction(this, pkg)
        if (restriction != null) {
            val nowElapsed = SystemClock.elapsedRealtime()
            val shouldIncrement = (pkg != lastInterceptPkg) || (nowElapsed - lastInterceptElapsed > 1500L)
            if (shouldIncrement) {
                lastInterceptPkg = pkg
                lastInterceptElapsed = nowElapsed
                val blocks = LockEnforcementStore.recordBlockedAttempt(this, pkg)
                enforceBlock(
                    mode = LockOverlayActivity.MODE_APP_BLOCKED,
                    packageName = pkg,
                    appName = restriction.rule.appName,
                    phaseName = restriction.phase.name,
                    remainingPhaseMs = restriction.remainingPhaseMillis,
                    totalRemainingMs = restriction.totalRemainingMillis,
                    blockedAttempts = blocks
                )
            } else {
                performGlobalAction(GLOBAL_ACTION_HOME)
            }
            return
        }

        // 2. Full System Settings Access Block (makes System Settings completely unable to access)
        if (isSettingsAppPackage(pkg) && LockEnforcementStore.shouldBlockSystemSettingsAccess(this)) {
            val nowElapsed = SystemClock.elapsedRealtime()
            if (nowElapsed - lastInterceptElapsed > 650L) {
                lastInterceptElapsed = nowElapsed
                lastInterceptPkg = pkg
                val primary = LockEnforcementStore.getPrimaryActiveRestriction(this)
                performGlobalAction(GLOBAL_ACTION_BACK)
                enforceBlock(
                    mode = LockOverlayActivity.MODE_ANTI_TAMPER,
                    packageName = pkg,
                    appName = "System Settings",
                    phaseName = primary?.phase?.name ?: LockPhase.LOCKED.name,
                    remainingPhaseMs = primary?.remainingPhaseMillis ?: 0L,
                    totalRemainingMs = primary?.totalRemainingMillis ?: 0L,
                    blockedAttempts = primary?.rule?.blockedAttempts ?: 0
                )
            } else {
                performGlobalAction(GLOBAL_ACTION_HOME)
            }
            return
        }

        // 3. Hardened Anti-Uninstall, Anti-Force-Stop & Anti-Deactivate Shield
        if (isSystemManagementPackage(pkg) && LockEnforcementStore.shouldBlockSystemTampering(this)) {
            val className = event.className?.toString().orEmpty()
            val eventText = event.text?.joinToString(" ")?.lowercase().orEmpty()
            if (isTamperingWithFocusGuard(className, eventText)) {
                val nowElapsed = SystemClock.elapsedRealtime()
                if (nowElapsed - lastInterceptElapsed > 650L) {
                    lastInterceptElapsed = nowElapsed
                    lastInterceptPkg = pkg
                    val primary = LockEnforcementStore.getPrimaryActiveRestriction(this)
                    // Press BACK first to close uninstall/deactivate dialogs, then HOME + Shield overlay
                    performGlobalAction(GLOBAL_ACTION_BACK)
                    enforceBlock(
                        mode = LockOverlayActivity.MODE_ANTI_TAMPER,
                        packageName = primary?.rule?.packageName ?: packageName,
                        appName = primary?.rule?.appName ?: "FocusGuard Protection",
                        phaseName = primary?.phase?.name ?: LockPhase.LOCKED.name,
                        remainingPhaseMs = primary?.remainingPhaseMillis ?: 0L,
                        totalRemainingMs = primary?.totalRemainingMillis ?: 0L,
                        blockedAttempts = primary?.rule?.blockedAttempts ?: 0
                    )
                }
            }
        }
    }

    override fun onInterrupt() {
        // Resilient service; no teardown required.
    }

    private fun scheduleAllowanceWatchdogIfNeeded() {
        val hasAllowance = LockEnforcementStore.getAllActiveStates(this)
            .any { it.phase == LockPhase.ALLOWANCE }
        if (hasAllowance) {
            handler.removeCallbacks(allowanceWatchdog)
            handler.postDelayed(allowanceWatchdog, 1000L)
        }
    }

    private fun enforceBlock(
        mode: String,
        packageName: String,
        appName: String,
        phaseName: String,
        remainingPhaseMs: Long,
        totalRemainingMs: Long,
        blockedAttempts: Int
    ) {
        performGlobalAction(GLOBAL_ACTION_HOME)
        val overlayIntent = Intent(this, LockOverlayActivity::class.java).apply {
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
            putExtra(LockOverlayActivity.EXTRA_REMAINING_MS, remainingPhaseMs)
            putExtra(LockOverlayActivity.EXTRA_TOTAL_REMAINING_MS, totalRemainingMs)
            putExtra(LockOverlayActivity.EXTRA_BLOCKED_ATTEMPTS, blockedAttempts)
        }
        startActivity(overlayIntent)
    }

    private fun isSettingsAppPackage(pkg: String): Boolean {
        if (pkg in SETTINGS_ONLY_PACKAGES) return true
        val lower = pkg.lowercase()
        return lower == "com.android.settings" ||
            lower.endsWith(".settings") ||
            lower.contains("packageinstaller")
    }

    private fun isSystemManagementPackage(pkg: String): Boolean {
        if (pkg in TAMPER_TARGET_PACKAGES) return true
        val lower = pkg.lowercase()
        return lower.contains("packageinstaller") ||
            lower.contains("securitycenter") ||
            lower.contains("appdetail") ||
            lower.contains("settings")
    }

    private fun isTamperingWithFocusGuard(className: String, eventText: String): Boolean {
        val lowerClass = className.lowercase()
        // Allow initial activation of Device Admin if it is not yet active
        if (lowerClass.contains("deviceadminadd") && !ProtectionStatusChecker.isDeviceAdminActive(this)) {
            return false
        }
        var mentionsFocusGuard = eventText.contains("focusguard") ||
            eventText.contains("focus guard") ||
            eventText.contains(packageName.lowercase())

        var mentionsDangerousContext = lowerClass.contains("deviceadmin") ||
            lowerClass.contains("uninstall") ||
            lowerClass.contains("installedappdetails") ||
            lowerClass.contains("accessibility") ||
            eventText.contains("uninstall") ||
            eventText.contains("deactivate") ||
            eventText.contains("force stop")

        // Collect roots from active window AND all interactive windows (catches OEM popups/dialogs)
        val roots = mutableListOf<AccessibilityNodeInfo>()
        rootInActiveWindow?.let { roots.add(it) }
        try {
            windows?.forEach { win ->
                win.root?.let { root ->
                    if (root != rootInActiveWindow) roots.add(root)
                }
            }
        } catch (_: Exception) {
            // Safe fallback on older OEM builds
        }

        val queue = ArrayDeque<AccessibilityNodeInfo>()
        roots.forEach { queue.add(it) }
        var visited = 0

        while (queue.isNotEmpty() && visited < 220) {
            val node = queue.removeFirst()
            visited++
            val text = "${node.text ?: ""} ${node.contentDescription ?: ""}".lowercase()
            if (text.isNotBlank()) {
                if (text.contains("focusguard") ||
                    text.contains("focus guard") ||
                    text.contains(packageName.lowercase())
                ) {
                    mentionsFocusGuard = true
                }
                if (DANGEROUS_KEYWORDS.any { text.contains(it) }) {
                    mentionsDangerousContext = true
                }
            }
            if (mentionsFocusGuard && mentionsDangerousContext) {
                return true
            }
            for (i in 0 until node.childCount) {
                node.getChild(i)?.let { queue.add(it) }
            }
        }

        // Also block direct Device Admin deactivation screen if active lock is running
        if (lowerClass.contains("deviceadminadd") && mentionsFocusGuard) {
            return true
        }
        return false
    }

    companion object {
        private val SETTINGS_ONLY_PACKAGES = setOf(
            "com.android.settings",
            "com.miui.securitycenter",
            "com.google.android.packageinstaller",
            "com.android.packageinstaller",
            "com.miui.packageinstaller",
            "com.samsung.android.packageinstaller"
        )

        private val TAMPER_TARGET_PACKAGES = setOf(
            "com.android.settings",
            "com.google.android.packageinstaller",
            "com.android.packageinstaller",
            "com.miui.packageinstaller",
            "com.miui.securitycenter",
            "com.samsung.android.packageinstaller",
            "com.samsung.android.lool",
            "com.oplus.appdetail",
            "com.coloros.safecenter",
            "com.vivo.permissionmanager",
            "com.huawei.systemmanager",
            "com.oneplus.security"
        )

        private val DANGEROUS_KEYWORDS = listOf(
            "uninstall",
            "force stop",
            "deactivate",
            "remove admin",
            "device admin",
            "stop service",
            "turn off",
            "clear storage",
            "clear data",
            "clear all data",
            "disable",
            "delete app",
            "revoke"
        )
    }
}
