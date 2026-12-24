package com.conceptlab.app.ask

import com.conceptlab.app.room.Exhibit
import com.conceptlab.app.room.Words
import com.conceptlab.app.room.Workshop
import com.conceptlab.app.room.named
import com.conceptlab.app.room.place
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.PointLightComponent
import com.pico.spatial.core.math.Color4
import com.pico.spatial.core.math.Vector3
import dev.conceptlab.core.ask.AskShapes
import dev.conceptlab.core.shape.Finish
import dev.conceptlab.core.shape.Pose
import dev.conceptlab.core.shape.Q
import dev.conceptlab.core.shape.V3
import kotlin.math.exp
import kotlin.math.sin

/** The empty dome: ask, and the machine that answers grows out of it. Its card has fields, so [words] stays empty. */
class AskExhibit(private val shop: Workshop, kit: AskShapes.Kit) : Exhibit {
    override val id = "ask"
    override val question = "Ask anything"
    override val size = 1.12f
    override val wide = 0.33f
    override val root = Entity().named("exhibit_ask")
    override val words: Words? = null

    /** How many parts Claude has named so far; negative while nobody is asking. */
    var named = -1

    private val gold = shop.own(Finish.GOLD)
    private val mark = shop.part("ask_mark", kit.mark, gold)
    private val bits: List<Entity>
    private val light = PointLightComponent(Color4(1f, 0.80f, 0.50f, 1f), 0f, 0.5f)
    private var clock = 0f
    private var busy = 0f
    private val grown: FloatArray

    init {
        root.addChild(shop.part("ask_foot", kit.foot, Finish.WOOD))
        root.addChild(shop.part("ask_ring", kit.ring, Finish.BRASS))
        root.addChild(shop.part("ask_knob", kit.knob, Finish.BRASS))
        val glass = shop.own(Finish.GLASS, 0xDDEEFF).also { it.setBaseColor(Workshop.colour(0xDDEEFF, 0.10f)); it.setRoughness(0.04f) }
        val dome = Entity().named("ask_dome")
        shop.dress(dome, shop.mesh(kit.dome, "ask_dome"), glass, shadow = false)
        shop.touchable(dome, Vector3(0.30f, 0.38f, 0.30f), Vector3(0f, 0.19f, 0f))
        root.addChild(mark)
        val finishes = listOf(Finish.BRASS, Finish.STEEL, Finish.NICKEL, Finish.STEEL, Finish.COPPER)
        val cut = kit.bits.mapIndexed { i, m -> shop.mesh(m, "ask_bit_$i") }
        bits = List(BITS) { i -> Entity().named("bit_$i").also { e -> shop.dress(e, cut[i % cut.size], shop.of(finishes[i % cut.size])); e.enabled = false; root.addChild(e) } }
        grown = FloatArray(BITS)
        root.addChild(Entity().named("ask_lamp").also { it.components.set(light); it.place(Vector3(0f, AskShapes.FOOT + 0.20f, 0.02f)) })
        root.addChild(dome)
        tick(0f)
    }

    override fun tick(dt: Float) {
        clock += dt
        val working = named >= 0
        busy += ((if (working) 1f else 0f) - busy) * (1f - exp(-dt * 2.6f))
        val small = 1f - busy
        mark.enabled = small > 0.02f
        mark.place(Pose(V3(0f, AskShapes.FOOT + 0.158f + 0.006f * sin(clock * 1.4f), 0f), Q.y(26f * sin(clock * 0.8f) + 360f * busy), V3(small, small, small)))
        gold.setEmissiveColor(Color4(0.10f, 0.065f, 0.015f, 1f))
        light.intensity = 26f + 60f * busy
        for ((i, e) in bits.withIndex()) {
            // one more bit for every part that has been named
            grown[i] += ((if (working && i <= named) 1f else 0f) - grown[i]) * (1f - exp(-dt * 3f))
            e.enabled = grown[i] > 0.02f
            if (e.enabled) e.place(AskShapes.bit(i, clock).copy(scale = V3(grown[i], grown[i], grown[i])))
        }
    }

    override fun tap(part: Entity?) = Unit
    override val dusk get() = 0.28f * busy
    override fun rest() = Unit

    private companion object { const val BITS = 16 }
}
