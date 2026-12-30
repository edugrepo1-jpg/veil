@file:OptIn(ExperimentalTvMaterial3Api::class)

package dev.veil.launcher.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.slideOutVertically
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Icon
import androidx.tv.material3.LocalContentColor
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import dev.veil.launcher.LauncherState
import dev.veil.launcher.data.Weather
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/**
 * The "veil" wordmark is a button. OK drops the Veil menu down under it (start Veil Ambient, pick a theme,
 * change the weather location) and moves focus to its first item; OK again closes it. It also closes when
 * focus leaves the button and the menu.
 */
@Composable
fun VeilMenuAnchor(state: LauncherState, compact: Boolean = false) {
    val firstItem = remember { FocusRequester() }
    // focusGroup: the button and its menu share one focus parent, so moving focus between them never
    // reads as "focus left" for a moment (which closed the menu right after OK opened it).
    Box(Modifier.onFocusChanged {
        state.wordmarkFocused = it.hasFocus
        if (!it.hasFocus) state.veilMenuOpen = false
    }.focusGroup()) {
        // Styled like the other top-bar pills (soft fill + outline + chevron) so it reads as a button.
        Surface(
            onClick = {
                if (state.veilMenuOpen) { Sfx.back(); state.veilMenuOpen = false }
                else { Sfx.open(); state.veilMenuOpen = true; state.veilMenuFocusTick++ }
            },
            // Back from the "veil" button closes the menu if it's open, otherwise returns to the page.
            modifier = Modifier.focusSound(1.12f).onPreviewKeyEvent { e ->
                if (e.key == Key.Back && e.type == KeyEventType.KeyUp) {
                    Sfx.back()
                    if (state.veilMenuOpen) state.veilMenuOpen = false else state.focusHome()
                    true
                } else e.key == Key.Back
            },
            shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(50)),
            colors = ClickableSurfaceDefaults.colors(
                containerColor = if (compact) Color.White.copy(alpha = 0.09f) else Veil.Glass, contentColor = Veil.Text,
                focusedContainerColor = Veil.Text, focusedContentColor = Veil.Ink,
            ),
            border = ClickableSurfaceDefaults.border(
                border = Border(BorderStroke(1.dp, Veil.Line), shape = RoundedCornerShape(50)),
                focusedBorder = Border.None,
            ),
            scale = ClickableSurfaceDefaults.scale(focusedScale = if (compact) 1f else 1.05f),
        ) {
            Row(
                Modifier.padding(horizontal = if (compact) 13.dp else 9.dp, vertical = if (compact) 7.dp else 5.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    if (!compact && state.seasonal && Seasons.isWinter()) VeilIcons.Snowflake else VeilIcons.Lock,
                    contentDescription = null, modifier = Modifier.size(13.dp), tint = LocalContentColor.current,
                )
                Spacer(Modifier.width(7.dp))
                Text("veil", fontSize = if (compact) 18.sp else 15.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.3).sp)
                if (!compact) {
                    Spacer(Modifier.width(5.dp))
                    Icon(VeilIcons.ChevronDown, contentDescription = "Menu", modifier = Modifier.size(11.dp),
                        tint = LocalContentColor.current.copy(alpha = 0.7f))
                }
                // A newer Veil is on GitHub: a small accent dot, like an unread badge. Details in the menu.
                if (state.availableUpdate != null || state.availableBirdyPatch != null) {
                    Spacer(Modifier.width(5.dp))
                    Box(Modifier.size(6.dp).clip(androidx.compose.foundation.shape.CircleShape).background(Veil.Accent))
                }
            }
        }
        Box(Modifier.floatingBelow(40.dp)) {
            // Kept built while on Home (it was rebuilt from scratch on every open, which stuttered); while
            // closed it isn't placed on screen, so the remote can never move focus into it.
            KeptPanel(open = state.veilMenuOpen) { VeilPanel(state, firstItem) }
        }
    }
}

/**
 * Shows [content] when [open], fading and sliding it in/out (no offscreen copy). The content stays composed
 * while closed, so opening is instant; closed, it's measured but not placed, which also keeps it out of
 * D-pad focus search.
 */
@Composable
private fun KeptPanel(open: Boolean, content: @Composable () -> Unit) {
    val progress = androidx.compose.animation.core.animateFloatAsState(
        if (open) 1f else 0f, tween(if (open) 200 else 120), label = "veil-panel",
    )
    val placed by remember { androidx.compose.runtime.derivedStateOf { progress.value > 0f } }
    val show = open || placed
    androidx.compose.ui.layout.Layout(
        content = content,
        modifier = Modifier.graphicsLayer {
            val p = progress.value
            alpha = p
            translationY = -24.dp.toPx() * (1f - p)
            compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.ModulateAlpha
        },
    ) { measurables, constraints ->
        val placeables = measurables.map { it.measure(constraints) }
        val w = placeables.maxOfOrNull { it.width } ?: 0
        val h = placeables.maxOfOrNull { it.height } ?: 0
        layout(w, h) { if (show) placeables.forEach { it.place(0, 0) } }
    }
}

@Composable
private fun VeilPanel(state: LauncherState, firstItem: FocusRequester) {
    var focusedTheme by remember { mutableStateOf<VeilThemeSpec?>(null) }
    // Opened with OK: move focus to the first item once the panel is placed (it's placed the frame it opens).
    LaunchedEffect(state.veilMenuFocusTick) {
        if (state.veilMenuFocusTick > 0 && state.veilMenuOpen) {
            withFrameNanos { }
            runCatching { firstItem.requestFocus() }
        }
    }
    val current = ThemeState.current
    val vizButton = remember { FocusRequester() }
    val weatherButton = remember { FocusRequester() }
    val updateButton = remember { FocusRequester() }
    // The panel stays built between opens; start each open scrolled to the top, as before.
    val scroll = rememberScrollState()
    LaunchedEffect(state.veilMenuOpen) { if (!state.veilMenuOpen) scroll.scrollTo(0) }
    // After a window opened from this menu closes, put focus back on the button that opened it.
    LaunchedEffect(state.menuReturn) {
        val target = when (state.menuReturn) {
            "viz" -> vizButton
            "weather" -> weatherButton
            "update" -> updateButton
            // "Ocultar até a próxima atualização": move focus off the row first, then remove it. Removing the
            // focused row first would leave the menu without focus, which closes it.
            "update-hide" -> firstItem
            else -> null
        }
        if (target != null) {
            delay(80)
            runCatching { target.requestFocus() }
            if (state.menuReturn == "update-hide") { withFrameNanos { }; state.hideUpdate() }
            state.menuReturn = null
        }
    }
    Column(
        Modifier
            .onPreviewKeyEvent { e ->
                // Back closes the menu by sending focus back to the page.
                if (e.key == Key.Back && e.type == KeyEventType.KeyUp) { Sfx.back(); state.focusHome(); true }
                else e.key == Key.Back
            }
            .width(330.dp).heightIn(max = 445.dp).clip(RoundedCornerShape(20.dp)).background(Veil.Sheet)
            .border(1.dp, Veil.Line, RoundedCornerShape(20.dp))
            .verticalScroll(scroll) // focus moving down scrolls it into view
            .padding(start = 16.dp, top = 16.dp, end = 16.dp, bottom = 30.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        // Header
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text("veil", fontSize = 24.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.8).sp)
            Text("Privacidade e personalização", fontSize = 9.sp, color = Veil.Text.copy(alpha = 0.6f))
        }

        // A newer Veil on GitHub: a short row; OK opens the details window, where you decide.
        state.availableUpdate?.let { u ->
            MenuButton(
                icon = VeilIcons.Sparkle,
                title = "Atualização disponível",
                subtitle = "${ago(u.time).replaceFirstChar { it.uppercase() }} · OK para detalhes",
                modifier = Modifier.focusRequester(updateButton),
                onClick = { state.updateDialog = true },
            )
        }

        // Ambient
        MenuButton(
            icon = VeilIcons.Sparkle, title = "Abrir modo ambiente", subtitle = "Protetor de tela e modo música",
            modifier = Modifier.focusRequester(firstItem), onClick = state::startAmbient,
        )

        MenuButton(icon = VeilIcons.Bag, title = "Loja", subtitle = "Instalar e atualizar apps", onClick = state::openStore)

        state.nowPlaying.track?.let { track ->
            MenuButton(
                icon = if (track.playing) VeilIcons.Pause else VeilIcons.Play,
                title = if (track.playing) "Pausar música" else "Retomar música",
                subtitle = track.title,
                onClick = state.nowPlaying::togglePlayPause,
                onLongClick = { state.musicSheet = true },
            )
        }

        // Which app OK on a Continue Watching card opens (chosen once, remembered)
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SectionLabel("ABRIR FILMES E SÉRIES COM")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                LauncherState.Player.entries.forEach { p ->
                    ModeChip(
                        state.playerTitle(p),
                        VeilIcons.Play, state.player == p, Modifier.weight(1f),
                    ) { state.choosePlayer(p) }
                }
            }
            val missing = LauncherState.Player.entries.filter { !state.isInstalled(it) }.map { it.title }
            if (missing.isNotEmpty()) Text(
                "Não instalado nesta TV: " + missing.joinToString(" e "),
                fontSize = 9.sp, color = Veil.Text.copy(alpha = 0.55f),
            )
        }

        // Music mode: what Veil Ambient shows while music plays
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SectionLabel("MODO MÚSICA")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ModeChip("Veil", VeilIcons.Note, state.musicStyle == "veil", Modifier.weight(1f)) { state.chooseMusicStyle("veil") }
                ModeChip("Visualizador", VeilIcons.Wave, state.musicStyle == "viz", Modifier.weight(1f)) {
                    state.chooseMusicStyle("viz")
                }
            }
            if (!state.visualizerAllowed) Text(
                if (!state.visualizerSupported) "Visualizador indisponível nesta TV"
                else "Visualizador sem acesso ao áudio",
                fontSize = 9.sp, color = Veil.Text.copy(alpha = 0.55f),
            )
            if (state.musicStyle == "veil") {
                MenuButton(
                    icon = VeilIcons.Lyrics,
                    title = "Letras: " + if (state.lyricsMusic) "ligado" else "desligado",
                    subtitle = "Letras sincronizadas com a capa do álbum",
                    onClick = state::toggleLyricsMusic,
                )
            }
            if (state.musicStyle == "viz" && state.visualizerAllowed) {
                MenuButton(
                    icon = VeilIcons.Wave, title = "Configurar visualizador", subtitle = "Sensibilidade, movimento e prévia ao vivo",
                    modifier = Modifier.focusRequester(vizButton),
                    onClick = { state.vizSettingsOpen = true },
                )
            }
        }

        // Themes
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val shown = focusedTheme ?: current
            Row(verticalAlignment = Alignment.CenterVertically) {
                SectionLabel("TEMA")
                Spacer(Modifier.width(8.dp))
                Text(shown.name, fontSize = 10.sp, fontWeight = FontWeight.Bold, color = shown.accent)
                if (shown.id == current.id) {
                    Spacer(Modifier.width(5.dp))
                    Text("· ativo", fontSize = 9.sp, color = Veil.Text.copy(alpha = 0.5f))
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Themes.all.forEach { t ->
                    ThemeBubble(
                        theme = t,
                        selected = t.id == current.id,
                        onClick = { state.setTheme(t) },
                        onFocus = { focusedTheme = if (it) t else if (focusedTheme == t) null else focusedTheme },
                    )
                }
            }
            MenuButton(
                icon = VeilIcons.Sparkle,
                title = "Cores da capa: " + if (state.artColors) "ligado" else "desligado",
                subtitle = "A cor de destaque segue a capa selecionada",
                onClick = state::toggleArtColors,
            )
        }

        // Weather location
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SectionLabel("CLIMA")
            val w = state.weather
            MenuButton(
                icon = if (w != null) weatherIcon(w) else VeilIcons.Pin2,
                title = state.weatherPlace ?: "Nenhuma cidade selecionada",
                subtitle = (w?.let { "${it.degrees} agora · " } ?: "") + "Alterar cidade",
                modifier = Modifier.focusRequester(weatherButton),
                onClick = { state.weatherPicker = true },
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ModeChip("Celsius", VeilIcons.Sun, !state.fahrenheit, Modifier.weight(1f)) { state.chooseFahrenheit(false) }
                ModeChip("Fahrenheit", VeilIcons.Sun, state.fahrenheit, Modifier.weight(1f)) { state.chooseFahrenheit(true) }
            }
        }

        // Ambient slideshow
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SectionLabel("MODO AMBIENTE")
            MenuButton(
                icon = VeilIcons.Sparkle,
                title = "Modo ambiente: " + if (state.ambientPhotos) "fotos" else "continuar assistindo",
                subtitle = if (state.ambientPhotos) "Fotos do Wallhaven a cada 30 s"
                else "Arte do que você está assistindo",
                onClick = state::toggleAmbientPhotos,
            )
            // Your own photos (added from the phone companion's Photos tab) take turns with the others.
            val ctx = androidx.compose.ui.platform.LocalContext.current
            val mine = androidx.compose.runtime.remember(dev.veil.launcher.data.MyPhotos.version) { dev.veil.launcher.data.MyPhotos.ids(ctx).size }
            if (mine > 0) Text(
                "Mais $mine foto${if (mine == 1) "" else "s"} sua${if (mine == 1) "" else "s"}, " +
                    "adicionada${if (mine == 1) "" else "s"} pelo celular",
                fontSize = 9.sp, color = Veil.Text.copy(alpha = 0.55f),
            )
        }

        // Seasonal touches
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SectionLabel("SONS E EFEITOS SAZONAIS")
            MenuButton(
                icon = VeilIcons.Note,
                title = "Sons da interface: " + if (state.sounds) "ligado" else "desligado",
                subtitle = "Sons ao navegar e selecionar",
                onClick = state::toggleSounds,
            )
            MenuButton(
                icon = if (Seasons.isWinter()) VeilIcons.Snowflake else VeilIcons.Sparkle,
                title = "Efeitos sazonais: " + if (state.seasonal) "ligado" else "desligado",
                subtitle = "Neve em dezembro e contagem de Ano-Novo",
                onClick = state::toggleSeasonal,
            )
        }

        // Phone setup page and graphics level
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SectionLabel("CONFIGURAÇÃO")
            MenuButton(
                icon = VeilIcons.Gear,
                title = "Configurar pelo celular",
                subtitle = "Serviços, TMDB, bloqueio, temas e mais",
                onClick = state::openSetup,
            )
            MenuButton(
                icon = VeilIcons.Phone,
                title = "Controle pelo celular",
                subtitle = dev.veil.launcher.companion.Phones.list.size.let {
                    if (it == 0) "Pareie seu celular com o Veil"
                    else "$it celular${if (it == 1) "" else "es"} pareado${if (it == 1) "" else "s"} · pareie outro ou esqueça"
                },
                onClick = state::openCompanion,
            )
            MenuButton(
                icon = VeilIcons.Pin2,
                title = if (state.showMostUsedApps) "Apps na Home: mais usados" else "Apps na Home: fixados",
                subtitle = if (state.showMostUsedApps) "Até 5 apps mais usados em 7 dias, depois fixados"
                    else "Exibe até 5 apps fixados",
                onClick = state::toggleHomeApps,
            )
            if (state.showMostUsedApps && !state.hasAppUsageAccess) {
                MenuButton(
                    icon = VeilIcons.Gear, title = "Permitir acesso ao uso dos apps",
                    subtitle = "Ordena os apps pelo tempo de uso na TV",
                    onClick = state::openUsageSettings,
                )
            }
            val g = dev.veil.launcher.data.Config.graphics
            MenuButton(
                icon = VeilIcons.Wave,
                title = "Gráficos: " + when (g) {
                    "full" -> "completo"
                    "lite" -> "leve"
                    else -> "automático (" + (if (dev.veil.launcher.data.Config.lite) "leve" else "completo") + ")"
                },
                subtitle = "Fundo estático e visualizador mais leve",
                onClick = {
                    dev.veil.launcher.data.Config.chooseGraphics(
                        when (g) { "auto" -> "full"; "full" -> "lite"; else -> "auto" },
                    )
                },
            )
        }

        // Update check (one small request a day to GitHub's public API)
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SectionLabel("ATUALIZAÇÕES")
            state.availableBirdyPatch?.let { tag ->
                MenuButton(
                    icon = VeilIcons.Sparkle, title = "Patches Birdy $tag disponíveis",
                    subtitle = "Novidades · precisa de novo APK do BirdyTV",
                    onClick = state::openBirdyPatchNotes,
                )
            }
            MenuButton(
                icon = VeilIcons.Sparkle,
                title = if (state.updateChecking) "Verificando atualizações…" else "Verificar atualizações",
                subtitle = "Veil ${dev.veil.launcher.BuildConfig.VERSION_NAME}" +
                    (state.lastUpdateCheck.takeIf { it > 0 }?.let { " · verificado ${ago(it)}" } ?: ""),
                onClick = state::checkForUpdateNow,
            )
            MenuButton(
                icon = VeilIcons.Sparkle,
                title = "Verificação automática: " + if (state.updateCheck) "ligado" else "desligado",
                subtitle = "Checa o GitHub todo dia para Veil e BirdyTV",
                onClick = state::toggleUpdateCheck,
            )
        }

        Text("Voltar para fechar", fontSize = 8.5.sp, color = Veil.Text.copy(alpha = 0.45f))
    }
}

/** The updater's fixed status messages, shown in pt-BR (unknown errors pass through untouched). */
private fun updateStatusPt(msg: String): String = when (msg) {
    "Checking the download…" -> "Conferindo o download…"
    "Installing…" -> "Instalando…"
    "Confirm the update on the screen" -> "Confirme a atualização na tela"
    "The update was cancelled" -> "Atualização cancelada"
    "The update failed. Try again" -> "Falha na atualização. Tente de novo"
    else -> if (msg.startsWith("The update failed")) "Falha na atualização. Tente de novo" else msg
}

/** "hoje", "ontem", "3 dias atrás", "2 semanas atrás". */
internal fun ago(time: Long): String {
    val days = ((System.currentTimeMillis() - time) / 86_400_000L).coerceAtLeast(0)
    return when {
        days == 0L -> "hoje"
        days == 1L -> "ontem"
        days < 14 -> "$days dias atrás"
        else -> "${days / 7} semanas atrás"
    }
}

@Composable
private fun SectionLabel(text: String) =
    Text(text, fontSize = 8.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp, color = Veil.Text.copy(alpha = 0.55f))

@Composable
private fun MenuButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
    onClick: () -> Unit,
) {
    Surface(
        onClick = { Sfx.select(); onClick() },
        onLongClick = onLongClick,
        modifier = modifier.fillMaxWidth().focusSound(1.12f),
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(14.dp)),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = Color.White.copy(alpha = 0.06f), contentColor = Veil.Text,
            focusedContainerColor = Veil.Text, focusedContentColor = Veil.Ink,
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.02f),
    ) {
        Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
            val onWhite = LocalContentColor.current == Veil.Ink
            Box(
                Modifier.size(30.dp).clip(RoundedCornerShape(10.dp))
                    .background(if (onWhite) Veil.Ink.copy(alpha = 0.08f) else Veil.Accent.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(icon, contentDescription = null, modifier = Modifier.size(15.dp), tint = if (onWhite) Veil.Ink else Veil.Accent)
            }
            Spacer(Modifier.width(10.dp))
            Column {
                Text(title, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(subtitle, fontSize = 9.sp, color = dimColor(), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/** One option of a two-way switch: selected = accent outline + check. */
@Composable
private fun ModeChip(label: String, icon: androidx.compose.ui.graphics.vector.ImageVector, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Surface(
        onClick = { Sfx.select(); onClick() },
        modifier = modifier.focusSound(1.12f),
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(50)),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (selected) Veil.Accent.copy(alpha = 0.14f) else Color.White.copy(alpha = 0.06f),
            contentColor = Veil.Text,
            focusedContainerColor = Veil.Text, focusedContentColor = Veil.Ink,
        ),
        border = ClickableSurfaceDefaults.border(
            border = if (selected) Border(BorderStroke(1.5.dp, Veil.Accent), shape = RoundedCornerShape(50)) else Border.None,
            focusedBorder = Border.None,
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.04f),
    ) {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            val onWhite = LocalContentColor.current == Veil.Ink
            Icon(
                if (selected) VeilIcons.Check else icon, contentDescription = null, modifier = Modifier.size(12.dp),
                tint = if (onWhite) Veil.Ink else if (selected) Veil.Accent else Veil.Text,
            )
            Spacer(Modifier.width(6.dp))
            Text(label, fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** A round theme preview: the theme's background, an accent glow, and its glyph. */
@Composable
private fun ThemeBubble(theme: VeilThemeSpec, selected: Boolean, onClick: () -> Unit, onFocus: (Boolean) -> Unit) {
    Surface(
        onClick = { Sfx.select(); onClick() },
        modifier = Modifier.size(32.dp).onFocusChanged { onFocus(it.isFocused) }.focusSound(1.25f),
        shape = ClickableSurfaceDefaults.shape(CircleShape),
        colors = ClickableSurfaceDefaults.colors(containerColor = theme.bg, focusedContainerColor = theme.bg),
        border = ClickableSurfaceDefaults.border(
            border = if (selected) Border(BorderStroke(2.dp, theme.accent), shape = CircleShape)
            else Border(BorderStroke(1.dp, Color.White.copy(alpha = 0.18f)), shape = CircleShape),
            focusedBorder = Border(BorderStroke(2.5.dp, Color.White), shape = CircleShape),
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.22f),
    ) {
        Box(
            Modifier.size(32.dp).background(
                Brush.radialGradient(listOf(theme.accent.copy(alpha = 0.45f), Color.Transparent), radius = 40f),
            ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(theme.glyph(), contentDescription = theme.name, modifier = Modifier.size(14.dp), tint = theme.accent)
        }
        if (selected) {
            Box(
                Modifier.align(Alignment.BottomEnd).size(11.dp).clip(CircleShape).background(theme.accent),
                contentAlignment = Alignment.Center,
            ) {
                Icon(VeilIcons.Check, contentDescription = "Ativo", modifier = Modifier.size(8.dp), tint = Veil.Ink)
            }
        }
    }
}

/** Details of a newer Veil, and the choice: remind me later, or hide until the next update. */
@Composable
fun UpdateDialog(state: LauncherState) {
    val u = state.availableUpdate
    val later = remember { FocusRequester() }
    val close = { state.updateDialog = false; state.menuReturn = "update" }
    if (u == null) { LaunchedEffect(Unit) { close() }; return }
    val yours = java.time.format.DateTimeFormatter.ofPattern("d MMM yyyy")
        .format(java.time.Instant.ofEpochSecond(dev.veil.launcher.BuildConfig.SOURCE_TIME).atZone(java.time.ZoneId.systemDefault()))
    Dialog(
        onDismissRequest = { Sfx.back(); close() },
        properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false),
    ) {
        val several = u.notes.contains(dev.veil.launcher.data.UpdateCheck.HEADING)
        Column(
            Modifier.width(if (several) 470.dp else 400.dp).clip(RoundedCornerShape(20.dp)).background(Veil.Sheet)
                .border(1.dp, Veil.Line, RoundedCornerShape(20.dp)).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(if (several) 8.dp else 10.dp),
        ) {
            Text("ATUALIZAÇÃO DISPONÍVEL", fontSize = 9.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp, color = Veil.Accent)
            Text("Há uma nova versão do Veil", fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.5).sp)
            Text(
                if (dev.veil.launcher.BuildConfig.OFFICIAL) "Versão ${u.id.removePrefix("v")}, publicada ${ago(u.time)}. Você tem ${dev.veil.launcher.BuildConfig.VERSION_NAME}."
                else "Publicada ${ago(u.time)}. A sua é de $yours.",
                fontSize = 10.sp, color = Veil.Text.copy(alpha = 0.6f),
            )
            // Releases: their notes ("Veil 3.0.6" as a title says nothing). Source builds: the commit message.
            val whatsNew = u.notes.ifBlank { u.title.takeUnless { it == "Veil ${u.id.removePrefix("v")}" }.orEmpty() }
            if (whatsNew.isNotBlank()) {
                Spacer(Modifier.height(2.dp))
                SectionLabel(if (several) "NOVIDADES DESDE A SUA VERSÃO" else "NOVIDADES")
                // Several versions: each under its number, in bold.
                val h = dev.veil.launcher.data.UpdateCheck.HEADING
                val text = androidx.compose.ui.text.buildAnnotatedString {
                    whatsNew.lines().forEachIndexed { i, line ->
                        if (i > 0) append("\n")
                        if (line.startsWith(h)) withStyle(androidx.compose.ui.text.SpanStyle(fontWeight = FontWeight.Bold, color = Veil.Accent)) {
                            append("Veil " + line.removePrefix(h))
                        } else append(line)
                    }
                }
                Text(text, fontSize = if (several) 10.5.sp else 12.sp, lineHeight = if (several) 14.5.sp else 17.sp)
            }
            // The Veil phone app updates itself, but only when it's opened.
            if (dev.veil.launcher.companion.Phones.list.any { !it.guest }) Text(
                "Usa o app Veil no celular? Abra-o depois desta atualização e toque em Atualizar quando ele pedir, para os dois ficarem em sincronia.",
                fontSize = 10.5.sp, lineHeight = 15.sp, color = Veil.Text.copy(alpha = 0.75f),
            )
            Spacer(Modifier.height(2.dp))
            val official = dev.veil.launcher.BuildConfig.OFFICIAL && u.apk != null
            val upd = dev.veil.launcher.data.SelfUpdate
            if (official) {
                Text(
                    "A atualização preserva suas configurações, seus logins e sua tela inicial.",
                    fontSize = 11.sp, lineHeight = 16.sp, color = Veil.Text.copy(alpha = 0.8f),
                )
                upd.status?.let { msg ->
                    Text(
                        if (upd.busy && msg.startsWith("Downloading")) "Baixando… ${(upd.progress * 100).toInt()}%" else updateStatusPt(msg),
                        fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = Veil.Accent,
                    )
                }
            } else {
                SectionLabel("COMO ATUALIZAR")
                Text(
                    "Peça ao seu agente de IA para \"atualizar o Veil\" no computador de onde você instalou. " +
                        "Ele segue os passos de atualização do AGENT_INSTALL.md. Suas configurações e login continuam como estão.",
                    fontSize = 11.sp, lineHeight = 16.sp, color = Veil.Text.copy(alpha = 0.8f),
                )
            }
            Spacer(Modifier.height(4.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (official) Pill(
                    onClick = { if (!upd.busy) state.installUpdate() }, padding = PaddingValues(horizontal = 16.dp, vertical = 7.dp),
                    modifier = Modifier.focusRequester(later),
                ) { Text(if (upd.busy) "Atualizando…" else "Atualizar agora", fontSize = 10.sp, fontWeight = FontWeight.SemiBold) }
                Pill(
                    onClick = { close() }, padding = PaddingValues(horizontal = 16.dp, vertical = 7.dp),
                    modifier = if (official) Modifier else Modifier.focusRequester(later),
                ) { Text("Lembrar depois", fontSize = 10.sp, fontWeight = FontWeight.SemiBold) }
            }
            Pill(
                // The menu hides it once focus has moved off the row (see VeilPanel).
                onClick = { state.updateDialog = false; state.menuReturn = "update-hide" },
                padding = PaddingValues(horizontal = 16.dp, vertical = 7.dp),
            ) { Text("Ocultar até a próxima versão", fontSize = 10.sp, fontWeight = FontWeight.SemiBold, maxLines = 1) }
            Text("Voltar para fechar", fontSize = 8.5.sp, color = Veil.Text.copy(alpha = 0.45f))
        }
    }
    LaunchedEffect(Unit) { dev.veil.launcher.data.SelfUpdate.clearIfIdle(); delay(120); runCatching { later.requestFocus() } }
}

/** Weather location search: the TV keyboard (with voice) opens right away; results update as you type. */
@Composable
fun WeatherPicker(state: LauncherState) {
    var query by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<Weather.Place>>(emptyList()) }
    var searching by remember { mutableStateOf(false) }
    val field = remember { FocusRequester() }
    val close = { state.weatherPicker = false; state.menuReturn = "weather" }

    LaunchedEffect(query) {
        val term = query.trim()
        results = emptyList()
        searching = term.length >= 2
        if (!searching) return@LaunchedEffect
        delay(350)
        results = withContext(Dispatchers.IO) { Weather.search(term) }
        searching = false
    }

    Dialog(onDismissRequest = { Sfx.back(); close() }) {
        Column(
            Modifier.width(320.dp).clip(RoundedCornerShape(20.dp)).background(Veil.Sheet)
                .border(1.dp, Veil.Line, RoundedCornerShape(20.dp)).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text("Cidade do clima", fontSize = 16.sp, fontWeight = FontWeight.ExtraBold)
            Text("Atual: ${state.weatherPlace ?: "não definida"}", fontSize = 9.5.sp, color = Veil.Text.copy(alpha = 0.6f))
            Spacer(Modifier.height(2.dp))
            BasicTextField(
                value = query,
                onValueChange = { query = it },
                singleLine = true,
                textStyle = TextStyle(color = Veil.Text, fontSize = 13.sp, fontFamily = Manrope),
                cursorBrush = SolidColor(Veil.Accent),
                modifier = Modifier.fillMaxWidth().focusRequester(field)
                    .clip(RoundedCornerShape(50)).background(Color.White.copy(alpha = 0.08f))
                    .border(1.dp, Veil.Line, RoundedCornerShape(50))
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                decorationBox = { inner ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(VeilIcons.Search, contentDescription = null, modifier = Modifier.size(13.dp), tint = Veil.Text.copy(alpha = 0.6f))
                        Spacer(Modifier.width(8.dp))
                        Box {
                            if (query.isEmpty()) Text("Digite ou diga o nome da cidade…", fontSize = 13.sp, color = Veil.Text.copy(alpha = 0.45f))
                            inner()
                        }
                    }
                },
            )
            if (searching) Text("Buscando…", fontSize = 9.5.sp, color = Veil.Text.copy(alpha = 0.6f))
            results.forEach { p ->
                PickerRow(title = p.name, subtitle = p.region) { state.setWeatherPlace(p); close() }
            }
            if (state.weatherHasOverride && state.weatherDefault.isNotEmpty()) {
                PickerRow(title = "Usar padrão", subtitle = state.weatherDefault) { state.resetWeatherPlace(); close() }
            }
            Text("Voltar para cancelar", fontSize = 8.5.sp, color = Veil.Text.copy(alpha = 0.45f))
        }
    }
    LaunchedEffect(Unit) {
        delay(120)
        runCatching { field.requestFocus() }
    }
}

@Composable
private fun PickerRow(title: String, subtitle: String, onClick: () -> Unit) {
    Surface(
        onClick = { Sfx.select(); onClick() },
        modifier = Modifier.fillMaxWidth().focusSound(1.12f),
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(50)),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = Color.Transparent, contentColor = Veil.Text,
            focusedContainerColor = Veil.Text, focusedContentColor = Veil.Ink,
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
    ) {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(VeilIcons.Pin2, contentDescription = null, modifier = Modifier.size(12.dp), tint = LocalContentColor.current)
            Spacer(Modifier.width(8.dp))
            Text(title, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1)
            Spacer(Modifier.width(6.dp))
            Text(subtitle, fontSize = 9.5.sp, color = dimColor(), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}
