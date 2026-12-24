package dev.conceptlab.core.preview

import dev.conceptlab.core.shape.Finish
import dev.conceptlab.core.shape.Mesh
import dev.conceptlab.core.shape.Piece
import dev.conceptlab.core.shape.Pose
import dev.conceptlab.core.shape.V3
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.tan

/** Draws pieces without the SDK or an emulator, to check shapes and motion. No shadows, no reflections: it says nothing about the final look. */
class Canvas(val w: Int, val h: Int, val eye: V3, look: V3, fovDeg: Float, back: Int = 0x55585c) {
    private val image = BufferedImage(w, h, BufferedImage.TYPE_INT_RGB)
    private val depth = FloatArray(w * h) { Float.MAX_VALUE }
    private val f = (look - eye).unit()
    private val r = f.cross(V3(0f, 1f, 0f)).unit()
    private val u = r.cross(f)
    private val k = h / 2 / tan(Math.toRadians(fovDeg / 2.0)).toFloat()
    private val light = V3(-0.45f, 0.75f, 0.6f).unit()
    private val half = (light - f).unit()

    init { for (y in 0 until h) for (x in 0 until w) image.setRGB(x, y, back) }

    fun draw(piece: Piece, pose: Pose = Pose(), alpha: Float = if (piece.finish == Finish.GLASS) 0.28f else 1f) =
        draw(piece.mesh, piece.rgb, pose, alpha, piece.finish == Finish.LIGHT)

    fun draw(m: Mesh, colour: Int, pose: Pose = Pose(), alpha: Float = 1f, glow: Boolean = false) {
        val p = m.positions.map { pose.at(it) - eye }.map { V3(it.dot(r), it.dot(u), it.dot(f)) }
        val n = m.normals.map { pose.turn.turn(it) }
        for (t in m.indices.indices step 3) {
            val i0 = m.indices[t]; val i1 = m.indices[t + 1]; val i2 = m.indices[t + 2]
            val a0 = p[i0]; val a1 = p[i1]; val a2 = p[i2]
            if (a0.z < 0.05f || a1.z < 0.05f || a2.z < 0.05f) continue
            val x0 = w / 2 + a0.x / a0.z * k; val y0 = h / 2 - a0.y / a0.z * k
            val x1 = w / 2 + a1.x / a1.z * k; val y1 = h / 2 - a1.y / a1.z * k
            val x2 = w / 2 + a2.x / a2.z * k; val y2 = h / 2 - a2.y / a2.z * k
            val area = (x1 - x0) * (y2 - y0) - (x2 - x0) * (y1 - y0)
            if (area >= 0f) continue // the back of a triangle
            for (y in max(0, min(y0, min(y1, y2)).toInt())..min(h - 1, max(y0, max(y1, y2)).toInt() + 1))
                for (x in max(0, min(x0, min(x1, x2)).toInt())..min(w - 1, max(x0, max(x1, x2)).toInt() + 1)) {
                    val a = ((x1 - x) * (y2 - y) - (x2 - x) * (y1 - y)) / area
                    val b = ((x2 - x) * (y0 - y) - (x0 - x) * (y2 - y)) / area
                    val c = 1 - a - b
                    if (a < 0 || b < 0 || c < 0) continue
                    val z = 1f / (a / a0.z + b / a1.z + c / a2.z)
                    val at = y * w + x
                    if (z >= depth[at]) continue
                    if (alpha > 0.95f) depth[at] = z
                    val nn = (n[i0] * a + n[i1] * b + n[i2] * c).unit()
                    val d = if (glow) 1f else 0.28f + 0.72f * max(0f, nn.dot(light))
                    val s = if (glow) 0f else 0.5f * max(0f, nn.dot(half)).pow(40)
                    val old = image.getRGB(x, y)
                    fun ch(shift: Int): Int {
                        val v = min(255f, (colour shr shift and 255) * d + 255 * s)
                        return (v * alpha + (old shr shift and 255) * (1 - alpha)).toInt()
                    }
                    image.setRGB(x, y, (ch(16) shl 16) or (ch(8) shl 8) or ch(0))
                }
        }
    }

    fun save(out: File) { ImageIO.write(image, "png", out) }
}
