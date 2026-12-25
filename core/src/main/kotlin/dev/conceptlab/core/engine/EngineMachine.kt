package dev.conceptlab.core.engine

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.exp
import kotlin.math.sign

enum class EngineSound { VALVE, SPARK, FIRE, STOP, START }

/** The engine as the player handles it: it runs by itself, it follows his hand on the wheel, or it goes to a stroke and stops there. */
class EngineMachine {
    enum class Mode { RUNNING, HAND, COASTING, GOING }

    var mode = Mode.RUNNING; private set
    /** Crank angle, never wrapped, so that it can also be turned back. */
    var angle = 0f; private set
    /** Degrees per second. */
    var speed = 0f; private set
    private var goal = 0f
    private var grip = 0f
    private var gripAngle = 0f
    private var handSpeed = 0f
    private val sounds = ArrayList<EngineSound>()

    /** Nobody has turned the wheel by hand yet. */
    var fresh = true; private set

    /** Once stopped it is cold: then it waits for a hand that turns it past the spark. */
    var started = true; private set

    /** Still turning out after it was switched off: this does not light it again. */
    private var dying = false

    /** At first it runs as a whole, at a lively pace, until he takes something or has seen enough; then so slowly that the strokes can be told apart. */
    var lively = false; private set
    private var seen = 0f

    /** Seconds since the first fire. */
    var since = 99f; private set

    val stroke get() = Engine.strokeOf(angle)
    val standing get() = mode == Mode.COASTING && abs(speed) < 0.5f

    fun drainSounds(): List<EngineSound> = sounds.toList().also { sounds.clear() }

    fun reset() { mode = Mode.RUNNING; angle = 0f; speed = 0f; fresh = true; started = true; since = 99f; dying = false; lively = false; seen = 0f; sounds.clear() }

    /** Picked from the table: the whole engine, running. */
    fun show() { reset(); lively = true; speed = 200f }

    /** Stands still at the beginning of the intake. */
    fun cold() { reset(); mode = Mode.COASTING; angle = 24f; started = false }

    private fun start() { started = true; dying = false; lively = false; since = 0f; mode = Mode.RUNNING; speed = handSpeed.coerceIn(KICK, 540f); sounds.add(EngineSound.START) }

    /** Only touched: a push that is just enough to carry it past the next spark, wherever it stands. */
    fun push() { dying = false; mode = Mode.COASTING; speed = maxOf(440f, (Engine.SPARK - angle).mod(720f) * 1.1f + 110f); handSpeed = speed }

    fun runOrStop() {
        lively = false
        if (mode == Mode.RUNNING) { mode = Mode.COASTING; started = false; dying = true; fresh = true } else { mode = Mode.RUNNING; started = true; dying = false }
    }

    /** Goes forward to the middle of a stroke and stops. */
    fun goTo(s: Stroke) {
        val at = MIDDLE[s.ordinal]
        goal = angle + (at - angle).mod(720f)
        if (goal - angle < 1f) return
        mode = Mode.GOING
        lively = false; dying = false
        started = true
    }

    /** The hand takes the wheel at (x, y) from its axis, seen by the player. */
    fun grab(x: Float, y: Float) { lively = false; dying = false; mode = Mode.HAND; grip = atan2(x, y); gripAngle = angle; handSpeed = 0f; wanted = angle }
    private var wanted = 0f

    fun pull(x: Float, y: Float) {
        if (mode != Mode.HAND) return
        fresh = false
        var d = (atan2(x, y) - grip) * 180f / PI.toFloat()
        // the short way from where it was, so that many turns add up
        val last = wanted - gripAngle
        d += 360f * Math.round((last - d) / 360f)
        wanted = gripAngle + d
    }

    fun letGo() { if (mode == Mode.HAND) { mode = Mode.COASTING; speed = handSpeed.coerceIn(-540f, 540f) } }

    fun advance(dt: Float) {
        if (dt <= 0f) return
        val before = angle
        since += dt
        when (mode) {
            Mode.RUNNING -> {
                if (lively) { seen += dt; if (seen > SHOW) lively = false }
                speed += ((if (lively) LIVELY else RUN) - speed) * (1f - exp(-dt * 2.5f)); angle += speed * dt
            }
            Mode.HAND -> {
                angle += (wanted - angle) * (1f - exp(-dt * 18f)) // a heavy wheel follows the hand softly
                handSpeed += ((angle - before) / dt - handSpeed) * (1f - exp(-dt * 9f))
            }
            Mode.COASTING -> { speed -= speed * (1f - exp(-dt * 1.1f)) + sign(speed) * minOf(abs(speed), 14f * dt); angle += speed * dt }
            Mode.GOING -> {
                val left = goal - angle
                speed = minOf(speed + 900f * dt, 420f, 40f + left * 4f)
                if (left <= speed * dt) { angle = goal; speed = 0f; mode = Mode.COASTING; sounds.add(EngineSound.STOP) } else angle += speed * dt
            }
        }
        if (dying && standing) dying = false
        if (!started && !dying && (mode == Mode.HAND || speed > 40f) && passed(before, angle, Engine.SPARK)) start()
        // switched off, it neither sparks nor burns; the valves go on
        for ((at, s) in EVENTS) if (passed(before, angle, at) && (started || s == EngineSound.VALVE)) sounds.add(s)
    }

    /** Forward past [at], counted round the 720. */
    private fun passed(from: Float, to: Float, at: Float) = to > from && kotlin.math.floor((to - at) / 720f) > kotlin.math.floor((from - at) / 720f)

    companion object {
        const val RUN = 78f
        /** The first look: so fast, and for so many seconds. */
        const val LIVELY = 330f
        const val SHOW = 9f
        /** How fast the first fire throws it round. */
        const val KICK = 420f
        /** Where each stroke shows best. */
        val MIDDLE = floatArrayOf(105f, 312f, 412f, 612f)
        private val EVENTS = listOf(232f to EngineSound.VALVE, 12f to EngineSound.VALVE, Engine.SPARK to EngineSound.SPARK, 362f to EngineSound.FIRE)
    }
}
