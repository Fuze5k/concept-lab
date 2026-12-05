package dev.conceptlab.core

import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

data class ChatMessage(val role: String, val content: String)

/** One model call. Implementations must not log the key or the content. */
fun interface ModelClient {
    @Throws(ModelException::class)
    fun complete(system: String, messages: List<ChatMessage>): String
}

class ModelException(message: String, val status: Int? = null, cause: Throwable? = null) : Exception(message, cause)

sealed interface GenerateResult {
    data class Ok(val scene: ConceptScene, val attempts: Int) : GenerateResult
    data class Failed(val reason: String, val issues: List<Issue>) : GenerateResult
}

/**
 * Asks a frontier model for a ConceptScene and refuses to hand anything to the renderer that did not pass [SceneValidator].
 * A scene that fails validation is sent back once with the exact issues; a second failure is reported, never rendered.
 */
class SceneGenerator(
    private val client: ModelClient,
    private val exampleJson: String,
    private val maxRepairs: Int = 1,
) {
    fun generate(topic: String): GenerateResult {
        val clean = topic.trim()
        if (clean.isEmpty()) return GenerateResult.Failed("Type something you want to understand.", emptyList())
        if (clean.codePointCount(0, clean.length) > MAX_TOPIC) return GenerateResult.Failed("Keep the topic under $MAX_TOPIC characters.", emptyList())
        val system = systemPrompt(exampleJson)
        val messages = mutableListOf(ChatMessage("user", "Topic: $clean"))
        var lastIssues = emptyList<Issue>()
        for (attempt in 1..(maxRepairs + 1)) {
            val reply = try {
                client.complete(system, messages)
            } catch (e: ModelException) {
                return GenerateResult.Failed(e.message ?: "The model request failed.", emptyList())
            }
            when (val parsed = SceneParser.parse(reply)) {
                is ParseResult.Ok -> return GenerateResult.Ok(parsed.scene, attempt)
                is ParseResult.Invalid -> {
                    lastIssues = parsed.issues
                    messages += ChatMessage("assistant", reply)
                    messages += ChatMessage("user", repairRequest(parsed.issues))
                }
                is ParseResult.Malformed -> {
                    lastIssues = listOf(Issue("malformed", "$", parsed.reason))
                    messages += ChatMessage("assistant", reply)
                    messages += ChatMessage("user", "That was not a single valid JSON object (${parsed.reason}). Reply with only the JSON object.")
                }
            }
        }
        return GenerateResult.Failed("The model could not produce a valid scene for this topic. Try rephrasing it.", lastIssues)
    }

    private fun repairRequest(issues: List<Issue>): String =
        "The JSON broke these rules. Fix every one and reply with only the corrected JSON object:\n" +
            issues.take(12).joinToString("\n") { "- ${it.path}: ${it.message}" }

    companion object {
        const val MAX_TOPIC = 160

        fun systemPrompt(exampleJson: String): String = """
You design small 3D explainers for a spatial computing app. Reply with ONE JSON object in format conceptlab/1 and nothing else.
The user gives a topic. Build a simple 3D model of how the thing works from primitive parts, plus 4 to 6 steps that teach it.

Rules (they are checked by a program; a violation is rejected):
- Space is metres, +Y up, origin at the centre of the base. Everything must fit x,z in [-0.6,0.6] and y in [-0.05,1.1].
- 6 to 30 parts. shape is one of box, sphere, cylinder, cone. size is [x,y,z] in metres, each 0.005 to 1.2 (cylinder and cone: x,z are the diameter, y is the height).
- Every part has id (lowercase letters, digits, underscore), name, shape, pos, size, color (#RRGGBB), info (one or two plain sentences, at most 240 characters).
  Optional: rot (degrees), opacity 0.15 to 1, anim {type spin|pulse|bob, axis x|y|z, speed 0.05 to 2}.
- Use flows (0 to 6) for things that move along a path: liquids, heat, electricity, signals. A flow has id, label, color, points (2 to 16 positions) and speed 0.05 to 1.
- 3 to 8 steps, each with title (at most 48 characters), text (at most 280 characters), optional highlight (part ids), flows (flow ids) and moves (part id and its new pos).
- Spread parts out so the shapes read clearly. Use opacity for casings so inner parts stay visible. Use colour to separate roles.
- Be factually correct and plain. No brand names, no people, nothing unsafe. If the topic is not something that can be explained this way, still return the closest harmless explainer.
- Output only the JSON object, no markdown, no commentary. Keys other than those listed are rejected.

Here is a complete valid example for a different topic:
$exampleJson
""".trimIndent()
    }
}

/**
 * Anthropic Messages API over plain HTTPS. The key comes from the user (entered in the app or an environment variable
 * in tests); it is held in memory only and never written to logs, files or the repository.
 */
class AnthropicClient(
    private val apiKey: String,
    private val model: String = DEFAULT_MODEL,
    private val maxTokens: Int = 8000,
    private val endpoint: String = "https://api.anthropic.com/v1/messages",
    private val timeoutMs: Int = 90_000,
) : ModelClient {
    init { require(apiKey.isNotBlank()) { "API key is empty" } }

    override fun complete(system: String, messages: List<ChatMessage>): String {
        val body = buildJsonObject {
            put("model", model)
            put("max_tokens", maxTokens)
            put("system", system)
            put("messages", buildJsonArray {
                messages.forEach { m -> add(buildJsonObject { put("role", m.role); put("content", m.content) }) }
            })
        }.toString()
        val conn = URI(endpoint).toURL().openConnection() as HttpURLConnection
        try {
            conn.requestMethod = "POST"
            conn.connectTimeout = 15_000
            conn.readTimeout = timeoutMs
            conn.doOutput = true
            conn.setRequestProperty("content-type", "application/json")
            conn.setRequestProperty("x-api-key", apiKey)
            conn.setRequestProperty("anthropic-version", "2023-06-01")
            conn.outputStream.use { it.write(body.toByteArray()) }
            val status = conn.responseCode
            val text = (if (status in 200..299) conn.inputStream else conn.errorStream)?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (status !in 200..299) throw ModelException(describeError(status, text), status)
            return extractText(text)
        } catch (e: IOException) {
            throw ModelException("Network problem: ${e.javaClass.simpleName}", cause = e)
        } finally {
            conn.disconnect()
        }
    }

    companion object {
        const val DEFAULT_MODEL = "claude-sonnet-5-5"
        private val json = Json { ignoreUnknownKeys = true }

        fun extractText(responseBody: String): String {
            val root = try { json.parseToJsonElement(responseBody).jsonObject } catch (e: Exception) {
                throw ModelException("The model answered with something that is not JSON.")
            }
            val blocks = (root["content"] as? JsonArray) ?: throw ModelException("The model answer has no content.")
            val text = blocks.filterIsInstance<JsonObject>().filter { it["type"]?.jsonPrimitive?.content == "text" }
                .joinToString("") { it["text"]?.jsonPrimitive?.content.orEmpty() }
            if (text.isBlank()) {
                val stop = root["stop_reason"]?.jsonPrimitive?.content ?: "unknown"
                val types = blocks.filterIsInstance<JsonObject>().joinToString(",") { it["type"]?.jsonPrimitive?.content ?: "?" }
                throw ModelException("The model answer was empty (stop_reason=$stop, blocks=[$types]).")
            }
            return text
        }

        private fun describeError(status: Int, body: String): String {
            val detail = try { json.parseToJsonElement(body).jsonObject["error"]?.jsonObject?.get("message")?.jsonPrimitive?.content } catch (e: Exception) { null }
            return when (status) {
                401, 403 -> "The API key was rejected."
                429 -> "Rate limited. Wait a moment and try again."
                else -> "Model request failed ($status)${detail?.let { ": $it" } ?: ""}"
            }
        }
    }
}
