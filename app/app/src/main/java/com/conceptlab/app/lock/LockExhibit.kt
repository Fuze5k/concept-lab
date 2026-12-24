package com.conceptlab.app.lock

import android.graphics.Bitmap
import android.util.Log
import com.pico.spatial.core.ecs.CollisionComponent
import com.pico.spatial.core.ecs.DirectionalLightComponent
import com.pico.spatial.core.ecs.DynamicShadowComponent
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.HoverEffectComponent
import com.pico.spatial.core.ecs.ImageBasedLightComponent
import com.pico.spatial.core.ecs.ImageBasedLightReceiverComponent
import com.pico.spatial.core.ecs.ImageBasedLightSource
import com.pico.spatial.core.ecs.InteractableComponent
import com.pico.spatial.core.ecs.LoadType
import com.pico.spatial.core.ecs.ModelComponent
import com.pico.spatial.core.ecs.ObjectAudioComponent
import com.pico.spatial.core.ecs.PointLightComponent
import com.pico.spatial.core.ecs.SpotLightComponent
import com.pico.spatial.core.ecs.TransformComponent
import com.pico.spatial.core.ecs.resource.AudioResource
import com.pico.spatial.core.ecs.resource.BlendingMode
import com.pico.spatial.core.ecs.resource.ImageBasedLightingGenerationOption
import com.pico.spatial.core.ecs.resource.Material
import com.pico.spatial.core.ecs.resource.MaterialCullingMode
import com.pico.spatial.core.ecs.resource.MeshModel
import com.pico.spatial.core.ecs.resource.MeshResource
import com.pico.spatial.core.ecs.resource.PhysicallyBasedMaterial
import com.pico.spatial.core.ecs.resource.PhysicsMaterialResource
import com.pico.spatial.core.ecs.resource.ShapeResource
import com.pico.spatial.core.ecs.resource.TextureResource
import com.pico.spatial.core.ecs.resource.UnlitMaterial
import com.pico.spatial.core.math.Color4
import com.pico.spatial.core.math.Quat
import com.pico.spatial.core.math.Vector2
import com.pico.spatial.core.math.Vector3
import dev.conceptlab.core.lock.KeyId
import dev.conceptlab.core.lock.Lock
import dev.conceptlab.core.lock.LockMachine
import dev.conceptlab.core.lock.LockShapes
import dev.conceptlab.core.lock.LockSound
import dev.conceptlab.core.lock.Mesh
import dev.conceptlab.core.lock.Phase
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin

const val TAG = "ConceptLab"

/** The lock in the room: builds every entity once, then [tick] copies the machine's state onto them. Main thread only. */
class LockExhibit(val machine: LockMachine) {
    val root = Entity().named("lock_exhibit")

    private val studio = Entity().named("studio")
    private val hasStudio = lightStudio()
    private val materials = ArrayList<Material>()

    private val brushed = Textures.brushed(7)
    private val sawn = Textures.sawn(11)
    private val walnut = Textures.walnut(3)

    private val housingMetal = metal(0.40f, 0.33f, 0.27f, 0.30f)
    private val housingSawn = metal(0.40f, 0.41f, 0.45f, 0.46f, sawn)
    private val brass = metal(0.95f, 0.69f, 0.30f, 0.20f)
    private val brassSawn = metal(0.98f, 0.78f, 0.42f, 0.36f, sawn)
    private val copper = metal(1.00f, 0.74f, 0.60f, 0.30f)
    private val steel = metal(0.72f, 0.80f, 0.90f, 0.18f)
    private val wire = metal(0.86f, 0.88f, 0.92f, 0.24f)
    private val nickel = metal(0.80f, 0.82f, 0.86f, 0.24f)
    private val gold = metal(1.00f, 0.76f, 0.33f, 0.20f)
    private val groove = metal(0.30f, 0.27f, 0.22f, 0.50f)
    private val keyway = metal(0.10f, 0.075f, 0.045f, 0.55f)
    private val wood = PhysicallyBasedMaterial.create(BlendingMode.OPAQUE).also {
        it.setBaseColor(Color4(1f, 1f, 1f, 1f)); it.setBaseColorTexture(walnut); it.setRoughness(0.46f); it.setMetallic(0f); materials.add(it)
    }

    private val plugPivot = Entity().named("plug_pivot")
    private val pins = List(5) { Entity().named("pin_$it") }
    private val splits = List(5) { PhysicallyBasedMaterial.create(BlendingMode.OPAQUE).also { m -> m.setRoughness(0.32f); m.setMetallic(0.85f); materials.add(m) } }
    private val drivers = List(5) { Entity().named("driver_$it") }
    private val springs = List(5) { Entity().named("spring_$it") }
    private val keys = KeyId.entries.associateWith { Entity().named("key_${it.name.lowercase()}") }
    private val keyOf = keys.entries.associate { (k, e) -> e.id to k }
    private val voice = Entity().named("voice")
    private val sounds = HashMap<String, AudioResource>()

    private val glowTexture = glowTexture()
    private val edgeLight = PhysicallyBasedMaterial.create(BlendingMode.OPAQUE).also { it.setMetallic(0f); it.setRoughness(1f); materials.add(it) }
    private val edgeHalo = UnlitMaterial.create(BlendingMode.TRANSPARENT).also {
        it.setBaseColorTexture(glowTexture); it.setDepthWrite(false); it.setCullingMode(MaterialCullingMode.NONE); materials.add(it)
    }
    private val spark = UnlitMaterial.create(BlendingMode.TRANSPARENT).also {
        it.setBaseColorTexture(Textures.spark()); it.setDepthWrite(false); it.setCullingMode(MaterialCullingMode.NONE); materials.add(it)
    }
    private val sparkEntity = Entity().named("edge_spark")
    private val edgeEntity = Entity().named("edge_light")
    private val haloEntity = Entity().named("edge_halo")
    private val keyLight = SpotLightComponent(Color4(1f, 0.90f, 0.76f, 1f), KEY_LIGHT, 4f, 24f, 46f, true)
    private val rimLight = DirectionalLightComponent(Color4(0.62f, 0.78f, 1f, 1f), RIM_LIGHT, false)
    private val warmth = PointLightComponent(Color4(1f, 0.72f, 0.36f, 1f), 0f, 0.6f)
    private val dusk = UnlitMaterial.create(BlendingMode.TRANSPARENT).also {
        it.setBaseColor(Color4(0f, 0f, 0f, 0f)); it.setCullingMode(MaterialCullingMode.NONE); it.setDepthWrite(false); materials.add(it)
    }
    private val duskEntity = Entity().named("dusk")
    private var dark = 0f
    private var settled = 0f
    private var ticks = 0
    private var clock = 0f

    init {
        root.addChild(studio)
        root.addChild(part("plate", LockShapes.plate(), wood, WOOD_TILE))
        root.addChild(part("plate_trim", LockShapes.plateTrim(), brass))
        root.addChild(part("column", LockShapes.column(COLUMN), wood, WOOD_TILE))
        root.addChild(part("foot", LockShapes.foot(), brass))
        root.addChild(part("rail", LockShapes.rail(), brass))
        root.addChild(part("housing", LockShapes.housing(), housingMetal))
        root.addChild(part("housing_cut", LockShapes.housingCut(), housingSawn, FINE_TILE))

        root.addChild(plugPivot)
        plugPivot.addChild(part("plug", LockShapes.plug(), brass))
        plugPivot.addChild(part("plug_cut", LockShapes.plugCut(), brassSawn, FINE_TILE))
        plugPivot.addChild(part("keyway", LockShapes.keywayWall(), keyway))
        plugPivot.addChild(part("cam", LockShapes.cam(), nickel))
        for (i in 0..4) {
            pins[i].addChild(part("lower_$i", LockShapes.keyPin(i), copper))
            pins[i].addChild(part("split_$i", LockShapes.split(i), splits[i]))
            plugPivot.addChild(pins[i])
        }
        val driver = mesh(LockShapes.driver(), "driver")
        val spring = mesh(LockShapes.spring(), "spring")
        for (i in 0..4) {
            dress(drivers[i], driver, steel)
            dress(springs[i], spring, wire)
            root.addChild(drivers[i])
            root.addChild(springs[i])
        }
        for ((k, e) in keys) {
            e.addChild(part("key_metal_${k.ordinal}", LockShapes.key(machine.bitting(k)), if (k == KeyId.GOLD) gold else nickel))
            e.addChild(part("key_groove_${k.ordinal}", LockShapes.keyGroove(), groove))
            val touch = ShapeResource.createBox(Vector3(0.36f, 0.115f, 0.05f)).offsetByTranslation(Vector3(0.065f, -0.005f, 0f))
            touchable(e, touch)
            e.components.set(HoverEffectComponent())
            root.addChild(e)
        }
        val body = Entity().named("lock_touch")
        touchable(body, ShapeResource.createBox(Vector3(0.25f, 0.26f, 0.16f)).offsetByTranslation(Vector3(0f, 0.045f, 0f)))
        root.addChild(body)

        edgeEntity.components.set(ModelComponent(mesh(LockShapes.filament(), "filament"), edgeLight))
        haloEntity.components.set(ModelComponent(quad(1f, 1f, 0.5f), edgeHalo))
        root.addChild(edgeEntity)
        root.addChild(haloEntity)
        sparkEntity.components.set(ModelComponent(quad(1f, 1f, 0.5f), spark))
        root.addChild(sparkEntity)

        duskEntity.components.set(ModelComponent(MeshResource.createSphere(9f), dusk))
        root.addChild(duskEntity)

        voice.components.set(ObjectAudioComponent())
        root.addChild(voice)
        loadSounds()
        addLights()
        tick(0f)
    }

    /** The key under the player's pointer, null when it was the lock itself. */
    fun tapped(e: Entity): KeyId? {
        var at: Entity? = e
        while (at != null) { keyOf[at.id]?.let { return it }; at = at.getParent() }
        return null
    }

    fun tick(seconds: Float) {
        val dt = seconds * Tuning.value("speed", 1f)
        clock += dt
        if (Tuning.value("log", 0f) > 0f && ++ticks % 5 == 0) Log.i(TAG, "scene %.4f".format(clock))
        if (!Tuning.held(machine)) machine.advance(dt)
        val m = machine
        // nothing but the hanging keys moves once a resting phase has settled: leave the rest of the scene alone
        val resting = m.phase == Phase.WAITING || m.phase == Phase.STUCK || m.phase == Phase.OPEN
        settled = if (resting) settled + dt else 0f
        if (settled > 3f) {
            for ((k, e) in keys) if (m.key != k) placeKey(k, e)
            Tuning.light(this)
            return
        }
        plugPivot.place(Vector3(0f, 0f, 0f), quat('x', m.turn))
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
        paintEdge()
        dim(dt)
        for (s in m.drainSounds()) play(s)
    }

    private fun paintSplit(i: Int) {
        val m = machine
        // the light has reached this pin on its way along the edge
        val turned = m.turn.coerceAtLeast(0f) / LockMachine.OPEN_TURN
        val reached = ((m.line * 5.4f - (i + 0.75f)) * 3f).coerceIn(0f, 1f) * m.lineLight * (1f - 0.93f * turned)
        val near = m.onEdge(i)
        val flash = if (m.phase == Phase.LINING_UP) exp(-6f * kotlin.math.abs(m.line * 5.4f - (i + 0.75f))) else 0f
        val red = m.alarm * (1f - near)
        val idle = 0.10f
        val calm = 1f - red
        splits[i].setBaseColor(Color4(0.95f * calm + 0.25f * red, (0.66f + 0.06f * near) * calm, 0.40f * calm, 1f))
        splits[i].setEmissiveColor(Color4(
            idle * calm + 1.10f * red + 1.5f * reached + 2f * flash + 0.20f * near,
            idle * 0.7f * calm + 0.010f * red + 0.88f * reached + 1.6f * flash + 0.13f * near,
            idle * 0.4f * calm + 0.005f * red + 0.26f * reached + 0.9f * flash + 0.04f * near, 1f,
        ))
    }

    private fun paintEdge() {
        val m = machine
        val w = LockShapes.WINDOW_WIDTH * m.line.coerceAtLeast(0.001f)
        val right = LockShapes.WINDOW_MIDDLE + LockShapes.WINDOW_WIDTH / 2
        val on = m.lineLight > 0.01f && m.line > 0.01f
        edgeEntity.enabled = on
        haloEntity.enabled = on
        sparkEntity.enabled = on && m.phase == Phase.LINING_UP
        warmth.intensity = WARM_LIGHT * m.lineLight * m.line
        if (!on) return
        val breath = 1f + 0.06f * sin(clock * 3f)
        edgeEntity.place(Vector3(right - w / 2, Lock.EDGE - 0.0008f, 0.0112f), scale = Vector3(w, 0.0026f, 0.0026f))
        haloEntity.place(Vector3(right - w / 2, Lock.EDGE - 0.0008f, 0.0140f), scale = Vector3(w * 1.14f, 0.170f * breath, 1f))
        // the head of the light: brightest while it runs, gone soon after it arrives
        val run = (1f - ((m.time - LockMachine.LIGHT) / 0.45f).coerceIn(0f, 1f)) * m.lineLight
        val size = 0.26f * (0.55f + 0.45f * run)
        sparkEntity.place(Vector3(right - w, Lock.EDGE - 0.0008f, 0.0160f), scale = Vector3(size * 1.3f, size, 1f))
        spark.setBaseColor(Color4(1f, 0.88f, 0.62f, run))
        edgeLight.setBaseColor(Color4(0f, 0f, 0f, 1f))
        edgeLight.setEmissiveColor(Color4(3.0f * m.lineLight, 2.1f * m.lineLight, 1.0f * m.lineLight, 1f))
        edgeHalo.setBaseColor(Color4(1f, 0.74f, 0.36f, 0.66f * m.lineLight))
    }

    /** While the light runs along the edge the room and the lamp step back, and they return as the plug turns. */
    private fun dim(dt: Float) {
        val goal = when (machine.phase) { Phase.LINING_UP -> 1f; Phase.TURNING -> 0.55f; Phase.OPEN -> 0.12f; else -> 0f }
        dark += (goal - dark) * (1f - exp(-dt * 3.2f))
        duskEntity.enabled = dark > 0.004f
        dusk.setBaseColor(Color4(0.02f, 0.015f, 0.03f, 0.78f * dark))
        keyLight.intensity = Tuning.value("key", KEY_LIGHT) * (1f - 0.72f * dark)
        Tuning.light(this)
    }

    internal fun tune() {
        rimLight.intensity = Tuning.value("rim", RIM_LIGHT) * (1f - 0.5f * dark)
        studio.components.get(ImageBasedLightComponent::class.java)?.intensityExponent = Tuning.value("ibl", STUDIO) - 1.6f * dark
        Tuning.text("tap")?.let { machine.tap(when (it) { "gold" -> KeyId.GOLD; "steel" -> KeyId.STEEL; else -> null }) }
    }

    private fun placeKey(k: KeyId, e: Entity) {
        val m = machine
        val held = m.key == k
        val hook = LockShapes.HOOK_X[k.ordinal]
        val sway = if (held) 0f else 1.6f * sin(clock * 1.3f + k.ordinal * 1.9f)
        val hangTurn = quat('z', 90f + sway)
        val hangAt = Vector3(hook, LockShapes.RAIL_Y, LockShapes.HOOK_Z) - turned('z', 90f + sway, Vector3(Lock.BOW_HOLE + 0.013f, -0.006f, 0f))
        if (!held) { e.place(hangAt, hangTurn); return }
        val inLock = quat('x', m.turn)
        if (m.away <= 0f) { e.place(Vector3(m.slide, 0f, 0f), inLock); return }
        val a = m.away
        val front = Vector3(LockMachine.OUT, 0f, 0f)
        val lift = sin(a * PI.toFloat())
        e.place(
            Vector3(front.x + (hangAt.x - front.x) * a, front.y + (hangAt.y - front.y) * a + 0.03f * lift, hangAt.z * a + 0.11f * lift),
            quat('z', 90f * a) * quat('x', -18f * lift),
        )
    }

    // ---- light ----

    private fun lightStudio(): Boolean = try {
        val map = TextureResource.load("lock/studio.hdr", LoadType.FROM_ASSETS, ImageBasedLightingGenerationOption())
        studio.components.set(ImageBasedLightComponent(ImageBasedLightSource.Single(map), 0f))
        Log.i(TAG, "studio light map loaded")
        true
    } catch (e: Exception) {
        Log.e(TAG, "no studio light map, the room's own light stays", e)
        false
    }

    private fun addLights() {
        val spot = Entity().named("key_light")
        spot.components.set(keyLight)
        aim(spot, Vector3(-0.55f, 0.95f, 0.75f), Vector3(0.08f, 0f, 0f))
        root.addChild(spot)
        val rim = Entity().named("rim_light")
        rim.components.set(rimLight)
        aim(rim, Vector3(0.9f, 0.7f, -0.9f), Vector3(0f, 0f, 0f))
        root.addChild(rim)
        val inner = Entity().named("edge_warmth")
        inner.components.set(warmth)
        inner.place(Vector3(0f, Lock.EDGE, 0.06f))
        root.addChild(inner)
    }

    /** Lights look along their own -z. */
    private fun aim(e: Entity, from: Vector3, to: Vector3) {
        val d = Vector3(to.x - from.x, to.y - from.y, to.z - from.z)
        val yaw = Math.toDegrees(kotlin.math.atan2(-d.x.toDouble(), -d.z.toDouble())).toFloat()
        val pitch = Math.toDegrees(kotlin.math.atan2(d.y.toDouble(), kotlin.math.hypot(d.x.toDouble(), d.z.toDouble()))).toFloat()
        e.place(from, quat('y', yaw) * quat('x', pitch))
    }

    // ---- building ----

    private fun metal(r: Float, g: Float, b: Float, rough: Float, grain: TextureResource = brushed) = PhysicallyBasedMaterial.create(BlendingMode.OPAQUE).also {
        it.setBaseColor(Color4(r, g, b, 1f)); it.setBaseColorTexture(grain); it.setMetallic(1f); it.setRoughness(rough); materials.add(it)
    }

    /** White that fades to the four rims: soft in height, flat along the length. */
    private fun glowTexture(): TextureResource {
        val w = 128
        val h = 64
        val px = IntArray(w * h) { i ->
            val x = ((i % w) + 0.5f) / w * 2 - 1
            val y = ((i / w) + 0.5f) / h * 2 - 1
            val up = (1 - kotlin.math.abs(y)).let { it * it * it }
            val along = (1f - kotlin.math.abs(x)).coerceIn(0f, 0.12f) / 0.12f
            val v = (255 * up * along).toInt().coerceIn(0, 255)
            (v shl 24) or (v shl 16) or (v shl 8) or v
        }
        return TextureResource.create(Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888))
    }

    private fun quad(w: Float, h: Float, mid: Float): MeshResource {
        val x = w * mid
        val y = h * mid
        val n = Vector3(0f, 0f, 1f)
        return MeshResource.createWithMeshModel(MeshModel(
            listOf(Vector3(-x, -y, 0f), Vector3(x, -y, 0f), Vector3(x, y, 0f), Vector3(-x, y, 0f)), listOf(0, 1, 2, 0, 2, 3),
            listOf(n, n, n, n), emptyList(), listOf(Vector2(0f, 0f), Vector2(1f, 0f), Vector2(1f, 1f), Vector2(0f, 1f)),
        ), null, "glow_quad")
    }

    private fun mesh(m: Mesh, name: String, tile: Float = TILE): MeshResource = MeshResource.createWithMeshModel(
        MeshModel(
            m.positions.map { Vector3(it.x, it.y, it.z) }, m.indices, m.normals.map { Vector3(it.x, it.y, it.z) },
            emptyList(), m.texture.map { Vector2(it.a / tile, it.b / tile) },
        ), null, name,
    )

    private fun part(name: String, m: Mesh, material: Material, tile: Float = TILE) = Entity().named(name).also { dress(it, mesh(m, name, tile), material) }

    private fun dress(e: Entity, mesh: MeshResource, material: Material) {
        e.components.set(ModelComponent(mesh, material))
        e.components.set(DynamicShadowComponent(true, true, false))
        if (hasStudio) e.components.set(ImageBasedLightReceiverComponent(studio))
    }

    private fun touchable(e: Entity, shape: ShapeResource) {
        e.components.set(CollisionComponent(listOf(shape), PhysicsMaterialResource(0.6f, 0.6f, 0f)))
        e.components.set(InteractableComponent())
    }

    // ---- sound ----

    private fun loadSounds() {
        val names = (0..4).flatMap { listOf("pin$it", "chime$it") } + listOf("refuse", "turn", "lift")
        for (n in names) try {
            sounds[n] = AudioResource.load(n, "asset://lock/$n.wav", LoadType.FROM_ASSETS)
        } catch (e: Exception) {
            Log.e(TAG, "sound $n did not load", e)
        }
        Log.i(TAG, "sounds loaded: ${sounds.size} of ${names.size}")
    }

    private fun play(s: LockSound) {
        val name = when (s) {
            is LockSound.Pin -> "pin${s.step}"
            is LockSound.Chime -> "chime${s.step}"
            LockSound.Refuse -> "refuse"
            LockSound.Turn -> "turn"
            LockSound.Lift -> "lift"
        }
        val playing = sounds[name]?.let { voice.playAudio(it) }
        Log.i(TAG, "sound $name ${if (playing != null) "started" else "missing"}")
    }

    fun close() {
        root.destroy(true)
        sounds.values.forEach { it.close() }
    }

    companion object {
        private const val KEY_LIGHT = 1200f
        private const val RIM_LIGHT = 420f
        private const val WARM_LIGHT = 260f
        private const val STUDIO = 0f
        private const val TILE = 0.12f
        private const val FINE_TILE = 0.16f
        private const val WOOD_TILE = 0.42f

        /** From under the plate to the floor. */
        const val COLUMN = 1.10f

        fun Entity.named(n: String) = also { it.setName(n) }

        fun Entity.place(p: Vector3, q: Quat = Quat.identity(), scale: Vector3 = Vector3(1f, 1f, 1f)) {
            val t = components.get(TransformComponent::class.java) ?: TransformComponent().also { components.set(it) }
            t.position = p
            t.quaternion = q
            t.scaleVector = scale
        }

        /** [v] turned around an axis through the origin. */
        fun turned(axis: Char, deg: Float, v: Vector3): Vector3 {
            val a = deg * PI.toFloat() / 180f
            val c = cos(a)
            val s = sin(a)
            return when (axis) {
                'x' -> Vector3(v.x, v.y * c - v.z * s, v.y * s + v.z * c)
                'y' -> Vector3(v.x * c + v.z * s, v.y, -v.x * s + v.z * c)
                else -> Vector3(v.x * c - v.y * s, v.x * s + v.y * c, v.z)
            }
        }

        private operator fun Vector3.minus(o: Vector3) = Vector3(x - o.x, y - o.y, z - o.z)

        fun quat(axis: Char, deg: Float): Quat = Quat(
            when (axis) { 'x' -> Vector3(1f, 0f, 0f); 'y' -> Vector3(0f, 1f, 0f); else -> Vector3(0f, 0f, 1f) }, deg * PI.toFloat() / 180f,
        )
    }
}
