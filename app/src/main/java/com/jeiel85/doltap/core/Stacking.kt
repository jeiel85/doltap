package com.jeiel85.doltap.core

import kotlin.math.abs

/**
 * One cairn being piled up. A stone let go comes straight down. It stays if its middle comes down over the flat of what lies under it,
 * the middle [FACE] hundredths of that stone or of the ground rock; otherwise it slips off and is tried again. Nothing is ever lost by a slip.
 * [log] is an earlier [Stacking.log].
 */
class Stacking(val cairn: Cairn, log: String = "") {
    private val drops = ArrayList<Int>()
    private val rest = ArrayList<Int>()
    /** How many stones slipped off. */
    var slips = 0; private set

    init {
        // A log is used only when every stone in it could have been let go where it says.
        val old = log.split(",").filter { it.isNotEmpty() }
        if (!old.all { it.toIntOrNull()?.let { x -> drop(x) } != null }) reset()
    }

    fun reset() { drops.clear(); rest.clear(); slips = 0 }

    /** How many stones lie on the pile. */
    val count get() = rest.size
    val done get() = rest.size == cairn.stones.size
    /** How many stones were let go, those that slipped off too. */
    val tries get() = drops.size
    /** Where the middle of the [k]th stone of the pile lies. */
    fun middle(k: Int) = rest[k]
    /** How high the underside of the [k]th stone lies above the bottom of the board, on the pile or waiting to be. */
    fun foot(k: Int) = Cairn.GROUND + (0 until k).sumOf { cairn.stones[it].tall }
    /** The middle and the width of what the next stone has to land on: the stone on top, or the ground rock. */
    val top: Pair<Int, Int> get() = if (rest.isEmpty()) Cairn.MID to Cairn.BASE else rest.last() to cairn.stones[rest.size - 1].wide
    /** Where the middle of the next stone may come down and stay. Never empty: the top of the pile always lies where a stone can sway to. */
    val reach: IntRange get() { val (mid, wide) = top; val half = wide * FACE / 200; return maxOf(Cairn.LEFT, mid - half)..minOf(Cairn.RIGHT, mid + half) }
    /** How far the [k]th stone lies off the middle of what is under it: below zero to the left. */
    fun off(k: Int) = rest[k] - if (k == 0) Cairn.MID else rest[k - 1]
    /** Whether the [k]th stone lies right over the one under it. */
    fun neat(k: Int) = abs(off(k)) <= NEAT

    /** Lets the next stone go with its middle at [x]. True if it stays, false if it slips off; null if nothing was let go: the pile is done, or no stone sways as far as [x]. */
    fun drop(x: Int): Boolean? {
        if (done || x !in Cairn.LEFT..Cairn.RIGHT) return null
        drops += x
        return if (x in reach) { rest += x; true } else { slips++; false }
    }

    /** Where to let the next stone go so that it lies right over the one under it. Null when the pile is done. */
    fun hint(): Int? = if (done) null else top.first

    /** Lets the next stone go where [hint] says, and gives that place. */
    fun help(): Int? = hint()?.also { drop(it) }

    /** How straight the pile stands, in hundredths: 100 with every stone right over the one under it, 0 with every stone at the very edge. */
    val straight: Int get() {
        if (rest.isEmpty()) return 100
        val lean = rest.indices.sumOf { k -> val under = if (k == 0) Cairn.BASE else cairn.stones[k - 1].wide; minOf(1.0, abs(off(k)) / (under * FACE / 200.0)) }
        return (100 * (1 - lean / rest.size)).toInt().coerceIn(0, 100)
    }

    /** Every stone let go, in order, by where its middle came down. */
    val log get() = drops.joinToString(",")

    companion object {
        /** How much of a stone's width is flat enough to carry the next one, in hundredths. */
        const val FACE = 90
        /** A stone no farther than this off the middle of the one under it lies right over it. */
        const val NEAT = 12
    }
}
