package app.phazr.audio

import kotlin.math.*

/** From where in the song that ends, into where of the one that begins, and for how long both are heard. */
data class Blend(val outAt: Long, val inAt: Long, val ms: Long) {
    companion object {
        /** How many loudness readings a second (in dB) a shape has. */
        const val RATE = 50
        private const val STEP = 1000L / RATE
        private fun high(a: FloatArray, from: Int = 0, to: Int = a.size): Float { val s = a.copyOfRange(from, to).also { it.sort() }; return if (s.isEmpty()) -90f else s[(s.size * 0.8f).toInt().coerceAtMost(s.size - 1)] }
        private fun smooth(a: FloatArray, w: Int): FloatArray { val out = FloatArray(a.size); var sum = 0f; for (i in a.indices) { sum += a[i]; if (i >= w) sum -= a[i - w]; out[i] = sum / min(i + 1, w) }; return out }

        /** [tail] is the end of the song that plays, from [tailAt] on; [head] the beginning of the next one. Null when there is nothing to work with, such as silence. */
        fun plan(tail: FloatArray, tailAt: Long, head: FloatArray): Blend? {
            if (tail.size < 10 * RATE || head.size < 5 * RATE) return null
            val loud = high(tail); val loud2 = high(head); if (loud < -55f || loud2 < -55f) return null
            // Where the last sound dies, and where the song still has its full body.
            val end = tail.indexOfLast { it > max(loud - 30f, -58f) }; val soft = smooth(tail, RATE); val body = soft.indexOfLast { it > loud - 8f }.let { if (it < 0) end else it }
            val start = head.indexOfFirst { it > max(loud2 - 30f, -58f) }; if (end < 5 * RATE || start < 0 || start > head.size - 3 * RATE) return null
            // Smoothed from behind, a level shows half a second late.
            val soft2 = smooth(head, RATE); val full = soft2.withIndex().firstOrNull { it.index >= start + RATE / 2 && it.value > loud2 - 8f }?.index ?: (start + RATE)
            val fades = (end - body).coerceAtLeast(0) * STEP; val intro = (full - RATE / 2 - start).coerceAtLeast(0) * STEP
            val ms = max(2500L, max(fades.takeIf { it > 1500 } ?: 0L, intro.takeIf { it > 1500 } ?: 0L)).coerceAtMost(8000L)
            // A song that fades is left as it begins to fade; one that ends at once overlaps with its last seconds.
            var out = if (fades > 1500) min(body, end - (ms / STEP).toInt() / 2) else end - (ms / STEP).toInt(); out = out.coerceIn(2 * RATE, tail.size - 1)
            // Beat upon beat, where both have a clear one of nearly the same length.
            val a = beat(tail.copyOfRange((out - 9 * RATE).coerceAtLeast(0), out)); val b = beat(head.copyOfRange(start, min(head.size, start + 10 * RATE)))
            if (a != null && b != null && abs(a.first / b.first - 1f) < 0.03f) { val from = (out - 9 * RATE).coerceAtLeast(0); val first = b.second; val k = floor((out + first - from - a.second) / a.first); val on = from + a.second + k * a.first; out = (on - first).roundToInt().coerceIn(2 * RATE, tail.size - 1) }
            return Blend(tailAt + out * STEP, start * STEP, ms)
        }

        /** The length of a beat and where the first one falls, both in readings; null when there is no clear one. */
        fun beat(a: FloatArray): Pair<Float, Float>? { if (a.size < 5 * RATE) return null
            val rise = FloatArray(a.size) { i -> if (i == 0) 0f else (a[i] - a[i - 1]).coerceIn(0f, 18f) }; val mean = rise.average().toFloat(); for (i in rise.indices) rise[i] -= mean
            val whole = rise.fold(0f) { s, x -> s + x * x } / rise.size; if (whole < 0.05f) return null
            fun like(lag: Int): Float { var s = 0f; for (i in lag until rise.size) s += rise[i] * rise[i - lag]; return s / (rise.size - lag) / whole }
            val low = (60f / 175 * RATE).toInt(); val top = (60f / 68 * RATE).toInt(); val best = (low..top).maxByOrNull { like(it) } ?: return null; val v = like(best); if (v < 0.22f) return null
            val x = like(best - 1); val y = like(best + 1); val d = x - 2 * v + y; val len = best + if (abs(d) < 1e-6f) 0f else (0.5f * (x - y) / d).coerceIn(-0.5f, 0.5f)
            val at = (0 until best).maxByOrNull { p -> var s = 0f; var i = p.toFloat(); while (i.roundToInt() < rise.size) { s += rise[i.roundToInt()]; i += len }; s } ?: return null
            return len to at.toFloat() }

        /** How much a stretch of music pushes, 0 to 1: how loud it is throughout, and how often something strikes. */
        fun energy(a: FloatArray): Float { if (a.size < 2 * RATE) return 0.5f; val loud = high(a); if (loud < -60f) return 0.1f; val mid = a.copyOf().also { it.sort() }[a.size / 2]
            var hits = 0; var wait = 0; for (i in 2 until a.size) { if (wait > 0) wait-- else if (a[i] - a[i - 2] > 4.5f && a[i] > loud - 14f) { hits++; wait = 6 } }; val often = hits * RATE / a.size.toFloat()
            return (0.55f * ((mid + 30f) / 20f).coerceIn(0f, 1f) + 0.45f * (often / 3.2f).coerceIn(0f, 1f)).coerceIn(0f, 1f) }
    }
}
