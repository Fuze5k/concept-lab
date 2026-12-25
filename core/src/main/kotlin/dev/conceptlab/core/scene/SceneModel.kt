package dev.conceptlab.core.scene

import dev.conceptlab.core.shape.Belt
import dev.conceptlab.core.shape.Finish
import dev.conceptlab.core.shape.Gears
import dev.conceptlab.core.shape.Mesh
import dev.conceptlab.core.shape.P2
import dev.conceptlab.core.shape.Plane
import dev.conceptlab.core.shape.Pose
import dev.conceptlab.core.shape.Q
import dev.conceptlab.core.shape.Shapes
import dev.conceptlab.core.shape.V3
import dev.conceptlab.core.shape.Wheel
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

private const val MM = 0.001f
private const val TURN = 2 * PI.toFloat()
internal fun List<Float>.v3() = V3(this[0], this[1], this[2])
private fun List<List<Float>>.flat() = map { P2(it[0] * MM, it[1] * MM) }

val Coat.finish get() = Finish.valueOf(name)
val ScenePart.rgb get() = color?.drop(1)?.toInt(16) ?: finish.finish.rgb

/** Where the machine stands: the drive, the step, and how far each wheel has turned. Wheels are counted up, because a chain can change its sprocket. */
class SceneState(val u: Float, val step: Int, val angles: Map<String, Float>)

/** One solid thing of the scene: a part, or one of its copies. */
class Item(val part: ScenePart, val index: Int, val parent: Item?, val late: Float, val spot: Pose)

/**
 * Turns a [Scene] into meshes and motion. Metres outside, millimetres inside. It trusts the scene: everything a model writes goes through
 * [SceneCheck] first.
 */
class SceneModel(val scene: Scene) {
    val byId = scene.parts.associateBy { it.id }
    val items: List<Item>
    private val first = HashMap<String, Item>()
    private val chains = scene.parts.filter { it.shape is Form.Chain }

    init {
        val made = ArrayList<Item>()
        val of = HashMap<String, List<Item>>()
        fun make(p: ScenePart): List<Item> = of.getOrPut(p.id) {
            val parents = p.on?.let { make(byId.getValue(it)) } ?: listOf(null)
            parents.flatMap { parent ->
                val c = p.copies
                List(c?.count ?: 1) { i ->
                    val shift = c?.let { it.step.v3() * i.toFloat() } ?: V3(0f, 0f, 0f)
                    val around = c?.ring?.let { Q.about(axis(it), 360f * i / c.count) } ?: Q.NONE
                    Item(p, made.size, parent, (parent?.late ?: 0f) + (c?.late ?: 0f) * i, Pose(p.at.v3() + shift, around * euler(p.turn))).also { made.add(it); first.putIfAbsent(p.id, it) }
                }
            }
        }
        scene.parts.forEach(::make)
        items = made
    }

    // ---- motion ----

    fun start() = SceneState(0f, 0, emptyMap())

    /** Degrees each wheel turns for 1 of u in this step; positive is clockwise seen by the player. */
    fun rates(step: Int): Map<String, Float> {
        val out = HashMap<String, Float>()
        fun rate(id: String, depth: Int): Float = out.getOrPut(id) {
            val p = byId[id] ?: return 0f
            if (depth > 40) return 0f
            when (val m = p.move) {
                is Motion.Turns -> m.degrees
                is Motion.Meshed -> rate(m.with, depth + 1) * passed(p)
                is Motion.Chained -> {
                    val chain = m.by.firstOrNull { shown(byId[it], step) } ?: m.by.first()
                    val lead = around(byId.getValue(chain)).first()
                    val mine = wheelOn(id, around(byId.getValue(chain)))
                    if (mine == null) 0f else rate(lead, depth + 1) * radius(lead) / radius(mine)
                }
                else -> p.on?.let { rate(it, depth + 1) } ?: 0f
            }
        }
        scene.parts.forEach { rate(it.id, 0) }
        return out
    }

    /** A hub that a chain turns by a sprocket sitting on it: which of the chain's wheels is [id] itself or stands on it. */
    private fun wheelOn(id: String, wheels: List<String>): String? = wheels.firstOrNull { w ->
        var at: String? = w
        while (at != null) { if (at == id) return@firstOrNull true; at = byId[at]?.on }
        false
    }

    fun shown(p: ScenePart?, step: Int) = p != null && (p.only == null || (step + 1) in p.only)
    fun shown(i: Item, step: Int): Boolean = shown(i.part, step) && (i.parent == null || shown(i.parent, step))

    /** How far every wheel turns while u goes [from] one value [to] another, in degrees clockwise; wheels that turn unevenly pass that on too. */
    fun turned(step: Int, from: Float, to: Float): Map<String, Float> {
        val out = HashMap<String, Float>()
        fun by(id: String, depth: Int): Float = out.getOrPut(id) {
            val p = byId[id] ?: return 0f
            if (depth > 40) return 0f
            when (val m = p.move) {
                is Motion.Turns -> m.degrees * (to - from)
                is Motion.Keys -> key(m, from).second[2] - key(m, to).second[2]
                is Motion.Swings -> if (m.axis == Axis3.Z) swing(m, from) - swing(m, to) else 0f
                is Motion.Meshed -> by(m.with, depth + 1) * passed(p)
                is Motion.Chained -> {
                    val chain = m.by.firstOrNull { shown(byId[it], step) } ?: m.by.first()
                    val lead = around(byId.getValue(chain)).first()
                    wheelOn(id, around(byId.getValue(chain)))?.let { by(lead, depth + 1) * radius(lead) / radius(it) } ?: 0f
                }
                else -> p.on?.let { by(it, depth + 1) } ?: 0f
            }
        }
        scene.parts.forEach { by(it.id, 0) }
        return out
    }

    private fun swing(m: Motion.Swings, u: Float) = m.degrees * sin(2 * PI.toFloat() * (u / m.every + m.shift))

    /** Does [chain] run over [id], or over a wheel that stands on it? */
    fun runsOver(id: String, chain: String) = wheelOn(id, around(byId.getValue(chain))) != null

    /** The state after u has moved to [u]. */
    fun move(s: SceneState, u: Float, step: Int): SceneState {
        val more = turned(step, s.u, u)
        return SceneState(u, step, s.angles + more.filterValues { it != 0f }.mapValues { (id, d) -> (s.angles[id] ?: 0f) + d })
    }

    /** Where every item is, in metres. */
    fun poses(s: SceneState): Array<Pose> {
        val out = arrayOfNulls<Pose>(items.size)
        for (i in items) mm(i, s, out)
        val done = Array(items.size) { n -> out[n]!!.let { it.copy(move = it.move * MM) } }
        for (p in chains) if (shown(p, s.step)) for (w in around(p).drop(1)) first.getValue(w).index.let { n ->
            done[n] = done[n].copy(turn = Q.z(loop(p).snap(w, spin(done[n]), run(p, s)) * 180f / PI.toFloat()) * done[n].turn)
        }
        return done
    }

    private fun mm(i: Item, s: SceneState, out: Array<Pose?>): Pose = out[i.index] ?: run {
        val p = i.part
        val own: Pose = when (val m = p.move) {
            null -> i.spot
            is Motion.Turns -> i.spot.turned(m.axis, (s.angles[p.id] ?: 0f) * (if (m.axis == Axis3.Z) -1 else 1))
            // a gear turns round its own axle, wherever that points
            is Motion.Meshed -> i.spot.copy(turn = i.spot.turn * Q.z(phase(p) - (s.angles[p.id] ?: 0f)))
            is Motion.Chained -> i.spot.turned(Axis3.Z, -(s.angles[p.id] ?: 0f))
            is Motion.Swings -> i.spot.turned(m.axis, swing(m, s.u - i.late))
            is Motion.Keys -> key(m, s.u - i.late).let { (move, turn) -> Pose(i.spot.move + move, euler(turn) * i.spot.turn) }
            is Motion.Pushed -> {
                val pin = point(m.by, s, out)
                val a = axis(m.axis)
                val d = pin - i.spot.move
                val along = d.dot(a)
                val side = (d - a * along).length()
                val reach = sqrt(max(0f, m.length * m.length - side * side))
                // on the side of the pin where the part was drawn
                Pose(i.spot.move + a * (along + (if (homeSide(p, m) < 0f) -reach else reach)), i.spot.turn)
            }
            is Motion.Rod -> {
                val foot = point(m.foot, s, out)
                val head = point(m.head, s, out)
                val d = head - foot
                val stretch = (p.shape as? Form.Spring)?.let { d.length() / it.length } ?: 1f
                Pose(foot, upright(d) * i.spot.turn, V3(1f, stretch, 1f))
            }
        }
        val pose = if (i.parent != null) own.within(mm(i.parent, s, out)) else own
        out[i.index] = pose
        pose
    }

    private fun homeSide(p: ScenePart, m: Motion.Pushed): Float = p.at.v3().dot(axis(m.axis)) - restPoint(m.by).dot(axis(m.axis))

    /** Where a point is while nothing has moved. */
    fun restPoint(p: Point): V3 {
        var at = p.at.v3()
        var i: Item? = first[p.part]
        while (i != null) { at = i.spot.at(at); i = i.parent }
        return at
    }

    fun point(p: Point, s: SceneState, out: Array<Pose?> = arrayOfNulls(items.size)): V3 = mm(first.getValue(p.part), s, out).at(p.at.v3())

    private fun Pose.turned(a: Axis3, deg: Float) = Pose(move, Q.about(axis(a), deg) * turn, scale)

    /** How a part lies while nothing moves. */
    private fun lies(id: String): Q { var i: Item? = first[id]; var q = Q.NONE; while (i != null) { q = i.spot.turn * q; i = i.parent }; return q }

    /** Where the axle of a wheel points: its own z. */
    fun axle(id: String): V3 = lies(id).turn(V3(0f, 0f, 1f))

    /** What a meshed gear makes of the turn of its driver. Turns are counted clockwise for the player, and round x and y as those axes go. */
    private fun passed(p: ScenePart): Float = passes.getOrPut(p.id) {
        val with = (p.move as Motion.Meshed).with
        // whose turn the driver takes part in, and round which axis that is counted
        var b = byId.getValue(with)
        while (b.move == null && b.on != null) b = byId.getValue(b.on!!)
        val counted = when (val m = b.move) {
            is Motion.Turns -> axis(m.axis) * (if (m.axis == Axis3.Z) -1f else 1f)
            is Motion.Meshed, is Motion.Chained -> axle(b.id) * -1f
            else -> V3(0f, 0f, -1f)
        }
        val a = axle(with)
        val same = if (a.dot(axle(p.id)) < 0f) -1f else 1f
        val own = counted.dot(a).let { if (it < 0f) -1f else 1f }
        own * same * teeth(with) / teeth(p.id)
    }
    private val passes = HashMap<String, Float>()

    /** Turns the driven gear by the part of a tooth that lets it stand in the gaps of its partner, round its own axle. */
    private fun phase(p: ScenePart): Float {
        val with = byId.getValue((p.move as Motion.Meshed).with)
        val qa = lies(with.id) * (if (with.move is Motion.Meshed) Q.z(phase(with)) else Q.NONE)
        val qb = lies(p.id)
        val way = centre(p.id) - centre(with.id)
        fun seen(q: Q, v: V3) = Q(-q.x, -q.y, -q.z, q.w).turn(v).let { kotlin.math.atan2(it.y, it.x) * 180f / PI.toFloat() }
        // where the teeth meet, counted in teeth of the driver; its partner needs a gap there
        val fa = (seen(qa, way) * teeth(with.id) / 360f).let { it - floor(it) }
        val same = axle(with.id).dot(axle(p.id)) > 0f
        return seen(qb, way * -1f) - (if (same) 0.5f - fa else 0.5f + fa) * 360f / teeth(p.id)
    }

    private fun key(m: Motion.Keys, u: Float): Pair<V3, List<Float>> {
        val k = m.keys
        val at = if (m.every > 0f) u - floor(u / m.every) * m.every else u
        if (at <= k.first().u) return k.first().let { it.move.v3() to it.turn }
        val n = k.indexOfFirst { it.u > at }
        if (n < 0) return k.last().let { it.move.v3() to it.turn }
        val t = ((at - k[n - 1].u) / (k[n].u - k[n - 1].u)).let { it * it * (3 - 2 * it) }
        fun mix(a: List<Float>, b: List<Float>) = List(3) { a[it] + (b[it] - a[it]) * t }
        return mix(k[n - 1].move, k[n].move).v3() to mix(k[n - 1].turn, k[n].turn)
    }

    // ---- what drives what ----

    /**
     * The way of the force: for every moving part the wave in which it takes over, 0 for the part in the player's hand. Gears, chains and rods
     * pass it on, and what stands on them moves with them. Parts that only follow a timetable say nothing about who moves them: they come
     * after all the others, in the order in which they begin to move.
     */
    val force: Map<String, Int> by lazy {
        fun base(id: String): String { var p = byId.getValue(id); while (p.move == null && p.on != null) p = byId.getValue(p.on); return p.id }
        val at = linkedMapOf(scene.drive.part to 0, base(scene.drive.part) to 0)
        val rods = scene.parts.filter { it.move is Motion.Rod }.associate { p -> (p.move as Motion.Rod).let { p.id to setOf(base(it.foot.part), base(it.head.part)) } }
        // the rods that hold on to a part
        fun held(p: ScenePart) = rods.filterValues { p.id in it }.keys
        val timed = scene.parts.filter { p -> when (val m = p.move) {
            is Motion.Swings -> true
            is Motion.Keys -> m.keys.zipWithNext().any { (a, b) -> a.move != b.move || a.turn != b.turn }
            // turned by nothing that can be seen
            is Motion.Turns -> held(p).isEmpty()
            else -> false
        } && p.id !in at }.map { it.id }.toMutableSet()
        fun spread() = repeat(scene.parts.size) {
            for (p in scene.parts) if (p.id !in at && p.id !in timed) {
                val from = when (val m = p.move) {
                    is Motion.Meshed -> at[m.with]
                    is Motion.Chained -> m.by.mapNotNull { at[it] }.minOrNull()
                    is Motion.Rod -> rods.getValue(p.id).mapNotNull { at[it] }.minOrNull()
                    is Motion.Pushed -> held(p).let { h -> if (h.isEmpty()) at[base(m.by.part)] else h.mapNotNull { at[it] }.minOrNull() }
                    is Motion.Turns -> held(p).mapNotNull { at[it] }.minOrNull()
                    else -> (listOfNotNull(p.on) + around(p).take(1).map(::base)).mapNotNull { at[it] }.minOrNull()
                }
                // what stands on a part moves with it, at once
                if (from != null) at[p.id] = if (p.move == null && p.on != null) from else from + 1
            }
        }
        spread()
        if (timed.isNotEmpty()) {
            val last = at.values.max() + 1
            val begin = timed.associateWith { id -> (byId.getValue(id).move as? Motion.Keys)?.keys?.zipWithNext()?.first { (a, b) -> a.move != b.move || a.turn != b.turn }?.first?.u ?: 0f }
            val order = begin.values.distinct().sorted()
            for ((id, u) in begin) at[id] = last + order.indexOf(u) * 3 / maxOf(3, order.size - 1)
            timed.clear(); spread()
        }
        at
    }

    /** What the check has found true, for the player to read. */
    val proof: String by lazy {
        fun n(count: Int, one: String, many: String) = if (count == 0) null else if (count == 1) one else "$count $many"
        listOfNotNull(
            n(scene.parts.count { it.move is Motion.Meshed }, "its gears mesh", "gears mesh"),
            if (scene.parts.count { it.shape is Form.Gear } > 1 && scene.parts.none { it.move is Motion.Meshed }) "gears that touch run together" else null,
            n(scene.parts.count { it.shape is Form.Chain }, "its chain fits", "chains fit"),
            n(scene.parts.count { it.move is Motion.Rod && it.shape !is Form.Spring }, "its rod keeps its length", "rods keep their length"),
            n(scene.parts.count { it.inside != null }, "one part stays in its housing", "parts stay in their housing"),
            n(scene.sounds.size, "its sound comes from a part that moves", "sounds come from parts that move"),
            "nothing hangs in the air",
        ).joinToString(", ")
    }

    // ---- wheels ----

    fun teeth(id: String): Int = when (val f = byId.getValue(id).shape) { is Form.Gear -> f.teeth; is Form.Sprocket -> f.teeth; else -> 1 }
    fun radius(id: String): Float = when (val f = byId.getValue(id).shape) { is Form.Gear -> f.r; is Form.Sprocket -> f.r; is Form.Disc -> f.r; else -> 1f }
    fun around(p: ScenePart): List<String> = when (val f = p.shape) { is Form.Chain -> f.around; is Form.Band -> f.around; else -> emptyList() }
    fun centre(id: String): V3 = restPoint(Point(id))

    /** A chain or belt at rest: [base] is where along it the first roller lies, so that rollers fall into the gaps of the first wheel. */
    inner class Loop(p: ScenePart) {
        private val lead = around(p).first()
        val z = centre(lead).z * MM
        val belt = around(p).map { id -> centre(id).let { Wheel(it.x * MM, it.y * MM, radius(id) * MM) } }.let { wheels ->
            // counter-clockwise, as the belt wants them
            val cx = wheels.map { it.x }.average()
            val cy = wheels.map { it.y }.average()
            Belt(wheels.sortedBy { kotlin.math.atan2(it.y - cy, it.x - cx) })
        }
        /** An even number, because inner and outer links take turns. */
        val links = (belt.length / (TURN * radius(lead) * MM / teeth(lead)) / 2f).roundToInt() * 2
        val pitch = belt.length / links
        /** Where along the loop each wheel is wrapped, and the angle of that point on the wheel. */
        private val contact = around(p).associateWith { id ->
            val c = centre(id) * MM
            val on = List(links * 4) { it * pitch / 4 }.filter { t -> belt.at(t).first.let { abs(hypot(it.a - c.x, it.b - c.y) - radius(id) * MM) < 2e-5f } }
            val t = on.getOrElse(on.size / 2) { 0f }
            t to belt.at(t).first.let { kotlin.math.atan2(it.b - c.y, it.a - c.x) }
        }
        val base = contact.getValue(lead).let { (t, angle) -> t + near(rest(lead) - angle, lead) * radius(lead) * MM }

        /** The small turn (radians) that brings a gap of wheel [id], which stands at [now], under the nearest roller when the chain has run [run] links. */
        fun snap(id: String, now: Float, run: Float): Float {
            val (t, angle) = contact.getValue(id)
            val first = base - run * pitch
            val roller = first + ((t - first) / pitch).roundToInt() * pitch
            return near(angle + (roller - t) / (radius(id) * MM) - now, id)
        }

        private fun near(d: Float, id: String) = (TURN / teeth(id)).let { gap -> d - (d / gap).roundToInt() * gap }

        /** Every link with its middle and direction. */
        fun poses(run: Float): List<Pose> = List(links) { i ->
            val a = belt.at(base + (i - run) * pitch).first
            val b = belt.at(base + (i + 1 - run) * pitch).first
            Pose(V3((a.a + b.a) / 2, (a.b + b.b) / 2, z), Q.z(kotlin.math.atan2(b.b - a.b, b.a - a.a) * 180f / PI.toFloat()))
        }
    }

    private val loops = HashMap<String, Loop>()
    fun loop(p: ScenePart): Loop = loops.getOrPut(p.id) { Loop(p) }

    /** The angle of a wheel at rest, as it is drawn. */
    private fun rest(id: String) = spin(mm(first.getValue(id), start(), arrayOfNulls(items.size)))
    private fun spin(p: Pose) = 2 * kotlin.math.atan2(p.turn.z, p.turn.w)

    /** How far a chain has run, in links, clockwise. */
    fun run(p: ScenePart, s: SceneState): Float = around(p).first().let { lead -> (s.angles[lead] ?: turned(lead, s)) / 360f * teeth(lead) }
    private fun turned(id: String, s: SceneState): Float { var p = byId[id]; while (p != null) { s.angles[p.id]?.let { return it }; p = p.on?.let(byId::get) }; return 0f }

    // ---- shapes ----

    /** The mesh of a part in metres; for a chain the whole chain, moved on by [shift] links. */
    fun meshOrNull(p: ScenePart): Mesh? = if (p.shape is Form.Chain || p.shape is Form.Band) null else mesh(p)
    fun mesh(p: ScenePart, shift: Float = 0f): Mesh = when (val f = p.shape) {
        is Form.Block -> f.size.map { it * MM }.let { (w, h, d) -> Shapes.box(V3(0f, 0f, 0f), w, h, d, bevel(min(w, min(h, d))), min(f.round * MM, min(w, h) / 2 * 0.98f)) }
        is Form.Turned -> turned(f.profile.flat())
        is Form.Shell -> f.section.flat().let { line -> Shapes.turnedPart(line, 90f + f.open / 2, 450f - f.open / 2, 48).let { (skin, cut) -> skin.add(cut) } }
        is Form.Plate -> (if (f.smooth) round(f.outline.flat()) else f.outline.flat()).let { line ->
            val wall = wall(line, f.holes)
            require(wall > 0.0003f) { "a hole reaches the edge or another hole" }
            val edge = min(bevel(f.thick * MM), wall * 0.3f)
            Shapes.plate(line, f.holes.map { Shapes.circle(it.at[0] * MM, it.at[1] * MM, it.r * MM, 28) }, Plane.ALONG_Z, -f.thick * MM / 2, f.thick * MM / 2, edge) }
        is Form.Disc -> wheel(Shapes.circle(0f, 0f, f.r * MM, 72), f.thick, f.hole, 0f, false)
        is Form.Gear -> wheel(Gears.outline(f.teeth, f.r * MM), f.thick, f.hole, f.r * (1f - 2.6f / f.teeth), f.light)
        is Form.Sprocket -> wheel(Gears.sprocket(f.teeth, f.r * MM), f.thick, f.hole, f.r * (1f - 2.8f / f.teeth), f.light)
        is Form.Tube -> f.path.map { it.v3() * MM }.let { path -> Shapes.wire(if (f.smooth) curve(path, f.closed) else dense(path, f.closed), f.r * MM, 14).let { if (f.closed) it else it.add(caps(if (f.smooth) curve(path, false) else path, f.r * MM)) } }
        is Form.Ball -> Shapes.turned(Shapes.arc(0f, 0f, f.r * MM, -90f, 90f, 18), steps = 32)
        is Form.Spring -> spring(f)
        is Form.Chain -> chain(p, shift)
        is Form.Band -> loop(p).belt.band(loop(p).z, f.width * MM, max(1.2f, radius(f.around.first()) * 0.05f) * MM)
    }

    /** The thinnest wall that the holes leave. */
    private fun wall(line: List<P2>, holes: List<Hole>): Float {
        var thin = 1f
        for ((n, h) in holes.withIndex()) {
            val c = P2(h.at[0] * MM, h.at[1] * MM)
            for (i in line.indices) {
                val p = line[i]
                val q = line[(i + 1) % line.size]
                val l = (q.a - p.a) * (q.a - p.a) + (q.b - p.b) * (q.b - p.b)
                val t = if (l < 1e-12f) 0f else (((c.a - p.a) * (q.a - p.a) + (c.b - p.b) * (q.b - p.b)) / l).coerceIn(0f, 1f)
                thin = min(thin, hypot(p.a + (q.a - p.a) * t - c.a, p.b + (q.b - p.b) * t - c.b) - h.r * MM)
            }
            for (o in holes.drop(n + 1)) thin = min(thin, hypot(o.at[0] * MM - c.a, o.at[1] * MM - c.b) - (o.r + h.r) * MM)
        }
        return thin
    }

    private fun bevel(thin: Float) = min(0.0014f, thin * 0.22f)

    private fun turned(line: List<P2>): Mesh {
        // walked from the bottom to the top the surface lies on the right; both ends are closed to the axis
        val all = ArrayList<P2>()
        if (line.first().a > 0f) all.add(P2(0f, line.first().b))
        all.addAll(line)
        if (line.last().a > 0f) all.add(P2(0f, line.last().b))
        return Shapes.turned(all, steps = 44)
    }

    private fun wheel(line: List<P2>, thick: Float, hole: Float, inside: Float, light: Boolean): Mesh {
        val holes = ArrayList<List<P2>>()
        if (hole > 0f) holes.add(Shapes.circle(0f, 0f, hole * MM, 28))
        val room = inside - hole
        if (light && room > 14f) holes.addAll(Gears.holes(if (inside > 45f) 6 else 5, (hole + room * 0.53f) * MM, min(room * 0.30f, (hole + room * 0.53f) * 0.40f) * MM, 0.3f))
        return Shapes.plate(line, holes, Plane.ALONG_Z, -thick * MM / 2, thick * MM / 2, bevel(thick * MM) * 0.7f)
    }

    private fun spring(f: Form.Spring): Mesh {
        val n = (f.turns * 24).toInt()
        val r = (f.r - f.wire / 2) * MM
        return Shapes.wire(List(n + 1) { i ->
            val t = i / n.toFloat()
            val h = ((t * f.turns - 0.5f) / (f.turns - 1f)).coerceIn(0f, 1f)
            (t * f.turns * 2 * PI.toFloat()).let { V3(r * cos(it), (f.wire / 2 + h * (f.length - f.wire)) * MM, r * sin(it)) }
        }, f.wire / 2 * MM, 8)
    }

    /** One link lying along x around its middle, with the roller at its start. Inner and outer links take turns. */
    fun link(p: ScenePart, inner: Boolean): Mesh {
        val pitch = loop(p).pitch
        val high = pitch * 0.36f
        val line = Shapes.arc(-pitch / 2, 0f, high, 90f, 270f, 5) + P2(0f, -high * 0.66f) + Shapes.arc(pitch / 2, 0f, high, -90f, 90f, 5) + P2(0f, high * 0.66f)
        val m = Shapes.turned(listOf(P2(0f, -pitch * 0.42f), P2(pitch * 0.27f, -pitch * 0.42f), P2(pitch * 0.27f, pitch * 0.42f), P2(0f, pitch * 0.42f)), V3(0f, 0f, 1f), 10).moved(V3(-pitch / 2, 0f, 0f))
        for (at in if (inner) listOf(0.30f, -0.30f) else listOf(0.42f, -0.42f)) m.add(Shapes.plate(line, emptyList(), Plane.ALONG_Z, (at - 0.045f) * pitch, (at + 0.045f) * pitch, 0f))
        return m
    }

    private fun chain(p: ScenePart, shift: Float): Mesh {
        val two = listOf(link(p, true), link(p, false))
        return Mesh().also { m -> loop(p).poses(shift).forEachIndexed { i, at -> m.add(two[i % 2].placed(at)) } }
    }

    val triangles: Int by lazy { items.groupBy { it.part.id }.entries.sumOf { (id, all) -> mesh(byId.getValue(id)).triangles * all.size } }

    companion object {
        fun axis(a: Axis3) = when (a) { Axis3.X -> V3(1f, 0f, 0f); Axis3.Y -> V3(0f, 1f, 0f); Axis3.Z -> V3(0f, 0f, 1f) }

        /** Degrees around x, then y, then z, all fixed axes. */
        fun euler(t: List<Float>) = Q.z(t[2]) * Q.y(t[1]) * Q.x(t[0])

        /** The turn that takes +y to [d]. */
        fun upright(d: V3): Q {
            val u = d.unit()
            val c = u.y.coerceIn(-1f, 1f)
            val a = V3(0f, 1f, 0f).cross(u)
            if (a.length() < 1e-5f) return if (c > 0) Q.NONE else Q.z(180f)
            return Q.about(a, acos(c) * 180f / PI.toFloat())
        }

        /** Rounds a closed outline by cutting its corners three times. */
        private fun round(line: List<P2>): List<P2> {
            var p = line
            repeat(3) { p = p.indices.flatMap { i -> val a = p[i]; val b = p[(i + 1) % p.size]; listOf(P2(a.a * 0.75f + b.a * 0.25f, a.b * 0.75f + b.b * 0.25f), P2(a.a * 0.25f + b.a * 0.75f, a.b * 0.25f + b.b * 0.75f)) } }
            return p
        }

        /** A soft curve through all points. */
        private fun curve(p: List<V3>, closed: Boolean): List<V3> {
            if (p.size < 3 && !closed) return dense(p, false)
            fun at(i: Int) = if (closed) p[i.mod(p.size)] else p[i.coerceIn(0, p.size - 1)]
            val out = ArrayList<V3>()
            for (i in 0 until (if (closed) p.size else p.size - 1)) for (s in 0 until 10) {
                val t = s / 10f
                val (a, b, c, d) = listOf(at(i - 1), at(i), at(i + 1), at(i + 2))
                out.add((b * 2f + (c - a) * t + (a * 2f - b * 5f + c * 4f - d) * (t * t) + (b * 3f - a - c * 3f + d) * (t * t * t)) * 0.5f)
            }
            out.add(if (closed) p[0] else p.last())
            return out
        }

        /** Straight runs with a short bend at each corner. */
        private fun dense(p: List<V3>, closed: Boolean): List<V3> {
            val q = if (closed) p + p[0] else p
            val out = arrayListOf(q[0])
            for (i in 1 until q.size - 1) {
                val back = (q[i - 1] - q[i]).let { it.unit() * min(it.length() * 0.3f, 0.006f) }
                val on = (q[i + 1] - q[i]).let { it.unit() * min(it.length() * 0.3f, 0.006f) }
                for (s in 0..4) (s / 4f).let { t -> out.add((q[i] + back) * ((1 - t) * (1 - t)) + q[i] * (2 * t * (1 - t)) + (q[i] + on) * (t * t)) }
            }
            out.add(q.last())
            return out
        }

        private fun caps(path: List<V3>, r: Float): Mesh {
            val m = Mesh()
            for ((at, d) in listOf(path.first() to path[0] - path[1], path.last() to path[path.size - 1] - path[path.size - 2]))
                m.add(Shapes.turned(listOf(P2(r, 0f), P2(0f, 0f)), steps = 14).placed(Pose(at, upright(d))))
            return m
        }

        fun box(m: Mesh, p: Pose): Pair<V3, V3> {
            var lo = V3(9f, 9f, 9f)
            var hi = V3(-9f, -9f, -9f)
            for (v in m.positions) p.at(v).let { lo = V3(min(lo.x, it.x), min(lo.y, it.y), min(lo.z, it.z)); hi = V3(max(hi.x, it.x), max(hi.y, it.y), max(hi.z, it.z)) }
            return lo to hi
        }

        internal fun close(a: Float, b: Float, part: Float) = abs(a - b) <= part * max(abs(a), abs(b))
        internal fun flat(a: V3, b: V3) = hypot(a.x - b.x, a.y - b.y)
    }
}
