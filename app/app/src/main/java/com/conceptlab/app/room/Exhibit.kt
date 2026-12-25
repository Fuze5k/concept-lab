package com.conceptlab.app.room

import com.pico.spatial.core.ecs.Entity

/** What the card beside an exhibit says. */
data class Words(val title: String, val body: String, val hint: String? = null, val small: String? = null, val tip: String? = null)

/** One thing on the table. Its origin is the middle of the underside of its own plate. */
interface Exhibit {
    val id: String

    /** The name on its label. */
    val name: String

    /** A second, smaller line on the label. */
    val note: String? get() = null
    val root: Entity

    /** Size on stage, as a factor on its own metres. */
    val size: Float

    /** How wide it stands, in its own metres. */
    val wide: Float

    /** Null while there is something to look at instead of read. */
    val words: Words?

    /** 1 when the room should step back into the dark. */
    val dusk: Float

    /** It has been picked from the table. */
    fun taken() = Unit

    fun tick(dt: Float)

    /** [part] is the thing under the pointer. */
    fun tap(part: Entity?)

    /** True when this thing can be taken by hand; [drag] then gets metres from where it was taken: right, up, towards the player. */
    fun take(part: Entity?): Boolean = false

    /** Where he took it, in the exhibit's own metres from the middle of its plate: right and up. */
    fun takenAt(x: Float, y: Float) = Unit
    fun drag(x: Float, y: Float, z: Float) = Unit
    fun letGo() = Unit

    /** Buttons for the card, if any: label to action. */
    val controls: List<Pair<String, () -> Unit>> get() = emptyList()

    /** Back to its first state, when it leaves the stage. */
    fun rest()
    fun close() { root.destroy(true) }
}
