package app.phazr

import androidx.compose.ui.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.unit.*
import app.phazr.audio.*
import app.phazr.data.*
import app.phazr.ui.*
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.io.IOException

/** The second reader, the problem report, lists that make themselves, offline music, and several songs at once. */
class NewTest {
    private fun dir(n: String) = File("build/new-$n-${System.nanoTime()}").apply { mkdirs() }
    private fun song(id: String, source: Source = Source.YouTube) = Track(id.padEnd(11, '0'), "Song $id", listOf(Ref("Singer")), seconds = 200, source = source)
    private val a = listOf(Stream("https://one/x?itag=251", "Opus", 160)); private val b = listOf(Stream("https://two/x?itag=251", "Opus", 160))
    private fun streams(s: CoroutineScope, first: suspend (String) -> List<Stream>, second: (suspend (String) -> List<Stream>)?, clock: () -> Long): Streams { val d = dir("s"); val l = Library(d, s); return Streams(l, SongCache(File(d, "c"), s) { 1L shl 20 }, { false }, second, { null }, first, clock) }

    @Test fun whenTheFirstReaderKeepsFailingTheSecondGoesFirst() = runBlocking { val sc = CoroutineScope(coroutineContext + Job()); var now = 1_000_000L; var asked = 0; var broken = true
        val s = streams(sc, { asked++; if (broken) throw IOException("Could not parse the player") else a }, { b }, { now })
        repeat(3) { assertEquals(b, s.options("song$it")) }; assertEquals(3, asked); assertEquals(b, s.options("song4")); assertEquals("still asked, beside the second", 4, asked); broken = false; assertEquals("mended, it is noticed at once", a, s.options("song5")); broken = true
        now += Readers.WHILE + 1; broken = false; assertEquals(a, s.options("song7")); assertEquals(a, s.options("song8")); sc.cancel() }
    @Test fun aSongThatIsGoneIsNotTheReadersFault() = runBlocking { val sc = CoroutineScope(coroutineContext + Job()); var asked = 0; val s = streams(sc, { asked++; throw IOException("This video is unavailable") }, { emptyList() }, { 5L })
        repeat(6) { val e = runCatching { s.options("song$it") }.exceptionOrNull(); assertEquals("This song is no longer on YouTube", e?.message) }; assertEquals(6, asked); assertFalse(Readers.atFault(java.net.UnknownHostException("youtube.com"))); assertTrue(Readers.atFault(IOException("boom"))); sc.cancel() }
    @Test fun refusedAddressesLeadToTheSecondReader() = runBlocking { val sc = CoroutineScope(coroutineContext + Job()); val s = streams(sc, { a }, { b }, { 5L }); val id = "abcdefghijk"
        assertEquals(a, s.options(id)); assertEquals("one refusal is enough: the listener is waiting", b[0].url, s.renew("$id:Best", a[0].url)!!.first); assertNull("both were turned down: no more addresses, another source", s.renew("$id:Best", b[0].url))
        assertEquals("other songs still use the first", a, s.options("other")); s.refused("third"); assertEquals("another song has nothing to do with it", a, s.options("fourth")); sc.cancel() }
    /** What the log of a real phone showed: songs skipped on the way made the quick reader look broken, and every song took a quarter of a minute from then on. */
    @Test fun aSearchCalledOffIsNoFailure() = runBlocking { val sc = CoroutineScope(coroutineContext + Job()); var asked = 0; var slow = true
        val s = streams(sc, { asked++; if (slow) kotlinx.coroutines.runInterruptible(Dispatchers.IO) { try { Thread.sleep(20_000) } catch (_: InterruptedException) { throw java.io.InterruptedIOException("") } }; a }, { delay(14_000); b }, System::currentTimeMillis)
        repeat(6) { k -> val j = launch(Dispatchers.IO) { runCatching { s.options("skipped$k") } }; delay(80); j.cancel(); j.join() }; assertEquals(6, asked); assertFalse("nothing is out of order", s.readers.secondFirst(System.currentTimeMillis()))
        slow = false; val n = System.nanoTime(); assertEquals(a, s.options("nextsong")); assertTrue((System.nanoTime() - n) / 1_000_000 < 500)
        // And where it really is out of order for a while, a quick answer still wins over the slow one.
        repeat(3) { s.readers.failed(System.currentTimeMillis()) }; assertTrue(s.readers.secondFirst(System.currentTimeMillis())); val m = System.nanoTime(); assertEquals(a, s.options("another")); assertTrue("not a quarter of a minute", (System.nanoTime() - m) / 1_000_000 < 1000); sc.cancel() }
    @Test fun withoutASecondReaderNothingChanges() = runBlocking { val sc = CoroutineScope(coroutineContext + Job()); var asked = 0; val s = streams(sc, { asked++; throw IOException("boom") }, null, { 5L }); repeat(5) { assertNotNull(runCatching { s.options("song$it") }.exceptionOrNull()) }; assertEquals(5, asked); sc.cancel() }

    @Test fun theReportKeepsSecrets() { Trouble.open(dir("t")); for (x in listOf("HTTP 403 https://rr3.googlevideo.com/videoplayback?expire=17&sig=AAAABBBB&ip=1.2.3.4", "Cookie: SAPISID=hush123; HSID=x", "authorization = Bearer hush123", "mail jason@example.com", "open /storage/emulated/0/Music/private.mp3", "token=" + "h".repeat(80))) Trouble.note("t", x)
        val all = Trouble.recent().joinToString("\n"); for (x in listOf("sig=", "1.2.3.4", "hush123", "jason@", "private.mp3", "h".repeat(40))) assertFalse("$x is in\n$all", x in all); assertTrue("rr3.googlevideo.com" in all && "HTTP 403" in all)
        repeat(500) { Trouble.note("many", "line $it") }; assertEquals(200, Trouble.recent().size); repeat(3) { Trouble.note("same", "again") }; assertEquals(1, Trouble.recent().count { "again" in it }); Trouble.crash(IllegalStateException("fell", RuntimeException("why"))); assertTrue(Trouble.recent().last().let { "CRASH" in it && "NewTest.kt" in it && "why" in it }); Trouble.clear() }

    private val day = 86_400_000L; private fun play(id: String, t: Long) = Play(t, 200, id.padEnd(11, '0'), "Song $id", "Singer", null, null, 200)
    @Test fun listsMakeThemselves() { val zone = java.time.ZoneId.of("UTC"); val now = java.time.LocalDate.of(2026, 12, 29).atTime(12, 0).atZone(zone).toInstant().toEpochMilli(); val h = List(5) { play("a", now - day * it) } + List(3) { play("b", now - day * it) } + play("c", now) + List(4) { play("old", now - 100 * day - day * it) } + List(9) { play("m$it", now - 4 * day - 4 * 3_600_000L) }
        val d = LibraryData(liked = listOf(song("x"), song("b").copy(title = "Known better")))
        fun of(id: String) = Smart.list(id, d, h, now, zone).map { it.id.trimEnd('0') }
        assertEquals(listOf("a", "b"), of("most")); assertEquals("Known better", Smart.list("most", d, h, now, zone)[1].title); assertEquals(listOf("old"), of("forgotten")); assertEquals(listOf("x", "b"), of("fresh")); assertEquals(9, of("morning").size); assertTrue(of("night").isEmpty()); assertTrue(Smart.list("most", d.copy(hidden = setOf(song("a").id)), h, now, zone).none { it.id == song("a").id }) }

    @Test fun offlineListsFetchThemselvesOnlyWhereItIsFree() = runBlocking(Dispatchers.Main) { var paid = true; val app = Phazr(object : Platform by Shots.Fake(Form.Phone, dir("o")) { override fun metered() = paid; override fun hasArt(t: Track) = true })
        val pl = app.library.create("Road", listOf(song("a"), song("b"))); app.library.settings { it.copy(keepOffline = setOf(pl.id)) }; app.along.sync(); assertTrue("mobile data", app.downloads.jobs.isEmpty())
        paid = false; app.along.sync(); assertEquals(setOf(song("a").id, song("b").id), app.downloads.jobs.map { it.track.id }.toSet()); assertTrue(app.downloads.jobs.all { it.auto }); assertTrue("not kept for the next start", app.library.data.value.waiting.isEmpty())
        // What is deleted by hand stays away, until it is asked for again.
        app.downloads.clear(); app.library.downloaded(Downloaded(song("a"), "/x", 1, "Opus", 160, 1)); app.downloads.delete(song("a").id); assertTrue(song("a").id in app.library.data.value.settings.offlineSkip); app.along.sync(); assertTrue(app.downloads.jobs.none { it.track.id == song("a").id })
        app.downloads.add(listOf(song("a"))); assertFalse(song("a").id in app.library.data.value.settings.offlineSkip); app.downloads.clear(); app.scope.cancel() }

    @Test fun severalSongsAtOnce() = runBlocking(Dispatchers.Main) { val app = Phazr(Shots.Fake(Form.Phone, dir("p"))); val l = listOf("a", "b", "c", "d").map { song(it) }; val pl = app.library.create("Mine", l); app.pick.page(l, "list:${pl.id}")
        app.pick.touch(l[2]); app.pick.touch(l[0]); assertTrue(app.pick.on); app.pick.touch(l[2]); assertFalse(app.pick.has(l[2].id)); app.pick.touch(l[2]); assertEquals("in the order of the page", listOf(l[0], l[2]), app.pick.take()); assertFalse(app.pick.on)
        app.pick.touch(l[1]); app.pick.remove(); assertEquals(listOf(l[0], l[2], l[3]), app.library.data.value.playlists.first { it.id == pl.id }.tracks); app.pick.everything(); app.pick.like(); assertEquals(l, app.library.data.value.liked); app.scope.cancel() }

    @OptIn(ExperimentalComposeUiApi::class, InternalComposeUiApi::class)
    @Test fun theHandOnARow() = runBlocking(Dispatchers.Main) { val app = Phazr(Shots.Fake(Form.Phone, dir("h"))); app.library.settings { it.copy(welcomed = true, lookForUpdates = false) }; val l = List(8) { song("s$it") }; val pl = app.library.create("Mine", l); app.nav.go(Page.OwnList(pl.id))
        val sc = ImageComposeScene(824, 1830, Density(2f), coroutineContext = Dispatchers.Main) { PhazrApp(app, Form.Phone) }; var t = 0L
        suspend fun run(n: Int) = repeat(n) { t += 16_666_667; sc.render(t).close(); delay(4) }
        run(60)
        val y = 1290f
        suspend fun push(dx: Float) { sc.sendPointerEvent(PointerEventType.Press, Offset(400f, y)); run(2); for (i in 1..10) { sc.sendPointerEvent(PointerEventType.Move, Offset(400f + dx * i / 10, y)); run(1) }; sc.sendPointerEvent(PointerEventType.Release, Offset(400f + dx, y)); run(40) }
        push(-80f); assertTrue("a little is nothing", app.library.data.value.liked.isEmpty()); push(-300f); assertEquals("to the left it is liked", 1, app.library.data.value.liked.size); assertEquals("the page stays", Page.OwnList(pl.id), app.nav.current.page)
        push(300f); assertEquals("to the right it plays next", listOf(app.library.data.value.liked[0].id), app.player.queue.value.tracks.map { it.id }); assertEquals(Page.OwnList(pl.id), app.nav.current.page)
        sc.sendPointerEvent(PointerEventType.Press, Offset(400f, y)); run(60); delay(300); run(40); sc.sendPointerEvent(PointerEventType.Release, Offset(400f, y)); run(20); assertEquals("held, it is chosen", 1, app.pick.l.size)
        sc.sendPointerEvent(PointerEventType.Press, Offset(400f, y + 136)); run(2); sc.sendPointerEvent(PointerEventType.Release, Offset(400f, y + 136)); run(20); assertEquals(2, app.pick.l.size); assertTrue("back ends it", app.nav.back()); run(10); assertFalse(app.pick.on); assertEquals(Page.OwnList(pl.id), app.nav.current.page); sc.close(); app.scope.cancel() }

    private val want = Track("abcdefghijk", "Blinding Lights", listOf(Ref("The Weeknd")), seconds = 200)
    private fun hit(title: String, by: String, sec: Int = 200) = Cloud.Hit("https://soundcloud.com/x/$title", title, by, sec)
    @Test fun onlyTheSameRecordingIsTakenFromSoundCloud() { fun ok(t: Track, h: Cloud.Hit) = Cloud.best(t, listOf(h)) != null
        assertTrue(ok(want, hit("Blinding Lights", "The Weeknd", 201))); assertTrue(ok(want, hit("The Weeknd - Blinding Lights (Official Audio)", "xo records"))); assertTrue(ok(want.copy(title = "Blinding Lights (Official Video)"), hit("Blinding Lights", "theweeknd")))
        for (h in listOf(hit("Blinding Lights (Sped Up)", "The Weeknd"), hit("Blinding Lights remix", "The Weeknd"), hit("Blinding Lights - The Weeknd cover", "Someone"), hit("Blinding Lights", "Some Band"), hit("Blinding Lights", "The Weeknd", 30), hit("Blinding Lights", "The Weeknd", 215), hit("Save Your Tears", "The Weeknd"), hit("Blinding Lights x Levitating x Dance Monkey", "The Weeknd"))) assertFalse("$h", ok(want, h))
        assertTrue("a wanted remix is no fault", ok(want.copy(title = "Blinding Lights (Remix)"), hit("Blinding Lights (Remix)", "The Weeknd"))); assertFalse("without a length nothing can be told", ok(want.copy(seconds = 0), hit("Blinding Lights", "The Weeknd")))
        assertEquals("The Weeknd", Cloud.best(want, listOf(hit("The Weeknd - Blinding Lights", "uploads", 200), hit("Blinding Lights", "The Weeknd", 200)))!!.by); assertTrue("letters with marks", ok(Track("x", "Déjà Vu", listOf(Ref("Beyoncé")), seconds = 240), hit("Deja Vu", "Beyonce", 240))) }
    @Test fun soundCloudComesLast() = runBlocking { val sc = CoroutineScope(coroutineContext + Job()); val d = dir("cloud"); val l = Library(d, sc); var one: List<Stream>? = null; var two: List<Stream> = emptyList(); var asked = 0; val cloud = Stream("https://cf/x.mp3", Cloud.NAME, 128)
        val s = Streams(l, SongCache(File(d, "c"), sc) { 1L shl 20 }, { false }, { two }, { null }, { one ?: throw IOException("This video is unavailable") }, { 5L }, { asked++; cloud })
        assertEquals(cloud, s.of(want)); assertEquals("kept apart from YouTube's version", "cloud:abcdefghijk", s.key(want)); two = b; assertEquals(b[0], s.of(want)); assertEquals(1, asked); assertEquals("abcdefghijk:Best", s.key(want))
        two = emptyList(); s.forgetOptions(want.id); l.settings { it.copy(cloud = false) }; assertNotNull(runCatching { s.of(want) }.exceptionOrNull()); assertEquals("switched off", 1, asked)
        // Without a network nobody is asked, and addresses that are refused again and again lead there as well.
        l.settings { it.copy(cloud = true) }; val off = Streams(l, SongCache(File(d, "c2"), sc) { 1L shl 20 }, { false }, { emptyList() }, { null }, { throw java.net.UnknownHostException("x") }, { 5L }, { asked++; cloud }); assertNotNull(runCatching { off.of(want) }.exceptionOrNull()); assertEquals(1, asked)
        one = a; two = b; repeat(4) { s.refused(want.id) }; assertEquals(cloud, s.of(want)); sc.cancel() }
    @Test fun aDrawnCoverIsAlwaysTheSame() { fun px(x: String) = drawnCover(x, 64).let { i -> IntArray(64 * 64).also { i.readPixels(it) }.toList() }
        assertEquals(px("Song|Singer"), px("Song|Singer")); assertEquals("not a matter of capitals", px("song|singer"), px("Song|Singer")); assertEquals(40, (1..40).map { px("Song $it|Singer").hashCode() }.toSet().size)
        for (i in 1..60) { val t = madeTones("Song $i|x"); for (c in listOf(t.glow, t.second, t.accent, t.deep)) assertTrue(c.alpha == 1f) } }

    /** Sound begins with the first bytes, not with the first quarter of a megabyte; and what is read is right, however it drips in. */
    @Test fun theFirstBytesAreEnough() { val data = ByteArray(700_000).also { java.util.Random(3).nextBytes(it) }; val s = com.sun.net.httpserver.HttpServer.create(java.net.InetSocketAddress("127.0.0.1", 0), 0); s.executor = java.util.concurrent.Executors.newCachedThreadPool()
        s.createContext("/") { x -> val m = Regex("bytes=(\\d+)-(\\d*)").find(x.requestHeaders.getFirst("Range").orEmpty())!!; val from = m.groupValues[1].toInt(); val to = (m.groupValues[2].toIntOrNull() ?: data.lastIndex).coerceAtMost(data.lastIndex)
            x.responseHeaders.add("Content-Range", "bytes $from-$to/${data.size}"); x.sendResponseHeaders(206, (to - from + 1).toLong()); runCatching { x.responseBody.use { o -> var at = from; while (at <= to) { val n = minOf(16384, to - at + 1); o.write(data, at, n); o.flush(); at += n; Thread.sleep(60) } } }; x.close() }; s.start()
        val sc = CoroutineScope(SupervisorJob() + Dispatchers.IO); val c = SongCache(dir("sip"), sc) { 1L shl 30 }; val t0 = System.currentTimeMillis(); val e = c.get("k", "http://127.0.0.1:${s.address.port}/a"); e.hold(); val b = ByteArray(8192); val n = e.read(0, b, 0, b.size); val took = System.currentTimeMillis() - t0
        println("FIRST BYTES after $took ms"); assertTrue("$n", n > 0); assertTrue("$took ms; the whole first piece takes 960", took < 600)
        val out = java.io.ByteArrayOutputStream(); out.write(b, 0, n); var at = n.toLong(); while (true) { val k = e.read(at, b, 0, b.size); if (k < 0) break; out.write(b, 0, k); at += k }; assertArrayEquals(data, out.toByteArray()); e.drop(); s.stop(0); sc.cancel() }
    @Test fun aSlowReaderIsOvertaken() = runBlocking { val sc = CoroutineScope(coroutineContext + Job()); val d = dir("race"); val l = Library(d, sc); var wait = 3000L; var gone = false; var second = 0
        fun make(n: String) = Streams(l, SongCache(File(d, n), sc) { 1L shl 20 }, { false }, { second++; delay(100); b }, { null }, { try { delay(wait); a } catch (e: CancellationException) { gone = true; throw e } }, { 5L }, { null }, 200L)
        val t0 = System.currentTimeMillis(); assertEquals(b, make("1").options("song1")); assertTrue(System.currentTimeMillis() - t0 < 1500); assertTrue("the slow one is let go", gone); wait = 20; second = 0; assertEquals(a, make("2").options("song2")); assertEquals("not bothered when the first is quick", 0, second)
        val s = make("3"); s.warm(want); second = 0; wait = 5000; val t1 = System.currentTimeMillis(); assertEquals(a[0], s.of(want)); assertTrue("known beforehand", System.currentTimeMillis() - t1 < 100); sc.cancel() }

    @Test fun tenSongsAheadAndUpToTwentyFive() = runBlocking(Dispatchers.Main) { assertEquals(10, Settings().bufferAhead); val l = List(60) { song("n$it") }; val q = QueueState(l, 4); assertEquals(l.subList(5, 30), Buffer.plan(q, 25)); assertEquals(10, Buffer.plan(q, 10).size); assertEquals("all around", 5, Buffer.plan(QueueState(l.take(6), 2, repeat = Repeat.All), 25).size)
        // From an earlier version three songs become ten once; a choice made after that is left alone.
        val d = dir("tuned"); Library(d, CoroutineScope(Dispatchers.IO)).run { settings { it.copy(tuned = 0, bufferAhead = 3, cacheMb = 1024) }; save() }; val one = Phazr(Shots.Fake(Form.Phone, d)); assertEquals(10 to 2048, one.library.data.value.settings.let { it.bufferAhead to it.cacheMb }); one.library.settings { it.copy(bufferAhead = 5) }; one.library.save(); one.scope.cancel()
        val two = Phazr(Shots.Fake(Form.Phone, d)); assertEquals(5, two.library.data.value.settings.bufferAhead); two.scope.cancel() }
}
