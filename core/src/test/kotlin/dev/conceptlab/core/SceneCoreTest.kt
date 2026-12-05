package dev.conceptlab.core

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.test.fail

class SceneCoreTest {
    private val root = File(System.getProperty("conceptlab.root") ?: error("conceptlab.root not set"))

    private fun files(dir: String) = File(root, dir).listFiles { f -> f.extension == "json" }!!.sortedBy { it.name }

    // Risk: a shipped scene the validator rejects would crash the app on the judge's first tap.
    @Test
    fun everyShippedConceptParses() {
        val scenes = files("concepts")
        assertEquals(6, scenes.size, "six concepts are shipped")
        for (f in scenes) {
            val r = SceneParser.parse(f.readText())
            if (r !is ParseResult.Ok) fail("${f.name}: $r")
        }
    }

    // Risk: Kotlin and Python validators drift apart, so a model scene passes the app but fails the authoring tool (or the reverse).
    @Test
    fun everyInvalidFixtureIsRejectedWithItsCode() {
        val fixtures = files("tests/invalid")
        assertTrue(fixtures.size >= 20, "fixtures missing: ${fixtures.size}")
        for (f in fixtures) {
            val want = f.nameWithoutExtension.substringBefore("__")
            val r = SceneParser.parse(f.readText())
            if (r is ParseResult.Invalid) {
                assertTrue(r.issues.any { it.code == want }, "${f.name}: wanted $want, got ${r.issues.map { it.code }}")
            } else {
                assertTrue(want == "bad_type" && r is ParseResult.Malformed, "${f.name}: expected Invalid($want), got $r")
            }
        }
    }

    // Risk: model replies wrap JSON in prose and fences; braces inside strings must not break extraction.
    @Test
    fun extractsJsonFromChattyModelReply() {
        val reply = "Sure! Here you go:\n```json\n{\"a\": \"closing } brace in text\", \"b\": {\"c\": 1}}\n```\nHope it helps."
        assertEquals("{\"a\": \"closing } brace in text\", \"b\": {\"c\": 1}}", SceneParser.extractJson(reply))
    }

    // Risk: a truncated model reply (cut mid-object) must be reported as malformed, not crash or render half a scene.
    @Test
    fun truncatedReplyIsMalformed() {
        assertIs<ParseResult.Malformed>(SceneParser.parse("{\"schema\": \"conceptlab/1\", \"id\": \"x\""))
    }

    // Risk: the lock explainer's central claim: after the cuts lift the pins, every key/driver split sits on the shear line.
    @Test
    fun lockPinsSplitExactlyOnShearLineAtFinalStep() {
        val scene = (SceneParser.parse(File(root, "concepts/pin-tumbler-lock.json").readText()) as ParseResult.Ok).scene
        val pos = StepState.positionsAt(scene, scene.steps.lastIndex)
        val size = scene.parts.associate { it.id to it.size }
        val shearY = pos.getValue("shear")[1]
        for (i in 1..5) {
            val keyTop = pos.getValue("keypin$i")[1] + size.getValue("keypin$i")[1] / 2
            val driverBottom = pos.getValue("driver$i")[1] - size.getValue("driver$i")[1] / 2
            assertEquals(shearY, keyTop, 1e-6, "key pin $i top")
            assertEquals(shearY, driverBottom, 1e-6, "driver pin $i bottom")
        }
    }

    // Risk: going back a step must undo later moves (the engine piston), otherwise the animation shows the wrong stroke.
    @Test
    fun movesAreCumulativeAndReversible() {
        val scene = (SceneParser.parse(File(root, "concepts/four-stroke-engine.json").readText()) as ParseResult.Ok).scene
        val atIntake = StepState.positionsAt(scene, 0).getValue("piston")[1]
        val atCompression = StepState.positionsAt(scene, 1).getValue("piston")[1]
        assertTrue(atCompression > atIntake, "compression raises the piston")
        assertEquals(atIntake, StepState.positionsAt(scene, 0).getValue("piston")[1], 0.0)
    }

    // Risk: flow dots drift or jump at corners if arc-length interpolation is wrong.
    @Test
    fun flowPointAtUsesArcLength() {
        val l = listOf(listOf(0.0, 0.0, 0.0), listOf(0.3, 0.0, 0.0), listOf(0.3, 0.1, 0.0))
        assertEquals(listOf(0.2, 0.0, 0.0), FlowPath.pointAt(l, 0.5).map { Math.round(it * 1e6) / 1e6 })
        assertEquals(FlowPath.pointAt(l, 0.25), FlowPath.pointAt(l, 1.25))
    }
}
