package app.phazr

import app.phazr.audio.*
import app.phazr.data.*
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.net.InetSocketAddress

/** Music on the move: dead spots, another network in the middle of a song, and the next songs already here. */
class SignalTest {
    private val data = ByteArray(1_600_000).also { java.util.Random(5).nextBytes(it) }
    private val log = java.util.Collections.synchronizedList(ArrayList<String>())
    @Volatile private var dead = false; @Volatile private var old = false
    private fun server(port: Int = 0) = HttpServer.create(InetSocketAddress("127.0.0.1", port), 0).also { s -> s.executor = java.util.concurrent.Executors.newCachedThreadPool()
        s.createContext("/") { x -> val path = x.requestURI.path; log += path; if (old && path.startsWith("/old")) { x.sendResponseHeaders(403, -1); x.close(); return@createContext }
            val m = Regex("bytes=(\\d+)-(\\d*)").find(x.requestHeaders.getFirst("Range").orEmpty())!!; val from = m.groupValues[1].toInt(); val to = (m.groupValues[2].toIntOrNull() ?: data.lastIndex).coerceAtMost(data.lastIndex)
            x.responseHeaders.add("Content-Range", "bytes $from-$to/${data.size}"); x.sendResponseHeaders(206, (to - from + 1).toLong())
            runCatching { x.responseBody.use { o -> var at = from; while (at <= to) { if (dead) throw java.io.IOException("gone"); val n = minOf(32768, to - at + 1); o.write(data, at, n); o.flush(); at += n; Thread.sleep(8) } } }; x.close() }; s.start() }
    private suspend fun until(what: String, ms: Long = 30_000, f: () -> Boolean) { val t = System.currentTimeMillis(); while (!f()) { if (System.currentTimeMillis() - t > ms) fail("waited in vain: $what $log"); delay(25) } }

    /** Longer than the old limit of four tries: the song is not given up, and nothing of it is fetched twice. */
    @Test fun aDeadSpotDoesNotEndASong() = runBlocking { val s = server(); val port = s.address.port; val sc = CoroutineScope(SupervisorJob() + Dispatchers.Default); val dir = File("build/signal-${System.nanoTime()}"); val c = SongCache(dir, sc) { 1L shl 30 }
        val e = c.get("k", "http://127.0.0.1:$port/a"); until("first part") { e.got > 500_000 }; val had = e.got; dead = true; s.stop(0); delay(12_000); assertNull("not given up", e.error); assertTrue(e.got >= had); assertTrue(e.usable)
        dead = false; val again = server(port); assertArrayEquals(data, withTimeout(20_000) { e.whole { } }.readBytes()); again.stop(0); sc.cancel(); dir.deleteRecursively(); Unit }
    @Test fun anAddressThatRunsOutIsRenewed() = runBlocking { val s = server(); val at = "http://127.0.0.1:${s.address.port}"; val sc = CoroutineScope(SupervisorJob() + Dispatchers.Default); val dir = File("build/signal-${System.nanoTime()}"); val c = SongCache(dir, sc) { 1L shl 30 }; var asked = 0
        c.renew = { _, u -> asked++; assertTrue(u.endsWith("/old")); "$at/new" to emptyMap() }; val e = c.get("k", "$at/old"); until("first part") { e.got > 500_000 }; old = true
        assertArrayEquals(data, withTimeout(20_000) { e.whole { } }.readBytes()); assertEquals(1, asked); s.stop(0); sc.cancel(); dir.deleteRecursively(); Unit }

    private class Ear(var cache: SongCache? = null) : Engine { override var listener: Engine.Listener? = null; var at = 0L; var on = false; val got = ArrayList<Pair<String, Long>>()
        override val playing get() = on; override val waiting = false; override val positionMs get() = at; override val durationMs = 200_000L; override val bufferedMs = 90_000L; override val format: String? = null
        override fun load(p: Playable?, startMs: Long, play: Boolean) { if (p != null) got += p.track.id to startMs; at = startMs; on = play && p != null }
        override fun next(p: Playable?) {}; override fun play() { on = true }; override fun pause() { on = false }; override fun seek(ms: Long) { at = ms }; override fun volume(v: Float) {}; override fun sound(s: SoundSettings) {}; override fun level(track: Track, lufs: Double?) {}; override fun release() {} }

    /** Three songs ahead, in order, and a fourth only once the queue moves on. */
    @Test fun theNextSongsAreHere() = runBlocking(Dispatchers.Main) { val s = server(); val base = "http://127.0.0.1:${s.address.port}"; val dir = File("build/signal-${System.nanoTime()}"); val ear = Ear()
        val a = Phazr(object : Platform by Shots.Fake(Form.Phone, dir) { override fun engine(cache: SongCache, key: (Track) -> String): Engine = ear }); val l = (0..5).map { Track("$base/s$it", "S$it", listOf(Ref("X")), seconds = 200, source = Source.Archive) }
        a.player.play(l); until("three songs") { (1..3).all { a.songs.finished(l[it].id) != null } }; delay(1500); assertNull("no more than asked", a.songs.finished(l[4].id)); assertEquals(listOf("/s1", "/s2", "/s3"), log.distinct())
        a.player.next(); until("the fourth") { a.songs.finished(l[4].id) != null }; assertNull(a.songs.finished(l[5].id)); val n = log.size; assertTrue("plays without a network", a.streams.of(l[2]).local); assertEquals(n, log.size)
        assertEquals(listOf("b", "c"), Buffer.plan(QueueState(listOf("a", "b", "c").map { Track(it, it) }, 0), 3).map { it.id }); assertEquals(listOf("a", "b"), Buffer.plan(QueueState(listOf("a", "b", "c").map { Track(it, it) }, 2, repeat = Repeat.All), 5).map { it.id })
        a.scope.cancel(); s.stop(0); dir.deleteRecursively(); Unit }

    /** The line goes, the music waits, and goes on from the same place without a touch. */
    @Test fun itGoesOnByItself() = runBlocking { val sc = CoroutineScope(coroutineContext + Job()); val dir = File("build/signal-${System.nanoTime()}"); val e = Ear(); var up = true; val lamp = ArrayList<Boolean>(); val t = Track("a", "A", seconds = 200, source = Source.YouTube)
        val p = Player(e, sc, Library(dir, CoroutineScope(Dispatchers.IO)), { x, _ -> if (up) Stream("/x/${x.id}", "Opus") else throw java.io.IOException("No connection. Downloads still play") }); p.online = { up }; p.awake = { lamp += it }
        p.play(listOf(t)); delay(100); e.at = 80_000; up = false; p.failed(t, "The connection broke off"); delay(100); assertTrue("still wants to play", p.state.value.playing); assertTrue(p.state.value.waiting); assertEquals("Waiting for the connection", p.state.value.error); assertEquals(80_000L, p.positionMs); assertEquals(listOf(true), lamp)
        delay(3500); assertEquals(1, e.got.size); up = true; delay(2500); assertEquals("a" to 80_000L, e.got.last()); assertEquals(2, e.got.size); assertNull(p.state.value.error); assertEquals(listOf(true, false), lamp)
        // Paused while it waits: it stays paused, and Play goes on from there.
        up = false; e.at = 90_000; p.failed(t, "The connection broke off"); delay(100); p.pause(); assertFalse(p.state.value.playing); up = true; delay(3500); assertEquals(2, e.got.size); p.resume(); delay(200); assertEquals("a" to 90_000L, e.got.last()); sc.cancel(); dir.deleteRecursively(); Unit }
}
