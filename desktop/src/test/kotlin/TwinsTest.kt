package app.phazr

import androidx.compose.ui.*
import androidx.compose.ui.unit.*
import app.phazr.audio.*
import app.phazr.data.*
import app.phazr.ui.*
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test
import java.io.File

/** All liked songs at once, and no recording twice. */
class TwinsTest {
    private fun t(id: String, name: String, by: String = "The Weeknd", sec: Int = 200) = Track(id, name, listOf(Ref(by)), seconds = sec)
    private fun left(vararg l: Track, have: List<Track> = emptyList()) = Twins.missing(l.toList(), have).map { it.id }
    @Test fun oneRecordingIsTakenOnce() { val a = t("a", "Blinding Lights")
        for (b in listOf(t("b", "Blinding Lights"), t("b", "Blinding Lights (Official Video)", sec = 203), t("b", "Blinding Lights [Official Audio]"), t("b", "The Weeknd - Blinding Lights (Official Music Video)", "TheWeekndVEVO"), t("b", "BLINDING LIGHTS", "The Weeknd - Topic"), t("b", "Blinding Lights", sec = 0), t("a", "Blinding Lights"))) { assertEquals("${b.title} ${b.artist}", listOf("a"), left(a, b)); assertEquals(emptyList<String>(), left(b, have = listOf(a))) }
        assertEquals(listOf("a"), left(t("a", "Déjà Vu (feat. JAY-Z)", "Beyoncé"), t("b", "Deja Vu", "Beyonce"))); assertEquals(listOf("a"), left(t("a", "Under Pressure", "Queen & David Bowie"), t("b", "Under Pressure", "Queen"))) }
    @Test fun otherVersionsStay() { val a = t("a", "Blinding Lights")
        for (b in listOf(t("b", "Blinding Lights (Remix)"), t("b", "Blinding Lights (Live at SoFi)"), t("b", "Blinding Lights", "Some Band"), t("b", "Blinding Lights", sec = 260), t("b", "Blinding Lights (Remastered)"), t("b", "Save Your Tears"), t("b", "Blinding Lights (Chromatics Version)"))) assertEquals("${b.title} ${b.artist}", listOf("a", "b"), left(a, b))
        assertEquals("another script", listOf("a", "b"), left(t("a", "夜に駆ける", "YOASOBI"), t("b", "群青", "YOASOBI"))); assertEquals("signs only", listOf("a", "b"), left(t("a", "???", "X"), t("b", "!!!", "X"))); assertEquals("nobody named", listOf("a", "b"), left(Track("a", "Intro"), Track("b", "Intro"))) }
    @Test fun aSlowYouTubeIsNotWaitedForAlone() = runBlocking { val sc = CoroutineScope(coroutineContext + Job()); val d = File("build/slow-${System.nanoTime()}"); val lib = Library(d, sc); var wait = 5000L; val yt = Stream("https://yt/x?itag=251", "Opus", 160); val cloud = Stream("https://cf/x.mp3", Cloud.NAME, 128); var asked = 0
        val s = Streams(lib, SongCache(File(d, "c"), sc) { 1L shl 20 }, { false }, null, { null }, { delay(wait); listOf(yt) }, System::currentTimeMillis, { asked++; delay(100); cloud }, 200L, 400L); val x = t("abcdefghijk", "Slow"); val n = System.nanoTime()
        assertEquals(cloud, s.of(x)); val ms = (System.nanoTime() - n) / 1_000_000; assertTrue("$ms ms", ms < 1500); assertEquals("cloud:abcdefghijk", s.key(x)); wait = 10; assertEquals("quick again, and YouTube's own", yt, s.of(x)); assertEquals("abcdefghijk:Best", s.key(x)); assertEquals(1, asked); wait = 700
        val y = t("bbbbbbbbbbb", "Not there"); val s2 = Streams(lib, SongCache(File(d, "d"), sc) { 1L shl 20 }, { false }, null, { null }, { delay(wait); listOf(yt) }, System::currentTimeMillis, { null }, 200L, 300L); assertEquals("SoundCloud has nothing: YouTube is waited for", yt, s2.of(y)); assertEquals("bbbbbbbbbbb:Best", s2.key(y)); sc.cancel() }
    @Test fun aLongListIsQuick() { val l = List(6000) { t("s$it", "Song ${it % 3000}", "Artist ${it % 50}") }; Twins.missing(l.take(200), emptyList()); val n = System.nanoTime(); assertEquals(3000, Twins.missing(l, emptyList()).size); val ms = (System.nanoTime() - n) / 1_000_000; println("LONG $ms ms"); assertTrue("$ms ms", ms < 3000) }
    private fun app() = Phazr(Shots.Fake(Form.Phone, File("build/tw-${System.nanoTime()}"))).also { a -> a.library.settings { it.copy(welcomed = true, lookForUpdates = false, tuned = 1) } }
    @Test fun runTwiceNothingComesTwice() = runBlocking(Dispatchers.Main) { val a = app(); val here = t("here", "Already Here"); a.library.downloaded(Downloaded(here, "/x/here.opus", 1L, "Opus", 160, 1L))
        val l = listOf(t("one", "Alpha"), t("two", "Alpha (Official Video)", sec = 201), t("three", "Beta"), t("four", "Already Here (Official Audio)"), here, t("five", "Beta (Live)")); l.forEach { a.library.like(it) }; val liked = a.library.data.value.liked
        repeat(5) { a.downloads.addMissing(liked) }; delay(300); val ids = a.downloads.jobs.map { it.track.id }; println("JOBS $ids"); assertEquals(ids.size, ids.toSet().size); assertTrue("the song and not its video", "one" in ids && "two" !in ids); assertTrue("three" in ids && "five" in ids); assertFalse("four" in ids || "here" in ids); assertEquals(3, ids.size); a.downloads.clear()
        // One that comes by itself is taken over, and its twin stays away.
        a.downloads.add(listOf(l[0]), auto = true); a.downloads.addMissing(liked); delay(300); val j = a.downloads.jobs.toList(); assertEquals(1, j.count { it.track.id == "one" || it.track.id == "two" }); assertFalse(j.first { it.track.id == "one" }.auto); a.downloads.clear(); a.scope.cancel() }
    @OptIn(ExperimentalComposeUiApi::class, InternalComposeUiApi::class)
    @Test fun pictures() = runBlocking(Dispatchers.Main) { val a = app(); val l = listOf("Midnight Phase", "Glass Harbour", "Slow Signal", "Northern Line", "Paper Lanterns", "Afterglow").mapIndexed { i, n -> t("v$i", n, "Nova Demo", 190 + i * 8) } + t("w", "Slow Signal (Official Video)", "Nova Demo", 207); l.forEach { a.library.like(it) }; a.nav.go(Page.Mine2("liked"))
        val sc = ImageComposeScene(824, 1830, Density(2f), coroutineContext = Dispatchers.Main) { PhazrApp(a, Form.Phone, still = true) }; var t = 0L; suspend fun pic(n: String) { repeat(50) { t += 60_000_000; sc.render(t).close(); delay(10) }; File(Shots.out, "own-t-$n.png").writeBytes(sc.render(t).encodeToData()!!.bytes) }
        pic("liked"); fun press(x: Float, y: Float) { sc.sendPointerEvent(androidx.compose.ui.input.pointer.PointerEventType.Press, androidx.compose.ui.geometry.Offset(x, y)); sc.sendPointerEvent(androidx.compose.ui.input.pointer.PointerEventType.Release, androidx.compose.ui.geometry.Offset(x, y)) }; press(150f, 610f); pic("ask"); sc.close()
        for ((n, p) in listOf("home" to Page.Home, "about" to Page.About)) { a.nav.go(p); val s2 = ImageComposeScene(824, 1830, Density(2f), coroutineContext = Dispatchers.Main) { PhazrApp(a, Form.Phone, still = true) }; for (k in 0..50) { s2.render(k * 60_000_000L).close(); delay(10) }; File(Shots.out, "own-t-$n.png").writeBytes(s2.render(3_200_000_000L).encodeToData()!!.bytes); s2.close() }; a.scope.cancel() }
}
