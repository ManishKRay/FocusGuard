package com.example.security

import android.content.Context
import android.content.SharedPreferences
import com.example.ui.theme.ThemePreference

/**
 * Synchronous, instant-read local preferences backed by AES-256-GCM encryption for sensitive fields.
 * Synchronous reads ensure zero splash delay or startup loading spinner.
 */
class SecurityPrefs(
    context: Context,
    private val cryptoManager: CryptoManager
) {
    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun isPinConfigured(): Boolean =
        prefs.getString(KEY_PIN_HASH_ENC, null)?.isNotEmpty() == true &&
            prefs.getString(KEY_PIN_SALT_ENC, null)?.isNotEmpty() == true

    fun savePin(pin: String) {
        val salt = cryptoManager.generateSalt()
        val hash = cryptoManager.hashPin(pin, salt)
        prefs.edit()
            .putString(KEY_PIN_SALT_ENC, cryptoManager.encryptLocal(salt))
            .putString(KEY_PIN_HASH_ENC, cryptoManager.encryptLocal(hash))
            .apply()
    }

    fun verifyPin(candidate: String): Boolean {
        val encSalt = prefs.getString(KEY_PIN_SALT_ENC, null) ?: return false
        val encHash = prefs.getString(KEY_PIN_HASH_ENC, null) ?: return false
        val salt = cryptoManager.decryptLocal(encSalt)
        val hash = cryptoManager.decryptLocal(encHash)
        return cryptoManager.verifyPin(candidate, salt, hash)
    }

    fun clearPin() {
        prefs.edit()
            .remove(KEY_PIN_SALT_ENC)
            .remove(KEY_PIN_HASH_ENC)
            .putBoolean(KEY_BIOMETRIC_ENABLED, false)
            .apply()
    }

    fun isBiometricEnabled(): Boolean = prefs.getBoolean(KEY_BIOMETRIC_ENABLED, false)

    fun setBiometricEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_BIOMETRIC_ENABLED, enabled).apply()
    }

    fun isAntiTamperEnabled(): Boolean = prefs.getBoolean(KEY_ANTI_TAMPER, true)

    fun setAntiTamperEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_ANTI_TAMPER, enabled).apply()
    }

    fun getThemePreference(): ThemePreference {
        val raw = prefs.getString(KEY_THEME, ThemePreference.DARK.name)
        return ThemePreference.entries.firstOrNull { it.name == raw } ?: ThemePreference.DARK
    }

    fun setThemePreference(preference: ThemePreference) {
        prefs.edit().putString(KEY_THEME, preference.name).apply()
    }

    fun isDailyReminderEnabled(): Boolean = prefs.getBoolean(KEY_REMINDER_ENABLED, true)

    fun setDailyReminderEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_REMINDER_ENABLED, enabled).apply()
    }

    fun isLockAlertsEnabled(): Boolean = prefs.getBoolean(KEY_LOCK_ALERTS_ENABLED, true)

    fun setLockAlertsEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_LOCK_ALERTS_ENABLED, enabled).apply()
    }

    fun getReminderHour(): Int = prefs.getInt(KEY_REMINDER_HOUR, 21)

    fun getReminderMinute(): Int = prefs.getInt(KEY_REMINDER_MINUTE, 0)

    fun setReminderTime(hour: Int, minute: Int) {
        prefs.edit()
            .putInt(KEY_REMINDER_HOUR, hour.coerceIn(0, 23))
            .putInt(KEY_REMINDER_MINUTE, minute.coerceIn(0, 59))
            .apply()
    }

    fun getLastBackupTimestamp(): Long = prefs.getLong(KEY_LAST_BACKUP_TS, 0L)

    fun setLastBackupTimestamp(timestampMillis: Long) {
        prefs.edit().putLong(KEY_LAST_BACKUP_TS, timestampMillis).apply()
    }

    fun getDailyFocusGoalMinutes(): Int = prefs.getInt(KEY_DAILY_GOAL_MINUTES, 60)

    fun setDailyFocusGoalMinutes(minutes: Int) {
        prefs.edit().putInt(KEY_DAILY_GOAL_MINUTES, minutes.coerceIn(15, 720)).apply()
    }

    fun isAlwaysProtectUninstallEnabled(): Boolean = prefs.getBoolean(KEY_ALWAYS_PROTECT_UNINSTALL, true)

    fun setAlwaysProtectUninstallEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_ALWAYS_PROTECT_UNINSTALL, enabled).apply()
    }

    fun isFallbackMonitorEnabled(): Boolean = prefs.getBoolean(KEY_FALLBACK_MONITOR, true)

    fun setFallbackMonitorEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_FALLBACK_MONITOR, enabled).apply()
    }

    fun isBlockSystemSettingsEnabled(): Boolean = prefs.getBoolean(KEY_BLOCK_SYSTEM_SETTINGS, false)

    fun setBlockSystemSettingsEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_BLOCK_SYSTEM_SETTINGS, enabled).apply()
    }

    companion object {
        private const val PREFS_NAME = "focusguard_secure_prefs"
        private const val KEY_PIN_SALT_ENC = "pin_salt_enc"
        private const val KEY_PIN_HASH_ENC = "pin_hash_enc"
        private const val KEY_BIOMETRIC_ENABLED = "biometric_enabled"
        private const val KEY_ANTI_TAMPER = "anti_tamper_enabled"
        private const val KEY_ALWAYS_PROTECT_UNINSTALL = "always_protect_uninstall"
        private const val KEY_FALLBACK_MONITOR = "fallback_monitor_enabled"
        private const val KEY_BLOCK_SYSTEM_SETTINGS = "block_system_settings_enabled"
        private const val KEY_THEME = "theme_preference"
        private const val KEY_REMINDER_ENABLED = "daily_reminder_enabled"
        private const val KEY_LOCK_ALERTS_ENABLED = "lock_alerts_enabled"
        private const val KEY_REMINDER_HOUR = "reminder_hour"
        private const val KEY_REMINDER_MINUTE = "reminder_minute"
        private const val KEY_LAST_BACKUP_TS = "last_backup_ts"
        private const val KEY_DAILY_GOAL_MINUTES = "daily_goal_minutes"
    }
}
