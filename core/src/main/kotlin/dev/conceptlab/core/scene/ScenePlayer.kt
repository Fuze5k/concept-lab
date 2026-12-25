package dev.conceptlab.core.scene

import dev.conceptlab.core.shape.V3
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.sign

enum class SceneSound { NOTCH, END, LIGHT, FOLLOW }

/** A scene as the player handles it: it shows itself, follows his hand on any wheel or on the slide, and goes from step to step. Millimetres. */
class ScenePlayer(val model: SceneModel) {
    enum class Mode { RUNNING, HAND, COASTING }

    private val scene = model.scene
    private val drive = scene.drive
    private val turning = drive.kind == DriveKind.TURN

    var state = model.start(); private set
    var mode = Mode.RUNNING; private set
    val step get() = state.step

    /** At first the machine is seen as a whole, running all its way; the steps come when he asks for them. */
    var whole = true; private set

    /** How far the blood, the steam or the water has gone, in seconds of a machine that runs by itself. It moves only when the machine does. */
    var flowed = 0f; private set

    /** The same for each flow by itself: one that waits behind a shut valve stands still. */
    fun flowed(id: String) = flows[id] ?: 0f
    private val flows = HashMap<String, Float>()

    /** Seconds in this step: what is named in it shines at first. */
    var time = 0f; private set

    /** Seconds since the light began to follow the force, or less than nothing. */
    var light = -1f; private set
    private var shown = false
    private var byHand = 0f
    private val last = (model.force.values.maxOrNull() ?: 0).coerceAtMost(WAVES - 1)
    private val sounds = ArrayList<SceneSound>()
    fun drainSounds(): List<SceneSound> = sounds.toList().also { sounds.clear() }

    /** What the machine itself has to say since the last call. */
    private val voices = ArrayList<Sounding>()
    fun drainVoices(): List<Sounding> = voices.toList().also { voices.clear() }

    /** How brightly a part still shines from its last sound. */
    private val struck = HashMap<String, Float>()
    fun struck(id: String) = struck[id] ?: 0f

    private fun listen(from: Float, to: Float) {
        if (from == to) return
        for (s in scene.sounds) if (model.shown(model.byId[s.part], step)) {
            fun turn(u: Float) = if (s.every > 0f) kotlin.math.floor((u - s.u) / s.every) else if (u >= s.u) 1f else 0f
            if (turn(from) != turn(to)) { if (voices.size < 6) voices.add(s); struck[s.part] = 1f }
        }
    }

    /** How brightly part [id] shines while the light goes by. */
    fun lit(id: String): Float {
        val at = model.force[id] ?: return 0f
        if (light < 0f) return 0f
        val t = (light - 0.2f - at.coerceAtMost(WAVES - 1) * PACE) / 0.9f
        return if (t <= 0f || t >= 1f) 0f else 4 * t * (1 - t)
    }
    val following get() = light >= 0f
    fun follow() { if (light < 0f) { light = 0f; shown = true; sounds.add(SceneSound.LIGHT) } }

    /** Nobody has moved it by hand yet. */
    var fresh = true; private set
    private var speed = 0f
    private var wanted = 0f
    private var handSpeed = 0f

    // the hand
    private var taken: Grip? = null
    private class Grip(val centre: V3, val rate: Float, val from: V3, val u: Float) { var angle = 0f; var last = atan2(from.x - centre.x, from.y - centre.y) }

    // a sliding drive runs through its stretch, rests, and goes back
    private var back = false
    private var rest = 0f

    fun reset() { whole = true; flowed = 0f; flows.clear(); state = model.start(); mode = Mode.RUNNING; time = 0f; fresh = true; speed = 0f; back = false; rest = 0f; taken = null; light = -1f; shown = false; byHand = 0f; sounds.clear(); voices.clear(); struck.clear() }

    fun go(to: Int) {
        if (to !in scene.steps.indices || (to == step && !whole)) return
        whole = false
        state = SceneState(state.u, to, state.angles)
        time = 0f; back = true; rest = 0f // a sliding drive goes to the start of its stretch first
        if (mode == Mode.COASTING) mode = Mode.RUNNING
    }

    /** Back to the first look. */
    fun all() { if (whole) return; state = SceneState(state.u, 0, state.angles); whole = true; time = 0f; back = false; rest = 0f; mode = Mode.RUNNING }

    fun runOrStop() { mode = if (mode == Mode.RUNNING) Mode.COASTING else Mode.RUNNING }

    /** The hand takes [part] at [at]. A wheel follows by its own axle; everything else moves the drive. */
    fun grab(part: String?, at: V3) {
        var id = part
        val rates = model.rates(step)
        while (id != null && (rates[id] ?: 0f) == 0f) id = model.byId[id]?.on
        val wheel = id ?: drive.part
        taken = Grip(model.centre(wheel), rates[wheel] ?: 360f, at, state.u)
        mode = Mode.HAND; wanted = state.u; handSpeed = 0f
    }

    fun pull(at: V3) {
        val g = taken ?: return
        fresh = false
        val way = at - g.from
        val axis = model.byId.getValue(drive.part).move.let { (it as? Motion.Turns)?.axis ?: Axis3.Z }
        wanted = when {
            !turning -> (g.u + way.dot(SceneModel.axis(drive.axis)) / drive.distance).coerceIn(0f, 1f)
            axis == Axis3.Y -> g.u + way.x / 300f * sign(g.rate)
            axis == Axis3.X -> g.u - way.y / 300f * sign(g.rate)
            else -> {
                val x = at.x - g.centre.x
                val y = at.y - g.centre.y
                if (hypot(x, y) > 10f) {
                    // the short way from the last place, so that many turns add up
                    val now = atan2(x, y)
                    var d = now - g.last
                    if (d > PI) d -= 2 * PI.toFloat()
                    if (d < -PI) d += 2 * PI.toFloat()
                    g.angle += d * 180f / PI.toFloat(); g.last = now
                }
                g.u + g.angle / g.rate
            }
        }
    }

    fun letGo() { if (mode == Mode.HAND) { mode = Mode.COASTING; taken = null; speed = if (turning) handSpeed.coerceIn(-1.5f, 1.5f) else 0f } }

    fun advance(dt: Float) {
        if (dt <= 0f) return
        time += dt
        val before = state.u
        if (light >= 0f) {
            val wave = ((light - 0.2f) / PACE).toInt()
            light += dt
            if (((light - 0.2f) / PACE).toInt() != wave && wave < last) sounds.add(SceneSound.FOLLOW)
            if (light > 0.2f + last * PACE + 1.1f) light = -1f
        }
        var u = state.u
        when (mode) {
            Mode.HAND -> { u += (wanted - u) * (1f - exp(-dt * 18f)); handSpeed += ((u - state.u) / dt - handSpeed) * (1f - exp(-dt * 9f)) }
            Mode.COASTING -> { speed -= speed * (1f - exp(-dt * 1.2f)) + sign(speed) * minOf(abs(speed), 0.04f * dt); u += speed * dt }
            Mode.RUNNING -> if (turning) { speed += (1f / drive.seconds - speed) * (1f - exp(-dt * 2.5f)); u += speed * dt } else u = slide(dt, u)
        }
        state = model.move(state, u, step)
        flowed += abs(u - before) * drive.seconds
        for (f in scene.flows) if (f.runs(u)) flows[f.id] = flowed(f.id) + abs(u - before) * drive.seconds
        for (s in struck) s.setValue(s.value * exp(-dt * 3.2f))
        listen(before, u)
        if (mode == Mode.HAND) {
            val notches = if (turning) 12f else 16f
            if (kotlin.math.floor(before * notches) != kotlin.math.floor(u * notches)) sounds.add(SceneSound.NOTCH)
            byHand += abs(u - before)
            if (!turning && abs(u - before) > 1e-5f && (u > 0.995f && before <= 0.995f || u < 0.005f && before >= 0.005f)) sounds.add(SceneSound.END)
            // he has moved it far enough to wonder what else moves
            if (!shown && byHand > (if (turning) 0.7f else 0.6f)) follow()
        }
    }

    private fun slide(dt: Float, u: Float): Float {
        if (rest > 0f) { rest -= dt; return u }
        val (from, to) = if (whole) listOf(0f, 1f) else scene.steps[step].play!!
        val goal = if (back) from else to
        val pace = dt / drive.seconds * (if (back) 1.8f else 1f)
        if (abs(goal - u) <= pace) { back = !back; rest = if (back) 1.3f else 0.6f; return goal }
        return u + sign(goal - u) * pace
    }

    companion object {
        /** So many steps the light takes at most, and how long it stays on each. */
        const val WAVES = 6
        private const val PACE = 0.42f
    }
}
