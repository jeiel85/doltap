package com.jeiel85.doltap.ui

import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.VolumeOff
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.material.icons.outlined.Lightbulb
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.edit
import com.jeiel85.doltap.core.Stacking
import com.jeiel85.doltap.core.Cairn
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.roundToInt
import kotlin.math.sign
import kotlin.math.sin
import kotlin.random.Random

class MainActivity : ComponentActivity() {
    private lateinit var sound: Sound
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        sound = Sound(this)
        val sp = getSharedPreferences("play", Context.MODE_PRIVATE)
        setContent {
            var number by remember { mutableIntStateOf(sp.getInt("cairn", 1)) }
            var album by rememberSaveable { mutableStateOf(false) }
            var on by remember { mutableStateOf(sp.getBoolean("sound", true)) }
            val stacking = remember(number) { Stacking(Cairn(number), sp.getString("log", "").orEmpty()) }
            val hour = if (album) PLACES[0] else stacking.cairn.place
            sound.on = on
            LaunchedEffect(hour) { (if (hour.ground.luminance() < .4f) SystemBarStyle.dark(0) else SystemBarStyle.light(0, 0)).let { enableEdgeToEdge(it, it) } }
            MaterialTheme(lightColorScheme(primary = hour.ink, surface = hour.ground, onSurface = hour.ink)) {
                Box(Modifier.fillMaxSize().background(hour.ground)) {
                    if (album) Album(if (stacking.done) number else number - 1, hour) { album = false }
                    else key(number) {
                        Play(stacking, sound, on, { on = !on; sp.edit { putBoolean("sound", on) } }, { sp.edit { putString("log", it) } }, { album = true }) {
                            sp.edit { putInt("cairn", number + 1); putString("log", "") }; number++
                        }
                    }
                }
            }
        }
    }
    override fun onDestroy() { sound.release(); super.onDestroy() }
}

private val WORDS = listOf("돌 하나에 마음 하나.", "천천히 올려도 탑은 높아져요.", "조금 비뚤어도 서 있으면 탑이에요.", "바람이 지나가도 탑은 그대로예요.", "오늘의 바람이 탑 위에 앉았어요.")

/** How long the helping hand takes to bring a stone over the pile, a stone to come down, to settle, and to tumble off, in seconds. */
private const val LEAD = .45f
private const val FALL = .3f
private const val SETTLE = .22f
private const val TUMBLE = .8f

private class Mote(var at: Offset, val speed: Offset, var life: Float, val size: Float, val beat: Float, val hue: Int)

/** A stone on its way down: which one, from where it was let go to where it comes down, whether it stays there and lies right, and to which side it tumbles if it does not. */
private class Flight(val stone: Int, val from: Float, val to: Int, val stays: Boolean, val led: Boolean, val neat: Boolean, val side: Int) { var t = 0f }

private fun ease(t: Float) = t * t * (3 - 2 * t)

@Composable
private fun Play(stacking: Stacking, sound: Sound, soundOn: Boolean, setSound: () -> Unit, save: (String) -> Unit, album: () -> Unit, next: () -> Unit) {
    val cairn = stacking.cairn; val place = cairn.place; val total = cairn.stones.size
    val haptic = LocalHapticFeedback.current
    var version by remember { mutableIntStateOf(0) }
    var time by remember { mutableFloatStateOf(0f) }
    var finished by remember { mutableStateOf(stacking.done) }
    // How long the waiting stone has swayed, and the stone on its way down, if one is. What is drawn follows these, a little behind the rules.
    val waited = remember { floatArrayOf(0f) }
    var flight by remember { mutableStateOf<Flight?>(null) }
    val glow = remember { FloatArray(total) }
    val squash = remember { FloatArray(total) }
    val motes = remember { ArrayList<Mote>() }
    // How tall the panel of a finished cairn is, and how far the pile has moved up out of its way.
    var panel by remember { mutableIntStateOf(0) }
    var rise by remember { mutableFloatStateOf(if (stacking.done) 1f else 0f) }
    // How tall the bars at the top and at the bottom really are: large type makes them taller than reckoned.
    var head by remember { mutableIntStateOf(0) }
    var foot by remember { mutableIntStateOf(0) }
    // How straight the pile stands, as told: it changes when a stone has come to lie, not when it is let go.
    var straight by remember { mutableIntStateOf(stacking.straight) }

    BoxWithConstraints(Modifier.fillMaxSize().safeDrawingPadding()) {
        val px = LocalDensity.current.density
        val w = constraints.maxWidth.toFloat(); val h = constraints.maxHeight.toFloat()
        // The bars stand beside the pile only where the window is wide enough for a column of them; a window a little wider than tall keeps them above and below.
        val wide = w > h && w >= 500 * px; val bar = 60 * px; val gap = 16 * px
        val side = if (wide) maxOf(.42f, 300 * px / w).coerceAtMost(.62f) else 1f
        val top = maxOf(bar, head.toFloat())
        val area = if (wide) Rect(gap, gap, w * (1f - side), h - gap) else Rect(gap, top + 8 * px, w - gap, h - maxOf(bar, foot.toFloat()) - 8 * px)
        val frame = remember(w, h, head, foot) { Frame(cairn, area) }
        // Where the finished pile stands: above the panel, where the panel would lie over it and leaves room enough.
        val above = remember(w, h, panel, head, foot) { if (!wide && panel > 0 && h - panel - top - 16 * px >= area.height * .45f) Frame(cairn, Rect(gap, top + 8 * px, w - gap, h - panel - 12 * px)) else null }

        /** Where the middle of the waiting stone is now. */
        fun where() = cairn.sway(stacking.tries, waited[0])

        /** Lets the waiting stone go: where it is, or, [led] by the helping hand, right over the pile. Nothing is let go while a stone is still on its way. */
        fun letGo(led: Boolean) {
            if (finished || stacking.done || flight != null) return
            val from = where(); val stone = stacking.count; val under = stacking.top.first
            val to = if (led) stacking.hint() ?: return else from
            val stays = stacking.drop(to) ?: return
            flight = Flight(stone, from.toFloat(), to, stays, led, stays && stacking.neat(stone), if (to >= under) 1 else -1)
            version++; save(stacking.log)
        }

        LaunchedEffect(w, h) {
            var last = 0L
            while (true) withFrameNanos { t ->
                val dt = if (last == 0L) 0f else ((t - last) / 1e9f).coerceAtMost(.04f); last = t
                val f = flight
                if (f == null) { if (!stacking.done) waited[0] += dt }
                else {
                    val touch = (if (f.led) LEAD else 0f) + FALL; val before = f.t; f.t += dt
                    if (before < touch && f.t >= touch) {
                        // The stone touches the pile.
                        if (f.stays) {
                            squash[f.stone] = 1f
                            if (f.neat) { glow[f.stone] = 1f; sound.place(f.stone + 1) } else sound.tok(.2f)
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        } else sound.tok(.07f)
                    }
                    // The next stone begins to sway once this one has settled, or has tumbled out of sight.
                    if (f.t >= touch + (if (f.stays) SETTLE else TUMBLE)) { flight = null; waited[0] = 0f; straight = stacking.straight; version++ }
                }
                for (k in 0 until total) { if (squash[k] > 0f) squash[k] = maxOf(0f, squash[k] - dt / .22f); if (glow[k] > 0f) glow[k] = maxOf(0f, glow[k] - dt / 1.1f) }
                if (!finished && stacking.done && flight == null) { finished = true; sound.bowl(); haptic.performHapticFeedback(HapticFeedbackType.LongPress) }
                if (finished && rise < 1f) rise = (rise + dt / .6f).coerceAtMost(1f)
                motes.removeAll { m -> m.at += m.speed * dt; m.life -= dt * .14f; m.life <= 0 }
                if (finished && motes.size < 22 && Random.nextFloat() < dt * 4) motes += Mote(Offset(Random.nextFloat() * w, -8 * px + Random.nextFloat() * h * .3f), Offset((Random.nextFloat() - .5f) * 26 * px, (16 + Random.nextFloat() * 22) * px), 1f, (2.5f + Random.nextFloat() * 2.5f) * px, Random.nextFloat() * 6f, Random.nextInt(3))
                // A stone is always swaying, a cloud always drifting: every frame is drawn.
                time += dt
            }
        }

        Canvas(Modifier.fillMaxSize().pointerInput(px) {
            awaitEachGesture {
                // A touch anywhere lets the stone go, the moment the finger comes down.
                val down = awaitFirstDown()
                if (!finished && !stacking.done) { down.consume(); letGo(false) }
            }
        }) {
            time; version
            val seen = if (above != null && rise > 0f) frame.towards(above, ease(rise)) else frame
            scene(seen, place, time)
            val f = flight; val touch = if (f == null) 0f else (if (f.led) LEAD else 0f) + FALL
            for (k in 0 until stacking.count) {
                // A stone that will stay is drawn on its way down until it touches.
                if (f != null && f.stays && f.stone == k && f.t < touch) continue
                stone(seen, cairn.stones[k], stacking.middle(k).toFloat(), stacking.foot(k).toFloat(), place.ink, glow = glow[k], squash = squash[k])
            }
            if (f != null) {
                val it = cairn.stones[f.stone]; val rest = stacking.foot(f.stone).toFloat(); val lead = if (f.led) LEAD else 0f
                if (f.t < touch) {
                    val across = if (f.led) ease((f.t / LEAD).coerceIn(0f, 1f)) else 1f; val down = ((f.t - lead) / FALL).coerceIn(0f, 1f)
                    stone(seen, it, f.from + (f.to - f.from) * across, rest + Cairn.HOVER * (1 - down * down), place.ink)
                } else if (!f.stays) {
                    // Off the flat of the stone under it: it tips over to the side it came down on and falls away.
                    val u = ((f.t - touch) / TUMBLE).coerceIn(0f, 1f)
                    stone(seen, it, f.to + f.side * (20f + 340f * u * u), rest - 640f * u * u, place.ink, turn = f.side * 150f * u, alpha = 1f - ((u - .55f) / .45f).coerceIn(0f, 1f))
                }
            } else if (!stacking.done) {
                val k = stacking.count; val it = cairn.stones[k]; val x = where().toFloat(); val rest = stacking.foot(k).toFloat(); val (under, flat) = stacking.top
                shade(seen, x, it.wide, under, flat, rest, place.ink)
                stone(seen, it, x, rest + Cairn.HOVER + 5f * sin(time * 2.2f), place.ink)
            }
            if (finished) bird(seen, stacking.middle(total - 1).toFloat(), stacking.foot(total).toFloat(), place, rise, time)
            for (m in motes) { val a = (m.life * 3).coerceAtMost(1f); drawCircle(listOf(GOLD, Color(0xFFF7A8C4), Color.White)[m.hue].copy(alpha = .85f * a), m.size * (.8f + .2f * sin(time * 3f + m.beat)), m.at + Offset(sin(time * 1.2f + m.beat) * 6 * px, 0f)) }
        }
        // The pile as a screen reader meets it: the cairn as a whole, where a double tap lets the stone go, the rock on the ground and every stone on it.
        // What is told runs behind the rules as what is drawn does: a stone still on its way down is not yet counted as lying on the pile, nor as slipped off.
        val flying = if (version >= 0) flight else null
        val lying = stacking.count - if (flying?.stays == true) 1 else 0
        val slips = stacking.slips - if (flying?.stays == false) 1 else 0
        val saying = if (finished) "${cairn.number}번째 돌탑, 돌 ${total}개를 다 쌓았어요" else "${cairn.number}번째 돌탑, 돌 ${total}개 가운데 ${lying}개 쌓음" + if (slips > 0) ", 미끄러진 돌 ${slips}번" else ""
        val open = !finished
        (if (finished && above != null) above else frame).all.let { m ->
            Box(Modifier.align(androidx.compose.ui.AbsoluteAlignment.TopLeft).absoluteOffset { IntOffset(m.left.roundToInt(), m.top.roundToInt()) }.size((m.width / px).dp, (m.height / px).dp).semantics {
                contentDescription = saying
                if (open) onClick("돌 내려놓기") { letGo(false); true }
            })
        }
        if (version >= 0 && !finished) {
            val s = frame.scale
            Box(Modifier.align(androidx.compose.ui.AbsoluteAlignment.TopLeft).absoluteOffset { IntOffset(frame.x(Cairn.MID - Cairn.BASE / 2f).roundToInt(), frame.y(Cairn.GROUND.toFloat()).roundToInt()) }.size((Cairn.BASE * s / px).dp, (ROCK * s / px).dp).semantics { contentDescription = "받침돌" })
            for (k in 0 until lying) {
                val it = cairn.stones[k]; val off = stacking.off(k)
                val words = "${k + 1}번째 돌, " + if (stacking.neat(k)) "반듯이 놓임" else if (off < 0) "왼쪽으로 ${-off}" else "오른쪽으로 $off"
                Box(Modifier.align(androidx.compose.ui.AbsoluteAlignment.TopLeft).absoluteOffset { IntOffset(frame.x(stacking.middle(k) - it.wide / 2f).roundToInt(), frame.y((stacking.foot(k) + it.tall).toFloat()).roundToInt()) }.size((it.wide * s / px).dp, (it.tall * s / px).dp).semantics { contentDescription = words })
            }
        }
        Row(Modifier.align(Alignment.TopEnd).fillMaxWidth(side).heightIn(min = 60.dp).onSizeChanged { head = it.height }.padding(start = 20.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("${cairn.number}번째 돌탑", fontSize = 20.sp, lineHeight = 26.sp, fontWeight = FontWeight.Bold, color = place.ink, maxLines = 1, softWrap = false)
                Text("${lying}/${total}개 · ${place.name}", color = place.ink, fontSize = 14.sp, lineHeight = 19.sp, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            }
            Tool(if (soundOn) Icons.AutoMirrored.Outlined.VolumeUp else Icons.AutoMirrored.Outlined.VolumeOff, if (soundOn) "소리 끄기" else "소리 켜기", place.ink, setSound)
            Tool(Icons.Outlined.GridView, "쌓은 돌탑 보기", place.ink, album)
        }
        if (!finished) Row(Modifier.align(if (wide) Alignment.BottomEnd else Alignment.BottomCenter).fillMaxWidth(side).heightIn(min = 60.dp).onSizeChanged { if (!wide) foot = it.height }.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            // The words of the first cairns stay for the whole cairn: a bar that changed its height would move the pile under the falling stone.
            Text(if (cairn.number == 1) "돌이 탑 위에 왔을 때 화면을 눌러 내려놓아요" else if (cairn.number == 2) "가운데에 가깝게 놓을수록 탑이 반듯해요" else "반듯함 ${straight}%" + (if (slips > 0) " · 미끄러진 돌 ${slips}번" else ""),
                Modifier.weight(1f).padding(start = 4.dp), color = place.ink, fontSize = 14.sp, lineHeight = 19.sp, maxLines = 3, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            Tool(Icons.Outlined.Lightbulb, "가운데에 놓아 주기", place.ink) { letGo(true) }
        }
        // The panel stays under the top bar, so the sound and album buttons can still be pressed; a window too low for both gives the panel all of its height.
        AnimatedVisibility(finished, Modifier.align(if (wide) Alignment.CenterEnd else Alignment.BottomCenter).padding(top = if (h / px >= 320) (top / px).dp else 0.dp).fillMaxWidth(side), enter = slideInVertically { it / 2 } + fadeIn()) {
            Column(Modifier.onSizeChanged { panel = it.height }.verticalScroll(rememberScrollState()).background(place.ground.copy(alpha = .94f)).padding(24.dp)) {
                Text("돌 ${total}개를\n다 쌓았어요", color = place.ink, fontSize = 30.sp, lineHeight = 40.sp, fontWeight = FontWeight.Bold)
                Text("반듯함 ${straight}%. " + WORDS[cairn.number % WORDS.size], Modifier.padding(top = 8.dp, bottom = 20.dp), color = place.ink, fontSize = 16.sp)
                Button(next, Modifier.widthIn(max = 360.dp).fillMaxWidth().height(56.dp), shape = RoundedCornerShape(28.dp), colors = ButtonDefaults.buttonColors(place.ink, place.ground)) { Text("다음 돌탑으로", fontSize = 17.sp, fontWeight = FontWeight.Bold) }
            }
        }
    }
}
@Composable
private fun Tool(icon: ImageVector, name: String, ink: Color, onClick: () -> Unit) = IconButton(onClick) { Icon(icon, name, tint = ink) }

@Composable
private fun Album(done: Int, hour: Place, back: () -> Unit) {
    BackHandler(onBack = back)
    LazyVerticalGrid(GridCells.Adaptive(150.dp), Modifier.fillMaxSize(), contentPadding = WindowInsets.safeDrawing.add(WindowInsets(16.dp, 0.dp, 16.dp, 24.dp)).asPaddingValues(), verticalArrangement = Arrangement.spacedBy(10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Column(Modifier.padding(bottom = 8.dp)) {
                IconButton(back) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "뒤로", tint = hour.ink) }
                Text(if (done == 0) "아직 다 쌓은 돌탑이\n없어요" else "다 쌓은 돌탑\n${done}개", fontSize = 28.sp, lineHeight = 37.sp, fontWeight = FontWeight.Bold, color = hour.ink)
            }
        }
        items(done) { k ->
            val i = done - k
            // Drawn once and off the main thread, so that scrolling only moves pictures.
            val card by produceState<Pair<Cairn, ImageBitmap>?>(null, i) { value = withContext(Dispatchers.Default) { Cairn(i).let { it to portrait(it) } } }
            val light = card?.first?.place ?: hour
            Column(Modifier.clip(RoundedCornerShape(20.dp)).background(if (card == null) hour.ink.copy(alpha = .08f) else lerpGround(light))) {
                Canvas(Modifier.fillMaxWidth().aspectRatio(1f).semantics { contentDescription = "${i}번째 돌탑" }) {
                    card?.let { drawImage(it.second, dstSize = IntSize(size.width.toInt(), size.height.toInt()), filterQuality = FilterQuality.Medium) }
                }
                Text("${i}번째 · ${light.name}", Modifier.padding(start = 14.dp, bottom = 12.dp), color = if (card == null) hour.ink else light.ink, fontSize = 14.sp)
            }
        }
    }
}

/** A card is a little apart from the page it lies on, also when both have the same light. */
private fun lerpGround(hour: Place) = androidx.compose.ui.graphics.lerp(hour.ground, hour.ink, .07f)
