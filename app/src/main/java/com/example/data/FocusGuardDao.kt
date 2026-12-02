package com.example.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface FocusGuardDao {

    @Query("SELECT * FROM app_locks WHERE isActive = 1 ORDER BY cooldownEndTimeMillis ASC")
    fun observeActiveLocks(): Flow<List<AppLockEntity>>

    @Query("SELECT * FROM app_locks WHERE isActive = 1")
    suspend fun getActiveLocksSnapshot(): List<AppLockEntity>

    @Query("SELECT * FROM app_locks WHERE packageName = :packageName LIMIT 1")
    suspend fun getLockByPackage(packageName: String): AppLockEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertLock(lock: AppLockEntity)

    @Query("UPDATE app_locks SET blockedAttempts = blockedAttempts + 1 WHERE packageName = :packageName")
    suspend fun incrementBlockedAttempts(packageName: String)

    @Query("DELETE FROM app_locks WHERE packageName = :packageName")
    suspend fun deleteLockByPackage(packageName: String)

    @Query("SELECT * FROM daily_stats ORDER BY dateKey DESC LIMIT 30")
    fun observeRecentDailyStats(): Flow<List<DailyStatEntity>>

    @Query("SELECT * FROM daily_stats ORDER BY dateKey ASC")
    suspend fun getAllDailyStatsSnapshot(): List<DailyStatEntity>

    @Query("SELECT * FROM daily_stats WHERE dateKey = :dateKey LIMIT 1")
    suspend fun getDailyStat(dateKey: String): DailyStatEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertDailyStat(stat: DailyStatEntity)

    @Query("SELECT * FROM lock_history ORDER BY completedAtMillis DESC LIMIT 50")
    fun observeLockHistory(): Flow<List<LockHistoryEntity>>

    @Query("SELECT * FROM lock_history ORDER BY completedAtMillis DESC")
    suspend fun getAllLockHistorySnapshot(): List<LockHistoryEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertLockHistory(history: LockHistoryEntity)
}
