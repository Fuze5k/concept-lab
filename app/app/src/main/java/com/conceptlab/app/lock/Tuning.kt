package com.conceptlab.app.lock

import dev.conceptlab.core.lock.LockMachine

/**
 * Lamps and taps from the command line while the app runs, for debug builds on the emulator only:
 * `adb shell setprop debug.conceptlab "key=900,rim=600,ibl=-0.5,tap=gold#1"`. A tap counts once per different text.
 */
internal object Tuning {
    private val get by lazy { Class.forName("android.os.SystemProperties").getMethod("get", String::class.java) }
    private var raw = ""
    private var values = emptyMap<String, String>()
    private var frame = 0
    private var lastTap = ""

    fun light(exhibit: LockExhibit) {
        if (frame++ % 12 == 0) {
            val now = runCatching { get.invoke(null, "debug.conceptlab") as String }.getOrDefault("")
            if (now != raw) { raw = now; values = now.split(',').filter { '=' in it }.associate { it.substringBefore('=') to it.substringAfter('=') } }
        }
        exhibit.tune()
    }

    /** "hold=LINING_UP:0.9" stops the machine at that second of that phase, for stills. */
    fun held(m: LockMachine): Boolean {
        val (phase, second) = values["hold"]?.split(':') ?: return false
        return m.phase.name == phase && m.time >= second.toFloat()
    }

    fun value(name: String, normal: Float) = values[name]?.toFloatOrNull() ?: normal

    fun text(name: String): String? {
        val v = values[name] ?: return null
        if (v == lastTap) return null
        lastTap = v
        return v.substringBefore('#')
    }
}
