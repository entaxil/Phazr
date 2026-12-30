package app.phazr

import app.phazr.data.*
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test
import java.io.File

/** The way back from Spotify's own page. */
class SpotifyBackTest {
    private fun with(f: suspend (Accounts, () -> String, HashMap<String, String?>) -> Unit) = runBlocking { val s = CoroutineScope(coroutineContext + Job()); val dir = File(System.getProperty("java.io.tmpdir"), "back${System.nanoTime()}"); val box = HashMap<String, String?>(); var went = ""
        val a = Accounts({ box[it] }, { k, v -> box[k] = v }, Library(dir, CoroutineScope(Dispatchers.IO)), s, { went = it }, {}, dir, { true }); a.spotify("0123456789abcdef0123456789abcdef"); f(a, { went }, box); s.cancel(); dir.deleteRecursively(); Unit }
    private fun state(u: String) = u.substringAfter("&state=").substringBefore('&')

    @Test fun everyFormOfTheAnswerCounts() { for (form in listOf("phazr-login://callback?", "phazr-login://callback/?", "PHAZR-LOGIN://callback/?")) for (order in listOf(true, false)) for (end in listOf("", "#_=_")) with { a, went, box -> assertTrue("redirect_uri=phazr-login%3A%2F%2Fcallback" in went()); val st = "state=" + state(went()); assertNotNull(box["spotify.pending"])
        assertTrue(form, a.returned(form + (if (order) "code=AQxyz&$st" else "$st&code=AQxyz") + end)); assertNull("the answer is taken once: $form", box["spotify.pending"]) } }
    @Test fun aRefusalIsSaid() = with { a, went, _ -> assertTrue(a.returned("phazr-login://callback/?error=access_denied&state=" + state(went()))); assertTrue("turned" in a.state.value.wrong.getValue(MusicAccount.Spotify)) }
    @Test fun aForeignAnswerChangesNothing() = with { a, _, box -> val was = box["spotify.pending"]; assertTrue(a.returned("phazr-login://callback/?code=evil&state=wrong")); assertEquals("ours is still awaited", was, box["spotify.pending"]); assertTrue("earlier try" in a.state.value.wrong.getValue(MusicAccount.Spotify)); assertTrue(a.returned("phazr-login://callback")) }
    @Test fun otherLinksAreNotSwallowed() = with { a, _, _ -> for (u in listOf("https://music.youtube.com/watch?v=abcdefghijk", "phazr-login://callbackx?code=1", "phazr-login://other/?code=1", "https://evil.example/phazr-login://callback/?code=1")) assertFalse(u, a.returned(u)) }
    @Test fun aRefusalSaysWhatToDo() { val p = "Active premium subscription required for the owner of the app. When the subscription status changes, it can take a few hours."; for (b in listOf(p, "{\"error\":{\"status\":403,\"message\":\"$p\"}}")) assertTrue(b, "has Premium" in Accounts.refused(b))
        assertTrue("User Management" in Accounts.refused("User not registered in the Developer Dashboard")); assertEquals("Spotify says: Insufficient client scope", Accounts.refused("{\"error\":{\"message\":\"Insufficient client scope\"}}")); for (b in listOf("", "<html>no</html>", "{}")) assertTrue(b, "with its link" in Accounts.refused(b)) }
    @Test fun onlySpotifyListsAreTaken() { val id = "37i9dQZF1DXcBWIGoYBM5M"; for (t in listOf("https://open.spotify.com/playlist/$id", "https://open.spotify.com/playlist/$id?si=abc123", " Listen to this: https://open.spotify.com/intl-de/album/$id?si=1 ", "https://spotify.link/AbCdEf")) assertNotNull(t, Import.spotifyLink(t))
        for (t in listOf("", "hello", "https://open.spotify.com/track/$id", "https://open.spotify.com/collection/tracks", "https://music.youtube.com/playlist?list=PLx", "https://evil.example/playlist/$id")) assertNull(t, Import.spotifyLink(t)) }
    @Test fun youtubeListsAreTakenToo() { for (t in listOf("https://music.youtube.com/playlist?list=PLabc_123-x&si=9", "https://www.youtube.com/watch?v=abcdefghijk&list=PLabc_123-x&index=2", "Look: https://youtube.com/playlist?list=PLabc_123-x")) assertEquals(t, "https://music.youtube.com/playlist?list=PLabc_123-x", Import.youtubeLink(t))
        for (t in listOf("", "https://youtu.be/abcdefghijk", "https://www.youtube.com/playlist?list=WL", "https://music.youtube.com/playlist?list=LM", "https://open.spotify.com/playlist/37i9dQZF1DXcBWIGoYBM5M", "https://evil.example/playlist?list=PLabc")) assertNull(t, Import.youtubeLink(t)) }
}
