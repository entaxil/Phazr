package app.phazr

import app.phazr.audio.*
import app.phazr.data.*
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test
import java.io.File

/** In random order every song has its turn before any comes again. */
class ShuffleTest {
    private class Deaf : Engine { override var listener: Engine.Listener? = null; var at = 0L; var on = false; val got = ArrayList<String>()
        override val playing get() = on; override val waiting = false; override val positionMs get() = at; override val durationMs = 200_000L; override val bufferedMs = 90_000L; override val format: String? = null
        override fun load(p: Playable?, startMs: Long, play: Boolean) { if (p != null && play) got += p.track.id; at = startMs; on = play && p != null }
        override fun next(p: Playable?) {}; override fun play() { on = true }; override fun pause() { on = false }; override fun seek(ms: Long) { at = ms }; override fun volume(v: Float) {}; override fun sound(s: SoundSettings) {}; override fun level(track: Track, lufs: Double?) {}; override fun release() {} }
    private val names = listOf("Amber", "Birch", "Cedar", "Dune", "Ember", "Fjord", "Grove", "Heron", "Inlet", "Juniper", "Kelp", "Lagoon")
    private fun songs(n: Int) = List(n) { Track("s$it", names[it], listOf(Ref("Band ${it % 3}")), seconds = 200, source = Source.File) }
    private val dir = File(System.getProperty("java.io.tmpdir"), "shuffle${System.nanoTime()}")
    private fun CoroutineScope.player(e: Deaf, lib: Library) = Player(e, this, lib, { t, _ -> Stream("/x/${t.id}", "FLAC") })
    private fun with(f: suspend CoroutineScope.(Player, Deaf, Library) -> Unit) = runBlocking { val s = CoroutineScope(coroutineContext + Job()); val e = Deaf(); val lib = Library(dir, CoroutineScope(Dispatchers.IO)); s.f(s.player(e, lib), e, lib); s.cancel(); dir.deleteRecursively(); Unit }
    private suspend fun settle() = delay(50)
    private suspend fun over(p: Player, e: Deaf) { e.at = 200_000; e.on = false; p.ended(); settle() }

    @Test fun eachOnceAndThenAnew() = with { p, e, _ -> repeat(12) { e.got.clear(); p.stop(); val l = songs(4); while (p.queue.value.repeat != Repeat.All) p.cycleRepeat()
        p.play(l, 0, "Liked $it", shuffle = true); settle(); repeat(11) { over(p, e) }
        assertEquals(12, e.got.size); e.got.chunked(4).forEach { assertEquals("a whole round: ${e.got}", 4, it.toSet().size) }; e.got.zipWithNext().forEach { (a, b) -> assertNotEquals("${e.got}", a, b) } } }
    @Test fun aNewRoundHasANewOrder() = with { p, e, _ -> while (p.queue.value.repeat != Repeat.All) p.cycleRepeat(); p.play(songs(12), 0, "Liked", shuffle = true); settle(); repeat(35) { over(p, e) }; val r = e.got.chunked(12); assertEquals(3, r.size); r.forEach { assertEquals(12, it.toSet().size) }; assertEquals("three orders", 3, r.toSet().size) }
    @Test fun pressingShuffleAgainGoesOn() = with { p, e, _ -> val l = songs(12); repeat(20) { n -> e.got.clear(); p.play(l, 0, "List $n", shuffle = true); settle(); repeat(4) { p.next(); settle() }; p.play(l, 0, "List $n", shuffle = true); settle(); repeat(3) { p.next(); settle() }; p.play(l, 0, "List $n", shuffle = true); settle(); repeat(2) { over(p, e) }; assertEquals("${e.got}", 12, e.got.size); assertEquals("${e.got}", 12, e.got.toSet().size) } }
    @Test fun aClosedAppKnowsWhereItWas() = with { p, e, lib -> val l = songs(12); p.play(l, 0, "Liked", shuffle = true); settle(); repeat(4) { p.next(); settle() }; p.pause(); settle(); val e2 = Deaf(); val q = player(e2, lib); assertTrue(q.queue.value.shuffled); q.resume(); settle(); repeat(7) { q.next(); settle() }
        assertEquals(12, (e.got + e2.got).toSet().size); val e3 = Deaf(); val r = player(e3, lib); r.play(l, 0, "Liked", shuffle = true); settle(); assertTrue(e3.got.size == 1) }
    @Test fun switchedOnInTheMiddleNothingIsLeftOut() = with { p, e, _ -> val l = songs(12); p.play(l, 6, "Liked"); settle(); p.next(); settle(); p.toggleShuffle(); settle(); assertEquals("s7", p.queue.value.current!!.id); assertEquals(1, p.queue.value.index); repeat(10) { over(p, e) }; assertEquals("${e.got}", 12, e.got.size); assertEquals(12, e.got.toSet().size)
        p.toggleShuffle(); assertEquals(l, p.queue.value.tracks) }
    @Test fun theSameSongTwiceIsOne() = with { p, e, _ -> val l = songs(5) + Track("v0", "Amber (Official Video)", listOf(Ref("Band 0")), seconds = 201, source = Source.File); repeat(15) { n -> e.got.clear(); p.play(l, 0, "Twins $n", shuffle = true); delay(120); repeat(4) { over(p, e) }; assertEquals("${e.got}", 5, e.got.size); assertFalse("${e.got}", "s0" in e.got && "v0" in e.got); assertEquals(0, p.queue.value.upNext.size) } }
    @Test fun aSongChosenByHandPlays() = with { p, e, _ -> val l = songs(4); p.play(l, 0, "Liked", shuffle = true); settle(); p.next(); settle(); p.previous(); settle(); assertEquals(e.got[0], e.got.last()); val first = e.got[0]; p.playNext(listOf(l.first { it.id == first })); p.next(); settle(); assertEquals(first, e.got.last()) }
}
