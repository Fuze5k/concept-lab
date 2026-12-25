package dev.conceptlab.core.shape

/** The table everything stands on. Its top is at y = 0, the player looks from +z. */
object Furniture {
    const val WIDTH = 1.56f
    const val DEPTH = 0.50f
    private const val THICK = 0.036f

    /** A plate lying flat, its top at y = 0. */
    fun slab(w: Float, d: Float, round: Float, thick: Float, bevel: Float): Mesh =
        Shapes.plate(Shapes.roundedBox(0f, 0f, w, d, round, 28), emptyList(), Plane.ALONG_Z, -thick, 0f, bevel).placed(Pose(turn = Q.x(-90f)))

    fun top(): Mesh = slab(WIDTH, DEPTH, 0.20f, THICK, 0.005f)
    fun trim(): Mesh = slab(WIDTH + 0.005f, DEPTH + 0.005f, 0.2025f, 0.006f, 0.0014f).moved(V3(0f, -0.015f, 0f))

    /** The step at the back of the table, for a second row: its foot is at y = 0. */
    const val STEP = 0.190f
    private const val STEP_WIDTH = 1.16f
    private const val STEP_DEPTH = 0.150f
    fun step(): Mesh = slab(STEP_WIDTH, STEP_DEPTH, 0.030f, STEP, 0.006f).moved(V3(0f, STEP, 0f))
    fun stepTrim(): Mesh = slab(STEP_WIDTH + 0.005f, STEP_DEPTH + 0.005f, 0.0325f, 0.006f, 0.0014f).moved(V3(0f, STEP - 0.012f, 0f))

    /** A capstan at the right end of the table: who takes it moves the table. */
    val KNOB = V3(0.665f, 0f, 0.030f)
    fun knob(): Mesh = Shapes.turned(listOf(P2(0.027f, 0f), P2(0.027f, 0.004f), P2(0.024f, 0.007f), P2(0.0115f, 0.011f), P2(0.0095f, 0.020f), P2(0.0110f, 0.030f)) +
        Shapes.arc(0f, 0.045f, 0.0205f, -50f, 90f, 14), steps = 40)
    fun knobFoot(): Mesh = Shapes.turned(listOf(P2(0.036f, 0f), P2(0.036f, 0.005f), P2(0.033f, 0.008f), P2(0f, 0.008f)), steps = 40)

    /** How far the top of the legs lies below the top of the table. */
    const val LEG_TOP = THICK

    /** Two turned legs down to the floor, [drop] metres below the top. */
    fun legs(drop: Float): Mesh {
        val m = Mesh()
        val line = listOf(P2(0.120f, -drop), P2(0.120f, -drop + 0.012f), P2(0.112f, -drop + 0.018f), P2(0.052f, -drop + 0.030f)) +
            List(9) { i -> (i / 8f).let { t -> P2(0.024f + 0.020f * (1 - t) * (1 - t), -drop + 0.032f + 0.10f * t) } } +
            listOf(P2(0.024f, -0.16f)) + List(9) { i -> (i / 8f).let { t -> P2(0.024f + 0.052f * t * t, -0.15f + 0.10f * t) } } + listOf(P2(0.084f, -0.044f), P2(0.084f, -THICK))
        for (x in listOf(-0.50f, 0.50f)) m.add(Shapes.turned(line, steps = 40).moved(V3(x, 0f, 0f)))
        return m
    }
}
