package app.phazr

import android.os.Looper
import androidx.media3.test.utils.robolectric.ShadowMediaCodecConfig
import androidx.test.core.app.ApplicationProvider
import app.phazr.audio.*
import app.phazr.data.*
import kotlinx.coroutines.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File
import java.net.ServerSocket
import java.time.Duration

/** A song sounds with its first bytes, while the rest is still on its way. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = android.app.Application::class)
class StartsTest {
    @get:Rule val codecs: ShadowMediaCodecConfig = ShadowMediaCodecConfig.withAllDefaultSupportedCodecs()
    /** Hands out one file, [speed] bytes a second. */
    private class Slow(val body: ByteArray, val speed: Int) { val s = ServerSocket(0); @Volatile var sent = 0L; val url get() = "http://127.0.0.1:${s.localPort}/x?itag=251"
        init { Thread { while (!s.isClosed) { val c = try { s.accept() } catch (_: Exception) { break }; Thread { runCatching { c.use { val r = it.getInputStream().bufferedReader(); while (true) { var range: String? = null; r.readLine() ?: break; while (true) { val l = r.readLine() ?: break; if (l.isEmpty()) break; if (l.startsWith("Range", true)) range = l.substringAfter("bytes=") }
            val a = range!!.substringBefore('-').toInt(); val b = minOf(range.substringAfter('-').toIntOrNull() ?: Int.MAX_VALUE, body.size - 1); val o = it.getOutputStream(); o.write("HTTP/1.1 206 Partial Content\r\nContent-Range: bytes $a-$b/${body.size}\r\nContent-Length: ${b - a + 1}\r\nContent-Type: audio/webm\r\n\r\n".toByteArray()); var p = a; while (p <= b) { val n = minOf(4096, b - p + 1); o.write(body, p, n); o.flush(); p += n; sent += n; Thread.sleep(n * 1000L / speed) } } } } }.start() } }.start() } }
    private fun start(name: String, speed: Int): Pair<Long, Long> { val c = ApplicationProvider.getApplicationContext<android.content.Context>(); val body = javaClass.getResourceAsStream("/$name")!!.readBytes(); val web = Slow(body, speed); val scope = CoroutineScope(Dispatchers.IO + SupervisorJob()); val dir = File(c.cacheDir, "s${System.nanoTime()}"); val cache = SongCache(dir, scope) { 1L shl 30 }
        val e = ExoEngine(c, cache, { it.id }, false); e.listener = object : Engine.Listener { override fun advanced() {}; override fun ended() {}; override fun failed(track: Track, message: String) { println("FAILED $message") }; override fun changed() {}; override fun measured(track: Track, lufs: Double) {} }
        val t0 = System.nanoTime(); fun ms() = (System.nanoTime() - t0) / 1_000_000
        e.load(Playable(Track("abcdefghijk", "Song"), Stream(web.url, "Opus", 140)), 0, true); var first = -1L; var at = 0L; var said = 0L
        while (ms() < 25_000 && first < 0) { shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(10)); Thread.sleep(8); if (e.playing && !e.waiting) { first = ms(); at = web.sent }; if (ms() - said > 1500) { said = ms(); println("  ${ms()} ms waiting=${e.waiting} buffered=${e.bufferedMs} sent=${web.sent} of ${body.size}") } }
        println("START $name speed=$speed after $first ms, $at of ${body.size} bytes, buffered ${e.bufferedMs}"); e.release(); scope.cancel(); web.s.close(); return first to at }
    @Test fun soundsWithTheFirstBytes() { val out = listOf("front.webm", "back.webm", "front.m4a", "back.m4a", "dash.m4a").map { it to start(it, 200_000) }; out.forEach { (n, r) -> println("RESULT $n ${r.first} ms ${r.second} bytes") }; for ((n, r) in out) assertTrue("$n: ${r.first} ms, ${r.second} bytes", r.first in 0..5000 && r.second < 900_000) }
    /** The way from the search: one song and a station behind it. Its length is not known, the address takes 300 ms. */
    @Test fun fromTheSearchItSoundsAtOnce() { val c = ApplicationProvider.getApplicationContext<android.content.Context>(); val body = javaClass.getResourceAsStream("/front.webm")!!.readBytes(); val web = Slow(body, 200_000); val main = CoroutineScope(Dispatchers.Main.immediate + SupervisorJob()); val dir = File(c.cacheDir, "p${System.nanoTime()}"); val cache = SongCache(File(dir, "c"), main) { 1L shl 30 }
        val lib = Library(dir, main); val e = ExoEngine(c, cache, { it.id }, false); val p = Player(e, main, lib, { t, _ -> withContext(Dispatchers.IO) { Thread.sleep(300) }; Stream(web.url, "Opus", 140) }); val t0 = System.nanoTime(); fun ms() = (System.nanoTime() - t0) / 1_000_000
        p.playRadio(Track("abcdefghijk", "Song", listOf(Ref("X"))), "Search"); assertTrue(p.state.value.waiting); var first = -1L; var at = 0L
        while (ms() < 25_000 && first < 0) { shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(10)); Thread.sleep(8); val s = p.state.value; if (s.playing && !s.waiting) { first = ms(); at = web.sent } }
        println("SEARCH $first ms $at of ${body.size} ${p.state.value.error}"); e.release(); main.cancel(); web.s.close(); assertTrue("$first ms, $at bytes", first in 0..5000 && at < 900_000) }
}
