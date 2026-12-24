package com.conceptlab.app.lock

import android.graphics.Bitmap
import com.pico.spatial.core.ecs.resource.TextureCreateOption
import com.pico.spatial.core.ecs.resource.TextureMipmapMode
import com.pico.spatial.core.ecs.resource.TextureResource
import kotlin.math.PI
import kotlin.math.pow
import kotlin.math.sin
import kotlin.random.Random

/** Surfaces painted in code. All of them repeat without a seam. */
object Textures {
    private const val N = 512

    private fun create(pixel: (Int, Int) -> Int): TextureResource {
        val px = IntArray(N * N) { pixel(it % N, it / N) }
        return TextureResource.create(Bitmap.createBitmap(px, N, N, Bitmap.Config.ARGB_8888), TextureCreateOption().also { it.mipmapMode = TextureMipmapMode.GENERATE_ALL })
    }

    private fun grey(v: Float) = (v.coerceIn(0f, 1f) * 255).toInt().let { (255 shl 24) or (it shl 16) or (it shl 8) or it }

    /** Smooth noise that repeats after [N] texels, [cells] waves across. */
    private fun wavy(seed: Int, cells: Int): FloatArray {
        val r = Random(seed)
        val knots = FloatArray(cells) { r.nextFloat() * 2 - 1 }
        return FloatArray(N) { i ->
            val p = i.toFloat() / N * cells
            val a = p.toInt()
            val t = (p - a).let { it * it * (3 - 2 * it) }
            knots[a % cells] * (1 - t) + knots[(a + 1) % cells] * t
        }
    }

    /** Fine lines along the first texture axis, as from a polishing belt. */
    fun brushed(seed: Int): TextureResource {
        val r = Random(seed)
        val line = FloatArray(N) { r.nextFloat() }
        val broad = wavy(seed + 1, 24)
        val drift = List(8) { wavy(seed + 2 + it, 5) }
        return create { x, y -> grey(0.90f + 0.09f * (line[y] - 0.5f) + 0.045f * broad[y] + 0.030f * drift[y * 8 / N][x]) }
    }

    /** The marks of a fine saw: close, straight lines, nothing that could pass for wood grain. */
    fun sawn(seed: Int): TextureResource {
        val r = Random(seed)
        val line = FloatArray(N) { r.nextFloat() }
        val soft = FloatArray(N) { (line[it] + line[(it + 1) % N]) / 2 }
        return create { x, y -> grey(0.93f + 0.12f * (soft[y] - 0.5f) + 0.02f * sin(2 * PI.toFloat() * x / N)) }
    }

    /** A round soft light, for the head of the running line. */
    fun spark(): TextureResource = create { x, y ->
        val d = kotlin.math.hypot((x + 0.5f) / N * 2 - 1, (y + 0.5f) / N * 2 - 1).coerceAtMost(1f)
        val v = (255 * (1 - d).pow(2.6f)).toInt()
        (v shl 24) or 0xFFFFFF
    }

    /** Dark walnut with long grain. */
    fun walnut(seed: Int): TextureResource {
        val rings = wavy(seed, 18)
        val fine = wavy(seed + 5, 150)
        val bend = wavy(seed + 9, 3)
        return create { x, y ->
            val at = (y + 9 * bend[x]).toInt().mod(N)
            val pore = if (fine[(at * 3).mod(N)] > 0.80f) 0.72f else 1f
            val v = (0.50f + 0.22f * rings[at] + 0.10f * fine[at]).coerceIn(0f, 1f) * pore
            fun ch(low: Float, high: Float) = ((low + (high - low) * v).pow(1 / 2.2f) * 255).toInt().coerceIn(0, 255)
            (255 shl 24) or (ch(0.020f, 0.120f) shl 16) or (ch(0.009f, 0.052f) shl 8) or ch(0.006f, 0.028f)
        }
    }
}
