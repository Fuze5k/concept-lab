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
    data class Working(val topic: String, val live: Boolean, val parts: Int, val attempt: Int, val faults: Int) : Asking
    data class Failed(val topic: String, val why: String, val faults: List<String>) : Asking
}

@Composable
fun AskCard(now: Asking, topic: String, onTopic: (String) -> Unit, key: String, onKey: (String) -> Unit, build: () -> Unit, replay: (Replay) -> Unit, another: () -> Unit, back: () -> Unit) =
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        when (now) {
            is Asking.Idle -> {
                Text("Ask anything", fontSize = 34.sp, fontWeight = FontWeight.Bold)
                Text("Claude works out a machine that shows it. The app checks its mechanics before it is built.", fontSize = 23.sp)
                TextField(topic, onTopic, Modifier.fillMaxWidth().height(60.dp), textStyle = TextStyle(fontSize = 23.sp), placeholder = { Text("How does a clock keep time?", fontSize = 21.sp) }, singleLine = true)
                TextField(key, onKey, Modifier.fillMaxWidth().height(60.dp), textStyle = TextStyle(fontSize = 23.sp), placeholder = { Text("Your Anthropic API key", fontSize = 21.sp) }, singleLine = true, visualTransformation = PasswordVisualTransformation())
                Text("The key stays in memory only. One machine takes two to four minutes and costs about 0.20 to 0.30 dollars, more if it needs corrections.", fontSize = 17.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Chip("Build it", build, topic.isNotBlank() && key.isNotBlank()); Chip("Put it back", back) }
                Text("No key? See a recorded answer checked and built:", fontSize = 19.sp, fontWeight = FontWeight.Bold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { for (r in Replay.entries) Chip(r.button, { replay(r) }) }
            }
            is Asking.Working -> {
                Text(now.topic, fontSize = 34.sp, fontWeight = FontWeight.Bold)
                Text(when {
                    now.attempt > 1 -> "The check found ${now.faults} ${if (now.faults == 1) "fault" else "faults"}. Claude is correcting ${if (now.faults == 1) "it" else "them"}, try ${now.attempt} of 3."
                    !now.live && now.parts == 0 -> "A recorded answer, played back faster than it was written."
                    now.parts == 0 -> "Claude is thinking the mechanism through."
                    else -> "${now.parts} parts so far."
                }, fontSize = 23.sp)
                Text("You can go and look at another thing meanwhile.", fontSize = 19.sp)
                Chip("Put it back", back)
            }
            is Asking.Failed -> {
                Text("Not built", fontSize = 34.sp, fontWeight = FontWeight.Bold)
                Text(now.why, fontSize = 23.sp)
                // the player sees what the check saw
                for (f in now.faults) Text(f, fontSize = 17.sp, color = Color(0xFFB3261E))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Chip("Try again", build, topic.isNotBlank() && key.isNotBlank()); Chip("Another question", another) }
                Chip("Put it back", back)
            }
        }
    }

@Composable
private fun Chip(name: String, act: () -> Unit, enabled: Boolean = true) = ButtonChip(label = { Text(name, fontSize = 19.sp, maxLines = 1) }, onClick = act, enabled = enabled)
