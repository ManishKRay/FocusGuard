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
 * Fast, tamper-resistant enforcement store read synchronously by FocusGuardAccessibilityService
 * and LockOverlayActivity without touching SQLite on the main thread.
 *
 * Uses BOTH wall-clock time AND monotonic SystemClock.elapsedRealtime() anchored to BOOT_COUNT
 * so manually advancing or rolling back the system clock can NEVER shorten an active lock or cooldown.
 */
object LockEnforcementStore {

    private const val PREFS_NAME = "focusguard_enforcement_snapshot"
    private const val KEY_SNAPSHOT_ENC = "active_locks_json_enc"
    private const val KEY_ANTI_TAMPER = "anti_tamper_active"
    private const val KEY_BLOCKED_DELTAS = "blocked_attempt_deltas"

    data class EnforcedRule(
        val packageName: String,
        val appName: String,
        val lockStartTimeMillis: Long,
        val lockEndTimeMillis: Long,
        val cooldownEndTimeMillis: Long,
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

    fun currentBootCount(context: Context): Int {
        return try {
            Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT, 0)
        } catch (_: Exception) {
            0
        }
    }

    fun evaluateTiming(
        lockEndTimeMillis: Long,
        cooldownEndTimeMillis: Long,
        elapsedLockEndMillis: Long,
        elapsedCooldownEndMillis: Long,
        bootCountAtCreation: Int,
        currentBootCount: Int,
        nowWallMillis: Long = System.currentTimeMillis(),
        nowElapsedMillis: Long = SystemClock.elapsedRealtime()
    ): Triple<LockPhase, Long, Long> {
        val sameBoot = currentBootCount == bootCountAtCreation && elapsedCooldownEndMillis > 0L
        val wallLockRem = (lockEndTimeMillis - nowWallMillis).coerceAtLeast(0L)
        val wallCoolRem = (cooldownEndTimeMillis - nowWallMillis).coerceAtLeast(0L)

        // Take max(wall, monotonic) so moving the system clock forward NEVER bypasses the lock.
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
            val encrypted = prefs.getString(KEY_SNAPSHOT_ENC, null)
            if (!encrypted.isNullOrEmpty()) {
                val crypto = CryptoManager()
                val jsonStr = crypto.decryptLocal(encrypted)
                parseIntoCache(jsonStr)
            }
            initialized = true
        }
    }

    fun syncRules(
        context: Context,
        rules: List<EnforcedRule>,
        antiTamperEnabled: Boolean
    ) {
        synchronized(this) {
            cachedRules.clear()
            rules.forEach { cachedRules[it.packageName] = it }
            antiTamperCached = antiTamperEnabled
            initialized = true
            persistCacheLocked(context)
        }
    }

    fun setAntiTamperEnabled(context: Context, enabled: Boolean) {
        synchronized(this) {
            antiTamperCached = enabled
            prefs(context).edit().putBoolean(KEY_ANTI_TAMPER, enabled).apply()
        }
    }

    fun isAntiTamperEnabled(context: Context): Boolean {
        ensureLoaded(context)
        return antiTamperCached
    }

    fun getActiveRestriction(context: Context, packageName: String): EnforcementState? {
        ensureLoaded(context)
        val rule = cachedRules[packageName] ?: return null
        val boot = currentBootCount(context)
        val (phase, phaseRem, totalRem) = evaluateTiming(
            lockEndTimeMillis = rule.lockEndTimeMillis,
            cooldownEndTimeMillis = rule.cooldownEndTimeMillis,
            elapsedLockEndMillis = rule.elapsedLockEndMillis,
            elapsedCooldownEndMillis = rule.elapsedCooldownEndMillis,
            bootCountAtCreation = rule.bootCountAtCreation,
            currentBootCount = boot
        )
        return if (phase == LockPhase.EXPIRED) null else EnforcementState(rule, phase, phaseRem, totalRem)
    }

    fun getPrimaryActiveRestriction(context: Context): EnforcementState? {
        ensureLoaded(context)
        val boot = currentBootCount(context)
        var best: EnforcementState? = null
        for (rule in cachedRules.values) {
            val (phase, phaseRem, totalRem) = evaluateTiming(
                lockEndTimeMillis = rule.lockEndTimeMillis,
                cooldownEndTimeMillis = rule.cooldownEndTimeMillis,
                elapsedLockEndMillis = rule.elapsedLockEndMillis,
                elapsedCooldownEndMillis = rule.elapsedCooldownEndMillis,
                bootCountAtCreation = rule.bootCountAtCreation,
                currentBootCount = boot
            )
            if (phase != LockPhase.EXPIRED) {
                val candidate = EnforcementState(rule, phase, phaseRem, totalRem)
                if (best == null || candidate.totalRemainingMillis > best.totalRemainingMillis) {
                    best = candidate
                }
            }
        }
        return best
    }

    fun hasAnyActiveRestriction(context: Context): Boolean =
        getPrimaryActiveRestriction(context) != null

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
                // Ignore corrupt delta JSON
            }
            return result
        }
    }

    /**
     * Re-anchors wall-clock deadlines using monotonic elapsedRealtime after TIME_SET / TIMEZONE_CHANGED
     * so neither forward jumps nor backward rollbacks corrupt active restrictions.
     */
    fun adjustForClockChange(context: Context) {
        ensureLoaded(context)
        synchronized(this) {
            val nowWall = System.currentTimeMillis()
            val nowElapsed = SystemClock.elapsedRealtime()
            val boot = currentBootCount(context)
            var changed = false
            cachedRules.forEach { (pkg, rule) ->
                if (rule.bootCountAtCreation == boot && rule.elapsedCooldownEndMillis > 0L) {
                    val remLock = (rule.elapsedLockEndMillis - nowElapsed).coerceAtLeast(0L)
                    val remCool = (rule.elapsedCooldownEndMillis - nowElapsed).coerceAtLeast(0L)
                    cachedRules[pkg] = rule.copy(
                        lockEndTimeMillis = nowWall + remLock,
                        cooldownEndTimeMillis = nowWall + remCool
                    )
                    changed = true
                }
            }
            if (changed) persistCacheLocked(context)
        }
    }

    /**
     * Re-anchors elapsedRealtime deadlines after a device reboot using preserved wall-clock deadlines.
     */
    fun reanchorAfterBoot(context: Context) {
        ensureLoaded(context)
        synchronized(this) {
            val nowWall = System.currentTimeMillis()
            val nowElapsed = SystemClock.elapsedRealtime()
            val boot = currentBootCount(context)
            var changed = false
            cachedRules.forEach { (pkg, rule) ->
                if (rule.bootCountAtCreation != boot) {
                    val remLock = (rule.lockEndTimeMillis - nowWall).coerceAtLeast(0L)
                    val remCool = (rule.cooldownEndTimeMillis - nowWall).coerceAtLeast(0L)
                    cachedRules[pkg] = rule.copy(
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
                    put("lockEnd", r.lockEndTimeMillis)
                    put("coolEnd", r.cooldownEndTimeMillis)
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
                    lockEndTimeMillis = obj.getLong("lockEnd"),
                    cooldownEndTimeMillis = obj.getLong("coolEnd"),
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
