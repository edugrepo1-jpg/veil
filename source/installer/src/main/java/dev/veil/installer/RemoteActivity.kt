package dev.veil.installer

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.net.Uri
import android.view.KeyEvent
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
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
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.veil.installer.remote.Keys
import dev.veil.installer.remote.PairingClient
import dev.veil.installer.remote.PairingSecret
import dev.veil.installer.remote.RemoteCert
import dev.veil.installer.remote.RemoteClient
import dev.veil.installer.remote.RemoteStore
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
import java.net.HttpURLConnection
import java.net.URL
import org.json.JSONObject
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

private enum class RemotePage(val label: String) {
    CONTROL("Controle"),
    NUMBERS("Números"),
    KEYBOARD("Teclado"),
    APPS("Apps"),
}

@Composable
private fun ControlScreen(client: RemoteClient, host: String, tvName: String, onRepair: () -> Unit, onForget: () -> Unit) {
    val conn by client.state.collectAsState()
    val prompt by client.prompt.collectAsState()
    var page by rememberSaveable { mutableStateOf(RemotePage.CONTROL) }
    var showDevices by remember { mutableStateOf(false) }
    val pageStates = rememberSaveableStateHolder()
    val ready = conn as? RemoteClient.Conn.Ready
    val status = when (conn) {
        is RemoteClient.Conn.Ready -> "Conectada"
        is RemoteClient.Conn.Connecting -> "Conectando…"
        is RemoteClient.Conn.Offline -> "Reconectando…"
        is RemoteClient.Conn.Failed -> "Conexão recusada"
        RemoteClient.Conn.Idle -> "Aguardando conexão"
    }
    val dot = when (conn) {
        is RemoteClient.Conn.Ready -> RTeal
        is RemoteClient.Conn.Failed -> RRed
        else -> RAmber
    }
    BackHandler(enabled = page != RemotePage.CONTROL) { page = RemotePage.CONTROL }

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var installedApps by remember(host) { mutableStateOf<List<TvApp>?>(null) }
    LaunchedEffect(page, host) {
        if (page == RemotePage.APPS) {
            val response = requestCompanion(context, host, "/api/apps")
            val apps = response?.optJSONArray("apps")
            installedApps = apps?.let {
                (0 until it.length()).mapNotNull { index ->
                    val app = it.optJSONObject(index) ?: return@mapNotNull null
                    val label = app.optString("label").takeIf(String::isNotBlank) ?: return@mapNotNull null
                    val pkg = app.optString("pkg").takeIf(String::isNotBlank) ?: return@mapNotNull null
                    TvApp(label, pkg)
                }
            }
        }
    }

    Column(
        Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(Modifier.widthIn(max = 504.dp).fillMaxWidth()) {
            Row(
                Modifier.fillMaxWidth().heightIn(min = 56.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text("Controle", color = RText, fontSize = 22.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Box(Modifier.size(7.dp).background(dot, CircleShape))
                        Text("${tvName.ifBlank { host }} · $status", color = RMuted, fontSize = 12.sp)
                    }
                }
                Box {
                    KeyButton("TVs", Modifier.heightIn(min = 48.dp).widthIn(min = 65.dp), fontSize = 13) {
                        showDevices = true
                    }
                    DropdownMenu(expanded = showDevices, onDismissRequest = { showDevices = false }) {
                        DropdownMenuItem(text = { Text("Reparear esta TV") }, onClick = {
                            showDevices = false
                            onRepair()
                        })
                        DropdownMenuItem(text = { Text("Trocar TV") }, onClick = {
                            showDevices = false
                            onForget()
                        })
                    }
                }
            }
        }

        pageStates.SaveableStateProvider(page.name) {
            Column(
                Modifier.widthIn(max = 504.dp).fillMaxWidth().weight(1f)
                    .verticalScroll(rememberScrollState()).padding(vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                (conn as? RemoteClient.Conn.Failed)?.let {
                    ConnectionNotice(it.reason, "Reparear", RRed, onRepair)
                }
                (conn as? RemoteClient.Conn.Offline)?.let {
                    ConnectionNotice(it.reason, "Tentar agora", RAmber) { client.retryNow() }
                }
                when (page) {
                    RemotePage.CONTROL -> MainRemote(client, ready) { page = RemotePage.KEYBOARD }
                    RemotePage.NUMBERS -> NumberKeys(client)
                    RemotePage.KEYBOARD -> KeyboardPanel(client, prompt)
                    RemotePage.APPS -> {
                        val apps = installedApps
                        if (apps?.isEmpty() == true) Text("Nenhum app disponível na TV.", color = RMuted)
                        AppsGrid(apps ?: TV_APPS) { target ->
                            if (apps == null) client.launchApp(target)
                            else scope.launch {
                                val result = requestCompanion(context, host, "/api/apps", JSONObject().put("pkg", target))
                                if (result?.optBoolean("ok") != true) {
                                    toast(context, result?.optString("error")?.takeIf(String::isNotBlank)
                                        ?: "A TV não conseguiu abrir este app.")
                                }
                            }
                        }
                        Text(
                            "Protocolo Android TV Remote v2 · tronikos/androidtvremote2 (Apache-2.0) e Ayaan48/universal-tv-remote.",
                            color = RMuted, fontSize = 11.sp, lineHeight = 16.sp,
                        )
                    }
                }
            }
        }
            Row(
                Modifier.widthIn(max = 504.dp).fillMaxWidth().selectableGroup()
                    .background(RCard, RoundedCornerShape(22.dp))
                    .border(1.dp, RLine, RoundedCornerShape(22.dp)),
            ) {
                RemotePage.entries.forEach { item ->
                    val selected = item == page
                    val shape = RoundedCornerShape(22.dp)
                    Box(
                        Modifier.weight(1f).heightIn(min = 48.dp).clip(shape)
                            .background(if (selected) RLime.copy(alpha = 0.14f) else Color.Transparent)
                            .selectable(selected, role = Role.Tab) { page = item },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            item.label, color = if (selected) RLime else RMuted,
                            fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1,
                        )
                    }
                }
            }
    }
}

@Composable
private fun ConnectionNotice(description: String, action: String, tint: Color, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().background(RCard, RoundedCornerShape(16.dp))
            .border(1.dp, tint.copy(alpha = 0.55f), RoundedCornerShape(16.dp)).padding(8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(description, Modifier.weight(1f).padding(start = 4.dp), color = RText, fontSize = 13.sp)
        KeyButton(action, Modifier.heightIn(min = 48.dp), accent = tint, fontSize = 12, onClick = onClick)
    }
}

@Composable
private fun MainRemote(client: RemoteClient, ready: RemoteClient.Conn.Ready?, onKeyboard: () -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        IconKey("Energia", RemoteGlyph.POWER, Modifier.weight(1f), RRed) { client.press(Keys.POWER) }
        IconKey("Início", RemoteGlyph.HOME, Modifier.weight(1f)) { client.press(Keys.HOME) }
    }

    Box(
        Modifier.fillMaxWidth().background(RCard, RoundedCornerShape(28.dp))
            .border(1.dp, RLine, RoundedCornerShape(28.dp)).padding(vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        DPad(Modifier.widthIn(max = 224.dp).fillMaxWidth(0.76f)) { client.press(it) }
    }

    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        IconKey("Voltar", RemoteGlyph.BACK, Modifier.weight(1f)) { client.press(Keys.BACK) }
        KeyButton("Info", Modifier.weight(1f).heightIn(min = 48.dp), fontSize = 12) { client.press(Keys.INFO) }
        KeyButton("Teclado", Modifier.weight(1f).heightIn(min = 48.dp), fontSize = 12, onClick = onKeyboard)
    }

    val volume = ready?.volume
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RemoteRocker("Volume", Keys.VOLUME_UP, Keys.VOLUME_DOWN) { client.press(it) }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            KeyButton("Menu", Modifier.fillMaxWidth().heightIn(min = 48.dp), fontSize = 12) { client.press(Keys.MENU) }
            val volumeLabel = when {
                volume?.muted == true -> "Com som"
                volume != null && volume.max > 0 -> "Mudo · ${volume.level}/${volume.max}"
                else -> "Mudo"
            }
            KeyButton(
                volumeLabel, Modifier.fillMaxWidth().heightIn(min = 48.dp),
                accent = if (volume?.muted == true) RLime else null, fontSize = 12,
            ) { client.press(Keys.VOLUME_MUTE) }
        }
        RemoteRocker("Canal", Keys.CHANNEL_UP, Keys.CHANNEL_DOWN) { client.press(it) }
    }
    NativeVoiceButton(client, enabled = ready != null)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        IconKey("Retroceder", RemoteGlyph.REWIND, Modifier.weight(1f)) { client.press(Keys.MEDIA_REWIND) }
        IconKey("Reproduzir ou pausar", RemoteGlyph.PLAY_PAUSE, Modifier.weight(1f), RLime) {
            client.press(Keys.MEDIA_PLAY_PAUSE)
        }
        IconKey("Avançar", RemoteGlyph.FORWARD, Modifier.weight(1f)) { client.press(Keys.MEDIA_FAST_FORWARD) }
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        KeyButton("Buscar", Modifier.weight(1f).heightIn(min = 48.dp), fontSize = 12) { client.press(Keys.SEARCH) }
        KeyButton("Ajustes", Modifier.weight(1f).heightIn(min = 48.dp), fontSize = 12) { client.press(Keys.SETTINGS) }
    }
}

private enum class RemoteGlyph {
    POWER, HOME, BACK, REWIND, PLAY_PAUSE, FORWARD,
}

@Composable
private fun IconKey(
    label: String, glyph: RemoteGlyph, modifier: Modifier, accent: Color? = null, onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(16.dp)
    Box(
        modifier.heightIn(min = 48.dp).clip(shape).background(RCard).border(1.dp, RLine, shape)
            .clickable(role = Role.Button, onClick = onClick).semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        RemoteIcon(glyph, accent ?: RText)
    }
}

@Composable
private fun RemoteIcon(glyph: RemoteGlyph, tint: Color) {
    Canvas(Modifier.size(24.dp)) {
        val u = size.width / 24
        val line = Stroke(1.8f * u, cap = StrokeCap.Round, join = StrokeJoin.Round)
        fun trace(vararg dots: Pair<Int, Int>) {
            val path = Path()
            dots.forEachIndexed { index, (x, y) ->
                if (index == 0) path.moveTo(x * u, y * u) else path.lineTo(x * u, y * u)
            }
            drawPath(path, tint, style = line)
        }
        when (glyph) {
            RemoteGlyph.POWER -> {
                drawArc(tint, -54f, 288f, false, topLeft = Offset(4f * u, 4f * u),
                    size = Size(16f * u, 16f * u), style = line)
                trace(12 to 3, 12 to 11)
            }
            RemoteGlyph.HOME -> trace(3 to 11, 12 to 4, 21 to 11, 19 to 11, 19 to 20,
                14 to 20, 14 to 14, 10 to 14, 10 to 20, 5 to 20, 5 to 11, 3 to 11)
            RemoteGlyph.BACK -> {
                trace(9 to 5, 4 to 10, 9 to 15)
                trace(4 to 10, 14 to 10, 18 to 12, 19 to 15, 17 to 19, 12 to 20)
            }
            RemoteGlyph.REWIND -> {
                trace(11 to 6, 4 to 12, 11 to 18, 11 to 6)
                trace(20 to 6, 13 to 12, 20 to 18, 20 to 6)
            }
            RemoteGlyph.PLAY_PAUSE -> {
                trace(4 to 6, 12 to 12, 4 to 18, 4 to 6)
                trace(16 to 6, 16 to 18)
                trace(20 to 6, 20 to 18)
            }
            RemoteGlyph.FORWARD -> {
                trace(4 to 6, 11 to 12, 4 to 18, 4 to 6)
                trace(13 to 6, 20 to 12, 13 to 18, 13 to 6)
            }
        }
    }
}

@Composable
private fun RemoteRocker(label: String, increase: Int, decrease: Int, onKey: (Int) -> Unit) {
    val shape = RoundedCornerShape(22.dp)
    Column(
        Modifier.width(56.dp).background(RCard, shape).border(1.dp, RLine, shape),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        RepeatingKey("+", "$label mais", increase, onKey)
        Text(label, color = RMuted, fontSize = 10.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
        RepeatingKey("−", "$label menos", decrease, onKey)
    }
}

@Composable
private fun RepeatingKey(text: String, description: String, key: Int, onKey: (Int) -> Unit) {
    var pressed by remember { mutableStateOf(false) }
    Box(
        Modifier.fillMaxWidth().height(50.dp).clip(RoundedCornerShape(20.dp))
            .background(if (pressed) RLime.copy(alpha = 0.18f) else Color.Transparent)
            .semantics {
                contentDescription = description
                role = Role.Button
                onClick { onKey(key); true }
            }.keyRepeat(key, onKey) { pressed = it },
        contentAlignment = Alignment.Center,
    ) {
        Text(text, color = RText, fontSize = 23.sp, fontWeight = FontWeight.Medium, modifier = Modifier.clearAndSetSemantics {})
    }
}

@Composable
private fun NumberKeys(client: RemoteClient) {
    for (row in listOf(listOf(1, 2, 3), listOf(4, 5, 6), listOf(7, 8, 9))) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            row.forEach { number ->
                KeyButton(number.toString(), Modifier.weight(1f).heightIn(min = 56.dp), fontSize = 20) {
                    client.press(KeyEvent.KEYCODE_0 + number)
                }
            }
        }
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        KeyButton("Apagar", Modifier.weight(1f).heightIn(min = 56.dp), fontSize = 13) { client.press(Keys.DEL) }
        KeyButton("0", Modifier.weight(1f).heightIn(min = 56.dp), fontSize = 20) { client.press(KeyEvent.KEYCODE_0) }
        KeyButton("Enter", Modifier.weight(1f).heightIn(min = 56.dp), fontSize = 13) { client.press(Keys.ENTER) }
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        KeyButton("Buscar", Modifier.weight(1f).heightIn(min = 48.dp), fontSize = 13) { client.press(Keys.SEARCH) }
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        KeyButton("Anterior", Modifier.weight(1f).heightIn(min = 48.dp), fontSize = 13) { client.press(Keys.MEDIA_PREVIOUS) }
        KeyButton("Parar", Modifier.weight(1f).heightIn(min = 48.dp), fontSize = 13) { client.press(Keys.MEDIA_STOP) }
        KeyButton("Próximo", Modifier.weight(1f).heightIn(min = 48.dp), fontSize = 13) { client.press(Keys.MEDIA_NEXT) }
    }
}

/**
 * Like a real remote's D-pad: sends [key] on touch and keeps repeating it while the finger stays
 * down (first repeat after ~0.4 s, then every ~0.13 s). A quick tap sends it exactly once.
 */
@Composable
private fun Modifier.keyRepeat(key: Int, onKey: (Int) -> Unit, onPressed: (Boolean) -> Unit): Modifier {
    val latestOnKey by rememberUpdatedState(onKey)
    val latestOnPressed by rememberUpdatedState(onPressed)
    return pointerInput(key) {
        coroutineScope {
            awaitEachGesture {
                awaitFirstDown(requireUnconsumed = false)
                latestOnPressed(true)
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
                    latestOnPressed(false)
                }
            }
        }
    }
}

@Composable
private fun DPad(modifier: Modifier = Modifier, onKey: (Int) -> Unit) {
    Box(modifier.aspectRatio(1f)) {
        DirectionKey("Cima", Keys.DPAD_UP, 0f, Modifier.align(Alignment.TopCenter), onKey)
        DirectionKey("Baixo", Keys.DPAD_DOWN, 180f, Modifier.align(Alignment.BottomCenter), onKey)
        DirectionKey("Esquerda", Keys.DPAD_LEFT, 270f, Modifier.align(Alignment.CenterStart), onKey)
        DirectionKey("Direita", Keys.DPAD_RIGHT, 90f, Modifier.align(Alignment.CenterEnd), onKey)
        Box(
            Modifier.align(Alignment.Center).fillMaxSize(0.32f).clip(CircleShape)
                .background(RLime).clickable(role = Role.Button) { onKey(Keys.DPAD_CENTER) },
            contentAlignment = Alignment.Center,
        ) {
            Text("OK", color = RBg, fontSize = 19.sp, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun BoxScope.DirectionKey(label: String, key: Int, degrees: Float, modifier: Modifier, onKey: (Int) -> Unit) {
    var pressed by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(21.dp)
    Box(
        modifier.fillMaxSize(0.29f).clip(shape)
            .background(if (pressed) RLime.copy(alpha = 0.19f) else RCard).border(1.dp, RLine, shape)
            .semantics {
                contentDescription = label
                role = Role.Button
                onClick { onKey(key); true }
            }.keyRepeat(key, onKey) { pressed = it },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size(20.dp)) {
            rotate(degrees, center) {
                val chevron = Path().apply {
                    moveTo(size.width * 0.18f, size.height * 0.62f)
                    lineTo(size.width * 0.5f, size.height * 0.30f)
                    lineTo(size.width * 0.82f, size.height * 0.62f)
                }
                drawPath(chevron, RText, style = Stroke(2.3.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
        }
    }
}

@Composable
private fun KeyboardPanel(client: RemoteClient, prompt: RemoteClient.TextPrompt?) {
    val context = LocalContext.current
    var text by rememberSaveable { mutableStateOf("") }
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
            KeyButton("Apagar", Modifier.weight(1f).heightIn(min = 48.dp), fontSize = 13) { client.press(Keys.DEL) }
            KeyButton("Espaço", Modifier.weight(1f).heightIn(min = 48.dp), fontSize = 13) { client.press(Keys.SPACE) }
            KeyButton("Enter", Modifier.weight(1f).heightIn(min = 48.dp), fontSize = 13) { client.press(Keys.ENTER) }
            Button(
                onClick = { send() }, enabled = text.isNotBlank(), modifier = Modifier.weight(1.2f).heightIn(min = 48.dp),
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
private fun AppsGrid(apps: List<TvApp>, onLaunch: (String) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        apps.chunked(2).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { app ->
                    KeyButton(app.label, Modifier.weight(1f).heightIn(min = 56.dp), fontSize = 14) { onLaunch(app.link) }
                }
                if (row.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

private suspend fun requestCompanion(context: Context, host: String, path: String, body: JSONObject? = null): JSONObject? {
    val address = CompanionActivity.url(context) ?: return null
    val token = CompanionActivity.token(context) ?: return null
    if (!host.equals(Uri.parse(address).host, ignoreCase = true)) return null
    return withContext(Dispatchers.IO) {
        try {
            val connection = URL(address.trimEnd('/') + path).openConnection() as HttpURLConnection
            try {
                connection.instanceFollowRedirects = false
                connection.connectTimeout = 2_000
                connection.readTimeout = 3_000
                connection.setRequestProperty("Authorization", "Bearer $token")
                if (body != null) {
                    connection.requestMethod = "POST"
                    connection.doOutput = true
                    connection.setRequestProperty("Content-Type", "application/json")
                    connection.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
                }
                if (connection.responseCode != HttpURLConnection.HTTP_OK) null
                else JSONObject(connection.inputStream.bufferedReader().use { it.readText() })
            } finally {
                connection.disconnect()
            }
        } catch (_: java.io.IOException) {
            null
        } catch (_: org.json.JSONException) {
            null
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
