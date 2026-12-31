package dev.veil.launcher.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.tv.material3.Text
import dev.veil.launcher.LauncherState
import dev.veil.launcher.UniTVSync
import dev.veil.launcher.data.Sources
import dev.veil.launcher.data.Tmdb
import dev.veil.launcher.data.WatchNow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

@Composable
internal fun HomeSearch(state: LauncherState, onDismiss: () -> Unit) {
    val input = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    var query by remember { mutableStateOf("") }
    val term = remember(query) { keyOf(query) }
    val history = remember(term, state.items) {
        if (term.isEmpty()) emptyList() else state.items.filter {
            it.category != "Canal" && keyOf(it.title).contains(term)
        }.take(10)
    }
    val apps = remember(term, state.apps) {
        if (term.isEmpty()) emptyList() else state.apps.filter { keyOf(it.label).contains(term) }.take(8)
    }
    val live = UniTVSync.liveChannels
    val continuous = UniTVSync.channels24
    val catalog by produceState<List<LiveChannel>>(emptyList(), live, continuous) {
        value = withContext(Dispatchers.Default) { buildLiveCatalog(live + continuous) }
    }
    val channels = remember(term, catalog) {
        if (term.isEmpty()) emptyList() else catalog.filter { it.id.contains(term) }.take(10)
    }
    var fetched by remember(term) { mutableStateOf<List<Tmdb.Hit>?>(null) }
    val searchesTmdb = term.length >= 2 && Tmdb.shared.enabled
    LaunchedEffect(term, searchesTmdb) {
        if (searchesTmdb) {
            delay(350)
            fetched = withContext(Dispatchers.IO) { Tmdb.shared.search(query.trim().take(100)) }.orEmpty()
        }
    }
    val hits = fetched.orEmpty()
    val byId = remember(hits) { hits.associateBy { it.isMovie to it.id } }

    Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier.width(560.dp).clip(RoundedCornerShape(22.dp)).background(Veil.Sheet).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text("Buscar no Veil", fontSize = 22.sp, fontWeight = FontWeight.Bold)
            BasicTextField(
                value = query, onValueChange = { query = it.take(100) }, singleLine = true,
                textStyle = TextStyle(color = Veil.Text, fontSize = 16.sp),
                cursorBrush = SolidColor(Veil.Accent),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { keyboard?.hide() }),
                modifier = Modifier.fillMaxWidth().focusRequester(input)
                    .clip(RoundedCornerShape(12.dp)).background(Veil.GlassStrong).padding(12.dp),
                decorationBox = { field ->
                    if (query.isEmpty()) Text("Nome de um título, canal ou app", color = Veil.Text.copy(alpha = 0.6f))
                    field()
                },
            )
            if (term.isNotEmpty() && history.isEmpty() && channels.isEmpty() && apps.isEmpty() && hits.isEmpty()) {
                Text(if (searchesTmdb && fetched == null) "Buscando títulos…" else "Nenhum resultado.", fontSize = 12.sp)
            }
            LazyColumn(Modifier.heightIn(max = 255.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                items(history, key = { "history:" + it.key }) { item ->
                    val hit = item.tmdb?.let { byId[item.isMovie to it] }
                    val action = when {
                        item.source == Sources.UNITV && !item.isMovie -> "Retomar no UniTV"
                        item.sourceTitle.isNotBlank() -> "Abrir no ${item.sourceTitle}"
                        else -> "Retomar do histórico"
                    }
                    SearchPill(
                        item.title,
                        listOfNotNull(hit?.year, item.category ?: if (item.isMovie) "Filme" else "Série",
                            if (!item.isMovie && item.season > 0 && item.episode > 0) "T${item.season} · Ep. ${item.episode}" else null,
                            action).joinToString(" · "),
                        onClick = { onDismiss(); state.open(item) },
                    )
                }
                items(channels, key = { "live:" + it.id }) { channel ->
                    SearchPill(channel.name, "${channel.cat.title} · Ao vivo · Abrir no UniTV") {
                        onDismiss()
                        state.openUniTvChannel(channel.openAs, channel.id)
                    }
                }
                items(apps, key = { "app:" + it.pkg }) { app ->
                    SearchPill(app.label, "App · Abrir") { onDismiss(); state.launch(app) }
                }
                items(hits, key = { "tmdb:${it.isMovie}:${it.id}" }) { hit ->
                    CatalogSearchPill(state, hit, onDismiss)
                }
            }
        }
    }
    LaunchedEffect(input) {
        delay(90)
        input.requestFocus()
        keyboard?.show()
    }
}

@Composable
private fun CatalogSearchPill(state: LauncherState, hit: Tmdb.Hit, onDismiss: () -> Unit) {
    val title = remember(hit) { WatchNow.Title(hit.id, hit.isMovie, hit.title, hit.overview, date = hit.year,
        posterPath = hit.poster?.substringAfterLast('/')?.let { "/$it" }) }
    var focused by remember(title.key) { mutableStateOf(false) }
    var provider by remember(title.key) { mutableStateOf<WatchNow.Provider?>(null) }
    LaunchedEffect(title.key, focused) {
        if (focused && provider == null) {
            delay(260)
            val result = WatchNow.availability(hit.isMovie, hit.id) as? WatchNow.ProviderResult.Available
            provider = result?.availability?.installed?.firstOrNull() ?: result?.availability?.providers?.firstOrNull()
        }
    }
    val destination = provider
    val action = if (destination?.installed == true) "Abrir ${destination.name}"
        else destination?.let { "Onde assistir · ${it.name}" } ?: "Onde assistir"
    SearchPill(
        title.title, listOfNotNull(hit.year, if (hit.isMovie) "Filme" else "Série", action).joinToString(" · "),
        modifier = Modifier.onFocusChanged { focused = it.hasFocus },
    ) {
        onDismiss()
        if (destination?.installed == true) state.openOnStore(title, destination)
        else state.openWatchNow(title)
    }
}

@Composable
private fun SearchPill(title: String, details: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Pill(onClick = onClick, modifier = modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold)
            Text(details, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}
