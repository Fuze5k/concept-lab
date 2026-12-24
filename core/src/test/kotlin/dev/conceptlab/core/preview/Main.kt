package dev.conceptlab.core.preview

import dev.conceptlab.core.engine.Engine
import dev.conceptlab.core.engine.EngineShapes
import dev.conceptlab.core.engine.Stroke
import dev.conceptlab.core.lock.KeyId
import dev.conceptlab.core.lock.Lock
import dev.conceptlab.core.lock.LockMachine
import dev.conceptlab.core.lock.LockShapes
import dev.conceptlab.core.shape.Finish
import dev.conceptlab.core.shape.Pose
import dev.conceptlab.core.shape.Q
import dev.conceptlab.core.shape.V3
import java.io.File

/** `tools/preview.sh OUT_DIR lock`: pictures of the exhibits, drawn offline. */
fun main(args: Array<String>) {
    val dir = File(args[0]).also { it.mkdirs() }
    when (args[1]) {
        "lock" -> lock(dir)
        "engine" -> engine(dir)
    }
}

private fun lock(dir: File) {
    fun run(k: KeyId?, seconds: Float, name: String, near: Boolean = false) {
        val m = LockMachine()
        val log = StringBuilder()
        k?.let(m::tap)
        var t = 0f
        while (t < seconds) { m.advance(1 / 60f); t += 1 / 60f; m.drainSounds().forEach { log.append(" %.2f:%s".format(t, it)) } }
        println("$name ${m.phase} turn=${m.turn} door=${m.door} splits=${(0..4).map { "%.1f".format((m.splitHeight(it) - Lock.EDGE) * 1000) }}$log".take(170))
        val cv = if (near) Canvas(1280, 800, V3(-0.05f, 0.16f, 0.62f), V3(-0.05f, 0.0f, 0f), 44f) else Canvas(1280, 800, V3(0.05f, 0.13f, 0.95f), V3(0.02f, 0.02f, 0f), 46f)
        val turn = Pose(turn = Q.x(m.turn))
        fun f(x: Finish) = x.rgb
        cv.draw(LockShapes.housing(), f(Finish.BRONZE)); cv.draw(LockShapes.housingCut(), f(Finish.BRONZE_CUT))
        cv.draw(LockShapes.plug(), f(Finish.BRASS), turn); cv.draw(LockShapes.plugCut(), f(Finish.BLUED), turn); cv.draw(LockShapes.keywayWall(), f(Finish.SHADOW), turn)
        cv.draw(LockShapes.tail(), f(Finish.STEEL), turn)
        for (i in 0..4) {
            val x = Lock.PIN_X[i]
            val put = Pose(V3(x, m.foot[i], 0f)).within(turn)
            cv.draw(LockShapes.keyPin(i), f(Finish.COPPER), put)
            cv.draw(LockShapes.split(i), if (m.onEdge(i) > 0.5f) 0xFFE08A else 0xE03020, put, glow = true)
            cv.draw(LockShapes.driver(), f(Finish.STEEL), Pose(V3(x, m.driverFoot(i), 0f)))
            val from = m.driverFoot(i) + Lock.DRIVER_LENGTH
            cv.draw(LockShapes.spring(), f(Finish.WIRE), Pose(V3(x, from, 0f), scale = V3(1f, (Lock.CHAMBER_TOP - from) / LockShapes.SPRING_LENGTH, 1f)))
        }
        for (key in KeyId.entries) {
            val hang = Q.z(90f)
            val pose = if (m.key == key) Pose(V3(m.slide, 0f, 0f), Q.x(m.turn)) else
                Pose(V3(LockShapes.HOOK_X[key.ordinal], LockShapes.RAIL_Y, LockShapes.HOOK_Z) - hang.turn(V3(Lock.BOW_HOLE + 0.013f, 0f, 0f)), hang)
            cv.draw(LockShapes.key(m.bitting(key)), f(if (key == KeyId.GOLD) Finish.GOLD else Finish.NICKEL), pose)
        }
        cv.draw(LockShapes.bolt(), f(Finish.STEEL), Pose(V3(0f, LockShapes.boltHeight(m.turn), 0f)))
        cv.draw(LockShapes.boltGuides(), f(Finish.BRASS)); cv.draw(LockShapes.cabinet(), f(Finish.WOOD))
        val door = Pose(V3(LockShapes.CAB_LEFT, LockShapes.DOOR_Y, LockShapes.DOOR_Z), Q.y(-LockShapes.DOOR_SWING * m.door))
        cv.draw(LockShapes.door(), 0x0E4A4E, door); cv.draw(LockShapes.doorTrim(), f(Finish.BRASS), door)
        cv.draw(LockShapes.stoneStand(), f(Finish.BRASS)); cv.draw(LockShapes.stone(), 0xD8203A, Pose(LockShapes.STONE))
        cv.draw(LockShapes.plate(), f(Finish.WOOD)); cv.draw(LockShapes.plateTrim(), f(Finish.BRASS)); cv.draw(LockShapes.foot(), f(Finish.BRASS)); cv.draw(LockShapes.rail(), f(Finish.BRASS))
        cv.save(File(dir, "$name.png"))
    }
    run(null, 0f, "0-idle")
    run(KeyId.STEEL, 6f, "1-wrong", true)
    run(KeyId.GOLD, 5.2f, "2-ready", true)
    run(KeyId.GOLD, 12f, "3-open")
}

private fun engine(dir: File) {
    val parts = EngineShapes.parts()
    println("pieces ${parts.size}, triangles ${parts.sumOf { it.piece.mesh.triangles }}")
    val column = EngineShapes.column()
    val gable = EngineShapes.gable()
    val ball = EngineShapes.molecule()
    fun draw(a: Float, name: String, cv: Canvas) {
        for (p in parts) cv.draw(p.piece, p.pose?.invoke(a) ?: Pose())
        for (s in Stroke.entries) cv.draw(EngineShapes.quarter(s), EngineShapes.COLOURS[s.ordinal])
        val g = Engine.gas(a)
        for (i in 0 until Engine.MOLECULES) Engine.molecule(i, a)?.let { (v, k) -> cv.draw(ball, if (Engine.turn(a) in 545f..720f || v.x > 0.05f) 0x8D8781 else if (v.x < -0.05f) 0x4FB4FF else g.rgb, Pose(v, scale = V3(k, k, k)), glow = true) }
        val c = Engine.crown(a)
        cv.draw(column, g.rgb, Pose(V3(0f, c, 0f), scale = V3(1f, Engine.DECK - c, 1f)), g.thick, true)
        cv.draw(gable, g.rgb, Pose(), g.thick, true)
        cv.save(File(dir, "$name.png"))
    }
    for (a in listOf(60f, 120f, 270f, 345f, 385f, 440f, 600f, 660f)) draw(a, "e%03d".format(a.toInt()), Canvas(620, 860, V3(0f, 0.16f, 0.95f), V3(0f, 0.10f, 0f), 36f))
    draw(110f, "side", Canvas(1000, 1000, V3(0.55f, 0.25f, 0.70f), V3(0f, 0.09f, -0.03f), 38f))
    draw(110f, "back", Canvas(1000, 1000, V3(-0.62f, 0.25f, -0.70f), V3(0f, 0.09f, -0.03f), 38f))
}
