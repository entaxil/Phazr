package app.phazr.ui

import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.*
import app.phazr.*
import dev.chrisbanes.haze.*
import kotlinx.coroutines.*
import kotlin.math.*

const val MAKER = "Entax"

/** Gold and embers that wander slowly behind the glass. */
@Composable private fun Lights(modifier: Modifier) { val p = paint; val still = LocalStill.current || LocalForm.current == Form.Tv
    val t = if (still) remember { mutableFloatStateOf(0.8f) } else rememberInfiniteTransition(label = "lights").animateFloat(0f, 2 * PI.toFloat(), infiniteRepeatable(tween(26_000, easing = LinearEasing)), label = "lights")
    Canvas(modifier) { drawRect(p.ground); val r = max(size.width, size.height * 0.7f) * 0.52f; val v = t.value; val a = if (p.dark) 0.34f else 0.40f
        fun light(c: Color, x: Float, y: Float, a: Float, k: Float) { val o = Offset(size.width * x, min(size.height, size.width * 1.7f) * y); drawCircle(Brush.radialGradient(0f to c.copy(a), 0.5f to c.copy(a * 0.5f), 1f to c.copy(0f), center = o, radius = r * k), r * k, o) }
        light(Color(0xFFD79A35), 0.28f + 0.12f * cos(v), 0.20f + 0.05f * sin(v), a, 1f); light(Color(0xFF7A3E12), 0.80f + 0.10f * sin(v), 0.40f + 0.08f * cos(v), a, 0.92f); light(Color(0xFF3A2E6B), 0.42f + 0.16f * sin(v + 1.4f), 0.72f + 0.06f * cos(v + 0.6f), a * 0.7f, 0.85f) } }

@Composable
fun AboutView() { val app = LocalApp.current; val p = paint; val haze = rememberHazeState(); val still = LocalStill.current; val low = LocalLow.current
    // Each part rises into place, one after the other.
    val rise = remember { List(2) { Animatable(if (still) 1f else 0f) } }; LaunchedEffect(Unit) { rise.forEachIndexed { i, a -> launch { delay(90L * i); a.animateTo(1f, spring(0.82f, 190f)) } } }
    fun Modifier.rises(i: Int) = graphicsLayer { val v = rise[i].value; alpha = v.coerceIn(0f, 1f); translationY = (1 - v) * 46.dp.toPx() }
    Box(Modifier.fillMaxSize()) { Lights(Modifier.fillMaxSize().hazeSource(haze))
        CompositionLocalProvider(LocalHaze provides haze) { val wide = Modifier.padding(horizontal = side()).widthIn(max = 560.dp).fillMaxWidth()
            @Composable fun mark(s: Dp) = Box(contentAlignment = Alignment.Center) { Canvas(Modifier.size(s)) { val r = size.width * 0.9f; drawCircle(Brush.radialGradient(0.35f to Color(0xFFE9BC5B).copy(0.30f), 1f to Color.Transparent, radius = r), r) }; Logo(s) }
            Rows(Modifier.fillMaxSize(), contentPadding = pads(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
                item { PageTop("About") }
                item { Column(wide.rises(0).glass(RoundedCornerShape(34.dp)).focusable().padding(horizontal = 24.dp, vertical = if (low) 20.dp else 36.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    mark(if (low) 88.dp else 124.dp); Spacer(Modifier.height(20.dp)); Wordmark(Type.hero.copy(fontSize = 42.sp, lineHeight = 48.sp), flows = true); Spacer(Modifier.height(8.dp)); T("Version ${app.platform.version}", Type.small, color = p.soft) } }
                item { Column(wide.rises(1).glass(RoundedCornerShape(34.dp)).focusable().padding(horizontal = 24.dp, vertical = 28.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    val line = if (p.dark) Color(0xFFD79A35) else Color(0xFF93651A); Box(Modifier.width(72.dp).height(1.5.dp).background(Brush.horizontalGradient(listOf(Color.Transparent, line, Color.Transparent)))); Spacer(Modifier.height(18.dp))
                    GoldText("Reimagined by", Type.item.copy(fontWeight = FontWeight.Medium), align = TextAlign.Center); Spacer(Modifier.height(4.dp))
                    GoldText(MAKER, Type.title.copy(fontSize = 34.sp, lineHeight = 42.sp), align = TextAlign.Center, gleam = true); Spacer(Modifier.height(18.dp)); Box(Modifier.width(72.dp).height(1.5.dp).background(Brush.horizontalGradient(listOf(Color.Transparent, line, Color.Transparent)))) } }
                // One quiet line. A touch on it opens the licences, which everyone who is given the app has a right to.
                item { Box(Modifier.rises(1).tap(RoundedCornerShape(12.dp), label = "Based on 1-wave, licences") { app.nav.go(Page.Licences) }.padding(horizontal = 18.dp, vertical = 12.dp)) { T("Based on 1-wave", Type.small, color = p.soft) } }
            } } } }
