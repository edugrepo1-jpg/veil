@file:OptIn(ExperimentalTvMaterial3Api::class)

package dev.veil.launcher.ui

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.withFrameMillis
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.zIndex
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Icon
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.LocalContentColor
import androidx.tv.material3.Text
import coil.compose.AsyncImage
import coil.request.ImageRequest
import dev.veil.launcher.AppSheet
import dev.veil.launcher.LauncherState
import dev.veil.launcher.Screen
import dev.veil.launcher.data.Config
import dev.veil.launcher.data.Service
import dev.veil.launcher.data.Sources
import dev.veil.launcher.data.Tmdb
import dev.veil.launcher.data.WatchItem
import dev.veil.launcher.data.WatchNow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.withContext

private val EDGE = 48.dp

private fun LauncherState.homeHero(): WatchItem? =
    focused?.takeUnless { it.category == "Canal" } ?: items.firstOrNull { it.category != "Canal" }

@Composable
fun HomeScreen(state: LauncherState) {
    val stillArt = Config.stillHomeArt
    var hero by remember(state) { mutableStateOf(state.homeHero()) }
    LaunchedEffect(state, stillArt) {
        snapshotFlow { state.homeHero() }.collectLatest { item ->
            if (stillArt && hero != null && hero?.key != item?.key) delay(320)
            hero = item
        }
    }
    val firstFocus = remember { FocusRequester() }
    val firstWatchFocus = remember { FocusRequester() }
    val requesters = remember { HashMap<String, FocusRequester>() }
    val focusKey: (String) -> FocusRequester = remember(requesters) {
        { key -> requesters.getOrPut(key) { FocusRequester() } }
    }

    // On start and each time Home is pressed: go back to the item last used on Home (e.g. the app you
    // launched); fall back to the first title or app. Not re-run when history loads, so focus never jumps
    // while you're moving around. apps.isEmpty() only flips once, on a cold start (well under a second).
    LaunchedEffect(state.homeTick, state.apps.isEmpty()) {
        delay(60)
        val last = state.lastFocusKey?.let { requesters[it] }
        val ok = last != null && runCatching { last.requestFocus() }.isSuccess
        if (!ok) {
            val hasWatchFocus = runCatching { firstWatchFocus.requestFocus() }.isSuccess
            if (!hasWatchFocus) runCatching { firstFocus.requestFocus() }
        }
    }

    // Colour and frost come from the small card image (the same picture as the 4K backdrop): both are
    // shrunk to ~100-200 px anyway, so decoding the 4K original three times per card change was wasted.
    // On the "Onde assistir" card: the title in front there, on Home's backdrop.
    val front = if (state.watchNowFocused) state.watchNowTitle else null
    val backdrop = front?.backdrop(1280) ?: hero?.backdrop ?: hero?.thumb
    val smallArt = front?.backdrop(780) ?: hero?.thumb ?: backdrop
    if (!stillArt) ArtTintEffect(smallArt, active = !state.veilMenuOpen)

    // Check title logos ahead of time, so the hero can show them without a text-to-logo swap.
    val context = LocalContext.current
    if (stillArt) {
        LaunchedEffect(hero?.logo) { hero?.logo?.let { runCatching { LogoCheck.check(context, it) } } }
    } else {
        LaunchedEffect(state.items) {
            state.items.mapNotNull { it.logo }.forEach { runCatching { LogoCheck.check(context, it) } }
        }
    }

    // Pre-blurred copy of the current backdrop, ready before any menu opens.
    var frostImg by remember { mutableStateOf<androidx.compose.ui.graphics.ImageBitmap?>(null) }
    val frostUrl = smallArt?.takeUnless { stillArt }
    LaunchedEffect(frostUrl) { frostImg = frostUrl?.let { FrostCache.get(context, it) } }

    // Frosted glass: while a menu is open, the artwork behind it turns soft and the page fades back, so
    // the menu's text always sits on a calm surface. Dropdown panels (Veil menu, privacy) leave the top
    // bar alone; full menus (hold menus, pickers) fade it too.
    val dialogOpen = state.sheet != null || state.privacySheet || state.musicSheet || state.watchSheet != null ||
        state.weatherPicker || state.vizSettingsOpen || state.updateDialog
    val panelOpen = state.veilMenuOpen
    // Read only at draw time (graphicsLayer blocks): reading these during composition rebuilt the whole of
    // Home on every frame of the 0.26 s animation whenever a menu opened or closed.
    val frosted = dialogOpen || panelOpen
    val frost = animateFloatAsState(if (frosted) 1f else 0f, tween(260), label = "frost")
    val frostTop = animateFloatAsState(if (dialogOpen) 1f else 0f, tween(260), label = "frost-top")

    Box(Modifier.fillMaxSize().background(Veil.Bg)) {
        Backdrop(backdrop, paused = frosted || state.ambient, still = stillArt)
        frostImg?.let { art ->
            Image(
                art, contentDescription = null, contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize().graphicsLayer { alpha = frost.value },
            )
        }
        // Dark fades + artwork-colour glow, pre-rendered as one dithered image (see HomeShade: the GPU is
        // too slow for live full-screen gradients while the backdrop drifts).
        HomeShade(bg = ThemeState.current.bg, glow = if (stillArt) null else ArtTint.target)
        if (stillArt && frosted) Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.58f)))

        Column(Modifier.fillMaxSize().padding(top = 26.dp, bottom = 22.dp)) {
            TopBar(state, modifier = Modifier.zIndex(1f).recede(frostTop).padding(horizontal = EDGE), compact = true)
            Spacer(Modifier.weight(1f))
            Column(Modifier.recede(frost)) {
                Hero(if (state.watchNowFocused) WATCH_NOW_HERO else hero, state, Modifier.padding(horizontal = EDGE), stillArt)
                Spacer(Modifier.height(24.dp))
                Text(
                    "Continuar assistindo", modifier = Modifier.padding(horizontal = EDGE),
                    fontSize = 12.sp, fontWeight = FontWeight.Bold,
                )
                Spacer(Modifier.height(5.dp))
                ContinueRow(state, firstWatchFocus, focusKey)
                Spacer(Modifier.height(14.dp))
                AppsRow(state, firstFocus, focusKey)
            }
        }
    }
}

@Composable
private fun Backdrop(url: String?, paused: Boolean, still: Boolean) {
    val context = LocalContext.current
    if (still) {
        val request = remember(url) {
            url?.let { ImageRequest.Builder(context).data(it).size(1280, 720).crossfade(false).build() }
        }
        Box(Modifier.fillMaxSize().background(Veil.Bg)) {
            if (request != null) AsyncImage(
                model = request, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize(),
            )
        }
        return
    }
    Crossfade(targetState = url, animationSpec = tween(600), label = "backdrop") { u ->
        if (u != null) {
            // Rest on a show for a few seconds and its artwork starts a slow pan and zoom (Apple TV style),
            // drifting back and forth until you move on.
            // (Holds still while a menu is open, so the blurred page behind it isn't redrawn every frame.)
            // Updated at 30 fps (every other screen refresh): it moves far less than a pixel per frame, so
            // this looks the same and halves the work while Home sits idle.
            val drift = remember { androidx.compose.runtime.mutableFloatStateOf(0f) }
            val rising = remember { booleanArrayOf(true) }
            LaunchedEffect(paused) {
                if (paused) return@LaunchedEffect
                if (drift.floatValue == 0f) delay(3_000)
                while (true) {
                    val goal = if (rising[0]) 1f else 0f
                    val from = drift.floatValue
                    val dur = (24_000 * kotlin.math.abs(goal - from)).coerceAtLeast(1f)
                    val start = withFrameMillis { it }
                    while (true) {
                        delay(30)
                        val now = withFrameMillis { it }
                        val f = ((now - start) / dur).coerceIn(0f, 1f)
                        drift.floatValue = from + (goal - from) * FastOutSlowInEasing.transform(f)
                        if (f >= 1f) break
                    }
                    rising[0] = !rising[0]
                }
            }
            AsyncImage(
                model = ImageRequest.Builder(context).data(u).crossfade(true).size(1920, 1080).build(), // screen size, not 4K
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize().graphicsLayer {
                    val d = drift.floatValue
                    val z = 1f + 0.08f * d
                    scaleX = z; scaleY = z
                    translationX = -size.width * 0.035f * d
                    translationY = -size.height * 0.012f * d
                },
            )
        } else {
            Box(Modifier.fillMaxSize().background(Color(0xFF1E2430)))
        }
    }
}

/**
 * The hero text glides in with each new show: the old text fades out quickly, the new text fades in and
 * rises slightly, timed to land with the backdrop crossfade.
 */
@Composable
private fun Hero(hero: WatchItem?, state: LauncherState, modifier: Modifier, stillArt: Boolean) {
    if (stillArt) {
        Box(modifier) { HeroBody(hero, state, stillArt) }
        return
    }
    val rise = with(LocalDensity.current) { 12.dp.roundToPx() }
    AnimatedContent(
        targetState = hero,
        contentKey = { it?.key },
        transitionSpec = {
            (fadeIn(tween(420, delayMillis = 120)) +
                slideInVertically(tween(560, delayMillis = 120, easing = FastOutSlowInEasing)) { rise }) togetherWith
                fadeOut(tween(160)) using SizeTransform(clip = false)
        },
        contentAlignment = Alignment.TopStart,
        modifier = modifier,
        label = "hero",
    ) { h -> HeroBody(h, state, stillArt) }
}

/**
 * Height of the hero block on Home: the text sits right under the TopBar and the rows below stay at the
 * bottom. 266 dp fits the tallest case: CONTINUAR + 100 dp logo + age/genres row + 26 dp rating ring +
 * progress row + four 15 sp synopsis lines (~264 dp with the 3 dp gaps). The logo is capped at 100 dp (the
 * visual standard allows up to 104 dp) so the fourth synopsis line fits instead of ellipsizing on the third.
 */
private val HERO_HEIGHT = 266.dp

@Composable
private fun HeroBody(hero: WatchItem?, state: LauncherState, stillArt: Boolean) {
    Column(
        Modifier.widthIn(max = 520.dp).height(HERO_HEIGHT),
        verticalArrangement = Arrangement.spacedBy(3.dp, Alignment.Top),
    ) {
        if (hero == null || hero === WATCH_NOW_HERO) {
            val title = if (hero === WATCH_NOW_HERO) "Onde assistir" else "Boas-vindas ao Veil"
            val subtitle = when {
                hero === WATCH_NOW_HERO -> "Filmes e séries nos seus apps de streaming"
                state.connected -> null
                else -> "Conecte seu histórico para retomar filmes e séries."
            }
            Text(title, fontSize = 42.sp, lineHeight = 46.sp, fontWeight = FontWeight.ExtraBold)
            subtitle?.let { Text(it, fontSize = 13.sp, color = Veil.Text.copy(alpha = 0.85f)) }
            return@Column
        }
        val youtube = hero.source == Sources.YOUTUBE
        Text(
            "CONTINUAR", fontSize = 12.sp, lineHeight = 15.sp, fontWeight = FontWeight.Bold,
            letterSpacing = 1.3.sp, color = Veil.Accent,
        )
        if (youtube) {
            val title = remember(hero.title, hero.customLine) { compactVideoTitle(hero.title, hero.customLine) }
            Text(
                title, fontSize = 40.sp, lineHeight = 44.sp, fontWeight = FontWeight.ExtraBold,
                letterSpacing = (-0.8).sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        } else {
            TitleOrLogo(hero, fontSize = 48.sp, maxLogoHeight = 100.dp, still = stillArt)
        }
        val tmdbId = hero.tmdb
        val info by produceState<Tmdb.TitleInfo?>(null, hero.isMovie, tmdbId) {
            value = null
            if (tmdbId != null) {
                delay(250)
                value = withContext(Dispatchers.IO) { runCatching { Tmdb.shared.art(hero.isMovie, tmdbId)?.info }.getOrNull() }
            }
        }
        // TMDB's age rating + genres right under the logo/title (like TMDB's own page); gone until the info arrives.
        CertificationGenresRow(
            certification = info?.certification,
            genres = info?.genres.orEmpty(),
        )
        val prefix = when {
            youtube -> listOfNotNull(
                hero.customLine?.takeIf { it.isNotBlank() } ?: hero.sourceTitle.takeIf { it.isNotBlank() },
                info?.year,
            ).joinToString(" · ")
            hero.source == Sources.UNITV -> listOfNotNull(
                hero.sourceTitle.takeIf { it.isNotBlank() },
                uniTvHeroLine(hero.customLine)?.takeIf { it.isNotBlank() },
                info?.year,
            ).joinToString(" · ")
            else -> listOfNotNull(
                hero.heroLine.takeIf { it.isNotBlank() },
                info?.year,
            ).joinToString(" · ")
        }
        val percent = info?.percent
        if (prefix.isNotEmpty() || percent != null) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.dp),
            ) {
                if (prefix.isNotEmpty()) {
                    Text(
                        prefix, fontSize = 14.sp, lineHeight = 18.sp, color = Veil.Text.copy(alpha = 0.9f),
                        maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false),
                    )
                }
                if (percent != null) TmdbScore(percent = percent, compact = true)
            }
        }
        if (hero.minutesLeft != null || hero.progress > 0f) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                if (hero.progress > 0f) ProgressLine(
                    hero.progress, color = Veil.Accent, track = Color.White.copy(alpha = 0.24f),
                    modifier = Modifier.width(132.dp),
                )
                Text(hero.remainingLine, fontSize = 13.sp, lineHeight = 16.sp, color = Veil.Text.copy(alpha = 0.86f))
            }
        }
        info?.overview?.takeIf { it.isNotBlank() }?.let {
            Text(
                it, fontSize = 12.sp, lineHeight = 15.sp, color = Veil.Text.copy(alpha = 0.84f),
                maxLines = 4, overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

private val videoTag = Regex(
    """\s*[\[(]\s*(?:(?:official\s+)?(?:music\s+)?video|official\s+(?:audio|visuali[sz]er)|lyric\s+video|(?:4k|8k|uhd|hd|1080p|2160p)(?:\s+remaster(?:ed)?)?|remaster(?:ed)?)\s*[\])]\s*$""",
    RegexOption.IGNORE_CASE,
)
private val artistSeparator = Regex("""\s+[-–—]\s+""")

internal fun compactVideoTitle(title: String, artist: String?): String {
    var compact = title.trim()
    while (true) {
        val suffix = videoTag.find(compact) ?: break
        compact = compact.substring(0, suffix.range.first).trimEnd()
    }
    val separator = artistSeparator.find(compact)
    if (artist != null && separator != null &&
        compact.substring(0, separator.range.first).equals(artist.trim(), ignoreCase = true)
    ) {
        compact = compact.substring(separator.range.last + 1)
    }
    return compact.ifBlank { title }
}

private val uniTvSeasonEpisode = Regex(
    """\s*·\s*(?:Temp(?:orada)?\.?\s*\d+|Ep(?:is[óo]dio)?\.?\s*\d+)""", RegexOption.IGNORE_CASE,
)

/** "Série · Temp. 3 · Ep. 4" → "Série": UniTV's season/episode part is left out of the Home hero's top line. */
internal fun uniTvHeroLine(line: String?): String? =
    line?.replace(uniTvSeasonEpisode, "")?.trim()?.takeIf { it.isNotEmpty() }

/** Stands in for a show while the "Onde assistir" card is selected. */
private val WATCH_NOW_HERO = WatchItem(isMovie = true, title = "Onde assistir", traktId = null, imdb = null, tmdb = null)

@Composable
private fun ContinueRow(state: LauncherState, firstFocus: FocusRequester, focusKey: (String) -> FocusRequester) {
    val local = state.service == Service.LOCAL
    val episodes = remember(state.items) { state.items.filterNot { it.category == "Canal" } }
    val watchNowCard = WatchNow.enabled
    val leadingMessage = !state.connected || episodes.isEmpty()
    val start = remember {
        val last = state.lastFocusKey
        when {
            last == "watchnow" && watchNowCard -> episodes.size + if (leadingMessage) 1 else 0
            last?.startsWith("cw:") == true -> {
                val requested = episodes.indexOfFirst { "cw:" + it.key == last }
                if (requested < 0) 0 else requested + if (leadingMessage) 1 else 0
            }
            else -> 0
        }
    }
    val listState = rememberLazyListState(start)
    LazyRow(
        state = listState,
        horizontalArrangement = Arrangement.spacedBy(11.dp),
        contentPadding = PaddingValues(start = EDGE, end = EDGE, top = 6.dp, bottom = 8.dp),
        modifier = Modifier.fillMaxWidth().then(
            if (Config.stillHomeArt) Modifier else Modifier.edgeFade(listState.canScrollBackward, listState.canScrollForward),
        ),
    ) {
        when {
            !state.connected -> item(key = "connect", contentType = "message") {
                MessagePill(
                    "Conectar serviço", "Trakt, Simkl, MDBList ou WeTrakr", state::startConnect,
                    Modifier.focusRequester(firstFocus).remembered(state, "connect", focusKey),
                )
            }
            episodes.isEmpty() -> item(key = "empty", contentType = "message") {
                MessagePill(
                    if (state.loading) "Carregando…" else (state.error ?: "Nada em andamento"),
                    if (local) "Abra um app para começar." else "Busque novamente no " + state.service.title + ".",
                    { state.refreshWatching(force = true) },
                    Modifier.focusRequester(firstFocus).remembered(state, "empty", focusKey),
                )
            }
        }
        itemsIndexed(episodes, key = { _, it -> it.key }, contentType = { _, _ -> "watch" }) { index, item ->
            WatchPill(
                item = item,
                onClick = { state.open(item) },
                onLongClick = { state.watchSheet = item },
                modifier = Modifier.then(if (index == 0 && !leadingMessage) Modifier.focusRequester(firstFocus) else Modifier)
                    .remembered(state, "cw:" + item.key, focusKey)
                    .onFocusChanged { if (it.isFocused) { state.focused = item; state.focusedIndex = index } },
            )
        }
        if (watchNowCard) item(key = "watchnow", contentType = "watchnow") {
            DisposableEffect(Unit) { onDispose { state.watchNowFocused = false } }
            Pill(
                onClick = state::openWatchNow, padding = PaddingValues(start = 15.dp, end = 20.dp, top = 6.dp, bottom = 6.dp),
                soundPitch = 0.9f, animateFocus = !Config.stillHomeArt,
                modifier = Modifier.remembered(state, "watchnow", focusKey).onFocusChanged { state.watchNowFocused = it.isFocused },
            ) {
                val context = LocalContext.current
                // The catalogue (kept fresh by WatchNow.refresh from MainActivity) supplies the three posters.
                val titles = WatchNow.titles
                val posters = remember(titles) { titles.mapNotNull { it.poster(185) }.take(3) }
                val card by produceState<ImageBitmap?>(null, posters) { value = WatchNowArt.card(context, posters) }
                Box(Modifier.size(67.dp, 42.dp), contentAlignment = Alignment.Center) {
                    if (card != null) card?.let { Image(it, contentDescription = null, modifier = Modifier.fillMaxSize()) }
                    else WatchFallback("")
                }
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text("Onde assistir", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    Text("Nos seus apps de streaming", fontSize = 9.5.sp, color = dimColor())
                }
            }
        }
    }
}

@Composable
private fun watchArtColor(source: String): Color = when (source) {
    Sources.YOUTUBE -> Color(0xFF3D2227)
    Sources.NETFLIX -> Color(0xFF431F27)
    Sources.UNITV -> Color(0xFF3E3026)
    else -> Veil.GlassStrong
}

@Composable
private fun WatchPill(
    item: WatchItem, onClick: () -> Unit, onLongClick: () -> Unit, modifier: Modifier,
) {
    val title = remember(item.title, item.source, item.customLine) {
        if (item.source == Sources.YOUTUBE) compactVideoTitle(item.title, item.customLine) else item.title
    }
    Pill(
        onClick = onClick, onLongClick = onLongClick, modifier = modifier,
        padding = PaddingValues(start = 6.dp, end = 17.dp, top = 6.dp, bottom = 6.dp), soundPitch = 0.9f, animateFocus = !Config.stillHomeArt,
    ) {
        Box(
            Modifier.size(74.dp, 42.dp).clip(RoundedCornerShape(50)).background(watchArtColor(item.source)),
            contentAlignment = Alignment.Center,
        ) {
            WatchFallback(item.source)
            val art = item.thumb ?: item.backdrop ?: item.poster
            val context = LocalContext.current
            val request = remember(art) {
                art?.let { ImageRequest.Builder(context).data(it).size(160, 90).crossfade(false).build() }
            }
            if (request != null) AsyncImage(
                model = request, contentDescription = null, contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            if (item.isNew) {
                Text(
                    "NOVO", fontSize = 7.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 0.6.sp, color = Veil.Ink,
                    modifier = Modifier.align(Alignment.TopStart).padding(start = 9.dp, top = 5.dp)
                        .clip(RoundedCornerShape(50)).background(Veil.Accent).padding(horizontal = 5.dp, vertical = 1.dp),
                )
            }
            // Watch progress sits on the artwork (Apple TV style), so the text lines stay free for the episode.
            if (item.progress > 0f) {
                Box(
                    Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(14.dp)
                        .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.55f)))),
                )
                ProgressLine(
                    item.progress, color = Veil.Accent, track = Color.White.copy(alpha = 0.35f),
                    modifier = Modifier.align(Alignment.BottomCenter).padding(start = 13.dp, end = 13.dp, bottom = 5.dp).fillMaxWidth(),
                )
            }
        }
        Column(Modifier.widthIn(max = 220.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(title, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                item.pillLine,
                fontSize = 9.5.sp, color = dimColor(), maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun WatchFallback(source: String) {
    if (source.isNotEmpty()) Text(Sources.badge(source), fontSize = 13.sp, fontWeight = FontWeight.Bold)
    else Icon(VeilIcons.Play, contentDescription = null, modifier = Modifier.size(23.dp))
}

@Composable
private fun MessagePill(
    title: String, body: String, onClick: () -> Unit, modifier: Modifier = Modifier,
) {
    Pill(
        onClick = onClick, modifier = modifier,
        padding = PaddingValues(start = 6.dp, end = 20.dp, top = 6.dp, bottom = 6.dp),
        soundPitch = 0.9f, animateFocus = !Config.stillHomeArt,
    ) {
        Box(
            Modifier.size(74.dp, 42.dp).clip(RoundedCornerShape(50)).background(watchArtColor("")),
            contentAlignment = Alignment.Center,
        ) { WatchFallback("") }
        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(title, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            Text(body, fontSize = 9.5.sp, color = dimColor())
        }
    }
}

@Composable
private fun AppsRow(state: LauncherState, firstFocus: FocusRequester, focusKey: (String) -> FocusRequester) {
    val homeApps = state.homeApps
    val hasLive = state.sourceApp(Sources.UNITV) != null
    val focusedIndex = remember {
        when (val last = state.lastFocusKey) {
            "all-apps" -> homeApps.size + if (hasLive) 1 else 0
            "live" -> homeApps.size
            else -> homeApps.indexOfFirst { last == "app:" + it.pkg }.coerceAtLeast(0)
        }
    }
    val listState = rememberLazyListState(focusedIndex.coerceAtMost((homeApps.size - 4).coerceAtLeast(0)))
    LazyRow(
        state = listState,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        contentPadding = PaddingValues(start = EDGE, end = EDGE, top = 6.dp, bottom = 8.dp),
        modifier = Modifier.fillMaxWidth().then(
            if (Config.stillHomeArt) Modifier else Modifier.edgeFade(listState.canScrollBackward, listState.canScrollForward),
        ),
    ) {
        itemsIndexed(homeApps, key = { _, app -> app.pkg }, contentType = { _, _ -> "app" }) { index, app ->
            AppPill(
                app = app,
                onClick = { state.launch(app) },
                onLongClick = { state.sheet = AppSheet(app, fromHome = true) },
                modifier = Modifier.then(if (index == 0) Modifier.focusRequester(firstFocus) else Modifier)
                    .remembered(state, "app:" + app.pkg, focusKey),
            )
        }
        if (hasLive) item(key = "live", contentType = "app") {
            Pill(
                onClick = { state.screen = Screen.LIVE }, animateFocus = !Config.stillHomeArt,
                modifier = Modifier.remembered(state, "live", focusKey),
            ) {
                Box(
                    Modifier.size(30.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(VeilIcons.Live, contentDescription = null, modifier = Modifier.size(14.dp), tint = LocalContentColor.current)
                }
                Text("Ao vivo", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
            }
        }
        item(key = "all-apps", contentType = "app") {
            AllAppsPill(
                onClick = { state.screen = Screen.DRAWER },
                modifier = Modifier.then(if (homeApps.isEmpty()) Modifier.focusRequester(firstFocus) else Modifier)
                    .remembered(state, "all-apps", focusKey),
            )
        }
    }
}

/**
 * The show's official title logo (TMDB) when it's light enough to read on Veil's dark hero; otherwise the
 * title in Veil's type. Swaps with a soft crossfade if the logo check finishes after the hero appears.
 */
@Composable
internal fun TitleOrLogo(
    item: WatchItem, fontSize: androidx.compose.ui.unit.TextUnit, maxLogoHeight: Dp, still: Boolean = Config.lite,
) {
    val logo = item.logo?.takeIf { LogoCheck.readable[it] == true }
    val title: @Composable (String?) -> Unit = { url ->
        if (url != null) {
            AsyncImage(
                model = url, contentDescription = item.title, contentScale = ContentScale.Fit,
                alignment = Alignment.BottomStart,
                modifier = Modifier.padding(top = 4.dp, bottom = 6.dp).sizeIn(maxWidth = 440.dp, maxHeight = maxLogoHeight),
            )
        } else {
            Text(
                item.title, fontSize = fontSize, lineHeight = fontSize, fontWeight = FontWeight.ExtraBold,
                letterSpacing = (-1.6).sp, maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
        }
    }
    if (still) title(logo)
    else Crossfade(targetState = logo, animationSpec = tween(350), label = "logo", content = title)
}

/** Behind an open menu: content fades back (alpha only, which this GPU handles easily). */
private fun Modifier.recede(amount: androidx.compose.runtime.State<Float>): Modifier =
    this.graphicsLayer {
        alpha = 1f - 0.85f * amount.value
        // Fade each element directly instead of through an offscreen copy of the whole page
        // (that copy was redrawn every frame of the fade and halved the frame rate).
        compositingStrategy = CompositingStrategy.ModulateAlpha
    }

/** "45 min", "1 h 5 min" */
internal fun durationText(minutes: Int): String =
    if (minutes >= 60) "${minutes / 60} h ${minutes % 60} min" else "$minutes min"

/** Lets Home return focus to this item later, and records it as the last one used. */
private fun Modifier.remembered(state: LauncherState, key: String, focusKey: (String) -> FocusRequester): Modifier =
    this.focusRequester(focusKey(key)).onFocusChanged { if (it.isFocused) state.lastFocusKey = key }
