package com.conceptlab.app.room

import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.ModelComponent
import com.pico.spatial.core.ecs.resource.PhysicallyBasedMaterial
import com.pico.spatial.core.math.Color4
import com.pico.spatial.core.math.Vector3
import dev.conceptlab.core.scene.Coat
import dev.conceptlab.core.scene.DriveKind
import dev.conceptlab.core.scene.Form
import dev.conceptlab.core.scene.Item
import dev.conceptlab.core.scene.SceneModel
import dev.conceptlab.core.scene.ScenePart
import dev.conceptlab.core.scene.ScenePlayer
import dev.conceptlab.core.scene.SceneSound
import dev.conceptlab.core.scene.finish
import dev.conceptlab.core.scene.rgb
import dev.conceptlab.core.shape.Finish
import dev.conceptlab.core.shape.Furniture
import dev.conceptlab.core.shape.Mesh
import dev.conceptlab.core.shape.Pose
import dev.conceptlab.core.shape.Shapes
import dev.conceptlab.core.shape.V3
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** The shapes of a scene, worked out ahead: needs no renderer, so it runs beside the main thread. */
class SceneKit(val model: SceneModel) {
    private val loose = model.scene.parts.filter { it.shape !is Form.Chain }
    val meshes: Map<String, Mesh> = loose.associate { it.id to model.mesh(it) }
    val boxes: Map<String, Pair<V3, V3>> = meshes.mapValues { (_, m) -> SceneModel.box(m, Pose()) }
    val links: Map<String, List<Mesh>> = model.scene.parts.filter { it.shape is Form.Chain }.associate { it.id to listOf(model.link(it, true), model.link(it, false)) }

    /** How tall and wide it stands, in metres. */
    val height: Float
    val width: Float
    val wide: Float
    val stand: Mesh
    val trim: Mesh

    init {
        val poses = model.poses(model.start())
        var high = 0f
        var far = 0f
        var low = 0f
        for (i in model.items) boxes[i.part.id]?.let { (lo, hi) ->
            for (n in 0..7) poses[i.index].at(V3(if (n and 1 == 0) lo.x else hi.x, if (n and 2 == 0) lo.y else hi.y, if (n and 4 == 0) lo.z else hi.z)).let { high = max(high, it.y); far = max(far, abs(it.x)); if (it.y < 0.02f) low = max(low, abs(it.x)) }
        }
        height = high
        width = 2 * far
        wide = maxOf(0.34f, 2 * low + 0.07f, width * 0.78f)
        trim = Furniture.slab(wide + 0.0046f, 0.2546f, 0.1123f, 0.0055f, 0.0012f).moved(V3(0f, SceneExhibit.SLAB - 0.0150f, 0f))
        stand = Furniture.slab(wide, 0.25f, 0.11f, SceneExhibit.SLAB, 0.0045f).moved(V3(0f, SceneExhibit.SLAB, 0f))
    }
}

/** A machine that Claude described, standing on the table like the hand-made ones. [origin] says whether it is a recorded reply or a live one. */
class SceneExhibit(private val shop: Workshop, private val kit: SceneKit, override val note: String, private val origin: String, override val id: String = kit.model.scene.id, private val fault: Fault? = null) : Exhibit {
    /** A machine that the check has refused: it stands still, the parts to blame in red. */
    class Fault(val parts: Set<String>, val words: Words)

    private val model = kit.model
    private val scene = model.scene
    val player = ScenePlayer(model)
    // a title may go on after a colon; its label has room for the thing itself
    override val name = scene.title.substringBefore(":")
    override val root = Entity().named("exhibit_$id")
    override val size = min(1.1f, min(0.50f / (kit.height + SLAB), 0.66f / max(kit.width, 0.40f)))
    override val wide = kit.wide
    private val body = Entity().named("scene_body")

    /** What a part wears: plain, and when a step names it, shining or as glass. */
    private inner class Coats(p: ScenePart) {
        val named = fault != null && p.id in fault.parts || p.id == scene.drive.part || p.id in model.force || scene.sounds.any { it.part == p.id } || scene.steps.any { p.id in it.look }
        val plain = if (named) own(p.finish.finish, paint(p)) else common(p)
        val glass = if (scene.steps.any { p.id in it.glass }) own(Finish.GLASS, p.rgb) else null
        val light = Workshop.colour(p.rgb)
    }

    private val shared = HashMap<Pair<Finish, Int>, PhysicallyBasedMaterial>()
    private fun common(p: ScenePart) = p.finish.finish.let { f -> if (p.rgb == f.rgb) shop.of(f) else shared.getOrPut(f to p.rgb) { own(f, paint(p)) } }

    /** Models like deep colours; in a room they would be black. */
    private fun paint(p: ScenePart): Int {
        val ch = listOf(16, 8, 0).map { p.rgb shr it and 255 }
        val k = if (p.finish.finish.metal) 1f else (175f / ch.max().coerceAtLeast(1)).coerceIn(1f, 1.6f)
        return ch.fold(0) { all, c -> (all shl 8) or (c * k).toInt().coerceAtMost(255) }
    }

    private val mine = ArrayList<PhysicallyBasedMaterial>()
    private fun own(f: Finish, rgb: Int = f.rgb) = shop.own(f, rgb).also { mine.add(it) }
    override fun close() { super.close(); shop.release(mine) }

    private val coats = scene.parts.associate { it.id to Coats(it) }
    private val things = arrayOfNulls<Entity>(model.items.size)

    private class Chain(val part: ScenePart, val whole: Entity, val links: List<Entity>)
    private val chains = ArrayList<Chain>()
    private class Beads(val id: String, val path: List<V3>, val seconds: Float, val beads: List<Entity>, val length: Float)
    private val flows: List<Beads>

    private var dressed = -1
    private var seenWhole = true
    private var drawn = Float.NaN
    private var clock = 0f
    private var wave = 0

    /** The part he touched, and how long its words stay. */
    private var asked: ScenePart? = null
    private var stays = 0f

    init {
        root.addChild(shop.part("slab", kit.stand, Finish.WOOD))
        root.addChild(shop.part("slab_trim", kit.trim, Finish.BRASS))
        root.addChild(body)
        body.place(Vector3(0f, SLAB, 0f))
        // behind everything: a place to take hold of that is not a part
        val behind = Entity().named("scene_touch")
        shop.touchable(behind, Vector3(max(0.5f, kit.width), max(0.3f, kit.height), 0.02f), Vector3(0f, max(0.3f, kit.height) / 2, -0.13f))
        body.addChild(behind)
        val cut = kit.meshes.mapValues { (id, m) -> model.byId.getValue(id).finish.finish.let { f -> shop.mesh(m, id, Workshop.tileOf(f)) } }
        for (i in model.items) {
            val p = i.part
            if (p.shape is Form.Chain) continue
            val e = Entity().named(p.id)
            shop.dress(e, cut.getValue(p.id), coats.getValue(p.id).plain, shadow = p.finish != Coat.GLASS && p.finish != Coat.LIGHT)
            val (lo, hi) = kit.boxes.getValue(p.id)
            if (p.shape !is Form.Band) {
                val room = if (p.id == scene.drive.part) 0.020f else 0.004f
                shop.touchable(e, (hi - lo).let { Vector3(it.x + room, it.y + room, it.z + room) }, ((hi + lo) * 0.5f).sdk(), hover = p.id == scene.drive.part)
            }
            things[i.index] = e
            body.addChild(e)
        }
        for ((id, two) in kit.links) {
            val p = model.byId.getValue(id)
            val meshes = two.mapIndexed { n, m -> shop.mesh(m, "${id}_$n") }
            val whole = Entity().named(id)
            val links = List(model.loop(p).links) { n -> Entity().named("${id}_link").also { shop.dress(it, meshes[n % 2], coats.getValue(id).plain, shadow = false); whole.addChild(it) } }
            body.addChild(whole)
            chains.add(Chain(p, whole, links))
        }
        val bead = shop.mesh(Shapes.turned(Shapes.arc(0f, 0f, 0.0048f, -90f, 90f, 8), steps = 12), "bead")
        flows = scene.flows.map { f ->
            val rgb = f.color.drop(1).toInt(16)
            val coat = own(Finish.LIGHT, rgb).also { it.setEmissiveColor(Workshop.colour(rgb).let { c -> Color4(c.red * 1.5f, c.green * 1.5f, c.blue * 1.5f, 1f) }) }
            val path = f.path.map { V3(it[0], it[1], it[2]) * 0.001f }
            Beads(f.id, path, f.seconds, List(f.beads) { Entity().named("bead").also { shop.dress(it, bead, coat, shadow = false); body.addChild(it) } }, path.zipWithNext().sumOf { (a, b) -> (b - a).length().toDouble() }.toFloat())
        }
        tick(0f)
    }

    override fun tick(dt: Float) {
        clock += dt
        if (stays > 0f) { stays -= dt; if (stays <= 0f) asked = null }
        if (fault == null) player.advance(dt)
        // on the shelf it moves without a sound
        for (v in player.drainVoices()) shop.play(v.note?.let { "note$it" } ?: v.play)
        // a machine with a voice of its own is not talked over
        val own = scene.sounds.isNotEmpty()
        for (n in player.drainSounds()) if (!own || n == SceneSound.END) when (n) {
            SceneSound.NOTCH -> shop.play("click")
            SceneSound.END -> shop.play("stop")
            SceneSound.LIGHT -> { wave = 0; shop.play("wake") }
            SceneSound.FOLLOW -> shop.play("chime${wave++ % 5}")
        }
        if (dressed != player.step || seenWhole != player.whole) { seenWhole = player.whole; dress(player.step) }
        shine()
        for (f in flows) if (flowing(f.id)) run(f)
        if (player.state.u == drawn) return
        drawn = player.state.u
        val poses = model.poses(player.state)
        for (i in model.items) things[i.index]?.takeIf { it.enabled }?.place(poses[i.index])
        for (c in chains) if (c.whole.enabled) model.loop(c.part).poses(model.run(c.part, player.state)).forEachIndexed { n, at -> c.links[n].place(at) }
    }

    /** What exists in this step, and what is made of glass in it. */
    private fun dress(step: Int) {
        dressed = step
        drawn = Float.NaN
        val s = scene.steps[step]
        for (i in model.items) things[i.index]?.let { e -> e.enabled = model.shown(i, step); wear(e, i.part, i.part.id in s.glass) }
        for (c in chains) { c.whole.enabled = model.shown(c.part, step); c.links.forEach { wear(it, c.part, c.part.id in s.glass) } }
        for (f in flows) f.beads.forEach { it.enabled = flowing(f.id) }
    }

    /** Seen as a whole, everything flows that flows in any step. */
    private fun flowing(id: String) = if (fault != null) false else if (player.whole) scene.steps.any { id in it.flows } else id in scene.steps[player.step].flows

    private fun wear(e: Entity, p: ScenePart, glass: Boolean) {
        val c = coats.getValue(p.id)
        if (c.glass != null) e.components.get(ModelComponent::class.java)?.let { it.materials[0] = if (glass) c.glass else c.plain }
    }

    /** What the step speaks of glows up twice and keeps a little of it. */
    private fun shine() {
        if (fault != null) {
            val k = 0.35f + 0.65f * Workshop.asks(clock)
            for (id in fault.parts) coats[id]?.plain?.setEmissiveColor(Color4(1.1f * k, 0.03f * k, 0.02f * k, 1f))
            return
        }
        val t = player.time
        val pulse = if (t < 2.4f) 0.5f - 0.5f * kotlin.math.cos(t / 2.4f * 4 * PI.toFloat()) else 0f
        val s = scene.steps[player.step]
        for ((id, c) in coats) if (c.named) {
            // what the hand can take asks for it until he has
            val ask = if (staged && player.fresh && id == scene.drive.part) 0.55f * Workshop.asks(clock) else 0f
            val k = max(ask, if (player.following || player.whole) 0f else if (id in s.look) 0.10f + 0.55f * pulse else 0f)
            // the light that follows the force is warm on every colour, and so is a part that sounds
            val w = max(player.lit(id), 0.8f * player.struck(id))
            c.plain.setEmissiveColor(Color4(c.light.red * k + 1.0f * w, c.light.green * k + 0.62f * w, c.light.blue * k + 0.20f * w, 1f))
        }
        asked?.let { p -> coats.getValue(p.id).let { c -> if (c.named) { val k = 0.35f * exp(-(TALK - stays)); c.plain.setEmissiveColor(Color4(c.light.red * k, c.light.green * k, c.light.blue * k, 1f)) } } }
    }

    private fun run(f: Beads) = f.beads.forEachIndexed { n, e ->
        // it goes on only while the machine moves and the way is open, and one way only, as valves let it
        val t = (player.flowed(f.id) / f.seconds + n / f.beads.size.toFloat()).mod(1f)
        var left = t * f.length
        var at = f.path.last()
        for ((a, b) in f.path.zipWithNext()) { val l = (b - a).length(); if (left <= l) { at = a + (b - a) * (left / l); break }; left -= l }
        // they grow in and shrink out at the ends of the path
        val size = min(1f, 6f * min(t, 1f - t) + 0.05f)
        e.place(at.sdk(), scale = Vector3(size, size, size))
    }

    override fun tap(part: Entity?) {
        if (fault != null) return
        asked = model.byId[part?.getName().orEmpty().removeSuffix("_link")]
        stays = if (asked == null) 0f else TALK
        if (asked == null) player.runOrStop()
    }

    private var hold: String? = null
    private var grip = V3(0f, 0f, 0f)
    override fun take(part: Entity?): Boolean { hold = part?.getName()?.takeIf { it in model.byId }; return fault == null }
    override fun takenAt(x: Float, y: Float) { grip = V3(x, y - SLAB, 0f) * 1000f; asked = null; player.grab(hold, grip) }
    override fun drag(x: Float, y: Float, z: Float) = player.pull(grip + V3(x, y, z) * 1000f)
    override fun letGo() = player.letGo()

    override val controls: List<Pair<String, () -> Unit>>
        get() = if (fault != null) emptyList() else listOfNotNull(
            if (player.whole) "Part by part" to { asked = null; player.go(0) } else null,
            if (!player.whole) (if (player.step > 0) "Back" to { asked = null; player.go(player.step - 1) } else "The whole" to { asked = null; player.all() }) else null,
            if (!player.whole && player.step < scene.steps.lastIndex) "Next step" to { asked = null; player.go(player.step + 1) } else null,
            (if (player.mode == ScenePlayer.Mode.RUNNING) "Stop it" else "Let it run") to { player.runOrStop() },
            if (!player.fresh) "Follow the force" to { asked = null; player.follow() } else null,
        )

    /** What he takes hold of, by its name: rather the grip on the wheel than the wheel. */
    private val handle = (scene.parts.firstOrNull { p -> p.on == scene.drive.part && Regex("grip|knob|handle", RegexOption.IGNORE_CASE).containsMatchIn(p.name) } ?: model.byId.getValue(scene.drive.part)).name.lowercase()

    override val words: Words?
        get() = if (fault != null) fault.words else if (player.following) null else asked?.let { Words(it.name, it.info) } ?: if (player.whole) Words(scene.title, scene.summary, if (player.fresh) take else null, origin) else scene.steps[player.step].let {
            Words(it.title, it.text, if (player.fresh) take else null)
        }
    private val take get() = "Take the $handle and ${if (scene.drive.kind == DriveKind.TURN) "turn" else "move"} it"

    override val dusk get() = if (player.following) 0.9f else if (!player.whole && scene.steps[player.step].flows.isNotEmpty()) 0.22f else 0.06f
    private var staged = false
    override fun taken() { staged = true }
    override fun rest() { staged = false; player.reset(); asked = null; dressed = -1; drawn = Float.NaN; tick(0f) }

    companion object {
        /** Its wooden stand, in metres. */
        const val SLAB = 0.030f

        fun meshes(kit: SceneKit): List<Pair<Mesh, Float>> = kit.meshes.map { (id, m) -> m to Workshop.tileOf(kit.model.byId.getValue(id).finish.finish) } + kit.links.values.flatten().map { it to Workshop.TILE } + (kit.stand to Workshop.tileOf(Finish.WOOD)) + (kit.trim to Workshop.TILE)
        private const val TALK = 7f
    }
}
