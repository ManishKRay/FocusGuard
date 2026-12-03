package com.example.data

import android.content.Context
import android.content.SharedPreferences
import android.os.SystemClock
import android.provider.Settings
import com.example.security.CryptoManager
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap

/**
 * Fast, tamper-resistant enforcement store read synchronously by FocusGuardAccessibilityService,
 * FocusGuardMonitorService, and LockOverlayActivity without touching SQLite on the main thread.
 *
 * Supports:
 * - Timed Allowance (ALLOWANCE -> automatic LOCKED -> mandatory COOLDOWN -> EXPIRED)
 * - Always-on Uninstall & Deactivate Protection (unless an explicit PIN-verified 60s
 *   maintenance window is opened while zero restrictions are active)
 * - Dual wall-clock + monotonic elapsedRealtime verification to defeat system clock tampering
 */
object LockEnforcementStore {

    private const val PREFS_NAME = "focusguard_enforcement_snapshot"
    private const val KEY_SNAPSHOT_ENC = "active_locks_json_enc"
    private const val KEY_ANTI_TAMPER = "anti_tamper_active"
    private const val KEY_ALWAYS_PROTECT_UNINSTALL = "always_protect_uninstall"
    private const val KEY_BLOCK_SYSTEM_SETTINGS = "block_system_settings"
    private const val KEY_BLOCKED_DELTAS = "blocked_attempt_deltas"

    data class EnforcedRule(
        val packageName: String,
        val appName: String,
        val lockStartTimeMillis: Long,
        val allowanceEndTimeMillis: Long,
        val lockEndTimeMillis: Long,
        val cooldownEndTimeMillis: Long,
        val elapsedAllowanceEndMillis: Long,
        val elapsedLockEndMillis: Long,
        val elapsedCooldownEndMillis: Long,
        val bootCountAtCreation: Int,
        val blockedAttempts: Int
    )

    data class EnforcementState(
        val rule: EnforcedRule,
        val phase: LockPhase,
        val remainingPhaseMillis: Long,
        val totalRemainingMillis: Long
    )

    private val cachedRules = ConcurrentHashMap<String, EnforcedRule>()
    @Volatile
    private var initialized = false
    @Volatile
    private var antiTamperCached = true
    @Volatile
    private var alwaysProtectUninstallCached = true
    @Volatile
    private var blockSystemSettingsCached = false

    /**
     * Explicit PIN-verified maintenance window (monotonic elapsedRealtime deadline).
     * Only grantable when ZERO locks/allowances/cooldowns are active.
     */
    @Volatile
    private var maintenanceWindowEndElapsed = 0L

    fun currentBootCount(context: Context): Int {
        return try {
            Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT, 0)
        } catch (_: Exception) {
            0
        }
    }

    fun evaluateTiming(
        allowanceEndTimeMillis: Long,
        lockEndTimeMillis: Long,
        cooldownEndTimeMillis: Long,
        elapsedAllowanceEndMillis: Long,
        elapsedLockEndMillis: Long,
        elapsedCooldownEndMillis: Long,
        bootCountAtCreation: Int,
        currentBootCount: Int,
        nowWallMillis: Long = System.currentTimeMillis(),
        nowElapsedMillis: Long = SystemClock.elapsedRealtime()
    ): Triple<LockPhase, Long, Long> {
        val sameBoot = currentBootCount == bootCountAtCreation && elapsedCooldownEndMillis > 0L

        // For ALLOWANCE, take min(wall, monotonic) so moving the clock BACK cannot stretch usage time!
        val effectiveAllowanceRem = if (allowanceEndTimeMillis > 0L) {
            val wallAllowRem = (allowanceEndTimeMillis - nowWallMillis).coerceAtLeast(0L)
            if (sameBoot && elapsedAllowanceEndMillis > 0L) {
                minOf(wallAllowRem, (elapsedAllowanceEndMillis - nowElapsedMillis).coerceAtLeast(0L))
            } else {
                wallAllowRem
            }
        } else {
            0L
        }

        // For LOCKED & COOLDOWN, take max(wall, monotonic) so moving the clock FORWARD cannot skip lock!
        val wallLockRem = (lockEndTimeMillis - nowWallMillis).coerceAtLeast(0L)
        val wallCoolRem = (cooldownEndTimeMillis - nowWallMillis).coerceAtLeast(0L)

        val effectiveLockRem = if (sameBoot) {
            maxOf(wallLockRem, (elapsedLockEndMillis - nowElapsedMillis).coerceAtLeast(0L))
        } else {
            wallLockRem
        }

        val effectiveTotalRem = if (sameBoot) {
            maxOf(wallCoolRem, (elapsedCooldownEndMillis - nowElapsedMillis).coerceAtLeast(0L))
        } else {
            wallCoolRem
        }

        return when {
            effectiveAllowanceRem > 0L -> Triple(LockPhase.ALLOWANCE, effectiveAllowanceRem, effectiveTotalRem)
            effectiveLockRem > 0L -> Triple(LockPhase.LOCKED, effectiveLockRem, effectiveTotalRem)
            effectiveTotalRem > 0L -> Triple(LockPhase.COOLDOWN, effectiveTotalRem, effectiveTotalRem)
            else -> Triple(LockPhase.EXPIRED, 0L, 0L)
        }
    }

    private fun ensureLoaded(context: Context) {
        if (initialized) return
        synchronized(this) {
            if (initialized) return
            val prefs = prefs(context)
            antiTamperCached = prefs.getBoolean(KEY_ANTI_TAMPER, true)
            alwaysProtectUninstallCached = prefs.getBoolean(KEY_ALWAYS_PROTECT_UNINSTALL, true)
            blockSystemSettingsCached = prefs.getBoolean(KEY_BLOCK_SYSTEM_SETTINGS, false)
            val encrypted = prefs.getString(KEY_SNAPSHOT_ENC, null)
            if (!encrypted.isNullOrEmpty()) {
                val jsonStr = CryptoManager().decryptLocal(encrypted)
                parseIntoCache(jsonStr)
            }
            initialized = true
        }
    }

    fun syncRules(
        context: Context,
        rules: List<EnforcedRule>,
        antiTamperEnabled: Boolean,
        alwaysProtectUninstall: Boolean,
        blockSystemSettings: Boolean
    ) {
        synchronized(this) {
            cachedRules.clear()
            rules.forEach { cachedRules[it.packageName] = it }
            antiTamperCached = antiTamperEnabled
            alwaysProtectUninstallCached = alwaysProtectUninstall
            blockSystemSettingsCached = blockSystemSettings
            initialized = true
            // Immediately revoke any open maintenance window if a restriction becomes active
            if (rules.isNotEmpty()) {
                maintenanceWindowEndElapsed = 0L
            }
            persistCacheLocked(context)
        }
    }

    fun setAntiTamperEnabled(context: Context, enabled: Boolean) {
        synchronized(this) {
            antiTamperCached = enabled
            prefs(context).edit().putBoolean(KEY_ANTI_TAMPER, enabled).apply()
        }
    }

    fun setAlwaysProtectUninstall(context: Context, enabled: Boolean) {
        synchronized(this) {
            alwaysProtectUninstallCached = enabled
            prefs(context).edit().putBoolean(KEY_ALWAYS_PROTECT_UNINSTALL, enabled).apply()
        }
    }

    fun setBlockSystemSettings(context: Context, enabled: Boolean) {
        synchronized(this) {
            blockSystemSettingsCached = enabled
            prefs(context).edit().putBoolean(KEY_BLOCK_SYSTEM_SETTINGS, enabled).apply()
        }
    }

    fun isAntiTamperEnabled(context: Context): Boolean {
        ensureLoaded(context)
        return antiTamperCached
    }

    fun isAlwaysProtectUninstallEnabled(context: Context): Boolean {
        ensureLoaded(context)
        return alwaysProtectUninstallCached
    }

    fun isBlockSystemSettingsEnabled(context: Context): Boolean {
        ensureLoaded(context)
        return blockSystemSettingsCached
    }

    /**
     * Grants a temporary PIN-verified maintenance window (default 60 seconds) to deactivate permissions
     * or uninstall FocusGuard, STRICTLY ONLY when zero active locks/allowances/cooldowns exist.
     */
    fun openMaintenanceWindow(context: Context, durationMillis: Long = 60_000L): Boolean {
        if (hasAnyActiveRestriction(context)) {
            maintenanceWindowEndElapsed = 0L
            return false
        }
        maintenanceWindowEndElapsed = SystemClock.elapsedRealtime() + durationMillis
        return true
    }

    fun closeMaintenanceWindow() {
        maintenanceWindowEndElapsed = 0L
    }

    fun remainingMaintenanceWindowMillis(): Long {
        val rem = maintenanceWindowEndElapsed - SystemClock.elapsedRealtime()
        return rem.coerceAtLeast(0L)
    }

    fun isMaintenanceWindowOpen(context: Context): Boolean {
        if (hasAnyActiveRestriction(context)) {
            maintenanceWindowEndElapsed = 0L
            return false
        }
        return SystemClock.elapsedRealtime() < maintenanceWindowEndElapsed
    }

    /**
     * True whenever FocusGuard must block Settings uninstall, force-stop, Device Admin removal,
     * and Accessibility deactivation.
     */
    fun shouldBlockSystemTampering(context: Context): Boolean {
        ensureLoaded(context)
        if (!antiTamperCached) return false
        if (hasAnyActiveRestriction(context)) return true
        if (alwaysProtectUninstallCached && !isMaintenanceWindowOpen(context)) return true
        return false
    }

    /**
     * True whenever opening Android System Settings itself must be completely blocked
     * (user enabled "Block System Settings Access" and no PIN-authorized maintenance window is open).
     */
    fun shouldBlockSystemSettingsAccess(context: Context): Boolean {
        ensureLoaded(context)
        return blockSystemSettingsCached && !isMaintenanceWindowOpen(context)
    }

    /**
     * Returns active enforcement state ONLY if the package is currently BLOCKED (LOCKED or COOLDOWN).
     * Apps currently in ALLOWANCE return null so the user can use them until their usage timer expires.
     */
    fun getBlockingRestriction(context: Context, packageName: String): EnforcementState? {
        val state = getRuleState(context, packageName) ?: return null
        return if (state.phase == LockPhase.LOCKED || state.phase == LockPhase.COOLDOWN) state else null
    }

    fun getRuleState(context: Context, packageName: String): EnforcementState? {
        ensureLoaded(context)
        val rule = cachedRules[packageName] ?: return null
        val boot = currentBootCount(context)
        val (phase, phaseRem, totalRem) = evaluateTiming(
            allowanceEndTimeMillis = rule.allowanceEndTimeMillis,
            lockEndTimeMillis = rule.lockEndTimeMillis,
            cooldownEndTimeMillis = rule.cooldownEndTimeMillis,
            elapsedAllowanceEndMillis = rule.elapsedAllowanceEndMillis,
            elapsedLockEndMillis = rule.elapsedLockEndMillis,
            elapsedCooldownEndMillis = rule.elapsedCooldownEndMillis,
            bootCountAtCreation = rule.bootCountAtCreation,
            currentBootCount = boot
        )
        return if (phase == LockPhase.EXPIRED) null else EnforcementState(rule, phase, phaseRem, totalRem)
    }

    fun getAllActiveStates(context: Context): List<EnforcementState> {
        ensureLoaded(context)
        val boot = currentBootCount(context)
        return cachedRules.values.mapNotNull { rule ->
            val (phase, phaseRem, totalRem) = evaluateTiming(
                allowanceEndTimeMillis = rule.allowanceEndTimeMillis,
                lockEndTimeMillis = rule.lockEndTimeMillis,
                cooldownEndTimeMillis = rule.cooldownEndTimeMillis,
                elapsedAllowanceEndMillis = rule.elapsedAllowanceEndMillis,
                elapsedLockEndMillis = rule.elapsedLockEndMillis,
                elapsedCooldownEndMillis = rule.elapsedCooldownEndMillis,
                bootCountAtCreation = rule.bootCountAtCreation,
                currentBootCount = boot
            )
            if (phase == LockPhase.EXPIRED) null else EnforcementState(rule, phase, phaseRem, totalRem)
        }
    }

    fun getPrimaryActiveRestriction(context: Context): EnforcementState? {
        return getAllActiveStates(context).maxByOrNull { it.totalRemainingMillis }
    }

    fun hasAnyActiveRestriction(context: Context): Boolean =
        getAllActiveStates(context).isNotEmpty()

    fun recordBlockedAttempt(context: Context, packageName: String): Int {
        ensureLoaded(context)
        synchronized(this) {
            val existing = cachedRules[packageName] ?: return 0
            val updated = existing.copy(blockedAttempts = existing.blockedAttempts + 1)
            cachedRules[packageName] = updated
            persistCacheLocked(context)

            val p = prefs(context)
            val deltasJson = p.getString(KEY_BLOCKED_DELTAS, "{}") ?: "{}"
            val obj = try { JSONObject(deltasJson) } catch (_: Exception) { JSONObject() }
            obj.put(packageName, obj.optInt(packageName, 0) + 1)
            p.edit().putString(KEY_BLOCKED_DELTAS, obj.toString()).apply()
            return updated.blockedAttempts
        }
    }

    fun drainBlockedAttemptDeltas(context: Context): Map<String, Int> {
        synchronized(this) {
            val p = prefs(context)
            val deltasJson = p.getString(KEY_BLOCKED_DELTAS, null) ?: return emptyMap()
            p.edit().remove(KEY_BLOCKED_DELTAS).apply()
            val result = mutableMapOf<String, Int>()
            try {
                val obj = JSONObject(deltasJson)
                val keys = obj.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    val count = obj.optInt(key, 0)
                    if (count > 0) result[key] = count
                }
            } catch (_: Exception) {
                // Ignore corrupt JSON
            }
            return result
        }
    }

    fun adjustForClockChange(context: Context) {
        ensureLoaded(context)
        synchronized(this) {
            val nowWall = System.currentTimeMillis()
            val nowElapsed = SystemClock.elapsedRealtime()
            val boot = currentBootCount(context)
            var changed = false
            cachedRules.forEach { (pkg, rule) ->
                if (rule.bootCountAtCreation == boot && rule.elapsedCooldownEndMillis > 0L) {
                    val remAllow = if (rule.elapsedAllowanceEndMillis > 0L) {
                        (rule.elapsedAllowanceEndMillis - nowElapsed).coerceAtLeast(0L)
                    } else 0L
                    val remLock = (rule.elapsedLockEndMillis - nowElapsed).coerceAtLeast(0L)
                    val remCool = (rule.elapsedCooldownEndMillis - nowElapsed).coerceAtLeast(0L)
                    cachedRules[pkg] = rule.copy(
                        allowanceEndTimeMillis = if (rule.allowanceEndTimeMillis > 0L) nowWall + remAllow else 0L,
                        lockEndTimeMillis = nowWall + remLock,
                        cooldownEndTimeMillis = nowWall + remCool
                    )
                    changed = true
                }
            }
            if (changed) persistCacheLocked(context)
        }
    }

    fun reanchorAfterBoot(context: Context) {
        ensureLoaded(context)
        synchronized(this) {
            val nowWall = System.currentTimeMillis()
            val nowElapsed = SystemClock.elapsedRealtime()
            val boot = currentBootCount(context)
            var changed = false
            cachedRules.forEach { (pkg, rule) ->
                if (rule.bootCountAtCreation != boot) {
                    val remAllow = if (rule.allowanceEndTimeMillis > 0L) {
                        (rule.allowanceEndTimeMillis - nowWall).coerceAtLeast(0L)
                    } else 0L
                    val remLock = (rule.lockEndTimeMillis - nowWall).coerceAtLeast(0L)
                    val remCool = (rule.cooldownEndTimeMillis - nowWall).coerceAtLeast(0L)
                    cachedRules[pkg] = rule.copy(
                        elapsedAllowanceEndMillis = if (rule.allowanceEndTimeMillis > 0L) nowElapsed + remAllow else 0L,
                        elapsedLockEndMillis = nowElapsed + remLock,
                        elapsedCooldownEndMillis = nowElapsed + remCool,
                        bootCountAtCreation = boot
                    )
                    changed = true
                }
            }
            if (changed) persistCacheLocked(context)
        }
    }

    private fun persistCacheLocked(context: Context) {
        val array = JSONArray()
        cachedRules.values.forEach { r ->
            array.put(
                JSONObject().apply {
                    put("pkg", r.packageName)
                    put("name", r.appName)
                    put("start", r.lockStartTimeMillis)
                    put("allowEnd", r.allowanceEndTimeMillis)
                    put("lockEnd", r.lockEndTimeMillis)
                    put("coolEnd", r.cooldownEndTimeMillis)
                    put("eAllowEnd", r.elapsedAllowanceEndMillis)
                    put("eLockEnd", r.elapsedLockEndMillis)
                    put("eCoolEnd", r.elapsedCooldownEndMillis)
                    put("boot", r.bootCountAtCreation)
                    put("blocks", r.blockedAttempts)
                }
            )
        }
        val encrypted = CryptoManager().encryptLocal(array.toString())
        prefs(context).edit()
            .putString(KEY_SNAPSHOT_ENC, encrypted)
            .putBoolean(KEY_ANTI_TAMPER, antiTamperCached)
            .putBoolean(KEY_ALWAYS_PROTECT_UNINSTALL, alwaysProtectUninstallCached)
            .putBoolean(KEY_BLOCK_SYSTEM_SETTINGS, blockSystemSettingsCached)
            .apply()
    }

    private fun parseIntoCache(jsonStr: String) {
        if (jsonStr.isBlank()) return
        try {
            val array = JSONArray(jsonStr)
            for (i in 0 until array.length()) {
                val obj = array.getJSONObject(i)
                val rule = EnforcedRule(
                    packageName = obj.getString("pkg"),
                    appName = obj.optString("name", obj.getString("pkg")),
                    lockStartTimeMillis = obj.optLong("start", 0L),
                    allowanceEndTimeMillis = obj.optLong("allowEnd", 0L),
                    lockEndTimeMillis = obj.getLong("lockEnd"),
                    cooldownEndTimeMillis = obj.getLong("coolEnd"),
                    elapsedAllowanceEndMillis = obj.optLong("eAllowEnd", 0L),
                    elapsedLockEndMillis = obj.optLong("eLockEnd", 0L),
                    elapsedCooldownEndMillis = obj.optLong("eCoolEnd", 0L),
                    bootCountAtCreation = obj.optInt("boot", -1),
                    blockedAttempts = obj.optInt("blocks", 0)
                )
                cachedRules[rule.packageName] = rule
            }
        } catch (_: Exception) {
            // Safe fallback on malformed storage
        }
    }

    private fun prefs(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
}
