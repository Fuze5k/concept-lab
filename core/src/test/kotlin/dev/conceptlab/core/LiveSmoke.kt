package dev.conceptlab.core

import java.io.File
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** Manual live check, run with `gradle liveSmoke -Ptopic="a;b"` and ANTHROPIC_API_KEY in the environment. Not a unit test. */
fun main(args: Array<String>) {
    val key = System.getenv("ANTHROPIC_API_KEY") ?: error("ANTHROPIC_API_KEY is not set")
    val root = File(System.getProperty("conceptlab.root") ?: error("conceptlab.root not set"))
    val example = File(root, "concepts/heat-pump.json").readText()
    val out = File(root, "core/build/live").also { it.mkdirs() }
    val gen = SceneGenerator(AnthropicClient(key), example)
    for (topic in args) {
        val t0 = System.currentTimeMillis()
        when (val r = gen.generate(topic)) {
            is GenerateResult.Ok -> {
                val f = File(out, "${r.scene.id}.json")
                f.writeText(Json { prettyPrint = true }.encodeToString(r.scene))
                println("OK   '$topic' -> ${r.scene.id}: ${r.scene.parts.size} parts, ${r.scene.flows.size} flows, ${r.scene.steps.size} steps, attempts=${r.attempts}, ${(System.currentTimeMillis() - t0) / 1000}s -> ${f.path}")
            }
            is GenerateResult.Failed -> {
                println("FAIL '$topic': ${r.reason}")
                r.issues.take(8).forEach { println("   [${it.code}] ${it.path}: ${it.message}") }
            }
        }
    }
}
