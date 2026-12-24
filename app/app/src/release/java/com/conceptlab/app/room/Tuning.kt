package com.conceptlab.app.room

import android.content.Context
import dev.conceptlab.core.ModelClient

/** The release build takes no commands from outside: nothing here reads anything. The debug build has the working one. */
@Suppress("UNUSED_PARAMETER")
internal object Tuning {
    fun read() = Unit
    fun held(phase: String, time: Float) = false
    fun value(name: String, normal: Float) = normal
    fun once(name: String): String? = null
    fun question(ctx: Context): Pair<String, ((String) -> Unit) -> ModelClient>? = null
}
