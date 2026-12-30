package dev.veil.launcher.voice

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.service.voice.VoiceInteractionService
import android.service.voice.VoiceInteractionSession
import android.service.voice.VoiceInteractionSessionService
import android.speech.RecognitionListener
import android.speech.RecognitionService
import android.speech.SpeechRecognizer
import android.util.Log

/** Available to Android as an alternate assistant. Registering it leaves the selected assistant unchanged. */
class VeilVoiceService : VoiceInteractionService()

class VeilVoiceSessionService : VoiceInteractionSessionService() {
    override fun onNewSession(args: Bundle?): VoiceInteractionSession = object : VoiceInteractionSession(this) {
        override fun onShow(args: Bundle?, showFlags: Int) {
            super.onShow(args, showFlags)
            setUiEnabled(false)
            runCatching {
                startAssistantActivity(Intent(context, VeilVoiceActivity::class.java))
            }.onFailure {
                Log.w("VeilVoice", "couldn't open the voice session", it)
                hide()
            }
        }
    }
}

internal fun speechProvider(context: Context): ComponentName? {
    val recognizers = context.packageManager.queryIntentServices(Intent(RecognitionService.SERVICE_INTERFACE), 0)
        .map { ComponentName(it.serviceInfo.packageName, it.serviceInfo.name) }
        .filterNot { it.packageName == context.packageName }
    val selected = Settings.Secure.getString(context.contentResolver, "voice_recognition_service")
        ?.let(ComponentName::unflattenFromString)
    return selected?.takeIf(recognizers::contains) ?: recognizers.firstOrNull()
}

/** Android expects an assistant to supply a recognition service. Delegate to the device's recognizer. */
class VeilVoiceRecognitionService : RecognitionService() {
    private var recognizer: SpeechRecognizer? = null

    override fun onStartListening(intent: Intent, callback: Callback) {
        clear()
        val component = speechProvider(this)
        if (component == null) {
            callback.error(SpeechRecognizer.ERROR_CLIENT)
            return
        }
        runCatching {
            val recognizer = SpeechRecognizer.createSpeechRecognizer(this, component)
            this.recognizer = recognizer
            recognizer.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) { callback.readyForSpeech(params ?: Bundle()) }
                override fun onBeginningOfSpeech() { callback.beginningOfSpeech() }
                override fun onRmsChanged(rmsdB: Float) { callback.rmsChanged(rmsdB) }
                override fun onBufferReceived(buffer: ByteArray?) { if (buffer != null) callback.bufferReceived(buffer) }
                override fun onEndOfSpeech() { callback.endOfSpeech() }
                override fun onError(error: Int) {
                    try { callback.error(error) } finally { clear() }
                }
                override fun onResults(results: Bundle?) {
                    try { callback.results(results ?: Bundle()) } finally { clear() }
                }
                override fun onPartialResults(results: Bundle?) { if (results != null) callback.partialResults(results) }
                override fun onEvent(eventType: Int, params: Bundle?) = Unit
            })
            recognizer.startListening(intent)
        }.onFailure {
            clear()
            callback.error(SpeechRecognizer.ERROR_CLIENT)
        }
    }

    override fun onStopListening(callback: Callback) { recognizer?.stopListening() }
    override fun onCancel(callback: Callback) { clear() }
    override fun onDestroy() { clear(); super.onDestroy() }

    private fun clear() {
        recognizer?.destroy()
        recognizer = null
    }
}
