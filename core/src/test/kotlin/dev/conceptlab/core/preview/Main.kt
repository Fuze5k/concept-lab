package dev.conceptlab.core.preview

import dev.conceptlab.core.engine.Engine
import dev.conceptlab.core.engine.EngineShapes
import dev.conceptlab.core.engine.Stroke
import dev.conceptlab.core.lock.KeyId
import dev.conceptlab.core.lock.Lock
import dev.conceptlab.core.lock.LockMachine
import dev.conceptlab.core.lock.LockShapes
import dev.conceptlab.core.scene.Form
import dev.conceptlab.core.scene.DriveKind
import dev.conceptlab.core.scene.Item
import dev.conceptlab.core.scene.SceneCheck
import dev.conceptlab.core.scene.SceneModel
import dev.conceptlab.core.scene.SceneResult
import dev.conceptlab.core.scene.finish
import dev.conceptlab.core.scene.rgb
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
        "watch" -> watch(dir)
        // the exact text the app sends: prompt FORMAT.md example.json "topic"
        "prompt" -> File(dir, "prompt.txt").writeText(dev.conceptlab.core.scene.ScenePrompt.system(File(args[2]).readText(), File(args[3]).readText()) + "\n\n=== USER ===\n" + dev.conceptlab.core.scene.ScenePrompt.ask(args[4]))
        "check" -> args.drop(2).forEach { f -> check(File(f)) }
        "scene" -> args.drop(2).forEach { f -> check(File(f))?.let { scene(dir, File(f).nameWithoutExtension, it) } }
    }
}

private fun lock(dir: File) {
    fun run(k: KeyId?, seconds: Float, name: String, near: Boolean = false, back: Boolean = false) {
        val m = LockMachine()
        val log = StringBuilder()
        k?.let(m::tap)
        var t = 0f
        while (t < seconds) { m.advance(1 / 60f); t += 1 / 60f; m.drainSounds().forEach { log.append(" %.2f:%s".format(t, it)) } }
        println("$name ${m.phase} turn=${m.turn} door=${m.door} splits=${(0..4).map { "%.1f".format((m.splitHeight(it) - Lock.EDGE) * 1000) }}$log".take(170))
        val cv = if (back) Canvas(1280, 800, V3(-0.45f, 0.20f, -0.90f), V3(0.02f, 0.02f, 0f), 46f) else if (near) Canvas(1280, 800, V3(-0.05f, 0.16f, 0.62f), V3(-0.05f, 0.0f, 0f), 44f) else Canvas(1280, 800, V3(0.05f, 0.13f, 0.95f), V3(0.02f, 0.02f, 0f), 46f)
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
    run(KeyId.GOLD, 27f, "3-open")
    run(KeyId.GOLD, 27f, "4-back", back = true)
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

/** Prints what is wrong, in the words that would go back to the model. */
private fun check(file: File): SceneModel? = when (val r = SceneCheck.read(file.readText())) {
    is SceneResult.Ok -> r.model.also { println("${file.name}: ok, ${it.scene.parts.size} parts, ${it.items.size} things, ${it.triangles} triangles") }
    is SceneResult.Bad -> { println("${file.name}: ${r.issues.size} problems\n" + dev.conceptlab.core.scene.ScenePrompt.repair(r.issues)); null }
}

private fun scene(dir: File, name: String, m: SceneModel) {
    val meshes = m.scene.parts.associate { it.id to m.mesh(it) }
    fun draw(u: Float, step: Int, file: String, cv: Canvas) {
        var s = m.start()
        for (i in 1..20) s = m.move(s, u * i / 20f, step)
        val poses = m.poses(s)
        val glass = m.scene.steps[step].glass
        fun one(i: Item) {
            val p = i.part
            if (!m.shown(i, step)) return
            val loop = p.shape is Form.Chain || p.shape is Form.Band
            val mesh = if (p.shape is Form.Chain) m.mesh(p, m.run(p, s)) else meshes.getValue(p.id)
            cv.draw(mesh, p.rgb, if (loop) Pose() else poses[i.index], if (p.id in glass || p.finish.finish == Finish.GLASS) 0.3f else 1f, p.finish.finish == Finish.LIGHT)
        }
        m.items.filter { it.part.id !in glass && it.part.finish.finish != Finish.GLASS }.forEach(::one)
        m.items.filter { it.part.id in glass || it.part.finish.finish == Finish.GLASS }.forEach(::one)
        cv.draw(dev.conceptlab.core.shape.Furniture.slab(0.56f, 0.26f, 0.12f, 0.03f, 0.0045f), Finish.WOOD.rgb)
        cv.save(File(dir, "$name-$file.png"))
    }
    m.scene.steps.forEachIndexed { i, t ->
        val u = if (m.scene.drive.kind == DriveKind.SLIDE) t.play!!.let { (it[0] + it[1]) / 2 } else 0.3f + i * 0.37f
        draw(u, i, "step${i + 1}", Canvas(760, 760, V3(0.04f, 0.30f, 0.90f), V3(0f, 0.19f, 0f), 34f))
    }
    draw(0.5f, 0, "side", Canvas(760, 760, V3(0.62f, 0.38f, 0.66f), V3(0f, 0.18f, 0f), 34f))
    draw(0.5f, 0, "back", Canvas(760, 760, V3(-0.40f, 0.34f, -0.80f), V3(0f, 0.18f, 0f), 34f))
}

private fun watch(dir: File) {
    val kit = dev.conceptlab.core.watch.WatchShapes.Kit()
    println("${kit.parts.values.flatten().sumOf { it.mesh.triangles }} triangles, springs ${kit.coils[0].triangles} and ${kit.hairs[0].triangles}")
    fun draw(name: String, wound: Float, seconds: Float, cv: Canvas) {
        val m = dev.conceptlab.core.watch.WatchMachine()
        if (wound > 0f) { val c = dev.conceptlab.core.watch.Watch.BARREL; m.grabKey(c.a + 0.05f, c.b); for (i in 1..(wound * 60).toInt()) (i / 60f * 2 * Math.PI.toFloat()).let { a -> m.pull(c.a + 0.05f * kotlin.math.cos(a), c.b - 0.05f * kotlin.math.sin(a)); m.advance(0.01f) }; m.letGo() }
        for (i in 0 until (seconds * 60).toInt()) m.advance(1 / 60f)
        for ((a, pieces) in kit.parts) dev.conceptlab.core.watch.WatchShapes.place(a, m).let { at -> pieces.forEach { cv.draw(it.mesh, it.rgb, at) } }
        val b = dev.conceptlab.core.watch.Watch.BARREL; val w = dev.conceptlab.core.watch.Watch.BALANCE
        cv.draw(kit.coils[dev.conceptlab.core.watch.WatchShapes.coil(m.wound)], 0x2A4A8C, Pose(V3(b.a, b.b, 0f)))
        cv.draw(kit.hairs[dev.conceptlab.core.watch.WatchShapes.hair(m.balance)], 0x2A4A8C, Pose(V3(w.a, w.b, 0f)))
        cv.save(File(dir, "$name.png"))
        println("$name ${m.phase} wound ${m.wound} balance ${m.balance} fork ${m.fork}")
    }
    fun all() = Canvas(1200, 900, V3(0.03f, 0.24f, 0.72f), V3(0f, 0.145f, 0f), 34f)
    draw("0-slack", 0f, 0f, all()); draw("1-wound", 2.6f, 6.3f, all())
    draw("2-heart", 1.2f, 6.02f, Canvas(1200, 900, V3(0.07f, 0.20f, 0.32f), V3(0.07f, 0.192f, 0f), 30f))
    draw("3-side", 1.5f, 6.4f, Canvas(1200, 900, V3(0.45f, 0.30f, 0.50f), V3(0f, 0.145f, 0f), 34f))
}
