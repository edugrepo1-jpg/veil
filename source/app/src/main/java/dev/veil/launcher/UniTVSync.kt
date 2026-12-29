package dev.veil.launcher

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.graphics.Path
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.Toast
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dev.veil.launcher.data.WatchItem
import dev.veil.launcher.data.LocalItem
import dev.veil.launcher.data.LocalStore
import dev.veil.launcher.data.LocalWatch
import dev.veil.launcher.data.Service
import dev.veil.launcher.data.Sources

/**
 * UniTV keeps its history and live channel list only inside the UniTV app (not on this TV's storage
 * we can read), so Veil looks at what UniTV shows, from inside [HomeButtonService]:
 *
 *  - Live channels: while UniTV is in front and a channel is playing, its name (mTvChannel) is read
 *    every 1.5 s and the time watched is added up per channel (kept for the "Ao vivo" screen, not in
 *    Continue Watching).
 *  - Full channel list: the same list scan walks UniTV's channel list from top to bottom, saves every
 *    distinct label in [liveChannels] and refreshes it automatically after [LIVE_CHANNELS_TTL_MS] while
 *    Home is idle.
 *  - History: after UniTV was used and Veil has sat idle on Home for a few seconds, Veil quietly opens
 *    UniTV, taps Meus Registros → Histórico, scrolls the grid, reads every title ("… Temp.N" +
 *    "Assistiu até o episódio N" / "Assistiu até o HH:MM:SS") and comes back. Any remote key stops it
 *    and returns to Veil at once.
 *
 * Everything runs on the main thread (accessibility calls are quick and the sync is just a few taps).
 */
object UniTVSync {
    private const val TAG = "VeilUniTV"
    private const val PKG = LauncherState.UNITV_PKG
    private const val ID_CHANNEL = "$PKG:id/mTvChannel"
    private const val ID_FULLSCREEN_CHANNEL = "$PKG:id/mChannelName"
    private const val ID_CHANNEL_LIST = "$PKG:id/mLvChannelList"
    private const val ID_CHANNEL_NAME = "$PKG:id/mTvChannelName"
    private const val ID_CHANNEL_NUMBER = "$PKG:id/mTvNumber"
    private const val ID_TABS = "$PKG:id/mGridTab"
    private const val ID_RECORDS = "$PKG:id/mImgRecords"
    private const val ID_RB_HISTORY = "$PKG:id/mRbHistory"
    private const val ID_GRID = "$PKG:id/mGridView"
    private const val ID_NAME = "$PKG:id/tvVideoName"
    private const val ID_UPDATE = "$PKG:id/tvUpdateNum"
    private const val ID_TOTAL = "$PKG:id/mTotalText"

    private const val PREFS = "veil_unitv"
    private const val POLL_MS = 1_500L
    private const val STEP_MS = 350L
    /** A channel has to stay on this long in one go to count as watched. */
    private const val MIN_STRETCH_MS = 15_000L
    /** While a channel keeps playing, its accumulated time is saved every this many ms. */
    private const val FLUSH_EVERY_MS = 15_000L
    /** How long after leaving UniTV a sync may wait at the latest (it normally runs as soon as Veil is idle). */
    private const val MIN_RETRY_GAP_MS = 60_000L
    private const val HOME_QUIET_MS = 40_000L
    /** How long the cached full live channel list stays fresh before the background refresh runs (6 h). */
    private const val LIVE_CHANNELS_TTL_MS = 6 * 60 * 60 * 1000L
    /** Minimum gap between background refresh attempts (success or failure), so a broken scan never loops. */
    private const val LIVE_CHANNELS_RETRY_MS = 30 * 60 * 1000L

    private enum class Step { IDLE, LAUNCHING, FIND_RECORDS, OPEN_HISTORY, READ_GRID, SCROLLING, OPEN_ITEM, FIND_CHANNEL, VERIFY_CHANNEL }

    /** Non-null while [Step.FIND_CHANNEL] walks UniTV's live channel list for a scan (24h list or full list). */
    private enum class ScanMode { NONE, CHANNELS_24H, ALL_CHANNELS }

    private data class TitleTarget(val id: String, val name: String)
    private var titleTarget: TitleTarget? = null
    private var tappedItem = false

    private data class ChannelTarget(val name: String, val cachedBest: String?, val returnToLive: Boolean)
    private var channelTarget: ChannelTarget? = null
    /** Label from UniTV's channel list that is the target / was tapped, used to verify playback. */
    private var channelPicked: String? = null
    private var scanMode = ScanMode.NONE
    private var scanFromTop = false
    private var topWait = 0
    private var nextChannelScan = 0L
    private val seenChannels24 = linkedSetOf<String>()
    private val seenChannels = linkedSetOf<String>()
    /**
     * True while Veil opened UniTV by itself (background history sync or live-list refresh) and has not
     * returned to Veil yet. While set, UniTV being in front is not a user visit: `used` is not marked,
     * no channel time is counted, and a screen-on still showing UniTV sends the TV back Home cleanly.
     */
    private var autoVisit = false
    private val channel24Pattern = Regex("""\b24\s*(?:h|hs|horas)\b""", RegexOption.IGNORE_CASE)
    var channels24 by mutableStateOf<List<String>>(emptyList())
        private set

    /** Complete live channel list of UniTV in its own order; refreshed in the background (see [LIVE_CHANNELS_TTL_MS]). */
    var liveChannels by mutableStateOf<List<String>>(emptyList())
        private set
    private var liveChannelsAt = 0L

    private val handler = Handler(Looper.getMainLooper())
    private var svc: HomeButtonService? = null
    private var app: Context? = null
    private var prefs: SharedPreferences? = null

    // ---- Passive tracking (foreground + live channel) ----
    private var foreground = false
    private var channel: String? = null
    private var chSince = 0L
    private var chFlushed = 0L

    // ---- History sync ----
    private var step = Step.IDLE
    private var stepAt = 0L
    private var scraped = LinkedHashMap<String, LocalItem>()
    private var scrapedTotal = -1
    private var tappedRecords = false
    private var tappedHistory = false
    private var lastPrint = ""
    private var unchanged = 0
    private var scrolls = 0

    // ---- Wiring from the service ----

    fun attach(service: HomeButtonService) {
        svc = service
        app = service.applicationContext
        prefs = app!!.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val p = prefs
        channels24 = parseChannelList(p?.getString("channels24", null)).take(12)
        liveChannels = parseChannelList(p?.getString("live_channels", null))
        liveChannelsAt = p?.getLong("live_channels_at", 0L) ?: 0L
        handler.removeCallbacks(poll)
        // One look at the window that is up right now (covers UniTV already open when the service
        // connects). After that, the poll only runs while UniTV is in front.
        handler.post { if (svc === service) runCatching { observe() }.onFailure { Log.w(TAG, "attach observe failed", it) } }
        Log.i(TAG, "attached")
    }

    fun detach(service: HomeButtonService) {
        if (svc !== service) return
        svc = null
        titleTarget = null
        channelTarget = null
        channelPicked = null
        scanMode = ScanMode.NONE
        autoVisit = false
        handler.removeCallbacks(poll)
        handler.removeCallbacks(stepper)
        if (step != Step.IDLE) {
            step = Step.IDLE
            prefs?.edit()?.putBoolean("want", false)?.apply()
        }
        commitChannel()
        foreground = false
    }

    /**
     * Screen off while UniTV is up: stop the 1.5 s poll (no wakeups), flush the channel time and treat
     * it as leaving UniTV cleanly. A running background sync is cancelled like [fail]/[onRemoteKey]
     * (partial scrape saved, retried after the next UniTV use); a requested shortcut is just dropped.
     */
    fun onScreenOff() {
        handler.removeCallbacks(poll)
        if (step != Step.IDLE) {
            if (titleTarget != null || channelTarget != null || scanMode != ScanMode.NONE) {
                stopRequestedOpen()
            } else {
                Log.i(TAG, "sync: cancelled by screen off")
                step = Step.IDLE
                handler.removeCallbacks(stepper)
                if (scraped.isNotEmpty()) LocalStore.saveUniTvHistory(scraped.values.toList(), complete = false)
                prefs?.edit()?.putBoolean("want", false)?.putBoolean("used", false)
                    ?.putLong("last_try", System.currentTimeMillis())?.apply()
            }
        }
        // Leaving UniTV (foreground → background): flags history sync as wanted if UniTV was used. An
        // interrupted automatic visit keeps autoVisit so screen-on can return to Veil without marking used.
        markUnitvBackground(screenOff = true)
        commitChannel()
        titleTarget = null
        channelTarget = null
        channelPicked = null
        scanMode = ScanMode.NONE
    }

    /** Screen on again: if UniTV is still the app in front, resume polling (called by the service). */
    fun onScreenOn() {
        val s = svc ?: return
        handler.post {
            if (svc !== s) return@post
            runCatching { observe() }.onFailure { Log.w(TAG, "screen-on observe failed", it) }
            if (!autoVisit || step != Step.IDLE) return@post
            if (foreground) {
                // Still on UniTV because of an automatic visit interrupted by screen-off: leave cleanly
                // instead of turning it into a user visit (used/want) or starting a history sync.
                Log.i(TAG, "auto visit: returning to Veil after screen on")
                handler.removeCallbacks(poll)
                autoVisit = false
                s.goHome()
            } else {
                autoVisit = false
            }
        }
    }

    // ---- Passive poll: every 1.5 s while UniTV is in front, look at what it is showing ----

    /**
     * Called by [HomeButtonService] on every window change. The poll only runs while UniTV is the app
     * in front: entering UniTV starts it, any other app coming to the front stops it right away.
     */
    fun onWindowChanged(pkg: String?) {
        if (svc == null) return
        if (pkg == PKG) markUnitvForeground() else markUnitvBackground()
    }

    private fun startPolling() {
        handler.removeCallbacks(poll)
        handler.postDelayed(poll, POLL_MS)
    }

    private fun markUnitvForeground() {
        if (foreground) return
        foreground = true
        // Automatic visits (background history sync / live-list refresh) are not user usage: don't flag
        // UniTV as "used", so leaving doesn't queue a history sync the user didn't ask for.
        if (!autoVisit) prefs?.edit()?.putBoolean("used", true)?.apply()
        startPolling()
    }

    /** True while the automatic full channel-list scan (triggered by TTL) is running. */
    private fun backgroundChannelScan(): Boolean =
        step != Step.IDLE && scanMode == ScanMode.ALL_CHANNELS && titleTarget == null && channelTarget == null

    private fun markUnitvBackground(screenOff: Boolean = false) {
        if (!foreground) return
        foreground = false
        handler.removeCallbacks(poll)
        // Back from UniTV to another app (usually Veil): its history may have changed.
        if (step == Step.IDLE) {
            if (autoVisit) {
                // An automatic visit is not user usage; screen-off keeps the marker for onScreenOn.
                if (!screenOff) autoVisit = false
            } else {
                onLeftUnitv()
            }
        }
        commitChannel()
    }

    private val poll = object : Runnable {
        override fun run() {
            if (svc == null || !foreground) return
            handler.postDelayed(this, POLL_MS)
            runCatching { observe() }.onFailure { Log.w(TAG, "observe failed", it) }
        }
    }

    private fun observe() {
        val s = svc ?: return
        if (!s.getSystemService(PowerManager::class.java).isInteractive) return
        val root = runCatching { s.rootInActiveWindow }.getOrNull() ?: return
        val pkg = root.packageName?.toString()
        if (pkg == PKG) {
            markUnitvForeground()
            if (step == Step.IDLE && !autoVisit) {
                val ch = currentChannel(root)
                if (!ch.isNullOrEmpty()) trackChannel(ch) else commitChannel()
            } else commitChannel()
        } else {
            markUnitvBackground()
        }
    }

    private fun onLeftUnitv() {
        val p = prefs ?: return
        if (p.getBoolean("used", false)) {
            p.edit().putBoolean("want", true).putBoolean("used", false).apply()
            Log.i(TAG, "UniTV was used: history sync wanted")
        }
    }

    private fun trackChannel(name: String) {
        val now = SystemClock.elapsedRealtime()
        if (name != channel) {
            commitChannel()
            channel = name
            chSince = now
            chFlushed = 0L
            return
        }
        val total = now - chSince
        if (total >= MIN_STRETCH_MS && total - chFlushed >= FLUSH_EVERY_MS) {
            val delta = total - chFlushed
            chFlushed = total
            addChannelTime(name, delta)
        }
    }

    /** Adds this channel stretch's watch time (if it lasted long enough) and forgets the channel. */
    private fun commitChannel() {
        val name = channel ?: return
        val now = SystemClock.elapsedRealtime()
        val total = now - chSince
        channel = null
        chSince = 0L
        if (total >= MIN_STRETCH_MS) {
            val delta = total - chFlushed
            chFlushed = 0L
            if (delta > 0) addChannelTime(name, delta)
        } else {
            chFlushed = 0L
        }
    }

    private fun addChannelTime(name: String, deltaMs: Long) {
        val now = System.currentTimeMillis()
        val id = "ch:${keyOf(name)}"
        val base = LocalItem(
            source = Sources.UNITV, id = id, title = name, isMovie = true,
            category = "Canal", watchMs = deltaMs, sortTime = now, updatedAt = now,
        )
        LocalStore.upsertOrUpdate(Sources.UNITV, id, LocalWatch.channelLine(base)) { cur ->
            LocalWatch.channelLine(cur.copy(watchMs = cur.watchMs + deltaMs, sortTime = now, updatedAt = now))
        }
        Log.i(TAG, "live channel +${deltaMs / 1000}s")
    }

    // ---- History sync: starts when Veil Home has been idle for a few seconds after UniTV was used ----

    /**
     * Called from Veil Home's idle loop (every 5 s). Starts the UniTV history sync when it's due,
     * otherwise refreshes the full live channel list when its cache is older than [LIVE_CHANNELS_TTL_MS].
     * History goes first; the channel refresh runs on the next idle tick (or after [LIVE_CHANNELS_RETRY_MS]
     * if a previous attempt failed). The refresh uses its own `live_channels_at` / `live_channels_try`
     * keys, so it never consumes `want`, `used` or `last_sync` from the history sync.
     */
    fun maybeSync(state: LauncherState) {
        val s = svc ?: return
        val p = prefs ?: return
        if (step != Step.IDLE) return
        if (state.service != Service.LOCAL) return
        if (!state.homeIdle(HOME_QUIET_MS)) return
        val now = System.currentTimeMillis()
        val wantHistory = p.getBoolean("want", false) &&
            now - p.getLong("last_try", 0L) >= MIN_RETRY_GAP_MS
        val liveAt = maxOf(liveChannelsAt, p.getLong("live_channels_at", 0L))
        val wantLiveList = now - liveAt > LIVE_CHANNELS_TTL_MS &&
            now - p.getLong("live_channels_try", 0L) >= LIVE_CHANNELS_RETRY_MS
        if (!wantHistory && !wantLiveList) return
        if (!installed(s)) {
            if (p.getBoolean("want", false)) p.edit().putBoolean("want", false).apply()
            return
        }
        // Only when Veil really is what's on screen right now.
        val root = runCatching { s.rootInActiveWindow }.getOrNull()
        if (root?.packageName?.toString() != s.packageName) return
        autoVisit = true
        if (wantHistory) {
            startSync(s)
        } else {
            prefs?.edit()?.putLong("live_channels_try", now)?.apply()
            startSync(s, ScanMode.ALL_CHANNELS)
        }
    }

    private fun installed(s: AccessibilityService): Boolean =
        runCatching { s.packageManager.getPackageInfo(PKG, 0); true }.getOrDefault(false)

    fun openTitle(item: WatchItem): Boolean {
        val service = svc ?: return false
        val id = item.serviceId ?: return false
        if (step != Step.IDLE) return false
        autoVisit = false
        titleTarget = TitleTarget(id, item.title)
        startSync(service)
        return true
    }

    fun openChannel(title: String, returnToLive: Boolean = false): Boolean {
        val service = svc ?: return false
        if (step != Step.IDLE) return false
        val wanted = clean(title)
        if (wanted.isEmpty()) return false
        // No fixed channel names or numbers: match by name. When the cached full list is available,
        // pick the global best label from it (so e.g. "Globo" skips "Globo News" even if News shows up
        // on the first page) and scroll until that exact label is visible; otherwise fall back to the
        // visible list (exact first, then whole-word phrase ranking).
        autoVisit = false
        val cached = liveChannels.firstOrNull { it == wanted } ?: matchChannelName(wanted, liveChannels)
        channelTarget = ChannelTarget(wanted, cached, returnToLive)
        startSync(service)
        return true
    }

    fun refreshChannels24(): Boolean {
        val service = svc ?: return false
        if (step != Step.IDLE) return false
        autoVisit = false
        startSync(service, ScanMode.CHANNELS_24H)
        return true
    }

    private fun currentChannel(root: AccessibilityNodeInfo): String? =
        (findBy(root, ID_CHANNEL) ?: findBy(root, ID_FULLSCREEN_CHANNEL))?.text?.toString()?.let(::clean)

    /**
     * Starts a sync/interaction. [mode] is explicit so a normal (history/title) sync never inherits a
     * leftover scan mode.
     */
    private fun startSync(s: HomeButtonService, mode: ScanMode = ScanMode.NONE) {
        scanMode = mode
        step = Step.LAUNCHING
        stepAt = SystemClock.elapsedRealtime()
        scraped = LinkedHashMap()
        scrapedTotal = -1
        tappedRecords = false
        tappedHistory = false
        tappedItem = false
        scanFromTop = false
        topWait = 0
        nextChannelScan = 0L
        channelPicked = null
        seenChannels24.clear()
        seenChannels.clear()
        lastPrint = ""
        unchanged = 0
        scrolls = 0
        // The background live-list scan keeps its own throttle key; history/shortcut syncs use last_try.
        if (scanMode != ScanMode.ALL_CHANNELS) {
            prefs?.edit()?.putLong("last_try", System.currentTimeMillis())?.apply()
        }
        commitChannel()
        val launch = s.packageManager.getLeanbackLaunchIntentForPackage(PKG)
            ?: s.packageManager.getLaunchIntentForPackage(PKG)
        if (launch == null) { fail("not installed"); return }
        launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        Log.i(TAG, "sync: opening UniTV")
        try {
            s.startActivity(launch)
        } catch (e: Exception) {
            fail("couldn't start UniTV: ${e.message}")
            return
        }
        handler.removeCallbacks(stepper)
        handler.postDelayed(stepper, STEP_MS)
    }

    private val stepper = object : Runnable {
        override fun run() {
            if (step == Step.IDLE) return
            val s = svc ?: return
            handler.postDelayed(this, STEP_MS)
            runCatching { advance(s) }.onFailure { Log.w(TAG, "step $step failed", it); fail("error: ${it.message}") }
        }
    }

    private fun advance(s: HomeButtonService) {
        val now = SystemClock.elapsedRealtime()
        val root = runCatching { s.rootInActiveWindow }.getOrNull()
        val onUnitv = root?.packageName?.toString() == PKG
        when (step) {
            Step.IDLE -> {}
            Step.LAUNCHING -> {
                if (onUnitv) {
                    step = if (channelTarget != null || scanMode != ScanMode.NONE) Step.FIND_CHANNEL else Step.FIND_RECORDS
                    stepAt = now
                } else if (now - stepAt > 15_000L) fail("UniTV didn't come to the front")
            }
            Step.FIND_RECORDS -> {
                if (!onUnitv || root == null) {
                    if (now - stepAt > 15_000L) fail("left UniTV")
                    return
                }
                // Left on the records page from an earlier run? Go straight to it.
                if (findBy(root, ID_RB_HISTORY) != null) {
                    step = Step.OPEN_HISTORY
                    stepAt = now
                    return
                }
                val btn = findBy(root, ID_RECORDS)
                if (btn != null) {
                    val ok = clickNode(s, btn)
                    Log.i(TAG, "sync: records button clicked=$ok")
                    step = Step.OPEN_HISTORY
                    stepAt = now
                } else if (now - stepAt > 20_000L) fail("no records button on UniTV's screen")
            }
            Step.OPEN_HISTORY -> {
                if (!onUnitv || root == null) {
                    if (now - stepAt > 10_000L) fail("left UniTV")
                    return
                }
                val history = findBy(root, ID_RB_HISTORY)
                if (history?.isChecked == true) {
                    step = Step.READ_GRID
                    stepAt = now
                    return
                }
                if (history != null && !tappedHistory) {
                    tappedHistory = true
                    tapNode(s, history)
                    return
                }
                // UniTV 4.22 accepts ACTION_CLICK on the icon without always opening My Records.
                if (history == null && !tappedRecords && now - stepAt > 1_400L) {
                    val records = findBy(root, ID_RECORDS)
                    if (records != null) {
                        tappedRecords = true
                        Log.i(TAG, "sync: records touch dispatched=${tapNode(s, records)}")
                    }
                }
                if (now - stepAt > 10_000L) fail("history tab didn't open")
            }
            Step.READ_GRID -> {
                if (!onUnitv || root == null) {
                    if (now - stepAt > 8_000L) fail("left UniTV")
                    return
                }
                val grid = findBy(root, ID_GRID)
                if (grid == null || findBy(root, ID_RB_HISTORY)?.isChecked != true) {
                    if (now - stepAt > 12_000L) fail("no history grid")
                    return
                }
                findBy(root, ID_TOTAL)?.text?.toString()?.trim()?.toIntOrNull()?.let { scrapedTotal = it }
                val rows = rowsIn(grid)
                if (rows.isEmpty()) {
                    if (now - stepAt > 12_000L) fail("history list stayed empty")
                    return
                }
                val target = titleTarget
                for (row in rows) {
                    if (target?.id == row.item.id) {
                        tappedItem = tapNode(s, row.node.parent ?: row.node)
                        if (!tappedItem) clickNode(s, row.node)
                        step = Step.OPEN_ITEM
                        stepAt = now
                        return
                    }
                    scraped.putIfAbsent(row.item.id, row.item)
                }
                Log.i(TAG, "sync: read ${rows.size} visible, ${scraped.size}/$scrapedTotal known")
                val print = rows.joinToString("|") { it.item.id }
                if (print == lastPrint) unchanged++ else { unchanged = 0; lastPrint = print }
                when (historyReadResult(scrapedTotal, scraped.size, unchanged, scrolls)) {
                    HistoryReadResult.COMPLETE -> {
                        if (target == null) finish(complete = true) else fail("title not in history")
                        return
                    }
                    HistoryReadResult.PARTIAL -> {
                        if (target == null) finish(complete = false) else fail("title not in visible history")
                        return
                    }
                    HistoryReadResult.READ_NEXT -> Unit
                }
                // Next page.
                readGridScroll(s, grid)
                scrolls++
                step = Step.SCROLLING
                stepAt = now
            }
            Step.FIND_CHANNEL -> {
                if (scanMode == ScanMode.ALL_CHANNELS && !onUnitv && now - stepAt > 1_500L) {
                    fail("left UniTV during live channel scan")
                    return
                }
                if (onUnitv && root != null) findChannel(s, root, now)
                val timeout = when (scanMode) {
                    ScanMode.ALL_CHANNELS -> 120_000L
                    ScanMode.CHANNELS_24H -> 65_000L
                    ScanMode.NONE -> 45_000L
                }
                if (step == Step.FIND_CHANNEL && now - stepAt > timeout) {
                    finishChannelScan(s, complete = false, why = "timeout after ${timeout / 1000L}s")
                }
            }
            Step.VERIFY_CHANNEL -> {
                val target = channelTarget ?: return
                // Only the exact label we tapped counts as opened (not any channel that merely contains the name).
                val expected = channelPicked ?: target.name
                if (onUnitv && root != null && keyOf(currentChannel(root).orEmpty()) == keyOf(expected)) {
                    Log.i(TAG, "opened requested live channel")
                    stopRequestedOpen()
                    return
                }
                if (onUnitv && root != null && !tappedItem && now - stepAt > 1_400L) {
                    findBy(root, ID_CHANNEL_LIST)?.let { list ->
                        val visible = collectById(list, ID_CHANNEL_NAME).filter { it.isVisibleToUser }
                        val labels = channelLabels(visible)
                        val matched = chooseChannelLabel(target.name, target.cachedBest, labels)
                        val node = visible.firstOrNull {
                            matched != null && keyOf(clean(it.text?.toString().orEmpty())) == keyOf(matched)
                        }
                        if (node != null) { tappedItem = true; channelPicked = matched; tapNode(s, node) }
                    }
                }
                if (now - stepAt > 8_000L) fail("requested channel didn't open")
            }
            Step.OPEN_ITEM -> {
                val target = titleTarget ?: return
                if (onUnitv && root != null) {
                    val history = findBy(root, ID_RB_HISTORY)
                    val title = findBy(root, "$PKG:id/mTextTitle")?.text?.toString().orEmpty()
                    if (history == null && keyOf(title) == keyOf(target.name)) {
                        Log.i(TAG, "opened requested title")
                        stopRequestedOpen()
                        return
                    }
                    if (history != null && !tappedItem && now - stepAt > 1_400L) {
                        val grid = findBy(root, ID_GRID)
                        val row = grid?.let { rowsIn(it).firstOrNull { row -> row.item.id == target.id } }
                        if (row != null) {
                            tappedItem = true
                            tapNode(s, row.node.parent ?: row.node)
                        }
                    }
                }
                if (now - stepAt > 10_000L) fail("requested title didn't open")
            }
            Step.SCROLLING -> {
                if (now - stepAt < 1_000L) return
                step = Step.READ_GRID
                stepAt = now
            }
        }
    }

    private fun findChannel(s: HomeButtonService, root: AccessibilityNodeInfo, now: Long) {
        if (now < nextChannelScan) return
        nextChannelScan = now + if (scanMode != ScanMode.NONE) 475L else 650L
        val list = findBy(root, ID_CHANNEL_LIST)
        if (list == null) {
            findBy(root, ID_TABS)?.let { tabs ->
                collectById(tabs, "$PKG:id/mTextTitle").firstOrNull { it.text?.toString() == "TV" }
                    ?.let { if (!it.isSelected) clickNode(s, it) }
            }
            return
        }
        val target = channelTarget
        val visible = collectById(list, ID_CHANNEL_NAME).filter { it.isVisibleToUser }
        val labels = channelLabels(visible)
        val matched = target?.let { chooseChannelLabel(it.name, it.cachedBest, labels) }
        if (target != null) {
            // "Already playing" only when the current channel is the chosen target label (or the exact
            // requested name), not just any channel that contains the requested words.
            val current = currentChannel(root).orEmpty()
            val already = (matched != null && keyOf(current) == keyOf(matched)) ||
                keyOf(current) == keyOf(target.name)
            if (already) {
                Log.i(TAG, "requested live channel is already playing")
                stopRequestedOpen()
                return
            }
        }
        if (matched != null) {
            val found = visible.firstOrNull { keyOf(clean(it.text?.toString().orEmpty())) == keyOf(matched) }
            if (found != null) {
                // A dispatched gesture only confirms delivery. Verify playback and retry on the label if needed.
                channelPicked = matched
                clickNode(s, found)
                tappedItem = false
                step = Step.VERIFY_CHANNEL
                stepAt = now
                return
            }
        }
        if (labels.isEmpty()) return
        val firstNumber = collectById(list, ID_CHANNEL_NUMBER).firstNotNullOfOrNull {
            if (it.isVisibleToUser) it.text?.toString()?.toIntOrNull() else null
        }
        val fingerprint = "$firstNumber|${labels.joinToString("|")}"
        if (scanMode == ScanMode.ALL_CHANNELS) {
            // Full-list scan: never save a list recorded from the middle. Confirm channel 1 is on screen
            // before recording anything; if the list can't get back there, abort incomplete (keeps the
            // previous cache and backs off) instead of saving a partial/out-of-order list.
            if (!scanFromTop) {
                when {
                    firstNumber != null && firstNumber <= 1 -> {
                        scanFromTop = true
                        lastPrint = fingerprint
                        unchanged = 0
                    }
                    firstNumber == null -> {
                        topWait++
                        if (topWait <= 2) return
                        finishChannelScan(s, complete = false, why = "top not confirmed (no channel number)")
                        return
                    }
                    else -> {
                        unchanged = if (fingerprint == lastPrint) unchanged + 1 else 0
                        lastPrint = fingerprint
                        if (unchanged < 2 && scrollChannels(s, list, forward = false, forceGesture = unchanged > 0)) return
                        finishChannelScan(s, complete = false, why = "top not confirmed (stuck at channel $firstNumber)")
                        return
                    }
                }
            } else {
                unchanged = if (fingerprint == lastPrint) unchanged + 1 else 0
                // Keep tracking the last page seen: without this the scan never sees a repeated page
                // again (page 1 stays in lastPrint) and runs until the timeout instead of finishing.
                lastPrint = fingerprint
            }
            seenChannels.addAll(normalizeChannelList(labels))
            // Only a natural end (the last page repeats) counts as complete; timeout, a scroll that
            // couldn't be dispatched, or leaving UniTV keep the old list (see finishChannelScan).
            if (unchanged >= 2) {
                val canScrollForward = list.actionList.any { it.id == AccessibilityNodeInfo.ACTION_SCROLL_FORWARD }
                val complete = liveScanReachedEnd(canScrollForward, firstNumber, seenChannels.size, liveChannels.size)
                val reason = if (complete) "reached end of list" else "list stalled before end"
                finishChannelScan(s, complete, reason)
                return
            }
            if (!scrollChannels(s, list, forward = true, forceGesture = unchanged > 0)) {
                finishChannelScan(s, complete = false, why = "scroll forward failed")
            }
            return
        }
        // 24h scan and visible-list channel open: unchanged behaviour.
        seenChannels24.addAll(labels.filter { channel24Pattern.containsMatchIn(it) })
        if (scanMode == ScanMode.CHANNELS_24H && seenChannels24.size >= 8) {
            finishChannelScan(s)
            return
        }
        unchanged = if (fingerprint == lastPrint) unchanged + 1 else 0
        lastPrint = fingerprint
        if (!scanFromTop && firstNumber != null && firstNumber > 1) {
            if (unchanged < 2 && scrollChannels(s, list, forward = false, forceGesture = unchanged > 0)) return
        }
        if (!scanFromTop) {
            scanFromTop = true
            unchanged = 0
        }
        if (unchanged >= 2 || !scrollChannels(s, list, forward = true, forceGesture = unchanged > 0)) {
            finishChannelScan(s)
        }
    }

    /**
     * Ends a channel-list pass. For [ScanMode.ALL_CHANNELS] only a confirmed full pass ([complete] =
     * top confirmed + natural end of list) replaces [liveChannels]/`live_channels_at` and clears the
     * retry gap; anything else fails (keeps the previous cache and backs off via `live_channels_try`).
     */
    private fun finishChannelScan(s: HomeButtonService, complete: Boolean = false, why: String = "scan ended") {
        when (scanMode) {
            ScanMode.NONE -> {
                fail("channel not found in UniTV")
                return
            }
            ScanMode.CHANNELS_24H -> {
                if (seenChannels24.isEmpty()) {
                    fail("no channels marked 24h found")
                    return
                }
                channels24 = seenChannels24.take(12)
                prefs?.edit()?.putString("channels24", channels24.joinToString("\n"))?.apply()
                Log.i(TAG, "found ${channels24.size} 24h channels")
            }
            ScanMode.ALL_CHANNELS -> {
                if (!complete) {
                    fail("incomplete scan ($why)")
                    return
                }
                val full = normalizeChannelList(seenChannels.toList())
                if (full.isEmpty()) {
                    fail("no channels found in UniTV")
                    return
                }
                val now = System.currentTimeMillis()
                liveChannels = full
                liveChannelsAt = now
                prefs?.edit()?.putString("live_channels", full.joinToString("\n"))
                    ?.putLong("live_channels_at", now)?.putLong("live_channels_try", 0L)?.apply()
                Log.i(TAG, "live channel scan saved ${full.size} channels ($why)")
                autoVisit = false
            }
        }
        val returnToLive = scanMode == ScanMode.CHANNELS_24H
        stopRequestedOpen()
        if (returnToLive) returnToVeil(s, resumeScreen = true) else s.goHome()
    }

    private fun scrollChannels(
        s: AccessibilityService, list: AccessibilityNodeInfo, forward: Boolean, forceGesture: Boolean,
    ): Boolean {
        val action = if (forward) AccessibilityNodeInfo.ACTION_SCROLL_FORWARD else AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD
        if (!forceGesture && list.performAction(action)) return true
        val bounds = Rect()
        list.getBoundsInScreen(bounds)
        if (bounds.isEmpty) return false
        val top = bounds.top + bounds.height() * 0.08f
        val bottom = bounds.top + bounds.height() * 0.92f
        val x = bounds.exactCenterX()
        val path = Path().apply {
            moveTo(x, if (forward) bottom else top)
            lineTo(x, if (forward) top else bottom)
        }
        val gesture = GestureDescription.Builder().addStroke(GestureDescription.StrokeDescription(path, 0, 235)).build()
        return s.dispatchGesture(gesture, null, null)
    }

    /** Finishes the sync: saves what was read, leaves the records page and brings Veil back. */
    private fun finish(complete: Boolean) {
        val s = svc
        step = Step.IDLE
        handler.removeCallbacks(stepper)
        autoVisit = false
        LocalStore.saveUniTvHistory(scraped.values.toList(), complete)
        prefs?.edit()?.putBoolean("want", false)?.putBoolean("used", false)
            ?.putLong("last_sync", System.currentTimeMillis())?.apply()
        Log.i(TAG, "sync: finished, ${scraped.size} items (total=$scrapedTotal complete=$complete)")
        if (s != null) {
            s.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
            handler.postDelayed({ if (svc != null && step == Step.IDLE) svc?.goHome() }, 650L)
        }
    }

    /**
     * Stops the current interaction without touching [autoVisit]: an automatic visit must survive
     * screen-off so [onScreenOn] still knows UniTV was opened by Veil (not by the user). Every other
     * terminal path of an automatic visit clears the flag itself.
     */
    private fun stopRequestedOpen() {
        titleTarget = null
        channelTarget = null
        channelPicked = null
        scanMode = ScanMode.NONE
        step = Step.IDLE
        handler.removeCallbacks(stepper)
        scraped.clear()
    }

    private fun fail(why: String) {
        val s = svc
        val mode = scanMode
        if (titleTarget != null || channelTarget != null || mode != ScanMode.NONE) {
            if (mode == ScanMode.ALL_CHANNELS && titleTarget == null && channelTarget == null) {
                // Background live-list refresh failed/partial: no toast, keep the previous cache and the
                // history sync flags untouched, back off via live_channels_try.
                Log.w(TAG, "live channel scan failed (kept previous list): $why")
                autoVisit = false
                stopRequestedOpen()
                prefs?.edit()?.putLong("live_channels_try", System.currentTimeMillis())?.apply()
                if (s != null) returnToVeil(s, resumeScreen = false)
                return
            }
            val returnToLive = channelTarget?.returnToLive == true || mode == ScanMode.CHANNELS_24H
            val message = when {
                why == "not installed" -> "O UniTV não está instalado nesta TV."
                titleTarget != null -> "Não foi possível abrir o título pelo histórico do UniTV."
                mode == ScanMode.CHANNELS_24H -> "O Veil não encontrou canais identificados como 24h no UniTV."
                else -> "Não foi possível localizar o canal na lista do UniTV."
            }
            Log.w(TAG, "UniTV shortcut failed: $why")
            stopRequestedOpen()
            // Veil's own toast (white capsule, bottom centre) while a LauncherState is alive; the system
            // Toast is only a fallback when Veil is gone. The old system Toast leaked over the UI (F2).
            val veil = LauncherState.active
            when (shortcutFailureToast(veil != null, s != null)) {
                ShortcutFailureToast.VEIL -> veil?.showToast(message)
                ShortcutFailureToast.SYSTEM -> if (s != null) Toast.makeText(s, message, Toast.LENGTH_LONG).show()
                ShortcutFailureToast.NONE -> {}
            }
            // Don't leave the user stuck in UniTV when the requested title/channel couldn't be opened.
            if (s != null) returnToVeil(s, resumeScreen = returnToLive)
            return
        }
        Log.w(TAG, "sync failed: $why")
        if (scraped.isNotEmpty()) LocalStore.saveUniTvHistory(scraped.values.toList(), complete = false)
        step = Step.IDLE
        handler.removeCallbacks(stepper)
        autoVisit = false
        prefs?.edit()?.putBoolean("want", false)?.putBoolean("used", false)
            ?.putLong("last_try", System.currentTimeMillis())?.apply()
        if (s != null) handler.postDelayed({ if (svc != null && step == Step.IDLE) svc?.goHome() }, 400L)
    }

    private fun returnToVeil(s: HomeButtonService, resumeScreen: Boolean) {
        handler.postDelayed({
            if (svc === s && step == Step.IDLE && foreground) s.goHome(resumeScreen)
        }, 400L)
    }

    /**
     * A remote key while the sync runs: the user is back — keep what was read so far, stop, and bring
     * Veil back. Returns false when no sync is running (the key is none of our business then).
     */
    fun onRemoteKey(homePressed: Boolean = false): Boolean {
        if (step == Step.IDLE) return false
        if (backgroundChannelScan()) {
            // Automatic channel-list refresh: any key cancels it, backs off and returns to Veil.
            Log.i(TAG, "live channel scan: cancelled by remote key")
            autoVisit = false
            stopRequestedOpen()
            prefs?.edit()?.putLong("live_channels_try", System.currentTimeMillis())?.apply()
            if (!homePressed) handler.post { if (step == Step.IDLE) svc?.goHome() }
            return true
        }
        if (titleTarget != null || channelTarget != null || scanMode != ScanMode.NONE) {
            stopRequestedOpen()
            return false
        }
        Log.i(TAG, "sync: cancelled by remote key")
        step = Step.IDLE
        handler.removeCallbacks(stepper)
        autoVisit = false
        if (scraped.isNotEmpty()) LocalStore.saveUniTvHistory(scraped.values.toList(), complete = false)
        prefs?.edit()?.putBoolean("want", false)?.putBoolean("used", false)
            ?.putLong("last_try", System.currentTimeMillis())?.apply()
        if (!homePressed) handler.post { if (step == Step.IDLE) svc?.goHome() }
        return true
    }

    // ---- Reading UniTV's history rows ----

    private data class HistoryRow(val node: AccessibilityNodeInfo, val item: LocalItem)

    private fun rowsIn(root: AccessibilityNodeInfo): List<HistoryRow> =
        collectById(root, ID_NAME).mapNotNull { node ->
            val name = node.text?.toString() ?: return@mapNotNull null
            val update = node.parent?.let { cell -> findBy(cell, ID_UPDATE)?.text?.toString() }
            parseHistory(name, update)?.let { HistoryRow(node, it) }
        }

    /**
     * One Histórico cell → a [LocalItem] (already with its pill/hero lines).
     *  "Dragon Ball Super: Beerus Temp.1" + "Assistiu até o episódio 11" → series, season 1, episode 11.
     *  "Harry Potter e o Cálice de Fogo" + "Assistiu até o 02:20:19"      → movie, position 02:20:19.
     */
    internal fun parseHistory(rawName: String, rawUpdate: String?): LocalItem? {
        val name = clean(rawName)
        if (name.isEmpty()) return null
        val sm = Regex("^(.*?)\\s+Temp(?:orada)?\\.?\\s*(\\d+)\\s*$", RegexOption.IGNORE_CASE).matchEntire(name)
        val baseTitle = (sm?.groupValues?.get(1) ?: name).trim().trimEnd('-', '–', '—', ':').trim()
        val season = sm?.groupValues?.get(2)?.toIntOrNull()
        val up = ascii(rawUpdate.orEmpty())
        var episode = 0
        var posMs = 0L
        if (season != null) {
            Regex("episodio\\s*(\\d+)|\\bep\\.?\\s*(\\d+)").find(up)?.let { m ->
                episode = (m.groupValues[1].ifEmpty { m.groupValues[2] }).toIntOrNull() ?: 0
            }
        }
        Regex("(\\d{1,2}):(\\d{2})(?::(\\d{2}))?").find(up)?.let { m ->
            val a = m.groupValues[1].toLong(); val b = m.groupValues[2].toLong(); val c = m.groupValues[3]
            posMs = if (c.isNotEmpty()) (a * 3600 + b * 60 + c.toLong()) * 1_000L else (a * 60 + b) * 1_000L
        }
        val key = keyOf(baseTitle)
        if (key.isEmpty()) return null
        val id = if (season != null) "tv:$key:s$season" else "mv:$key"
        val item = LocalItem(
            source = Sources.UNITV, id = id, title = baseTitle,
            isMovie = season == null, season = season ?: 0,
            episode = if (season != null) episode else 0,
            positionMs = if (season == null) posMs else 0L,
            category = if (season != null) "Série" else "Filme",
            updatedAt = System.currentTimeMillis(),
        )
        return LocalWatch.historyLine(item)
    }

    // ---- Small helpers over the accessibility tree ----

    private fun findBy(root: AccessibilityNodeInfo, id: String): AccessibilityNodeInfo? {
        root.findAccessibilityNodeInfosByViewId(id).firstOrNull()?.let { return it }
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(root)
        var budget = 500
        while (queue.isNotEmpty() && budget-- > 0) {
            val n = queue.removeFirst()
            if (n.viewIdResourceName == id) return n
            for (i in 0 until n.childCount) n.getChild(i)?.let { queue.addLast(it) }
        }
        return null
    }

    private fun collectById(root: AccessibilityNodeInfo, id: String): List<AccessibilityNodeInfo> {
        root.findAccessibilityNodeInfosByViewId(id).takeIf { it.isNotEmpty() }?.let { return it }
        val out = ArrayList<AccessibilityNodeInfo>()
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(root)
        var budget = 600
        while (queue.isNotEmpty() && budget-- > 0) {
            val n = queue.removeFirst()
            if (n.viewIdResourceName == id) out.add(n)
            for (i in 0 until n.childCount) n.getChild(i)?.let { queue.addLast(it) }
        }
        return out
    }

    /** Taps a button: accessibility click on the (nearest clickable) node, or a gesture tap in its middle. */
    private fun clickNode(s: AccessibilityService, node: AccessibilityNodeInfo): Boolean {
        var cur: AccessibilityNodeInfo? = node
        var hops = 0
        while (cur != null && !cur.isClickable && hops++ < 4) cur = cur.parent
        val target = cur ?: node
        return target.performAction(AccessibilityNodeInfo.ACTION_CLICK) || tapNode(s, node)
    }

    private fun tapNode(s: AccessibilityService, node: AccessibilityNodeInfo): Boolean {
        if (!node.isVisibleToUser) return false
        val r = Rect()
        node.getBoundsInScreen(r)
        if (r.isEmpty) return false
        val path = Path().apply { moveTo(r.exactCenterX(), r.exactCenterY()) }
        val g = GestureDescription.Builder().addStroke(GestureDescription.StrokeDescription(path, 0, 70)).build()
        return runCatching { s.dispatchGesture(g, null, null) }.getOrDefault(false)
    }

    /** Scrolls the history grid down a page: RecyclerView's own scroll action, else a swipe up. */
    private fun readGridScroll(s: AccessibilityService, grid: AccessibilityNodeInfo) {
        if (grid.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)) return
        val r = Rect()
        grid.getBoundsInScreen(r)
        if (r.isEmpty) return
        val x = r.exactCenterX()
        val y1 = r.top + r.height() * 0.78f
        val y2 = r.top + r.height() * 0.22f
        val path = Path().apply { moveTo(x, y1); lineTo(x, y2) }
        val g = GestureDescription.Builder().addStroke(GestureDescription.StrokeDescription(path, 0, 360)).build()
        runCatching { s.dispatchGesture(g, null, null) }
    }

    // ---- Text helpers ----

    private fun clean(s: String): String = s.replace('\u00a0', ' ').replace(Regex("\\s+"), " ").trim()

    private fun channelLabels(nodes: List<AccessibilityNodeInfo>): List<String> =
        nodes.mapNotNull { it.text?.toString()?.let(::clean)?.takeIf { s -> s.isNotEmpty() } }
}

/** Where a UniTV shortcut failure message goes. */
internal enum class ShortcutFailureToast { VEIL, SYSTEM, NONE }

/**
 * Picks the toast for a failed UniTV shortcut: Veil's own toast (see VeilApp) whenever a [LauncherState]
 * is alive, the system Toast only when Veil is not running, and nothing when there is neither. Pure.
 */
internal fun shortcutFailureToast(hasActiveState: Boolean, hasContext: Boolean): ShortcutFailureToast = when {
    hasActiveState -> ShortcutFailureToast.VEIL
    hasContext -> ShortcutFailureToast.SYSTEM
    else -> ShortcutFailureToast.NONE
}
