package com.conceptlab.app

import dev.conceptlab.core.watch.Escapement
import dev.conceptlab.core.watch.Watch
import dev.conceptlab.core.watch.WatchMachine
import dev.conceptlab.core.watch.WatchMachine.Phase
import dev.conceptlab.core.watch.WatchSound
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WatchTest {
    // Risk: a wheel that only looks held. Over many swings no tooth may stand in a stone, and each swing lets exactly half a tooth by.
    @Test
    fun everySwingLetsOneToothSlipBy() {
        var w = Escapement.start(-120f)
        val rests = ArrayList<Float>()
        var back = 0f
        for (swing in 0 until 40) {
            val dir = if (swing % 2 == 0) 1 else -1
            for (i in -300..300) {
                val before = w
                w = Escapement.settle(w, Escapement.fork(dir * i * 0.4f))
                back = maxOf(back, before - w)
                assertTrue("a tooth stands in a stone in swing $swing at ${dir * i * 0.4f}", !Escapement.clash(w, Escapement.fork(dir * i * 0.4f)))
            }
            rests.add(w)
        }
        val steps = rests.zipWithNext { a, b -> b - a }
        println("steps ${steps.take(4)}, pushed back at most $back")
        for (s in steps) assertEquals(Escapement.PITCH / 2, s, 0.35f)
        assertTrue("the fork pushes the wheel back by $back degrees", back < 1f)
        assertTrue("a pushed tooth rests on a stone", Escapement.clash(w + 0.15f, Escapement.fork(-120f)))
    }

    // Risk: wheels drawn beside each other instead of in each other.
    @Test
    fun wheelsMesh() {
        val at = listOf(Watch.BARREL, Watch.SECOND, Watch.THIRD, Watch.ESCAPE)
        for ((i, p) in Watch.TRAIN.withIndex()) {
            assertEquals("pair $i", p.wheelR + p.pinionR, hypot(at[i].a - at[i + 1].a, at[i].b - at[i + 1].b), 0.0003f)
            assertEquals("teeth of pair $i", p.wheelR / p.wheel, p.pinionR / p.pinion, 0.00006f)
        }
        assertTrue("the seconds go clockwise", Watch.RATES[2] < 0 && abs(Watch.RATES[2] + 0.2f) < 1e-4f)
    }

    private fun wind(m: WatchMachine, turns: Float, dir: Int = -1) {
        fun at(a: Float) = Watch.BARREL.let { c -> (c.a + 0.05f * cos(a)) to (c.b + 0.05f * sin(a)) }
        at(0f).let { m.grabKey(it.first, it.second) }
        val n = (turns * 60).toInt()
        for (i in 1..n) { at(dir * i / 60f * 2 * Math.PI.toFloat()).let { m.pull(it.first, it.second) }; m.advance(0.016f) }
        m.letGo()
    }

    @Test
    fun theKeyWindsOneWayOnlyAndThenItBeats() {
        val m = WatchMachine()
        wind(m, 0.8f, dir = 1)
        assertEquals("turned the wrong way", 0f, m.wound, 0.001f)
        repeat(100) { m.advance(0.016f) }
        assertEquals("a slack watch stands still", Phase.SLACK, m.phase)
        wind(m, 0.5f)
        assertEquals(Phase.WINDING, m.phase)
        assertEquals(0.5f, m.wound, 0.02f)
        assertTrue(WatchSound.CLICK in m.drainSounds())
        wind(m, 0.6f)
        assertEquals(Phase.GLOW, m.phase)
        repeat(200) { m.advance(0.016f) }
        assertEquals(Phase.BEATING, m.phase)
        m.drainSounds()
        var ticks = 0
        var top = 0f
        repeat(625) { m.advance(0.016f); top = maxOf(top, abs(m.balance)); ticks += m.drainSounds().count { it == WatchSound.TICK || it == WatchSound.TOCK } }
        println("in 10 s $ticks ticks, the balance swings $top degrees")
        assertTrue("$ticks ticks in ten seconds", ticks in 18..21)
        assertTrue("swings $top", top in 115f..155f)
        wind(m, 5f)
        assertEquals("the spring is full", WatchMachine.FULL, m.wound, 0.001f)
    }

    // Risk: it stands still when he first sees it, never runs down, or runs down in the library.
    @Test
    fun itBeatsFirstAndThenItsSpringIsEmpty() {
        val m = WatchMachine()
        m.show()
        var good = 0f
        var all = 0f
        while (m.phase != Phase.SLACK && all < 60f) { m.advance(0.016f); all += 0.016f; if (m.wound > 0.05f) good = all }
        println("beats fully for $good s, stands after $all s")
        assertTrue("$good s, $all s", good in 5f..8f && all in 10f..25f)
        repeat(200) { m.advance(0.016f) }
        assertEquals("an empty spring does not start it again", Phase.SLACK, m.phase)
        // wound while it still beats: the light comes, and the beat goes on
        m.show(); m.drainSounds(); wind(m, 1.1f)
        assertEquals(Phase.GLOW, m.phase)
        val b = m.balance
        repeat(20) { m.advance(0.016f) }
        assertTrue("it swings on", abs(m.balance - b) > 5f)
        m.wake(); repeat(5000) { m.advance(0.016f) }
        assertEquals("in the library it beats for ever", Phase.BEATING, m.phase)
    }

    // Risk: time running on while the player holds the balance, or not starting again.
    @Test
    fun heldTimeStandsStill() {
        val m = WatchMachine()
        wind(m, 1.1f)
        repeat(500) { m.advance(0.016f) }
        val c = Watch.BALANCE
        m.grabBalance(c.a + 0.05f, c.b)
        repeat(60) { m.advance(0.016f) }
        val held = m.wheel
        m.drainSounds()
        repeat(300) { m.advance(0.016f) }
        assertEquals("time stands", held, m.wheel, 0.001f)
        // by hand to one side and back: one tooth each way
        fun swing(to: Float) { val from = m.balance; for (i in 1..80) { val a = (from + (to - from) * i / 80) - held0; m.pull(c.a + 0.05f * cos(Math.toRadians(a.toDouble())).toFloat(), c.b + 0.05f * sin(Math.toRadians(a.toDouble())).toFloat()); m.advance(0.016f) }; repeat(40) { m.advance(0.016f) } }
        held0 = m.balance
        swing(100f); m.drainSounds()
        swing(-100f)
        assertEquals("one tick by hand", 1, m.drainSounds().count { it == WatchSound.TICK || it == WatchSound.TOCK })
        swing(100f)
        assertEquals("one tick back", 1, m.drainSounds().count { it == WatchSound.TICK || it == WatchSound.TOCK })
        m.letGo()
        repeat(400) { m.advance(0.016f) }
        assertTrue("it goes on", m.drainSounds().count { it == WatchSound.TICK || it == WatchSound.TOCK } > 6)
        m.reset()
        repeat(100) { m.advance(0.016f) }
        assertEquals(Phase.SLACK, m.phase)
    }
    private var held0 = 0f
}
