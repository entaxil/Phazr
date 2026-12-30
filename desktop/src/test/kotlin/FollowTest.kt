package app.phazr
import app.phazr.data.*
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test
import java.io.File

/** A playlist that came by link stays one list, and only gets what it lacks. */
class FollowTest {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default); private fun lib() = Library(File("build/follow-${System.nanoTime()}"), scope)
    private fun t(id: String, name: String = "Song $id", by: String = "Band $id", s: Int = 200) = Track(id, name, listOf(Ref(by)), seconds = s); private val yt = "https://music.youtube.com/playlist?list=PLa"; private val sp = "https://open.spotify.com/playlist/abc"
    private fun Library.ids(n: Int = 0) = data.value.playlists[n].tracks.map { it.id }
    @Test fun onlyNewSongsCome() { val l = lib(); val (p, n) = l.follow(yt, "Trip", listOf(t("a"), t("b"), t("c"))); assertEquals(3, n); assertEquals(0, l.follow(yt, "Trip", listOf(t("a"), t("b"), t("c"))).second); assertEquals(1, l.data.value.playlists.size)
        // Renamed, put in order and one taken out by hand: that stays.
        l.playlist(p.id) { it.copy(name = "Mine", tracks = listOf(t("c"), t("a"))) }; val r = l.follow(yt, "Trip", listOf(t("d"), t("a"), t("b"), t("c"), t("d"))); assertEquals(1, r.second); assertEquals(listOf("c", "a", "d"), l.ids()); assertEquals("Mine", l.data.value.playlists[0].name); assertEquals(1, l.data.value.playlists.size)
        // Taken out there, it stays here.
        l.follow(yt, "Trip", listOf(t("e"))); assertEquals(listOf("c", "a", "d", "e"), l.ids()); l.follow(sp, "Trip", listOf(t("x"))); assertEquals(2, l.data.value.playlists.size) }
    @Test fun anOlderCopyIsTakenUp() { val l = lib(); l.create("Trip", listOf(t("a"), t("b"), t("c"), t("d"))); l.create("Trip", listOf(t("x"), t("y"), t("z"))); assertEquals(1, l.follow(yt, "trip ", listOf(t("a"), t("b"), t("c"), t("d"), t("e"))).second); assertEquals(2, l.data.value.playlists.size); assertEquals(listOf("a", "b", "c", "d", "e"), l.data.value.playlists.first { it.link == yt }.tracks.map { it.id }) }
    @Test fun theSameSongUnderAnotherAddressIsNoNewOne() { val l = lib(); l.follow(sp, "Trip", listOf(t("a", "Halo", "Ann"), t("b", "Rain", "Bob"))); assertEquals(1, l.follow(sp, "Trip", listOf(t("a2", "Halo (Official Video)", "Ann", 201), t("b", "Rain", "Bob"), t("c", "Sun", "Cy"))).second); assertEquals(listOf("a", "b", "c"), l.ids()) }
    @Test fun itIsReadAgain() = runBlocking { val l = lib(); val a = Accounts({ null }, { _, _ -> }, l, scope, { }, { }, null, { true }); l.follow(yt, "Trip", listOf(t("a"))); val id = l.data.value.playlists[0].id; a.listed = { listOf(t("a"), t("b")) }; assertEquals(1, a.update(id)); assertEquals(0, a.update(id)); a.listed = { throw java.io.IOException("gone") }; assertNull(a.update(id)); assertEquals(listOf("a", "b"), l.ids()); a.listed = { emptyList() }; assertNull(a.update(id)); assertEquals(2, l.ids().size) }
    @Test fun oneListHasOneAddress() { for (x in listOf("https://open.spotify.com/playlist/abc?si=1", "https://open.spotify.com/intl-de/playlist/abc", "Look https://open.spotify.com/playlist/abc?si=2#x")) assertEquals(x, sp, Import.address(x)); for (x in listOf("https://www.youtube.com/playlist?list=PLa&si=3", "https://music.youtube.com/playlist?list=PLa")) assertEquals(yt, Import.address(x)); assertNull(Import.address("Ann - Halo\nBob - Rain")) }
}
