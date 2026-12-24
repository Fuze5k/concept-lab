package dev.conceptlab.core.lock

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

data class V3(val x: Float, val y: Float, val z: Float) {
    operator fun plus(o: V3) = V3(x + o.x, y + o.y, z + o.z)
    operator fun minus(o: V3) = V3(x - o.x, y - o.y, z - o.z)
    operator fun times(k: Float) = V3(x * k, y * k, z * k)
    fun dot(o: V3) = x * o.x + y * o.y + z * o.z
    fun cross(o: V3) = V3(y * o.z - z * o.y, z * o.x - x * o.z, x * o.y - y * o.x)
    fun length() = sqrt(dot(this))
    fun unit(): V3 = length().let { if (it < 1e-9f) this else this * (1f / it) }
}

data class P2(val a: Float, val b: Float)

/** Turns drawing coordinates (a, b) plus a depth c into model space. */
enum class Plane(private val map: (Float, Float, Float) -> V3) {
    /** Drawn as (z, y), pushed along x: everything that runs the length of the lock. */
    ALONG_X({ a, b, c -> V3(c, b, a) }),

    /** Drawn as (x, z), pushed along y: the bored cut faces. */
    ALONG_Y({ a, b, c -> V3(a, c, b) }),

    /** Drawn as (x, y), pushed along z: keys. */
    ALONG_Z({ a, b, c -> V3(a, b, c) });

    fun at(a: Float, b: Float, c: Float) = map(a, b, c)
}

/** A triangle mesh in metres. Winding is worked out from the normals, so builders only have to get the normals right. */
class Mesh {
    val positions = ArrayList<V3>()
    val normals = ArrayList<V3>()

    /** Texture coordinates in metres on the surface; the first runs along the brushing. */
    val texture = ArrayList<P2>()
    val indices = ArrayList<Int>()

    fun vertex(p: V3, n: V3, t: P2): Int {
        positions.add(p)
        normals.add(n.unit())
        texture.add(t)
        return positions.size - 1
    }

    fun triangle(a: Int, b: Int, c: Int) {
        val face = (positions[b] - positions[a]).cross(positions[c] - positions[a])
        if (face.length() < 1e-12f) return
        val outward = face.dot(normals[a] + normals[b] + normals[c]) >= 0f
        indices.add(a)
        indices.add(if (outward) b else c)
        indices.add(if (outward) c else b)
    }

    fun quad(a: Int, b: Int, c: Int, d: Int) {
        triangle(a, b, c)
        triangle(a, c, d)
    }

    fun add(o: Mesh): Mesh {
        val base = positions.size
        positions.addAll(o.positions)
        normals.addAll(o.normals)
        texture.addAll(o.texture)
        o.indices.forEach { indices.add(it + base) }
        return this
    }

    fun moved(by: V3): Mesh = Mesh().also { m ->
        positions.forEach { m.positions.add(it + by) }
        m.normals.addAll(normals)
        m.texture.addAll(texture)
        m.indices.addAll(indices)
    }
}

object Shapes {
    private const val SMOOTH = 0.80f // cosine of about 37 degrees: flatter joints are shaded round, sharper ones stay edges

    fun arc(cx: Float, cy: Float, r: Float, fromDeg: Float, toDeg: Float, steps: Int): List<P2> = List(steps + 1) { i ->
        val t = (fromDeg + (toDeg - fromDeg) * i / steps) * PI.toFloat() / 180f
        P2(cx + r * cos(t), cy + r * sin(t))
    }

    fun circle(cx: Float, cy: Float, r: Float, steps: Int): List<P2> = arc(cx, cy, r, 0f, 360f, steps).dropLast(1)

    fun roundedBox(cx: Float, cy: Float, w: Float, h: Float, r: Float, steps: Int = 8): List<P2> {
        val x = w / 2 - r
        val y = h / 2 - r
        return arc(cx + x, cy + y, r, 0f, 90f, steps) + arc(cx - x, cy + y, r, 90f, 180f, steps) +
            arc(cx - x, cy - y, r, 180f, 270f, steps) + arc(cx + x, cy - y, r, 270f, 360f, steps)
    }

    fun area(p: List<P2>): Float {
        var s = 0f
        for (i in p.indices) {
            val q = p[(i + 1) % p.size]
            s += p[i].a * q.b - q.a * p[i].b
        }
        return s / 2
    }

    fun ccw(p: List<P2>) = if (area(p) < 0) p.reversed() else p

    /** Unit normals of each segment, pointing to the right of the walking direction (outward on a ccw outline). */
    private fun segmentNormals(p: List<P2>, closed: Boolean): List<P2> = List(if (closed) p.size else p.size - 1) { i ->
        val q = p[(i + 1) % p.size]
        val dx = q.a - p[i].a
        val dy = q.b - p[i].b
        val l = sqrt(dx * dx + dy * dy).coerceAtLeast(1e-9f)
        P2(dy / l, -dx / l)
    }

    private fun shaded(mine: P2, neighbour: P2?): P2 {
        if (neighbour == null || mine.a * neighbour.a + mine.b * neighbour.b < SMOOTH) return mine
        return P2(mine.a + neighbour.a, mine.b + neighbour.b)
    }

    /**
     * The wall of an extruded line. [side] is +1 when the surface looks to the right of the walking direction, -1 for the left.
     * [c0] and [c1] give the two ends for each point, so an end can follow a curve.
     */
    fun wall(
        line: List<P2>, closed: Boolean, plane: Plane, side: Int,
        c0: (P2) -> Float, c1: (P2) -> Float, keep: (P2, P2) -> Boolean = { _, _ -> true },
    ): Mesh {
        val m = Mesh()
        val n = segmentNormals(line, closed)
        var walked = 0f
        for (i in n.indices) {
            val p = line[i]
            val q = line[(i + 1) % line.size]
            val from = walked
            walked += sqrt((q.a - p.a) * (q.a - p.a) + (q.b - p.b) * (q.b - p.b))
            if (!keep(p, q)) continue
            val before = if (closed || i > 0) n[(i - 1 + n.size) % n.size] else null
            val after = if (closed || i < n.size - 1) n[(i + 1) % n.size] else null
            val np = shaded(n[i], before).let { plane.at(it.a * side, it.b * side, 0f) }
            val nq = shaded(n[i], after).let { plane.at(it.a * side, it.b * side, 0f) }
            m.quad(
                m.vertex(plane.at(p.a, p.b, c0(p)), np, P2(from, c0(p))), m.vertex(plane.at(q.a, q.b, c0(q)), nq, P2(walked, c0(q))),
                m.vertex(plane.at(q.a, q.b, c1(q)), nq, P2(walked, c1(q))), m.vertex(plane.at(p.a, p.b, c1(p)), np, P2(from, c1(p))),
            )
        }
        return m
    }

    /** A flat face with holes at depth [c], looking along +c or -c. */
    fun face(outline: List<P2>, holes: List<List<P2>>, plane: Plane, c: Float, look: Int): Mesh {
        val m = Mesh()
        val flat = Triangulator.bridge(ccw(outline), holes.map { ccw(it).reversed() })
        val normal = plane.at(0f, 0f, look.toFloat())
        val v = flat.map { m.vertex(plane.at(it.a, it.b, c), normal, it) }
        Triangulator.earClip(flat).forEach { (i, j, k) -> m.triangle(v[i], v[j], v[k]) }
        return m
    }

    /** Each point moved [d] into the material (for an outline) or into the hole's rim (for a hole, with a negative [d]). */
    fun inset(p: List<P2>, d: Float): List<P2> {
        val n = segmentNormals(p, true)
        return p.indices.map { i ->
            val u = n[(i - 1 + n.size) % n.size]
            val v = n[i]
            val k = (1f + u.a * v.a + u.b * v.b).coerceAtLeast(0.35f)
            P2(p[i].a - d * (u.a + v.a) / k, p[i].b - d * (u.b + v.b) / k)
        }
    }

    /** A plate from [c0] to [c1] with bevelled rims, holes included. */
    fun plate(outline: List<P2>, holes: List<List<P2>>, plane: Plane, c0: Float, c1: Float, bevel: Float): Mesh {
        val m = Mesh()
        val out = ccw(outline)
        val rims = listOf(out to 1) + holes.map { ccw(it) to -1 }
        for ((line, side) in rims) {
            m.add(wall(line, true, plane, side, { c0 + bevel }, { c1 - bevel }))
            if (bevel > 0f) for (look in listOf(-1, 1)) {
                val small = inset(line, bevel * side)
                val outer = if (look > 0) c1 - bevel else c0 + bevel
                val inner = if (look > 0) c1 else c0
                m.add(strip(line, small, outer, inner, plane, look, side))
            }
        }
        for (look in listOf(-1, 1)) {
            val c = if (look > 0) c1 else c0
            m.add(face(inset(out, bevel), holes.map { inset(ccw(it), -bevel) }, plane, c, look))
        }
        return m
    }

    private fun strip(outer: List<P2>, inner: List<P2>, cOuter: Float, cInner: Float, plane: Plane, look: Int, side: Int): Mesh {
        val m = Mesh()
        val n = segmentNormals(outer, true)
        for (i in outer.indices) {
            val j = (i + 1) % outer.size
            fun tilt(s: P2) = s.let { val l = sqrt(it.a * it.a + it.b * it.b); plane.at(it.a / l * side, it.b / l * side, look.toFloat()) }
            val np = tilt(shaded(n[i], n[(i - 1 + n.size) % n.size]))
            val nq = tilt(shaded(n[i], n[j]))
            m.quad(
                m.vertex(plane.at(outer[i].a, outer[i].b, cOuter), np, outer[i]), m.vertex(plane.at(outer[j].a, outer[j].b, cOuter), nq, outer[j]),
                m.vertex(plane.at(inner[j].a, inner[j].b, cInner), nq, inner[j]), m.vertex(plane.at(inner[i].a, inner[i].b, cInner), np, inner[i]),
            )
        }
        return m
    }

    /** A turned part around [axis]; [profile] is (radius, position along the axis), walked so the surface is on its right. */
    fun turned(profile: List<P2>, axis: V3 = V3(0f, 1f, 0f), steps: Int = 40): Mesh {
        val m = Mesh()
        val u = (if (abs(axis.x) > 0.5f) V3(0f, 1f, 0f) else V3(1f, 0f, 0f))
        val w = axis.cross(u).unit()
        val n = segmentNormals(profile, false)
        for (i in n.indices) {
            val np = shaded(n[i], n.getOrNull(i - 1))
            val nq = shaded(n[i], n.getOrNull(i + 1))
            val low = IntArray(steps + 1)
            val high = IntArray(steps + 1)
            for (s in 0..steps) {
                val t = 2f * PI.toFloat() * s / steps
                val r = u * cos(t) + w * sin(t)
                val round = s / steps.toFloat() * 0.06f
                low[s] = m.vertex(r * profile[i].a + axis * profile[i].b, r * np.a + axis * np.b, P2(round, profile[i].b + profile[i].a))
                high[s] = m.vertex(r * profile[i + 1].a + axis * profile[i + 1].b, r * nq.a + axis * nq.b, P2(round, profile[i + 1].b + profile[i + 1].a))
            }
            for (s in 0 until steps) m.quad(low[s], low[s + 1], high[s + 1], high[s])
        }
        return m
    }

    /** A round wire along a path. */
    fun wire(path: List<V3>, r: Float, sides: Int = 10): Mesh {
        val m = Mesh()
        var side = V3(0f, 0f, 0f)
        val rings = path.indices.map { i ->
            val dir = (path[minOf(i + 1, path.size - 1)] - path[maxOf(i - 1, 0)]).unit()
            val seed = if (i == 0) (if (abs(dir.y) < 0.9f) V3(0f, 1f, 0f) else V3(1f, 0f, 0f)) else side
            side = (seed - dir * seed.dot(dir)).unit()
            val up = dir.cross(side)
            List(sides + 1) { s ->
                val t = 2f * PI.toFloat() * s / sides
                val n = side * cos(t) + up * sin(t)
                m.vertex(path[i] + n * r, n, P2(i * 0.004f, s * 0.004f))
            }
        }
        for (i in 0 until rings.size - 1) for (s in 0 until sides) m.quad(rings[i][s], rings[i][s + 1], rings[i + 1][s + 1], rings[i + 1][s])
        return m
    }
}

/** Ear clipping, enough for outlines of a few hundred points. */
object Triangulator {
    private fun turn(o: P2, a: P2, b: P2) = (a.a - o.a) * (b.b - o.b) - (a.b - o.b) * (b.a - o.a)

    private fun inside(p: P2, a: P2, b: P2, c: P2) = turn(a, b, p) >= 0 && turn(b, c, p) >= 0 && turn(c, a, p) >= 0

    /** Cuts every (clockwise) hole into the (ccw) outline by a double line to its nearest visible corner. */
    fun bridge(outline: List<P2>, holes: List<List<P2>>): List<P2> {
        var line = outline
        for (hole in holes.sortedByDescending { h -> h.maxOf { it.a } }) {
            val start = hole.indices.maxBy { hole[it].a }
            val from = hole[start]
            val to = line.indices.sortedBy { i -> (line[i].a - from.a).let { it * it } + (line[i].b - from.b).let { it * it } }
                .first { i -> line.indices.none { j -> crosses(from, line[i], line[j], line[(j + 1) % line.size]) } }
            line = line.subList(0, to + 1) + hole.subList(start, hole.size) + hole.subList(0, start + 1) + line.subList(to, line.size)
        }
        return line
    }

    private fun crosses(p: P2, q: P2, a: P2, b: P2): Boolean {
        if (a == q || b == q) return false
        return turn(p, q, a) * turn(p, q, b) < 0 && turn(a, b, p) * turn(a, b, q) < 0
    }

    fun earClip(p: List<P2>): List<Triple<Int, Int, Int>> {
        val left = p.indices.toMutableList()
        val out = ArrayList<Triple<Int, Int, Int>>()
        while (left.size > 3) {
            var best = -1
            for (i in left.indices) {
                val a = left[(i - 1 + left.size) % left.size]
                val b = left[i]
                val c = left[(i + 1) % left.size]
                val area = turn(p[a], p[b], p[c])
                if (area < 0f) continue
                if (area < 1e-12f) { best = i; break } // a straight corner: drop it
                val blocked = left.any { j -> p[j] != p[a] && p[j] != p[b] && p[j] != p[c] && inside(p[j], p[a], p[b], p[c]) }
                if (!blocked) { best = i; break }
            }
            check(best >= 0) { "outline cannot be triangulated, ${left.size} corners left" }
            out.add(Triple(left[(best - 1 + left.size) % left.size], left[best], left[(best + 1) % left.size]))
            left.removeAt(best)
        }
        out.add(Triple(left[0], left[1], left[2]))
        return out
    }
}
