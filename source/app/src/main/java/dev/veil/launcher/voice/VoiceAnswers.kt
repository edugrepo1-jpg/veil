package dev.veil.launcher.voice

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

internal object VoiceAnswers {
    private val portuguese = Locale.forLanguageTag("pt-BR")
    private val endpoint = URL(
        "https://generativelanguage.googleapis.com/v1beta/models/gemini-3.1-flash-lite:generateContent",
    )

    private fun settings(context: Context) = context.getSharedPreferences("voice_answers", Context.MODE_PRIVATE)

    fun key(context: Context): String = settings(context).getString("gemini_key", "").orEmpty()

    fun saveKey(context: Context, value: String) {
        settings(context).edit().apply {
            if (value.isBlank()) remove("gemini_key") else putString("gemini_key", value.trim())
        }.apply()
    }

    /** Common questions that the Veil can answer without a network connection or an account. */
    fun localAnswer(normalized: String, now: ZonedDateTime = ZonedDateTime.now()): String? = when (normalized) {
        "oi", "ola", "ola tudo bem", "oi tudo bem", "tudo bem", "bom dia", "boa tarde", "boa noite" ->
            "Olá! Posso abrir um app, sintonizar um canal ou pesquisar algo para você."
        "que horas sao", "quantas horas sao", "qual e a hora", "qual a hora", "que hora e", "horas" ->
            "Agora são ${now.format(DateTimeFormatter.ofPattern("HH:mm", portuguese))}."
        "que dia e hoje", "qual e a data de hoje", "qual a data de hoje", "qual e a data", "data de hoje" ->
            "Hoje é ${now.format(DateTimeFormatter.ofPattern("EEEE, d 'de' MMMM", portuguese))}."
        else -> null
    }

    private val searchCommand = Regex(
        """^(?:pesquis[ae]|busque|busca|procur[ae])(?: n[ao] (?:google|web))?(?: por)?\s+(.+)$""",
        RegexOption.IGNORE_CASE,
    )

    fun searchQuery(text: String): String? = searchCommand.matchEntire(text.trim())
        ?.groupValues?.get(1)?.trim()?.takeIf(String::isNotBlank)

    suspend fun askGemini(apiKey: String, question: String): String? = withContext(Dispatchers.IO) {
        val request = JSONObject()
            .put("systemInstruction", content(
                "Responda em português do Brasil, em texto simples e em até 280 caracteres. " +
                    "Use linguagem natural para ser lida em voz alta. Se não souber, diga isso. " +
                    "Não execute ações e não invente dados atuais.",
            ))
            .put("contents", JSONArray().put(content(question)))
            .put("generationConfig", JSONObject().put("maxOutputTokens", 300))
        val http = endpoint.openConnection() as HttpURLConnection
        try {
            http.requestMethod = "POST"
            http.instanceFollowRedirects = false
            http.connectTimeout = 4_000
            http.readTimeout = 8_000
            http.doOutput = true
            http.setRequestProperty("Content-Type", "application/json")
            http.setRequestProperty("x-goog-api-key", apiKey)
            http.outputStream.use { it.write(request.toString().toByteArray(Charsets.UTF_8)) }
            if (http.responseCode != HttpURLConnection.HTTP_OK) return@withContext null
            val answer = JSONObject(http.inputStream.bufferedReader().use { it.readText() })
            val parts = answer.optJSONArray("candidates")?.optJSONObject(0)
                ?.optJSONObject("content")?.optJSONArray("parts") ?: return@withContext null
            (0 until parts.length()).mapNotNull { index ->
                parts.optJSONObject(index)?.takeUnless { it.optBoolean("thought") }
                    ?.optString("text")?.takeIf { it.isNotBlank() }
            }.joinToString(" ").replace(Regex("\\s+"), " ").trim().take(320).ifBlank { null }
        } finally {
            http.disconnect()
        }
    }

    private fun content(text: String): JSONObject = JSONObject()
        .put("parts", JSONArray().put(JSONObject().put("text", text)))
}
