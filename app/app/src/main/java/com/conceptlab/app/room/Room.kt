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
        var at = V3(0f, 0f, 0f)
        var scale = 0.001f
        var home = V3(0f, 0f, 0f)
        var small = SMALL
    }

    private val slots = ArrayList<Slot>()
    private val step = Entity().named("step_group")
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
        root.place(Vector3(0f, TABLE_Y, TABLE_Z))
        root.addChild(shop.studio)
        root.addChild(shop.voice)
        root.addChild(shop.part("table_top", Furniture.top(), shop.own(Finish.ENAMEL, 0xCCC6BE).also { it.setRoughness(0.85f) }))
        root.addChild(shop.part("table_trim", Furniture.trim(), Finish.BRASS))
        step.addChild(shop.part("step", Furniture.step(), Finish.WOOD))
        step.addChild(shop.part("step_trim", Furniture.stepTrim(), Finish.BRASS))
        root.addChild(step)
        root.addChild(shop.part("table_legs", Furniture.legs(TABLE_Y), shop.own(Finish.ENAMEL, 0xCCC6BE).also { it.setRoughness(0.85f) }))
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
        fun show(on: Boolean, beside: Exhibit?, dt: Float) {
            val goal = if (beside == null) LIBRARY else V3(-(beside.wide * beside.size / 2 + 0.20f).coerceIn(0.36f, 0.50f), 0.46f, -0.12f)
            // it goes to another place folded
            val here = (goal - at).length() < 0.01f
            size += ((if (on && here) 1f else 0f) - size) * (1f - exp(-dt * 9f))
            if (!here && size < 0.05f) at = goal
            entity.enabled = size > 0.03f && Tuning.value("words", 1f) > 0f
            entity.place(Pose(V3(at.x, TABLE_Y + at.y, TABLE_Z + at.z), Q.y(-44f * at.x), V3(size, size, 1f)))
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
            val long = if (back) 1.10f else 1.24f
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
        if (on == null) owner(part)?.let(::open) else on.tap(part)
    }

    fun tick(seconds: Float) {
        Tuning.read()
        val dt = seconds * Tuning.value("speed", 1f)
        Tuning.once("open")?.let { id -> open(exhibits.firstOrNull { it.id == id }) }
        Tuning.once("tap")?.let { name -> shown?.tap(find(shown!!.root, name)) }
        Tuning.once("mark")?.let { blink = 0.7f; Log.i(TAG, "mark") }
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
            // until he has picked something, one after another hops: take me
            val hop = if (met || on) 0f else ((idle - i * 0.45f).mod(slots.size * 0.45f + 1.6f) / 0.5f).let { if (it < 1f) 4 * it * (1 - it) else 0f }
            s.holder.place(Pose(s.at + V3(0f, 0.022f * hop, 0f), scale = (s.scale * (1f + 0.06f * hop)).let { V3(it, it, it) }))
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
        const val TABLE_Z = -1.0f
        /** How large a thing may stand on the shelf, as a part of its size on stage. */
        const val SMALL = 0.38f
        private const val FRONT = 0.050f
        private const val BEHIND = -0.155f
        const val ASK = "ask"
        private const val KEY_LIGHT = 1500f
        private const val RIM_LIGHT = 420f
    }
}
