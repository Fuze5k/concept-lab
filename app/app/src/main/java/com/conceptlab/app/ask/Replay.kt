package com.conceptlab.app.ask

import android.content.Context
import dev.conceptlab.core.ChatMessage
import dev.conceptlab.core.ModelClient
import dev.conceptlab.core.ModelException

/**
 * Recorded answers of Claude, for anyone without a key: the same text goes the same way, through the check and the workshop. Only the waiting is
 * shorter. Where there are two files, the first answer was refused and the second is Claude's correction.
 */
enum class Replay(val button: String, val question: String, private vararg val files: String) {
    GEARBOX("Gearbox, corrected once", "How does a manual gearbox change gears?", "measured/gearbox-1.json", "measured/gearbox-2.json"),
    SEWING("Sewing machine", "How does a sewing machine move its needle?", "replies/sewing.json"),
    CORNER("Car in a bend", "How does a car turn corners without its wheels slipping?", "replies/differential.json"),
    ZIPPER("Zipper", "How does a zipper work?", "replies/zipper.json");

    fun client(ctx: Context, heard: (String) -> Unit) = object : ModelClient {
        @Volatile private var stopped = false
        private var asked = 0
        override fun cancel() { stopped = true }
        override fun complete(system: String, messages: List<ChatMessage>): String {
            val text = ctx.assets.open(files[minOf(asked++, files.size - 1)]).bufferedReader().use { it.readText() }
            Thread.sleep(2000)
            for (i in 1..STEPS) { if (stopped) throw ModelException("Stopped."); Thread.sleep(PAUSE); heard(text.take(text.length * i / STEPS)) }
            return text
        }
    }

    private companion object { const val STEPS = 32; const val PAUSE = 220L }
}
