package dev.conceptlab.core.scene

import dev.conceptlab.core.shape.V3
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.sign

/** A scene as the player handles it: it shows itself, follows his hand on any wheel or on the slide, and goes from step to step. Millimetres. */
class ScenePlayer(val model: SceneModel) {
    enum class Mode { RUNNING, HAND, COASTING }

    private val scene = model.scene
    private val drive = scene.drive
    private val turning = drive.kind == DriveKind.TURN

    var state = model.start(); private set
    var mode = Mode.RUNNING; private set
    val step get() = state.step

    /** Seconds in this step: what is named in it shines at first. */
    var time = 0f; private set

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

    fun reset() { state = model.start(); mode = Mode.RUNNING; time = 0f; fresh = true; speed = 0f; back = false; rest = 0f; taken = null }

    fun go(to: Int) {
        if (to !in scene.steps.indices || to == step) return
        state = SceneState(state.u, to, state.angles)
        time = 0f; back = true; rest = 0f // a sliding drive goes to the start of its stretch first
        if (mode == Mode.COASTING) mode = Mode.RUNNING
    }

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
        var u = state.u
        when (mode) {
            Mode.HAND -> { u += (wanted - u) * (1f - exp(-dt * 18f)); handSpeed += ((u - state.u) / dt - handSpeed) * (1f - exp(-dt * 9f)) }
            Mode.COASTING -> { speed -= speed * (1f - exp(-dt * 1.2f)) + sign(speed) * minOf(abs(speed), 0.04f * dt); u += speed * dt }
            Mode.RUNNING -> if (turning) { speed += (1f / drive.seconds - speed) * (1f - exp(-dt * 2.5f)); u += speed * dt } else u = slide(dt, u)
        }
        state = model.move(state, u, step)
    }

    private fun slide(dt: Float, u: Float): Float {
        if (rest > 0f) { rest -= dt; return u }
        val (from, to) = scene.steps[step].play!!
        val goal = if (back) from else to
        val pace = dt / drive.seconds * (if (back) 1.8f else 1f)
        if (abs(goal - u) <= pace) { back = !back; rest = if (back) 1.3f else 0.6f; return goal }
        return u + sign(goal - u) * pace
    }
}
