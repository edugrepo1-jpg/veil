package dev.veil.installer

import android.Manifest
import android.content.pm.PackageManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import dev.veil.installer.remote.RemoteClient
import dev.veil.installer.remote.VoiceRecorder
import java.io.IOException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
internal fun NativeVoiceButton(client: RemoteClient, enabled: Boolean) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val recorder = remember(client) { VoiceRecorder() }
    val tvSession by client.activeVoiceSession.collectAsState()
    var session by remember(client) { mutableStateOf<Int?>(null) }
    var starting by remember(client) { mutableStateOf<Job?>(null) }
    var timeout by remember(client) { mutableStateOf<Job?>(null) }
    var stopping by remember(client) { mutableStateOf(false) }

    fun stopCapture() {
        starting?.cancel()
        starting = null
        timeout?.cancel()
        timeout = null
        if (session != null && !stopping) {
            stopping = true
            recorder.stop()
        }
    }

    DisposableEffect(client) {
        val lifecycle = (context as? ComponentActivity)?.lifecycle
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) stopCapture()
        }
        lifecycle?.addObserver(observer)
        onDispose {
            lifecycle?.removeObserver(observer)
            stopCapture()
        }
    }

    LaunchedEffect(enabled, tvSession, session) {
        val recording = session
        if (!enabled || (recording != null && recording != client.activeVoiceSession.value)) stopCapture()
    }

    fun startCapture() {
        if (!enabled || starting != null || session != null) return
        val request = scope.launch(start = CoroutineStart.LAZY) {
            val id = try {
                client.beginVoice(timeoutMs = 4_000)
            } catch (_: IOException) {
                Toast.makeText(context, "O assistente da TV não abriu a sessão do microfone.", Toast.LENGTH_LONG).show()
                return@launch
            } finally {
                starting = null
            }
            session = id
            recorder.start(
                onChunk = { chunk -> client.sendVoiceChunk(id, chunk) },
                onFinished = {
                    client.endVoice(id)
                    scope.launch {
                        if (session == id) {
                            timeout?.cancel()
                            timeout = null
                            session = null
                            stopping = false
                        }
                    }
                },
            )
            timeout = scope.launch {
                delay(10_000)
                stopCapture()
            }
        }
        starting = request
        request.start()
    }

    val microphone = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) startCapture()
        else Toast.makeText(context, "Permita o microfone para falar com a TV.", Toast.LENGTH_SHORT).show()
    }

    Button(
        enabled = enabled && starting == null && !stopping,
        modifier = Modifier.fillMaxWidth(),
        onClick = {
            when {
                session != null -> stopCapture()
                ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                    PackageManager.PERMISSION_GRANTED -> startCapture()
                else -> microphone.launch(Manifest.permission.RECORD_AUDIO)
            }
        },
    ) {
        Text(when {
            stopping -> "Enviando áudio…"
            starting != null -> "Abrindo o assistente da TV…"
            session != null -> "Ouvindo… toque para enviar"
            else -> "Toque para falar"
        })
    }
}
