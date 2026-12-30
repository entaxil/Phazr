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
    @Test fun theSameSongTwiceIsOne() = with { p, e, _ -> val l = songs(5) + Track("v0", "Amber (Official Video)", listOf(Ref("Band 0")), seconds = 201, source = Source.File); repeat(15) { n -> e.got.clear(); p.play(l, 0, "Twins $n", shuffle = true); delay(120); repeat(4) { over(p, e) }; assertEquals("${e.got}", 5, e.got.size); assertFalse("${e.got}", "s0" in e.got && "v0" in e.got); repeat(10) { over(p, e) }; assertEquals("${e.got}", 15, e.got.size); e.got.chunked(5).forEach { assertEquals("${e.got}", 5, it.toSet().size); assertFalse("s0" in it && "v0" in it) } } }
    @Test fun aSongChosenByHandPlays() = with { p, e, _ -> val l = songs(4); p.play(l, 0, "Liked", shuffle = true); settle(); p.next(); settle(); p.previous(); settle(); assertEquals(e.got[0], e.got.last()); val first = e.got[0]; p.playNext(listOf(l.first { it.id == first })); p.next(); settle(); assertEquals(first, e.got.last()) }

    /** What a listener with four liked songs does: taps one, presses Play, looks at what comes. */
    @Test fun aTapInTheListKeepsItMixed() = with { p, e, _ -> val l = songs(4); repeat(15) { n -> e.got.clear(); p.play(l, 0, "L$n", shuffle = true); settle(); val other = l.indexOfFirst { it.id != e.got[0] }; p.play(l, other, "L$n"); settle(); assertTrue("shuffle stays on", p.queue.value.shuffled); assertEquals(l[other].id, e.got.last()); repeat(2) { over(p, e) }; assertEquals("${e.got}", 4, e.got.toSet().size) } }
    @Test fun playInTheListGoesOn() = with { p, e, _ -> val l = songs(4); repeat(15) { n -> e.got.clear(); p.play(l, 0, "P$n", shuffle = true); settle(); p.playAll(l, "P$n"); settle(); repeat(2) { over(p, e) }; assertEquals("${e.got}", 4, e.got.toSet().size); p.playAll(l, "Other $n"); assertFalse("another list in its order", p.queue.value.shuffled) } }
    @Test fun aSongPickedFromUpNextLeavesNobodyOut() = with { p, e, _ -> while (p.queue.value.repeat != Repeat.All) p.cycleRepeat(); repeat(15) { n -> e.got.clear(); p.play(songs(4), 0, "U$n", shuffle = true); settle(); val far = p.queue.value.tracks[3].id; p.jump(3); settle(); assertEquals(far, e.got.last()); repeat(2) { over(p, e) }; assertEquals("${e.got}", 4, e.got.toSet().size) } }
    @Test fun nothingComesBackSoon() = with { p, e, _ -> while (p.queue.value.repeat != Repeat.All) p.cycleRepeat(); p.play(songs(4), 0, "Liked", shuffle = true); settle(); repeat(199) { over(p, e) }; for (i in e.got.indices) for (k in 1..2) if (i + k < e.got.size) assertNotEquals("at $i: ${e.got.drop(i).take(6)}", e.got[i], e.got[i + k]); assertTrue("still by chance", e.got.chunked(4).toSet().size >= 5) }
    @Test fun aLongListKeepsItsDistance() = with { p, e, _ -> while (p.queue.value.repeat != Repeat.All) p.cycleRepeat(); p.play(songs(12), 0, "Liked", shuffle = true); settle(); repeat(119) { over(p, e) }; e.got.chunked(12).forEach { assertEquals(12, it.toSet().size) }; for (i in e.got.indices) for (k in 1..5) if (i + k < e.got.size) assertNotEquals(e.got[i], e.got[i + k]) }
    /** Everything at once, by chance: whatever is pressed, a song only comes again before the others when it was chosen by hand. */
    @Test fun whateverIsPressed() = with { p, e, _ -> val r = java.util.Random(4); while (p.queue.value.repeat != Repeat.All) p.cycleRepeat(); repeat(60) { n -> val size = 4 + r.nextInt(5); val l = songs(size); val name = "W$n"; e.got.clear(); p.play(l, 0, name, shuffle = true); settle(); val heard = linkedSetOf(e.got[0]); var steps = 0
        while (heard.size < size) { val what = r.nextInt(8); val before = e.got.size; when (what) { 0, 1, 2 -> p.next(); 3, 4 -> over(p, e); 5 -> p.play(l, 0, name, shuffle = true); 6 -> p.playAll(l, name); else -> { p.toggleShuffle(); p.toggleShuffle() } }; settle(); if (what == 7) continue; assertTrue(e.got.size > before); assertTrue("list $n, press $what: ${e.got} brought ${e.got.last()} again", heard.add(e.got.last())); assertTrue(++steps <= size) } } }

    /** Five songs, repeat off: all five by chance, then the count begins anew, for as long as one listens. */
    @Test fun fiveSongsGoRoundAndRound() = with { p, e, _ -> val l = listOf("A", "B", "C", "D", "E").mapIndexed { i, n -> Track("youtube000$i", "Song $n", listOf(Ref("Singer $n")), seconds = 200) }; assertEquals(Repeat.Off, p.queue.value.repeat); p.play(l, 0, Player.LIKED, shuffle = true); settle(); repeat(124) { if (it % 3 == 0) p.next() else over(p, e); settle(); if (it % 3 == 0) settle() }
        val names = e.got.map { "ABCDE"[it.last().digitToInt()] }.joinToString(""); println("ROUNDS " + names.chunked(5).joinToString(" ")); assertEquals(125, names.length); names.chunked(5).forEach { assertEquals(names, 5, it.toSet().size) }; assertTrue(names.chunked(5).toSet().size > 8); assertTrue(p.queue.value.tracks.size < 80) }
    @Test fun closedInTheMiddleOfARound() = with { p, e, lib -> val l = songs(12); l.reversed().forEach { lib.like(it) }; p.play(lib.data.value.liked, 0, Player.LIKED, shuffle = true); settle(); repeat(16) { p.next(); settle() }; p.pause(); settle(); val e2 = Deaf(); val q = player(e2, lib); q.resume(); settle(); repeat(18) { q.next(); settle() }
        val all = e.got + e2.got.drop(1); assertEquals(35, all.size); all.chunked(12).forEach { assertEquals("$all", it.size, it.toSet().size) } }
    @Test fun aClearedQueueStaysCleared() = with { p, _, _ -> p.play(songs(6), 0, "Liked", shuffle = true); settle(); val gone = p.clearUpNext(); assertEquals(5, gone.size); settle(); assertEquals(0, p.queue.value.upNext.size); p.bring(gone); assertEquals(gone, p.queue.value.upNext) }

    // ---- one song by search, and others like it
    private fun yt(n: Int) = Track("song%07d".format(n), "Tune number $n ${('a' + n % 26)}${('a' + n / 26 % 26)}", listOf(Ref("Artist $n")), seconds = 200)
    /** Hands out stations as YouTube does: ten songs each, half of them known already; now and then nothing new, or no answer. */
    private fun likes(p: Player, asked: ArrayList<String>, bad: Set<Int> = emptySet()) { var n = 0; p.similar = { seed, token -> asked += token ?: seed; val k = n++; if (k in bad) throw java.io.IOException("no answer"); if (k % 4 == 3) YtMusic.Station(listOf(yt(1), yt(2)), "t$k", null) else YtMusic.Station((k * 5 until k * 5 + 10).map { yt(it + 1) }, "t$k", null) } }
    @Test fun aSearchedSongNeverGoesInCircles() = with { p, e, lib -> val asked = ArrayList<String>(); likes(p, asked); repeat(10) { lib.like(yt(it + 1)) }
        // A playlist was repeated before.
        p.play(songs(4), 0, "Trip"); while (p.queue.value.repeat != Repeat.All) p.cycleRepeat(); settle(); e.got.clear()
        p.playRadio(yt(0), "Search: tune"); settle(); assertEquals(Repeat.Off, p.queue.value.repeat); assertFalse(p.queue.value.shuffled); repeat(60) { over(p, e) }
        assertEquals("plays on and on: ${e.got.size}", 61, e.got.size); assertEquals("never the same again", 61, e.got.toSet().size); assertEquals(yt(0).id, e.got[0]); assertTrue(e.got.none { it.startsWith("s") && it.length < 4 })
        // The list has its way back.
        p.play(songs(4), 0, "Trip"); settle(); assertEquals(Repeat.All, p.queue.value.repeat); e.got.clear(); repeat(6) { over(p, e) }; assertEquals(listOf("s1", "s2", "s3", "s0", "s1", "s2"), e.got.toList()) }
    @Test fun aLostAnswerDoesNotEndTheStation() = with { p, e, _ -> val asked = ArrayList<String>(); likes(p, asked, setOf(0, 2, 5)); p.playRadio(yt(0), "Search"); settle(); repeat(30) { over(p, e) }; assertEquals(31, e.got.toSet().size); assertEquals(31, e.got.size) }
    @Test fun shuffledTheStationStillDoesNotCircle() = with { p, e, _ -> likes(p, ArrayList()); p.playRadio(yt(0), "Search"); p.toggleShuffle(); settle(); repeat(30) { over(p, e) }; assertEquals("${e.got}", 31, e.got.toSet().size) }
    @Test fun afterARestartItGoesOnToo() = with { p, e, lib -> likes(p, ArrayList()); p.playRadio(yt(0), "Search: x"); settle(); p.cycleRepeat(); assertEquals(Repeat.All, p.queue.value.repeat); p.pause(); settle(); val e2 = Deaf(); val q = player(e2, lib); likes(q, ArrayList()); assertEquals(Repeat.Off, q.queue.value.repeat); q.resume(); settle(); repeat(30) { over(q, e2) }; assertEquals("${e2.got}", 31, e2.got.toSet().size) }
    /** The first song is the one that was asked for, the others come differently each time, and what is liked anyway doesn't lead. */
    @Test fun likedSongsDoNotLead() = with { p, _, lib -> val l = (1..40).map { yt(it) }; l.takeLast(10).forEach { lib.like(it) }; p.similar = { _, _ -> YtMusic.Station(l, null, null) }; val firsts = ArrayList<List<String>>(); repeat(12) { p.playRadio(yt(0), "Search"); delay(80); firsts += p.queue.value.tracks.drop(1).take(10).map { it.id } }
        val liked = l.takeLast(10).mapTo(HashSet()) { it.id }; val share = firsts.flatten().count { it in liked } / 120.0; assertTrue("liked among the first ten: $share", share < 0.3); assertTrue("different each time", firsts.toSet().size >= 11) }

    // ---- podcasts remember their place
    private fun ep(n: Int) = Track("https://x.example/$n.mp3", "Part $n", listOf(Ref("Show")), album = Ref("Show", "feed:https://x.example/f"), seconds = 200, source = Source.Feed)
    @Test fun anEpisodeIsTakenUpWhereItWasLeft() = with { p, e, lib -> val l = listOf(ep(1), ep(2), ep(3)); p.play(l, 0, "Show"); settle(); assertEquals(0L, e.at); e.at = 90_000; p.play(songs(3), 0, "Trip"); settle()
        assertEquals("songs start at their start", 0L, e.at); p.play(l, 0, "Show"); settle(); assertEquals("left without a pause it is kept as well", 87_000L, e.at)
        e.at = 90_000; p.pause(); assertEquals(90_000L, lib.place(ep(1).id)); p.jump(1); settle(); assertEquals(0L, e.at); e.at = 60_000; p.jump(0); settle(); assertEquals(87_000L, e.at); p.jump(1); settle(); assertEquals(57_000L, e.at)
        // Heard to the end it counts as played, and starts anew.
        over(p, e); assertEquals(HEARD, lib.place(ep(2).id)); assertEquals("https://x.example/3.mp3", p.queue.value.current!!.id); assertEquals(0L, e.at); p.jump(1); settle(); assertEquals(0L, e.at)
        e.at = 198_000; p.pause(); assertEquals(HEARD, lib.place(ep(2).id)); p.seek(30_000); assertEquals(30_000L, lib.place(ep(2).id))
        assertTrue(Track("abcdefghijk", "x", album = Ref("Show", "MPSPabc")).episode); assertFalse(Track("abcdefghijk", "x", album = Ref("Record", "MPREabc")).episode) }
}
