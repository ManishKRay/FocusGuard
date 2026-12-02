package com.example.export

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import androidx.core.content.FileProvider
import com.example.data.DailyStatEntity
import com.example.data.DailyStatPoint
import com.example.data.LockHistoryItem
import com.example.data.StreakSummary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Generates PDF progress reports (PdfDocument), formula-safe CSV exports,
 * and high-resolution social streak share cards via FileProvider.
 */
object ReportExportManager {

    fun generateCsvContent(
        dailyStats: List<DailyStatEntity>,
        history: List<LockHistoryItem>,
        streak: StreakSummary
    ): String {
        val sb = StringBuilder()
        sb.appendLine("FocusGuard Progress Export")
        sb.appendLine("Generated,${csvCell(formatTimestamp(System.currentTimeMillis()))}")
        sb.appendLine("Current Streak (Days),${streak.currentStreakDays}")
        sb.appendLine("Best Streak (Days),${streak.bestStreakDays}")
        sb.appendLine("Weekly Focus Saved (Min),${streak.weeklyFocusMinutes}")
        sb.appendLine("Weekly Distractions Blocked,${streak.weeklyBlockedAttempts}")
        sb.appendLine()
        sb.appendLine("Daily Statistics")
        sb.appendLine("Date,Screen Time (min),Focus Saved (min),Blocked Attempts,Completed Locks,Goal Met")
        dailyStats.sortedBy { it.dateKey }.forEach { s ->
            sb.appendLine(
                "${csvCell(s.dateKey)},${s.screenTimeMinutes},${s.focusMinutesSaved}," +
                    "${s.blockedAttempts},${s.completedLocksCount},${s.goalMet}"
            )
        }
        sb.appendLine()
        sb.appendLine("Completed Lock Sessions")
        sb.appendLine("App Name,Package,Category,Lock (min),Cooldown (min),Blocked Attempts,Completed At")
        history.forEach { h ->
            sb.appendLine(
                "${csvCell(h.appName)},${csvCell(h.packageName)},${csvCell(h.category.label)}," +
                    "${h.lockDurationMinutes},${h.cooldownDurationMinutes},${h.blockedAttempts}," +
                    csvCell(formatTimestamp(h.completedAtMillis))
            )
        }
        return sb.toString()
    }

    fun generatePdfBytes(
        weeklyPoints: List<DailyStatPoint>,
        history: List<LockHistoryItem>,
        streak: StreakSummary
    ): ByteArray {
        val document = PdfDocument()
        val pageWidth = 595
        val pageHeight = 842
        val pageInfo = PdfDocument.PageInfo.Builder(pageWidth, pageHeight, 1).create()
        val page = document.startPage(pageInfo)
        val canvas = page.canvas

        val bgPaint = Paint().apply { color = Color.parseColor("#FFFFFF") }
        canvas.drawRect(0f, 0f, pageWidth.toFloat(), pageHeight.toFloat(), bgPaint)

        // Header strip
        val headerPaint = Paint().apply { color = Color.parseColor("#0A0D12") }
        canvas.drawRect(0f, 0f, pageWidth.toFloat(), 112f, headerPaint)

        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#3EE0A8")
            textSize = 24f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val subtitlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#CBD5E1")
            textSize = 11f
        }
        canvas.drawText("FocusGuard Progress Report", 40f, 54f, titlePaint)
        canvas.drawText(
            "Generated ${formatTimestamp(System.currentTimeMillis())}  •  Offline Encrypted Vault",
            40f,
            80f,
            subtitlePaint
        )

        val sectionPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#0F172A")
            textSize = 15f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#334155")
            textSize = 11.5f
        }
        val mutedPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#64748B")
            textSize = 10.5f
        }
        val dividerPaint = Paint().apply {
            color = Color.parseColor("#E2E8F0")
            strokeWidth = 1f
        }

        // Summary boxes
        var y = 148f
        canvas.drawText("Weekly Summary & Streak", 40f, y, sectionPaint)
        y += 18f

        val boxPaint = Paint().apply { color = Color.parseColor("#F1F5F9") }
        val metrics = listOf(
            "Current Streak" to "${streak.currentStreakDays} days",
            "Best Streak" to "${streak.bestStreakDays} days",
            "Focus Saved (7d)" to formatHoursMinutes(streak.weeklyFocusMinutes),
            "Blocks Triggered" to "${streak.weeklyBlockedAttempts}"
        )
        val boxWidth = 122f
        metrics.forEachIndexed { idx, (label, value) ->
            val left = 40f + idx * (boxWidth + 9f)
            canvas.drawRoundRect(RectF(left, y, left + boxWidth, y + 62f), 8f, 8f, boxPaint)
            canvas.drawText(label, left + 10f, y + 22f, mutedPaint)
            canvas.drawText(
                value,
                left + 10f,
                y + 46f,
                Paint(sectionPaint).apply { textSize = 16f }
            )
        }

        // 7-day table
        y += 96f
        canvas.drawText("Last 7 Days Breakdown", 40f, y, sectionPaint)
        y += 20f
        canvas.drawText("Date", 40f, y, mutedPaint)
        canvas.drawText("Day", 140f, y, mutedPaint)
        canvas.drawText("Screen Time", 205f, y, mutedPaint)
        canvas.drawText("Focus Saved", 315f, y, mutedPaint)
        canvas.drawText("Blocked", 430f, y, mutedPaint)
        canvas.drawText("Locks", 505f, y, mutedPaint)
        y += 8f
        canvas.drawLine(40f, y, 555f, y, dividerPaint)

        weeklyPoints.forEach { pt ->
            y += 22f
            canvas.drawText(pt.dateKey, 40f, y, bodyPaint)
            canvas.drawText(pt.dayShort, 140f, y, bodyPaint)
            canvas.drawText(formatHoursMinutes(pt.screenTimeMinutes), 205f, y, bodyPaint)
            canvas.drawText(formatHoursMinutes(pt.focusMinutesSaved), 315f, y, bodyPaint)
            canvas.drawText("${pt.blockedAttempts}", 430f, y, bodyPaint)
            canvas.drawText("${pt.completedLocksCount}", 505f, y, bodyPaint)
        }

        // Completed lock history
        y += 42f
        canvas.drawText("Recent Completed Timed Locks", 40f, y, sectionPaint)
        y += 20f
        if (history.isEmpty()) {
            canvas.drawText("No completed lock sessions recorded yet.", 40f, y, mutedPaint)
        } else {
            canvas.drawText("App", 40f, y, mutedPaint)
            canvas.drawText("Lock + Cooldown", 230f, y, mutedPaint)
            canvas.drawText("Blocks", 375f, y, mutedPaint)
            canvas.drawText("Completed", 440f, y, mutedPaint)
            y += 8f
            canvas.drawLine(40f, y, 555f, y, dividerPaint)

            history.take(12).forEach { item ->
                if (y > 780f) return@forEach
                y += 22f
                val nameTrimmed = if (item.appName.length > 26) item.appName.take(25) + "…" else item.appName
                canvas.drawText(nameTrimmed, 40f, y, bodyPaint)
                canvas.drawText(
                    "${formatHoursMinutes(item.lockDurationMinutes)} + ${formatHoursMinutes(item.cooldownDurationMinutes)}",
                    230f,
                    y,
                    bodyPaint
                )
                canvas.drawText("${item.blockedAttempts}", 375f, y, bodyPaint)
                canvas.drawText(formatShortDate(item.completedAtMillis), 440f, y, bodyPaint)
            }
        }

        document.finishPage(page)
        val out = ByteArrayOutputStream()
        document.writeTo(out)
        document.close()
        return out.toByteArray()
    }

    suspend fun createShareFileIntent(
        context: Context,
        fileName: String,
        mimeType: String,
        bytes: ByteArray,
        shareTitle: String
    ): Intent = withContext(Dispatchers.IO) {
        val dir = File(context.cacheDir, "exports").apply { mkdirs() }
        val file = File(dir, fileName)
        FileOutputStream(file).use { it.write(bytes) }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, shareTitle)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    /**
     * Renders a sleek Obsidian & Electric Sage PNG streak card and builds an Android share intent
     * so users can share streaks or challenge friends on social apps.
     */
    suspend fun createSocialStreakShareIntent(
        context: Context,
        streak: StreakSummary
    ): Intent = withContext(Dispatchers.IO) {
        val width = 1080
        val height = 1080
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        val bgGradient = LinearGradient(
            0f, 0f, width.toFloat(), height.toFloat(),
            intArrayOf(
                Color.parseColor("#0A0D12"),
                Color.parseColor("#111A24"),
                Color.parseColor("#0A1F1B")
            ),
            floatArrayOf(0f, 0.55f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), Paint().apply { shader = bgGradient })

        // Subtle border frame
        val framePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#2A3B4C")
            style = Paint.Style.STROKE
            strokeWidth = 3f
        }
        canvas.drawRoundRect(RectF(48f, 48f, width - 48f, height - 48f), 44f, 44f, framePaint)

        // Brand tag
        val brandPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#3EE0A8")
            textSize = 36f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            letterSpacing = 0.12f
        }
        canvas.drawText("FOCUSGUARD", 104f, 148f, brandPaint)

        val tagPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#9AA8BC")
            textSize = 30f
        }
        canvas.drawText(streak.rhythmLabel.uppercase(Locale.US), 104f, 200f, tagPaint)

        // Big streak number
        val heroPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#F0F4F8")
            textSize = 210f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        canvas.drawText("${streak.currentStreakDays}", 100f, 470f, heroPaint)

        val heroLabelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#3EE0A8")
            textSize = 54f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val dayWord = if (streak.currentStreakDays == 1) "DAY FOCUS STREAK" else "DAYS FOCUS STREAK"
        canvas.drawText(dayWord, 104f, 548f, heroLabelPaint)

        // Metric cards
        val cardFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#17202C") }
        val cardLabel = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#9AA8BC")
            textSize = 28f
        }
        val cardVal = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#F0F4F8")
            textSize = 48f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }

        val statsCards = listOf(
            "Focus Saved (7d)" to formatHoursMinutes(streak.weeklyFocusMinutes),
            "Distractions Blocked" to "${streak.weeklyBlockedAttempts}",
            "Best Streak" to "${streak.bestStreakDays}d"
        )
        val cardW = 276f
        statsCards.forEachIndexed { i, (lbl, value) ->
            val left = 104f + i * (cardW + 22f)
            val rect = RectF(left, 650f, left + cardW, 840f)
            canvas.drawRoundRect(rect, 28f, 28f, cardFill)
            canvas.drawRoundRect(rect, 28f, 28f, framePaint)
            canvas.drawText(lbl, left + 26f, 718f, cardLabel)
            canvas.drawText(value, left + 26f, 796f, cardVal)
        }

        val footerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#9AA8BC")
            textSize = 30f
        }
        canvas.drawText("Unbreakable timed locks • Think you can beat my streak?", 104f, 960f, footerPaint)

        val dir = File(context.cacheDir, "shares").apply { mkdirs() }
        val file = File(dir, "focusguard_streak_card.png")
        FileOutputStream(file).use { bitmap.compress(Bitmap.CompressFormat.PNG, 95, it) }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)

        val shareMessage = buildString {
            append("I'm on a ${streak.currentStreakDays}-day focus streak on FocusGuard! ")
            append("Saved ${formatHoursMinutes(streak.weeklyFocusMinutes)} of distraction-free time ")
            append("and blocked ${streak.weeklyBlockedAttempts} impulsive opens this week. ")
            append("Think you can beat my streak?")
        }

        Intent(Intent.ACTION_SEND).apply {
            type = "image/png"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_TEXT, shareMessage)
            putExtra(Intent.EXTRA_SUBJECT, "My FocusGuard Streak")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    private fun csvCell(raw: String): String {
        val neutralized = if (raw.isNotEmpty() && raw[0] in charArrayOf('=', '+', '-', '@', '\t', '\r')) {
            "'$raw"
        } else {
            raw
        }
        val escaped = neutralized.replace("\"", "\"\"")
        return "\"$escaped\""
    }

    private fun formatTimestamp(millis: Long): String =
        SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date(millis))

    private fun formatShortDate(millis: Long): String =
        SimpleDateFormat("MMM d, HH:mm", Locale.US).format(Date(millis))

    fun formatHoursMinutes(minutes: Int): String {
        if (minutes <= 0) return "0m"
        val h = minutes / 60
        val m = minutes % 60
        return when {
            h > 0 && m > 0 -> "${h}h ${m}m"
            h > 0 -> "${h}h"
            else -> "${m}m"
        }
    }
}
