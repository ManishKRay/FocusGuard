package com.example.enforcement

import android.app.admin.DeviceAdminReceiver
import android.content.Context
import android.content.Intent
import com.example.data.LockEnforcementStore

/**
 * Prevents Android from uninstalling FocusGuard while Device Admin protection is active.
 */
class FocusGuardDeviceAdminReceiver : DeviceAdminReceiver() {

    override fun onDisableRequested(context: Context, intent: Intent): CharSequence {
        return if (LockEnforcementStore.hasAnyActiveRestriction(context)) {
            "FocusGuard has an active lock or mandatory cooldown running. Uninstall protection is active until all timers expire."
        } else {
            "Disabling FocusGuard Uninstall Guard will allow the app to be uninstalled."
        }
    }
}
