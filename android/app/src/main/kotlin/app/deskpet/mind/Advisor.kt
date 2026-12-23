package app.deskpet.mind

import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/** What Gemini suggests: [commands] in the pet's own words, or something to [say]. */
data class Advice(val commands: List<String>, val say: String)

enum class Trouble { KEY, BUSY, OFFLINE }

/** Why there is no advice. */
class NoAdvice(val trouble: Trouble) : Exception(trouble.name)

/** An answer from the internet, whatever its [code]. */
class Reply(val code: Int, val body: String)

/**
 * Asks Google's Gemini what a sentence means that the pet does not understand
 * by itself. It gets the sentences and the time, and nothing else of the phone.
 * [ask] waits for the internet, so it belongs on a background thread, always
 * the same one.
 */
class Advisor(private val instructions: String, private val post: (key: String, body: String) -> Reply = ::send) {
    private class Turn(val asked: String, val answered: String, val at: Long)

    private val turns = ArrayDeque<Turn>()

    /**
     * What [texts], versions of one sentence, ask for. [language] is the one to
     * answer in. [now] is told to Gemini, [millis] tells how
     * old earlier turns are.
     */
    @Throws(NoAdvice::class)
    fun ask(key: String, texts: List<String>, language: String, now: String, millis: Long): Advice {
        // Nothing else fits into a request.
        if (key.any { it !in '!'..'~' }) throw NoAdvice(Trouble.KEY)
        turns.removeAll { millis - it.at > MEMORY_MILLIS }
        val asked = JSONObject().put("reply_in", language).put("now", now).put("heard", JSONArray(texts.take(MOST_VERSIONS))).toString()
        var trouble = Trouble.OFFLINE
        for (model in MODELS) {
            val reply = try {
                post(key, request(model, asked))
            } catch (_: IOException) {
                continue
            }
            when (reply.code) {
                HttpURLConnection.HTTP_OK -> read(reply.body)?.let { (answer, advice) ->
                    turns += Turn(asked, answer, millis)
                    while (turns.size > MOST_TURNS) turns.removeFirst()
                    return advice
                }
                // Another model would not take this key either.
                401, 403 -> throw NoAdvice(Trouble.KEY)
                400 -> if (reply.body.contains("API key", ignoreCase = true)) throw NoAdvice(Trouble.KEY)
            }
            trouble = Trouble.BUSY
        }
        throw NoAdvice(trouble)
    }

    fun forget() = turns.clear()

    private fun request(model: String, asked: String): String {
        val messages = JSONArray().put(message("system", instructions))
        for (turn in turns) messages.put(message("user", turn.asked)).put(message("assistant", turn.answered))
        messages.put(message("user", asked))
        val format = JSONObject().put("type", "json_schema").put("json_schema", JSONObject().put("name", "answer").put("schema", JSONObject(SCHEMA)))
        return JSONObject().put("model", model).put("messages", messages).put("response_format", format)
            // Quick rather than deep.
            .put("reasoning_effort", "minimal").toString()
    }

    private fun message(role: String, content: String) = JSONObject().put("role", role).put("content", content)

    private fun read(body: String): Pair<String, Advice>? = try {
        val answer = JSONObject(body).getJSONArray("choices").getJSONObject(0).getJSONObject("message").getString("content")
        val json = JSONObject(answer)
        val commands = json.getJSONArray("do").let { all -> List(all.length()) { all.getString(it).trim() } }
        answer to Advice(commands.filter { it.isNotEmpty() }.take(MOST_COMMANDS), json.optString("say").trim())
    } catch (_: JSONException) {
        null
    }

    private companion object {
        const val ADDRESS = "https://generativelanguage.googleapis.com/v1beta/openai/chat/completions"

        /** The first is the quickest; the others help out when it is busy, used up or gone. */
        val MODELS = listOf("gemini-3.5-flash-lite", "gemini-3.1-flash-lite", "gemini-flash-lite-latest")
        const val SCHEMA =
            """{"type":"object","properties":{"do":{"type":"array","items":{"type":"string"}},"say":{"type":"string"}},"required":["do","say"]}"""
        const val PATIENCE = 5_000
        const val MEMORY_MILLIS = 120_000L
        const val MOST_TURNS = 4
        const val MOST_VERSIONS = 3
        const val MOST_COMMANDS = 8

        fun send(key: String, body: String): Reply {
            val connection = URL(ADDRESS).openConnection() as HttpURLConnection
            connection.connectTimeout = PATIENCE
            connection.readTimeout = PATIENCE
            connection.doOutput = true
            connection.setRequestProperty("Content-Type", "application/json")
            connection.setRequestProperty("Authorization", "Bearer $key")
            try {
                connection.outputStream.use { it.write(body.toByteArray()) }
                val code = connection.responseCode
                val stream = if (code == HttpURLConnection.HTTP_OK) connection.inputStream else connection.errorStream
                return Reply(code, stream?.bufferedReader()?.use { it.readText() }.orEmpty())
            } finally {
                connection.disconnect()
            }
        }
    }
}
