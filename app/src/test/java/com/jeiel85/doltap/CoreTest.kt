package com.jeiel85.doltap

import com.jeiel85.doltap.core.Cairn
import com.jeiel85.doltap.core.Stacking
import kotlin.math.abs
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CoreTest {
    @Test fun `a cairn has more stones as the numbers go up, small ones on top, and is the same every time`() {
        assertEquals(4, Cairn(1).stones.size); assertEquals(5, Cairn(2).stones.size); assertEquals(12, Cairn(15).stones.size); assertEquals(12, Cairn(400).stones.size)
        for (n in 1..150) {
            val a = Cairn(n); val b = Cairn(n)
            assertEquals(a.stones.map { listOf(it.wide, it.tall, it.tone, it.seed) }, b.stones.map { listOf(it.wide, it.tall, it.tone, it.seed) })
            assertTrue("cairn $n never has fewer stones than the one before", n == 1 || a.stones.size >= Cairn(n - 1).stones.size)
            for (s in a.stones) { assertTrue("a stone of cairn $n is ${s.wide} wide", s.wide in 195..430); assertTrue("and ${s.tall} tall", s.tall in 55..120); assertTrue(s.tone in 0 until Cairn.TONES) }
            assertTrue("the foot of cairn $n is wider than its top", a.stones.first().wide > a.stones.last().wide + 100)
            // The ground rock is wider than any stone, and the board holds the pile with a stone waiting above it.
            assertTrue(a.stones.all { it.wide < Cairn.BASE }); assertTrue(a.tall >= Cairn.GROUND + a.stones.sumOf { it.tall } + Cairn.HOVER + a.stones.last().tall)
            assertTrue("a stone of cairn $n sways across in ${a.period} s", a.period in 2.6f..3.8f); assertTrue(a.gust in 0f..0.2f)
        }
        assertTrue(Cairn(1).period > Cairn(20).period); assertEquals(0f, Cairn(7).gust); assertTrue(Cairn(8).gust > 0f)
    }

    @Test fun `a waiting stone sways from end to end of its way and never leaves it`() {
        for (n in listOf(1, 2, 7, 8, 15, 30, 90)) {
            val cairn = Cairn(n)
            assertEquals("a first try starts at the left", Cairn.LEFT, cairn.sway(0, 0f)); assertEquals("and the next at the right", Cairn.RIGHT, cairn.sway(1, 0f))
            for (attempt in 0..1) {
                var low = Int.MAX_VALUE; var high = Int.MIN_VALUE; var before = cairn.sway(attempt, 0f); var over = 0; val ticks = (cairn.period / .005f).toInt()
                for (i in 1..ticks) {
                    val x = cairn.sway(attempt, i * .005f)
                    assertTrue("the stone of cairn $n is at $x", x in Cairn.LEFT..Cairn.RIGHT)
                    assertTrue("it moves $before to $x in a two hundredth of a second", abs(x - before) <= 12)
                    low = minOf(low, x); high = maxOf(high, x); before = x
                    // How much of its time it spends over the narrowest stone a pile can have, lying in the middle.
                    if (abs(x - Cairn.MID) <= 195 * Stacking.FACE / 200) over++
                }
                assertEquals(Cairn.LEFT, low); assertEquals(Cairn.RIGHT, high)
                assertEquals("after one sway it is back where it began", cairn.sway(attempt, 0f), cairn.sway(attempt, cairn.period))
                // Twice in a sway it passes over the pile: each time for a fifth of a second or more, even over the smallest stone.
                assertTrue("the stone of cairn $n is over the smallest stone for ${over * .005f / 2} s at a time", over * .005f / 2 >= .2f)
            }
        }
    }

    @Test fun `a stone stays when its middle comes down over the flat of what is under it, and slips off otherwise`() {
        val cairn = Cairn(3); val s = Stacking(cairn)
        assertEquals(Cairn.MID to Cairn.BASE, s.top); assertEquals(248..752, s.reach); assertEquals(Cairn.GROUND, s.foot(0))
        assertEquals("just off the ground rock's flat", false, s.drop(753)); assertEquals(0, s.count); assertEquals(1, s.slips); assertEquals(1, s.tries); assertEquals(Cairn.MID to Cairn.BASE, s.top)
        assertEquals("at the very edge of it", true, s.drop(752)); assertEquals(1, s.count); assertEquals(752, s.middle(0)); assertEquals(252, s.off(0)); assertFalse(s.neat(0))
        val wide = cairn.stones[0].wide; val half = wide * Stacking.FACE / 200
        assertEquals(752 to wide, s.top); assertEquals((752 - half)..minOf(Cairn.RIGHT, 752 + half), s.reach); assertEquals(Cairn.GROUND + cairn.stones[0].tall, s.foot(1))
        assertEquals(false, s.drop(752 - half - 1)); assertEquals(true, s.drop(752 - half)); assertEquals(-half, s.off(1)); assertEquals(2, s.count); assertEquals(2, s.slips)
        assertEquals(true, s.drop(752 - half + Stacking.NEAT)); assertTrue(s.neat(2)); assertEquals(Cairn.GROUND + cairn.stones.take(3).sumOf { it.tall }, s.foot(3))
        // Where no stone sways to, none is let go.
        assertNull(s.drop(Cairn.LEFT - 1)); assertNull(s.drop(Cairn.RIGHT + 1)); assertEquals(5, s.tries)
    }

    @Test fun `there is always somewhere for the next stone to stay, and the helping hand finds it`() {
        for (n in 1..60) {
            val cairn = Cairn(n); val s = Stacking(cairn); val random = Random(n); var guard = 0
            while (!s.done) {
                assertTrue("cairn $n is stuck", guard++ < 5000)
                assertFalse("no stone can stay on cairn $n with ${s.count} stones", s.reach.isEmpty()); assertTrue(s.reach.first >= Cairn.LEFT && s.reach.last <= Cairn.RIGHT)
                // The top of the pile always lies where a stone sways to.
                assertTrue(s.top.first in Cairn.LEFT..Cairn.RIGHT); assertEquals(s.top.first, s.hint()); assertTrue(s.hint()!! in s.reach)
                // Stones are let go anywhere, mostly as far out as they will stay; now and then a hand helps.
                if (random.nextInt(5) == 0) { val k = s.count; val x = s.help()!!; assertEquals(k + 1, s.count); assertEquals(x, s.middle(k)); assertEquals(0, s.off(k)); assertTrue(s.neat(k)) }
                else { val x = if (random.nextBoolean()) s.reach.last else random.nextInt(Cairn.LEFT, Cairn.RIGHT + 1); val k = s.count; val fits = x in s.reach; assertEquals(fits, s.drop(x)); assertEquals(k + if (fits) 1 else 0, s.count) }
            }
            assertEquals(cairn.stones.size, s.count); assertNull(s.hint()); assertNull(s.help()); assertEquals(s.tries, s.count + s.slips)
        }
    }

    @Test fun `how straight a pile stands is told from how far every stone lies off the one under it`() {
        val cairn = Cairn(5); val neat = Stacking(cairn); assertEquals(100, neat.straight)
        while (!neat.done) neat.help()
        assertEquals(100, neat.straight); assertEquals(0, neat.slips)
        // To the left and to the right in turn: always to the left the pile would come to the end of the stones' way, where the edge of a flat can no longer be reached.
        val edge = Stacking(cairn); while (!edge.done) edge.drop(if (edge.count % 2 == 0) edge.reach.first else edge.reach.last)
        assertTrue((0 until edge.count).all { k -> val under = if (k == 0) Cairn.BASE else cairn.stones[k - 1].wide; abs(edge.off(k)) == under * Stacking.FACE / 200 })
        assertTrue("a pile with every stone at the edge stands ${edge.straight} straight", edge.straight <= 2)
        val half = Stacking(cairn); while (!half.done) { val (mid, wide) = half.top; assertEquals(true, half.drop(mid + (if (half.count % 2 == 0) 1 else -1) * (wide * Stacking.FACE / 400))) }
        assertTrue("a pile with every stone halfway out stands ${half.straight} straight", half.straight in 48..52)
        // Slips do not make a pile less straight: only the stones that lie on it count.
        val slipped = Stacking(cairn); slipped.drop(Cairn.LEFT); slipped.drop(Cairn.RIGHT); while (!slipped.done) slipped.help()
        assertEquals(100, slipped.straight); assertEquals(2, slipped.slips)
    }

    @Test fun `what was let go is written down and read back, slips and all`() {
        val cairn = Cairn(9); val s = Stacking(cairn); val random = Random(4)
        repeat(9) { s.drop(random.nextInt(Cairn.LEFT, Cairn.RIGHT + 1)) }; s.help(); s.drop(s.reach.first)
        assertTrue(s.slips > 0 && s.count >= 2 && !s.done)
        val read = Stacking(cairn, s.log)
        assertEquals(s.log, read.log); assertEquals(s.count, read.count); assertEquals(s.slips, read.slips); assertEquals(s.tries, read.tries); assertEquals(s.top, read.top); assertEquals(s.straight, read.straight)
        assertEquals((0 until s.count).map { s.middle(it) }, (0 until read.count).map { read.middle(it) })
        assertEquals(11, s.log.split(",").size); assertEquals("", Stacking(cairn).log)
        // Read back, the pile goes on from where it was.
        read.help(); assertEquals(s.count + 1, read.count)
    }

    @Test fun `a finished pile takes no more stones, and a log that could not have happened is not used`() {
        val cairn = Cairn(1); val s = Stacking(cairn); while (!s.done) s.help()
        assertTrue(s.done); assertNull(s.drop(Cairn.MID)); assertEquals(4, s.tries); assertEquals("500,500,500,500", s.log)
        assertTrue(Stacking(cairn, s.log).done)
        for (bad in listOf("500,500,500,500,500", "500,x", "100,500", "500,900", "500,,500.5", "-500")) { val read = Stacking(cairn, bad); assertEquals("the log $bad is not used", 0, read.tries); assertEquals(0, read.count); assertEquals(0, read.slips) }
        // Empty places between commas are passed over, as a log cut short would have them.
        assertEquals(2, Stacking(cairn, "500,,480,").count)
        s.reset(); assertEquals(0, s.count); assertEquals("", s.log); assertFalse(s.done)
    }
}
