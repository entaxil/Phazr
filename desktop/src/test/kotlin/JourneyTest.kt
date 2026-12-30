package app.phazr

import androidx.compose.ui.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.unit.*
import app.phazr.audio.*
import app.phazr.data.*
import app.phazr.ui.*
import kotlinx.coroutines.*
import org.jetbrains.skia.*
import org.junit.Assert.*
import org.junit.Test
import java.io.File

/** Covers that travel, rows that make room, and a tap that has its answer at once. */
@OptIn(ExperimentalComposeUiApi::class, InternalComposeUiApi::class)
class JourneyTest {
    private fun app(n: String) = Phazr(Shots.Fake(Form.Phone, File("build/j-$n-${System.nanoTime()}"))).also { it.library.settings { s -> s.copy(welcomed = true, lookForUpdates = false, tuned = 1) } }
    private class Red(val left: Int, val top: Int, val width: Int)
    private inner class Stage(val a: Phazr) { val sc = ImageComposeScene(824, 1830, Density(2f), coroutineContext = Dispatchers.Main) { PhazrApp(a, Form.Phone) }; var t = 0L; private val b = Bitmap().apply { allocPixels(ImageInfo.makeN32Premul(824, 1830)) }
        suspend fun step(name: String? = null): Red? { t += 16_666_667; val i = sc.render(t); i.readPixels(b, 0, 0); if (name != null) File(Shots.out, "$name.png").writeBytes(i.encodeToData()!!.bytes); i.close(); delay(4)
            var best: Red? = null; for (y in 0 until 1830 step 6) { var from = -1; for (x in 0..824) { val c = if (x < 824) b.getColor(x, y) else 0; val red = (c shr 16 and 255) > 205 && (c shr 8 and 255) < 60 && (c and 255) < 60; if (red && from < 0) from = x; if (!red && from >= 0) { if (best == null || x - from > best!!.width) best = Red(from, y, x - from); from = -1 } } }; return best }
        suspend fun run(n: Int): Red? { var r: Red? = null; repeat(n) { r = step() }; return r }
        suspend fun tap(x: Float, y: Float) { sc.sendPointerEvent(PointerEventType.Press, Offset(x, y)); run(2); sc.sendPointerEvent(PointerEventType.Release, Offset(x, y)) } }
    private fun red() = File("build/red.png").also { f -> val i = java.awt.image.BufferedImage(300, 300, 1); val g = i.createGraphics(); g.color = java.awt.Color(235, 10, 10); g.fillRect(0, 0, 300, 300); g.dispose(); javax.imageio.ImageIO.write(i, "png", f) }.toURI().toString()

    @Test fun theCoverTravelsThereAndBack() = runBlocking(Dispatchers.Main) { val a = app("trip"); val one = Track("r", "Red", listOf(Ref("X")), art = red(), seconds = 100); val pl = a.library.create("Mine", listOf(one) + List(6) { Track("n$it", "Song $it", listOf(Ref("Y")), seconds = 100) }); a.nav.go(Page.Mine); val s = Stage(a); val small = s.run(90)!!
        assertTrue("the row's cover: ${small.width}", small.width in 90..130); s.tap(small.left + 200f, small.top + 40f); val out = List(45) { s.step(if (it in listOf(2, 6, 12)) "own-j-out$it" else null)?.width ?: 0 }; assertEquals(Page.OwnList(pl.id), a.nav.current.page); println("OUT $out"); val big = s.run(20)!!.width
        assertTrue("large at the end: $big", big > 380); assertTrue("never gone on the way: $out", out.drop(2).all { it > small.width * 0.8f }); assertTrue("it grows step by step: $out", out.count { it in small.width + 25..big - 25 } >= 5)
        assertTrue(a.nav.back()); val home = List(45) { s.step(if (it in listOf(2, 6, 12)) "own-j-home$it" else null)?.width ?: 0 }; println("HOME $home"); assertTrue("it shrinks step by step: $home", home.count { it in small.width + 25..big - 25 } >= 5); val end = s.run(20)!!; assertEquals(small.width, end.width); assertEquals(small.top, end.top); s.sc.close(); a.scope.cancel() }

    @Test fun rowsMakeRoom() = runBlocking(Dispatchers.Main) { val a = app("rows"); val l = List(8) { Track("n$it", "Song $it", listOf(Ref("Y")), seconds = 100) }; val one = Track("r", "Red", listOf(Ref("X")), art = red(), seconds = 100); l.forEach { a.library.like(it) }; a.library.like(one); a.nav.go(Page.Mine2("liked")); val s = Stage(a); val was = s.run(80)!!.top
        a.library.like(Track("new", "New", listOf(Ref("Z")), seconds = 90)); val way = List(50) { s.step()!!.top }; println("ROWS $was $way"); assertTrue("one row down", way.last() - was in 120..150); assertTrue("glides: $way", way.toSet().size >= 6); s.sc.close(); a.scope.cancel() }

    @Test fun aSongTwiceInAListIsNoFault() = runBlocking(Dispatchers.Main) { assertEquals(listOf("row:a", "row:b", "row:a#2"), rowKeys(listOf("a", "b", "a"))); val a = app("twice"); val x = Track("same", "Same", listOf(Ref("Y")), seconds = 100); val pl = a.library.create("Twice", List(4) { x }); a.nav.go(Page.OwnList(pl.id)); val s = Stage(a); s.run(40); a.player.play(List(4) { x }, 0); a.nav.show("queue"); s.run(60)
        a.player.move(3, 1); s.run(30); a.player.remove(2); s.run(30); assertEquals(3, a.player.queue.value.tracks.size); s.sc.close(); a.scope.cancel() }

    @Test fun theTouchedSongShowsThatItLoads() = runBlocking(Dispatchers.Main) { val a = app("load"); val l = List(5) { Track("abcdefghi0$it", "Song $it", listOf(Ref("Y")), seconds = 100) }; val pl = a.library.create("Mine", l); a.nav.go(Page.OwnList(pl.id)); val s = Stage(a); s.run(50); a.player.play(l, 1, "Mine"); assertEquals(l[1], a.player.queue.value.current); assertTrue(a.player.state.value.waiting); delay(120); repeat(14) { s.step(if (it == 13) "own-j-load" else null) }; s.sc.close(); a.scope.cancel() }
}
