package dev.veil.launcher.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.runtime.getValue
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import dev.veil.launcher.data.WatchItem
import dev.veil.launcher.AppSheet
import dev.veil.launcher.LauncherState
import dev.veil.launcher.Screen

@Composable
fun VeilApp(state: LauncherState) {
    // A launcher must never "exit" on Back; sub-screens go back to Home.
    BackHandler(enabled = true) {
        when (state.screen) {
            Screen.HOME -> Unit
            Screen.DRAWER -> { Sfx.back(); state.screen = Screen.HOME }
            Screen.CONNECT -> { Sfx.back(); state.connectBack() }
            Screen.SETUP -> Unit // the phone setup stays until it's finished or skipped
            Screen.COMPANION -> { Sfx.back(); state.screen = Screen.HOME }
            Screen.STORE -> { Sfx.back(); state.screen = Screen.HOME }
            Screen.WATCH_NOW, Screen.LIVE -> { Sfx.back(); state.screen = Screen.HOME }
        }
    }
    // Once Ambient fully covers the screen, stop drawing the page underneath it.
    val covered by androidx.compose.runtime.produceState(false, state.ambient) {
        value = false
        if (state.ambient) { kotlinx.coroutines.delay(1_000); value = true }
    }
    Box(Modifier.fillMaxSize().background(Veil.Bg).graphicsLayer { alpha = if (covered) 0f else 1f }) {
        AnimatedContent(
            targetState = state.screen,
            transitionSpec = { fadeIn() togetherWith fadeOut() },
            label = "screen",
        ) { screen ->
            when (screen) {
                Screen.HOME -> HomeScreen(state)
                Screen.DRAWER -> DrawerScreen(state)
                Screen.CONNECT -> ConnectScreen(state)
                Screen.SETUP -> SetupScreen(state)
                Screen.COMPANION -> CompanionScreen(state)
                Screen.STORE -> StoreScreen(state)
                Screen.WATCH_NOW -> WatchNowScreen(state)
                Screen.LIVE -> LiveScreen(state)
            }
        }
    }
    state.sheet?.let { AppMenu(state, it) }
    if (state.privacySheet) PrivacyMenu(state)
    if (state.musicSheet) MusicMenu(state)
    state.watchSheet?.let { WatchMenu(state, it) }

    // Short confirmation ("Marked … as watched"), bottom centre
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
        AnimatedVisibility(
            visible = state.toast != null,
            enter = fadeIn(tween(200)) + slideInVertically(tween(250)) { it / 2 },
            exit = fadeOut(tween(300)),
        ) {
            Text(
                state.toast ?: "", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = Veil.Ink,
                modifier = Modifier.padding(bottom = 30.dp).clip(RoundedCornerShape(50)).background(Veil.Text)
                    .padding(horizontal = 18.dp, vertical = 9.dp),
            )
        }
    }
    if (state.weatherPicker) WeatherPicker(state)
    if (state.vizSettingsOpen) VizSettingsDialog(state)
    if (state.updateDialog) UpdateDialog(state)

    // Your own photos from the phone companion (re-read when one is added or removed).
    val appContext = androidx.compose.ui.platform.LocalContext.current
    val myPhotos = androidx.compose.runtime.remember(dev.veil.launcher.data.MyPhotos.version) { dev.veil.launcher.data.MyPhotos.urls(appContext) }
    val onlyMine = androidx.compose.runtime.remember(dev.veil.launcher.data.MyPhotos.version) { dev.veil.launcher.data.MyPhotos.onlyMine(appContext) }
    // Veil Ambient sits above everything; any button press (handled in MainActivity) dismisses it.
    // Not composed at all while Veil is hidden: a fade-out can't finish there (see LauncherState.visible).
    if (state.visible) AnimatedVisibility(visible = state.ambient, enter = fadeIn(tween(900)), exit = fadeOut(tween(350))) {
        AmbientScreen(
            track = state.nowPlaying.track,
            items = state.items,
            weather = state.weather,
            blocked = state.blockedToday,
            dnsOn = state.dnsOn,
            visualizer = state.musicStyle == "viz" && state.visualizerAllowed,
            weeklyBlocked = state.dnsWeekly?.blocked,
            seasonal = state.seasonal,
            lyrics = state.lyricsMusic,
            photos = if (state.ambientPhotos && !(myPhotos.isNotEmpty() && onlyMine)) state.photos else emptyList(),
            // "Photos" off in the Veil menu means the artwork of what you watch: your own photos too.
            mine = if (state.ambientPhotos) myPhotos else emptyList(),
            controls = state.musicControls,
        )
    }

    // Wake-up intro, above everything
    if (state.intro != LauncherState.Intro.NONE) {
        IntroOverlay(running = state.intro == LauncherState.Intro.PLAYING) {
            state.intro = LauncherState.Intro.NONE
        }
    }
}

@Composable
private fun PrivacyMenu(state: LauncherState) {
    val actions = buildList {
        when {
            state.dnsOn -> {
                add(SheetAction("Pausar por 15 minutos", VeilIcons.Timer) { state.pauseDns(15) })
                add(SheetAction("Pausar por 1 hora", VeilIcons.Timer) { state.pauseDns(60) })
                add(SheetAction("Desligar", VeilIcons.ShieldOff) { state.turnDnsOff() })
            }
            state.dnsPaused -> {
                add(SheetAction("Reativar agora", VeilIcons.ShieldOn) { state.turnDnsOn() })
                add(SheetAction("Pausar por mais 1 hora", VeilIcons.Timer) { state.pauseDns(60) })
                add(SheetAction("Desligar", VeilIcons.ShieldOff) { state.turnDnsOff() })
            }
            else -> add(SheetAction("Ativar", VeilIcons.ShieldOn) { state.turnDnsOn() })
        }
    }
    ActionSheet(title = "Bloqueio de anúncios · ${state.dnsProvider}", actions = actions, onDismiss = { state.privacySheet = false })
}

@Composable
private fun WatchMenu(state: LauncherState, item: WatchItem) {
    val actions = if (item.isLocal) {
        // Local items open back in their own app (YouTube, Netflix, UniTV); taking one off the row is the only "edit".
        listOf(
            SheetAction("Abrir em ${item.sourceTitle.ifEmpty { "app" }}", VeilIcons.Play) { state.open(item) },
            SheetAction("Remover de Continuar assistindo", VeilIcons.Unpin) { state.removeFromRow(item) },
        )
    } else {
        listOf(
            SheetAction("Reproduzir", VeilIcons.Play) { state.open(item) },
            SheetAction("Marcar como assistido", VeilIcons.Check) { state.markWatched(item) },
            SheetAction("Remover de Continuar assistindo", VeilIcons.Unpin) { state.removeFromRow(item) },
        )
    }
    val title = when {
        item.source.isNotEmpty() -> item.title
        item.isMovie -> item.title
        else -> "${item.title} · S${item.season} E${item.episode}"
    }
    ActionSheet(title = title, actions = actions, onDismiss = { state.watchSheet = null })
}

@Composable
private fun MusicMenu(state: LauncherState) {
    val track = state.nowPlaying.track
    val appName = track?.let { t -> state.apps.firstOrNull { it.pkg == t.pkg }?.label } ?: "app"
    val actions = listOf(
        SheetAction("Abrir $appName", VeilIcons.Play) { state.openNowPlayingApp() },
        SheetAction("Modo ambiente", VeilIcons.Sparkle) { state.startAmbient() },
    )
    ActionSheet(title = track?.title ?: "Em reprodução", actions = actions, onDismiss = { state.musicSheet = false })
}

@Composable
private fun AppMenu(state: LauncherState, sheet: AppSheet) {
    val app = sheet.app
    val actions = buildList {
        if (sheet.fromHome) {
            val pinned = state.pinnedApps
            val i = pinned.indexOfFirst { it.pkg == app.pkg }
            add(SheetAction("Abrir", VeilIcons.Play) { state.launch(app) })
            if (i > 0) add(SheetAction("Mover para a esquerda", VeilIcons.Left) { state.move(app, -1) })
            if (i in 0 until pinned.lastIndex) add(SheetAction("Mover para a direita", VeilIcons.Right) { state.move(app, +1) })
            if (i >= 0) add(SheetAction("Desafixar da tela inicial", VeilIcons.Unpin) { state.unpin(app) })
            else add(SheetAction("Fixar na tela inicial", VeilIcons.Pin) { state.pin(app) })
        } else {
            if (state.isPinned(app)) add(SheetAction("Desafixar da tela inicial", VeilIcons.Unpin) { state.unpin(app) })
            else add(SheetAction("Fixar na tela inicial", VeilIcons.Pin) { state.pin(app) })
            add(SheetAction("Abrir", VeilIcons.Play) { state.launch(app) })
            add(SheetAction("Informações do app", VeilIcons.Info) { state.openAppInfo(app) })
        }
    }
    ActionSheet(title = app.label, actions = actions, onDismiss = { state.sheet = null })
}
