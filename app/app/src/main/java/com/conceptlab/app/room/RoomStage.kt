package com.conceptlab.app.room

import android.content.Context
import android.util.Log
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.conceptlab.app.ask.AskCard
import com.conceptlab.app.ask.AskExhibit
import com.conceptlab.app.ask.Replay
import com.conceptlab.app.ask.Asking
import com.conceptlab.app.engine.EngineExhibit
import com.conceptlab.app.lock.LockExhibit
import com.conceptlab.app.watch.WatchExhibit
import com.pico.spatial.ui.design.ButtonChip
import com.pico.spatial.ui.design.Text
import com.pico.spatial.ui.foundation.content.SpatialView
import com.pico.spatial.ui.foundation.gesture.TargetEntity
import com.pico.spatial.ui.foundation.gesture.detectSpatialDragGesture
import com.pico.spatial.ui.foundation.gesture.detectSpatialTapGesture
import com.pico.spatial.ui.foundation.material.backgroundMaterial
import com.pico.spatial.ui.platform.Material
import dev.conceptlab.core.AnthropicClient
import dev.conceptlab.core.ModelClient
import dev.conceptlab.core.ask.AskShapes
import dev.conceptlab.core.engine.EngineShapes
import dev.conceptlab.core.lock.LockShapes
import dev.conceptlab.core.scene.Made
import dev.conceptlab.core.scene.SceneCheck
import dev.conceptlab.core.scene.SceneMaker
import dev.conceptlab.core.scene.ScenePrompt
import dev.conceptlab.core.scene.SceneResult
import dev.conceptlab.core.shape.Finish
import dev.conceptlab.core.shape.Mesh
import dev.conceptlab.core.shape.Pose
import dev.conceptlab.core.shape.Q
import dev.conceptlab.core.shape.V3
import dev.conceptlab.core.watch.WatchShapes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val SOUNDS = (0..4).flatMap { listOf("pin$it", "chime$it") } + listOf("refuse", "turn", "lift", "door", "valve", "spark", "fire", "stop", "start", "click", "wake", "alive", "tick", "tock", "hush", "knock", "thud") + (60..84).map { "note$it" }

private const val PLACES = 9

/** Said on the first card of a scene that ships with the app. */
private const val RECORDED = "A recorded answer: Claude Sonnet 5.6 wrote it on 25 December 2026, unedited."

/** Machines that Claude built in this session: so many stay on the table. */
private const val KEEP = 2

/** The whole app: a table in the room, things on it, one card. */
@Composable
fun RoomStage() {
    val ctx = LocalContext.current
    var room by remember { mutableStateOf<Room?>(null) }
    var words by remember { mutableStateOf<Words?>(null) }
    var said by remember { mutableStateOf(Words("", "")) }
    var controls by remember { mutableStateOf(emptyList<Pair<String, () -> Unit>>()) }
    var names by remember { mutableStateOf(emptyList<Exhibit>()) }
    var asking by remember { mutableStateOf<Asking>(Asking.Idle) }
    var atDome by remember { mutableStateOf(false) }
    var topic by remember { mutableStateOf("") }
    var key by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()

    /** Asks, waits, checks, and puts the answer on the table. Shapes are worked out beside the main thread. */
    fun build(question: String, live: Boolean, client: (heard: (String) -> Unit) -> ModelClient) {
        val r = room ?: return
        val dome = r.exhibits.filterIsInstance<AskExhibit>().firstOrNull() ?: return
        if (asking is Asking.Working) return
        fun now(a: Asking.Working) = scope.launch { if (asking is Asking.Working) { asking = a; dome.named = a.parts } }
        asking = Asking.Working(question, live, 0, 1, 0); dome.named = 0
        scope.launch {
            var turn = Asking.Working(question, live, 0, 1, 0)
            val made = withContext(Dispatchers.IO) {
                val hear = { text: String -> Regex("\"shape\"").findAll(text).count().let { n -> if (n != turn.parts) { turn = turn.copy(parts = n); now(turn) } } }
                val system = ScenePrompt.system(ctx.read("FORMAT.md"), ctx.read("example-pump.json"))
                try { SceneMaker(client(hear), system).make(question) { attempt, faults -> turn = Asking.Working(question, live, 0, attempt, faults); now(turn) } } catch (e: RuntimeException) {
                    Log.e(TAG, "building failed", e); Made.Failed("Something went wrong while building it. Try again.", emptyList())
                }
            }
            when (made) {
                is Made.Failed -> { Log.i(TAG, "asked: ${made.reason} ${made.issues.size} faults"); asking = Asking.Failed(question, made.reason, made.issues.take(2).map { it.path.substringAfterLast(' ') + ": " + it.message.substringBefore(';').take(110) }); dome.named = -1 }
                is Made.Ok -> {
                    val kit = withContext(Dispatchers.Default) { SceneKit(made.model).also { r.shop.prepare(SceneExhibit.meshes(it)) } }
                    val e = SceneExhibit(
                        r.shop, kit, if (live) "Built by Claude just now" else "Built by Claude",
                        if (live) "Built live by Claude for your question" + (if (made.attempts > 1) ", corrected ${if (made.attempts == 2) "once" else "twice"}." else ".") else RECORDED,
                        "made_${made.scene.id}_${System.nanoTime() % 100_000}")
                    r.exhibits.filter { it.id.startsWith("made_") && it !== r.shown }.dropLast(KEEP - 1).forEach(r::remove)
                    r.add(e)
                    Log.i(TAG, "asked: ${made.scene.title}, ${made.attempts} attempts")
                    asking = Asking.Idle; dome.named = -1; if (live) topic = ""
                    // he may be looking at something else: then it waits on the table
                    if (r.shown === dome) r.open(e)
                }
            }
            names = r.exhibits
        }
    }

    SpatialView(
        // without a size of its own the view gets no pointer events in a Stage
        modifier = Modifier.fillMaxSize().pointerInput(Unit) {
            detectSpatialTapGesture(ctx, TargetEntity.any()) { tap ->
                Log.i(TAG, "tap on ${tap.targetEntity?.getName()} at ${tap.position.x} ${tap.position.y} ${tap.position.z}")
                room?.tap(tap.targetEntity)
            }
        }.pointerInput(Unit) {
            var held = false
            var x = 0f
            var y = 0f
            var z = 0f
            detectSpatialDragGesture(
                ctx, TargetEntity.any(),
                onDragStart = { at, v ->
                    val e = room?.shown
                    held = e?.take(v.targetEntity) == true
                    if (held) e?.takenAt((at.x - MIDDLE_X) / PER_METRE / e.size, (MIDDLE_Y - at.y) / PER_METRE / e.size)
                    x = 0f; y = 0f; z = 0f
                    Log.i(TAG, "drag from ${v.targetEntity?.getName()} at ${at.x} ${at.y}: ${if (held) "held" else "not held"}")
                },
                onDragEnd = { if (held) room?.shown?.letGo(); held = false; Log.i(TAG, "drag end $x $y $z") },
                onDragCancel = { if (held) room?.shown?.letGo(); held = false },
                onDrag = { v ->
                    x += v.dragAmount.x; y -= v.dragAmount.y; z += v.dragAmount.z
                    if (held) room?.shown?.let { e -> (PER_METRE * e.size).let { k -> e.drag(x / k, y / k, z / k) } }
                },
            )
        },
        initial = { content, attachments ->
            val t0 = System.nanoTime()
            val r = Room(Workshop())
            content.addEntity(r.root)
            for (id in listOf("card", "ask")) attachments.entity(id)?.let { card ->
                card.place(Pose(V3(-0.50f, Room.TABLE_Y + 0.46f, Room.TABLE_Z - 0.12f), Q.y(22f)))
                content.addEntity(card)
            }
            r.labels = (0 until PLACES).mapNotNull { attachments.entity("label$it") }.onEach { r.root.addChild(it); it.enabled = false }
            room = r
            Log.i(TAG, "table in ${(System.nanoTime() - t0) / 1_000_000} ms")
        },
        attachments = {
            AttachmentPanel(id = "card") { if (!atDome) Card(said, words != null, controls) }
            AttachmentPanel(id = "ask") {
                if (atDome) Plate { AskCard(asking, topic, { topic = it.take(ScenePrompt.MAX_TOPIC) }, key, { key = it.trim() }, { key.let { k -> build(topic, true) { AnthropicClient(k, heard = it) } } }, { r -> build(r.question, false) { r.client(ctx, it) } }, { asking = Asking.Idle; topic = "" }, { room?.open(null) }) }
            }
            for (i in 0 until PLACES) AttachmentPanel(id = "label$i") { names.getOrNull(i)?.let { Label(it, names.size) } }
        },
    )

    // the table stands at once; things come up on it one after another
    LaunchedEffect(room) {
        val r = room ?: return@LaunchedEffect
        val t0 = System.nanoTime()
        launch { for (n in SOUNDS) { r.shop.load(n); withFrameNanos { } } }
        suspend fun <T> bring(what: String, cut: () -> T, meshes: (T) -> List<Pair<Mesh, Float>>, build: (T) -> Exhibit) {
            val t = System.nanoTime()
            val kit = withContext(Dispatchers.Default) { cut().also { r.shop.prepare(meshes(it)) } }
            val u = System.nanoTime()
            r.add(build(kit))
            names = r.exhibits
            Log.i(TAG, "$what: shapes ${(u - t) / 1_000_000} ms aside, stage ${(System.nanoTime() - u) / 1_000_000} ms")
            withFrameNanos { }
        }
        bring("lock", { LockShapes.all() }, { k -> k.map { (n, m) -> m to Workshop.tileOf(when (n) { "plate", "cabinet" -> Finish.WOOD; "housing_cut" -> Finish.BRONZE_CUT; else -> Finish.BRASS }) } }) { LockExhibit(r.shop, it) }
        bring("engine", { EngineShapes.Kit() }, { k -> k.parts.flatMap { it.pieces }.map { it.mesh to Workshop.tileOf(it.finish) } + (k.quarters + k.column + k.gable + k.molecule).map { it to Workshop.TILE } }) { EngineExhibit(r.shop, it) }
        bring("watch", { WatchShapes.Kit() }, { k -> k.parts.values.flatten().map { it.mesh to Workshop.tileOf(it.finish) } + (k.coils + k.hairs).map { it to Workshop.TILE } }) { WatchExhibit(r.shop, it) }
        for (name in listOf("steam", "heart", "musicbox")) bring(name, { SceneKit((SceneCheck.read(ctx.read("$name.json")) as SceneResult.Ok).model) }, SceneExhibit::meshes) { SceneExhibit(r.shop, it, "Built by Claude", RECORDED) }
        bring("dome", { AskShapes.Kit() }, { k -> (k.bits + k.ring + k.dome + k.knob + k.mark).map { it to Workshop.TILE } + (k.foot to Workshop.tileOf(Finish.WOOD)) }) { AskExhibit(r.shop, it) }
        Log.i(TAG, "room built in ${(System.nanoTime() - t0) / 1_000_000} ms")
    }

    LaunchedEffect(room) {
        val r = room ?: return@LaunchedEffect
        var last = withFrameNanos { it }
        var since = last
        var frames = 0
        var worst = 0L
        var clock = 0f
        while (true) withFrameNanos { now ->
            frames++
            worst = maxOf(worst, now - last)
            if (now - since > 5_000_000_000L) {
                Log.i(TAG, "fps %.1f, longest frame %d ms".format(frames * 1e9 / (now - since), worst / 1_000_000))
                since = now; frames = 0; worst = 0
            }
            // a long pause must not make anything jump: at most a twentieth of a second of the scene's own time
            val dt = ((now - last) / 1e9f).coerceAtMost(0.05f / Tuning.value("speed", 1f).coerceIn(0.1f, 1f))
            r.tick(dt)
            clock += dt * Tuning.value("speed", 1f)
            if (Tuning.value("log", 0f) > 0f && frames % 5 == 0) Log.i(TAG, "scene %.4f".format(clock))
            last = now
            atDome = r.shown is AskExhibit
            Tuning.question(ctx)?.let { (question, client) -> r.open(r.exhibits.last()); build(question, false, client) }
            val w = r.shown.let { if (it == null) Words("Concept Lab", "Take a thing and see how it works.") else it.words }
            if (w != words) { words = w; if (w != null) said = w; Log.i(TAG, "card ${w?.title}") }
            controls = r.shown?.let { it.controls + ("Put it back" to { r.open(null) }) } ?: emptyList()
        }
    }
    DisposableEffect(Unit) { onDispose { room?.close(); room = null } }
}

// The view's own pixels, measured from its hits: how many make a metre, and where the middle of the table's top is.
private const val PER_METRE = 2500f
private const val MIDDLE_X = 1280f
private const val MIDDLE_Y = -3405f + (1.65f - Room.TABLE_Y) * PER_METRE

private val HINT = Color(0xFF9A5B12)

private fun Context.read(asset: String) = assets.open(asset).bufferedReader().use { it.readText() }

@Composable
private fun Label(e: Exhibit, all: Int) = Column(
    // side by side without touching, however many there are
    Modifier.width((1400 / all.coerceAtLeast(7)).dp).clip(RoundedCornerShape(16.dp)).backgroundMaterial(true, Material.Regular).padding(horizontal = 12.dp, vertical = 10.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
) {
    Text(e.name, fontSize = if (e.name.length < 14) 23.sp else 18.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
    e.note?.let { Text(it, fontSize = 15.sp, textAlign = TextAlign.Center) }
}

@Composable
private fun Plate(inside: @Composable () -> Unit) =
    Box(Modifier.width(400.dp).clip(RoundedCornerShape(28.dp)).backgroundMaterial(true, Material.Regular).padding(28.dp)) { inside() }

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Card(w: Words, visible: Boolean, controls: List<Pair<String, () -> Unit>>) {
    val shown by animateFloatAsState(if (visible) 1f else 0f, tween(450))
    Column(
        Modifier.width(400.dp).alpha(shown).clip(RoundedCornerShape(28.dp)).backgroundMaterial(true, Material.Regular).padding(28.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(w.title, fontSize = 34.sp, fontWeight = FontWeight.Bold)
        Text(w.body, fontSize = 23.sp)
        w.hint?.let { Text(it, fontSize = 21.sp, fontWeight = FontWeight.Bold, color = HINT) }
        w.small?.let { Text(it, fontSize = 15.sp) }
        // the way out stands apart from what works the machine
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            for ((name, act) in controls) ButtonChip(label = { Text(name, fontSize = 19.sp, maxLines = 1) }, onClick = act)
        }
    }
}
