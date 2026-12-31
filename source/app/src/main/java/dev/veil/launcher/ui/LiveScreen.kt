@file:OptIn(ExperimentalTvMaterial3Api::class)

package dev.veil.launcher.ui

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
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.tv.material3.Border
import androidx.tv.material3.Card
import androidx.tv.material3.CardDefaults
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Glow
import androidx.tv.material3.Icon
import androidx.tv.material3.LocalContentColor
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import dev.veil.launcher.LauncherState
import dev.veil.launcher.UniTVSync
import dev.veil.launcher.data.Config
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/**
 * "Ao vivo" — the live-channel catalog, redesigned around categories, a spotlight of the focused channel
 * and brand-coloured channel tiles (see `LiveCatalog.kt` for the name/brand/category rules and `LiveArt.kt`
 * for the palettes).
 *
 * Layout at 960×540 dp (1080p, density 2.0), top to bottom:
 *  - compact TopBar (38 dp) at 26 dp from the top, then "Ao vivo" 32 sp ExtraBold + "N canais";
 *  - a single scrolling row of category pills with counts (Todos, Recentes when there is history, Abertos,
 *    Esportes, Filmes e séries, Notícias, Infantil, Documentários, Variedades, Regionais, Internacionais);
 *  - content: a read-only spotlight card on the left (260 dp wide, full height of the content area) showing
 *    the brand gradient, category kicker, quality badge, big wordmark (or the real Globo/SBT logo), full
 *    name, category · quality and the "OK para assistir" hint; on the right a 4-column grid of 16:9 tiles
 *    (136.5×76.8 dp, radius 14 dp) with the wordmark + variant inside, quality badge and the clean channel
 *    name in one line below. "Todos" groups the grid under full-width section headers per category.
 *
 * Remote: the first tile takes focus when the screen opens. Left/Right/Up/Down move inside the grid;
 * Up from the first row reaches the category pills; Down from a pill returns to the grid; clicking a pill
 * switches the list (scroll returns to the top, the spotlight shows the first channel of that list);
 * OK opens the focused channel in UniTV. Successful tuning updates "Recentes". Back returns to Home.
 * Everything is Lazy (only visible tiles compose); on limited hardware the focus scale is 1 and the pills have
 * no tilt/glow, while the white focus ring on tiles and the white/ink inversion on pills stay identical.
 */
@Composable
fun LiveScreen(state: LauncherState) {
    val firstFocus = remember { FocusRequester() }
    val live = UniTVSync.liveChannels
    val cached24 = UniTVSync.channels24
    val prepared by produceState<PreparedLiveCatalog?>(null, live, cached24) {
        value = withContext(Dispatchers.Default) { prepareLiveCatalog(live, cached24) }
    }
    val catalog = prepared?.channels.orEmpty()

    val recentIds = UniTVSync.recentChannelIds
    val recents = remember(recentIds, catalog) { resolveRecent(recentIds, catalog) }

    val categories = prepared?.categories.orEmpty()
    val tabs = remember(categories, recents.isNotEmpty()) {
        buildList {
            add(LiveTab.All)
            if (recents.isNotEmpty()) add(LiveTab.Recent)
            for (cat in categories.keys) add(LiveTab.Category(cat))
        }
    }
    var pickedTab by remember { mutableStateOf<LiveTab>(LiveTab.All) }
    // Recentes or a category can disappear after a catalog refresh.
    val tab = if (pickedTab in tabs) pickedTab else LiveTab.All
    val channels = when (tab) {
        LiveTab.All -> catalog
        LiveTab.Recent -> recents
        is LiveTab.Category -> categories[tab.cat].orEmpty()
    }
    val allRows = prepared?.rows.orEmpty()
    val gridState = key(tab) { rememberLazyGridState() }

    // Only the spotlight reads this state, so moving focus doesn't invalidate the grid.
    val focusedId = remember(tab) { mutableStateOf<String?>(null) }

    val open: (LiveChannel) -> Unit = { ch -> state.openUniTvChannel(ch.openAs, ch.id) }

    val restoreFocus = remember { FocusRequester() }
    val failedId = UniTVSync.channelNotice?.takeIf { it.failed }?.id
    val returnId = failedId?.takeIf { id -> channels.any { it.id == id } }
    LaunchedEffect(returnId, state.inFront, tab) {
        if (returnId == null || !state.inFront) return@LaunchedEffect
        val index = if (tab == LiveTab.All) allRows.indexOfFirst { it is LiveRow.Channel && it.channel.id == returnId }
            else channels.indexOfFirst { it.id == returnId } + if (tab == LiveTab.Recent) 1 else 0
        if (index >= 0) {
            if (gridState.layoutInfo.visibleItemsInfo.none { it.index == index }) gridState.scrollToItem(index)
            repeat(4) {
                withFrameMillis { }
                runCatching { restoreFocus.requestFocus() }
                if (focusedId.value == returnId) return@LaunchedEffect
            }
        }
    }

    fun tileFocus(id: String, first: Boolean): Modifier = when {
        id == returnId -> Modifier.focusRequester(restoreFocus)
        first -> Modifier.focusRequester(firstFocus)
        else -> Modifier
    }

    // First focus on the first tile of the grid (a few frames of retry: lazy items exist only after layout).
    LaunchedEffect(catalog.isNotEmpty()) {
        if (catalog.isEmpty()) return@LaunchedEffect
        repeat(12) {
            withFrameMillis { }
            if (focusedId.value != null) return@LaunchedEffect
            runCatching { firstFocus.requestFocus() }
            if (focusedId.value != null) return@LaunchedEffect
            delay(32)
        }
    }

    Column(Modifier.fillMaxSize().background(Veil.Bg)) {
        Column(Modifier.fillMaxWidth().padding(top = 26.dp)) {
            TopBar(state, Modifier.zIndex(1f).padding(horizontal = LIVE_EDGE), compact = true)
            Row(
                Modifier.fillMaxWidth().padding(horizontal = LIVE_EDGE).padding(top = 8.dp),
                verticalAlignment = Alignment.Bottom,
            ) {
                Text("Ao vivo", fontSize = 32.sp, lineHeight = 36.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.8).sp)
                if (catalog.isNotEmpty()) {
                    Spacer(Modifier.width(12.dp))
                    Text(
                        "${catalog.size} canais", fontSize = 11.sp, lineHeight = 14.sp, fontWeight = FontWeight.SemiBold,
                        color = Veil.Text.copy(alpha = 0.55f), modifier = Modifier.padding(bottom = 6.dp),
                    )
                }
            }
            if (catalog.isNotEmpty()) {
                // 4 dp above and below leave room for the focused pill's scale (outside lite); the
                // horizontal padding is the 48 dp column of the rest of the screen.
                LazyRow(
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                    contentPadding = PaddingValues(start = LIVE_EDGE, end = LIVE_EDGE, top = 4.dp, bottom = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(tabs, key = { it.key }) { choice ->
                        LiveTabChip(
                            title = choice.title,
                            count = when (choice) {
                                LiveTab.All -> catalog.size
                                LiveTab.Recent -> recents.size
                                is LiveTab.Category -> categories[choice.cat]?.size ?: 0
                            },
                            selected = choice == tab,
                            onClick = {
                                if (choice != tab) {
                                    pickedTab = choice
                                }
                            },
                        )
                    }
                }
            }
        }
        if (catalog.isEmpty()) {
            if (prepared == null && (live.isNotEmpty() || cached24.isNotEmpty())) {
                Text(
                    "Carregando canais…",
                    modifier = Modifier.padding(start = LIVE_EDGE, top = 22.dp),
                    fontSize = 14.sp,
                    color = Veil.Text.copy(alpha = 0.68f),
                )
            } else {
                LiveEmpty(state, Modifier.weight(1f))
            }
        } else {
            Row(
                Modifier.fillMaxWidth().weight(1f).padding(start = LIVE_EDGE, end = LIVE_EDGE, top = 6.dp, bottom = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(LIVE_SPOT_GAP),
            ) {
                LiveSpotlightHost(channels, focusedId, Modifier.width(LIVE_SPOT_WIDTH).fillMaxHeight())
                LazyVerticalGrid(
                    state = gridState,
                    columns = GridCells.Fixed(LIVE_COLUMNS),
                    horizontalArrangement = Arrangement.spacedBy(LIVE_GAP_H),
                    verticalArrangement = Arrangement.spacedBy(LIVE_GAP_V),
                    contentPadding = PaddingValues(start = 4.dp, end = 4.dp, top = 6.dp, bottom = 24.dp),
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                ) {
                    when (tab) {
                        LiveTab.All -> itemsIndexed(
                            items = allRows,
                            key = { _, row -> row.key },
                            span = { _, row -> GridItemSpan(if (row is LiveRow.Header) maxLineSpan else 1) },
                            contentType = { _, row -> if (row is LiveRow.Header) "header" else "channel" },
                        ) { index, row ->
                            when (row) {
                                is LiveRow.Header -> LiveSectionHeader(row.cat.title, row.count, first = index == 0)
                                is LiveRow.Channel -> LiveTile(
                                    channel = row.channel,
                                    kicker = null,
                                    onClick = { open(row.channel) },
                                    onFocused = { focusedId.value = row.channel.id },
                                    modifier = tileFocus(row.channel.id, index == 1),
                                )
                            }
                        }
                        LiveTab.Recent -> {
                            item(key = "h:recent", span = { GridItemSpan(maxLineSpan) }, contentType = "header") {
                                LiveSectionHeader("Abertos recentemente", channels.size, first = true)
                            }
                            itemsIndexed(
                                items = channels,
                                key = { _, ch -> "c:" + ch.id },
                                contentType = { _, _ -> "channel" },
                            ) { index, ch ->
                                LiveTile(
                                    channel = ch,
                                    kicker = liveCatKicker(ch.cat).uppercase(),
                                    onClick = { open(ch) },
                                    onFocused = { focusedId.value = ch.id },
                                    modifier = tileFocus(ch.id, index == 0),
                                )
                            }
                        }
                        is LiveTab.Category -> itemsIndexed(
                            items = channels,
                            key = { _, ch -> "c:" + ch.id },
                            contentType = { _, _ -> "channel" },
                        ) { index, ch ->
                            LiveTile(
                                channel = ch,
                                kicker = null,
                                onClick = { open(ch) },
                                onFocused = { focusedId.value = ch.id },
                                modifier = tileFocus(ch.id, index == 0),
                            )
                        }
                    }
                }
            }
        }
    }
}

// ---- Measurements (dp @ 960×540) -----------------------------------------------------------------

private val LIVE_EDGE = 48.dp
private val LIVE_SPOT_WIDTH = 260.dp
private val LIVE_SPOT_GAP = 20.dp
private const val LIVE_COLUMNS = 4
private val LIVE_GAP_H = 10.dp
private val LIVE_GAP_V = 14.dp
private val LIVE_TILE_SHAPE = RoundedCornerShape(14.dp)
private val LIVE_PANEL_SHAPE = RoundedCornerShape(20.dp)
private val LiveTab.key: String
    get() = when (this) {
        LiveTab.All -> "all"
        LiveTab.Recent -> "recent"
        is LiveTab.Category -> "cat:" + cat.name
    }

// ---- Category pills ------------------------------------------------------------------------------

/**
 * Option chip: selected = accent 14% + 1.5 dp accent rim + check; idle = white 6% + 1 dp Line rim;
 * focused = solid Veil.Text with Ink content (no border), like the Veil glass pill (§4 of the standard).
 * Counts follow the content colour at 60%.
 */
@Composable
private fun LiveTabChip(
    title: String,
    count: Int,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val animate = !Config.stillHomeArt
    val glass = if (animate) rememberGlassMotion() else null
    val shape = RoundedCornerShape(50)
    Surface(
        onClick = { Sfx.select(); onClick() },
        modifier = modifier.focusSound(1.12f).glassTilt(glass),
        shape = ClickableSurfaceDefaults.shape(shape),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (selected) Veil.Accent.copy(alpha = 0.14f) else Color.White.copy(alpha = 0.06f),
            contentColor = Veil.Text,
            focusedContainerColor = Veil.Text,
            focusedContentColor = Veil.Ink,
            pressedContainerColor = Veil.Text.copy(alpha = 0.85f),
            pressedContentColor = Veil.Ink,
        ),
        border = ClickableSurfaceDefaults.border(
            border = Border(
                BorderStroke(if (selected) 1.5.dp else 1.dp, if (selected) Veil.Accent else Veil.Line),
                shape = shape,
            ),
            focusedBorder = Border.None,
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = if (animate) 1.03f else 1f),
        glow = ClickableSurfaceDefaults.glow(
            focusedGlow = if (animate) Glow(elevationColor = Color.Black.copy(alpha = 0.45f), elevation = 12.dp) else Glow.None,
        ),
    ) {
        Row(
            Modifier.glassGlint(glass).padding(horizontal = 13.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (selected) Icon(VeilIcons.Check, contentDescription = null, modifier = Modifier.size(11.dp), tint = LocalContentColor.current)
            Text(title, fontSize = 11.5.sp, lineHeight = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
            Text(
                count.toString(), fontSize = 10.sp, lineHeight = 13.sp, fontWeight = FontWeight.Bold,
                color = LocalContentColor.current.copy(alpha = 0.6f), maxLines = 1,
            )
        }
    }
}

// ---- Grid pieces ---------------------------------------------------------------------------------

/** Full-span section header of the "Todos" grid: category name (upper, 9.5 sp ExtraBold), count chip and rule. */
@Composable
private fun LiveSectionHeader(title: String, count: Int, first: Boolean) {
    Row(
        Modifier.fillMaxWidth().padding(top = if (first) 4.dp else 14.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            title.uppercase(), fontSize = 9.5.sp, lineHeight = 12.sp, fontWeight = FontWeight.ExtraBold,
            letterSpacing = 1.2.sp, color = Veil.Text.copy(alpha = 0.62f), maxLines = 1,
        )
        Spacer(Modifier.width(8.dp))
        Text(
            count.toString(), fontSize = 8.5.sp, lineHeight = 11.sp, fontWeight = FontWeight.Bold,
            color = Veil.Text.copy(alpha = 0.74f),
            modifier = Modifier.clip(RoundedCornerShape(50)).background(Color.White.copy(alpha = 0.08f))
                .padding(horizontal = 6.dp, vertical = 1.dp),
        )
        Spacer(Modifier.width(10.dp))
        Box(Modifier.weight(1f).height(1.dp).background(Veil.Line.copy(alpha = 0.6f)))
    }
}

/** Small quality tag ("HD", "UHD"): white capsule with Ink text, the same recipe as the NOVO badge. */
@Composable
private fun QualityBadge(quality: String, modifier: Modifier = Modifier) {
    Text(
        quality, fontSize = 7.5.sp, lineHeight = 9.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 0.4.sp,
        color = Veil.Ink, maxLines = 1,
        modifier = modifier.clip(RoundedCornerShape(50)).background(Veil.Text.copy(alpha = 0.94f))
            .padding(horizontal = 5.dp, vertical = 2.dp),
    )
}

/**
 * One channel tile + its one-line label. The tile is 16:9 with the brand gradient, the typographic lockup
 * (wordmark + variant) or the real Globo/SBT emblem, an optional category kicker (mixed lists such as
 * Recentes) and the quality badge; focus = 2.5 dp white ring (+1.05 scale outside `lite`) and the label
 * turns solid white.
 */
@Composable
private fun LiveTile(
    channel: LiveChannel,
    kicker: String?,
    onClick: () -> Unit,
    onFocused: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val look = remember(channel.id) { liveLook(channel) }
    val logo = remember(channel.id) { liveLogoRes(channel) }
    var focused by remember(channel.id) { mutableStateOf(false) }
    val description = remember(channel.id) {
        buildString {
            append(channel.name)
            append(", ")
            append(channel.cat.title)
            channel.quality?.let { append(", "); append(it) }
            append(", abrir no UniTV")
        }
    }
    Column(Modifier.fillMaxWidth()) {
        Card(
            onClick = { Sfx.select(); onClick() },
            modifier = modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .focusSound()
                .onFocusChanged {
                    if (focused != it.isFocused) focused = it.isFocused
                    if (it.isFocused) onFocused()
                }
                .semantics { contentDescription = description },
            shape = CardDefaults.shape(LIVE_TILE_SHAPE),
            scale = CardDefaults.scale(focusedScale = if (Config.stillHomeArt) 1f else 1.05f),
            border = CardDefaults.border(focusedBorder = Border(BorderStroke(2.5.dp, Veil.Text), shape = LIVE_TILE_SHAPE)),
            colors = CardDefaults.colors(containerColor = Color(0xFF1B1E25), focusedContainerColor = Color(0xFF1B1E25)),
        ) {
            Box(Modifier.fillMaxSize().liveBackdrop(look)) {
                if (kicker != null) {
                    Text(
                        kicker, fontSize = 7.5.sp, lineHeight = 9.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 0.9.sp,
                        color = Color.White.copy(alpha = 0.80f), maxLines = 1, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.align(Alignment.TopStart).padding(start = 8.dp, top = 7.dp, end = 30.dp),
                    )
                }
                channel.quality?.let { q ->
                    QualityBadge(q, Modifier.align(Alignment.TopEnd).padding(top = 6.dp, end = 6.dp))
                }
                if (logo != null) {
                    Image(
                        painter = painterResource(logo), contentDescription = null, contentScale = ContentScale.Fit,
                        modifier = Modifier.align(Alignment.Center).size(42.dp),
                    )
                } else {
                    val markSp = liveTileMarkSp(channel.mark)
                    Column(
                        Modifier.align(Alignment.Center).fillMaxWidth().padding(horizontal = 7.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(
                            channel.mark, fontSize = markSp.sp, lineHeight = (markSp * 1.04f).sp,
                            fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.4).sp, color = Color(0xFFF7F8FA),
                            textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis,
                        )
                        channel.sub?.let { sub ->
                            Text(
                                sub.uppercase(), fontSize = 8.5.sp, lineHeight = 10.sp, fontWeight = FontWeight.Bold,
                                letterSpacing = 0.8.sp, color = Color.White.copy(alpha = 0.82f),
                                textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(5.dp))
        val notice = if (focused) UniTVSync.channelNotice?.takeIf { it.id == channel.id } else null
        Text(
            notice?.let { if (it.failed) "OK para tentar novamente" else "Sintonizando ${channel.name}…" } ?: channel.name,
            fontSize = 11.5.sp, lineHeight = 15.sp, fontWeight = FontWeight.SemiBold,
            color = if (focused) Veil.Text else Veil.Text.copy(alpha = 0.82f),
            maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = 2.dp),
        )
    }
}

// ---- Spotlight card ------------------------------------------------------------------------------

/**
 * Resolves which channel the spotlight shows (the focused tile of [channels], else the first one). This is
 * the only composable that reads [focusedId], so focus moves recompose the spotlight alone, not the grid.
 */
@Composable
private fun LiveSpotlightHost(channels: List<LiveChannel>, focusedId: State<String?>, modifier: Modifier = Modifier) {
    val byId = remember(channels) { channels.associateBy { it.id } }
    val channel = byId[focusedId.value] ?: channels.firstOrNull() ?: return
    LiveSpotlight(channel, modifier)
}

/**
 * Read-only spotlight of the channel that owns the focus (or the first channel of the list while the
 * focus is elsewhere): brand gradient, accent kicker with the category, quality badge, big wordmark or
 * real emblem, full name, "Categoria · qualidade" and the "OK para assistir" hint. Never focusable.
 */
@Composable
private fun LiveSpotlight(channel: LiveChannel, modifier: Modifier = Modifier) {
    val time by produceState(System.currentTimeMillis(), channel.id) {
        while (true) {
            delay(5_000)
            value = System.currentTimeMillis()
        }
    }
    val programme = UniTVSync.programme(channel.id, time)
    val notice = UniTVSync.channelNotice?.takeIf { it.id == channel.id }
    val look = remember(channel.id) { liveLook(channel) }
    val logo = remember(channel.id) { liveLogoRes(channel) }
    Box(modifier.clip(LIVE_PANEL_SHAPE).liveBackdrop(look).border(1.dp, Color.White.copy(alpha = 0.14f), LIVE_PANEL_SHAPE)) {
        Column(Modifier.fillMaxSize().padding(horizontal = 18.dp, vertical = 16.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.width(3.dp).height(11.dp).clip(RoundedCornerShape(50)).background(Veil.Accent))
                Spacer(Modifier.width(7.dp))
                Text(
                    channel.cat.title.uppercase(), fontSize = 9.sp, lineHeight = 12.sp, fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 1.3.sp, color = Veil.Accent, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                channel.quality?.let { q ->
                    Spacer(Modifier.width(8.dp))
                    QualityBadge(q)
                }
            }
            Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                if (logo != null) {
                    Image(
                        painter = painterResource(logo), contentDescription = null, contentScale = ContentScale.Fit,
                        modifier = Modifier.size(112.dp),
                    )
                } else {
                    val markSp = liveSpotlightMarkSp(channel.mark)
                    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            channel.mark, fontSize = markSp.sp, lineHeight = (markSp * 1.04f).sp,
                            fontWeight = FontWeight.ExtraBold, letterSpacing = (-1.0).sp, color = Color(0xFFF7F8FA),
                            textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis,
                        )
                        channel.sub?.let { sub ->
                            Spacer(Modifier.height(9.dp))
                            Text(
                                sub.uppercase(), fontSize = 11.sp, lineHeight = 14.sp, fontWeight = FontWeight.Bold,
                                letterSpacing = 1.0.sp, color = Veil.Text, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.clip(RoundedCornerShape(50)).background(Color.White.copy(alpha = 0.16f))
                                    .border(1.dp, Color.White.copy(alpha = 0.22f), RoundedCornerShape(50))
                                    .padding(horizontal = 10.dp, vertical = 4.dp),
                            )
                        }
                    }
                }
            }
            Text(
                channel.name, fontSize = 18.sp, lineHeight = 22.sp, fontWeight = FontWeight.Bold, color = Veil.Text,
                maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(3.dp))
            Text(
                if (channel.quality != null) "${channel.cat.title} · ${channel.quality}" else channel.cat.title,
                fontSize = 10.5.sp, lineHeight = 14.sp, fontWeight = FontWeight.SemiBold,
                color = Veil.Text.copy(alpha = 0.78f), maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            if (programme != null) {
                Spacer(Modifier.height(10.dp))
                Text(dev.veil.launcher.guideCurrentLine(programme, java.time.ZoneId.systemDefault()),
                    fontSize = 12.sp, lineHeight = 15.sp, fontWeight = FontWeight.SemiBold,
                    maxLines = 2, overflow = TextOverflow.Ellipsis, color = Veil.Text)
                programme.next?.let { next ->
                    Text("A seguir · $next", fontSize = 10.5.sp, lineHeight = 14.sp,
                        color = Veil.Text.copy(alpha = 0.78f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            Spacer(Modifier.height(12.dp))
            Row(
                Modifier.clip(RoundedCornerShape(50)).background(Color.White.copy(alpha = 0.14f))
                    .border(1.dp, Color.White.copy(alpha = 0.20f), RoundedCornerShape(50))
                    .padding(start = 11.dp, end = 13.dp, top = 7.dp, bottom = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.dp),
            ) {
                Icon(VeilIcons.Play, contentDescription = null, modifier = Modifier.size(10.dp), tint = Veil.Text)
                Text(notice?.message ?: "OK para assistir", fontSize = 10.5.sp, lineHeight = 13.sp,
                    fontWeight = FontWeight.SemiBold, color = Veil.Text, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

// ---- Empty state (before the first UniTV channel scan) -------------------------------------------

@Composable
private fun LiveEmpty(state: LauncherState, modifier: Modifier = Modifier) {
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        repeat(8) {
            withFrameMillis { }
            if (runCatching { first.requestFocus() }.isSuccess) return@LaunchedEffect
            delay(32)
        }
    }
    Column(modifier.fillMaxWidth().padding(horizontal = LIVE_EDGE).padding(top = 22.dp)) {
        Text(
            "Nenhum canal por enquanto", fontSize = 24.sp, lineHeight = 30.sp, fontWeight = FontWeight.ExtraBold,
            letterSpacing = (-0.5).sp, color = Veil.Text,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            "Abra a lista de canais no UniTV. O Veil registra os canais conforme eles aparecem na tela.",
            fontSize = 12.sp, lineHeight = 17.sp, color = Veil.Text.copy(alpha = 0.68f), modifier = Modifier.widthIn(max = 520.dp),
        )
        Spacer(Modifier.height(16.dp))
        Pill(
            onClick = state::openUniTvApp, modifier = Modifier.focusRequester(first),
            padding = PaddingValues(horizontal = 16.dp, vertical = 9.dp),
        ) {
            Icon(VeilIcons.Search, contentDescription = null, modifier = Modifier.size(12.dp))
            Text("Abrir UniTV", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}
