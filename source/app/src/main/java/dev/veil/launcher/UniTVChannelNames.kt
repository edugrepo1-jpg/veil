package dev.veil.launcher

import java.text.Normalizer

/**
 * Pure text/channel-name helpers used by UniTVSync. No Android dependencies live here, so the
 * matching rules can be unit tested on a plain JVM without loading UniTVSync (whose state needs
 * a main looper and Compose).
 */

private val MARKS = Regex("\\p{M}+")
private val NON_ALNUM = Regex("[^a-z0-9]+")

/** Words marking a news/spin-off channel; only used to break ties between partial channel matches. */
private val NEWS_WORDS = setOf("news", "noticia", "noticias", "jornal", "jornalismo", "24h", "24hs")

/** Lowercase, accents and punctuation stripped: "Solo Leveling" → "solo leveling". */
internal fun ascii(s: String): String =
    Normalizer.normalize(s, Normalizer.Form.NFD).replace(MARKS, "").lowercase()

/** Stable id part for a title / channel name. */
internal fun keyOf(s: String): String = ascii(s).replace(NON_ALNUM, " ").trim()

/**
 * Picks the best channel label in [candidates] for [requested]:
 *
 *  1. An exact normalized match (`keyOf(candidate) == keyOf(requested)`) wins immediately.
 *  2. Otherwise a candidate only qualifies if it contains the requested words as a contiguous
 *     whole-word phrase (so "SBT" doesn't match "SBTHD" or "SBT HD" reversed).
 *  3. Qualifying partial matches are ranked by, in order:
 *       a. fewer extra words (word count of candidate − word count of request);
 *       b. candidate without a news word (`news`, `noticia(s)`, `jornal`, `jornalismo`, `24h(s)`)
 *          before one with it;
 *       c. shorter normalized key (e.g. a quality/affiliate suffix like "HD" or a regional name
 *          over a longer name);
 *       d. original order in [candidates] for remaining ties.
 *
 * Returns the winning label exactly as it appears in [candidates], or null when nothing matches.
 */
internal fun matchChannelName(requested: String, candidates: List<String>): String? {
    val want = keyOf(requested).split(' ').filter { it.isNotEmpty() }
    if (want.isEmpty()) return null
    val wantKey = want.joinToString(" ")
    var best: String? = null
    var bestExtra = Int.MAX_VALUE
    var bestNews = Int.MAX_VALUE
    var bestLen = Int.MAX_VALUE
    for (raw in candidates) {
        val key = keyOf(raw)
        if (key.isEmpty()) continue
        if (key == wantKey) return raw
        val words = key.split(' ')
        if (words.size < want.size) continue
        val containsPhrase = (0..words.size - want.size).any { at ->
            want.indices.all { words[at + it] == want[it] }
        }
        if (!containsPhrase) continue
        val extra = words.size - want.size
        val news = if (words.any { it in NEWS_WORDS }) 1 else 0
        val len = key.length
        val better = best == null ||
            extra < bestExtra ||
            (extra == bestExtra && news < bestNews) ||
            (extra == bestExtra && news == bestNews && len < bestLen)
        if (better) {
            best = raw
            bestExtra = extra
            bestNews = news
            bestLen = len
        }
    }
    return best
}

/**
 * A cached winner remains the target while scrolling. An exact visible match can correct a stale
 * cached label, but a similar label on the current page cannot override it.
 */
internal fun chooseChannelLabel(requested: String, cachedBest: String?, visible: List<String>): String? {
    if (cachedBest == null) return matchChannelName(requested, visible)
    val requestedKey = keyOf(requested)
    if (keyOf(cachedBest) == requestedKey) return cachedBest
    return visible.firstOrNull { keyOf(it) == requestedKey } ?: cachedBest
}

/** A catalog card can switch quality, but never station, region, or programming. */
internal fun chooseCatalogChannelLabel(requested: String, channelId: String, visible: List<String>): String? =
    visible.firstOrNull { keyOf(it) == keyOf(requested) }
        ?: visible.firstOrNull { dev.veil.launcher.ui.liveChannelId(it) == channelId }

/** Merge a visible page without dropping saved channels or rebuilding the index on duplicate pages. */
internal fun mergeObservedChannels(saved: List<String>, visible: List<String>): List<String> {
    if (visible.isEmpty()) return saved
    return normalizeChannelList(saved + visible)
}

private val CHANNEL_24H = Regex("""\b24\s*(?:h|hs|horas)\b""", RegexOption.IGNORE_CASE)

internal fun is24hChannel(name: String): Boolean = CHANNEL_24H.containsMatchIn(name)

/** True when [actual] alone is a match for [requested] under the same rules as [matchChannelName]. */
internal fun channelNameMatches(requested: String, actual: String): Boolean =
    matchChannelName(requested, listOf(actual)) != null

private val CONTROL_CHARS = Regex("[\\u0000-\\u001f\\u007f]")
private val SPACES = Regex("[\\s\\u00a0]+")
private const val MAX_CHANNEL_LABEL_LENGTH = 80

/**
 * Cleans a raw list of channel labels read from UniTV's list: collapses spaces, drops empty labels,
 * labels without any letter/digit (e.g. "-") and absurdly long strings (junk), then removes
 * duplicates by normalized key (case/accent/punctuation insensitive) and preserves input order.
 * Pure, no Android.
 */
internal fun normalizeChannelList(raw: List<String>): List<String> {
    val out = ArrayList<String>()
    val seen = HashSet<String>()
    for (r in raw) {
        val name = SPACES.replace(CONTROL_CHARS.replace(r, " "), " ").trim()
        if (name.isEmpty() || name.length > MAX_CHANNEL_LABEL_LENGTH) continue
        val key = keyOf(name)
        if (key.isEmpty()) continue
        if (seen.add(key)) out.add(name)
    }
    return out
}

/** Parses a newline-separated list stored in preferences (e.g. `live_channels`, `channels24`). Pure. */
internal fun parseChannelList(raw: String?): List<String> =
    normalizeChannelList(raw?.lineSequence()?.toList().orEmpty())
