package dev.conceptlab.core.lock

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * A pin tumbler lock about the size of a melon, cut open towards the player (+z). Metres; the plug turns around the x axis,
 * the key comes in from +x. Everything here is measured from the axis of the plug.
 */
object Lock {
    const val PLUG_R = 0.055f
    /** The edge between plug and housing at the pins: where every split has to stand. */
    const val EDGE = PLUG_R
    val PIN_X = floatArrayOf(0.070f, 0.035f, 0f, -0.035f, -0.070f)

    /** Lengths of the lower pins: the lock's secret. */
    val PIN_LENGTH = floatArrayOf(0.053f, 0.068f, 0.057f, 0.070f, 0.050f)
    const val DRIVER_LENGTH = 0.036f
    const val PIN_REST = -0.018f
    const val CHAMBER_TOP = 0.158f

    val RIGHT_KEY = Bitting(FloatArray(5) { EDGE - PIN_LENGTH[it] })
    val WRONG_KEY = Bitting(floatArrayOf(-0.014f, 0.006f, -0.013f, 0.003f, -0.012f))

    const val KEY_TIP = -0.104f
    const val KEY_TOP = 0.0125f
    const val KEY_BOTTOM = -0.0270f
    const val BOW_HOLE = 0.2150f
}

/** The toothed edge of a key: five flats at the pins, 45 degree flanks between them. */
class Bitting(val cuts: FloatArray) {
    /** Height of the edge at [u], measured along the key when it is fully in. Below the blade for anything past the tip. */
    fun top(u: Float): Float {
        if (u < Lock.KEY_TIP) return -1f
        var y = min(Lock.KEY_TOP, -0.023f + (u - Lock.KEY_TIP) * 0.95f)
        for (i in cuts.indices) y = min(y, cuts[i] + max(0f, abs(u - Lock.PIN_X[i]) - 0.0045f))
        return y
    }

    /** Where the foot of pin [i] stands when the key is pulled out by [slide]. */
    fun lift(i: Int, slide: Float): Float {
        var y = Lock.PIN_REST
        for (d in -2..2) y = max(y, top(Lock.PIN_X[i] - slide + d * 0.0012f))
        return y
    }

    fun edge(): List<P2> {
        val from = Lock.KEY_TIP
        val to = 0.140f
        val all = List(977) { i -> (from + (to - from) * i / 976).let { P2(it, top(it)) } }
        val out = arrayListOf(all[0]) // keep only the corners
        for (i in 1 until all.size - 1) {
            val a = out.last()
            val b = all[i + 1]
            val t = (all[i].a - a.a) / (b.a - a.a)
            if (abs(a.b + (b.b - a.b) * t - all[i].b) > 0.00004f) out.add(all[i])
        }
        return out + all.last()
    }
}

object LockShapes {
    private const val OUTER = 0.080f
    private const val TOWER = 0.034f
    private const val TOP = 0.168f
    private const val HOLE = Lock.PLUG_R + 0.0005f
    private const val BORE = 0.0114f
    private const val WINDOW_LEFT = -0.108f
    private const val WINDOW_RIGHT = 0.100f
    private const val HOUSING_LEFT = -0.130f
    private const val HOUSING_RIGHT = 0.130f
    private const val PLUG_LEFT = -0.137f
    private const val PLUG_RIGHT = 0.139f
    private const val SILL_HOUSING = -0.036f
    private const val SILL_PLUG = Lock.KEY_BOTTOM - 0.0005f
    private const val KEYWAY = 0.0072f
    private const val KEYWAY_TOP = Lock.KEY_TOP + 0.0010f

    private fun deg(rad: Float) = rad * 180f / PI.toFloat()

    /** The uncut shape of the housing in (z, y): a barrel with a tower for the springs. */
    private fun housingOutline(): List<P2> {
        val join = deg(asin(TOWER / OUTER)) // from straight up
        val round = 0.010f
        return Shapes.arc(TOWER - round, TOP - round, round, 0f, 90f, 8) +
            Shapes.arc(-TOWER + round, TOP - round, round, 90f, 180f, 8) +
            Shapes.arc(0f, 0f, OUTER, 90f + join, 450f - join, 72)
    }

    /** The bored line (x, z) of a cut face: flat at z = 0 with a half round at every pin. */
    private fun boredLine(): List<P2> {
        val line = arrayListOf(P2(WINDOW_LEFT, 0f))
        for (x in Lock.PIN_X.reversed()) line.addAll(Shapes.arc(x, 0f, BORE, 180f, 360f, 16))
        line.add(P2(WINDOW_RIGHT, 0f))
        return line
    }

    /** Polished outside of the housing. */
    fun housing(): Mesh {
        val hole = Shapes.circle(0f, 0f, HOLE, 72)
        val full = housingOutline()
        val m = Shapes.plate(full, listOf(hole), Plane.ALONG_X, WINDOW_RIGHT, HOUSING_RIGHT, 0.0022f)
        m.add(Shapes.plate(full, listOf(hole), Plane.ALONG_X, HOUSING_LEFT, WINDOW_LEFT, 0.0022f))
        val body = housingWindowOutline()
        m.add(Shapes.wall(body, true, Plane.ALONG_X, 1, { WINDOW_LEFT }, { WINDOW_RIGHT }) { p, q -> !isCut(p, q) })
        for (x in Lock.PIN_X) {
            m.add(Shapes.turned(listOf(P2(0.0125f, TOP - 0.001f), P2(0.0125f, TOP + 0.0015f), P2(0.0112f, TOP + 0.0028f),
                P2(0.0050f, TOP + 0.0028f), P2(0.0042f, TOP + 0.0012f), P2(0f, TOP + 0.0012f)), steps = 32).moved(V3(x, 0f, 0f)))
        }
        return m
    }

    /** The housing's section where the window is: the front above the sill is gone. */
    private fun housingWindowOutline(): List<P2> {
        val join = deg(asin(TOWER / OUTER))
        val round = 0.010f
        val sillOuter = deg(asin(SILL_HOUSING / OUTER))
        val sillInner = deg(asin(SILL_HOUSING / HOLE))
        return listOf(P2(0f, TOP)) +
            Shapes.arc(-TOWER + round, TOP - round, round, 90f, 180f, 8) +
            Shapes.arc(0f, 0f, OUTER, 90f + join, 360f + sillOuter, 60) +
            Shapes.arc(0f, 0f, HOLE, 360f + sillInner, 90f, 60)
    }

    private fun isCut(p: P2, q: P2) =
        (abs(p.a) < 1e-4f && abs(q.a) < 1e-4f) || (abs(p.b - SILL_HOUSING) < 1e-4f && abs(q.b - SILL_HOUSING) < 1e-4f)

    /** The faces the saw left: tower with its half bores, and the sill. */
    fun housingCut(): Mesh {
        val m = Shapes.wall(boredLine(), false, Plane.ALONG_Y, -1, { Lock.EDGE - 0.0008f }, { Lock.CHAMBER_TOP })
        m.add(Shapes.face(listOf(P2(0f, Lock.CHAMBER_TOP), P2(0f, TOP), P2(1f, 0f)).let {
            listOf(P2(WINDOW_LEFT, Lock.CHAMBER_TOP), P2(WINDOW_RIGHT, Lock.CHAMBER_TOP), P2(WINDOW_RIGHT, TOP), P2(WINDOW_LEFT, TOP))
        }, emptyList(), Plane.ALONG_Z, 0f, 1))
        for (x in Lock.PIN_X) m.add(Shapes.face(Shapes.arc(x, 0f, BORE, 180f, 360f, 16), emptyList(), Plane.ALONG_Y, Lock.CHAMBER_TOP, -1))
        val z0 = sqrt(HOLE * HOLE - SILL_HOUSING * SILL_HOUSING)
        val z1 = sqrt(OUTER * OUTER - SILL_HOUSING * SILL_HOUSING)
        m.add(Shapes.face(listOf(P2(WINDOW_LEFT, z0), P2(WINDOW_RIGHT, z0), P2(WINDOW_RIGHT, z1), P2(WINDOW_LEFT, z1)),
            emptyList(), Plane.ALONG_Y, SILL_HOUSING, 1))
        return m
    }

    private val keyway = Shapes.roundedBox(0f, (KEYWAY_TOP + SILL_PLUG) / 2, KEYWAY * 2, KEYWAY_TOP - SILL_PLUG, 0.0028f, 4)

    fun plug(): Mesh {
        val r = Lock.PLUG_R
        val round = Shapes.circle(0f, 0f, r, 72)
        val m = Shapes.plate(round, listOf(keyway), Plane.ALONG_X, WINDOW_RIGHT, PLUG_RIGHT, 0.0012f)
        m.add(Shapes.plate(Shapes.circle(0f, 0f, r + 0.007f, 72), listOf(keyway), Plane.ALONG_X, HOUSING_RIGHT + 0.0008f, PLUG_RIGHT + 0.0015f, 0.0016f))
        m.add(Shapes.plate(round, emptyList(), Plane.ALONG_X, PLUG_LEFT, WINDOW_LEFT, 0.0012f))
        val sill = deg(asin(SILL_PLUG / r))
        m.add(Shapes.wall(Shapes.arc(0f, 0f, r, 90f, 360f + sill, 72), false, Plane.ALONG_X, 1, { WINDOW_LEFT }, { WINDOW_RIGHT }))
        return m
    }

    /** The back wall of the keyway, dark, so that a key of any colour stands out. */
    fun keywayWall(): Mesh = Shapes.face(
        listOf(P2(WINDOW_LEFT, SILL_PLUG), P2(WINDOW_RIGHT, SILL_PLUG), P2(WINDOW_RIGHT, KEYWAY_TOP), P2(WINDOW_LEFT, KEYWAY_TOP)),
        emptyList(), Plane.ALONG_Z, -KEYWAY, 1)

    /** The plug's sawn faces: bores above the keyway and the sill the key lies on. */
    fun plugCut(): Mesh {
        val r = Lock.PLUG_R
        val m = Shapes.wall(boredLine(), false, Plane.ALONG_Y, -1, { KEYWAY_TOP }, { p -> sqrt(r * r - p.b * p.b) })
        fun rect(y0: Float, y1: Float) = listOf(P2(WINDOW_LEFT, y0), P2(WINDOW_RIGHT, y0), P2(WINDOW_RIGHT, y1), P2(WINDOW_LEFT, y1))
        m.add(Shapes.face(rect(-KEYWAY, 0f), emptyList(), Plane.ALONG_Y, KEYWAY_TOP, -1))
        val z1 = sqrt(r * r - SILL_PLUG * SILL_PLUG)
        m.add(Shapes.face(rect(-KEYWAY, z1), emptyList(), Plane.ALONG_Y, SILL_PLUG, 1))
        return m
    }

    /** The tail behind the plug: what the turning plug is for. */
    fun cam(): Mesh {
        val low = 0.082f
        val outline = Shapes.arc(0f, 0f, 0.030f, 20f, 160f, 20) + Shapes.arc(0f, -low, 0.016f, 180f, 360f, 16)
        val m = Shapes.plate(outline, emptyList(), Plane.ALONG_X, PLUG_LEFT - 0.017f, PLUG_LEFT - 0.005f, 0.0018f)
        m.add(Shapes.turned(listOf(P2(0.013f, 0f), P2(0.013f, 0.021f), P2(0.0115f, 0.0225f), P2(0f, 0.0225f)), V3(-1f, 0f, 0f), 6).moved(V3(PLUG_LEFT, 0f, 0f)))
        return m
    }

    /** Lower pin [i], standing on its rounded foot at y = 0. */
    fun keyPin(i: Int): Mesh {
        val l = Lock.PIN_LENGTH[i] - 0.0016f
        val foot = Shapes.arc(0.0050f, 0.0050f, 0.0050f, 270f, 325f, 6)
        return Shapes.turned(listOf(P2(0f, 0f)) + foot + listOf(P2(0.0100f, 0.0068f), P2(0.0100f, l), P2(0f, l)))
    }

    /** The bright ring on the split of a pin; its top is the split. */
    fun split(i: Int): Mesh {
        val l = Lock.PIN_LENGTH[i]
        return Shapes.turned(listOf(P2(0f, l - 0.0016f), P2(0.0103f, l - 0.0016f), P2(0.0103f, l - 0.0002f), P2(0f, l - 0.0002f)))
    }

    fun driver(): Mesh = Lock.DRIVER_LENGTH.let { l ->
        Shapes.turned(listOf(P2(0f, 0f), P2(0.0090f, 0f), P2(0.0100f, 0.0010f), P2(0.0100f, l - 0.0018f), P2(0.0082f, l), P2(0f, l)))
    }

    const val SPRING_LENGTH = 0.060f

    /** One spring, [SPRING_LENGTH] tall; the app squeezes it by scaling. */
    fun spring(): Mesh {
        val turns = 6.5f
        val steps = 156
        return Shapes.wire(List(steps + 1) { i ->
            val t = i / steps.toFloat()
            // the last half turn at either end lies flat, as on a ground spring
            val h = ((t * turns - 0.5f) / (turns - 1f)).coerceIn(0f, 1f)
            val a = t * turns * 2f * PI.toFloat()
            V3(0.0078f * cos(a), 0.0012f + h * (SPRING_LENGTH - 0.0024f), 0.0078f * sin(a))
        }, 0.0012f, 8)
    }

    fun key(b: Bitting): Mesh {
        val half = 0.0048f
        val shoulder = 0.1400f
        val bowX = 0.1900f
        val bow = arrayListOf<P2>()
        // three lobes round the hole, drawn as one outline
        val lobes = 220
        for (i in 0..lobes) {
            val a = (-180f + 28f + (360f - 56f) * i / lobes) * PI.toFloat() / 180f
            val r = 0.0465f + 0.0062f * cos(3f * a)
            bow.add(P2(bowX + r * cos(a), -0.006f + r * 1.02f * sin(a)))
        }
        val outline = listOf(P2(Lock.KEY_TIP + 0.006f, Lock.KEY_BOTTOM), P2(shoulder, Lock.KEY_BOTTOM), P2(shoulder, Lock.KEY_BOTTOM - 0.0050f)) +
            bow + listOf(P2(shoulder, 0.0175f), P2(shoulder, Lock.KEY_TOP)) + b.edge().reversed().drop(1)
        val hole = Shapes.roundedBox(Lock.BOW_HOLE, -0.006f, 0.0140f, 0.0340f, 0.0068f, 8)
        val m = Shapes.plate(outline, listOf(hole), Plane.ALONG_Z, -half, half, 0.0011f)
        // a raised rim on the bow, both sides
        for (s in listOf(-1, 1)) {
            val rim = List(97) { i -> (2f * PI.toFloat() * i / 96).let { a -> V3(0.1800f + 0.0225f * cos(a), -0.006f + 0.0300f * sin(a), s * half) } }
            m.add(Shapes.wire(rim, 0.0013f, 8))
        }
        return m
    }

    /** The groove milled along the blade: a dark line that keeps the blade from looking like a flat bar. */
    fun keyGroove(): Mesh {
        val m = Mesh()
        for (s in listOf(-1, 1)) m.add(Shapes.face(
            Shapes.roundedBox(0.022f, -0.0205f, 0.232f, 0.0026f, 0.0012f, 4), emptyList(), Plane.ALONG_Z, s * 0.00490f, s))
        return m
    }

    /** A thread of light, 1 long and 1 thick, lying along x; the app scales it. */
    fun filament(): Mesh = Shapes.turned(listOf(P2(0f, -0.5f), P2(0.5f, -0.5f), P2(0.5f, 0.5f), P2(0f, 0.5f)), V3(1f, 0f, 0f), 12)

    const val WINDOW_WIDTH = WINDOW_RIGHT - WINDOW_LEFT
    const val WINDOW_MIDDLE = (WINDOW_RIGHT + WINDOW_LEFT) / 2

    // The stand: a plate with a foot for the lock and a rail for the keys.
    const val PLATE_TOP = -0.150f
    const val RAIL_Y = 0.205f
    val HOOK_X = floatArrayOf(0.284f, 0.386f)
    const val HOOK_Z = -0.062f

    fun plate(): Mesh {
        val outline = Shapes.roundedBox(0.118f, 0f, 0.66f, 0.30f, 0.148f, 28)
        return lying(Shapes.plate(outline, emptyList(), Plane.ALONG_Z, 0f, 0.030f, 0.0045f)).moved(V3(0f, PLATE_TOP - 0.030f, 0f))
    }

    fun plateTrim(): Mesh {
        val outline = Shapes.roundedBox(0.118f, 0f, 0.664f, 0.304f, 0.150f, 28)
        return lying(Shapes.plate(outline, emptyList(), Plane.ALONG_Z, 0f, 0.0042f, 0.0010f)).moved(V3(0f, PLATE_TOP - 0.0190f, 0f))
    }

    /** From drawn upright (z out) to lying (y up). */
    private fun lying(m: Mesh): Mesh = Mesh().also { o ->
        m.positions.forEach { o.positions.add(V3(it.x, it.z, -it.y)) }
        m.normals.forEach { o.normals.add(V3(it.x, it.z, -it.y)) }
        o.texture.addAll(m.texture)
        o.indices.addAll(m.indices)
    }

    fun foot(): Mesh {
        val h = -PLATE_TOP
        val m = Shapes.turned(listOf(P2(0.060f, 0f), P2(0.060f, 0.004f), P2(0.057f, 0.007f)) +
            List(13) { i -> (i / 12f).let { t -> P2(0.0200f + 0.0330f * (1 - t) * (1 - t), 0.008f + 0.040f * t) } } +
            listOf(P2(0.0200f, h - 0.074f), P2(0.032f, h - 0.066f), P2(0.032f, h - 0.050f)), steps = 56)
        return m.moved(V3(0f, PLATE_TOP, 0f))
    }

    /** What carries the plate: a slim turned column down to the floor, [drop] metres below the plate. */
    fun column(drop: Float): Mesh = Shapes.turned(
        listOf(P2(0.150f, -drop), P2(0.150f, -drop + 0.012f), P2(0.143f, -drop + 0.018f), P2(0.060f, -drop + 0.030f)) +
            List(9) { i -> (i / 8f).let { t -> P2(0.030f + 0.024f * (1 - t) * (1 - t), -drop + 0.032f + 0.09f * t) } } +
            listOf(P2(0.030f, -0.110f)) + List(9) { i -> (i / 8f).let { t -> P2(0.030f + 0.070f * t * t, -0.105f + 0.085f * t) } } +
            listOf(P2(0.112f, -0.012f), P2(0.112f, 0f)), steps = 56,
    ).moved(V3(0.118f, PLATE_TOP - 0.030f, 0f))

    fun rail(): Mesh {
        val m = Mesh()
        val left = 0.230f
        val right = 0.440f
        val back = -0.112f
        val bend = 0.030f
        val path = arrayListOf(V3(left, PLATE_TOP, back), V3(left, RAIL_Y - bend, back))
        for (i in 1..10) (i / 10f * PI.toFloat() / 2).let { path.add(V3(left + bend * (1 - cos(it)), RAIL_Y - bend + bend * sin(it), back)) }
        for (i in 0..9) (i / 10f * PI.toFloat() / 2).let { path.add(V3(right - bend + bend * sin(it), RAIL_Y - bend + bend * cos(it), back)) }
        path.add(V3(right, RAIL_Y - bend, back))
        path.add(V3(right, PLATE_TOP, back))
        m.add(Shapes.wire(path, 0.0062f, 16))
        for (x in listOf(left, right)) m.add(Shapes.turned(listOf(P2(0.020f, 0f), P2(0.020f, 0.003f), P2(0.0165f, 0.0065f), P2(0.006f, 0.008f)), steps = 32).moved(V3(x, PLATE_TOP, back)))
        for (x in HOOK_X) {
            val hook = arrayListOf(V3(x, RAIL_Y, back), V3(x, RAIL_Y, HOOK_Z - 0.010f))
            for (i in 1..8) (i / 8f * PI.toFloat() / 2).let { hook.add(V3(x, RAIL_Y + 0.012f * (1 - cos(it)), HOOK_Z - 0.010f + 0.022f * sin(it))) }
            m.add(Shapes.wire(hook, 0.0036f, 12))
            m.add(Shapes.turned(listOf(P2(0f, -0.0062f), P2(0.0048f, -0.0040f), P2(0.0062f, 0f), P2(0.0048f, 0.0040f), P2(0f, 0.0062f)), steps = 20).moved(hook.last()))
        }
        return m
    }
}
