package app.phazr.ui

import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.*
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.focus.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import app.phazr.*
import app.phazr.audio.*
import app.phazr.data.*
import kotlin.math.*

/** Phazr's gold as a Material palette, for phones that have no colours of their own to lend. */
fun goldScheme(dark: Boolean): ColorScheme = if (dark) darkColorScheme(
    primary = Color(0xFFE9C16C), onPrimary = Color(0xFF402D00), primaryContainer = Color(0xFF5C4200), onPrimaryContainer = Color(0xFFFFDF9E),
    secondary = Color(0xFFD8C4A0), onSecondary = Color(0xFF3B2F15), secondaryContainer = Color(0xFF52452A), onSecondaryContainer = Color(0xFFF5E0BB),
    tertiary = Color(0xFFB2CEA5), background = Color(0xFF17130B), onBackground = Color(0xFFEBE1D4), surface = Color(0xFF17130B), onSurface = Color(0xFFEBE1D4),
    surfaceVariant = Color(0xFF4D4639), onSurfaceVariant = Color(0xFFD0C5B4), outline = Color(0xFF998F80), outlineVariant = Color(0xFF4D4639),
    surfaceContainerLowest = Color(0xFF110E07), surfaceContainerLow = Color(0xFF1F1B13), surfaceContainer = Color(0xFF231F17), surfaceContainerHigh = Color(0xFF2E2921), surfaceContainerHighest = Color(0xFF39342B))
else lightColorScheme(
    primary = Color(0xFF795900), onPrimary = Color.White, primaryContainer = Color(0xFFFFDF9E), onPrimaryContainer = Color(0xFF261A00),
    secondary = Color(0xFF6B5D3F), onSecondary = Color.White, secondaryContainer = Color(0xFFF5E0BB), onSecondaryContainer = Color(0xFF241A04),
    tertiary = Color(0xFF4A6547), background = Color(0xFFFFF8F2), onBackground = Color(0xFF1F1B13), surface = Color(0xFFFFF8F2), onSurface = Color(0xFF1F1B13),
    surfaceVariant = Color(0xFFEDE1CF), onSurfaceVariant = Color(0xFF4D4639), outline = Color(0xFF7F7667), outlineVariant = Color(0xFFD0C5B4),
    surfaceContainerLowest = Color.White, surfaceContainerLow = Color(0xFFFCF2E5), surfaceContainer = Color(0xFFF6EDDF), surfaceContainerHigh = Color(0xFFF0E7D9), surfaceContainerHighest = Color(0xFFEAE1D4))

/** Phazr's own names for the colours of a Material palette. [night] is the dark half of it: the player is dark in every look. */
fun paintOf(c: ColorScheme, dark: Boolean, black: Boolean, night: Paint? = null): Paint { val ground = if (black) Color.Black else c.surface
    return Paint(dark, ground, c.surfaceContainer, c.surfaceContainerHigh, c.onSurface, c.onSurfaceVariant, lerp(c.onSurfaceVariant, ground, 0.14f), c.outlineVariant.copy(alpha = 0.7f), c.primary, c.onPrimary, if (dark) calm(c.primary, 0.13f) else c.primaryContainer, if (dark) calm(c.primary, 0.13f) else c.primaryContainer, black, c.onSurface, solid = true, tonal = c.secondaryContainer, onTonal = c.onSecondaryContainer, night = night) }

/** A round of soft scallops. */
val Cookie: Shape = GenericShape { z, _ -> val r = z.minDimension / 2; val n = 9; val steps = 180
    for (i in 0..steps) { val a = i * 2 * PI.toFloat() / steps - PI.toFloat() / 2; val d = r * (0.945f + 0.055f * cos(n * (a + PI.toFloat() / 2))); val x = z.width / 2 + d * cos(a); val y = z.height / 2 + d * sin(a); if (i == 0) moveTo(x, y) else lineTo(x, y) }; close() }
/** What the listener chose, or what belongs to the look that is worn. */
@Composable fun coverShape(s: Settings = LocalApp.current.library.data.collectAsState().value.settings): CoverShape = s.coverShape ?: if (paint.solid) CoverShape.Soft else CoverShape.Rounded
@Composable fun seekOf(plain: Boolean, s: Settings = LocalApp.current.library.data.collectAsState().value.settings): Seek = s.seek ?: if (paint.solid) Seek.Wave else if (plain) Seek.Line else Seek.Sound
fun corner(s: CoverShape, side: Dp): Dp = when (s) { CoverShape.Square -> 3.dp; CoverShape.Rounded -> 16.dp; CoverShape.Soft -> (side * 0.13f).coerceAtLeast(18.dp); else -> side / 2 }
fun shapeOf(s: CoverShape, side: Dp): Shape = if (s == CoverShape.Cookie) Cookie else if (s == CoverShape.Circle) CircleShape else RoundedCornerShape(corner(s, side))

/** A line that ripples as far as the song has come, and runs straight from there on. [swing] is how alive the music is, 0 to 1; [phase] lets it travel. */
fun DrawScope.ripple(at: Float, load: Float, ink: Color, rail: Color, swing: Float, phase: Float, fat: Float, path: Path, knob: Boolean = true) {
    val tk = 4.dp.toPx(); val mid = size.height / 2; val half = tk / 2; val x = (at * size.width).coerceIn(0f, size.width); val gap = if (knob) 7.dp.toPx() else 0f; val long = 34.dp.toPx(); val high = (size.height / 2 - tk).coerceAtMost(3.6.dp.toPx()) * swing
    val from = x + gap + half; if (from < size.width - half) { drawLine(rail, Offset(from, mid), Offset(size.width - half, mid), tk, StrokeCap.Round)
        val l = load.coerceIn(0f, 1f) * size.width - half; if (l > from) drawLine(rail, Offset(from, mid), Offset(l, mid), tk, StrokeCap.Round) }
    val to = x - gap - half; if (to > half) { path.reset(); var u = half; fun y(v: Float) = mid + high * sin(v / long * 2 * PI.toFloat() - phase) * ((to - v) / (long * 0.4f)).coerceIn(0f, 1f)
        path.moveTo(u, y(u)); val step = 2.dp.toPx(); while (u < to) { u = min(u + step, to); path.lineTo(u, y(u)) }; drawPath(path, ink, style = Stroke(tk, cap = StrokeCap.Round, join = StrokeJoin.Round)) }
    if (knob) { val w = (4f + 1f * fat).dp.toPx(); val h = min(size.height, (20f + 6f * fat).dp.toPx()); drawRoundRect(ink, Offset(x.coerceIn(w / 2, size.width - w / 2) - w / 2, mid - h / 2), Size(w, h), CornerRadius(w)) } }

/** The keys of the Material player: wide shapes of colour. The middle one is a pill at rest and squares up while music plays. */
@Composable internal fun Keys3(focus: FocusRequester, small: Boolean) { val app = LocalApp.current; val player = app.player; val q by player.queue.collectAsState(); val s by player.state.collectAsState(); val set = app.library.data.collectAsState().value.settings; val p = paint; val menu = LocalMenu.current; val tall = if (small) 54.dp else 68.dp
    val round by animateDpAsState(if (s.playing) 22.dp else tall / 2, if (LocalStill.current) snap() else spring(0.6f, 380f), label = "corner")
    @Composable fun RowScope.key(w: Float, icon: ImageVector, name: String, on: Boolean, quiet: Boolean, go: () -> Unit) { val sh = RoundedCornerShape(if (quiet && on) 16.dp else tall / 2); Box(Modifier.weight(w).height(if (quiet) tall * 0.74f else tall).tap(sh, sink = 0.92f) { app.platform.tick(); go() }.semantics { contentDescription = name; if (quiet) selected = on }.clip(sh).background(if (on) p.accent else if (quiet) p.panel else p.tonal), contentAlignment = Alignment.Center) { Ic(icon, if (quiet) 22.dp else 30.dp, if (on) p.onAccent else if (quiet) p.soft else p.onTonal) } }
    Row(Modifier.widthIn(max = 440.dp).fillMaxWidth().focusGroup(), Arrangement.spacedBy(7.dp), Alignment.CenterVertically) {
        if (set.shows("shuffle")) key(0.74f, Icons.Rounded.Shuffle, if (q.shuffled) "Shuffle is on" else "Shuffle", q.shuffled, true) { player.toggleShuffle() }
        key(1f, Icons.Rounded.SkipPrevious, "Previous", false, false) { player.previous() }
        val sh = RoundedCornerShape(round); Box(Modifier.weight(1.62f).height(tall).focusRequester(focus).tap(sh, sink = 0.94f, out = true, hold = { menu(Menu.Controls) }) { app.platform.tick(); player.toggle() }.semantics { contentDescription = if (s.playing) "Pause" else "Play" }.clip(sh).background(p.accent), contentAlignment = Alignment.Center) { if (s.waiting && s.playing) CircularProgressIndicator(Modifier.size(tall * 0.46f), p.onAccent, strokeWidth = 3.dp) else Morph(s.playing, tall * 0.50f, p.onAccent) }
        key(1f, Icons.Rounded.SkipNext, "Next", false, false) { player.next() }
        if (set.shows("repeat")) key(0.74f, if (q.repeat == Repeat.One) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat, "Repeat: ${q.repeat.name.lowercase()}", q.repeat != Repeat.Off, true) { player.cycleRepeat() } } }

/** A small screen in the wallpaper's colours. */
@Composable internal fun MaterialCard(on: Boolean, pick: () -> Unit) { val app = LocalApp.current; val p = paint; val sh = RoundedCornerShape(18.dp); val c = remember(p.dark) { app.platform.wallpaper(p.dark) ?: goldScheme(p.dark) }
    Column(Modifier.width(96.dp).tap(sh, sink = 0.95f, role = Role.RadioButton, label = Themes.MATERIAL_NAME, onClick = pick).semantics { selected = on }.padding(vertical = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Canvas(Modifier.size(92.dp, 128.dp).clip(sh).border(if (on) 2.5.dp else 1.dp, if (on) p.accent else p.line, sh)) { val w = size.width; val h = size.height; drawRect(c.surface)
            drawRoundRect(c.onSurface, Offset(w * .12f, h * .11f), Size(w * .46f, h * .05f), CornerRadius(h)); drawRoundRect(c.primaryContainer, Offset(w * .12f, h * .22f), Size(w * .76f, h * .30f), CornerRadius(w * .16f)); val k = w * .11f
            drawPath((Cookie.createOutline(Size(k * 2, k * 2), layoutDirection, this) as Outline.Generic).path.apply { translate(Offset(w * .5f - k, h * .37f - k)) }, c.primary)
            for (i in 0..1) drawRoundRect(c.surfaceContainerHigh, Offset(w * (.12f + .40f * i), h * .56f), Size(w * .36f, h * .16f), CornerRadius(w * .09f))
            drawRect(c.surfaceContainer, Offset(0f, h * .82f), Size(w, h * .18f)); drawRoundRect(c.secondaryContainer, Offset(w * .12f, h * .865f), Size(w * .24f, h * .08f), CornerRadius(h)); for (i in 0..2) drawCircle(if (i == 0) c.onSecondaryContainer else c.onSurfaceVariant, h * .017f, Offset(w * (.24f + .26f * i), h * .905f)) }
        Spacer(Modifier.height(8.dp)); T(Themes.MATERIAL_NAME, Type.small.copy(fontSize = 13.sp, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Medium), color = if (on) p.text else p.soft); T(if (on) "In use" else "", Type.small.copy(fontSize = 11.5.sp), color = p.accent) } }

/** Rows that can be moved and switched off. */
@Composable private fun Arranger(l: List<Pair<String, String>>, on: (String) -> Boolean, fixed: Set<String>, flip: (String) -> Unit, move: ((Int, Int) -> Unit)?) { val p = paint
    Grouped(radius = 20.dp) { l.forEachIndexed { i, (x, name) -> val lit = on(x); val stays = x in fixed
        Row(Modifier.fillMaxWidth().padding(start = 18.dp, end = 8.dp).height(60.dp), verticalAlignment = Alignment.CenterVertically) { T(name, Type.item, Modifier.weight(1f), if (lit) p.text else p.faint, 2)
            if (move != null) { RoundB(Icons.Rounded.ChevronUp, "Move $name up", 42.dp, 19.dp, if (i > 0) p.soft else p.faint.copy(0.3f)) { if (i > 0) move(i, i - 1) }; RoundB(Icons.Rounded.KeyboardArrowDown, "Move $name down", 42.dp, 19.dp, if (i < l.lastIndex) p.soft else p.faint.copy(0.3f)) { if (i < l.lastIndex) move(i, i + 1) } }
            if (stays) Box(Modifier.size(64.dp, 44.dp), contentAlignment = Alignment.Center) { T("Always", Type.small, color = p.faint) } else Box(Modifier.tap(RoundedCornerShape(16.dp), role = Role.Switch, label = "Show $name") { flip(x) }.semantics { selected = lit }.padding(8.dp)) { Switch(lit) } } } } }
@Composable private fun Headed(title: String, body: @Composable () -> Unit) = Column(Modifier.widthIn(max = 720.dp + side() * 2).fillMaxWidth().padding(horizontal = side(), vertical = 10.dp)) { T(title, Type.small.copy(fontWeight = FontWeight.SemiBold), Modifier.padding(start = 18.dp, bottom = 8.dp).semantics { heading() }, paint.soft); body() }

/** The bar at the foot of the screen: which pages it holds and in what order. The bar itself is in sight and changes along. */
@Composable internal fun BarEditor() { val app = LocalApp.current; val s = app.library.data.collectAsState().value.settings; val names = NavParts.all.toMap(); val l = NavParts.order(s); fun set(f: (Settings) -> Settings) = app.library.settings(f)
    Rows(contentPadding = pads()) { item { PageTop("Navigation bar", sub = "Changes show in the bar below") }
        item { Headed("Tabs") { Arranger(l.map { it to names.getValue(it) }, { it in NavParts.shown(s) }, NavParts.fixed, { x -> val shown = NavParts.shown(s); if (x !in shown && shown.size >= NavParts.MOST) app.say("The bar holds ${NavParts.MOST} tabs. Turn one off first") else set { it.copy(navHidden = if (x in shown) it.navHidden + x else it.navHidden - x) } }) { i, to -> set { it.copy(navOrder = l.toMutableList().apply { add(to, removeAt(i)) }) } } } }
        item { Headed("Style") { Grouped(radius = 20.dp) { Toggle("Labels", "Names under the icons", s.navLabels) { set { it.copy(navLabels = !it.navLabels) } }; Toggle("Hide while scrolling", "The tabs fold away and the song stays", s.navFolds) { set { it.copy(navFolds = !it.navFolds) } } } } }
        item { Box(Modifier.padding(horizontal = side(), vertical = 6.dp)) { Pill("Back to the original", Icons.Rounded.Refresh) { val o = Settings(); set { it.copy(navOrder = o.navOrder, navHidden = o.navHidden, navLabels = o.navLabels, navFolds = o.navFolds) } } } } } }

/** The player in small, as it will look. */
@Composable private fun Sample(s: Settings) { val app = LocalApp.current; val q by app.player.queue.collectAsState(); val t = q.current ?: app.library.data.collectAsState().value.let { it.recent.firstOrNull() ?: it.liked.firstOrNull() } ?: Track("sample", "Your song", listOf(Ref("Artist"))); val sh = RoundedCornerShape(28.dp); val way = remember { Path() }
    Box(Modifier.fillMaxWidth().clip(sh).clearAndSetSemantics { }) { Quiet(tonesOf(t), Modifier.matchParentSize()); OnStage { val p = paint
        Row(Modifier.fillMaxWidth().padding(20.dp), verticalAlignment = Alignment.CenterVertically) { val z = 124.dp; val mine = z * s.coverSize.share
            Box(Modifier.size(z), contentAlignment = Alignment.Center) { if (s.stage == Stage.Cover) Art(t, Modifier.size(mine), shapeOf(coverShape(s), mine).let { x -> if (coverShape(s) == CoverShape.Rounded) RoundedCornerShape(8.dp) else x }, 500) else Art(t, Modifier.size(mine), CircleShape, 500) }
            Spacer(Modifier.width(18.dp)); Column(Modifier.weight(1f)) { Row(verticalAlignment = Alignment.CenterVertically) { Column(Modifier.weight(1f)) { T(t.title, Type.item); T(t.artist, Type.small, color = p.soft) }; if (s.shows("like")) Ic(Icons.Rounded.Favorite, 20.dp, Color(0xFFFF4D6D)) }
                val how = seekOf(true, s); Canvas(Modifier.fillMaxWidth().padding(vertical = 8.dp).height(24.dp)) { val ink = if (p.solid) p.accent else p.text; val rail = p.text.copy(0.22f); val mid = size.height / 2; val at = 0.56f
                    when (how) { Seek.Wave -> ripple(at, 0f, ink, rail, 1f, 0f, 0f, way); Seek.Line -> { drawLine(rail, Offset(0f, mid), Offset(size.width, mid), 3.5.dp.toPx(), StrokeCap.Round); drawLine(ink, Offset(0f, mid), Offset(size.width * at, mid), 3.5.dp.toPx(), StrokeCap.Round); drawCircle(ink, 5.5.dp.toPx(), Offset(size.width * at, mid)) }
                        Seek.Sound -> { val n = (size.width / 5.5.dp.toPx()).toInt(); val g = size.width / n; for (i in 0 until n) { val h = size.height * (0.22f + 0.72f * abs(sin(i * 1.7f) * cos(i * 0.31f))); drawLine(if (i < n * at) ink else rail, Offset((i + 0.5f) * g, mid - h / 2), Offset((i + 0.5f) * g, mid + h / 2), 2.6.dp.toPx(), StrokeCap.Round) } } } }
                Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) { if (s.shows("shuffle")) Ic(Icons.Rounded.Shuffle, 18.dp, p.soft) else Spacer(Modifier.width(18.dp)); Ic(Icons.Rounded.SkipPrevious, 24.dp); Box(Modifier.size(if (p.solid) 56.dp else 38.dp, 38.dp).clip(if (p.solid) RoundedCornerShape(13.dp) else CircleShape).background(if (p.solid) p.accent else p.text), contentAlignment = Alignment.Center) { Ic(Icons.Rounded.Pause, 20.dp, if (p.solid) p.onAccent else p.ground) }; Ic(Icons.Rounded.SkipNext, 24.dp); if (s.shows("repeat")) Ic(Icons.Rounded.Repeat, 18.dp, p.soft) else Spacer(Modifier.width(18.dp)) } } } } } }

/** Everything about the player that can be one's own. */
@Composable internal fun PlayerEditor() { val app = LocalApp.current; val s = app.library.data.collectAsState().value.settings; val p = paint; fun set(f: (Settings) -> Settings) = app.library.settings(f)
    fun flip(x: String) = set { it.copy(playerHidden = if (x in it.playerHidden) it.playerHidden - x else it.playerHidden + x) }
    @Composable fun pick(name: String, l: List<String>, at: Int, go: (Int) -> Unit) = Column(Modifier.padding(horizontal = 18.dp, vertical = 13.dp)) { T(name, Type.item); Spacer(Modifier.height(10.dp)); Segments(l, at, Modifier.fillMaxWidth(), onPick = go) }
    Rows(contentPadding = pads()) { item { PageTop("Customise the player") }
        item { Box(Modifier.widthIn(max = 720.dp + side() * 2).padding(horizontal = side(), vertical = 8.dp)) { Sample(s) } }
        item { Headed("Look") { Grouped(radius = 20.dp) { pick("In the middle", listOf("Cover", "Record", "Orbit"), s.stage.ordinal) { i -> set { it.copy(stage = Stage.entries[i]) } }
            if (s.stage == Stage.Cover) pick("Cover shape", CoverShape.entries.map { it.label }, coverShape(s).ordinal) { i -> set { it.copy(coverShape = CoverShape.entries[i]) } }
            pick("Size", CoverSize.entries.map { it.label }, s.coverSize.ordinal) { i -> set { it.copy(coverSize = CoverSize.entries[i]) } }
            pick("Progress bar", Seek.entries.map { it.label }, seekOf(true, s).ordinal) { i -> set { it.copy(seek = Seek.entries[i]) } } } } }
        item { Headed("Buttons on the player") { Arranger(PlayerParts.full.filter { it.first != "float" || app.platform.floats }, { s.shows(it) }, emptySet(), ::flip, null) } }
        item { Headed("Buttons on the small bar") { Arranger(PlayerParts.mini, { s.shows(it) }, emptySet(), ::flip, null) } }
        item { T("Hidden buttons move to the ⋯ menu. Lyrics and Up next are always a swipe away.", Type.small, Modifier.padding(horizontal = side() + 18.dp, vertical = 4.dp), p.soft, 3) }
        item { Box(Modifier.padding(horizontal = side(), vertical = 6.dp)) { Pill("Back to the original", Icons.Rounded.Refresh) { val o = Settings(); set { it.copy(stage = o.stage, coverShape = null, coverSize = o.coverSize, seek = null, playerHidden = o.playerHidden) } } } } } }
