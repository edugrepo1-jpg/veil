@file:OptIn(ExperimentalTvMaterial3Api::class)

package dev.veil.launcher.ui

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.view.KeyEvent
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.nativeKeyCode
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.core.content.ContextCompat
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Glow
import androidx.tv.material3.Icon
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import coil.compose.AsyncImage
import coil.request.ImageRequest
import dev.veil.launcher.LauncherState
import dev.veil.launcher.R
import dev.veil.launcher.data.Config
import dev.veil.launcher.data.WatchNow
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

private val NOW_EDGE = 48.dp
private val NOW_PANEL_START = 60.dp
private val NOW_PANEL_TOP = 23.dp
private val NOW_TYPE_INDENT = 21.dp
private val NOW_BG = Color(0xFF07080B)

private val PILL_WIDTH = 56.dp
private val PILL_HEIGHT = 38.dp
private val PILL_ICON_WIDTH = 32.dp
private val PILL_ICON_HEIGHT = 24.dp
private val PILL_GAP = 10.dp
private val PILL_ROOM = 4.dp
private val PILL_BG_DIM = Color(0xE60B0D12)
private val PILL_SHAPE = RoundedCornerShape(50)

// The metadata row reserves its height independently of the badge.
// Give the synopsis and streaming section separate alignment within the title panel.
private val META_ROW_MIN_HEIGHT = 48.dp
private val META_GAP = 5.dp
private val PROVIDER_BLOCK_START = 57.dp
private val PROVIDER_BLOCK_TOP = 11.dp
// 3 dp here + the pill row's 2 dp top content padding = the 5 dp gap between the label box and the pills.
private val PROVIDER_LABEL_GAP = 3.dp

/** Width of a row of [count] provider pills: 56 dp each plus 10 dp between them. */
private fun pillRowWidth(count: Int) = PILL_WIDTH * count + PILL_GAP * (count - 1)

private val MARK_COMBINING = Regex("\\p{M}+")
private val PLEX_WORD = Regex("(^|[^a-z])plex([^a-z]|$)")

/** What the screen knows about where to watch the focused title. */
private data class DetailUi(
    val detail: WatchNow.Detail? = null,
    val loading: Boolean = false,
    val failed: Boolean = false,
)

/**
 * "Onde assistir" (Google TV style): a full-bleed backdrop of the focused title, its title/logo, year, rating,
 * genres and synopsis, and where to watch it in Brazil — every store that carries the title as one row of logo
 * pills, installed apps first, all with their original colours (OK opens the app or its Play Store page). A row of
 * catalogue posters runs along the bottom; Left/Right changes the title, Up/Down moves between the row and the
 * provider pills, OK on a poster opens the title's first installed app, Back returns to Home.
 */
@Composable
fun WatchNowScreen(state: LauncherState) {
    val context = LocalContext.current
    val lite = Config.lite

    // ---- Catalogue (WatchNow.rows: memory/disk cache first, fresh from TMDB when stale) -------------
    var rows by remember { mutableStateOf(WatchNow.cachedRows) }
    var loadingRows by remember { mutableStateOf(rows.isEmpty()) }
    var refreshTick by remember { mutableIntStateOf(0) }
    LaunchedEffect(refreshTick) {
        if (rows.isEmpty()) loadingRows = true
        val fetched = try {
            WatchNow.rows(force = refreshTick > 0)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            WatchNow.cachedRows
        }
        rows = fetched
        loadingRows = false
    }
    val searchTitle = state.watchNowSearchTitle
    val titles = remember(rows, searchTitle) {
        (listOfNotNull(searchTitle) + rows.flatMap { it.titles }).distinctBy { it.key }
    }

    // ---- Which title is in front ---------------------------------------------------------------------
    val listState = rememberLazyListState()
    val focusRequesters = remember { HashMap<String, FocusRequester>() }
    fun focusKey(key: String): FocusRequester = focusRequesters.getOrPut(key) { FocusRequester() }
    var selectedKey by remember { mutableStateOf<String?>(null) }
    val selected = titles.firstOrNull { it.key == selectedKey } ?: titles.firstOrNull()
    var gaveFocus by remember { mutableStateOf(false) }

    LaunchedEffect(titles) {
        if (titles.isNotEmpty() && titles.none { it.key == selectedKey }) selectedKey = titles.first().key
    }
    // First focus lands on the first poster once the row exists (retries a few frames in case layout is late).
    LaunchedEffect(titles.isNotEmpty()) {
        if (titles.isEmpty() || gaveFocus) return@LaunchedEffect
        val key = titles.first().key
        repeat(4) {
            withFrameMillis { }
            delay(50)
            if (runCatching { focusKey(key).requestFocus() }.isSuccess) {
                gaveFocus = true
                return@LaunchedEffect
            }
        }
    }

    // ---- Installed apps, live (install/uninstall while the screen is open) --------------------------
    var installedTick by remember { mutableIntStateOf(0) }
    DisposableEffect(context) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context?, i: Intent?) { installedTick++ }
        }
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED)
            addAction(Intent.ACTION_PACKAGE_REMOVED)
            addAction(Intent.ACTION_PACKAGE_REPLACED)
            addDataScheme("package")
        }
        val registered = runCatching {
            ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        }.isSuccess
        onDispose { if (registered) runCatching { context.unregisterReceiver(receiver) } }
    }
    val installed by produceState<Set<String>?>(null, installedTick, WatchNow.installedVersion) {
        value = withContext(Dispatchers.IO) {
            runCatching { WatchNow.installedPackages(context) }.getOrDefault(emptySet())
        }
    }

    // ---- Detail + where to watch for the title in front (cache first, then TMDB) --------------------
    val details = remember { mutableStateMapOf<String, DetailUi>() }
    val retries = remember { mutableStateMapOf<String, Int>() }
    val selectedNow = selected
    val attempt = selectedNow?.let { retries[it.key] } ?: 0
    LaunchedEffect(selectedNow?.key, installed, attempt) {
        val t = selectedNow ?: return@LaunchedEffect
        val inst = installed ?: return@LaunchedEffect
        val cached = withContext(Dispatchers.IO) { runCatching { WatchNow.cachedDetail(t, inst) }.getOrNull() }
        if (cached != null) {
            details[t.key] = DetailUi(cached, loading = true)
        } else {
            val old = details[t.key]
            details[t.key] = if (old != null) old.copy(loading = true, failed = false) else DetailUi(loading = true)
            delay(140) // don't ask TMDB for every poster the remote passes through
        }
        val fresh = try {
            withContext(Dispatchers.IO) { WatchNow.detail(t, inst, force = attempt > 0) }
        } catch (e: CancellationException) {
            throw e // the remote moved to another poster: let the effect cancel without marking this one failed
        } catch (e: Throwable) {
            null
        }
        details[t.key] = when {
            fresh != null -> DetailUi(fresh, failed = !fresh.offersKnown)
            cached == null -> DetailUi(null, loading = false, failed = true)
            else -> DetailUi(cached, failed = !cached.offersKnown)
        }
    }

    val ui = selectedNow?.let { details[it.key] }
    val detailTitle = ui?.detail?.title
    val shown = detailTitle?.let { title ->
        val genres = selectedNow?.genres.orEmpty().ifEmpty { title.genres }
        if (genres == title.genres) title else title.copy(genreNames = genres)
    } ?: selectedNow
    val availability = ui?.detail?.takeIf { it.offersKnown }?.availability
    val backdropUrl = shown?.backdrop(1280)

    // TMDB badge colour: read from the focused title's backdrop when "Colours from artwork" is on (the same
    // ArtColor accent the Home hero uses, cached per URL) and glides to it over 1.1 s; falls back to Veil.Accent.
    val badgeArtUrl = shown?.backdrop(780)
    val badgeArt by produceState<Color?>(initialValue = null, badgeArtUrl, ArtTint.enabled) {
        value = if (badgeArtUrl != null && ArtTint.enabled) {
            withContext(Dispatchers.IO) { runCatching { ArtColor.accentFor(context, badgeArtUrl) }.getOrNull() }
        } else null
    }
    val badgeAccent by animateColorAsState(
        targetValue = if (ArtTint.enabled) badgeArt ?: Veil.Accent else Veil.Accent,
        animationSpec = tween(1100),
        label = "tmdb-badge-accent",
    )

    // Primary provider action for the title in front: the first pill of the row (installed or not), or
    // "Tentar de novo" on error.
    val firstAction = remember { FocusRequester() }
    val hasProviders = availability?.providers?.isNotEmpty() == true
    val showRetry = availability == null && ui?.failed == true
    val canGoDown = hasProviders || showRetry
    val downToAction: (() -> Boolean)? =
        if (canGoDown) ({ runCatching { firstAction.requestFocus() }.isSuccess }) else null
    val posterFocus = selectedNow?.let { focusKey(it.key) }
    val backToPoster: (() -> Boolean)? =
        posterFocus?.let { fr -> ({ runCatching { fr.requestFocus() }.isSuccess }) }

    // Remember the title in front, so Home's hero can show its backdrop when the card is selected.
    val frontKey = shown?.key
    LaunchedEffect(frontKey) {
        val t = shown ?: return@LaunchedEffect
        runCatching { state.watchNowTitle = t }
    }

    // Pre-rendered dark fades (baked off the main thread, like Home's shade).
    var shade by remember { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(Unit) { shade = withContext(Dispatchers.Default) { WatchNowArt.shade } }

    Box(Modifier.fillMaxSize().background(NOW_BG)) {
        HeroBackdrop(backdropUrl, lite)
        shade?.let { art ->
            Image(
                bitmap = art, contentDescription = null, contentScale = ContentScale.FillBounds,
                filterQuality = FilterQuality.Low, modifier = Modifier.fillMaxSize(),
            )
        }

        Column(Modifier.fillMaxSize().padding(top = 24.dp)) {
            TopBar(state, Modifier.zIndex(1f).padding(horizontal = NOW_EDGE), compact = true)
            Box(Modifier.fillMaxWidth().weight(1f)) {
                if (titles.isEmpty()) {
                    CatalogMessage(
                        loading = loadingRows,
                        onRetry = { refreshTick++ },
                        modifier = Modifier.align(Alignment.CenterStart).padding(horizontal = NOW_EDGE),
                    )
                } else {
                    PosterRow(
                        titles = titles,
                        selectedKey = selectedNow?.key,
                        listState = listState,
                        focusKey = ::focusKey,
                        onFocus = { selectedKey = it.key },
                        onOpen = { t ->
                            val d = details[t.key]?.detail
                            val first = d?.availability?.installed?.firstOrNull()
                            when {
                                d != null && first != null -> state.openOnStore(d.title, first)
                                d?.availability != null && hasProviders -> downToAction?.invoke()
                                ui?.failed == true -> downToAction?.invoke()
                                ui?.loading == true || d == null -> state.showToast("Buscando onde assistir…")
                                else -> state.showToast("Nenhum serviço de streaming disponível para este título.")
                            }
                        },
                        onDown = downToAction,
                        onUp = downToAction,
                        modifier = Modifier.align(Alignment.BottomStart).padding(bottom = 28.dp),
                    )
                    if (shown != null) {
                        Panel(
                            state = state,
                            shown = shown,
                            accent = badgeAccent,
                            ui = ui,
                            onRetry = {
                                retries[shown.key] = (retries[shown.key] ?: 0) + 1
                                details[shown.key] = DetailUi(loading = true)
                            },
                            firstAction = firstAction,
                            onBackToPoster = backToPoster,
                            modifier = Modifier.align(Alignment.TopStart)
                                .padding(start = NOW_PANEL_START, top = NOW_PANEL_TOP)
                                .width(486.dp),
                        )
                    }
                }
            }
        }
    }
}

/** Full-bleed backdrop of the title in front; crossfades when the title changes unless graphics are lite. */
@Composable
private fun HeroBackdrop(url: String?, lite: Boolean) {
    val context = LocalContext.current
    Box(Modifier.fillMaxSize().background(NOW_BG)) {
        if (url == null) return@Box
        if (lite) {
            val request = remember(url) {
                ImageRequest.Builder(context).data(url).size(1280, 720).crossfade(false).build()
            }
            AsyncImage(
                model = request, contentDescription = null, contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Crossfade(targetState = url, animationSpec = tween(420), label = "watchnow-backdrop") { u ->
                val request = remember(u) {
                    ImageRequest.Builder(context).data(u).size(1280, 720).crossfade(false).build()
                }
                AsyncImage(
                    model = request, contentDescription = null, contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
    }
}

/**
 * Left column over the backdrop: title (logo or big text), then one compact line with the year, the age-rating
 * square, the genres and the 22 dp TMDB badge (coloured by the title's [accent]), the synopsis and "Onde
 * assistir" with the provider pills. The metadata row reserves 48 dp of height, so the synopsis below keeps
 * its place. The label + pills block sits 45 dp in from the panel edge and 3 dp lower, with the label centred
 * over the pill row. The panel and the poster rail keep separate positions so a change of service or title
 * doesn't move the rail.
 */
@Composable
private fun Panel(
    state: LauncherState,
    shown: WatchNow.Title,
    accent: Color,
    ui: DetailUi?,
    onRetry: () -> Unit,
    firstAction: FocusRequester,
    onBackToPoster: (() -> Boolean)?,
    modifier: Modifier = Modifier,
) {
    Column(modifier) {
        Text(
            if (shown.isMovie) "FILME" else "SÉRIE",
            fontSize = 10.5.sp, lineHeight = 13.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.4.sp,
            color = Veil.Accent,
            modifier = Modifier.padding(start = NOW_TYPE_INDENT),
        )
        WatchNowTitle(shown, waitingForDetails = ui == null || ui.loading)
        // Year, age rating, genres and the TMDB badge on one left-aligned line, 5 dp apart. The row reserves
        // 48 dp of height: the 22 dp badge and the text stay centred, while the synopsis keeps its place.
        Row(
            Modifier.fillMaxWidth().heightIn(min = META_ROW_MIN_HEIGHT),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(META_GAP),
        ) {
            MetaLine(shown.year, shown.certification, shown.genres, Modifier.weight(1f, fill = false))
            shown.percent?.let { percent -> TmdbBadge(percent = percent, accent = accent) }
        }
        if (shown.overview.isNotBlank()) {
            // No top padding: the 48 dp metadata row already leaves room under its text, so the synopsis
            // starts right below the row. Two lines, as in the standard: the pill row below has a fixed
            // height, so there is no dense case to yield to.
            Text(
                shown.overview, fontSize = 11.sp, lineHeight = 14.sp, color = Veil.Text.copy(alpha = 0.82f),
                maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
        }
        // Center the label over the provider row, allowing the words to extend past a single pill.
        // The row itself keeps its approved pill sizes and scrolls when providers exceed the panel width.
        val availability = ui?.detail?.takeIf { it.offersKnown }?.availability
        val providers = remember(availability) {
            availability?.let { providerPillOrder(it.providers) }.orEmpty()
        }
        val rowWidth = if (providers.isNotEmpty()) pillRowWidth(providers.size) else null
        Column(
            modifier = Modifier.padding(start = PROVIDER_BLOCK_START, top = PROVIDER_BLOCK_TOP),
            horizontalAlignment = if (availability != null && providers.isEmpty()) {
                Alignment.CenterHorizontally
            } else Alignment.Start,
        ) {
            Text(
                "ONDE ASSISTIR", fontSize = 10.5.sp, lineHeight = 13.sp, fontWeight = FontWeight.Bold,
                letterSpacing = 1.3.sp, maxLines = 1, softWrap = false,
                modifier = if (rowWidth != null) {
                    Modifier.width(rowWidth).wrapContentWidth(Alignment.CenterHorizontally, unbounded = true)
                } else Modifier,
            )
            Spacer(Modifier.height(PROVIDER_LABEL_GAP))
            ProviderArea(state, shown, ui, onRetry, firstAction, onBackToPoster)
        }
    }
}

/** Reserve the logo's space while it loads. Only use the text once there is no usable logo. */
@Composable
private fun WatchNowTitle(title: WatchNow.Title, waitingForDetails: Boolean) {
    val context = LocalContext.current
    val url = title.logo("w500")
    var unreadable by remember(url) { mutableStateOf(false) }
    var imageFailed by remember(url) { mutableStateOf(false) }
    LaunchedEffect(url) {
        if (url != null) {
            val ready = try {
                kotlinx.coroutines.withTimeoutOrNull(6_000) {
                    LogoCheck.check(context, url)
                    LogoCheck.readable[url]
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
            unreadable = ready != true
        }
    }
    val readable = url?.let { LogoCheck.readable[it] }
    when {
        url != null && readable == true && !imageFailed -> {
            val request = remember(context, url) {
                ImageRequest.Builder(context).data(url).size(600, 144).crossfade(false).build()
            }
            Box(Modifier.padding(top = 10.dp).height(36.dp).widthIn(max = 300.dp), contentAlignment = Alignment.CenterStart) {
                AsyncImage(
                    model = request,
                    contentDescription = title.title,
                    contentScale = ContentScale.Fit,
                    alignment = Alignment.CenterStart,
                    onError = { imageFailed = true },
                    modifier = Modifier.height(36.dp).widthIn(max = 300.dp),
                )
            }
        }
        (url == null && waitingForDetails) || (url != null && readable == null && !unreadable) -> {
            Spacer(Modifier.height(46.dp))
        }
        else -> Text(
            title.title, fontSize = 32.sp, lineHeight = 32.sp, fontWeight = FontWeight.ExtraBold,
            letterSpacing = (-1.1).sp, maxLines = 2, overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * "Onde assistir": every store that carries the title in one row of logo pills — installed apps first with
 * the accent rim, the rest with the neutral line (OK opens the app or its Play Store page) — plus the static
 * "Indisponível" capsule when no store has it, the loading line and the error row with "Tentar de novo".
 */
@Composable
private fun ProviderArea(
    state: LauncherState,
    title: WatchNow.Title,
    ui: DetailUi?,
    onRetry: () -> Unit,
    firstAction: FocusRequester,
    onBackToPoster: (() -> Boolean)?,
) {
    val availability = ui?.detail?.takeIf { it.offersKnown }?.availability
    val providers = remember(availability) { availability?.let { providerPillOrder(it.providers) }.orEmpty() }
    // Down from a provider pill returns to the poster in front.
    val downToPoster = if (onBackToPoster != null) Modifier.onPreviewKeyEvent { e ->
        e.type == KeyEventType.KeyDown && e.key.nativeKeyCode == KeyEvent.KEYCODE_DPAD_DOWN && onBackToPoster()
    } else Modifier
    when {
        availability != null && providers.isEmpty() -> UnavailablePill()
        availability != null -> key(providers) {
            val rowState = rememberLazyListState()
            LazyRow(
                state = rowState,
                horizontalArrangement = Arrangement.spacedBy(PILL_GAP),
                // PILL_ROOM at the start (cancelled by the -4 dp offset below, so the first pill stays flush
                // with the column edge) and at the end gives the focused pill's 1.03x scale and 2 dp white ring
                // room inside the row's clipped viewport; 2 dp above and below does the same vertically.
                contentPadding = PaddingValues(start = PILL_ROOM, end = PILL_ROOM + 6.dp, top = 2.dp, bottom = 2.dp),
                modifier = Modifier.fillMaxWidth().offset(x = -PILL_ROOM).then(
                    if (Config.stillHomeArt) Modifier
                    else Modifier.edgeFade(rowState.canScrollBackward, rowState.canScrollForward, width = 44.dp),
                ),
            ) {
                itemsIndexed(providers, key = { _, p -> p.id }) { index, provider ->
                    // The pills are the first focusable row on screen: hold LEFT on the first pill and RIGHT on
                    // the last so focus does not jump up to the TopBar (single pill: both). DOWN goes to the poster.
                    val trap = Modifier.onPreviewKeyEvent { e ->
                        if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                        when {
                            e.key.nativeKeyCode == KeyEvent.KEYCODE_DPAD_LEFT && index == 0 -> true
                            e.key.nativeKeyCode == KeyEvent.KEYCODE_DPAD_RIGHT && index == providers.lastIndex -> true
                            else -> false
                        }
                    }
                    ProviderPill(
                        provider = provider,
                        appIcon = state.apps.firstOrNull { it.pkg == provider.pkg }?.icon,
                        onClick = { state.openOnStore(title, provider) },
                        modifier = Modifier.then(if (index == 0) Modifier.focusRequester(firstAction) else Modifier)
                            .then(trap)
                            .then(downToPoster),
                    )
                }
            }
        }
        ui?.failed == true -> {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "Não foi possível consultar onde assistir.",
                    fontSize = 11.sp, lineHeight = 15.sp, color = Veil.Text.copy(alpha = 0.82f),
                )
                Pill(
                    onClick = onRetry, modifier = Modifier.focusRequester(firstAction).then(downToPoster),
                    padding = PaddingValues(horizontal = 13.dp, vertical = 6.dp), soundPitch = 1.04f,
                    animateFocus = !Config.lite,
                ) {
                    Text("Tentar de novo", fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                }
            }
        }
        else -> {
            Text(
                "Consultando onde assistir…",
                fontSize = 11.sp, lineHeight = 15.sp, color = Veil.Text.copy(alpha = 0.68f),
            )
        }
    }
}

// ---- Provider pills (pure helpers first; JVM-tested in ProviderPillsTest) --------------------------

/**
 * The pills of one title, in display order: installed apps first, then the rest, each store at most once
 * (the data layer already puts installed stores first and merges repeated ids; this enforces the visual
 * rule on its own). Pure.
 */
internal fun providerPillOrder(providers: List<WatchNow.Provider>): List<WatchNow.Provider> {
    val seen = HashSet<Int>(providers.size)
    return (providers.filter { it.installed } + providers.filterNot { it.installed }).filter { seen.add(it.id) }
}

private val MAX_AS_WORD = Regex("(^|\\s)max(\\s|$)")

/**
 * Store slug known by its canonical TMDB provider id (Netflix 8, Prime Video 9/119, Disney+ 337, Max
 * 384/1899, Globoplay 307, Apple TV 2/350, Paramount+ 531, Crunchyroll 283, YouTube 192/235) or by
 * normalized name, or null when unknown — never resold "… Amazon Channel"/"… canal" stores. Kept as the
 * name-matching contract (JVM-tested in ProviderPillsTest); the pills load bundled logos through
 * [providerIconSlug].
 */
internal fun providerWordmarkSlug(id: Int, name: String): String? {
    when (id) {
        8 -> return "netflix"
        9, 119 -> return "primevideo"
        337 -> return "disneyplus"
        384, 1899 -> return "max"
        307 -> return "globoplay"
        2, 350 -> return "appletv"
        531 -> return "paramountplus"
        283 -> return "crunchyroll"
        192, 235 -> return "youtube"
    }
    val n = matchKey(name)
    if (n.isEmpty() || "channel" in n || "canal" in n) return null
    return when {
        "netflix" in n -> "netflix"
        "prime video" in n || "primevideo" in n || "amazon video" in n -> "primevideo"
        "disney" in n -> "disneyplus"
        "globoplay" in n || "globo play" in n -> "globoplay"
        "apple tv" in n || "appletv" in n -> "appletv"
        "paramount" in n -> "paramountplus"
        "crunchyroll" in n -> "crunchyroll"
        "youtube" in n -> "youtube"
        "claro" in n -> "clarotv"
        "mercado" in n && "play" in n -> "mercadoplay"
        "looke" in n -> "looke"
        "telecine" in n -> "telecine"
        "pluto" in n -> "plutotv"
        PLEX_WORD.containsMatchIn(n) -> "plex"
        "hbo max" in n || MAX_AS_WORD.containsMatchIn(n) -> "max"
        else -> null
    }
}

/** Lowercase unaccented words of a store name ("Claro tv+" -> "claro tv"), the key used by [providerWordmarkSlug]. */
private fun matchKey(name: String): String =
    java.text.Normalizer.normalize(name.lowercase(), java.text.Normalizer.Form.NFD)
        .replace(MARK_COMBINING, "")
        .replace(Regex("[^a-z0-9]+"), " ")
        .trim()

/**
 * Slug of the bundled provider logo (`res/drawable-nodpi/provider_icon_<slug>.png`) for a store, or null when
 * Veil has no logo for it (the pill then falls back to the installed app icon or TMDB's provider logo).
 * Known stores map by their canonical TMDB provider id first — including the 11 resold plans that reuse their
 * parent store's logo (Claro video, Looke, Paramount+, Max, Adrenalina Pura, MGM+, Telecine, Reserva Imovision,
 * MUBI, Crunchyroll and Apple TV "… Amazon Channel"/"… Apple TV Channel") — then the remaining providers by
 * normalized name. Unknown "… channel"/"… canal" offers never borrow a logo by name. Pure.
 */
internal fun providerIconSlug(id: Int, name: String): String? {
    when (id) {
        2, 350, 2243 -> return "appletv"
        8, 1796 -> return "netflix"
        9, 10, 119, 2100 -> return "primevideo"
        11, 201 -> return "mubi"
        19 -> return "netmovies"
        47, 683 -> return "looke"
        167, 484 -> return "clarotv"
        190 -> return "curiositystream"
        192, 235 -> return "youtube"
        283, 1968 -> return "crunchyroll"
        300 -> return "plutotv"
        307 -> return "globoplay"
        309 -> return "sunnxt"
        315 -> return "hoichoi"
        337 -> return "disneyplus"
        384, 1825, 1899 -> return "max"
        444 -> return "dekkoo"
        447 -> return "belasartes"
        464 -> return "kocowa"
        473 -> return "revry"
        475 -> return "docsville"
        477 -> return "gospelplay"
        499 -> return "oldflix"
        531, 582, 2303 -> return "paramountplus"
        538 -> return "plex"
        544 -> return "libreflix"
        546 -> return "wowpresents"
        551 -> return "magellantv"
        554 -> return "broadwayhd"
        559 -> return "filmzie"
        562 -> return "moviesaints"
        567 -> return "truestory"
        569 -> return "docalliance"
        608 -> return "lovenature"
        623 -> return "tencentvideo"
        677 -> return "eventive"
        692 -> return "cultpix"
        1715 -> return "shahid"
        1771 -> return "takflix"
        1860 -> return "univervideo"
        1875 -> return "runtime"
        1889 -> return "universalplus"
        1920, 2157 -> return "imovision"
        1973 -> return "filmicca"
        2106, 2107 -> return "adrenalina"
        2141, 2142 -> return "mgmplus"
        2156 -> return "telecine"
        2158 -> return "stingray"
        2159 -> return "curtaon"
        2161 -> return "sonyone"
        2167 -> return "cindie"
        2302 -> return "mercadoplay"
        2330 -> return "joltfilm"
        2356 -> return "filmelier"
        2358 -> return "lionsgate"
        2405 -> return "indieflix"
        2478 -> return "foundtv"
        2488 -> return "boxbrazil"
        2555 -> return "bloodstream"
        2565 -> return "movieme"
        2603 -> return "kableone"
        2605 -> return "diamondfilms"
        2607 -> return "arte"
        2608 -> return "aquarius"
        2609 -> return "booh"
        2620 -> return "caixaforum"
        2623 -> return "artiflix"
        2685 -> return "artify"
        2696 -> return "tvbrasilplay"
        2734 -> return "koiplay"
        2765 -> return "pijamafilms"
        2767 -> return "doccanalbrasil"
        2768 -> return "discoverykids"
        2774 -> return "multishow"
        2780 -> return "gloob"
        2789 -> return "lentecurta"
        2791 -> return "justwatch"
        2863 -> return "historyplus"
    }
    // Stores missing from the map above may still match by name (with the "… channel"/"… canal" guard).
    providerWordmarkSlug(id, name)?.let { return it }
    val n = matchKey(name)
    if (n.isEmpty() || "channel" in n || "canal" in n) return null
    return ICON_SLUGS_BY_NAME[n]
}

/** Provider names that match one of the bundled logos, keyed by [matchKey] text. */
private val ICON_SLUGS_BY_NAME: Map<String, String> = mapOf(
    "adrenalina pura" to "adrenalina",
    "apple tv plus" to "appletv",
    "aquarius" to "aquarius",
    "arte" to "arte",
    "artiflix" to "artiflix",
    "artify" to "artify",
    "belas artes a la carte" to "belasartes",
    "bloodstream" to "bloodstream",
    "booh" to "booh",
    "box brazil" to "boxbrazil",
    "box brazil play" to "boxbrazil",
    "broadwayhd" to "broadwayhd",
    "caixaforum" to "caixaforum",
    "cindie" to "cindie",
    "cultpix" to "cultpix",
    "curiosity stream" to "curiositystream",
    "curiositystream" to "curiositystream",
    "curtaon" to "curtaon",
    "dekkoo" to "dekkoo",
    "diamond films" to "diamondfilms",
    "discovery kids" to "discoverykids",
    "doc canal brasil" to "doccanalbrasil",
    "docalliance" to "docalliance",
    "docalliance films" to "docalliance",
    "docsville" to "docsville",
    "eventive" to "eventive",
    "filmelier plus" to "filmelier",
    "filmicca" to "filmicca",
    "filmzie" to "filmzie",
    "found tv" to "foundtv",
    "gloob" to "gloob",
    "gospel play" to "gospelplay",
    "historyplus" to "historyplus",
    "hoichoi" to "hoichoi",
    "indieflix shorts" to "indieflix",
    "jolt film" to "joltfilm",
    "justwatch" to "justwatch",
    "justwatch tv" to "justwatch",
    "justwatch tv beta" to "justwatch",
    "kableone" to "kableone",
    "kocowa" to "kocowa",
    "koiplay" to "koiplay",
    "lente curta" to "lentecurta",
    "libreflix" to "libreflix",
    "lionsgate" to "lionsgate",
    "love nature" to "lovenature",
    "magellan tv" to "magellantv",
    "mgm" to "mgmplus",
    "mgm plus" to "mgmplus",
    "movieme" to "movieme",
    "moviesaints" to "moviesaints",
    "mubi" to "mubi",
    "multishow" to "multishow",
    "netmovies" to "netmovies",
    "oldflix" to "oldflix",
    "paramount plus" to "paramountplus",
    "pijama films" to "pijamafilms",
    "reserva imovision" to "imovision",
    "revry" to "revry",
    "runtime" to "runtime",
    "shahid vip" to "shahid",
    "sony one" to "sonyone",
    "stingray" to "stingray",
    "sun nxt" to "sunnxt",
    "sunnxt" to "sunnxt",
    "takflix" to "takflix",
    "tencent video" to "tencentvideo",
    "true story" to "truestory",
    "tv brasil play" to "tvbrasilplay",
    "univer video" to "univervideo",
    "universal" to "universalplus",
    "universal plus" to "universalplus",
    "wow presents plus" to "wowpresents",
)

/**
 * Bundled provider logo (`res/drawable-nodpi/provider_icon_<slug>.png`) for an icon slug, or 0 when the asset
 * is not in the APK (the pill then falls back to the installed app icon or TMDB's logo). Direct `R.drawable`
 * references, so release resource shrinking keeps every asset that is actually used; a new PNG only needs its
 * case added here and its surface to [providerSurface].
 */
private fun bundledIcon(slug: String): Int = when (slug) {
    "max" -> R.drawable.provider_icon_max
    "primevideo" -> R.drawable.provider_icon_primevideo
    "netflix" -> R.drawable.provider_icon_netflix
    "disneyplus" -> R.drawable.provider_icon_disneyplus
    "paramountplus" -> R.drawable.provider_icon_paramountplus
    "crunchyroll" -> R.drawable.provider_icon_crunchyroll
    "youtube" -> R.drawable.provider_icon_youtube
    "plex" -> R.drawable.provider_icon_plex
    "globoplay" -> R.drawable.provider_icon_globoplay
    "appletv" -> R.drawable.provider_icon_appletv
    "plutotv" -> R.drawable.provider_icon_plutotv
    "clarotv" -> R.drawable.provider_icon_clarotv
    "looke" -> R.drawable.provider_icon_looke
    "telecine" -> R.drawable.provider_icon_telecine
    "mercadoplay" -> R.drawable.provider_icon_mercadoplay
    "belasartes" -> R.drawable.provider_icon_belasartes
    "imovision" -> R.drawable.provider_icon_imovision
    "justwatch" -> R.drawable.provider_icon_justwatch
    "mubi" -> R.drawable.provider_icon_mubi
    "netmovies" -> R.drawable.provider_icon_netmovies
    "curiositystream" -> R.drawable.provider_icon_curiositystream
    "revry" -> R.drawable.provider_icon_revry
    "docsville" -> R.drawable.provider_icon_docsville
    "oldflix" -> R.drawable.provider_icon_oldflix
    "gospelplay" -> R.drawable.provider_icon_gospelplay
    "libreflix" -> R.drawable.provider_icon_libreflix
    "wowpresents" -> R.drawable.provider_icon_wowpresents
    "magellantv" -> R.drawable.provider_icon_magellantv
    "broadwayhd" -> R.drawable.provider_icon_broadwayhd
    "filmzie" -> R.drawable.provider_icon_filmzie
    "moviesaints" -> R.drawable.provider_icon_moviesaints
    "dekkoo" -> R.drawable.provider_icon_dekkoo
    "truestory" -> R.drawable.provider_icon_truestory
    "docalliance" -> R.drawable.provider_icon_docalliance
    "hoichoi" -> R.drawable.provider_icon_hoichoi
    "eventive" -> R.drawable.provider_icon_eventive
    "lovenature" -> R.drawable.provider_icon_lovenature
    "cultpix" -> R.drawable.provider_icon_cultpix
    "takflix" -> R.drawable.provider_icon_takflix
    "sunnxt" -> R.drawable.provider_icon_sunnxt
    "univervideo" -> R.drawable.provider_icon_univervideo
    "runtime" -> R.drawable.provider_icon_runtime
    "shahid" -> R.drawable.provider_icon_shahid
    "filmicca" -> R.drawable.provider_icon_filmicca
    "adrenalina" -> R.drawable.provider_icon_adrenalina
    "mgmplus" -> R.drawable.provider_icon_mgmplus
    "stingray" -> R.drawable.provider_icon_stingray
    "curtaon" -> R.drawable.provider_icon_curtaon
    "filmelier" -> R.drawable.provider_icon_filmelier
    "joltfilm" -> R.drawable.provider_icon_joltfilm
    "foundtv" -> R.drawable.provider_icon_foundtv
    "kocowa" -> R.drawable.provider_icon_kocowa
    "boxbrazil" -> R.drawable.provider_icon_boxbrazil
    "sonyone" -> R.drawable.provider_icon_sonyone
    "bloodstream" -> R.drawable.provider_icon_bloodstream
    "movieme" -> R.drawable.provider_icon_movieme
    "universalplus" -> R.drawable.provider_icon_universalplus
    "kableone" -> R.drawable.provider_icon_kableone
    "diamondfilms" -> R.drawable.provider_icon_diamondfilms
    "arte" -> R.drawable.provider_icon_arte
    "aquarius" -> R.drawable.provider_icon_aquarius
    "booh" -> R.drawable.provider_icon_booh
    "caixaforum" -> R.drawable.provider_icon_caixaforum
    "artiflix" -> R.drawable.provider_icon_artiflix
    "artify" -> R.drawable.provider_icon_artify
    "lionsgate" -> R.drawable.provider_icon_lionsgate
    "tvbrasilplay" -> R.drawable.provider_icon_tvbrasilplay
    "koiplay" -> R.drawable.provider_icon_koiplay
    "pijamafilms" -> R.drawable.provider_icon_pijamafilms
    "cindie" -> R.drawable.provider_icon_cindie
    "discoverykids" -> R.drawable.provider_icon_discoverykids
    "doccanalbrasil" -> R.drawable.provider_icon_doccanalbrasil
    "multishow" -> R.drawable.provider_icon_multishow
    "gloob" -> R.drawable.provider_icon_gloob
    "lentecurta" -> R.drawable.provider_icon_lentecurta
    "tencentvideo" -> R.drawable.provider_icon_tencentvideo
    "indieflix" -> R.drawable.provider_icon_indieflix
    "historyplus" -> R.drawable.provider_icon_historyplus
    else -> 0
}

/** Whole-pill brand surface for a bundled logo slug: 55 tints cover the 78 stores; unknown stores get #1A1E26. */
internal fun providerSurface(slug: String?): Color = when (slug) {
    "max" -> Color(0xFF171935)
    "primevideo", "disneyplus", "paramountplus" -> Color(0xFF10213A)
    "netflix" -> Color(0xFF210D11)
    "crunchyroll", "looke" -> Color(0xFF301D13)
    "youtube" -> Color(0xFF261517)
    "plex", "appletv", "telecine", "mercadoplay",
    "docalliance", "filmicca", "joltfilm", "sonyone",
    "diamondfilms", "artiflix" -> Color(0xFF1A1E26)
    "globoplay" -> Color(0xFF31171E)
    "plutotv", "justwatch" -> Color(0xFF252218)
    "clarotv" -> Color(0xFF30161E)
    "belasartes" -> Color(0xFF2A1715)
    "imovision", "adrenalina" -> Color(0xFF2A1418)
    "mubi" -> Color(0xFF131740)
    "netmovies" -> Color(0xFF2A1640)
    "curiositystream" -> Color(0xFF2E2411)
    "revry" -> Color(0xFF2A1226)
    "docsville" -> Color(0xFF2E1B12)
    "oldflix" -> Color(0xFF10203E)
    "gospelplay", "historyplus" -> Color(0xFF272110)
    "libreflix" -> Color(0xFF0F272B)
    "wowpresents" -> Color(0xFF33200F)
    "magellantv" -> Color(0xFF10222E)
    "broadwayhd" -> Color(0xFF10262A)
    "filmzie", "runtime" -> Color(0xFF2A2410)
    "moviesaints" -> Color(0xFF101C33)
    "dekkoo" -> Color(0xFF2A141A)
    "truestory" -> Color(0xFF262310)
    "hoichoi", "kableone", "booh" -> Color(0xFF30141A)
    "eventive", "tvbrasilplay" -> Color(0xFF10203A)
    "lovenature" -> Color(0xFF12261A)
    "cultpix" -> Color(0xFF2B1220)
    "takflix" -> Color(0xFF1D1440)
    "sunnxt" -> Color(0xFF2E1418)
    "univervideo" -> Color(0xFF121A33)
    "shahid" -> Color(0xFF0E2A26)
    "mgmplus" -> Color(0xFF262112)
    "stingray" -> Color(0xFF10242B)
    "curtaon", "filmelier" -> Color(0xFF2B1D12)
    "foundtv", "bloodstream" -> Color(0xFF2B1418)
    "kocowa", "caixaforum" -> Color(0xFF1E1438)
    "boxbrazil", "tencentvideo" -> Color(0xFF101E38)
    "movieme" -> Color(0xFF1E1838)
    "universalplus" -> Color(0xFF111A33)
    "arte" -> Color(0xFF3A1B12)
    "aquarius" -> Color(0xFF3A1D12)
    "artify" -> Color(0xFF2E1E12)
    "lionsgate" -> Color(0xFF301A14)
    "koiplay" -> Color(0xFF2A1E12)
    "pijamafilms" -> Color(0xFF282310)
    "cindie" -> Color(0xFF251A22)
    "discoverykids" -> Color(0xFF221A26)
    "doccanalbrasil" -> Color(0xFF0F2529)
    "multishow" -> Color(0xFF2B1E14)
    "gloob" -> Color(0xFF2A1628)
    "lentecurta" -> Color(0xFF12281A)
    "indieflix" -> Color(0xFF101E36)
    else -> Color(0xFF1A1E26)
}

/**
 * Provider pill: fixed 56 × 38 dp capsule with a 32 × 24 dp logo box (ContentScale.Fit) over the brand
 * surface from [providerSurface]. Installed apps carry the 1 dp accent border; focus adds the 2 dp white
 * ring, which stays visible without changing the original logo colours.
 */
@Composable
private fun ProviderPill(
    provider: WatchNow.Provider,
    appIcon: ImageBitmap?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val slug = remember(provider.id, provider.name) { providerIconSlug(provider.id, provider.name) }
    val surface = remember(slug) { providerSurface(slug) }
    val action = if (provider.installed) "Abrir ${provider.name}" else "Ver ${provider.name} na Play Store"
    val offerLabel = remember(provider.types) {
        provider.types.sortedBy { it.ordinal }.joinToString(" · ") {
            when (it) {
                WatchNow.ProviderType.FLATRATE -> "Assinatura"
                WatchNow.ProviderType.FREE -> "Grátis"
                WatchNow.ProviderType.ADS -> "Com anúncios"
                WatchNow.ProviderType.RENT -> "Aluguel"
                WatchNow.ProviderType.BUY -> "Compra"
            }
        }
    }
    Surface(
        onClick = { Sfx.select(); onClick() },
        modifier = modifier
            .semantics(mergeDescendants = true) { contentDescription = listOf(action, offerLabel).filter(String::isNotBlank).joinToString(", ") }
            .focusSound(0.94f),
        shape = ClickableSurfaceDefaults.shape(PILL_SHAPE),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = surface, contentColor = Veil.Text,
            focusedContainerColor = surface, focusedContentColor = Veil.Text,
            pressedContainerColor = surface, pressedContentColor = Veil.Text,
        ),
        border = ClickableSurfaceDefaults.border(
            border = Border(
                BorderStroke(1.dp, if (provider.installed) Veil.Accent.copy(alpha = 0.62f) else Veil.Line),
                shape = PILL_SHAPE,
            ),
            focusedBorder = Border(BorderStroke(2.dp, Veil.Text), shape = PILL_SHAPE),
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = if (Config.stillHomeArt) 1f else 1.03f),
        glow = ClickableSurfaceDefaults.glow(focusedGlow = Glow.None),
    ) {
        if (offerLabel.isEmpty()) {
            Box(Modifier.size(PILL_WIDTH, PILL_HEIGHT), contentAlignment = Alignment.Center) {
                ProviderMark(provider, slug, appIcon)
            }
        } else {
            Row(
                Modifier.heightIn(min = PILL_HEIGHT).padding(horizontal = 9.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(PILL_ICON_WIDTH, PILL_ICON_HEIGHT), contentAlignment = Alignment.Center) {
                    ProviderMark(provider, slug, appIcon)
                }
                Text(offerLabel, fontSize = 9.sp, lineHeight = 11.sp, fontWeight = FontWeight.SemiBold, maxLines = 2)
            }
        }
    }
}

/**
 * Logo inside the pill's 32 × 24 dp box: the bundled store logo when [slug] has one, else the installed app
 * icon (24 dp, rounded) or TMDB's provider logo; while that logo loads (or when it is missing) the store name
 * in small centred text fills the box.
 */
@Composable
private fun ProviderMark(provider: WatchNow.Provider, slug: String?, appIcon: ImageBitmap?) {
    val icon = slug?.let(::bundledIcon) ?: 0
    Box(Modifier.size(PILL_ICON_WIDTH, PILL_ICON_HEIGHT), contentAlignment = Alignment.Center) {
        when {
            icon != 0 -> Image(
                painter = painterResource(icon),
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize(),
            )
            appIcon != null -> Image(
                bitmap = appIcon, contentDescription = null, contentScale = ContentScale.Fit,
                modifier = Modifier.size(24.dp).clip(RoundedCornerShape(5.dp)),
            )
            else -> {
                val context = LocalContext.current
                val url = provider.logo("w185")
                var loaded by remember(url) { mutableStateOf(false) }
                if (!loaded) {
                    Text(
                        provider.name, fontSize = 7.5.sp, lineHeight = 9.sp, fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                if (url != null) {
                    val request = remember(context, url) {
                        ImageRequest.Builder(context).data(url).size(96).crossfade(false).build()
                    }
                    AsyncImage(
                        model = request, contentDescription = null, contentScale = ContentScale.Fit,
                        onSuccess = { loaded = true }, onError = { loaded = false },
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        }
    }
}

/**
 * Static capsule shown when no store in Brazil carries the title: "Indisponível" with a quiet padlock,
 * same dark capsule family as the provider pills but dimmer and NEVER focusable (there is nothing to
 * open — §6: nothing non-actionable takes focus). No period, no long sentence.
 */
@Composable
private fun UnavailablePill() {
    val shape = RoundedCornerShape(50)
    Row(
        modifier = Modifier.padding(vertical = 2.dp)
            .height(PILL_HEIGHT).clip(shape)
            .background(PILL_BG_DIM).border(BorderStroke(1.dp, Veil.Line), shape).padding(horizontal = 18.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(
            VeilIcons.Lock, contentDescription = null, tint = Veil.Text.copy(alpha = 0.55f),
            modifier = Modifier.size(13.dp),
        )
        Text(
            "Indisponível", fontSize = 12.sp, lineHeight = 14.sp, fontWeight = FontWeight.SemiBold,
            letterSpacing = 0.2.sp, color = Veil.Text.copy(alpha = 0.8f), maxLines = 1,
        )
    }
}

/** The catalogue along the bottom: 110 x 165 dp posters (TMDB w342), focused ones grow slightly and get a white ring. */
@Composable
private fun PosterRow(
    titles: List<WatchNow.Title>,
    selectedKey: String?,
    listState: androidx.compose.foundation.lazy.LazyListState,
    focusKey: (String) -> FocusRequester,
    onFocus: (WatchNow.Title) -> Unit,
    onOpen: (WatchNow.Title) -> Unit,
    onDown: (() -> Boolean)?,
    onUp: (() -> Boolean)?,
    modifier: Modifier = Modifier,
) {
    LazyRow(
        state = listState,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(start = NOW_EDGE, end = NOW_EDGE, top = 4.dp),
        modifier = modifier.fillMaxWidth().then(
            if (Config.stillHomeArt) Modifier else Modifier.edgeFade(listState.canScrollBackward, listState.canScrollForward),
        ),
    ) {
        itemsIndexed(titles, key = { _, t -> t.key }, contentType = { _, _ -> "title" }) { _, t ->
            PosterCard(
                title = t,
                selected = t.key == selectedKey,
                focusRequester = focusKey(t.key),
                onClick = { onOpen(t) },
                onFocused = { onFocus(t) },
                onDown = onDown,
                onUp = onUp,
            )
        }
    }
}

@Composable
private fun PosterCard(
    title: WatchNow.Title,
    selected: Boolean,
    focusRequester: FocusRequester,
    onClick: () -> Unit,
    onFocused: () -> Unit,
    onDown: (() -> Boolean)?,
    onUp: (() -> Boolean)?,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val lite = Config.lite
    var focused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(if (focused && !lite) 1.05f else 1f, tween(140), label = "poster-scale")
    val posterAlpha by animateFloatAsState(if (focused || selected) 1f else 0.72f, tween(160), label = "poster-alpha")
    val shape = RoundedCornerShape(10.dp)
    val url = title.poster(342)
    val request = remember(url) {
        url?.let { ImageRequest.Builder(context).data(it).crossfade(false).build() }
    }
    Column(modifier.width(110.dp), horizontalAlignment = Alignment.Start) {
        Surface(
            onClick = { Sfx.select(); onClick() },
            modifier = Modifier.size(110.dp, 165.dp)
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                    alpha = posterAlpha
                    compositingStrategy = CompositingStrategy.ModulateAlpha
                }
                .focusRequester(focusRequester)
                .onFocusChanged {
                    focused = it.isFocused
                    if (it.isFocused) onFocused()
                }
                .onPreviewKeyEvent { e ->
                    if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                    when (e.key.nativeKeyCode) {
                        KeyEvent.KEYCODE_DPAD_DOWN -> onDown?.invoke() == true
                        KeyEvent.KEYCODE_DPAD_UP -> onUp?.invoke() == true
                        else -> false
                    }
                },
            shape = ClickableSurfaceDefaults.shape(shape),
            colors = ClickableSurfaceDefaults.colors(
                containerColor = Color(0xFF1A1D24), contentColor = Veil.Text,
                focusedContainerColor = Color(0xFF1A1D24), focusedContentColor = Veil.Text,
            ),
            border = ClickableSurfaceDefaults.border(
                border = Border(BorderStroke(2.dp, Color.Transparent), shape = shape),
                focusedBorder = Border(BorderStroke(2.dp, Color.White), shape = shape),
            ),
            scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
            glow = ClickableSurfaceDefaults.glow(
                focusedGlow = if (lite) Glow.None else Glow(elevationColor = Color.Black.copy(alpha = 0.5f), elevation = 14.dp),
            ),
        ) {
            Box(Modifier.fillMaxSize().background(Color(0xFF232731)), contentAlignment = Alignment.Center) {
                if (request != null) {
                    AsyncImage(
                        model = request, contentDescription = null, contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    Icon(
                        VeilIcons.Play, contentDescription = null, tint = Color.White.copy(alpha = 0.35f),
                        modifier = Modifier.size(28.dp),
                    )
                }
            }
        }
        Text(
            title.title, fontSize = 11.sp, lineHeight = 14.sp,
            fontWeight = if (focused || selected) FontWeight.Bold else FontWeight.Medium,
            color = Veil.Text.copy(alpha = if (focused || selected) 1f else 0.8f),
            maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 5.dp, start = 1.dp, end = 1.dp),
        )
    }
}

/** Shown in place of the screen content when the catalogue is loading for the first time or failed. */
@Composable
private fun CatalogMessage(loading: Boolean, onRetry: () -> Unit, modifier: Modifier = Modifier) {
    val retryFocus = remember { FocusRequester() }
    if (!loading) {
        LaunchedEffect(Unit) {
            withFrameMillis { }
            delay(60)
            runCatching { retryFocus.requestFocus() }
        }
    }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            if (loading) "Carregando títulos…" else "Não foi possível carregar os títulos.",
            fontSize = 24.sp, fontWeight = FontWeight.ExtraBold,
        )
        if (!loading) {
            Text("Confira a conexão e tente de novo.", fontSize = 12.sp, color = Veil.Text.copy(alpha = 0.75f))
            Spacer(Modifier.height(8.dp))
            Pill(onClick = onRetry, modifier = Modifier.focusRequester(retryFocus), animateFocus = !Config.lite) {
                Text("Tentar de novo", fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}
