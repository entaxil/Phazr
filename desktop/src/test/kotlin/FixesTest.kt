package app.phazr

import app.phazr.audio.*
import app.phazr.data.*
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class FixesTest {
    private fun bytes(n: String) = javaClass.getResourceAsStream("/$n")!!.readBytes()
    private fun dir(n: String) = File("build/fix-$n-${System.nanoTime()}").apply { mkdirs() }
    private fun song(id: String) = Track(id, id.uppercase(), listOf(Ref("Artist")), seconds = 200, source = Source.YouTube)

    @Test fun onlyTheRealSignatureHolds() { val list = bytes("release-sums.txt"); val sig = bytes("release-sums.sig")
        assertNotNull(Reader.signedAt(list, sig)); assertTrue(Reader.signedAt(list, sig)!! > 1_700_000_000)
        for (i in listOf(0, 40, list.size - 1)) assertNull(Reader.signedAt(list.copyOf().also { it[i] = (it[i] + 1).toByte() }, sig))
        var held = 0; for (i in sig.indices) if (Reader.signedAt(list, sig.copyOf().also { it[i] = (it[i].toInt() xor 1).toByte() }) != null) held++
        // Only the unsigned note in the packet (its key id) and the two check bytes may differ, never what is signed.
        assertTrue("$held changed places went through", held <= 14)
        assertNull(Reader.signedAt(list, ByteArray(0))); assertNull(Reader.signedAt(list, sig.copyOf(200))); assertNull(Reader.signedAt(ByteArray(0), sig))
        assertEquals(64, Reader.sumOf(list.decodeToString())!!.length); assertNull(Reader.sumOf("abc  yt-dlp")); assertNull(Reader.sumOf(list.decodeToString(), "nothing")) }
    /** The real way over the network, when there is one. */
    @Test fun theUpdateComesInWhole() { val f = File(dir("reader"), "yt-dlp"); val at = try { Reader.update(f, 0) } catch (e: java.io.IOException) { org.junit.Assume.assumeNoException(e); 0 }
        assertTrue(f.length() > 1_000_000); assertEquals(at, Reader.update(f, at)); val was = f.lastModified()
        assertThrows(java.io.IOException::class.java) { Reader.update(f, at + 1) }; assertEquals(was, f.lastModified()); assertEquals(listOf("yt-dlp"), f.parentFile.list()!!.toList()) }

    @Test fun aSongShorterThanItsEntryIsOver() { val t = song("a"); assertFalse(t.interrupted(192_000, 192_500)); assertTrue(t.interrupted(120_000, 120_500)); assertTrue(t.interrupted(150_000, 192_000)) }

    @Test fun removedSongsStayAway() = runBlocking { val s = CoroutineScope(coroutineContext + Job()); val l = Library(dir("lib"), s); val id = "from:Spotify:x"
        l.bring(id, "Mine", listOf(song("a"), song("b"))); l.playlist(id) { it.copy(tracks = it.tracks.drop(1)) }
        assertEquals(setOf("a"), l.data.value.playlists.first().dropped); l.playlist(id) { it.copy(tracks = it.tracks + song("a")) }; assertTrue(l.data.value.playlists.first().dropped.isEmpty())
        l.playlist(id) { it.copy(tracks = listOf(song("b"))) }; l.bring(id, "Mine", listOf(song("a"), song("b"), song("c"))); assertEquals(listOf("b", "c"), l.data.value.playlists.first().tracks.map { it.id }); s.cancel() }

    @Test fun aCorrectedMatchIsKept() = runBlocking { val s = CoroutineScope(coroutineContext + Job()); val d = dir("match"); val l = Library(d, s); val id = "from:Spotify:x"; val old = song("aaaaaaaaaaa"); val new = song("bbbbbbbbbbb")
        File(d, "matches.json").writeText(json.encodeToString(mapOf("One\u0001Artist\u0001200" to old))); l.bring(id, "Mine", listOf(old))
        val a = Accounts({ null }, { _, _ -> }, l, s, {}, {}, d, { false }); a.correct(id, old, new); delay(600)
        assertEquals(listOf(new.id), l.data.value.playlists.first().tracks.map { it.id }); assertTrue(new.id in File(d, "matches.json").readText()); assertFalse(old.id in File(d, "matches.json").readText()); s.cancel() }

    @Test fun likesWaitForTheNetworkAndOnlyWhenAsked() = runBlocking { val s = CoroutineScope(coroutineContext + Job()); val d = dir("likes"); val l = Library(d, s)
        val a = Accounts({ if ("ook" in it || "OOK" in it) "SAPISID=x" else "x" }, { _, _ -> }, l, s, {}, {}, d, { false }); delay(300)
        l.like(song("aaaaaaaaaaa")); delay(200); assertEquals("off, nothing is sent", 0, a.unsent)
        l.settings { it.copy(likeSync = true) }; l.like(song("bbbbbbbbbbb")); l.like(Track("/x", "File", source = Source.File)); delay(300); assertEquals(1, a.unsent)
        l.like(song("bbbbbbbbbbb")); delay(300); assertEquals("one song, one word", 1, a.unsent); assertTrue("bbbbbbbbbbb\":false" in File(d, "hearts.json").readText())
        l.mergeLikes(listOf(song("ccccccccccc"), song("aaaaaaaaaaa")), true); assertEquals("ccccccccccc", l.data.value.liked.first().id); assertEquals(1, l.data.value.liked.count { it.id == "aaaaaaaaaaa" }); assertEquals("merged, not sent back", 1, a.unsent); s.cancel() }

    @Test fun theSecondCopyIsWritten() = runBlocking(Dispatchers.Main) { var works = true; val got = ArrayList<String>(); val a = Phazr(object : Platform by Shots.Fake(Form.Phone, dir("copy")) { override suspend fun keepBackup(name: String, text: String) = true; override suspend fun writeCopy(place: String, text: String): Boolean { if (works) got += "$place $text"; return works } })
        a.library.like(song("aaaaaaaaaaa")); a.backups.copyTo("content://x"); delay(800); assertTrue(got.size >= 1 && got[0].startsWith("content://x") && "aaaaaaaaaaa" in got[0]); assertTrue("the place comes back with a restore", "content://x" in got[0].substringAfter(' ')); assertFalse(a.backups.trouble)
        works = false; a.library.like(song("bbbbbbbbbbb")); a.backups.now(); assertTrue(a.backups.trouble); a.scope.cancel() }

    /** A later version, or a broken word, never makes an older one look new. */
    @Test fun onlyANewerVersionCounts() { assertTrue(Updates.newer("1.4.1", "1.4.0")); assertTrue(Updates.newer("1.10.0", "1.9.9")); assertFalse(Updates.newer("1.4.0", "1.4.0")); assertFalse(Updates.newer("1.3.9", "1.4.0")); assertFalse(Updates.newer("latest", "1.4.0")) }

    @Test fun homeKeepsTheOrderOfTheUser() { val all = app.phazr.ui.HomeParts.map { it.first }; val s = Settings()
        assertEquals(all, app.phazr.ui.homeAll(s)); assertEquals(listOf("quick", "recent", "repeat", "new", "feed"), app.phazr.ui.homeParts(s))
        // A part that is newer than the saved order still turns up, and an unknown one is left out.
        val own = app.phazr.ui.homeAll(s.copy(homeOrder = listOf("recent", "gone", "quick", "feed"))); assertEquals(all.toSet(), own.toSet()); assertEquals(all.size, own.size); assertEquals(listOf("recent", "quick"), own.take(2)); assertEquals("feed", own.last())
        assertEquals("1 song", app.phazr.ui.songs(1)); assertEquals("0 songs", app.phazr.ui.songs(0)); assertEquals("2 songs · 1 h 5 min", app.phazr.ui.facts(listOf(song("a").copy(seconds = 3600), song("b").copy(seconds = 300)))) }
}
