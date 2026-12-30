package dev.veil.launcher.voice

import android.content.Context
import android.content.Intent
import android.os.SystemClock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject
import java.util.UUID

/** A bounded voice session started by the paired phone. Requests and activity callbacks run on the main thread. */
internal object PhoneVoiceSession {
    const val EXTRA_SESSION = "dev.veil.launcher.voice.PHONE_SESSION"

    data class State(
        val id: String, val owner: String, val started: Long, val caption: String = "Ouvindo…",
        val listening: Boolean = true, val level: Float = 0f, val text: String = "", val done: Boolean = false,
    )

    private val active = MutableStateFlow<State?>(null)
    val state = active.asStateFlow()

    fun request(context: Context, phone: String, body: JSONObject): JSONObject {
        val now = SystemClock.elapsedRealtime()
        val old = active.value?.takeIf { now - it.started < 16_000L }
        val action = body.optString("do")
        if (action == "start") {
            if (old != null && old.owner != phone) return error("Outro controle está usando a voz.")
            val session = State(UUID.randomUUID().toString(), phone, now)
            active.value = session
            val launch = Intent(context, VeilVoiceActivity::class.java)
                .putExtra(EXTRA_SESSION, session.id).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            return runCatching {
                context.startActivity(launch)
                JSONObject().put("ok", true).put("session", session.id)
            }.getOrElse {
                active.value = null
                error("Não foi possível abrir a voz na TV.")
            }
        }
        if (old == null || old.owner != phone || old.id != body.optString("session")) {
            return error("A sessão de voz da TV terminou.")
        }
        when (action) {
            "level" -> if (!old.done) {
                val level = body.optDouble("level", 0.0).takeIf { it.isFinite() } ?: 0.0
                active.value = old.copy(level = level.toFloat().coerceIn(0f, 1f))
            }
            "result" -> if (!old.done) {
                val text = body.optString("text").trim().take(160)
                active.value = old.copy(
                    caption = if (text.isEmpty()) "Nenhuma fala reconhecida." else "Entendendo…",
                    text = text, listening = false, level = 0f, done = true,
                )
            }
            "cancel" -> active.value = null
            else -> return error("Comando de voz desconhecido.")
        }
        return JSONObject().put("ok", true)
    }

    fun close(id: String) {
        if (active.value?.id == id) active.value = null
    }

    fun caption(id: String, caption: String) {
        val old = active.value?.takeIf { it.id == id } ?: return
        active.value = old.copy(caption = caption)
    }

    private fun error(message: String) = JSONObject().put("error", message)
}
