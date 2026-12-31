package dev.veil.installer.remote

import dev.veil.installer.Trace
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.ClosedReceiveChannelException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.io.IOException
import java.io.OutputStream
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import javax.net.ssl.SSLHandshakeException
import javax.net.ssl.SSLPeerUnverifiedException
import javax.net.ssl.SSLSocket

/**
 * The control connection to an Android TV (port 6466, the TV's certificate pinned after pairing).
 *
 * Keeps itself connected: the TV drops this socket for ordinary reasons (sleep, Wi-Fi roaming), and the
 * pairing stays valid, so a drop reconnects with a backoff. Only a refused TLS handshake stops it and
 * asks the person to pair again. All messages go through one ordered queue, so rapid D-pad taps and
 * voice chunks reach the TV in the order they were produced.
 *
 * Protocol: Android TV Remote v2 ([RemoteMsg]); reference tronikos/androidtvremote2 (Apache-2.0),
 * behaviour cross-checked against Ayaan48/universal-tv-remote (reference only).
 */
class RemoteClient(
    private val host: String,
    private val cert: RemoteCert,
    private val pinned: X509Certificate,
    deviceName: String,
    appVersion: String,
) {
    sealed interface Conn {
        object Idle : Conn
        object Connecting : Conn
        data class Ready(val volume: Volume?) : Conn

        /** Transient: the TV is off, off the Wi-Fi, or its remote service isn't answering. Retried on its own. */
        data class Offline(val reason: String) : Conn

        /** Terminal: the TV refused this phone's certificate. Pairing again is the only fix. */
        data class Failed(val reason: String) : Conn
    }

    data class Volume(val level: Int, val max: Int, val muted: Boolean)

    /** The text field focused on the TV, as the TV describes it (for hints and for typing into it). */
    data class TextPrompt(val value: String, val label: String)

    /** One open socket and its output stream, kept together so a failed write closes only its own link. */
    private class Link(val socket: SSLSocket, val output: OutputStream)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val outgoing = Channel<ByteArray>(Channel.UNLIMITED)
    private val wake = Channel<Unit>(Channel.CONFLATED)
    private val _state = MutableStateFlow<Conn>(Conn.Idle)
    val state: StateFlow<Conn> = _state.asStateFlow()
    private val _prompt = MutableStateFlow<TextPrompt?>(null)
    val prompt: StateFlow<TextPrompt?> = _prompt.asStateFlow()
    private val _activeVoiceSession = MutableStateFlow<Int?>(null)
    val activeVoiceSession: StateFlow<Int?> = _activeVoiceSession.asStateFlow()

    @Volatile private var link: Link? = null
    private var started = false
    private var stopped = false

    // IME counters the TV expects us to echo (from remote_ime_key_inject / remote_ime_show_request).
    private var imeCounter = 0
    private var fieldCounter = 0
    private var hasImeCounter = false
    private var hasFieldCounter = false
    @Volatile private var voiceBegin: CompletableDeferred<Int>? = null

    private val deviceInfo = RemoteMsg.DeviceInfo(model = deviceName, vendor = "Veil", packageName = PACKAGE, appVersion = appVersion)

    fun start() {
        if (started || stopped) return
        started = true
        scope.launch { writerLoop() }
        scope.launch { pump() }
    }

    fun stop() {
        stopped = true
        voiceBegin?.cancel()
        voiceBegin = null
        scope.cancel()
        outgoing.close()
        wake.close()
        closeSocket()
        _state.value = Conn.Idle
    }

    /** Skips the rest of the reconnect wait now (the person tapped a key or "Tentar agora"). */
    fun retryNow() {
        wake.trySend(Unit)
    }

    // ---- Sending ----

    fun press(key: Int, direction: Int = Directions.SHORT) {
        if (_state.value !is Conn.Ready) retryNow()
        outgoing.trySend(RemoteMsg.key(key, direction))
    }

    fun launchApp(link: String) {
        if (_state.value !is Conn.Ready) retryNow()
        outgoing.trySend(RemoteMsg.appLink(link))
    }

    /** Enqueues a replacement for the TV's focused field. False lets the caller keep the draft. */
    fun sendText(text: String): Boolean {
        if (text.isBlank()) return false
        if (_state.value !is Conn.Ready) {
            retryNow()
            return false
        }
        return outgoing.trySend(RemoteMsg.imeBatchEdit(imeCounter, fieldCounter, text)).isSuccess
    }

    /**
     * Opens a voice session: presses SEARCH, waits for the TV's remote_voice_begin with a session id,
     * echoes it back so the TV starts listening, and returns the id for [sendVoiceChunk] / [endVoice].
     */
    suspend fun beginVoice(timeoutMs: Long = 2_500): Int {
        if (link == null || _state.value !is Conn.Ready) throw IOException("Sem conexão com a TV")
        val pending = CompletableDeferred<Int>()
        voiceBegin?.cancel()
        voiceBegin = pending
        try {
            if (!outgoing.trySend(RemoteMsg.key(Keys.SEARCH)).isSuccess) throw IOException("A conexão com a TV caiu")
            val sid = withTimeoutOrNull(timeoutMs) { pending.await() }
                ?: throw IOException("A TV não abriu a sessão de voz")
            _activeVoiceSession.value = sid
            if (!outgoing.trySend(RemoteMsg.voiceBegin(sid)).isSuccess) {
                _activeVoiceSession.compareAndSet(sid, null)
                throw IOException("A conexão com a TV caiu")
            }
            return sid
        } finally {
            if (voiceBegin === pending) voiceBegin = null
        }
    }

    /**
     * Streams one chunk of PCM 16-bit / 8 kHz / mono. Like tronikos/androidtvremote2's
     * send_voice_chunk: split into at most 20 KB pieces first, then zero-pad every piece (including
     * the last) up to the 8 KB minimum the TV accepts.
     */
    fun sendVoiceChunk(sessionId: Int, chunk: ByteArray) {
        if (chunk.isEmpty() || _activeVoiceSession.value != sessionId) return
        var offset = 0
        while (offset < chunk.size) {
            val end = minOf(offset + RemoteMsg.MAX_VOICE_CHUNK, chunk.size)
            var piece = chunk.copyOfRange(offset, end)
            if (piece.size < RemoteMsg.MIN_VOICE_CHUNK) piece += ByteArray(RemoteMsg.MIN_VOICE_CHUNK - piece.size)
            outgoing.trySend(RemoteMsg.voicePayload(sessionId, piece))
            offset = end
        }
    }

    fun endVoice(sessionId: Int) {
        if (_activeVoiceSession.compareAndSet(sessionId, null)) outgoing.trySend(RemoteMsg.voiceEnd(sessionId))
    }

    // ---- Socket loops ----

    private suspend fun writerLoop() {
        for (message in outgoing) {
            val l = link ?: continue
            try {
                Framing.writeDelimited(l.output, message)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // This socket died: closing it wakes the reader, and the pump reconnects.
                runCatching { l.socket.close() }
            }
        }
    }

    private suspend fun pump() {
        var attempt = 0
        while (scope.isActive && !stopped) {
            if (_state.value !is Conn.Offline) _state.value = Conn.Connecting
            val s = try {
                Tls.connect(host, CONTROL_PORT, cert, pinned, connectTimeoutMs = 6_000, readTimeoutMs = READ_TIMEOUT_MS)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (isRejection(e)) {
                    Trace.error("remote: a TV recusou o certificado deste celular", e)
                    _state.value = Conn.Failed("A TV recusou este celular. O pareamento expirou ou a TV foi redefinida — toque em Reparear.")
                    return
                }
                val reason = offlineReason(e)
                if (_state.value !is Conn.Offline) Trace.add("remote: $host indisponível (${e.javaClass.simpleName}: ${e.message ?: "sem detalhe"})")
                _state.value = Conn.Offline(reason)
                null
            }
            if (s != null) {
                try {
                    link = Link(s, s.outputStream)
                    imeCounter = 0
                    fieldCounter = 0
                    hasImeCounter = false
                    hasFieldCounter = false
                    _prompt.value = null
                    readLoop(s)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    // Dropped (or the TV went quiet): reconnect below.
                } finally {
                    if (_state.value is Conn.Ready) attempt = 0
                    closeSocket()
                    if (!stopped && _state.value is Conn.Ready) _state.value = Conn.Connecting
                }
            }
            if (stopped || !scope.isActive || _state.value is Conn.Failed) break
            val wait = backoff(attempt++)
            // Sleeps, but a key press ("Tentar agora") cuts the wait short.
            withTimeoutOrNull(wait) {
                try {
                    wake.receive()
                } catch (e: ClosedReceiveChannelException) {
                    // Stopped: the loop above ends on the next check.
                }
            }
        }
    }

    private suspend fun readLoop(s: SSLSocket) {
        val input = s.inputStream
        while (true) {
            val bytes = try {
                Framing.readDelimited(input) ?: return
            } catch (e: SocketTimeoutException) {
                return // Nothing from the TV in 30 s (it pings every ~5 s): treat the link as dead.
            }
            val events = try {
                RemoteMsg.parse(bytes)
            } catch (e: IOException) {
                continue // A message we couldn't read; keep the connection.
            }
            for (event in events) handle(event)
        }
    }

    private fun handle(event: RemoteMsg.Incoming) {
        when (event) {
            is RemoteMsg.Incoming.Configure -> outgoing.trySend(RemoteMsg.configure(RemoteMsg.FEATURES, deviceInfo))
            is RemoteMsg.Incoming.SetActive -> {
                outgoing.trySend(RemoteMsg.setActive(RemoteMsg.FEATURES))
                _state.value = Conn.Ready((_state.value as? Conn.Ready)?.volume)
            }
            is RemoteMsg.Incoming.Ping -> outgoing.trySend(RemoteMsg.pingResponse(event.val1))
            is RemoteMsg.Incoming.Volume -> {
                _state.value = Conn.Ready(Volume(event.level, event.max, event.muted))
            }
            is RemoteMsg.Incoming.Error -> {
                if (event.value) Trace.add("remote: a TV avisou um erro (remote_error)")
            }
            is RemoteMsg.Incoming.ImeKeyInject -> {
                if (event.imeCounter != 0) {
                    imeCounter = event.imeCounter
                    hasImeCounter = true
                }
                if (event.fieldCounter != 0) {
                    fieldCounter = event.fieldCounter
                    hasFieldCounter = true
                }
                _prompt.value = TextPrompt(event.text, event.label)
            }
            is RemoteMsg.Incoming.ImeBatchEdit -> {
                if (!hasImeCounter) imeCounter = event.imeCounter
                if (!hasFieldCounter) fieldCounter = event.fieldCounter
            }
            is RemoteMsg.Incoming.ImeShow -> {
                fieldCounter = event.counterField
                hasFieldCounter = true
                _prompt.value = TextPrompt(event.text, event.label)
            }
            is RemoteMsg.Incoming.VoiceBegin -> {
                voiceBegin?.complete(event.sessionId)
            }
            is RemoteMsg.Incoming.VoiceEnd -> _activeVoiceSession.compareAndSet(event.sessionId, null)
            is RemoteMsg.Incoming.Start -> Unit
        }
    }

    private fun closeSocket() {
        _activeVoiceSession.value = null
        val l = link
        link = null
        runCatching { l?.socket?.close() }
    }

    private fun isRejection(e: Throwable): Boolean {
        var t: Throwable? = e
        var depth = 0
        while (t != null && depth < 8) {
            if (t is CertificateException || t is SSLHandshakeException || t is SSLPeerUnverifiedException) return true
            t = t.cause
            depth++
        }
        return false
    }

    /** Turns a connection failure into something the person can act on. */
    private fun offlineReason(e: Throwable): String {
        var t: Throwable? = e
        var depth = 0
        while (t != null && depth < 8) {
            when (t) {
                is ConnectException -> return "O controle remoto não respondeu em $host. Confira se o \"Android TV Remote Service\" está ativo na TV (Configurações > Apps > Ver todos os apps)."
                is SocketTimeoutException -> return "A TV não respondeu. Confira se está ligada e na mesma Wi‑Fi."
                is NoRouteToHostException, is UnknownHostException -> return "Não achei a TV em $host. Confira se ela está ligada e na mesma Wi‑Fi."
            }
            t = t.cause
            depth++
        }
        return "Sem conexão com a TV. Tentando de novo…"
    }

    /** 1 s, 2 s, 4 s, then every 8 s: quick after a blip, still snappy when the TV wakes up. */
    private fun backoff(attempt: Int): Long = if (attempt >= 3) 8_000L else 1_000L shl attempt

    companion object {
        const val CONTROL_PORT = 6466
        const val PACKAGE = "dev.veil.installer"
        private const val READ_TIMEOUT_MS = 30_000
    }
}
