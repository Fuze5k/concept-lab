package com.conceptlab.app.content

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.pico.spatial.core.ecs.TransformComponent
import com.pico.spatial.core.math.Vector3
import com.pico.spatial.ui.design.Button
import com.pico.spatial.ui.design.Text
import com.pico.spatial.ui.foundation.content.SpatialView
import dev.conceptlab.core.ConceptScene
import dev.conceptlab.core.Event
import dev.conceptlab.core.ParseResult
import dev.conceptlab.core.Reducer
import dev.conceptlab.core.SceneParser
import dev.conceptlab.core.UiState

private fun loadBundled(ctx: Context): List<ConceptScene> =
    ctx.assets.list("")!!.filter { it.endsWith(".json") }.sorted().map { name ->
        val raw = ctx.assets.open(name).bufferedReader().use { it.readText() }
        when (val r = SceneParser.parse(raw)) {
            is ParseResult.Ok -> r.scene
            is ParseResult.Invalid -> error("bundled $name is invalid: ${r.issues.first()}")
            is ParseResult.Malformed -> error("bundled $name is malformed: ${r.reason}")
        }
    }

@Composable
fun HomeStage() {
    val ctx = LocalContext.current
    val library = remember { loadBundled(ctx) }
    var ui by remember { mutableStateOf(UiState()) }
    fun send(e: Event) { ui = Reducer.reduce(ui, e) }
    var nodes by remember { mutableStateOf<SceneNodes?>(null) }

    Row(Modifier.fillMaxSize().padding(24.dp), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
        Column(Modifier.width(420.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            val scene = ui.scene
            if (scene == null) {
                Text("Concept Lab")
                library.forEach { c -> Button(onClick = { send(Event.Open(c)) }) { Text(c.title) } }
            } else {
                Text(scene.title)
                Text("Step ${ui.step + 1}/${scene.steps.size}: ${ui.currentStep?.title}")
                Text(ui.currentStep?.text ?: "")
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Button(onClick = { send(Event.Prev) }) { Text("Back") }
                    Button(onClick = { send(Event.Next) }) { Text("Next") }
                    Button(onClick = { send(Event.Back) }) { Text("Library") }
                }
            }
        }
        val scene = ui.scene
        if (scene != null) {
            key(scene.id) {
                SpatialView(
                    modifier = Modifier.size(760.dp),
                    initial = { content, _ ->
                        val n = SceneNodes(scene)
                        nodes = n
                        content.addEntity(n.root)
                    },
                    update = { _, _ -> nodes?.apply(ui.step, ui.selectedPart) },
                )
            }
        }
    }

    LaunchedEffect(nodes) {
        val t0 = withFrameNanos { it }
        while (true) withFrameNanos { now -> nodes?.tick((now - t0) / 1e9f) }
    }
    DisposableEffect(ui.scene?.id) { onDispose { nodes?.close(); nodes = null } }
}
