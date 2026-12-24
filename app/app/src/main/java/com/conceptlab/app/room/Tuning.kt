package com.conceptlab.app.room

import android.content.Context
import android.content.pm.ApplicationInfo
import dev.conceptlab.core.ModelClient

/**
 * Lamps, taps and frozen moments from the command line, for stills. Works in debuggable builds only:
 * `adb shell setprop debug.conceptlab "key=900,open=lock,tap=key_gold#1,hold=READY:0.5"`. A tap counts once per different text.
 */
internal object Tuning {
    private val get by lazy { Class.forName("android.os.SystemProperties").getMethod("get", String::class.java) }
    private var raw = ""
    private var values = emptyMap<String, String>()
    private var frame = 0
    private val used = HashMap<String, String>()
    private var on = false

    fun start(ctx: Context) { on = ctx.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0 }

    fun read() {
        if (!on || frame++ % 12 != 0) return
        val now = runCatching { get.invoke(null, "debug.conceptlab") as String }.getOrDefault("")
        if (now != raw) { raw = now; values = now.split(',').filter { '=' in it }.associate { it.substringBefore('=') to it.substringAfter('=') } }
    }

    /** "hold=LINING_UP:0.9" stops an exhibit at that second of that phase. */
    fun held(phase: String, time: Float): Boolean {
        val (name, second) = values["hold"]?.split(':') ?: return false
        return phase == name && time >= second.toFloat()
    }

    fun value(name: String, normal: Float) = values[name]?.toFloatOrNull() ?: normal

    /** Answers like the model would, from a bundled file and in ten seconds. */
    fun standIn(ctx: Context, asset: String, heard: (String) -> Unit) = ModelClient { _, _ ->
        // "broken" is the bicycle with a chain wheel that does not fit
        val broken = asset.startsWith("broken")
        val text = ctx.assets.open(if (broken) "bicycle.json" else asset).bufferedReader().use { it.readText() }.let { if (broken) it.replaceFirst("\"teeth\": 16", "\"teeth\": 15") else it }
        Thread.sleep(2500)
        for (i in 1..30) { Thread.sleep(if (broken) 60 else 250); heard(text.take(text.length * i / 30)) }
        text
    }

    /** A command, given out once. */
    fun once(name: String): String? {
        val v = values[name] ?: return null
        if (used[name] == v) return null
        used[name] = v
        return v.substringBefore('#')
    }
}
