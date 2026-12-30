package app.phazr.ui

import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.vector.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import app.phazr.*
import app.phazr.data.*
import kotlinx.coroutines.*
import kotlin.math.*

/** What the hand can do with a row of a song: nothing beyond a touch, choose several, or push it aside as well. */
enum class Hands { Touch, Pick, Swipe }
val LocalHands = compositionLocalOf { Hands.Touch }

/** Pushed to the right a song plays next, to the left it is liked; past the mark it takes on colour, and let go before that nothing happens. */
@Composable internal fun Modifier.aside(t: Track): Modifier { val app = LocalApp.current; val p = paint; val sc = rememberCoroutineScope(); val x = remember(t.id) { Animatable(0f) }; val next = rememberVectorPainter(Icons.AutoMirrored.Rounded.PlaylistPlay); val heart = rememberVectorPainter(Icons.Rounded.Favorite); val still = LocalStill.current
    val red = Color(0xFFFF4D6D); val sh = 16.dp
    return drawBehind { val v = x.value; if (abs(v) < 1f) return@drawBehind; val mark = 84.dp.toPx(); val full = (abs(v) / mark).coerceIn(0f, 1f); val c = if (v > 0) p.accent else red; val on = abs(v) >= mark; val pad = 8.dp.toPx()
        val w = abs(v) + 12.dp.toPx(); drawRoundRect(c.copy(if (on) 0.95f else 0.16f + 0.24f * full), Offset(if (v > 0) pad else size.width - pad - w, 2.dp.toPx()), Size(w, size.height - 4.dp.toPx()), CornerRadius(sh.toPx()))
        val z = 24.dp.toPx(); translate(if (v > 0) pad + 20.dp.toPx() else size.width - pad - 20.dp.toPx() - z, (size.height - z) / 2) { with(if (v > 0) next else heart) { draw(Size(z, z), alpha = full, colorFilter = ColorFilter.tint(if (!on) c else if (v > 0) p.onAccent else Color.White)) } } }
        .pointerInput(t.id) { val mark = 84.dp.toPx(); var sum = 0f; var past = false
            detectHorizontalDragGestures(onDragStart = { sum = 0f; past = false }, onDragCancel = { sc.launch { x.animateTo(0f) } }, onDragEnd = {
                if (abs(sum) >= mark) { if (sum > 0) { app.player.playNext(listOf(t)); app.say("Plays next") } else { val had = app.library.isLiked(t.id); app.like(t); app.say(if (had) "Removed from liked songs" else "Liked") } }
                sc.launch { if (still) x.snapTo(0f) else x.animateTo(0f, spring(0.8f, 500f)) } }) { c, d -> c.consume(); sum += d; val now = abs(sum) >= mark; if (now != past) { past = now; app.platform.tick() }
                // Beyond the mark the row follows ever less willingly.
                val v = if (abs(sum) <= mark) sum else sign(sum) * (mark + (abs(sum) - mark) * 0.25f); sc.launch { x.snapTo(v) } } }
        .graphicsLayer { translationX = x.value } }

/** A page tells which songs it shows, so that all of them can be chosen, and where they stand. */
@Composable internal fun Picked(all: List<Track>, from: String? = null) { val app = LocalApp.current; SideEffect { app.pick.page(all, from) }; val first = remember(all) { all.take(3) }; LaunchedEffect(first.map { it.id }) { app.warm.songs(first) } }

/** Takes the place of the dock while songs are chosen. */
@Composable internal fun PickBar(app: Phazr, foot: Dp) { val p = paint; val menu = LocalMenu.current; val pick = app.pick; val n = pick.l.size; val sh = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp); OnBack(true) { pick.clear() }
    Column(Modifier.fillMaxWidth().glass(sh, strong = true, lift = 10.dp).pointerInput(Unit) { detectTapGestures { } }.padding(bottom = foot), horizontalAlignment = Alignment.CenterHorizontally) { Column(Modifier.widthIn(max = 620.dp).fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().height(54.dp).padding(start = 8.dp, end = 12.dp), verticalAlignment = Alignment.CenterVertically) { RoundB(Icons.Rounded.Close, "End the selection", 44.dp, 22.dp) { pick.clear() }; T(if (n == 1) "1 selected" else "$n selected", Type.item.copy(fontWeight = FontWeight.SemiBold), Modifier.weight(1f).padding(start = 6.dp)); if (n < pick.all.size) Pill("Select all") { pick.everything() } }
        Row(Modifier.fillMaxWidth().height(68.dp).padding(horizontal = 6.dp)) {
            @Composable fun key(name: String, icon: ImageVector, c: Color = p.text, go: () -> Unit) = Column(Modifier.weight(1f).fillMaxHeight().tap(RoundedCornerShape(16.dp), sink = 0.94f, label = name, onClick = go).semantics(true) { contentDescription = name }, Arrangement.Center, Alignment.CenterHorizontally) { Ic(icon, 23.dp, c); Spacer(Modifier.height(5.dp)); T(name, Type.tag.copy(letterSpacing = 0.sp, fontSize = 11.5.sp, lineHeight = 15.sp), color = p.soft) }
            key("Play", Icons.Rounded.PlayArrow) { app.player.play(pick.take(), 0, "Selection") }; key("Next", Icons.AutoMirrored.Rounded.PlaylistPlay) { app.player.playNext(pick.take()); app.say("Plays next") }
            key("Add to", Icons.AutoMirrored.Rounded.PlaylistAdd) { menu(Menu.Add(pick.take())) }; key("Like", Icons.Rounded.FavoriteBorder) { pick.like() }; key("Download", Icons.Rounded.Download) { app.downloads.add(pick.take()) }
            if (pick.removes) key("Remove", Icons.Rounded.DeleteOutline, Color(0xFFFF4D6D)) { if (n == 1) pick.remove() else menu(Menu.Ask("Remove $n songs?", if (pick.from == "downloads") "Their files are deleted from this device." else "They leave this list. The songs themselves stay available.", "Remove") { pick.remove() }) } } } } }

/** Without a network a list shows what will sound, and says so. */
internal class Reach(val l: List<Track>, val note: (@Composable () -> Unit)?)
@Composable internal fun reach(l: List<Track>): Reach { val app = LocalApp.current; val p = paint; val off = app.offline; var all by remember(off) { mutableStateOf(false) }
    val here by produceState<Set<String>?>(null, off, l) { value = if (off) withContext(Dispatchers.IO) { l.filter { app.streams.here(it) }.mapTo(HashSet()) { it.id } } else null }; val h = here
    if (!off || h == null || l.isEmpty()) return Reach(l, null); val x = remember(l, h) { l.filter { it.id in h } }; if (x.size == l.size) return Reach(l, null)
    return Reach(if (all) l else x) { Row(Modifier.fillMaxWidth().padding(horizontal = side(), vertical = 6.dp).raisedCard(RoundedCornerShape(14.dp)).padding(start = 14.dp, end = 8.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) { Ic(Icons.Rounded.CloudOff, 19.dp, p.soft); T(if (all) "No signal. Most of these won't play" else "No signal. ${x.size} of ${l.size} songs will play", Type.small, Modifier.weight(1f).padding(horizontal = 12.dp, vertical = 8.dp), p.soft, 2); Pill(if (all) "Show playable" else "Show all") { all = !all } } } }

/** Home without a network. */
@Composable internal fun OfflineCard() { val app = LocalApp.current; val p = paint; val d by app.library.data.collectAsState(); val sh = RoundedCornerShape(18.dp)
    val kept by produceState(emptyList<Track>(), d.downloads, d.liked, d.recent) { value = withContext(Dispatchers.IO) { (d.recent + d.liked + d.downloads.values.map { it.track }).distinctBy { it.id }.filter { app.streams.here(it) } } }
    Column(Modifier.padding(horizontal = side()).widthIn(max = 840.dp).fillMaxWidth().raisedCard(sh).padding(18.dp)) { Row(verticalAlignment = Alignment.CenterVertically) { Lens(Icons.Rounded.CloudOff, 42.dp); Spacer(Modifier.width(14.dp)); Column(Modifier.weight(1f)) { T("You're offline", Type.head.copy(fontSize = 19.sp)); T(if (kept.isEmpty()) "Nothing is on this device yet" else "${songs(kept.size)} will play without a signal", Type.small, color = p.soft, lines = 2) } }
        if (kept.isNotEmpty()) { Spacer(Modifier.height(14.dp)); Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { Pill("Shuffle them", Icons.Rounded.Shuffle, true) { app.player.play(kept, 0, "Offline", shuffle = true) }; Pill("Downloads", Icons.Rounded.Download) { app.nav.go(Page.Mine2("downloads")) } } } } }

/** The lists that make themselves, side by side. */
@Composable internal fun MadeForYou() { val app = LocalApp.current; val d by app.library.data.collectAsState(); val h by app.library.history.collectAsState(); val p = paint
    val l by produceState(emptyList<Triple<String, String, List<Track>>>(), h.size / 5, d.liked.size, d.hidden.size) { value = withContext(Dispatchers.Default) { Smart.all.mapNotNull { (id, name) -> Smart.list(id, d, h).takeIf { it.size >= 5 }?.let { Triple(id, name, it) } } } }
    if (l.isEmpty()) return; val st = androidx.compose.foundation.lazy.rememberLazyListState()
    Column(Modifier.padding(top = 12.dp, bottom = 12.dp)) { T("Made for you", Type.small.copy(fontWeight = FontWeight.SemiBold), Modifier.padding(horizontal = side()).padding(bottom = 10.dp).semantics { heading() }, p.soft); androidx.compose.foundation.lazy.LazyRow(Modifier.grab(st, true), st, contentPadding = PaddingValues(horizontal = side()), horizontalArrangement = Arrangement.spacedBy(12.dp)) { items(l.size, key = { l[it].first }) { i -> val (id, name, x) = l[i]; val sh = RoundedCornerShape(12.dp)
        Column(Modifier.width(118.dp).tap(sh, label = name) { app.nav.go(Page.Mine2("smart:$id")) }) { Cover(Playlist(id, name, x), 118.dp, sh); Spacer(Modifier.height(7.dp)); T(name, Type.item.copy(fontSize = 14.sp, lineHeight = 18.sp)); T(songs(x.size), Type.small.copy(fontSize = 12.5.sp, lineHeight = 16.sp), color = p.soft) } } } } }

/** Offers the problem report; nothing is sent that the user doesn't send. */
internal fun reportMenu(app: Phazr): Menu.Quick { fun text() = app.report()
    return Menu.Quick("Problem report", "The app and device, a few settings, and the latest errors with the songs they came from. No passwords or sign-ins.", acts = listOfNotNull(if (app.platform.form == Form.Phone) QuickAct(Icons.Rounded.IosShare, "Send it") { app.platform.share("Phazr problem report", text()) } else null,
        QuickAct(Icons.Rounded.Save, "Save as a file") { app.platform.saveText("Phazr problem report.txt", text()) { app.say(if (it) "Report saved" else "Not saved") } }, QuickAct(Icons.Rounded.ContentCopy, "Copy the text") { app.platform.copy(text()); app.say("Copied") })) }
