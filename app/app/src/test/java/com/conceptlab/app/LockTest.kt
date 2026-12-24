package com.conceptlab.app

import dev.conceptlab.core.lock.KeyId
import dev.conceptlab.core.lock.Lock
import dev.conceptlab.core.lock.LockMachine
import dev.conceptlab.core.lock.LockShapes
import dev.conceptlab.core.lock.LockSound
import dev.conceptlab.core.lock.Phase
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LockTest {
    private fun run(m: LockMachine, seconds: Float, each: (LockMachine) -> Unit = {}) {
        repeat((seconds * 60).toInt()) { m.advance(1 / 60f); each(m) }
    }

    @Test fun rightKeyPutsEverySplitOnTheEdgeAndOpens() {
        val m = LockMachine()
        m.tap(KeyId.GOLD)
        run(m, 9f) { if (it.turn != 0f) for (i in 0..4) assertEquals(Lock.EDGE, it.splitHeight(i), 1e-4f) }
        assertEquals(Phase.OPEN, m.phase)
        assertEquals(LockMachine.OPEN_TURN, m.turn, 0.01f)
    }

    @Test fun wrongKeyMissesWithEveryPinAndNeverTurns() {
        val m = LockMachine()
        m.tap(KeyId.STEEL)
        run(m, 9f) { assertTrue("turned ${it.turn}", abs(it.turn) < 6f) }
        assertEquals(Phase.STUCK, m.phase)
        for (i in 0..4) assertTrue("pin $i", abs(m.splitHeight(i) - Lock.EDGE) > 0.006f)
        assertEquals(0f, m.turn, 0f)
    }

    @Test fun pinsStandOnTheKeyAndNeverInIt() {
        val m = LockMachine()
        for (k in KeyId.entries) {
            for (step in 0..290) for (i in 0..4) {
                val slide = step / 1000f
                assertTrue(m.bitting(k).lift(i, slide) >= m.bitting(k).top(Lock.PIN_X[i] - slide) - 1e-5f)
            }
        }
    }

    @Test fun otherKeyWaitsForItsTurn() {
        val m = LockMachine()
        m.tap(KeyId.STEEL)
        run(m, 2f)
        m.tap(KeyId.GOLD)
        run(m, 16f)
        assertEquals(KeyId.GOLD, m.key)
        assertEquals(Phase.OPEN, m.phase)
    }

    @Test fun lightTouchesThePinsOneByOne() {
        val m = LockMachine()
        m.tap(KeyId.GOLD)
        val heard = ArrayList<LockSound>()
        run(m, 9f) { heard.addAll(it.drainSounds()) }
        assertEquals(listOf(0, 1, 2, 3, 4), heard.filterIsInstance<LockSound.Chime>().map { it.step })
        assertEquals(1, heard.count { it == LockSound.Turn })
    }

    @Test fun meshesAreSound() {
        val all = mapOf(
            "housing" to LockShapes.housing(), "housingCut" to LockShapes.housingCut(), "plug" to LockShapes.plug(), "plugCut" to LockShapes.plugCut(),
            "cam" to LockShapes.cam(), "spring" to LockShapes.spring(), "driver" to LockShapes.driver(), "gold" to LockShapes.key(Lock.RIGHT_KEY),
            "steel" to LockShapes.key(Lock.WRONG_KEY), "plate" to LockShapes.plate(), "rail" to LockShapes.rail(), "column" to LockShapes.column(1.1f),
        ) + (0..4).associate { "pin$it" to LockShapes.keyPin(it) }
        var triangles = 0
        for ((name, m) in all) {
            assertEquals(name, m.positions.size, m.normals.size)
            assertEquals(name, m.positions.size, m.texture.size)
            assertTrue(name, m.indices.isNotEmpty() && m.indices.size % 3 == 0 && m.indices.all { it in m.positions.indices })
            assertTrue(name, m.positions.all { it.x.isFinite() && it.y.isFinite() && it.z.isFinite() })
            assertTrue(name, m.normals.all { abs(it.length() - 1f) < 1e-3f })
            triangles += m.indices.size / 3 * (if (name == "spring" || name == "driver") 5 else 1)
        }
        println("triangles in the scene: $triangles")
        assertTrue(triangles < 60_000)
    }
}
