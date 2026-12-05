package dev.conceptlab.core

import kotlin.math.hypot
import kotlin.math.sqrt

/** Where each part sits at a given step: base positions with every move up to and including that step applied. */
object StepState {
    fun positionsAt(scene: ConceptScene, step: Int): Map<String, List<Double>> {
        require(step in scene.steps.indices) { "step $step out of range 0..${scene.steps.lastIndex}" }
        val pos = scene.parts.associate { it.id to it.pos }.toMutableMap()
        for (s in scene.steps.take(step + 1)) for (m in s.moves) pos[m.part] = m.pos
        return pos
    }
}

/** Dots travel along a polyline at constant speed. */
object FlowPath {
    fun length(points: List<List<Double>>): Double = points.zipWithNext().sumOf { (a, b) -> dist(a, b) }

    /** Point at fraction [t] in 0..1 of the path length; t outside the range wraps around (looping flow). */
    fun pointAt(points: List<List<Double>>, t: Double): List<Double> {
        require(points.size >= 2) { "a path needs two points" }
        val total = length(points)
        if (total == 0.0) return points.first()
        var remaining = (((t % 1.0) + 1.0) % 1.0) * total
        for ((a, b) in points.zipWithNext()) {
            val seg = dist(a, b)
            if (remaining <= seg) {
                val f = if (seg == 0.0) 0.0 else remaining / seg
                return List(3) { a[it] + (b[it] - a[it]) * f }
            }
            remaining -= seg
        }
        return points.last()
    }

    private fun dist(a: List<Double>, b: List<Double>) = sqrt(hypot(b[0] - a[0], b[1] - a[1]).let { it * it } + (b[2] - a[2]).let { it * it })
}
