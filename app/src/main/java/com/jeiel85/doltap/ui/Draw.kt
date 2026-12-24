package com.jeiel85.doltap.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import com.jeiel85.doltap.core.Cairn
import com.jeiel85.doltap.core.Stone
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sign
import kotlin.math.sin
import kotlin.random.Random

/** Where a cairn stands: the colour of the air round it, its ink, the hills far off and the earth under it. */
class Place(val name: String, ground: Long, ink: Long, hill: Long, earth: Long) { val ground = Color(ground); val ink = Color(ink); val hill = Color(hill); val earth = Color(earth) }
val PLACES = listOf(Place("물가", 0xFFE3F1F2, 0xFF2C4A4D, 0xFFC4DFDA, 0xFF9CC2A6), Place("솔숲", 0xFFEAF2E0, 0xFF2F4532, 0xFFC9DFBB, 0xFF8DB486), Place("노을", 0xFFFBE8D8, 0xFF5A3A2C, 0xFFF4CDB3, 0xFFD3A283), Place("눈밭", 0xFFEDF1F6, 0xFF33405A, 0xFFD7DFEB, 0xFFC3CEDD))
val Cairn.place get() = PLACES[(number - 1) % PLACES.size]
val STONES = listOf(Color(0xFFB9B4AA), Color(0xFFA5A8A6), Color(0xFFC8BEAD), Color(0xFF9AA19F), Color(0xFFD1CABC))
val GOLD = Color(0xFFE2A93B)
/** How high the rock on the ground is. */
const val ROCK = 90
/** How far beyond the board a swaying stone reaches at the ends of its way: the widest stone, half of it out. The screen keeps that much room on either side. */
private const val ROOM = 100f

/**
 * Where the board of a cairn lies on the screen: [scale] pixels to a unit, with heights counted upwards from the bottom of the board.
 * The board is as high as [tall] says: the whole of it with room for a waiting stone, or less for a picture of the finished pile.
 */
class Frame private constructor(val cairn: Cairn, val scale: Float, private val left: Float, private val floor: Float, private val tall: Int) {
    /** The board in [area], a little below its middle, so that the ground is near the hand. A split screen can leave no room at all; the board is then small, never of no size. */
    constructor(cairn: Cairn, area: Rect, tall: Int = cairn.tall) : this(cairn, minOf(area.width / (Cairn.W + 2 * ROOM), area.height / tall).coerceAtLeast(.02f), area, tall)
    private constructor(cairn: Cairn, scale: Float, area: Rect, tall: Int) : this(cairn, scale, area.center.x - Cairn.W * scale / 2, area.bottom - (area.height - tall * scale) * .3f, tall)
    /** This frame on its way to [other], [t] of the way there. */
    fun towards(other: Frame, t: Float) = Frame(cairn, scale + (other.scale - scale) * t, left + (other.left - left) * t, floor + (other.floor - floor) * t, tall)

    fun x(units: Float) = left + units * scale
    /** The y of a place [up] units above the bottom of the board. */
    fun y(up: Float) = floor - up * scale
    /** The board with the room a swaying stone needs beside it. */
    val all get() = Rect(x(-ROOM), y(tall.toFloat()), x(Cairn.W + ROOM), y(0f))
}

/** The outline of a stone [w] wide and [h] tall round its middle: a rounded slab, a little uneven, the same for the same [seed] every time. */
private fun pebble(seed: Int, w: Float, h: Float): Path {
    val random = Random(seed); val n = 14
    val at = List(n) { i ->
        val a = 2 * PI * i / n; val c = cos(a).toFloat(); val s = sin(a).toFloat()
        // Powers below one push the outline out towards a box: flat on top and underneath, round at the ends.
        Offset(w / 2 * (1f + (random.nextFloat() - .5f) * .08f) * sign(c) * abs(c).pow(.62f), h / 2 * (1f + (random.nextFloat() - .5f) * .07f) * sign(s) * abs(s).pow(.5f))
    }
    return Path().apply {
        val first = (at[n - 1] + at[0]) / 2f; moveTo(first.x, first.y)
        for (i in 0 until n) { val next = (at[i] + at[(i + 1) % n]) / 2f; quadraticTo(at[i].x, at[i].y, next.x, next.y) }
        close()
    }
}

/**
 * A stone with its middle at [mid] and its underside [foot] units above the bottom of the board. [turn] tips it over, in degrees;
 * [squash] of 1 fading to 0 presses it down as it lands, and [glow] of 1 fading to 0 lights one laid right over the stone under it.
 */
fun DrawScope.stone(frame: Frame, stone: Stone, mid: Float, foot: Float, ink: Color, turn: Float = 0f, glow: Float = 0f, squash: Float = 0f, alpha: Float = 1f) {
    val w = stone.wide * frame.scale; val h = stone.tall * frame.scale; val c = Offset(frame.x(mid), frame.y(foot + stone.tall / 2f))
    val colour = STONES[stone.tone % STONES.size]; val path = pebble(stone.seed, w, h)
    rotate(turn, c) { scale(1f + .05f * squash, 1f - .08f * squash, Offset(c.x, c.y + h / 2)) { translate(c.x, c.y) {
        drawPath(path, Brush.verticalGradient(listOf(lerp(colour, Color.White, .3f), colour, lerp(colour, Color.Black, .17f)), -h / 2, h / 2), alpha = alpha)
        val random = Random(stone.seed xor 0x5bd1)
        repeat(8) { drawCircle(Color.Black.copy(alpha = .07f * alpha), w * (.007f + random.nextFloat() * .011f), Offset((random.nextFloat() - .5f) * w * .72f, (random.nextFloat() - .5f) * h * .5f)) }
        drawOval(Color.White.copy(alpha = .2f * alpha), Offset(-w * .34f, -h * .38f), Size(w * .3f, h * .14f))
        drawPath(path, ink.copy(alpha = .24f * alpha), style = Stroke(maxOf(1f, 2.4f * frame.scale)))
        if (glow > 0f) drawPath(path, GOLD.copy(alpha = .75f * glow * alpha), style = Stroke(maxOf(2f, 7f * frame.scale)))
    } } }
}

/** What stands round a cairn: hills far off, a mound of earth with the flat rock in it, the sun and two slow clouds. */
fun DrawScope.scene(frame: Frame, place: Place, time: Float) {
    val s = frame.scale; val tall = (frame.y(0f) - frame.all.top) / s
    drawCircle(Color.White.copy(alpha = .55f), 62 * s, Offset(frame.x(800f), frame.y(tall - 120f)))
    for ((k, cloud) in listOf(Triple(0f, tall - 90f, 1f), Triple(640f, tall - 250f, .7f)).withIndex()) {
        val x = ((cloud.first + time * (7f + 3f * k)) % 1400f) - 200f; val y = cloud.second; val size = cloud.third
        for ((dx, dy, r) in listOf(Triple(0f, 0f, 46f), Triple(52f, 12f, 58f), Triple(112f, 0f, 42f), Triple(56f, -16f, 44f))) drawCircle(Color.White.copy(alpha = .5f), r * size * s, Offset(frame.x(x + dx * size), frame.y(y + dy * size)))
    }
    // Two hills, each the upper half of a round, their feet hidden behind the mound.
    drawArc(place.hill.copy(alpha = .75f), 180f, 180f, true, Offset(frame.x(30f), frame.y(250f)), Size(520 * s, 420 * s))
    drawArc(place.hill.copy(alpha = .5f), 180f, 180f, true, Offset(frame.x(400f), frame.y(190f)), Size(580 * s, 300 * s))
    drawOval(place.earth, Offset(frame.x(20f), frame.y(108f)), Size(960 * s, 136 * s))
    drawOval(Color.White.copy(alpha = .16f), Offset(frame.x(90f), frame.y(104f)), Size(820 * s, 70 * s))
    // Tufts of grass on the mound.
    for ((x, up) in listOf(78f to 62f, 150f to 86f, 846f to 88f, 912f to 66f, 206f to 34f, 792f to 30f)) for (lean in -1..1)
        drawLine(lerp(place.earth, place.ink, .35f), Offset(frame.x(x), frame.y(up)), Offset(frame.x(x + lean * 11f), frame.y(up + 30f - abs(lean) * 6f)), 3.2f * s, StrokeCap.Round)
    stone(frame, Stone(Cairn.BASE, ROCK, 3, frame.cairn.number * 31 + 7), Cairn.MID.toFloat(), (Cairn.GROUND - ROCK).toFloat(), place.ink)
}

/** The shadow a waiting stone [wide] units wide throws from [mid] on what lies under it, which has its middle at [under] and is [flat] wide and whose top is [up] units high. Only the part over it is seen. */
fun DrawScope.shade(frame: Frame, mid: Float, wide: Int, under: Int, flat: Int, up: Float, ink: Color) {
    val from = maxOf(mid - wide / 2f, under - flat * .46f); val to = minOf(mid + wide / 2f, under + flat * .46f)
    if (to - from > 8f) drawOval(ink.copy(alpha = .13f), Offset(frame.x(from), frame.y(up + 5f)), Size((to - from) * frame.scale, 13f * frame.scale))
}

/** A small bird that has come to sit on a finished cairn, on the stone whose top is [up] units high: [shown] of the way there. */
fun DrawScope.bird(frame: Frame, mid: Float, up: Float, place: Place, shown: Float, time: Float) {
    if (shown <= 0f) return
    val s = frame.scale; val bob = sin(time * 2.4f) * 1.5f; val body = lerp(place.ink, place.earth, .25f).copy(alpha = shown); val drop = (1f - shown) * 70f
    val c = Offset(frame.x(mid), frame.y(up + 24f + bob + drop))
    drawLine(body, c + Offset(-6 * s, 14 * s), c + Offset(-6 * s, 24 * s), 2.4f * s, StrokeCap.Round); drawLine(body, c + Offset(5 * s, 14 * s), c + Offset(5 * s, 24 * s), 2.4f * s, StrokeCap.Round)
    drawLine(body, c + Offset(-20 * s, 2 * s), c + Offset(-40 * s, -8 * s), 7f * s, StrokeCap.Round)
    drawOval(body, c - Offset(25 * s, 17 * s), Size(50 * s, 34 * s))
    drawCircle(body, 13 * s, c + Offset(19 * s, -18 * s))
    drawPath(Path().apply { moveTo(c.x + 30 * s, c.y - 21 * s); lineTo(c.x + 43 * s, c.y - 17 * s); lineTo(c.x + 30 * s, c.y - 13 * s); close() }, GOLD.copy(alpha = shown))
    drawCircle(Color.White.copy(alpha = shown), 3.2f * s, c + Offset(22 * s, -21 * s)); drawCircle(Color.Black.copy(alpha = shown), 1.7f * s, c + Offset(23 * s, -21 * s))
    drawOval(lerp(place.ink, Color.White, .3f).copy(alpha = .5f * shown), c - Offset(16 * s, 8 * s), Size(26 * s, 17 * s))
}

/** A finished cairn for the album: every stone on it, none quite over the one under it, and the bird on top. */
fun portrait(cairn: Cairn, side: Int = 420) = ImageBitmap(side, side).also {
    CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(it), Size(side.toFloat(), side.toFloat())) {
        val place = cairn.place; val pile = cairn.stones.sumOf { s -> s.tall }
        val frame = Frame(cairn, Rect(side * .06f, side * .05f, side * .94f, side * .98f), Cairn.GROUND + pile + 190)
        drawRect(place.ground); scene(frame, place, 40f)
        val random = Random(cairn.number * 97L); var mid = Cairn.MID.toFloat(); var foot = Cairn.GROUND.toFloat(); var under = Cairn.BASE
        for (s in cairn.stones) { mid += (random.nextFloat() - .5f) * under * .22f; stone(frame, s, mid, foot, place.ink); foot += s.tall; under = s.wide }
        bird(frame, mid, foot, place, 1f, 0f)
    }
}
