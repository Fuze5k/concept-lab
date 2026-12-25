package dev.conceptlab.core.watch

import dev.conceptlab.core.shape.P2
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.hypot

enum class WatchSound { CLICK, FULL, GLOW, START, TICK, TOCK, HUSH }

/** Where the wheels stand and what drives what. Metres from the middle of the plate's top, seen by the player. */
object Watch {
    val BARREL = P2(-0.105f, 0.128f)
    val SECOND = P2(-0.0536f, 0.1893f)
    val THIRD = P2(-0.0019f, 0.1984f)
    val ESCAPE = P2(0.0289f, 0.1616f)

    /** The escapement stands leaning: its "up" points this many degrees over the player's right. */
    const val LEAN = 35f
    val FORK = along(Escapement.FORK)
    val BALANCE = along(Escapement.FORK + Escapement.LEVER)
    private fun along(d: Float) = (LEAN * PI.toFloat() / 180f).let { P2(ESCAPE.a + d * kotlin.math.cos(it), ESCAPE.b + d * kotlin.math.sin(it)) }

    class Pair(val wheel: Int, val wheelR: Float, val pinion: Int, val pinionR: Float)

    /** Spring barrel into the second arbor, that into the third, that into the escape wheel. */
    val TRAIN = listOf(Pair(70, 0.0700f, 10, 0.0100f), Pair(60, 0.0450f, 10, 0.0075f), Pair(60, 0.0400f, 12, 0.0080f))

    /** Turns of an arbor for one of the escape wheel, from the barrel on; the sign is the direction, minus is clockwise. */
    val RATES: List<Float> = FloatArray(4).also { r -> r[3] = 1f; for (i in 2 downTo 0) r[i] = -r[i + 1] * TRAIN[i].pinion / TRAIN[i].wheel }.toList()

    /** Swings of the balance there and back in a second. A real watch does three or four. */
    const val BEAT = 1f
}

/** The watch as the player handles it: he winds it with the key, it starts to beat, and he can hold the balance or turn it himself. */
class WatchMachine {
    enum class Phase { SLACK, WINDING, GLOW, BEATING, HELD }

    var phase = Phase.SLACK; private set

    /** Turns of the key so far; a ratchet keeps them. */
    var wound = 0f; private set

    /** Degrees of the balance from its middle, positive counter-clockwise. */
    var balance = 0f; private set
    private var speed = 0f

    /** Degrees the escape wheel has turned, counter-clockwise. */
    var wheel = Escapement.start(0f); private set
    val fork get() = if (!alive) Escapement.fork(balance) else forkNow
    private var forkNow = 0f

    /** Seconds in the glow, for the light that runs from the spring to the balance; it ends at [GLOW]. */
    var glow = 0f; private set
    private var beats = 0
    private var auto = 0f
    private var rested = 0f
    private val sounds = ArrayList<WatchSound>()

    val full get() = wound >= FULL - 0.001f
    val running get() = phase == Phase.BEATING || phase == Phase.HELD

    /** 1 where the light has reached arbor [i]: barrel, second, third, escape wheel, fork, balance. */
    fun lit(i: Int): Float = if (phase != Phase.GLOW) 0f else { val t = (glow - i * 0.34f) / 0.7f; if (t <= 0f || t >= 1f) 0f else (4 * t * (1 - t)) }

    fun drainSounds(): List<WatchSound> = sounds.toList().also { sounds.clear() }

    /** As it stands in the library: wound and beating, without a sound, for ever. */
    fun wake() { wound = 1.2f; phase = Phase.BEATING; speed = 848f; alive = true; kept = true; beats = Escapement.beats(wheel); sounds.clear() }

    /** Picked from the table: the whole watch, beating on the last bit of its spring. Then it runs down, and he has to wind it. */
    fun show() { wake(); kept = false; wound = LEFT; showing = true }

    /** The first run, before he has touched it. */
    var showing = false; private set
    private var kept = false

    /** The balance swings, also while the light runs. */
    private var alive = false
    private var shone = false

    fun reset() { alive = false; kept = false; showing = false; shone = false; phase = Phase.SLACK; wound = 0f; balance = 0f; speed = 0f; glow = 0f; auto = 0f; forkNow = Escapement.fork(0f); hand = Hand.NONE; beats = Escapement.beats(wheel); sounds.clear() }

    // ---- hand ----

    private enum class Hand { NONE, KEY, BALANCE }
    private var hand = Hand.NONE
    private var last = 0f
    private var wanted = 0f

    private fun around(c: P2, x: Float, y: Float) = atan2(y - c.b, x - c.a) * 180f / PI.toFloat()
    private fun short(d: Float) = d - 360f * Math.round(d / 360f)

    fun grabKey(x: Float, y: Float) { showing = false; hand = Hand.KEY; last = around(Watch.BARREL, x, y); auto = 0f }

    fun grabBalance(x: Float, y: Float) {
        if (!running) return
        showing = false; hand = Hand.BALANCE; last = around(Watch.BALANCE, x, y); wanted = balance; phase = Phase.HELD; speed = 0f; sounds.add(WatchSound.HUSH)
    }

    fun pull(x: Float, y: Float) {
        val c = if (hand == Hand.KEY) Watch.BARREL else Watch.BALANCE
        if (hand == Hand.NONE || hypot(x - c.a, y - c.b) < 0.008f) return
        val now = around(c, x, y)
        val d = short(now - last)
        last = now
        // the key goes round clockwise only: turned back, it slips over the ratchet
        if (hand == Hand.KEY) { if (d < 0f) wind(-d / 360f) } else wanted = (wanted + d).coerceIn(-170f, 170f)
    }

    fun letGo() {
        if (hand == Hand.BALANCE) phase = Phase.BEATING
        hand = Hand.NONE
    }

    /** One turn of the key without a hand on it, for who only touches it. */
    fun windOnce() { showing = false; if (!full && auto <= 0f) auto = 1.05f }

    /** Touched: it stands still, touched again it goes on. */
    fun holdOrFree() { when (phase) { Phase.BEATING -> { phase = Phase.HELD; wanted = 0f; speed = 0f; sounds.add(WatchSound.HUSH) }; Phase.HELD -> if (hand == Hand.NONE) phase = Phase.BEATING; else -> Unit } }

    private fun wind(turns: Float) {
        val before = wound
        wound = (wound + turns).coerceAtMost(FULL)
        if (floor(before * CLICKS) != floor(wound * CLICKS)) sounds.add(WatchSound.CLICK)
        if (before < FULL && full) sounds.add(WatchSound.FULL)
        if (phase == Phase.SLACK && wound > 0.02f) phase = Phase.WINDING
        // the first time the spring is strong the light shows the way of its force, whether the watch still beats or not
        if (wound >= ENOUGH && (phase == Phase.WINDING || (phase == Phase.BEATING && !shone && !kept))) { phase = Phase.GLOW; shone = true; glow = 0f; sounds.add(WatchSound.GLOW) }
    }

    // ---- time ----

    fun advance(dt: Float) {
        if (dt <= 0f) return
        if (auto > 0f) { val d = minOf(auto, dt * 0.62f); auto -= d; wind(d) }
        if (phase == Phase.GLOW) { glow += dt; if (glow >= GLOW) { phase = Phase.BEATING; if (!alive) { speed = 420f; beats = Escapement.beats(wheel) }; alive = true; sounds.add(WatchSound.START) } }
        if (phase == Phase.BEATING && !kept) {
            wound = (wound - dt * SPENDS).coerceAtLeast(0f)
            // too weak for another tooth
            if (wound == 0f && abs(balance) < 3f && abs(speed) < 60f) { phase = Phase.SLACK; alive = false; showing = false; speed = 0f; return }
        }
        if (!alive) return
        // small steps, so that no tooth jumps through a stone
        val n = (dt / 0.004f).toInt().coerceIn(1, 16)
        repeat(n) { step(dt / n) }
    }

    private fun step(dt: Float) {
        val before = balance
        if (phase == Phase.HELD) balance += (wanted - balance) * (1f - exp(-dt * 16f)) else {
            val w = 2 * PI.toFloat() * Watch.BEAT
            // its hairspring pulls it back, air and bearings slow it down; only the pushes of the teeth, below, keep it going
            speed += (-w * w * balance - DRAG * speed) * dt
            balance += speed * dt
            // hands off in the very middle: a pushed tooth starts it again
            if (wound > 0f && abs(speed) < 6f && abs(balance) < 2f) { rested += dt; if (rested > 0.4f) { speed = 420f; rested = 0f } } else rested = 0f
        }
        // the fork moves in steps of a third of a degree at most
        val from = Escapement.fork(before)
        val to = Escapement.fork(balance)
        val k = (abs(to - from) / 0.34f).toInt() + 1
        if (from != to || forkNow != to) for (i in 1..k) { forkNow = from + (to - from) * i / k; wheel = Escapement.settle(wheel, forkNow) }
        val now = Escapement.beats(wheel)
        if (now > beats) {
            beats = now; sounds.add(if (now % 2 == 0) WatchSound.TICK else WatchSound.TOCK)
            // the tooth that slips by gives the balance its push, the stronger the more the spring is wound
            if (phase != Phase.HELD && speed != 0f) speed += kotlin.math.sign(speed) * PUSH * (wound / 0.08f).coerceIn(0f, 1f)
        }
    }

    companion object {
        /** So many turns bring it to life, and so many fill the spring. */
        const val ENOUGH = 1f
        const val FULL = 3f
        const val GLOW = 2.7f
        /** Its swing to each side in degrees, as pushes and losses balance out: 4 x PUSH / (DRAG x 2 pi). */
        const val SWING = 135f
        private const val DRAG = 0.5f
        private const val PUSH = SWING * DRAG * 2 * PI.toFloat() * Watch.BEAT / 4

        /** Turns of the key that a second takes. Far more than the wheels say: a real spring lasts two days, this one two and a half minutes. */
        const val SPENDS = 0.02f

        /** Left in the spring when he picks it from the table: enough for a good look. */
        const val LEFT = 0.17f
        private const val CLICKS = 18f
    }
}
