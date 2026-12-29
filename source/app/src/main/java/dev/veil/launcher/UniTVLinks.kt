package dev.veil.launcher

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.tv.TvContract.WatchNextPrograms
import dev.veil.launcher.data.WatchItem

/** Only use links published by UniTV or already stored for one of its titles. */
internal object UniTVLinks {
    private const val PACKAGE = LauncherState.UNITV_PKG
    private const val OWNER = "package_name"
    private const val TITLE = "title"
    private const val SEASON = "season_display_number"
    private const val EPISODE = "episode_display_number"
    private const val LINK = "intent_uri"

    fun find(context: Context, item: WatchItem): Intent? {
        item.deepLink?.let { resolve(context, it) }?.let { return it }
        // Some Android TV providers restrict cross-app reads. Respect their access rules.
        return runCatching {
            context.contentResolver.query(
                WatchNextPrograms.CONTENT_URI,
                arrayOf(OWNER, TITLE, SEASON, EPISODE, LINK),
                null,
                null,
                null,
            )?.use { rows ->
                var match: String? = null
                while (rows.moveToNext()) {
                    if (rows.getString(0) != PACKAGE) continue
                    if (!matchesUniTvProgram(item, rows.getString(1), rows.getString(2), rows.getString(3))) continue
                    val link = rows.getString(4)?.takeIf { it.isNotBlank() } ?: continue
                    if (match != null && match != link) return@use null
                    match = link
                }
                match?.let { resolve(context, it) }
            }
        }.getOrNull()
    }

    private fun resolve(context: Context, link: String): Intent? = runCatching {
        val intent = Intent.parseUri(link, Intent.URI_INTENT_SCHEME)
        if (intent.action != Intent.ACTION_VIEW && intent.action != Intent.ACTION_MAIN) return null
        if (intent.selector != null || (intent.`package` != null && intent.`package` != PACKAGE) ||
            (intent.component != null && intent.component?.packageName != PACKAGE)
        ) return null
        if (intent.data?.scheme?.lowercase() in setOf("file", "content", "javascript", "data")) return null
        if (intent.data == null && intent.extras?.isEmpty != false) return null
        intent.setPackage(PACKAGE)
        intent.flags = Intent.FLAG_ACTIVITY_NEW_TASK
        val activity = context.packageManager.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo
        intent.takeIf { activity?.packageName == PACKAGE && activity.exported }
    }.getOrNull()
}

internal fun matchesUniTvProgram(item: WatchItem, title: String?, season: String?, episode: String?): Boolean {
    val expected = keyOf(item.title)
    if (expected.isEmpty() || expected != keyOf(title.orEmpty())) return false
    if (item.isMovie) return season.isNullOrBlank() && episode.isNullOrBlank()
    return item.season > 0 && item.episode > 0 &&
        season?.trim()?.toIntOrNull() == item.season && episode?.trim()?.toIntOrNull() == item.episode
}
