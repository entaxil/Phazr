package app.phazr.data

import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.JsonElement
import java.io.IOException
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64

enum class MusicAccount(val label: String) { Spotify("Spotify"), YouTube("YouTube Music") }
/** A playlist that lies in one of the user's accounts. */
data class Remote(val service: MusicAccount, val id: String, val name: String, val about: String = "", val art: String? = null) { val key get() = "${service.name}:$id" }

/** The signed-in accounts and their playlists. What proves who the user is goes through [secret] and [keep] into the device's safe, and only ever to the service it belongs to. */
class Accounts(
    private val secret: (String) -> String?, private val keep: (String, String?) -> Unit,
    private val library: Library, private val scope: CoroutineScope,
    private val open: (String) -> Unit, private val say: (String) -> Unit,
    /** Where matches and unsent likes are kept between two starts. */ private val dir: java.io.File? = null, private val online: () -> Boolean = { true },
) {
    data class Work(val name: String, val done: Int, val of: Int)
    data class State(
        val signed: Set<MusicAccount> = emptySet(), val lists: Map<MusicAccount, List<Remote>> = emptyMap(), val busy: Set<MusicAccount> = emptySet(),
        val wrong: Map<MusicAccount, String> = emptyMap(), val work: Work? = null, val told: String? = null,
    )
    private val _state = MutableStateFlow(State()); val state: StateFlow<State> = _state
    private var job: Job? = null

    init { scope.launch(Dispatchers.IO) { val s = buildSet { if (secret(REFRESH) != null) add(MusicAccount.Spotify); if (secret(COOKIE) != null) add(MusicAccount.YouTube) }; _state.update { it.copy(signed = it.signed + s) } } }

    val clientId: String get() = secret(CLIENT).orEmpty()
    /** The client ID from a backup; one that is here already stays, for the sign-in belongs to it. */
    fun client(id: String) { if (clientId.isEmpty() && id.matches(Regex("[0-9a-fA-F]{32}"))) keep(CLIENT, id) }

    // ---- Spotify: its own page in the browser, with PKCE. Phazr never sees the password.
    fun spotify(client: String) {
        val id = client.trim(); if (!id.matches(Regex("[0-9a-fA-F]{32}"))) { fail(MusicAccount.Spotify, "A client ID has 32 letters and digits. Copy it from your Spotify dashboard."); return }
        val verifier = random(64); val state = random(24)
        keep(CLIENT, id); keep(PENDING, "$state $verifier"); _state.update { it.copy(wrong = it.wrong - MusicAccount.Spotify) }
        open("https://accounts.spotify.com/authorize?response_type=code&client_id=$id&scope=${Net.enc(SCOPES)}&code_challenge_method=S256&code_challenge=${challenge(verifier)}&state=$state&redirect_uri=${Net.enc(REDIRECT)}")
    }
    /** The browser came back. Only an answer to our own question counts. */
    fun returned(address: String): Boolean {
        // Spotify and some browsers put a slash behind the address before they add their answer.
        val said = BACK.matchEntire(address.trim())?.groupValues?.get(1) ?: return false
        val q = said.substringBefore('#').split('&').filter { it.isNotEmpty() }.associate { it.substringBefore('=') to java.net.URLDecoder.decode(it.substringAfter('=', ""), "UTF-8") }
        val waiting = secret(PENDING)?.split(' ') ?: return true
        if (waiting.size != 2 || q["state"] != waiting[0]) { fail(MusicAccount.Spotify, "That answer belongs to an earlier try. Press Sign in with Spotify once more."); return true }
        keep(PENDING, null)
        val code = q["code"]; if (code == null) { fail(MusicAccount.Spotify, if (q["error"] == "access_denied") "You turned the sign-in down." else "Spotify refused the sign-in (${q["error"]})."); return true }
        scope.launch { attempt(MusicAccount.Spotify) {
            token(mapOf("grant_type" to "authorization_code", "code" to code, "redirect_uri" to REDIRECT, "client_id" to clientId, "code_verifier" to waiting[1]))
            _state.update { it.copy(signed = it.signed + MusicAccount.Spotify) }; lists(MusicAccount.Spotify)
        } }
        return true
    }
    private val gate = Mutex(); @Volatile private var access: String? = null; @Volatile private var until = 0L
    private suspend fun token(form: Map<String, String>) {
        val r = Net.guarded("https://accounts.spotify.com/api/token", form = form)
        if (r.code == 400 || r.code == 401) { val d = runCatching { json.parseToJsonElement(r.body) }.getOrNull(); if (d["error"].str == "invalid_grant") throw SignedOut(); throw IOException(d["error_description"].str ?: "Spotify refused the sign-in") }
        if (r.code !in 200..299) throw HttpError(r.code, "https://accounts.spotify.com/")
        val d = json.parseToJsonElement(r.body); access = d["access_token"].str ?: throw IOException("Spotify sent no key"); until = System.currentTimeMillis() + ((d["expires_in"].long ?: 3600) - 60) * 1000
        d["refresh_token"].str?.let { keep(REFRESH, it) }
    }
    private suspend fun bearer(anew: Boolean = false): String = gate.withLock {
        val now = access; if (now != null && !anew && System.currentTimeMillis() < until) return@withLock now
        token(mapOf("grant_type" to "refresh_token", "refresh_token" to (secret(REFRESH) ?: throw SignedOut()), "client_id" to clientId)); access!!
    }
    private suspend fun api(path: String): JsonElement {
        var anew = false; var waits = 0
        while (true) {
            val r = Net.guarded("https://api.spotify.com/v1/$path", mapOf("Authorization" to "Bearer ${bearer(anew)}"))
            when {
                r.code in 200..299 -> return withContext(Dispatchers.Default) { json.parseToJsonElement(r.body) }
                r.code == 401 && !anew -> anew = true
                r.code == 429 && waits < 4 -> { waits++; delay((r.after ?: 3).coerceIn(1, 60) * 1000L) }
                r.code == 403 -> throw IOException(refused(r.body))
                r.code >= 500 && waits < 3 -> { waits++; delay(1000L * waits) }
                else -> throw HttpError(r.code, "https://api.spotify.com/")
            }
        }
    }
    private suspend fun pages(path: String, each: (JsonElement) -> Unit) { var at = 0
        while (at < PlaylistFiles.LIMIT) { val d = api("$path${if ('?' in path) '&' else '?'}limit=50&offset=$at"); val rows = d["items"].list; rows.forEach(each); at += rows.size; if (rows.isEmpty() || at >= (d["total"].long ?: Long.MAX_VALUE) || d["total"] == null && rows.size < 50) return } }
    private suspend fun spotifyLists(): List<Remote> { val out = arrayListOf(Remote(MusicAccount.Spotify, LIKED, "Liked on Spotify", "Your liked songs"))
        pages("me/playlists") { p -> val id = p["id"].str ?: return@pages; out += Remote(MusicAccount.Spotify, id, p["name"].str.orEmpty().ifBlank { "Playlist" }, listOfNotNull((p.at("items", "total").long ?: p.at("tracks", "total").long)?.let { "$it songs" }, p.at("owner", "display_name").str).joinToString(" • "), p["images"].at(0, "url").str) }
        return out }
    private suspend fun spotifySongs(id: String): List<Import.Wanted> { val out = ArrayList<Import.Wanted>(); if (id != LIKED && !id.matches(Regex("[A-Za-z0-9]+"))) throw IOException("Unknown playlist")
        pages(if (id == LIKED) "me/tracks" else "playlists/$id/items") { row -> song(row)?.let { out += it } }; return out }

    // ---- YouTube Music: Google's own page in a window of the app; its cookie stays in the safe
    fun youtube(cookie: String) { if (YtMusic.proof(cookie) == null) { fail(MusicAccount.YouTube, "Google didn't finish the sign-in. Try again."); return }
        keep(COOKIE, cookie); _state.update { it.copy(signed = it.signed + MusicAccount.YouTube, wrong = it.wrong - MusicAccount.YouTube) }; refresh(MusicAccount.YouTube) }
    private fun cookie() = secret(COOKIE) ?: throw SignedOut()

    fun signOut(s: MusicAccount) { when (s) { MusicAccount.Spotify -> { keep(REFRESH, null); keep(PENDING, null); access = null; until = 0 }; MusicAccount.YouTube -> { keep(COOKIE, null); library.settings { it.copy(likeSync = false) } } }
        _state.update { it.copy(signed = it.signed - s, lists = it.lists - s, wrong = it.wrong - s) } }

    // ---- both
    private class SignedOut : IOException("Your sign-in has run out. Sign in again.")
    private fun fail(s: MusicAccount, why: String) = _state.update { it.copy(wrong = it.wrong + (s to why)) }
    private suspend fun attempt(s: MusicAccount, f: suspend () -> Unit) { _state.update { it.copy(busy = it.busy + s, wrong = it.wrong - s) }
        try { f() } catch (e: CancellationException) { throw e } catch (e: Exception) { if (e is SignedOut || e is YtMusic.SignedOut) signOut(s); fail(s, words(e)) } finally { _state.update { it.copy(busy = it.busy - s) } } }
    private fun words(e: Exception) = if (e is java.net.UnknownHostException || e is java.net.ConnectException || e is java.net.SocketTimeoutException) "No connection" else e.message ?: "That didn't work"
    private suspend fun lists(s: MusicAccount) { val l = when (s) { MusicAccount.Spotify -> spotifyLists(); MusicAccount.YouTube -> YtMusic.mine(cookie()).map { Remote(s, it.id, if (it.id == YtMusic.LIKED) "Liked on YouTube Music" else it.title, it.subtitle, it.art) } }; _state.update { it.copy(lists = it.lists + (s to l)) } }
    fun refresh(s: MusicAccount) { if (s in _state.value.busy) return; scope.launch { attempt(s) { lists(s) } } }

    /** Brings lists into the library. A list that came before gets the songs it lacks; nothing is taken away from it. */
    fun bring(all: List<Remote>, quiet: Boolean = false) { if (job?.isActive == true || all.isEmpty()) return
        job = scope.launch { var songs = 0; var missed = 0; val failed = ArrayList<String>()
            try { for ((n, r) in all.withIndex()) { val title = if (all.size > 1) "${r.name} (${n + 1} of ${all.size})" else r.name; fun at(done: Int, of: Int) { if (!quiet) _state.update { it.copy(work = Work(title, done, of), told = null) } }
                at(0, 0)
                try {
                    val tracks = when (r.service) {
                        MusicAccount.YouTube -> YtMusic.everything(Card(Kind.Playlist, r.id, r.name, art = r.art), cookie()) { at(it, 0) }
                        MusicAccount.Spotify -> { val w = spotifySongs(r.id); val found = match(w) { at(it, w.size) }; missed += w.size - found.size; found }
                    }
                    if (tracks.isEmpty()) failed += r.name else { library.bring("from:${r.key}", r.name, tracks.distinctBy { it.id }); songs += tracks.size }
                } catch (e: CancellationException) { throw e } catch (e: Exception) { if (e is SignedOut || e is YtMusic.SignedOut) { signOut(r.service); fail(r.service, words(e)); failed += r.name; break }; failed += r.name } }
                val text = listOfNotNull("$songs ${if (songs == 1) "song is" else "songs are"} in your library", if (missed > 0) "$missed had no match" else null, if (failed.isNotEmpty()) "couldn't bring ${failed.take(3).joinToString()}${if (failed.size > 3) " and ${failed.size - 3} more" else ""}" else null).joinToString(" • ")
                if (!quiet) _state.update { it.copy(told = text) }; if (!quiet) say(if (failed.isEmpty()) "Playlists imported" else "Some playlists couldn't be imported")
            } finally { _state.update { it.copy(work = null) }; keepMatches() } } }
    fun stop() { job?.cancel() }
    // ---- lists that came by link
    private val following = Mutex()
    /** Reads a list again and adds what is new in it. Returns how many songs came, or null when it can't be read now. */
    suspend fun update(id: String): Int? = following.withLock { val p = library.data.value.playlists.firstOrNull { it.id == id } ?: return null; val link = p.link ?: return null
        try { val l = withContext(Dispatchers.Default) { listed(link) }; if (l.isEmpty()) return null; withContext(Dispatchers.Default) { library.follow(link, p.name, l) }.second } catch (e: CancellationException) { throw e } catch (e: Exception) { Trouble.note("playlist link", e); null } finally { library.looked(id); keepMatches() } }
    /** All songs behind a link; what was matched before is not looked up again. */
    internal var listed: suspend (String) -> List<Track> = { link -> val f = Import.read(link); f.card?.let { Import.all(it) } ?: match(f.wanted.distinct()) { } }
    private suspend fun follow(now: Long = System.currentTimeMillis()) { for (p in library.data.value.playlists) if (p.link != null && now - p.checked > 6 * 3_600_000L) { if (!online()) return; update(p.id); delay(2000) } }
    // ---- what was matched once stays matched, also after a restart
    private fun name(w: Import.Wanted) = "${w.title}\u0001${w.artist}\u0001${w.seconds}"
    private val book = dir?.let { java.io.File(it, "matches.json") }; @Volatile private var fresh = false
    private val seen: java.util.concurrent.ConcurrentHashMap<String, Track> by lazy { java.util.concurrent.ConcurrentHashMap(runCatching { json.decodeFromString<Map<String, Track>>(book!!.readText()) }.getOrDefault(emptyMap())) }
    private suspend fun keepMatches() { if (!fresh || book == null) return; fresh = false; withContext(NonCancellable + Dispatchers.IO) { runCatching { val t = java.io.File(book.path + ".new"); t.writeText(json.encodeToString(seen.toMap())); if (!t.renameTo(book)) { t.copyTo(book, true); t.delete() } } } }
    /** The user knows better which song was meant: it takes the place of the wrong one here, and at every later import. */
    fun correct(list: String, old: Track, new: Track) { library.playlist(list) { p -> p.copy(tracks = p.tracks.map { if (it.id == old.id) new else it }.distinctBy { it.id }) }
        scope.launch { withContext(Dispatchers.IO) { seen.entries.filter { it.value.id == old.id }.forEach { seen[it.key] = new }; fresh = true }; keepMatches() } }

    // ---- once a day, and at a start after a long time
    init { library.onLike = ::liked; scope.launch { delay(15_000); while (true) { try { follow(); daily() } catch (e: CancellationException) { throw e } catch (_: Exception) {}; delay(30 * 60_000L) } } }
    suspend fun daily(now: Long = System.currentTimeMillis()) { if (!online()) return; val s = library.data.value.settings; push(); if (_state.value.signed.isEmpty() || now - s.syncedAt < 20 * 3_600_000L) return
        if (s.likeSync) pull()
        if (s.autoSync) { val l = library.data.value.playlists.mapNotNull { p -> val k = p.id.removePrefix("from:").takeIf { it != p.id } ?: return@mapNotNull null; val m = MusicAccount.entries.firstOrNull { it.name == k.substringBefore(':') } ?: return@mapNotNull null; Remote(m, k.substringAfter(':'), p.name) }.filter { it.service in _state.value.signed }; if (l.isNotEmpty() && job?.isActive != true) { bring(l, quiet = true); job?.join() } }
        library.settings { it.copy(syncedAt = now) } }

    // ---- likes, to and from YouTube Music
    @kotlinx.serialization.Serializable private data class Hearts(val waiting: Map<String, Boolean> = emptyMap(), val gone: Map<String, Long> = emptyMap(), val pulled: Boolean = false)
    private val hearts = dir?.let { java.io.File(it, "hearts.json") }
    private var heart: Hearts = runCatching { json.decodeFromString<Hearts>(hearts!!.readText()) }.getOrDefault(Hearts()); private val sending = Mutex()
    @Synchronized private fun heart(f: (Hearts) -> Hearts) { heart = f(heart); runCatching { hearts?.writeText(json.encodeToString(heart)) } }
    val unsent: Int get() = heart.waiting.size
    private fun mine(t: Track) = t.source == Source.YouTube && t.id.matches(Regex("[\\w-]{11}"))
    private fun liked(t: Track, on: Boolean) { if (!library.data.value.settings.likeSync || MusicAccount.YouTube !in _state.value.signed || !mine(t)) return
        scope.launch { withContext(Dispatchers.IO) { heart { it.copy(waiting = it.waiting + (t.id to on), gone = if (on) it.gone - t.id else it.gone + (t.id to System.currentTimeMillis())) } }; push() } }
    fun likeSync(on: Boolean) { library.settings { it.copy(likeSync = on) }; if (on) scope.launch { attempt(MusicAccount.YouTube) { pull() } } }
    /** Everything liked here so far goes to the account as well. */
    fun sendLikes() { val l = library.data.value.liked.filter(::mine).map { it.id }.reversed(); scope.launch { withContext(Dispatchers.IO) { heart { it.copy(waiting = l.associateWith { true } + it.waiting) } }; say("Sending ${l.size} likes"); push(); say(if (unsent == 0) "Your likes are in YouTube Music" else "$unsent likes are still waiting") } }
    /** What could not be sent waits for the next time. */
    suspend fun push() { if (!library.data.value.settings.likeSync || heart.waiting.isEmpty() || !online() || !sending.tryLock()) return
        try { while (true) { val (id, on) = heart.waiting.entries.firstOrNull() ?: break
            try { YtMusic.rate(cookie(), id, on) } catch (e: CancellationException) { throw e } catch (e: Exception) { if (e is SignedOut || e is YtMusic.SignedOut) { signOut(MusicAccount.YouTube); fail(MusicAccount.YouTube, words(e)); break }; if ((e as? HttpError)?.code !in listOf(400, 404)) break }
            // Changed again in the meantime, it stays for one more round.
            withContext(Dispatchers.IO) { heart { if (it.waiting[id] == on) it.copy(waiting = it.waiting - id) else it } }; delay(350) } } finally { sending.unlock() } }
    private suspend fun pull() { val l = YtMusic.everything(Card(Kind.Playlist, YtMusic.LIKED, "Liked"), cookie()) { }; val now = System.currentTimeMillis(); val h = heart
        library.mergeLikes(l.filter { h.waiting[it.id] != false && now - (h.gone[it.id] ?: 0L) > 2 * 86_400_000L }, h.pulled); withContext(Dispatchers.IO) { heart { it.copy(pulled = true, gone = it.gone.filterValues { t -> now - t < 7 * 86_400_000L }) } } }

    private suspend fun match(w: List<Import.Wanted>, tell: (Int) -> Unit): List<Track> = coroutineScope { val out = ArrayList<Track>(); var n = 0
        for (part in w.chunked(4)) { out += part.map { x -> async(Dispatchers.IO) { seen[name(x)] ?: try { YtMusic.match(x.title, x.artist, x.seconds)?.also { seen[name(x)] = it; fresh = true } } catch (e: CancellationException) { throw e } catch (_: Exception) { null } } }.awaitAll().filterNotNull(); n += part.size; tell(n) }; out }

    companion object {
        const val REDIRECT = "phazr-login://callback"; const val DASHBOARD = "https://developer.spotify.com/dashboard"
        private val BACK = Regex("phazr-login://callback/?(?:\\?(.*))?", RegexOption.IGNORE_CASE)
        private const val SCOPES = "playlist-read-private playlist-read-collaborative user-library-read"
        private const val CLIENT = "spotify.client"; private const val REFRESH = "spotify.refresh"; private const val PENDING = "spotify.pending"; private const val COOKIE = "youtube.cookie"; private const val LIKED = "liked"
        private fun url64(b: ByteArray) = Base64.getUrlEncoder().withoutPadding().encodeToString(b)
        internal fun random(bytes: Int) = url64(ByteArray(bytes).also { SecureRandom().nextBytes(it) })
        internal fun challenge(verifier: String) = url64(MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray(Charsets.US_ASCII)))
        /** Why Spotify said no. It answers in plain words or in JSON; the two common reasons are put so that one knows what to do. */
        internal fun refused(body: String): String { val said = (json.runCatching { parseToJsonElement(body) }.getOrNull().at("error", "message").str ?: body).trim().takeIf { it.isNotEmpty() && '<' !in it && '{' !in it }?.take(220)
            return when { said == null -> "Spotify refused to share your playlists. You can still import a public playlist with its link."
                "premium" in said.lowercase() -> "Spotify only shares playlists when the account that made the key has Premium. You can still import a public playlist with its link."
                "not registered" in said.lowercase() || "not be registered" in said.lowercase() -> "This Spotify account can't use that key yet. Add it under User Management in the Spotify dashboard, or import a public playlist with its link."
                else -> "Spotify says: $said" } }
        /** One row of a list. The field has been called "track" and "item"; episodes and files of the user's own are left out. */
        internal fun song(row: JsonElement): Import.Wanted? { val t = row["item"].takeIf { it["name"].str != null } ?: row["track"].takeIf { it["name"].str != null } ?: return null; if (t["type"].str.let { it != null && it != "track" }) return null
            val title = t["name"].str?.trim()?.ifEmpty { null } ?: return null; return Import.Wanted(title, t["artists"].list.mapNotNull { it["name"].str }.joinToString(", "), ((t["duration_ms"].long ?: 0) / 1000).toInt()) }
    }
}
