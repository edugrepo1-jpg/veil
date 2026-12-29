package dev.veil.launcher.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * "This TV": Continue Watching built from what was watched on this device (YouTube, Netflix, UniTV),
 * kept by [LocalStore]. Always connected, no sign-in. Only titles leave the TV: to TMDB for artwork
 * and categories, and [YouTubeWatcher] sends the YouTube video title to YouTube once to resolve its
 * video id. The README documents what is kept on the TV and what is sent.
 */
class LocalTracker(context: Context) : Tracker {
    private val app = context.applicationContext
    override val service = Service.LOCAL
    override val hasKeys = true
    override val isConnected = true

    override fun requestDeviceCode(): DeviceCode = throw UnsupportedOperationException("This TV needs no sign-in")
    override fun pollDeviceToken(dc: DeviceCode) = Poll.AUTHORIZED
    override fun disconnect() = Unit

    override suspend fun continueWatching(force: Boolean): List<WatchItem> = withContext(Dispatchers.IO) {
        LocalWatch.pick()
    }

    override suspend fun watchedFilms(): Set<Int> = emptySet()

    /** "Mark as watched" on a local item just takes it off the row (it can come back when watched again). */
    override fun markWatched(item: WatchItem): Boolean = LocalStore.removeByKey(item.key)
    override fun removeFromProgress(item: WatchItem): Boolean = LocalStore.removeByKey(item.key)
}

/**
 * Classifies a local item as a series/anime (true) or a movie (false). Pure, no Android:
 * an explicit category wins ("Filme" → movie; "Série"/"Anime" → series); otherwise `isMovie` decides
 * and, for UniTV, a positive season also marks a series.
 */
internal fun isSeriesItem(item: LocalItem): Boolean = when (item.category) {
    "Filme" -> false
    "Série", "Anime" -> true
    else -> (item.source == Sources.UNITV && item.season > 0) || !item.isMovie
}

/**
 * The local Continue Watching row from [all] items. Pure, no Android:
 *  - YouTube: up to 3 newest videos.
 *  - Netflix and UniTV (never `category == "Canal"`): the latest movie watched + the latest series
 *    watched of that source; when only one kind exists there, the 2 newest of that kind.
 *  - final order: `sortTime` descending.
 * UniTV live channels no longer appear here (they live on the "Ao vivo" screen).
 */
internal fun pickContinueWatching(all: List<LocalItem>): List<LocalItem> {
    val sorted = all.sortedByDescending { it.sortTime }
    val picked = LinkedHashMap<String, LocalItem>()
    fun add(items: List<LocalItem>) { items.forEach { picked.putIfAbsent(it.key, it) } }
    add(sorted.filter { it.source == Sources.YOUTUBE }.take(3))
    for (source in listOf(Sources.NETFLIX, Sources.UNITV)) {
        val mine = sorted.filter { it.source == source && it.category != "Canal" }
        val movies = mine.filter { !isSeriesItem(it) }
        val series = mine.filter { isSeriesItem(it) }
        add(
            when {
                movies.isNotEmpty() && series.isNotEmpty() -> listOf(movies.first(), series.first())
                movies.isNotEmpty() -> movies.take(2)
                else -> series.take(2)
            },
        )
    }
    return picked.values.sortedByDescending { it.sortTime }
}

/** Picks the row from [LocalStore] and fills in artwork/category for titles that don't have it yet. */
object LocalWatch {
    /** The local Continue Watching row: see [pickContinueWatching] for the selection rules. */
    fun pick(): List<WatchItem> = pickContinueWatching(LocalStore.items()).map { it.toWatchItem() }

    /** Keys already looked up (hit or miss) this run, so a title TMDB doesn't know isn't asked again and again. */
    private val attempted = java.util.Collections.synchronizedSet(HashSet<String>())
    @Volatile private var enriching = false
    @Volatile private var lastEnrich = 0L

    /**
     * Resolves TMDB art/category for a few titles that don't have it yet, on a background thread. Bounded
     * and throttled; each result lands in [LocalStore], which refreshes the row by itself.
     */
    fun enrichSoon() {
        if (enriching || !Tmdb.shared.enabled) return
        val now = System.currentTimeMillis()
        if (now - lastEnrich < 15_000) return
        val pending = LocalStore.items().any {
            it.source != Sources.YOUTUBE && it.category != "Canal" && it.tmdb == null && it.title.isNotBlank() && "${it.source}|${it.id}" !in attempted
        }
        if (!pending) return
        enriching = true; lastEnrich = now
        Thread({
            try {
                enrichSome(4)
            } catch (_: Exception) {
            } finally {
                enriching = false
            }
        }, "veil-local-enrich").apply { isDaemon = true }.start()
    }

    /** Resolves TMDB art/category for a few titles that don't have it yet (blocking; call off the main thread). */
    fun enrichSome(limit: Int = 2) {
        if (!Tmdb.shared.enabled) return
        val todo = LocalStore.items()
            .filter { it.source != Sources.YOUTUBE && it.category != "Canal" && it.tmdb == null && it.title.isNotBlank() && "${it.source}|${it.id}" !in attempted }
            .take(limit)
        for (it in todo) {
            attempted.add("${it.source}|${it.id}")
            if (it.source == Sources.NETFLIX) enrichNetflix(it) else enrichUnitv(it)
        }
    }

    /** TMDB match for a UniTV history entry: art, category (Filme/Série/Anime), runtime and IMDb id. */
    fun enrichUnitv(item: LocalItem): LocalItem? {
        val series = item.season > 0
        val m = Tmdb.shared.lookup(item.title, series) ?: return null
        var out: LocalItem? = null
        LocalStore.update(item.source, item.id) { cur ->
            if (cur.tmdb != null) return@update null
            val category = when {
                series -> if (!m.isMovie && m.category == "Anime") "Anime" else (cur.category ?: "Série")
                else -> if (m.isMovie) "Filme" else (cur.category ?: "Filme")
            }
            var n = cur.copy(
                tmdb = m.id, imdb = m.imdb ?: cur.imdb,
                backdrop = m.art.backdrop ?: cur.backdrop, thumb = m.art.thumb ?: cur.thumb,
                logo = m.art.logo ?: cur.logo, poster = m.art.poster ?: cur.poster,
                runtimeMin = if (series) cur.runtimeMin else (m.runtime ?: cur.runtimeMin),
                category = category,
            )
            val rt = n.runtimeMin
            if (!series && rt != null && rt > 0 && n.positionMs > 0) {
                n = n.copy(progress = (n.positionMs / (rt * 60_000.0)).toFloat().coerceIn(0f, 0.97f))
            }
            n = historyLine(n)
            out = n
            n
        }
        return out
    }

    /**
     * TMDB match for a Netflix viewing-activity title. Tries the type hinted by the CSV first, then the
     * other as a fallback for artwork/ids. A fallback match of the opposite type never reclassifies the
     * item: the CSV's film/series type (`isMovie`/`category`, and its runtime/season) is kept, so the
     * item cannot jump between the movie and series slots of Continue Watching.
     */
    fun enrichNetflix(item: LocalItem): LocalItem? {
        val csvSeries = !item.isMovie || item.season > 0
        val sameType = Tmdb.shared.lookup(item.title, csvSeries)
        val otherType = if (sameType == null) Tmdb.shared.lookup(item.title, !csvSeries) else null
        val m = sameType ?: otherType ?: return null
        // A match of the opposite type must not reclassify the CSV item (even if lookup() returned it as
        // the "sameType" candidate): only overwrite type/category/runtime when the match agrees with the CSV.
        val oppositeType = m.isMovie == csvSeries
        LocalStore.update(item.source, item.id) { cur ->
            if (cur.tmdb != null) return@update null
            var n = if (oppositeType) {
                cur.copy(
                    tmdb = m.id, imdb = m.imdb ?: cur.imdb,
                    backdrop = m.art.backdrop ?: cur.backdrop, thumb = m.art.thumb ?: cur.thumb,
                    logo = m.art.logo ?: cur.logo, poster = m.art.poster ?: cur.poster,
                )
            } else {
                cur.copy(
                    tmdb = m.id, imdb = m.imdb ?: cur.imdb, isMovie = m.isMovie,
                    category = m.category, runtimeMin = m.runtime ?: cur.runtimeMin,
                    backdrop = m.art.backdrop ?: cur.backdrop, thumb = m.art.thumb ?: cur.thumb,
                    logo = m.art.logo ?: cur.logo, poster = m.art.poster ?: cur.poster,
                )
            }
            n = netflixLine(n)
            n
        }
        return LocalStore.find(item.source, item.id)
    }

    /** Pill/hero lines and category for a UniTV history entry (series/anime or movie). */
    fun historyLine(item: LocalItem): LocalItem {
        val cat = item.category ?: if (item.season > 0) "Série" else "Filme"
        val line: String
        val hero: String
        if (item.season > 0) {
            val ep = item.episode
            line = if (ep > 0) "$cat · Temp. ${item.season} · Ep. $ep" else "$cat · Temp. ${item.season}"
            hero = "UniTV · $cat · Temporada ${item.season}" + (if (ep > 0) " · Assistiu até o episódio $ep" else "")
        } else {
            val pos = item.positionMs
            line = if (pos > 0) "$cat · ${LocalStore.fmtDuration(pos)} assistidos" else cat
            hero = "UniTV · $cat" + (if (pos > 0) {
                " · Assistiu até ${LocalStore.fmtDuration(pos)}" + (item.runtimeMin?.let { " de $it min" } ?: "")
            } else "")
        }
        return item.copy(category = cat, line = line, heroLine = hero)
    }

    /** Pill/hero lines for a UniTV live channel (accumulated watch time). */
    fun channelLine(item: LocalItem): LocalItem {
        val t = LocalStore.fmtDuration(item.watchMs)
        return item.copy(
            category = "Canal", isMovie = true, progress = 0f,
            line = "Canal ao vivo · $t", heroLine = "UniTV · Canal ao vivo · $t assistidos",
        )
    }

    /** Pill/hero lines for a Netflix viewing-activity entry. */
    fun netflixLine(item: LocalItem): LocalItem {
        val cat = item.category ?: "Netflix"
        val ep = if (!item.isMovie && item.season > 0) " · T${item.season}" + (if (item.episode > 0) " E${item.episode}" else "") else ""
        val details = item.episodeTitle?.takeIf { it.isNotBlank() }?.let { " · $it" }.orEmpty()
        val line = "$cat$ep" + if (ep.isBlank()) details else ""
        val hero = if (cat == "Netflix") "Netflix$ep$details" else "Netflix · $cat$ep$details"
        return item.copy(line = line, heroLine = hero)
    }
}
