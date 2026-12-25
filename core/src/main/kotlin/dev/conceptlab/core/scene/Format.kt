package dev.conceptlab.core.scene

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * A machine as a frontier model describes it: format conceptlab/2, see spec/FORMAT.md. Millimetres; +x right, +y up, +z towards the
 * player; the origin is the middle of the top of the stand. One number drives everything: u, the player's hand.
 */
@Serializable
data class Scene(
    val format: String, val id: String, val title: String, val question: String, val summary: String,
    val drive: Drive, val parts: List<ScenePart>, val flows: List<SceneFlow> = emptyList(), val steps: List<SceneStep>, val sounds: List<Sounding> = emptyList(),
)

/** What the player moves. Turning: u counts turns and never ends. Sliding: u goes from 0 to 1 over [distance] along [axis]. */
@Serializable
data class Drive(val kind: DriveKind, val part: String, val seconds: Float, val axis: Axis3 = Axis3.Y, val distance: Float = 0f)

@Serializable enum class DriveKind { @SerialName("turn") TURN, @SerialName("slide") SLIDE }
@Serializable enum class Axis3 { @SerialName("x") X, @SerialName("y") Y, @SerialName("z") Z }

@Serializable
data class ScenePart(
    val id: String, val name: String, val info: String, val shape: Form, val finish: Coat, val color: String? = null,
    val at: List<Float> = ZERO, val turn: List<Float> = ZERO, val on: String? = null, val move: Motion? = null,
    val copies: Copies? = null, val only: List<Int>? = null, val inside: String? = null,
)

@Serializable
enum class Coat {
    @SerialName("brass") BRASS, @SerialName("steel") STEEL, @SerialName("copper") COPPER, @SerialName("gold") GOLD, @SerialName("iron") IRON,
    @SerialName("aluminium") ALUMINIUM, @SerialName("bronze") BRONZE, @SerialName("blued") BLUED, @SerialName("wood") WOOD, @SerialName("rubber") RUBBER,
    @SerialName("porcelain") PORCELAIN, @SerialName("enamel") ENAMEL, @SerialName("cloth") CLOTH, @SerialName("glass") GLASS, @SerialName("light") LIGHT,
}

/** [count] times the same: in a row by [step], or in a ring around [ring] through the part's own origin. Copy n lives [late] * n behind in u. */
@Serializable
data class Copies(val count: Int, val step: List<Float> = ZERO, val ring: Axis3? = null, val late: Float = 0f)

@Serializable
sealed interface Form {
    @Serializable @SerialName("block") data class Block(val size: List<Float>, val round: Float = 0f) : Form
    /** Turned on a lathe around y; [profile] is the silhouette, [radius, height] from the bottom to the top. */
    @Serializable @SerialName("turned") data class Turned(val profile: List<List<Float>>) : Form
    /** Hollow and turned around y; [section] is the closed outline of the wall, [open] degrees are sawn out towards the player. */
    @Serializable @SerialName("shell") data class Shell(val section: List<List<Float>>, val open: Float = 180f) : Form
    /** Cut from sheet in the x-y plane. */
    @Serializable @SerialName("plate") data class Plate(val outline: List<List<Float>>, val thick: Float, val holes: List<Hole> = emptyList(), val smooth: Boolean = false) : Form
    @Serializable @SerialName("disc") data class Disc(val r: Float, val thick: Float, val hole: Float = 0f) : Form
    @Serializable @SerialName("tube") data class Tube(val path: List<List<Float>>, val r: Float, val smooth: Boolean = true, val closed: Boolean = false) : Form
    /** Stands on y = 0 and is [length] tall; with a "rod" motion it is squeezed and stretched between its two ends. */
    @Serializable @SerialName("spring") data class Spring(val r: Float, val wire: Float, val turns: Float, val length: Float) : Form
    @Serializable @SerialName("ball") data class Ball(val r: Float) : Form
    /** Both kinds of wheels face the player; [r] is the pitch radius: where the teeth meet, or where the chain lies. */
    @Serializable @SerialName("gear") data class Gear(val teeth: Int, val r: Float, val thick: Float, val hole: Float = 0f, val light: Boolean = true) : Form
    @Serializable @SerialName("sprocket") data class Sprocket(val teeth: Int, val r: Float, val thick: Float, val hole: Float = 0f, val light: Boolean = true) : Form
    /** Laid around sprockets; the first one drives it. */
    @Serializable @SerialName("chain") data class Chain(val around: List<String>) : Form
    @Serializable @SerialName("belt") data class Band(val around: List<String>, val width: Float) : Form
}

@Serializable data class Hole(val at: List<Float>, val r: Float)

/** A point of a part, in that part's own millimetres. */
@Serializable data class Point(val part: String, val at: List<Float> = ZERO)

@Serializable
sealed interface Motion {
    /** Turned by the drive directly: [degrees] for each 1 of u, positive is clockwise for z as the player sees it. */
    @Serializable @SerialName("turns") data class Turns(val degrees: Float, val axis: Axis3 = Axis3.Z) : Motion
    /** A gear that another gear turns; the ratio comes from the teeth. */
    @Serializable @SerialName("meshed") data class Meshed(val with: String) : Motion
    /** A sprocket or wheel that a chain or belt turns; of several, the one shown in the present step. */
    @Serializable @SerialName("chained") data class Chained(val by: List<String>) : Motion
    /** Any other motion: places and turns at chosen values of u, joined smoothly; [every] repeats them. */
    @Serializable @SerialName("keys") data class Keys(val keys: List<Key>, val every: Float = 0f) : Motion
    @Serializable @SerialName("swings") data class Swings(val degrees: Float, val every: Float, val axis: Axis3 = Axis3.Z, val shift: Float = 0f) : Motion
    /** Drawn upright from its own origin, it reaches from [foot] to [head]. */
    @Serializable @SerialName("rod") data class Rod(val foot: Point, val head: Point) : Motion
    /** Slides along [axis] only, held at [length] from the pin [by]. */
    @Serializable @SerialName("pushed") data class Pushed(val by: Point, val length: Float, val axis: Axis3 = Axis3.Y) : Motion
}

@Serializable data class Key(val u: Float, val move: List<Float> = ZERO, val turn: List<Float> = ZERO)

/** [part] is heard when u passes [u], and again every [every]: a note such as "F#5", or a click, knock or thud. */
@Serializable data class Sounding(val part: String, val u: Float, val play: String, val every: Float = 0f) {
    /** The note as a number, 60 is C4; null for the other sounds. */
    val note: Int? get() = NOTE.matchEntire(play)?.let { m -> 12 * (m.groupValues[3].toInt() + 1) + "C D EF G A B".indexOf(m.groupValues[1]) + when (m.groupValues[2]) { "#" -> 1; "b" -> -1; else -> 0 } }
    companion object { private val NOTE = Regex("([A-G])([#b]?)([3-7])"); val KNOCKS = listOf("click", "knock", "thud"); val NOTES = 60..84 }
}

/** Beads that run along a path in the steps that name it. */
@Serializable data class SceneFlow(val id: String, val color: String, val path: List<List<Float>>, val beads: Int = 10, val seconds: Float = 3f, val open: List<List<Float>>? = null, val every: Float = 1f) {
    /** Does it flow while the drive stands at [u]? Without [open] it always does. */
    fun runs(u: Float) = open == null || (u - kotlin.math.floor(u / every) * every).let { at -> open.any { at >= it[0] && at <= it[1] } }
}

/** [look] parts shine, [glass] parts turn to glass, [play] is the stretch of u that a sliding drive runs through. */
@Serializable
data class SceneStep(
    val title: String, val text: String, val look: List<String> = emptyList(), val glass: List<String> = emptyList(),
    val flows: List<String> = emptyList(), val play: List<Float>? = null,
)

internal val ZERO = listOf(0f, 0f, 0f)
