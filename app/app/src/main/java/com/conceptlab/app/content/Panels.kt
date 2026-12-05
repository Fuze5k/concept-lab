package com.conceptlab.app.content

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pico.spatial.ui.design.Button
import com.pico.spatial.ui.design.ButtonChip
import com.pico.spatial.ui.design.ButtonDefaults
import com.pico.spatial.ui.design.Text
import com.pico.spatial.ui.design.TextField
import dev.conceptlab.core.ConceptScene
import dev.conceptlab.core.Event
import dev.conceptlab.core.LiveState
import dev.conceptlab.core.UiState

private val Muted = Color(0xFF55606E)
private val Problem = Color(0xFFB3261E)

@Composable
private fun Heading(text: String) = Text(text, fontSize = 70.sp, fontWeight = FontWeight.Bold)

@Composable
private fun Body(text: String, color: Color = Color.Unspecified) = Text(text, fontSize = 38.sp, color = color)

@Composable
private fun Caption(text: String, color: Color = Muted) = Text(text, fontSize = 30.sp, color = color)

@Composable
fun LibraryPanel(modifier: Modifier, library: List<ConceptScene>, samples: List<ConceptScene>, send: (Event) -> Unit) {
    Column(modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(18.dp)) {
        Heading("Concept Lab")
        Body("Take a thing apart in the room and watch how it works.")
        Caption("Pick one. Step through it. Pinch a part to learn what it does.")
        library.forEach { c -> Button(size = ButtonDefaults.Max, onClick = { send(Event.Open(c)) }) { Text(c.title, fontSize = 25.sp, maxLines = 1) } }
        Button(size = ButtonDefaults.Max, onClick = { send(Event.ShowLive) }) { Text("Ask anything: Claude builds a new one", fontSize = 25.sp, maxLines = 1, fontWeight = FontWeight.SemiBold) }
    }
}

@Composable
fun ViewerPanel(modifier: Modifier, ui: UiState, send: (Event) -> Unit) {
    val scene = ui.scene ?: return
    val step = ui.currentStep ?: return
    val selected = scene.parts.firstOrNull { it.id == ui.selectedPart }
    Column(modifier.fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(18.dp)) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Caption("${scene.title}  ·  step ${ui.step + 1} of ${scene.steps.size}")
            Text(step.title, fontSize = 57.sp, fontWeight = FontWeight.Bold)
            Body(step.text)
            if (step.highlight.isNotEmpty()) {
                Caption("Look at")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    step.highlight.forEach { id ->
                        val p = scene.parts.first { it.id == id }
                        ButtonChip(label = { Text(p.name, fontSize = 30.sp) }, onClick = { send(Event.SelectPart(id)) })
                    }
                }
            }
            if (selected != null) {
                Text(selected.name, fontSize = 43.sp, fontWeight = FontWeight.SemiBold)
                Body(selected.info)
            } else {
                Caption("Pinch a part in the model to read about it.")
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Button(size = ButtonDefaults.Max, onClick = { send(Event.Prev) }, enabled = ui.canPrev) { Text("Back", fontSize = 38.sp) }
            Button(size = ButtonDefaults.Max, onClick = { send(Event.Next) }, enabled = ui.canNext) { Text("Next", fontSize = 38.sp, fontWeight = FontWeight.SemiBold) }
            Button(size = ButtonDefaults.Max, onClick = { send(Event.Back) }) { Text("Library", fontSize = 38.sp) }
        }
    }
}

@Composable
fun LivePanel(
    modifier: Modifier,
    ui: UiState,
    samples: List<ConceptScene>,
    topic: String,
    onTopic: (String) -> Unit,
    apiKey: String,
    onKey: (String) -> Unit,
    generate: () -> Unit,
    send: (Event) -> Unit,
) {
    val working = ui.live is LiveState.Working
    Column(modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(18.dp)) {
        Heading("Ask anything")
        Body("Type what you want to understand. Claude designs the 3D model and the steps; the app checks every rule before it draws.")
        TextField(
            value = topic,
            onValueChange = onTopic,
            modifier = Modifier.fillMaxWidth().height(84.dp),
            textStyle = TextStyle(fontSize = 30.sp),
            placeholder = { Text("How does a zipper work?", fontSize = 28.sp) },
            singleLine = true,
        )
        TextField(
            value = apiKey,
            onValueChange = onKey,
            modifier = Modifier.fillMaxWidth().height(84.dp),
            textStyle = TextStyle(fontSize = 30.sp),
            placeholder = { Text("Anthropic API key (memory only)", fontSize = 28.sp) },
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Button(size = ButtonDefaults.Max, onClick = generate, enabled = !working && topic.isNotBlank() && apiKey.isNotBlank()) {
                Text(if (working) "Designing..." else "Build it", fontSize = 38.sp, fontWeight = FontWeight.SemiBold)
            }
            Button(size = ButtonDefaults.Max, onClick = { send(Event.Back) }) { Text("Library", fontSize = 38.sp) }
        }
        when (val s = ui.live) {
            is LiveState.Working -> Caption("Claude is designing \"${s.topic}\". This can take up to two minutes.")
            is LiveState.Failed -> Caption(s.message, Problem)
            LiveState.Idle -> Caption("No key? Open a sample Claude made earlier with this same screen:")
        }
        samples.forEach { c -> Button(size = ButtonDefaults.Max, onClick = { send(Event.Open(c)) }) { Text(c.title, fontSize = 30.sp, maxLines = 1) } }
    }
}
