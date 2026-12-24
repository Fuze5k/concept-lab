package dev.conceptlab.core.lock

import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.tan

/**
 * Draws the lock without the SDK or an emulator, to check shapes and motion: `tools/lock-preview.sh OUT_DIR`.
 * Plain diffuse and a highlight, no shadows: this says nothing about how it looks on the headset.
 */
private class Canvas(val w: Int, val h: Int, val eye: V3, look: V3, fovDeg: Float) {
    val image = BufferedImage(w, h, BufferedImage.TYPE_INT_RGB)
    val depth = FloatArray(w * h) { Float.MAX_VALUE }
    val f = (look - eye).unit()
    val r = f.cross(V3(0f, 1f, 0f)).unit()
    val u = r.cross(f)
    val k = h / 2 / tan(Math.toRadians(fovDeg / 2.0)).toFloat()

    init { for (y in 0 until h) for (x in 0 until w) image.setRGB(x, y, 0x55585c) }

    fun draw(m: Mesh, colour: Int, place: (V3) -> V3 = { it }, spin: (V3) -> V3 = { it }, glow: Boolean = false) {
        val p = m.positions.map { place(it) - eye }.map { V3(it.dot(r), it.dot(u), it.dot(f)) }
        val n = m.normals.map(spin)
        val light = V3(-0.45f, 0.75f, 0.6f).unit()
        for (t in m.indices.indices step 3) {
            val i = IntArray(3) { m.indices[t + it] }
            if (i.any { p[it].z < 0.05f }) continue
            val sx = FloatArray(3) { w / 2 + p[i[it]].x / p[i[it]].z * k }
            val sy = FloatArray(3) { h / 2 - p[i[it]].y / p[i[it]].z * k }
            val area = (sx[1] - sx[0]) * (sy[2] - sy[0]) - (sx[2] - sx[0]) * (sy[1] - sy[0])
            if (area >= 0f) continue // the back of a triangle
            for (y in max(0, sy.min().toInt())..min(h - 1, sy.max().toInt() + 1)) for (x in max(0, sx.min().toInt())..min(w - 1, sx.max().toInt() + 1)) {
                val a = ((sx[1] - x) * (sy[2] - y) - (sx[2] - x) * (sy[1] - y)) / area
                val b = ((sx[2] - x) * (sy[0] - y) - (sx[0] - x) * (sy[2] - y)) / area
                val c = 1 - a - b
                if (a < 0 || b < 0 || c < 0) continue
                val z = 1f / (a / p[i[0]].z + b / p[i[1]].z + c / p[i[2]].z)
                if (z >= depth[y * w + x]) continue
                depth[y * w + x] = z
                val nn = (n[i[0]] * a + n[i[1]] * b + n[i[2]] * c).unit()
                val half = (light - f).unit()
                val d = if (glow) 1f else 0.28f + 0.72f * max(0f, nn.dot(light))
                val s = if (glow) 0f else 0.5f * max(0f, nn.dot(half)).pow(40)
                fun ch(v: Int) = min(255f, (v and 255) * d + 255 * s).toInt()
                image.setRGB(x, y, (ch(colour shr 16) shl 16) or (ch(colour shr 8) shl 8) or ch(colour))
            }
        }
    }
}

private fun about(axis: Char, deg: Float): (V3) -> V3 {
    val c = cos(Math.toRadians(deg.toDouble())).toFloat()
    val s = sin(Math.toRadians(deg.toDouble())).toFloat()
    return if (axis == 'x') { v -> V3(v.x, v.y * c - v.z * s, v.y * s + v.z * c) } else { v -> V3(v.x * c - v.y * s, v.x * s + v.y * c, v.z) }
}

private fun render(m: LockMachine, eye: V3, look: V3, fov: Float, out: File) {
    val cv = Canvas(1280, 800, eye, look, fov)
    val turn = about('x', m.turn)
    val brass = 0xC9A24A
    val cut = 0xE3C98A
    cv.draw(LockShapes.housing(), 0x8C6A33)
    cv.draw(LockShapes.housingCut(), 0xA8853F)
    cv.draw(LockShapes.plug(), brass, turn, turn)
    cv.draw(LockShapes.plugCut(), cut, turn, turn)
    cv.draw(LockShapes.keywayWall(), 0x3A2E1C, turn, turn)
    cv.draw(LockShapes.cam(), 0xB0B4BA, turn, turn)
    for (i in 0..4) {
        val x = Lock.PIN_X[i]
        val put = { v: V3 -> turn(V3(v.x + x, v.y + m.foot[i], v.z)) }
        cv.draw(LockShapes.keyPin(i), 0xC4693F, put, turn)
        cv.draw(LockShapes.split(i), if (m.onEdge(i) > 0.5f) 0xFFE08A else 0xE03020, put, turn, glow = true)
        cv.draw(LockShapes.driver(), 0x9FB4C8, { v -> V3(v.x + x, v.y + m.driverFoot(i), v.z) })
        val from = m.driverFoot(i) + Lock.DRIVER_LENGTH
        cv.draw(LockShapes.spring(), 0xD5D8DC, { v -> V3(v.x + x, from + v.y * (Lock.CHAMBER_TOP - from) / LockShapes.SPRING_LENGTH, v.z) })
    }
    for (k in KeyId.entries) {
        val used = m.key == k
        val hang = about('z', 90f)
        val place = { v: V3 ->
            if (used) turn(v + V3(m.slide, 0f, 0f))
            else hang(v - V3(Lock.BOW_HOLE + 0.013f, 0f, 0f)) + V3(LockShapes.HOOK_X[k.ordinal], LockShapes.RAIL_Y, LockShapes.HOOK_Z)
        }
        cv.draw(LockShapes.key(m.bitting(k)), if (k == KeyId.GOLD) 0xE8C35A else 0xC2C7CE, place, if (used) turn else hang)
        cv.draw(LockShapes.keyGroove(), 0x4A4436, place, if (used) turn else hang)
    }
    cv.draw(LockShapes.plate(), 0x4A2F22)
    cv.draw(LockShapes.plateTrim(), brass)
    cv.draw(LockShapes.foot(), brass)
    cv.draw(LockShapes.rail(), brass)
    ImageIO.write(cv.image, "png", out)
}

fun main(args: Array<String>) {
    val dir = File(args[0]).also { it.mkdirs() }
    val eye = V3(0.12f, 0.30f, 1.05f)
    val look = V3(0.13f, 0.02f, 0f)
    fun run(k: KeyId?, seconds: Float, name: String, near: Boolean = false) {
        val m = LockMachine()
        val log = StringBuilder()
        k?.let(m::tap)
        var t = 0f
        while (t < seconds) { m.advance(1 / 60f); t += 1 / 60f; m.drainSounds().forEach { log.append(" %.2f:%s".format(t, it)) } }
        println("$name ${m.phase} turn=${m.turn} splits=${(0..4).map { "%.1f".format((m.splitHeight(it) - Lock.EDGE) * 1000) }}$log")
        if (near) render(m, V3(0.05f, 0.16f, 0.55f), V3(0.0f, 0.03f, 0f), 40f, File(dir, "$name.png")) else render(m, eye, look, 46f, File(dir, "$name.png"))
    }
    run(null, 0f, "0-idle")
    run(KeyId.STEEL, 1.9f, "1-sliding")
    run(KeyId.STEEL, 6f, "2-wrong", true)
    run(KeyId.GOLD, 4.7f, "3-lined-up", true)
    run(KeyId.GOLD, 8f, "4-open")
    run(KeyId.GOLD, 8f, "5-open-near", true)
}
