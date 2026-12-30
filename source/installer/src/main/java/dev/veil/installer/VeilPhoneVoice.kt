package dev.veil.installer

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.SystemClock
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import dev.veil.installer.remote.VoiceRecorder
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

@Composable
internal fun VeilPhoneVoiceButton() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val microphone = remember { VoiceRecorder() }
    var meterOnly by remember { mutableStateOf(false) }
    var micTimeout by remember { mutableStateOf<Job?>(null) }
    var recognizer by remember { mutableStateOf<SpeechRecognizer?>(null) }
    var starting by remember { mutableStateOf(false) }
    var listening by remember { mutableStateOf(false) }
    var session by remember { mutableStateOf<String?>(null) }
    var levelJob by remember { mutableStateOf<Job?>(null) }

    fun release() {
        levelJob?.cancel()
        recognizer?.destroy()
        recognizer = null
        session = null
        micTimeout?.cancel()
        microphone.stop()
        meterOnly = false
        listening = false
    }

    DisposableEffect(Unit) { onDispose { release() } }

    fun start() {
        val base = CompanionActivity.url(context)
        val token = CompanionActivity.token(context)
        if (base.isNullOrBlank() || token.isNullOrBlank()) {
            Toast.makeText(context, "Pareie o celular com o Veil da TV para usar a voz.", Toast.LENGTH_LONG).show()
            return
        }
        starting = true
        scope.launch {
            val opened = runCatching { sendVoiceSample(base, token, JSONObject().put("do", "start")) }.getOrNull()
            val id = opened?.optString("session")?.takeIf { it.isNotBlank() }
            starting = false
            if (id == null) {
                Toast.makeText(context, opened?.optString("error")?.takeIf { it.isNotBlank() }
                    ?: "Não foi possível abrir a voz no Veil da TV.", Toast.LENGTH_LONG).show()
                return@launch
            }
            session = id
            fun data(action: String) = JSONObject().put("do", action).put("session", id)
            fun finish(text: String) {
                if (session != id) return
                release()
                scope.launch { runCatching { sendVoiceSample(base, token, data("result").put("text", text.take(160))) } }
            }
            var lastLevel = 0L
            fun sendLevel(value: Float) {
                val now = SystemClock.elapsedRealtime()
                if (session != id || now - lastLevel < 105 || levelJob?.isActive == true) return
                lastLevel = now
                levelJob = scope.launch {
                    runCatching { sendVoiceSample(base, token, data("level").put("level", value.toDouble())) }
                }
            }
            fun startMeter() {
                if (session != id || meterOnly) return
                recognizer?.destroy()
                recognizer = null
                meterOnly = true
                listening = true
                Toast.makeText(context, "O reconhecimento de fala está indisponível. A onda ainda reage à voz.", Toast.LENGTH_LONG).show()
                microphone.start(
                    onChunk = {},
                    onFinished = { scope.launch { finish("") } },
                    onLevel = { value -> scope.launch { sendLevel(value) } },
                )
                micTimeout = scope.launch { delay(10_000); microphone.stop() }
            }
            if (!SpeechRecognizer.isRecognitionAvailable(context)) {
                startMeter()
                return@launch
            }
            runCatching {
                val recognition = SpeechRecognizer.createSpeechRecognizer(context)
                recognizer = recognition
                listening = true
                recognition.setRecognitionListener(object : RecognitionListener {
                    override fun onReadyForSpeech(params: Bundle?) = Unit
                    override fun onBeginningOfSpeech() = Unit
                    override fun onEndOfSpeech() { listening = false }
                    override fun onRmsChanged(rmsdB: Float) {
                        if (rmsdB.isFinite()) sendLevel(((rmsdB + 1f) / 11f).coerceIn(0f, 1f))
                    }
                    override fun onResults(results: Bundle?) {
                        finish(results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty())
                    }
                    override fun onError(error: Int) {
                        if (error == SpeechRecognizer.ERROR_NO_MATCH || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT) finish("")
                        else startMeter()
                    }
                    override fun onPartialResults(partialResults: Bundle?) = Unit
                    override fun onBufferReceived(buffer: ByteArray?) = Unit
                    override fun onEvent(eventType: Int, params: Bundle?) = Unit
                })
                recognition.startListening(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE, "pt-BR")
                    putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
                })
            }.onFailure { startMeter() }
        }
    }

    val mic = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { allowed ->
        if (allowed) start()
        else Toast.makeText(context, "Permita o microfone para usar a voz.", Toast.LENGTH_SHORT).show()
    }
    Button(
        enabled = !starting && (session == null || listening),
        modifier = Modifier.fillMaxWidth(),
        onClick = {
            if (session != null) {
                if (meterOnly) microphone.stop() else recognizer?.stopListening()
                listening = false
            } else if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                start()
            } else mic.launch(Manifest.permission.RECORD_AUDIO)
        },
    ) {
        Text(when {
            starting -> "Abrindo a voz na TV…"
            listening -> "Ouvindo… toque para enviar"
            session != null -> "Entendendo…"
            else -> "Toque para falar"
        })
    }
}

private suspend fun sendVoiceSample(base: String, token: String, payload: JSONObject): JSONObject =
    withContext(Dispatchers.IO) {
        val connection = URL(base.trimEnd('/') + "/api/voice").openConnection() as HttpURLConnection
        try {
            connection.requestMethod = "POST"
            connection.instanceFollowRedirects = false
            connection.connectTimeout = 1600
            connection.readTimeout = 1800
            connection.setRequestProperty("Authorization", "Bearer $token")
            connection.setRequestProperty("Content-Type", "application/json")
            connection.doOutput = true
            connection.outputStream.use { it.write(payload.toString().toByteArray(Charsets.UTF_8)) }
            if (connection.responseCode != 200) error("Resposta inválida da TV.")
            JSONObject(connection.inputStream.bufferedReader().use { it.readText() })
        } finally {
            connection.disconnect()
        }
    }
