package dev.conceptlab.core.scene

import dev.conceptlab.core.ChatMessage
import dev.conceptlab.core.ModelClient
import dev.conceptlab.core.ModelException

/** What the app asks a frontier model. The format's own specification is part of the prompt, so the two cannot drift apart. */
object ScenePrompt {
    const val MAX_TOPIC = 160

    fun system(format: String, example: String) = """
You build cut-away models that show a person how a thing works. The person stands in front of your model in a headset and moves it by hand.
Reply with ONE JSON object in the format below and nothing else: no markdown, no remarks.

How a good model comes about:
- Find the one motion that explains the thing, and let the player's hand cause it. Everything else follows from it.
- Show the real mechanism, true to its proportions where they matter, enlarged as much as the space allows. Leave out what does not explain.
- 12 to 30 parts with real outlines: wheels with teeth, levers with a shape, housings sawn open. A grey box explains nothing.
- It stands on a table beside a lock, an engine and a watch made by hand of brass, steel, copper and dark wood. Make it their equal: metals first,
  one enamel colour for the part that matters most, turned columns and shaped brackets instead of bars, axles with visible ends.
- Join what belongs together: one long curved plate or tube, not a row of straight pieces. Draw curves with enough points, or set smooth.
- When the player has moved the machine, the app sends a light along the force: from the part in his hand through every part that a motion or `on`
  connects with it. Let each moving part be driven by the one that really drives it.
- Work out the coordinates before you write them: centre distances of wheels, rod lengths, how far a slider travels. The numbers are checked.
- Look at it from the front in your mind: what matters is not hidden behind something else; things in front have a larger z. The player stands
  there and looks slightly down.
- If the thing is made to be heard, let it be heard. Otherwise a click or a knock where parts really meet, seldom.
- Texts: short, plain, correct. Say what the eye should follow. No brand names, no people.
- If the topic is not a mechanism, choose the closest mechanism that explains it. Nothing dangerous.

$format

# A complete example for another topic
$example
""".trimIndent()

    fun ask(topic: String) = "Topic: ${topic.trim()}"

    fun repair(issues: List<Issue>): String = "The program found these faults. Correct every one, keep what was good, and reply with only the whole corrected JSON object:\n" +
        issues.take(14).joinToString("\n") { "- ${it.path}: ${it.message}" }
}

sealed interface Made {
    /** [text] is the answer as it came. */
    data class Ok(val scene: Scene, val model: SceneModel, val attempts: Int, val text: String) : Made
    data class Failed(val reason: String, val issues: List<Issue>) : Made
}

/** Asks, checks, sends the faults back, at most [repairs] times. A scene that never passes is reported and never becomes a machine to work with. */
class SceneMaker(private val client: ModelClient, private val system: String, private val repairs: Int = 2) {
    fun make(topic: String, progress: (attempt: Int, refused: SceneResult.Bad?) -> Unit = { _, _ -> }): Made {
        val clean = topic.trim()
        if (clean.isEmpty()) return Made.Failed("Type something you want to understand.", emptyList())
        if (clean.length > ScenePrompt.MAX_TOPIC) return Made.Failed("Keep the topic under ${ScenePrompt.MAX_TOPIC} characters.", emptyList())
        val talk = mutableListOf(ChatMessage("user", ScenePrompt.ask(clean)))
        var refused: SceneResult.Bad? = null
        for (attempt in 1..repairs + 1) {
            progress(attempt, refused)
            val reply = try { client.complete(system, talk) } catch (e: ModelException) { return Made.Failed(e.message ?: "The model request failed.", refused?.issues.orEmpty()) }
            when (val r = SceneCheck.read(reply)) {
                is SceneResult.Ok -> return Made.Ok(r.scene, r.model, attempt, reply)
                is SceneResult.Bad -> { refused = r; talk += ChatMessage("assistant", reply); talk += ChatMessage("user", ScenePrompt.repair(r.issues)) }
            }
        }
        return Made.Failed("Claude's machine would not have worked, not even after two corrections. So it was not built.", refused?.issues.orEmpty())
    }
}
