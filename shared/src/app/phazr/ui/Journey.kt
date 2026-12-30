package app.phazr.ui

import androidx.compose.animation.core.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.*
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.*
import app.phazr.*
import app.phazr.data.*
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.roundToInt

/** How long the colours of one song take to become those of the next, everywhere. */
const val MELT = 900

/** A cover that is touched travels to its place on the page that opens, and back again when that page is left. Only its layer moves: nothing is measured or loaded anew on the way. */
class Journey {
    /** One place a cover can rest in. */
    class Stop(val id: String) { var at: LayoutCoordinates? = null; var last: Rect? = null; var look: @Composable () -> Unit = {} }
    private class Leg(val id: String, val from: Rect, val home: Rect?, /** The large cover itself, for the way back: small, its corners stay fine. */ val look: (@Composable () -> Unit)? = null) { val since = System.nanoTime(); val fresh get() = System.nanoTime() - since < 600_000_000L }
    class Ride(val stop: Stop, val from: Rect, val look: (@Composable () -> Unit)? = null) { val way = Animatable(0f) }
    var ground: LayoutCoordinates? = null
    var ride by mutableStateOf<Ride?>(null)
    private var leg: Leg? = null; private val homes = LinkedHashMap<String, Rect>()
    /** The large cover of the page that is open. */
    var large: Stop? = null

    fun rect(s: Stop): Rect? { val g = ground?.takeIf { it.isAttached }; val a = s.at?.takeIf { it.isAttached }; if (g != null && a != null) s.last = g.localBoundingBoxOf(a, clipBounds = false); return s.last }
    fun leave(s: Stop) { val r = rect(s) ?: return; if (r.width < 1f) return; if (homes.size > 40) homes.remove(homes.keys.first()); homes[s.id] = r; leg = Leg(s.id, r, null) }
    /** The page that has just opened asks whether its cover is on the way. */
    fun arrive(s: Stop): Boolean { large = s; val l = leg ?: return false; if (l.home != null || l.id != s.id || !l.fresh) return false; leg = null; ride = Ride(s, l.from); return true }
    /** The open page is left: its cover sets off for where it came from, if it is still in sight. */
    fun back() { val s = large ?: return; large = null; leg = null; val home = homes[s.id] ?: return; val r = rect(s) ?: return; val g = ground?.takeIf { it.isAttached } ?: return; if (r.width < 1f || r.bottom < r.height * 0.5f || r.top > g.size.height) return; leg = Leg(s.id, r, home, s.look) }
    /** A small cover has found its place: is it the one that was touched? The page may still be sliding in, so the place is only roughly the same. */
    fun placed(s: Stop, near: Float) { val l = leg ?: return; val h = l.home ?: return; if (l.id != s.id) return; if (!l.fresh) { leg = null; return }; val r = rect(s) ?: return; if (abs(r.left - h.left) < near && abs(r.top - h.top) < near) { leg = null; ride = Ride(s, l.from, l.look) } }
}
val LocalJourney = staticCompositionLocalOf<Journey?> { null }

/** A small cover in a list or on a shelf, with the way to set off from it. */
@Composable fun rememberStop(id: String): Journey.Stop = remember(id) { Journey.Stop(id) }
@Composable fun Resting(s: Journey.Stop, large: Boolean = false, content: @Composable () -> Unit) {
    val j = LocalJourney.current ?: return content(); val near = with(LocalDensity.current) { 48.dp.toPx() }; s.look = content
    if (large) { remember(s) { j.arrive(s) }; DisposableEffect(s) { onDispose { if (j.large === s) j.large = null } } }
    Box(Modifier.onGloballyPositioned { s.at = it; if (!large) j.placed(s, near) }.graphicsLayer { alpha = if (j.ride?.stop === s) 0f else 1f }) { content() }
}
/** Draws the cover that is under way, over the pages and under the bars. */
@Composable fun Travelling(j: Journey) { val r = j.ride ?: return
    LaunchedEffect(r) { withFrameNanos { }; r.way.animateTo(1f, spring(0.88f, 300f, 0.002f)); if (j.ride === r) j.ride = null }
    key(r) { Box(Modifier.layout { m, _ -> val z = if (r.look != null) IntSize(r.from.width.roundToInt(), r.from.height.roundToInt()) else r.stop.at?.takeIf { it.isAttached }?.size ?: r.stop.last?.let { IntSize(it.width.toInt(), it.height.toInt()) } ?: IntSize.Zero
        val p = m.measure(Constraints.fixed(z.width, z.height)); layout(0, 0) { p.placeWithLayer(0, 0) { val k = r.way.value; val to = j.rect(r.stop); if (to == null || z.width == 0) alpha = 0f else { transformOrigin = TransformOrigin(0f, 0f); val w = r.from.width + (to.width - r.from.width) * k
            scaleX = w / z.width; scaleY = scaleX; translationX = r.from.left + (to.left - r.from.left) * k; translationY = r.from.top + (to.top - r.from.top) * k } } } }) { (r.look ?: r.stop.look)() } }
}

/** A name for every row that stays with its song when the list changes, also where a song stands in it twice. */
fun rowKeys(ids: List<String>): List<String> { val n = HashMap<String, Int>(); return ids.map { val c = (n[it] ?: 0) + 1; n[it] = c; if (c == 1) "row:$it" else "row:$it#$c" } }
@Composable fun rememberKeys(l: List<Track>): List<String> = remember(l) { rowKeys(l.map { it.id }) }
/** Rows make room and close up instead of jumping. */
@Composable fun LazyItemScope.glides(): Modifier = if (LocalStill.current || LocalForm.current == Form.Tv) Modifier else Modifier.animateItem(tween(180), spring(0.92f, 420f, IntOffset.VisibilityThreshold), tween(110))

/** On the cover of the song that plays: bars that dance, or a ring for as long as its sound is on the way. */
@Composable fun NowSign(size: Dp = 18.dp, color: Color = Color.White) { val s by LocalApp.current.player.state.collectAsState(); val busy = s.waiting && s.playing; var ring by remember { mutableStateOf(false) }
    // A song that is ready starts within a blink; a ring would only flash.
    LaunchedEffect(busy) { if (busy) delay(90); ring = busy }
    if (!ring) Dancing(size, color) else if (LocalStill.current) CircularProgressIndicator({ 0.3f }, Modifier.size(size + 2.dp), color, 2.5.dp) else CircularProgressIndicator(Modifier.size(size + 2.dp), color, 2.5.dp) }
