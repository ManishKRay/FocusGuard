package com.example.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        AppLockEntity::class,
        DailyStatEntity::class,
        LockHistoryEntity::class
    ],
    version = 1,
    exportSchema = false
)
abstract class FocusGuardDatabase : RoomDatabase() {
    abstract fun dao(): FocusGuardDao

    companion object {
        @Volatile
        private var INSTANCE: FocusGuardDatabase? = null

        fun getInstance(context: Context): FocusGuardDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    FocusGuardDatabase::class.java,
                    "focusguard_vault.db"
                ).build().also { INSTANCE = it }
            }
        }
    }
}
