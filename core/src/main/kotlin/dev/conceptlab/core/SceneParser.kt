package dev.conceptlab.core

import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement

sealed interface ParseResult {
    data class Ok(val scene: ConceptScene) : ParseResult
    /** Valid JSON that breaks the format rules. [issues] is suitable to send back to the model for a retry. */
    data class Invalid(val issues: List<Issue>) : ParseResult
    /** Not JSON at all (or not decodable). */
    data class Malformed(val reason: String) : ParseResult
}

object SceneParser {
    private val strict = Json { ignoreUnknownKeys = false }

    /** Parses model output or a bundled file. Fenced ```json blocks and text around the object are tolerated. */
    fun parse(raw: String): ParseResult {
        val json = extractJson(raw) ?: return ParseResult.Malformed("no JSON object found")
        val element: JsonElement = try {
            strict.parseToJsonElement(json)
        } catch (e: SerializationException) {
            return ParseResult.Malformed(e.message ?: "invalid JSON")
        }
        val issues = SceneValidator.validate(element)
        if (issues.isNotEmpty()) return ParseResult.Invalid(issues)
        return try {
            ParseResult.Ok(strict.decodeFromJsonElement(ConceptScene.serializer(), element))
        } catch (e: SerializationException) {
            // The validator and the model classes disagree: a bug here, never silently ignored.
            ParseResult.Malformed("validated JSON failed to decode: ${e.message}")
        }
    }

    /** First balanced top-level `{...}` object, ignoring braces inside strings. */
    fun extractJson(raw: String): String? {
        val start = raw.indexOf('{')
        if (start < 0) return null
        var depth = 0
        var inString = false
        var escaped = false
        for (i in start until raw.length) {
            val c = raw[i]
            if (inString) {
                when {
                    escaped -> escaped = false
                    c == '\\' -> escaped = true
                    c == '"' -> inString = false
                }
                continue
            }
            when (c) {
                '"' -> inString = true
                '{' -> depth++
                '}' -> if (--depth == 0) return raw.substring(start, i + 1)
            }
        }
        return null
    }
}
