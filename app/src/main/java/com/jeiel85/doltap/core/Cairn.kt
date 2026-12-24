package com.jeiel85.doltap.core

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.random.Random

/** One stone of a cairn: how wide and how tall it is, and what it looks like. */
class Stone(val wide: Int, val tall: Int, val tone: Int, val seed: Int)

/**
 * Cairn [number]: the stones to pile up, the widest first. The number seeds everything, so a cairn is the same for everyone.
 * The ground is [W] wide and a flat rock [BASE] wide lies in its middle. The stone to be put on next waits above the pile,
 * swaying from side to side; [sway] says where it is at a moment. Later cairns have more stones, and their stones sway a little faster.
 */
class Cairn(val number: Int) {
    val stones: List<Stone>
    /** How long a waiting stone takes to sway across and back, in seconds: unhurried at first, never fast. */
    val period = maxOf(2.6f, 3.8f - (number - 1) * .05f)
    /** From the eighth cairn a wind makes the stone linger and hurry on its way: how much of its sway is that. */
    val gust = if (number < 8) 0f else minOf(.2f, .08f + (number - 8) * .01f)

    init {
        val random = Random(number * 7919L + 167)
        val count = if (number <= 1) 4 else minOf(4 + (number + 1) / 2, 12)
        stones = List(count) { k ->
            // Wide and heavy at the foot, small at the top, none quite like another.
            val up = k / (count - 1f)
            Stone(((400 - 185 * up) * (.93f + random.nextFloat() * .14f)).roundToInt(), (104 - 34 * up).roundToInt() + random.nextInt(-10, 11), random.nextInt(TONES), random.nextInt())
        }
    }

    /** How high the board is: the ground, the whole pile, and room above it for the last stone to wait in. */
    val tall = GROUND + stones.sumOf { it.tall } + HOVER + stones.maxOf { it.tall } + 50

    /**
     * Where the middle of a waiting stone is, [seconds] after it began to wait. It starts at one end of its way,
     * the left for an even [attempt] and the right for an odd one, so that a stone tried again comes from the other side.
     */
    fun sway(attempt: Int, seconds: Float): Int {
        val turn = 2 * PI * seconds / period
        val at = (1 - gust) * cos(turn) + gust * cos(3 * turn)
        return (MID + (if (attempt % 2 == 0) -1 else 1) * REACH * at).roundToInt()
    }

    companion object {
        const val W = 1000
        const val MID = 500
        /** How far to either side of the middle a waiting stone sways. */
        const val REACH = 380
        const val LEFT = MID - REACH
        const val RIGHT = MID + REACH
        /** How wide the rock on the ground is, and how high its top lies above the bottom of the board. */
        const val BASE = 560
        const val GROUND = 130
        /** How far above the pile a stone waits. */
        const val HOVER = 210
        const val TONES = 5
    }
}
