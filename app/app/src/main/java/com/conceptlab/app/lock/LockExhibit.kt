package com.conceptlab.app.lock

import com.conceptlab.app.room.Exhibit
import com.conceptlab.app.room.Tuning
import com.conceptlab.app.room.Words
import com.conceptlab.app.room.Workshop
import com.conceptlab.app.room.named
import com.conceptlab.app.room.place
import com.conceptlab.app.room.sdk
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.PointLightComponent
import com.pico.spatial.core.math.Color4
import com.pico.spatial.core.math.Vector3
import dev.conceptlab.core.lock.KeyId
import dev.conceptlab.core.lock.Lock
import dev.conceptlab.core.lock.LockMachine
import dev.conceptlab.core.lock.LockShapes
import dev.conceptlab.core.lock.LockSound
import dev.conceptlab.core.lock.Phase
import dev.conceptlab.core.shape.Finish
import dev.conceptlab.core.shape.Mesh
import dev.conceptlab.core.shape.Pose
import dev.conceptlab.core.shape.Q
import dev.conceptlab.core.shape.V3
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sin

/** The lock: builds every entity once, then [tick] copies the machine's state onto them. Main thread only. */
class LockExhibit(private val shop: Workshop, cut: Map<String, Mesh>) : Exhibit {
    val machine = LockMachine()
    override val id = "lock"
    override val name = "Lock"
    override val size = 1.10f
    override val wide = 0.66f
    override val root = Entity().named("exhibit_lock")

    /** Everything is measured from the axis of the plug; the root is the underside of the plate. */
    private val body = Entity().named("lock_body")
    private val plug = Entity().named("plug_pivot")
    private val pins = List(5) { Entity().named("pin_$it") }
    private val splits = List(5) { shop.own(Finish.BRASS).also { m -> m.setRoughness(0.32f); m.setMetallic(0.85f) } }
    private val drivers = List(5) { Entity().named("driver_$it") }
    private val springs = List(5) { Entity().named("spring_$it") }
    private val keys = KeyId.entries.associateWith { Entity().named("key_${it.name.lowercase()}") }
    private val metals = KeyId.entries.associateWith { shop.own(if (it == KeyId.GOLD) Finish.GOLD else Finish.NICKEL) }
    private var staged = false
    private val keyOf = keys.entries.associate { (k, e) -> e.id to k }
    private val bolt = shop.part("bolt", cut.getValue("bolt"), Finish.STEEL)
    private val door = Entity().named("door")
    private val stone = shop.own(Finish.ENAMEL, 0xE0152F)
    private val stoneEntity = shop.part("stone", cut.getValue("stone"), stone)
    private val inside = PointLightComponent(Color4(1f, 0.70f, 0.42f, 1f), 0f, 0.5f)

    private val edgeLight = shop.own(Finish.LIGHT)
    private val edge = shop.part("edge_light", cut.getValue("edge_light"), edgeLight)
    private val halo = shop.glow(true)
    private val spark = shop.glow(false)
    private val shine = shop.glow(false)
    private val warmth = PointLightComponent(Color4(1f, 0.72f, 0.36f, 1f), 0f, 0.6f)
    private var settled = 0f
    private var clock = 0f

    init {
        root.addChild(body)
        body.place(Vector3(0f, -LockShapes.PLATE_BOTTOM, 0f))
        for ((name, f) in listOf(
            "plate" to Finish.WOOD, "plate_trim" to Finish.BRASS, "foot" to Finish.BRASS, "rail" to Finish.BRASS, "housing" to Finish.BRONZE, "housing_cut" to Finish.BRONZE_CUT,
            "cabinet" to Finish.WOOD, "bolt_guides" to Finish.BRASS, "stone_stand" to Finish.BRASS,
        )) body.addChild(shop.part(name, cut.getValue(name), f))
        plug.addChild(shop.part("plug", cut.getValue("plug"), Finish.BRASS))
        plug.addChild(shop.part("plug_cut", cut.getValue("plug_cut"), Finish.BLUED))
        plug.addChild(shop.part("keyway", cut.getValue("keyway"), Finish.SHADOW))
        plug.addChild(shop.part("tail", cut.getValue("tail"), Finish.STEEL))
        body.addChild(plug)
        body.addChild(bolt)
        door.addChild(shop.part("door_leaf", cut.getValue("door_leaf"), shop.own(Finish.ENAMEL, 0x2F7378)))
        door.addChild(shop.part("door_trim", cut.getValue("door_trim"), Finish.BRASS))
        body.addChild(door)
        body.addChild(stoneEntity)
        for (i in 0..4) {
            pins[i].addChild(shop.part("lower_$i", cut.getValue("lower_$i"), Finish.COPPER))
            pins[i].addChild(shop.part("split_$i", cut.getValue("split_$i"), splits[i]))
            plug.addChild(pins[i])
        }
        val driver = shop.mesh(cut.getValue("driver"), "driver")
        val spring = shop.mesh(cut.getValue("spring"), "spring")
        for (i in 0..4) {
            shop.dress(drivers[i], driver, shop.of(Finish.STEEL))
            shop.dress(springs[i], spring, shop.of(Finish.WIRE))
            body.addChild(drivers[i])
            body.addChild(springs[i])
        }
        for ((k, e) in keys) {
            e.addChild(shop.part("key_metal_${k.ordinal}", cut.getValue("key_metal_${k.ordinal}"), metals.getValue(k)))
            e.addChild(shop.part("key_groove_${k.ordinal}", cut.getValue("key_groove"), Finish.SHADOW))
            shop.touchable(e, Vector3(0.36f, 0.115f, 0.05f), Vector3(0.065f, -0.005f, 0f), hover = true)
            body.addChild(e)
        }
        val touch = Entity().named("lock_touch")
        shop.touchable(touch, Vector3(0.44f, 0.26f, 0.12f), Vector3(-0.11f, 0.0f, -0.02f))
        body.addChild(touch)

        for (e in listOf(edge, halo.first, spark.first, shine.first)) body.addChild(e)
        for ((light, at) in listOf(warmth to Vector3(0f, Lock.EDGE, 0.06f), inside to Vector3(LockShapes.STONE.x + 0.01f, 0.050f, 0.004f))) {
            body.addChild(Entity().named("lamp").also { it.components.set(light); it.place(at) })
        }
        tick(0f)
    }

    private fun keyAt(e: Entity?): KeyId? {
        var at = e
        while (at != null) { keyOf[at.id]?.let { return it }; at = at.getParent() }
        return null
    }

    override fun tap(part: Entity?) = machine.tap(keyAt(part))

    override fun take(part: Entity?): Boolean {
        val k = keyAt(part)
        return machine.phase in listOf(Phase.LINING_UP, Phase.READY, Phase.STUCK) && (k == null || k == machine.key)
    }

    /** Down or towards the player opens it: 12 cm are the whole turn. */
    override fun drag(x: Float, y: Float, z: Float) = machine.turnByHand((abs(x) * 0.5f - y + z * 0.5f) / 0.12f * LockMachine.OPEN_TURN)

    override fun letGo() = machine.letGo()

    override val words: Words?
        get() = if (machine.showing) Words("A pin tumbler lock", "The whole of it first: a key goes in and turns, the bolt comes down, the door is free.") else when (machine.phase) {
            Phase.REFUSED, Phase.STUCK -> Words("It will not turn", "This key lifts the pins to the wrong heights. Some of them stick out and hold it fast.")
            Phase.LINING_UP -> null
            Phase.READY -> Words("Now turn it", "Every pin is cut in two, and now all the cuts stand in one line. Nothing holds it any more.", "Drag the head of the key down")
            Phase.TURNING -> Words("It turns", "No pin sticks out any more. Turning it pulls the bolt out of the door.")
            Phase.OPEN -> Words("Open", "The right key is the one that lines up all five cuts. Any other leaves at least one pin in the way.")
            else -> Words("Your turn", "Five pins, each cut in two, keep it from turning. Two keys: why does only one open it?", "Pick a key")
        }

    override val dusk get() = if (machine.showing) 0f else when (machine.phase) { Phase.LINING_UP -> 1f; Phase.READY -> 0.8f; Phase.TURNING -> 0.55f; Phase.OPEN -> 0.30f; else -> 0f }

    override fun taken() { staged = true; settled = 0f; machine.show() }
    override fun rest() { staged = false; machine.reset(); settled = 0f; tick(0f) }

    override fun tick(dt: Float) {
        clock += dt
        if (!Tuning.held(machine.phase.name, machine.time)) machine.advance(dt)
        // the keys ask to be taken, one after the other
        for ((k, m) in metals) m.setEmissiveColor(Workshop.glowing(if (k == KeyId.GOLD) 0xFFC060 else 0xDDE6F0, if (staged && machine.phase == Phase.WAITING) 0.30f * Workshop.asks(clock + k.ordinal * 1.2f) else 0f))
        val m = machine
        // nothing but the hanging keys moves once a resting phase has settled: leave the rest of the scene alone
        val resting = m.phase == Phase.WAITING || (m.phase == Phase.STUCK && m.turn == 0f)
        settled = if (resting) settled + dt else 0f
        if (settled > 3f) {
            for ((k, e) in keys) if (m.key != k) placeKey(k, e)
            return
        }
        plug.place(Pose(turn = Q.x(m.turn)))
        for (i in 0..4) {
            val x = Lock.PIN_X[i]
            pins[i].place(Vector3(x, m.foot[i], 0f))
            val low = m.driverFoot(i)
            drivers[i].place(Vector3(x, low, 0f))
            val from = low + Lock.DRIVER_LENGTH
            springs[i].place(Vector3(x, from, 0f), scale = Vector3(1f, (Lock.CHAMBER_TOP - from) / LockShapes.SPRING_LENGTH, 1f))
            paintSplit(i)
        }
        for ((k, e) in keys) placeKey(k, e)
        bolt.place(Vector3(0f, LockShapes.boltHeight(m.turn), 0f))
        door.place(Pose(V3(LockShapes.CAB_LEFT, LockShapes.DOOR_Y, LockShapes.DOOR_Z), Q.y(-LockShapes.DOOR_SWING * m.door)))
        paintStone()
        paintEdge()
        for (s in m.drainSounds()) shop.play(when (s) {
            is LockSound.Pin -> "pin${s.step}"
            is LockSound.Chime -> "chime${s.step}"
            LockSound.Refuse -> "refuse"
            LockSound.Turn -> "turn"
            LockSound.Lift -> "lift"
            LockSound.Door -> "door"
        })
    }

    private fun paintStone() {
        val open = machine.door.coerceIn(0f, 1f)
        stoneEntity.enabled = open > 0.01f
        inside.intensity = 300f * open
        stoneEntity.place(Pose(LockShapes.STONE + V3(0f, 0.004f * sin(clock * 1.7f) * open, 0f), Q.y(clock * 28f)))
        stone.setEmissiveColor(Color4(0.55f * open, 0.03f * open, 0.05f * open, 1f))
        shine.first.enabled = open > 0.01f
        shine.first.place((LockShapes.STONE + V3(0f, 0f, 0.036f)).sdk(), scale = Vector3(0.24f, 0.24f, 1f))
        shine.second.setBaseColor(Color4(1f, 0.52f, 0.36f, 0.42f * open))
    }

    private fun paintSplit(i: Int) {
        val m = machine
        val at = i + 0.75f
        // the light has reached this pin on its way along the edge
        val turned = m.turn.coerceAtLeast(0f) / LockMachine.OPEN_TURN
        val reached = ((m.line * 5.4f - at) * 3f).coerceIn(0f, 1f) * m.lineLight * (1f - 0.86f * turned)
        val near = m.onEdge(i)
        val flash = if (m.phase == Phase.LINING_UP) exp(-6f * abs(m.line * 5.4f - at)) else 0f
        val red = m.alarm * (1f - near)
        val calm = 1f - red
        splits[i].setBaseColor(Color4(0.95f * calm + 0.25f * red, (0.66f + 0.06f * near) * calm, 0.40f * calm, 1f))
        splits[i].setEmissiveColor(Color4(
            0.10f * calm + 1.10f * red + 1.5f * reached + 2f * flash + 0.20f * near,
            0.07f * calm + 0.010f * red + 0.88f * reached + 1.6f * flash + 0.13f * near,
            0.04f * calm + 0.005f * red + 0.26f * reached + 0.9f * flash + 0.04f * near, 1f,
        ))
    }

    private fun paintEdge() {
        val m = machine
        val w = LockShapes.WINDOW_WIDTH * m.line.coerceAtLeast(0.001f)
        val right = LockShapes.WINDOW_MIDDLE + LockShapes.WINDOW_WIDTH / 2
        val on = m.lineLight > 0.01f && m.line > 0.01f
        edge.enabled = on
        halo.first.enabled = on
        spark.first.enabled = on && m.phase == Phase.LINING_UP
        warmth.intensity = WARM_LIGHT * m.lineLight * m.line
        if (!on) return
        val breath = 1f + 0.06f * sin(clock * 3f)
        edge.place(Vector3(right - w / 2, Lock.EDGE - 0.0008f, 0.0112f), scale = Vector3(w, 0.0026f, 0.0026f))
        halo.first.place(Vector3(right - w / 2, Lock.EDGE - 0.0008f, 0.0140f), scale = Vector3(w * 1.14f, 0.170f * breath, 1f))
        // the head of the light: brightest while it runs, gone soon after it arrives
        val run = (1f - ((m.time - LockMachine.LIGHT) / 0.45f).coerceIn(0f, 1f)) * m.lineLight
        val size = 0.26f * (0.55f + 0.45f * run)
        spark.first.place(Vector3(right - w, Lock.EDGE - 0.0008f, 0.0160f), scale = Vector3(size * 1.3f, size, 1f))
        spark.second.setBaseColor(Color4(1f, 0.88f, 0.62f, run))
        edgeLight.setBaseColor(Color4(0f, 0f, 0f, 1f))
        edgeLight.setEmissiveColor(Color4(3.0f * m.lineLight, 2.1f * m.lineLight, 1.0f * m.lineLight, 1f))
        halo.second.setBaseColor(Color4(1f, 0.74f, 0.36f, 0.66f * m.lineLight))
    }

    private fun placeKey(k: KeyId, e: Entity) {
        val m = machine
        val held = m.key == k
        val sway = if (held) 0f else 1.6f * sin(clock * 1.3f + k.ordinal * 1.9f)
        val hang = Q.z(90f + sway)
        val hangAt = V3(LockShapes.HOOK_X[k.ordinal], LockShapes.RAIL_Y, LockShapes.HOOK_Z) - hang.turn(V3(Lock.BOW_HOLE + 0.013f, -0.006f, 0f))
        val a = m.away
        e.place(when {
            !held -> Pose(hangAt, hang)
            a <= 0f -> Pose(V3(m.slide, 0f, 0f), Q.x(m.turn))
            else -> {
                val lift = sin(a * PI.toFloat())
                val front = V3(LockMachine.OUT, 0f, 0f)
                Pose(front + (hangAt - front) * a + V3(0f, 0.03f * lift, 0.11f * lift), Q.z(90f * a) * Q.x(-18f * lift))
            }
        })
    }

    private companion object { const val WARM_LIGHT = 260f }
}
