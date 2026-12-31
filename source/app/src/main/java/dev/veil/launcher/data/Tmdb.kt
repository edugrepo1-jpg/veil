package dev.veil.launcher.data

import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap

/** Looks up artwork (backdrop, title logo, poster) from TMDB, cached in memory. */
class Tmdb(private val key: String) {
    data class TitleInfo(
        val year: String?,
        val rating: Double?,
        val overview: String?,
        /** Age rating for Brazil (e.g. "10", "12", "14", "16", "18", "L"), else US; null when TMDB has none. */
        val certification: String? = null,
        /** Genre names as TMDB returns them (pt-BR, sometimes English for shows), in TMDB's order. */
        val genres: List<String> = emptyList(),
    ) {
        /** TMDB-style score in percent: 7.9 -> 79, 7.3 -> 73; null when nobody voted yet. */
        val percent: Int? get() = rating?.let { Math.round(it * 10).toInt().coerceIn(0, 100) }
    }

    data class Art(
        val backdrop: String?, val thumb: String?, val logo: String?, val poster: String?,
        val info: TitleInfo? = null,
    )

    private val cache = ConcurrentHashMap<String, Art>()
    val enabled: Boolean get() = key.isNotBlank()

    fun art(isMovie: Boolean, id: Int): Art? {
        if (!enabled) return null
        val type = if (isMovie) "movie" else "tv"
        cache["$type:$id"]?.let { return it }
        val v4 = key.startsWith("eyJ") // v4 read-access token instead of a v3 api key
        val ratings = if (isMovie) "release_dates" else "content_ratings"
        val url = "https://api.themoviedb.org/3/$type/$id" +
            "?append_to_response=images,$ratings&include_image_language=$LOGO_LANGUAGES&language=pt-BR" +
            (if (v4) "" else "&api_key=$key")
        val headers = if (v4) mapOf("Authorization" to "Bearer $key") else emptyMap()
        val (code, text) = runCatching { Http.call("GET", url, headers) }.getOrNull() ?: return null
        if (code != 200) return null
        val j = JSONObject(text)
        val logo = bestLogo(j)
        val art = Art(
            // "original" is typically 3840x2160; Coil decodes it at the hero's size, so it stays sharp when the
            // 1080p UI is scaled up to the 4K panel.
            backdrop = j.str("backdrop_path")?.let { "$IMG/original$it" },
            thumb = j.str("backdrop_path")?.let { "$IMG/w780$it" },
            logo = logo?.let { "$IMG/original$it" }, // small PNGs; sharp on the 4K panel
            poster = j.str("poster_path")?.let { "$IMG/w342$it" },
            info = titleInfo(j, isMovie),
        )
        cache["$type:$id"] = art
        return art
    }

    private val found = ConcurrentHashMap<String, Int>()

    /** TMDB id for an IMDb (or TVDB) id, via TMDB's /find. Cached; null when TMDB doesn't know it. */
    fun find(isMovie: Boolean, imdb: String?, tvdb: Int?): Int? {
        if (!enabled) return null
        val (source, ext) = when {
            imdb != null -> "imdb_id" to imdb
            tvdb != null && !isMovie -> "tvdb_id" to tvdb.toString()
            else -> return null
        }
        val cacheKey = "$isMovie:$source:$ext"
        found[cacheKey]?.let { return it }
        val v4 = key.startsWith("eyJ")
        val url = "https://api.themoviedb.org/3/find/$ext?external_source=$source" + (if (v4) "" else "&api_key=$key")
        val headers = if (v4) mapOf("Authorization" to "Bearer $key") else emptyMap()
        val (code, text) = runCatching { Http.call("GET", url, headers) }.getOrNull() ?: return null
        if (code != 200) return null
        val arr = JSONObject(text).optJSONArray(if (isMovie) "movie_results" else "tv_results") ?: return null
        val id = arr.optJSONObject(0)?.int("id") ?: return null
        found[cacheKey] = id
        return id
    }

    /** A search hit for the phone companion. */
    data class Hit(val id: Int, val isMovie: Boolean, val title: String, val year: String?, val poster: String?, val overview: String)

    private fun get(path: String, query: String = ""): JSONObject? {
        if (!enabled) return null
        val v4 = key.startsWith("eyJ")
        val url = "https://api.themoviedb.org/3/$path?" + query + (if (v4) "" else "&api_key=$key")
        val headers = if (v4) mapOf("Authorization" to "Bearer $key") else emptyMap()
        val (code, text) = runCatching { Http.call("GET", url, headers) }.getOrNull() ?: return null
        return if (code == 200) runCatching { JSONObject(text) }.getOrNull() else null
    }

    /** Movies and shows matching [q], most popular first as TMDB ranks them. Null when TMDB can't be reached. */
    fun search(q: String): List<Hit>? {
        val j = get("search/multi", "language=pt-BR&include_adult=false&query=" + java.net.URLEncoder.encode(q.trim(), "UTF-8")) ?: return null
        val arr = j.optJSONArray("results") ?: return emptyList()
        return (0 until arr.length()).mapNotNull { i ->
            val o = arr.getJSONObject(i)
            val movie = when (o.str("media_type")) { "movie" -> true; "tv" -> false; else -> return@mapNotNull null }
            Hit(
                id = o.int("id") ?: return@mapNotNull null,
                isMovie = movie,
                title = (if (movie) o.str("title") else o.str("name")) ?: return@mapNotNull null,
                year = (if (movie) o.str("release_date") else o.str("first_air_date"))?.take(4)?.takeIf { it.length == 4 },
                poster = o.str("poster_path")?.let { "$IMG/w342$it" },
                overview = o.str("overview").orEmpty(),
            )
        }.take(30)
    }

    /** One page (20) of films for a search on /discover, as TMDB sends them. Null when TMDB can't be reached. */
    fun discover(query: String, page: Int): org.json.JSONArray? = get("discover/movie", "include_adult=false&$query&page=$page")?.optJSONArray("results")

    /** A film with its title logos and outside ids, in one request. */
    fun movie(id: Int): JSONObject? =
        get("movie/$id", "append_to_response=images,external_ids&include_image_language=$LOGO_LANGUAGES")

    /** A movie's or show's title (for "Opened … on the TV"). */
    fun title(isMovie: Boolean, id: Int): String? =
        get((if (isMovie) "movie" else "tv") + "/$id")?.let { if (isMovie) it.str("title") else it.str("name") }

    private val imdbIds = ConcurrentHashMap<String, String>()

    /** The IMDb id players need (Nuvio, Stremio), for a TMDB movie or show. Cached. */
    fun imdbId(isMovie: Boolean, id: Int): String? {
        val k = "$isMovie:$id"
        imdbIds[k]?.let { return it }
        val j = get((if (isMovie) "movie" else "tv") + "/$id/external_ids") ?: return null
        val imdb = j.str("imdb_id")?.takeIf { it.startsWith("tt") } ?: return null
        imdbIds[k] = imdb
        return imdb
    }

    // ---- Matching titles seen on Netflix / UniTV to TMDB (art, category, runtime) ----

    /** A TMDB title matched from a name on Netflix or UniTV. */
    data class Match(
        val id: Int, val isMovie: Boolean, val title: String,
        /** "Filme", "Série" or "Anime". */
        val category: String,
        val runtime: Int?, val imdb: String?, val art: Art,
    )

    private val matches = HashMap<String, Match?>()

    /**
     * Best TMDB match for a title seen on Netflix/UniTV. [series] hints that the title is a show (UniTV's
     * "Temp.N"); movies win otherwise. Searches in pt-BR, like the titles the Brazilian apps show. Cached
     * (also misses); null when TMDB isn't set up or nothing matched by name.
     */
    fun lookup(query: String, series: Boolean): Match? {
        val q = query.trim()
        if (!enabled || q.isEmpty()) return null
        val key = (if (series) "tv|" else "mv|") + q.lowercase()
        synchronized(matches) { if (matches.containsKey(key)) return matches[key] }
        val m = runCatching { findMatch(q, series) }.getOrNull()
        synchronized(matches) { matches[key] = m }
        return m
    }

    private fun norm(s: String) = s.lowercase().replace(Regex("[\\p{Punct}]+"), " ").replace(Regex("\\s+"), " ").trim()

    private fun findMatch(q: String, series: Boolean): Match? {
        val want = if (series) "tv" else "movie"
        val seen = HashSet<String>()
        val cands = ArrayList<Triple<String, JSONObject, Double>>()
        fun collect(path: String, query: String) {
            val arr = runCatching {
                get(path, "query=" + java.net.URLEncoder.encode(query, "UTF-8") + "&include_adult=false&language=pt-BR")
            }.getOrNull()?.optJSONArray("results") ?: return
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val t = if (path == "search/multi") o.str("media_type") ?: continue else path.substringAfter('/')
                if (t != "movie" && t != "tv") continue
                val id = o.int("id") ?: continue
                if (!seen.add("$t:$id")) continue
                val name = (if (t == "movie") o.str("title") else o.str("name")) ?: continue
                val s = score(t, name, q, want)
                if (s > 0.0) cands += Triple(t, o, s)
            }
        }
        collect("search/multi", q)
        // Series often carry a subtitle after ':' or ' - ' ("Dragon Ball Super: Beerus"): try the main title too.
        val head = q.substringBefore(':').substringBefore(" - ").trim()
        if (head.length >= 3 && !head.equals(q, ignoreCase = true)) collect("search/$want", head)
        // Nothing of the wanted type at all: ask that type's own search (multi can hide it).
        if (cands.none { it.first == want }) collect("search/$want", q)
        val best = cands.maxByOrNull { it.third } ?: return null
        val type = best.first
        val id = best.second.int("id") ?: return null
        // Same append_to_response as art(), so the cached Art carries certification and genre names too.
        val ratings = if (type == "movie") "release_dates" else "content_ratings"
        val details = get(
            if (type == "movie") "movie/$id" else "tv/$id",
            "append_to_response=images,external_ids,$ratings&include_image_language=$LOGO_LANGUAGES&language=pt-BR",
        ) ?: return null
        val genres = details.optJSONArray("genres")?.let { a -> (0 until a.length()).mapNotNull { a.optJSONObject(it)?.str("name") } }.orEmpty()
        val art = Art(
            backdrop = details.str("backdrop_path")?.let { "$IMG/original$it" },
            thumb = details.str("backdrop_path")?.let { "$IMG/w780$it" },
            logo = bestLogo(details)?.let { "$IMG/original$it" },
            poster = details.str("poster_path")?.let { "$IMG/w342$it" },
            info = titleInfo(details, type == "movie"),
        )
        cache["$type:$id"] = art
        val imdb = details.obj("external_ids")?.str("imdb_id") ?: details.str("imdb_id")
        if (type == "movie") {
            return Match(id, true, details.str("title") ?: q, "Filme", details.int("runtime")?.takeIf { it > 0 }, imdb, art)
        }
        val japanese = details.str("original_language") == "ja" ||
            (details.optJSONArray("origin_country")?.let { a -> (0 until a.length()).any { a.optString(it) == "JP" } } ?: false)
        val animation = genres.any { it.equals("Animation", true) || it.equals("Anime", true) || it.equals("Animação", true) }
        return Match(id, false, details.str("name") ?: q, if (animation && japanese) "Anime" else "Série", null, imdb, art)
    }

    private fun titleInfo(json: JSONObject, isMovie: Boolean) = TitleInfo(
        year = json.str(if (isMovie) "release_date" else "first_air_date")?.take(4)?.takeIf { it.toIntOrNull() != null },
        rating = json.optDouble("vote_average").takeIf { it in 0.1..10.0 },
        overview = json.str("overview"),
        certification = certificationOf(json, isMovie),
        genres = genresOf(json),
    )

    private fun genresOf(json: JSONObject): List<String> {
        val arr = json.optJSONArray("genres") ?: return emptyList()
        val out = ArrayList<String>(arr.length())
        for (i in 0 until arr.length()) {
            arr.optJSONObject(i)?.str("name")?.trim()?.takeIf { it.isNotEmpty() }?.let { out += it }
        }
        return out
    }

    /** BR age rating, else US; shows read `content_ratings`, films `release_dates`. Null when TMDB has none. */
    private fun certificationOf(json: JSONObject, isMovie: Boolean): String? =
        if (isMovie) movieCertification(json.obj("release_dates")?.optJSONArray("results"))
        else tvCertification(json.obj("content_ratings")?.optJSONArray("results"))

    private fun tvCertification(results: org.json.JSONArray?): String? {
        if (results == null) return null
        for (region in listOf("BR", "US")) {
            for (i in 0 until results.length()) {
                val o = results.optJSONObject(i) ?: continue
                if (o.str("iso_3166_1") != region) continue
                val rating = o.str("rating")?.trim()?.takeIf { it.isNotEmpty() } ?: continue
                return rating
            }
        }
        return null
    }

    /**
     * Film age rating: for each region (BR first, else US), entries with a non-blank certification, preferring
     * the release type cinema (3) > limited (2) > premiere (1) > digital (4) > physical (5) > TV (6) > others;
     * TMDB's order wins ties (e.g. Harry Potter has theatrical "L" and "10" -> "L").
     */
    private fun movieCertification(results: org.json.JSONArray?): String? {
        if (results == null) return null
        for (region in listOf("BR", "US")) {
            var best: String? = null
            var bestRank = Int.MAX_VALUE
            for (i in 0 until results.length()) {
                val o = results.optJSONObject(i) ?: continue
                if (o.str("iso_3166_1") != region) continue
                val dates = o.optJSONArray("release_dates") ?: continue
                for (j in 0 until dates.length()) {
                    val d = dates.optJSONObject(j) ?: continue
                    val cert = d.str("certification")?.trim()?.takeIf { it.isNotEmpty() } ?: continue
                    val rank = when (d.int("type")) {
                        3 -> 0; 2 -> 1; 1 -> 2; 4 -> 3; 5 -> 4; 6 -> 5; else -> 6
                    }
                    if (rank < bestRank) { bestRank = rank; best = cert }
                }
            }
            if (best != null) return best
        }
        return null
    }

    private fun score(type: String, name: String, query: String, want: String): Double {
        val n = norm(name); val q = norm(query)
        if (n.isEmpty() || q.isEmpty()) return 0.0
        val title = when {
            n == q -> 100.0
            n.startsWith(q) || q.startsWith(n) -> 70.0
            n.contains(q) || q.contains(n) -> 45.0
            else -> 0.0
        }
        val words = q.split(' ').filter { it.length > 2 }
        val overlap = if (words.isEmpty()) 0.0 else words.count { n.contains(it) } * 40.0 / words.size
        // At least part of the title has to match (a type bonus alone would match anything TMDB ranks first).
        if (title == 0.0 && overlap == 0.0) return 0.0
        return title + overlap + (if (type == want) 10.0 else 0.0)
    }

    companion object {
        private const val LOGO_LANGUAGES = "pt,en,ja,ko,es,fr,it,de,zh,hi,ru,tr,null"

        /** Prefer a published logo in the title's original language and keep readable localized alternatives. */
        fun bestLogo(film: JSONObject): String? {
            val logos = film.obj("images")?.optJSONArray("logos") ?: return null
            val preferred = listOfNotNull(film.str("original_language"), "pt", "en").distinct()
            val candidates = (0 until logos.length()).mapNotNull(logos::optJSONObject).filter {
                it.str("file_path")?.endsWith(".png", ignoreCase = true) == true
            }
            return candidates.minWithOrNull(
                compareBy<JSONObject> {
                    val language = it.str("iso_639_1")
                    val rank = language?.let(preferred::indexOf) ?: -1
                    if (rank >= 0) rank else if (language == null) preferred.size else preferred.size + 1
                }.thenByDescending { it.optDouble("vote_average", 0.0) + it.optInt("vote_count", 0) * 0.01 },
            )?.str("file_path")
        }

        private const val IMG = "https://image.tmdb.org/t/p"
        private var instance: Tmdb? = null
        /** One client per key (its caches are shared); a new one when the key changes on the phone setup page. */
        val shared: Tmdb
            @Synchronized get() = instance?.takeIf { it.key == Config.tmdbKey } ?: Tmdb(Config.tmdbKey).also { instance = it }
    }
}
