package app.phazr.ui

import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.shape.*
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.*
import app.phazr.*
import app.phazr.data.*
import kotlin.math.*

/** Words in gold leaf, with a gleam that passes slowly. */
@Composable fun GoldText(text: String, style: TextStyle, modifier: Modifier = Modifier, align: TextAlign? = null, gleam: Boolean = false) { val leaf = if (paint.dark) Gold else DeepGold; val calm = !gleam || LocalStill.current || LocalForm.current == Form.Tv
    val x = if (calm) remember { mutableFloatStateOf(0f) } else rememberInfiniteTransition(label = "gold").animateFloat(0f, 1f, infiniteRepeatable(tween(7000, easing = LinearEasing)), label = "gold")
    Text(text, modifier, style = LocalTextStyle.current.merge(style).copy(brush = Brush.linearGradient(leaf + leaf.first(), Offset(x.value * 900f, 0f), Offset(x.value * 900f + 900f, 160f), TileMode.Repeated)), textAlign = align) }

/** The colours of the app's name: soft on dark ground, deeper on light, so that it can be read on both. */
internal val Rainbow = listOf(Color(0xFF6FD3E8), Color(0xFF8AA9FF), Color(0xFFC58CFF), Color(0xFFFF8FBE), Color(0xFFFFB27A), Color(0xFFFFE08A))
internal val DeepRainbow = listOf(Color(0xFF0B7285), Color(0xFF3B5BDB), Color(0xFF7B3FC9), Color(0xFFC2337A), Color(0xFFBF4A1F), Color(0xFF8A6100))
/** The rainbow over a word of [size]. It is measured by the letters, as a line can be far wider than what stands in it. */
@Composable internal fun rainbow(size: androidx.compose.ui.unit.TextUnit, letters: Float = 5f, shift: Float = 0f): Brush { val w = with(androidx.compose.ui.platform.LocalDensity.current) { size.toPx() } * 0.56f * letters
    return Brush.linearGradient(if (paint.dark) Rainbow else DeepRainbow, Offset(shift * w, 0f), Offset(shift * w + w, w * 0.12f), TileMode.Mirror) }
/** The name of the app. Every few seconds a wave runs through it: the colours flow on and each letter rises in its turn.
 *  In between it rests, so that a page that lies open draws nothing. Where it [flows] the rests are short. */
@Composable fun Wordmark(style: TextStyle, modifier: Modifier = Modifier, flows: Boolean = false) { val still = LocalStill.current || LocalForm.current == Form.Tv; val name = "Phazr"
    val wave = remember { Animatable(0f) }; LaunchedEffect(still) { if (still) wave.snapTo(0f) else { kotlinx.coroutines.delay(350); while (true) { wave.animateTo(1f, tween(2600, easing = LinearEasing)); wave.snapTo(0f); kotlinx.coroutines.delay(if (flows) 700 else 5000) } } }
    val font = style.fontFamily ?: LocalAppFont.current; val look = LocalTextStyle.current.merge(style); val lift = with(androidx.compose.ui.platform.LocalDensity.current) { style.fontSize.toPx() } * 0.16f
    // The colours mirror, so that twice their width brings them back to where they began.
    Row(modifier.clearAndSetSemantics { contentDescription = name; heading() }) { name.forEachIndexed { i, c -> Text(c.toString(), Modifier.graphicsLayer { val on = (wave.value * 1.9f - i * 0.16f).coerceIn(0f, 1f); translationY = -lift * kotlin.math.sin(on * Math.PI.toFloat()) }, fontFamily = font, style = look.copy(brush = rainbow(style.fontSize, name.length.toFloat(), wave.value * 2f - i / name.length.toFloat())), maxLines = 1, softWrap = false) } } }

private fun paintOf(t: CustomTheme) = paintOf(t, Color(t.accent), Color(t.second), Color(t.accent))

/** A small screen in the colours of a theme. */
@Composable private fun ThemeCard(t: CustomTheme, on: Boolean, own: Boolean, pick: () -> Unit) { val p = paint; val c = remember(t) { paintOf(t) }; val sh = RoundedCornerShape(18.dp)
    Column(Modifier.width(96.dp).tap(sh, sink = 0.95f, role = Role.RadioButton, label = t.name, onClick = pick).semantics { selected = on }.padding(vertical = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Canvas(Modifier.size(92.dp, 128.dp).clip(sh).border(if (on) 2.5.dp else 1.dp, if (on) p.accent else p.line, sh)) { val w = size.width; val h = size.height; drawRect(c.ground)
            if (!c.pure) drawCircle(Brush.radialGradient(listOf(c.glow.copy(0.42f), Color.Transparent), Offset(w * 0.85f, 0f), w), w, Offset(w * 0.85f, 0f))
            drawRoundRect(c.text, Offset(w * .12f, h * .11f), Size(w * .46f, h * .05f), CornerRadius(h)); drawRoundRect(c.soft, Offset(w * .12f, h * .19f), Size(w * .30f, h * .03f), CornerRadius(h))
            drawRoundRect(Brush.linearGradient(listOf(c.accent, c.second), Offset(w * .12f, h * .28f), Offset(w * .88f, h * .6f)), Offset(w * .12f, h * .28f), Size(w * .76f, h * .30f), CornerRadius(w * .09f))
            for (k in 0..1) drawRoundRect(c.panel, Offset(w * (.12f + .40f * k), h * .62f), Size(w * .36f, h * .14f), CornerRadius(w * .07f))
            drawRoundRect(c.high, Offset(w * .12f, h * .82f), Size(w * .76f, h * .10f), CornerRadius(h)); drawCircle(c.accent, h * .032f, Offset(w * .5f, h * .87f)) }
        Spacer(Modifier.height(8.dp)); N(t.name, Type.small.copy(fontSize = 13.sp, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Medium), color = if (on) p.text else p.soft)
        T(if (own && on) "Touch to edit" else if (on) "In use" else "", Type.small.copy(fontSize = 11.5.sp), color = p.accent) } }

/** Every look in one place: the user's own, Phazr's, and the plain ones that follow the cover. The card above shows what is worn now, and changes with the first touch. */
@Composable fun ThemeRow() { val app = LocalApp.current; val s = app.library.data.collectAsState().value.settings; val p = paint; val all = s.themes + Themes.builtIn; val hand = LocalForm.current != Form.Tv
    Column(Modifier.padding(vertical = 14.dp)) {
        Preview(if (s.theme == Themes.MATERIAL) Themes.MATERIAL_NAME else Themes.of(s)?.name ?: listOf("Match system", "Dark", "Black", "Light")[s.look.ordinal], 16.dp); Spacer(Modifier.height(10.dp))
        LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            item { val sh = RoundedCornerShape(18.dp); Column(Modifier.width(96.dp).tap(sh, sink = 0.95f, label = "Make a theme") { app.nav.go(Page.ThemeEdit()) }.padding(vertical = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) { Box(Modifier.size(92.dp, 128.dp).clip(sh).background(p.text.copy(0.06f)).border(1.dp, p.line, sh), contentAlignment = Alignment.Center) { Ic(Icons.Rounded.Add, 34.dp, p.accent) }; Spacer(Modifier.height(8.dp)); T("Make your own", Type.small.copy(fontSize = 13.sp), color = p.soft) } }
            if (hand) item { MaterialCard(s.theme == Themes.MATERIAL) { app.library.settings { it.copy(theme = Themes.MATERIAL) } } }
            items(all.size, key = { all[it].id }) { i -> val t = all[i]; val on = s.theme == t.id; val own = i < s.themes.size; ThemeCard(t, on, own) { if (on && own) app.nav.go(Page.ThemeEdit(t.id)) else app.library.settings { it.copy(theme = t.id) } } }
            items(4, key = { "plain$it" }) { n -> val i = listOf(0, 3, 1, 2)[n]; LookCard(i, listOf("Match system", "Dark", "Black", "Light")[i], s.theme == null && s.look.ordinal == i, Modifier.width(96.dp)) { app.library.settings { it.copy(look = Look.entries[i], theme = null) } } } }
        if (s.theme == Themes.MATERIAL) Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp)) { Segments(listOf("System", "Light", "Dark", "Black"), listOf(0, 2, 3, 1)[s.look.ordinal], Modifier.fillMaxWidth()) { i -> app.library.settings { it.copy(look = Look.entries[listOf(0, 3, 1, 2)[i]]) } }
            Spacer(Modifier.height(8.dp)); T(if (remember { app.platform.wallpaper(true) } != null) "The colours come from your wallpaper" else "Android 12 and newer take the colours from your wallpaper. Here they are Phazr's gold", Type.small, Modifier.padding(horizontal = 4.dp), p.soft, 3) }
        Row(Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Themes.of(s)?.let { t -> Pill("Customise", Icons.Rounded.Edit) { app.nav.go(Page.ThemeEdit(t.id)) } }
            if (LocalForm.current != Form.Tv) Pill("Open a theme file", Icons.Rounded.FileOpen) { app.platform.pickText { x -> runCatching { Themes.read(x) }.onSuccess { t -> app.library.settings { it.copy(themes = listOf(t) + it.themes, theme = t.id) }; app.say("${t.name} added") }.onFailure { app.say(it.message ?: "This file isn't a Phazr theme") } } } } } }

private fun hsv(c: Color): FloatArray { val mx = max(c.red, max(c.green, c.blue)); val mn = min(c.red, min(c.green, c.blue)); val d = mx - mn
    val h = if (d < 1e-5f) 0f else 60 * when (mx) { c.red -> ((c.green - c.blue) / d).mod(6f); c.green -> (c.blue - c.red) / d + 2; else -> (c.red - c.green) / d + 4 }; return floatArrayOf(h, if (mx < 1e-5f) 0f else d / mx, mx) }
private fun argb(h: Float, s: Float, v: Float): Long = Color.hsv(h.coerceIn(0f, 360f), s.coerceIn(0f, 1f), v.coerceIn(0f, 1f)).toArgb().toLong() and 0xFFFFFFFFL

/** A field of every strength of one hue, and the hues below it. */
@Composable private fun Picker(value: Long, change: (Long) -> Unit) { val p = paint; val first = remember { hsv(Color(value)) }
    var h by remember { mutableFloatStateOf(first[0]) }; var s by remember { mutableFloatStateOf(first[1]) }; var v by remember { mutableFloatStateOf(first[2]) }; var text by remember { mutableStateOf(Themes.hex(value)) }
    val tell by rememberUpdatedState(change); fun out() { val c = argb(h, s, v); text = Themes.hex(c); tell(c) }
    fun at(o: Offset, w: Int, t: Int) { s = (o.x / w).coerceIn(0f, 1f); v = 1f - (o.y / t).coerceIn(0f, 1f); out() }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Canvas(Modifier.fillMaxWidth().height(180.dp).clip(RoundedCornerShape(18.dp)).semantics { contentDescription = "Strength and brightness, $text" }.pointerInput(Unit) { detectTapGestures { at(it, size.width, size.height) } }.pointerInput(Unit) { detectDragGestures { c, _ -> c.consume(); at(c.position, size.width, size.height) } }) {
            drawRect(Brush.horizontalGradient(listOf(Color.White, Color.hsv(h.coerceIn(0f, 360f), 1f, 1f)))); drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color.Black)))
            val r = 11.dp.toPx(); val o = Offset((s * size.width).coerceIn(r, size.width - r), ((1 - v) * size.height).coerceIn(r, size.height - r)); drawCircle(Color.Black.copy(0.35f), r + 1.5.dp.toPx(), o); drawCircle(Color.White, r, o, style = Stroke(3.dp.toPx())) }
        fun hue(x: Float, w: Int) { h = (x / w).coerceIn(0f, 1f) * 360f; out() }
        Canvas(Modifier.fillMaxWidth().height(44.dp).semantics { contentDescription = "Hue"; progressBarRangeInfo = ProgressBarRangeInfo(h, 0f..360f); setProgress { h = it.coerceIn(0f, 360f); out(); true } }.pointerInput(Unit) { detectTapGestures { hue(it.x, size.width) } }.pointerInput(Unit) { detectHorizontalDragGestures { c, _ -> c.consume(); hue(c.position.x, size.width) } }) {
            val t = 20.dp.toPx(); drawRoundRect(Brush.horizontalGradient(List(13) { Color.hsv((it * 30f).coerceAtMost(360f), 0.9f, 1f) }), Offset(0f, (size.height - t) / 2), Size(size.width, t), CornerRadius(t))
            val r = 15.dp.toPx(); val o = Offset((h / 360f * size.width).coerceIn(r, size.width - r), size.height / 2); drawCircle(Color.Black.copy(0.30f), r + 1.5.dp.toPx(), o); drawCircle(Color.White, r, o); drawCircle(Color.hsv(h.coerceIn(0f, 360f), 0.9f, 1f), r - 4.dp.toPx(), o) }
        Field(text, "Hex colour", Modifier.fillMaxWidth(), Icons.Rounded.Edit, action = androidx.compose.ui.text.input.ImeAction.Done) { x -> text = x.take(7); Themes.hex(x)?.let { c -> val n = hsv(Color(c)); h = n[0]; s = n[1]; v = n[2]; tell(c) } }
    } }

/** Making or changing a theme. The page itself wears the colours, so that what one sees is what one gets. */
@Composable fun ThemeEditor(id: String?) { val app = LocalApp.current; val s = remember { app.library.data.value.settings }; val own = remember(id) { s.themes.firstOrNull { it.id == id } }
    var t by remember(id) { mutableStateOf(own ?: ((id?.let { x -> Themes.builtIn.firstOrNull { it.id == x } } ?: Themes.of(s) ?: Themes.builtIn[0]).let { it.copy(id = Themes.fresh(), name = if (id == null) "My theme" else "My ${it.name}") })) }
    var part by remember(id) { mutableIntStateOf(0) }; val look = remember(t) { paintOf(t) }
    fun get(i: Int) = when (i) { 0 -> t.accent; 1 -> t.second; 2 -> t.ground; 3 -> t.panel; else -> t.text }
    fun set(i: Int, c: Long) { t = when (i) { 0 -> t.copy(accent = c); 1 -> t.copy(second = c); 2 -> t.copy(ground = c); 3 -> t.copy(panel = c); else -> t.copy(text = c) } }
    CompositionLocalProvider(LocalPaint provides look) { val p = paint
        Rows(Modifier.fillMaxSize().background(p.ground), contentPadding = pads()) {
            item { PageTop(if (own == null) "New theme" else "Edit theme") }
            item { Preview(t.name) }
            item { Column(Modifier.padding(horizontal = side(), vertical = 10.dp).widthIn(max = 720.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Field(t.name, "Name", Modifier.fillMaxWidth(), Icons.Rounded.Edit, action = androidx.compose.ui.text.input.ImeAction.Done) { x -> t = t.copy(name = x.take(40)) }
                Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) { listOf("Accent", "Second", "Ground", "Panels", "Text").forEachIndexed { i, n -> val on = part == i; Column(Modifier.width(62.dp).tap(RoundedCornerShape(16.dp), role = Role.Tab, label = n) { part = i }.semantics { selected = on }.padding(vertical = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) { Box(Modifier.size(46.dp).clip(CircleShape).background(Color(get(i))).border(if (on) 3.dp else 1.dp, if (on) p.accent else p.line, CircleShape)); Spacer(Modifier.height(6.dp)); T(n, Type.small.copy(fontSize = 13.sp), color = if (on) p.text else p.soft) } } }
                key(part) { Picker(get(part)) { set(part, it) } }
                Grouped { Toggle("Follow the song's cover", "The cover lends its colours. Ground, panels and text stay yours", t.cover) { t = t.copy(cover = !t.cover) } }
                T("Words are kept readable: a colour that would vanish into the ground is lightened or darkened a little.", Type.small, color = p.soft, lines = 4)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Pill("Save and use", Icons.Rounded.Check, true, true) { val x = t.copy(name = t.name.trim().ifEmpty { "My theme" }); app.library.settings { o -> o.copy(theme = x.id, themes = if (o.themes.any { it.id == x.id }) o.themes.map { if (it.id == x.id) x else it } else listOf(x) + o.themes) }; app.say("${x.name} is in use"); app.nav.back() }
                    if (LocalForm.current != Form.Tv) Pill("Save as file", Icons.Rounded.IosShare, big = true) { app.platform.saveText("Phazr theme " + t.name.filter { it.isLetterOrDigit() || it in " -_" }.trim() + ".json", Themes.write(t)) { app.say(if (it) "Theme saved" else "Not saved") } } }
                if (own != null) Pill("Delete this theme", Icons.Rounded.DeleteOutline) { app.library.settings { o -> o.copy(themes = o.themes.filter { it.id != own.id }, theme = if (o.theme == own.id) Themes.SIGNATURE else o.theme) }; app.say("${own.name} deleted"); app.nav.back() }
            } } } } }

/** A song, a player and its keys, as they will look. */
@Composable private fun Preview(name: String, pad: Dp = side()) { val p = paint; val sh = RoundedCornerShape(28.dp)
    Column(Modifier.padding(horizontal = pad, vertical = 8.dp).widthIn(max = 720.dp).fillMaxWidth().clip(sh).background(p.panel).drawBehind { if (!p.pure) drawCircle(Brush.radialGradient(listOf(p.glow.copy(0.30f), Color.Transparent), Offset(size.width, 0f), size.width * 0.8f), size.width * 0.8f, Offset(size.width, 0f)) }.border(1.dp, p.line, sh).padding(18.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) { Box(Modifier.size(64.dp).clip(RoundedCornerShape(16.dp)).background(p.warm), contentAlignment = Alignment.Center) { Ic(Icons.Rounded.MusicNote, 28.dp, Color.White) }; Spacer(Modifier.width(14.dp)); Column(Modifier.weight(1f)) { T(name.ifBlank { "My theme" }, Type.head); T("How your music will look", Type.small, color = p.soft) }; Ic(Icons.Rounded.Favorite, 24.dp, p.accent) }
        Spacer(Modifier.height(16.dp)); Box(Modifier.fillMaxWidth().height(5.dp).clip(CircleShape).background(p.text.copy(0.16f))) { Box(Modifier.fillMaxWidth(0.42f).fillMaxHeight().background(p.accent)) }
        Spacer(Modifier.height(14.dp)); Row(Modifier.fillMaxWidth(), Arrangement.SpaceEvenly, Alignment.CenterVertically) { Ic(Icons.Rounded.SkipPrevious, 28.dp); Box(Modifier.size(54.dp).clip(CircleShape).background(p.accent), contentAlignment = Alignment.Center) { Ic(Icons.Rounded.PlayArrow, 28.dp, p.onAccent) }; Ic(Icons.Rounded.SkipNext, 28.dp) } } }
