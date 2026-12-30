package app.phazr.ui

import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.unit.*
import app.phazr.data.*
import kotlin.math.*

/** What a cover is drawn from when a song has none: its names, so that it always looks the same. */
val Track.seed: String? get() = if (live) null else "$title|$artist"
private fun numbers(seed: String): Long { var h = 1125899906842597L; for (c in seed.lowercase()) h = 31 * h + c.code; h = h xor (h ushr 33); h *= -0xae502812aa7333L; return (h xor (h ushr 33)) and Long.MAX_VALUE }
private class Made(seed: String) { private var n = numbers(seed); fun next(k: Int): Int { n = n * 6364136223846793005L + 1442695040888963407L; return ((n ushr 33) % k).toInt().absoluteValue }
    val hue = next(360).toFloat(); val turn = 28f + next(60); val kind = next(4); val a = Color.hsl(hue, 0.52f, 0.46f); val b = Color.hsl((hue + turn) % 360, 0.58f, 0.17f); val c = Color.hsl((hue + 360 - turn) % 360, 0.62f, 0.66f) }
/** The colours of a drawn cover, for the page around it. */
fun madeTones(seed: String): Tones { val m = Made(seed); return Tones(Color.hsl(m.hue, 0.45f, 0.10f), Color.hsl(m.hue, 0.60f, 0.55f), Color.hsl((m.hue + m.turn) % 360, 0.55f, 0.46f), Color.hsl(m.hue, 0.65f, 0.70f)) }
/** Two tones, and one of four quiet figures on them. */
fun DrawScope.drawn(seed: String) { val m = Made(seed); val w = size.width; val h = size.height; val u = min(w, h)
    drawRect(Brush.linearGradient(listOf(m.a, m.b), Offset.Zero, Offset(w, h))); val x = 0.25f + m.next(50) / 100f; val y = 0.25f + m.next(50) / 100f; val o = Offset(w * x, h * y)
    clipRect { when (m.kind) {
        0 -> for (i in 7 downTo 1) drawCircle(m.c.copy(0.07f + 0.012f * (7 - i)), u * 0.13f * i, o)
        1 -> { val turn = m.next(100) / 100f * 2 * PI.toFloat(); for (i in 0..5) { val p = Path(); val base = h * (0.34f + i * 0.12f); p.moveTo(0f, h); p.lineTo(0f, base); var k = 0f; while (k <= 1.001f) { p.lineTo(w * k, base + u * 0.055f * sin(k * 5.2f + turn + i * 0.85f)); k += 0.04f }; p.lineTo(w, h); p.close(); drawPath(p, if (i % 2 == 0) m.c.copy(0.11f) else m.b.copy(0.22f)) } }
        2 -> { drawCircle(Brush.linearGradient(listOf(m.c.copy(0.85f), m.c.copy(0.10f)), Offset(o.x, o.y - u * 0.3f), Offset(o.x, o.y + u * 0.3f)), u * 0.29f, o); drawCircle(m.b.copy(0.35f), u * 0.20f, Offset(w - o.x, h - o.y)) }
        else -> { val lean = u * (0.25f + m.next(35) / 100f); val n = 9; for (i in -4..n) { val at = w * i / (n - 2f); val p = Path().apply { moveTo(at, 0f); lineTo(at + w * 0.055f, 0f); lineTo(at + w * 0.055f - lean + lean * 2, h); lineTo(at + lean, h); close() }; drawPath(p, m.c.copy(0.06f + 0.05f * ((i + 4) % 4))) } }
    } }
    drawRect(Brush.verticalGradient(0f to Color.White.copy(0.08f), 0.4f to Color.Transparent, 1f to Color.Black.copy(0.26f))) }
/** The same as a picture, for what lies outside the app: the notification, the lock screen, the widget. */
fun drawnCover(seed: String, px: Int): ImageBitmap { val b = ImageBitmap(px, px); CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(b), Size(px.toFloat(), px.toFloat())) { drawn(seed) }; return b }
