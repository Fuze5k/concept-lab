package com.conceptlab.app.room

import android.content.Context
import android.util.Log
import com.conceptlab.app.ask.Replay
import dev.conceptlab.core.ModelClient

/**
 * Lamps, taps and frozen moments from the command line, for stills. Only the debug build has this file, the release build has an empty one:
 * `adb shell setprop debug.conceptlab "key=900,open=lock,tap=key_gold#1,hold=READY:0.5"`. A tap counts once per different text.
 */
internal object Tuning {
    private val get by lazy { Class.forName("android.os.SystemProperties").getMethod("get", String::class.java) }
    private var raw = ""
    private var values = emptyMap<String, String>()
    private var frame = 0
    private val used = HashMap<String, String>()

    fun read() {
        if (frame++ % 12 != 0) return
        val now = runCatching { get.invoke(null, "debug.conceptlab") as String }.getOrDefault("")
        if (now != raw) { raw = now; values = now.split(',').filter { '=' in it }.associate { it.substringBefore('=') to it.substringAfter('=') } }
    }

    /** "hold=LINING_UP:0.9" stops an exhibit at that second of that phase. */
    fun held(phase: String, time: Float): Boolean {
        val (name, second) = values["hold"]?.split(':') ?: return false
        return phase == name && time >= second.toFloat()
    }

    fun value(name: String, normal: Float) = values[name]?.toFloatOrNull() ?: normal

    /** "ask=broken" puts a question whose answer cannot work: the bicycle with a chain wheel that does not fit. "ask=SEWING" plays that replay. */
    fun question(ctx: Context): Pair<String, ((String) -> Unit) -> ModelClient>? {
        val name = once("ask") ?: return null
        Replay.entries.firstOrNull { it.name == name }?.let { r -> return r.question to { heard -> r.client(ctx, heard) } }
        val text = ctx.assets.open("replies/bicycle.json").bufferedReader().use { it.readText() }.replaceFirst("\"teeth\": 16", "\"teeth\": 15")
        Log.i("ConceptLab", "test hook: broken on purpose")
        return "How do the gears of a bicycle work?" to { heard -> ModelClient { _, _ -> for (i in 1..30) { Thread.sleep(90); heard(text.take(text.length * i / 30)) }; text } }
    }

    /** A command, given out once. */
    fun once(name: String): String? {
        val v = values[name] ?: return null
        if (used[name] == v) return null
        used[name] = v
        return v.substringBefore('#')
    }
}
