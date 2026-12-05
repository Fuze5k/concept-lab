package dev.conceptlab.core

import kotlinx.serialization.Serializable

/** One explainer: primitive parts, animated flows and steps. Format: spec/FORMAT.md. Coordinates are metres, +Y up. */
@Serializable
data class ConceptScene(
    val schema: String,
    val id: String,
    val title: String,
    val summary: String,
    val parts: List<Part>,
    val flows: List<Flow> = emptyList(),
    val steps: List<Step>,
)

@Serializable
data class Part(
    val id: String,
    val name: String,
    val shape: Shape,
    val pos: List<Double>,
    val size: List<Double>,
    val color: String,
    val rot: List<Double> = listOf(0.0, 0.0, 0.0),
    val opacity: Double = 1.0,
    val info: String,
    val anim: Anim? = null,
)

@Serializable
enum class Shape {
    @kotlinx.serialization.SerialName("box") BOX,
    @kotlinx.serialization.SerialName("sphere") SPHERE,
    @kotlinx.serialization.SerialName("cylinder") CYLINDER,
    @kotlinx.serialization.SerialName("cone") CONE,
}

@Serializable
data class Anim(val type: AnimType, val axis: Axis = Axis.Y, val speed: Double)

@Serializable
enum class AnimType {
    @kotlinx.serialization.SerialName("spin") SPIN,
    @kotlinx.serialization.SerialName("pulse") PULSE,
    @kotlinx.serialization.SerialName("bob") BOB,
}

@Serializable
enum class Axis {
    @kotlinx.serialization.SerialName("x") X,
    @kotlinx.serialization.SerialName("y") Y,
    @kotlinx.serialization.SerialName("z") Z,
}

@Serializable
data class Flow(
    val id: String,
    val label: String,
    val color: String,
    val points: List<List<Double>>,
    val speed: Double,
    val dots: Int = 5,
)

@Serializable
data class Step(
    val title: String,
    val text: String,
    val highlight: List<String> = emptyList(),
    val flows: List<String> = emptyList(),
    val moves: List<Move> = emptyList(),
)

@Serializable
data class Move(val part: String, val pos: List<Double>)
