package dev.veil.installer

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.SystemClock
import android.speech.RecognizerIntent
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import dev.veil.installer.remote.Keys
import dev.veil.installer.remote.PairingClient
import dev.veil.installer.remote.PairingSecret
import dev.veil.installer.remote.RemoteCert
import dev.veil.installer.remote.RemoteClient
import dev.veil.installer.remote.RemoteStore
import dev.veil.installer.remote.VoiceRecorder
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.SocketException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.security.cert.X509Certificate
import javax.net.ssl.SSLException

// Veil's colours, the same as the rest of the phone app.
private val RBg = Color(0xFF0E1116)
private val RCard = Color(0xFF171B22)
private val RLine = Color(0xFF2A303A)
private val RText = Color(0xFFE8EAED)
private val RMuted = Color(0xFF9AA3AF)
private val RLime = Color(0xFFD9FF6B)
private val RTeal = Color(0xFF5EE6C8)
private val RAmber = Color(0xFFFFC266)
private val RRed = Color(0xFFFF7A7A)

/** Android TV's remote service announces itself under this mDNS service on the Wi-Fi. */
private const val REMOTE_SERVICE = "_androidtvremote2._tcp"

/** Holding the voice button at least this long is push-to-talk (release sends); a faster tap keeps the mic open. */
private const val HOLD_TO_TALK_MS = 450L

/**
 * Full remote control for Android TV / Google TV (Mi Box, Chromecast with Google TV, most smart TVs
 * sold as "Android TV"): Android TV Remote protocol v2, the same one the official Google TV app uses.
 * It works on any screen of the TV without ADB, root or anything installed on the TV beyond the
 * pre-installed "Android TV Remote Service".
 *
 * Implements the public protocol from scratch (see remote/RemoteProto.kt for credits). D-pad, OK,
 * Back, Home, Menu, volume, mute, power, media keys, TV input, settings, app deep links, the TV's
 * volume readout, typing into the TV's focused field and voice streaming (phone mic → TV assistant).
 */
class RemoteActivity : ComponentActivity() {
    private lateinit var cert: RemoteCert

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(SystemBarStyle.dark(android.graphics.Color.TRANSPARENT), SystemBarStyle.dark(android.graphics.Color.TRANSPARENT))
        super.onCreate(savedInstanceState)
        cert = RemoteCert(filesDir)
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(primary = RLime, background = RBg, surface = RCard)) {
                Box(Modifier.fillMaxSize().background(RBg).systemBarsPadding().imePadding()) {
                    RemoteRoot(cert)
                }
            }
        }
    }
}

@Composable
private fun RemoteRoot(cert: RemoteCert) {
    val ctx = LocalContext.current
    var host by remember { mutableStateOf(RemoteStore.host(ctx)) }
    var tvName by remember { mutableStateOf(RemoteStore.name(ctx)) }
    var pin by remember { mutableStateOf(RemoteStore.pinnedCert(ctx)) }
    // Address to pre-fill when the person taps "Reparear" (same TV) instead of "Trocar TV".
    var repairHost by remember { mutableStateOf("") }

    // Created once per paired TV; remembers itself across recompositions and is stopped when replaced.
    val client = remember(host, pin) {
        val h = host
        val p = pin
        if (h != null && p != null) {
            RemoteClient(h, cert, p, deviceName = "Veil Remote", appVersion = BuildConfig.VERSION_NAME)
        } else null
    }
    DisposableEffect(client) {
        client?.start()
        onDispose { client?.stop() }
    }

    fun forgetCurrent(): String {
        val old = host.orEmpty()
        client?.stop()
        RemoteStore.forget(ctx)
        host = null
        tvName = ""
        pin = null
        return old
    }

    val c = client
    if (c == null) {
        ConnectFlow(cert, initialHost = repairHost) { newHost, newName, serverCert ->
            RemoteStore.save(ctx, newHost, newName, serverCert)
            repairHost = ""
            host = newHost
            tvName = newName
            pin = serverCert
        }
    } else {
        ControlScreen(
            client = c,
            host = host.orEmpty(),
            tvName = tvName,
            onRepair = { repairHost = forgetCurrent() },
            onForget = {
                forgetCurrent()
                repairHost = ""
            },
        )
    }
}

// ---- Pairing / choosing the TV ----

@Composable
private fun ConnectFlow(cert: RemoteCert, initialHost: String = "", onPaired: (String, String, X509Certificate) -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var found by remember { mutableStateOf<List<Found>>(emptyList()) }
    var searching by remember { mutableStateOf(true) }
    var attempt by remember { mutableIntStateOf(0) }
    var manualIp by remember { mutableStateOf(initialHost) }
    var busy by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var targetHost by remember { mutableStateOf<String?>(null) }
    var targetName by remember { mutableStateOf("") }
    var pairing by remember { mutableStateOf<PairingClient?>(null) }
    var code by remember { mutableStateOf("") }

    DisposableEffect(Unit) { onDispose { pairing?.close() } }

    LaunchedEffect(attempt) {
        searching = true
        found = emptyList()
        withTimeoutOrNull(7_000) {
            Discovery.find(ctx, REMOTE_SERVICE).collect { f ->
                if (found.none { it.host == f.host }) found = found + f
            }
        }
        searching = false
    }

    fun startPair(host: String, name: String, keepError: String? = null) {
        if (busy != null) return
        pairing?.let { runCatching { it.close() } }
        pairing = null
        targetHost = host
        targetName = name.ifBlank { host }
        code = ""
        error = keepError
        busy = "Falando com a TV…"
        scope.launch {
            val p = PairingClient(host, cert)
            val res = try {
                withContext(Dispatchers.IO) { runCatching { p.begin("Veil Remote") } }
            } catch (e: CancellationException) {
                // Left the screen while the handshake was in flight: don't leak the socket.
                runCatching { p.close() }
                throw e
            }
            if (res.isSuccess) {
                pairing = p
                busy = null
            } else {
                runCatching { p.close() }
                busy = null
                targetHost = null
                error = pairError(res.exceptionOrNull(), host)
            }
        }
    }

    fun submitCode() {
        val p = pairing ?: return
        if (busy != null) return
        val host = targetHost ?: return
        val name = targetName
        val typed = code
        busy = "Conferindo o código…"
        error = null
        scope.launch {
            val res = try {
                withContext(Dispatchers.IO) { runCatching { p.submitCode(typed) } }
            } catch (e: CancellationException) {
                runCatching { p.close() }
                throw e
            }
            val server = res.getOrNull()
            if (server != null) {
                runCatching { p.close() }
                pairing = null
                targetHost = null
                busy = null
                onPaired(host, name, server)
            } else {
                val e = res.exceptionOrNull()
                code = ""
                if (e is PairingSecret.BadCode) {
                    // Nothing was sent: the TV still shows the code and the same session works.
                    busy = null
                    error = e.message ?: "Código incorreto — confira na TV"
                } else {
                    // The TV closed the pairing: start a fresh one; it puts a (new or same) code on screen.
                    runCatching { p.close() }
                    pairing = null
                    busy = null
                    startPair(host, name, pairError(e, host))
                }
            }
        }
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 22.dp, vertical = 18.dp)) {
        Text("Controle remoto", color = RText, fontSize = 28.sp, fontWeight = FontWeight.Bold)
        Text("Controle sua Android TV (Mi Box, Google TV, TV Android) por Wi‑Fi, com teclado e voz.", color = RMuted, fontSize = 14.sp, lineHeight = 20.sp)
        Spacer(Modifier.height(16.dp))

        val p = pairing
        val host = targetHost
        if (p != null && host != null) {
            SectionTitle("Pareie com a TV")
            InfoText("Digite o código de 6 caracteres que aparece na tela da TV:", RText)
            Spacer(Modifier.height(4.dp))
            PairCodeBoxes(code) { value ->
                code = value.uppercase().filter { it in "0123456789ABCDEF" }.take(6)
            }
            error?.let {
                Spacer(Modifier.height(6.dp))
                Text(it, color = RRed, fontSize = 14.sp, lineHeight = 19.sp)
            }
            Spacer(Modifier.height(10.dp))
            val b = busy
            if (b != null) BusyRow(b) else PrimaryButton("Parear", enabled = code.length == 6) { submitCode() }
            Spacer(Modifier.height(6.dp))
            LinkText("Cancelar") {
                runCatching { p.close() }
                pairing = null
                targetHost = null
                code = ""
                error = null
                busy = null
            }
        } else if (busy != null) {
            SectionTitle("Pareando")
            BusyRow(busy ?: "")
            Spacer(Modifier.height(6.dp))
            InfoText("A TV vai mostrar um código de 6 caracteres na tela. Na Mi Box, deixe a TV ligada e na mesma rede Wi‑Fi.", RMuted)
        } else {
            if (initialHost.isNotBlank()) {
                InfoText("Repareando com $initialHost: toque em \"Parear por IP\" e digite o código que aparecer na TV.", RAmber)
                Spacer(Modifier.height(10.dp))
            }
            error?.let {
                Text(it, color = RRed, fontSize = 14.sp, lineHeight = 19.sp)
                Spacer(Modifier.height(10.dp))
            }
            SectionTitle("Escolha a TV")
            Spacer(Modifier.height(4.dp))
            if (found.isEmpty() && searching) {
                Spacer(Modifier.height(4.dp))
                BusyRow("Procurando TVs na Wi‑Fi…")
            } else if (found.isEmpty()) {
                InfoText("Nenhuma TV encontrada automaticamente. Confira se a TV está ligada e na mesma Wi‑Fi, ou digite o endereço dela abaixo.", RMuted)
            } else {
                found.forEach { tv ->
                    val label = tv.name.replace('_', ' ').ifBlank { tv.host }
                    Row(
                        Modifier.fillMaxWidth().padding(vertical = 4.dp).clip(RoundedCornerShape(16.dp)).background(RCard)
                            .border(1.dp, RLine, RoundedCornerShape(16.dp)).clickable { startPair(tv.host, label) }.padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(label, color = RText, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                            Text(tv.host, color = RMuted, fontSize = 13.sp)
                        }
                        Text("Parear", color = RLime, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
            Spacer(Modifier.height(14.dp))
            SectionTitle("Endereço da TV")
            Spacer(Modifier.height(4.dp))
            val ip = cleanHost(manualIp)
            val validIp = ip.isNotEmpty() && Regex("^[A-Za-z0-9.\\-]+$").matches(ip)
            OutlinedTextField(
                manualIp, { manualIp = it }, Modifier.fillMaxWidth(),
                placeholder = { Text("192.168.x.x", color = RMuted) }, singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                shape = RoundedCornerShape(14.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = RLime, unfocusedBorderColor = RLine,
                    focusedTextColor = RText, unfocusedTextColor = RText, cursorColor = RLime,
                ),
            )
            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(
                    onClick = { attempt++ }, modifier = Modifier.weight(1f).height(48.dp), shape = RoundedCornerShape(24.dp),
                    border = BorderStroke(1.dp, RLine), colors = ButtonDefaults.outlinedButtonColors(contentColor = RText),
                ) { Text(if (searching) "Procurando…" else "Procurar de novo", fontSize = 14.sp) }
                Button(
                    onClick = { startPair(ip, "") }, enabled = validIp, modifier = Modifier.weight(1f).height(48.dp),
                    shape = RoundedCornerShape(24.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = RLime, contentColor = RBg, disabledContainerColor = RLine, disabledContentColor = RMuted),
                ) { Text("Parear por IP", fontSize = 14.sp, fontWeight = FontWeight.SemiBold) }
            }
            Spacer(Modifier.height(18.dp))
            InfoText(
                "Na TV, o app de sistema \"Android TV Remote Service\" precisa estar ativo. Se o pareamento falhar, " +
                    "abra Configurações > Apps > Ver todos os apps > Android TV Remote Service > Limpar dados e tente de novo.",
                RMuted,
            )
        }
        Spacer(Modifier.height(18.dp))
        Text("Veil phone app ${BuildConfig.VERSION_NAME}", color = RMuted, fontSize = 12.sp)
    }
}

private fun cleanHost(input: String): String =
    input.trim().removePrefix("http://").removePrefix("https://").substringBefore('/').substringBefore(':').trim()

private fun pairError(e: Throwable?, host: String): String = when (e) {
    null -> "Não foi possível parear."
    is PairingSecret.BadCode -> e.message ?: "Código incorreto — confira na TV"
    is PairingClient.Rejected -> e.message ?: "A TV recusou o pareamento."
    is SocketTimeoutException -> "A TV não respondeu. Confira se está ligada e na mesma Wi-Fi."
    is ConnectException, is NoRouteToHostException, is UnknownHostException ->
        "Não achei a TV em $host. Confira o endereço e se o celular está na mesma Wi-Fi."
    is SSLException -> "A TV recusou a conexão segura. Tente de novo."
    is SocketException -> "A conexão com a TV caiu. Tente de novo."
    else -> e.message?.takeIf { it.isNotBlank() } ?: "Não foi possível parear (${e.javaClass.simpleName})."
}

// ---- The remote itself ----

@Composable
private fun ControlScreen(client: RemoteClient, host: String, tvName: String, onRepair: () -> Unit, onForget: () -> Unit) {
    val conn by client.state.collectAsState()
    val prompt by client.prompt.collectAsState()
    var showKeyboard by remember { mutableStateOf(false) }
    val ready = conn is RemoteClient.Conn.Ready
    BackHandler(enabled = showKeyboard) { showKeyboard = false }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 18.dp, vertical = 14.dp)) {
        // Header: TV name and live connection state.
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Controle remoto", color = RText, fontSize = 25.sp, fontWeight = FontWeight.Bold)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val dot = when (conn) {
                        is RemoteClient.Conn.Ready -> RTeal
                        is RemoteClient.Conn.Failed -> RRed
                        else -> RAmber
                    }
                    Box(Modifier.size(8.dp).clip(CircleShape).background(dot))
                    Spacer(Modifier.width(6.dp))
                    val status = when (val c = conn) {
                        is RemoteClient.Conn.Ready -> tvName.ifBlank { host }
                        is RemoteClient.Conn.Connecting -> "Conectando a $host…"
                        is RemoteClient.Conn.Offline -> "Sem conexão — tentando de novo"
                        is RemoteClient.Conn.Failed -> "Conexão recusada"
                        RemoteClient.Conn.Idle -> tvName.ifBlank { host }
                    }
                    Text(status, color = RMuted, fontSize = 13.sp, maxLines = 1)
                }
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    "Reparear", color = RLime, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.clip(RoundedCornerShape(14.dp)).clickable(onClick = onRepair).padding(horizontal = 10.dp, vertical = 6.dp),
                )
                Text(
                    "Trocar TV", color = RMuted, fontSize = 13.sp,
                    modifier = Modifier.clip(RoundedCornerShape(14.dp)).clickable(onClick = onForget).padding(horizontal = 10.dp, vertical = 6.dp),
                )
            }
        }
        Spacer(Modifier.height(10.dp))

        val failed = conn as? RemoteClient.Conn.Failed
        if (failed != null) {
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(RCard)
                    .border(1.dp, RRed.copy(alpha = 0.6f), RoundedCornerShape(14.dp)).padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(failed.reason, color = RText, fontSize = 14.sp, lineHeight = 19.sp, modifier = Modifier.weight(1f))
                Spacer(Modifier.width(10.dp))
                Text(
                    "Reparear", color = RLime, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.clip(RoundedCornerShape(12.dp)).clickable(onClick = onRepair).padding(horizontal = 8.dp, vertical = 6.dp),
                )
            }
            Spacer(Modifier.height(10.dp))
        }

        val offline = conn as? RemoteClient.Conn.Offline
        if (offline != null) {
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(RCard)
                    .border(1.dp, RAmber.copy(alpha = 0.6f), RoundedCornerShape(14.dp)).padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(offline.reason, color = RText, fontSize = 14.sp, lineHeight = 19.sp, modifier = Modifier.weight(1f))
                Spacer(Modifier.width(10.dp))
                Text(
                    "Tentar agora", color = RLime, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.clip(RoundedCornerShape(12.dp)).clickable { client.retryNow() }.padding(horizontal = 8.dp, vertical = 6.dp),
                )
            }
            Spacer(Modifier.height(10.dp))
        }

        VolumeStrip(
            ready = conn as? RemoteClient.Conn.Ready,
            onVolumeUp = { client.press(Keys.VOLUME_UP) },
            onVolumeDown = { client.press(Keys.VOLUME_DOWN) },
            onMute = { client.press(Keys.VOLUME_MUTE) },
        )
        Spacer(Modifier.height(12.dp))

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            DPad(Modifier.weight(1f)) { key -> client.press(key) }
            Column(Modifier.width(92.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                KeyButton("Início", Modifier.fillMaxWidth().height(50.dp)) { client.press(Keys.HOME) }
                KeyButton("Voltar", Modifier.fillMaxWidth().height(50.dp)) { client.press(Keys.BACK) }
                KeyButton("Menu", Modifier.fillMaxWidth().height(50.dp)) { client.press(Keys.MENU) }
                KeyButton("Ligar", Modifier.fillMaxWidth().height(50.dp), accent = RRed) { client.press(Keys.POWER) }
            }
        }
        Spacer(Modifier.height(12.dp))

        // Playback keys.
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                KeyButton("Retroceder", Modifier.weight(1f).height(44.dp), fontSize = 13) { client.press(Keys.MEDIA_REWIND) }
                KeyButton("Reproduzir/pausar", Modifier.weight(1f).height(44.dp), fontSize = 13, accent = RLime) { client.press(Keys.MEDIA_PLAY_PAUSE) }
                KeyButton("Avançar", Modifier.weight(1f).height(44.dp), fontSize = 13) { client.press(Keys.MEDIA_FAST_FORWARD) }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                KeyButton("Anterior", Modifier.weight(1f).height(44.dp), fontSize = 13) { client.press(Keys.MEDIA_PREVIOUS) }
                KeyButton("Parar", Modifier.weight(1f).height(44.dp), fontSize = 13) { client.press(Keys.MEDIA_STOP) }
                KeyButton("Próximo", Modifier.weight(1f).height(44.dp), fontSize = 13) { client.press(Keys.MEDIA_NEXT) }
            }
        }
        Spacer(Modifier.height(8.dp))

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            KeyButton("Buscar", Modifier.weight(1f).height(44.dp), fontSize = 13) { client.press(Keys.SEARCH) }
            KeyButton("Teclado", Modifier.weight(1f).height(44.dp), fontSize = 13, accent = if (showKeyboard) RLime else null) { showKeyboard = !showKeyboard }
            KeyButton("Entrada", Modifier.weight(1f).height(44.dp), fontSize = 13) { client.press(Keys.TV_INPUT) }
            KeyButton("Ajustes", Modifier.weight(1f).height(44.dp), fontSize = 13) { client.press(Keys.SETTINGS) }
        }
        Spacer(Modifier.height(10.dp))

        if (showKeyboard) {
            KeyboardPanel(client, prompt)
            Spacer(Modifier.height(10.dp))
        }

        VoiceControls(client, enabled = ready)
        Spacer(Modifier.height(14.dp))

        SectionTitle("Apps")
        Spacer(Modifier.height(6.dp))
        AppsGrid { link -> client.launchApp(link) }

        Spacer(Modifier.height(18.dp))
        Text(
            "Protocolo Android TV Remote v2 (mesmo do app Google TV). Implementação baseada em tronikos/androidtvremote2 (Apache-2.0), " +
                "na especificação pública do Google TV pairing protocol e em Ayaan48/universal-tv-remote (referência).",
            color = RMuted, fontSize = 11.sp, lineHeight = 15.sp,
        )
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun VolumeStrip(ready: RemoteClient.Conn.Ready?, onVolumeUp: () -> Unit, onVolumeDown: () -> Unit, onMute: () -> Unit) {
    val v = ready?.volume
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(RCard).border(1.dp, RLine, RoundedCornerShape(18.dp)).padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RoundKey("−", 46.dp, onClick = onVolumeDown)
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(if (v?.muted == true) "Mudo" else "Volume", color = RText, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.weight(1f))
                val label = when {
                    v == null || v.max <= 0 -> "—"
                    v.muted -> "mudo"
                    else -> "${v.level} / ${v.max}"
                }
                Text(label, color = RMuted, fontSize = 12.sp)
            }
            Spacer(Modifier.height(6.dp))
            val fraction = if (v == null || v.max <= 0) 0f else (v.level.toFloat() / v.max).coerceIn(0f, 1f)
            LinearProgressIndicator(
                progress = { fraction },
                modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)),
                color = if (v?.muted == true) RAmber else RLime,
                trackColor = RLine,
            )
        }
        RoundKey("+", 46.dp, onClick = onVolumeUp)
        Spacer(Modifier.width(8.dp))
        RoundKey("Mudo", 54.dp, fontSize = 11, onClick = onMute)
    }
}

/**
 * Like a real remote's D-pad: sends [key] on touch and keeps repeating it while the finger stays
 * down (first repeat after ~0.4 s, then every ~0.13 s). A quick tap sends it exactly once.
 */
@Composable
private fun Modifier.keyRepeat(key: Int, onKey: (Int) -> Unit): Modifier {
    val latestOnKey by rememberUpdatedState(onKey)
    return pointerInput(key) {
        coroutineScope {
            awaitEachGesture {
                awaitFirstDown(requireUnconsumed = false)
                latestOnKey(key)
                val repeats = launch {
                    delay(420)
                    while (isActive) {
                        latestOnKey(key)
                        delay(130)
                    }
                }
                try {
                    waitForUpOrCancellation()?.consume()
                } finally {
                    repeats.cancel()
                }
            }
        }
    }
}

@Composable
private fun DPad(modifier: Modifier = Modifier, onKey: (Int) -> Unit) {
    Box(modifier.aspectRatio(1f).clip(CircleShape).background(RCard).border(1.dp, RLine, CircleShape)) {
        Box(
            Modifier.align(Alignment.TopCenter).fillMaxWidth(0.36f).fillMaxHeight(0.32f)
                .clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))
                .semantics { contentDescription = "Cima" }
                .keyRepeat(Keys.DPAD_UP, onKey),
            contentAlignment = Alignment.Center,
        ) { Arrow(0f) }
        Box(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth(0.36f).fillMaxHeight(0.32f)
                .clip(RoundedCornerShape(bottomStart = 28.dp, bottomEnd = 28.dp))
                .semantics { contentDescription = "Baixo" }
                .keyRepeat(Keys.DPAD_DOWN, onKey),
            contentAlignment = Alignment.Center,
        ) { Arrow(180f) }
        Box(
            Modifier.align(Alignment.CenterStart).fillMaxHeight(0.36f).fillMaxWidth(0.32f)
                .clip(RoundedCornerShape(topStart = 28.dp, bottomStart = 28.dp))
                .semantics { contentDescription = "Esquerda" }
                .keyRepeat(Keys.DPAD_LEFT, onKey),
            contentAlignment = Alignment.Center,
        ) { Arrow(270f) }
        Box(
            Modifier.align(Alignment.CenterEnd).fillMaxHeight(0.36f).fillMaxWidth(0.32f)
                .clip(RoundedCornerShape(topEnd = 28.dp, bottomEnd = 28.dp))
                .semantics { contentDescription = "Direita" }
                .keyRepeat(Keys.DPAD_RIGHT, onKey),
            contentAlignment = Alignment.Center,
        ) { Arrow(90f) }
        Box(
            Modifier.align(Alignment.Center).fillMaxSize(0.42f).clip(CircleShape).background(RLime).clickable { onKey(Keys.DPAD_CENTER) },
            contentAlignment = Alignment.Center,
        ) { Text("OK", color = RBg, fontSize = 19.sp, fontWeight = FontWeight.Bold) }
    }
}

/** A clean triangle drawn with a path (no font glyph needed); 0° points up, 90° right, 180° down, 270° left. */
@Composable
private fun Arrow(degrees: Float) {
    Canvas(Modifier.size(26.dp)) {
        rotate(degrees = degrees, pivot = center) {
            val w = size.width
            val h = size.height
            val path = Path().apply {
                moveTo(w / 2f, h * 0.14f)
                lineTo(w * 0.88f, h * 0.82f)
                lineTo(w * 0.12f, h * 0.82f)
                close()
            }
            drawPath(path, RText)
        }
    }
}

@Composable
private fun VoiceControls(client: RemoteClient, enabled: Boolean) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val recorder = remember { VoiceRecorder() }
    var wantListen by remember { mutableStateOf(false) }
    var starting by remember { mutableStateOf(false) }
    var listening by remember { mutableStateOf(false) }
    var stopping by remember { mutableStateOf(false) }
    var talkRequest by remember { mutableIntStateOf(0) }
    var speechRequest by remember { mutableIntStateOf(0) }
    var pressed by remember { mutableStateOf(false) }
    var downOnSession by remember { mutableStateOf(false) }

    DisposableEffect(Unit) { onDispose { recorder.stop() } }

    // Fallback when the TV doesn't open its own voice session: the phone's speech recognition, typed into the TV.
    val speechLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        val text = res.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
        if (!text.isNullOrBlank()) {
            if (client.sendText(text)) {
                toast(ctx, "Texto enviado para a TV: $text")
            } else {
                toast(ctx, "A TV está desconectada. Tente novamente quando reconectar.")
            }
        }
    }
    val micPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) {
            // Granted in context: the finger already left the button while the dialog was up, so listen hands-free.
            wantListen = true
            talkRequest++
        } else {
            toast(ctx, "Permita o microfone para falar na TV")
        }
    }

    LaunchedEffect(speechRequest) {
        if (speechRequest == 0) return@LaunchedEffect
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "pt-BR")
            .putExtra(RecognizerIntent.EXTRA_PROMPT, "Fale o comando para a TV")
        runCatching { speechLauncher.launch(intent) }.onFailure {
            toast(ctx, "Reconhecimento de voz do celular indisponível")
        }
    }

    LaunchedEffect(talkRequest) {
        if (talkRequest == 0) return@LaunchedEffect
        starting = true
        val res = try {
            Result.success(client.beginVoice())
        } catch (e: CancellationException) {
            starting = false
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
        starting = false
        if (!wantListen) {
            // Cancelled while the TV was opening its voice session.
            res.getOrNull()?.let { client.endVoice(it) }
            return@LaunchedEffect
        }
        val sid = res.getOrNull()
        if (sid == null) {
            wantListen = false
            toast(ctx, "O assistente da TV não abriu; usando a voz do celular")
            speechRequest++
            return@LaunchedEffect
        }
        if (listening) {
            client.endVoice(sid)
            return@LaunchedEffect
        }
        listening = true
        recorder.start(
            onChunk = { chunk -> client.sendVoiceChunk(sid, chunk) },
            onFinished = {
                client.endVoice(sid)
                scope.launch {
                    listening = false
                    stopping = false
                    wantListen = false
                }
            },
        )
    }

    val stopSession: () -> Unit = {
        if (!stopping) {
            if (listening) {
                // Keep wantListen until onFinished, so a quick second press can't overlap two sessions.
                listening = false
                stopping = true
                recorder.stop() // flushes the last audio chunk, then onFinished closes the TV's voice session
            } else if (wantListen) {
                // Still starting: the effect above ends the session as soon as the TV answers.
                wantListen = false
            }
        }
    }

    val onMicDown: () -> Unit = {
        downOnSession = wantListen || starting
        pressed = true
        if (!enabled) {
            toast(ctx, "Ainda conectando à TV…")
        } else if (!stopping && !wantListen && !starting) {
            val granted = ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
            if (granted) {
                wantListen = true
                talkRequest++
            } else {
                // RECORD_AUDIO asked right here, the first time the person reaches for voice.
                micPermission.launch(Manifest.permission.RECORD_AUDIO)
            }
        }
    }

    val onMicUp: (Long) -> Unit = { heldMs ->
        pressed = false
        if (!stopping) {
            if (downOnSession) {
                // A press while a session is already open always ends it.
                stopSession()
            } else if ((starting || listening || wantListen) && heldMs >= HOLD_TO_TALK_MS) {
                // Push-to-talk: released after holding, so send what was said.
                stopSession()
            }
            // A quick tap starts the session and keeps the microphone open until the next tap.
        }
    }

    val latestDown by rememberUpdatedState(onMicDown)
    val latestUp by rememberUpdatedState(onMicUp)

    val label = when {
        stopping -> "Enviando áudio…"
        starting -> "Abrindo o assistente…"
        listening && pressed -> "Solte para enviar"
        listening -> "Ouvindo… toque para enviar"
        else -> "Segure para falar"
    }
    val bg = when {
        listening -> RLime
        starting || stopping -> RTeal
        else -> RLine
    }

    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(RCard).border(1.dp, RLine, RoundedCornerShape(18.dp)).padding(14.dp)) {
        Text("Voz e assistente", color = RText, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(2.dp))
        Text(
            "Segure o botão, fale e solte para enviar. Um toque rápido deixa o microfone aberto até você tocar de novo. O áudio vai para o Google Assistente da TV.",
            color = RMuted, fontSize = 12.sp, lineHeight = 17.sp,
        )
        Spacer(Modifier.height(8.dp))
        Box(
            Modifier.fillMaxWidth().height(48.dp).clip(RoundedCornerShape(24.dp)).background(bg)
                .pointerInput(Unit) {
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false)
                        val at = SystemClock.uptimeMillis()
                        latestDown()
                        val up = waitForUpOrCancellation()
                        if (up != null) up.consume()
                        latestUp(SystemClock.uptimeMillis() - at)
                    }
                },
            contentAlignment = Alignment.Center,
        ) {
            Text(label, color = if (listening) RBg else RText, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun KeyboardPanel(client: RemoteClient, prompt: RemoteClient.TextPrompt?) {
    val context = LocalContext.current
    var text by remember { mutableStateOf("") }
    fun send() {
        if (text.isBlank()) return
        if (client.sendText(text)) {
            text = ""
        } else {
            toast(context, "A TV está desconectada. O texto foi mantido.")
        }
    }
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(RCard).border(1.dp, RLine, RoundedCornerShape(18.dp)).padding(14.dp)) {
        Text("Teclado", color = RText, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(2.dp))
        val hint = when {
            prompt == null -> "Toque num campo de texto na TV (ex.: a busca) e digite aqui."
            prompt.label.isNotBlank() -> "Campo na TV: ${prompt.label}"
            prompt.value.isNotBlank() -> "Na TV: ${prompt.value}"
            else -> "Campo de texto aberto na TV."
        }
        Text(hint, color = RMuted, fontSize = 12.sp, lineHeight = 17.sp)
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            value = text, onValueChange = { text = it.take(200) }, modifier = Modifier.fillMaxWidth(),
            placeholder = { Text("Digite para a TV…", color = RMuted) }, singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
            keyboardActions = KeyboardActions(onSend = { send() }),
            shape = RoundedCornerShape(14.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = RLime, unfocusedBorderColor = RLine,
                focusedTextColor = RText, unfocusedTextColor = RText, cursorColor = RLime,
            ),
        )
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            KeyButton("Apagar", Modifier.weight(1f).height(44.dp), fontSize = 13) { client.press(Keys.DEL) }
            KeyButton("Espaço", Modifier.weight(1f).height(44.dp), fontSize = 13) { client.press(Keys.SPACE) }
            KeyButton("Enter", Modifier.weight(1f).height(44.dp), fontSize = 13) { client.press(Keys.ENTER) }
            Button(
                onClick = { send() }, enabled = text.isNotBlank(), modifier = Modifier.weight(1.2f).height(44.dp),
                shape = RoundedCornerShape(16.dp), contentPadding = PaddingValues(horizontal = 8.dp),
                colors = ButtonDefaults.buttonColors(containerColor = RLime, contentColor = RBg, disabledContainerColor = RLine, disabledContentColor = RMuted),
            ) { Text("Enviar", fontSize = 14.sp, fontWeight = FontWeight.SemiBold) }
        }
    }
}

private data class TvApp(val label: String, val link: String)

// Deep links (app links) that Android TV apps register for; the TV opens the matching app.
private val TV_APPS = listOf(
    TvApp("YouTube", "https://www.youtube.com/tv"),
    TvApp("Netflix", "https://www.netflix.com/title"),
    TvApp("Prime Video", "https://app.primevideo.com"),
    TvApp("Disney+", "https://www.disneyplus.com"),
    TvApp("Globoplay", "https://globoplay.globo.com"),
    TvApp("Max", "https://play.max.com"),
    TvApp("Spotify", "https://open.spotify.com"),
    TvApp("Apple TV", "https://tv.apple.com"),
)

@Composable
private fun AppsGrid(onLaunch: (String) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        TV_APPS.chunked(4).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { app ->
                    KeyButton(app.label, Modifier.weight(1f).height(46.dp), fontSize = 12) { onLaunch(app.link) }
                }
                repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

// ---- Small building blocks ----

@Composable
private fun SectionTitle(text: String) = Text(text, color = RText, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)

@Composable
private fun InfoText(text: String, color: Color) = Text(text, color = color, fontSize = 14.sp, lineHeight = 20.sp)

@Composable
private fun PrimaryButton(text: String, enabled: Boolean = true, onClick: () -> Unit) = Button(
    onClick, enabled = enabled, modifier = Modifier.fillMaxWidth().height(52.dp), shape = RoundedCornerShape(26.dp),
    colors = ButtonDefaults.buttonColors(containerColor = RLime, contentColor = RBg, disabledContainerColor = RLine, disabledContentColor = RMuted),
) { Text(text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold) }

@Composable
private fun LinkText(text: String, onClick: () -> Unit) =
    Text(text, color = RLime, fontSize = 14.sp, modifier = Modifier.clickable(onClick = onClick).padding(vertical = 8.dp))

@Composable
private fun BusyRow(text: String) = Row(verticalAlignment = Alignment.CenterVertically) {
    CircularProgressIndicator(Modifier.size(18.dp), color = RLime, strokeWidth = 2.dp)
    Spacer(Modifier.width(10.dp))
    Text(text, color = RText, fontSize = 14.sp)
}

@Composable
private fun RoundKey(label: String, size: Dp, fontSize: Int = 20, onClick: () -> Unit) {
    Box(
        Modifier.size(size).clip(CircleShape).background(RLine).border(1.dp, RLine, CircleShape).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = RText, fontSize = fontSize.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center, maxLines = 1)
    }
}

@Composable
private fun KeyButton(label: String, modifier: Modifier = Modifier, accent: Color? = null, fontSize: Int = 14, onClick: () -> Unit) {
    Box(
        modifier.clip(RoundedCornerShape(16.dp)).background(RCard).border(1.dp, accent ?: RLine, RoundedCornerShape(16.dp))
            .clickable(onClick = onClick).padding(horizontal = 6.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label, color = accent ?: RText, fontSize = fontSize.sp, fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center, maxLines = 2, lineHeight = (fontSize + 3).sp,
        )
    }
}

/** Six boxes for the TV's pairing code, like the computer installers. */
@Composable
private fun PairCodeBoxes(code: String, onChange: (String) -> Unit) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    BasicTextField(
        code, onChange, Modifier.focusRequester(focus),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii, capitalization = KeyboardCapitalization.Characters),
        textStyle = TextStyle(color = Color.Transparent),
        decorationBox = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                repeat(6) { i ->
                    val active = i == code.length
                    Box(
                        Modifier.weight(1f).aspectRatio(0.82f).clip(RoundedCornerShape(12.dp)).background(RCard)
                            .border(if (active) 2.dp else 1.dp, if (active) RLime else RLine, RoundedCornerShape(12.dp)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            code.getOrNull(i)?.toString() ?: "", color = RText, fontSize = 26.sp,
                            fontFamily = FontFamily.Monospace, textAlign = TextAlign.Center,
                        )
                    }
                }
            }
        },
    )
}

private fun toast(ctx: Context, message: String) {
    Toast.makeText(ctx, message, Toast.LENGTH_SHORT).show()
}
