package dev.veil.launcher.data

import android.content.Context
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.util.Log
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.CopyOnWriteArrayList

/** Where a locally recorded item came from. */
object Sources {
    const val YOUTUBE = "youtube"
    const val NETFLIX = "netflix"
    const val UNITV = "unitv"

    fun title(s: String): String = when (s) {
        YOUTUBE -> "YouTube"
        NETFLIX -> "Netflix"
        UNITV -> "UniTV"
        else -> ""
    }

    /** Two-letter badge shown on the pill when there is no artwork. */
    fun badge(s: String): String = when (s) {
        YOUTUBE -> "YT"
        NETFLIX -> "N"
        UNITV -> "UTV"
        else -> ""
    }
}

/**
 * One thing watched on this TV, as kept by [LocalStore]. [WatchItem] is the view the rest of Veil
 * renders; this is the record on disk.
 */
data class LocalItem(
    val source: String,
    val id: String,
    val title: String,
    /** Movie / video / live channel (true) or a series/anime (false). */
    val isMovie: Boolean = true,
    val season: Int = 0,
    val episode: Int = 0,
    val episodeTitle: String? = null,
    val progress: Float = 0f,
    val runtimeMin: Int? = null,
    /** Line on the Continue Watching pill ("Canal ao vivo · 45 min", channel name…). */
    val line: String? = null,
    /** Second line on the hero. */
    val heroLine: String? = null,
    val deepLink: String? = null,
    val thumb: String? = null,
    val backdrop: String? = null,
    val logo: String? = null,
    val poster: String? = null,
    val tmdb: Int? = null,
    val imdb: String? = null,
    /** "Filme", "Série", "Anime", "Canal" or "Vídeo". */
    val category: String? = null,
    val sortTime: Long = 0L,
    /** YouTube channel / UniTV live channel name. */
    val channel: String? = null,
    val videoId: String? = null,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    /** Accumulated watch time, for live channels. */
    val watchMs: Long = 0L,
    val updatedAt: Long = 0L,
) {
    val key: String get() = "$source:$id"

    fun toWatchItem(): WatchItem = WatchItem(
        isMovie = isMovie,
        title = title,
        traktId = null,
        imdb = imdb,
        tmdb = tmdb,
        serviceId = id,
        season = season,
        episode = episode,
        episodeTitle = episodeTitle,
        progress = progress,
        runtime = runtimeMin,
        sortTime = sortTime,
        backdrop = backdrop,
        thumb = thumb,
        logo = logo,
        poster = poster,
        source = source,
        deepLink = deepLink,
        customLine = line,
        customHeroLine = heroLine ?: line,
        category = category,
    )

    fun toJson(): JSONObject = JSONObject().apply {
        put("source", source); put("id", id); put("title", title); put("isMovie", isMovie)
        if (season != 0) put("season", season)
        if (episode != 0) put("episode", episode)
        episodeTitle?.let { put("episodeTitle", it) }
        if (progress != 0f) put("progress", progress.toDouble())
        runtimeMin?.let { put("runtimeMin", it) }
        line?.let { put("line", it) }
        heroLine?.let { put("heroLine", it) }
        deepLink?.let { put("deepLink", it) }
        thumb?.let { put("thumb", it) }
        backdrop?.let { put("backdrop", it) }
        logo?.let { put("logo", it) }
        poster?.let { put("poster", it) }
        tmdb?.let { put("tmdb", it) }
        imdb?.let { put("imdb", it) }
        category?.let { put("category", it) }
        put("sortTime", sortTime)
        channel?.let { put("channel", it) }
        videoId?.let { put("videoId", it) }
        if (positionMs != 0L) put("positionMs", positionMs)
        if (durationMs != 0L) put("durationMs", durationMs)
        if (watchMs != 0L) put("watchMs", watchMs)
        if (updatedAt != 0L) put("updatedAt", updatedAt)
    }

    companion object {
        fun fromJson(o: JSONObject): LocalItem? {
            val source = o.str("source") ?: return null
            val id = o.str("id") ?: return null
            val title = o.str("title") ?: return null
            return LocalItem(
                source = source, id = id, title = title,
                isMovie = o.optBoolean("isMovie", true),
                season = o.optInt("season", 0), episode = o.optInt("episode", 0),
                episodeTitle = o.str("episodeTitle"),
                progress = o.optDouble("progress", 0.0).toFloat().coerceIn(0f, 1f),
                runtimeMin = if (o.has("runtimeMin")) o.optInt("runtimeMin") else null,
                line = o.str("line"), heroLine = o.str("heroLine"), deepLink = o.str("deepLink"),
                thumb = o.str("thumb"), backdrop = o.str("backdrop"), logo = o.str("logo"), poster = o.str("poster"),
                tmdb = if (o.has("tmdb")) o.optInt("tmdb") else null,
                imdb = o.str("imdb"), category = o.str("category"),
                sortTime = o.optLong("sortTime", 0L),
                channel = o.str("channel"), videoId = o.str("videoId"),
                positionMs = o.optLong("positionMs", 0L), durationMs = o.optLong("durationMs", 0L),
                watchMs = o.optLong("watchMs", 0L), updatedAt = o.optLong("updatedAt", 0L),
            )
        }
    }
}

/**
 * Merges a fresh copy of an item into the one already stored, keeping what was already learned
 * (artwork, ids, watch time). Pure, so it can be unit tested without Android.
 */
internal fun mergeLocalItems(old: LocalItem, new: LocalItem, keepProgress: Boolean = false): LocalItem = new.copy(
    progress = if (keepProgress) old.progress else new.progress,
    season = if (new.season != 0) new.season else old.season,
    episode = if (new.episode != 0) new.episode else old.episode,
    episodeTitle = new.episodeTitle ?: old.episodeTitle,
    runtimeMin = new.runtimeMin ?: old.runtimeMin,
    line = new.line ?: old.line,
    heroLine = new.heroLine ?: old.heroLine,
    deepLink = new.deepLink ?: old.deepLink,
    thumb = new.thumb ?: old.thumb,
    backdrop = new.backdrop ?: old.backdrop,
    logo = new.logo ?: old.logo,
    poster = new.poster ?: old.poster,
    tmdb = new.tmdb ?: old.tmdb,
    imdb = new.imdb ?: old.imdb,
    category = new.category ?: old.category,
    channel = new.channel ?: old.channel,
    videoId = new.videoId ?: old.videoId,
    durationMs = if (new.durationMs != 0L) new.durationMs else old.durationMs,
    watchMs = maxOf(new.watchMs, old.watchMs),
    sortTime = maxOf(new.sortTime, old.sortTime),
    updatedAt = maxOf(new.updatedAt, old.updatedAt),
)

/**
 * Merges a UniTV history scrape into the history already stored (live channels are kept apart and
 * are never part of this merge). Unchanged entries keep their original [LocalItem.sortTime] and
 * [LocalItem.updatedAt]. New entries and entries whose episode/position/title changed get
 * `sortTime = now - index` (index in [scraped]) and `updatedAt = now`, so they move up as recently
 * watched. When [complete], entries no longer present in [scraped] are dropped. Insertion order is
 * preserved so the resulting order is stable. Pure, so the merge rules can be unit tested without
 * Android.
 */
internal fun mergeUniTvHistory(
    previous: List<LocalItem>,
    scraped: List<LocalItem>,
    complete: Boolean,
    now: Long,
): List<LocalItem> {
    val history = LinkedHashMap<String, LocalItem>()
    previous.forEach { if (it.source == Sources.UNITV && it.category != "Canal") history[it.id] = it }
    if (complete) {
        val seen = scraped.mapTo(HashSet()) { it.id }
        history.keys.retainAll(seen)
    }
    scraped.forEachIndexed { index, item ->
        val old = history[item.id]
        if (old == null) {
            history[item.id] = item.copy(
                source = Sources.UNITV,
                sortTime = now - index,
                updatedAt = now,
            )
            return@forEachIndexed
        }
        if (item.episode == old.episode && item.positionMs == old.positionMs && item.title == old.title) {
            return@forEachIndexed
        }
        val merged = mergeLocalItems(old, item.copy(category = old.category ?: item.category))
        val runtime = merged.runtimeMin
        val progress = if (merged.isMovie && runtime != null && runtime > 0) {
            (merged.positionMs / (runtime * 60_000.0)).toFloat().coerceIn(0f, 0.97f)
        } else 0f
        val next = LocalWatch.historyLine(merged.copy(progress = progress))
        history[item.id] = next.copy(
            source = Sources.UNITV,
            sortTime = now - index,
            updatedAt = now,
        )
    }
    return history.values.toList()
}

/**
 * Keeps [list]'s entries for [source] bounded: the newest [max] entries stay. UniTV live channels
 * (`category == "Canal"`) are never dropped, so their accumulated [LocalItem.watchMs] is kept;
 * only the UniTV history is trimmed. Pure, so it can be unit tested without Android.
 */
internal fun trimItems(list: MutableList<LocalItem>, source: String, max: Int) {
    if (source == Sources.UNITV) {
        val history = list.filter { it.source == source && it.category != "Canal" }
        if (history.size <= max) return
        val keep = history.sortedByDescending { it.sortTime }.take(max).map { it.key }.toSet()
        list.removeAll { it.source == source && it.category != "Canal" && it.key !in keep }
        return
    }
    val mine = list.filter { it.source == source }
    if (mine.size <= max) return
    val keep = mine.sortedByDescending { it.sortTime }.take(max).map { it.key }.toSet()
    list.removeAll { it.source == source && it.key !in keep }
}

/**
 * On-device storage for the local Continue Watching row. Thread-safe; every change bumps [version]
 * and calls the [listeners] so the launcher (and anything else showing the row) can refresh.
 */
object LocalStore {
    private const val TAG = "VeilLocal"
    private const val PREFS = "veil_local"
    private const val KEY = "items"

    private val lock = Any()
    private lateinit var prefs: SharedPreferences
    private val list = ArrayList<LocalItem>()
    private val listeners = CopyOnWriteArrayList<() -> Unit>()

    /** Bumped on every change (Compose state for anything reading it). */
    @Volatile var version: Int = 0
        private set

    fun init(context: Context) {
        if (::prefs.isInitialized) return
        prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        synchronized(lock) {
            runCatching {
                val arr = JSONArray(prefs.getString(KEY, "[]") ?: "[]")
                list.clear()
                for (i in 0 until arr.length()) LocalItem.fromJson(arr.getJSONObject(i))?.let { list.add(it) }
            }.onFailure { Log.w(TAG, "couldn't read local items", it) }
        }
    }

    /** Called after any change, on the thread that made it. */
    fun addListener(l: () -> Unit) { listeners.add(l) }
    fun removeListener(l: () -> Unit) { listeners.remove(l) }

    /** All items, newest first. */
    fun items(): List<LocalItem> = synchronized(lock) { list.sortedByDescending { it.sortTime } }

    fun find(source: String, id: String): LocalItem? = synchronized(lock) { list.firstOrNull { it.source == source && it.id == id } }

    /** Inserts or updates [item]. Fields already learned about an existing entry (artwork, TMDB ids, watch time) are kept when the new copy doesn't carry them. */
    fun upsert(item: LocalItem) {
        synchronized(lock) {
            val i = list.indexOfFirst { it.source == item.source && it.id == item.id }
            val merged = if (i >= 0) mergeLocalItems(list[i], item, keepProgress = item.progress == 0f) else item
            if (i >= 0) list[i] = merged else list.add(merged)
            trim(item.source)
            saveLocked()
        }
        notifyChanged()
    }

    fun saveUniTvHistory(items: List<LocalItem>, complete: Boolean) {
        val now = System.currentTimeMillis()
        synchronized(lock) {
            val previous = list.filter { it.source == Sources.UNITV && it.category != "Canal" }
            val history = mergeUniTvHistory(previous, items, complete, now)
            if (history == previous) return
            list.removeAll { it.source == Sources.UNITV && it.category != "Canal" }
            list.addAll(history)
            trim(Sources.UNITV)
            saveLocked()
        }
        notifyChanged()
    }

    /** Replaces the previous profile import in one write, preserving artwork for the same titles. */
    fun replaceNetflixHistory(items: List<LocalItem>) {
        synchronized(lock) {
            val previous = list.filter { it.source == Sources.NETFLIX }.associateBy { it.id }
            val refreshed = items.map { item ->
                val old = previous[item.id] ?: return@map item
                LocalWatch.netflixLine(item.copy(
                    tmdb = old.tmdb, imdb = old.imdb, category = old.category,
                    isMovie = old.isMovie, runtimeMin = old.runtimeMin,
                    thumb = old.thumb, backdrop = old.backdrop, logo = old.logo, poster = old.poster,
                ))
            }
            if (refreshed == previous.values.toList()) return
            list.removeAll { it.source == Sources.NETFLIX }
            list.addAll(refreshed)
            saveLocked()
        }
        notifyChanged()
    }

    /** Changes an existing entry; [change] gets the current copy and returns the new one, or null to leave it. */
    fun update(source: String, id: String, change: (LocalItem) -> LocalItem?) {
        var changed = false
        synchronized(lock) {
            val i = list.indexOfFirst { it.source == source && it.id == id }
            if (i < 0) return
            val next = change(list[i]) ?: return
            val merged = mergeLocalItems(list[i], next)
            if (merged == list[i]) return
            list[i] = merged
            saveLocked()
            changed = true
        }
        if (changed) notifyChanged()
    }

    /** Inserts if missing, else hands the existing copy to [change] and stores the result. One atomic step. */
    fun upsertOrUpdate(source: String, id: String, fresh: LocalItem, change: (LocalItem) -> LocalItem) {
        synchronized(lock) {
            val i = list.indexOfFirst { it.source == source && it.id == id }
            val next = if (i >= 0) mergeLocalItems(list[i], change(list[i])) else fresh
            if (i >= 0) list[i] = next else list.add(next)
            trim(source)
            saveLocked()
        }
        notifyChanged()
    }

    fun removeByKey(key: String): Boolean {
        var removed = false
        synchronized(lock) {
            removed = list.removeAll { it.key == key }
            if (removed) saveLocked()
        }
        if (removed) notifyChanged()
        return removed
    }

    /** Keeps each source's list bounded: the newest [max] entries of that source stay (UniTV channels always stay). */
    private fun trim(source: String, max: Int = when (source) {
        Sources.UNITV -> 90
        Sources.NETFLIX -> 80
        else -> 80
    }) = trimItems(list, source, max)

    private fun saveLocked() {
        if (!::prefs.isInitialized) return
        val arr = JSONArray()
        list.forEach { runCatching { arr.put(it.toJson()) } }
        prefs.edit().putString(KEY, arr.toString()).apply()
        version++
        Log.i(TAG, "saved ${list.size} items (v$version)")
    }

    private fun notifyChanged() {
        for (l in listeners) runCatching { l() }
    }

    // ---- Artwork helpers ----

    /** Saves a bitmap (e.g. a YouTube thumbnail from the media session) into the app's files dir and returns its URI. */
    fun saveArt(context: Context, name: String, bmp: Bitmap): String? = runCatching {
        val dir = File(context.filesDir, "local_art").apply { mkdirs() }
        val f = File(dir, name)
        FileOutputStream(f).use { out -> bmp.compress(Bitmap.CompressFormat.JPEG, 88, out) }
        android.net.Uri.fromFile(f).toString()
    }.onFailure { Log.w(TAG, "couldn't save art $name", it) }.getOrNull()

    // ---- Line formatting (pt-BR, like the apps the content comes from) ----

    fun fmtDuration(ms: Long): String {
        val min = (ms / 60_000L).coerceAtLeast(0)
        return when {
            min >= 60 -> "${min / 60} h ${min % 60} min"
            min >= 1 -> "$min min"
            else -> "${(ms / 1000L).coerceAtLeast(0)} s"
        }
    }

    /** 4525 -> "1:15:25"; 151 -> "2:31". */
    fun fmtClock(ms: Long): String {
        val total = (ms / 1000L).coerceAtLeast(0)
        val h = total / 3600; val m = (total % 3600) / 60; val s = total % 60
        return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
    }
}
