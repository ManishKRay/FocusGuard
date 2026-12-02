package com.example.data

import android.app.AppOpsManager
import android.app.usage.UsageStatsManager
import android.content.Context
import android.os.Build
import android.os.Process
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

/**
 * Reads genuine device daily screen-time minutes from UsageStatsManager when Usage Access is granted.
 * Compatible from Android 7.0 (API 24) through Android 16 (API 36).
 */
class UsageStatsHelper(private val context: Context) {

    fun isUsageAccessGranted(): Boolean {
        val appOps = context.getSystemService(Context.APP_OPS_SERVICE) as? AppOpsManager ?: return false
        val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            appOps.unsafeCheckOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS,
                Process.myUid(),
                context.packageName
            )
        } else {
            @Suppress("DEPRECATION")
            appOps.checkOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS,
                Process.myUid(),
                context.packageName
            )
        }
        return mode == AppOpsManager.MODE_ALLOWED
    }

    /**
     * Returns map of yyyy-MM-dd -> total foreground screen-time minutes for the last 7 days.
     */
    suspend fun queryLast7DaysScreenTime(): Map<String, Int> = withContext(Dispatchers.IO) {
        if (!isUsageAccessGranted()) return@withContext emptyMap()
        val usageStatsManager =
            context.getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager
                ?: return@withContext emptyMap()

        val formatter = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        val result = linkedMapOf<String, Int>()
        val cal = Calendar.getInstance()

        for (daysAgo in 6 downTo 0) {
            val dayStart = Calendar.getInstance().apply {
                timeInMillis = cal.timeInMillis
                add(Calendar.DAY_OF_YEAR, -daysAgo)
                set(Calendar.HOUR_OF_DAY, 0)
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }
            val dayEnd = Calendar.getInstance().apply {
                timeInMillis = dayStart.timeInMillis
                add(Calendar.DAY_OF_YEAR, 1)
                add(Calendar.MILLISECOND, -1)
            }
            val effectiveEnd = minOf(dayEnd.timeInMillis, System.currentTimeMillis())
            val key = formatter.format(dayStart.time)
            val stats = try {
                usageStatsManager.queryUsageStats(
                    UsageStatsManager.INTERVAL_DAILY,
                    dayStart.timeInMillis,
                    effectiveEnd
                )
            } catch (_: Exception) {
                emptyList()
            }
            val totalMillis = stats
                ?.filter { it.packageName != context.packageName && it.totalTimeInForeground > 0 }
                ?.sumOf { it.totalTimeInForeground }
                ?: 0L
            result[key] = (totalMillis / 60_000L).toInt().coerceAtMost(24 * 60)
        }
        result
    }
}
