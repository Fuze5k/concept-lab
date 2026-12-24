package com.conceptlab.app.room

import android.graphics.Bitmap
import android.util.Log
import com.pico.spatial.core.ecs.CollisionComponent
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
import dev.conceptlab.core.shape.Finish
import dev.conceptlab.core.shape.Group
import dev.conceptlab.core.shape.Mesh
import dev.conceptlab.core.shape.Pose
import dev.conceptlab.core.shape.Q
import dev.conceptlab.core.shape.V3
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.pow

const val TAG = "ConceptLab"

fun Entity.named(n: String) = also { it.setName(n) }

fun Entity.place(p: Vector3, q: Quat = Quat.identity(), scale: Vector3 = Vector3(1f, 1f, 1f)) {
    val t = components.get(TransformComponent::class.java) ?: TransformComponent().also { components.set(it) }
    t.position = p
    t.quaternion = q
    t.scaleVector = scale
}

fun Entity.place(p: Pose) = place(p.move.sdk(), p.turn.sdk(), p.scale.sdk())

fun V3.sdk() = Vector3(x, y, z)
fun Q.sdk() = Quat(x, y, z, w)

/** What every exhibit is made with: metals, the light they reflect, meshes, touch, sounds. One for the whole app. Main thread only. */
class Workshop {
    val studio = Entity().named("studio")
    private val hasStudio = lightStudio()
    private val brushed = Textures.brushed(7)
    private val sawn = Textures.sawn(11)
    private val walnut = Textures.walnut(3)
    private val shared = HashMap<Finish, PhysicallyBasedMaterial>()

    /** One material for all things of this finish. Do not change it: take [own] for that. */
    fun of(f: Finish): PhysicallyBasedMaterial = shared.getOrPut(f) { own(f) }

    private val made = ArrayList<Material>()

    /** Frees what an exhibit had made for itself with [own], once its entities are gone. */
    fun release(mine: List<Material>) { made.removeAll(mine.toSet()); mine.forEach { runCatching { it.close() } } }

    fun own(f: Finish, rgb: Int = f.rgb, smooth: Boolean = false): PhysicallyBasedMaterial {
        val m = PhysicallyBasedMaterial.create(if (f == Finish.GLASS) BlendingMode.TRANSPARENT else BlendingMode.OPAQUE)
        // the walnut picture carries its own colour
        // the renderer frees a material as soon as nothing wears it, and ours change clothes
        m.toGlobal()
        made.add(m)
        m.setBaseColor(when { f == Finish.WOOD -> Color4(1f, 1f, 1f, 1f); f.metal -> plain(rgb); else -> colour(rgb, if (f == Finish.GLASS) 0.24f else 1f) })
        if (!smooth) when {
            f == Finish.WOOD -> m.setBaseColorTexture(walnut)
            f.name.endsWith("_CUT") || f == Finish.BLUED -> m.setBaseColorTexture(sawn)
            f.metal && f != Finish.SHADOW -> m.setBaseColorTexture(brushed)
        }
        m.setMetallic(if (f.metal) 1f else 0f)
        m.setRoughness(f.rough)
        // keeps thin bright edges from sparkling when the head moves
        m.setSpecularAntiAliasingVariance(0.15f)
        m.setSpecularAntiAliasingThreshold(0.25f)
        if (f == Finish.LIGHT) m.setEmissiveColor(colour(rgb, 1f))
        if (f == Finish.GLASS) m.setDepthWrite(false)
        return m
    }

    private val ready = ConcurrentHashMap<Mesh, Pair<Float, MeshResource>>()

    /**
     * Hands shapes to the renderer ahead of time. While it draws, each of these calls waits for it, so they are made beside the main thread;
     * several at once; [mesh] then finds them.
     */
    suspend fun prepare(all: List<Pair<Mesh, Float>>) = coroutineScope {
        val next = AtomicInteger()
        repeat(HANDS) { launch(Dispatchers.Default) { while (true) { val (m, tile) = all.getOrNull(next.getAndIncrement()) ?: break; ready[m] = tile to hand(m, "ready", tile) } } }
    }

    fun mesh(m: Mesh, name: String, tile: Float = TILE): MeshResource = ready.remove(m)?.takeIf { it.first == tile }?.second ?: hand(m, name, tile)

    private fun hand(m: Mesh, name: String, tile: Float): MeshResource {
        val model = MeshModel(m.positions.map { it.sdk() }, m.indices, m.normals.map { it.sdk() }, emptyList(), m.texture.map { Vector2(it.a / tile, it.b / tile) })
        return MeshResource.createWithMeshModel(model, null, name)
    }

    fun part(name: String, m: Mesh, f: Finish) = part(name, m, of(f), tileOf(f))

    fun part(name: String, m: Mesh, material: Material, tile: Float = TILE) = Entity().named(name).also { dress(it, mesh(m, name, tile), material) }

    class Mover(val entity: Entity, val pose: (Float) -> Pose)

    /** Builds a machine under [into] and returns what has to be moved, one entity for all that moves together. */
    fun assemble(parts: List<Group>, into: Entity, coats: Map<String, Material> = emptyMap()): List<Mover> = parts.mapNotNull { g ->
        val made = g.pieces.map { p -> part(p.name, p.mesh, coats[p.name] ?: if (p.rgb == p.finish.rgb) of(p.finish) else own(p.finish, p.rgb), tileOf(p.finish)) }
        val one = made.singleOrNull() ?: Entity().named("group_${g.pieces[0].name}").also { e -> made.forEach { e.addChild(it) } }
        into.addChild(one)
        g.pose?.let { Mover(one, it) }
    }

    fun dress(e: Entity, mesh: MeshResource, material: Material, shadow: Boolean = true) {
        e.components.set(ModelComponent(mesh, material))
        if (shadow) e.components.set(DynamicShadowComponent(true, true, false))
        if (hasStudio) e.components.set(ImageBasedLightReceiverComponent(studio))
    }

    /** A soft light painted on a flat square that looks along +z, 1 by 1 metre before scaling. */
    fun glow(long: Boolean): Pair<Entity, UnlitMaterial> {
        val m = UnlitMaterial.create(BlendingMode.TRANSPARENT).also {
            it.toGlobal(); made.add(it); it.setBaseColorTexture(if (long) band else spot); it.setDepthWrite(false); it.setCullingMode(MaterialCullingMode.NONE)
        }
        return Entity().named(if (long) "band" else "spot").also { it.components.set(ModelComponent(square, m)) } to m
    }

    /** A mist or flame: see-through and shining by itself, so it can be brighter than white. */
    fun shining(picture: Boolean): PhysicallyBasedMaterial = PhysicallyBasedMaterial.create(BlendingMode.TRANSPARENT).also {
        it.toGlobal(); made.add(it)
        if (picture) { it.setBaseColorTexture(spot); it.setCullingMode(MaterialCullingMode.NONE) }
        it.setDepthWrite(false); it.setMetallic(0f); it.setRoughness(1f)
    }

    fun blaze(): Pair<Entity, PhysicallyBasedMaterial> = shining(true).let { m -> Entity().named("blaze").also { it.components.set(ModelComponent(square, m)) } to m }

    private val feel by lazy { PhysicsMaterialResource(0.6f, 0.6f, 0f) }

    fun touchable(e: Entity, size: Vector3, middle: Vector3, hover: Boolean = false) {
        val shape = ShapeResource.createBox(size).offsetByTranslation(middle)
        e.components.set(CollisionComponent(listOf(shape), feel))
        e.components.set(InteractableComponent())
        if (hover) e.components.set(HoverEffectComponent())
    }

    fun studioLevel(exponent: Float) { studio.components.get(ImageBasedLightComponent::class.java)?.intensityExponent = exponent }

    // ---- sound ----

    val voice = Entity().named("voice").also { it.components.set(ObjectAudioComponent()) }
    private val sounds = HashMap<String, AudioResource>()

    fun load(sound: String) {
        try { sounds[sound] = AudioResource.load(sound, "asset://sound/$sound.wav", LoadType.FROM_ASSETS) } catch (e: Exception) { Log.e(TAG, "sound $sound did not load", e) }
    }

    /** Set while a thing that stands on the shelf moves: only the one on stage is heard. */
    var quiet = false

    fun play(name: String) {
        if (quiet) return
        val playing = sounds[name]?.let { voice.playAudio(it) }
        Log.i(TAG, "sound $name ${if (playing != null) "started" else "missing"}")
    }

    fun close() { release(made.toList()); sounds.values.forEach { it.close() } }

    // ---- light ----

    private fun lightStudio(): Boolean = try {
        val map = TextureResource.load("studio.hdr", LoadType.FROM_ASSETS, ImageBasedLightingGenerationOption())
        studio.components.set(ImageBasedLightComponent(ImageBasedLightSource.Single(map), 0f))
        Log.i(TAG, "studio light map loaded")
        true
    } catch (e: Exception) {
        Log.e(TAG, "no studio light map, the room's own light stays", e)
        false
    }

    private val spot by lazy { Textures.spark() }

    /** White that fades to the four rims: soft in height, flat along the length. */
    private val band by lazy {
        val w = 128
        val h = 64
        val px = IntArray(w * h) { i ->
            val x = ((i % w) + 0.5f) / w * 2 - 1
            val y = ((i / w) + 0.5f) / h * 2 - 1
            val v = (255 * (1 - abs(y)).pow(3) * (1f - abs(x)).coerceIn(0f, 0.12f) / 0.12f).toInt().coerceIn(0, 255)
            (v shl 24) or 0xFFFFFF
        }
        TextureResource.create(Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888))
    }

    private val square by lazy {
        val n = Vector3(0f, 0f, 1f)
        MeshResource.createWithMeshModel(MeshModel(
            listOf(Vector3(-0.5f, -0.5f, 0f), Vector3(0.5f, -0.5f, 0f), Vector3(0.5f, 0.5f, 0f), Vector3(-0.5f, 0.5f, 0f)), listOf(0, 1, 2, 0, 2, 3),
            listOf(n, n, n, n), emptyList(), listOf(Vector2(0f, 0f), Vector2(1f, 0f), Vector2(1f, 1f), Vector2(0f, 1f)),
        ), null, "square")
    }

    companion object {
        /** So many shapes are handed over at the same time. */
        private const val HANDS = 4

        const val TILE = 0.12f

        fun tileOf(f: Finish) = when { f == Finish.WOOD -> 0.42f; f.name.endsWith("_CUT") -> 0.16f; else -> TILE }

        /** The slow glow of a thing that waits to be taken, 0 to 1. */
        fun asks(clock: Float) = 0.5f - 0.5f * kotlin.math.cos(clock * 2.6f)
        fun glowing(rgb: Int, k: Float) = colour(rgb).let { Color4(it.red * k, it.green * k, it.blue * k, 1f) }

        /** A screen colour in the renderer's linear light. */
        fun colour(rgb: Int, alpha: Float = 1f): Color4 {
            fun ch(s: Int) = ((rgb shr s and 255) / 255f).pow(2.2f)
            return Color4(ch(16), ch(8), ch(0), alpha)
        }

        /** The numbers as they are: metals were matched by eye this way. */
        fun plain(rgb: Int) = Color4((rgb shr 16 and 255) / 255f, (rgb shr 8 and 255) / 255f, (rgb and 255) / 255f, 1f)
    }
}
