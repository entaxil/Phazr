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

    /** Five liked songs in random order on the real engine. Each runs out by itself, some are skipped: every round holds all five. */
    @Test fun fiveSongsGoRoundOnTheRealEngine() { val c = ApplicationProvider.getApplicationContext<android.content.Context>(); val body = javaClass.getResourceAsStream("/front.webm")!!.readBytes(); val web = Slow(body, 20_000_000); val main = CoroutineScope(Dispatchers.Main.immediate + SupervisorJob()); val dir = File(c.cacheDir, "r${System.nanoTime()}"); val cache = SongCache(File(dir, "c"), main) { 1L shl 30 }
        val lib = Library(dir, main); val e = ExoEngine(c, cache, { it.id }, false); val p = Player(e, main, lib, { _, _ -> Stream(web.url, "Opus", 140) }); val heard = StringBuilder(); fun turn(n: Int = 1) = repeat(n) { shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(20)); Thread.sleep(2) }
        p.play("ABCDE".mapIndexed { i, x -> Track("realsong00$i", "Song $x", listOf(Ref("Singer $x"))) }, 0, "Liked songs", shuffle = true); var at = -1L
        while (heard.length < 25) { var n = 0; while (!(p.state.value.playing && !p.state.value.waiting && p.durationMs > 0) && n++ < 1500) turn(); assertTrue("song ${heard.length} sounds: ${p.state.value}", n < 1500); val id = p.queue.value.current!!.id; heard.append("ABCDE"[id.last().digitToInt()]); val place = p.queue.value.index; val size = p.queue.value.tracks.size
            if (heard.length % 4 == 0) { turn(20); p.next() } else { p.seek(p.durationMs - 900); n = 0; while (p.queue.value.current!!.id == id && n++ < 1500) turn(); assertTrue("song ${heard.length} hands over ($place of $size): ${p.state.value}", n < 1500) } }
        println("REAL " + heard.chunked(5).joinToString(" ")); heard.chunked(5).forEach { assertEquals("$heard", 5, it.toSet().size) }; e.release(); main.cancel(); web.s.close() }

    /** The next song comes in at its own place while this one still sounds, once, and the needle goes on from there. Another is tasted in between and gives the song back where it was. */
    @Test fun blendsAndTastesOnTheRealEngine() { val c = ApplicationProvider.getApplicationContext<android.content.Context>(); val body = javaClass.getResourceAsStream("/front.webm")!!.readBytes(); val web = Slow(body, 20_000_000); val main = CoroutineScope(Dispatchers.Main.immediate + SupervisorJob()); val cache = SongCache(File(c.cacheDir, "b${System.nanoTime()}"), main) { 1L shl 30 }
        val e = ExoEngine(c, cache, { it.id }, false); var over = 0; val wrong = ArrayList<String>(); e.listener = object : Engine.Listener { override fun advanced() { over++ }; override fun ended() { wrong += "ended" }; override fun failed(track: Track, message: String) { wrong += message }; override fun changed() {}; override fun measured(track: Track, lufs: Double) {} }
        fun turn(n: Int) = repeat(n) { shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(20)); Thread.sleep(2) }
        fun s(id: String) = Playable(Track(id, id), Stream(web.url + "&s=$id", "Opus", 140))
        e.load(s("songaaaaaaa"), 0, true); var n = 0; while ((e.waiting || e.durationMs == 0L) && n++ < 1500) turn(1); e.seek(30_000); turn(30); assertTrue(e.playing)
        // The clock of this phone stands still: one goes to a place by hand.
        e.hush(true); e.taste(s("songccccccc"), 60_000); turn(80); assertTrue("still the song that plays", e.playing); assertTrue("held: ${e.positionMs}", e.positionMs in 29_900L..30_400L); assertEquals(0, over); e.taste(null); e.hush(false); turn(30); assertTrue("back in its place: ${e.positionMs}", e.positionMs in 29_900L..30_600L); assertTrue(e.playing)
        e.next(s("songbbbbbbb")); e.blend(Blend(50_000, 7_000, 1200)); turn(60); e.seek(45_000); turn(40); assertEquals("not too early", 0, over); e.seek(50_150); n = 0; while (over == 0 && n++ < 1500) turn(1); assertEquals(1, over); assertTrue("comes in at its place: ${e.positionMs}", e.positionMs in 6_900L..8_500L); turn(120); assertEquals("only once", 1, over); assertTrue(e.playing); assertTrue("${e.positionMs}", e.positionMs in 6_900L..11_000L)
        // Past the place by hand: the blend is dropped, and nothing jumps.
        e.next(s("songaaaaaaa")); e.blend(Blend(20_000, 3_000, 1200)); turn(40); e.seek(40_000); turn(80); assertEquals("a jump past the place", 1, over); assertTrue("${e.positionMs}", e.positionMs in 39_900L..41_000L); assertTrue("$wrong", wrong.isEmpty()); println("BLEND ok"); e.release(); main.cancel(); web.s.close() }
}
