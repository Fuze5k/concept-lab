package com.conceptlab.app.watch

import com.conceptlab.app.room.Exhibit
import com.conceptlab.app.room.Tuning
import com.conceptlab.app.room.Words
import com.conceptlab.app.room.Workshop
import com.conceptlab.app.room.named
import com.conceptlab.app.room.place
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.PointLightComponent
import com.pico.spatial.core.ecs.resource.PhysicallyBasedMaterial
import com.pico.spatial.core.math.Color4
import com.pico.spatial.core.math.Vector3
import dev.conceptlab.core.shape.Finish
import dev.conceptlab.core.shape.Mesh
import dev.conceptlab.core.shape.P2
import dev.conceptlab.core.shape.Pose
import dev.conceptlab.core.shape.V3
import dev.conceptlab.core.watch.Arbor
import dev.conceptlab.core.watch.Watch
import dev.conceptlab.core.watch.WatchMachine
import dev.conceptlab.core.watch.WatchMachine.Phase
import dev.conceptlab.core.watch.WatchShapes
import dev.conceptlab.core.watch.WatchSound
import kotlin.math.exp
import kotlin.math.sin

/** The inside of a watch: wind it with the key, see it come to life, hold the balance and time stands still. */
class WatchExhibit(private val shop: Workshop, kit: WatchShapes.Kit) : Exhibit {
    val machine = WatchMachine()
    override val id = "watch"
    override val name = "Watch"
    override val size = 1.5f
    override val wide = 0.38f
    override val root = Entity().named("exhibit_watch")
    private val body = Entity().named("watch_body")

    private val arbors = Arbor.entries.associateWith { Entity().named("arbor_${it.name.lowercase()}") }

    /** Wheels that shine up when the light passes them have metal of their own. */
    private val shining = HashMap<Arbor, PhysicallyBasedMaterial>()
    private val rubies = shop.own(Finish.ENAMEL, WatchShapes.RUBY).also { it.setRoughness(0.12f) }
    private val stones = shop.own(Finish.ENAMEL, WatchShapes.RUBY).also { it.setRoughness(0.12f) }
    private val gold = shop.own(Finish.GOLD)
    private val coils: List<Entity>
    private val hairs: List<Entity>
    private val blue = shop.own(Finish.BLUED, SPRING)
    private val spark = shop.blaze()
    private val lamp = PointLightComponent(Color4(1f, 0.74f, 0.38f, 1f), 0f, 0.5f)
    private val lampAt = Entity().named("watch_lamp")
    private var flash = 0f
    private var clock = 0f

    init {
        root.addChild(body)
        body.place(Vector3(0f, WatchShapes.SLAB, 0f))
        for ((arbor, pieces) in kit.parts) {
            for (p in pieces) {
                val glows = arbor in PATH && p.finish == GLOWS[arbor]
                val coat = when {
                    p.name == "stones" || p.name == "pin" -> stones
                    p.rgb == WatchShapes.RUBY -> rubies
                    p.name == "key" -> gold
                    glows -> shining.getOrPut(arbor) { shop.own(p.finish) }
                    p.rgb != p.finish.rgb -> shop.own(p.finish, p.rgb)
                    else -> shop.of(p.finish)
                }
                arbors.getValue(arbor).addChild(shop.part("watch_${p.name}", p.mesh, coat, Workshop.tileOf(p.finish)))
            }
            body.addChild(arbors.getValue(arbor))
        }
        fun states(meshes: List<Mesh>, at: P2, name: String) = meshes.mapIndexed { i, m -> shop.part("${name}_$i", m, blue).also { it.place(Vector3(at.a, at.b, 0f)); it.enabled = false; body.addChild(it) } }
        coils = states(kit.coils, Watch.BARREL, "mainspring")
        hairs = states(kit.hairs, Watch.BALANCE, "hairspring")

        fun touch(name: String, at: P2, z: Float, size: Vector3, hover: Boolean) = Entity().named(name).also { shop.touchable(it, size, Vector3(at.a, at.b, z), hover); body.addChild(it) }
        touch("watch_key", Watch.BARREL, 0.018f, Vector3(0.145f, 0.145f, 0.064f), true)
        touch("watch_balance", Watch.BALANCE, 0.012f, Vector3(0.132f, 0.132f, 0.046f), true)
        touch("watch_touch", P2(0f, 0.15f), -0.045f, Vector3(0.40f, 0.30f, 0.02f), false)
        body.addChild(spark.first)
        lampAt.components.set(lamp)
        body.addChild(lampAt)
        rest()
    }

    override fun taken() { machine.show(); draw() }

    override fun tick(dt: Float) {
        clock += dt
        if (!Tuning.held(machine.phase.name, if (machine.phase == Phase.GLOW) machine.glow else machine.wound)) machine.advance(dt)
        for (s in machine.drainSounds()) {
            if (s == WatchSound.TICK || s == WatchSound.TOCK) flash = 1f
            if (s == WatchSound.GLOW) glowed = -1
            shop.play(NAMES.getValue(s))
        }
        flash *= exp(-dt * 7f)
        draw()
    }

    private var glowed = 5
    private var coil = -1
    private var hair = -1

    private fun draw() {
        val m = machine
        for ((a, e) in arbors) if (a != Arbor.STILL) e.place(WatchShapes.place(a, m))
        WatchShapes.coil(m.wound).let { i -> if (i != coil) { if (coil >= 0) coils[coil].enabled = false; coils[i].enabled = true; coil = i } }
        WatchShapes.hair(m.balance).let { i -> if (i != hair) { if (hair >= 0) hairs[hair].enabled = false; hairs[i].enabled = true; hair = i } }

        // the light goes the way the force goes: spring, wheels, fork, balance
        for ((i, a) in PATH.withIndex()) shining[a]?.let { coat ->
            val k = m.lit(i) * 0.9f
            coat.setEmissiveColor(Color4(1.0f * k, 0.62f * k, 0.18f * k, 1f))
            if (m.phase == Phase.GLOW && m.lit(i) > 0.3f && i > glowed) { glowed = i; if (i < 5) shop.play("chime$i") }
        }
        val pull = m.wound / WatchMachine.FULL
        blue.setEmissiveColor(Color4(0.004f + 0.012f * pull, 0.012f + 0.045f * pull, 0.05f + 0.20f * pull, 1f))
        // asleep, the key asks to be turned
        gold.setEmissiveColor(Workshop.glowing(0xFFC060, if (m.phase == Phase.SLACK) 0.45f * Workshop.asks(clock) else 0f))
        val held = if (m.phase == Phase.HELD) 0.85f + 0.15f * sin(clock * 3f) else 0f
        val k = 0.10f + 1.1f * flash + 0.9f * held
        stones.setEmissiveColor(Color4(0.62f * k, 0.03f * k, 0.07f * k, 1f))
        rubies.setEmissiveColor(Color4(0.10f, 0.004f, 0.012f, 1f))

        val running = m.phase == Phase.GLOW && m.glow < 2.45f
        spark.first.enabled = running
        lamp.intensity = if (running) 110f else 0f
        if (running) {
            val s = ((m.glow - 0.15f) / 0.34f).coerceIn(0f, PLACES.size - 1.001f)
            val i = s.toInt()
            val t = (s - i).let { it * it * (3 - 2 * it) }
            val at = PLACES[i].let { a -> PLACES[i + 1].let { b -> V3(a.a + (b.a - a.a) * t, a.b + (b.b - a.b) * t, 0.044f) } }
            val bright = (m.glow / 0.2f).coerceAtMost(1f) * ((2.45f - m.glow) / 0.5f).coerceIn(0f, 1f)
            spark.first.place(Pose(at, scale = V3(0.13f, 0.13f, 1f)))
            spark.second.setBaseColor(Color4(1f, 0.80f, 0.45f, 0.8f * bright))
            spark.second.setEmissiveColor(Color4(2.6f * bright, 1.7f * bright, 0.7f * bright, 1f))
            lampAt.place(Vector3(at.x, at.y, 0.07f))
        }
    }

    override fun tap(part: Entity?) {
        when (part?.getName()) { "watch_key" -> machine.windOnce(); "watch_balance" -> if (machine.running) machine.holdOrFree() else machine.windOnce() }
    }

    private var hand = ""
    override fun take(part: Entity?): Boolean { hand = part?.getName().orEmpty(); return hand == "watch_key" || (hand == "watch_balance" && machine.running) }
    override fun takenAt(x: Float, y: Float) { grip = P2(x, y - WatchShapes.SLAB); if (hand == "watch_key") machine.grabKey(grip.a, grip.b) else machine.grabBalance(grip.a, grip.b) }
    private var grip = P2(0f, 0f)
    override fun drag(x: Float, y: Float, z: Float) = machine.pull(grip.a + x, grip.b + y)
    override fun letGo() = machine.letGo()

    override val words: Words?
        get() = when (machine.phase) {
            Phase.SLACK -> Words("It has run down", "The spring is slack, so nothing moves.", "Wind the gold key clockwise")
            Phase.WINDING -> Words("You wind it", "The blue spring wraps tight around its axle. It wants to unwind again, and that is all the power a watch has.", "A little more")
            Phase.GLOW -> null
            Phase.BEATING -> if (machine.showing || machine.wound < WatchMachine.LEFT) Words("A watch from inside", "The blue spring drives the wheels, and the swinging wheel lets them go on one tooth at a time. The spring is nearly empty.", "Wind the gold key clockwise")
                else Words("It ticks", "Each swing lets one tooth slip past the red stones: a tick. The tooth gives the wheel a push in return. A real watch ticks faster, 5 to 8 times a second.", "Hold the swinging wheel")
            Phase.HELD -> Words("Time stands still", "The spring still pushes, but a tooth rests on a red stone. Only the swing of this wheel lets it go.", "Turn it slowly, or let go")
        }

    override val dusk get() = when (machine.phase) { Phase.GLOW -> 0.95f; Phase.HELD -> 0.62f; else -> 0f }
    override fun rest() { machine.reset(); machine.wake(); draw() }

    private companion object {
        const val SPRING = 0x2C4F9E
        val PATH = listOf(Arbor.BARREL, Arbor.SECOND, Arbor.THIRD, Arbor.ESCAPE, Arbor.FORK, Arbor.BALANCE)
        val GLOWS = mapOf(Arbor.BARREL to Finish.BRASS, Arbor.SECOND to Finish.GOLD, Arbor.THIRD to Finish.GOLD, Arbor.ESCAPE to Finish.STEEL, Arbor.FORK to Finish.STEEL, Arbor.BALANCE to Finish.GOLD)
        val PLACES = listOf(Watch.BARREL, Watch.SECOND, Watch.THIRD, Watch.ESCAPE, Watch.FORK, Watch.BALANCE)
        val NAMES = mapOf(WatchSound.CLICK to "click", WatchSound.FULL to "stop", WatchSound.GLOW to "wake", WatchSound.START to "alive", WatchSound.TICK to "tick", WatchSound.TOCK to "tock", WatchSound.HUSH to "hush")
    }
}
