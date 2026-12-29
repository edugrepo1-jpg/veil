@file:OptIn(ExperimentalTvMaterial3Api::class)

package dev.veil.launcher.ui

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.view.KeyEvent
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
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
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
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
private val NOW_BG = Color(0xFF07080B)

// Provider pills: dark capsules shaped like the streaming apps' own logo buttons (horizontal, fully rounded,
// thin border, only the wordmark inside). Installed apps keep the official colours and an accent rim; the
// others show the wordmark in silver on a quieter rim. Both are focusable (OK opens the app or the Play Store).
private val PILL_HEIGHT = 44.dp
private val PILL_LOGO_HEIGHT = 19.dp
private val PILL_LOGO_MAX_W = 108.dp
private val PILL_ICON = 22.dp
private val PILL_PAD_H = 18.dp
private val PILL_GAP = 10.dp
private val PILL_ROOM = 4.dp // horizontal room so the focused pill's 1.03x scale and 2 dp ring are never clipped
private const val PILL_FOCUS_SCALE = 1.03f
private val PILL_BG = Color(0xFF0B0D12) // the standard's provider logo tile colour (§2)
private val PILL_BG_DIM = Color(0xE60B0D12) // not installed: the same tile, a hair translucent
private val PILL_BG_FOCUSED = Color(0xFF1B1F29)
private val WORDMARK_SILVER = Color(0xFFA9AFBA)
private val WORDMARK_SILVER_FOCUSED = Color(0xFFE2E6EC)

// TMDB provider logos are opaque square tiles; the not-installed pill desaturates them (and lowers alpha in
// ProviderMark) instead of a SrcIn tint, which would turn the whole tile into a flat silver square.
private val GRAY_LOGO = ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(0f) })

/** TMDB's required notice; the footer shows it after the [WatchNow.ATTRIBUTION] credit ("Dados via JustWatch · TMDB"). */
private const val TMDB_NOTICE = "Este produto usa a API do TMDB, mas não é endossado ou certificado pelo TMDB."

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
 * pills, installed apps first in colour, the rest in silver (OK opens the app or its Play Store page). A row of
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
    val titles = remember(rows) { rows.flatMap { it.titles }.distinctBy { it.key } }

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
            details[t.key] = DetailUi(cached)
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
            fresh != null -> DetailUi(fresh)
            cached == null -> DetailUi(null, loading = false, failed = true)
            else -> DetailUi(cached, loading = false, failed = false)
        }
    }

    val ui = selectedNow?.let { details[it.key] }
    val shown = ui?.detail?.title ?: selectedNow
    val availability = ui?.detail?.availability
    val backdropUrl = shown?.backdrop(1280)
    val logoUrl = ui?.detail?.title?.logo("w500")
    LaunchedEffect(logoUrl) { logoUrl?.let { runCatching { LogoCheck.check(context, it) } } }
    val logo = logoUrl?.takeIf { LogoCheck.readable[it] == true }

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
                            ui = ui,
                            logo = logo,
                            onRetry = {
                                retries[shown.key] = (retries[shown.key] ?: 0) + 1
                                details[shown.key] = DetailUi(loading = true)
                            },
                            firstAction = firstAction,
                            onBackToPoster = backToPoster,
                            modifier = Modifier.align(Alignment.TopStart).padding(start = NOW_EDGE, top = 16.dp).width(486.dp),
                        )
                    }
                }
            }
        }

        Text(
            "${WatchNow.ATTRIBUTION}  ·  $TMDB_NOTICE",
            fontSize = 9.sp, lineHeight = 11.sp, color = Veil.Text.copy(alpha = 0.68f),
            maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.align(Alignment.BottomStart).fillMaxWidth()
                .padding(start = NOW_EDGE, end = NOW_EDGE, bottom = 12.dp),
        )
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
 * square, the genres and the small TMDB percentage ring, the synopsis and "Onde assistir". With the stores now
 * in a single 44 dp row of logo pills (no group lines), the synopsis keeps the standard two lines everywhere:
 * the tallest case, a two-line text title plus two synopsis lines plus the pill row, measures ~194 dp
 * (kicker 13 + title 64 + meta 26 + synopsis 28 + label 14 + spacer 1 + pills 48) against the ~244–249 dp
 * between the panel top (78 dp) and the poster rail (~322–327 dp) on 1080p, leaving ~50–55 dp of air; a
 * 36 dp logo title measures ~176 dp and a one-line text title ~162 dp (~28 dp less without an overview).
 */
@Composable
private fun Panel(
    state: LauncherState,
    shown: WatchNow.Title,
    ui: DetailUi?,
    logo: String?,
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
        )
        if (logo != null) {
            // +8 dp of air under the kicker (2 dp before; the Home hero wears ~11 dp): the logo box top lands
            // ~13.5 dp below the kicker ink. The box stays capped at 36 dp (was 44 dp), which keeps the tallest
            // panel (~194 dp, two-line text title) well above the poster rail (~176 dp with this logo box).
            AsyncImage(
                model = logo, contentDescription = shown.title, contentScale = ContentScale.Fit,
                alignment = Alignment.CenterStart,
                modifier = Modifier.padding(top = 10.dp).heightIn(max = 36.dp).widthIn(max = 300.dp),
            )
        } else {
            // No top padding: the 32 sp line box already carries ~11 dp of leading above the capitals, so the
            // ink-to-ink gap to the kicker (~14.5 dp) matches the logo branch (~13.5 dp); 9-10 dp of padding
            // here would open a ~23 dp hole above the title.
            Text(
                shown.title, fontSize = 32.sp, lineHeight = 32.sp, fontWeight = FontWeight.ExtraBold,
                letterSpacing = (-1.1).sp, maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
        }
        // Year, age rating, genres and the small TMDB ring on one left-aligned line (the ring is not floating
        // in the middle of the panel, and stays compact like on the Home hero).
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            MetaLine(shown.year, shown.certification, shown.genres, Modifier.weight(1f, fill = false))
            shown.percent?.let { percent -> TmdbScore(percent = percent, compact = true) }
        }
        if (shown.overview.isNotBlank()) {
            // No top padding: the meta line is 26 dp tall (ring) with its text centred, and the 11 sp line box
            // adds ~2.5 dp above the ink, so the synopsis still reads ~9 dp below the genres. Two lines, as in
            // the standard: the pill row below has a fixed height, so there is no dense case to yield to.
            Text(
                shown.overview, fontSize = 11.sp, lineHeight = 14.sp, color = Veil.Text.copy(alpha = 0.82f),
                maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
        }
        // Only the section title here: the attribution used to sit at the right edge of this 486 dp column
        // (mid-screen, reading like a caption of the provider pills). The mandatory credit + TMDB notice stay
        // in the footer across the bottom of the screen. 1 dp under the synopsis (was 5 dp): the synopsis line
        // box already leaves descender room below the ink.
        Text(
            "ONDE ASSISTIR", fontSize = 10.5.sp, lineHeight = 13.sp, fontWeight = FontWeight.Bold,
            letterSpacing = 1.3.sp, modifier = Modifier.padding(top = 1.dp),
        )
        Spacer(Modifier.height(1.dp))
        ProviderArea(state, shown, ui, onRetry, firstAction, onBackToPoster)
    }
}

/**
 * "Onde assistir": every store that carries the title in one row of logo pills — installed apps first in full
 * colour (accent rim), the rest in silver (OK opens their Play Store page) — plus the static "Indisponível"
 * capsule when no store has it, the loading line and the error row with "Tentar de novo".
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
    val availability = ui?.detail?.availability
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
 * Slug of the official wordmark bundled as `res/drawable-nodpi/provider_wordmark_<slug>.png`, or null when
 * Veil has no wordmark for the store (the pill then shows TMDB's provider logo). Known stores map by their
 * canonical TMDB provider id (Netflix 8, Prime Video 9/119, Disney+ 337, Max 384/1899, Globoplay 307,
 * Apple TV 2/350, Paramount+ 531, Crunchyroll 283, YouTube 192/235); anything else is matched by normalized
 * name — never resold "… Amazon Channel"/"… canal" stores, which keep their own TMDB art. Pure.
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
 * One provider as a dark capsule holding only its wordmark — the streaming apps' own logo-button shape
 * (44 dp tall, fully rounded, hairline rim, logo 19 dp high; width follows the logo). Installed apps show
 * the official colours with the theme accent as a thin rim (the old "Você tem" cue, now without any text);
 * the others show the wordmark in silver on a quieter rim. Focus is always the standard 2 dp white ring
 * plus a subtle scale-up and glow (no white fill, so the logo keeps its colours/legibility). Both kinds
 * are focusable: OK opens the app or the Play Store page (the screen never decides which — [LauncherState.openOnStore]).
 */
@Composable
private fun ProviderPill(provider: WatchNow.Provider, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val lite = Config.lite
    val installed = provider.installed
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(50)
    val scale by animateFloatAsState(
        if (focused && !lite) PILL_FOCUS_SCALE else 1f, tween(140), label = "pill-scale",
    )
    val ringColor by animateColorAsState(
        when {
            focused -> Color.White
            installed -> Veil.Accent.copy(alpha = 0.58f)
            else -> Veil.Line
        },
        tween(140), label = "pill-ring-color",
    )
    val container by animateColorAsState(
        when {
            focused -> PILL_BG_FOCUSED
            installed -> PILL_BG
            else -> PILL_BG_DIM
        },
        tween(140), label = "pill-container",
    )
    val ringWidth by animateDpAsState(if (focused) 2.dp else 1.dp, tween(140), label = "pill-ring-width")
    val label = if (installed) "Abrir ${provider.name}" else "Instalar ${provider.name} na Play Store"
    Surface(
        onClick = { Sfx.select(); onClick() },
        modifier = modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .semantics(mergeDescendants = true) { contentDescription = label }
            .focusSound(0.94f)
            .onFocusChanged { focused = it.isFocused },
        shape = ClickableSurfaceDefaults.shape(shape),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = container, contentColor = Veil.Text,
            focusedContainerColor = container, focusedContentColor = Veil.Text,
            pressedContainerColor = PILL_BG_FOCUSED, pressedContentColor = Veil.Text,
        ),
        border = ClickableSurfaceDefaults.border(
            border = Border(BorderStroke(ringWidth, ringColor), shape = shape),
            focusedBorder = Border(BorderStroke(ringWidth, ringColor), shape = shape),
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
        glow = ClickableSurfaceDefaults.glow(
            focusedGlow = if (lite) Glow.None else Glow(elevationColor = Color.Black.copy(alpha = 0.55f), elevation = 14.dp),
        ),
    ) {
        Row(
            Modifier.height(PILL_HEIGHT).padding(horizontal = PILL_PAD_H),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            ProviderMark(provider, focused)
        }
    }
}

/**
 * What sits inside the capsule: the store's bundled wordmark when there is one (`provider_wordmark_<slug>`),
 * else TMDB's provider logo, else a neutral monogram disc. Never the store's name as text. Installed apps
 * keep the official colours; the others are tinted silver (a brighter silver while focused) — or, for the
 * opaque TMDB square logos, desaturated and dimmed.
 */
@Composable
private fun ProviderMark(provider: WatchNow.Provider, focused: Boolean) {
    val context = LocalContext.current
    val wordmark = remember(provider.id, provider.name) {
        providerWordmarkSlug(provider.id, provider.name)?.let(::bundledWordmark) ?: 0
    }
    if (wordmark != 0) {
        // Transparent wordmark PNGs: a SrcIn tint turns the official colours into a clean silver silhouette.
        val tint = when {
            provider.installed -> null
            focused -> ColorFilter.tint(WORDMARK_SILVER_FOCUSED)
            else -> ColorFilter.tint(WORDMARK_SILVER)
        }
        Image(
            painter = painterResource(wordmark), contentDescription = null, contentScale = ContentScale.Fit,
            colorFilter = tint, modifier = Modifier.height(PILL_LOGO_HEIGHT).widthIn(max = PILL_LOGO_MAX_W),
        )
        return
    }
    val url = provider.logo("w185")
    val request = remember(url) { url?.let { ImageRequest.Builder(context).data(it).crossfade(false).build() } }
    if (request != null) {
        // Opaque square TMDB logo: grayscale + lower alpha when the app is not installed, so the tile and its
        // glyph stay recognisable in gray instead of becoming a flat silver block.
        AsyncImage(
            model = request, contentDescription = null, contentScale = ContentScale.Fit,
            colorFilter = if (provider.installed) null else GRAY_LOGO,
            modifier = Modifier.size(PILL_ICON).graphicsLayer {
                alpha = if (provider.installed) 1f else if (focused) 0.92f else 0.62f
            },
        )
        return
    }
    // Defensive: TMDB gave neither a wordmark nor a logo — a neutral monogram disc instead of the store name.
    Box(
        Modifier.size(PILL_ICON).clip(RoundedCornerShape(50))
            .background(Color.White.copy(alpha = if (focused) 0.22f else 0.12f)),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            provider.name.trim().take(1).uppercase().ifEmpty { "?" },
            fontSize = 11.sp, lineHeight = 11.sp, fontWeight = FontWeight.ExtraBold,
            color = when {
                provider.installed -> Veil.Text
                focused -> WORDMARK_SILVER_FOCUSED
                else -> WORDMARK_SILVER
            },
        )
    }
}

/**
 * Bundled official wordmark (`res/drawable-nodpi/provider_wordmark_<slug>.png`) for a wordmark slug, or 0
 * when the asset is not in the APK yet (the pill then falls back to TMDB's logo — Mercado Play, Telecine
 * and Plex today). Direct `R.drawable` references, so release resource shrinking keeps every asset that
 * is actually used; a new PNG only needs its case added here.
 */
private fun bundledWordmark(slug: String): Int = when (slug) {
    "netflix" -> R.drawable.provider_wordmark_netflix
    "primevideo" -> R.drawable.provider_wordmark_primevideo
    "disneyplus" -> R.drawable.provider_wordmark_disneyplus
    "max" -> R.drawable.provider_wordmark_max
    "globoplay" -> R.drawable.provider_wordmark_globoplay
    "appletv" -> R.drawable.provider_wordmark_appletv
    "paramountplus" -> R.drawable.provider_wordmark_paramountplus
    "crunchyroll" -> R.drawable.provider_wordmark_crunchyroll
    "youtube" -> R.drawable.provider_wordmark_youtube
    "clarotv" -> R.drawable.provider_wordmark_clarotv
    "looke" -> R.drawable.provider_wordmark_looke
    "plutotv" -> R.drawable.provider_wordmark_plutotv
    else -> 0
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
        modifier = Modifier.height(PILL_HEIGHT).clip(shape)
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
