package dev.conceptlab.core.lock

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

enum class KeyId { STEEL, GOLD }

enum class Phase { WAITING, FLYING_IN, SLIDING_IN, REFUSED, STUCK, LINING_UP, READY, TURNING, OPEN, TURNING_BACK, SLIDING_OUT, FLYING_BACK }

/** What the app should play. [step] is the pin for clicks, 0 at the keyhole. */
sealed interface LockSound {
    data class Pin(val step: Int) : LockSound
    data class Chime(val step: Int) : LockSound
    data object Refuse : LockSound
    data object Turn : LockSound
    data object Lift : LockSound
    data object Door : LockSound
}

/**
 * The lock as a machine: which key is where, how high each pin stands, how far the plug has turned. No SDK types and no clock of its
 * own: [advance] is given the seconds that passed.
 */
class LockMachine {
    var phase = Phase.WAITING; private set
    var key: KeyId? = null; private set
    private var next: KeyId? = null

    /** Seconds in this phase. */
    var time = 0f; private set

    /** 1 on the hook, 0 in front of the keyhole. */
    var away = 1f; private set

    /** How far the key is pulled out of the lock. */
    var slide = OUT; private set

    /** Turn of the plug in degrees, positive towards the player. */
    var turn = 0f; private set
    val foot = FloatArray(5) { Lock.PIN_REST }

    /** How far the light has run along the edge from the keyhole, 0 to 1, and how bright it still is. */
    var line = 0f; private set
    var lineLight = 0f; private set

    /** Red of a refused turn, 0 to 1. */
    var alarm = 0f; private set

    /** How far the little door stands open, 0 to 1. */
    var door = 0f; private set

    /** The player's hand on the key: how far he has turned it, null when he is not holding it. */
    private var hand: Float? = null
    private var letGo = 0f
    private val sounds = ArrayList<LockSound>()

    /** It shows the whole of itself once: the gold key goes in, turns, opens the door, shuts it and goes back. No light yet: that is for his own try. */
    var showing = false; private set

    fun show() { reset(); showing = true; key = KeyId.GOLD; enter(Phase.FLYING_IN); time = -0.5f; sounds.add(LockSound.Lift) }

    /** As if nobody had touched it. */
    fun reset() {
        showing = false; early = null
        key = null; next = null; away = 1f; turn = 0f; door = 0f; startTurn = 0f
        foot.fill(Lock.PIN_REST); dropping.fill(false); sounds.clear()
        enter(Phase.WAITING)
    }

    fun bitting(k: KeyId) = if (k == KeyId.GOLD) Lock.RIGHT_KEY else Lock.WRONG_KEY

    fun splitHeight(i: Int) = foot[i] + Lock.PIN_LENGTH[i]

    /** 1 when the split of pin [i] stands exactly on the edge, fading to 0 within 3 mm. */
    fun onEdge(i: Int) = (1f - (abs(splitHeight(i) - Lock.EDGE) - 0.0004f) / 0.003f).coerceIn(0f, 1f)

    fun driverFoot(i: Int) = if (abs(turn) > 5f) Lock.EDGE else splitHeight(i)

    fun tap(k: KeyId?) {
        // he does not want to watch: from here on it is his
        if (showing && k != null) {
            if (k == key && phase in listOf(Phase.FLYING_IN, Phase.SLIDING_IN)) showing = false else next = k
            return
        }
        when (phase) {
            Phase.WAITING -> if (k != null) { key = k; enter(Phase.FLYING_IN); sounds.add(LockSound.Lift) }
            Phase.STUCK -> { next = k.takeIf { it != key }; enter(Phase.SLIDING_OUT) }
            Phase.OPEN -> { next = k.takeIf { it != key }; shut() }
            Phase.READY -> if (k == null || k == key) turnByItself() else next = k
            else -> if (k != null && k != key) next = k
        }
    }

    /** The player holds the key and turns it to [degrees], counted from where he took it. */
    fun turnByHand(degrees: Float) {
        // taken while the light still runs, it waits in his hand
        if (phase == Phase.LINING_UP) early = degrees
        if (phase == Phase.READY || phase == Phase.STUCK) hand = degrees - (early ?: 0f)
    }

    private var early: Float? = null

    fun letGo() {
        early = null
        val h = hand ?: return
        hand = null
        if (phase != Phase.READY) { turn = 0f; return }
        letGo = turn
        time = 0f
        if (h > OPEN_TURN * 0.45f) turnByItself()
    }

    private fun turnByItself() { startTurn = turn; enter(Phase.TURNING); sounds.add(LockSound.Turn) }
    private var startTurn = 0f

    private fun shut() { enter(Phase.TURNING_BACK) }

    fun drainSounds(): List<LockSound> = sounds.toList().also { sounds.clear() }

    fun advance(seconds: Float) {
        val dt = if (showing) seconds * SHOW_PACE else seconds
        val before = time
        time += dt
        when (phase) {
            Phase.WAITING -> Unit
            Phase.FLYING_IN -> { away = 1f - ease(time / FLY); if (time >= FLY) enter(Phase.SLIDING_IN) }
            Phase.SLIDING_IN -> {
                moveKey(OUT * (1f - ease(time / SLIDE)))
                if (time >= SLIDE + 0.35f) if (showing) turnByItself() else enter(if (key == KeyId.GOLD) Phase.LINING_UP else Phase.REFUSED)
            }
            Phase.REFUSED -> {
                // two honest tries, each stopped by the pins after four degrees
                val beat = time % 0.55f
                turn = if (time < 1.1f) 4.2f * sin(min(1f, beat / 0.42f) * PI.toFloat()) * (1f + 0.25f * sin(beat * 75f)) else 0f
                alarm = if (time < 1.1f) max(alarm, sin(min(1f, beat / 0.42f) * PI.toFloat())) else alarm
                for (b in 0..1) crossed(before, b * 0.55f + 0.10f) { sounds.add(LockSound.Refuse) }
                if (time >= 1.25f) { turn = 0f; enter(Phase.STUCK) }
            }
            Phase.STUCK -> {
                // it gives four degrees and no more, however hard he turns
                turn = hand?.let { 4.2f * (1f - exp(-abs(it) / 9f)) * (if (it < 0f) -1f else 1f) } ?: 0f
                alarm = if (abs(turn) > 2.5f) { if (alarm < 0.9f) sounds.add(LockSound.Refuse); 1f } else max(0.55f, alarm - dt * 0.5f)
                if (next != null && time > 0.6f) { turn = 0f; enter(Phase.SLIDING_OUT) }
            }
            Phase.LINING_UP -> {
                line = ease(time / LIGHT)
                lineLight = min(1f, time / 0.15f)
                for (i in 0..4) crossed(before, LIGHT * unease((i + 0.75f) / 5.4f)) { sounds.add(LockSound.Chime(i)) }
                if (time >= LIGHT + 0.55f) enter(Phase.READY)
            }
            Phase.READY -> {
                lineLight = 0.86f + 0.14f * sin(time * 4f + 1.5f)
                val h = hand
                if (h != null) {
                    turn = h.coerceIn(0f, OPEN_TURN)
                    if (turn >= OPEN_TURN) { hand = null; turnByItself() }
                } else {
                    turn = letGo * (1f - ease(time / 0.35f))
                    if ((time > WAIT_FOR_HAND && early == null) || next != null) turnByItself()
                }
            }
            Phase.TURNING -> {
                val length = TURN * (1f - 0.7f * startTurn / OPEN_TURN)
                turn = startTurn + (OPEN_TURN - startTurn) * settle(time / length)
                lineLight = if (showing) 0f else max(0.35f, 1f - time / length * 0.65f)
                if (time >= length) { turn = OPEN_TURN; enter(Phase.OPEN); sounds.add(LockSound.Door) }
            }
            Phase.OPEN -> { door = settle(time / DOOR); if ((next != null && time > DOOR) || (showing && time > DOOR + 1.6f)) shut() }
            Phase.TURNING_BACK -> {
                // the door has to be shut before the bolt can rise into its eye
                door = min(door, 1f - ease(time / SHUT))
                val t = time - SHUT
                crossed(before, SHUT) { sounds.add(LockSound.Turn) }
                turn = OPEN_TURN * (1f - ease(t / 0.8f))
                lineLight = if (showing || line == 0f) 0f else 0.35f * (1f - (t / 0.8f).coerceIn(0f, 1f))
                if (t >= 0.85f) { turn = 0f; line = 0f; door = 0f; enter(Phase.SLIDING_OUT) }
            }
            Phase.SLIDING_OUT -> {
                alarm = max(0f, alarm - dt * 2.5f)
                moveKey(OUT * ease(time / 1.0f))
                if (time >= 1.0f) enter(Phase.FLYING_BACK)
            }
            Phase.FLYING_BACK -> {
                away = ease(time / FLY)
                if (time >= FLY) {
                    away = 1f
                    key = null
                    showing = false
                    enter(Phase.WAITING)
                    next?.let { n -> next = null; tap(n) }
                }
            }
        }
    }

    private fun moveKey(to: Float) {
        val b = bitting(key ?: return)
        for (i in foot.indices) {
            val old = foot[i]
            foot[i] = b.lift(i, to)
            // a pin clicks when it drops off a tooth into a cut
            val falling = old - foot[i] > 1e-5f
            if (dropping[i] && !falling && b.lift(i, to) < Lock.KEY_TOP - 0.004f) sounds.add(LockSound.Pin(i))
            dropping[i] = falling
        }
        slide = to
    }

    private val dropping = BooleanArray(5)

    private fun enter(p: Phase) {
        phase = p
        time = 0f
        hand = null
        letGo = 0f
        if (p == Phase.WAITING) { slide = OUT; line = 0f; lineLight = 0f; alarm = 0f }
    }

    private inline fun crossed(before: Float, at: Float, then: () -> Unit) { if (before < at && time >= at) then() }

    companion object {
        /** The key stands clear of the plug here. */
        const val OUT = 0.258f
        const val FLY = 0.95f
        const val SLIDE = 2.0f
        const val LIGHT = 1.15f
        const val TURN = 1.25f
        const val OPEN_TURN = 52f
        const val DOOR = 1.5f
        const val SHUT = 0.7f

        /** After this many seconds the key turns by itself, for a player who only watches. */
        const val WAIT_FOR_HAND = 20f

        /** The first showing goes a little faster. */
        const val SHOW_PACE = 1.35f

        fun ease(t: Float): Float = t.coerceIn(0f, 1f).let { it * it * (3 - 2 * it) }

        /** The inverse of [ease], by halving. */
        fun unease(v: Float): Float {
            var lo = 0f
            var hi = 1f
            repeat(20) { val mid = (lo + hi) / 2; if (ease(mid) < v) lo = mid else hi = mid }
            return lo
        }

        /** Arrives with a small overshoot, like metal against a stop. */
        fun settle(t: Float): Float {
            val x = t.coerceIn(0f, 1f)
            return if (x < 0.72f) ease(x / 0.72f) else ((x - 0.72f) / 0.28f).let { 1f - 0.035f * sin(it * 2f * PI.toFloat()) * exp(-3f * it) }
        }
    }
}
