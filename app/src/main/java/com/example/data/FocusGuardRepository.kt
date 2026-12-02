package com.example.data

import android.content.Context
import android.os.SystemClock
import com.example.notifications.NotificationScheduler
import com.example.security.CryptoManager
import com.example.security.SecurityPrefs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * Offline-first repository enforcing:
 * - Local AES-256-GCM encryption of sensitive app names & notes in Room
 * - Strict anti-tampering: active locks & mandatory cooldowns CANNOT be shortened or deleted early
 * - Instant sync to LockEnforcementStore for real-time AccessibilityService blocking
 * - Encrypted portable backup JSON for Google Drive & cross-device restore
 */
class FocusGuardRepository(
    private val context: Context,
    private val dao: FocusGuardDao,
    private val cryptoManager: CryptoManager,
    val securityPrefs: SecurityPrefs,
    private val usageStatsHelper: UsageStatsHelper,
    private val notificationScheduler: NotificationScheduler
) {

    fun observeActiveLockEntities(): Flow<List<AppLockEntity>> = dao.observeActiveLocks()

    fun observeRecentDailyStats(): Flow<List<DailyStatEntity>> = dao.observeRecentDailyStats()

    fun observeLockHistory(): Flow<List<LockHistoryItem>> =
        dao.observeLockHistory().map { list ->
            list.map { entity ->
                LockHistoryItem(
                    id = entity.id,
                    packageName = entity.packageName,
                    appName = cryptoManager.decryptLocal(entity.encryptedAppName)
                        .ifBlank { entity.packageName },
                    category = AppCategory.entries.firstOrNull { it.name == entity.category }
                        ?: AppCategory.OTHER,
                    lockDurationMinutes = entity.lockDurationMinutes,
                    cooldownDurationMinutes = entity.cooldownDurationMinutes,
                    startedAtMillis = entity.startedAtMillis,
                    completedAtMillis = entity.completedAtMillis,
                    blockedAttempts = entity.blockedAttempts
                )
            }
        }

    fun toDomainLock(entity: AppLockEntity, nowWall: Long, nowElapsed: Long, bootCount: Int): ActiveAppLock {
        val (phase, phaseRem, totalRem) = LockEnforcementStore.evaluateTiming(
            lockEndTimeMillis = entity.lockEndTimeMillis,
            cooldownEndTimeMillis = entity.cooldownEndTimeMillis,
            elapsedLockEndMillis = entity.elapsedLockEndMillis,
            elapsedCooldownEndMillis = entity.elapsedCooldownEndMillis,
            bootCountAtCreation = entity.bootCountAtCreation,
            currentBootCount = bootCount,
            nowWallMillis = nowWall,
            nowElapsedMillis = nowElapsed
        )

        val lockTotalMs = (entity.lockDurationMinutes * 60_000L).coerceAtLeast(1L)
        val coolTotalMs = (entity.cooldownDurationMinutes * 60_000L).coerceAtLeast(1L)

        val lockProgress = when (phase) {
            LockPhase.LOCKED -> (1f - (phaseRem.toFloat() / lockTotalMs.toFloat())).coerceIn(0f, 1f)
            LockPhase.COOLDOWN, LockPhase.EXPIRED -> 1f
        }
        val cooldownProgress = when (phase) {
            LockPhase.LOCKED -> 0f
            LockPhase.COOLDOWN -> (1f - (phaseRem.toFloat() / coolTotalMs.toFloat())).coerceIn(0f, 1f)
            LockPhase.EXPIRED -> 1f
        }

        val appName = cryptoManager.decryptLocal(entity.encryptedAppName).ifBlank { entity.packageName }
        val note = cryptoManager.decryptLocal(entity.encryptedNote)
        val category = AppCategory.entries.firstOrNull { it.name == entity.category } ?: AppCategory.OTHER

        return ActiveAppLock(
            packageName = entity.packageName,
            appName = appName,
            category = category,
            lockDurationMinutes = entity.lockDurationMinutes,
            cooldownDurationMinutes = entity.cooldownDurationMinutes,
            lockStartTimeMillis = entity.lockStartTimeMillis,
            lockEndTimeMillis = entity.lockEndTimeMillis,
            cooldownEndTimeMillis = entity.cooldownEndTimeMillis,
            elapsedLockEndMillis = entity.elapsedLockEndMillis,
            elapsedCooldownEndMillis = entity.elapsedCooldownEndMillis,
            bootCountAtCreation = entity.bootCountAtCreation,
            blockedAttempts = entity.blockedAttempts,
            phase = phase,
            remainingPhaseMillis = phaseRem,
            totalRemainingMillis = totalRem,
            lockProgress = lockProgress,
            cooldownProgress = cooldownProgress,
            note = note
        )
    }

    suspend fun startAppLock(
        packageName: String,
        appName: String,
        category: AppCategory,
        lockDurationMinutes: Int,
        cooldownDurationMinutes: Int,
        note: String = ""
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val safeLockMin = lockDurationMinutes.coerceIn(1, 72 * 60)
        val safeCoolMin = cooldownDurationMinutes.coerceIn(5, 24 * 60)

        val existing = dao.getLockByPackage(packageName)
        val nowWall = System.currentTimeMillis()
        val nowElapsed = SystemClock.elapsedRealtime()
        val bootCount = LockEnforcementStore.currentBootCount(context)

        if (existing != null) {
            val (existingPhase, _, _) = LockEnforcementStore.evaluateTiming(
                lockEndTimeMillis = existing.lockEndTimeMillis,
                cooldownEndTimeMillis = existing.cooldownEndTimeMillis,
                elapsedLockEndMillis = existing.elapsedLockEndMillis,
                elapsedCooldownEndMillis = existing.elapsedCooldownEndMillis,
                bootCountAtCreation = existing.bootCountAtCreation,
                currentBootCount = bootCount,
                nowWallMillis = nowWall,
                nowElapsedMillis = nowElapsed
            )
            if (existingPhase != LockPhase.EXPIRED) {
                return@withContext Result.failure(
                    IllegalStateException("$appName is already locked. Active locks cannot be modified or shortened—only extended.")
                )
            }
        }

        val lockMs = safeLockMin * 60_000L
        val coolMs = safeCoolMin * 60_000L
        val entity = AppLockEntity(
            packageName = packageName,
            encryptedAppName = cryptoManager.encryptLocal(appName),
            category = category.name,
            lockDurationMinutes = safeLockMin,
            cooldownDurationMinutes = safeCoolMin,
            lockStartTimeMillis = nowWall,
            lockEndTimeMillis = nowWall + lockMs,
            cooldownEndTimeMillis = nowWall + lockMs + coolMs,
            elapsedLockEndMillis = nowElapsed + lockMs,
            elapsedCooldownEndMillis = nowElapsed + lockMs + coolMs,
            bootCountAtCreation = bootCount,
            blockedAttempts = 0,
            isActive = true,
            encryptedNote = cryptoManager.encryptLocal(note.trim())
        )

        dao.upsertLock(entity)
        syncEnforcementStoreInternal()

        if (securityPrefs.isLockAlertsEnabled()) {
            notificationScheduler.scheduleLockTransitionAlerts(
                packageName = packageName,
                appName = appName,
                lockEndTimeMillis = entity.lockEndTimeMillis,
                cooldownEndTimeMillis = entity.cooldownEndTimeMillis
            )
        }

        ensureTodayStatExists()
        Result.success(Unit)
    }

    /**
     * Anti-Tampering Rule: Active locks can ONLY be extended, never shortened or cancelled.
     */
    suspend fun extendActiveLock(
        packageName: String,
        extraLockMinutes: Int,
        extraCooldownMinutes: Int
    ): Result<Unit> = withContext(Dispatchers.IO) {
        if (extraLockMinutes < 0 || extraCooldownMinutes < 0 ||
            (extraLockMinutes == 0 && extraCooldownMinutes == 0)
        ) {
            return@withContext Result.failure(
                IllegalArgumentException("Active timers cannot be shortened while locked.")
            )
        }
        val existing = dao.getLockByPackage(packageName)
            ?: return@withContext Result.failure(IllegalStateException("Lock not found."))

        val nowWall = System.currentTimeMillis()
        val nowElapsed = SystemClock.elapsedRealtime()
        val boot = LockEnforcementStore.currentBootCount(context)
        val (phase, _, _) = LockEnforcementStore.evaluateTiming(
            lockEndTimeMillis = existing.lockEndTimeMillis,
            cooldownEndTimeMillis = existing.cooldownEndTimeMillis,
            elapsedLockEndMillis = existing.elapsedLockEndMillis,
            elapsedCooldownEndMillis = existing.elapsedCooldownEndMillis,
            bootCountAtCreation = existing.bootCountAtCreation,
            currentBootCount = boot,
            nowWallMillis = nowWall,
            nowElapsedMillis = nowElapsed
        )

        val addLockMs = extraLockMinutes * 60_000L
        val addCoolMs = extraCooldownMinutes * 60_000L

        val updated = if (phase == LockPhase.COOLDOWN) {
            // Already in cooldown — extend cooldown end time strictly forward
            existing.copy(
                cooldownDurationMinutes = existing.cooldownDurationMinutes + extraLockMinutes + extraCooldownMinutes,
                cooldownEndTimeMillis = existing.cooldownEndTimeMillis + addLockMs + addCoolMs,
                elapsedCooldownEndMillis = existing.elapsedCooldownEndMillis + addLockMs + addCoolMs
            )
        } else {
            existing.copy(
                lockDurationMinutes = existing.lockDurationMinutes + extraLockMinutes,
                cooldownDurationMinutes = existing.cooldownDurationMinutes + extraCooldownMinutes,
                lockEndTimeMillis = existing.lockEndTimeMillis + addLockMs,
                cooldownEndTimeMillis = existing.cooldownEndTimeMillis + addLockMs + addCoolMs,
                elapsedLockEndMillis = existing.elapsedLockEndMillis + addLockMs,
                elapsedCooldownEndMillis = existing.elapsedCooldownEndMillis + addLockMs + addCoolMs
            )
        }

        dao.upsertLock(updated)
        syncEnforcementStoreInternal()

        val appName = cryptoManager.decryptLocal(updated.encryptedAppName).ifBlank { packageName }
        if (securityPrefs.isLockAlertsEnabled()) {
            notificationScheduler.scheduleLockTransitionAlerts(
                packageName = packageName,
                appName = appName,
                lockEndTimeMillis = updated.lockEndTimeMillis,
                cooldownEndTimeMillis = updated.cooldownEndTimeMillis
            )
        }
        Result.success(Unit)
    }

    /**
     * Strictly refuses to remove any lock whose active timer or mandatory cooldown has not expired.
     */
    suspend fun archiveExpiredLock(packageName: String): Result<Unit> = withContext(Dispatchers.IO) {
        val existing = dao.getLockByPackage(packageName)
            ?: return@withContext Result.success(Unit)

        val boot = LockEnforcementStore.currentBootCount(context)
        val (phase, _, _) = LockEnforcementStore.evaluateTiming(
            lockEndTimeMillis = existing.lockEndTimeMillis,
            cooldownEndTimeMillis = existing.cooldownEndTimeMillis,
            elapsedLockEndMillis = existing.elapsedLockEndMillis,
            elapsedCooldownEndMillis = existing.elapsedCooldownEndMillis,
            bootCountAtCreation = existing.bootCountAtCreation,
            currentBootCount = boot
        )

        if (phase != LockPhase.EXPIRED) {
            return@withContext Result.failure(
                IllegalStateException("Anti-Tamper Lock: Cannot remove until timer and mandatory cooldown officially expire.")
            )
        }

        completeAndArchiveLockInternal(existing)
        syncEnforcementStoreInternal()
        Result.success(Unit)
    }

    /**
     * Merges blocked attempt counters recorded by FocusGuardAccessibilityService,
     * archives expired locks into history & streak credits, and syncs live device UsageStats.
     */
    suspend fun syncEnforcementAndStats() = withContext(Dispatchers.IO) {
        // 1. Drain blocked attempt deltas recorded in real-time by the AccessibilityService
        val deltas = LockEnforcementStore.drainBlockedAttemptDeltas(context)
        if (deltas.isNotEmpty()) {
            val todayKey = todayDateKey()
            var totalNewBlocks = 0
            deltas.forEach { (pkg, count) ->
                repeat(count) { dao.incrementBlockedAttempts(pkg) }
                totalNewBlocks += count
            }
            val currentToday = dao.getDailyStat(todayKey)
            dao.upsertDailyStat(
                DailyStatEntity(
                    dateKey = todayKey,
                    screenTimeMinutes = currentToday?.screenTimeMinutes ?: 0,
                    focusMinutesSaved = currentToday?.focusMinutesSaved ?: 0,
                    blockedAttempts = (currentToday?.blockedAttempts ?: 0) + totalNewBlocks,
                    completedLocksCount = currentToday?.completedLocksCount ?: 0,
                    goalMet = (currentToday?.goalMet == true) ||
                        ((currentToday?.focusMinutesSaved ?: 0) >= securityPrefs.getDailyFocusGoalMinutes())
                )
            )
        }

        // 2. Auto-archive locks that have fully completed both active lock + mandatory cooldown
        val active = dao.getActiveLocksSnapshot()
        val boot = LockEnforcementStore.currentBootCount(context)
        val nowWall = System.currentTimeMillis()
        val nowElapsed = SystemClock.elapsedRealtime()
        for (entity in active) {
            val (phase, _, _) = LockEnforcementStore.evaluateTiming(
                lockEndTimeMillis = entity.lockEndTimeMillis,
                cooldownEndTimeMillis = entity.cooldownEndTimeMillis,
                elapsedLockEndMillis = entity.elapsedLockEndMillis,
                elapsedCooldownEndMillis = entity.elapsedCooldownEndMillis,
                bootCountAtCreation = entity.bootCountAtCreation,
                currentBootCount = boot,
                nowWallMillis = nowWall,
                nowElapsedMillis = nowElapsed
            )
            if (phase == LockPhase.EXPIRED) {
                completeAndArchiveLockInternal(entity)
            }
        }

        // 3. Refresh UsageStatsManager 7-day screen-time into Room
        val deviceUsage = usageStatsHelper.queryLast7DaysScreenTime()
        for ((dateKey, minutes) in deviceUsage) {
            val existing = dao.getDailyStat(dateKey)
            dao.upsertDailyStat(
                DailyStatEntity(
                    dateKey = dateKey,
                    screenTimeMinutes = minutes,
                    focusMinutesSaved = existing?.focusMinutesSaved ?: 0,
                    blockedAttempts = existing?.blockedAttempts ?: 0,
                    completedLocksCount = existing?.completedLocksCount ?: 0,
                    goalMet = existing?.goalMet ?: false
                )
            )
        }

        // 4. Sync fast enforcement cache for AccessibilityService
        syncEnforcementStoreInternal()
    }

    suspend fun hasAnyActiveRestriction(): Boolean = withContext(Dispatchers.IO) {
        val boot = LockEnforcementStore.currentBootCount(context)
        dao.getActiveLocksSnapshot().any { entity ->
            val (phase, _, _) = LockEnforcementStore.evaluateTiming(
                lockEndTimeMillis = entity.lockEndTimeMillis,
                cooldownEndTimeMillis = entity.cooldownEndTimeMillis,
                elapsedLockEndMillis = entity.elapsedLockEndMillis,
                elapsedCooldownEndMillis = entity.elapsedCooldownEndMillis,
                bootCountAtCreation = entity.bootCountAtCreation,
                currentBootCount = boot
            )
            phase != LockPhase.EXPIRED
        }
    }

    suspend fun buildWeeklyChartAndStreak(statsFromDb: List<DailyStatEntity>): Pair<List<DailyStatPoint>, StreakSummary> {
        val byDate = statsFromDb.associateBy { it.dateKey }
        val keyFormat = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        val dayFormat = SimpleDateFormat("EEE", Locale.getDefault())
        val todayKey = todayDateKey()

        val last7 = (6 downTo 0).map { daysAgo ->
            val cal = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, -daysAgo) }
            val key = keyFormat.format(cal.time)
            val shortDay = dayFormat.format(cal.time).take(3)
            val entity = byDate[key]
            DailyStatPoint(
                dateKey = key,
                dayShort = shortDay,
                screenTimeMinutes = entity?.screenTimeMinutes ?: 0,
                focusMinutesSaved = entity?.focusMinutesSaved ?: 0,
                blockedAttempts = entity?.blockedAttempts ?: 0,
                completedLocksCount = entity?.completedLocksCount ?: 0,
                goalMet = entity?.goalMet ?: false,
                isToday = key == todayKey
            )
        }

        // Compute current consecutive daily streak (today or yesterday anchored)
        var currentStreak = 0
        val checkCal = Calendar.getInstance()
        val todayStat = byDate[keyFormat.format(checkCal.time)]
        val todayQualified = todayStat != null &&
            (todayStat.goalMet || todayStat.completedLocksCount > 0 || todayStat.focusMinutesSaved > 0)
        if (!todayQualified) {
            checkCal.add(Calendar.DAY_OF_YEAR, -1)
        }
        while (true) {
            val k = keyFormat.format(checkCal.time)
            val s = byDate[k]
            val qualified = s != null && (s.goalMet || s.completedLocksCount > 0 || s.focusMinutesSaved > 0)
            if (qualified) {
                currentStreak++
                checkCal.add(Calendar.DAY_OF_YEAR, -1)
            } else {
                break
            }
        }

        // Compute best streak across all stored days
        val sortedDates = statsFromDb
            .filter { it.goalMet || it.completedLocksCount > 0 || it.focusMinutesSaved > 0 }
            .map { it.dateKey }
            .distinct()
            .sorted()

        var bestStreak = currentStreak
        var run = 0
        var prevDate: Date? = null
        for (dateStr in sortedDates) {
            val parsed = try { keyFormat.parse(dateStr) } catch (_: Exception) { null } ?: continue
            if (prevDate != null) {
                val diffDays = ((parsed.time - prevDate.time) / 86_400_000L).toInt()
                run = if (diffDays == 1) run + 1 else 1
            } else {
                run = 1
            }
            if (run > bestStreak) bestStreak = run
            prevDate = parsed
        }

        val weeklyFocus = last7.sumOf { it.focusMinutesSaved }
        val weeklyBlocks = last7.sumOf { it.blockedAttempts }
        val weeklyLocks = last7.sumOf { it.completedLocksCount }

        val rhythmLabel = when {
            currentStreak >= 21 -> "Unshakable Habit"
            currentStreak >= 14 -> "Deep Focus Flow"
            currentStreak >= 7 -> "7-Day Focus Rhythm"
            currentStreak >= 3 -> "Building Momentum"
            currentStreak >= 1 -> "Streak Active"
            else -> "Ready to Start"
        }

        return last7 to StreakSummary(
            currentStreakDays = currentStreak,
            bestStreakDays = bestStreak,
            weeklyFocusMinutes = weeklyFocus,
            weeklyBlockedAttempts = weeklyBlocks,
            weeklyCompletedLocks = weeklyLocks,
            rhythmLabel = rhythmLabel
        )
    }

    /**
     * Builds an encrypted portable backup payload (.fgbackup) for Google Drive or local storage.
     */
    suspend fun createEncryptedBackupBlob(passphrase: String): ByteArray = withContext(Dispatchers.IO) {
        val stats = dao.getAllDailyStatsSnapshot()
        val history = dao.getAllLockHistorySnapshot()
        val activeLocks = dao.getActiveLocksSnapshot()

        val root = JSONObject().apply {
            put("version", 1)
            put("exportedAt", System.currentTimeMillis())
            put("dailyGoalMinutes", securityPrefs.getDailyFocusGoalMinutes())
            put("reminderHour", securityPrefs.getReminderHour())
            put("reminderMinute", securityPrefs.getReminderMinute())

            put("dailyStats", JSONArray().apply {
                stats.forEach { s ->
                    put(JSONObject().apply {
                        put("dateKey", s.dateKey)
                        put("screenTimeMinutes", s.screenTimeMinutes)
                        put("focusMinutesSaved", s.focusMinutesSaved)
                        put("blockedAttempts", s.blockedAttempts)
                        put("completedLocksCount", s.completedLocksCount)
                        put("goalMet", s.goalMet)
                    })
                }
            })

            put("lockHistory", JSONArray().apply {
                history.forEach { h ->
                    put(JSONObject().apply {
                        put("packageName", h.packageName)
                        put("appName", cryptoManager.decryptLocal(h.encryptedAppName))
                        put("category", h.category)
                        put("lockDurationMinutes", h.lockDurationMinutes)
                        put("cooldownDurationMinutes", h.cooldownDurationMinutes)
                        put("startedAtMillis", h.startedAtMillis)
                        put("completedAtMillis", h.completedAtMillis)
                        put("blockedAttempts", h.blockedAttempts)
                    })
                }
            })

            put("activeLocks", JSONArray().apply {
                activeLocks.forEach { l ->
                    put(JSONObject().apply {
                        put("packageName", l.packageName)
                        put("appName", cryptoManager.decryptLocal(l.encryptedAppName))
                        put("category", l.category)
                        put("lockDurationMinutes", l.lockDurationMinutes)
                        put("cooldownDurationMinutes", l.cooldownDurationMinutes)
                        put("lockStartTimeMillis", l.lockStartTimeMillis)
                        put("lockEndTimeMillis", l.lockEndTimeMillis)
                        put("cooldownEndTimeMillis", l.cooldownEndTimeMillis)
                        put("blockedAttempts", l.blockedAttempts)
                        put("note", cryptoManager.decryptLocal(l.encryptedNote))
                    })
                }
            })
        }

        val blob = cryptoManager.encryptPortableBackup(root.toString(), passphrase)
        securityPrefs.setLastBackupTimestamp(System.currentTimeMillis())
        blob
    }

    /**
     * Restores an encrypted .fgbackup snapshot from Google Drive or local storage.
     * Preserves any currently active local locks so restore can NEVER be abused to erase an active lock!
     */
    suspend fun restoreEncryptedBackupBlob(blob: ByteArray, passphrase: String): Result<Int> =
        withContext(Dispatchers.IO) {
            val decrypted = cryptoManager.decryptPortableBackup(blob, passphrase)
                ?: return@withContext Result.failure(
                    IllegalArgumentException("Incorrect backup passphrase or invalid FocusGuard backup file.")
                )
            try {
                val root = JSONObject(decrypted)
                var restoredCount = 0

                val statsArr = root.optJSONArray("dailyStats")
                if (statsArr != null) {
                    for (i in 0 until statsArr.length()) {
                        val o = statsArr.getJSONObject(i)
                        dao.upsertDailyStat(
                            DailyStatEntity(
                                dateKey = o.getString("dateKey"),
                                screenTimeMinutes = o.optInt("screenTimeMinutes", 0),
                                focusMinutesSaved = o.optInt("focusMinutesSaved", 0),
                                blockedAttempts = o.optInt("blockedAttempts", 0),
                                completedLocksCount = o.optInt("completedLocksCount", 0),
                                goalMet = o.optBoolean("goalMet", false)
                            )
                        )
                        restoredCount++
                    }
                }

                val historyArr = root.optJSONArray("lockHistory")
                if (historyArr != null) {
                    val existingKeys = dao.getAllLockHistorySnapshot()
                        .map { "${it.packageName}_${it.startedAtMillis}" }
                        .toSet()
                    for (i in 0 until historyArr.length()) {
                        val o = historyArr.getJSONObject(i)
                        val pkg = o.getString("packageName")
                        val started = o.optLong("startedAtMillis", 0L)
                        if ("${pkg}_${started}" !in existingKeys) {
                            dao.insertLockHistory(
                                LockHistoryEntity(
                                    packageName = pkg,
                                    encryptedAppName = cryptoManager.encryptLocal(o.optString("appName", pkg)),
                                    category = o.optString("category", AppCategory.OTHER.name),
                                    lockDurationMinutes = o.optInt("lockDurationMinutes", 60),
                                    cooldownDurationMinutes = o.optInt("cooldownDurationMinutes", 30),
                                    startedAtMillis = started,
                                    completedAtMillis = o.optLong("completedAtMillis", started),
                                    blockedAttempts = o.optInt("blockedAttempts", 0)
                                )
                            )
                            restoredCount++
                        }
                    }
                }

                // Restore any still-active locks from backup (never overwriting a longer local active lock)
                val activeArr = root.optJSONArray("activeLocks")
                val nowWall = System.currentTimeMillis()
                val nowElapsed = SystemClock.elapsedRealtime()
                val boot = LockEnforcementStore.currentBootCount(context)
                if (activeArr != null) {
                    for (i in 0 until activeArr.length()) {
                        val o = activeArr.getJSONObject(i)
                        val coolEnd = o.optLong("cooldownEndTimeMillis", 0L)
                        if (coolEnd > nowWall) {
                            val pkg = o.getString("packageName")
                            val existing = dao.getLockByPackage(pkg)
                            if (existing == null || existing.cooldownEndTimeMillis < coolEnd) {
                                val lockEnd = o.optLong("lockEndTimeMillis", coolEnd)
                                val remLock = (lockEnd - nowWall).coerceAtLeast(0L)
                                val remCool = (coolEnd - nowWall).coerceAtLeast(0L)
                                dao.upsertLock(
                                    AppLockEntity(
                                        packageName = pkg,
                                        encryptedAppName = cryptoManager.encryptLocal(o.optString("appName", pkg)),
                                        category = o.optString("category", AppCategory.OTHER.name),
                                        lockDurationMinutes = o.optInt("lockDurationMinutes", 60),
                                        cooldownDurationMinutes = o.optInt("cooldownDurationMinutes", 30),
                                        lockStartTimeMillis = o.optLong("lockStartTimeMillis", nowWall),
                                        lockEndTimeMillis = lockEnd,
                                        cooldownEndTimeMillis = coolEnd,
                                        elapsedLockEndMillis = nowElapsed + remLock,
                                        elapsedCooldownEndMillis = nowElapsed + remCool,
                                        bootCountAtCreation = boot,
                                        blockedAttempts = o.optInt("blockedAttempts", 0),
                                        isActive = true,
                                        encryptedNote = cryptoManager.encryptLocal(o.optString("note", ""))
                                    )
                                )
                                restoredCount++
                            }
                        }
                    }
                }

                syncEnforcementStoreInternal()
                Result.success(restoredCount)
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

    suspend fun getAllDailyStatsForExport(): List<DailyStatEntity> = withContext(Dispatchers.IO) {
        dao.getAllDailyStatsSnapshot()
    }

    suspend fun getAllHistoryForExport(): List<LockHistoryItem> = withContext(Dispatchers.IO) {
        dao.getAllLockHistorySnapshot().map { entity ->
            LockHistoryItem(
                id = entity.id,
                packageName = entity.packageName,
                appName = cryptoManager.decryptLocal(entity.encryptedAppName).ifBlank { entity.packageName },
                category = AppCategory.entries.firstOrNull { it.name == entity.category } ?: AppCategory.OTHER,
                lockDurationMinutes = entity.lockDurationMinutes,
                cooldownDurationMinutes = entity.cooldownDurationMinutes,
                startedAtMillis = entity.startedAtMillis,
                completedAtMillis = entity.completedAtMillis,
                blockedAttempts = entity.blockedAttempts
            )
        }
    }

    private suspend fun completeAndArchiveLockInternal(entity: AppLockEntity) {
        dao.insertLockHistory(
            LockHistoryEntity(
                packageName = entity.packageName,
                encryptedAppName = entity.encryptedAppName,
                category = entity.category,
                lockDurationMinutes = entity.lockDurationMinutes,
                cooldownDurationMinutes = entity.cooldownDurationMinutes,
                startedAtMillis = entity.lockStartTimeMillis,
                completedAtMillis = entity.cooldownEndTimeMillis,
                blockedAttempts = entity.blockedAttempts
            )
        )
        dao.deleteLockByPackage(entity.packageName)

        val todayKey = todayDateKey()
        val existing = dao.getDailyStat(todayKey)
        val totalProtectedMinutes = entity.lockDurationMinutes + entity.cooldownDurationMinutes
        val updatedFocus = (existing?.focusMinutesSaved ?: 0) + totalProtectedMinutes
        dao.upsertDailyStat(
            DailyStatEntity(
                dateKey = todayKey,
                screenTimeMinutes = existing?.screenTimeMinutes ?: 0,
                focusMinutesSaved = updatedFocus,
                blockedAttempts = existing?.blockedAttempts ?: 0,
                completedLocksCount = (existing?.completedLocksCount ?: 0) + 1,
                goalMet = true
            )
        )
    }

    private suspend fun ensureTodayStatExists() {
        val todayKey = todayDateKey()
        if (dao.getDailyStat(todayKey) == null) {
            dao.upsertDailyStat(
                DailyStatEntity(
                    dateKey = todayKey,
                    screenTimeMinutes = 0,
                    focusMinutesSaved = 0,
                    blockedAttempts = 0,
                    completedLocksCount = 0,
                    goalMet = false
                )
            )
        }
    }

    private suspend fun syncEnforcementStoreInternal() {
        val active = dao.getActiveLocksSnapshot()
        val rules = active.map { e ->
            LockEnforcementStore.EnforcedRule(
                packageName = e.packageName,
                appName = cryptoManager.decryptLocal(e.encryptedAppName).ifBlank { e.packageName },
                lockStartTimeMillis = e.lockStartTimeMillis,
                lockEndTimeMillis = e.lockEndTimeMillis,
                cooldownEndTimeMillis = e.cooldownEndTimeMillis,
                elapsedLockEndMillis = e.elapsedLockEndMillis,
                elapsedCooldownEndMillis = e.elapsedCooldownEndMillis,
                bootCountAtCreation = e.bootCountAtCreation,
                blockedAttempts = e.blockedAttempts
            )
        }
        LockEnforcementStore.syncRules(
            context = context,
            rules = rules,
            antiTamperEnabled = securityPrefs.isAntiTamperEnabled()
        )
    }

    fun todayDateKey(): String =
        SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
}
