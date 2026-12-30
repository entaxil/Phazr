package app.phazr

import androidx.compose.runtime.*
import androidx.compose.runtime.snapshots.Snapshot
import app.phazr.audio.*
import app.phazr.data.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

/** Songs that will probably be touched next get their address beforehand: the one that waits in the player, and the first ones of the list in sight. Few and calmly, so that YouTube sees nothing unusual. */
class Warm(private val app: Phazr) {
    private var job: Job? = null; private val asked = ArrayDeque<Long>()
    init { app.scope.launch { delay(1200); (app.player.queue.value.current ?: app.library.data.value.recent.firstOrNull())?.let { songs(listOf(it)) } } }
    fun songs(l: List<Track>) { val x = l.filter { it.source == Source.YouTube && !it.live }.take(if (app.platform.metered()) 2 else 5); if (x.isEmpty() || !app.platform.online) return
        job?.cancel(); job = app.scope.launch { delay(250); x.forEachIndexed { i, t -> val now = System.currentTimeMillis(); while (asked.isNotEmpty() && now - asked.first() > 3_600_000L) asked.removeFirst(); if (asked.size >= 90) return@launch
            // The song that is wanted right now goes before those that may be. One that has been asked for is asked for to the end, also when the page changes: it may be the one that was touched.
            while (app.player.state.value.waiting) delay(200); asked.addLast(now); app.scope.launch { try { app.streams.warm(t) } catch (e: CancellationException) { throw e } catch (_: Exception) {} }.join()
            // Where data costs nothing the first song itself is fetched as well: Play has nothing left to wait for.
            if (i == 0 && !app.platform.metered()) app.scope.launch { while (app.songs.busy || app.player.state.value.waiting) delay(300); if (!withContext(Dispatchers.IO) { app.streams.here(t) }) try { app.buffer.one(t) } catch (e: CancellationException) { throw e } catch (_: Exception) {} } } } }
}

/** Several songs at once: held to begin, touched to add or take away. */
class Picks(private val app: Phazr) {
    val l = mutableStateListOf<Track>(); val on get() = l.isNotEmpty()
    /** All songs of the page in sight, and where they stand: "liked", "downloads" or "list:" and its id. */
    var all: List<Track> = emptyList(); private set
    var from by mutableStateOf<String?>(null); private set
    fun page(all: List<Track>, from: String?) { this.all = all; if (this.from != from) this.from = from }
    fun has(id: String) = l.any { it.id == id }
    fun touch(t: Track) { val i = l.indexOfFirst { it.id == t.id }; if (i >= 0) l.removeAt(i) else l += t }
    fun everything() { val x = all.distinctBy { it.id }; Snapshot.withMutableSnapshot { l.clear(); l += x } }
    fun clear() { if (l.isNotEmpty()) l.clear() }
    /** The songs in the order of the page, and the choice is over. */
    fun take(): List<Track> { val ids = l.mapTo(HashSet()) { it.id }; val x = all.filter { it.id in ids }.distinctBy { it.id }; val out = x + l.filter { a -> x.none { it.id == a.id } }; clear(); return out }
    val removes get() = from != null
    fun remove() { val f = from ?: return; val x = take(); val ids = x.mapTo(HashSet()) { it.id }
        when { f == "liked" -> x.filter { app.library.isLiked(it.id) }.forEach { app.library.like(it) }; f == "downloads" -> x.forEach { app.downloads.delete(it.id) }; f.startsWith("list:") -> app.library.playlist(f.removePrefix("list:")) { p -> p.copy(tracks = p.tracks.filter { it.id !in ids }) } }
        app.say(if (x.size == 1) "1 song removed" else "${x.size} songs removed") }
    fun like() { val x = take().filter { !it.live && !app.library.isLiked(it.id) }; x.reversed().forEach { app.library.like(it) }; app.say(if (x.isEmpty()) "Already in Liked songs" else if (x.size == 1) "1 song liked" else "${x.size} songs liked") }
}

/** Keeps chosen lists, and what is played most, on this device: fetched by itself, and only where data costs nothing. */
class Offline(private val app: Phazr) {
    private data class Need(val lists: Set<String>, val songs: List<List<Track>>, val smart: Boolean, val skip: Set<String>)
    private val tried = HashMap<String, Int>(); private var warned = false
    init { app.scope.launch { delay(9000); combine(app.library.data.map { d -> val k = d.settings.keepOffline; Need(k, d.playlists.filter { it.id in k }.map { it.tracks } + if (LIKED in k) listOf(d.liked) else emptyList(), d.settings.smartDownloads, d.settings.offlineSkip) }.distinctUntilChanged(), app.library.history.map { it.size / 12 }.distinctUntilChanged()) { a, _ -> a }
        .collectLatest { delay(3000); while (true) { try { sync() } catch (e: CancellationException) { throw e } catch (e: Exception) { Trouble.note("offline", e) }; delay(10 * 60_000L) } } } }
    fun keeps(id: String) = id in app.library.data.value.settings.keepOffline
    fun keep(id: String, on: Boolean) { val ids = (if (id == LIKED) app.library.data.value.liked else app.library.data.value.playlists.firstOrNull { it.id == id }?.tracks.orEmpty()).mapTo(HashSet()) { it.id }
        app.library.settings { it.copy(keepOffline = if (on) it.keepOffline + id else it.keepOffline - id, offlineSkip = if (on) it.offlineSkip - ids else it.offlineSkip) }
        if (on) tried.clear(); app.say(if (!on) "New songs are no longer downloaded" else if (app.platform.metered()) "Downloads start on Wi-Fi" else "Downloading what is missing") }
    suspend fun sync() { val d = app.library.data.value; val s = d.settings; if (s.keepOffline.isEmpty() && !s.smartDownloads || !app.platform.online || app.platform.metered()) return
        val history = app.library.history.value; val mix = if (s.smartDownloads) withContext(Dispatchers.Default) { Smart.along(d, history) } else emptyList()
        val lists = lists(d); val want = (lists + mix).distinctBy { it.id }.filter { !it.live && (it.source == Source.YouTube || it.source == Source.Server || it.source == Source.Archive) && it.id !in s.offlineSkip }
        // What the mix brought and what has left it since goes again; what the user keeps or fetched himself stays.
        if (s.smartDownloads) { val keep = want.mapTo(HashSet()) { it.id }; val now = app.player.queue.value.current?.id; val gone = s.smartIds.filter { it !in keep && it != now }; gone.forEach { app.downloads.delete(it, byHand = false) }; if (gone.isNotEmpty()) app.library.settings { it.copy(smartIds = it.smartIds - gone.toSet()) } }
        val missing = want.filter { it.id !in d.downloads && app.downloads.jobs.none { j -> j.track.id == it.id } && (tried[it.id] ?: 0) < 2 }; if (missing.isEmpty()) return
        val free = withContext(Dispatchers.IO) { runCatching { app.platform.placed(s.downloadPlace).free }.getOrDefault(-1L) }
        if (free in 0 until (1L shl 30)) { if (!warned) { warned = true; app.say("Offline music waits: less than 1 GB is free") }; return }
        missing.forEach { tried.merge(it.id, 1, Int::plus) }; val own = lists.mapTo(HashSet()) { it.id }; val smart = missing.filter { it.id !in own }.map { it.id }
        if (smart.isNotEmpty()) app.library.settings { it.copy(smartIds = it.smartIds + smart) }; app.downloads.add(missing, auto = true) }
    companion object { const val LIKED = "liked"
        fun lists(d: LibraryData): List<Track> = (if (LIKED in d.settings.keepOffline) d.liked else emptyList()) + d.playlists.filter { it.id in d.settings.keepOffline }.flatMap { it.tracks } }
}

/** What someone who helps needs to know: the app, the device, a few choices, and what went wrong. */
fun Phazr.report(): String { val d = library.data.value; val s = d.settings; val q = player.queue.value.current
    return buildString { appendLine("Phazr ${platform.version} problem report"); appendLine(platform.device); appendLine("Network: " + if (!platform.online) "none" else if (platform.metered()) "mobile or metered" else "Wi-Fi")
        appendLine("Quality: ${s.quality}/${s.mobile}, buffer ${s.bufferAhead}, DNS ${s.dns}, country ${s.region ?: platform.country}"); appendLine("Library: ${d.liked.size} liked, ${d.playlists.size} playlists, ${d.downloads.size} downloads"); appendLine("Signed in: ${accounts.state.value.signed.joinToString().ifEmpty { "no" }}, like sync ${if (s.likeSync) "on" else "off"}")
        if (q != null) appendLine("Playing: ${Trouble.clean(q.title)} (${q.source}, ${if (q.source == Source.YouTube) q.id else "-"}), ${player.state.value.error ?: "no error"}"); appendLine(); val l = Trouble.recent().takeLast(120); appendLine(if (l.isEmpty()) "Nothing has gone wrong lately." else "Latest problems:"); l.forEach { appendLine(it) } } }
