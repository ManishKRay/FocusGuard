package com.example.data

import androidx.room.Entity
import androidx.room.PrimaryKey

enum class AppCategory(val label: String) {
    GAMES("Games"),
    SOCIAL("Social"),
    VIDEO("Video"),
    OTHER("Apps")
}

enum class LockPhase {
    LOCKED,
    COOLDOWN,
    EXPIRED
}

@Entity(tableName = "app_locks")
data class AppLockEntity(
    @PrimaryKey val packageName: String,
    val encryptedAppName: String,
    val category: String,
    val lockDurationMinutes: Int,
    val cooldownDurationMinutes: Int,
    val lockStartTimeMillis: Long,
    val lockEndTimeMillis: Long,
    val cooldownEndTimeMillis: Long,
    val elapsedLockEndMillis: Long,
    val elapsedCooldownEndMillis: Long,
    val bootCountAtCreation: Int,
    val blockedAttempts: Int = 0,
    val isActive: Boolean = true,
    val encryptedNote: String = ""
)

@Entity(tableName = "daily_stats")
data class DailyStatEntity(
    @PrimaryKey val dateKey: String,
    val screenTimeMinutes: Int,
    val focusMinutesSaved: Int,
    val blockedAttempts: Int,
    val completedLocksCount: Int,
    val goalMet: Boolean
)

@Entity(tableName = "lock_history")
data class LockHistoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val packageName: String,
    val encryptedAppName: String,
    val category: String,
    val lockDurationMinutes: Int,
    val cooldownDurationMinutes: Int,
    val startedAtMillis: Long,
    val completedAtMillis: Long,
    val blockedAttempts: Int
)

data class ActiveAppLock(
    val packageName: String,
    val appName: String,
    val category: AppCategory,
    val lockDurationMinutes: Int,
    val cooldownDurationMinutes: Int,
    val lockStartTimeMillis: Long,
    val lockEndTimeMillis: Long,
    val cooldownEndTimeMillis: Long,
    val elapsedLockEndMillis: Long,
    val elapsedCooldownEndMillis: Long,
    val bootCountAtCreation: Int,
    val blockedAttempts: Int,
    val phase: LockPhase,
    val remainingPhaseMillis: Long,
    val totalRemainingMillis: Long,
    val lockProgress: Float,
    val cooldownProgress: Float,
    val note: String = ""
) {
    val isUnbreakableActive: Boolean
        get() = phase == LockPhase.LOCKED || phase == LockPhase.COOLDOWN
}

data class DailyStatPoint(
    val dateKey: String,
    val dayShort: String,
    val screenTimeMinutes: Int,
    val focusMinutesSaved: Int,
    val blockedAttempts: Int,
    val completedLocksCount: Int,
    val goalMet: Boolean,
    val isToday: Boolean
)

data class LockHistoryItem(
    val id: Long,
    val packageName: String,
    val appName: String,
    val category: AppCategory,
    val lockDurationMinutes: Int,
    val cooldownDurationMinutes: Int,
    val startedAtMillis: Long,
    val completedAtMillis: Long,
    val blockedAttempts: Int
)

data class StreakSummary(
    val currentStreakDays: Int,
    val bestStreakDays: Int,
    val weeklyFocusMinutes: Int,
    val weeklyBlockedAttempts: Int,
    val weeklyCompletedLocks: Int,
    val rhythmLabel: String
)
