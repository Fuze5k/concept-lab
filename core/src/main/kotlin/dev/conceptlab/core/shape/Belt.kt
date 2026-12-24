package dev.conceptlab.core.shape

import kotlin.math.PI
import kotlin.math.acos
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

data class Wheel(val x: Float, val y: Float, val r: Float)

/** A chain or belt drawn tight around the outside of [wheels], in the x-y plane. The wheels are given in counter-clockwise order. */
class Belt(val wheels: List<Wheel>) {
    /** One stretch: straight, or an arc around a wheel. */
    private class Stretch(val length: Float, val at: (Float) -> Pair<P2, Float>)

    private val stretches = ArrayList<Stretch>()
    val length: Float

    init {
        // where the straight run from wheel i to the next one leaves and lands, as one angle on both
        val angles = wheels.indices.map { i ->
            val a = wheels[i]
            val b = wheels[(i + 1) % wheels.size]
            val d = hypot(b.x - a.x, b.y - a.y)
            require(d > kotlin.math.abs(a.r - b.r)) { "one wheel lies inside the other" }
            atan2(b.y - a.y, b.x - a.x) - acos((a.r - b.r) / d)
        }
        for (i in wheels.indices) {
            val w = wheels[i]
            val from = angles[(i - 1 + wheels.size) % wheels.size]
            var turn = angles[i] - from
            while (turn < 0f) turn += 2 * PI.toFloat()
            while (turn >= 2 * PI.toFloat()) turn -= 2 * PI.toFloat()
            stretches.add(Stretch(turn * w.r) { s -> (from + s / w.r).let { P2(w.x + w.r * cos(it), w.y + w.r * sin(it)) to it + PI.toFloat() / 2 } })
            val n = wheels[(i + 1) % wheels.size]
            val p = P2(w.x + w.r * cos(angles[i]), w.y + w.r * sin(angles[i]))
            val q = P2(n.x + n.r * cos(angles[i]), n.y + n.r * sin(angles[i]))
            val l = hypot(q.a - p.a, q.b - p.b)
            val way = atan2(q.b - p.b, q.a - p.a)
            stretches.add(Stretch(l) { s -> P2(p.a + (q.a - p.a) * s / l, p.b + (q.b - p.b) * s / l) to way })
        }
        length = stretches.sumOf { it.length.toDouble() }.toFloat()
    }

    /** The point [s] metres along the belt, counter-clockwise, and the direction it runs there (radians). */
    fun at(s: Float): Pair<P2, Float> {
        var left = s.mod(length)
        for (x in stretches) { if (left <= x.length) return x.at(left); left -= x.length }
        return stretches.last().let { it.at(it.length) }
    }

    /** The belt itself: a flat band [width] wide around [z], [thick] thick. */
    fun band(z: Float, width: Float, thick: Float, step: Float = 0.004f): Mesh {
        val n = (length / step).toInt()
        val outer = List(n) { i -> at(length * i / n).let { (p, way) -> P2(p.a + thick / 2 * sin(way), p.b - thick / 2 * cos(way)) } }
        val inner = List(n) { i -> at(length * i / n).let { (p, way) -> P2(p.a - thick / 2 * sin(way), p.b + thick / 2 * cos(way)) } }
        val m = Shapes.wall(outer, true, Plane.ALONG_Z, 1, { z - width / 2 }, { z + width / 2 })
        m.add(Shapes.wall(inner, true, Plane.ALONG_Z, -1, { z - width / 2 }, { z + width / 2 }))
        for (look in listOf(-1, 1)) {
            val c = z + look * width / 2
            val normal = V3(0f, 0f, look.toFloat())
            for (i in 0 until n) {
                val j = (i + 1) % n
                m.quad(m.vertex(V3(outer[i].a, outer[i].b, c), normal, outer[i]), m.vertex(V3(outer[j].a, outer[j].b, c), normal, outer[j]),
                    m.vertex(V3(inner[j].a, inner[j].b, c), normal, inner[j]), m.vertex(V3(inner[i].a, inner[i].b, c), normal, inner[i]))
            }
        }
        return m
    }
}

/** Toothed wheels, drawn in the x-y plane. */
object Gears {
    /** A spur gear's outline with straight-sided teeth on the pitch radius [r]; tooth 0 stands at angle 0. */
    fun outline(teeth: Int, r: Float): List<P2> {
        val module = 2 * r / teeth
        val tip = r + module * 0.95f
        val root = r - module * 1.15f
        val pitch = 2 * PI.toFloat() / teeth
        return List(teeth * 4) { i ->
            val (k, radius) = when (i % 4) { 0 -> -0.31f to root; 1 -> -0.13f to tip; 2 -> 0.13f to tip; else -> 0.31f to root }
            val a = (i / 4 + k) * pitch
            P2(radius * cos(a), radius * sin(a))
        }
    }

    /** A chain wheel: rounded gaps between slim teeth. */
    fun sprocket(teeth: Int, r: Float): List<P2> {
        val gap = 2 * PI.toFloat() * r / teeth
        return List(teeth * 6) { i ->
            val (k, d) = when (i % 6) { 0 -> 0f to -0.32f; 1 -> 0.20f to -0.24f; 2 -> 0.36f to 0.06f; 3 -> 0.46f to 0.34f; 4 -> 0.54f to 0.34f; else -> 0.64f to 0.06f }
            val a = (i / 6 + k) * 2 * PI.toFloat() / teeth
            (r + d * gap).let { P2(it * cos(a), it * sin(a)) }
        }
    }

    /** Round holes in a ring, to make a disc lighter. */
    fun holes(count: Int, ring: Float, r: Float, from: Float = 0f): List<List<P2>> =
        List(count) { i -> (from + 2 * PI.toFloat() * i / count).let { Shapes.circle(ring * cos(it), ring * sin(it), r, 24) } }
}
