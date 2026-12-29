package dev.veil.launcher.data

import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import dev.veil.launcher.LauncherState
import dev.veil.launcher.MediaListener
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.MessageDigest
import java.util.concurrent.Executors
import kotlin.math.ceil

/**
 * Records what is played on YouTube (BirdyTV, the ad-free build, or the stock YouTube TV app) into
 * [LocalStore] so it shows up in Continue Watching. Reads the media session Android exposes while a
 * video plays: title, channel, position and length. The video id (for the thumbnail and to open the
 * video straight from Veil) isn't in the session, so the session title is searched on YouTube's
 * public search page (www.youtube.com/results?search_query=...) once per video.
 *
 * Privacy: that search sends the session title to YouTube. Only the title goes in the query; the
 * channel, position, history and any account data are never sent. If no result matches the title
 * confidently, the item simply stays without video id / deep link / thumbnail (it still opens the
 * YouTube app and keeps the player's own artwork, if any).
 */
object YouTubeWatcher {
    private const val TAG = "VeilYT"
    /** While playing, progress is saved at most this often (and always on pause/stop/title change). */
    private const val SAVE_EVERY_MS = 15_000L
    private const val TICK_MS = 5_000L

    private val handler = Handler(Looper.getMainLooper())
    private val sessions = HashMap<String, Track>()
    private val controllers = HashMap<String, MediaController>()
    private val resolver = Executors.newSingleThreadExecutor { r -> Thread(r, "veil-yt-search").apply { isDaemon = true } }
    private val resolving = HashSet<String>()
    private var started = false
    private var tickScheduled = false
    private var app: Context? = null

    private class Track(val token: String) {
        var sample: Sample? = null
        var lastSavedAt = 0L
        /** Title whose search lookup was already started from this session. */
        var resolveFor: String? = null
        var artFor: String? = null
        var art: Bitmap? = null
    }

    private data class Sample(
        val id: String, val title: String, val channel: String?,
        val durationMs: Long, val positionMs: Long, val playing: Boolean,
    )

    /** A callback bound to its controller, since one callback object can't tell which session called it. */
    private class Bound(val controller: MediaController) : MediaController.Callback() {
        override fun onPlaybackStateChanged(state: PlaybackState?) = handle(controller)
        override fun onMetadataChanged(metadata: MediaMetadata?) = handle(controller)
        override fun onSessionDestroyed() = destroyed(controller)
    }

    private val sessionsListener = MediaSessionManager.OnActiveSessionsChangedListener { list ->
        attach(list.orEmpty())
    }

    /** Starts watching YouTube's media sessions. Safe to call more than once; does nothing without the media permission. */
    fun ensureStarted(context: Context) {
        app = context.applicationContext
        if (started) return
        val msm = context.getSystemService(MediaSessionManager::class.java) ?: return
        try {
            msm.addOnActiveSessionsChangedListener(sessionsListener, ComponentName(context, MediaListener::class.java), handler)
            started = true
            attach(msm.getActiveSessions(ComponentName(context, MediaListener::class.java)))
        } catch (e: SecurityException) {
            Log.i(TAG, "no media session permission yet: ${e.message}")
        } catch (e: Exception) {
            Log.w(TAG, "couldn't watch media sessions", e)
        }
    }

    private fun attach(list: List<MediaController>) {
        val wanted = list.filter { it.packageName == LauncherState.BIRDY_PKG || it.packageName == LauncherState.STOCK_YT_PKG }
        // Let go of sessions that are gone or are not YouTube.
        val alive = wanted.map { it.sessionToken.toString() }.toSet()
        controllers.keys.filter { it !in alive }.forEach { tok ->
            val old = controllers.remove(tok)
            callbacks.remove(tok)?.let { cb -> old?.let { c -> runCatching { c.unregisterCallback(cb) } } }
            flushAndDrop(tok)
        }
        for (c in wanted) {
            val tok = c.sessionToken.toString()
            if (controllers.containsKey(tok)) continue
            controllers[tok] = c
            val cb = Bound(c)
            callbacks[tok] = cb
            runCatching { c.registerCallback(cb, handler) }
            handle(c)
        }
        scheduleTick()
    }

    private val callbacks = HashMap<String, Bound>()

    private fun destroyed(c: MediaController) {
        val tok = c.sessionToken.toString()
        controllers.remove(tok)
        callbacks.remove(tok)?.let { runCatching { c.unregisterCallback(it) } }
        flushAndDrop(tok)
    }

    private fun flushAndDrop(tok: String) {
        val tr = sessions.remove(tok) ?: return
        tr.sample?.let { save(tr, it) }
    }

    private fun scheduleTick() {
        if (tickScheduled || controllers.isEmpty() || !started) return
        tickScheduled = true
        handler.postDelayed({
            tickScheduled = false
            if (!started) return@postDelayed
            for (c in controllers.values.toList()) {
                val tr = sessions[c.sessionToken.toString()] ?: continue
                val s = tr.sample ?: continue
                if (s.playing && System.currentTimeMillis() - tr.lastSavedAt >= SAVE_EVERY_MS) handle(c)
            }
            if (controllers.isNotEmpty()) scheduleTick()
        }, TICK_MS)
    }

    private fun handle(c: MediaController) {
        val md = c.metadata ?: return
        val tok = c.sessionToken.toString()
        val tr = sessions.getOrPut(tok) { Track(tok) }
        val title = titleOf(md)?.trim().orEmpty()
        if (title.isEmpty()) return
        val channel = channelOf(md)?.trim()?.takeUnless { it.isEmpty() || it.equals(title, ignoreCase = true) }

        val ps = c.playbackState
        val state = ps?.state ?: PlaybackState.STATE_NONE
        val duration = md.getLong(MediaMetadata.METADATA_KEY_DURATION).coerceAtLeast(0L)
        val nowElapsed = SystemClock.elapsedRealtime()
        val raw = ps?.position ?: 0L
        val position = if (state == PlaybackState.STATE_PLAYING && ps != null) {
            val since = nowElapsed - ps.lastPositionUpdateTime
            val delta = if (since in 0..60_000L) (since * (ps.playbackSpeed.takeIf { it > 0f } ?: 1f)).toLong() else 0L
            raw + delta
        } else raw
        val clamped = if (duration > 0) position.coerceIn(0L, duration) else position.coerceAtLeast(0L)

        val active = state == PlaybackState.STATE_PLAYING || state == PlaybackState.STATE_PAUSED ||
            state == PlaybackState.STATE_BUFFERING || state == PlaybackState.STATE_FAST_FORWARDING ||
            state == PlaybackState.STATE_REWINDING || state == PlaybackState.STATE_SKIPPING_TO_NEXT ||
            state == PlaybackState.STATE_SKIPPING_TO_PREVIOUS
        val prev = tr.sample
        if (!active) {
            // Stopped: keep what was watched so far, then let the session go quiet.
            if (prev != null) { save(tr, prev); tr.sample = null }
            return
        }

        val id = idFor(title, channel)
        if (tr.artFor != id) {
            // The player's own artwork for this video, if it sends any (kept until a real thumbnail is found).
            tr.artFor = id
            tr.art = runCatching {
                md.getBitmap(MediaMetadata.METADATA_KEY_ART) ?: md.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
            }.getOrNull()
        }
        val s = Sample(id, title, channel, duration, clamped, state == PlaybackState.STATE_PLAYING)
        tr.sample = s
        if (prev != null && prev.id != s.id) {
            save(tr, prev)
            tr.lastSavedAt = 0L
        }
        val now = System.currentTimeMillis()
        val isNew = prev == null || prev.id != s.id
        if (!s.playing || isNew || now - tr.lastSavedAt >= SAVE_EVERY_MS) {
            save(tr, s)
            tr.lastSavedAt = now
        }
        if (tr.resolveFor != s.id) {
            tr.resolveFor = s.id
            resolveLater(s.id, s.title)
        }
    }

    /** Writes (or refreshes) this video in [LocalStore]. */
    private fun save(tr: Track, s: Sample) {
        val now = System.currentTimeMillis()
        val fraction = if (s.durationMs > 0) (s.positionMs.toFloat() / s.durationMs).coerceIn(0f, 0.98f) else null
        val existing = LocalStore.find(Sources.YOUTUBE, s.id)
        // Nothing meaningful changed (the same second of the same video): don't wake the launcher for nothing.
        if (existing != null && existing.title == s.title && existing.channel == s.channel &&
            (fraction == null || kotlin.math.abs(existing.progress - fraction) < 0.004f) &&
            kotlin.math.abs(existing.positionMs - s.positionMs) < 1_500L
        ) return
        val runtime = if (s.durationMs > 0) ceil(s.durationMs / 60_000.0).toInt().coerceAtLeast(1) else existing?.runtimeMin
        val base = LocalItem(
            source = Sources.YOUTUBE, id = s.id, title = s.title, isMovie = true,
            progress = fraction ?: existing?.progress ?: 0f,
            runtimeMin = runtime,
            category = "Vídeo",
            sortTime = now,
            channel = s.channel,
            positionMs = s.positionMs,
            durationMs = s.durationMs,
            updatedAt = now,
            line = s.channel ?: "YouTube",
            heroLine = "YouTube" + (s.channel?.let { " · $it" } ?: ""),
        )
        LocalStore.upsert(base)
        // No real thumbnail yet: use the player's own artwork for this video, if it sent one.
        val bmp = tr.art
        if (bmp != null && tr.artFor == s.id && existing?.thumb == null && existing?.videoId == null) {
            val uri = app?.let { LocalStore.saveArt(it, "yt_${s.id}.jpg", bmp) }
            if (uri != null) {
                LocalStore.update(Sources.YOUTUBE, s.id) { cur ->
                    if (cur.thumb != null || cur.videoId != null) null else cur.copy(thumb = uri)
                }
            }
        }
    }

    private fun titleOf(md: MediaMetadata): String? =
        md.getString(MediaMetadata.METADATA_KEY_TITLE)?.takeIf { it.isNotBlank() }
            ?: md.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE)?.takeIf { it.isNotBlank() }
            ?: md.getString(MediaMetadata.METADATA_KEY_DISPLAY_DESCRIPTION)?.takeIf { it.isNotBlank() }
            ?: md.getString("android.media.metadata.DESCRIPTION")?.takeIf { it.isNotBlank() }
            ?: md.keySet().firstNotNullOfOrNull { k ->
                // Any text that looks like a title (the YouTube TV app puts the video name in DESCRIPTION).
                md.getString(k)?.takeIf { it.isNotBlank() && !it.startsWith("http") && !it.startsWith("vnd.") }
            }

    private fun channelOf(md: MediaMetadata): String? =
        md.getString(MediaMetadata.METADATA_KEY_ARTIST)?.takeIf { it.isNotBlank() }
            ?: md.getString(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE)?.takeIf { it.isNotBlank() }
            ?: md.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST)?.takeIf { it.isNotBlank() }
            ?: md.getString(MediaMetadata.METADATA_KEY_ALBUM)?.takeIf { it.isNotBlank() }

    private fun idFor(title: String, channel: String?): String {
        val d = MessageDigest.getInstance("SHA-1").digest("${title.lowercase().trim()}|${channel?.lowercase()?.trim().orEmpty()}".toByteArray())
        return d.take(8).joinToString("") { "%02x".format(it) }
    }

    // ---- Video id lookup on YouTube's public search page, run once per title ----
    // Privacy: the search query is the session title only (never the channel or anything else).

    private fun resolveLater(id: String, title: String) {
        synchronized(resolving) { if (!resolving.add(id)) return }
        resolver.execute {
            try {
                val vid = searchVideoId(title)
                if (vid != null) {
                    LocalStore.update(Sources.YOUTUBE, id) { cur ->
                        if (cur.videoId != null) null else cur.copy(
                            videoId = vid,
                            deepLink = "vnd.youtube://watch?v=$vid",
                            thumb = "https://i.ytimg.com/vi/$vid/mqdefault.jpg",
                            backdrop = "https://i.ytimg.com/vi/$vid/maxresdefault.jpg",
                        )
                    }
                }
            } catch (_: Exception) {
                Log.w(TAG, "video ID lookup failed")
            } finally {
                synchronized(resolving) { resolving.remove(id) }
            }
        }
    }

    /**
     * Searches YouTube for [title] (the only session data sent) and returns the id of the result whose
     * title confidently matches; null when nothing matches well enough, so no random video is picked.
     */
    private fun searchVideoId(title: String): String? = pickVideoId(title, scrapeSearch(title))

    /** Fetches YouTube's search page for [query] and returns its first results as (videoId, title) pairs. */
    private fun scrapeSearch(query: String): List<Pair<String, String>> {
        val q = URLEncoder.encode(query, "UTF-8")
        val c = URL("https://www.youtube.com/results?search_query=$q&hl=pt-BR&gl=BR").openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 8_000
            c.readTimeout = 10_000
            c.setRequestProperty("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0 Safari/537.36")
            c.setRequestProperty("Accept-Language", "pt-BR,pt;q=0.9,en;q=0.6")
            if (c.responseCode !in 200..299) return emptyList()
            val html = c.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            val ids = Regex("\"videoRenderer\":\\{\"videoId\":\"([A-Za-z0-9_-]{11})\"").findAll(html).toList()
            val tre = Regex("\"title\":\\{\"runs\":\\[\\{\"text\":\"((?:[^\"\\\\]|\\\\.)*)\"")
            val out = ArrayList<Pair<String, String>>()
            for (m in ids.take(6)) {
                val vid = m.groupValues[1]
                val after = html.substring(m.range.last, minOf(html.length, m.range.last + 4_000))
                val tm = tre.find(after) ?: continue
                val raw = tm.groupValues[1]
                val text = runCatching { JSONObject("{\"t\":\"$raw\"}").getString("t") }.getOrDefault(raw)
                out += vid to text
            }
            return out
        } finally {
            c.disconnect()
        }
    }
}

/** Lowest [titleScore] trusted as the same video; below it the lookup gives up instead of guessing. */
internal const val MIN_VIDEO_TITLE_SCORE = 50.0

/** Lowercases and turns runs of punctuation, symbols and emoji into one space, so titles compare word by word. */
private fun normTitle(s: String): String = s.lowercase()
    .replace(Regex("[^\\p{L}\\p{N}]+"), " ").trim()

/**
 * Match score (0..100) of a search result title against the title playing on the TV.
 * Exact = 100; one title starts with the other (word boundary) = 70; one whole-word title is contained
 * in the other = 45 + up to 45 for the share of the session title's words (3+ letters) present in the
 * result; otherwise only that share (up to 45). Pure Kotlin, no Android.
 */
internal fun titleScore(resultTitle: String, sessionTitle: String): Double {
    val have = normTitle(resultTitle)
    val want = normTitle(sessionTitle)
    if (have.isEmpty() || want.isEmpty()) return 0.0
    if (have == want) return 100.0
    if (have.startsWith("$want ") || want.startsWith("$have ")) return 70.0
    val haveWords = have.split(' ')
    val words = want.split(' ').filter { it.length > 2 }
    val overlap = if (words.isEmpty()) 0.0 else words.count { it in haveWords } * 45.0 / words.size
    val contained = " $have ".contains(" $want ") || " $want ".contains(" $have ")
    return (if (contained) 45.0 else 0.0) + overlap
}

/**
 * Picks the video id of the result whose title confidently matches [title], or null if none does.
 * [results] are (videoId, resultTitle) pairs in YouTube's order. Pure Kotlin, no Android: JUnit-testable.
 */
internal fun pickVideoId(title: String, results: List<Pair<String, String>>): String? {
    val want = normTitle(title)
    if (want.isEmpty()) return null
    var bestId: String? = null
    var bestScore = 0.0
    for ((id, resultTitle) in results) {
        if (id.isEmpty()) continue
        val s = titleScore(resultTitle, want)
        if (s > bestScore) { bestScore = s; bestId = id }
    }
    return if (bestScore >= MIN_VIDEO_TITLE_SCORE) bestId else null
}
