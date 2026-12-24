package dev.conceptlab.core.engine

import dev.conceptlab.core.shape.Belt
import dev.conceptlab.core.shape.Finish
import dev.conceptlab.core.shape.Furniture
import dev.conceptlab.core.shape.Gears
import dev.conceptlab.core.shape.Mesh
import dev.conceptlab.core.shape.Moving
import dev.conceptlab.core.shape.P2
import dev.conceptlab.core.shape.Piece
import dev.conceptlab.core.shape.Plane
import dev.conceptlab.core.shape.Pose
import dev.conceptlab.core.shape.Q
import dev.conceptlab.core.shape.Shapes
import dev.conceptlab.core.shape.V3
import dev.conceptlab.core.shape.grouped
import dev.conceptlab.core.shape.Wheel
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/** The engine's solid parts. Metres from the crank's axis; the cut goes through z = 0. */
object EngineShapes {
    /** Crank axis above the underside of the plate. */
    const val PLATE = 0.030f
    const val AXIS_Y = PLATE + 0.165f
    const val AXIS_Z = 0.022f
    const val WHEEL_R = 0.146f
    private const val FLOOR = PLATE - AXIS_Y
    private const val BELT_Z = -0.085f
    private const val CRANK_WHEEL = 0.0165f

    val COLOURS = intArrayOf(0x2F8FE8, 0x7A4DE0, 0xFF7A1A, 0x8D8781)
    val DIAL = Pose(V3(0f, FLOOR + 0.041f, 0.088f), Q.x(-52f))

    private val back = 180f to 360f // the half away from the player

    private fun round(profile: List<P2>, z: Float, steps: Int = 36) = Shapes.turned(profile, V3(0f, 0f, 1f), steps).moved(V3(0f, 0f, z))
    private fun rod(r: Float, z0: Float, z1: Float, steps: Int = 28) =
        round(listOf(P2(0f, 0f), P2(r - 0.0008f, 0f), P2(r, 0.0008f), P2(r, z1 - z0 - 0.0008f), P2(r - 0.0008f, z1 - z0), P2(0f, z1 - z0)), z0, steps)

    private fun plateZ(line: List<P2>, z0: Float, z1: Float, bevel: Float = 0.001f, holes: List<List<P2>> = emptyList()) = Shapes.plate(line, holes, Plane.ALONG_Z, z0, z1, bevel)

    /** A cast block with its sawn face towards the player. */
    private fun MutableList<Moving>.block(name: String, line: List<P2>, z0: Float, skin: Finish, cut: Finish) {
        add(Moving(Piece(name, plateZ(line, z0, 0f, 0.0008f), skin)))
        add(Moving(Piece("${name}_cut", Shapes.face(Shapes.inset(Shapes.ccw(line), 0.0008f), emptyList(), Plane.ALONG_Z, 0.0003f, 1), cut)))
    }

    private fun MutableList<Moving>.half(name: String, line: List<P2>, skin: Finish, cut: Finish, at: Pose = Pose(), pose: ((Float) -> Pose)? = null) {
        val (a, b) = Shapes.turnedPart(line, back.first, back.second, 36)
        add(Moving(Piece(name, a.placed(at), skin), pose))
        add(Moving(Piece("${name}_cut", b.placed(at), cut), pose))
    }

    private fun mirrored(line: List<P2>, side: Int) = if (side < 0) line else line.map { P2(-it.a, it.b) }

    fun parts(): List<Moving> = ArrayList<Moving>().apply {
        base()
        crankcase()
        cylinder()
        head()
        for (side in listOf(-1, 1)) valveTrain(side)
        timing()
        crank()
        piston()
        plug()
    }

    private fun MutableList<Moving>.base() {
        val plate = Furniture.slab(0.46f, 0.30f, 0.148f, 0.030f, 0.0045f).moved(V3(0f, FLOOR, -AXIS_Z))
        val trim = Furniture.slab(0.464f, 0.304f, 0.150f, 0.0042f, 0.0010f).moved(V3(0f, FLOOR - 0.0148f, -AXIS_Z))
        add(Moving(Piece("plate", plate, Finish.WOOD)))
        add(Moving(Piece("plate_trim", trim, Finish.BRASS)))
        val m = Mesh()
        val h = -0.092f - FLOOR
        for (x in listOf(-0.082f, 0.082f)) for (z in listOf(-0.012f, -0.056f)) m.add(Shapes.turned(
            listOf(P2(0.0165f, 0f), P2(0.0165f, 0.004f), P2(0.0105f, 0.010f), P2(0.0075f, 0.020f), P2(0.0075f, h - 0.016f), P2(0.0110f, h - 0.006f), P2(0.0110f, h)), steps = 28).moved(V3(x, FLOOR, z)))
        add(Moving(Piece("pillars", m, Finish.BRASS)))
        // the dial
        val face = Mesh().add(plateZ(Shapes.circle(0f, 0f, 0.0530f, 56), -0.007f, 0f, 0.0012f)).placed(DIAL)
        add(Moving(Piece("dial", face, Finish.IRON)))
        add(Moving(Piece("dial_rim", plateZ(Shapes.circle(0f, 0f, 0.0560f, 64), -0.0055f, 0.0050f, 0.0014f, listOf(Shapes.circle(0f, 0f, 0.0508f, 64))).placed(DIAL), Finish.BRASS)))
        add(Moving(Piece("dial_foot", Shapes.box(V3(0f, FLOOR + 0.012f, 0.070f), 0.030f, 0.024f, 0.030f, 0.002f), Finish.BRASS)))
        val needle = listOf(P2(-0.0032f, -0.010f), P2(0.0032f, -0.010f), P2(0.0018f, 0.040f), P2(0f, 0.045f), P2(-0.0018f, 0.040f))
        val hand = plateZ(needle, 0.0062f, 0.0082f, 0.0006f).add(round(listOf(P2(0.0068f, 0f), P2(0.0068f, 0.0095f), P2(0.0050f, 0.0110f), P2(0f, 0.0110f)), 0f, 28))
        add(Moving(Piece("needle", hand, Finish.STEEL)) { a -> Pose(turn = Q.z(-a / 2f)).within(DIAL) })
    }

    /** One coloured quarter of the dial, clockwise from the top. */
    fun quarter(s: Stroke): Mesh {
        val from = 90f - 90f * s.ordinal - 2.5f
        val line = Shapes.arc(0f, 0f, 0.0120f, from - 85f + 8f, from - 8f, 10) + Shapes.arc(0f, 0f, 0.0492f, from - 85f, from, 24).reversed()
        return plateZ(line, -0.0005f, 0.0038f, 0.0010f).placed(DIAL)
    }

    private fun MutableList<Moving>.crankcase() {
        val r = 0.067f
        val neck = 0.0545f
        val join = atan2(sqrt(r * r - neck * neck), neck) * 180f / PI.toFloat()
        val inner = listOf(P2(neck, 0.100f)) + Shapes.arc(0f, 0f, r, join, -180f - join, 64) + listOf(P2(-neck, 0.100f))
        val outer = listOf(P2(-0.079f, 0.100f), P2(-0.079f, 0.092f), P2(-0.0700f, 0.084f), P2(-0.0700f, 0.050f)) + Shapes.arc(0f, 0f, 0.084f, 150f, 200f, 14) +
            listOf(P2(-0.080f, -0.074f), P2(-0.096f, -0.080f), P2(-0.096f, -0.092f), P2(0.096f, -0.092f), P2(0.096f, -0.080f), P2(0.080f, -0.074f)) +
            Shapes.arc(0f, 0f, 0.084f, -20f, 30f, 14) + listOf(P2(0.0700f, 0.050f), P2(0.0700f, 0.084f), P2(0.079f, 0.092f), P2(0.079f, 0.100f))
        block("case", inner + outer, -0.064f, Finish.BRONZE, Finish.BRONZE_CUT)
        val whole = listOf(P2(-neck, 0.100f)) + outer + listOf(P2(neck, 0.100f))
        add(Moving(Piece("case_back", plateZ(whole, -0.071f, -0.063f, 0.001f, listOf(Shapes.circle(0f, 0f, 0.0160f, 32))), Finish.IRON)))
        add(Moving(Piece("bearing", plateZ(Shapes.circle(0f, 0f, 0.0225f, 40), -0.074f, -0.060f, 0.0015f, listOf(Shapes.circle(0f, 0f, 0.0146f, 32))), Finish.BRASS)))
    }

    private fun MutableList<Moving>.cylinder() {
        half("liner", listOf(P2(0.0503f, 0.074f), P2(0.0545f, 0.074f), P2(0.0545f, Engine.DECK), P2(0.0503f, Engine.DECK)), Finish.STEEL, Finish.STEEL)
        val line = arrayListOf(P2(0.0546f, 0.1002f), P2(0.0790f, 0.1002f), P2(0.0790f, 0.1070f), P2(0.0630f, 0.1090f))
        for (i in 0 until 7) {
            val y = 0.1150f + i * 0.0138f
            line.addAll(listOf(P2(0.0620f, y - 0.0020f), P2(0.0765f, y - 0.0008f), P2(0.0780f, y + 0.0010f), P2(0.0765f, y + 0.0028f), P2(0.0620f, y + 0.0040f)))
        }
        line.addAll(listOf(P2(0.0630f, 0.2110f), P2(0.0780f, 0.2125f), P2(0.0780f, Engine.DECK - 0.0002f), P2(0.0546f, Engine.DECK - 0.0002f)))
        half("barrel", line, Finish.ALUMINIUM, Finish.ALUMINIUM_CUT)
    }

    private fun MutableList<Moving>.head() {
        val s = Engine.seat(-1)
        val d = Engine.axis(-1)
        val across = V3(d.y, -d.x, 0f) // along the valve's face, towards the middle
        fun at(out: Float, side: Float) = (s + d * out + across * side).let { P2(it.x, it.y) }
        val r = Engine.VALVE_R
        val apex = P2(0f, Engine.roof(0f))
        // under each port
        val low = listOf(P2(-Engine.BORE, Engine.DECK + 0.0002f), at(0f, -r), at(0.0045f, -r), P2(-0.0500f, 0.2340f), P2(-0.0600f, 0.2362f), P2(-0.0780f, 0.2365f), P2(-0.0780f, Engine.DECK + 0.0002f))
        // above the ports, one piece from side to side
        val leftPort = listOf(P2(-0.0780f, 0.2575f), P2(-0.0480f, 0.2570f), P2(-0.0300f, 0.2555f), P2(-0.0170f, 0.2505f), at(0.0120f, r), at(0f, r))
        val leftTop = listOf(P2(-0.0100f, 0.2800f), P2(-0.0180f, 0.2800f), at(0.0445f, 0.0145f), at(0.0445f, -0.0145f), P2(-0.0640f, 0.2660f), P2(-0.0780f, 0.2660f))
        val top = leftPort + apex + mirrored(leftPort, 1).reversed() + mirrored(leftTop, 1).reversed() + leftTop
        val skin = Finish.ALUMINIUM
        val cut = Finish.ALUMINIUM_CUT
        block("head_low_in", low, -0.058f, skin, cut)
        block("head_low_out", mirrored(low, 1), -0.058f, skin, cut)
        block("head_top", top, -0.058f, skin, cut)
        val whole = listOf(P2(-0.078f, Engine.DECK), P2(0.078f, Engine.DECK), P2(0.078f, 0.266f), P2(-0.078f, 0.266f))
        add(Moving(Piece("head_back", plateZ(whole, -0.0625f, -0.0575f), Finish.ALUMINIUM)))
        add(Moving(Piece("head_dark", Shapes.face(whole, emptyList(), Plane.ALONG_Z, -0.0572f, 1), Finish.SHADOW)))
        // the way in: a trumpet; the way out: a pipe
        half("trumpet", listOf(P2(0.0106f, 0f), P2(0.0145f, 0f), P2(0.0145f, 0.030f), P2(0.0170f, 0.044f), P2(0.0225f, 0.054f), P2(0.0212f, 0.0555f), P2(0.0140f, 0.046f), P2(0.0106f, 0.032f)),
            Finish.BRASS, Finish.BRASS_CUT, Pose(V3(-0.0780f, 0.2470f, 0f), Q.z(90f)))
        half("outlet", listOf(P2(0.0106f, 0f), P2(0.0190f, 0f), P2(0.0190f, 0.0040f), P2(0.0145f, 0.0050f), P2(0.0145f, 0.030f), P2(0.0106f, 0.030f)),
            Finish.COPPER, Finish.COPPER, Pose(V3(0.0780f, 0.2470f, 0f), Q.z(-90f)))
        val path = arrayListOf(V3(0.1070f, 0.2470f, 0f), V3(0.1120f, 0.2470f, 0f))
        for (i in 1..14) (i / 14f * PI.toFloat() / 2).let { path.add(V3(0.1120f + 0.034f * sin(it), 0.2470f - 0.034f * (1 - cos(it)), -0.012f * i / 14f)) }
        path.add(V3(0.1460f, 0.150f, -0.014f))
        add(Moving(Piece("exhaust_pipe", Shapes.wire(path, 0.0146f, 24).add(Shapes.turned(listOf(P2(0.0110f, -0.001f), P2(0.0165f, -0.001f), P2(0.0165f, 0.005f), P2(0.0146f, 0.006f)), steps = 28).moved(path.last())), Finish.COPPER)))
        // what carries the cams
        for (side in listOf(-1, 1)) {
            val c = Engine.camCentre(side)
            val line = Shapes.arc(c.x, c.y, 0.0135f, -30f, 210f, 28) + listOf(P2(c.x - 0.012f + side * -0.020f, 0.2640f), P2(c.x + 0.012f + side * -0.020f, 0.2640f))
            add(Moving(Piece("carrier_$side", plateZ(line, -0.052f, -0.038f, 0.0015f, listOf(Shapes.circle(c.x, c.y, 0.0068f, 24))), Finish.ALUMINIUM)))
        }
    }

    private fun MutableList<Moving>.valveTrain(side: Int) {
        val r = Engine.VALVE_R
        val stem = Engine.STEM
        val valve = Shapes.turned(listOf(P2(0f, 0f), P2(r - 0.0010f, 0f), P2(r, 0.0012f), P2(r - 0.0025f, 0.0036f)) +
            List(8) { i -> (i / 7f).let { t -> P2(0.0036f + 0.0100f * (1 - t) * (1 - t) * (1 - t), 0.0044f + 0.012f * t) } } + listOf(P2(0.0036f, stem - 0.010f)), steps = 36)
        val collar = Shapes.turned(listOf(P2(0.0040f, stem - 0.0170f), P2(0.0120f, stem - 0.0140f), P2(0.0120f, stem - 0.0105f), P2(0.0040f, stem - 0.0090f)), steps = 32)
        val cap = Shapes.turned(listOf(P2(0f, stem - 0.0115f), P2(Engine.DOME, stem - 0.0115f), P2(Engine.DOME, stem)) + Shapes.arc(0f, stem, Engine.DOME, 0f, 90f, 10).drop(1), steps = 32)
        val pose = { a: Float -> Engine.valvePose(side, a) }
        val name = if (side < 0) "in" else "out"
        add(Moving(Piece("valve_$name", valve, if (side < 0) Finish.STEEL else Finish.COPPER), pose))
        add(Moving(Piece("collar_$name", collar, Finish.STEEL), pose))
        add(Moving(Piece("cap_$name", cap, Finish.ENAMEL, COLOURS[if (side < 0) 0 else 3]), pose))
        val low = 0.0446f
        val length = stem - 0.0172f - low
        val turns = 5.5f
        val spring = Shapes.wire(List(133) { i ->
            val t = i / 132f
            val h = ((t * turns - 0.5f) / (turns - 1f)).coerceIn(0f, 1f)
            (t * turns * 2f * PI.toFloat()).let { V3(0.0088f * cos(it), 0.0012f + h * (length - 0.0024f), 0.0088f * sin(it)) }
        }, 0.0012f, 7)
        val foot = Engine.seat(side) + Engine.axis(side) * low
        add(Moving(Piece("spring_$name", spring, Finish.WIRE)) { a ->
            val l = if (side < 0) Engine.intakeLift(a) else Engine.exhaustLift(a)
            Pose(foot, Q.z(-side * Engine.VALVE_TILT), V3(1f, (length - l) / length, 1f))
        })
        val cam = plateZ(Shapes.inset(Shapes.ccw(Engine.camPitch(side)), Engine.DOME), -0.0065f, 0.0065f, 0.0010f)
        val shaft = rod(0.0064f, BELT_Z - 0.006f, 0.0110f, 20)
        val turning = { a: Float -> Engine.camPose(side, a) }
        add(Moving(Piece("cam_$name", cam, Finish.GOLD), turning))
        add(Moving(Piece("camshaft_$name", shaft, Finish.STEEL), turning))
        val wheel = plateZ(Shapes.circle(0f, 0f, 2 * CRANK_WHEEL - 0.0016f, 48), BELT_Z - 0.0045f, BELT_Z + 0.0045f, 0.0010f, Gears.holes(5, 0.0195f, 0.0066f))
        add(Moving(Piece("camwheel_$name", wheel, Finish.BRASS), turning))
    }

    val belt = Engine.camCentre(1).let { c -> Belt(listOf(Wheel(0f, 0f, CRANK_WHEEL), Wheel(c.x, c.y, 2 * CRANK_WHEEL), Wheel(-c.x, c.y, 2 * CRANK_WHEEL))) }
    const val MARKS = 9

    private fun MutableList<Moving>.timing() {
        add(Moving(Piece("belt", belt.band(BELT_Z, 0.0070f, 0.0030f), Finish.RUBBER)))
        val mark = Shapes.box(V3(0f, 0f, 0f), 0.0060f, 0.0036f, 0.0076f, 0.0006f)
        for (i in 0 until MARKS) add(Moving(Piece("mark_$i", mark, Finish.BRASS)) { a ->
            val (p, way) = belt.at(belt.length * i / MARKS - CRANK_WHEEL * a * PI.toFloat() / 180f)
            Pose(V3(p.a, p.b, BELT_Z), Q.z(way * 180f / PI.toFloat()))
        })
    }

    private fun MutableList<Moving>.crank() {
        val r = Engine.CRANK
        val web = Shapes.arc(0f, r, 0.0170f, 0f, 180f, 18) + Shapes.arc(0f, 0f, 0.0600f, 203f, 337f, 32)
        val pose = Engine::crankPose
        add(Moving(Piece("web", plateZ(web, -0.034f, -0.0165f, 0.0020f), Finish.STEEL), pose))
        val shaft = rod(0.0140f, -0.156f, -0.030f, 32).add(rod(CRANK_WHEEL - 0.0016f, BELT_Z - 0.0045f, BELT_Z + 0.0045f, 32))
        add(Moving(Piece("shaft", shaft, Finish.STEEL), pose))
        add(Moving(Piece("crankpin", rod(0.0105f, -0.018f, 0.0110f).add(rod(0.0060f, 0.0105f, 0.0135f, 6)).moved(V3(0f, r, 0f)), Finish.BRASS), pose))
        val wheel = plateZ(Shapes.circle(0f, 0f, WHEEL_R - 0.016f, 96), -0.144f, -0.132f, 0.0012f, Gears.holes(6, 0.080f, 0.029f))
        wheel.add(rod(0.030f, -0.150f, -0.124f, 40))
        add(Moving(Piece("flywheel", wheel, Finish.IRON), pose))
        val rim = plateZ(Shapes.circle(0f, 0f, WHEEL_R, 128), -0.153f, -0.123f, 0.0022f, listOf(Shapes.circle(0f, 0f, WHEEL_R - 0.018f, 96)))
        add(Moving(Piece("rim", rim, Finish.BRASS), pose))
        // a white mark on the rim shows that the wheel turns
        val knob = round(listOf(P2(0.0045f, 0f), P2(0.0045f, 0.006f), P2(0.0078f, 0.010f), P2(0.0088f, 0.018f), P2(0.0070f, 0.027f), P2(0f, 0.029f)), 0f, 24)
        val knobs = Mesh()
        for (i in 0..2) (i * 2f * PI.toFloat() / 3f).let { knobs.add(knob.moved(V3((WHEEL_R - 0.009f) * sin(it), (WHEEL_R - 0.009f) * cos(it), -0.1235f))) }
        add(Moving(Piece("knobs", knobs, Finish.ENAMEL, 0xB3261E), pose))
    }

    private fun MutableList<Moving>.piston() {
        val pose = Engine::pistonPose
        val r = Engine.BORE - 0.0006f
        val c = Engine.CROWN
        half("piston", listOf(P2(0f, c), P2(0f, c - 0.0110f), P2(0.0360f, c - 0.0120f), P2(0.0410f, c - 0.0180f), P2(0.0420f, -0.0270f), P2(r, -0.0270f), P2(r, c - 0.0010f), P2(r - 0.0010f, c)),
            Finish.NICKEL, Finish.STEEL, pose = pose)
        val (rings, _) = Shapes.turnedPart(listOf(P2(r - 0.001f, 0f), P2(r + 0.0005f, 0f), P2(r + 0.0005f, 0.0022f), P2(r - 0.001f, 0.0022f)), 180f, 360f)
        val ends = Mesh()
        for (y in listOf(0.0060f, 0.0120f, 0.0180f)) {
            ends.add(rings.moved(V3(0f, c - y, 0f)))
            for (x in listOf(-1, 1)) ends.add(Shapes.box(V3(x * (r - 0.0022f), c - y + 0.0011f, 0.0003f), 0.0050f, 0.0022f, 0.0012f, 0.0002f))
        }
        add(Moving(Piece("rings", ends, Finish.IRON), pose))
        add(Moving(Piece("wristpin", rod(0.0078f, -0.043f, 0.0105f), Finish.BRASS), pose))
        // the rod, upright from its big end
        val l = Engine.ROD
        val ends2 = plateZ(Shapes.circle(0f, 0f, 0.0198f, 40), -0.0095f, 0.0085f, 0.0016f, listOf(Shapes.circle(0f, 0f, 0.0106f, 28)))
        ends2.add(plateZ(Shapes.circle(0f, l, 0.0138f, 36), -0.0095f, 0.0085f, 0.0014f, listOf(Shapes.circle(0f, l, 0.0079f, 24))))
        ends2.add(plateZ(listOf(P2(-0.0125f, 0.0145f), P2(0.0125f, 0.0145f), P2(0.0078f, l - 0.0105f), P2(-0.0078f, l - 0.0105f)), -0.0060f, 0.0050f, 0.0012f))
        val swinging = Engine::rodPose
        add(Moving(Piece("rod", ends2, Finish.STEEL), swinging))
        add(Moving(Piece("rod_web", Shapes.face(listOf(P2(-0.0070f, 0.0240f), P2(0.0070f, 0.0240f), P2(0.0038f, l - 0.0185f), P2(-0.0038f, l - 0.0185f)), emptyList(), Plane.ALONG_Z, 0.0053f, 1), Finish.IRON), swinging))
    }

    private fun MutableList<Moving>.plug() {
        val y = Engine.roof(0f)
        val steel = Shapes.turned(listOf(P2(0f, y - 0.0012f), P2(0.0062f, y - 0.0012f), P2(0.0062f, 0.2800f), P2(0.0098f, 0.2805f)), steps = 28)
        steel.add(Shapes.turned(listOf(P2(0f, 0.2800f), P2(0.0112f, 0.2800f), P2(0.0112f, 0.2895f), P2(0.0095f, 0.2910f), P2(0f, 0.2910f)), steps = 6))
        add(Moving(Piece("plug_steel", steel, Finish.NICKEL)))
        add(Moving(Piece("plug_body", Shapes.turned(listOf(P2(0.0078f, 0.2905f), P2(0.0078f, 0.2960f), P2(0.0062f, 0.2990f), P2(0.0070f, 0.3030f), P2(0.0060f, 0.3060f), P2(0.0066f, 0.3100f),
            P2(0.0056f, 0.3130f), P2(0.0056f, 0.3240f), P2(0f, 0.3245f)), steps = 28), Finish.PORCELAIN)))
        val tip = Shapes.turned(listOf(P2(0f, 0.3240f), P2(0.0034f, 0.3240f), P2(0.0040f, 0.3290f), P2(0.0026f, 0.3330f), P2(0f, 0.3335f)), steps = 20)
        tip.add(Shapes.turned(listOf(P2(0f, y - 0.0042f), P2(0.0012f, y - 0.0040f), P2(0.0012f, y)), steps = 12))
        add(Moving(Piece("plug_tip", tip, Finish.BRASS)))
        // the lead
        val from = V3(0f, 0.3310f, 0f)
        val lead = List(25) { i -> (i / 24f).let { t -> V3(0.004f * sin(t * 3f), from.y + 0.030f * sin(t * PI.toFloat() * 0.8f) - 0.075f * t * t, -0.110f * t) } }
        add(Moving(Piece("lead", Shapes.wire(lead, 0.0026f, 10), Finish.RUBBER)))
    }

    /** The gas, 1 m high before the app scales it to the space above the crown. */
    fun column(): Mesh = Shapes.turnedPart(listOf(P2(0f, 0f), P2(Engine.BORE - 0.0004f, 0f), P2(Engine.BORE - 0.0004f, 1f), P2(0f, 1f)), 180f, 360f, 28).let { (a, b) -> a.add(b) }
    fun gable(): Mesh = plateZ(listOf(P2(-Engine.BORE + 0.001f, Engine.DECK), P2(Engine.BORE - 0.001f, Engine.DECK), P2(0f, Engine.roof(0f) - 0.0004f)), -0.030f, -0.0002f, 0f)
    fun molecule(): Mesh = Shapes.turned(Shapes.arc(0f, 0f, Engine.MOLECULE_R, -90f, 90f, 8), steps = 12)

    /** Everything drawn once. Takes a while: make it away from the main thread. */
    class Kit { val parts = parts().grouped(); val quarters = Stroke.entries.map(::quarter); val column = column(); val gable = gable(); val molecule = molecule() }
}
