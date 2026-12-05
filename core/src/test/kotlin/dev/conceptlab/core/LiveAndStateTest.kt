package dev.conceptlab.core

import java.io.File
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LiveAndStateTest {
    private val root = File(System.getProperty("conceptlab.root") ?: error("conceptlab.root not set"))
    private val heatPump = File(root, "concepts/heat-pump.json").readText()
    private val scene = (SceneParser.parse(heatPump) as ParseResult.Ok).scene

    private class Scripted(private vararg val replies: String) : ModelClient {
        val seen = mutableListOf<List<ChatMessage>>()
        override fun complete(system: String, messages: List<ChatMessage>): String {
            seen += messages.toList()
            return replies[seen.size - 1]
        }
    }

    // Risk: a model scene that leaves the table (out of bounds) reaching the renderer; it must be repaired or refused.
    @Test
    fun invalidReplyIsSentBackOnceWithTheExactIssuesThenAccepted() {
        val broken = Json.parseToJsonElement(heatPump).jsonObject.let { root ->
            val parts = root.getValue("parts").jsonArray.mapIndexed { i, p ->
                if (i == 2) JsonObject(p.jsonObject + ("pos" to JsonArray(listOf(3, 0.5, 0).map { JsonPrimitive(it) }))) else p
            }
            JsonObject(root + ("parts" to JsonArray(parts))).toString()
        }
        val client = Scripted("```json\n$broken\n```", heatPump)
        val result = SceneGenerator(client, heatPump).generate("how a heat pump works")
        assertIs<GenerateResult.Ok>(result)
        assertEquals(2, result.attempts)
        val repair = client.seen[1].last().content
        assertTrue("leaves the model space" in repair, "repair message names the broken rule: $repair")
    }

    // Risk: an endless repair loop that burns the user's API credit; two bad replies must end in a clear failure.
    @Test
    fun twoBadRepliesEndInFailureNotRendering() {
        val client = Scripted("not json at all", "{\"schema\": \"conceptlab/1\"}")
        val result = SceneGenerator(client, heatPump).generate("anything")
        assertIs<GenerateResult.Failed>(result)
        assertEquals(2, client.seen.size)
        assertTrue(result.issues.isNotEmpty())
    }

    // Risk: network and key errors must surface as readable messages, never a crash in the panel.
    @Test
    fun modelExceptionBecomesReadableFailure() {
        val client = ModelClient { _, _ -> throw ModelException("The API key was rejected.", 401) }
        val result = SceneGenerator(client, heatPump).generate("x")
        assertIs<GenerateResult.Failed>(result)
        assertEquals("The API key was rejected.", result.reason)
    }

    // Risk: Messages API reply parsing: text blocks joined, other block types skipped, empty reply is an error.
    @Test
    fun responseTextIsExtractedFromContentBlocks() {
        val body = """{"content":[{"type":"thinking","thinking":"hm"},{"type":"text","text":"{\"a\":"},{"type":"text","text":"1}"}],"stop_reason":"end_turn"}"""
        assertEquals("{\"a\":1}", AnthropicClient.extractText(body))
        assertFailsWith<ModelException> { AnthropicClient.extractText("""{"content":[]}""") }
    }

    // Risk: stale selection or a wrong step after navigation makes the info card describe the wrong part.
    @Test
    fun navigationClearsSelectionAndStopsAtTheEnds() {
        var s = Reducer.reduce(UiState(), Event.Open(scene))
        s = Reducer.reduce(s, Event.SelectPart("compressor"))
        assertEquals("compressor", s.selectedPart)
        s = Reducer.reduce(s, Event.Next)
        assertNull(s.selectedPart)
        assertEquals(1, s.step)
        repeat(20) { s = Reducer.reduce(s, Event.Next) }
        assertEquals(scene.steps.lastIndex, s.step)
        repeat(20) { s = Reducer.reduce(s, Event.Prev) }
        assertEquals(0, s.step)
        assertFailsWith<IllegalArgumentException> { Reducer.reduce(s, Event.SelectPart("not_a_part")) }
    }

    // Risk: a slow model answer lands after the user went back to the library and yanks them into a viewer they did not ask for.
    @Test
    fun lateLiveResultIsDroppedAfterLeavingTheLiveScreen() {
        var s = Reducer.reduce(UiState(), Event.ShowLive)
        s = Reducer.reduce(s, Event.LiveStarted("zipper"))
        s = Reducer.reduce(s, Event.Back)
        assertEquals(Screen.LIBRARY, s.screen)
        assertEquals(s, Reducer.reduce(s, Event.LiveSucceeded(scene)))
        assertEquals(s, Reducer.reduce(s, Event.LiveFailed("late")))
        var w = Reducer.reduce(Reducer.reduce(UiState(), Event.ShowLive), Event.LiveStarted("zipper"))
        w = Reducer.reduce(w, Event.LiveSucceeded(scene))
        assertEquals(Screen.VIEWER, w.screen)
    }
}
