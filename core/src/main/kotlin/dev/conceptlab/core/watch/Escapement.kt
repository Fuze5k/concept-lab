package dev.conceptlab.core.watch

import dev.conceptlab.core.shape.P2
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

/**
 * The heart of a watch, a lever escapement. Nothing here is an animation: the wheel is pushed all the time and stands wherever its teeth
 * meet the two stones of the fork; the fork stands where the pin of the balance has pushed it.
 *
 * Metres and degrees. The wheel's axle is the origin, the fork's axle lies straight above it, the balance above that. The wheel turns
 * counter-clockwise for the player.
 */
object Escapement {
    const val TEETH = 15
    const val PITCH = 360f / TEETH
    const val R = 0.034f
    const val ROOT = 0.76f * R

    /** Half the teeth's angle between the two stones: the wheel's rim runs straight at or from the fork's axle there. */
    private const val SPAN = 30f
    val FORK = R / cos(rad(SPAN))
    private val REACH = R * tan(rad(SPAN))
    private const val STONE = 0.0060f
    private const val STONE_LONG = 0.0105f

    /** The fork rests [BANK] degrees to either side; a tooth is let go [LET_GO] degrees before the middle. */
    const val BANK = 6f
    private const val LET_GO = 4.5f

    /** From the fork's axle to the balance's, and from there to the pin. */
    const val LEVER = 0.068f
    const val PIN = 0.0095f

    private fun rad(d: Float) = d * PI.toFloat() / 180f
    private fun deg(r: Float) = r * 180f / PI.toFloat()
    private fun turned(p: P2, d: Float) = rad(d).let { P2(p.a * cos(it) - p.b * sin(it), p.a * sin(it) + p.b * cos(it)) }

    // ---- shapes ----

    /** A stone as drawn and as computed: seen from the fork's axle, fork in the middle. Its first edge is the slope a tooth slides along. */
    fun stone(entry: Boolean): List<P2> {
        val side = if (entry) 1f else -1f
        // on the rim, [far] from the fork's axle
        fun rim(far: Float): P2 { val y = (R * R + FORK * FORK - far * far) / (2 * FORK); return P2(side * sqrt(R * R - y * y), y) }
        val lock = rim(REACH + side * STONE / 2)
        val leave = rim(REACH - side * STONE / 2)
        // where the fork stands when a tooth comes to the slope, and when it leaves it
        val at = if (entry) -LET_GO else LET_GO
        fun inFork(q: P2, fork: Float) = turned(P2(q.a, q.b - FORK), -fork)
        val a = inFork(lock, at)
        val b = inFork(leave, -at)
        // outwards, leaning eight degrees against the teeth: their push holds the stone in
        val out = atan2(lock.b, lock.a) - rad(8f) - rad(at)
        val o = P2(cos(out) * STONE_LONG, sin(out) * STONE_LONG)
        return listOf(a, b, P2(b.a + o.a, b.b + o.b), P2(a.a + o.a, a.b + o.b)).let { if (entry) it.reversed() else it }.let { p -> if (area(p) < 0) p.reversed() else p }
    }

    private fun area(p: List<P2>) = p.indices.sumOf { i -> (p[i].a * p[(i + 1) % p.size].b - p[(i + 1) % p.size].a * p[i].b).toDouble() }

    private fun polar(r: Float, d: Float) = P2(r * cos(rad(d)), r * sin(rad(d)))

    /** A tooth whose tip points at [at] degrees; it leans forward so that only the tip touches. */
    fun tooth(at: Float): List<P2> = listOf(polar(R, at), polar(R, at - 1.3f), polar(ROOT, at - 13f), polar(ROOT, at - 5.5f))

    /** The whole wheel's outline: the same teeth. */
    fun wheel(): List<P2> = (0 until TEETH).flatMap { k -> tooth(k * PITCH).let { t -> listOf(t[2], t[1], t[0], t[3]) } }

    // ---- contact ----

    private val stones = listOf(stone(true), stone(false))

    private fun apart(a: List<P2>, b: List<P2>): Boolean {
        for (p in listOf(a, b)) for (i in p.indices) {
            val q = p[(i + 1) % p.size]
            val nx = q.b - p[i].b
            val ny = p[i].a - q.a
            var aLo = Float.MAX_VALUE; var aHi = -Float.MAX_VALUE; var bLo = Float.MAX_VALUE; var bHi = -Float.MAX_VALUE
            for (v in a) (v.a * nx + v.b * ny).let { if (it < aLo) aLo = it; if (it > aHi) aHi = it }
            for (v in b) (v.a * nx + v.b * ny).let { if (it < bLo) bLo = it; if (it > bHi) bHi = it }
            if (aHi <= bLo || bHi <= aLo) return true
        }
        return false
    }

    /** Do the teeth and the stones share any room, the wheel at [wheel] and the fork at [fork] degrees? */
    fun clash(wheel: Float, fork: Float): Boolean {
        val put = stones.map { s -> s.map { p -> turned(p, fork).let { P2(it.a, it.b + FORK) } } }
        for (k in 0 until TEETH) {
            val at = (wheel + k * PITCH).mod(360f)
            if (at > 40f && at < 90f && !apart(tooth(at), put[0])) return true
            if (at > 90f && at < 150f && !apart(tooth(at), put[1])) return true
        }
        return false
    }

    /** Where the pushed wheel comes to stand when the fork moves to [fork]: forward until a tooth meets a stone, or back if a stone pushes it. */
    fun settle(wheel: Float, fork: Float): Float {
        var w = wheel
        if (clash(w, fork)) { repeat(120) { w -= 0.05f; if (!clash(w, fork)) return w }; return wheel }
        repeat(160) {
            if (clash(w + 0.1f, fork)) { repeat(4) { if (!clash(w + 0.02f, fork)) w += 0.02f }; return w }
            w += 0.1f
        }
        return wheel
    }

    /** Where the pin of the balance, turned [balance] degrees from the middle, holds the fork. */
    fun fork(balance: Float): Float {
        val b = balance.coerceIn(-180f, 180f)
        if (abs(b) > 90f) return if (b > 0) -BANK else BANK
        return -deg(atan2(PIN * sin(rad(b)), LEVER - PIN * cos(rad(b)))).coerceIn(-BANK, BANK)
    }

    /** Ticks so far: every tooth is let go twice, once by each stone. */
    fun beats(wheel: Float) = floor((wheel + 1.5f) / (PITCH / 2)).toInt()

    /** A wheel at rest against a stone, the balance at [balance]. */
    fun start(balance: Float): Float { var w = 0f; repeat(3) { w = settle(w, fork(balance)) }; return w }
}
