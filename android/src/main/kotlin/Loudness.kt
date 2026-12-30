package app.phazr

import android.content.Context
import android.media.*
import android.net.Uri
import app.phazr.audio.Blend
import java.io.File
import java.nio.ByteOrder
import kotlin.math.*

/** How loud a stretch of a song is, moment by moment. Decoded on the side, as fast as the phone can; nothing of it is heard. */
internal object Loudness {
    /** [from] and [ms] in milliseconds; [Blend.RATE] readings a second in dB. Shorter than asked for when the song ends before. */
    fun read(c: Context, where: Any, from: Long, ms: Long): FloatArray? {
        val x = MediaExtractor(); var codec: MediaCodec? = null
        try {
            when { where is File -> x.setDataSource(where.path); where is String && (where.startsWith("content:") || where.startsWith("file:")) -> x.setDataSource(c, Uri.parse(where), null); where is String && where.startsWith("/") -> x.setDataSource(where); else -> return null }
            val i = (0 until x.trackCount).firstOrNull { x.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true } ?: return null
            x.selectTrack(i); val f = x.getTrackFormat(i); val d = MediaCodec.createDecoderByType(f.getString(MediaFormat.KEY_MIME)!!).also { codec = it }; d.configure(f, null, null, 0); d.start()
            x.seekTo(from * 1000, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
            val n = (ms * Blend.RATE / 1000).toInt(); val sum = DoubleArray(n); val many = IntArray(n); var last = -1; val info = MediaCodec.BufferInfo(); var fed = false; var rate = f.getInteger(MediaFormat.KEY_SAMPLE_RATE); var ways = f.getInteger(MediaFormat.KEY_CHANNEL_COUNT); var float = false; val until = System.nanoTime() + 12_000_000_000L
            while (System.nanoTime() < until) {
                if (!fed) { val k = d.dequeueInputBuffer(4000); if (k >= 0) { val b = d.getInputBuffer(k)!!; val got = x.readSampleData(b, 0); if (got < 0 || x.sampleTime > (from + ms) * 1000 + 200_000) { d.queueInputBuffer(k, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM); fed = true } else { d.queueInputBuffer(k, 0, got, x.sampleTime, 0); x.advance() } } }
                val k = d.dequeueOutputBuffer(info, 4000)
                if (k == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) { val o = d.outputFormat; rate = o.getInteger(MediaFormat.KEY_SAMPLE_RATE); ways = o.getInteger(MediaFormat.KEY_CHANNEL_COUNT); float = o.containsKey(MediaFormat.KEY_PCM_ENCODING) && o.getInteger(MediaFormat.KEY_PCM_ENCODING) == AudioFormat.ENCODING_PCM_FLOAT }
                if (k < 0) continue
                if (info.size > 0) { val b = d.getOutputBuffer(k)!!.order(ByteOrder.nativeOrder()); b.position(info.offset); b.limit(info.offset + info.size); val t0 = info.presentationTimeUs - from * 1000; val frame = ways * if (float) 4 else 2; val count = info.size / frame
                    // Every fourth sample tells enough.
                    var s = 0; while (s < count) { val at = t0 + s * 1_000_000L / rate; if (at >= 0) { val w = (at * Blend.RATE / 1_000_000).toInt(); if (w < n) { val p = info.offset + s * frame; val v = if (float) b.getFloat(p).toDouble() else b.getShort(p) / 32768.0; sum[w] += v * v; many[w]++; if (w > last) last = w } }; s += 4 } }
                val end = info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0; d.releaseOutputBuffer(k, false); if (end) break
            }
            return if (last < 0) null else FloatArray(last + 1) { if (many[it] == 0) -90f else (10 * log10(sum[it] / many[it] + 1e-9)).toFloat() }
        } finally { runCatching { codec?.stop() }; runCatching { codec?.release() }; x.release() }
    }
}
