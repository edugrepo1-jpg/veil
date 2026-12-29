package dev.veil.launcher.data

import android.app.AppOpsManager
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.ResolveInfo
import dev.veil.launcher.LauncherState
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap

enum class AppCategory { STREAMING, MUSIC, GAMES, TOOLS }

/** Immutable: an entry is never modified (a changed app gets a new entry), so Compose can skip unchanged tiles. */
@androidx.compose.runtime.Immutable
data class AppEntry(
    val pkg: String,
    val label: String,
    val banner: ImageBitmap?,
    val icon: ImageBitmap?,
    val launch: Intent,
    val category: AppCategory,
)

object Apps {
    /** Packages never shown in the app drawer. */
    private val HIDDEN = setOf(
        "dev.veil.launcher",
        "com.google.android.apps.tv.launcherx",
        "com.google.android.tvlauncher",
    )

    /**
     * Entries from earlier loads, by package, with the app's install/update time and the UI language when it
     * was built. Veil reloads the app list every time it comes back to the front; reusing unchanged entries
     * avoids re-decoding every icon and banner each time (and an unchanged list then isn't redrawn at all).
     */
    private class Cached(val updated: Long, val locale: String, val entry: AppEntry)
    private val cache = HashMap<String, Cached>()

    fun canReadUsage(context: Context): Boolean {
        val ops = context.getSystemService(AppOpsManager::class.java)
        return ops.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, android.os.Process.myUid(), context.packageName) ==
            AppOpsManager.MODE_ALLOWED
    }

    fun mostUsed(context: Context, installed: List<AppEntry>): List<String> {
        if (!canReadUsage(context)) return emptyList()
        val now = System.currentTimeMillis()
        val usage = context.getSystemService(UsageStatsManager::class.java)
            .queryAndAggregateUsageStats(now - 7L * 24 * 60 * 60 * 1_000, now).orEmpty()
        return installed.mapNotNull { app ->
            val stats = listOfNotNull(usage[app.pkg], usage[LauncherState.STOCK_YT_PKG]
                .takeIf { app.pkg == LauncherState.BIRDY_PKG })
            val total = stats.sumOf { it.totalTimeInForeground }
            if (total > 0L) Triple(app.pkg, total, stats.maxOf { it.lastTimeUsed }) else null
        }.sortedWith(compareByDescending<Triple<String, Long, Long>> { it.second }
            .thenByDescending { it.third }.thenBy { it.first }).map { it.first }
    }

    private fun category(app: ApplicationInfo): AppCategory = when {
        app.category == ApplicationInfo.CATEGORY_GAME -> AppCategory.GAMES
        app.category == ApplicationInfo.CATEGORY_AUDIO || app.packageName in setOf(
            "com.spotify.tv.android", "com.google.android.youtube.tvmusic", "com.amazon.music.tv",
        ) -> AppCategory.MUSIC
        app.category == ApplicationInfo.CATEGORY_VIDEO || app.packageName in setOf(
            LauncherState.BIRDY_PKG, LauncherState.STOCK_YT_PKG, LauncherState.NETFLIX_TV_PKG, LauncherState.NETFLIX_MOBILE_PKG,
            LauncherState.UNITV_PKG, "com.disney.disneyplus", "com.amazon.amazonvideo.livingroom", "com.stremio.one", "com.nuvio.tv",
            "com.google.android.videos", "com.plexapp.android", "org.jellyfin.androidtv", "org.videolan.vlc",
            // Common streaming services in Brazil (current Android TV packages).
            "com.wbd.stream", "com.wbd.hbomax", "com.hbo.hbonow", // Max / HBO Max
            "com.globo.globotv", // Globoplay
            "com.cbs.ott", // Paramount+
            "com.apple.atve.androidtv.appletv", // Apple TV
            "com.crunchyroll.crunchyroid", // Crunchyroll
            "tv.twitch.android.app", // Twitch
            "org.xbmc.kodi", // Kodi
        ) -> AppCategory.STREAMING
        else -> AppCategory.TOOLS
    }

    fun load(context: Context): List<AppEntry> = synchronized(cache) {
        val pm = context.packageManager
        val locale = context.resources.configuration.locales.toLanguageTags()
        val leanback = pm.queryIntentActivities(
            Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LEANBACK_LAUNCHER), 0,
        )
        val phone = pm.queryIntentActivities(
            Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0,
        )
        val byPkg = LinkedHashMap<String, ResolveInfo>()
        (leanback + phone).forEach { ri ->
            val p = ri.activityInfo.packageName
            if (p !in HIDDEN && p !in byPkg) byPkg[p] = ri
        }
        val result = byPkg.values.mapNotNull { ri ->
            val p = ri.activityInfo.packageName
            val updated = runCatching { pm.getPackageInfo(p, 0).lastUpdateTime }.getOrDefault(-1L)
            cache[p]?.takeIf { it.updated == updated && it.locale == locale && updated != -1L }?.let { return@mapNotNull it.entry }
            val launch = pm.getLeanbackLaunchIntentForPackage(p)
                ?: pm.getLaunchIntentForPackage(p) ?: return@mapNotNull null
            val banner = runCatching {
                (ri.activityInfo.loadBanner(pm) ?: ri.activityInfo.applicationInfo.loadBanner(pm))
                    ?.toBitmap(320, 180)?.asImageBitmap()
            }.getOrNull()
            // Icons are used for the round Home pills; 120px covers a 30dp circle at 2x density.
            val icon = runCatching {
                ri.activityInfo.applicationInfo.loadIcon(pm).toBitmap(120, 120).asImageBitmap()
            }.getOrNull()
            AppEntry(p, ri.loadLabel(pm).toString(), banner, icon, launch, category(ri.activityInfo.applicationInfo))
                .also { cache[p] = Cached(updated, locale, it) }
        }.sortedBy { it.label.lowercase() }
        // Forget uninstalled apps.
        cache.keys.retainAll(byPkg.keys)
        val birdy = result.firstOrNull { it.pkg == LauncherState.BIRDY_PKG } ?: return@synchronized result
        val stock = result.firstOrNull { it.pkg == LauncherState.STOCK_YT_PKG }
        val youtube = birdy.copy(label = "YouTube", icon = stock?.icon ?: birdy.icon, banner = stock?.banner ?: birdy.banner)
        (result.filterNot { it.pkg == LauncherState.STOCK_YT_PKG || it.pkg == LauncherState.BIRDY_PKG } + youtube)
            .sortedBy { it.label.lowercase() }
    }
}
