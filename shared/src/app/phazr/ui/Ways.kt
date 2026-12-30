package app.phazr.ui

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import app.phazr.*
import app.phazr.audio.*
import app.phazr.data.*
import kotlinx.coroutines.*
import kotlin.math.*

// ---- the lock screen, alive

/** Where the row of covers stands: the present song's place in the queue, and parts of one while a hand moves it. */
@Composable internal fun rememberRoll(q: QueueState): Animatable<Float, AnimationVector1D> { val pos = remember { Animatable(q.index.toFloat()) }; val still = LocalStill.current; val was = remember { arrayOf<Any?>(q.index, q.current?.id) }
    LaunchedEffect(q.index, q.current?.id) { val to = q.index.toFloat(); val same = was[0] == q.index && was[1] != q.current?.id; val back = (was[0] as Int) > q.index; was[0] = q.index; was[1] = q.current?.id
        if (still) pos.snapTo(to) else { if (same || abs(pos.value - to) > 1.01f) pos.snapTo(if (back && !same) to + 1 else to - 1); pos.animateTo(to, spring(0.94f, 230f)) } }; return pos }

/** The hand on the covers: they follow it, and go on to the next song or back to the last one when it has carried them far enough. */
internal fun Modifier.carries(pos: Animatable<Float, AnimationVector1D>, app: Phazr, sc: CoroutineScope): Modifier = pointerInput(pos) { var v = 0f; var t0 = 0L; var from = 0f
    detectHorizontalDragGestures({ v = 0f; t0 = System.nanoTime(); from = pos.value }, { val q = app.player.queue.value; val at = q.index; val d = pos.value - at; val fast = abs(v) / ((System.nanoTime() - t0) / 1e9f).coerceAtLeast(0.03f) > size.width * 1.1f && abs(d) > 0.05f
        if (d > 0.24f || fast && d > 0) { app.platform.tick(); app.player.next() } else if ((d < -0.24f || fast && d < 0) && at > 0) { app.platform.tick(); app.player.jump(at - 1) }
        sc.launch { delay(60); if (app.player.queue.value.index == at) pos.animateTo(at.toFloat(), spring(0.85f, 320f)) } }, { sc.launch { pos.animateTo(app.player.queue.value.index.toFloat(), Springs.settle) } }) { c, x -> c.consume(); v += x; val q = app.player.queue.value; val far = from - v / size.width - q.index; val there = q.index + far.sign.toInt() in q.tracks.indices; val go = q.index + (if (there) far else far * 0.22f).coerceIn(-1f, 1f); sc.launch { pos.snapTo(go) } } }

/** Three waters in the colours of the cover. The lowest follows the bass, the others the voices and the bright sounds; when the music rests, they lie down. */
@Composable internal fun LiveWave(tones: Tones?, modifier: Modifier = Modifier) { val app = LocalApp.current; val s by app.player.state.collectAsState(); val still = LocalStill.current; val f = tones ?: Violet
    val a by animateColorAsState(calm(f.glow, 0.42f), tween(MELT), label = "w1"); val b by animateColorAsState(calm(f.second, 0.36f), tween(MELT), label = "w2"); val c by animateColorAsState(calm(f.accent, 0.50f), tween(MELT), label = "w3")
    val amp = remember { floatArrayOf(0f, 0f, 0f) }; val bars = remember { FloatArray(64) }; val go = remember { floatArrayOf(0f) }; val tick = remember { mutableIntStateOf(0) }; val paths = remember { List(3) { Path() } }; val awake = LocalAwake.current; val on = s.playing && !s.waiting
    if (still) { amp[0] = 0.62f; amp[1] = 0.5f; amp[2] = 0.42f; go[0] = 1.3f } else if (awake) { if (on) DisposableEffect(Unit) { Meter.watchers.incrementAndGet(); onDispose { Meter.watchers.decrementAndGet() } }
        // At rest nothing is painted any more, and the phone can sleep.
        LaunchedEffect(on) { var last = withFrameNanos { it }; while (on || amp.max() > 0.015f) withFrameNanos { now -> val dt = ((now - last) / 1e9f).coerceIn(0f, 0.05f); last = now; if (on) Meter.bars(bars)
            for (i in 0..2) { val (x, y) = when (i) { 0 -> 0 to 9; 1 -> 9 to 28; else -> 28 to 56 }; var v = 0f; if (on) { for (k in x until y) v += bars[k]; v = (v / (y - x) * (1.15f + i * 0.25f)).coerceIn(0f, 1f) }; amp[i] += (v - amp[i]) * (1 - exp(-dt * if (v > amp[i]) 16f else 4.2f)) }
            go[0] += dt * (0.55f + amp[0] * 1.5f); tick.intValue++ } } }
    Canvas(modifier.fillMaxSize()) { tick.intValue; val w = size.width; val h = size.height; val step = 7.dp.toPx(); val u = 1.dp.toPx(); val t = go[0]
        fun water(i: Int, base: Float, high: Float, long: Float, speed: Float, k: Color, v: Float) { val p = paths[i]; p.reset(); p.moveTo(0f, h); var x = 0f; while (true) { p.lineTo(x, base - high * (0.55f * sin(x / long + t * speed) + 0.30f * sin(x / (long * 0.53f) - t * speed * 1.4f) + 0.15f * sin(x / (long * 0.27f) + t * speed * 2.1f))); if (x >= w) break; x = min(x + step, w) }; p.lineTo(w, h); p.close(); drawPath(p, k.copy(v)) }
        // Lying down they are a low swell at the very foot; the music lifts them.
val l = amp[0].pow(0.8f); val m = amp[1].pow(0.8f); val r = amp[2].pow(0.8f)
        water(0, h * (0.86f - 0.98f * l).coerceAtLeast(0.20f), (8 + 62 * l) * u, 66 * u, 0.8f, b, 0.38f); water(1, h * (0.91f - 0.92f * m).coerceAtLeast(0.32f), (7 + 52 * m) * u, 50 * u, -1.05f, c, 0.28f); water(2, h * (0.95f - 0.72f * r).coerceAtLeast(0.50f), (6 + 40 * r) * u, 40 * u, 1.4f, a, 0.42f) } }

/** The line that is being sung, for songs that have their words in time. */
@Composable internal fun LockLine(t: Track, modifier: Modifier = Modifier) { val app = LocalApp.current; val l = (rememberLyrics(t) as? Load.Done)?.v?.takeIf { it.synced } ?: return; val d = app.library.data.collectAsState().value.settings; val pos = rememberPosition(200); val foreign = remember(l) { Latin.reads(l) }
    val now by remember(l, pos, d.lyricsOffset, d.letters) { derivedStateOf { l.lines.lastOrNull { it.start <= pos.value + d.lyricsOffset + 150 }?.text.orEmpty().let { if (!foreign || d.letters == Letters.Own) it else Latin.of(it) } } }
    AnimatedContent(now, modifier.fillMaxWidth(), transitionSpec = { (fadeIn(tween(320)) + slideInVertically(tween(320)) { it / 3 }) togetherWith (fadeOut(tween(200)) + slideOutVertically(tween(200)) { -it / 4 }) }, label = "sung") { x -> N(x, Type.head.copy(fontSize = 22.sp, lineHeight = 28.sp, shadow = Shadow(Color.Black.copy(0.55f), Offset(0f, 2f), 18f)), Modifier.fillMaxWidth().padding(horizontal = 14.dp), Color.White, 2, align = TextAlign.Center) } }

// ---- moments

/** Keeps this place of the song. Held down, it shows all of them. */
@Composable fun MomentB(t: Track, size: Dp = 44.dp) { val app = LocalApp.current; val menu = LocalMenu.current; val d by app.library.data.collectAsState(); val has = remember(d.moments, t.id) { d.moments.any { it.track.id == t.id } }; val z = remember { Animatable(1f) }; val sc = rememberCoroutineScope()
    RoundB(if (has) Icons.Rounded.StarFull else Icons.Rounded.Star, "Save this moment", size, size * 0.52f, if (has) Gold[1] else paint.text, modifier = Modifier.graphicsLayer { scaleX = z.value; scaleY = z.value }, hold = { menu(Menu.Moments(t)) }) { app.platform.tick(); keep(app, t); sc.launch { z.animateTo(1.35f, tween(110)); z.animateTo(1f, spring(0.4f, 400f)) } } }
/** One presses a little after it has begun: the moment starts a few seconds earlier. */
internal fun keep(app: Phazr, t: Track) { val at = (app.player.positionMs - 4000).coerceAtLeast(0); app.library.moment(Moment(t, at, System.currentTimeMillis())); app.say("Moment saved at ${time(at)}. Hold the star to see them") }

@Composable internal fun MomentsSheet(t: Track, modifier: Modifier, close: () -> Unit) { val app = LocalApp.current; val d by app.library.data.collectAsState(); val p = paint; val round by app.player.circle.collectAsState(); val l = remember(d.moments, t.id) { d.moments.filter { it.track.id == t.id }.sortedBy { it.at } }; val here = app.player.queue.collectAsState().value.current?.id == t.id
    Column(modifier.padding(horizontal = 14.dp).padding(bottom = 18.dp)) { T("Moments", Type.head, Modifier.padding(horizontal = 10.dp, vertical = 8.dp))
        if (l.isEmpty()) T("Tap the star while a song plays to keep the part you love. It is marked on the progress bar, and you can jump to it or loop it.", Type.body, Modifier.padding(horizontal = 10.dp, vertical = 6.dp), p.soft, 5)
        l.forEach { m -> val on = round?.at == m.at && round?.track?.id == t.id; Row(Modifier.fillMaxWidth().tap(RoundedCornerShape(16.dp), sink = 0.985f, label = "Play from ${time(m.at)}") { if (here) { app.player.circle(null); app.player.seek(m.at); app.player.resume() } else app.player.playMoments(listOf(m)); close() }.padding(horizontal = 10.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) { Ic(Icons.Rounded.StarFull, 20.dp, Gold[1]); Spacer(Modifier.width(14.dp)); T(time(m.at), Type.item, Modifier.weight(1f))
            if (here) RoundB(Icons.Rounded.Repeat, if (on) "Stop looping" else "Loop this moment", 42.dp, 21.dp, if (on) p.accent else p.soft, fill = if (on) p.accent.copy(0.16f) else Color.Transparent) { app.player.circle(if (on) null else m); if (!on) app.player.resume() }; RoundB(Icons.Rounded.DeleteOutline, "Remove", 42.dp, 20.dp, p.soft) { if (on) app.player.circle(null); app.library.forget(m) } } }
        Spacer(Modifier.height(10.dp)); if (here && !t.live) Pill("Save this moment", Icons.Rounded.Star, filled = true, big = true, modifier = Modifier.fillMaxWidth()) { keep(app, t) } } }

@Composable internal fun MomentsView() { val app = LocalApp.current; val d by app.library.data.collectAsState(); val p = paint; val l = d.moments; val q by app.player.queue.collectAsState()
    Rows(contentPadding = pads()) { item { PageTop("Moments", sub = "The parts you love, in one place") }
        if (l.isEmpty()) item { Sorry("Tap the star on the player to keep the part of a song you love", Icons.Rounded.Star, null) } else item { Box(Modifier.padding(horizontal = side(), vertical = 10.dp)) { Pill("Play all", Icons.Rounded.PlayArrow, true, true) { app.player.playMoments(l) } } }
        items(l.size) { i -> val m = l[i]; Row(Modifier.fillMaxWidth().padding(horizontal = side() - 8.dp).tap(RoundedCornerShape(16.dp), sink = 0.985f, label = "${m.track.title} from ${time(m.at)}") { app.player.playMoments(l, i) }.padding(horizontal = 8.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) { Art(m.track, Modifier.size(54.dp), RoundedCornerShape(9.dp), 200); Spacer(Modifier.width(13.dp)); Column(Modifier.weight(1f)) { N(m.track.title, Type.item, color = if (q.from == "Moments" && q.index == i) p.accent else p.text); T(time(m.at) + " • " + m.track.artist, Type.small, color = p.soft) }; RoundB(Icons.Rounded.DeleteOutline, "Remove ${m.track.title}", 42.dp, 20.dp, p.faint) { app.library.forget(m) } } } } }

/** Small stars on the way of the song, and the stretch that goes round. */
@Composable internal fun Modifier.starred(id: String, dur: Long): Modifier { val app = LocalApp.current; val d by app.library.data.collectAsState(); val l = remember(d.moments, id) { d.moments.filter { it.track.id == id } }; val c by app.player.circle.collectAsState(); if (l.isEmpty() && c == null || dur <= 0) return this; val ring = paint.ground
    return drawWithContent { c?.let { m -> val a = size.width * m.at / dur; val z = size.width * min(m.at + m.length, dur) / dur; val h = min(size.height, 26.dp.toPx()); drawRoundRect(Gold[1].copy(0.26f), Offset(a, (size.height - h) / 2), Size(z - a, h), CornerRadius(8.dp.toPx())) }; drawContent()
        l.forEach { m -> val o = Offset((size.width * m.at / dur).coerceIn(4.dp.toPx(), size.width - 4.dp.toPx()), size.height / 2 - 11.dp.toPx()); drawCircle(ring.copy(0.7f), 4.6.dp.toPx(), o); drawCircle(Gold[1], 3.4.dp.toPx(), o) } } }
/** A touch close to a star means the star. */
internal fun toStar(app: Phazr, id: String, dur: Long, ms: Long, near: Long): Long = app.library.data.value.moments.filter { it.track.id == id && abs(it.at - ms) < near }.minByOrNull { abs(it.at - ms) }?.at ?: ms

// ---- a taste of what comes

/** Held down, the song is heard for as long as the finger stays; a short touch does what it always did. */
internal fun Modifier.tastes(app: Phazr, t: Track, tap: () -> Unit): Modifier = pointerInput(t.id) { awaitEachGesture { val d = awaitFirstDown(); d.consume(); val slop = viewConfiguration.touchSlop
    val left = withTimeoutOrNull(320) { while (true) { val e = awaitPointerEvent(); val c = e.changes.firstOrNull { it.id == d.id } ?: return@withTimeoutOrNull false; if (!c.pressed) { c.consume(); return@withTimeoutOrNull true }; if (c.isConsumed || (c.position - d.position).getDistance() > slop) return@withTimeoutOrNull false }; @Suppress("UNREACHABLE_CODE") false }
    if (left == true) tap() else if (left == null) { app.peek.start(t); try { while (true) { val e = awaitPointerEvent(); val c = e.changes.firstOrNull { it.id == d.id } ?: break; c.consume(); if (!c.pressed) break } } finally { app.peek.stop() } } } }

// ---- steering

@Composable internal fun SteerSheet(modifier: Modifier, close: () -> Unit) { val app = LocalApp.current; val p = paint; val q by app.player.queue.collectAsState(); val g = app.guide; var c by remember { mutableStateOf(g.course) }; val on = q.from == Steer.NAME; LaunchedEffect(Unit) { g.learn() }
    @Composable fun way(a: String, b: String, v: Float, name: String, set: (Float) -> Unit) = Column(Modifier.padding(vertical = 8.dp)) { Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), Arrangement.SpaceBetween) { T(a, Type.item, color = if (v < 0.45f) p.accent else p.soft); T(b, Type.item, color = if (v > 0.55f) p.accent else p.soft) }
        Slide(v, 0f..1f, name, step = 0.1f, middle = 0.5f, thick = 10.dp, onDone = { g.go(c) }) { set(it) } }
    Column(modifier.padding(horizontal = 22.dp).padding(bottom = 22.dp)) { T("Steer the music", Type.head, Modifier.padding(vertical = 6.dp)); T("Your song keeps playing. What comes next changes.", Type.small, color = p.soft, lines = 2); Spacer(Modifier.height(12.dp))
        way("Familiar", "New", c.fresh, "Familiar to new") { c = c.copy(fresh = it) }; way("Calm", "Energetic", c.power, "Calm to energetic") { c = c.copy(power = it) }
        val next = q.upNext.take(3); Spacer(Modifier.height(8.dp)); Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(p.text.copy(0.06f)).padding(horizontal = 14.dp, vertical = 12.dp)) { T(if (g.busy) "Finding songs" else if (on) c.words else "Move a slider to begin", Type.small.copy(fontWeight = FontWeight.SemiBold), color = p.accent, lines = 2)
            if (on) next.forEach { t -> Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) { Art(t, Modifier.size(40.dp), RoundedCornerShape(8.dp), 160); Spacer(Modifier.width(11.dp)); Column(Modifier.weight(1f)) { N(t.title, Type.item.copy(fontSize = 15.sp)); N(t.artist, Type.small, color = p.soft) } } } }
        if (on) { Spacer(Modifier.height(14.dp)); Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { if (app.player.steered) Pill("Go back", Icons.AutoMirrored.Rounded.Undo, big = true, modifier = Modifier.weight(1f)) { g.stop(); c = Course() }; Pill("Other songs", Icons.Rounded.Refresh, filled = true, big = true, modifier = Modifier.weight(1f)) { g.go(c) } } } } }
