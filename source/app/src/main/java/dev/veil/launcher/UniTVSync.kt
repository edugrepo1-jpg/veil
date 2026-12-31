package dev.veil.launcher

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.graphics.Path
import android.graphics.Rect
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import android.widget.Toast
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.setValue
import dev.veil.launcher.data.LocalItem
import dev.veil.launcher.data.LocalStore
import dev.veil.launcher.data.LocalWatch
import dev.veil.launcher.data.Sources
import dev.veil.launcher.data.WatchItem
import dev.veil.launcher.ui.decodeRecents
import dev.veil.launcher.ui.encodeRecents
import dev.veil.launcher.ui.liveChannelId
import dev.veil.launcher.ui.touchRecent
import java.time.ZonedDateTime

/**
 * Observes UniTV while the user has it open. Reading history and discovering channels never
 * launch UniTV, tap controls or scroll. Only an explicit shortcut can navigate the app.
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
    private const val UNITV_HOME = "com.main.ui.activity.HomeActivity"
    private const val VOD_DETAILS = "com.vod.ui.activity.VodDetailsActivity"
    private const val VOD_SEARCH = "com.vod.ui.activity.VodSearchActivity"
    private const val ID_SEARCH = "$PKG:id/mIvSearch"
    private const val ID_SEARCH_INPUT = "$PKG:id/etSearchInput"
    private const val ID_SEARCH_KEYBOARD = "$PKG:id/leftKeybord"
    private const val ID_SEARCH_CLEAR = "$PKG:id/ibKeyClear"
    private const val ID_SEARCH_SPACE = "$PKG:id/ibKeySpace"
    private const val ID_SEARCH_SUBMIT = "$PKG:id/mBtKeySearch"
    private const val ID_SEARCH_RESULTS = "$PKG:id/mVgvShowResult"
    private const val ID_SEARCH_TYPE = "$PKG:id/tvVideoState"
    private const val ID_RB_HISTORY = "$PKG:id/mRbHistory"
    private const val ID_GRID = "$PKG:id/mGridView"
    private const val ID_NAME = "$PKG:id/tvVideoName"
    private const val ID_UPDATE = "$PKG:id/tvUpdateNum"
    private const val ID_DETAIL_UPDATE = "$PKG:id/mTextUpdate"
    private const val ID_EPISODES = "$PKG:id/mSelectionView"
    private const val ID_VOD_PLAYER = "$PKG:id/mPlayerWindow"
    private const val ID_VOD_PREVIEW = "$PKG:id/bannerContainer"
    private const val ID_PLAYING = "$PKG:id/mImgPlaying"
    private const val ID_GUIDE = "$PKG:id/live_epg_panel"
    private const val ID_GUIDE_DAY = "$PKG:id/mTvDate"
    private const val ID_GUIDE_ROW = "$PKG:id/epgContent"
    private const val ID_GUIDE_TITLE = "$PKG:id/tv_content"
    private const val ID_GUIDE_HOURS = "$PKG:id/tv_time"
    private const val ID_CURRENT_EPG = "$PKG:id/mTvCurrentEpg"
    private const val ID_PLAYER_EPG = "$PKG:id/mChannelEpg"
    private const val ID_PLAYER_HOURS = "$PKG:id/mChannelTime"

    private const val ID_DETAIL_TITLE = "$PKG:id/mTextTitle"
    private const val ID_RESUME = "$PKG:id/mBtnContinue"
    private const val ID_REPLAY = "$PKG:id/mBtnReplay"
    private const val ID_RESUME_POSITION = "$PKG:id/mTvPlayPositon"

    private const val PREFS = "veil_unitv"
    private const val LIVE_PREFS = "veil_live"
    private const val RECENTS = "recents"
    private const val POLL_MS = 1_500L
    private const val STEP_MS = 350L
    private const val TITLE_STEP_MS = 180L
    /** A channel has to stay on this long in one go to count as watched. */
    private const val MIN_STRETCH_MS = 15_000L
    /** While a channel keeps playing, its accumulated time is saved every this many ms. */
    private const val FLUSH_EVERY_MS = 15_000L
    private enum class Step { IDLE, PREPARE_TITLE, LAUNCHING, FIND_CHANNEL, VERIFY_CHANNEL, OPEN_TITLE_SEARCH, SEARCH_TITLE, VERIFY_TITLE }
    private class TitleTarget(val item: WatchItem) {
        val episodeLine: String? = if (!item.isMovie) "Temporada ${item.season} · Episódio ${item.episode}" else null
        var query = item.title
        var sentText = false
        var submittedAt = 0L
        var nextActionAt = 0L
        var triedShortQuery = false
        var reuseCatalog = false
        var backToCatalogAttempts = 0
    }

    internal data class ChannelNotice(val id: String, val message: String, val failed: Boolean = false)

    internal var channelNotice by mutableStateOf<ChannelNotice?>(null)
        private set
    private data class ChannelTarget(val name: String, val cachedBest: String?, val returnToLive: Boolean, val id: String?) {
        fun choose(visible: List<String>): String? = if (id == null) chooseChannelLabel(name, cachedBest, visible)
            else chooseCatalogChannelLabel(name, id, visible)

        fun isPlaying(label: String?): Boolean {
            if (label.isNullOrBlank()) return false
            if (id != null) return liveChannelId(label) == id
            val key = keyOf(label)
            return key == keyOf(name) || key == cachedBest?.let(::keyOf)
        }
    }

    internal enum class ChannelLaunch(val error: String? = null) {
        STARTED,
        BUSY("Aguarde o UniTV terminar de abrir."),
        SERVICE_OFF("Ative o serviço do botão Início no Veil da TV."),
        INVALID("Canal indisponível. Atualize a lista e tente novamente."),
        NOT_INSTALLED("O UniTV não está instalado nesta TV."),
        FAILED("Não foi possível abrir o UniTV."),
    }

    private val handler = Handler(Looper.getMainLooper())
    private val storeWorker = java.util.concurrent.Executors.newSingleThreadExecutor {
        Thread(it, "veil-unitv-store").apply { isDaemon = true }
    }
    private var svc: HomeButtonService? = null
    private var prefs: SharedPreferences? = null
    private var foreground = false
    private var channel: String? = null
    private var chSince = 0L
    private var chFlushed = 0L

    var liveChannels by mutableStateOf<List<String>>(emptyList())
        private set
    var channels24 by mutableStateOf<List<String>>(emptyList())
        private set

    internal var recentChannelIds by mutableStateOf<List<String>>(emptyList())
        private set

    private data class ObservedProgramme(val title: String, val until: Long)
    private val currentProgrammes = mutableStateMapOf<String, ObservedProgramme>()
    private val guideProgrammes = mutableStateMapOf<String, List<UniTvProgramme>>()

    internal fun programme(id: String, now: Long): UniTvNow? {
        uniTvGuideEntry(guideProgrammes[id].orEmpty(), now)?.let {
            return UniTvNow(it.current.title, it.current.endsAt, it.next?.title)
        }
        return currentProgrammes[id]?.takeIf { now < it.until }?.let { UniTvNow(it.title) }
    }

    private var lastChannelPage = emptyList<String>()
    private var lastHistoryPage = emptyList<Triple<String, Int, Long>>()
    private var step = Step.IDLE
    private var stepAt = 0L
    private var channelTarget: ChannelTarget? = null
    private var titleTarget: TitleTarget? = null
    private var unitvWindowClass: String? = null
    private var detailsFromCatalog = false
    private data class ViewedTitle(
        val id: String,
        val episode: Int,
        val startedAt: Long,
        var saved: Boolean = false,
    )

    private var viewedTitle: ViewedTitle? = null
    private var channelPicked: String? = null
    private var retriedChannelLaunch = false
    private var nextChannelScan = 0L
    private var scanFromTop = false
    private var lastPrint = ""
    private var unchanged = 0
    private var tappedItem = false
    private var selectedEpisode = false
    private var resumedMovie = false
    private var expectMovieResume = false
    private var detailsSeenAt = 0L
    private var leftFullscreen = false

    fun attach(service: HomeButtonService) {
        svc = service
        val settings = service.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        prefs = settings
        liveChannels = parseChannelList(settings.getString("live_channels", null))
        channels24 = parseChannelList(settings.getString("channels24", null)).take(12)
        recentChannelIds = decodeRecents(service.getSharedPreferences(LIVE_PREFS, Context.MODE_PRIVATE).getString(RECENTS, null))
        lastChannelPage = emptyList()
        lastHistoryPage = emptyList()
        unitvWindowClass = null
        detailsFromCatalog = false
        handler.post { if (svc === service) refreshWindow() }
    }

    fun detach(service: HomeButtonService) {
        if (svc !== service) return
        onScreenOff()
        svc = null
        prefs = null
    }

    fun onScreenOff() {
        stopRequestedOpen()
        setForeground(false)
    }

    fun onScreenOn() {
        handler.post { refreshWindow() }
    }

    fun onWindowChanged(pkg: String?, cls: String?) {
        val service = svc ?: return
        // The progress window belongs to Veil and doesn't change which app is in front.
        if (titleTarget != null && pkg == service.packageName && cls != MainActivity::class.java.name) return
        if (pkg == PKG && cls?.endsWith("Activity") == true) {
            if (cls != unitvWindowClass) {
                detailsFromCatalog = cls == VOD_DETAILS && unitvWindowClass == VOD_SEARCH
                unitvWindowClass = cls
            }
        }
        setForeground(pkg == PKG)
    }

    private fun setForeground(active: Boolean) {
        if (foreground == active) return
        foreground = active
        handler.removeCallbacks(poll)
        if (active) {
            lastHistoryPage = emptyList()
            handler.post(poll)
        } else {
            viewedTitle = null
            commitChannel()
        }
    }

    private fun refreshWindow() {
        val service = svc ?: return
        if (service.getSystemService(PowerManager::class.java)?.isInteractive != true) return
        val root = runCatching { service.rootInActiveWindow }.getOrNull() ?: return
        setForeground(root.packageName?.toString() == PKG)
    }

    private val poll = object : Runnable {
        override fun run() {
            val service = svc ?: return
            if (!foreground) return
            handler.postDelayed(this, POLL_MS)
            runCatching {
                val root = service.rootInActiveWindow ?: return
                if (root.packageName?.toString() != PKG) return
                val name = currentChannel(root)
                rememberProgrammes(root, name)
                if (step == Step.IDLE && name != null) trackChannel(name) else commitChannel()
                if (step == Step.IDLE && unitvWindowClass == VOD_DETAILS) {
                    rememberTitlePlayback(root)
                    return
                }
                viewedTitle = null
                val history = findBy(root, ID_RB_HISTORY)
                if (history?.isChecked == true && history.isVisibleToUser) {
                    findBy(root, ID_GRID)?.let { grid ->
                        val rows = rowsIn(grid)
                        val signature = rows.map { Triple(it.id, it.episode, it.positionMs) }
                        if (signature != lastHistoryPage) {
                            lastHistoryPage = signature
                            if (rows.isNotEmpty()) storeWorker.execute {
                                LocalStore.saveUniTvHistory(rows, complete = false)
                            }
                        }
                    }
                } else {
                    lastHistoryPage = emptyList()
                    findBy(root, ID_CHANNEL_LIST)?.let { list ->
                        val labels = channelLabels(collectById(list, ID_CHANNEL_NAME).filter { it.isVisibleToUser })
                        if (labels != lastChannelPage) {
                            lastChannelPage = labels
                            rememberChannels(labels)
                        }
                    }
                }
            }.onFailure { Log.w(TAG, "couldn't read UniTV's visible screen", it) }
        }
    }

    /** Observe explicit full-screen viewing, including titles that are new to Continue Watching. */
    private fun rememberTitlePlayback(root: AccessibilityNodeInfo) {
        val player = findBy(root, ID_VOD_PLAYER)
        if (player == null || !player.isVisibleToUser || findBy(player, ID_VOD_PREVIEW)?.isVisibleToUser == true) {
            viewedTitle = null
            return
        }
        val windowBounds = Rect().also(root::getBoundsInScreen)
        val playerBounds = Rect().also(player::getBoundsInScreen)
        if (windowBounds.isEmpty || playerBounds != windowBounds) {
            viewedTitle = null
            return
        }
        val title = findBy(root, ID_DETAIL_TITLE)?.text?.toString()?.let(::clean).orEmpty()
        val key = keyOf(title)
        if (key.isEmpty()) return

        val selection = findBy(root, ID_EPISODES)
        val season = if (selection == null) 0 else {
            val status = findBy(root, ID_DETAIL_UPDATE)?.text?.toString()
            uniTvSearchSeason(status) ?: return
        }
        val episode = selection?.let { playingEpisode(it) ?: return } ?: 0
        val id = if (season == 0) "mv:$key" else "tv:$key:s$season"
        val now = SystemClock.elapsedRealtime()
        val previous = viewedTitle
        if (previous == null || previous.id != id || previous.episode != episode) {
            viewedTitle = ViewedTitle(id, episode, now)
            return
        }
        if (previous.saved || now - previous.startedAt < MIN_STRETCH_MS) return
        previous.saved = true
        val time = System.currentTimeMillis()
        val fresh = LocalWatch.historyLine(LocalItem(
            source = Sources.UNITV, id = id, title = title, isMovie = season == 0, season = season,
            episode = episode, sortTime = time, updatedAt = time,
        ))
        storeWorker.execute {
            LocalStore.upsertOrUpdate(Sources.UNITV, id, fresh) { old ->
                // UniTV retains the playback position. Preserve the last position it exposed to Veil.
                LocalWatch.historyLine(old.copy(episode = episode, sortTime = time, updatedAt = time))
            }
        }
    }

    private fun rememberProgrammes(root: AccessibilityNodeInfo, playing: String?) {
        val now = ZonedDateTime.now()
        val millis = now.toInstant().toEpochMilli()

        fun title(node: AccessibilityNodeInfo?, id: String): String? {
            val text = node?.let { findBy(it, id) }?.takeIf { it.isVisibleToUser }?.text?.toString()?.let(::clean)
            return text?.takeIf { it.isNotBlank() && !it.equals("Sem dados", ignoreCase = true) }
        }

        findBy(root, ID_GUIDE)?.takeIf { it.isVisibleToUser }?.let { panel ->
            val today = collectById(panel, ID_GUIDE_DAY).any {
                it.isVisibleToUser && (it.isSelected || it.parent?.isSelected == true) &&
                    it.text?.toString()?.trim().equals("Hoje", ignoreCase = true)
            }
            val id = title(panel, "$PKG:id/mTvChannel")?.let(::liveChannelId)
            if (today && !id.isNullOrBlank()) {
                val slots = collectById(panel, ID_GUIDE_ROW).filter { it.isVisibleToUser }.mapNotNull { row ->
                    val name = title(row, ID_GUIDE_TITLE) ?: return@mapNotNull null
                    val hours = title(row, ID_GUIDE_HOURS) ?: return@mapNotNull null
                    parseUniTvProgramme(name, hours, now)
                }
                val observed = (guideProgrammes[id].orEmpty().filter { it.endsAt > millis && slots.none { slot -> slot.startsAt == it.startsAt } } +
                    slots).distinct().sortedBy { it.startsAt }.take(32)
                if (observed.isNotEmpty() && observed != guideProgrammes[id]) guideProgrammes[id] = observed
            }
        }

        if (playing != null) {
            val id = liveChannelId(playing)
            // Read the live info bar outside the programme guide so a highlighted affiliate cannot
            // overwrite the currently tuned station.
            val info = collectById(root, ID_PLAYER_EPG).firstOrNull { it.isVisibleToUser }
            val name = info?.text?.toString()?.let(::clean)
            val hours = title(info?.parent, ID_PLAYER_HOURS)
            val slot = if (name.isNullOrBlank() || hours == null) null else parseUniTvProgramme(name, hours, now)
            if (id.isNotEmpty() && slot != null && millis >= slot.startsAt && millis < slot.endsAt) {
                val previous = guideProgrammes[id].orEmpty()
                if (previous.none { it.startsAt == slot.startsAt && it.endsAt == slot.endsAt && it.title == slot.title }) {
                    guideProgrammes[id] = (previous.filter { it.endsAt > millis && it.startsAt != slot.startsAt } + slot)
                        .sortedBy { it.startsAt }.take(32)
                }
            }
        }

        collectById(root, ID_CURRENT_EPG).filter { it.isVisibleToUser }.take(32).forEach { node ->
            val show = node.text?.toString()?.let(::clean)?.takeUnless { it.isBlank() || it.equals("Sem dados", true) }
                ?: return@forEach
            val name = generateSequence(node.parent) { it.parent }.take(3).mapNotNull { title(it, ID_CHANNEL_NAME) }.firstOrNull()
                ?: return@forEach
            val id = liveChannelId(name)
            if (id.isEmpty()) return@forEach
            val old = currentProgrammes[id]
            if (old == null || old.title != show || old.until - millis < 45_000L) {
                currentProgrammes[id] = ObservedProgramme(show, millis + 180_000L)
            }
        }
    }

    private fun rememberChannels(labels: List<String>) {
        val merged = mergeObservedChannels(liveChannels, labels)
        if (merged == liveChannels) return
        liveChannels = merged
        channels24 = mergeObservedChannels(channels24, merged.filter(::is24hChannel)).take(12)
        prefs?.edit()?.putString("live_channels", merged.joinToString("\n"))
            ?.putString("channels24", channels24.joinToString("\n"))?.apply()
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
        storeWorker.execute {
            LocalStore.upsertOrUpdate(Sources.UNITV, id, LocalWatch.channelLine(base)) { cur ->
                LocalWatch.channelLine(cur.copy(watchMs = cur.watchMs + deltaMs, sortTime = now, updatedAt = now))
            }
        }
    }

    internal fun openTitle(item: WatchItem): String? {
        val service = svc ?: return "Ative o serviço do botão Início para retomar no UniTV."
        if (requestInProgress) return "Aguarde o UniTV terminar de abrir."
        if (keyOf(item.title).isEmpty() || (!item.isMovie && (item.season <= 0 || item.episode <= 0))) {
            return "O Veil não conseguiu identificar o título ou episódio para retomar."
        }
        val target = TitleTarget(item)
        titleTarget = target
        leftFullscreen = false
        selectedEpisode = false
        resumedMovie = false
        expectMovieResume = item.isMovie && item.progress > 0f
        detailsSeenAt = 0L
        step = Step.PREPARE_TITLE
        val shown = service.showTitleLoading(item.title, target.episodeLine) {
            if (titleTarget === target) startTitleSearch(service)
        }
        if (!shown) {
            stopRequestedOpen()
            return "Não foi possível preparar a retomada no UniTV."
        }
        handler.postDelayed({
            if (titleTarget === target && step == Step.PREPARE_TITLE) {
                fail("Não foi possível preparar a retomada no UniTV.", restoreLauncher = false)
            }
        }, 1_500L)
        return null
    }

    private fun startTitleSearch(service: HomeButtonService) {
        val target = titleTarget ?: return
        val knownCatalog = unitvWindowClass == UNITV_HOME || unitvWindowClass == VOD_SEARCH ||
            (unitvWindowClass == VOD_DETAILS && detailsFromCatalog)
        target.reuseCatalog = knownCatalog
        val alreadyInCatalog = knownCatalog && service.rootInActiveWindow?.packageName?.toString() == PKG
        if (alreadyInCatalog) {
            Log.i(TAG, "reusing the active UniTV catalog")
        } else {
            val launch = service.packageManager.getLeanbackLaunchIntentForPackage(PKG)
                ?: service.packageManager.getLaunchIntentForPackage(PKG)
            // The task can be reused only if Veil last saw a catalog screen. An unknown screen
            // starts from a fresh UniTV home, so a task left in Meus Registros is never restored.
            val taskFlag = if (knownCatalog) Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED else Intent.FLAG_ACTIVITY_CLEAR_TASK
            val started = launch != null && runCatching {
                service.startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or taskFlag))
            }.isSuccess
            if (!started) {
                fail("Não foi possível abrir o UniTV.", restoreLauncher = false)
                return
            }
        }
        stepAt = SystemClock.elapsedRealtime()
        step = Step.OPEN_TITLE_SEARCH
        handler.post(stepper)
    }

    fun cancelOpen(): Boolean {
        val service = svc ?: return false
        if (!requestInProgress) return false
        val hadTitle = titleTarget != null
        val keepScreen = hadTitle || channelTarget?.returnToLive == true
        stopRequestedOpen(keepTitleCover = hadTitle)
        if (hadTitle) service.returnFromTitleLoading() else service.goHome(resumeScreen = keepScreen)
        return true
    }

    val requestInProgress: Boolean get() = step != Step.IDLE

    internal fun openChannel(title: String, returnToLive: Boolean = false, catalogId: String? = null): ChannelLaunch {
        val service = svc ?: return ChannelLaunch.SERVICE_OFF
        if (requestInProgress) return ChannelLaunch.BUSY
        val wanted = clean(title)
        if (wanted.isEmpty()) return ChannelLaunch.INVALID
        val cached = if (catalogId == null) matchChannelName(wanted, liveChannels) else null
        val target = ChannelTarget(wanted, cached, returnToLive, catalogId)
        channelTarget = target
        retriedChannelLaunch = false
        channelNotice = catalogId?.let { ChannelNotice(it, "Sintonizando…") }
        if (returnToLive && catalogId != null) {
            step = Step.LAUNCHING
            handler.postDelayed({
                if (channelTarget === target) launchUnitv(service).error?.let { fail(it) }
            }, 220)
            return ChannelLaunch.STARTED
        }
        val result = launchUnitv(service)
        if (result != ChannelLaunch.STARTED) stopRequestedOpen()
        return result
    }

    private fun launchUnitv(service: HomeButtonService): ChannelLaunch {
        step = Step.LAUNCHING
        stepAt = SystemClock.elapsedRealtime()
        channelPicked = null
        nextChannelScan = 0L
        scanFromTop = false
        lastPrint = ""
        unchanged = 0
        tappedItem = false
        leftFullscreen = false
        commitChannel()
        val launch = service.packageManager.getLeanbackLaunchIntentForPackage(PKG)
            ?: service.packageManager.getLaunchIntentForPackage(PKG)
        if (launch == null) return ChannelLaunch.NOT_INSTALLED
        val opened = runCatching { service.startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        if (opened.isFailure) return ChannelLaunch.FAILED
        handler.removeCallbacks(stepper)
        handler.postDelayed(stepper, STEP_MS)
        return ChannelLaunch.STARTED
    }

    private fun currentChannel(root: AccessibilityNodeInfo): String? {
        val label = (collectById(root, ID_CHANNEL) + collectById(root, ID_FULLSCREEN_CHANNEL)).firstOrNull { node ->
            node.isVisibleToUser && generateSequence(node.parent) { it.parent }
                .none { it.viewIdResourceName == ID_GUIDE }
        }
        return label?.text?.toString()?.let(::clean)?.takeIf { it.isNotEmpty() }
    }

    private val stepper = object : Runnable {
        override fun run() {
            if (step == Step.IDLE) return
            val s = svc ?: return
            handler.postDelayed(this, if (titleTarget != null) TITLE_STEP_MS else STEP_MS)
            runCatching { advance(s) }.onFailure { Log.w(TAG, "step $step failed", it); fail() }
        }
    }

    private fun advance(s: HomeButtonService) {
        val now = SystemClock.elapsedRealtime()
        val active = s.rootInActiveWindow?.takeIf { it.packageName?.toString() == PKG }
        val root = active ?: if (titleTarget != null) {
            s.windows.asSequence().filter { it.type == AccessibilityWindowInfo.TYPE_APPLICATION }
                .mapNotNull { it.root }.firstOrNull { it.packageName?.toString() == PKG }
        } else null
        // A cold UniTV start can close its own task before the channel list becomes available.
        if (channelTarget != null && !retriedChannelLaunch && root == null && now - stepAt > 9_000L &&
            (step == Step.LAUNCHING || step == Step.FIND_CHANNEL)) {
            retriedChannelLaunch = true
            Log.i(TAG, "retrying UniTV launch for requested channel")
            launchUnitv(s).error?.let { fail(it) }
            return
        }
        when (step) {
            Step.IDLE, Step.PREPARE_TITLE -> Unit
            Step.LAUNCHING -> {
                if (root != null) {
                    step = Step.FIND_CHANNEL
                    stepAt = now
                } else if (now - stepAt > 15_000L) fail()
            }
            Step.OPEN_TITLE_SEARCH -> {
                val target = titleTarget ?: return
                if (root != null && findBy(root, ID_SEARCH_INPUT) != null) {
                    step = Step.SEARCH_TITLE
                    stepAt = now
                    target.nextActionAt = now
                    Log.i(TAG, "opened native UniTV catalog search")
                    searchTitle(s, root, now)
                } else if (now - stepAt > 26_000L) {
                    fail("O UniTV demorou para abrir a busca.")
                } else if (root != null && now >= target.nextActionAt) {
                    val search = findBy(root, ID_SEARCH)?.takeIf { it.isVisibleToUser }
                    if (search != null && clickNode(s, search)) {
                        target.nextActionAt = now + 1_800L
                    } else if (active != null && target.reuseCatalog && detailsFromCatalog && unitvWindowClass == VOD_DETAILS &&
                        target.backToCatalogAttempts < 2 && findBy(root, ID_VOD_PLAYER) != null
                    ) {
                        // The preceding activity was the catalog search, so Back can only close
                        // the full-screen player or return directly to that search.
                        if (s.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)) {
                            target.backToCatalogAttempts++
                            target.nextActionAt = now + 650L
                        }
                    } else if (findBy(root, ID_RB_HISTORY) != null) {
                        fail("Abra o título novamente depois de sair dos Registros do UniTV.")
                    }
                }
            }
            Step.SEARCH_TITLE -> {
                if (now - stepAt > 13_000L) {
                    fail("O UniTV demorou para responder à busca.")
                } else if (root != null) {
                    searchTitle(s, root, now)
                }
            }
            Step.VERIFY_TITLE -> {
                val target = titleTarget ?: return
                if (now - stepAt > 11_000L) {
                    fail(if (target.item.isMovie) "Não foi possível confirmar a retomada do filme no UniTV."
                        else "Não foi possível confirmar o episódio no UniTV.")
                } else if (root != null) {
                    verifyTitle(s, root, target, now)
                }
            }
            Step.FIND_CHANNEL -> {
                if (root != null) findChannel(s, root, now)
                if (step == Step.FIND_CHANNEL && now - stepAt > 75_000L) fail()
            }
            Step.VERIFY_CHANNEL -> {
                val target = channelTarget ?: return
                // A quality variant counts only when its catalog channel is the same.
                val expected = channelPicked ?: target.name
                val activeChannel = root?.let(::currentChannel)
                if (target.isPlaying(activeChannel) || (activeChannel != null && keyOf(activeChannel) == keyOf(expected))) {
                    Log.i(TAG, "opened requested live channel")
                    confirmChannel(s, target)
                    return
                }
                if (root != null && !tappedItem && now - stepAt > 1_400L) {
                    findBy(root, ID_CHANNEL_LIST)?.let { list ->
                        val visible = collectById(list, ID_CHANNEL_NAME).filter { it.isVisibleToUser }
                        val labels = channelLabels(visible)
                        val matched = target.choose(labels)
                        val node = visible.firstOrNull {
                            matched != null && keyOf(clean(it.text?.toString().orEmpty())) == keyOf(matched)
                        }
                        if (node != null) { tappedItem = true; channelPicked = matched; clickNode(s, node) }
                    }
                }
                if (now - stepAt > 15_000L) fail()
            }
        }
    }

    private fun searchTitle(s: HomeButtonService, root: AccessibilityNodeInfo, now: Long) {
        val target = titleTarget ?: return
        if (now < target.nextActionAt) return
        val input = findBy(root, ID_SEARCH_INPUT)?.takeIf { it.isVisibleToUser && !it.isPassword } ?: return
        val shownText = input.text?.toString().orEmpty()
        val actual = if (input.isShowingHintText || shownText == input.hintText?.toString() ||
            shownText == "Pesquise filmes, séries ou diretores.") "" else shownText
        if (keyOf(actual) != keyOf(target.query)) {
            if (!target.sentText) {
                target.reuseCatalog = false
                val accepted = input.isEditable && input.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, Bundle().apply {
                    putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, target.query)
                })
                target.sentText = true
                target.nextActionAt = now + if (accepted) 350L else 50L
                return
            }
            enterSearchKeys(s, root, target, actual)
            return
        }
        val results = findBy(root, ID_SEARCH_RESULTS)
        val matches = results?.let { grid ->
            collectById(grid, ID_NAME).filter { it.isVisibleToUser && matchesUniTvTitle(target.item.title, it.text?.toString()) }
                .mapNotNull { it.parent?.takeIf { row -> row.isClickable } }
                .filter { matchesUniTvSearchSeason(target.item, findBy(it, ID_SEARCH_TYPE)?.text?.toString()) }
        }.orEmpty()
        if (target.submittedAt == 0L && !(target.reuseCatalog && matches.isNotEmpty())) {
            val submit = findBy(root, ID_SEARCH_SUBMIT)?.takeIf { it.isVisibleToUser } ?: return
            if (clickNode(s, submit)) {
                target.submittedAt = now
                Log.i(TAG, "submitted native UniTV catalog search")
            }
            return
        }
        if (matches.size > 1) {
            fail("O UniTV encontrou mais de um resultado para este título.")
        } else if (matches.size == 1 && clickNode(s, matches.single())) {
            step = Step.VERIFY_TITLE
            stepAt = now
            Log.i(TAG, "selected matching UniTV catalog result")
        } else if (now - target.submittedAt > 3_800L) {
            val shorter = keyOf(target.item.title).split(' ').take(3).joinToString(" ")
            if (!target.triedShortQuery && keyOf(target.query) != shorter) {
                target.triedShortQuery = true
                target.query = shorter
                target.submittedAt = 0L
                target.sentText = false
            } else {
                fail("A busca do UniTV não encontrou este título ou temporada.")
            }
        }
    }

    private fun enterSearchKeys(s: HomeButtonService, root: AccessibilityNodeInfo, target: TitleTarget, actual: String) {
        val keyboard = findBy(root, ID_SEARCH_KEYBOARD) ?: return
        val wanted = keyOf(target.query)
        val prefix = actual.lowercase()
        if (!wanted.startsWith(prefix)) {
            findBy(keyboard, ID_SEARCH_CLEAR)?.let { clickNode(s, it) }
            return
        }
        // The native keyboard also works on versions that reject accessibility text replacement.
        for (char in wanted.drop(prefix.length).take(4)) {
            val id = when (char) {
                ' ' -> ID_SEARCH_SPACE
                in 'a'..'w' -> "$PKG:id/$char"
                in 'x'..'z' -> "$PKG:id/${char.uppercaseChar()}"
                else -> { fail("O campo de busca do UniTV não aceitou este título."); return }
            }
            val key = findBy(keyboard, id)?.takeIf { it.isVisibleToUser } ?: return
            // A gesture is asynchronous. Read the field again before tapping another key.
            if (!key.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
                tapNode(s, key)
                return
            }
        }
    }

    private fun verifyTitle(s: HomeButtonService, root: AccessibilityNodeInfo, target: TitleTarget, now: Long) {
        if (unitvWindowClass != VOD_DETAILS && findBy(root, ID_VOD_PLAYER) == null) return
        val item = target.item
        val dialog = if (item.isMovie) movieResumeDialog(root) else null
        if (dialog != null) {
            // The search result was matched before opening. The app owns the saved playback position.
            if (!resumedMovie && clickNode(s, dialog)) {
                resumedMovie = true
                Log.i(TAG, "accepted UniTV movie resume from search")
            }
            return
        }
        val title = findBy(root, ID_DETAIL_TITLE)
        if (!matchesUniTvTitle(item.title, title?.text?.toString())) return
        if (detailsSeenAt == 0L) detailsSeenAt = now
        if (item.isMovie && expectMovieResume && !resumedMovie && now - detailsSeenAt < 3_000L) return
        if (verifyEpisode(s, root, target, now)) {
            Log.i(TAG, if (item.isMovie) "opened requested UniTV movie from search"
                else "opened requested UniTV episode from search")
            stopRequestedOpen()
        }
    }

    private fun movieResumeDialog(root: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        val resume = findBy(root, ID_RESUME)?.takeIf { it.isVisibleToUser } ?: return null
        val replay = findBy(root, ID_REPLAY)?.takeIf { it.isVisibleToUser } ?: return null
        val position = findBy(root, ID_RESUME_POSITION)?.takeIf { it.isVisibleToUser } ?: return null
        return resume.takeIf { it.windowId == replay.windowId && it.windowId == position.windowId }
    }

    private fun verifyEpisode(s: HomeButtonService, root: AccessibilityNodeInfo, target: TitleTarget, now: Long): Boolean {
        if (target.episodeLine == null) return true
        val status = findBy(root, ID_DETAIL_UPDATE)?.text?.toString()
        if (uniTvSearchSeason(status) != target.item.season) return false
        val selection = findBy(root, ID_EPISODES) ?: return false
        if (playingEpisode(selection) == target.item.episode) return true

        if (!selectedEpisode && now - detailsSeenAt >= 700L) {
            val cell = collectById(selection, ID_DETAIL_TITLE).firstOrNull {
                it.isVisibleToUser && it.text?.toString()?.trim()?.toIntOrNull() == target.item.episode && it.parent?.isClickable == true
            }?.parent
            if (cell != null) selectedEpisode = clickNode(s, cell)
        }
        return false
    }

    private fun playingEpisode(selection: AccessibilityNodeInfo): Int? {
        val panel = Rect().also(selection::getBoundsInScreen)
        if (panel.isEmpty) return null

        fun boundsInPanel(node: AccessibilityNodeInfo): Rect? {
            val bounds = Rect().also(node::getBoundsInScreen)
            return bounds.takeIf { !it.isEmpty && panel.contains(it.centerX(), it.centerY()) }
        }

        val marker = collectById(selection, ID_PLAYING).mapNotNull(::boundsInPanel).distinct().singleOrNull() ?: return null
        val centers = collectById(selection, ID_DETAIL_TITLE).mapNotNull { node ->
            val number = node.text?.toString()?.trim()?.toIntOrNull() ?: return@mapNotNull null
            val bounds = boundsInPanel(node) ?: return@mapNotNull null
            (number to bounds.centerX()).takeIf { marker.centerY() in bounds.top until bounds.bottom }
        }
        return episodeAtMarker(marker.centerX(), centers)
    }

    private fun findChannel(s: HomeButtonService, root: AccessibilityNodeInfo, now: Long) {
        if (now < nextChannelScan) return
        nextChannelScan = now + 650L
        val target = channelTarget ?: return
        val playing = currentChannel(root)
        if (target.isPlaying(playing)) {
            Log.i(TAG, "requested live channel is already playing")
            confirmChannel(s, target)
            return
        }
        val list = findBy(root, ID_CHANNEL_LIST)?.takeIf { it.isVisibleToUser }
        if (list == null) {
            val fullscreen = findBy(root, ID_FULLSCREEN_CHANNEL)
            if (!leftFullscreen && (fullscreen?.isVisibleToUser == true || unitvWindowClass == VOD_DETAILS)) {
                leftFullscreen = s.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
            } else {
                findBy(root, ID_TABS)?.let { tabs ->
                    collectById(tabs, "$PKG:id/mTextTitle")
                        .firstOrNull { it.isVisibleToUser && it.text?.toString() == "TV" }
                        ?.let { if (!it.isSelected && it.parent?.isSelected != true) clickNode(s, it) }
                }
            }
            return
        }
        val visible = collectById(list, ID_CHANNEL_NAME).filter { it.isVisibleToUser }
        val labels = channelLabels(visible)
        val matched = target.choose(labels)
        if (matched != null && playing != null && keyOf(playing) == keyOf(matched)) {
            Log.i(TAG, "requested live channel is already playing")
            confirmChannel(s, target)
            return
        }
        if (matched != null) {
            val found = visible.firstOrNull { keyOf(clean(it.text?.toString().orEmpty())) == keyOf(matched) }
            if (found != null) {
                // A dispatched gesture only confirms delivery. Verify playback and retry on the label if needed.
                channelPicked = matched
                if (!tapNode(s, found) && !clickNode(s, found)) return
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
            fail()
        }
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

    private fun confirmChannel(service: HomeButtonService, target: ChannelTarget) {
        target.id?.let { id ->
            val recent = touchRecent(recentChannelIds, id)
            if (recent != recentChannelIds) {
                recentChannelIds = recent
                service.getSharedPreferences(LIVE_PREFS, Context.MODE_PRIVATE).edit()
                    .putString(RECENTS, encodeRecents(recent)).apply()
            }
        }
        stopRequestedOpen()
    }

    fun stopRequestedOpen(keepTitleCover: Boolean = false) {
        if (step == Step.IDLE) return
        channelTarget = null
        channelPicked = null
        channelNotice = null
        titleTarget = null
        if (!keepTitleCover) svc?.hideTitleLoading()
        step = Step.IDLE
        handler.removeCallbacks(stepper)
    }

    private fun fail(
        message: String = if (titleTarget != null) "Não foi possível retomar no UniTV."
            else "Não foi possível sintonizar o canal no UniTV.",
        restoreLauncher: Boolean = foreground || (titleTarget != null && step != Step.PREPARE_TITLE),
    ) {
        val service = svc
        val hasTitle = titleTarget != null
        val resumeScreen = hasTitle || channelTarget?.returnToLive == true
        val failedChannel = channelTarget?.id
        Log.i(TAG, "requested opening stopped at $step")
        stopRequestedOpen(keepTitleCover = hasTitle && restoreLauncher)
        if (failedChannel != null) channelNotice = ChannelNotice(failedChannel, "Falha na sintonia · OK para tentar novamente", failed = true)
        val veil = LauncherState.active
        when (shortcutFailureToast(veil != null, service != null)) {
            ShortcutFailureToast.VEIL -> veil?.showToast(message)
            ShortcutFailureToast.SYSTEM -> if (service != null) Toast.makeText(service, message, Toast.LENGTH_LONG).show()
            ShortcutFailureToast.NONE -> Unit
        }
        if (service != null && restoreLauncher) {
            if (hasTitle) service.returnFromTitleLoading() else service.goHome(resumeScreen)
        }
    }

    private fun rowsIn(root: AccessibilityNodeInfo): List<LocalItem> =
        collectById(root, ID_NAME).filter { it.isVisibleToUser }.mapNotNull { node ->
            val name = node.text?.toString() ?: return@mapNotNull null
            val update = node.parent?.let { cell -> findBy(cell, ID_UPDATE)?.text?.toString() }
            parseHistory(name, update)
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

/** Match a selected title against the search result or the detail screen. */
internal fun matchesUniTvTitle(requested: String, shown: String?): Boolean {
    val key = keyOf(requested)
    return key.isNotEmpty() && key == keyOf(shown.orEmpty())
}


private val searchSeason = Regex("""^(?:Temp(?:orada)?\.?|T)\s*(\d+)$""", RegexOption.IGNORE_CASE)

internal fun matchesUniTvSearchSeason(item: WatchItem, status: String?): Boolean =
    if (item.isMovie) status.isNullOrBlank() else item.season > 0 && uniTvSearchSeason(status) == item.season

private fun uniTvSearchSeason(status: String?): Int? =
    readUniTvEpisode(status)?.first ?: searchSeason.matchEntire(status.orEmpty().trim())?.groupValues?.get(1)?.toIntOrNull()
