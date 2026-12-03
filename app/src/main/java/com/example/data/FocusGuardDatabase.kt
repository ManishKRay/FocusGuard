package com.example.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        AppLockEntity::class,
        DailyStatEntity::class,
        LockHistoryEntity::class
    ],
    version = 2,
    exportSchema = false
)
abstract class FocusGuardDatabase : RoomDatabase() {
    abstract fun dao(): FocusGuardDao

    companion object {
        @Volatile
        private var INSTANCE: FocusGuardDatabase? = null

        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE app_locks ADD COLUMN allowanceDurationMinutes INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE app_locks ADD COLUMN allowanceEndTimeMillis INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE app_locks ADD COLUMN elapsedAllowanceEndMillis INTEGER NOT NULL DEFAULT 0")
            }
        }

        fun getInstance(context: Context): FocusGuardDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    FocusGuardDatabase::class.java,
                    "focusguard_vault.db"
                )
                    .addMigrations(MIGRATION_1_2)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
