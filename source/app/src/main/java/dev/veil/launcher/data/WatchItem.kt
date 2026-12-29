package dev.veil.launcher.data

data class WatchItem(
    val isMovie: Boolean,
    val title: String,
    val traktId: Int?,
    val imdb: String?,
    val tmdb: Int?,
    val tvdb: Int? = null,
    /** The connected service's own id for the show/movie (Simkl's number, MDBList's code), for its writes. */
    val serviceId: String? = null,
    val season: Int = 0,
    val episode: Int = 0,
    val episodeTitle: String? = null,
    /** 0f..1f, 0 when not started (up next). */
    val progress: Float = 0f,
    /** Runtime in minutes, when Trakt knows it. */
    val runtime: Int? = null,
    val upNext: Boolean = false,
    /** The up-next episode aired after you last watched this show (within the last two weeks). */
    val isNew: Boolean = false,
    /** The service's id for the paused-progress entry (from /sync/playback), if any. */
    val playbackId: Long? = null,
    val sortTime: Long = 0L,
    /** Full-resolution backdrop for the hero (TMDB "original", decoded at screen size). */
    val backdrop: String? = null,
    /** Smaller backdrop for pill thumbnails. */
    val thumb: String? = null,
    val logo: String? = null,
    val poster: String? = null,
    // ---- Local sources (Netflix, YouTube, UniTV): empty for tracker items (Trakt, Simkl…) ----
    /** "youtube", "netflix" or "unitv"; empty for tracker items. */
    val source: String = "",
    /** Where OK opens this item in its own app (YouTube watch URL, Netflix title…), when known. */
    val deepLink: String? = null,
    /** Replaces the pill's line for local items ("Canal ao vivo · 45 min", the YouTube channel…). */
    val customLine: String? = null,
    /** Replaces the hero's second line for local items. */
    val customHeroLine: String? = null,
    /** "Filme", "Série", "Anime", "Canal", "Vídeo". */
    val category: String? = null,
) {
    val key: String get() = when {
        source.isNotEmpty() -> "$source:${serviceId ?: "$isMovie:$title"}"
        isMovie -> "m:${imdb ?: tmdb ?: title}"
        else -> "s:${traktId ?: serviceId ?: tmdb ?: title}"
    }

    /** True for an item that came from this TV (Netflix, YouTube, UniTV) instead of a tracker. */
    val isLocal: Boolean get() = source.isNotEmpty()

    /** "YouTube", "Netflix", "UniTV", or "" for tracker items. */
    val sourceTitle: String get() = Sources.title(source)

    /** "S7 E13 · Funeral (1)" or "Filme". */
    val episodeLine: String
        get() = if (isMovie) "Filme" else buildString {
            append("T$season E$episode")
            episodeTitle?.let { append(" · ").append(it) }
        }

    /** Line under the title on a Continue Watching pill: the local line when there is one. */
    val pillLine: String
        get() = customLine ?: if (isMovie && progress > 0f) remainingLine else episodeLine

    /** Hero line: "Season 7 · Episode 13 — Funeral (1)". */
    val heroLine: String
        get() = customHeroLine ?: customLine ?: if (isMovie) "Filme" else buildString {
            append("Temporada $season · Episódio $episode")
            episodeTitle?.let { append(" — ").append(it) }
        }

    /** Minutes still to watch (whole episode for up-next), or null if the runtime is unknown. */
    val minutesLeft: Int?
        get() = runtime?.takeIf { it > 0 }?.let { (it * (1f - progress)).toInt().coerceAtLeast(1) }

    /** "18 min restantes", "1 h 12 min restantes", or "42% assistido" when the runtime is unknown. */
    val remainingLine: String
        get() {
            val rt = runtime
            if (rt == null || rt <= 0) return "${(progress * 100).toInt()}% assistido"
            val left = (rt * (1f - progress)).toInt().coerceAtLeast(1)
            return if (left >= 60) "${left / 60} h ${left % 60} min restantes" else "$left min restantes"
        }
}
