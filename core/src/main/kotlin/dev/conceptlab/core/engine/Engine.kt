package dev.conceptlab.core.engine

import dev.conceptlab.core.shape.P2
import dev.conceptlab.core.shape.Pose
import dev.conceptlab.core.shape.Q
import dev.conceptlab.core.shape.V3
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

enum class Stroke { INTAKE, COMPRESSION, POWER, EXHAUST }

/**
 * A four-stroke engine cut open towards the player. Everything follows from one number, the crank angle in degrees, 0 to 720, 0 when the
 * piston is at the top and the intake begins. Metres from the crank's axis, which runs along z; the crank turns clockwise.
 */
object Engine {
    const val CRANK = 0.042f
    const val ROD = 0.140f
    const val BORE = 0.050f
    /** From the piston pin to the crown. */
    const val CROWN = 0.030f
    /** The flat between cylinder and head; the roof of the chamber rises from here to the middle. */
    const val DECK = 0.2185f
    const val VALVE_TILT = 22f
    const val VALVE_X = 0.0245f
    const val VALVE_R = 0.0185f
    const val STEM = 0.092f
    const val LIFT = 0.0095f
    const val CAM_BASE = 0.0165f
    /** The follower on the valve ends in a dome of this radius. */
    const val DOME = 0.010f
    const val INTAKE_PEAK = 110f
    const val EXHAUST_PEAK = 610f
    private const val HALF_OPEN = 122f
    const val SPARK = 350f

    private fun sind(deg: Float): Float = sin(deg * PI.toFloat() / 180f)
    private fun cosd(deg: Float): Float = cos(deg * PI.toFloat() / 180f)
    private val slope = sind(VALVE_TILT) / cosd(VALVE_TILT)

    fun turn(a: Float) = a.mod(720f)
    fun strokeOf(a: Float) = Stroke.entries[(turn(a) / 180f).toInt().coerceIn(0, 3)]

    fun crankPin(a: Float) = P2(CRANK * sind(a), CRANK * cosd(a))
    fun pinHeight(a: Float) = crankPin(a).let { it.b + sqrt(ROD * ROD - it.a * it.a) }
    fun crown(a: Float) = pinHeight(a) + CROWN
    fun roof(x: Float) = DECK + (BORE - abs(x)).coerceAtLeast(0f) * slope

    /** Degrees from [a] to [peak], the short way round the 720. */
    private fun away(a: Float, peak: Float) = (a - peak + 360f).mod(720f) - 360f

    fun lift(a: Float, peak: Float): Float = away(a, peak).let { d -> if (abs(d) >= HALF_OPEN) 0f else cosd(d / HALF_OPEN * 90f).let { LIFT * it * it } }
    fun intakeLift(a: Float) = lift(a, INTAKE_PEAK)
    fun exhaustLift(a: Float) = lift(a, EXHAUST_PEAK)

    /** [side] is -1 for the intake valve on the left, 1 for the exhaust valve on the right. The way out of the chamber along the stem. */
    fun axis(side: Int) = V3(side * sind(VALVE_TILT), cosd(VALVE_TILT), 0f)
    fun seat(side: Int) = V3(side * VALVE_X, roof(VALVE_X), 0f)
    fun camCentre(side: Int) = seat(side) + axis(side) * (STEM + DOME + CAM_BASE)

    /** The path of the dome's centre around the cam, seen from the cam: its outline is this, drawn in by the dome's radius. */
    fun camPitch(side: Int): List<P2> {
        val down = axis(side) * -1f
        val contact = kotlin.math.atan2(down.y, down.x) * 180f / PI.toFloat()
        return List(180) { i ->
            val at = i * 2f
            val r = CAM_BASE + DOME + lift(2f * (at - contact), if (side < 0) INTAKE_PEAK else EXHAUST_PEAK)
            P2(r * cosd(at), r * sind(at))
        }
    }

    // ---- where the moving parts are ----

    fun crankPose(a: Float) = Pose(turn = Q.z(-a))
    fun camPose(side: Int, a: Float) = Pose(camCentre(side), Q.z(-a / 2f))
    fun pistonPose(a: Float) = Pose(V3(0f, pinHeight(a), 0f))

    /** The rod is drawn upright from its big end at the origin. */
    fun rodPose(a: Float) = crankPin(a).let { p -> Pose(V3(p.a, p.b, 0f), Q.z(kotlin.math.asin(p.a / ROD) * 180f / PI.toFloat())) }

    /** Valves are drawn upright, their face at the origin. */
    fun valvePose(side: Int, a: Float): Pose {
        val l = if (side < 0) intakeLift(a) else exhaustLift(a)
        return Pose(seat(side) - axis(side) * l, Q.z(-side * VALVE_TILT))
    }

    // ---- the gas ----

    /** How the gas in the cylinder looks: colour, how solid, how much it shines. */
    data class Gas(val rgb: Int, val thick: Float, val shine: Float)

    private val shades = listOf(
        0f to Gas(0x4FB4FF, 0.10f, 0.25f), 180f to Gas(0x4FB4FF, 0.20f, 0.25f), 330f to Gas(0x7C5CFF, 0.52f, 0.45f), 352f to Gas(0x9A6CFF, 0.60f, 0.6f),
        366f to Gas(0xFFF1C0, 0.80f, 2.2f), 390f to Gas(0xFFB43C, 0.72f, 1.9f), 450f to Gas(0xFF6A1E, 0.46f, 1.0f), 530f to Gas(0xB0563A, 0.30f, 0.35f),
        580f to Gas(0x8D8781, 0.30f, 0.10f), 700f to Gas(0x8D8781, 0.22f, 0.10f), 720f to Gas(0x4FB4FF, 0.10f, 0.25f),
    )

    /** Unless it burns the gas only thins out again after the top. */
    fun gas(a: Float, burns: Boolean = true): Gas {
        val at = turn(a).let { if (burns || it < SPARK) it else if (it < 540f) (720f - it).coerceIn(180f, SPARK) else 100f }
        val i = shades.indexOfLast { it.first <= at }.coerceAtMost(shades.size - 2)
        val (from, p) = shades[i]
        val (to, q) = shades[i + 1]
        val t = (at - from) / (to - from)
        fun ch(s: Int) = ((p.rgb shr s and 255) * (1 - t) + (q.rgb shr s and 255) * t).toInt() shl s
        return Gas(ch(16) or ch(8) or ch(0), p.thick + (q.thick - p.thick) * t, p.shine + (q.shine - p.shine) * t)
    }

    /** 0 to 1: the flame running out from the plug, and how bright it still is. */
    fun flame(a: Float): Pair<Float, Float> {
        val d = turn(a) - SPARK
        if (d < 0f || d > 170f) return 0f to 0f
        return (d / 38f).coerceAtMost(1f) to (d / 10f).coerceAtMost(1f) * (1f - (d - 26f).coerceAtLeast(0f) / 144f).let { it * it * it }
    }

    const val MOLECULES = 46
    const val MOLECULE_R = 0.0033f

    /** From the pipe through the port and past the open valve, around its outer or its inner rim; drawn for the intake side. */
    private val ways = listOf(
        listOf(P2(-0.142f, 0.247f), P2(-0.078f, 0.247f), P2(-0.056f, 0.2445f), P2(-0.0455f, 0.2340f), P2(-0.0420f, 0.2185f), P2(-0.0440f, 0.2120f)),
        listOf(P2(-0.142f, 0.247f), P2(-0.078f, 0.247f), P2(-0.034f, 0.2510f), P2(-0.0150f, 0.2440f), P2(-0.0045f, 0.2320f), P2(-0.0010f, 0.2235f)),
    )
    private const val PASSING = 85f

    private fun along(way: List<P2>, t: Float): P2 {
        val lengths = way.zipWithNext { p, q -> sqrt((q.a - p.a) * (q.a - p.a) + (q.b - p.b) * (q.b - p.b)) }
        var left = t.coerceIn(0f, 1f) * lengths.sum()
        for (i in lengths.indices) {
            if (left <= lengths[i] || i == lengths.size - 1) return (left / lengths[i]).coerceAtMost(1f).let { k -> P2(way[i].a + (way[i + 1].a - way[i].a) * k, way[i].b + (way[i + 1].b - way[i].b) * k) }
            left -= lengths[i]
        }
        return way.last()
    }

    /** Even scatter without a random generator. */
    private fun spread(i: Int, base: Float) = (0.5f + i * base).mod(1f)

    /** Where molecule [i] is and its size, 0 to 1; null while it is outside the engine. */
    fun molecule(i: Int, a: Float): Pair<V3, Float>? = path(i, a)?.let { (v, k) -> offTheWall(v) to k }

    private fun offTheWall(v: V3): V3 {
        if (v.y > DECK + 0.004f) return v
        val room = sqrt((BORE - MOLECULE_R).let { it * it } - v.z * v.z)
        return V3(v.x.coerceIn(-room, room), v.y, v.z)
    }

    private fun path(i: Int, a: Float): Pair<V3, Float>? {
        val at = turn(a)
        // it comes in while the intake valve stands open and leaves while the exhaust valve does
        val t = (i + 0.5f) / MOLECULES
        val arrives = 62f + 138f * t
        val leaves = 538f + 118f * spread(i, 0.618034f)
        val z = -0.004f - 0.032f * spread(i, 0.754878f)
        val way = ways[i % 2]
        if (at < arrives) {
            val s = 1f - (arrives - at) / PASSING
            if (s <= 0f) return null
            val p = along(way, s)
            // the last stretch goes over into its own place in the cylinder
            return V3(p.a, min(p.b, 1f), z * 0.5f - 0.004f) to min(1f, s * 6f)
        }
        val inside = inCylinder(i, at, z)
        if (at < arrives + 30f) return mix(along(way, 1f).let { V3(it.a, it.b, z * 0.5f - 0.004f) }, inside, (at - arrives) / 30f, at) to 1f
        if (at < leaves) return inside to 1f
        val s = (at - leaves) / PASSING
        val out = along(way, 1f).let { V3(-it.a, it.b, z * 0.5f - 0.004f) }
        if (s < 0.3f) return mix(inside, out, s / 0.3f, at) to 1f
        val u = (s - 0.3f) / 0.7f
        if (u >= 1f) return null
        val p = along(way, 1f - u)
        return V3(-p.a, p.b, z * 0.5f - 0.004f) to min(1f, (1f - u) * 6f)
    }

    /** On the way between two places it still has to stay above the crown and below the roof. */
    private fun mix(p: V3, q: V3, t: Float, a: Float): V3 {
        val k = t.coerceIn(0f, 1f).let { it * it * (3 - 2 * it) }
        val v = p + (q - p) * k
        return V3(v.x, v.y.coerceIn(crown(a) + MOLECULE_R, max(crown(a) + MOLECULE_R, max(roof(v.x) - MOLECULE_R * 0.8f, min(p.y, q.y)))), v.z)
    }

    private fun inCylinder(i: Int, a: Float, z: Float): V3 {
        val hot = gas(a).shine
        val shake = 0.0016f + 0.0018f * hot
        val x = (spread(i, 0.7548777f) * 2f - 1f) * (BORE - 0.0075f) * sqrt(1f - (z / BORE) * (z / BORE)) + shake * sind(a * 3.1f + i * 77f)
        val low = crown(a) + MOLECULE_R + 0.0008f
        val high = roof(x) - MOLECULE_R - 0.0008f
        val h = spread(i, 0.5698403f)
        val y = low + (high - low) * h + shake * cosd(a * 2.7f + i * 51f)
        return V3(x, y.coerceIn(min(low, high), max(low, high)), z)
    }
}
