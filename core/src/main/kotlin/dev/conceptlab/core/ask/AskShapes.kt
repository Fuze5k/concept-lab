package dev.conceptlab.core.ask

import dev.conceptlab.core.shape.Gears
import dev.conceptlab.core.shape.Mesh
import dev.conceptlab.core.shape.P2
import dev.conceptlab.core.shape.Plane
import dev.conceptlab.core.shape.Pose
import dev.conceptlab.core.shape.Q
import dev.conceptlab.core.shape.Shapes
import dev.conceptlab.core.shape.V3
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** A glass dome with a question mark in it: the place where a machine is still missing. Metres; the origin is the middle of the underside. */
object AskShapes {
    const val FOOT = 0.034f
    const val RADIUS = 0.128f
    const val HEIGHT = 0.33f

    fun foot(): Mesh = Shapes.turned(listOf(P2(0f, 0f), P2(0.158f, 0f), P2(0.160f, 0.003f), P2(0.160f, 0.012f), P2(0.154f, 0.017f), P2(0.148f, 0.019f), P2(0.146f, 0.030f), P2(0.143f, FOOT), P2(0f, FOOT)), steps = 72)
    fun ring(): Mesh = Shapes.turned(listOf(P2(0.126f, FOOT), P2(0.139f, FOOT), P2(0.139f, FOOT + 0.005f), P2(0.135f, FOOT + 0.009f), P2(0.130f, FOOT + 0.009f), P2(0.126f, FOOT + 0.006f)), steps = 72)

    fun dome(): Mesh {
        val wall = FOOT + HEIGHT - RADIUS
        return Shapes.turned(listOf(P2(RADIUS, FOOT + 0.002f), P2(RADIUS, wall)) + Shapes.arc(0f, wall, RADIUS, 0f, 90f, 20).drop(1), steps = 64)
    }

    fun knob(): Mesh = Shapes.turned(listOf(P2(0f, 0f), P2(0.008f, 0f), P2(0.006f, 0.005f)) + Shapes.arc(0f, 0.014f, 0.0105f, -55f, 90f, 12), steps = 28).moved(V3(0f, FOOT + HEIGHT - 0.001f, 0f))

    /** Stands upright in the x-y plane around its middle, 0.17 tall. */
    fun mark(): Mesh {
        val thick = 0.0125f
        val bow = List(15) { i -> (168f - i * 17.2f).let { a -> V3(0.043f * cos(a * PI.toFloat() / 180), 0.040f + 0.043f * sin(a * PI.toFloat() / 180), 0f) } }
        val line = smooth(bow + listOf(V3(0.0045f, -0.012f, 0f), V3(0f, -0.026f, 0f), V3(0f, -0.042f, 0f)))
        val m = Shapes.wire(line, thick, 18)
        for (p in listOf(line.first(), line.last())) m.add(ball(thick).moved(p))
        return m.add(ball(0.0155f).moved(V3(0f, -0.072f, 0f)))
    }

    private fun ball(r: Float) = Shapes.turned(Shapes.arc(0f, 0f, r, -90f, 90f, 14), steps = 24)
    private fun smooth(p: List<V3>): List<V3> = p.zipWithNext().flatMap { (a, b) -> List(3) { a + (b - a) * (it / 3f) } }.let { q ->
        List(q.size) { i -> (q[maxOf(i - 1, 0)] + q[i] + q[minOf(i + 1, q.size - 1)]) * (1 / 3f) } + p.last()
    }

    /** What whirls in the dome while a machine is being thought out. */
    fun bits(): List<Mesh> = listOf(
        Shapes.plate(Gears.outline(14, 0.017f), listOf(Shapes.circle(0f, 0f, 0.006f, 20)), Plane.ALONG_Z, -0.0035f, 0.0035f, 0.0006f),
        Shapes.plate(Gears.sprocket(12, 0.015f), listOf(Shapes.circle(0f, 0f, 0.005f, 20)), Plane.ALONG_Z, -0.0015f, 0.0015f, 0.0004f),
        Shapes.wire(List(73) { i -> (i / 72f).let { t -> V3(0.008f * cos(t * 8 * PI.toFloat()), (t - 0.5f) * 0.034f, 0.008f * sin(t * 8 * PI.toFloat())) } }, 0.0014f, 8),
        Shapes.turned(listOf(P2(0f, -0.016f), P2(0.0045f, -0.016f), P2(0.0045f, 0.006f), P2(0.0095f, 0.007f), P2(0.0095f, 0.014f), P2(0.008f, 0.016f), P2(0f, 0.016f)), steps = 6),
        Shapes.plate(listOf(P2(-0.020f, -0.006f), P2(0.014f, -0.004f), P2(0.019f, 0f), P2(0.014f, 0.004f), P2(-0.020f, 0.006f), P2(-0.024f, 0f)), listOf(Shapes.circle(-0.016f, 0f, 0.0028f, 14), Shapes.circle(0.013f, 0f, 0.0018f, 12)), Plane.ALONG_Z, -0.0018f, 0.0018f, 0.0004f),
    )

    /** Where bit [i] is after [t] seconds, and how it is turned. Every one has its own height and pace; none touches the glass. */
    fun bit(i: Int, t: Float): Pose {
        val pace = 0.55f + 0.09f * ((i * 5) % 7)
        val a = i * 2.4f + t * pace
        val r = 0.050f + 0.040f * ((i * 3) % 5) / 4f
        val y = FOOT + 0.055f + 0.15f * ((i * 7) % 12) / 11f + 0.012f * sin(t * 1.3f + i)
        return Pose(V3(r * cos(a), y, r * sin(a)), Q.y(t * 40f + i * 50f) * Q.x(t * 63f * (if (i % 2 == 0) 1 else -1) + i * 31f))
    }

    class Kit { val foot = foot(); val ring = ring(); val dome = dome(); val knob = knob(); val mark = mark(); val bits = bits() }
}
