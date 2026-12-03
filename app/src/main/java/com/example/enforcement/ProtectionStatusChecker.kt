package com.example.enforcement

import android.Manifest
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.text.TextUtils
import androidx.core.content.ContextCompat
import com.example.data.UsageStatsHelper

data class ProtectionHealth(
    val accessibilityEnabled: Boolean,
    val deviceAdminActive: Boolean,
    val usageAccessGranted: Boolean,
    val notificationsGranted: Boolean,
    val pinConfigured: Boolean,
    val fallbackMonitorRunning: Boolean = false,
    val isAndroid13Plus: Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
) {
    val readyCount: Int
        get() = listOf(
            accessibilityEnabled,
            deviceAdminActive,
            usageAccessGranted,
            notificationsGranted,
            pinConfigured
        ).count { it }

    val totalCount: Int = 5

    val isFullyArmed: Boolean
        get() = (accessibilityEnabled || (usageAccessGranted && fallbackMonitorRunning)) &&
            deviceAdminActive &&
            pinConfigured
}

object ProtectionStatusChecker {

    fun isAccessibilityEnabled(context: Context): Boolean {
        val expectedComponent = ComponentName(context, FocusGuardAccessibilityService::class.java)
            .flattenToString()
        val enabledServices = try {
            Settings.Secure.getString(
                context.contentResolver,
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
            )
        } catch (_: Exception) {
            null
        } ?: return false

        val splitter = TextUtils.SimpleStringSplitter(':')
        splitter.setString(enabledServices)
        while (splitter.hasNext()) {
            val component = splitter.next()
            if (component.equals(expectedComponent, ignoreCase = true)) {
                return true
            }
        }
        return false
    }

    fun isDeviceAdminActive(context: Context): Boolean {
        val dpm = context.getSystemService(Context.DEVICE_POLICY_SERVICE) as? DevicePolicyManager
            ?: return false
        val adminComponent = ComponentName(context, FocusGuardDeviceAdminReceiver::class.java)
        return dpm.isAdminActive(adminComponent)
    }

    /**
     * Programmatically deactivates FocusGuard Device Admin — strictly gated in ViewModel behind
     * PIN/Biometric verification and zero active restrictions.
     */
    fun deactivateDeviceAdmin(context: Context): Boolean {
        val dpm = context.getSystemService(Context.DEVICE_POLICY_SERVICE) as? DevicePolicyManager
            ?: return false
        val adminComponent = ComponentName(context, FocusGuardDeviceAdminReceiver::class.java)
        return try {
            if (dpm.isAdminActive(adminComponent)) {
                dpm.removeActiveAdmin(adminComponent)
            }
            true
        } catch (_: Exception) {
            false
        }
    }

    fun isNotificationPermissionGranted(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    fun checkHealth(context: Context, pinConfigured: Boolean): ProtectionHealth {
        return ProtectionHealth(
            accessibilityEnabled = isAccessibilityEnabled(context),
            deviceAdminActive = isDeviceAdminActive(context),
            usageAccessGranted = UsageStatsHelper(context).isUsageAccessGranted(),
            notificationsGranted = isNotificationPermissionGranted(context),
            pinConfigured = pinConfigured,
            fallbackMonitorRunning = FocusGuardMonitorService.isRunning
        )
    }

    fun createAccessibilitySettingsIntent(): Intent =
        Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    fun createUsageAccessSettingsIntent(): Intent =
        Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    fun createAppDetailsSettingsIntent(context: Context): Intent =
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.fromParts("package", context.packageName, null)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

    fun createAppNotificationSettingsIntent(context: Context): Intent {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        } else {
            createAppDetailsSettingsIntent(context)
        }
    }

    fun createDeviceAdminActivationIntent(context: Context): Intent {
        val adminComponent = ComponentName(context, FocusGuardDeviceAdminReceiver::class.java)
        return Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN).apply {
            putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, adminComponent)
            putExtra(
                DevicePolicyManager.EXTRA_ADD_EXPLANATION,
                "Prevents FocusGuard from being uninstalled or bypassed via System Settings while protection is active."
            )
        }
    }
}
