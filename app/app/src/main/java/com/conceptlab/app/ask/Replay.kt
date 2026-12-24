package com.conceptlab.app.ask

import android.content.Context
import dev.conceptlab.core.ModelClient

/** A recorded answer of Claude, for anyone without a key: the same text goes the same way, through the check and the workshop. Only the waiting is shorter. */
enum class Replay(val button: String, val question: String, private val file: String) {
    SEWING("Sewing machine", "How does a sewing machine move its needle?", "replies/sewing.json"),
    CORNER("Car in a bend", "How does a car turn corners without its wheels slipping?", "replies/differential.json"),
    ZIPPER("Zipper", "How does a zipper work?", "replies/zipper.json");

    fun client(ctx: Context, heard: (String) -> Unit) = ModelClient { _, _ ->
        val text = ctx.assets.open(file).bufferedReader().use { it.readText() }
        Thread.sleep(2000)
        for (i in 1..STEPS) { Thread.sleep(PAUSE); heard(text.take(text.length * i / STEPS)) }
        text
    }

    private companion object { const val STEPS = 32; const val PAUSE = 220L }
}
