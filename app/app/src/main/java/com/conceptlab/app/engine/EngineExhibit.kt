package com.conceptlab.app.engine

import com.conceptlab.app.room.Exhibit
import com.conceptlab.app.room.Tuning
import com.conceptlab.app.room.Words
import com.conceptlab.app.room.Workshop
import com.conceptlab.app.room.named
import com.conceptlab.app.room.place
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.ModelComponent
import com.pico.spatial.core.ecs.PointLightComponent
import com.pico.spatial.core.math.Color4
import com.pico.spatial.core.math.Vector3
import dev.conceptlab.core.engine.Engine
import dev.conceptlab.core.engine.EngineMachine
import dev.conceptlab.core.engine.EngineShapes
import dev.conceptlab.core.engine.EngineSound
import dev.conceptlab.core.engine.Stroke
import dev.conceptlab.core.shape.Finish
import dev.conceptlab.core.shape.V3

/** The four-stroke engine. It runs when he picks it; then the player turns the wheel by hand or picks a stroke on the dial. */
class EngineExhibit(private val shop: Workshop, kit: EngineShapes.Kit) : Exhibit {
    val machine = EngineMachine()
    override val id = "engine"
    override val name = "Engine"
    override val size = 0.98f
    override val wide = 0.40f
    override val root = Entity().named("exhibit_engine")
    private val body = Entity().named("engine_body")

    private val movers: List<Workshop.Mover>
    private val quarters = Stroke.entries.map { shop.own(Finish.ENAMEL, EngineShapes.COLOURS[it.ordinal]) }

    private val rim = shop.own(Finish.GOLD, smooth = true)
    private val knobs = shop.own(Finish.ENAMEL, 0xB3261E)
    private var clock = 0f
    private val gas = shop.shining(false)
    private val column = Entity().named("gas")
    private val inside = shop.own(Finish.LIGHT)
    private val fresh = shop.own(Finish.LIGHT, 0x4FB4FF).also { it.setEmissiveColor(Workshop.colour(0x2A6FB0)) }
    private val burnt = shop.own(Finish.ENAMEL, 0x8D8781)
    private val molecules = List(Engine.MOLECULES) { Entity().named("molecule_$it") }
    private val wearing = IntArray(Engine.MOLECULES) { -1 }
    private val flash = shop.blaze()
    private val blaze = shop.blaze()
    private val fire = PointLightComponent(Color4(1f, 0.62f, 0.26f, 1f), 0f, 0.7f)
    private var drawn = Float.NaN
    private var wasLit = true

    init {
        root.addChild(body)
        body.place(Vector3(0f, EngineShapes.AXIS_Y, EngineShapes.AXIS_Z))
        movers = shop.assemble(kit.parts, body, mapOf("rim" to rim, "knobs" to knobs))
        for (s in Stroke.entries) {
            val e = Entity().named("dial_${s.name.lowercase()}")
            e.addChild(shop.part("quarter_${s.ordinal}", kit.quarters[s.ordinal], quarters[s.ordinal]))
            val x = if (s.ordinal < 2) 0.024f else -0.024f
            val y = if (s == Stroke.INTAKE || s == Stroke.EXHAUST) 0.024f else -0.024f
            val at = EngineShapes.DIAL.at(V3(x, y, 0.004f))
            shop.touchable(e, Vector3(0.046f, 0.032f, 0.044f), Vector3(at.x, at.y, at.z), hover = true)
            body.addChild(e)
        }
        val touch = Entity().named("engine_touch")
        shop.touchable(touch, Vector3(0.31f, 0.44f, 0.10f), Vector3(0f, 0.13f, -0.085f))
        body.addChild(touch)

        column.components.set(ModelComponent(shop.mesh(kit.column, "gas_column"), gas))
        body.addChild(column)
        body.addChild(Entity().named("gas_gable").also { it.components.set(ModelComponent(shop.mesh(kit.gable, "gas_gable"), gas)) })
        val ball = shop.mesh(kit.molecule, "molecule")
        for (e in molecules) { shop.dress(e, ball, inside, shadow = false); body.addChild(e) }
        body.addChild(blaze.first)
        body.addChild(flash.first)
        body.addChild(Entity().named("fire").also { it.components.set(fire); it.place(Vector3(0f, Engine.DECK - 0.012f, 0.045f)) })
        tick(0f)
    }

    override fun tick(dt: Float) {
        if (!Tuning.held(machine.stroke.name, Engine.turn(machine.angle))) machine.advance(dt)
        for (s in machine.drainSounds()) shop.play(when (s) {
            EngineSound.VALVE -> "valve"
            EngineSound.SPARK -> "spark"
            EngineSound.FIRE -> "fire"
            EngineSound.STOP -> "stop"
            EngineSound.START -> "start"
        })
        clock += dt
        // cold, the wheel asks to be turned
        val ask = if (!machine.started && machine.mode != EngineMachine.Mode.HAND) Workshop.asks(clock) else 0f
        rim.setEmissiveColor(Workshop.glowing(0xFFC060, 0.40f * ask))
        knobs.setEmissiveColor(Workshop.glowing(0xFF4030, 0.02f + 0.8f * ask))
        val a = machine.angle
        if (a == drawn && machine.started == wasLit) return
        drawn = a; wasLit = machine.started
        for (m in movers) m.entity.place(m.pose(a))
        paintGas(a)
        for (s in Stroke.entries) {
            val on = s == machine.stroke
            quarters[s.ordinal].setEmissiveColor(Workshop.colour(EngineShapes.COLOURS[s.ordinal]).let { Color4(it.red * (if (on) 0.55f else 0.03f), it.green * (if (on) 0.55f else 0.03f), it.blue * (if (on) 0.55f else 0.03f), 1f) })
        }
    }

    private fun paintGas(a: Float) {
        val g = Engine.gas(a, machine.started)
        val c = Workshop.colour(g.rgb)
        val crown = Engine.crown(a)
        column.place(Vector3(0f, crown, 0f), scale = Vector3(1f, Engine.DECK - crown, 1f))
        gas.setBaseColor(Color4(c.red, c.green, c.blue, g.thick))
        val own = 0.45f + 0.62f * g.shine
        gas.setEmissiveColor(Color4(c.red * own, c.green * own, c.blue * own, 1f))
        inside.setBaseColor(Color4(c.red, c.green, c.blue, 1f))
        val k = 0.40f + 1.5f * g.shine
        inside.setEmissiveColor(Color4(c.red * k, c.green * k, c.blue * k, 1f))
        for (i in molecules.indices) {
            val at = Engine.molecule(i, a)
            molecules[i].enabled = at != null
            if (at == null) continue
            val (p, size) = at
            molecules[i].place(Vector3(p.x, p.y, p.z), scale = Vector3(size, size, size))
            // fresh on its way in, burnt on its way out, the colour of the moment in the cylinder
            val coat = if (p.y > Engine.roof(p.x) + 0.001f) (if (p.x < 0f) 0 else 2) else 1
            if (coat != wearing[i]) {
                wearing[i] = coat
                molecules[i].components.get(ModelComponent::class.java)?.let { m -> m.materials[0] = when (coat) { 0 -> fresh; 1 -> inside; else -> burnt } }
            }
        }
        val (run, bright) = if (machine.started) Engine.flame(a) else 0f to 0f
        flash.first.enabled = bright > 0.01f
        blaze.first.enabled = bright > 0.01f
        // a white heart that runs out from the plug, and an orange blaze around it
        val heart = 0.05f + 0.17f * run
        val y = Engine.roof(0f) - 0.006f - 0.016f * run
        flash.first.place(Vector3(0f, y, 0.016f), scale = Vector3(heart * 1.25f, heart, 1f))
        flash.second.setBaseColor(Color4(1f, 0.9f, 0.7f, (1.6f * bright).coerceAtMost(1f)))
        flash.second.setEmissiveColor(Color4(4.4f * bright, 3.0f * bright, 1.3f * bright, 1f))
        val around = 0.10f + 0.46f * run
        blaze.first.place(Vector3(0f, y, 0.014f), scale = Vector3(around * 1.2f, around, 1f))
        blaze.second.setBaseColor(Color4(1f, 0.35f, 0.06f, 0.62f * bright))
        blaze.second.setEmissiveColor(Color4(1.7f * bright, 0.42f * bright, 0.05f * bright, 1f))
        fire.intensity = 700f * bright
    }

    override fun tap(part: Entity?) {
        val name = part?.getName().orEmpty()
        val stroke = Stroke.entries.firstOrNull { name == "dial_${it.name.lowercase()}" }
        if (stroke != null) machine.goTo(stroke) else if (!machine.started) machine.push() else machine.runOrStop()
    }

    override fun take(part: Entity?) = part?.getName()?.startsWith("dial_") != true

    override fun takenAt(x: Float, y: Float) { gripX = x; gripY = y - EngineShapes.AXIS_Y; machine.grab(gripX, gripY) }
    private var gripX = 0f
    private var gripY = 0f
    override fun drag(x: Float, y: Float, z: Float) = machine.pull(gripX + x, gripY + y)
    override fun letGo() = machine.letGo()

    override val controls get() = if (!machine.started) emptyList() else listOf((if (machine.mode == EngineMachine.Mode.RUNNING) "Stop it" else "Let it run") to { machine.runOrStop() })

    override val words get() = when {
        machine.lively -> Words("A petrol engine", "It runs in four strokes, over and over. Only one of the four pushes: the one with the fire.", "Take the big wheel, or touch a colour")
        !machine.started && machine.fresh -> Words("Stopped", "Nothing burns, so nothing moves. It needs a hand to begin again.", "Turn the big wheel")
        machine.since < 4.5f && machine.mode == EngineMachine.Mode.RUNNING -> Words("It runs", "The fire turns the wheel now. The heavy wheel carries the piston through the three strokes that give nothing.")
        !machine.started -> strokes().copy(hint = "Keep turning")
        else -> strokes().let { if (machine.fresh || machine.angle < 1500f) it.copy(hint = "Turn the wheel, or touch a colour on the dial") else it }
    }

    private fun strokes() = when (machine.stroke) {
        Stroke.INTAKE -> Words("1  Intake", "The piston goes down and draws fresh fuel and air in past the open left valve.")
        Stroke.COMPRESSION -> Words("2  Compression", "The left valve shuts and the rising piston squeezes the mixture into the small space at the top.")
        Stroke.POWER -> Words("3  Power", "A spark lights it. The hot gas pushes the piston down: only this stroke gives work.")
        Stroke.EXHAUST -> Words("4  Exhaust", "The right valve opens and the rising piston pushes the burnt gas out.")
    }

    override val dusk get() = 0.14f + 0.62f * (if (machine.started) Engine.flame(machine.angle).second else 0f)
    override fun taken() { machine.show(); drawn = Float.NaN; tick(0f) }
    override fun rest() { machine.reset(); drawn = Float.NaN; tick(0f) }
}
