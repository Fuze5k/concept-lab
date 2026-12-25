package com.conceptlab.app

import dev.conceptlab.core.lock.KeyId
import dev.conceptlab.core.lock.Lock
import dev.conceptlab.core.lock.LockMachine
import dev.conceptlab.core.lock.LockShapes
import dev.conceptlab.core.lock.LockSound
import dev.conceptlab.core.lock.Phase
import dev.conceptlab.core.shape.Furniture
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
        run(m, 36f) { if (it.turn != 0f) for (i in 0..4) assertEquals(Lock.EDGE, it.splitHeight(i), 1e-4f) }
        assertEquals(Phase.OPEN, m.phase)
        assertEquals(LockMachine.OPEN_TURN, m.turn, 0.01f)
    }

    @Test fun wrongKeyMissesWithEveryPinAndNeverTurns() {
        val m = LockMachine()
        m.tap(KeyId.STEEL)
        run(m, 36f) { assertTrue("turned ${it.turn}", abs(it.turn) < 6f) }
        assertEquals(Phase.STUCK, m.phase)
        for (i in 0..4) assertTrue("pin $i", abs(m.splitHeight(i) - Lock.EDGE) > 0.006f)
        assertEquals(0f, m.turn, 0f)
    }

    @Test fun boltHoldsTheDoorUntilThePlugHasTurned() {
        val m = LockMachine()
        val eye = LockShapes.STAPLE_Y - 0.0045f
        val top = 0.046f // of the bolt above its pin
        m.tap(KeyId.GOLD)
        assertTrue("shut: the bolt stands in the eye", LockShapes.boltHeight(0f) + top > eye + 0.006f)
        run(m, 36f) { if (it.door > 0f) assertTrue("the bolt is clear of the eye", LockShapes.boltHeight(it.turn) + top < eye - 0.005f) }
        assertEquals(1f, m.door, 0.01f)
        m.tap(null) // shuts it again: door first, then the bolt
        run(m, 5f) { if (it.door > 0f) assertTrue(LockShapes.boltHeight(it.turn) + top < eye) }
        assertEquals(Phase.WAITING, m.phase)
        assertEquals(0f, m.door, 0f)
    }

    @Test fun aHandCanTurnTheRightKeyButNotTheWrongOne() {
        val right = LockMachine()
        right.tap(KeyId.GOLD)
        while (right.phase != Phase.READY) right.advance(1 / 60f)
        right.turnByHand(20f); right.advance(1 / 60f)
        assertEquals(20f, right.turn, 0.01f)
        right.letGo(); run(right, 0.5f)
        assertEquals("let go too early: it falls back", 0f, right.turn, 0.01f)
        right.turnByHand(40f); right.advance(1 / 60f); right.letGo(); run(right, 3f)
        assertEquals(Phase.OPEN, right.phase)
        val wrong = LockMachine()
        wrong.tap(KeyId.STEEL)
        while (wrong.phase != Phase.STUCK) wrong.advance(1 / 60f)
        wrong.turnByHand(500f); run(wrong, 1f) { assertTrue(abs(it.turn) <= 4.2f) }
        wrong.letGo(); wrong.advance(1 / 60f)
        assertEquals(0f, wrong.turn, 0f)
    }

    // Risk: the first showing gives the light away, does not end, or locks the player out.
    @Test fun itShowsTheWholeOnceAndThenWaitsForHim() {
        val m = LockMachine()
        m.show()
        var open = 0f
        var bright = 0f
        var seconds = 0f
        while (m.phase != Phase.WAITING && seconds < 30f) { m.advance(1 / 60f); seconds += 1 / 60f; open = maxOf(open, m.door); bright = maxOf(bright, m.lineLight) }
        assertEquals("the door has been open", 1f, open, 0.03f)
        assertEquals("the light is kept for his own try", 0f, bright, 0f)
        assertTrue("$seconds s", seconds < 12f && !m.showing)
        // he need not wait for the end
        m.show(); run(m, 1f); m.tap(KeyId.STEEL); run(m, 16f)
        assertEquals(KeyId.STEEL, m.key); assertEquals(Phase.STUCK, m.phase)
        m.show(); run(m, 1f); m.tap(KeyId.GOLD)
        while (m.phase != Phase.LINING_UP) m.advance(1 / 60f)
        // a hand that takes the key while the light still runs does not come too early
        m.turnByHand(5f)
        while (m.phase != Phase.READY) m.advance(1 / 60f)
        m.turnByHand(30f); m.advance(1 / 60f)
        assertEquals(25f, m.turn, 0.01f)
    }

    @Test fun pinsStandOnTheKeyAndNeverInIt() {
        val m = LockMachine()
        for (k in KeyId.entries) {
            for (step in 0..258) for (i in 0..4) {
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
        run(m, 40f)
        assertEquals(KeyId.GOLD, m.key)
        assertEquals(Phase.OPEN, m.phase)
    }

    @Test fun lightTouchesThePinsOneByOne() {
        val m = LockMachine()
        m.tap(KeyId.GOLD)
        val heard = ArrayList<LockSound>()
        run(m, 36f) { heard.addAll(it.drainSounds()) }
        assertEquals(listOf(0, 1, 2, 3, 4), heard.filterIsInstance<LockSound.Chime>().map { it.step })
        assertEquals(1, heard.count { it == LockSound.Turn })
    }

    @Test fun meshesAreSound() {
        val all = mapOf(
            "housing" to LockShapes.housing(), "housingCut" to LockShapes.housingCut(), "plug" to LockShapes.plug(), "plugCut" to LockShapes.plugCut(),
            "tail" to LockShapes.tail(), "bolt" to LockShapes.bolt(), "cabinet" to LockShapes.cabinet(), "door" to LockShapes.door(), "doorTrim" to LockShapes.doorTrim(), "stone" to LockShapes.stone(), "guides" to LockShapes.boltGuides(), "spring" to LockShapes.spring(), "driver" to LockShapes.driver(), "gold" to LockShapes.key(Lock.RIGHT_KEY),
            "steel" to LockShapes.key(Lock.WRONG_KEY), "plate" to LockShapes.plate(), "rail" to LockShapes.rail(), "table" to Furniture.top(), "legs" to Furniture.legs(1.2f),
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
