package dev.conceptlab.core

import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

data class ChatMessage(val role: String, val content: String)

/** One model call. Implementations must not log the key or the content. */
fun interface ModelClient {
    @Throws(ModelException::class)
    fun complete(system: String, messages: List<ChatMessage>): String

    /** From another thread: ends a call that is under way, and lets no other begin. */
    fun cancel() = Unit
}

class ModelException(message: String, val status: Int? = null, cause: Throwable? = null) : Exception(message, cause)

/**
 * Anthropic Messages API over plain HTTPS, read as a stream. The key comes from the player; it is held in memory only and never written to
 * logs, files or the repository.
 * [heard] gets the whole answer so far, on the calling thread, each time more of it has arrived.
 */
class AnthropicClient(
    private val apiKey: String,
    private val model: String = DEFAULT_MODEL,
    private val endpoint: String = "https://api.anthropic.com/v1/messages",
    private val heard: (String) -> Unit = {},
) : ModelClient {
    init { require(apiKey.isNotBlank()) { "API key is empty" } }

    @Volatile private var cancelled = false
    @Volatile private var open: HttpURLConnection? = null
    override fun cancel() { cancelled = true; open?.let { c -> Thread { c.disconnect() }.start() } }

    override fun complete(system: String, messages: List<ChatMessage>): String {
        // the connection would refuse such a key with an error that has the key in it
        if (apiKey.any { it !in '!'..'~' }) throw ModelException("This is not a whole API key: it has a character that no key has. Copy it again.")
        val body = buildJsonObject {
            put("model", model)
            // thinking counts too: a scene took 18,000 to 30,000 tokens
            put("max_tokens", MAX_TOKENS)
            put("stream", true)
            put("output_config", buildJsonObject { put("effort", "high") })
            put("system", system)
            put("messages", buildJsonArray { messages.forEach { m -> add(buildJsonObject { put("role", m.role); put("content", m.content) }) } })
        }.toString()
        val conn = URI(endpoint).toURL().openConnection() as HttpURLConnection
        open = conn
        try {
            if (cancelled) throw ModelException("Stopped.")
            conn.requestMethod = "POST"
            conn.connectTimeout = 15_000
            // between two pieces of the stream; pings arrive while the model thinks
            conn.readTimeout = 90_000
            conn.doOutput = true
            conn.setRequestProperty("content-type", "application/json")
            conn.setRequestProperty("x-api-key", apiKey)
            conn.setRequestProperty("anthropic-version", "2023-06-01")
            conn.outputStream.use { it.write(body.toByteArray()) }
            val status = conn.responseCode
            if (status !in 200..299) throw ModelException(describeError(status, conn.errorStream?.bufferedReader()?.use { it.readText() }.orEmpty()), status)
            return conn.inputStream.bufferedReader().useLines { read(it, heard) }
        } catch (e: IOException) {
            if (cancelled) throw ModelException("Stopped.")
            throw ModelException("Network problem: ${e.javaClass.simpleName}", cause = e)
        } finally {
            open = null
            conn.disconnect()
        }
    }

    companion object {
        /** The model that made the bundled scenes. */
        const val DEFAULT_MODEL = "claude-sonnet-5-6"
        private const val MAX_TOKENS = 48_000
        private val json = Json { ignoreUnknownKeys = true }

        /** Joins the text of a stream of server-sent events. An answer that was cut off or refused is an error, not a scene. */
        internal fun read(lines: Sequence<String>, heard: (String) -> Unit = {}): String {
            val text = StringBuilder()
            var stop: String? = null
            for (line in lines) {
                if (!line.startsWith("data:")) continue
                val event = try { json.parseToJsonElement(line.removePrefix("data:").trim()).jsonObject } catch (e: IllegalArgumentException) {
                    throw ModelException("The model's answer could not be read.")
                }
                when (event["type"]?.jsonPrimitive?.content) {
                    "content_block_delta" -> event["delta"]?.jsonObject?.let { d ->
                        if (d["type"]?.jsonPrimitive?.content == "text_delta") { text.append(d["text"]?.jsonPrimitive?.content.orEmpty()); heard(text.toString()) }
                    }
                    "message_delta" -> (event["delta"]?.jsonObject?.get("stop_reason") as? JsonPrimitive)?.contentOrNull?.let { stop = it }
                    "error" -> throw ModelException(event["error"]?.jsonObject?.get("message")?.jsonPrimitive?.content ?: "The model stopped with an error.")
                }
            }
            return when {
                stop == "refusal" -> throw ModelException("Claude would not build this one. Try another question.")
                stop == "max_tokens" -> throw ModelException("The answer grew too long. Try a simpler question.")
                stop == null -> throw ModelException("The connection broke before the answer was complete.")
                text.isBlank() -> throw ModelException("The model's answer was empty.")
                else -> text.toString()
            }
        }

        private fun describeError(status: Int, body: String): String {
            val detail = try { json.parseToJsonElement(body).jsonObject["error"]?.jsonObject?.get("message")?.jsonPrimitive?.content } catch (e: IllegalArgumentException) { null }
            return when (status) {
                401, 403 -> "The API key was rejected."
                429 -> "Too many requests. Wait a moment and try again."
                529 -> "Claude is busy. Try again in a moment."
                else -> "The request failed ($status)${detail?.let { ": $it" } ?: ""}"
            }
        }
    }
}
