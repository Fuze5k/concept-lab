package com.conceptlab.app.content

import dev.conceptlab.core.AnimType
import dev.conceptlab.core.Axis
import dev.conceptlab.core.ConceptScene
import dev.conceptlab.core.FlowPath
import dev.conceptlab.core.Part
import dev.conceptlab.core.Shape
import dev.conceptlab.core.StepState
import com.pico.spatial.core.ecs.CollisionComponent
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.InteractableComponent
import com.pico.spatial.core.ecs.ModelComponent
import com.pico.spatial.core.ecs.TransformComponent
import com.pico.spatial.core.ecs.resource.BlendingMode
import com.pico.spatial.core.ecs.resource.MeshResource
import com.pico.spatial.core.ecs.resource.PhysicallyBasedMaterial
import com.pico.spatial.core.ecs.resource.PhysicsMaterialResource
import com.pico.spatial.core.ecs.resource.ShapeResource
import com.pico.spatial.core.math.Color4
import com.pico.spatial.core.math.Quat
import com.pico.spatial.core.math.Vector3
import kotlin.math.PI
import kotlin.math.sin

/**
 * The 3D side of one ConceptScene: one Entity per part and per flow dot.
 * Every call must come from the main thread (SDK rule). Nothing here is shared between scenes: [close] frees the resources.
 */
class SceneNodes(val scene: ConceptScene) {
    val root = Entity().also { it.setName("model_${scene.id.replace('-', '_')}") }

    private class PartNode(val part: Part, val entity: Entity, val material: PhysicallyBasedMaterial, val baseRot: Quat, val baseScale: Vector3)
    private class DotNode(val flowId: String, val index: Int, val entity: Entity, val material: PhysicallyBasedMaterial)

    private val meshes = mutableMapOf<Shape, MeshResource>()
    private val dotMesh by lazy { MeshResource.createSphere(0.012f) }
    private val parts = scene.parts.map(::buildPart)
    private val byEntity = parts.associateBy { it.entity.id }
    private val dots = scene.flows.flatMap { f -> List(f.dots) { i -> buildDot(f.id, i, f.color) } }
    private var step = 0
    private var selected: String? = null
    private var positions: Map<String, List<Double>> = StepState.positionsAt(scene, 0)

    init {
        root.components.set(TransformComponent(Vector3(0f, -0.2f, 0f), turntable(0f), Vector3(ROOT_SCALE, ROOT_SCALE, ROOT_SCALE)))
        parts.forEach { root.addChild(it.entity) }
        dots.forEach { root.addChild(it.entity) }
        apply(0, null)
    }

    /** The part a 3D hit belongs to, or null for an entity that is not one of ours. */
    fun partIdOf(entity: Entity): String? = byEntity[entity.id]?.part?.id

    fun apply(step: Int, selectedPart: String?) {
        this.step = step
        this.selected = selectedPart
        positions = StepState.positionsAt(scene, step)
        val highlight = scene.steps[step].highlight.toSet()
        for (n in parts) {
            val dim = highlight.isNotEmpty() && n.part.id !in highlight && n.part.id != selectedPart
            paint(n.material, tint(n.part.color, n.part.opacity, dim, n.part.id == selectedPart))
            n.entity.components.get(TransformComponent::class.java)?.let { it.position = vec(positions.getValue(n.part.id)) }
        }
        val active = scene.steps[step].flows.toSet()
        for (d in dots) d.entity.enabled = d.flowId in active
    }

    /** Called every frame with elapsed seconds. */
    fun tick(t: Float) {
        root.components.get(TransformComponent::class.java)?.quaternion = turntable(t)
        for (n in parts) {
            val tc = n.entity.components.get(TransformComponent::class.java) ?: continue
            val a = n.part.anim
            val base = vec(positions.getValue(n.part.id))
            if (a == null) continue
            val phase = (t * a.speed).toFloat()
            when (a.type) {
                AnimType.SPIN -> tc.quaternion = axisQuat(a.axis, phase * 2f * PI.toFloat()) * n.baseRot
                AnimType.BOB -> tc.position = base + axisVec(a.axis, 0.012f * sin(phase * 2f * PI.toFloat()))
                AnimType.PULSE -> {
                    val k = 1f + 0.06f * sin(phase * 2f * PI.toFloat())
                    tc.scaleVector = Vector3(n.baseScale.x * k, n.baseScale.y * k, n.baseScale.z * k)
                }
            }
        }
        for (f in scene.flows) {
            if (f.id !in scene.steps[step].flows) continue
            val mine = dots.filter { it.flowId == f.id }
            for (d in mine) {
                val frac = (t * f.speed * 0.5 + d.index.toDouble() / mine.size)
                d.entity.components.get(TransformComponent::class.java)?.position = vec(FlowPath.pointAt(f.points, frac))
            }
        }
    }

    fun close() {
        root.destroy(true)
        meshes.values.forEach { it.close() }
        meshes.clear()
        dotMesh.close()
    }

    private fun buildPart(p: Part): PartNode {
        val e = Entity().also { it.setName(p.id) }
        val mesh = meshes.getOrPut(p.shape) {
            when (p.shape) {
                Shape.BOX -> MeshResource.createBox(Vector3(1f, 1f, 1f), 0f)
                Shape.SPHERE -> MeshResource.createSphere(0.5f)
                Shape.CYLINDER -> MeshResource.createCylinder(1f, 0.5f)
                Shape.CONE -> MeshResource.createCone(1f, 0.5f)
            }
        }
        val mat = PhysicallyBasedMaterial.create(if (p.opacity < 1.0) BlendingMode.TRANSPARENT else BlendingMode.OPAQUE)
        mat.setRoughness(0.55f)
        mat.setMetallic(0.05f)
        paint(mat, tint(p.color, p.opacity, dim = false, selected = false))
        e.components.set(ModelComponent(mesh, mat))
        val q = eulerQuat(p.rot)
        val scale = Vector3(p.size[0].toFloat(), p.size[1].toFloat(), p.size[2].toFloat())
        e.components.set(TransformComponent(vec(p.pos), q, scale))
        val shape = ShapeResource.createBox(Vector3(1f, 1f, 1f))
        e.components.set(CollisionComponent(listOf(shape), PhysicsMaterialResource(0.6f, 0.6f, 0f)))
        e.components.set(InteractableComponent())
        return PartNode(p, e, mat, q, scale)
    }

    private fun buildDot(flowId: String, index: Int, color: String): DotNode {
        val e = Entity().also { it.setName("dot_${flowId}_$index") }
        val mesh = dotMesh
        val mat = PhysicallyBasedMaterial.create(BlendingMode.OPAQUE)
        mat.setBaseColor(rgba(color, 1f))
        mat.setEmissiveColor(rgba(color, 1f))
        e.components.set(ModelComponent(mesh, mat))
        e.components.set(TransformComponent())
        return DotNode(flowId, index, e, mat)
    }

    /** No scene lights in a plain Stage/window: a self-lit share keeps colours readable. */
    private fun paint(m: PhysicallyBasedMaterial, c: Color4) {
        m.setBaseColor(c)
        m.setEmissiveColor(Color4(c.red * 0.45f, c.green * 0.45f, c.blue * 0.45f, 1f))
    }

    private fun tint(hex: String, opacity: Double, dim: Boolean, selected: Boolean): Color4 {
        val c = rgba(hex, opacity.toFloat())
        if (selected) return Color4(minOf(1f, c.red * 1.25f + 0.1f), minOf(1f, c.green * 1.25f + 0.1f), minOf(1f, c.blue * 1.25f + 0.1f), c.alpha)
        if (!dim) return c
        val bg = 0.08f
        return Color4(c.red * 0.25f + bg, c.green * 0.25f + bg, c.blue * 0.25f + bg, c.alpha)
    }

    companion object {
        private const val ROOT_SCALE = 0.38f

        /** A slow swing of ±28° around Y with a small downward tilt, so depth reads without a hand. */
        private fun turntable(t: Float): Quat =
            axisQuat(Axis.X, -0.2f) * axisQuat(Axis.Y, 0.49f * sin(t * 0.35f))

        fun rgba(hex: String, alpha: Float): Color4 {
            val r = hex.substring(1, 3).toInt(16) / 255f
            val g = hex.substring(3, 5).toInt(16) / 255f
            val b = hex.substring(5, 7).toInt(16) / 255f
            return Color4(r, g, b, alpha)
        }

        fun vec(v: List<Double>) = Vector3(v[0].toFloat(), v[1].toFloat(), v[2].toFloat())
        private operator fun Vector3.plus(o: Vector3) = Vector3(x + o.x, y + o.y, z + o.z)

        private fun axisVec(a: Axis, d: Float) = when (a) {
            Axis.X -> Vector3(d, 0f, 0f)
            Axis.Y -> Vector3(0f, d, 0f)
            Axis.Z -> Vector3(0f, 0f, d)
        }

        private fun axisQuat(a: Axis, rad: Float) = Quat(axisVec(a, 1f), rad)

        /** The format's rotation order: R = Rz * Ry * Rx, degrees (spec/FORMAT.md). */
        fun eulerQuat(deg: List<Double>): Quat {
            val k = (PI / 180.0).toFloat()
            return axisQuat(Axis.Z, deg[2].toFloat() * k) * axisQuat(Axis.Y, deg[1].toFloat() * k) * axisQuat(Axis.X, deg[0].toFloat() * k)
        }
    }
}
