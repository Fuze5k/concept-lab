package com.conceptlab.app.ask

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pico.spatial.ui.design.ButtonChip
import com.pico.spatial.ui.design.Text
import com.pico.spatial.ui.design.TextField

/** What became of the question. */
sealed interface Asking {
    data object Idle : Asking
    data class Working(val topic: String, val parts: Int, val attempt: Int, val faults: Int) : Asking
    data class Failed(val why: String) : Asking
}

@Composable
fun AskCard(now: Asking, topic: String, onTopic: (String) -> Unit, key: String, onKey: (String) -> Unit, build: () -> Unit, back: () -> Unit) {
    val working = now as? Asking.Working
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(if (working == null) "Ask anything" else working.topic, fontSize = 34.sp, fontWeight = FontWeight.Bold)
        if (working == null) {
            Text("Claude works out a machine that shows it. The app checks its mechanics before it is built.", fontSize = 23.sp)
            TextField(topic, onTopic, Modifier.fillMaxWidth().height(60.dp), textStyle = TextStyle(fontSize = 23.sp), placeholder = { Text("How does a clock keep time?", fontSize = 21.sp) }, singleLine = true)
            TextField(key, onKey, Modifier.fillMaxWidth().height(60.dp), textStyle = TextStyle(fontSize = 23.sp), placeholder = { Text("Your Anthropic API key", fontSize = 21.sp) }, singleLine = true, visualTransformation = PasswordVisualTransformation())
            Text("The key stays in memory only. One machine takes two to four minutes and costs about 0.20 to 0.30 dollars, more if it needs corrections.", fontSize = 17.sp)
        } else {
            Text(when {
                working.attempt > 1 -> "The check found ${working.faults} ${if (working.faults == 1) "fault" else "faults"}. Claude is correcting them."
                working.parts == 0 -> "Claude is thinking the mechanism through."
                else -> "${working.parts} parts so far."
            }, fontSize = 23.sp)
            Text("You can go and look at another thing meanwhile.", fontSize = 19.sp)
        }
        (now as? Asking.Failed)?.let { Text(it.why, fontSize = 21.sp, color = Color(0xFFB3261E)) }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (working == null) ButtonChip(label = { Text("Build it", fontSize = 19.sp) }, onClick = build, enabled = topic.isNotBlank() && key.isNotBlank())
            ButtonChip(label = { Text("Put it back", fontSize = 19.sp) }, onClick = back)
        }
    }
}
