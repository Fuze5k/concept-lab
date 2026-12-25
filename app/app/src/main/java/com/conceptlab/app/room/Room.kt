package com.conceptlab.app.room

import android.util.Log
import com.pico.spatial.core.ecs.DirectionalLightComponent
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.ModelComponent
import com.pico.spatial.core.ecs.SpotLightComponent
import com.pico.spatial.core.ecs.resource.BlendingMode
import com.pico.spatial.core.ecs.resource.MaterialCullingMode
import com.pico.spatial.core.ecs.resource.MeshResource
import com.pico.spatial.core.ecs.resource.UnlitMaterial
import com.pico.spatial.core.math.Color4
import com.pico.spatial.core.math.Vector3
import dev.conceptlab.core.shape.Finish
import dev.conceptlab.core.shape.Furniture
import dev.conceptlab.core.shape.Pose
import dev.conceptlab.core.shape.Q
import dev.conceptlab.core.shape.V3
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.exp
import kotlin.math.hypot

/**
 * The table in the room and the things on it. In the library they stand side by side as small models; the one that is picked grows to
 * its full size in the middle while the others go. Main thread only.
 */
class Room(val shop: Workshop) {
    val root = Entity().named("room")

    /** A thing with its place on the table. */
    private inner class Slot(val exhibit: Exhibit) {
        val holder = Entity().named("slot_${exhibit.id}")
        val pick = Entity().named("pick_${exhibit.id}")
        val base = Entity().named(BASE)
        var at = V3(0f, 0f, 0f)
        var scale = 0.001f
        var home = V3(0f, 0f, 0f)
        var small = SMALL
    }

    private val slots = ArrayList<Slot>()
    private val step = Entity().named("step_group")
    private val legs = Entity().named("legs_group")
    private val knob = shop.own(Finish.BRASS, smooth = true)

    /** Where the player has moved the table to: the middle of its top, in the room. */
    var table = V3(0f, TABLE_Y, TABLE_Z); private set

    /** How far the thing on stage is turned, in degrees, and how fast it still turns. */
    private var yaw = 0f
    private var spin = 0f
    private var yawGoal: Float? = null

    /** He has found out that a machine can be turned. */
    var turnedOnce = false; private set
    val exhibits: List<Exhibit> get() = slots.map { it.exhibit }

    /** The thing on stage, null in the library. */
    var shown: Exhibit? = null; private set

    private val keyLight = SpotLightComponent(Color4(1f, 0.90f, 0.76f, 1f), KEY_LIGHT, 4f, 26f, 50f, true)
    private val rimLight = DirectionalLightComponent(Color4(0.62f, 0.78f, 1f, 1f), RIM_LIGHT, false)
    private val dusk = UnlitMaterial.create(BlendingMode.TRANSPARENT).also {
        it.setBaseColor(Color4(0f, 0f, 0f, 0f)); it.setCullingMode(MaterialCullingMode.NONE); it.setDepthWrite(false)
    }
    private val duskEntity = Entity().named("dusk")
    private var dark = 0f

    /** A blink of the room that a film and its log can be laid together by. */
    private var blink = 0f

    init {
        root.addChild(shop.studio)
        root.addChild(shop.voice)
        root.addChild(shop.part("table_top", Furniture.top(), shop.own(Finish.ENAMEL, 0xCCC6BE).also { it.setRoughness(0.85f) }))
        root.addChild(shop.part("table_trim", Furniture.trim(), Finish.BRASS))
        step.addChild(shop.part("step", Furniture.step(), Finish.WOOD))
        step.addChild(shop.part("step_trim", Furniture.stepTrim(), Finish.BRASS))
        root.addChild(step)
        legs.addChild(shop.part("table_legs", Furniture.legs(TABLE_Y), shop.own(Finish.ENAMEL, 0xCCC6BE).also { it.setRoughness(0.85f) }))
        root.addChild(legs)
        val grip = Entity().named(KNOB)
        grip.addChild(shop.part("knob", Furniture.knob(), knob))
        grip.addChild(shop.part("knob_foot", Furniture.knobFoot(), Finish.WOOD))
        shop.touchable(grip, Vector3(0.080f, 0.085f, 0.080f), Vector3(0f, 0.036f, 0f), hover = true)
        grip.place(Furniture.KNOB.sdk())
        root.addChild(grip)
        stand()
        duskEntity.components.set(ModelComponent(MeshResource.createSphere(9f), dusk))
        root.addChild(duskEntity)
        val spot = Entity().named("key_light")
        spot.components.set(keyLight)
        aim(spot, V3(-0.62f, 1.22f, 0.86f), V3(0.02f, 0.12f, 0f))
        root.addChild(spot)
        val rim = Entity().named("rim_light")
        rim.components.set(rimLight)
        aim(rim, V3(0.9f, 0.9f, -0.9f), V3(0f, 0f, 0f))
        root.addChild(rim)
    }

    /**
     * The card stands close to the left of the machine, in the library above the middle. It folds away wholly: an invisible one would
     * still cut a hole into the dusk behind it.
     */
    class Card(private val entity: Entity) {
        private var size = 0f
        private var at = LIBRARY
        fun show(on: Boolean, beside: Exhibit?, table: V3, dt: Float) {
            val goal = if (beside == null) LIBRARY else V3(-(beside.wide * beside.size / 2 + 0.20f).coerceIn(0.36f, 0.50f), 0.46f, -0.12f)
            // it goes to another place folded
            val here = (goal - at).length() < 0.01f
            size += ((if (on && here) 1f else 0f) - size) * (1f - exp(-dt * 9f))
            if (!here && size < 0.05f) at = goal
            entity.enabled = size > 0.03f && Tuning.value("words", 1f) > 0f
            entity.place(Pose(table + at, Q.y(-44f * at.x), V3(size, size, 1f)))
        }
        private companion object { val LIBRARY = V3(0f, 0.60f, -0.22f) }
    }
    var cards: Map<String, Card> = emptyMap()

    /** The little plates in front of the things, one for each place. */
    var labels: List<Entity> = emptyList()

    fun add(e: Exhibit) {
        val s = Slot(e)
        s.holder.addChild(e.root)
        shop.touchable(s.pick, Vector3(e.wide + 0.02f, 0.46f, 0.30f), Vector3(0f, 0.23f, 0f), hover = false)
        s.holder.addChild(s.pick)
        // its wooden foot: on stage he can turn the whole thing by it
        shop.touchable(s.base, Vector3(e.wide + 0.01f, 0.032f, 0.275f), Vector3(0f, 0.014f, 0f), hover = false)
        s.base.enabled = false
        s.holder.addChild(s.base)
        root.addChild(s.holder)
        // the dome for new questions always stands last
        slots.add(if (slots.lastOrNull()?.exhibit?.id == ASK) slots.size - 1 else slots.size, s)
        range()
        s.at = s.home
        settle(0f)
    }

    fun remove(e: Exhibit) {
        val s = slots.firstOrNull { it.exhibit === e } ?: return
        if (shown === e) open(null)
        slots.remove(s)
        e.close()
        s.holder.destroy(true)
        range()
    }

    /**
     * What belongs to the app stands in front with the dome, what Claude designed on the step behind. Each row side by side with equal gaps
     * between the things, whatever their width, and as large as the row allows.
     */
    private fun range() {
        for (back in listOf(false, true)) {
            val row = slots.filter { (it.exhibit.note != null) == back }
            if (row.isEmpty()) continue
            val widths = row.map { it.exhibit.wide * it.exhibit.size }
            val long = if (back) 1.06f else 1.07f
            val small = ((long - 0.05f * (row.size - 1)) / widths.sum()).coerceIn(0.16f, if (back) SMALL else 0.35f)
            val gap = ((long - widths.sum() * small) / (row.size - 1).coerceAtLeast(1)).coerceIn(0.02f, if (back) 0.17f else 0.13f)
            var x = -(widths.sum() * small + gap * (row.size - 1)) / 2
            row.forEachIndexed { i, s ->
                val w = widths[i] * small
                s.small = small
                s.home = if (back) V3(x + w / 2, Furniture.STEP, BEHIND) else V3(x + w / 2, 0f, FRONT)
                x += w + gap
            }
        }
        Log.i(TAG, "shelf " + slots.joinToString(" ") { s -> "${s.exhibit.id}=%.3f,%.3f,%.3f".format(s.home.x, s.home.y + 0.07f, s.home.z) })
    }

    fun open(e: Exhibit?) {
        if (e === shown) return
        shown?.let { old -> old.letGo(); old.rest() }
        shown = e
        yaw = 0f; spin = 0f; yawGoal = null; hold = Hold.NONE
        if (e != null) met = true
        e?.taken()
        Log.i(TAG, "on stage: ${e?.id ?: "library"} size ${e?.size ?: SMALL}")
    }

    /** The exhibit this part belongs to. */
    fun owner(part: Entity?): Exhibit? {
        var at = part
        while (at != null) { val id = at.id; slots.firstOrNull { it.holder.id == id }?.let { return it.exhibit }; at = at.getParent() }
        return null
    }

    fun tap(part: Entity?) {
        val on = shown
        when {
            part?.getName() == KNOB -> Unit
            on == null -> owner(part)?.let(::open)
            // half round, to see its back, and round again
            part?.getName() == BASE -> { yawGoal = if (abs(yaw) > 90f) 0f else 180f; turnedOnce = true }
            else -> on.tap(part)
        }
    }

    // ---- the hand ----

    private enum class Hold { NONE, MACHINE, BASE, TABLE }
    private var hold = Hold.NONE
    private var from = V3(0f, 0f, 0f)
    private var start = 0f
    private var pulled = 0f

    /** He takes [part] at [at], a place in the room. False when nothing there can be taken. */
    fun grab(part: Entity?, at: V3): Boolean {
        val on = shown
        hold = when {
            part?.getName() == KNOB -> { from = table; Hold.TABLE }
            // pulled off the shelf, it comes
            on == null -> { owner(part)?.let(::open); Hold.NONE }
            part?.getName() == BASE && on.id != ASK -> { start = yaw; pulled = yaw; spin = 0f; yawGoal = null; turnedOnce = true; Hold.BASE }
            on.take(part) -> { (Q.y(-yaw).turn(at - table) * (1f / on.size)).let { on.takenAt(it.x, it.y) }; Hold.MACHINE }
            else -> Hold.NONE
        }
        return hold != Hold.NONE
    }

    /** [way]: how far his hand has gone since, in metres of the room. */
    fun pull(way: V3) {
        val on = shown
        when (hold) {
            Hold.TABLE -> { table = V3((from.x + way.x).coerceIn(-0.6f, 0.6f), (from.y + way.y).coerceIn(LOWEST, HIGHEST), (from.z + way.z).coerceIn(TABLE_Z - 0.6f, TABLE_Z + 0.35f)); stand() }
            // its front edge stays under his hand
            Hold.BASE -> if (on != null) pulled = start + Math.toDegrees((way.x / (on.wide * on.size / 2)).toDouble()).toFloat()
            Hold.MACHINE -> if (on != null) (Q.y(-yaw).turn(way) * (1f / on.size)).let { on.drag(it.x, it.y, it.z) }
            Hold.NONE -> Unit
        }
    }

    fun release() {
        if (hold == Hold.MACHINE) shown?.letGo()
        if (hold == Hold.TABLE) Log.i(TAG, "table at %.2f %.2f %.2f".format(table.x, table.y, table.z))
        hold = Hold.NONE
    }

    /** The table comes up a forearm below the eyes, whether he sits or stands; after that only he moves it. */
    fun suit(eyes: Float) {
        if (table.y != TABLE_Y || eyes !in 0.8f..2.2f) return
        table = V3(table.x, (eyes - BELOW_EYES).coerceIn(LOWEST, HIGHEST), table.z); stand()
        Log.i(TAG, "eyes at %.2f, table at %.2f".format(eyes, table.y))
    }

    /** Puts the table where it belongs; its legs reach the floor at every height. */
    private fun stand() {
        root.place(table.sdk())
        val long = (table.y - Furniture.LEG_TOP) / (TABLE_Y - Furniture.LEG_TOP)
        legs.place(Pose(V3(0f, Furniture.LEG_TOP * (long - 1f), 0f), scale = V3(1f, long, 1f)))
    }

    private fun turnRound(dt: Float) {
        val before = yaw
        val goal = yawGoal
        when {
            hold == Hold.BASE -> { yaw += (pulled - yaw) * (1f - exp(-dt * 16f)); if (dt > 0f) spin += ((yaw - before) / dt - spin) * (1f - exp(-dt * 9f)) }
            goal != null -> { yaw += (goal - yaw) * (1f - exp(-dt * 4.5f)); spin = 0f }
            else -> {
                yaw += spin * dt; spin *= exp(-dt * 3f)
                // nearly to the front or to the back: it comes to rest there
                if (abs(spin) < 12f) { spin = 0f; Math.round(yaw / 180f).let { n -> if (abs(yaw - n * 180f) < 9f) yawGoal = n * 180f } }
            }
        }
    }

    fun tick(seconds: Float) {
        Tuning.read()
        val dt = seconds * Tuning.value("speed", 1f)
        Tuning.once("open")?.let { id -> open(exhibits.firstOrNull { it.id == id }) }
        Tuning.once("tap")?.let { name -> slots.firstOrNull { it.exhibit === shown }?.let { tap(find(it.exhibit.root, name) ?: find(it.holder, name)) } }
        Tuning.once("mark")?.let { blink = 0.7f; Log.i(TAG, "mark") }
        turnRound(dt)
        for (s in slots) if (s.holder.enabled) { shop.quiet = s.exhibit !== shown; s.exhibit.tick(dt) }
        shop.quiet = false
        settle(dt)
        light(dt)
    }

    private fun find(e: Entity, name: String): Entity? {
        if (e.getName() == name) return e
        for (c in e.getChildren()) find(c, name)?.let { return it }
        return null
    }

    /** He has picked something before. */
    private var met = false
    private var idle = 0f
    private var up = 0f

    private fun settle(dt: Float) {
        val k = 1f - exp(-dt * 5.5f)
        idle += dt
        // the step sinks into the table while something is on stage
        up += ((if (shown == null) 1f else 0f) - up) * k
        step.enabled = up > 0.02f
        step.place(Pose(V3(0f, 0f, BEHIND), scale = V3(1f, up, 1f)))
        for ((i, s) in slots.withIndex()) {
            val on = s.exhibit === shown
            val goal = if (on) V3(0f, 0f, 0f) else s.home
            val size = if (on) s.exhibit.size else if (shown == null) s.small * s.exhibit.size else 0f
            s.at = s.at + (goal - s.at) * k
            s.scale += (size - s.scale) * k
            s.holder.enabled = s.scale > 0.01f
            s.pick.enabled = shown == null
            s.base.enabled = on && s.exhibit.id != ASK
            // until he has picked something, one after another hops: take me
            val hop = if (met || on) 0f else ((idle - i * 0.45f).mod(slots.size * 0.45f + 1.6f) / 0.5f).let { if (it < 1f) 4 * it * (1 - it) else 0f }
            s.holder.place(Pose(s.at + V3(0f, 0.022f * hop, 0f), if (on) Q.y(yaw) else Q.NONE, scale = (s.scale * (1f + 0.06f * hop)).let { V3(it, it, it) }))
        }
        labels.forEachIndexed { i, l ->
            val s = slots.getOrNull(i)
            l.enabled = s != null && shown == null && s.scale > 0.6f * s.small * s.exhibit.size && Tuning.value("words", 1f) > 0f
            // each turned a little towards the player's head
            if (s != null) Q.y(0.35f * Math.toDegrees(atan2(-s.at.x.toDouble(), -TABLE_Z - 0.15)).toFloat()).let { yaw ->
                l.place(if (s.exhibit.note != null) Pose(V3(s.at.x, Furniture.STEP - 0.020f, BEHIND + 0.092f), Q.x(-12f)) else Pose(V3(s.at.x, 0.030f, FRONT + 0.115f), yaw * Q.x(-38f)))
            }
        }
    }

    /** While something shines the room and the lamp step back. */
    private fun light(dt: Float) {
        dark += ((shown?.dusk ?: 0f) - dark) * (1f - exp(-dt * 3.2f))
        if (blink > 0f) { blink -= dt; dark = 1f }
        duskEntity.enabled = dark > 0.004f
        dusk.setBaseColor(Color4(0.02f, 0.015f, 0.03f, 0.78f * dark))
        keyLight.intensity = Tuning.value("key", KEY_LIGHT) * (1f - 0.72f * dark)
        rimLight.intensity = Tuning.value("rim", RIM_LIGHT) * (1f - 0.5f * dark)
        shop.studioLevel(Tuning.value("ibl", 0f) - 1.6f * dark)
    }

    /** Lights look along their own -z. */
    private fun aim(e: Entity, from: V3, to: V3) {
        val d = to - from
        val yaw = Math.toDegrees(atan2(-d.x.toDouble(), -d.z.toDouble())).toFloat()
        val pitch = Math.toDegrees(atan2(d.y.toDouble(), hypot(d.x.toDouble(), d.z.toDouble()))).toFloat()
        e.place(Pose(from, Q.y(yaw) * Q.x(pitch)))
    }

    fun close() {
        slots.forEach { it.exhibit.close() }
        root.destroy(true)
        shop.close()
    }

    companion object {
        const val TABLE_Y = 1.26f
        const val TABLE_Z = -1.08f
        /** For someone who sits, and for someone tall. */
        private const val LOWEST = 0.62f
        private const val HIGHEST = 1.50f
        private const val BELOW_EYES = 0.39f
        private const val KNOB = "table_knob"
        private const val BASE = "base"
        /** How large a thing may stand on the shelf, as a part of its size on stage. */
        const val SMALL = 0.38f
        private const val FRONT = 0.005f
        private const val BEHIND = -0.155f
        const val ASK = "ask"
        private const val KEY_LIGHT = 1500f
        private const val RIM_LIGHT = 420f
    }
}
