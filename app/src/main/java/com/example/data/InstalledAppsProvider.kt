package com.example.data

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.os.Build
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class InstalledAppInfo(
    val packageName: String,
    val appName: String,
    val category: AppCategory,
    val iconBitmap: Bitmap?
)

/**
 * Queries launchable installed apps using standard ACTION_MAIN + CATEGORY_LAUNCHER
 * declared via <queries> in AndroidManifest.xml (no restricted QUERY_ALL_PACKAGES needed).
 */
class InstalledAppsProvider(private val context: Context) {

    suspend fun loadLaunchableApps(): List<InstalledAppInfo> = withContext(Dispatchers.IO) {
        val pm = context.packageManager
        val selfPackage = context.packageName
        val launcherIntent = Intent(Intent.ACTION_MAIN, null).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
        }

        val resolved = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.queryIntentActivities(
                launcherIntent,
                PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_ALL.toLong())
            )
        } else {
            @Suppress("DEPRECATION")
            pm.queryIntentActivities(launcherIntent, 0)
        }

        val excludedPackages = setOf(
            selfPackage,
            "com.android.settings",
            "com.android.dialer",
            "com.google.android.dialer",
            "com.android.phone",
            "com.android.emergency"
        )

        val seen = HashSet<String>()
        val results = mutableListOf<InstalledAppInfo>()

        for (resolveInfo in resolved) {
            val activityInfo = resolveInfo.activityInfo ?: continue
            val pkg = activityInfo.packageName ?: continue
            if (pkg in excludedPackages || !seen.add(pkg)) continue

            val appName = resolveInfo.loadLabel(pm)?.toString()?.trim()
                ?.takeIf { it.isNotEmpty() } ?: pkg
            val appInfo = activityInfo.applicationInfo
            val category = classifyApp(pkg, appName, appInfo)
            val icon = try {
                drawableToBitmap(resolveInfo.loadIcon(pm))
            } catch (_: Exception) {
                null
            }
            results.add(
                InstalledAppInfo(
                    packageName = pkg,
                    appName = appName,
                    category = category,
                    iconBitmap = icon
                )
            )
        }

        results.sortedWith(
            compareBy<InstalledAppInfo> {
                when (it.category) {
                    AppCategory.GAMES -> 0
                    AppCategory.SOCIAL -> 1
                    AppCategory.VIDEO -> 2
                    AppCategory.OTHER -> 3
                }
            }.thenBy { it.appName.lowercase() }
        )
    }

    fun loadAppIcon(packageName: String): Bitmap? {
        return try {
            val drawable = context.packageManager.getApplicationIcon(packageName)
            drawableToBitmap(drawable)
        } catch (_: Exception) {
            null
        }
    }

    private fun classifyApp(
        pkg: String,
        appName: String,
        appInfo: ApplicationInfo?
    ): AppCategory {
        val lowerPkg = pkg.lowercase()
        val lowerName = appName.lowercase()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && appInfo != null) {
            when (appInfo.category) {
                ApplicationInfo.CATEGORY_GAME -> return AppCategory.GAMES
                ApplicationInfo.CATEGORY_SOCIAL -> return AppCategory.SOCIAL
                ApplicationInfo.CATEGORY_VIDEO -> return AppCategory.VIDEO
            }
        }

        @Suppress("DEPRECATION")
        if (appInfo != null && (appInfo.flags and ApplicationInfo.FLAG_IS_GAME) != 0) {
            return AppCategory.GAMES
        }

        val gameKeywords = listOf(
            "game", "clash", "roblox", "minecraft", "pubg", "fortnite", "genshin",
            "brawl", "candy", "chess", "puzzle", "arcade", "playgames", "supercell",
            "riotgames", "mojang", "niantic", "ea.", "gameloft", "zynga"
        )
        if (gameKeywords.any { lowerPkg.contains(it) || lowerName.contains(it) }) {
            return AppCategory.GAMES
        }

        val socialKeywords = listOf(
            "instagram", "tiktok", "musically", "snapchat", "twitter", "reddit",
            "facebook", "whatsapp", "telegram", "discord", "threads", "pinterest",
            "messenger", "x.com", "bluesky", "linkedin"
        )
        if (socialKeywords.any { lowerPkg.contains(it) || lowerName.contains(it) }) {
            return AppCategory.SOCIAL
        }

        val videoKeywords = listOf(
            "youtube", "netflix", "twitch", "hulu", "disney", "primevideo",
            "crunchyroll", "vimeo", "spotify", "video", "movies", "tv"
        )
        if (videoKeywords.any { lowerPkg.contains(it) || lowerName.contains(it) }) {
            return AppCategory.VIDEO
        }

        return AppCategory.OTHER
    }

    private fun drawableToBitmap(drawable: Drawable): Bitmap {
        if (drawable is BitmapDrawable && drawable.bitmap != null) {
            return Bitmap.createScaledBitmap(drawable.bitmap, 96, 96, true)
        }
        val size = 96
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        drawable.setBounds(0, 0, canvas.width, canvas.height)
        drawable.draw(canvas)
        return bitmap
    }
}
