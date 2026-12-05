package com.conceptlab.app.content

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.pico.spatial.ui.foundation.content.SpatialView
import com.pico.spatial.ui.foundation.gesture.TargetEntity
import com.pico.spatial.ui.foundation.gesture.detectSpatialTapGesture
import dev.conceptlab.core.AnthropicClient
import dev.conceptlab.core.ConceptScene
import dev.conceptlab.core.Event
import dev.conceptlab.core.GenerateResult
import dev.conceptlab.core.ParseResult
import dev.conceptlab.core.Reducer
import dev.conceptlab.core.SceneGenerator
import dev.conceptlab.core.SceneParser
import dev.conceptlab.core.Screen
import dev.conceptlab.core.UiState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private fun loadScenes(ctx: Context, dir: String): List<ConceptScene> {
    val prefix = if (dir.isEmpty()) "" else "$dir/"
    return ctx.assets.list(dir)!!.filter { it.endsWith(".json") }.sorted().map { name ->
        val raw = ctx.assets.open(prefix + name).bufferedReader().use { it.readText() }
        when (val r = SceneParser.parse(raw)) {
            is ParseResult.Ok -> r.scene
            is ParseResult.Invalid -> error("bundled $name is invalid: ${r.issues.first()}")
            is ParseResult.Malformed -> error("bundled $name is malformed: ${r.reason}")
        }
    }
}

@Composable
fun HomeStage() {
    val ctx = LocalContext.current
    val library = remember { loadScenes(ctx, "") }
    val samples = remember { loadScenes(ctx, "generated") }
    val example = remember { ctx.assets.open("heat-pump.json").bufferedReader().use { it.readText() } }
    val hero = library.first { it.id == "heat-pump" }

    var ui by remember { mutableStateOf(UiState()) }
    fun send(e: Event) { ui = Reducer.reduce(ui, e) }
    var nodes by remember { mutableStateOf<SceneNodes?>(null) }
    // The key lives here and nowhere else: not saved, not logged, gone when the app closes.
    var apiKey by remember { mutableStateOf("") }
    var topic by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()

    fun generate() {
        val t = topic.trim()
        send(Event.LiveStarted(t))
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                SceneGenerator(AnthropicClient(apiKey.trim()), example).generate(t)
            }
            when (result) {
                is GenerateResult.Ok -> send(Event.LiveSucceeded(result.scene))
                is GenerateResult.Failed -> send(Event.LiveFailed(result.reason))
            }
        }
    }

    val shown = ui.scene ?: hero

    Row(Modifier.fillMaxSize().padding(32.dp), horizontalArrangement = Arrangement.spacedBy(32.dp)) {
        when (ui.screen) {
            Screen.LIBRARY -> LibraryPanel(Modifier.width(660.dp), library, samples, ::send)
            Screen.VIEWER -> ViewerPanel(Modifier.width(660.dp), ui, ::send)
            Screen.LIVE -> LivePanel(
                Modifier.width(660.dp), ui, samples, topic, { topic = it }, apiKey, { apiKey = it }, ::generate, ::send,
            )
        }
        key(shown.id) {
            SpatialView(
                modifier = Modifier.size(860.dp).pointerInput(shown.id) {
                    detectSpatialTapGesture(ctx, TargetEntity.any()) { tap ->
                        val id = tap.targetEntity?.let { nodes?.partIdOf(it) }
                        if (id != null && ui.screen == Screen.VIEWER) send(Event.SelectPart(id))
                    }
                },
                initial = { content, _ ->
                    val n = SceneNodes(shown)
                    nodes = n
                    content.addEntity(n.root)
                },
                update = { _, _ -> nodes?.apply(if (ui.scene == null) 0 else ui.step, ui.selectedPart) },
            )
        }
    }

    LaunchedEffect(nodes) {
        val t0 = withFrameNanos { it }
        while (true) withFrameNanos { now -> nodes?.tick((now - t0) / 1e9f) }
    }
    DisposableEffect(shown.id) { onDispose { nodes?.close(); nodes = null } }
}
