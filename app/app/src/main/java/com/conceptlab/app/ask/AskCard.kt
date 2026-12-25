package com.conceptlab.app.ask

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.conceptlab.app.room.AMBER
import com.conceptlab.app.room.Chip
import com.conceptlab.app.room.Line
import com.conceptlab.app.room.WRONG
import com.pico.spatial.ui.design.Text
import com.pico.spatial.ui.design.TextField

/** What became of the question. */
sealed interface Asking {
    data object Idle : Asking
    data class Working(val topic: String, val live: Boolean, val parts: Int, val attempt: Int, val faults: Int) : Asking
    data class Failed(val topic: String, val why: String, val faults: List<String>, val again: () -> Unit) : Asking
}

@Composable
fun AskCard(now: Asking, topic: String, onTopic: (String) -> Unit, key: String, onKey: (String) -> Unit, build: () -> Unit, replay: (Replay) -> Unit, another: () -> Unit, back: () -> Unit) =
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        when (now) {
            is Asking.Idle -> {
                Line("Ask anything", 34, bold = true)
                Line("Claude designs a machine that shows how it works. The app checks its mechanics, then builds it.", 23)
                Line("See a recorded answer checked and built", 20, bold = true, color = AMBER)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { for (r in Replay.entries) Chip(r.button) { replay(r) } }
                Line("Or ask your own question", 20, bold = true, color = AMBER)
                TextField(topic, onTopic, Modifier.fillMaxWidth().height(60.dp), textStyle = TextStyle(fontSize = 23.sp), placeholder = { Text("How does a clock keep time?", fontSize = 21.sp) }, singleLine = true)
                TextField(key, onKey, Modifier.fillMaxWidth().height(60.dp), textStyle = TextStyle(fontSize = 23.sp), placeholder = { Text("Your Anthropic API key", fontSize = 21.sp) }, singleLine = true, visualTransformation = PasswordVisualTransformation())
                Line("The key stays in memory only. A machine takes two to four minutes and costs about 0.20 to 0.30 dollars, more with corrections.", 17)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Chip("Build it", topic.isNotBlank() && key.isNotBlank(), act = build); Chip("Put it back", act = back) }
            }
            is Asking.Working -> {
                Line(now.topic, 34, bold = true)
                Line(when {
                    now.attempt > 1 -> "The check found ${now.faults} ${if (now.faults == 1) "fault" else "faults"}. Claude is correcting ${if (now.faults == 1) "it" else "them"}, try ${now.attempt} of 3."
                    !now.live && now.parts == 0 -> "A recorded answer, played back faster than it was written."
                    now.parts == 0 -> "Claude is thinking the mechanism through."
                    else -> "${now.parts} parts so far."
                }, 23)
                Line("You can go and look at another thing meanwhile.", 19)
                Chip("Put it back", act = back)
            }
            is Asking.Failed -> {
                Line("Not built", 34, bold = true)
                Line(now.topic, 20, bold = true, color = AMBER)
                Line(now.why, 23)
                // the player sees what the check saw
                for (f in now.faults) Line(f, 17, color = WRONG)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Chip("Try again", act = now.again); Chip("Another question", act = another) }
                Chip("Put it back", act = back)
            }
        }
    }
