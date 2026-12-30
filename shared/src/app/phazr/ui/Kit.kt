package app.phazr.ui

import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.interaction.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.*
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.focus.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.layout.*
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import app.phazr.*
import app.phazr.data.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import coil3.compose.AsyncImage
import coil3.compose.LocalPlatformContext
import coil3.request.ImageRequest
import dev.chrisbanes.haze.*
import kotlin.math.*

/** 3D touch: the surface tilts away under the finger or the mouse like a pane of glass, and the light runs after it. It lies flat again as soon as the list moves. */
/* A mouse that only rests on something turns nothing: while a page runs past below it, one thing after another would tip over. */
fun Modifier.deep(shape: Shape, scale: () -> Float = { 1f }): Modifier = composed { val at = remember { mutableStateOf(Offset(0.5f, 0.5f)) }; val scope = rememberCoroutineScope(); val k = remember { Way(0f, scope) }; val dark = paint.dark
    pointerInput(Unit) { awaitPointerEventScope { while (true) { val e = awaitPointerEvent(PointerEventPass.Final); val c = e.changes.firstOrNull() ?: continue; k.to(if (c.pressed) { if (e.type == PointerEventType.Move && c.isConsumed) 0f else if (e.type == PointerEventType.Press || k.goal > 0f) 1f else 0f } else 0f, spring(0.58f, 380f))
        if (k.goal > 0f && size.width > 0 && size.height > 0) at.value = Offset((c.position.x / size.width).coerceIn(0f, 1f), (c.position.y / size.height).coerceIn(0f, 1f)) } } }
        .graphicsLayer { scaleX = scale(); scaleY = scaleX; val v = k.value; if (abs(v) > 0.002f) { val far = 9.dp.toPx(); val most = { side: Float -> Math.toDegrees(atan(far / (side / 2).coerceAtLeast(1f)).toDouble()).toFloat().coerceAtMost(12f) }; rotationY = (at.value.x - 0.5f) * 2 * most(size.width) * v; rotationX = (0.5f - at.value.y) * 2 * most(size.height) * v; cameraDistance = 11f } }
        .drawWithContent { drawContent(); val v = k.value.coerceIn(0f, 1f); if (v > 0.01f) { val o = shape.createOutline(size, layoutDirection, this); val c = Offset(at.value.x * size.width, at.value.y * size.height); drawOutline(o, Brush.radialGradient(listOf(Color.White.copy((if (dark) 0.20f else 0.42f) * v), Color.Transparent), c, size.maxDimension.coerceAtMost(260.dp.toPx()) * 0.75f)); drawOutline(o, Brush.linearGradient(listOf(Color.White.copy(0.55f * v), Color.Transparent, Color.White.copy(0.16f * v)), c, Offset(size.width - c.x, size.height - c.y)), style = Stroke(1.2.dp.toPx())) } } }

/** A number on its way to another. It takes a coroutine only while it moves. */
private class Way(at: Float, val scope: CoroutineScope) { private val a = Animatable(at); var goal = at; private set; val value get() = a.value
    fun to(x: Float, how: AnimationSpec<Float>) { if (x == goal) return; goal = x; scope.launch { a.animateTo(x, how) } } }
/** What a hand does with a thing. It is noted where it happens: nobody has to listen all the time, and a row has five of these. */
private class Hand : MutableInteractionSource { override val interactions = MutableSharedFlow<Interaction>(extraBufferCapacity = 16, onBufferOverflow = kotlinx.coroutines.channels.BufferOverflow.DROP_OLDEST)
    val down = mutableIntStateOf(0); val focused = mutableIntStateOf(0); var over = false; var hover: () -> Unit = {}
    override suspend fun emit(interaction: Interaction) { tryEmit(interaction) }
    override fun tryEmit(interaction: Interaction): Boolean { when (interaction) { is PressInteraction.Press -> down.intValue++; is PressInteraction.Release, is PressInteraction.Cancel -> down.intValue = (down.intValue - 1).coerceAtLeast(0); is FocusInteraction.Focus -> focused.intValue++; is FocusInteraction.Unfocus -> focused.intValue = (focused.intValue - 1).coerceAtLeast(0); is HoverInteraction.Enter -> { over = true; hover() }; is HoverInteraction.Exit -> { over = false; hover() } }; return interactions.tryEmit(interaction) } }

/** Something that can be pressed: by finger, mouse, keyboard or a TV's remote. It gives way, and shows where the remote is; [out] stands the ring off a light button, where it would not be seen. */
fun Modifier.tap(shape: Shape = RoundedCornerShape(14.dp), sink: Float = 0.96f, grow: Float = 1f, ring: Boolean = true, out: Boolean = false, hold: (() -> Unit)? = null, label: String? = null, role: Role? = Role.Button, enabled: Boolean = true, onClick: () -> Unit): Modifier = composed {
    val i = remember { Hand() }; val down = i.down.intValue > 0; val focused = i.focused.intValue > 0; val scope = rememberCoroutineScope()
    val keys = LocalKeys.current.value || LocalForm.current == Form.Tv
    val lit = focused && keys; val p = paint
    val deep = LocalDeep.current; val tv = LocalForm.current == Form.Tv; val tick = if (deep && !tv) LocalApp.current.platform else null
    // Held down, it sinks further until its options open.
    var further by remember { mutableStateOf(false) }; if (hold != null && deep && down) LaunchedEffect(Unit) { try { delay(130); further = true; awaitCancellation() } finally { further = false } }
    val size1 = if (down) sink - (if (further) 0.035f else 0f) else if (lit) grow else 1f; val z = remember { Way(size1, scope) }; if (z.goal != size1) SideEffect { z.to(size1, spring(dampingRatio = 0.7f, stiffness = 700f)) }
    // The mouse is watched beside the composition: rows that run past below it are not built anew.
    val glow = remember { Way(if (lit) 1f else 0f, scope) }; SideEffect { i.hover = { glow.to(if (lit) 1f else if (i.over) 0.35f else 0f, tween(if (tv && deep) 320 else 140)) }; i.hover() }
    val spot = LocalSpot.current; val me = if (spot != null) remember { FocusRequester() } else null; val kept = LocalKept.current; val id = if (kept != null) currentCompositeKeyHashCode.hashCode() else 0; if (kept != null && spot != null) DisposableEffect(Unit) { if (spot.value == null && kept.intValue == id) spot.value = me; onDispose { } }
    this.then(if (spot != null) Modifier.focusRequester(me!!).onFocusChanged { if (it.isFocused) { spot.value = me; kept?.intValue = id } } else Modifier).then(if (deep && !tv) Modifier.deep(shape) { z.value } else Modifier.graphicsLayer { val lift = if (tv && deep) 1f + glow.value * (10.dp.toPx() / size.width.coerceAtLeast(1f)).coerceAtMost(0.06f) else 1f; scaleX = z.value * lift; scaleY = z.value * lift })
        .drawWithContent { drawContent(); val g = glow.value; if (g > 0f) { val o = shape.createOutline(size, layoutDirection, this)
            if (!lit || !ring) drawOutline(o, p.text.copy(alpha = 0.10f * g)); if (lit && ring) { if (out) { val e = 4.5.dp.toPx(); translate(-e, -e) { drawOutline(shape.createOutline(Size(size.width + 2 * e, size.height + 2 * e), layoutDirection, this), p.text.copy(alpha = g), style = Stroke(2.5.dp.toPx())) } } else { if (tv) drawOutline(o, p.ground.copy(alpha = 0.6f * g), style = Stroke(7.dp.toPx())); drawOutline(o, p.text.copy(alpha = g), style = Stroke((if (tv) 3.5f else 2.5f).dp.toPx())) } }
            // On a television the light runs once across what the remote has reached.
            if (tv && deep && lit && g < 1f) { val x = size.width * (g * 1.6f - 0.3f); val w = size.height.coerceAtLeast(size.width * 0.3f); drawOutline(o, Brush.linearGradient(listOf(Color.Transparent, Color.White.copy(0.30f), Color.Transparent), Offset(x - w / 2, 0f), Offset(x + w / 2, size.height))) } } }
        // The Menu key of a remote is the short way to what a long OK opens.
        .then(if (tv && hold != null) Modifier.onKeyEvent { e -> if (e.key == Key.Menu && e.type == KeyEventType.KeyDown) { hold(); true } else false } else Modifier)
        .combinedClickable(i, null, enabled, label, role, onLongClick = hold, onClick = if (tick != null) ({ tick.tick(); onClick() }) else onClick)
        .let { m -> if (hold != null) m.pointerInput(hold) { awaitPointerEventScope { while (true) { val e = awaitPointerEvent(); if (e.type == PointerEventType.Press && e.buttons.isSecondaryPressed) { e.changes.forEach { it.consume() }; hold() } } } } else m }
}

/** On a television: a place where the page notes what the remote was on last. */
val LocalSpot = staticCompositionLocalOf<MutableState<FocusRequester?>?> { null }
/** The same, kept with the page while others lie over it: Back returns to the very tile one opened. */
val LocalKept = staticCompositionLocalOf<MutableIntState?> { null }
/** Whether the window can be seen at all. */
val LocalAwake = compositionLocalOf { true }
val LocalHaze = staticCompositionLocalOf<HazeState?> { null }
/** Haze on skiko does not shrink the blur along with the picture: what is asked for there comes out wider by one over the scale. */
private val skiko = System.getProperty("java.vm.name") != "Dalvik"
/** Frosted glass in two weights: bars, and [strong] for sheets. What lies behind melts, its colours grow a little richer, and its brightness is held where words stay readable. [lift] is the height it floats at. On a TV, and when glass is off, it is a plain pane. */
// A cached edge reflection can also be used inside the backdrop source without sampling itself.
fun Modifier.reflectiveRim(shape: Shape, dark: Boolean): Modifier = drawWithCache { val outline = shape.createOutline(size, layoutDirection, this); val edge = if (dark) Color.White.copy(.12f) else Color.Black.copy(.08f); val stroke = Stroke(1.dp.toPx() * 2)
    onDrawWithContent { drawContent(); drawOutline(outline, edge, style = stroke) } }

fun Modifier.glass(shape: Shape, strong: Boolean = false, lift: Dp = 0.dp): Modifier = composed {
    val p = paint; if (p.solid) return@composed clip(shape).background(p.panel); val h = LocalHaze.current; val on = h != null && !LocalApp.current.light && LocalApp.current.platform.blurs && LocalForm.current != Form.Tv && LocalApp.current.library.data.collectAsState().value.settings.glass
    val tint = if (p.pure) Color(0xFF16171B) else if (p.dark) lerp(lerp(p.ground, Color.White, 0.07f), p.glow, 0.03f) else lerp(Color.White, p.glow, 0.02f)
    val a = if (p.pure) (if (strong) 0.62f else 0.46f) else if (p.dark) (if (strong) 0.70f else 0.49f) else if (strong) 0.68f else 0.48f
    // Richer first, then a ceiling (dark) or a floor (light) for the brightness, then the tint. Greys stay grey, and it is one pass on the chip.
    val tints = remember(tint, a, p.dark) { listOf(if (p.dark) HazeTint(Color(0xFF333333), BlendMode.ColorDodge) else HazeTint(Color(0xFFCCCCCC), BlendMode.ColorBurn), if (p.dark) HazeTint(Color(0xFF757575), BlendMode.Darken) else HazeTint(Color(0xFFB3B3B3), BlendMode.Lighten), HazeTint(tint.copy(alpha = a))) }
    // The shadow lies below the pane and the pane is opaque to it. On true black nobody would see one. A light pane gets a hair of shade outside its rim.
    val base = (if (lift > 0.dp && !p.pure) Modifier.shadow(lift, shape, clip = false) else Modifier).then(if (p.dark) Modifier else Modifier.drawWithCache { val o = shape.createOutline(size, layoutDirection, this); val w = Stroke(1.dp.toPx()); onDrawBehind { drawOutline(o, Color.Black.copy(0.10f), style = w) } }).clip(shape)
    val m = if (on) base.hazeEffect(h) { blurRadius = (if (strong) 60.dp else 48.dp) * (if (skiko) 0.4f else 1f); noiseFactor = 0.025f; inputScale = if (skiko) HazeInputScale.Fixed(0.4f) else HazeInputScale.Auto; backgroundColor = p.ground; this.tints = tints } else base.background(lerp(tint, p.glow, if (p.pure) 0f else 0.05f))
    m.reflectiveRim(shape, p.dark)
}

/** A text of the app, in its language. */
@Composable fun T(text: String, style: TextStyle = Type.body, modifier: Modifier = Modifier, color: Color = paint.text, lines: Int = 1, weight: FontWeight? = null, align: androidx.compose.ui.text.style.TextAlign? = null) = N(tr(text), style, modifier, color, lines, weight, align)
/** A name: a song, an artist, words that are sung. It is never translated. */
@Composable fun N(text: String, style: TextStyle = Type.body, modifier: Modifier = Modifier, color: Color = paint.text, lines: Int = 1, weight: FontWeight? = null, align: androidx.compose.ui.text.style.TextAlign? = null) =
    Text(text, modifier, color = color, fontFamily = style.fontFamily ?: LocalAppFont.current, style = LocalTextStyle.current.merge(style), maxLines = lines, overflow = TextOverflow.Ellipsis, fontWeight = weight ?: style.fontWeight, textAlign = align)
@Composable fun Ic(i: ImageVector, size: Dp = 24.dp, color: Color = paint.text, modifier: Modifier = Modifier, label: String? = null) = Icon(i, label, modifier.size(size), tint = color)

@Composable
fun RoundB(i: ImageVector, label: String, size: Dp = 44.dp, icon: Dp = size * 0.52f, color: Color = paint.text, fill: Color = Color.Transparent, modifier: Modifier = Modifier, hold: (() -> Unit)? = null, onClick: () -> Unit) =
    Box(modifier.size(size).tap(CircleShape, sink = 0.86f, hold = hold, onClick = onClick).semantics { contentDescription = tr(label) }.clip(CircleShape).background(fill), contentAlignment = Alignment.Center) { Ic(i, icon, color) }

/** A key of the remote and where it leads. */
@Composable fun Hint(key: String, leads: String, modifier: Modifier = Modifier) { val p = paint; Row(modifier.clip(RoundedCornerShape(8.dp)).background(p.text.copy(0.13f)).padding(start = 4.dp, end = 8.dp, top = 3.dp, bottom = 3.dp).clearAndSetSemantics { }, verticalAlignment = Alignment.CenterVertically) { Box(Modifier.clip(RoundedCornerShape(5.dp)).background(p.text.copy(0.85f)).padding(horizontal = 5.dp, vertical = 1.dp)) { T(key, Type.tag.copy(fontSize = 13.sp, lineHeight = 16.sp, letterSpacing = 0.sp), color = p.ground) }; Spacer(Modifier.width(6.dp)); T(leads, Type.small.copy(fontSize = 14.5.sp, lineHeight = 18.sp), color = p.text) } }

@Composable
fun Pill(text: String, icon: ImageVector? = null, filled: Boolean = false, big: Boolean = false, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val p = paint; val sh = CircleShape
    Row(modifier.height(if (big) 48.dp else 38.dp).tap(sh, out = filled, onClick = onClick).clip(sh).then(if (p.solid) Modifier.background(if (filled) p.accent else p.tonal) else if (filled) Modifier.background(p.text) else Modifier.background(p.high.part(0.9f)).border(1.dp, p.line, sh)).padding(horizontal = if (big) 22.dp else 15.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
        val c = if (p.solid) (if (filled) p.onAccent else p.onTonal) else if (filled) p.ground else p.text
        if (icon != null) { Ic(icon, if (big) 22.dp else 18.dp, c); if (text.isNotEmpty()) Spacer(Modifier.width(8.dp)) }
        if (text.isNotEmpty()) T(text, Type.item.copy(fontSize = if (big) 15.sp else 13.5.sp), color = c, modifier = Modifier.weight(1f, false))
    }
}
/** A choice among several, side by side; the chosen one is lit. */
@Composable
fun Chips(items: List<String>, chosen: Int, modifier: Modifier = Modifier, pad: Dp = side(), onHold: ((Int) -> Unit)? = null, onPick: (Int) -> Unit) { val st = androidx.compose.foundation.lazy.rememberLazyListState()
    // The chosen one is always seen whole.
    LaunchedEffect(chosen) { if (chosen < 0) return@LaunchedEffect; val l = st.layoutInfo; val v = l.visibleItemsInfo.firstOrNull { it.index == chosen }; val over = v?.let { it.offset + it.size - (l.viewportEndOffset - l.afterContentPadding) }; if (v == null) st.scrollToItem(chosen) else if (v.offset < 0) st.animateScrollBy(v.offset.toFloat()) else if (over!! > 0) st.animateScrollBy(over.toFloat()) }
    LazyRow(modifier.then(if (LocalForm.current == Form.Tv) Modifier.focusRestorer() else Modifier.focusGroup()).grab(st, true), st, contentPadding = PaddingValues(horizontal = pad), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
    items(items.size) { i -> val on = i == chosen; val p = paint; val c by animateColorAsState(if (on) p.text else p.high.part(0.8f), label = "chip")
        Box(Modifier.height(36.dp).tap(CircleShape, role = Role.Tab, hold = onHold?.let { { it(i) } }) { onPick(i) }.semantics { selected = on }.clip(CircleShape).background(c).border(1.dp, if (on) Color.Transparent else p.line, CircleShape).padding(horizontal = 15.dp), contentAlignment = Alignment.Center) { T(items[i], Type.item.copy(fontSize = 13.5.sp), color = if (on) p.ground else p.text) } }
} }
@Composable fun side(): Dp = if (LocalForm.current == Form.Tv) 51.dp else if (LocalWide.current) 32.dp else 20.dp

@Composable
fun Art(url: String?, modifier: Modifier = Modifier, shape: Shape = RoundedCornerShape(12.dp), px: Int = 544, icon: ImageVector = Icons.Rounded.MusicNote, at: Alignment = Alignment.Center, soft: Boolean = false, /** What a cover is drawn from when there is none. */ seed: String? = null) {
    val p = paint; val app = LocalApp.current; val ctx = LocalPlatformContext.current
    // A dark cover on a dark page keeps its edge.
    Box(modifier.clip(shape).background(Brush.linearGradient(listOf(lerp(p.high, p.glow, 0.22f), p.high))).then(if (p.dark && shape != RectangleShape) Modifier.border(1.dp, Color.White.copy(if (p.pure) 0.20f else 0.12f), shape) else Modifier), contentAlignment = Alignment.Center) {
        // The sign for "no picture" only comes when a picture really stays away, so that nothing blinks on the way to a page.
        var there by remember(url) { mutableStateOf(false) }; var late by remember(url) { mutableStateOf(url == null) }; if (!late) LaunchedEffect(url) { kotlinx.coroutines.delay(700); late = true }
        if (late && !there && seed != null) Canvas(Modifier.fillMaxSize()) { drawn(seed) }
        else if (late && !there) BoxWithConstraints(contentAlignment = Alignment.Center) { Ic(icon, (maxWidth * 0.34f).coerceAtMost(64.dp), p.text.copy(alpha = 0.32f)) }
        // It is fetched as large as it is shown, and once more when the place grows. Without a line it is asked for again, less and less often.
        if (url != null) { val link = remember(app, url, px) { resolveArt(app, url, px) }; var n by remember(url) { mutableIntStateOf(0) }; var lost by remember(url) { mutableIntStateOf(0) }; var bars by remember(url) { mutableStateOf(false) }; val step = remember(url) { intArrayOf(0) }
            if (lost > 0) LaunchedEffect(lost) { kotlinx.coroutines.delay(minOf(3000L shl minOf(lost, 5), 60_000L)); n++ }
            key(link, n) { val ask = remember(link, soft, px, ctx) { ImageRequest.Builder(ctx).data(link).placeholderMemoryCacheKey(Covers.held(link)).apply { if (soft) size(px) }.build() }
                AsyncImage(ask, null, Modifier.fillMaxSize().onSizeChanged { if (!soft) { val s = Covers.step(maxOf(it.width, it.height)); if (step[0] == 0) step[0] = s else if (s > step[0]) { step[0] = s; n++ } } }.then(if (bars) Modifier.graphicsLayer { scaleX = 1.34f; scaleY = 1.34f } else Modifier), alignment = at, contentScale = ContentScale.Crop, onSuccess = { there = true; lost = 0; bars = Covers.barred(link) }, onError = { there = false; lost++ }) } }
    }
}

/** The cover of a song, or the one that is drawn for it. */
@Composable fun Art(t: Track, modifier: Modifier = Modifier, shape: Shape = RoundedCornerShape(12.dp), px: Int = 544, icon: ImageVector = Icons.Rounded.MusicNote) = Art(t.art, modifier, shape, px, icon, seed = t.seed)

/** Three bars that dance on the song that plays. */
@Composable fun Dancing(size: Dp = 18.dp, color: Color = Color.White) { val still = LocalStill.current; val st by LocalApp.current.player.state.collectAsState()
    val t = if (still || !st.playing || !LocalAwake.current) remember { mutableFloatStateOf(0.6f) } else rememberInfiniteTransition(label = "dance").animateFloat(0f, 2 * PI.toFloat(), infiniteRepeatable(tween(1400, easing = LinearEasing)), label = "dance")
    Canvas(Modifier.size(size)) { val w = this.size.width / 5; for (i in 0..2) { val h = this.size.height * (0.3f + 0.65f * abs(sin(t.value * (1.6f + i * 0.45f) + i * 1.7f))); drawRoundRect(color, Offset(i * 2 * w, this.size.height - h), Size(w, h), CornerRadius(w / 2)) } } }

@Composable fun Tag(text: String, color: Color = paint.accent) = Box(Modifier.clip(RoundedCornerShape(5.dp)).background(color.copy(0.16f)).padding(horizontal = 5.dp, vertical = 1.5.dp)) { T(text, Type.tag, color = color) }
@Composable fun Marks(t: Track) { if (t.explicit) { Box(Modifier.size(15.dp).clip(RoundedCornerShape(3.5.dp)).background(paint.faint.copy(0.55f)), contentAlignment = Alignment.Center) { T("E", Type.tag.copy(fontSize = 9.sp, letterSpacing = 0.sp), color = paint.ground) }; Spacer(Modifier.width(6.dp)) }
    if (t.lossless) { Tag(if (t.highResolution) "HI-RES" else "LOSSLESS"); Spacer(Modifier.width(6.dp)) } }

@Composable
fun SongRow(t: Track, modifier: Modifier = Modifier, number: Int? = null, art: Boolean = true, sub: String? = null, pad: Dp = side(), /** The list of the user's own that it stands in. */ list: String? = null, /** It would sound without a network. */ ready: Boolean = false, /** Its own end of the row makes way while songs are chosen. */ picks: Boolean = false, /** Its cover, held down, lets the song be heard. */ tastes: Boolean = false, trailing: (@Composable () -> Unit)? = null, onClick: () -> Unit) {
    val app = LocalApp.current; val p = paint; val menu = LocalMenu.current
    // A row listens only to what concerns it, so that a list stays light while songs change.
    val now by remember(t.id) { app.player.queue.map { it.current?.id == t.id }.distinctUntilChanged() }.collectAsState(app.player.queue.value.current?.id == t.id); val here by remember(t.id) { app.library.data.map { t.id in it.downloads }.distinctUntilChanged() }.collectAsState(t.id in app.library.data.value.downloads)
    // On an open page a fine line parts the songs; inside a pane the pane draws its own.
    val phone = LocalForm.current == Form.Phone; val pic = if (phone) 54.dp else 50.dp
    val hands = LocalHands.current; val acts = hands != Hands.Touch && (trailing == null || picks) && !t.live && LocalForm.current != Form.Tv; val picking = acts && app.pick.on; val chosen = picking && app.pick.has(t.id)
    val line = p.line; val from = (if (art) pic + 13.dp else 13.dp) + if (number != null) 34.dp else 0.dp
    Row(modifier.fillMaxWidth().then(if (acts && !picking && hands == Hands.Swipe) Modifier.aside(t) else Modifier).padding(horizontal = (pad - 8.dp).coerceAtLeast(0.dp)).then(if (pad > 8.dp) Modifier.drawBehind { drawRect(line, Offset((from + 8.dp).toPx(), size.height - 0.5f), Size(size.width - (from + 16.dp).toPx(), 1.dp.toPx())) } else Modifier).tap(RoundedCornerShape(16.dp), sink = 0.985f, hold = { if (acts) { app.platform.tick(); app.pick.touch(t) } else menu(Menu.ForSong(t, list = list)) }, onClick = { if (acts && app.pick.on) app.pick.touch(t) else onClick() }).then(if (picking) Modifier.semantics { selected = chosen } else Modifier).clip(RoundedCornerShape(16.dp)).background(if (chosen) p.accent.copy(0.20f) else if (now) p.accent.copy(0.12f) else Color.Transparent).padding(start = 8.dp, top = 7.dp, bottom = 7.dp), verticalAlignment = Alignment.CenterVertically) {
        if (number != null) Box(Modifier.width(34.dp), contentAlignment = Alignment.Center) { if (now && !art) NowSign(16.dp, p.accent) else T("$number", Type.item, color = p.faint) }
        if (art) Box(if (tastes) Modifier.tastes(app, t, onClick) else Modifier) { Art(t, Modifier.size(pic), RoundedCornerShape(9.dp), 200, if (t.live) Icons.Rounded.Radio else Icons.Rounded.MusicNote); if (tastes && app.peek.id == t.id) Box(Modifier.matchParentSize().clip(RoundedCornerShape(9.dp)).background(Color.Black.copy(0.5f)).border(2.dp, Gold[1], RoundedCornerShape(9.dp)), contentAlignment = Alignment.Center) { NowSign() }; if (picking) Box(Modifier.matchParentSize().clip(RoundedCornerShape(9.dp)).background(Color.Black.copy(if (chosen) 0.55f else 0.35f)), contentAlignment = Alignment.Center) { Box(Modifier.size(26.dp).clip(CircleShape).background(if (chosen) p.accent else Color.Transparent).border(1.5.dp, if (chosen) p.accent else Color.White.copy(0.85f), CircleShape), contentAlignment = Alignment.Center) { if (chosen) Ic(Icons.Rounded.Check, 17.dp, p.onAccent) } } else if (now) Box(Modifier.matchParentSize().clip(RoundedCornerShape(9.dp)).background(Color.Black.copy(0.5f)), contentAlignment = Alignment.Center) { NowSign() } }
        Spacer(Modifier.width(if (art || number == null) 13.dp else 6.dp))
        Column(Modifier.weight(1f)) { N(t.title, if (phone) Type.item.copy(fontSize = 16.sp, lineHeight = 21.sp) else Type.item, color = if (now) p.accent else p.text)
            val small = if (phone) Type.small.copy(fontSize = 13.5.sp, lineHeight = 18.sp) else Type.small
            Row(verticalAlignment = Alignment.CenterVertically) { Marks(t); val on by remember(t.id) { derivedStateOf { app.downloads.jobs.firstOrNull { it.track.id == t.id && it.open } } }; on?.let { Ring(it.progress, 14.dp, p.accent, thick = 2.dp); Spacer(Modifier.width(6.dp)) }; if (here) { Ic(Icons.Rounded.DownloadForOffline, 15.dp, p.accent); Spacer(Modifier.width(5.dp)) } else if (ready) { Ic(Icons.Rounded.DownloadDone, 14.dp, p.soft, label = "Ready without signal"); Spacer(Modifier.width(5.dp)) }; if (tastes && app.peek.id == t.id) T("Let go to return to your song", small, color = p.accent) else if (sub == null || sub == t.artist) Names(t, small, after = if (sub == null) t.album?.name.orEmpty() else "") else T(sub, small, color = p.soft) } }
        if (t.seconds > 0 && trailing == null && LocalWide.current) T(time(t.seconds * 1000L), Type.small, color = p.faint, modifier = Modifier.padding(horizontal = 10.dp))
        if (picking) { if (!art) Ic(if (chosen) Icons.Rounded.RadioButtonChecked else Icons.Rounded.RadioButtonUnchecked, 22.dp, if (chosen) p.accent else p.soft, Modifier.padding(end = 0.dp)); Spacer(Modifier.width(if (art) 44.dp else 22.dp)) } else if (trailing != null) trailing() else if (LocalForm.current != Form.Tv) RoundB(Icons.Rounded.MoreHoriz, "More for ${t.title}", 44.dp, 25.dp, p.soft) { menu(Menu.ForSong(t, list = list)) }
    }
}
fun time(ms: Long): String { val s = ms / 1000; return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, s / 60 % 60, s % 60) else "%d:%02d".format(s / 60, s % 60) }

@Composable
fun TileView(c: Card, w: Dp, modifier: Modifier = Modifier, onClick: (() -> Unit)? = null) { val app = LocalApp.current; val menu = LocalMenu.current; val round = c.kind == Kind.Artist; val sh: Shape = if (round) CircleShape else RoundedCornerShape(12.dp); val stop = rememberStop(c.id); val trip = LocalJourney.current
    Column(modifier.width(w), horizontalAlignment = if (round) Alignment.CenterHorizontally else Alignment.Start) {
        Box(Modifier.tap(sh, grow = 1.05f, hold = { menu(Menu.ForCard(c)) }) { onClick?.invoke() ?: run { if (!round) trip?.leave(stop); app.open(c) } }.semantics { contentDescription = c.title }) { Resting(stop) { Art(c.art, Modifier.fillMaxWidth().aspectRatio(1f), sh, 544, icon(c.kind)) }; if (c.kind == Kind.Concert) Box(Modifier.padding(8.dp)) { Box(Modifier.clip(RoundedCornerShape(5.dp)).background(Color.Black.copy(0.6f)).padding(horizontal = 6.dp, vertical = 3.dp)) { T("FLAC", Type.tag, color = Color.White) } } }
        Spacer(Modifier.height(9.dp)); val ph = LocalForm.current == Form.Phone; N(c.title, Type.item.copy(fontSize = if (ph && !round) 15.sp else 13.5.sp, lineHeight = 20.sp), lines = 2, align = if (round) androidx.compose.ui.text.style.TextAlign.Center else null); if (c.subtitle.isNotEmpty()) T(c.subtitle.removePrefix("Album • ").removePrefix("Playlist • "), Type.small.copy(fontSize = 13.sp, lineHeight = 17.sp), color = paint.soft)
    } }
fun songs(n: Int) = if (n == 1) "1 song" else "$n songs"
/** "42 songs · 2 h 31 min" */
fun facts(l: List<Track>): String { val m = l.sumOf { it.seconds } / 60; return songs(l.size) + if (m >= 60) " · ${m / 60} h ${m % 60} min" else if (m > 0) " · $m min" else "" }
fun icon(k: Kind) = when (k) { Kind.Album -> Icons.Rounded.Album; Kind.Artist -> Icons.Rounded.Person; Kind.Playlist -> Icons.AutoMirrored.Rounded.QueueMusic; Kind.Concert -> Icons.Rounded.Stadium; Kind.Podcast -> Icons.Rounded.Podcasts }

@Composable
fun Heading(text: String, strap: String? = null, modifier: Modifier = Modifier, pad: Dp = side(), more: (() -> Unit)? = null) { val p = paint; val sh = RoundedCornerShape(if (strap != null) 26.dp else 24.dp)
    Row(modifier.fillMaxWidth().padding(horizontal = pad).then(if (more != null) Modifier.tap(sh, sink = 0.985f, grow = 1.01f, onClick = more) else Modifier).heightIn(min = 40.dp).padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) { if (strap != null) T(strap.uppercase(), Type.tag, color = p.accent, modifier = Modifier.padding(bottom = 1.dp)); T(text, Type.head.copy(fontSize = 20.sp, lineHeight = 26.sp), modifier = Modifier.semantics { heading() }) }
        if (more != null) Ic(Icons.AutoMirrored.Rounded.KeyboardArrowRight, 22.dp, p.soft) }
}

/** A shelf: songs stand in stacks of four, everything else in one row. */
@Composable
fun ShelfView(s: Shelf, tile: Dp = tile(), more: (() -> Unit)? = null) { val app = LocalApp.current; val form = LocalForm.current
    val songs = remember(s.entries) { s.entries.filterIsInstance<Song>().map { it.track } }
    // Inside a shelf the hand already moves the shelf itself.
    CompositionLocalProvider(LocalHands provides Hands.Touch) { Column(Modifier.fillMaxWidth()) {
        Heading(s.title, s.strap, more = more ?: s.more?.let { m -> { app.nav.go(if (m.browse.startsWith("UC")) Page.ArtistPage(m.browse, s.title) else if (m.browse.startsWith("VL")) Page.Opened(Card(Kind.Playlist, m.browse, s.title, params = m.params)) else Page.Listing(s.title, m)) } }.takeIf { form != Form.Tv || s.more != null })
        Spacer(Modifier.height(12.dp))
        if (songs.size > s.entries.size / 2 && songs.size > 5 && (songs.size >= 24 || songs.none { it.video && it.art.orEmpty().contains("ytimg") })) {
            val st = rememberLazyListState(); val rows = 4
            Room { room -> val cw = if (room > 700.dp) 380.dp else room * 0.88f
                val snap = rememberSnapFlingBehavior(st); LazyRow(Modifier.focusGroup().grab(st, true, fling = snap), st, PaddingValues(horizontal = side()), horizontalArrangement = Arrangement.spacedBy(12.dp), flingBehavior = snap) { items((songs.size + rows - 1) / rows) { c -> Grouped(Modifier.width(cw), inset = 14.dp, radius = 16.dp) { for (i in c * rows until minOf((c + 1) * rows, songs.size)) { val t = songs[i]; SongRow(t, pad = 8.dp, number = (s.entries.getOrNull(i) as? Song)?.rank) { app.player.play(songs, i, s.title) } } } } } }
        } else { val st = rememberLazyListState(); LazyRow((if (form == Form.Tv) Modifier.focusRestorer() else Modifier.focusGroup()).grab(st, true), st, contentPadding = PaddingValues(horizontal = side()), horizontalArrangement = Arrangement.spacedBy(if (form == Form.Tv) 20.dp else 15.dp)) {
            items(s.entries.size) { i -> when (val e = s.entries[i]) { is Tile -> TileView(e.card, tile); is Song -> VideoTile(e.track, tile * 1.35f) { app.player.playRadio(e.track, s.title) } } } } }
    } }
}
@Composable fun tile(): Dp = when { LocalForm.current == Form.Tv -> 158.dp; LocalWide.current -> 172.dp; else -> 148.dp }
@Composable fun VideoTile(t: Track, w: Dp, onClick: () -> Unit) { val menu = LocalMenu.current; val sq = !t.video; Column(Modifier.width(if (sq) w / 1.35f else w)) { Art(t, Modifier.tap(RoundedCornerShape(12.dp), grow = 1.05f, hold = { menu(Menu.ForSong(t)) }, onClick = onClick).fillMaxWidth().aspectRatio(if (sq) 1f else 16 / 9f), RoundedCornerShape(12.dp)); Spacer(Modifier.height(9.dp)); val ph = LocalForm.current == Form.Phone; N(t.title, Type.item.copy(fontSize = if (ph) 15.sp else 14.sp), lines = 2); Names(t, Type.small.copy(fontSize = if (ph) 13.sp else 12.5.sp), most = 2) } }

@Composable
fun Field(value: String, hint: String, modifier: Modifier = Modifier, icon: ImageVector? = Icons.Rounded.Search, lines: Int = 1, secret: Boolean = false, focus: FocusRequester? = null, action: ImeAction = ImeAction.Search, end: (@Composable () -> Unit)? = null, onDone: () -> Unit = {}, onChange: (String) -> Unit) { val p = paint; var on by remember { mutableStateOf(false) }
    val fieldShape = RoundedCornerShape(if (lines == 1) 28.dp else 18.dp)
    Row(modifier.heightIn(min = 52.dp).clip(fieldShape).background(p.high.part(0.82f)).reflectiveRim(fieldShape, p.dark).border(1.5.dp, if (on) p.accent else p.line, fieldShape).padding(start = 17.dp, end = 5.dp), verticalAlignment = Alignment.CenterVertically) {
        if (icon != null) { Ic(icon, 22.dp, p.soft); Spacer(Modifier.width(12.dp)) }
        BasicTextField(value, onChange, Modifier.weight(1f).padding(vertical = 14.dp).then(if (focus != null) Modifier.focusRequester(focus) else Modifier).onFocusChanged { on = it.isFocused }.semantics { contentDescription = hint }.onPreviewKeyEvent { if (it.key == Key.Enter && lines == 1) { if (it.type == KeyEventType.KeyDown) onDone(); true } else false }, singleLine = lines == 1, maxLines = lines, textStyle = LocalTextStyle.current.merge(Type.item.copy(fontSize = 16.sp, fontWeight = FontWeight.Medium)).copy(color = p.text), cursorBrush = SolidColor(p.accent),
            visualTransformation = if (secret) androidx.compose.ui.text.input.PasswordVisualTransformation() else androidx.compose.ui.text.input.VisualTransformation.None, keyboardOptions = KeyboardOptions(imeAction = if (lines == 1) action else ImeAction.Default), keyboardActions = KeyboardActions { onDone() }, decorationBox = { f -> Box { if (value.isEmpty()) T(hint, Type.item.copy(fontSize = 16.sp, fontWeight = FontWeight.Medium), color = p.faint); f() } })
        if (value.isNotEmpty() && lines == 1) RoundB(Icons.Rounded.Close, "Clear", 40.dp, 20.dp, p.soft) { onChange("") }
        end?.invoke()
    } }

/** A slider that answers fingers, the mouse and the arrow keys. */
@Composable
fun Slide(value: Float, range: ClosedFloatingPointRange<Float>, label: String, modifier: Modifier = Modifier, step: Float = (range.endInclusive - range.start) / 20, middle: Float? = null, thick: Dp = 6.dp, onDone: () -> Unit = {}, onCancel: () -> Unit = {}, onChange: (Float) -> Unit) { val p = paint; val now by rememberUpdatedState(value); val change by rememberUpdatedState(onChange); val done by rememberUpdatedState(onDone); var focus by remember { mutableStateOf(false) }; var hold by remember { mutableStateOf(false) }
    val tv = LocalForm.current == Form.Tv; val fat = animateFloatAsState(if (hold || focus) 1.7f else 1f, spring(stiffness = 600f), label = "fat")
    Canvas(modifier.fillMaxWidth().height(36.dp).onFocusChanged { focus = it.isFocused }.onPreviewKeyEvent { e -> val d = when (e.key) { Key.DirectionLeft -> -step; Key.DirectionRight -> step; else -> 0f }; if (d != 0f) { if (e.type == KeyEventType.KeyDown) change((now + d).coerceIn(range)) else done(); true } else false }.focusable()
        .semantics { contentDescription = label; progressBarRangeInfo = ProgressBarRangeInfo(value, range); setProgress { change(it.coerceIn(range)); done(); true } }
        .pointerInput(range) { detectTapGestures { o -> change((range.start + (o.x / size.width) * (range.endInclusive - range.start)).coerceIn(range)); done() } }
        .pointerInput(range) { detectHorizontalDragGestures({ hold = true }, { hold = false; done() }, { hold = false; onCancel() }) { c, _ -> c.consume(); change((range.start + (c.position.x / size.width).coerceIn(0f, 1f) * (range.endInclusive - range.start))) } }) {
        if (focus && tv) { val e = 8.dp.toPx(); drawRoundRect(p.text, Offset(-e, 0f), Size(size.width + 2 * e, size.height), CornerRadius(size.height), style = Stroke(3.dp.toPx())) }; val h = thick.toPx() * fat.value; val y = size.height / 2; fun x(v: Float) = size.width * ((v - range.start) / (range.endInclusive - range.start)).coerceIn(0f, 1f)
        drawRoundRect(p.text.copy(0.16f), Offset(0f, y - h / 2), Size(size.width, h), CornerRadius(h)); val a = x(middle ?: range.start); val b = x(value)
        drawRoundRect(p.accent, Offset(min(a, b), y - h / 2), Size(abs(b - a), h), CornerRadius(h)); val k = h * 0.95f + 2.dp.toPx(); val at = Offset(b.coerceIn(k, (size.width - k).coerceAtLeast(k)), y); drawCircle(Color.Black.copy(0.14f), k + 1.dp.toPx(), at + Offset(0f, 1.dp.toPx())); drawCircle(Color.White, k, at)
    } }
@Composable fun Switch(on: Boolean) { val p = paint; val x by animateFloatAsState(if (on) 1f else 0f, spring(dampingRatio = 0.72f, stiffness = 700f), label = "switch"); Canvas(Modifier.size(if (p.solid) 50.dp else 48.dp, if (p.solid) 30.dp else 28.dp)) { if (p.solid) { val v = x.coerceIn(0f, 1f); val w = 2.dp.toPx(); drawRoundRect(lerp(p.high, p.accent, v), cornerRadius = CornerRadius(size.height)); drawRoundRect(lerp(p.faint, p.accent, v), Offset(w / 2, w / 2), Size(size.width - w, size.height - w), CornerRadius(size.height), style = Stroke(w)); drawCircle(lerp(p.faint, p.onAccent, v), size.height * (0.26f + 0.12f * x), Offset(size.height / 2 + (size.width - size.height) * x, size.height / 2)); return@Canvas }; drawRoundRect(lerp(p.text.copy(0.2f), p.accent, x.coerceIn(0f, 1f)), cornerRadius = CornerRadius(size.height)); val r = size.height / 2 - 3.dp.toPx(); val c = Offset(size.height / 2 + (size.width - size.height) * x, size.height / 2); drawCircle(Color.Black.copy(0.16f), r + 0.5f.dp.toPx(), c + Offset(0f, 1.dp.toPx())); drawCircle(Color.White, r, c) } }

@Composable fun Busy(modifier: Modifier = Modifier) = Box(modifier.fillMaxWidth().padding(40.dp), contentAlignment = Alignment.Center) { val p = paint; val still = LocalStill.current; val t = if (still) remember { mutableFloatStateOf(1f) } else rememberInfiniteTransition(label = "busy").animateFloat(0f, 2 * PI.toFloat(), infiniteRepeatable(tween(1100, easing = LinearEasing)), label = "busy")
    Canvas(Modifier.size(46.dp, 30.dp).semantics { contentDescription = "Loading" }) { val w = size.width / 9; for (i in 0..4) { val h = size.height * (0.28f + 0.72f * ((sin(t.value + i * 0.8f) + 1) / 2)); drawRoundRect(p.warm, Offset(i * 2 * w, (size.height - h) / 2), Size(w, h), CornerRadius(w / 2)) } } }
/** Grey shapes where the shelves will be. */
@Composable fun Ghosts() { val p = paint; val still = LocalStill.current; val a = if (still) remember { mutableFloatStateOf(0.7f) } else rememberInfiniteTransition(label = "ghost").animateFloat(0.45f, 0.9f, infiniteRepeatable(tween(850), RepeatMode.Reverse), label = "ghost"); val w = tile(); val s = side()
    Column(Modifier.graphicsLayer { alpha = a.value }.semantics { contentDescription = "Loading" }) { repeat(3) { Box(Modifier.padding(start = s, top = 26.dp, bottom = 14.dp).size(170.dp, 20.dp).clip(CircleShape).background(p.high)); Row(Modifier.wrapContentWidth(Alignment.Start, true).padding(start = s), horizontalArrangement = Arrangement.spacedBy(15.dp)) { repeat(10) { Box(Modifier.size(w).clip(RoundedCornerShape(20.dp)).background(p.high)) } } } } }
@Composable fun Sorry(why: String, icon: ImageVector = Icons.Rounded.CloudOff, action: String? = "Try again", modifier: Modifier = Modifier, again: () -> Unit = {}) = Column(modifier.fillMaxWidth().padding(36.dp), horizontalAlignment = Alignment.CenterHorizontally) { Box(Modifier.size(84.dp).clip(CircleShape).background(paint.high), contentAlignment = Alignment.Center) { Ic(icon, 38.dp, paint.accent) }; Spacer(Modifier.height(18.dp)); T(why, Type.item, lines = 4, align = androidx.compose.ui.text.style.TextAlign.Center, color = paint.soft, modifier = Modifier.widthIn(max = 420.dp)); if (action != null) { Spacer(Modifier.height(18.dp)); Pill(action, onClick = again) } }

/** The colours of the song behind the page, drifting slowly. */
/** A slow clock for backgrounds. It stands still with the music, and a few steps a second are enough for what moves this slowly. */
@Composable fun drift(ms: Int, to: Float, steps: Int): State<Float> { val s by LocalApp.current.player.state.collectAsState(); val v = remember { mutableFloatStateOf(0f) }
    if (s.playing && LocalAwake.current) LaunchedEffect(Unit) { var last = withFrameMillis { it }; while (true) { kotlinx.coroutines.delay(1000L / steps); withFrameMillis { now -> v.floatValue = (v.floatValue + to * (now - last).coerceAtMost(200) / ms) % to; last = now } } }
    return v }

/** Soft light has no edges: a sixteenth of the points is painted and laid over the whole place by the graphics chip, and what moves above it leaves it alone. */
@Composable fun Modifier.thrift(by: Int = 4): Modifier = if (LocalForm.current == Form.Desk) this else this.layout { m, c -> if (!c.hasBoundedWidth || !c.hasBoundedHeight) { val x = m.measure(c); return@layout layout(x.width, x.height) { x.place(0, 0) } }
    val x = m.measure(androidx.compose.ui.unit.Constraints.fixed((c.maxWidth + by - 1) / by, (c.maxHeight + by - 1) / by)); layout(c.maxWidth, c.maxHeight) { x.placeWithLayer(0, 0) { scaleX = by.toFloat(); scaleY = by.toFloat(); transformOrigin = TransformOrigin(0f, 0f) } } }.graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }

/** The same for a window: the light is painted once, in small, and kept on the graphics chip. Until one of its colours changes, a frame only lays it down, however large the window is. */
fun Modifier.once(by: Int, light: DrawScope.() -> Unit): Modifier = composed { val home = LocalApp.current.platform; drawWithCache { val w = (size.width / by).toInt().coerceAtLeast(1); val h = (size.height / by).toInt().coerceAtLeast(1); val b = ImageBitmap(w, h)
    CanvasDrawScope().draw(Density(density / by, fontScale), layoutDirection, androidx.compose.ui.graphics.Canvas(b), Size(w.toFloat(), h.toFloat())) { light() }; val pic = home.settled(b); val to = IntSize(size.width.roundToInt(), size.height.roundToInt()); onDrawBehind { drawImage(pic, dstSize = to, filterQuality = FilterQuality.Low) } } }

/** A calm ground with one large soft disc of the song's colour. It stands still: what never moves costs nothing, and the glass above stays quick. */
@Composable fun Aurora(modifier: Modifier = Modifier, strength: Float = 1f, disc: Offset? = null) { val p = paint; if (p.pure || p.solid) { Box(modifier.fillMaxSize().background(p.ground)); return }; val at = disc ?: if (LocalWide.current) Offset(0.16f, 0.30f) else Offset(1.0f, 0.04f)
    val light: DrawScope.() -> Unit = { drawRect(p.ground); drawRect(Brush.verticalGradient(listOf(Color.White.copy(if (p.dark) 0.025f else 0.35f), Color.Transparent, Color.Black.copy(if (p.dark) 0.12f else 0.045f))))
        val r = (if (size.width > size.height) size.height * 0.62f else size.width * 0.80f); val a = (if (p.dark) 0.15f else 0.20f) * strength; val c = Offset(at.x * size.width, at.y * size.height)
        drawCircle(Brush.radialGradient(0f to p.glow.copy(a), 0.45f to p.glow.copy(a * 0.72f), 0.75f to lerp(p.glow, p.second, 0.5f).copy(a * 0.25f), 1f to p.second.copy(0f), center = c, radius = r), r, c)
        // Two softer lights further back give the glass something to work with.
        val e = Offset(size.width - c.x * 0.82f, size.height * 0.80f); drawCircle(Brush.radialGradient(0f to p.second.copy(a * 0.62f), 0.5f to p.second.copy(a * 0.30f), 1f to p.second.copy(0f), center = e, radius = r * 1.05f), r * 1.05f, e); val f = Offset(size.width * 0.52f, size.height * 0.44f); drawCircle(Brush.radialGradient(0f to p.glow.copy(a * 0.24f), 1f to p.glow.copy(0f), center = f, radius = r * 0.9f), r * 0.9f, f) }
    if (LocalForm.current == Form.Desk) Box(modifier.fillMaxSize().once(3, light)) else Canvas(modifier.fillMaxSize().thrift()) { light() } }

/** Opaque base keeps the cast shadow outside the surface, including on light backgrounds. */
@Composable
internal fun Modifier.raisedCard(shape: Shape): Modifier {
    val p = paint
    if (p.solid) return clip(shape).background(p.panel)
    return clip(shape).background(lerp(p.panel, p.text, if (p.dark) .025f else 0f)).border(1.dp, p.text.copy(if (p.dark) .07f else .08f), shape)
}