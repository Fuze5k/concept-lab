package dev.conceptlab.core.scene

import dev.conceptlab.core.shape.Pose
import dev.conceptlab.core.shape.V3
import kotlin.math.abs
import kotlin.math.max
import kotlinx.serialization.DeserializationStrategy
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

/** One fault: where, and what to do about it, in words that go back to the model. */
data class Issue(val code: String, val path: String, val message: String) {
    /** The part to blame, if it is one. */
    val part: String? get() = path.takeIf { it.startsWith("part ") }?.removePrefix("part ")

    /** The same for the player, without numbers. */
    val plain: String get() = when (code) {
        "gears" -> "two gears do not mesh"
        "chain" -> "a chain does not fit its wheels"
        "rod" -> "a rod would have to stretch"
        "reach" -> "a link is too short for the way its pin goes"
        "inside" -> "a part would leave its housing"
        "drive" -> "nothing moves under the hand"
        "sound" -> "something would sound without moving"
        "size" -> "it has too many parts"
        "floating" -> "a part hangs in the air"
        "space" -> "it is too large for the table"
        "shape" -> "a part has a shape that cannot be cut"
        else -> "the plan has mistakes in it"
    }
}

sealed interface SceneResult {
    data class Ok(val scene: Scene, val model: SceneModel) : SceneResult
    /** [issues] are written so that they can go back to the model as they are. [model] is there when only the mechanics are wrong: it can be looked at. */
    data class Bad(val issues: List<Issue>, val model: SceneModel? = null) : SceneResult
}

/**
 * The only way from a model's answer to the table. First the form: every part, step and flow is read on its own, so that all mistakes are
 * found at once. Then the mechanics: gears have to mesh, chains to fit, rods to keep their length, and nothing may hang in the air.
 */
object SceneCheck {
    const val FORMAT = "conceptlab/2"
    private val json = Json { ignoreUnknownKeys = false }
    private val id = Regex("^[a-z][a-z0-9_]{0,31}$")
    private val color = Regex("^#[0-9A-Fa-f]{6}$")
    private const val WIDE = 260f
    private const val HIGH = 460f
    private const val DEEP = 120f
    private const val MAX_ITEMS = 170
    private const val MAX_TRIANGLES = 90_000

    fun read(raw: String): SceneResult {
        val text = jsonIn(raw) ?: return SceneResult.Bad(listOf(Issue("malformed", "$", "the reply holds no complete JSON object")))
        val root = try { json.parseToJsonElement(text) } catch (e: SerializationException) {
            return SceneResult.Bad(listOf(Issue("malformed", "$", "not valid JSON: ${short(e)}")))
        } as? JsonObject ?: return SceneResult.Bad(listOf(Issue("malformed", "$", "the reply must be one JSON object")))
        val bad = ArrayList<Issue>()
        for ((name, kind) in listOf("parts" to ScenePart.serializer(), "steps" to SceneStep.serializer(), "flows" to SceneFlow.serializer(), "sounds" to Sounding.serializer())) each(root[name], name, kind, bad)
        if (bad.isNotEmpty()) return SceneResult.Bad(bad)
        val scene = try { json.decodeFromJsonElement(Scene.serializer(), root) } catch (e: SerializationException) {
            return SceneResult.Bad(listOf(Issue("form", "$", short(e))))
        } catch (e: IllegalArgumentException) { return SceneResult.Bad(listOf(Issue("form", "$", short(e)))) }
        form(scene, bad)
        if (bad.isNotEmpty()) return SceneResult.Bad(bad)
        return try {
            val model = SceneModel(scene)
            for (p in scene.parts) if (p.shape !is Form.Chain && p.shape !is Form.Band) try { model.mesh(p) } catch (e: RuntimeException) {
                bad += Issue("shape", name(p), "this shape cannot be made: ${short(e)}. An outline must not cross or touch itself, and holes must lie inside it, apart from each other")
            }
            if (bad.isNotEmpty()) return SceneResult.Bad(bad)
            mechanics(model, bad)
            if (bad.isNotEmpty()) SceneResult.Bad(bad, model) else SceneResult.Ok(scene, model)
        } catch (e: RuntimeException) {
            // a shape the workshop cannot make, for example an outline that crosses itself
            SceneResult.Bad(bad + Issue("shape", "$", "the scene cannot be built: ${short(e)}"))
        }
    }

    /** The first complete `{...}` in a reply, whatever stands around it. */
    private fun jsonIn(raw: String): String? {
        val start = raw.indexOf('{')
        if (start < 0) return null
        var depth = 0
        var inside = false
        var escaped = false
        for (i in start until raw.length) when {
            escaped -> escaped = false
            inside -> when (raw[i]) { '\\' -> escaped = true; '"' -> inside = false }
            raw[i] == '"' -> inside = true
            raw[i] == '{' -> depth++
            raw[i] == '}' -> if (--depth == 0) return raw.substring(start, i + 1)
        }
        return null
    }

    private fun short(e: Exception) = (e.message ?: e.javaClass.simpleName).lineSequence().first().replace("dev.conceptlab.core.scene.", "").take(220)

    private fun <T> each(list: JsonElement?, name: String, kind: DeserializationStrategy<T>, bad: MutableList<Issue>) {
        if (list == null) return
        if (list !is JsonArray) { bad += Issue("form", "$.$name", "$name must be a list"); return }
        list.forEachIndexed { i, e -> try { json.decodeFromJsonElement(kind, e) } catch (x: IllegalArgumentException) { bad += Issue("form", "$.$name[$i]", short(x)) } }
    }

    // ---- form ----

    private fun form(s: Scene, bad: MutableList<Issue>) {
        fun say(at: String, what: String) { bad += Issue("rule", at, what) }
        fun words(v: String, max: Int, at: String) { if (v.isBlank() || v.length > max) say(at, "must be 1 to $max characters, is ${v.length}") }
        if (s.format != FORMAT) say("$.format", "must be \"$FORMAT\"")
        words(s.title, 40, "$.title"); words(s.question, 60, "$.question"); words(s.summary, 200, "$.summary")
        if (s.parts.size !in 4..40) say("$.parts", "needs 4 to 40 parts, has ${s.parts.size}")
        if (s.steps.size !in 3..6) say("$.steps", "needs 3 to 6 steps, has ${s.steps.size}")
        if (s.flows.size > 8) say("$.flows", "at most 8 flows")
        val ids = s.parts.map { it.id }
        ids.groupBy { it }.filter { it.value.size > 1 }.keys.forEach { say("$.parts", "the id \"$it\" is used twice") }
        val known = ids.toSet()
        fun ref(v: String, at: String) { if (v !in known) say(at, "there is no part \"$v\"") }
        fun three(v: List<Float>, at: String, limit: Float = 600f) { if (v.size != 3 || v.any { !it.isFinite() || abs(it) > limit }) say(at, "must be 3 numbers between -${limit.toInt()} and ${limit.toInt()}") }
        fun two(v: List<List<Float>>, at: String, least: Int, most: Int) { if (v.size !in least..most || v.any { p -> p.size != 2 || p.any { !it.isFinite() || abs(it) > 600f } }) say(at, "must be $least to $most points of 2 numbers") }
        fun size(v: Float, from: Float, to: Float, at: String) { if (!v.isFinite() || v < from || v > to) say(at, "must be $from to $to, is $v") }
        fun rgb(v: String?, at: String, need: Boolean) { if (v == null) { if (need) say(at, "this finish needs a color") } else if (!color.matches(v)) say(at, "color must be #RRGGBB") }

        ref(s.drive.part, "$.drive.part"); size(s.drive.seconds, 1f, 20f, "$.drive.seconds")
        if (s.drive.kind == DriveKind.SLIDE) size(abs(s.drive.distance), 20f, 400f, "$.drive.distance")
        s.parts.forEachIndexed { i, p ->
            val at = "$.parts[$i] (${p.id})"
            if (!id.matches(p.id)) say(at, "id must be lowercase letters, digits and _")
            words(p.name, 40, "$at.name"); words(p.info, 200, "$at.info")
            three(p.at, "$at.at"); three(p.turn, "$at.turn", 360f)
            rgb(p.color, "$at.color", p.finish in listOf(Coat.ENAMEL, Coat.CLOTH, Coat.GLASS, Coat.LIGHT))
            p.on?.let { ref(it, "$at.on"); if (it == p.id) say("$at.on", "a part cannot stand on itself") }
            p.inside?.let { ref(it, "$at.inside"); if (it in known && s.parts.first { x -> x.id == it }.shape !is Form.Shell) say("$at.inside", "\"$it\" is not a shell") }
            p.only?.let { o -> if (o.isEmpty() || o.any { it !in 1..s.steps.size }) say("$at.only", "step numbers from 1 to ${s.steps.size}") }
            p.copies?.let { c -> size(c.count.toFloat(), 2f, 60f, "$at.copies.count"); three(c.step, "$at.copies.step"); if (c.ring == null && c.step.all { it == 0f }) say("$at.copies", "needs a step or a ring") }
            when (val f = p.shape) {
                is Form.Block -> { three(f.size, "$at.size"); f.size.forEach { size(it, 0.8f, 520f, "$at.size") } }
                is Form.Turned -> { two(f.profile, "$at.profile", 2, 40); if (f.profile.any { it.size == 2 && it[0] < 0f }) say("$at.profile", "a radius cannot be negative")
                    if (f.profile.all { it.size == 2 } && f.profile.last()[1] <= f.profile.first()[1]) say("$at.profile", "must run from the bottom to the top") }
                is Form.Shell -> { two(f.section, "$at.section", 3, 40); size(f.open, 0f, 270f, "$at.open"); if (f.section.any { it.size == 2 && it[0] < 0f }) say("$at.section", "a radius cannot be negative") }
                is Form.Plate -> { two(f.outline, "$at.outline", 3, 80); size(f.thick, 0.8f, 200f, "$at.thick"); f.holes.forEach { if (it.at.size != 2) say("$at.holes", "a hole needs at: [x, y]"); size(it.r, 0.5f, 200f, "$at.holes.r") } }
                is Form.Disc -> { size(f.r, 1f, 220f, "$at.r"); size(f.thick, 0.8f, 220f, "$at.thick"); if (f.hole >= f.r) say("$at.hole", "larger than the disc") }
                is Form.Tube -> { if (f.path.size !in 2..40 || f.path.any { it.size != 3 }) say("$at.path", "must be 2 to 40 points of 3 numbers"); size(f.r, 0.5f, 60f, "$at.r") }
                is Form.Spring -> { size(f.r, 2f, 100f, "$at.r"); size(f.wire, 0.6f, 12f, "$at.wire"); size(f.turns, 2f, 20f, "$at.turns"); size(f.length, 6f, 400f, "$at.length") }
                is Form.Ball -> size(f.r, 1f, 120f, "$at.r")
                is Form.Gear -> { size(f.teeth.toFloat(), 8f, 90f, "$at.teeth"); size(f.r, 6f, 200f, "$at.r"); size(f.thick, 2f, 60f, "$at.thick") }
                is Form.Sprocket -> { size(f.teeth.toFloat(), 8f, 60f, "$at.teeth"); size(f.r, 6f, 200f, "$at.r"); size(f.thick, 1.5f, 20f, "$at.thick") }
                is Form.Chain -> { if (f.around.size !in 2..4) say("$at.around", "2 to 4 sprockets"); f.around.forEach { w -> ref(w, "$at.around"); if (w in known && s.parts.first { it.id == w }.shape !is Form.Sprocket) say("$at.around", "\"$w\" is not a sprocket") } }
                is Form.Band -> { size(f.width, 2f, 60f, "$at.width"); if (f.around.size !in 2..4) say("$at.around", "2 to 4 discs"); f.around.forEach { w -> ref(w, "$at.around"); if (w in known && s.parts.first { it.id == w }.shape !is Form.Disc) say("$at.around", "\"$w\" is not a disc") } }
            }
            if ((p.shape is Form.Chain || p.shape is Form.Band) && (p.on != null || p.move != null || p.at.any { it != 0f } || p.copies != null)) say(at, "a chain or belt takes its place from its wheels: leave out at, on, move and copies")
            when (val m = p.move) {
                null, is Motion.Turns -> Unit
                is Motion.Meshed -> { ref(m.with, "$at.move.with"); if (p.shape !is Form.Gear || (m.with in known && s.parts.first { it.id == m.with }.shape !is Form.Gear)) say("$at.move", "only a gear can mesh with a gear") }
                is Motion.Chained -> { if (m.by.isEmpty()) say("$at.move.by", "names no chain"); m.by.forEach { c -> ref(c, "$at.move.by"); if (c in known && s.parts.first { it.id == c }.shape.let { it !is Form.Chain && it !is Form.Band }) say("$at.move.by", "\"$c\" is not a chain or belt") } }
                is Motion.Swings -> size(m.every, 0.05f, 100f, "$at.move.every")
                is Motion.Keys -> { if (m.keys.size !in 2..24) say("$at.move.keys", "2 to 24 keys, has ${m.keys.size}"); if (m.keys.zipWithNext().any { (a, b) -> b.u <= a.u }) say("$at.move.keys", "u has to grow from key to key")
                    m.keys.forEach { three(it.move, "$at.move.keys.move"); three(it.turn, "$at.move.keys.turn", 3600f) }
                    if (m.every > 0f && (m.keys.first().u != 0f || abs(m.keys.last().u - m.every) > 1e-3f)) say("$at.move.keys", "with every, the first key is at u 0 and the last at u = every") }
                is Motion.Rod -> { ref(m.foot.part, "$at.move.foot"); ref(m.head.part, "$at.move.head"); three(m.foot.at, "$at.move.foot.at"); three(m.head.at, "$at.move.head.at"); if (p.on != null) say("$at.on", "a rod is held by its two ends: leave out on") }
                is Motion.Pushed -> { ref(m.by.part, "$at.move.by"); three(m.by.at, "$at.move.by.at"); size(m.length, 5f, 400f, "$at.move.length"); if (p.on != null) say("$at.on", "leave out on") }
            }
        }
        // who stands on whom and who drives whom must not run in a circle
        val byId = s.parts.associateBy { it.id }
        fun needs(p: ScenePart): List<String> = listOfNotNull(p.on) + when (val m = p.move) { is Motion.Meshed -> listOf(m.with); is Motion.Rod -> listOf(m.foot.part, m.head.part); is Motion.Pushed -> listOf(m.by.part); else -> emptyList() }
        for (p in s.parts) {
            var ring = setOf(p.id)
            var seen = emptySet<String>()
            repeat(40) { ring = ring.flatMap { byId[it]?.let(::needs) ?: emptyList() }.toSet() - seen; seen = seen + ring }
            if (p.id in seen) say("$.parts (${p.id})", "it hangs on itself in a circle")
        }
        s.flows.forEachIndexed { i, f -> rgb(f.color, "$.flows[$i].color", true); if (f.path.size !in 2..24) say("$.flows[$i].path", "2 to 24 points"); f.path.forEach { three(it, "$.flows[$i].path") }
            f.open?.let { o -> if (o.size !in 1..6 || o.any { it.size != 2 || it[0] >= it[1] || it[0] < 0f || it[1] > f.every }) say("$.flows[$i].open", "1 to 6 stretches [from, to] of u, from smaller than to, between 0 and every") }
            size(f.every, 0.05f, 100f, "$.flows[$i].every")
            size(f.beads.toFloat(), 1f, 30f, "$.flows[$i].beads"); size(f.seconds, 0.5f, 20f, "$.flows[$i].seconds") }
        if (s.sounds.size > 48) say("$.sounds", "at most 48 sounds")
        s.sounds.forEachIndexed { i, x ->
            ref(x.part, "$.sounds[$i].part"); size(x.every, 0f, 100f, "$.sounds[$i].every"); size(x.u, 0f, if (x.every > 0f) x.every else 100f, "$.sounds[$i].u")
            if (x.play !in Sounding.KNOCKS && x.note?.let { it in Sounding.NOTES } != true) say("$.sounds[$i].play", "must be a note from \"C4\" to \"C6\", or \"click\", \"knock\" or \"thud\"")
        }
        s.steps.forEachIndexed { i, t ->
            words(t.title, 40, "$.steps[$i].title"); words(t.text, 200, "$.steps[$i].text")
            (t.look + t.glass).forEach { ref(it, "$.steps[$i]") }
            t.flows.forEach { f -> if (s.flows.none { it.id == f }) say("$.steps[$i].flows", "there is no flow \"$f\"") }
            if (s.drive.kind == DriveKind.SLIDE) { if (t.play == null || t.play.size != 2 || t.play.any { it !in 0f..1f } || t.play[0] == t.play[1]) say("$.steps[$i].play", "with a sliding drive every step needs play: [from, to], different numbers from 0 to 1") }
            else if (t.play != null) say("$.steps[$i].play", "only for a sliding drive")
        }
    }

    // ---- mechanics ----

    private fun name(p: ScenePart) = "part ${p.id}"

    private fun mechanics(m: SceneModel, bad: MutableList<Issue>) {
        val s = m.scene
        fun say(code: String, p: ScenePart, what: String) { bad += Issue(code, name(p), what) }
        if (m.items.size > MAX_ITEMS) { bad += Issue("size", "$.parts", "with all copies there are ${m.items.size} things, at most $MAX_ITEMS"); return }

        val rates = s.steps.indices.map(m::rates)
        // the drive has to move, and something has to move with it
        val lead = m.byId.getValue(s.drive.part)
        if (s.drive.kind == DriveKind.TURN) {
            if (rates[0][lead.id].let { it == null || it == 0f }) say("drive", lead, "the player turns this part, so it needs move {\"type\": \"turns\", \"degrees\": 360}, or it has to stand on a part that has it")
        } else if (lead.move !is Motion.Keys) say("drive", lead, "the player slides this part, so it needs move {\"type\": \"keys\"} from u 0 to u 1 along ${s.drive.axis}")
        else { val k = lead.move.keys; val way = (k.last().move.v3() - k.first().move.v3()).dot(SceneModel.axis(s.drive.axis)); if (abs(way - s.drive.distance) > 3f) say("drive", lead, "it moves $way along ${s.drive.axis}, but the drive says distance ${s.drive.distance}") }

        for (p in s.parts) {
            when (val v = p.move) {
                is Motion.Meshed -> {
                    val a = m.byId.getValue(v.with)
                    val axle = m.axle(a.id)
                    if (abs(axle.dot(m.axle(p.id))) < 0.999f) { say("gears", p, "its axle is not parallel to the axle of \"${a.id}\": only gears with parallel axles can mesh here"); continue }
                    val way = m.centre(p.id) - m.centre(a.id)
                    val aside = way.dot(axle)
                    val far = (way - axle * aside).length()
                    val want = m.radius(a.id) + m.radius(p.id)
                    if (abs(far - want) > max(0.6f, want * 0.012f)) say("gears", p, "its centre is %.1f mm from \"%s\", but their pitch radii %.1f + %.1f need exactly %.1f mm".format(far, a.id, m.radius(a.id), m.radius(p.id), want))
                    val x = m.radius(a.id) / m.teeth(a.id)
                    val y = m.radius(p.id) / m.teeth(p.id)
                    if (!SceneModel.close(x, y, 0.03f)) say("gears", p, "its teeth do not fit \"${a.id}\": r / teeth is %.3f here and %.3f there; with ${m.teeth(p.id)} teeth it needs r %.1f".format(y, x, x * m.teeth(p.id)))
                    if (abs(aside) > (thick(a) + thick(p)) / 2 * 0.6f) say("gears", p, "it lies in another plane than \"${a.id}\", %.1f mm further along the axle".format(aside))
                }
                is Motion.Rod -> {
                    val lengths = samples(m) { state -> (m.point(v.head, state) - m.point(v.foot, state)).length() }
                    if (p.shape !is Form.Spring && lengths.max() - lengths.min() > 1.5f) say("rod", p, "a rod cannot stretch, but the distance between its ends goes from %.1f to %.1f mm; let one end slide with move {\"type\": \"pushed\"}".format(lengths.min(), lengths.max()))
                    if (p.shape !is Form.Spring) { val top = SceneModel.box(m.mesh(p), Pose()).second.y * 1000f; if (top < lengths.max() - 2f || top > lengths.max() + 40f) say("rod", p, "it is drawn %.1f mm tall from its origin, but its ends are %.1f mm apart".format(top, lengths.max())) }
                }
                is Motion.Pushed -> {
                    val axis = SceneModel.axis(v.axis)
                    val side = samples(m) { state -> (m.point(v.by, state) - p.at.v3()).let { d -> (d - axis * d.dot(axis)).length() } }.max()
                    if (side > v.length * 0.8f) say("reach", p, "the pin swings %.1f mm to the side, too far for a length of ${v.length}".format(side))
                }
                is Motion.Chained -> for (c in v.by) if (!m.runsOver(p.id, c)) { say("chain", p, "chain \"$c\" does not run over it or over a sprocket that stands on it"); break }
                else -> Unit
            }
            if (p.shape is Form.Chain || p.shape is Form.Band) {
                val wheels = m.around(p)
                val z = wheels.map { m.centre(it).z }
                if (z.max() - z.min() > 1.5f) say("chain", p, "its wheels do not lie in one plane: z ${z.joinToString()}")
                if (p.shape is Form.Chain) {
                    val a = m.radius(wheels[0]) / m.teeth(wheels[0])
                    wheels.drop(1).forEach { w -> if (!SceneModel.close(a, m.radius(w) / m.teeth(w), 0.03f)) say("chain", p, "sprocket \"$w\" has another pitch: with ${m.teeth(w)} teeth it needs r %.1f to match \"${wheels[0]}\"".format(a * m.teeth(w))) }
                }
                for (i in wheels.indices) for (j in i + 1 until wheels.size) if (SceneModel.flat(m.centre(wheels[i]), m.centre(wheels[j])) < m.radius(wheels[i]) + m.radius(wheels[j]) + 4f) say("chain", p, "\"${wheels[i]}\" and \"${wheels[j]}\" stand too close for a chain")
                // whatever the chain runs over has to turn with it
                wheels.drop(1).forEach { w -> val steps = p.only?.map { it - 1 } ?: s.steps.indices.toList(); steps.forEach { t ->
                    // over the whole way, in short pieces: a wheel may turn unevenly, or to and fro
                    val pairs = (0 until 24).map { n -> m.turned(t, n / 24f, (n + 1) / 24f).let { d -> (d[wheels[0]] ?: 0f) * m.radius(wheels[0]) to (d[w] ?: 0f) * m.radius(w) } }
                    if (pairs.any { (lead, mine) -> abs(lead - mine) > abs(lead) * 0.02f + 0.1f } && bad.none { it.code == "chain" && w in it.message }) say("chain", p, "\"$w\" does not turn with the chain in step ${t + 1}: give it, or the part it stands on, move {\"type\": \"chained\", \"by\": [\"${p.id}\"]}") } }
            }
        }
        if (bad.isNotEmpty()) return
        touching(m, bad)
        // a sound is honest: at that moment its part does move
        s.sounds.forEachIndexed { i, x ->
            val p = m.byId.getValue(x.part)
            val step = s.steps.indices.firstOrNull { m.shown(p, it) } ?: 0
            val item = m.items.first { it.part === p }.index
            // around u, and within the drive's own way
            fun at(u: Float) = m.poses(m.move(SceneState(0f, step, emptyMap()), if (s.drive.kind == DriveKind.SLIDE) u.coerceIn(0f, 1f) else u, step))[item]
            val corners = SceneModel.box(m.meshOrNull(p) ?: return@forEachIndexed, Pose()).let { (a, b) -> listOf(a, b, V3(a.x, b.y, a.z), V3(b.x, a.y, b.z)) }
            val places = listOf(-0.03f, -0.015f, 0f, 0.015f, 0.03f).map { at(x.u + it) }
            val way = corners.maxOf { v -> places.maxOf { (it.at(v) - places[2].at(v)).length() } }
            if (way < 0.0003f) say("sound", p, "$.sounds[$i] is heard at u ${x.u}, but the part does not move there")
        }
        standing(m, bad)
        if (m.triangles > MAX_TRIANGLES) bad += Issue("size", "$.parts", "${m.triangles} triangles, at most $MAX_TRIANGLES: fewer copies, teeth or spring turns")
    }

    /**
     * Gears that lie in one plane and touch have to run together, whoever turns them: where their teeth meet, both must go the same way at
     * the same speed. So a plan that turns two wheels by two timetables is found out. Gears at right angles to each other are not looked at.
     */
    private fun touching(m: SceneModel, bad: MutableList<Issue>) {
        val gears = m.items.filter { it.part.shape is Form.Gear }
        if (gears.size !in 2..40) return
        val found = HashSet<Set<String>>()
        for (step in m.scene.steps.indices) for (n in 0 until 40) {
            val s = m.move(SceneState(0f, step, emptyMap()), n / 40f, step)
            val from = m.poses(s)
            val to = m.poses(m.move(s, n / 40f + 0.0015f, step))
            for (i in gears.indices) for (j in i + 1 until gears.size) {
                val a = gears[i]
                val b = gears[j]
                val pair = setOf(a.part.id, b.part.id)
                if (pair in found || !m.shown(a, step) || !m.shown(b, step)) continue
                val pa = from[a.index]
                val pb = from[b.index]
                val axle = pa.turn.turn(V3(0f, 0f, 1f))
                if (abs(axle.dot(pb.turn.turn(V3(0f, 0f, 1f)))) < 0.999f) continue
                val way = (pb.move - pa.move) * 1000f
                val aside = way.dot(axle)
                if (abs(aside) > (thick(a.part) + thick(b.part)) / 2 * 0.8f) continue
                val across = way - axle * aside
                val ra = m.radius(a.part.id)
                val rb = m.radius(b.part.id)
                // on one axle they may slide into each other
                if (across.length() < 2f || across.length() > (ra + rb) * 1.015f) continue
                if (across.length() < (ra + rb) * 0.95f) { found += pair; bad += Issue("gears", name(b.part), "it runs into \"${a.part.id}\" in step ${step + 1}: their centres are %.1f mm apart, their pitch radii are %.1f and %.1f".format(across.length(), ra, rb)); continue }
                // the same place in both wheels, a moment later
                val meet = pa.move + across * (0.001f * ra / (ra + rb))
                fun after(i: Item) = to[i.index].at(Pose(meet).seenFrom(from[i.index]).move) - meet
                val along = axle.cross(across.unit())
                val va = after(a).dot(along) * 1000f
                val vb = after(b).dot(along) * 1000f
                if (abs(va - vb) > 0.08f * max(abs(va), abs(vb)) + 0.02f) { found += pair; bad += Issue("gears", name(b.part), "its teeth touch \"${a.part.id}\" in step ${step + 1}, but the two do not run together there: let one drive the other with move {\"type\": \"meshed\"}, or turn them by the ratio of their teeth") }
            }
        }
    }

    /** A part that is said to stay inside a shell really does, in every position, however the shell lies. All seen from the shell. */
    private fun inside(m: SceneModel, p: ScenePart, shell: ScenePart, mesh: dev.conceptlab.core.shape.Mesh): String? {
        val wall = (shell.shape as Form.Shell).section
        val low = wall.minOf { it[1] }
        val high = wall.maxOf { it[1] }
        val wide = wall.maxOf { it[0] }
        val mine = m.items.first { it.part === p }.index
        val its = m.items.first { it.part === shell }.index
        val reach = samples(m) { s -> m.poses(s).let { all -> SceneModel.box(mesh, all[mine].seenFrom(all[its])) } }
        val from = reach.minOf { it.first.y } * 1000
        val to = reach.maxOf { it.second.y } * 1000
        val side = reach.maxOf { (a, b) -> max(b.x, -a.x) } * 1000
        if (from < low - 1f || to > high + 1f) return "it should stay inside \"${shell.id}\", which along its own axis reaches from %.0f to %.0f, but there it travels from %.0f to %.0f".format(low, high, from, to)
        if (side > wide + 0.5f) return "it is wider (%.1f) than \"${shell.id}\" (%.1f)".format(side, wide)
        return null
    }

    private fun thick(p: ScenePart) = when (val f = p.shape) { is Form.Gear -> f.thick; is Form.Sprocket -> f.thick; else -> 5f }

    /** The same question at many moments of one round, in every step. */
    private fun <T> samples(m: SceneModel, ask: (SceneState) -> T): List<T> {
        return m.scene.steps.indices.flatMap { step -> var s = SceneState(0f, step, emptyMap()); List(73) { i -> s = m.move(s, i / 72f, step); ask(s) } }
    }

    /** Nothing leaves the stand, and everything touches something that at last touches the stand. */
    private fun standing(m: SceneModel, bad: MutableList<Issue>) {
        val boxes = HashMap<Int, Pair<V3, V3>>()
        val meshes = m.scene.parts.associate { it.id to m.mesh(it) }
        val out = HashSet<String>()
        var s = m.start()
        for (t in 0..8) {
            s = m.move(s, t / 8f, 0)
            val poses = m.poses(s)
            for (i in m.items) {
                val pose = if (i.part.shape is Form.Chain || i.part.shape is Form.Band) Pose() else poses[i.index]
                val (lo, hi) = SceneModel.box(meshes.getValue(i.part.id), pose)
                if (t == 0) boxes[i.index] = lo to hi
                if (i.part.id in out) continue
                val over = listOf("x" to max(-lo.x, hi.x) * 1000 - WIDE, "z" to max(-lo.z, hi.z) * 1000 - DEEP, "y (above)" to hi.y * 1000 - HIGH, "y (below the stand)" to -lo.y * 1000 - 2f).maxBy { it.second }
                if (over.second > 0.5f) { out.add(i.part.id); bad += Issue("space", name(i.part), "it leaves the space on ${over.first} by %.0f mm at u %.2f; allowed: x -260..260, y 0..460, z -120..120".format(over.second, t / 8f)) }
            }
        }
        for (p in m.scene.parts) p.inside?.let { shell -> inside(m, p, m.byId.getValue(shell), meshes.getValue(p.id))?.let { bad += Issue("inside", name(p), it) } }
        val held = HashSet<Int>()
        val gap = 0.0015f
        fun touch(a: Pair<V3, V3>, b: Pair<V3, V3>) = a.first.x < b.second.x + gap && b.first.x < a.second.x + gap && a.first.y < b.second.y + gap && b.first.y < a.second.y + gap && a.first.z < b.second.z + gap && b.first.z < a.second.z + gap
        var ring = m.items.filter { boxes.getValue(it.index).first.y < 0.0025f }.map { it.index }
        if (ring.isEmpty()) { bad += Issue("floating", "$.parts", "nothing stands on the stand: some part must reach down to y 0"); return }
        while (ring.isNotEmpty()) { held.addAll(ring); ring = m.items.map { it.index }.filter { i -> i !in held && ring.any { touch(boxes.getValue(i), boxes.getValue(it)) } } }
        m.items.filter { it.index !in held }.map { it.part }.distinct().forEach { p ->
            bad += Issue("floating", name(p), "it hangs in the air: it touches nothing that stands on the stand. Add an axle, a bracket or a frame, or move it")
        }
    }
}
