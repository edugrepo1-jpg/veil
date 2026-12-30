package dev.veil.launcher.voice

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.lifecycleScope
import androidx.tv.material3.Icon
import androidx.tv.material3.Text
import dev.veil.launcher.LauncherState
import dev.veil.launcher.UniTVSync
import dev.veil.launcher.ui.VeilIcons
import dev.veil.launcher.ui.buildLiveCatalog
import dev.veil.launcher.ui.keyOf
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

class VeilVoiceActivity : ComponentActivity() {
    private var recognizer: SpeechRecognizer? = null
    private var listening by mutableStateOf(false)
    private var level by mutableFloatStateOf(0f)
    private var caption by mutableStateOf("Preparando o microfone…")
    private var spoken by mutableStateOf("")
    private var closeJob: Job? = null
    private var sawLevel = false
    private var handledPhoneResult = false
    private val permission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) startListening() else message("Permita o acesso ao microfone para usar a voz.")
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, window.decorView).hide(WindowInsetsCompat.Type.systemBars())
        val phoneSession = intent.getStringExtra(PhoneVoiceSession.EXTRA_SESSION)
        if (phoneSession != null) {
            showPhoneSession(phoneSession)
        } else {
            setContent { VoiceOverlay(caption, spoken, listening, level) }
            closeJob = lifecycleScope.launch { delay(12_000); finish() }
            if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) startListening()
            else permission.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    override fun onStop() {
        intent.getStringExtra(PhoneVoiceSession.EXTRA_SESSION)?.let(PhoneVoiceSession::close)
        closeJob?.cancel()
        recognizer?.destroy()
        recognizer = null
        super.onStop()
    }

    private fun showPhoneSession(id: String) {
        setContent {
            val current by PhoneVoiceSession.state.collectAsState()
            val sample = current?.takeIf { it.id == id }
            VoiceOverlay(sample?.caption ?: "Voz do Veil", sample?.text.orEmpty(), sample?.listening == true, sample?.level ?: 0f)
        }
        lifecycleScope.launch {
            PhoneVoiceSession.state.collect { current ->
                if (current == null || current.id != id) {
                    finish()
                } else if (current.done && !handledPhoneResult) {
                    handledPhoneResult = true
                    val text = current.text
                    val opened = text.isNotBlank() && executeVoiceCommand(text)
                    message(when {
                        opened -> "Abrindo…"
                        text.isBlank() -> current.caption
                        else -> "Não encontrei esse app, canal ou título."
                    }, if (opened) 550 else 1800)
                    PhoneVoiceSession.caption(id, caption)
                }
            }
        }
        closeJob = lifecycleScope.launch { delay(16_000); finish() }
    }

    private fun startListening() {
        val component = speechProvider(this)
        if (component == null) {
            message("O reconhecimento de voz está indisponível na TV.")
            return
        }
        runCatching {
            val current = SpeechRecognizer.createSpeechRecognizer(this, component)
            recognizer = current
            current.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {
                    caption = "Ouvindo…"
                    listening = true
                    Log.i("VeilVoice", "speech recognizer ready")
                }
                override fun onBeginningOfSpeech() { listening = true }
                override fun onRmsChanged(rmsdB: Float) {
                    if (!listening || !rmsdB.isFinite()) return
                    if (!sawLevel) {
                        sawLevel = true
                        Log.i("VeilVoice", "received a microphone level")
                    }
                    level = ((rmsdB + 1f) / 11f).coerceIn(0f, 1f)
                }
                override fun onEndOfSpeech() {
                    caption = "Entendendo…"
                    listening = false
                    level = 0f
                }
                override fun onPartialResults(partialResults: Bundle?) { spoken = transcript(partialResults) }
                override fun onResults(results: Bundle?) {
                    spoken = transcript(results)
                    if (spoken.isBlank()) message("Nenhuma fala reconhecida.")
                    else if (executeVoiceCommand(spoken)) message("Abrindo…", 700)
                    else message("Diga o nome exato de um app, canal ou título do histórico.")
                }
                override fun onError(error: Int) {
                    Log.i("VeilVoice", "speech recognizer finished with code $error")
                    message(when (error) {
                        SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "Nenhuma fala reconhecida."
                        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "O microfone precisa de permissão."
                        SpeechRecognizer.ERROR_AUDIO -> "A TV não conseguiu acessar o microfone."
                        else -> "O reconhecimento de voz está indisponível agora."
                    })
                }
                override fun onBufferReceived(buffer: ByteArray?) = Unit
                override fun onEvent(eventType: Int, params: Bundle?) = Unit
            })
            current.startListening(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, "pt-BR")
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
                putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, packageName)
            })
        }.onFailure {
            Log.w("VeilVoice", "couldn't start recognition", it)
            message("O reconhecimento de voz está indisponível agora.")
        }
    }

    private fun transcript(results: Bundle?): String =
        results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty().take(160)

    private fun message(text: String, timeout: Long = 3000) {
        caption = text
        listening = false
        level = 0f
        closeJob?.cancel()
        closeJob = lifecycleScope.launch { delay(timeout); finish() }
    }

    private fun executeVoiceCommand(text: String): Boolean {
        val state = LauncherState.active ?: return false
        val command = keyOf(text)
            .replaceFirst(Regex("^(abre|abra|abrir|assista|assistir|sintonize|sintonizar|coloque) "), "")
            .replaceFirst(Regex("^(o|a|os|as) "), "")
        if (command.isBlank()) return false
        if (command == "configuracoes" || command == "ajustes") {
            state.openSettings()
            return true
        }
        state.apps.firstOrNull { keyOf(it.label) == command }?.let { return state.launch(it) }
        val label = command.removePrefix("canal ")
        val channel = buildLiveCatalog(UniTVSync.liveChannels).firstOrNull { it.id == label }
        if (channel != null && !UniTVSync.requestInProgress) return UniTVSync.openChannel(channel.openAs)
        val item = state.items.firstOrNull { it.category != "Canal" && keyOf(it.title) == command } ?: return false
        // The overlay leaves before a title resolves into its underlying app.
        finish()
        state.open(item)
        return true
    }
}

@Composable
private fun VoiceOverlay(caption: String, spoken: String, listening: Boolean, level: Float) {
    Box(Modifier.fillMaxSize()) {
        Box(
            Modifier.fillMaxWidth().height(110.dp).background(
                Brush.verticalGradient(listOf(Color(0xF5222134), Color(0xE71B1A28), Color(0xA61B1721))),
            ),
        ) {
            Row(
                Modifier.padding(start = 48.dp, end = 48.dp, top = 25.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Box(
                    Modifier.size(37.dp).background(Color(0x3D947BD7), CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(VeilIcons.Sparkle, contentDescription = "Voz do Veil", tint = Color(0xFFD9C4FF),
                        modifier = Modifier.size(22.dp))
                }
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(caption, fontSize = 21.sp, fontWeight = FontWeight.Bold, color = Color.White)
                    if (listening || spoken.isNotBlank()) Text(
                        spoken.ifBlank { "Diga o nome de um app, canal ou título" },
                        fontSize = 13.sp, color = Color(0xFFD3CDDD), maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        VoiceWave(level, listening, Modifier.fillMaxWidth().padding(top = 86.dp).height(47.dp))
    }
}

@Composable
private fun VoiceWave(level: Float, listening: Boolean, modifier: Modifier) {
    val motion = rememberInfiniteTransition(label = "voz")
    val phase = motion.animateFloat(
        0f, (2 * PI).toFloat(), infiniteRepeatable(tween(2150, easing = LinearEasing)), label = "onda",
    )
    val strength = animateFloatAsState(if (listening) level else 0f, tween(120), label = "intensidade")
    Canvas(modifier) {
        val colors = listOf(Color.Transparent, Color(0xFF66DBCA), Color(0xFFB98CFF), Color(0xFFF8B17A), Color.Transparent)
        val brush = Brush.horizontalGradient(colors)
        val center = size.height / 2
        val energy = if (listening) 0.09f + strength.value * 0.82f else 0.06f
        for (band in 0..2) {
            val path = Path()
            for (step in 0..72) {
                val u = step / 72f
                val envelope = exp(-26f * (u - 0.5f) * (u - 0.5f))
                val y = center + sin(u * 20 + phase.value + band * 0.56f) * center * energy * envelope * (1f - band * 0.21f)
                if (step == 0) path.moveTo(0f, y) else path.lineTo(size.width * u, y)
            }
            drawPath(path, brush, alpha = 0.17f, style = Stroke(width = (8 - band * 2).dp.toPx()))
            drawPath(path, brush, alpha = 0.9f - band * 0.19f, style = Stroke(width = 1.6.dp.toPx()))
        }
    }
}
