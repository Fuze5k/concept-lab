package com.conceptlab.app

import dev.conceptlab.core.AnthropicClient
import dev.conceptlab.core.ChatMessage
import dev.conceptlab.core.ModelClient
import dev.conceptlab.core.ModelException
import dev.conceptlab.core.scene.Scene
import dev.conceptlab.core.scene.Motion
import dev.conceptlab.core.scene.Made
import dev.conceptlab.core.scene.SceneCheck
import dev.conceptlab.core.scene.SceneMaker
import dev.conceptlab.core.scene.SceneModel
import dev.conceptlab.core.scene.ScenePlayer
import dev.conceptlab.core.scene.SceneResult
import dev.conceptlab.core.shape.Gears
import dev.conceptlab.core.shape.P2
import dev.conceptlab.core.shape.Plane
import dev.conceptlab.core.shape.Shapes
import java.io.File
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.PI
import kotlin.random.Random
import org.junit.Assert.assertTrue as holds
import org.junit.Test

private fun assertTrue(ok: Boolean, what: String = "") = holds(what, ok)
private fun <T> assertEquals(want: T, got: T, what: String = "") = holds("$what: wanted $want, got $got", want == got)
private fun assertEquals(want: Double, got: Double, off: Double, what: String = "") = holds("$what: wanted $want, got $got", abs(want - got) <= off)
private fun assertEquals(want: Float, got: Float, off: Float, what: String = "") = holds("$what: wanted $want, got $got", abs(want - got) <= off)
private inline fun <reified T> assertIs(v: Any?): T = (v as? T) ?: error("wanted ${T::class.simpleName}, got $v")

class SceneTest {
    private val pump = File("../../spec/example-pump.json").readText()

    private fun faults(json: String) = (SceneCheck.read(json) as? SceneResult.Bad)?.issues?.map { "${it.path}: ${it.message}" } ?: emptyList()
    private fun model(json: String): SceneModel = when (val r = SceneCheck.read(json)) { is SceneResult.Ok -> r.model; is SceneResult.Bad -> error(r.issues.joinToString("\n")) }
    private fun String.swap(a: String, b: String): String { check(a in this) { "not in the example: $a" }; return replaceFirst(a, b) }
    private fun assertFault(json: String, vararg words: String) = faults(json).let { f -> assertTrue(f.any { line -> words.all { it in line } }, "wanted ${words.toList()} in $f") }

    // Risk: a legal wheel that cannot be built. The model would be told to repair what is not its fault (seen with 16 teeth, hole 14).
    @Test
    fun everyWheelCanBeCut() {
        for (teeth in 8..90) for (hole in listOf(0f, 6f, 14f, 22f)) {
            val r = teeth * 2.2f
            val inside = r * (1 - 2.8f / teeth)
            if (hole > inside - 4) continue
            for (line in listOf(Gears.outline(teeth, r / 1000), if (teeth <= 60) Gears.sprocket(teeth, r / 1000) else null).filterNotNull()) {
                val holes = ArrayList<List<P2>>()
                if (hole > 0) holes.add(Shapes.circle(0f, 0f, hole / 1000, 28))
                val room = inside - hole
                if (room > 14) holes.addAll(Gears.holes(if (inside > 45) 6 else 5, (hole + room * 0.53f) / 1000, min(room * 0.30f, (hole + room * 0.53f) * 0.40f) / 1000, 0.3f))
                val face = Shapes.face(line, holes, Plane.ALONG_Z, 0f, 1)
                val want = abs(Shapes.area(line)) - holes.sumOf { abs(Shapes.area(it)).toDouble() }
                assertEquals(want, area(face), want * 0.002, "teeth $teeth hole $hole")
            }
        }
    }

    // Risk: a bevel deeper than the metal is thick folds the outline over itself. A rail and a small sprocket were refused for it.
    @Test
    fun thinShapesTakeASmallerBevel() {
        val rail = listOf(-256 to 0, 40 to 0, 40 to 4, 31 to 6, 31 to 10, 40 to 12, 40 to 14, -256 to 14, -256 to 12, -247 to 10, -247 to 6, -256 to 4).map { (x, y) -> P2(x / 1000f, y / 1000f) }
        val edge = Shapes.bevel(rail, 0.0014f)
        assertTrue(edge in 0.0002f..0.0010f, "$edge")
        fun check(line: List<P2>, thick: Float, what: String) {
            val m = Shapes.plate(line, emptyList(), Plane.ALONG_Z, -thick / 2, thick / 2, 0.0014f)
            val flat = Shapes.bevel(line, 0.0014f).let { if (it > 0) Shapes.inset(line, it) else line }
            // both faces, whole and not folded
            val faces = m.indices.chunked(3).filter { t -> t.all { m.normals[it].z > 0.99f } }.sumOf { (a, b, c) -> ((m.positions[b] - m.positions[a]).cross(m.positions[c] - m.positions[a]).length() / 2).toDouble() }
            assertEquals(abs(Shapes.area(flat)).toDouble(), faces, abs(Shapes.area(flat)) * 0.01, what)
        }
        check(rail, 0.010f, "rail")
        for (teeth in 8..90) for (pitch in listOf(0.8f, 1.1f, 1.5f, 2.2f)) if (teeth * pitch >= 6f) {
            check(Gears.outline(teeth, teeth * pitch / 1000), 0.006f, "gear $teeth, $pitch")
            if (teeth <= 60) check(Gears.sprocket(teeth, teeth * pitch / 1000), 0.006f, "sprocket $teeth, $pitch")
        }
    }

    // Risk: holes anywhere in a plate; the faces must cover the plate without the holes, no more and no less.
    @Test
    fun platesWithManyHolesAreCovered() {
        val dice = Random(5)
        repeat(300) { round ->
            val outline = listOf(P2(-0.1f, -0.06f), P2(0.1f, -0.06f), P2(0.12f, 0.01f), P2(0.1f, 0.06f), P2(0f, 0.045f), P2(-0.1f, 0.06f))
            val holes = ArrayList<Triple<Float, Float, Float>>()
            repeat(12) {
                val h = Triple(dice.nextFloat() * 0.16f - 0.08f, dice.nextFloat() * 0.07f - 0.045f, 0.003f + dice.nextFloat() * 0.010f)
                if (abs(h.second) + h.third < 0.043f && holes.none { o -> kotlin.math.hypot(o.first - h.first, o.second - h.second) < o.third + h.third + 0.0005f }) holes.add(h)
            }
            val cut = holes.map { Shapes.circle(it.first, it.second, it.third, 20) }
            val want = abs(Shapes.area(outline)) - cut.sumOf { abs(Shapes.area(it)).toDouble() }
            assertEquals(want, area(Shapes.face(outline, cut, Plane.ALONG_Z, 0f, 1)), want * 0.002, "round $round, ${holes.size} holes")
        }
    }

    private fun area(m: dev.conceptlab.core.shape.Mesh) = m.indices.chunked(3).sumOf { (a, b, c) -> ((m.positions[b] - m.positions[a]).cross(m.positions[c] - m.positions[a]).length() / 2).toDouble() }

    @Test
    fun theExampleInThePromptPassesItsOwnRules() = assertEquals(emptyList(), faults(pump))

    // Risk: wheels that only look driven. 16 teeth turn 48 three times slower and the other way round.
    @Test
    fun gearsTurnByTheirTeeth() {
        val rates = model(pump).rates(0)
        assertEquals(360f, rates["pinion"])
        assertEquals(-120f, rates["big_gear"]!!, 1e-3f)
        assertEquals(360f, rates["handle_arm"], "what stands on a wheel turns with it")
    }

    // Risk: the picture that sank the first version, a rod hanging clear of its crank.
    @Test
    fun theRodStaysOnBothPinsAndThePistonInItsLine() {
        val m = model(pump)
        val rod = m.scene.parts.first { it.id == "rod" }.move as dev.conceptlab.core.scene.Motion.Rod
        var s = m.start()
        for (i in 0..200) {
            s = m.move(s, i * 0.03f, 0)
            val p = m.poses(s)[m.items.first { it.part.id == "rod" }.index]
            assertTrue((p.move * 1000f - m.point(rod.foot, s)).length() < 0.05f)
            assertTrue((p.at(dev.conceptlab.core.shape.V3(0f, 0.172f, 0f)) * 1000f - m.point(rod.head, s)).length() < 0.6f, "at u ${i * 0.03f}")
            assertEquals(0f, m.point(dev.conceptlab.core.scene.Point("piston"), s).x, 1e-3f)
        }
    }

    @Test
    fun wrongMechanicsAreNamed() {
        assertFault(pump.swap("\"teeth\": 48, \"r\": 81", "\"teeth\": 48, \"r\": 75"), "big_gear", "102.0 mm")
        assertFault(pump.swap("\"teeth\": 48", "\"teeth\": 40"), "big_gear", "teeth do not fit")
        assertFault(pump.swap("\"length\": 190", "\"length\": 150"), "rod")
        assertFault(pump.swap("\"part\": \"piston\", \"at\": [0, 18, 0]", "\"part\": \"foot\", \"at\": [0, 40, 0]"), "rod cannot stretch")
        assertFault(pump.swap("[0, 330, -20]", "[0, 330, 80]"), "wheel_axle", "hangs in the air")
        assertFault(pump.swap("\"at\": [0, 140, 0]", "\"at\": [0, 140, 0], \"on\": \"nobody\""), "nobody")
    }

    @Test
    fun oneReplyShowsAllItsFaults() {
        val f = faults(pump.swap("\"finish\": \"iron\"", "\"finish\": \"chrome\"").swap("\"type\": \"ball\", \"r\": 9", "\"type\": \"sphere\", \"r\": 9"))
        assertEquals(2, f.size, f.toString())
    }

    // Risk: anything a model may write reaching the renderer as a crash instead of a list of faults.
    @Test
    fun brokenRepliesNeverThrow() {
        val dice = Random(9)
        repeat(400) {
            val at = dice.nextInt(pump.length - 1)
            val cut = when (it % 4) { 0 -> pump.take(at); 1 -> pump.removeRange(at, min(pump.length, at + 1 + dice.nextInt(30))); 2 -> pump.replaceRange(at, at + 1, "-9"); else -> pump.replaceRange(at, at + 1, "[]") }
            SceneCheck.read(cut)
        }
        // two parts that hang on each other
        assertFault(pump.swap("\"on\": \"pinion\", \"at\": [0, 0, 11]", "\"on\": \"handle_grip\", \"at\": [0, 0, 11]").swap("\"on\": \"pinion\", \"at\": [52, 0, 12]", "\"on\": \"handle_arm\", \"at\": [52, 0, 12]"), "circle")
    }

    private fun sample(name: String) = model(listOf("concepts", "spec/replies").map { File("../../$it/$name.json") }.first(File::exists).readText())

    // Risk: a change to the program that quietly breaks what Claude has written. Every reply it ever gave has to pass as it came.
    @Test
    fun everyRecordedReplyIsBuilt() {
        val all = listOf("concepts", "spec/replies").flatMap { File("../../$it").listFiles()!!.toList() }.filter { it.extension == "json" }
        assertTrue(all.size >= 11, "${all.size}")
        for (f in all) model(f.readText()).let { m -> assertTrue(m.triangles in 1000..90_000, f.name); m.scene.parts.forEach { p -> m.meshOrNull(p) } }
    }

    // Risk: rollers that ride on the tips of the teeth. In every gear, however long it has run, each roller on a wheel lies in a gap.
    @Test
    fun rollersLieInTheGaps() {
        val m = sample("bicycle")
        var s = m.start()
        for (step in listOf(0, 1, 2, 3, 0)) for (i in 1..40) {
            s = m.move(s, s.u + 0.037f, step)
            val poses = m.poses(s)
            for (p in m.scene.parts.filter { it.shape is dev.conceptlab.core.scene.Form.Chain && m.shown(it, step) }) for (w in m.around(p)) {
                val at = poses[m.items.first { it.part.id == w }.index]
                val r = m.radius(w) / 1000
                val loop = m.loop(p)
                for (l in loop.poses(m.run(p, s))) {
                    // the roller sits at the start of its link
                    val roller = l.at(dev.conceptlab.core.shape.V3(-loop.pitch / 2, 0f, 0f)) - at.move
                    if (abs(kotlin.math.hypot(roller.x, roller.y) - r) > 1e-5f) continue
                    val turn = kotlin.math.atan2(roller.y, roller.x) - 2 * kotlin.math.atan2(at.turn.z, at.turn.w)
                    val tooth = 2 * PI.toFloat() / m.teeth(w)
                    val off = abs(turn / tooth - Math.round(turn / tooth))
                    assertTrue(off < 0.16f, "step $step $w: a roller stands $off of a tooth beside its gap")
                }
            }
        }
    }

    // Risk: the hand moves the wrong way or too far. A quarter turn of any wheel has to turn that wheel by a quarter.
    @Test
    fun anyWheelFollowsTheHand() {
        val m = sample("bicycle")
        for (part in listOf("crank", "tyre", "cog_16")) {
            val p = ScenePlayer(m)
            val c = m.centre(part)
            p.grab(part, c + dev.conceptlab.core.shape.V3(0f, 100f, 0f))
            for (i in 1..30) (PI.toFloat() / 2 * i / 30).let { a -> p.pull(c + dev.conceptlab.core.shape.V3(100 * kotlin.math.sin(a), 100 * kotlin.math.cos(a), 0f)) }
            repeat(200) { p.advance(0.016f) }
            assertEquals(90f, p.state.u * m.rates(0)[part]!!, 0.5f, part)
            assertTrue(!p.fresh)
        }
    }

    @Test
    fun theSlideFollowsTheHandAndEveryStepRunsItsStretch() {
        val m = sample("zipper-first")
        val p = ScenePlayer(m)
        p.grab("pull", dev.conceptlab.core.shape.V3(0f, 0f, 0f))
        p.pull(dev.conceptlab.core.shape.V3(0f, m.scene.drive.distance / 2, 0f))
        repeat(200) { p.advance(0.016f) }
        assertEquals(0.5f, p.state.u, 0.01f)
        p.pull(dev.conceptlab.core.shape.V3(0f, 5000f, 0f))
        repeat(200) { p.advance(0.016f) }
        assertEquals(1f, p.state.u, 0.01f, "it stops at the end")
        p.letGo()
        p.runOrStop()
        for (step in m.scene.steps.indices) {
            p.go(step)
            val (from, to) = m.scene.steps[step].play!!
            val seen = List(1500) { p.advance(0.016f); p.state.u }
            assertTrue(seen.any { abs(it - from) < 0.01f } && seen.any { abs(it - to) < 0.01f }, "step $step")
        }
    }

    /** A server that answers once, on this machine. */
    private fun served(status: Int, body: String, ask: (AnthropicClient) -> Unit): String {
        var got = ""
        java.net.ServerSocket(0, 1, java.net.InetAddress.getByName("127.0.0.1")).use { server ->
            val answering = kotlin.concurrent.thread {
                server.accept().use { c ->
                    val input = c.getInputStream().bufferedReader()
                    val head = generateSequence { input.readLine().takeIf { it.isNotEmpty() } }.toList()
                    val size = head.first { it.startsWith("content-length", true) }.substringAfter(':').trim().toInt()
                    val text = CharArray(size).also { var n = 0; while (n < size) n += input.read(it, n, size - n) }
                    got = head.first { it.startsWith("x-api-key", true) }.substringAfter(':').trim() + "\n" + String(text)
                    c.getOutputStream().run { write("HTTP/1.1 $status X\r\ncontent-length: ${body.length}\r\nconnection: close\r\n\r\n$body".toByteArray()); flush() }
                }
            }
            ask(AnthropicClient("k", endpoint = "http://127.0.0.1:${server.localPort}/"))
            answering.join()
        }
        return got
    }

    private fun stream(vararg text: String, stop: String? = "end_turn") = buildString {
        append("event: message_start\ndata: {\"type\":\"message_start\",\"message\":{\"id\":\"m\"}}\n\nevent: ping\ndata: {\"type\":\"ping\"}\n\n")
        append("event: content_block_delta\ndata: {\"type\":\"content_block_delta\",\"index\":0,\"delta\":{\"type\":\"signature_delta\",\"signature\":\"zzz\"}}\n\n")
        for (t in text) append("event: content_block_delta\ndata: {\"type\":\"content_block_delta\",\"index\":1,\"delta\":{\"type\":\"text_delta\",\"text\":\"$t\"}}\n\n")
        if (stop != null) append("event: message_delta\ndata: {\"type\":\"message_delta\",\"delta\":{\"stop_reason\":\"$stop\"}}\n\nevent: message_stop\ndata: {\"type\":\"message_stop\"}\n\n")
    }

    // Risk: thinking read as an answer, or half an answer taken for a whole one.
    @Test
    fun theStreamIsReadToItsEnd() {
        val request = served(200, stream("{\\\"a\\\":", "1}")) { assertEquals("{\"a\":1}", it.complete("s", listOf(ChatMessage("user", "Topic: x")))) }
        assertTrue(request.startsWith("k\n") && "claude-sonnet-5-6" in request && "\"stream\":true" in request && "\"effort\":\"high\"" in request, request)
        fun why(status: Int, body: String): String { var m = ""; served(status, body) { m = try { it.complete("s", emptyList()) } catch (e: ModelException) { "failed: ${e.message}" } }; return m }
        assertTrue("too long" in why(200, stream("{", stop = "max_tokens")))
        assertTrue("broke" in why(200, stream("{", stop = null)))
        assertTrue("would not" in why(200, stream(stop = "refusal")))
        assertTrue("rejected" in why(401, "{\"error\":{\"message\":\"invalid x-api-key\"}}"))
        assertTrue("busy" in why(529, "overloaded"))
    }

    // Risk: a mistyped key ends up in an error, or a stopped request goes on and costs money.
    @Test
    fun aBadKeyStaysSecretAndAStoppedRequestIsNotSent() {
        fun why(c: AnthropicClient) = try { c.complete("s", emptyList()) } catch (e: ModelException) { e.message.orEmpty() }
        for (key in listOf("sk-ant-\u0430bc", "sk-ant-a\nb")) why(AnthropicClient(key, endpoint = "http://127.0.0.1:9/")).let { assertTrue("not a whole API key" in it && "sk-ant" !in it, it) }
        assertEquals("Stopped.", why(AnthropicClient("k", endpoint = "http://127.0.0.1:9/").also { it.cancel() }))
        // stopped in the middle: the waiting call comes back at once, and no correction is asked for
        java.net.ServerSocket(0, 1, java.net.InetAddress.getByName("127.0.0.1")).use { server ->
            val c = AnthropicClient("k", endpoint = "http://127.0.0.1:${server.localPort}/")
            var calls = 0
            var made: Made? = null
            val asks = kotlin.concurrent.thread { made = SceneMaker(object : ModelClient { override fun complete(system: String, messages: List<ChatMessage>): String { calls++; return c.complete(system, messages) } }, "s").make("x") }
            server.accept().use { Thread.sleep(200); c.cancel(); asks.join(5000) }
            assertTrue((made as? Made.Failed)?.reason == "Stopped." && calls == 1, "$made $calls")
        }
    }

    // Risk: the machine stands still at first, a step comes before the whole, or blood flows through a heart that stands.
    @Test
    fun theWholeRunsFirstAndFlowsOnlyWhileItMoves() {
        val p = ScenePlayer(sample("zipper"))
        assertTrue(p.whole)
        var low = 1f
        var high = 0f
        repeat(3000) { p.advance(0.016f); low = minOf(low, p.state.u); high = maxOf(high, p.state.u) }
        assertTrue(low < 0.01f && high > 0.99f, "all its way: $low to $high")
        p.go(0); assertTrue(!p.whole); p.all(); assertTrue(p.whole && p.step == 0)
        val h = ScenePlayer(model(pump))
        repeat(100) { h.advance(0.016f) }
        assertTrue(h.flowed > 0.5f)
        h.runOrStop(); repeat(2000) { h.advance(0.016f) }
        val still = h.flowed
        repeat(100) { h.advance(0.016f) }
        assertEquals(still, h.flowed)
    }

    // Risk: the light shows a wrong way of the force. It has to start in the hand and end at what is driven last.
    @Test
    fun theLightFollowsTheForce() {
        val p = model(pump).force
        assertEquals(0, p["pinion"]); assertEquals(1, p["big_gear"]); assertEquals(1, p["pin"], "it stands on the big gear")
        assertTrue(p["piston"]!! in 2..3 && p["rod"]!! in 2..3, p.toString())
        assertTrue("post" !in p && "cylinder" !in p, "what stands still has no force to pass on")
        val b = sample("bicycle").force
        assertEquals(0, b["crank"]); assertEquals(0, b["ring_32"]); assertEquals(1, b["chain_mid"]); assertEquals(2, b["hub"]); assertEquals(2, b["tyre"])
        // a wheel that a rod turns comes after its rod; parts with a timetable of their own come last
        val s = sample("steam-first").force
        assertTrue(s["coupling_rod"]!! < s["rear_wheel"]!! && s["main_rod"]!! < s["crosshead"]!!, s.toString())
        val h = sample("heart-first").force
        assertTrue(h["ball_red"]!! > h["piston_red"]!! && h["flap_blue"]!! > h["piston_blue"]!!, h.toString())
        val z = sample("zipper-first").force
        assertTrue(z.values.toSet().size in 3..7, z.toString())
        val player = ScenePlayer(sample("bicycle"))
        val c = player.model.centre("crank")
        player.grab("crank", c + dev.conceptlab.core.shape.V3(0f, 80f, 0f))
        for (i in 1..80) { (2 * PI.toFloat() * i / 80).let { a -> player.pull(c + dev.conceptlab.core.shape.V3(80 * kotlin.math.sin(a), 80 * kotlin.math.cos(a), 0f)) }; player.advance(0.016f) }
        assertTrue(player.following, "after most of a turn the light goes")
        repeat(400) { player.advance(0.016f) }
        assertTrue(!player.following, "and ends")
    }

    // Risk: two gears that touch and turn by two timetables of their own pass as a mechanism, or a gear that lies flat tumbles.
    @Test
    fun gearsThatTouchRunTogetherWhereverTheirAxlePoints() {
        val box = File("../../spec/measured/gearbox-2.json").readText()
        assertTrue(SceneCheck.read(box) is SceneResult.Ok)
        // the lay shaft a tenth faster than its gears allow
        val parts = kotlinx.serialization.json.Json.decodeFromString(Scene.serializer(), box)
        val wrong = parts.copy(parts = parts.parts.map { p -> if (p.id != "lay_shaft") p else p.copy(move = when (val m = p.move) {
            is Motion.Keys -> m.copy(keys = m.keys.map { k -> k.copy(turn = k.turn.map { it * 1.1f }) })
            is Motion.Turns -> m.copy(degrees = m.degrees * 1.1f)
            else -> m
        }) })
        val said = (SceneCheck.read(kotlinx.serialization.json.Json.encodeToString(Scene.serializer(), wrong)) as SceneResult.Bad).issues
        assertTrue(said.any { it.code == "gears" && "do not run together" in it.message }, said.toString())
        // the windmill's gears lie flat: they stay flat, and their teeth go the same way where they meet
        val mill = model(File("../../spec/measured/windmill-1.json").readText())
        var state = mill.start()
        val nut = mill.items.first { it.part.id == "stone_nut" }.index
        for (n in 1..50) { state = mill.move(state, n * 0.03f, 0); val up = mill.poses(state)[nut].turn.turn(dev.conceptlab.core.shape.V3(0f, 0f, 1f)); assertTrue(kotlin.math.abs(up.y) > 0.999f, "$n $up") }
    }

    // Risk: a sound at a moment when its part stands still, one that is heard twice or not at all, or on the way back.
    @Test
    fun aMachineIsHeardWhenItsPartsMove() {
        fun with(sounds: String) = pump.replaceFirst("\"parts\":", "\"sounds\": [$sounds],\n \"parts\":")
        assertFault(with("""{"part": "piston", "u": 0.5, "play": "H9", "every": 1}"""), "note from")
        assertFault(with("""{"part": "post", "u": 0.5, "play": "knock", "every": 1}"""), "does not move")
        assertFault(with("""{"part": "nobody", "u": 0.5, "play": "knock", "every": 1}"""), "there is no part")
        val m = model(with("""{"part": "piston", "u": 0.75, "play": "F#5", "every": 3}, {"part": "pinion", "u": 0.25, "play": "Bb4", "every": 1}"""))
        assertEquals(listOf(78, 70), m.scene.sounds.map { it.note })
        val p = ScenePlayer(m)
        val heard = ArrayList<Int>()
        while (p.state.u < 6f) { p.advance(0.016f); p.drainVoices().forEach { heard.add(it.note!!) } }
        assertEquals(2, heard.count { it == 78 }, "once in three turns"); assertEquals(6, heard.count { it == 70 }, "once a turn")
    }

    // Risk: right machines refused for being unusual: a cylinder that lies on its side, a chain whose first wheel turns to and fro.
    @Test
    fun unusualMachinesAreUnderstood() {
        val dir = File("../../spec/replies")
        val text = File("../../spec/replies/steam-first.json").readText()
        val steam = model(text)
        assertTrue(steam.scene.parts.any { it.inside == "cylinder" })
        assertFault(text.swap("[[5, 0], [36, 0], [36, 94], [0, 94], [0, 88], [30, 88]", "[[5, 0], [36, 0], [36, 44], [0, 44], [0, 38], [30, 38]"), "stay inside")
        val d = model(File(dir, "differential.json").readText())
        val turned = d.turned(0, 0f, 1f)
        assertEquals(turned.getValue("r_low"), turned.getValue("rw_spr"), 0.1f, "the chain hands the turn on")
        assertTrue(abs(turned.getValue("r_low") - turned.getValue("l_low")) > 30f, "in the bend the wheels differ")
    }

    private class Scripted(private vararg val replies: String) : ModelClient {
        val seen = ArrayList<List<ChatMessage>>()
        override fun complete(system: String, messages: List<ChatMessage>): String { seen += messages.toList(); return replies[seen.size - 1] }
    }

    // Risk: an endless loop on the player's own key, or a broken model on the table.
    @Test
    fun faultsGoBackAndTheLoopEnds() {
        val bad = pump.swap("\"teeth\": 48", "\"teeth\": 40")
        val client = Scripted(bad, "```json\n$pump\n```")
        assertEquals(2, assertIs<Made.Ok>(SceneMaker(client, "").make("a pump")).attempts)
        assertTrue("teeth do not fit" in client.seen[1].last().content)
        val never = Scripted(bad, bad, bad)
        assertIs<Made.Failed>(SceneMaker(never, "").make("a pump"))
        assertEquals(3, never.seen.size)
    }
}
