package com.netscholar.app.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * Talks to Google's Gemini API straight from the user's phone with the USER'S OWN key,
 * so every question counts against the user's free quota, never the app owner's.
 *
 * Busy servers: when a model is overloaded (503) or its free limit is used up (429), the app now tries other models
 * (each has its own limit) and repeats the whole list a few times before giving up.
 */
object Gemini {
    private const val BASE = "https://generativelanguage.googleapis.com/v1beta"
    private val EXCLUDE = listOf("image", "tts", "live", "audio", "embedding", "native", "robotics", "computer")
    private val LAST_RESORT = listOf("gemini-flash-latest", "gemini-flash-lite-latest")

    class Turn(val fromUser: Boolean, val text: String)
    class Reply(val text: String, val model: String)
    class GeminiException(val code: Int, message: String) : Exception(message)

    private fun call(method: String, url: String, key: String, body: String?): Pair<Int, String> {
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.requestMethod = method
        conn.connectTimeout = 20_000
        conn.readTimeout = 60_000
        conn.setRequestProperty("x-goog-api-key", key) // in a header, never in the web address
        if (body != null) {
            conn.doOutput = true
            conn.setRequestProperty("Content-Type", "application/json")
            conn.outputStream.use { it.write(body.toByteArray()) }
        }
        val code = conn.responseCode
        val stream = if (code in 200..299) conn.inputStream else conn.errorStream
        val text = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
        conn.disconnect()
        return code to text
    }

    private fun friendly(code: Int, text: String): GeminiException = GeminiException(
        code,
        when {
            code == 400 && (text.contains("API_KEY_INVALID") || text.contains("API key not valid", true)) ->
                "That key was not accepted. Check that you copied the whole key from Google AI Studio."
            code == 400 -> "Gemini could not process that request."
            code == 401 || code == 403 -> "This key is not allowed to use Gemini. Check it in Google AI Studio."
            code == 429 -> "Your free Gemini limit is used up for now. Wait a minute and tap Try again, or come back later today."
            code == 503 || code == 500 || code == 504 ->
                "Gemini is very busy right now because many people are using it. We tried several models. Please tap Try again in a minute."
            code == 404 -> "No Gemini model answered. Tap Try again, or remove and re-add your key."
            else -> "Gemini error ($code). Tap Try again."
        }
    )

    private fun versionOf(name: String): Double =
        Regex("gemini-(\\d+(?:\\.\\d+)?)").find(name)?.groupValues?.get(1)?.toDoubleOrNull() ?: 0.0

    /**
     * Models this key can use: the newest full "flash" models first, then lighter ones (separate limits),
     * then Google's "latest" aliases. Listing also proves the key works (it spends no tokens).
     */
    suspend fun candidates(key: String): List<String> = withContext(Dispatchers.IO) {
        val names = mutableListOf<String>()
        var token: String? = null
        var pages = 0
        do {
            val url = "$BASE/models?pageSize=100" + (token?.let { "&pageToken=$it" } ?: "")
            val (code, text) = call("GET", url, key, null)
            if (code !in 200..299) throw friendly(code, text)
            val json = JSONObject(text)
            val arr = json.optJSONArray("models") ?: JSONArray()
            for (i in 0 until arr.length()) {
                val m = arr.getJSONObject(i)
                val name = m.optString("name").removePrefix("models/")
                val methods = m.optJSONArray("supportedGenerationMethods")
                val canGenerate = methods != null && (0 until methods.length()).any { methods.getString(it) == "generateContent" }
                if (canGenerate && name.startsWith("gemini") && "flash" in name && EXCLUDE.none { it in name }) names += name
            }
            token = json.optString("nextPageToken").ifBlank { null }
            pages++
        } while (token != null && pages < 3)
        val sorted = names.distinct().sortedWith(
            compareByDescending<String> { versionOf(it) }.thenBy { "preview" in it || "exp" in it }.thenBy { it.length }
        )
        val full = sorted.filter { "lite" !in it }.take(3)
        val lite = sorted.filter { "lite" in it }.take(2)
        (full + lite + LAST_RESORT).distinct()
    }

    private fun bodyOf(system: String, history: List<Turn>): String {
        val contents = JSONArray()
        history.forEach {
            contents.put(
                JSONObject()
                    .put("role", if (it.fromUser) "user" else "model")
                    .put("parts", JSONArray().put(JSONObject().put("text", it.text)))
            )
        }
        return JSONObject()
            .put("system_instruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", system))))
            .put("contents", contents)
            .put("generationConfig", JSONObject().put("maxOutputTokens", 1024).put("temperature", 0.6))
            .toString()
    }

    private fun textOf(json: String): String {
        val root = JSONObject(json)
        val parts = root.optJSONArray("candidates")?.optJSONObject(0)?.optJSONObject("content")?.optJSONArray("parts")
        val sb = StringBuilder()
        if (parts != null) for (i in 0 until parts.length()) sb.append(parts.getJSONObject(i).optString("text"))
        return sb.toString().trim()
    }

    suspend fun chat(key: String, preferred: String?, system: String, history: List<Turn>): Reply {
        val body = bodyOf(system, history)
        var list: List<String> = listOfNotNull(preferred)
        var listed = false
        var lastError: GeminiException? = null
        var round = 0
        var i = 0
        while (true) {
            if (i >= list.size) {
                if (!listed) {
                    list = (list + candidates(key)).distinct()
                    listed = true
                    continue
                }
                // Every model failed this round. Busy servers often recover within seconds, so wait and go round again.
                round++
                if (round >= 3) break
                delay(2_500L * round)
                i = 0
                continue
            }
            val model = list[i++]
            val (code, text) = withContext(Dispatchers.IO) { call("POST", "$BASE/models/$model:generateContent", key, body) }
            if (code in 200..299) {
                val answer = textOf(text)
                return Reply(answer.ifBlank { "Gemini could not answer that. Try asking in a different way." }, model)
            }
            val err = friendly(code, text)
            lastError = err
            // A bad key will fail on every model, so stop at once. Anything else (busy, limit, unavailable): next model.
            if (code == 400 && (text.contains("API_KEY_INVALID") || text.contains("API key not valid", true))) throw err
            if (code == 401) throw err
        }
        throw lastError ?: GeminiException(503, "Gemini is very busy right now. Please tap Try again in a minute.")
    }
}
