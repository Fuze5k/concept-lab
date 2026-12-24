package com.conceptlab.app.room

import android.util.Log
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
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
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.conceptlab.app.engine.EngineExhibit
import com.conceptlab.app.lock.LockExhibit
import com.pico.spatial.ui.design.ButtonChip
import com.pico.spatial.ui.design.Text
import com.pico.spatial.ui.foundation.content.SpatialView
import com.pico.spatial.ui.foundation.gesture.TargetEntity
import com.pico.spatial.ui.foundation.gesture.detectSpatialDragGesture
import com.pico.spatial.ui.foundation.gesture.detectSpatialTapGesture
import com.pico.spatial.ui.foundation.material.backgroundMaterial
import com.pico.spatial.ui.platform.Material
import dev.conceptlab.core.scene.SceneCheck
import dev.conceptlab.core.scene.SceneResult
import dev.conceptlab.core.shape.Pose
import dev.conceptlab.core.shape.Q
import dev.conceptlab.core.shape.V3

private val SOUNDS = (0..4).flatMap { listOf("pin$it", "chime$it") } + listOf("refuse", "turn", "lift", "door", "valve", "spark", "fire", "stop")

/** The whole app: a table in the room, things on it, one card. */
@Composable
fun RoomStage() {
    val ctx = LocalContext.current
    var room by remember { mutableStateOf<Room?>(null) }
    var words by remember { mutableStateOf<Words?>(null) }
    var said by remember { mutableStateOf(Words("", "")) }
    var controls by remember { mutableStateOf(emptyList<Pair<String, () -> Unit>>()) }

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
            Tuning.start(ctx)
            val t0 = System.nanoTime()
            fun <T> timed(what: String, make: () -> T): T { val t = System.nanoTime(); return make().also { Log.i(TAG, "$what in ${(System.nanoTime() - t) / 1_000_000} ms") } }
            val shop = timed("workshop") { Workshop(SOUNDS) }
            val r = timed("table") { Room(shop) }
            r.add(timed("lock") { LockExhibit(shop) })
            r.add(timed("engine") { EngineExhibit(shop) })
            for (name in listOf("bicycle", "zipper")) {
                val text = ctx.assets.open("$name.json").bufferedReader().use { it.readText() }
                val kit = timed("$name shapes") { SceneKit((SceneCheck.read(text) as SceneResult.Ok).model) }
                r.add(timed(name) { SceneExhibit(shop, kit) })
            }
            content.addEntity(r.root)
            attachments.entity("card")?.let { card ->
                card.place(Pose(V3(-0.52f, Room.TABLE_Y + 0.46f, Room.TABLE_Z + 0.02f), Q.y(24f)))
                content.addEntity(card)
            }
            room = r
            Log.i(TAG, "room built in ${(System.nanoTime() - t0) / 1_000_000} ms")
        },
        attachments = {
            AttachmentPanel(id = "card") { Card(said, words != null, controls) }
        },
    )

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
            val dt = ((now - last) / 1e9f).coerceAtMost(0.05f)
            r.tick(dt)
            clock += dt * Tuning.value("speed", 1f)
            if (Tuning.value("log", 0f) > 0f && frames % 5 == 0) Log.i(TAG, "scene %.4f".format(clock))
            last = now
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
        // the way out stands apart from what works the machine
        for (row in listOf(controls.dropLast(1), controls.takeLast(1))) if (row.isNotEmpty()) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for ((name, act) in row) ButtonChip(label = { Text(name, fontSize = 19.sp) }, onClick = act)
        }
    }
}
