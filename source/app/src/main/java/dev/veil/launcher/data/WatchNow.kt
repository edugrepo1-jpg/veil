package dev.veil.launcher.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.ConcurrentHashMap

private const val WATCHNOW_IMG = "https://image.tmdb.org/t/p"
private const val WATCHNOW_TAG = "VeilWatchNow"

/**
 * The new Estante (Google TV style): films and shows from TMDB (pt-BR, region BR) and where to watch them
 * (TMDB Watch Providers). Every store that has the title in Brazil is shown with its logo and is
 * actionable: when its app is installed on this TV, pressing it opens the app ([ProviderAction.OpenApp]);
 * when it is not installed, pressing it opens the app's Play Store page ([ProviderAction.OpenStore], with
 * the web page as fallback), or a Play Store search for the store name ([ProviderAction.OpenStoreSearch])
 * when no Android package is known. Providers whose app is installed still carry the "Você tem" badge in
 * data, but the UI no longer relies on it ("Você tem" is not shown anymore).
 *
 * Caches: catalogue in memory + `watchnow.json` (6 h); watch providers per title in a memory LRU and in
 * `watchnow_providers.json` (72 h, including "not available in BR"; entries older than 7 days pruned; only
 * TMDB data + timestamps are stored, `installed` is always read live from PackageManager); details (logo,
 * genres, providers) in a memory LRU (24 h). Network calls are spaced by ≥ 300 ms; a 429 pauses all requests
 * for 10 minutes. `adb logcat -s VeilWatchNow`.
 */
object WatchNow {
    /** Region and language for everything the Estante asks TMDB. */
    const val REGION = "BR"
    const val LANG = "pt-BR"

    /** Badge for a provider whose app is installed on this TV (data only; the UI no longer shows it). */
    const val BADGE = "Você tem"

    /** Required credit next to any availability info (TMDB Watch Providers are supplied by JustWatch). */
    const val ATTRIBUTION = "Dados via JustWatch · TMDB"

    /** TMDB's required notice. */
    const val TMDB_NOTICE = "Este produto usa a API do TMDB, mas não é endossado ou certificado pelo TMDB."

    /** TMDB genre ids (films and shows) in pt-BR. */
    val GENRES: Map<Int, String> = linkedMapOf(
        28 to "Ação", 12 to "Aventura", 16 to "Animação", 35 to "Comédia", 80 to "Crime", 99 to "Documentário",
        18 to "Drama", 10751 to "Família", 14 to "Fantasia", 36 to "História", 27 to "Terror", 10402 to "Música",
        9648 to "Mistério", 10749 to "Romance", 878 to "Ficção científica", 10770 to "Cinema TV", 53 to "Suspense",
        10752 to "Guerra", 37 to "Faroeste",
        // Show-only genres.
        10759 to "Ação e aventura", 10762 to "Infantil", 10763 to "Notícias", 10764 to "Reality show",
        10765 to "Ficção científica e fantasia", 10766 to "Novela", 10767 to "Talk show", 10768 to "Guerra e política",
    )

    // ---- Models ---------------------------------------------------------------------------------

    /** A film or show card in the Estante, as TMDB lists it. */
    @Immutable
    data class Title(
        val id: Int,
        val isMovie: Boolean,
        val title: String,
        val overview: String = "",
        /** `release_date` (film) or `first_air_date` (show), yyyy-MM-dd. */
        val date: String? = null,
        /** TMDB `vote_average`; null when nobody voted yet. */
        val rating: Double? = null,
        val posterPath: String? = null,
        val backdropPath: String? = null,
        /** Title logo PNG path, from the detail reply's images; null until [detail] is loaded. */
        val logoPath: String? = null,
        val genreIds: List<Int> = emptyList(),
        /** Age rating for Brazil (e.g. "10", "12", "14", "16", "18", "L"), else US; null until [detail] is loaded. */
        val certification: String? = null,
        /** Genre names as TMDB sends them (pt-BR, sometimes English for shows); empty until detail is loaded. */
        val genreNames: List<String> = emptyList(),
    ) {
        val year: String? get() = date?.take(4)?.takeIf { it.length == 4 && it.all { c -> c.isDigit() } }
        /** Numeric score 0..10 (alias of [rating]; 0.0 when nobody voted yet). */
        val score: Double get() = rating ?: 0.0
        /** TMDB-style score in percent: 7.9 -> 79, 7.3 -> 73; null when nobody voted yet. */
        val percent: Int? get() = rating?.let { Math.round(it * 10).toInt().coerceIn(0, 100) }
        /** TMDB media type: "movie" or "tv". */
        val type: String get() = if (isMovie) "movie" else "tv"
        /** Unique key for lists ("movie:550"). */
        val key: String get() = "$type:$id"
        /** Genre names from TMDB when detail carried them, else the pt-BR map of [genreIds]; TMDB's order. */
        val genres: List<String> get() = genreNames.ifEmpty { genreIds.mapNotNull { WatchNow.GENRES[it] } }

        /** TMDB poster URL at [width] px (342 for cards, 185 for small Home cards). */
        fun poster(width: Int = 342): String? = WatchNow.image(posterPath, "w$width")
        /** TMDB backdrop URL at [width] px (780 for cards, 1280 for a hero). */
        fun backdrop(width: Int = 780): String? = WatchNow.image(backdropPath, "w$width")
        /** TMDB title logo URL (PNG): [size] one of TMDB's logo sizes ("w300", "w500", "original"). */
        fun logo(size: String = "w500"): String? = WatchNow.image(logoPath, size)
    }

    /** How a store offers the title (TMDB's watch/providers lists), in display order. */
    enum class ProviderType(val key: String, val label: String) {
        FLATRATE("flatrate", "Incluído na assinatura"),
        FREE("free", "Grátis"),
        ADS("ads", "Grátis com anúncios"),
        RENT("rent", "Alugar"),
        BUY("buy", "Comprar"),
    }

    /** One streaming store that has the title in [REGION]. */
    @Immutable
    data class Provider(
        /** TMDB provider id. */
        val id: Int,
        val name: String,
        val logoPath: String? = null,
        /** Every way this store offers the title (it can be in more than one group, e.g. rent and buy). */
        val types: Set<ProviderType> = emptySet(),
        /** TMDB `display_priority` (lower comes first). */
        val priority: Int = Int.MAX_VALUE,
        /** Android package: the installed candidate when there is one, else the primary (TV) package; null when unknown. */
        val pkg: String? = null,
        /** True when that app is installed on this TV: pressing the provider opens the app instead of the Play Store. */
        val installed: Boolean = false,
        /** TMDB/JustWatch page for the title in [REGION]. */
        val link: String? = null,
        /** App deep link, when one is ever known (TMDB doesn't provide one). */
        val deepLink: String? = null,
    ) {
        /** "Você tem" when the app is on this TV, else null (kept in data; the UI no longer displays it). */
        val badge: String? get() = if (installed) BADGE else null
        /** Best (lowest) offer type of this store: FLATRATE before FREE before ADS before RENT before BUY. */
        val primaryType: ProviderType? get() = types.minByOrNull { it.ordinal }
        /** TMDB category key of [primaryType] ("flatrate", "free", "ads", "rent", "buy"), or "" when unknown. */
        val category: String get() = primaryType?.key.orEmpty()
        /** TMDB provider logo URL; [size] "w92" by default (use "w154"/"w185" on big TV chips). */
        fun logo(size: String = "w92"): String? = WatchNow.image(logoPath, size)
    }

    /** Providers of one offer type, installed apps first, then TMDB's priority. */
    @Immutable
    data class ProviderGroup(val type: ProviderType, val providers: List<Provider>) {
        val label: String get() = type.label
        val hasInstalled: Boolean get() = providers.any { it.installed }
    }

    /** Where to watch one title in [REGION]: groups in display order, groups with an installed app first. */
    @Immutable
    data class Availability(
        /** TMDB/JustWatch page for the title in [REGION], when TMDB sent one. */
        val link: String? = null,
        val groups: List<ProviderGroup> = emptyList(),
    ) {
        val isEmpty: Boolean get() = groups.isEmpty()
        /** One entry per provider (a store can appear in more than one group). */
        val providers: List<Provider> get() = groups.flatMap { it.providers }.distinctBy { it.id }
        /** Providers whose app is installed on this TV (pressing them opens the app). */
        val installed: List<Provider> get() = providers.filter { it.installed }
        /**
         * Providers whose app is not on this TV. They are actionable too: pressing one opens its Play Store
         * page, or a Play Store search by name when no Android package is known.
         */
        val notInstalled: List<Provider> get() = providers.filter { !it.installed }
        /** At least one store has its app on this TV (those groups come first; the others stay actionable). */
        val hasInstalled: Boolean get() = groups.any { it.hasInstalled }

        /** What pressing [provider] does: open its app, its Play Store page or a Play Store search. */
        fun action(provider: Provider): ProviderAction = WatchNow.actionFor(provider)
    }

    /** What OK on a provider does; LauncherState executes it. */
    sealed interface ProviderAction {
        /** The store's app is on this TV: open it (with [deepLink] when known). */
        data class OpenApp(val pkg: String, val providerId: Int, val deepLink: String? = null) : ProviderAction
        /** The store's app is not installed: open its Play Store page for [pkg] (web page as fallback). */
        data class OpenStore(val pkg: String, val providerId: Int) : ProviderAction
        /** No Android package is known for the store: open a Play Store search by its [name]. */
        data class OpenStoreSearch(val name: String, val providerId: Int) : ProviderAction
        /** Nothing to open: the store has neither a known package nor a usable name. */
        data object None : ProviderAction
    }

    /** Answer of [availability] by TMDB id (contract API, additive to the rich [Availability] helpers). */
    sealed interface ProviderResult {
        /** At least one store has the title in [REGION]; installed apps come first and carry "Você tem". */
        data class Available(val availability: Availability) : ProviderResult
        /** TMDB knows no store for this title in [REGION] (negative answer cached for 72 h too). */
        data object Unavailable : ProviderResult
        /** Network/HTTP/parse failure and nothing cached; safe to try again later. */
        data object Error : ProviderResult
    }

    /** A row of titles in the Estante. */
    @Immutable
    data class Row(val key: String, val label: String, val titles: List<Title>)

    /** A title's detail plus where to watch it. */
    @Immutable
    data class Detail(val title: Title, val availability: Availability = Availability())

    /** One provider entry exactly as TMDB lists it, before grouping/dedupe/ordering. */
    internal data class Offer(
        val providerId: Int, val name: String, val logoPath: String?, val type: ProviderType, val priority: Int,
    )

    /** TMDB's watch/providers answer for one title in [region] (its `results.BR`). */
    internal data class Offers(val link: String?, val items: List<Offer>)

    /** Title detail parsed from TMDB, with the region's offers when the reply included them. */
    internal data class ParsedDetail(val title: Title, val offers: Offers?)

    // ---- Provider id -> Android package (Brazil) -------------------------------------------------

    /**
     * Android packages of the streaming stores in Brazil, by TMDB provider id: the Android TV build first,
     * then other known builds of the same store. A provider not listed here is still actionable: its name is
     * matched in [providerPackage], and when no package is known it opens a Play Store search by name.
     */
    internal val PROVIDER_PACKAGES: Map<Int, List<String>> = mapOf(
        8 to listOf("com.netflix.ninja", "com.netflix.mediaclient"),                 // Netflix (TV, mobile)
        9 to listOf("com.amazon.amazonvideo.livingroom"),                             // Prime Video
        119 to listOf("com.amazon.amazonvideo.livingroom"),                           // Prime Video (com anúncios)
        337 to listOf("com.disney.disneyplus"),                                       // Disney+
        384 to listOf("com.wbd.stream", "com.wbd.hbomax", "com.hbo.hbonow"),          // Max (ex-HBO Max)
        1899 to listOf("com.wbd.stream", "com.wbd.hbomax", "com.hbo.hbonow"),         // Max
        307 to listOf("com.globo.globotv"),                                           // Globoplay
        2 to listOf("com.apple.atve.androidtv.appletv"),                              // Apple TV
        350 to listOf("com.apple.atve.androidtv.appletv"),                            // Apple TV+
        531 to listOf("com.cbs.ott"),                                                 // Paramount+
        283 to listOf("com.crunchyroll.crunchyroid"),                                 // Crunchyroll
        192 to listOf("com.google.android.youtube.tv", "app.birdytv.android.youtube.tv"), // YouTube
        235 to listOf("com.google.android.youtube.tv", "app.birdytv.android.youtube.tv"), // YouTube
        484 to listOf("br.com.claro.now.smarttvclient"),                              // Claro tv+ (ex-NOW)
    )

    /** Veil's canonical names for the stores it knows, whatever TMDB calls them in pt-BR. */
    private val KNOWN_NAMES: Map<Int, String> = mapOf(
        8 to "Netflix", 9 to "Prime Video", 119 to "Prime Video", 337 to "Disney+",
        384 to "Max", 1899 to "Max", 2 to "Apple TV", 350 to "Apple TV", 531 to "Paramount+",
        307 to "Globoplay", 283 to "Crunchyroll", 192 to "YouTube", 235 to "YouTube",
    )

    /** YouTube builds on Android TV: BirdyTV (ad-free) is preferred when installed, else the stock app. */
    private val YT_PACKAGES = listOf("app.birdytv.android.youtube.tv", "com.google.android.youtube.tv")

    /**
     * TMDB lists the same streaming store under more than one provider id when it sells it in different plans
     * or under an old name: Netflix (8) + Netflix Standard with Ads (1796); Prime Video (9) + Prime Video com
     * anúncios (119) + Amazon Prime Video with Ads (2100) + Amazon Video (10); Max (1899) + Max legacy (384);
     * Apple TV (2) + Apple TV+ (350); YouTube (192) + YouTube (235); Paramount+ (531) + Premium (2303).
     * Aliases map to the store's primary id so "Onde assistir" shows one icon/name per store. Pure.
     */
    private val STORE_ALIASES: Map<Int, Int> = mapOf(
        1796 to 8,
        119 to 9, 2100 to 9, 10 to 9,
        384 to 1899,
        350 to 2,
        235 to 192,
        2303 to 531,
    )

    /**
     * Canonical store id for a TMDB provider: [STORE_ALIASES] and, for ids Veil doesn't know, the normalized
     * [name] with plan/ads words stripped (so "Netflix Standard with Ads" -> Netflix, "Amazon Prime Video
     * with Ads" -> Prime Video). Resold "… Amazon Channel" stores are kept separate. Unknown ids map to
     * themselves. Pure.
     */
    internal fun canonicalStore(id: Int, name: String = ""): Int {
        STORE_ALIASES[id]?.let { return it }
        if (id in KNOWN_NAMES) return id
        val n = normalizeName(name)
        if (n.isEmpty() || "channel" in n || "canal" in n) return id
        val base = n.replace(Regex("\\b(standard|basic|premium)?\\s*(with ads|com anuncios|ads)\\b"), " ")
            .replace(Regex("\\s+"), " ").trim()
        return when {
            "netflix" in base -> 8
            "prime video" in base -> 9
            "disney" in base -> 337
            Regex("(^|\\s)max(\\s|$)").containsMatchIn(base) || "hbo max" in base -> 1899
            "apple tv" in base -> 2
            "paramount" in base -> 531
            "globoplay" in base || "globo play" in base -> 307
            "crunchyroll" in base -> 283
            "youtube" in base -> 192
            else -> id
        }
    }

    private fun normalizeName(s: String): String =
        java.text.Normalizer.normalize(s.lowercase(), java.text.Normalizer.Form.NFD)
            .replace(Regex("\\p{M}+"), "")
            .replace(Regex("[^a-z0-9]+"), " ")
            .trim()

    /**
     * Android package of the store with TMDB provider [id] (for an id Veil doesn't know, matched by [name]):
     * the Android TV build for Brazil; null when the store has no Android app Veil knows (then the provider
     * opens a Play Store search by name). The Brazil packages below were checked on Google Play (pt-BR, BR).
     * Pure.
     */
    internal fun providerPackage(id: Int, name: String): String? {
        PROVIDER_PACKAGES[id]?.firstOrNull()?.let { return it }
        val n = normalizeName(name)
        if (n.isEmpty() || isAmazonChannelName(n)) return null
        return when {
            "netflix" in n -> "com.netflix.ninja"
            "prime video" in n || "amazon" in n -> "com.amazon.amazonvideo.livingroom"
            "disney" in n -> "com.disney.disneyplus"
            Regex("(^|\\s)max(\\s|$)").containsMatchIn(n) || "hbo" in n -> "com.wbd.stream"
            "apple tv" in n || "appletv" in n -> "com.apple.atve.androidtv.appletv"
            "paramount" in n -> "com.cbs.ott"
            "globoplay" in n || "globo play" in n -> "com.globo.globotv"
            "crunchyroll" in n -> "com.crunchyroll.crunchyroid"
            "youtube" in n -> "com.google.android.youtube.tv"
            // Claro tv+ (ex-NOW): only "claro" with "tv"/"now", so other Claro apps are not matched.
            "claro" in n && (Regex("\\btv\\b").containsMatchIn(n) || Regex("\\bnow\\b").containsMatchIn(n)) ->
                "br.com.claro.now.smarttvclient"
            "mercado" in n && "play" in n -> "com.mercadolibre.android.mplay_tv"
            "looke" in n -> "br.com.encripta.looke"
            "pluto" in n -> "tv.pluto.android"
            Regex("(^|\\s)plex(\\s|$)").containsMatchIn(n) -> "com.plexapp.android"
            "belas artes" in n -> "com.belasartesalacarte"
            "imovision" in n -> "com.imovision"
            // Telecine is left unmapped on purpose: no official Telecine app exists on Google Play (pt-BR, BR)
            // anymore; only third-party apps with the name. It opens a Play Store search by name instead.
            else -> null
        }
    }

    /** True for a normalized resold channel name: "… amazon channel" / "… canal amazon". */
    private fun isAmazonChannelName(n: String): Boolean =
        n.endsWith(" amazon channel") || n.endsWith(" canal amazon")

    /**
     * Parent canonical store of a resold "… Amazon Channel" offer (e.g. "HBO Max Amazon Channel" -> Max),
     * or null when the name isn't a channel or its base isn't one of Veil's known stores. Pure.
     */
    internal fun channelParent(name: String): Int? {
        val n = normalizeName(name)
        val base = when {
            n.endsWith(" amazon channel") -> n.removeSuffix(" amazon channel").trim()
            n.endsWith(" canal amazon") -> n.removeSuffix(" canal amazon").trim()
            else -> return null
        }
        if (base.isEmpty()) return null
        return canonicalStore(0, base).takeIf { it in KNOWN_NAMES }
    }

    /**
     * Name to show for TMDB provider [id]: Veil's canonical name for known stores; resold "… Amazon Channel"
     * offers read "[Store] (canal Amazon)" in pt-BR; else [fallback]. Pure.
     */
    internal fun displayName(id: Int, fallback: String): String {
        KNOWN_NAMES[canonicalStore(id, fallback)]?.let { return it }
        val clean = fallback.trim().ifEmpty { return "Loja #$id" }
        channelParent(fallback)?.let { parent -> KNOWN_NAMES[parent]?.let { return "$it (canal Amazon)" } }
        return Regex("(?i)\\s*\\bamazon channel\\s*$").replace(clean, " (canal Amazon)").trim()
    }

    /** Android packages for a TMDB provider: the id table (or its canonical store's), else a name-matched package; empty when unknown. */
    internal fun packagesFor(providerId: Int, name: String = ""): List<String> =
        PROVIDER_PACKAGES[providerId]
            ?: PROVIDER_PACKAGES[canonicalStore(providerId, name)]
            ?: providerPackage(providerId, name)?.let { listOf(it) }.orEmpty()

    /**
     * The app package to use for a provider: the first installed candidate, otherwise the primary (Android
     * TV) package for the Play Store page; null when no Android app is known. For YouTube, an installed
     * BirdyTV build wins over the stock YouTube TV app. Pure.
     */
    internal fun resolvePackage(providerId: Int, installed: Set<String>, name: String = ""): String? {
        if (providerId == 192 || providerId == 235) {
            YT_PACKAGES.firstOrNull { it in installed }?.let { return it }
        }
        val candidates = packagesFor(providerId, name)
        return candidates.firstOrNull { it in installed } ?: candidates.firstOrNull()
    }

    /**
     * Splits providers into (installed, notInstalled): repeated provider ids are merged into one entry
     * (union of offer types; installed and its package win), each half sorted by best offer type
     * (flatrate, free, ads, rent, buy), then provider id. Pure.
     */
    internal fun partitionProviders(raw: List<Provider>): Pair<List<Provider>, List<Provider>> {
        val byId = LinkedHashMap<Int, Provider>()
        for (p in raw) {
            val cur = byId[p.id]
            if (cur == null) {
                byId[p.id] = p
            } else {
                val pkg = when {
                    cur.installed && cur.pkg != null -> cur.pkg
                    p.installed && p.pkg != null -> p.pkg
                    else -> cur.pkg ?: p.pkg
                }
                byId[p.id] = cur.copy(
                    types = cur.types + p.types,
                    priority = minOf(cur.priority, p.priority),
                    pkg = pkg,
                    installed = cur.installed || p.installed,
                    link = cur.link ?: p.link,
                    deepLink = cur.deepLink ?: p.deepLink,
                    logoPath = cur.logoPath ?: p.logoPath,
                )
            }
        }
        val ordered = byId.values.sortedWith(
            compareBy<Provider> { it.primaryType?.ordinal ?: ProviderType.entries.size }.thenBy { it.id },
        )
        return ordered.filter { it.installed } to ordered.filter { !it.installed }
    }

    // ---- Pure parsing / organization (JUnit-testable, no Android) --------------------------------

    /**
     * Reads a TMDB watch/providers reply: `/movie/{id}/watch/providers`, `/tv/{id}/watch/providers`, or the
     * `watch/providers` block of an `append_to_response` detail reply. Keeps only [region]. Null when the
     * text isn't a watch/providers reply at all; an empty [Offers] means TMDB knows no store here.
     */
    internal fun parseOffers(json: String, region: String = REGION): Offers? {
        val root = runCatching { MiniJson.parse(json) }.getOrNull().jObj() ?: return null
        val block = root["watch/providers"].jObj() ?: root
        val results = block["results"].jObj() ?: return null
        val r = results[region].jObj() ?: return Offers(null, emptyList())
        val link = r["link"].jStr()
        val items = ArrayList<Offer>()
        for (type in ProviderType.entries) {
            val list = r[type.key].jArr() ?: continue
            for (e in list) {
                val o = e.jObj() ?: continue
                val id = o["provider_id"].jInt() ?: continue
                val name = o["provider_name"].jStr() ?: continue
                items += Offer(id, name, o["logo_path"].jStr(), type, o["display_priority"].jInt() ?: Int.MAX_VALUE)
            }
        }
        return Offers(link, items)
    }

    /**
     * Groups raw offers by type (FLATRATE, FREE, ADS, RENT, BUY), drops repeated provider ids inside a type
     * (keeping TMDB's better-priority entry), resolves each store's Android package against [installed] and
     * orders providers: installed apps first, then TMDB's display_priority (lower first), then name.
     * Groups that contain an installed app come first; the rest keep the type order. Pure.
     */
    internal fun organize(offers: Offers, installed: Set<String>): Availability {
        // Collapse TMDB variants of the same store first (e.g. Netflix 8 + Netflix Standard with Ads 1796,
        // Prime Video 9 + Amazon Prime Video with Ads 2100) so each store appears once, with one icon and name.
        val collapsed = offers.items.map { o ->
            val store = canonicalStore(o.providerId, o.name)
            if (store == o.providerId) o else o.copy(providerId = store)
        }
        // A resold "X Amazon Channel" offer is the same service sold through Prime Video: when X itself is
        // offered for the title, keep only X (no "Max" + "HBO Max Amazon Channel" pair on the same line).
        val present = collapsed.mapTo(HashSet()) { it.providerId }
        val items = collapsed.filter { o ->
            val parent = channelParent(o.name)
            parent == null || parent !in present
        }
        val typesById = HashMap<Int, LinkedHashSet<ProviderType>>()
        for (o in items) typesById.getOrPut(o.providerId) { LinkedHashSet() }.add(o.type)
        val groups = ArrayList<ProviderGroup>()
        for (type in ProviderType.entries) {
            val best = LinkedHashMap<Int, Offer>()
            for (o in items) {
                if (o.type != type) continue
                val cur = best[o.providerId]
                if (cur == null || o.priority < cur.priority) best[o.providerId] = o
            }
            if (best.isEmpty()) continue
            val providers = best.values.map { o ->
                val pkg = resolvePackage(o.providerId, installed, o.name)
                Provider(
                    id = o.providerId,
                    name = displayName(o.providerId, o.name),
                    logoPath = o.logoPath,
                    types = typesById[o.providerId].orEmpty().toSet(),
                    priority = o.priority,
                    pkg = pkg,
                    installed = pkg != null && pkg in installed,
                    link = offers.link,
                )
            }.sortedWith(compareBy<Provider> { !it.installed }.thenBy { it.priority }.thenBy { it.name.lowercase() })
            groups += ProviderGroup(type, providers)
        }
        // Put what you can actually open on this TV first; stable sort keeps the type order otherwise.
        return Availability(offers.link, groups.sortedBy { if (it.hasInstalled) 0 else 1 })
    }

    /**
     * What pressing [provider] does. Rule: every store is actionable. An installed app (with a known package)
     * opens the app; a store with a known Android package opens its Play Store page; a store with no known
     * package opens a Play Store search by its name. [ProviderAction.None] only when there is neither a
     * package nor a usable name. Pure.
     */
    internal fun actionFor(provider: Provider): ProviderAction {
        val pkg = provider.pkg?.takeIf { it.isNotBlank() }
        return when {
            pkg == null -> if (provider.name.isNotBlank()) {
                ProviderAction.OpenStoreSearch(provider.name.trim(), provider.id)
            } else {
                ProviderAction.None
            }
            provider.installed -> ProviderAction.OpenApp(pkg, provider.id, provider.deepLink)
            else -> ProviderAction.OpenStore(pkg, provider.id)
        }
    }

    /** Play Store page for an app; fall back to [storeUrl] on TVs without the Play Store. Pure. */
    fun storeUri(pkg: String): String = "market://details?id=$pkg"

    /** Web Play Store page for an app (fallback for [storeUri]). Pure. */
    fun storeUrl(pkg: String): String = "https://play.google.com/store/apps/details?id=$pkg"

    /**
     * Play Store search for an app by store name, used when no Android package is known (e.g. Telecine,
     * Mercado Play); fall back to [storeSearchUrl] on TVs without the Play Store. Pure.
     */
    fun storeSearchUri(name: String): String = "market://search?q=${encodeQuery(name)}&c=apps"

    /** Web Play Store search by store name (fallback for [storeSearchUri]). Pure. */
    fun storeSearchUrl(name: String): String = "https://play.google.com/store/search?q=${encodeQuery(name)}&c=apps"

    /**
     * Percent-encodes [s] (trimmed, UTF-8) for a query parameter: spaces as %20, accents and reserved
     * characters (+, &, %, ...) as %XX, keeping only RFC 3986 unreserved characters. Pure.
     */
    internal fun encodeQuery(s: String): String = buildString {
        for (b in s.trim().toByteArray(Charsets.UTF_8)) {
            val c = b.toInt() and 0xFF
            val ch = c.toChar()
            if (c < 0x80 && (ch.isLetterOrDigit() || ch == '-' || ch == '_' || ch == '.' || ch == '~')) {
                append(ch)
            } else {
                append('%').append(c.toString(16).uppercase().padStart(2, '0'))
            }
        }
    }

    /**
     * TMDB image URL for a raw path ("/abc.jpg") at [size]: "w92", "w154", "w185", "w300", "w342", "w500",
     * "w780", "w1280" or "original". Null when [path] is null/blank; full URLs pass through. Pure.
     */
    fun image(path: String?, size: String): String? {
        val p = path?.trim().orEmpty()
        if (p.isEmpty()) return null
        if (p.startsWith("http://") || p.startsWith("https://")) return p
        return "$WATCHNOW_IMG/$size" + if (p.startsWith("/")) p else "/$p"
    }

    /**
     * Reads a TMDB list reply (`trending/all/week`, `movie/popular`, `tv/popular`). [kind]: "all" (uses each
     * item's media_type), "movie" or "tv". Drops people/unknown items and repeats; keeps TMDB's order.
     * [english] is called only for an item whose resolved title has no Latin letters at all ("किंग") and
     * must return that item's TMDB detail reply fetched with `language=en-US` (or null); Latin titles never
     * call it. Does no network by itself. Pure.
     */
    internal fun parseTitles(
        json: String, kind: String, english: (Boolean, Int) -> String? = { _, _ -> null },
    ): List<Title> {
        val root = runCatching { MiniJson.parse(json) }.getOrNull().jObj() ?: return emptyList()
        return titlesFrom(root["results"].jArr() ?: return emptyList(), kind, english)
    }

    /**
     * Reads a TMDB title detail reply (`/movie/{id}` or `/tv/{id}`, with `append_to_response=images,watch/providers`),
     * merging it over [base] (the card from the list): localized title/overview, date, rating, genres, the best
     * PNG logo and the region's offers when present. When the pt-BR title still has no Latin letters at all
     * (e.g. "किंग"), [english] is the same item's `language=en-US` detail reply, whose Latin title ("King")
     * is used instead. Null when the reply isn't for this title. Pure.
     */
    internal fun parseDetail(
        json: String, base: Title, region: String = REGION, english: String? = null,
    ): ParsedDetail? {
        val root = runCatching { MiniJson.parse(json) }.getOrNull().jObj() ?: return null
        if (root["id"].jInt() != base.id) return null
        val localized = (if (base.isMovie) root["title"].jStr() else root["name"].jStr()) ?: base.title
        val original = (if (base.isMovie) root["original_title"].jStr() else root["original_name"].jStr())
        var name = preferLatinTitle(localized, original) ?: base.title
        if (english != null && hasOnlyNonLatinLetters(name)) {
            latinTitleFrom(english, base.isMovie)?.let { name = it }
        }
        val date = (if (base.isMovie) root["release_date"].jStr() else root["first_air_date"].jStr()) ?: base.date
        val genreIds = root["genres"].jArr()?.mapNotNull { it.jObj()?.get("id").jInt() }?.takeIf { it.isNotEmpty() }
            ?: base.genreIds
        // Names exactly as TMDB sends them for pt-BR (shows may still come in English, which is what should show).
        val genreNames = root["genres"].jArr().orEmpty()
            .mapNotNull { it.jObj()?.get("name").jStr()?.trim()?.takeIf { n -> n.isNotEmpty() } }
        val logo = logoFrom(root["images"].jObj()?.get("logos").jArr())
        val title = base.copy(
            title = name,
            overview = root["overview"].jStr() ?: base.overview,
            date = date,
            rating = root["vote_average"].jDouble()?.takeIf { it in 0.1..10.0 } ?: base.rating,
            posterPath = root["poster_path"].jStr() ?: base.posterPath,
            backdropPath = root["backdrop_path"].jStr() ?: base.backdropPath,
            logoPath = logo ?: base.logoPath,
            genreIds = genreIds,
            certification = certificationFrom(root, base.isMovie) ?: base.certification,
            genreNames = genreNames.ifEmpty { base.genreNames },
        )
        return ParsedDetail(title, parseOffers(json, region))
    }

    /**
     * Age rating from a TMDB detail reply (raw JSON object, MiniJson): shows read `content_ratings.results`
     * (first non-blank BR, else US); films read `release_dates.results` for BR, else US, taking entries with
     * a non-blank certification and preferring the release type cinema (3) > limited (2) > premiere (1) >
     * digital (4) > physical (5) > TV (6) > others, TMDB's order on ties. Null when nothing found. Pure.
     */
    internal fun certificationFrom(root: Map<String, Any?>, isMovie: Boolean): String? {
        if (isMovie) {
            val results = root["release_dates"].jObj()?.get("results").jArr() ?: return null
            for (region in listOf(REGION, "US")) {
                var best: String? = null
                var bestRank = Int.MAX_VALUE
                for (e in results) {
                    val o = e.jObj() ?: continue
                    if (o["iso_3166_1"].jStr() != region) continue
                    for (d in o["release_dates"].jArr().orEmpty()) {
                        val x = d.jObj() ?: continue
                        val cert = x["certification"].jStr()?.trim()?.takeIf { it.isNotEmpty() } ?: continue
                        val rank = when (x["type"].jInt()) {
                            3 -> 0; 2 -> 1; 1 -> 2; 4 -> 3; 5 -> 4; 6 -> 5; else -> 6
                        }
                        if (rank < bestRank) { bestRank = rank; best = cert }
                    }
                }
                if (best != null) return best
            }
            return null
        }
        val results = root["content_ratings"].jObj()?.get("results").jArr() ?: return null
        for (region in listOf(REGION, "US")) {
            for (e in results) {
                val o = e.jObj() ?: continue
                if (o["iso_3166_1"].jStr() != region) continue
                val rating = o["rating"].jStr()?.trim()?.takeIf { it.isNotEmpty() } ?: continue
                return rating
            }
        }
        return null
    }

    /**
     * Best title logo from TMDB `images.logos`: PNG only (SVG needs an extra decoder), Portuguese first, then
     * English, then any language; inside a language the highest rated wins. Pure.
     */
    internal fun logoFrom(logos: List<Any?>?): String? {
        if (logos == null) return null
        for (lang in listOf("pt", "en", null)) {
            var best: String? = null
            var score = Double.NEGATIVE_INFINITY
            for (e in logos) {
                val o = e.jObj() ?: continue
                val path = o["file_path"].jStr() ?: continue
                if (!path.endsWith(".png", ignoreCase = true)) continue
                if (lang != null && o["iso_639_1"].jStr() != lang) continue
                val s = (o["vote_average"].jDouble() ?: 0.0) + (o["vote_count"].jInt() ?: 0) * 0.01
                if (s > score) { score = s; best = path }
            }
            if (best != null) return best
        }
        return null
    }

    /**
     * TMDB's pt-BR title sometimes comes in a non-Latin script (e.g. "किंग" for the film King): when the
     * localized title has no Latin letter and the original title does, show the original title; otherwise
     * keep the localized one. Pure.
     */
    internal fun preferLatinTitle(localized: String?, original: String?): String? {
        val loc = localized?.trim().orEmpty()
        val orig = original?.trim().orEmpty()
        if (loc.isEmpty()) return orig.ifEmpty { null }
        return if (!hasLatinLetter(loc) && hasLatinLetter(orig)) orig else loc
    }

    /**
     * True when [s] has letters and none of them is Latin (e.g. "किंग", "서울의 봄" when TMDB pt-BR gave no
     * Latin title at all, so an en-US lookup is needed); digits/punctuation only ("1917") or any Latin
     * letter make it false. Pure.
     */
    internal fun hasOnlyNonLatinLetters(s: String): Boolean {
        var letters = 0
        for (ch in s) {
            if (!ch.isLetter()) continue
            if (Character.UnicodeScript.of(ch.code) == Character.UnicodeScript.LATIN) return false
            letters++
        }
        return letters > 0
    }

    /**
     * Latin display title from the same item's TMDB detail reply requested with `language=en-US`:
     * `title`/`name`, falling back to `original_title`/`original_name` via [preferLatinTitle], accepted only
     * when the result isn't all non-Latin letters. Null when the reply is unreadable or has no usable title. Pure.
     */
    internal fun latinTitleFrom(json: String, isMovie: Boolean): String? {
        val root = runCatching { MiniJson.parse(json) }.getOrNull().jObj() ?: return null
        val localized = if (isMovie) root["title"].jStr() else root["name"].jStr()
        val original = if (isMovie) root["original_title"].jStr() else root["original_name"].jStr()
        val name = preferLatinTitle(localized, original) ?: return null
        return name.takeIf { !hasOnlyNonLatinLetters(it) }
    }

    private fun hasLatinLetter(s: String): Boolean =
        s.any { it.isLetter() && Character.UnicodeScript.of(it.code) == Character.UnicodeScript.LATIN }

    private fun titlesFrom(
        arr: List<Any?>, kind: String, english: (Boolean, Int) -> String? = { _, _ -> null },
    ): List<Title> {
        val out = ArrayList<Title>()
        val seen = HashSet<String>()
        for (e in arr) {
            val o = e.jObj() ?: continue
            val isMovie = when (kind) {
                "movie" -> true
                "tv" -> false
                else -> when (o["media_type"].jStr()) {
                    "movie" -> true
                    "tv" -> false
                    else -> continue
                }
            }
            val id = o["id"].jInt() ?: continue
            if (!seen.add((if (isMovie) "movie" else "tv") + ":" + id)) continue
            val localized = (if (isMovie) o["title"].jStr() else o["name"].jStr()) ?: continue
            val original = if (isMovie) o["original_title"].jStr() else o["original_name"].jStr()
            var name = preferLatinTitle(localized, original) ?: localized
            // pt-BR list entry with no Latin title ("किंग"): use the item's en-US detail title ("King").
            if (hasOnlyNonLatinLetters(name)) {
                val en = runCatching { english(isMovie, id) }.getOrNull()
                if (en != null) latinTitleFrom(en, isMovie)?.let { name = it }
            }
            out += Title(
                id = id,
                isMovie = isMovie,
                title = name,
                overview = o["overview"].jStr().orEmpty(),
                date = if (isMovie) o["release_date"].jStr() else o["first_air_date"].jStr(),
                rating = o["vote_average"].jDouble()?.takeIf { it in 0.1..10.0 },
                posterPath = o["poster_path"].jStr(),
                backdropPath = o["backdrop_path"].jStr(),
                logoPath = o["logo_path"].jStr(),
                genreIds = o["genre_ids"].jArr()?.mapNotNull { it.jInt() }?.distinct().orEmpty(),
            )
        }
        return out
    }

    // ---- Saved rows (disk cache), same TMDB field names so the same parser reads them back ---------

    internal data class SavedRows(val savedAt: Long, val rows: List<Row>)

    /** Serializes the rows for `watchnow.json`, stamped with [CACHE_VERSION]. Pure. */
    internal fun writeRows(rows: List<Row>, savedAt: Long): String = buildString {
        append("{\"v\":").append(CACHE_VERSION).append(",\"savedAt\":").append(savedAt).append(",\"rows\":[")
        rows.forEachIndexed { ri, row ->
            if (ri > 0) append(',')
            append("{\"key\":").append(quote(row.key)).append(",\"label\":").append(quote(row.label)).append(",\"titles\":[")
            row.titles.forEachIndexed { i, t ->
                if (i > 0) append(',')
                append("{\"id\":").append(t.id).append(",\"media_type\":").append(quote(t.type))
                append(if (t.isMovie) ",\"title\":" else ",\"name\":").append(quote(t.title))
                append(if (t.isMovie) ",\"release_date\":" else ",\"first_air_date\":").append(quote(t.date.orEmpty()))
                append(",\"overview\":").append(quote(t.overview))
                append(",\"poster_path\":").append(t.posterPath?.let { quote(it) } ?: "null")
                append(",\"backdrop_path\":").append(t.backdropPath?.let { quote(it) } ?: "null")
                append(",\"logo_path\":").append(t.logoPath?.let { quote(it) } ?: "null")
                t.rating?.let { append(",\"vote_average\":").append(it) }
                append(",\"genre_ids\":[").append(t.genreIds.joinToString(",")).append("]}")
            }
            append("]}")
        }
        append("]}")
    }

    /**
     * Reads `watchnow.json` back; null when the text isn't a saved rows file or was written by another
     * [CACHE_VERSION] (old caches, including the first ones without "v", are dropped and fetched again). Pure.
     */
    internal fun readRows(json: String): SavedRows? {
        val root = runCatching { MiniJson.parse(json) }.getOrNull().jObj() ?: return null
        if (root["v"].jInt() != CACHE_VERSION) return null
        val savedAt = (root["savedAt"] as? Double)?.toLong() ?: return null
        val arr = root["rows"].jArr() ?: return null
        val rows = arr.mapNotNull { e ->
            val o = e.jObj() ?: return@mapNotNull null
            val key = o["key"].jStr() ?: return@mapNotNull null
            val label = o["label"].jStr() ?: return@mapNotNull null
            val titles = titlesFrom(o["titles"].jArr() ?: emptyList(), "all")
            if (titles.isEmpty()) null else Row(key, label, titles)
        }
        return SavedRows(savedAt, rows)
    }

    // ---- Saved providers (disk cache), TMDB data + timestamp only (installed is always computed live) ----

    /** One title's TMDB offers as saved on disk, with the time TMDB answered (epoch ms). */
    internal data class SavedOffers(val at: Long, val offers: Offers)

    /** Serializes the providers cache (`watchnow_providers.json`): TMDB data + timestamps, never `installed`. Pure. */
    internal fun writeOffers(entries: Map<String, SavedOffers>, savedAt: Long): String = buildString {
        append("{\"savedAt\":").append(savedAt).append(",\"entries\":{")
        var first = true
        for ((key, e) in entries) {
            if (!first) append(',')
            first = false
            append(quote(key)).append(":{\"at\":").append(e.at)
            append(",\"link\":").append(e.offers.link?.let { quote(it) } ?: "null")
            append(",\"items\":[")
            e.offers.items.forEachIndexed { i, o ->
                if (i > 0) append(',')
                append("{\"provider_id\":").append(o.providerId)
                append(",\"provider_name\":").append(quote(o.name))
                append(",\"logo_path\":").append(o.logoPath?.let { quote(it) } ?: "null")
                append(",\"type\":").append(quote(o.type.key))
                append(",\"priority\":").append(o.priority).append('}')
            }
            append("]}")
        }
        append("}}")
    }

    /** Reads `watchnow_providers.json` back; null when the text isn't a providers cache file. Pure. */
    internal fun readOffers(json: String): Map<String, SavedOffers>? {
        val root = runCatching { MiniJson.parse(json) }.getOrNull().jObj() ?: return null
        val entries = root["entries"].jObj() ?: return null
        val out = LinkedHashMap<String, SavedOffers>()
        for ((key, v) in entries) {
            val o = v.jObj() ?: continue
            val at = (o["at"] as? Double)?.toLong() ?: continue
            val items = ArrayList<Offer>()
            for (e in o["items"].jArr().orEmpty()) {
                val it = e.jObj() ?: continue
                val id = it["provider_id"].jInt() ?: continue
                val name = it["provider_name"].jStr() ?: continue
                val type = ProviderType.entries.firstOrNull { t -> t.key == it["type"].jStr() } ?: continue
                items += Offer(id, name, it["logo_path"].jStr(), type, it["priority"].jInt() ?: Int.MAX_VALUE)
            }
            out[key] = SavedOffers(at, Offers(o["link"].jStr(), items))
        }
        return out
    }

    private fun quote(s: String): String = buildString {
        append('"')
        for (c in s) when {
            c == '"' -> append("\\\"")
            c == '\\' -> append("\\\\")
            c == '\n' -> append("\\n")
            c == '\r' -> append("\\r")
            c == '\t' -> append("\\t")
            c < ' ' -> append("\\u").append(c.code.toString(16).padStart(4, '0'))
            else -> append(c)
        }
        append('"')
    }

    // ---- Android helpers (package visibility, intents) -------------------------------------------

    /**
     * Packages of every app launchable on this TV (TV and phone-style launchers). Uses the same intents the
     * app drawer queries, so it sees every streaming app under Android 11+ package visibility rules.
     */
    fun installedPackages(context: Context): Set<String> {
        val pm = context.packageManager
        val out = HashSet<String>()
        for (cat in listOf(Intent.CATEGORY_LEANBACK_LAUNCHER, Intent.CATEGORY_LAUNCHER)) {
            runCatching {
                pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(cat), 0).forEach { ri ->
                    ri.activityInfo?.packageName?.let { out += it }
                }
            }
        }
        return out
    }

    /** Intent that opens an installed app's launch screen (TV first), or null when it has none. */
    fun launchIntent(context: Context, pkg: String): Intent? {
        val pm = context.packageManager
        return (pm.getLeanbackLaunchIntentForPackage(pkg) ?: pm.getLaunchIntentForPackage(pkg))
            ?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    /** Play Store intent (market://) for [pkg]; pair with [storeWebIntent] as fallback. */
    fun storeIntent(pkg: String): Intent =
        Intent(Intent.ACTION_VIEW, Uri.parse(storeUri(pkg))).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    /** Web Play Store fallback when the TV has no Play Store app. */
    fun storeWebIntent(pkg: String): Intent =
        Intent(Intent.ACTION_VIEW, Uri.parse(storeUrl(pkg))).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    /** Play Store search intent (market://) for a store [name]; pair with [storeSearchWebIntent] as fallback. */
    fun storeSearchIntent(name: String): Intent =
        Intent(Intent.ACTION_VIEW, Uri.parse(storeSearchUri(name))).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    /** Web Play Store search fallback when the TV has no Play Store app. */
    fun storeSearchWebIntent(name: String): Intent =
        Intent(Intent.ACTION_VIEW, Uri.parse(storeSearchUrl(name))).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    // ---- Network, caches and public API ----------------------------------------------------------

    private const val ROWS_TTL = 6 * 3600_000L
    private const val PARTIAL_RETRY = 10 * 60_000L
    /** Providers answers (including "not available in BR") are trusted for 72 h, on memory and disk. */
    private const val OFFERS_TTL = 72 * 3600_000L
    /** Disk entries older than 7 days are pruned; max titles kept in `watchnow_providers.json`. */
    private const val DISK_KEEP = 7 * 24 * 3600_000L
    private const val PROVIDERS_KEEP = 400
    private const val DETAILS_TTL = 24 * 3600_000L
    /** After a failed request for one title, wait this long before asking TMDB about it again. */
    private const val FAIL_TTL = 30_000L
    private const val OFFERS_KEEP = 200
    private const val DETAILS_KEEP = 80
    private const val MAX_TITLES = 20
    private const val MIN_GAP_MS = 300L
    /** A 429 from TMDB pauses every request for 10 minutes. */
    private const val RATE_LIMIT_PAUSE = 10 * 60_000L
    private const val ROWS_FILE = "watchnow.json"
    private const val PROVIDERS_FILE = "watchnow_providers.json"

    /**
     * Version of the `watchnow.json` catalogue cache (written as "v"). Bump it whenever saved rows would be
     * wrong or incomplete for the current code: caches from another version are discarded on load and
     * fetched again. v2: Latin display titles (en-US fallback) instead of non-Latin pt-BR titles.
     */
    internal const val CACHE_VERSION = 2

    private val key: String get() = Config.tmdbKey
    val enabled: Boolean get() = key.isNotBlank()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** Catalogue in cache (Compose state): [cachedRows] flattened, de-duplicated, TMDB order. */
    var titles: List<Title> by mutableStateOf(emptyList())
        private set
    /** True while the catalogue is being fetched from TMDB (Compose state). */
    var loading: Boolean by mutableStateOf(false)
        private set
    /** True when the last fetch failed and there is no catalogue to show (Compose state). */
    var failed: Boolean by mutableStateOf(false)
        private set
    /**
     * Bumped by [refreshInstalled] when the installed apps changed (Compose state): UI keys a LaunchedEffect
     * on it to recompute "Você tem" after an app is installed or removed, without restarting Veil.
     */
    var installedVersion: Int by mutableStateOf(0)
        private set

    @Volatile private var app: Context? = null
    @Volatile private var rowsCache: List<Row> = emptyList()
    @Volatile private var rowsAt = 0L
    private val rowsLock = Any()
    @Volatile private var installedSet: Set<String> = emptySet()

    /**
     * Once, e.g. from VeilApplication: loads the saved catalogue (`watchnow.json`), the saved providers
     * (`watchnow_providers.json`) and the installed apps. Safe to call again.
     */
    fun init(context: Context) {
        if (app != null) return
        synchronized(rowsLock) {
            if (app != null) return
            val c = context.applicationContext
            app = c
            runCatching {
                val f = File(c.filesDir, ROWS_FILE)
                if (f.exists()) {
                    val saved = readRows(f.readText()) ?: return@runCatching
                    if (rowsCache.isEmpty()) {
                        rowsCache = saved.rows
                        rowsAt = saved.savedAt
                        publishRows(saved.rows)
                    }
                }
            }.onFailure { Log.w(WATCHNOW_TAG, "couldn't read saved rows: ${it.message}") }
            runCatching { loadProvidersDisk(c) }
                .onFailure { Log.w(WATCHNOW_TAG, "couldn't read saved providers: ${it.message}") }
            refreshInstalled(c)
        }
    }

    private fun publishRows(rows: List<Row>) {
        val flat = rows.flatMap { it.titles }.distinctBy { it.key }
        if (titles != flat) titles = flat
    }

    /** The lists from memory or disk right now (never waits on the network). */
    val cachedRows: List<Row> get() = rowsCache

    /**
     * The Estante catalogue as rows: normally one "Em alta" row (`trending/all/week`), or "Filmes populares"
     * + "Séries populares" (`movie/popular` + `tv/popular`) when trending is unavailable; pt-BR, region BR.
     * Serves the memory/disk cache while fresh (6 h); refreshes from TMDB off the main thread. On failure the
     * cache is returned (offline); null titles never happen.
     */
    suspend fun rows(force: Boolean = false): List<Row> = withContext(Dispatchers.IO) {
        val out = synchronized(rowsLock) { loadRows(force) }
        publishRows(out)
        out
    }

    /**
     * Refreshes the catalogue in the background when the 6 h cache expired (or it is empty): one request
     * normally (`trending/all/week`), falling back to `movie/popular` + `tv/popular` if trending fails.
     * Keeps the cache on failure; updates [titles], [loading] and [failed]. Safe to call often (onResume).
     */
    fun refresh() {
        if (!enabled) return
        val now = System.currentTimeMillis()
        val age = now - rowsAt
        if (rowsCache.isNotEmpty() && age >= 0 && age < ROWS_TTL) return
        if (loading) return
        scope.launch {
            runCatching { synchronized(rowsLock) { loadRows(force = false) } }
                .onSuccess { publishRows(it) }
                .onFailure { Log.w(WATCHNOW_TAG, "catalogue refresh failed: ${it.message}") }
        }
    }

    private fun loadRows(force: Boolean): List<Row> {
        val now = System.currentTimeMillis()
        val old = rowsCache
        val age = now - rowsAt
        if (!force && old.isNotEmpty() && age >= 0 && age < ROWS_TTL) return old
        if (!enabled) {
            if (old.isEmpty()) failed = true
            return old
        }
        loading = true
        try {
            val fresh = fetchRows()
            if (fresh == null) {
                // Offline or TMDB down: keep what we had and don't ask again for a while.
                if (old.isNotEmpty()) rowsAt = now - ROWS_TTL + PARTIAL_RETRY
                failed = old.isEmpty()
                return old
            }
            // A title still without Latin letters means its en-US lookup failed: retry the catalogue sooner.
            val unresolved = fresh.any { r -> r.titles.any { hasOnlyNonLatinLetters(it.title) } }
            val at = if (unresolved) now - ROWS_TTL + PARTIAL_RETRY else now
            rowsCache = fresh
            rowsAt = at
            failed = false
            saveRows(fresh, at)
            return fresh
        } finally {
            loading = false
        }
    }

    /**
     * One request normally: `trending/all/week` (pt-BR, films and shows only, up to 20). If trending fails or
     * comes back empty, falls back to `movie/popular` + `tv/popular` (region BR). An item whose pt-BR title
     * has no Latin letters at all ("किंग") costs one extra en-US detail request for its Latin title ("King");
     * Latin titles never do. Null when nothing loaded.
     */
    private fun fetchRows(): List<Row>? {
        val english: (Boolean, Int) -> String? = { isMovie, id ->
            tmdb("${if (isMovie) "movie" else "tv"}/$id?language=en-US")
        }
        val trending = tmdb("trending/all/week?language=$LANG")
            ?.let { parseTitles(it, "all", english) }?.take(MAX_TITLES)
        if (!trending.isNullOrEmpty()) return listOf(Row("trending", "Em alta", trending))
        val movie = tmdb("movie/popular?language=$LANG&region=$REGION&page=1")
            ?.let { parseTitles(it, "movie", english) }?.take(MAX_TITLES)
        val tv = tmdb("tv/popular?language=$LANG&region=$REGION&page=1")
            ?.let { parseTitles(it, "tv", english) }?.take(MAX_TITLES)
        val rows = ArrayList<Row>(2)
        if (!movie.isNullOrEmpty()) rows += Row("movie", "Filmes populares", movie)
        if (!tv.isNullOrEmpty()) rows += Row("tv", "Séries populares", tv)
        return rows.ifEmpty { null }
    }

    private fun saveRows(rows: List<Row>, savedAt: Long) {
        val c = app ?: return
        runCatching { File(c.filesDir, ROWS_FILE).writeText(writeRows(rows, savedAt)) }
            .onFailure { Log.w(WATCHNOW_TAG, "couldn't save rows: ${it.message}") }
    }

    private class OffersEntry(val offers: Offers, val at: Long)
    private class DetailEntry(val title: Title, val offers: Offers?, val at: Long)

    private val offersCache = object : LinkedHashMap<String, OffersEntry>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, OffersEntry>?) = size > OFFERS_KEEP
    }
    private val detailCache = object : LinkedHashMap<String, DetailEntry>(32, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, DetailEntry>?) = size > DETAILS_KEEP
    }
    private val keyLocks = ConcurrentHashMap<String, Any>()
    private val failedUntil = ConcurrentHashMap<String, Long>()

    // Providers on disk (`watchnow_providers.json`): TMDB offers + timestamp, fresh for 72 h, pruned after 7 days.
    private val providersDisk = LinkedHashMap<String, SavedOffers>()
    private val diskLock = Any()
    private var diskLoaded = false

    private fun providersFile(c: Context) = File(c.filesDir, PROVIDERS_FILE)

    private fun loadProvidersDisk(c: Context) {
        synchronized(diskLock) {
            if (diskLoaded) return
            diskLoaded = true
            val f = providersFile(c)
            if (!f.exists()) return
            val saved = readOffers(f.readText()) ?: return
            val now = System.currentTimeMillis()
            for ((k, v) in saved) {
                val age = now - v.at
                if (age >= 0 && age <= DISK_KEEP) providersDisk[k] = v
            }
        }
    }

    /** Saved offers for [key]: fresh (≤ 72 h), or any entry still within the 7 day keep window when [allowStale]. */
    private fun diskOffers(key: String, now: Long, allowStale: Boolean = false): SavedOffers? {
        val c = app ?: return null
        synchronized(diskLock) {
            if (!diskLoaded) loadProvidersDisk(c)
            val e = providersDisk[key] ?: return null
            val age = now - e.at
            val fresh = (age >= 0 && age < OFFERS_TTL) || (age < 0 && -age < DISK_KEEP)
            if (fresh) return e
            if (allowStale && age >= 0 && age <= DISK_KEEP) return e
            return null
        }
    }

    /** Writes the providers cache: prunes entries older than 7 days and caps the file at [PROVIDERS_KEEP] titles. */
    private fun saveProvidersDisk() {
        val c = app ?: return
        synchronized(diskLock) {
            val now = System.currentTimeMillis()
            val it = providersDisk.entries.iterator()
            while (it.hasNext()) {
                val age = now - it.next().value.at
                if (age > DISK_KEEP || age < -DISK_KEEP) it.remove()
            }
            while (providersDisk.size > PROVIDERS_KEEP) {
                val oldest = providersDisk.entries.minByOrNull { it.value.at }?.key ?: break
                providersDisk.remove(oldest)
            }
            runCatching {
                val text = writeOffers(providersDisk, now)
                val f = providersFile(c)
                val tmp = File(c.filesDir, "$PROVIDERS_FILE.tmp")
                tmp.writeText(text)
                if (!tmp.renameTo(f)) {
                    f.writeText(text)
                    tmp.delete()
                }
            }.onFailure { Log.w(WATCHNOW_TAG, "couldn't save providers: ${it.message}") }
        }
    }

    /** Stores one title's offers in the memory LRU and in `watchnow_providers.json` (TMDB data only). */
    private fun storeOffers(key: String, offers: Offers, at: Long) {
        synchronized(offersCache) { offersCache[key] = OffersEntry(offers, at) }
        val c = app ?: return
        synchronized(diskLock) {
            if (!diskLoaded) loadProvidersDisk(c)
            providersDisk[key] = SavedOffers(at, offers)
        }
        saveProvidersDisk()
    }

    // ---- Installed apps, live -------------------------------------------------------------------

    /**
     * Re-reads the installed apps from PackageManager (call on init, on resume and when a package is added or
     * removed). Bumps [installedVersion] when the set changed, so Compose recomputes "Você tem" without
     * restarting Veil.
     */
    fun refreshInstalled(context: Context) {
        val live = runCatching { installedPackages(context.applicationContext) }.getOrNull() ?: return
        synchronized(diskLock) {
            if (live != installedSet) {
                installedSet = live
                installedVersion++
            }
        }
    }

    /** Installed app packages queried live right now (falls back to the last known set without a context). */
    private fun liveInstalled(): Set<String> {
        val c = app ?: return installedSet
        val live = runCatching { installedPackages(c) }.getOrNull() ?: return installedSet
        if (live != installedSet) installedSet = live
        return live
    }

    // ---- Availability / detail ------------------------------------------------------------------

    /**
     * Where to watch a TMDB title by id: memory cache, then `watchnow_providers.json` (72 h; "not available in
     * BR" is cached too), then TMDB (`/watch/providers`, throttled ≥ 300 ms; a 429 pauses all requests for
     * 10 min). The installed set is read live from PackageManager when the answer is built, so installing or
     * removing an app is reflected without restarting Veil. Returns [ProviderResult.Error] only when TMDB
     * failed and nothing was cached. Suspends on IO.
     */
    suspend fun availability(isMovie: Boolean, id: Int): ProviderResult = withContext(Dispatchers.IO) {
        val type = if (isMovie) "movie" else "tv"
        val offers = loadOffers("$type:$id", type, id, force = false)
            ?: return@withContext ProviderResult.Error
        if (offers.items.isEmpty()) return@withContext ProviderResult.Unavailable
        ProviderResult.Available(organize(offers, liveInstalled()))
    }

    /**
     * Where to watch [title] in [REGION]; [installed] is this TV's package set (see [installedPackages]).
     * Cached in memory and on disk (72 h) and refreshed when stale; on failure a stale answer is served when
     * there is one. Suspends on IO; null only when TMDB was never reached for this title.
     */
    suspend fun availability(title: Title, installed: Set<String>, force: Boolean = false): Availability? =
        withContext(Dispatchers.IO) {
            loadOffers(title.key, title.type, title.id, force)?.let { organize(it, installed) }
        }

    /** Cached providers for [title] right now (never waits on the network), organized for the current [installed] set. */
    fun cachedAvailability(title: Title, installed: Set<String>): Availability? {
        val e = synchronized(offersCache) { offersCache[title.key] } ?: return null
        return organize(e.offers, installed)
    }

    /**
     * Full detail for [title] (logo, genres, pt-BR overview and where to watch) in one TMDB request, cached in
     * memory. Serves the cache while fresh (24 h) and as fallback on failure; offers saved on disk also give a
     * basic detail offline. Null when TMDB was never reached for this title. Seeds the providers caches.
     */
    suspend fun detail(title: Title, installed: Set<String>, force: Boolean = false): Detail? =
        withContext(Dispatchers.IO) { loadDetail(title, installed, force) }

    /** Cached detail right now, organized for the current [installed] set; null until loaded once. */
    fun cachedDetail(title: Title, installed: Set<String>): Detail? {
        val e = synchronized(detailCache) { detailCache[title.key] } ?: return null
        return view(e, installed)
    }

    private fun view(e: DetailEntry, installed: Set<String>) =
        Detail(e.title, e.offers?.let { organize(it, installed) } ?: Availability())

    private fun loadOffers(key: String, type: String, id: Int, force: Boolean): Offers? {
        val now = System.currentTimeMillis()
        val cached = synchronized(offersCache) { offersCache[key] }
        if (!force && cached != null && now - cached.at < OFFERS_TTL) return cached.offers
        if (!force) {
            diskOffers(key, now)?.let { d ->
                synchronized(offersCache) { offersCache[key] = OffersEntry(d.offers, d.at) }
                return d.offers
            }
        }
        if (!force && (failedUntil[key] ?: 0L) > now) return cached?.offers
        if (!enabled) return cached?.offers ?: diskOffers(key, now, allowStale = true)?.offers
        val lock = keyLocks.computeIfAbsent(key) { Any() }
        synchronized(lock) {
            val t = System.currentTimeMillis()
            val again = synchronized(offersCache) { offersCache[key] }
            if (!force && again != null && t - again.at < OFFERS_TTL) return again.offers
            if (!force) {
                diskOffers(key, t)?.let { d ->
                    synchronized(offersCache) { offersCache[key] = OffersEntry(d.offers, d.at) }
                    return d.offers
                }
            }
            if (!force && (failedUntil[key] ?: 0L) > t) return again?.offers
            val text = tmdb("$type/$id/watch/providers?language=$LANG")
            val offers = text?.let { parseOffers(it, REGION) }
            if (offers == null) {
                failedUntil[key] = System.currentTimeMillis() + FAIL_TTL
                return again?.offers ?: diskOffers(key, t, allowStale = true)?.offers
            }
            failedUntil.remove(key)
            storeOffers(key, offers, System.currentTimeMillis())
            return offers
        }
    }

    private fun loadDetail(title: Title, installed: Set<String>, force: Boolean): Detail? {
        val key = title.key
        val failKey = "d:$key"
        val now = System.currentTimeMillis()
        val cached = synchronized(detailCache) { detailCache[key] }
        if (!force && cached != null && now - cached.at < DETAILS_TTL) return view(cached, installed)
        if (!force && (failedUntil[failKey] ?: 0L) > now) return cached?.let { view(it, installed) }
        if (!enabled) {
            val c = cached?.let { view(it, installed) }
            if (c != null) return c
            val d = diskOffers(key, now, allowStale = true) ?: return null
            return Detail(title, organize(d.offers, installed))
        }
        val lock = keyLocks.computeIfAbsent(failKey) { Any() }
        synchronized(lock) {
            val again = synchronized(detailCache) { detailCache[key] }
            val t = System.currentTimeMillis()
            if (!force && again != null && t - again.at < DETAILS_TTL) return view(again, installed)
            if (!force && (failedUntil[failKey] ?: 0L) > t) return again?.let { view(it, installed) }
            val ratings = if (title.isMovie) "release_dates" else "content_ratings"
            val text = tmdb(
                "${title.type}/${title.id}?language=$LANG&append_to_response=images,watch/providers,$ratings" +
                    "&include_image_language=pt,en,null",
            )
            val first = text?.let { parseDetail(it, title) }
            if (first == null) {
                failedUntil[failKey] = System.currentTimeMillis() + FAIL_TTL
                if (again != null) return view(again, installed)
                // Offline, but where to watch is on disk: still show it with the card's title.
                val saved = synchronized(offersCache) { offersCache[key] }?.offers
                    ?: diskOffers(key, t, allowStale = true)?.offers
                return if (saved != null) Detail(title, organize(saved, installed)) else null
            }
            // pt-BR detail with no Latin title at all (e.g. "किंग"): ask TMDB in en-US for the Latin one ("King").
            val parsed = if (hasOnlyNonLatinLetters(first.title.title)) {
                val en = tmdb("${title.type}/${title.id}?language=en-US")
                if (en == null) first else parseDetail(text, title, english = en) ?: first
            } else first
            failedUntil.remove(failKey)
            val offers = parsed.offers
            if (offers != null) {
                failedUntil.remove(key)
                storeOffers(key, offers, System.currentTimeMillis())
            }
            val entry = DetailEntry(
                parsed.title,
                offers ?: synchronized(offersCache) { offersCache[key] }?.offers
                    ?: diskOffers(key, t, allowStale = true)?.offers ?: again?.offers,
                System.currentTimeMillis(),
            )
            synchronized(detailCache) { detailCache[key] = entry }
            return view(entry, installed)
        }
    }

    // ---- TMDB requests: throttled, 429-aware -----------------------------------------------------

    private val netLock = Any()
    private var nextSlot = 0L
    @Volatile private var pausedUntil = 0L

    /** Waits for this request's slot so calls start at least [MIN_GAP_MS] apart. */
    private fun awaitSlot() {
        val wait: Long
        synchronized(netLock) {
            val now = System.currentTimeMillis()
            val at = maxOf(now, nextSlot)
            nextSlot = at + MIN_GAP_MS
            wait = at - now
        }
        if (wait > 0) runCatching { Thread.sleep(wait) }
    }

    /**
     * GET a TMDB v3 path with the configured key (v3 key or v4 read token, like Tmdb). Returns the JSON text
     * or null on any failure. Requests are spaced by at least [MIN_GAP_MS]; a 429 pauses every request for
     * [RATE_LIMIT_PAUSE] (10 min) and returns null; 401/404 and other errors return null at once.
     * Blocking: call from an IO thread.
     */
    private fun tmdb(pathAndQuery: String): String? {
        val k = key
        if (k.isBlank()) return null
        if (System.currentTimeMillis() < pausedUntil) {
            Log.w(WATCHNOW_TAG, "TMDB paused after a 429")
            return null
        }
        awaitSlot()
        if (System.currentTimeMillis() < pausedUntil) {
            Log.w(WATCHNOW_TAG, "TMDB paused after a 429")
            return null
        }
        val v4 = k.startsWith("eyJ")
        val url = "https://api.themoviedb.org/3/$pathAndQuery" +
            (if (v4) "" else (if ('?' in pathAndQuery) "&" else "?") + "api_key=$k")
        val headers = if (v4) mapOf("Authorization" to "Bearer $k") else emptyMap()
        val r = runCatching { Http.call("GET", url, headers) }.getOrNull() ?: return null
        val code = r.first
        if (code == 200) return r.second
        if (code == 429) {
            pausedUntil = System.currentTimeMillis() + RATE_LIMIT_PAUSE
            Log.w(WATCHNOW_TAG, "TMDB rate limit (429): pausing for ${RATE_LIMIT_PAUSE / 60_000} min")
        } else if (code != 404) {
            Log.w(WATCHNOW_TAG, "TMDB returned $code on ${pathAndQuery.substringBefore('?')}")
        }
        return null
    }
}

// ---- Tiny JSON reader (pure Kotlin, no org.json: works in JUnit tests) --------------------------

@Suppress("UNCHECKED_CAST")
private fun Any?.jObj(): Map<String, Any?>? = this as? Map<String, Any?>
@Suppress("UNCHECKED_CAST")
private fun Any?.jArr(): List<Any?>? = this as? List<Any?>
private fun Any?.jStr(): String? = (this as? String)?.takeIf { it.isNotBlank() }
private fun Any?.jInt(): Int? = (this as? Double)?.toInt()
private fun Any?.jDouble(): Double? = this as? Double

internal object MiniJson {
    fun parse(text: String): Any? {
        val p = Parser(text)
        val v = p.value()
        p.skipWs()
        if (!p.end()) throw IllegalArgumentException("trailing data at ${p.pos}")
        return v
    }

    private class Parser(val s: String) {
        var pos = 0
        fun end() = pos >= s.length

        fun skipWs() {
            while (pos < s.length) {
                val c = s[pos]
                if (c == ' ' || c == '\n' || c == '\r' || c == '\t' || c == '\uFEFF') pos++ else break
            }
        }

        fun value(): Any? {
            skipWs()
            if (end()) throw IllegalArgumentException("unexpected end")
            return when (val c = s[pos]) {
                '{' -> obj()
                '[' -> arr()
                '"' -> str()
                't' -> literal("true", true)
                'f' -> literal("false", false)
                'n' -> literal("null", null)
                else -> if (c == '-' || c in '0'..'9') num() else throw IllegalArgumentException("unexpected '$c' at $pos")
            }
        }

        private fun literal(word: String, v: Any?): Any? {
            if (!s.startsWith(word, pos)) throw IllegalArgumentException("bad literal at $pos")
            pos += word.length
            return v
        }

        private fun num(): Double {
            val start = pos
            if (s[pos] == '-') pos++
            while (pos < s.length && s[pos].isDigit()) pos++
            if (pos < s.length && s[pos] == '.') {
                pos++
                while (pos < s.length && s[pos].isDigit()) pos++
            }
            if (pos < s.length && (s[pos] == 'e' || s[pos] == 'E')) {
                pos++
                if (pos < s.length && (s[pos] == '+' || s[pos] == '-')) pos++
                while (pos < s.length && s[pos].isDigit()) pos++
            }
            return s.substring(start, pos).toDoubleOrNull() ?: throw IllegalArgumentException("bad number at $start")
        }

        private fun str(): String {
            pos++ // opening quote
            val sb = StringBuilder()
            while (true) {
                if (end()) throw IllegalArgumentException("unterminated string")
                val c = s[pos++]
                when (c) {
                    '"' -> return sb.toString()
                    '\\' -> {
                        if (end()) throw IllegalArgumentException("unterminated escape")
                        when (val e = s[pos++]) {
                            '"' -> sb.append('"')
                            '\\' -> sb.append('\\')
                            '/' -> sb.append('/')
                            'b' -> sb.append('\b')
                            'f' -> sb.append('\u000C')
                            'n' -> sb.append('\n')
                            'r' -> sb.append('\r')
                            't' -> sb.append('\t')
                            'u' -> {
                                if (pos + 4 > s.length) throw IllegalArgumentException("bad unicode escape")
                                val code = s.substring(pos, pos + 4).toIntOrNull(16)
                                    ?: throw IllegalArgumentException("bad unicode escape")
                                sb.append(code.toChar())
                                pos += 4
                            }
                            else -> throw IllegalArgumentException("bad escape '\\$e'")
                        }
                    }
                    else -> sb.append(c)
                }
            }
        }

        private fun arr(): List<Any?> {
            pos++
            val out = ArrayList<Any?>()
            skipWs()
            if (!end() && s[pos] == ']') { pos++; return out }
            while (true) {
                out += value()
                skipWs()
                if (end()) throw IllegalArgumentException("unterminated array")
                when (s[pos]) {
                    ',' -> pos++
                    ']' -> { pos++; return out }
                    else -> throw IllegalArgumentException("expected , or ] at $pos")
                }
            }
        }

        private fun obj(): Map<String, Any?> {
            pos++
            val out = LinkedHashMap<String, Any?>()
            skipWs()
            if (!end() && s[pos] == '}') { pos++; return out }
            while (true) {
                skipWs()
                if (end() || s[pos] != '"') throw IllegalArgumentException("expected key at $pos")
                val key = str()
                skipWs()
                if (end() || s[pos] != ':') throw IllegalArgumentException("expected : at $pos")
                pos++
                out[key] = value()
                skipWs()
                if (end()) throw IllegalArgumentException("unterminated object")
                when (s[pos]) {
                    ',' -> pos++
                    '}' -> { pos++; return out }
                    else -> throw IllegalArgumentException("expected , or } at $pos")
                }
            }
        }
    }
}
