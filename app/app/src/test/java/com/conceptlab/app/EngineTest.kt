package com.conceptlab.app

import dev.conceptlab.core.engine.Engine
import dev.conceptlab.core.engine.EngineMachine
import dev.conceptlab.core.engine.EngineShapes
import dev.conceptlab.core.engine.EngineSound
import dev.conceptlab.core.engine.Stroke
import dev.conceptlab.core.shape.P2
import dev.conceptlab.core.shape.V3
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The mechanism is checked at every degree of both turns: what a judge could see as wrong must be impossible. */
class EngineTest {
    private val angles = (0 until 720).map { it.toFloat() }

    @Test fun rodHangsOnTheCrankAndOnThePiston() {
        for (a in angles) {
            val rod = Engine.rodPose(a)
            val low = rod.at(V3(0f, 0f, 0f))
            val high = rod.at(V3(0f, Engine.ROD, 0f))
            val pin = Engine.crankPose(a).at(V3(0f, Engine.CRANK, 0f))
            assertEquals("big end at $a", 0f, (low - pin).length(), 1e-5f)
            assertEquals("small end at $a", 0f, (high - Engine.pistonPose(a).at(V3(0f, 0f, 0f))).length(), 1e-5f)
        }
    }

    @Test fun pistonStaysUnderTheHeadAndClearOfTheValves() {
        for (a in angles) {
            assertTrue("crown under the deck at $a", Engine.crown(a) < Engine.DECK - 0.002f)
            for (side in listOf(-1, 1)) for (edge in listOf(-1f, 0f, 1f)) {
                val p = Engine.valvePose(side, a).at(V3(edge * Engine.VALVE_R, 0f, 0f))
                assertTrue("valve $side meets the piston at $a: ${p.y - Engine.crown(a)}", p.y - Engine.crown(a) > 0.002f)
                assertTrue("valve $side meets the wall at $a", abs(p.x) < Engine.BORE - 0.001f)
            }
        }
    }

    @Test fun camsPushTheValvesAndNeverReachIntoThem() {
        for (side in listOf(-1, 1)) {
            val outline = dev.conceptlab.core.shape.Shapes.inset(dev.conceptlab.core.shape.Shapes.ccw(Engine.camPitch(side)), Engine.DOME)
            for (a in angles) {
                val dome = Engine.valvePose(side, a).at(V3(0f, Engine.STEM, 0f))
                val cam = Engine.camPose(side, a)
                val gap = outline.minOf { (cam.at(V3(it.a, it.b, 0f)) - dome).length() } - Engine.DOME
                assertTrue("cam $side at $a: $gap", gap > -0.0005f && gap < 0.0009f)
            }
        }
    }

    @Test fun valvesOpenInTheirStrokesOnly() {
        assertTrue(Engine.intakeLift(110f) > 0.009f && Engine.exhaustLift(610f) > 0.009f)
        for (a in angles) {
            if (a in 240f..480f) assertEquals("both shut at $a", 0f, Engine.intakeLift(a) + Engine.exhaustLift(a), 0f)
            if (Engine.intakeLift(a) > 0.001f) assertTrue("intake open at $a", a < 235f || a > 705f)
            if (Engine.exhaustLift(a) > 0.001f) assertTrue("exhaust open at $a", a > 485f || a < 15f)
        }
    }

    @Test fun beltTurnsTheCamsAtHalfTheSpeedOfTheCrank() {
        val (crank, right, left) = EngineShapes.belt.wheels
        assertEquals(2f, right.r / crank.r, 1e-4f)
        assertEquals(2f, left.r / crank.r, 1e-4f)
        // the belt touches every wheel and never cuts into one
        for (w in EngineShapes.belt.wheels) {
            val near = (0..2000).minOf { i -> EngineShapes.belt.at(EngineShapes.belt.length * i / 2000).first.let { p: P2 -> hypot(p.a - w.x, p.b - w.y) } }
            assertEquals(w.r, near, 1e-4f)
        }
    }

    @Test fun gasIsNeverInThePistonAndPassesOnlyOpenValves() {
        var seen = 0
        for (a in angles) for (i in 0 until Engine.MOLECULES) {
            val (p, _) = Engine.molecule(i, a) ?: continue
            seen++
            val inChamber = p.y < Engine.roof(p.x) + 0.0005f && abs(p.x) < Engine.BORE
            if (inChamber) {
                assertTrue("molecule $i in the piston at $a", p.y >= Engine.crown(a) + Engine.MOLECULE_R - 1e-5f)
                assertTrue("molecule $i in the wall at $a", hypot(p.x, p.z) < Engine.BORE - Engine.MOLECULE_R + 0.0005f)
            } else {
                val lift = if (p.x < 0f) Engine.intakeLift(a) else Engine.exhaustLift(a)
                assertTrue("molecule $i in a port at $a", p.y in 0.215f..0.256f)
                if (p.y < 0.243f && abs(p.x) < 0.047f) assertTrue("molecule $i passes a shut valve at $a, lift $lift", lift > 0.0015f)
            }
        }
        assertTrue(seen > 20_000)
        assertTrue("all of it is in while it is squeezed", (0 until Engine.MOLECULES).all { Engine.molecule(it, 300f)!!.first.let { p -> p.y < Engine.roof(p.x) } })
    }

    @Test fun handTurnsTheWheelManyTimesAndBack() {
        val m = EngineMachine()
        fun at(deg: Float) = (deg * PI / 180).let { sin(it).toFloat() to cos(it).toFloat() }
        at(0f).let { (x, y) -> m.grab(x, y) }
        for (d in 0..900 step 10) { at(d.toFloat()).let { (x, y) -> m.pull(x, y) }; m.advance(1 / 60f) }
        repeat(60) { m.advance(1 / 60f) }
        assertEquals(900f, m.angle, 1f)
        for (d in 900 downTo 600 step 10) { at(d.toFloat()).let { (x, y) -> m.pull(x, y) }; m.advance(1 / 60f) }
        repeat(60) { m.advance(1 / 60f) }
        assertEquals(600f, m.angle, 1f)
        m.letGo(); repeat(60 * 6) { m.advance(1 / 60f) }
        assertTrue(m.standing)
    }

    @Test fun dialGoesToEachStrokeAndStopsThere() {
        val m = EngineMachine()
        for (s in listOf(Stroke.POWER, Stroke.INTAKE, Stroke.EXHAUST, Stroke.COMPRESSION)) {
            m.goTo(s)
            repeat(60 * 8) { m.advance(1 / 60f) }
            assertEquals(s, m.stroke)
            assertTrue(m.standing)
        }
        m.reset()
        val heard = ArrayList<EngineSound>()
        while (m.angle < 1440f) { m.advance(1 / 60f); heard.addAll(m.drainSounds()) }
        assertEquals("one fire in two turns", 2, heard.count { it == EngineSound.FIRE })
    }

    // Risk: it stops while he first looks at it, or lights again by itself after he has stopped it.
    @Test
    fun itRunsFirstAndStopsOnlyWhenHeSaysSo() {
        val m = EngineMachine()
        m.show()
        repeat(500) { m.advance(0.016f); assertTrue("never stops", m.speed > 150f) }
        assertTrue("three rounds of all four strokes in the first 8 s: ${m.angle}", m.angle > 3 * 720f && m.lively)
        repeat(300) { m.advance(0.016f) }
        assertTrue("then slowly, stroke by stroke", !m.lively && m.speed in 70f..90f)
        m.runOrStop()
        repeat(900) { m.advance(0.016f) }
        assertTrue("it stays off", m.standing && !m.started)
        m.push(); repeat(300) { m.advance(0.016f) }
        assertTrue("a push past the spark lights it", m.started && m.mode == EngineMachine.Mode.RUNNING)
    }

    // Risk: a cold engine that starts by itself, or that never starts under the hand.
    @Test
    fun aColdEngineStartsUnderTheHand() {
        val m = EngineMachine()
        m.cold()
        repeat(300) { m.advance(0.016f) }
        assertEquals("cold it stands still", 24f, m.angle, 0.01f)
        fun at(deg: Float) = Math.toRadians(deg.toDouble()).let { (0.13f * Math.sin(it)).toFloat() to (0.13f * Math.cos(it)).toFloat() }
        at(0f).let { m.grab(it.first, it.second) }
        // two strokes by hand, about a turn; a short turn is not enough
        for (i in 1..40) { at(i * 5f).let { m.pull(it.first, it.second) }; m.advance(0.016f) }
        assertTrue("not yet", !m.started)
        for (i in 41..100) { at(i * 5f).let { m.pull(it.first, it.second) }; m.advance(0.016f) }
        assertTrue("it runs", m.started && m.mode == EngineMachine.Mode.RUNNING)
        assertTrue(EngineSound.START in m.drainSounds())
        m.letGo()
        val before = m.angle
        repeat(300) { m.advance(0.016f) }
        assertTrue("and goes on without him", m.angle > before + 300f && m.mode == EngineMachine.Mode.RUNNING)
    }
}
