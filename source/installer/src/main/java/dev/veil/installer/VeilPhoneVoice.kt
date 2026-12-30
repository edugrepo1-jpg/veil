package dev.veil.installer

import android.Manifest
import android.content.pm.PackageManager
import android.os.SystemClock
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
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import org.vosk.Recognizer

@Composable
internal fun VeilPhoneVoiceButton() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val microphone = remember { VoiceRecorder(sampleRate = 16_000) }
    var starting by remember { mutableStateOf(false) }
    var listening by remember { mutableStateOf(false) }
    var session by remember { mutableStateOf<String?>(null) }
    var meterRequest by remember { mutableStateOf<Job?>(null) }
    var timeout by remember { mutableStateOf<Job?>(null) }

    DisposableEffect(Unit) {
        onDispose { timeout?.cancel(); meterRequest?.cancel(); microphone.stop() }
    }

    fun start() {
        val base = CompanionActivity.url(context)
        val token = CompanionActivity.token(context)
        if (base.isNullOrBlank() || token.isNullOrBlank()) {
            Toast.makeText(context, "Pareie o celular com o Veil da TV para usar a voz.", Toast.LENGTH_LONG).show()
            return
        }
        starting = true
        scope.launch {
            val model = try {
                LocalVoiceModel.prepare(context.applicationContext)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                starting = false
                Toast.makeText(context, "Não foi possível preparar o reconhecimento em português.", Toast.LENGTH_LONG).show()
                return@launch
            }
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
            val recognizer = try {
                withContext(Dispatchers.IO) { Recognizer(model, 16_000f) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                session = null
                runCatching { sendVoiceSample(base, token, data("cancel")) }
                Toast.makeText(context, "O reconhecimento em português não abriu.", Toast.LENGTH_LONG).show()
                return@launch
            }
            var lastLevel = 0L
            var recognized = ""
            listening = true

            microphone.start(
                onChunk = { bytes ->
                    if (recognized.isEmpty() && recognizer.acceptWaveForm(bytes, bytes.size)) {
                        recognized = speechText(recognizer.result)
                        if (recognized.isNotBlank()) scope.launch { microphone.stop() }
                    }
                },
                onFinished = {
                    val text = try {
                        recognized.ifBlank { speechText(recognizer.finalResult) }
                    } finally {
                        recognizer.close()
                    }
                    scope.launch {
                        if (session == id) {
                            meterRequest?.cancel()
                            timeout?.cancel()
                            session = null
                            listening = false
                            runCatching { sendVoiceSample(base, token, data("result").put("text", text.take(160))) }
                        }
                    }
                },
                onLevel = { value ->
                    scope.launch {
                        val now = SystemClock.elapsedRealtime()
                        if (session == id && now - lastLevel >= 105 && meterRequest?.isActive != true) {
                            lastLevel = now
                            meterRequest = scope.launch {
                                runCatching { sendVoiceSample(base, token, data("level").put("level", value.toDouble())) }
                            }
                        }
                    }
                },
            )
            timeout = scope.launch { delay(10_000); microphone.stop() }
        }
    }

    val mic = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { allowed ->
        if (allowed) start()
        else Toast.makeText(context, "Permita o microfone para usar a voz.", Toast.LENGTH_SHORT).show()
    }
    Button(
        enabled = !starting && (session == null || listening), modifier = Modifier.fillMaxWidth(),
        onClick = {
            if (session != null) {
                microphone.stop()
                listening = false
            } else if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                start()
            } else mic.launch(Manifest.permission.RECORD_AUDIO)
        },
    ) {
        Text(when {
            starting -> "Preparando a voz em português…"
            listening -> "Ouvindo… toque para enviar"
            session != null -> "Entendendo…"
            else -> "Toque para falar"
        })
    }
}

private fun speechText(result: String): String =
    runCatching { JSONObject(result).optString("text").trim() }.getOrDefault("")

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
