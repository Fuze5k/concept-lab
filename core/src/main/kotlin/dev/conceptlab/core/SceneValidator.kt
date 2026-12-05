package dev.conceptlab.core

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull

data class Issue(val code: String, val path: String, val message: String)

/**
 * Checks raw JSON against the conceptlab/1 rules before anything is decoded or rendered.
 * Mirrors tools/validate.py rule for rule: both are run against the same fixtures.
 * Model output in live mode reaches the renderer only through this gate.
 */
object SceneValidator {
    private const val SCHEMA = "conceptlab/1"
    private val shapes = setOf("box", "sphere", "cylinder", "cone")
    private val anims = setOf("spin", "pulse", "bob")
    private val axes = setOf("x", "y", "z")
    private val idScene = Regex("^[a-z][a-z0-9-]{0,39}$")
    private val idPart = Regex("^[a-z][a-z0-9_]{0,31}$")
    private val color = Regex("^#[0-9A-Fa-f]{6}$")
    private val xRange = -0.6..0.6
    private val yRange = -0.05..1.1
    private val zRange = -0.6..0.6
    private const val EPS = 1e-9

    private val rootKeys = setOf("schema", "id", "title", "summary", "parts", "flows", "steps")
    private val partKeys = setOf("id", "name", "shape", "pos", "size", "color", "rot", "opacity", "info", "anim")
    private val animKeys = setOf("type", "axis", "speed")
    private val flowKeys = setOf("id", "label", "color", "points", "speed", "dots")
    private val stepKeys = setOf("title", "text", "highlight", "flows", "moves")
    private val moveKeys = setOf("part", "pos")

    fun validate(doc: JsonElement): List<Issue> {
        val errs = mutableListOf<Issue>()
        if (doc !is JsonObject) return listOf(Issue("bad_type", "$", "root must be an object"))
        keys(doc, rootKeys, "$", errs)
        if (str(doc["schema"]) != SCHEMA) errs += Issue("bad_schema", "$.schema", "must be '$SCHEMA'")
        if (str(doc["id"])?.let { idScene.matches(it) } != true) errs += Issue("bad_id", "$.id", "id must match ^[a-z][a-z0-9-]{0,39}$")
        if (!text(doc["title"], 1, 60)) errs += Issue("bad_text", "$.title", "title must be 1-60 characters")
        if (!text(doc["summary"], 1, 200)) errs += Issue("bad_text", "$.summary", "summary must be 1-200 characters")

        val parts = list(doc["parts"], 3, 40, "parts", errs, required = true)
        val flows = list(doc["flows"], 0, 8, "flows", errs, required = false)
        val steps = list(doc["steps"], 3, 8, "steps", errs, required = true)

        val partIds = mutableSetOf<String>()
        val partsById = mutableMapOf<String, JsonObject>()
        parts.forEachIndexed { i, p -> checkPart(i, p, partIds, partsById, errs) }

        val flowIds = mutableSetOf<String>()
        flows.forEachIndexed { i, f -> checkFlow(i, f, flowIds, errs) }

        steps.forEachIndexed { i, s -> checkStep(i, s, partIds, flowIds, partsById, errs) }
        return errs
    }

    private fun list(v: JsonElement?, lo: Int, hi: Int, name: String, errs: MutableList<Issue>, required: Boolean): List<JsonElement> {
        if (v == null && !required) return emptyList()
        if (v !is JsonArray || v.size !in lo..hi) {
            errs += Issue("bad_count", "$.$name", "$name must be a list of $lo-$hi")
            return emptyList()
        }
        return v
    }

    private fun checkPart(i: Int, p: JsonElement, ids: MutableSet<String>, byId: MutableMap<String, JsonObject>, errs: MutableList<Issue>) {
        val path = "$.parts[$i]"
        if (p !is JsonObject) { errs += Issue("bad_type", path, "part must be an object"); return }
        keys(p, partKeys, path, errs)
        val pid = str(p["id"])
        if (pid == null || !idPart.matches(pid)) errs += Issue("bad_id", "$path.id", "id must match ^[a-z][a-z0-9_]{0,31}$")
        else if (!ids.add(pid)) errs += Issue("duplicate_id", "$path.id", "duplicate part id '$pid'")
        else byId[pid] = p
        if (!text(p["name"], 1, 40)) errs += Issue("bad_text", "$path.name", "name must be 1-40 characters")
        if (!text(p["info"], 1, 240)) errs += Issue("bad_text", "$path.info", "info must be 1-240 characters")
        if (str(p["shape"]) !in shapes) errs += Issue("bad_shape", "$path.shape", "shape must be one of ${shapes.sorted()}")
        if (str(p["color"])?.let { color.matches(it) } != true) errs += Issue("bad_color", "$path.color", "color must be #RRGGBB")
        p["opacity"]?.let { if (num(it)?.let { o -> o in 0.15..1.0 } != true) errs += Issue("bad_number", "$path.opacity", "opacity must be 0.15-1") }
        val size = vec3(p["size"])
        if (size == null || size.any { it < 0.005 || it > 1.2 }) errs += Issue("bad_size", "$path.size", "size must be 3 numbers, each 0.005-1.2")
        val pos = vec3(p["pos"])
        if (pos == null) errs += Issue("bad_vector", "$path.pos", "pos must be 3 numbers")
        val rotRaw = p["rot"]
        var rot: List<Double>? = null
        if (rotRaw != null) {
            rot = vec3(rotRaw)
            if (rot == null) errs += Issue("bad_vector", "$path.rot", "rot must be 3 numbers")
        }
        if (size != null && size.none { it < 0.005 || it > 1.2 } && pos != null) {
            inBounds(pos, halfExtents(size, rot), errs, path, "part")
        }
        val a = p["anim"]
        if (a != null) {
            if (a !is JsonObject) errs += Issue("bad_type", "$path.anim", "anim must be an object")
            else {
                keys(a, animKeys, "$path.anim", errs)
                if (str(a["type"]) !in anims) errs += Issue("bad_anim", "$path.anim.type", "type must be one of ${anims.sorted()}")
                a["axis"]?.let { if (str(it) !in axes) errs += Issue("bad_anim", "$path.anim.axis", "axis must be x, y or z") }
                if (num(a["speed"])?.let { s -> s in 0.05..2.0 } != true) errs += Issue("bad_anim", "$path.anim.speed", "speed must be 0.05-2")
            }
        }
    }

    private fun checkFlow(i: Int, f: JsonElement, ids: MutableSet<String>, errs: MutableList<Issue>) {
        val path = "$.flows[$i]"
        if (f !is JsonObject) { errs += Issue("bad_type", path, "flow must be an object"); return }
        keys(f, flowKeys, path, errs)
        val fid = str(f["id"])
        if (fid == null || !idPart.matches(fid)) errs += Issue("bad_id", "$path.id", "id must match ^[a-z][a-z0-9_]{0,31}$")
        else if (!ids.add(fid)) errs += Issue("duplicate_id", "$path.id", "duplicate flow id '$fid'")
        if (!text(f["label"], 1, 40)) errs += Issue("bad_text", "$path.label", "label must be 1-40 characters")
        if (str(f["color"])?.let { color.matches(it) } != true) errs += Issue("bad_color", "$path.color", "color must be #RRGGBB")
        if (num(f["speed"])?.let { s -> s in 0.05..1.0 } != true) errs += Issue("bad_number", "$path.speed", "speed must be 0.05-1")
        f["dots"]?.let { d ->
            val n = (d as? JsonPrimitive)?.takeIf { !it.isString }?.intOrNull
            if (n == null || n !in 1..12) errs += Issue("bad_number", "$path.dots", "dots must be an integer 1-12")
        }
        val pts = f["points"]
        val vecs = (pts as? JsonArray)?.map { vec3(it) }
        if (vecs == null || vecs.size !in 2..16 || vecs.any { it == null }) {
            errs += Issue("bad_vector", "$path.points", "points must be 2-16 positions of 3 numbers")
        } else {
            vecs.forEachIndexed { j, q -> inBounds(q!!, listOf(0.0, 0.0, 0.0), errs, "$path.points[$j]", "flow point") }
        }
    }

    private fun checkStep(
        i: Int, s: JsonElement, partIds: Set<String>, flowIds: Set<String>,
        partsById: Map<String, JsonObject>, errs: MutableList<Issue>,
    ) {
        val path = "$.steps[$i]"
        if (s !is JsonObject) { errs += Issue("bad_type", path, "step must be an object"); return }
        keys(s, stepKeys, path, errs)
        if (!text(s["title"], 1, 48)) errs += Issue("bad_text", "$path.title", "title must be 1-48 characters")
        if (!text(s["text"], 1, 280)) errs += Issue("bad_text", "$path.text", "text must be 1-280 characters")
        for ((key, known) in listOf("highlight" to partIds, "flows" to flowIds)) {
            val v = s[key] ?: continue
            val refs = (v as? JsonArray)?.map { str(it) }
            if (refs == null || refs.any { it == null }) { errs += Issue("bad_type", "$path.$key", "$key must be a list of ids"); continue }
            refs.forEach { r -> if (r !in known) errs += Issue("unknown_ref", "$path.$key", "unknown id '$r'") }
        }
        val movesRaw = s["moves"] ?: return
        if (movesRaw !is JsonArray) { errs += Issue("bad_type", "$path.moves", "moves must be a list"); return }
        movesRaw.forEachIndexed { j, m ->
            val mp = "$path.moves[$j]"
            if (m !is JsonObject) { errs += Issue("bad_type", mp, "move must be an object"); return@forEachIndexed }
            keys(m, moveKeys, mp, errs)
            val part = str(m["part"])
            if (part == null || part !in partIds) errs += Issue("unknown_ref", "$mp.part", "unknown part '$part'")
            val pos = vec3(m["pos"])
            if (pos == null) errs += Issue("bad_vector", "$mp.pos", "pos must be 3 numbers")
            else {
                val target = partsById[part]
                val size = target?.get("size")?.let { vec3(it) }
                if (size != null) inBounds(pos, halfExtents(size, target["rot"]?.let { vec3(it) }), errs, mp, "moved part")
            }
        }
    }

    private fun halfExtents(size: List<Double>, rot: List<Double>?): List<Double> =
        if (rot != null && rot.any { kotlin.math.abs(it) > EPS }) List(3) { size.max() / 2 } else size.map { it / 2 }

    private fun inBounds(pos: List<Double>, half: List<Double>, errs: MutableList<Issue>, path: String, what: String) {
        val ranges = listOf(xRange, yRange, zRange)
        for (axis in 0..2) {
            val lo = pos[axis] - half[axis]
            val hi = pos[axis] + half[axis]
            if (lo < ranges[axis].start - EPS || hi > ranges[axis].endInclusive + EPS) {
                errs += Issue("out_of_bounds", path, "$what leaves the model space on ${"xyz"[axis]}: $lo..$hi, allowed ${ranges[axis]}")
                return
            }
        }
    }

    private fun keys(o: JsonObject, allowed: Set<String>, path: String, errs: MutableList<Issue>) {
        o.keys.filter { it !in allowed }.forEach { errs += Issue("unknown_key", path, "unknown key '$it'") }
    }

    private fun str(v: JsonElement?): String? = (v as? JsonPrimitive)?.takeIf { it.isString }?.content

    private fun num(v: JsonElement?): Double? =
        (v as? JsonPrimitive)?.takeIf { it !is JsonNull && !it.isString }?.doubleOrNull?.takeIf { it.isFinite() }

    private fun vec3(v: JsonElement?): List<Double>? {
        val a = v as? JsonArray ?: return null
        if (a.size != 3) return null
        val out = a.map { num(it) }
        return if (out.any { it == null }) null else out.filterNotNull()
    }

    private fun text(v: JsonElement?, lo: Int, hi: Int): Boolean {
        val s = str(v) ?: return false
        return s.trim().codePointCount(0, s.trim().length) >= lo && s.codePointCount(0, s.length) <= hi
    }
}
