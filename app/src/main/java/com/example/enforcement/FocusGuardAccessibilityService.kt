package com.example.enforcement

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.os.SystemClock
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.example.data.LockEnforcementStore

/**
 * Real-time app blocker and anti-tamper guard.
 *
 * 1. Immediately intercepts any foreground launch of an app under an ACTIVE LOCK or MANDATORY COOLDOWN,
 *    sending the device Home and presenting LockOverlayActivity with zero bypass controls.
 * 2. When any restriction is active and Anti-Tamper is enabled, blocks attempts to force-stop,
 *    revoke Device Admin, disable Accessibility, or uninstall FocusGuard in System Settings.
 */
class FocusGuardAccessibilityService : AccessibilityService() {

    private var lastInterceptElapsed = 0L
    private var lastInterceptPkg = ""

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        val pkg = event.packageName?.toString() ?: return
        if (pkg == packageName || pkg == "com.android.systemui") return

        // 1. Check real-time locked / cooling-down apps
        val restriction = LockEnforcementStore.getActiveRestriction(this, pkg)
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

        // 2. Anti-Tamper: block Force Stop / Uninstall / Deactivate Admin targeting FocusGuard while locked
        if (pkg in TAMPER_TARGET_PACKAGES &&
            LockEnforcementStore.isAntiTamperEnabled(this) &&
            LockEnforcementStore.hasAnyActiveRestriction(this)
        ) {
            val className = event.className?.toString().orEmpty()
            if (isTamperingWithFocusGuard(rootInActiveWindow, className)) {
                val nowElapsed = SystemClock.elapsedRealtime()
                if (nowElapsed - lastInterceptElapsed > 900L) {
                    lastInterceptElapsed = nowElapsed
                    lastInterceptPkg = pkg
                    val primary = LockEnforcementStore.getPrimaryActiveRestriction(this)
                    enforceBlock(
                        mode = LockOverlayActivity.MODE_ANTI_TAMPER,
                        packageName = primary?.rule?.packageName ?: packageName,
                        appName = primary?.rule?.appName ?: "Active Lock",
                        phaseName = primary?.phase?.name ?: "LOCKED",
                        remainingPhaseMs = primary?.remainingPhaseMillis ?: 0L,
                        totalRemainingMs = primary?.totalRemainingMillis ?: 0L,
                        blockedAttempts = primary?.rule?.blockedAttempts ?: 0
                    )
                }
            }
        }
    }

    override fun onInterrupt() {
        // Required override; service remains resilient.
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

    private fun isTamperingWithFocusGuard(root: AccessibilityNodeInfo?, className: String): Boolean {
        if (root == null) return false
        var mentionsFocusGuard = false
        var mentionsDangerousAction = className.contains("DeviceAdmin", ignoreCase = true) ||
            className.contains("Uninstall", ignoreCase = true) ||
            className.contains("InstalledAppDetails", ignoreCase = true)

        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(root)
        var visited = 0

        while (queue.isNotEmpty() && visited < 120) {
            val node = queue.removeFirst()
            visited++
            val text = "${node.text ?: ""} ${node.contentDescription ?: ""}".lowercase()
            if (text.contains("focusguard") || text.contains(packageName.lowercase())) {
                mentionsFocusGuard = true
            }
            if (text.contains("uninstall") ||
                text.contains("force stop") ||
                text.contains("deactivate") ||
                text.contains("remove admin") ||
                text.contains("stop service") ||
                text.contains("turn off") ||
                text.contains("clear storage") ||
                text.contains("clear data")
            ) {
                mentionsDangerousAction = true
            }
            if (mentionsFocusGuard && mentionsDangerousAction) {
                return true
            }
            for (i in 0 until node.childCount) {
                node.getChild(i)?.let { queue.add(it) }
            }
        }
        return false
    }

    companion object {
        private val TAMPER_TARGET_PACKAGES = setOf(
            "com.android.settings",
            "com.google.android.packageinstaller",
            "com.android.packageinstaller",
            "com.samsung.android.packageinstaller",
            "com.miui.securitycenter"
        )
    }
}
