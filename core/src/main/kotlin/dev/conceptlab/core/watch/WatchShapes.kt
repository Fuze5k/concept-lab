package dev.conceptlab.core.watch

import dev.conceptlab.core.shape.Finish
import dev.conceptlab.core.shape.Furniture
import dev.conceptlab.core.shape.Gears
import dev.conceptlab.core.shape.Mesh
import dev.conceptlab.core.shape.P2
import dev.conceptlab.core.shape.Piece
import dev.conceptlab.core.shape.Plane
import dev.conceptlab.core.shape.Pose
import dev.conceptlab.core.shape.Q
import dev.conceptlab.core.shape.Shapes
import dev.conceptlab.core.shape.V3
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.pow
import kotlin.math.sin

/** What moves together. */
enum class Arbor { STILL, KEY, BARREL, SECOND, THIRD, ESCAPE, FORK, BALANCE }

/** The movement, drawn as large as a book. Everything lies in planes that face the player, one behind the other. */
object WatchShapes {
    const val SLAB = 0.024f
    const val RUBY = 0xC4102E
    private const val PLATE = -0.034f
    private const val Z_SECOND = -0.024f
    private const val Z_THIRD = -0.014f
    private const val Z_BARREL = -0.012f
    private const val Z_ESCAPE = -0.002f
    private const val Z_BALANCE = 0.012f
    private const val Z_COCK = 0.031f

    private fun disc(r: Float, z0: Float, z1: Float, bevel: Float = 0.0006f, hole: Float = 0f, steps: Int = 48) =
        Shapes.plate(Shapes.circle(0f, 0f, r, steps), if (hole > 0f) listOf(Shapes.circle(0f, 0f, hole, steps)) else emptyList(), Plane.ALONG_Z, z0, z1, bevel)

    private fun flat(line: List<P2>, z0: Float, z1: Float, bevel: Float = 0.0006f, holes: List<List<P2>> = emptyList()) = Shapes.plate(line, holes, Plane.ALONG_Z, z0, z1, bevel)

    /** Windows between [n] spokes. */
    private fun windows(n: Int, from: Float, to: Float, spoke: Float, at: Float = 0f): List<List<P2>> = List(n) { i ->
        val a = at + 360f / n * i
        val half = 180f / n
        fun side(r: Float) = half - spoke / 2 / r * 180f / PI.toFloat()
        Shapes.arc(0f, 0f, to, a - side(to), a + side(to), if (n == 3) 30 else 14) + Shapes.arc(0f, 0f, from, a + side(from), a - side(from), 5)
    }

    private fun gear(teeth: Int, r: Float, z: Float, thick: Float, hub: Float, spokes: Int = 5): Mesh =
        flat(Gears.outline(teeth, r), z - thick / 2, z + thick / 2, 0.0004f, windows(spokes, hub, r - 2.3f * r / teeth - 0.0045f, 0.0052f))

    private fun pinion(teeth: Int, r: Float, z: Float, thick: Float) = flat(Gears.outline(teeth, r), z - thick / 2, z + thick / 2, 0.0004f)

    /** A red stone in a gold ring, the bearing of an axle. */
    private fun jewel(z: Float, r: Float = 0.0042f) = Shapes.turned(listOf(P2(0f, 0f), P2(r, 0f)) + Shapes.arc(0f, -r * 0.6f, r * 1.166f, 31f, 90f, 7), V3(0f, 0f, 1f), 24).moved(V3(0f, 0f, z))
    private fun setting(z: Float, r: Float = 0.0042f) = disc(r + 0.0021f, z - 0.0012f, z + 0.0012f, 0.0005f, r - 0.0003f, 28)

    /** A gear stands in its partner's gaps: how far it is turned while its partner is not. */
    private fun rest(a: P2, za: Int, b: P2, zb: Int): Float {
        val at = atan2(b.b - a.b, b.a - a.a) * 180f / PI.toFloat()
        val f = (at * za / 360f).let { it - floor(it) }
        return at + 180f - (0.5f - f) * 360f / zb
    }

    private val PLACES = mapOf(Arbor.KEY to Watch.BARREL, Arbor.BARREL to Watch.BARREL, Arbor.SECOND to Watch.SECOND, Arbor.THIRD to Watch.THIRD, Arbor.ESCAPE to Watch.ESCAPE, Arbor.FORK to Watch.FORK, Arbor.BALANCE to Watch.BALANCE)
    const val TILT = Watch.LEAN - 90f

    fun place(a: Arbor, m: WatchMachine): Pose {
        val c = PLACES[a] ?: return Pose()
        val turn = when (a) {
            Arbor.KEY -> -360f * m.wound
            Arbor.FORK -> TILT + m.fork
            Arbor.BALANCE -> TILT + m.balance
            Arbor.ESCAPE -> m.wheel
            else -> m.wheel * Watch.RATES[a.ordinal - Arbor.BARREL.ordinal]
        }
        return Pose(V3(c.a, c.b, 0f), Q.z(turn))
    }

    fun parts(): Map<Arbor, List<Piece>> {
        val all = Arbor.entries.associateWith { ArrayList<Piece>() }
        fun add(a: Arbor, name: String, m: Mesh, f: Finish, rgb: Int = f.rgb) { all.getValue(a).add(Piece(name, m, f, rgb)) }
        fun put(m: Mesh, c: P2) = m.moved(V3(c.a, c.b, 0f))

        // the stand
        add(Arbor.STILL, "slab", Furniture.slab(0.37f, 0.17f, 0.075f, SLAB, 0.0035f), Finish.WOOD)
        add(Arbor.STILL, "slab_trim", Furniture.slab(0.3735f, 0.1735f, 0.0768f, 0.0045f, 0.001f).moved(V3(0f, -0.0125f, 0f)), Finish.BRASS)
        add(Arbor.STILL, "columns", Mesh().add(column(-0.108f, 0.068f)).add(column(0.062f, 0.112f)), Finish.BRASS)
        add(Arbor.STILL, "plate", flat(round(PLATE_LINE), PLATE - 0.006f, PLATE, 0.0014f), Finish.NICKEL, 0x8F969E)
        val c = Watch.BALANCE
        val foot = P2(c.a + 0.0545f, c.b + 0.0465f)
        add(Arbor.STILL, "cock", taper(c, 0.0092f, foot, 0.0145f, Z_COCK - 0.0025f, Z_COCK + 0.0025f), Finish.NICKEL, 0xA9B0B8)
        add(Arbor.STILL, "cock_foot", put(disc(0.0115f, PLATE, Z_COCK - 0.0025f, 0.0006f), foot), Finish.NICKEL, 0xA9B0B8)
        add(Arbor.STILL, "screws", Mesh().add(put(screw(Z_COCK + 0.0025f), foot)), Finish.BLUED)
        add(Arbor.STILL, "cock_jewel", put(jewel(Z_COCK + 0.0025f, 0.0050f), c), Finish.ENAMEL, RUBY)
        add(Arbor.STILL, "cock_setting", put(setting(Z_COCK + 0.0030f, 0.0050f), c), Finish.GOLD)

        // seconds: a ring on the plate and a blue hand
        add(Arbor.STILL, "ring", put(disc(0.0545f, PLATE, PLATE + 0.0030f, 0.0007f, 0.0440f, 96), Watch.THIRD), Finish.PORCELAIN)
        add(Arbor.STILL, "ticks", Mesh().also { m -> for (i in 0 until 60) (i % 5 == 0).let { big ->
            m.add(Shapes.box(V3(0f, 0.0495f, PLATE + 0.0031f), if (big) 0.0013f else 0.0006f, if (big) 0.0072f else 0.0034f, 0.0004f, 0f).placed(Pose(V3(Watch.THIRD.a, Watch.THIRD.b, 0f), Q.z(-6f * i)))) } }, Finish.SHADOW)
        add(Arbor.THIRD, "hand", flat(listOf(P2(-0.0022f, -0.013f), P2(0.0022f, -0.013f), P2(0.0014f, 0f), P2(0.0005f, 0.0485f), P2(-0.0005f, 0.0485f), P2(-0.0014f, 0f)), 0.0036f, 0.0046f, 0.0003f), Finish.BLUED)
        add(Arbor.THIRD, "hand_boss", disc(0.0044f, 0.0030f, 0.0056f, 0.0006f), Finish.BLUED)

        // barrel: a toothed drum, open to the player so that its spring is seen
        add(Arbor.BARREL, "barrel_gear", flat(Gears.outline(70, 0.070f), Z_BARREL - 0.003f, Z_BARREL + 0.003f, 0.0005f), Finish.BRASS)
        add(Arbor.BARREL, "barrel_wall", disc(0.0625f, Z_BARREL + 0.003f, 0.0080f, 0.0008f, 0.0595f, 80), Finish.BRASS)
        add(Arbor.KEY, "arbor", disc(0.0088f, PLATE, 0.0090f, 0.0006f), Finish.STEEL)
        add(Arbor.KEY, "key_stem", disc(0.0052f, 0.0090f, 0.0340f, 0.0005f), Finish.GOLD)
        add(Arbor.KEY, "key", flat(List(96) { i -> (i * 2 * PI.toFloat() / 96).let { a -> (0.0085f + 0.0310f * abs(cos(a)).pow(1.7f)).let { r -> P2(r * cos(a), r * sin(a) * 1.18f) } } }, 0.0320f, 0.0400f, 0.0016f,
            listOf(Shapes.circle(0.0262f, 0f, 0.0062f, 24), Shapes.circle(-0.0262f, 0f, 0.0062f, 24))), Finish.GOLD)

        // the train
        val (one, two, three) = Watch.TRAIN
        add(Arbor.SECOND, "second_pinion", pinion(one.pinion, one.pinionR, Z_BARREL, 0.009f).placed(Pose(turn = Q.z(rest(Watch.BARREL, one.wheel, Watch.SECOND, one.pinion)))), Finish.STEEL)
        add(Arbor.SECOND, "second_wheel", gear(two.wheel, two.wheelR, Z_SECOND, 0.0040f, 0.012f), Finish.GOLD)
        add(Arbor.SECOND, "second_axle", disc(0.0036f, PLATE, -0.004f), Finish.STEEL)
        add(Arbor.THIRD, "third_pinion", pinion(two.pinion, two.pinionR, Z_SECOND, 0.009f).placed(Pose(turn = Q.z(rest(Watch.SECOND, two.wheel, Watch.THIRD, two.pinion)))), Finish.STEEL)
        add(Arbor.THIRD, "third_wheel", gear(three.wheel, three.wheelR, Z_THIRD, 0.0036f, 0.010f), Finish.GOLD)
        add(Arbor.THIRD, "third_axle", disc(0.0030f, PLATE, 0.0030f), Finish.STEEL)
        add(Arbor.ESCAPE, "escape_pinion", pinion(three.pinion, three.pinionR, Z_THIRD, 0.0085f).placed(Pose(turn = Q.z(rest(Watch.THIRD, three.wheel, Watch.ESCAPE, three.pinion)))), Finish.STEEL)
        add(Arbor.ESCAPE, "escape_wheel", flat(Escapement.wheel(), Z_ESCAPE - 0.0018f, Z_ESCAPE + 0.0018f, 0.0003f, windows(4, 0.0085f, 0.0205f, 0.0045f)).placed(Pose(turn = Q.z(TILT))), Finish.STEEL)
        add(Arbor.ESCAPE, "escape_axle", disc(0.0028f, PLATE, 0.0040f), Finish.STEEL)
        for ((a, z) in listOf(Arbor.SECOND to -0.0040f, Arbor.ESCAPE to 0.0040f)) { add(a, "${a}_jewel", jewel(z), Finish.ENAMEL, RUBY); add(a, "${a}_setting", setting(z + 0.0006f), Finish.GOLD) }

        // the fork with its two stones, drawn around its axle, pointing up to the balance
        add(Arbor.FORK, "fork", fork(), Finish.STEEL)
        add(Arbor.FORK, "stones", Mesh().also { m -> for (e in listOf(true, false)) m.add(flat(Escapement.stone(e), Z_ESCAPE - 0.0030f, Z_ESCAPE + 0.0030f, 0.0003f)) }, Finish.ENAMEL, RUBY)
        add(Arbor.FORK, "fork_axle", disc(0.0026f, PLATE, 0.0030f), Finish.STEEL)
        add(Arbor.FORK, "fork_jewel", jewel(0.0030f, 0.0034f), Finish.ENAMEL, RUBY)

        // the balance: a heavy rim, a disc with the pin that moves the fork
        add(Arbor.BALANCE, "rim", flat(Shapes.circle(0f, 0f, 0.0560f, 96), Z_BALANCE - 0.0038f, Z_BALANCE + 0.0038f, 0.0010f, windows(3, 0.0085f, 0.0488f, 0.0058f, 30f)), Finish.GOLD)
        add(Arbor.BALANCE, "rim_screws", Mesh().also { m -> for (i in 0 until 12) m.add(Shapes.turned(listOf(P2(0f, 0f), P2(0.0014f, 0f), P2(0.0014f, 0.0016f), P2(0.0028f, 0.0018f), P2(0.0028f, 0.0046f), P2(0.0022f, 0.0051f), P2(0f, 0.0051f)), steps = 14)
            .moved(V3(0f, 0.0553f, Z_BALANCE)).placed(Pose(turn = Q.z(15f + 30f * i)))) }, Finish.BRASS)
        add(Arbor.BALANCE, "staff", disc(0.0030f, PLATE, Z_COCK - 0.0025f), Finish.STEEL)
        add(Arbor.BALANCE, "roller", disc(0.0135f, 0.0035f, 0.0062f, 0.0005f), Finish.STEEL)
        add(Arbor.BALANCE, "pin", disc(0.0018f, Z_ESCAPE - 0.0028f, 0.0040f, 0.0002f, steps = 16).moved(V3(0f, -Escapement.PIN, 0f)), Finish.ENAMEL, RUBY)
        add(Arbor.BALANCE, "collet", disc(0.0062f, Z_BALANCE, 0.0225f, 0.0005f), Finish.GOLD)
        return all
    }

    private val PLATE_LINE = listOf(P2(-0.186f, 0.075f), P2(-0.150f, 0.040f), P2(-0.055f, 0.038f), P2(0.030f, 0.078f), P2(0.100f, 0.098f), P2(0.180f, 0.150f), P2(0.196f, 0.235f), P2(0.172f, 0.298f), P2(0.085f, 0.300f),
        P2(0.010f, 0.268f), P2(-0.075f, 0.262f), P2(-0.150f, 0.222f), P2(-0.196f, 0.165f))

    private fun round(line: List<P2>): List<P2> { var p = line; repeat(4) { p = p.indices.flatMap { i -> val a = p[i]; val b = p[(i + 1) % p.size]; listOf(P2(a.a * 0.75f + b.a * 0.25f, a.b * 0.75f + b.b * 0.25f), P2(a.a * 0.25f + b.a * 0.75f, a.b * 0.25f + b.b * 0.75f)) } }; return p }

    private fun column(x: Float, top: Float): Mesh = Shapes.turned(listOf(P2(0f, 0f), P2(0.017f, 0f), P2(0.017f, 0.0035f), P2(0.0145f, 0.0060f), P2(0.0095f, 0.0090f), P2(0.0072f, 0.014f)) +
        List(9) { i -> (i / 8f).let { t -> P2(0.0072f + 0.0024f * sin(t * PI.toFloat()), 0.016f + (top - 0.028f) * t) } } + listOf(P2(0.0072f, top - 0.010f), P2(0.0105f, top - 0.006f), P2(0.0105f, top), P2(0f, top)), steps = 36).moved(V3(x, 0f, PLATE - 0.003f))

    /** Two round ends of different size and the straight sides that touch both. */
    private fun taper(a: P2, ra: Float, b: P2, rb: Float, z0: Float, z1: Float): Mesh {
        val way = atan2(b.b - a.b, b.a - a.a) * 180f / PI.toFloat()
        val lean = kotlin.math.asin((rb - ra) / hypot(b.a - a.a, b.b - a.b)) * 180f / PI.toFloat()
        return flat(Shapes.arc(a.a, a.b, ra, way + 90f + lean, way + 270f - lean, 14) + Shapes.arc(b.a, b.b, rb, way - 90f - lean, way + 90f + lean, 18), z0, z1, 0.0010f)
    }

    private fun screw(z: Float) = Shapes.turned(listOf(P2(0f, 0f), P2(0.0062f, 0f), P2(0.0062f, 0.0014f), P2(0.0050f, 0.0023f), P2(0f, 0.0023f)), V3(0f, 0f, 1f), 28).moved(V3(0f, 0f, z))

    /** Lever, notch and two arms that hold the stones. */
    private fun fork(): Mesh {
        val z0 = Z_ESCAPE - 0.0015f
        val z1 = Z_ESCAPE + 0.0015f
        val notch = Escapement.LEVER - Escapement.PIN
        val lever = listOf(P2(0.0040f, -0.002f), P2(0.0024f, 0.020f), P2(0.0022f, notch - 0.012f), P2(0.0072f, notch - 0.0040f), P2(0.0080f, notch + 0.0030f), P2(0.0058f, notch + 0.0036f), P2(0.0024f, notch + 0.0022f), P2(0.0024f, notch - 0.0042f))
        val m = flat(lever + lever.reversed().map { P2(-it.a, it.b) }, z0, z1, 0.0004f)
        for (entry in listOf(true, false)) {
            // each arm ends behind its stone
            val s = Escapement.stone(entry)
            val far = s.sortedByDescending { hypot(it.a, it.b + Escapement.FORK) }.take(2)
            val end = P2((far[0].a + far[1].a) / 2, (far[0].b + far[1].b) / 2)
            m.add(taper(P2(0f, 0f), 0.0050f, end, 0.0046f, z0, z1))
        }
        return m
    }

    // ---- springs ----

    /** The spring in the barrel is drawn in so many states, from slack to full. */
    const val COILS = 19
    const val HAIRS = 15
    private const val HAIR_SWING = 150f

    fun coil(wound: Float) = (wound / WatchMachine.FULL * (COILS - 1)).let { Math.round(it) }.coerceIn(0, COILS - 1)
    fun hair(balance: Float) = Math.round((balance / HAIR_SWING + 1f) / 2f * (HAIRS - 1)).coerceIn(0, HAIRS - 1)

    /** Slack, it lies against the wall of the barrel; wound, around its axle. The outer end is held by the wall, the inner one by the key. */
    fun mainspring(i: Int): Mesh {
        val t = i / (COILS - 1f)
        val turns = 5f + t * WatchMachine.FULL
        val bend = 0.34f * (2.9f / 0.34f).pow(t)
        val n = (turns * 40).toInt()
        return ribbon(List(n + 1) { k ->
            val s = k / n.toFloat()
            val r = 0.0092f + 0.00125f * turns * s + (0.0590f - 0.0092f - 0.00125f * turns) * s.pow(bend)
            ((40f - 360f * turns * (1 - s)) * PI.toFloat() / 180f).let { P2(r * cos(it), r * sin(it)) }
        }, -0.0075f, 0.0062f, 0.0009f)
    }

    /** The hairspring breathes with the balance: its inner end turns with it, its outer end is held by the bridge. */
    fun hairspring(i: Int): Mesh {
        val swing = (i / (HAIRS - 1f) * 2 - 1) * HAIR_SWING
        val turns = 7f - swing / 360f
        val n = 7 * 30
        return ribbon(List(n + 1) { k ->
            val s = k / n.toFloat()
            ((40f - 360f * turns * (1 - s)) * PI.toFloat() / 180f).let { P2((0.0060f + 0.0215f * s) * cos(it), (0.0060f + 0.0215f * s) * sin(it)) }
        }, 0.0195f, 0.0225f, 0.0006f)
    }

    /** A flat band on edge: its rim towards the player and both sides. */
    private fun ribbon(line: List<P2>, z0: Float, z1: Float, thick: Float): Mesh {
        val m = Mesh()
        val across = line.indices.map { i ->
            val a = line[maxOf(i - 1, 0)]
            val b = line[minOf(i + 1, line.size - 1)]
            hypot(b.a - a.a, b.b - a.b).let { l -> P2((b.b - a.b) / l, -(b.a - a.a) / l) }
        }
        fun row(side: Float, z: Float, n: (P2) -> V3) = line.indices.map { i -> m.vertex(V3(line[i].a + across[i].a * side, line[i].b + across[i].b * side, z), n(across[i]), P2(i * 0.002f, z)) }
        fun strip(a: List<Int>, b: List<Int>) { for (i in 0 until line.size - 1) m.quad(a[i], a[i + 1], b[i + 1], b[i]) }
        val h = thick / 2
        strip(row(h, z1) { V3(0f, 0f, 1f) }, row(-h, z1) { V3(0f, 0f, 1f) })
        strip(row(h, z0) { V3(it.a, it.b, 0f) }, row(h, z1) { V3(it.a, it.b, 0f) })
        strip(row(-h, z1) { V3(-it.a, -it.b, 0f) }, row(-h, z0) { V3(-it.a, -it.b, 0f) })
        return m
    }

    /** Everything drawn once. Takes a while: make it away from the main thread. */
    class Kit { val parts = parts(); val coils = List(COILS, ::mainspring); val hairs = List(HAIRS, ::hairspring) }
}
