package com.conceptlab.app.ask

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import com.conceptlab.app.room.AMBER
import com.conceptlab.app.room.Chip
import com.conceptlab.app.room.Field
import com.conceptlab.app.room.Line
import com.conceptlab.app.room.WRONG

/** What became of the question. */
sealed interface Asking {
    data object Idle : Asking
    data class Working(val topic: String, val live: Boolean, val parts: Int, val attempt: Int, val faults: List<String>) : Asking
    data class Failed(val topic: String, val why: String, val faults: List<String>, val live: Boolean, val again: () -> Unit) : Asking
}

@Composable
fun AskCard(now: Asking, topic: String, onTopic: (String) -> Unit, key: String, onKey: (String) -> Unit, build: () -> Unit, replay: (Replay) -> Unit, another: () -> Unit, stop: () -> Unit, back: () -> Unit) =
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        when (now) {
            is Asking.Idle -> {
                Line("Ask anything", 34, bold = true)
                Line("Claude designs a machine that shows how it works. The app checks its mechanics, then builds it.", 23)
                Line("See a recorded answer checked and built", 20, bold = true, color = AMBER)
                Chips { for (r in Replay.entries) Chip(r.button) { replay(r) } }
                Line("Or ask your own question", 20, bold = true, color = AMBER)
                Field(topic, onTopic, "How does a clock keep time?")
                Field(key, onKey, "Your Anthropic API key", secret = true)
                Line("The key stays in memory only. We expect two to four minutes and 0.20 to 0.30 dollars for a machine, more with corrections.", 17)
                Chips { Chip("Build it", topic.isNotBlank() && key.isNotBlank(), act = build); Chip("Back to the table", plain = true, act = back) }
            }
            is Asking.Working -> {
                Line(now.topic, 34, bold = true)
                Line(when {
                    now.attempt > 1 -> "The check refused the last answer. Claude is correcting it, try ${now.attempt} of 3."
                    !now.live && now.parts == 0 -> "A recorded answer, played back faster than it was written."
                    now.parts == 0 -> "Claude is thinking the mechanism through."
                    else -> "${now.parts} ${if (now.parts == 1) "part" else "parts"} so far."
                }, 23)
                for (f in now.faults) Line("The check found: $f.", 20, color = WRONG)
                Line("You can go and look at another thing meanwhile.", 19)
                Chips { Chip("Stop asking", act = stop); Chip("Back to the table", plain = true, act = back) }
            }
            is Asking.Failed -> {
                Line("Not built", 34, bold = true)
                Line(now.topic, 20, bold = true, color = AMBER)
                Line(now.why, 23)
                // the player sees what the check saw
                for (f in now.faults) Line("The check found: $f.", 20, color = WRONG)
                if (now.live) Field(key, onKey, "Your Anthropic API key", secret = true)
                Chips { Chip("Try again", !now.live || key.isNotBlank(), act = now.again); Chip("Another question", act = another) }
                Chip("Back to the table", plain = true, act = back)
            }
        }
    }

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun Chips(inside: @Composable () -> Unit) = FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { inside() }
