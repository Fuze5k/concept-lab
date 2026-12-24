package com.conceptlab.app.lock

import android.util.Log
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.conceptlab.app.lock.LockExhibit.Companion.place
import com.conceptlab.app.lock.LockExhibit.Companion.quat
import com.pico.spatial.core.math.Vector3
import com.pico.spatial.ui.design.Text
import com.pico.spatial.ui.foundation.content.SpatialView
import com.pico.spatial.ui.foundation.gesture.TargetEntity
import com.pico.spatial.ui.foundation.gesture.detectSpatialTapGesture
import com.pico.spatial.ui.foundation.material.backgroundMaterial
import com.pico.spatial.ui.platform.Material
import dev.conceptlab.core.lock.LockMachine
import dev.conceptlab.core.lock.Phase

private data class Words(val title: String, val body: String)

private fun wordsFor(p: Phase): Words = when (p) {
    Phase.REFUSED, Phase.STUCK -> Words("It will not turn", "This key leaves the splits crooked. Pins cross the edge and hold the plug.")
    Phase.LINING_UP -> Words("All on one line", "This key lifts each pin exactly to the edge. Nothing crosses it.")
    Phase.TURNING, Phase.OPEN -> Words("Open", "The lower halves turn with the plug, the upper halves stay behind.")
    else -> Words("Pin tumbler lock", "Five pins, each split in two, hold the round plug. Pick a key.")
}

/** The gate scene of version 2: one lock standing in the room, two keys, a small card. */
@Composable
fun LockStage() {
    val ctx = LocalContext.current
    val machine = remember { LockMachine() }
    var exhibit by remember { mutableStateOf<LockExhibit?>(null) }
    var phase by remember { mutableStateOf(Phase.WAITING) }

    SpatialView(
        // without a size of its own the view gets no pointer events in a Stage
        modifier = Modifier.fillMaxSize().pointerInput(Unit) {
            detectSpatialTapGesture(ctx, TargetEntity.any()) { tap ->
                val key = tap.targetEntity?.let { exhibit?.tapped(it) }
                Log.i(TAG, "tap on ${tap.targetEntity?.getName()} -> $key")
                machine.tap(key)
            }
        },
        initial = { content, attachments ->
            val t0 = System.nanoTime()
            val e = LockExhibit(machine)
            e.root.place(Vector3(-0.02f, 1.450f, -0.94f), scale = Vector3(SCALE, SCALE, SCALE))
            content.addEntity(e.root)
            attachments.entity("card")?.let { card ->
                card.place(Vector3(-0.435f, 1.535f, -0.96f), quat('y', 18f))
                content.addEntity(card)
            }
            exhibit = e
            Log.i(TAG, "lock built in ${(System.nanoTime() - t0) / 1_000_000} ms")
        },
        attachments = {
            AttachmentPanel(id = "card") { Card(wordsFor(phase), quiet = phase == Phase.LINING_UP) }
        },
    )

    LaunchedEffect(exhibit) {
        val e = exhibit ?: return@LaunchedEffect
        var last = withFrameNanos { it }
        var since = last
        var frames = 0
        var worst = 0L
        while (true) withFrameNanos { now ->
            frames++
            worst = maxOf(worst, now - last)
            if (now - since > 5_000_000_000L) {
                Log.i(TAG, "fps %.1f, longest frame %d ms".format(frames * 1e9 / (now - since), worst / 1_000_000))
                since = now; frames = 0; worst = 0
            }
            e.tick(((now - last) / 1e9f).coerceAtMost(0.05f))
            last = now
            if (machine.phase != phase) { phase = machine.phase; Log.i(TAG, "phase $phase") }
        }
    }
    DisposableEffect(Unit) { onDispose { exhibit?.close(); exhibit = null } }
}

@Composable
private fun Card(w: Words, quiet: Boolean) {
    val shown by animateFloatAsState(if (quiet) 0.45f else 1f, tween(500))
    Column(
        Modifier.width(400.dp).alpha(shown).clip(RoundedCornerShape(28.dp)).backgroundMaterial(true, Material.Regular).padding(28.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(w.title, fontSize = 34.sp, fontWeight = FontWeight.Bold)
        Text(w.body, fontSize = 23.sp)
    }
}

private const val SCALE = 1.22f
