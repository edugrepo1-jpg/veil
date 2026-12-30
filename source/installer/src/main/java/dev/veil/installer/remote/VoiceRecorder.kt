package dev.veil.installer.remote

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.ByteArrayOutputStream
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.sqrt

/**
 * Captures the phone's microphone as 16-bit PCM, 8 kHz, mono — exactly what the Android TV Remote v2
 * voice channel expects, so the samples go on the wire without resampling. Chunks of 16 KB (~1 s) are
 * sent as they fill up; [stop] flushes the tail first and then calls `onFinished`, so the caller can
 * close the TV's voice session strictly after the last audio chunk.
 *
 * Modelled on Ayaan48/universal-tv-remote's VoiceRecorder (reference).
 */
class VoiceRecorder {
    private var job: Job? = null
    @Volatile private var record: AudioRecord? = null

    @SuppressLint("MissingPermission") // the caller checks RECORD_AUDIO before starting
    fun start(onChunk: (ByteArray) -> Unit, onFinished: () -> Unit, onLevel: ((Float) -> Unit)? = null) {
        if (job?.isActive == true) return
        val done = AtomicBoolean(false)
        val finish = { if (done.compareAndSet(false, true)) onFinished() }
        val capture = CoroutineScope(Dispatchers.IO).launch {
            try {
                val minBuffer = AudioRecord.getMinBufferSize(SAMPLE_RATE, CHANNEL, ENCODING)
                if (minBuffer <= 0) return@launch
                val rec = runCatching {
                    AudioRecord(MediaRecorder.AudioSource.MIC, SAMPLE_RATE, CHANNEL, ENCODING, maxOf(minBuffer * 2, CHUNK_BYTES * 2))
                }.getOrNull() ?: return@launch
                if (rec.state != AudioRecord.STATE_INITIALIZED) {
                    rec.release()
                    return@launch
                }
                record = rec
                try {
                    if (runCatching { rec.startRecording() }.isFailure) return@launch
                    readVoiceChunks(
                        active = { isActive },
                        read = { buffer -> rec.read(buffer, 0, buffer.size) },
                        onChunk = onChunk,
                        onLevel = onLevel,
                    )
                } finally {
                    runCatching { rec.stop() }
                    rec.release()
                    record = null
                }
            } finally {
                finish()
            }
        }
        // If the job is cancelled before its body even starts, onFinished still runs (never twice).
        capture.invokeOnCompletion { finish() }
        job = capture
    }

    fun stop() {
        job?.cancel()
        job = null
        // Stopping the record unblocks a read() in progress on the capture thread, so the loop ends
        // promptly and the pending tail is flushed.
        runCatching { record?.stop() }
    }

    private companion object {
        const val SAMPLE_RATE = 8000
        const val CHANNEL = AudioFormat.CHANNEL_IN_MONO
        const val ENCODING = AudioFormat.ENCODING_PCM_16BIT
    }
}

private const val READ_BYTES = 2048
private const val CHUNK_BYTES = 16 * 1024

internal fun readVoiceChunks(
    active: () -> Boolean, read: (ByteArray) -> Int, onChunk: (ByteArray) -> Unit, onLevel: ((Float) -> Unit)? = null,
) {
    val buffer = ByteArray(READ_BYTES)
    val pending = ByteArrayOutputStream(CHUNK_BYTES)
    while (active()) {
        val size = read(buffer)
        if (size < 0) break
        if (size == 0) continue
        onLevel?.invoke(normalizedPcmLevel(buffer, size))
        pending.write(buffer, 0, size)
        if (pending.size() >= CHUNK_BYTES) {
            onChunk(pending.toByteArray())
            pending.reset()
        }
    }
    if (pending.size() > 0) onChunk(pending.toByteArray())
}

// Convert signed, little-endian PCM16 to RMS. Use a small gain for quiet conversational audio.
internal fun normalizedPcmLevel(samples: ByteArray, size: Int): Float {
    val count = minOf(size, samples.size) / 2
    if (count <= 0) return 0f
    var sum = 0.0
    for (index in 0 until count) {
        val first = index * 2
        val sample = ((samples[first].toInt() and 0xff) or (samples[first + 1].toInt() shl 8)) / 32768.0
        sum += sample * sample
    }
    return (sqrt(sum / count) * 4).coerceIn(0.0, 1.0).toFloat()
}
