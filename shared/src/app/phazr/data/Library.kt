package app.phazr.data

import app.phazr.audio.*
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.*
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import java.io.File
import java.time.*

/** An episode that was heard to its end. */
const val HEARD = -1L
@Serializable data class Playlist(val id: String, val name: String, val tracks: List<Track> = emptyList(), val made: Long = 0, val about: String = "", /** Songs taken out by hand from a list that is kept up to date: they do not come back. */ val dropped: Set<String> = emptySet(), /** Where it was imported from by link; new songs there are added here. */ val link: String? = null, /** When that link was last read. */ val checked: Long = 0)
@Serializable enum class Look { System, Dark, Black, Light }
@Serializable enum class AppFont(val label: String) {
    Wave("Figtree"), Inter("Inter"), Sans("System sans"), Serif("Serif"), Mono("Monospace")
}
@Serializable enum class Stage { Cover, Vinyl, Orbit }
@Serializable enum class Quality(val label: String) { Best("Best"), Balanced("Balanced"), Saver("Data saver") }
@Serializable enum class DnsMode(val label: String) {
    System("System"), Cloudflare("Cloudflare (HTTPS)"), Google("Google (HTTPS)")
}
@Serializable
data class Settings(
    val look: Look = Look.System, val accent: Long? = null, val stage: Stage = Stage.Cover, val motion: Boolean = true, val glass: Boolean = true, val touch3d: Boolean = true,
    val quality: Quality = Quality.Best, val mobile: Quality = Quality.Balanced, val downloads: Quality = Quality.Best, val downloadWifi: Boolean = true,
    /** Where songs are kept (empty: the music folder), and how many arrive side by side. */
    val downloadPlace: String = "", val downloadMany: Int = 2,
    val autoplay: Boolean = true, val volume: Float = 1f, val cacheMb: Int = 2048, val hideExplicit: Boolean = false, val region: String? = null, val language: String? = null,
    val musicFolders: List<String> = emptyList(), val serverHost: String = "", val serverUser: String = "", val lookForUpdates: Boolean = true, val updateLoad: Boolean = false, val lyricsSize: Float = 1f, val lyricsOffset: Int = 0, val letters: Letters = Letters.Own,
    val scale: Float = 1f, val welcomed: Boolean = false, val skipTalk: Boolean = true, val slim: Boolean = false,
    /** The line being sung on the lock screen, missing covers looked up, and the small player when the app is left. */
    val lockLyrics: Boolean = false, val playerLyrics: Boolean = false, val lockPlayer: Boolean = true, val lockAsked: Boolean = false, val findCovers: Boolean = true, val autoFloat: Boolean = false, val floatShape: Int = 0,
    /** In the car: a sound of its own (the name of a preset or of an own sound), music that goes on by itself, and what the sound was before. */
    val carSound: String = "", val carPlay: Boolean = false, val homeSound: SoundSettings? = null, val learns: Boolean = true, val kiss: Boolean = false,
    val appFont: AppFont = AppFont.Wave,
    val dns: DnsMode = DnsMode.System,
    /** The theme in use, a built-in or an own one; null follows [look] and [accent]. */
    /** A copy of the library after every change, and when the last one was made. */
    /** Imported lists are looked at once a day; likes go to and from the YouTube Music account only when asked for. */
    val autoSync: Boolean = true, val likeSync: Boolean = false, val syncedAt: Long = 0, /** A second copy of the backup, in a file of the user's choice. */ val backupCopy: String = "",
    val autoBackup: Boolean = true, val backupAt: Long = 0, /** How many songs of the queue are fetched whole while this one plays. */ val bufferAhead: Int = 10, /** Which of the app's own measures these settings have been given already. */ val tuned: Int = 0,
    /** Home: the order of its parts, and those that are left out. Library: how it is sorted, whether it stands in tiles, and what stays on top. */
    val homeOrder: List<String> = emptyList(), /** The language of the app itself; null follows the phone. */ val appLanguage: String? = null, val homeHidden: Set<String> = setOf("artists", "chart", "because"), /** The categories at the top of Home that are left out, such as Podcasts or Relax. */ val chipsHidden: Set<String> = emptySet(), val librarySort: Int = 0, val libraryGrid: Boolean = false, val pinned: Set<String> = emptySet(),
    /** SoundCloud may help out where YouTube fails. */ val cloud: Boolean = true,
    /** Lists that are kept on the device ("liked" or a playlist), the mix of what is played most, what the user took off by hand, and what the mix brought. */
    val keepOffline: Set<String> = emptySet(), val smartDownloads: Boolean = false, val offlineSkip: Set<String> = emptySet(), val smartIds: Set<String> = emptySet(), /** Songs can be pushed aside: to play next, or to like. */ val swipe: Boolean = true,
    /** The lock screen: a wave that moves with the music, and the line that is being sung. */
    val lockWave: Boolean = true, val lockLine: Boolean = false,
    /** The player: how its line is drawn, the cover's outline and size (null: as the look has it), and the buttons that are left out. */
    val seek: Seek? = null, val coverShape: CoverShape? = null, val coverSize: CoverSize = CoverSize.Large, val playerHidden: Set<String> = PlayerParts.hidden,
    /** The bar at the foot: the order of its tabs, those left out, their names, and whether it folds away. */
    val navOrder: List<String> = emptyList(), val navHidden: Set<String> = NavParts.hidden, val navLabels: Boolean = true, val navFolds: Boolean = true,
    val theme: String? = Themes.SIGNATURE, val themes: List<CustomTheme> = emptyList(),
)
/** A stretch of a song that someone wants to come back to. */
@Serializable data class Moment(val track: Track, val at: Long, val made: Long = 0, val length: Long = 20_000)
/** A sound of the user's own, under a name. */
@Serializable data class OwnSound(val name: String, val sound: SoundSettings)
@Serializable
data class MasterRestore(val quality: Quality, val mobile: Quality, val downloads: Quality, val sound: SoundSettings)

@Serializable
data class LibraryData(
    val liked: List<Track> = emptyList(), val playlists: List<Playlist> = emptyList(), val saved: List<Card> = emptyList(), val recent: List<Track> = emptyList(),
    /** Podcast episodes and how far they were heard. */ val episodes: Map<String, Long> = emptyMap(),
    val downloads: Map<String, Downloaded> = emptyMap(), val stations: List<Track> = emptyList(), val searches: List<String> = emptyList(), val hidden: Set<String> = emptySet(),
    val sound: SoundSettings = SoundSettings(), val settings: Settings = Settings(), val curves: List<EqCurve> = emptyList(), val sounds: List<OwnSound> = emptyList(),
    val queue: List<Track> = emptyList(), val queueIndex: Int = 0, val queueFrom: String = "", val queuePosition: Long = 0, val repeat: Repeat = Repeat.Off, val details: Map<String, Track> = emptyMap(),
    /** Downloads that have not arrived yet. */
    val waiting: List<Track> = emptyList(),
    /** Songs that were left soon after they began: stations learn from them. */
    val passed: List<Passed> = emptyList(),
    val masterRestore: MasterRestore? = null, val queueOnce: Boolean = false, val queueShuffled: Boolean = false, val queueLoops: Boolean = false,
    /** Lists that are being played in random order, and which of their songs have had their turn: none comes again before all have. */
    val rounds: Map<String, Set<String>> = emptyMap(),
    val moments: List<Moment> = emptyList(), /** How lively songs are that were measured, 0 to 1. */ val feel: Map<String, Float> = emptyMap(),
    val queuedSongs: List<Track> = emptyList(),
)
@Serializable data class Downloaded(val track: Track, val file: String, val size: Long, val codec: String, val kbps: Int, val at: Long)
/** One listening: short names, because there are many. */
@Serializable data class Play(val t: Long, val s: Int, val i: String, val n: String, val a: String, val ai: String? = null, val p: String? = null, /** How long the song is. */ val l: Int = 0)

/** Everything that is the user's. It stays in plain files on this device. */
internal enum class SongReaction { Like, Unlike, Hide }

class Library(private val dir: File, private val scope: CoroutineScope) {
    // Each active window sees the action once. Never replay it after restoring a window or library.
    private val events = MutableSharedFlow<SongReaction>(extraBufferCapacity = 8,
        onBufferOverflow = kotlinx.coroutines.channels.BufferOverflow.DROP_OLDEST)
    internal val reactions = events.asSharedFlow()
    private val file = File(dir, "library.json"); private val plays = File(dir, "plays.jsonl"); private val loud = File(dir, "loudness.json")
    private val _data: MutableStateFlow<LibraryData>
    val data: StateFlow<LibraryData> get() = _data
    private val _history = MutableStateFlow<List<Play>>(emptyList()); val history: StateFlow<List<Play>> = _history
    private val levels = java.util.concurrent.ConcurrentHashMap<String, Double>()
    private val dirty = Channel<Unit>(Channel.CONFLATED)
    /** Where the song is. It changes all the time and concerns no page, so it only joins the rest in the file. */
    @Volatile private var spot = 0L

    init {
        dir.mkdirs()
        _data = MutableStateFlow(read(file) ?: read(File(dir, "library.old")) ?: LibraryData()); spot = _data.value.queuePosition
        Net.configureDns(_data.value.settings)
        scope.launch(Dispatchers.IO) {
            _history.value = runCatching { plays.useLines { l -> l.mapNotNull { runCatching { json.decodeFromString<Play>(it) }.getOrNull() }.toList() } }.getOrDefault(emptyList()).takeLast(60_000)
            runCatching { levels.putAll(json.decodeFromString<Map<String, Double>>(loud.readText())) }
        }
        scope.launch(Dispatchers.IO) { for (x in dirty) { delay(400); save() } }
    }
    private fun read(f: File) = runCatching { json.decodeFromString<LibraryData>(f.readText()) }.getOrNull()
    /** Written beside the old file and then swapped: a power cut never leaves half a library. */
    @Synchronized fun save() { runCatching {
        val tmp = File(dir, "library.new"); tmp.writeText(json.encodeToString(_data.value.copy(queuePosition = spot)))
        if (file.exists()) { val old = File(dir, "library.old"); old.delete(); file.renameTo(old) }
        tmp.renameTo(file); loud.writeText(json.encodeToString(levels.toMap()))
    } }
    private inline fun change(f: (LibraryData) -> LibraryData) { _data.update(f); dirty.trySend(Unit) }

    /** What was found out about one of the user's own files; nothing found is remembered as well. */
    fun detail(t: Track) = change { it.copy(details = (if (it.details.size > 4000) it.details.entries.drop(500).associate { e -> e.toPair() } else it.details) + (t.id to t)) }
    fun settings(f: (Settings) -> Settings) {
        change { it.copy(settings = f(it.settings)) }
        Net.configureDns(_data.value.settings)
    }
    fun toggleMaster() = change { d ->
        val s = d.settings
        val saved = d.masterRestore
        if (saved == null) d.copy(
            masterRestore = MasterRestore(s.quality, s.mobile, s.downloads, d.sound),
            settings = s.copy(quality = Quality.Best, mobile = Quality.Best, downloads = Quality.Best),
            sound = d.sound.copy(on = false, even = false, pure = true, speed = 1f, pitch = 1f,
                crossfade = 0, skipSilence = false)
        ) else d.copy(masterRestore = null, sound = saved.sound,
            settings = s.copy(quality = saved.quality, mobile = saved.mobile, downloads = saved.downloads))
    }
    fun sound(f: (SoundSettings) -> SoundSettings) = change { it.copy(sound = f(it.sound)) }
    /** Told of every like and unlike by hand. */
    var onLike: ((Track, Boolean) -> Unit)? = null
    /** Likes that come from the account. */
    fun mergeLikes(l: List<Track>, top: Boolean) = change { d -> val have = d.liked.mapTo(HashSet()) { it.id }; val add = l.filter { it.id !in have }; if (add.isEmpty()) d else d.copy(liked = if (top) add + d.liked else d.liked + add) }
    fun like(t: Track) {
        val after = _data.updateAndGet { d ->
            d.copy(liked = if (d.liked.any { it.id == t.id }) d.liked.filter { it.id != t.id } else listOf(t) + d.liked)
        }
        dirty.trySend(Unit); onLike?.invoke(t, after.liked.firstOrNull()?.id == t.id)
        if (after.settings.kiss && after.settings.motion)
            events.tryEmit(if (after.liked.firstOrNull()?.id == t.id) SongReaction.Like else SongReaction.Unlike)
    }
    fun isLiked(id: String) = data.value.liked.any { it.id == id }
    fun keep(c: Card) = change { d -> d.copy(saved = if (d.saved.any { it.id == c.id }) d.saved.filter { it.id != c.id } else listOf(c) + d.saved) }
    fun station(t: Track) = change { d -> d.copy(stations = if (d.stations.any { it.id == t.id }) d.stations.filter { it.id != t.id } else listOf(t) + d.stations) }
    fun hide(id: String) {
        val after = _data.updateAndGet { d -> d.copy(hidden = if (id in d.hidden) d.hidden - id else d.hidden + id) }
        dirty.trySend(Unit)
        if (after.settings.kiss && after.settings.motion && id in after.hidden) events.tryEmit(SongReaction.Hide)
    }
    fun searched(q: String) = change { d -> d.copy(searches = (listOf(q) + d.searches.filter { !it.equals(q, true) }).take(20)) }
    fun forgetSearch(q: String?) = change { d -> d.copy(searches = if (q == null) emptyList() else d.searches - q) }
    fun create(name: String, tracks: List<Track> = emptyList()): Playlist { val p = Playlist(java.util.UUID.randomUUID().toString(), name.trim().ifEmpty { "My playlist" }, tracks, System.currentTimeMillis()); change { it.copy(playlists = listOf(p) + it.playlists) }; return p }
    fun playlist(id: String, f: (Playlist) -> Playlist) = change { d -> d.copy(playlists = d.playlists.map { p -> if (p.id != id) p else { val x = f(p); if (!id.startsWith("from:") && p.link == null) x else { val now = x.tracks.mapTo(HashSet()) { it.id }; x.copy(dropped = (p.dropped + p.tracks.map { it.id }).filterTo(LinkedHashSet()) { it !in now }) } } }) }
    /** A list from an account: made once, and later only added to. */
    fun bring(id: String, name: String, tracks: List<Track>) = change { d -> if (d.playlists.none { it.id == id }) d.copy(playlists = listOf(Playlist(id, name, tracks, System.currentTimeMillis())) + d.playlists)
        else d.copy(playlists = d.playlists.map { p -> if (p.id != id) p else { val have = p.tracks.mapTo(HashSet()) { it.id }; p.copy(tracks = p.tracks + tracks.filter { it.id !in have && it.id !in p.dropped }) } }) }
    /** A list that came by link: found again by its link it only gets the songs it lacks, at its end. Songs taken out by hand stay out, and what was renamed or put in order here stays so. */
    fun follow(link: String, name: String, tracks: List<Track>): Pair<Playlist, Int> { val now = System.currentTimeMillis(); val l = tracks.distinctBy { it.id }; val ids = l.mapTo(HashSet()) { it.id }
        // A list that was imported before links were kept is known by its name and its songs.
        fun same(p: Playlist) = p.link == null && !p.id.startsWith("from:") && p.tracks.size >= 3 && p.name.trim().equals(name.trim(), true) && p.tracks.count { it.id in ids } * 10 >= p.tracks.size * 6
        val old = data.value.playlists.let { all -> all.firstOrNull { it.link == link } ?: all.firstOrNull(::same) } ?: return create(name, l).let { p -> change { d -> d.copy(playlists = d.playlists.map { if (it.id == p.id) it.copy(link = link, checked = now) else it }) }; p to l.size }
        val exact = "youtube.com/" in link; var added = 0
        change { d -> d.copy(playlists = d.playlists.map { p -> if (p.id != old.id) p else { val have = p.tracks.mapTo(HashSet()) { it.id }; val new = l.filter { it.id !in have && it.id !in p.dropped }.let { if (exact) it else Twins.missing(it, p.tracks) }; added = new.size; p.copy(tracks = p.tracks + new, link = link, checked = now) } }) }
        return old to added }
    fun looked(id: String) = change { d -> d.copy(playlists = d.playlists.map { if (it.id == id) it.copy(checked = System.currentTimeMillis()) else it }) }
    /** How far an episode was heard, in milliseconds; [HEARD] once it was heard to its end. */
    fun place(id: String): Long = data.value.episodes[id] ?: 0
    fun place(id: String, ms: Long) { if (data.value.episodes[id] == ms) return; change { d -> d.copy(episodes = (d.episodes - id + (id to ms)).let { if (it.size > 3000) it.entries.drop(it.size - 3000).associate { e -> e.key to e.value } else it }) } }
    fun addTo(id: String, t: List<Track>) = playlist(id) { p -> val have = p.tracks.mapTo(HashSet()) { it.id }; p.copy(tracks = p.tracks + t.filter { it.id !in have }) }
    fun delete(id: String) = change { d -> d.copy(playlists = d.playlists.filter { it.id != id }) }
    fun downloaded(d: Downloaded) = change { it.copy(downloads = it.downloads + (d.track.id to d)) }
    fun waiting(l: List<Track>) = change { it.copy(waiting = l) }
    fun forgetDownload(id: String) = change { it.copy(downloads = it.downloads - id) }
    fun keepSound(name: String, s: SoundSettings) = change { d -> d.copy(sounds = d.sounds.filter { it.name != name } + OwnSound(name, s)) }
    fun dropSound(name: String) = change { d -> d.copy(sounds = d.sounds.filter { it.name != name }) }
    fun keepCurve(c: EqCurve) = change { d -> d.copy(curves = listOf(c) + d.curves.filter { it.name != c.name }) }
    fun editQueued(edit: (List<Track>) -> List<Track>) = change { d ->
        d.copy(queuedSongs = edit(d.queuedSongs))
    }
    fun keepQueue(q: QueueState, ms: Long, loops: Boolean = false) { spot = ms; dirty.trySend(Unit); change { d -> val from = (q.index - 40).coerceAtLeast(0); d.copy(queue = q.tracks.drop(from).take(640), queueIndex = (q.index - from).coerceAtLeast(0), queueFrom = q.from, repeat = q.repeat, queueOnce = q.once, queueShuffled = q.shuffled, queueLoops = loops) } }
    fun round(list: String, ids: Set<String>) { if (list.isNotEmpty()) change { d -> d.copy(rounds = (d.rounds - list).let { if (ids.isEmpty()) it else (it + (list to ids)).entries.toList().takeLast(24).associate { x -> x.key to x.value } }) } }

    fun moment(m: Moment) = change { d -> d.copy(moments = (listOf(m.copy(track = m.track.copy())) + d.moments.filterNot { it.track.id == m.track.id && kotlin.math.abs(it.at - m.at) < 3000 }).take(500)) }
    fun forget(m: Moment) = change { d -> d.copy(moments = d.moments - m) }
    fun felt(id: String, v: Float) = change { d -> d.copy(feel = (d.feel + (id to v)).let { if (it.size > 3000) it.entries.drop(500).associate { x -> x.key to x.value } else it }) }
    fun played(t: Track) = change { d -> d.copy(recent = (listOf(t) + d.recent.filter { it.id != t.id }).take(200)) }
    fun listened(t: Track, seconds: Int) {
        val p = Play(System.currentTimeMillis(), seconds, t.id, t.title, t.artists.firstOrNull()?.name.orEmpty(), t.artists.firstOrNull()?.id, t.art, t.seconds)
        _history.update { it + p }; scope.launch(Dispatchers.IO) { runCatching { synchronized(plays) { plays.appendText(json.encodeToString(p) + "\n") } } }
    }
    fun passed(t: Track) = change { d -> d.copy(passed = (d.passed + Passed(System.currentTimeMillis(), t.id, t.artists.firstOrNull()?.name.orEmpty())).takeLast(800)) }
    fun taste() = Taste(if (data.value.settings.learns) history.value else emptyList(), data.value)
    fun clearHistory() { _history.value = emptyList(); scope.launch(Dispatchers.IO) { synchronized(plays) { plays.delete() } }; change { it.copy(recent = emptyList(), passed = emptyList()) } }
    fun loudness(id: String) = levels[id]
    fun measured(id: String, lufs: Double) { levels[id] = lufs; dirty.trySend(Unit) }

    // ---- looking back
    data class Top(val name: String, val sub: String, val art: String?, val id: String?, val plays: Int, val seconds: Int)
    data class Look(val seconds: Int, val plays: Int, val songs: List<Top>, val artists: List<Top>, val hours: List<Int>, val days: Map<LocalDate, Int>, val streak: Int, val fresh: Int)
    fun lookBack(from: Long, zone: ZoneId = ZoneId.systemDefault()): Look {
        val all = history.value; val l = all.filter { it.t >= from }; val before = all.asSequence().filter { it.t < from }.mapTo(HashSet()) { it.a }
        val hours = IntArray(24); val days = HashMap<LocalDate, Int>()
        for (p in l) { val z = Instant.ofEpochMilli(p.t).atZone(zone); hours[z.hour] += p.s; days.merge(z.toLocalDate(), p.s, Int::plus) }
        val songs = l.groupBy { it.i }.values.map { g -> Top(g[0].n, g[0].a, g.last().p, g[0].i, g.size, g.sumOf { it.s }) }.sortedByDescending { it.seconds }
        val artists = l.filter { it.a.isNotEmpty() }.groupBy { it.a }.values.map { g -> Top(g[0].a, "${g.distinctBy { it.i }.size} songs", g.last().p, g.firstNotNullOfOrNull { it.ai }, g.size, g.sumOf { it.s }) }.sortedByDescending { it.seconds }
        var streak = 0; var d = LocalDate.now(zone); if (d !in days) d = d.minusDays(1); while (d in days) { streak++; d = d.minusDays(1) }
        return Look(l.sumOf { it.s }, l.size, songs, artists, hours.toList(), days, streak, artists.count { it.name !in before })
    }

    // ---- backup
    /** [form] 2 holds everything; the ones before left out the queue, the sync of likes, the loudness of songs and [extras]. */
    @Serializable private data class Backup(val app: String = "Phazr", val made: Long = 0, val library: LibraryData, val plays: List<Play> = emptyList(), val levels: Map<String, Double> = emptyMap(), val extras: Map<String, String> = emptyMap(), val form: Int = 0)
    /** All that is the user's but the songs' files and what signs them in: a backup is a plain file that may lie in a cloud. [extras] is what the app keeps elsewhere. */
    fun export(extras: Map<String, String> = emptyMap()): String = json.encodeToString(Backup("Phazr", System.currentTimeMillis(), data.value.copy(waiting = emptyList(), queuePosition = spot), history.value, levels.toMap(), extras, 2))
    /** What a backup gave: how much was added, what is kept elsewhere, and whether a folder it names can't be reached from here. */
    class Restored(val added: Int, val extras: Map<String, String>, val lostFolder: Boolean, val queue: Boolean)
    /** Everything comes back as it was in the backup. Music that is only here stays; folders and files count only when [reaches] finds them. */
    fun import(text: String, reaches: (String) -> Boolean = { File(it).exists() }): Restored {
        val b = json.decodeFromString<Backup>(text); val o = b.library; val x = o.settings; val before = data.value.let { it.liked.size + it.playlists.size + it.saved.size }
        val files = o.downloads.filterValues { reaches(it.file) }; val folders = x.musicFolders.filter(reaches); val place = x.downloadPlace.isEmpty() || x.downloadPlace.startsWith("vol:") || reaches(x.downloadPlace); val copy = x.backupCopy.isNotEmpty() && reaches(x.backupCopy)
        val queue = data.value.queue.isEmpty() && o.queue.isNotEmpty(); if (queue) spot = o.queuePosition
        change { d -> val s = d.settings
            d.copy(
                liked = (d.liked + o.liked).distinctBy { it.id }, saved = (d.saved + o.saved).distinctBy { it.id }, stations = (d.stations + o.stations).distinctBy { it.id }, recent = (d.recent + o.recent).distinctBy { it.id }.take(200),
                playlists = o.playlists.map { q -> val p = d.playlists.firstOrNull { it.id == q.id } ?: return@map q; val l = (q.tracks + p.tracks).distinctBy { it.id }; val now = l.mapTo(HashSet()) { it.id }; q.copy(tracks = l, dropped = (p.dropped + q.dropped).filterTo(LinkedHashSet()) { it !in now }) }.let { l -> d.playlists.filter { p -> l.none { it.id == p.id } } + l },
                curves = (o.curves + d.curves).distinctBy { it.name }, sounds = (o.sounds + d.sounds).distinctBy { it.name }, moments = (d.moments + o.moments).distinctBy { it.track.id to it.at }, feel = d.feel + o.feel, hidden = d.hidden + o.hidden,
                searches = (d.searches + o.searches).distinctBy { it.lowercase() }.take(20), details = d.details + o.details, passed = (d.passed + o.passed).distinct().sortedBy { it.t }.takeLast(800), downloads = files + d.downloads, rounds = d.rounds + o.rounds, episodes = o.episodes + d.episodes, masterRestore = o.masterRestore,
                queuedSongs = d.queuedSongs.ifEmpty { o.queuedSongs },
                // A backup made in the car holds the car's sound; the user's own stands beside it.
                sound = x.homeSound ?: o.sound,
                settings = x.copy(homeSound = null, themes = (x.themes + s.themes).distinctBy { it.id }, welcomed = s.welcomed || x.welcomed, likeSync = if (b.form < 2) s.likeSync else x.likeSync,
                    musicFolders = (folders + s.musicFolders).distinct(), downloadPlace = if (place) x.downloadPlace else s.downloadPlace, backupCopy = if (copy) x.backupCopy else s.backupCopy,
                    smartIds = s.smartIds + x.smartIds.filter { it in files }, backupAt = s.backupAt, syncedAt = s.syncedAt)
            ).let { if (queue) it.copy(queue = o.queue, queueIndex = o.queueIndex, queueFrom = o.queueFrom, repeat = o.repeat, queueOnce = o.queueOnce, queueShuffled = o.queueShuffled, queueLoops = o.queueLoops) else it } }
        b.levels.forEach { (k, v) -> levels.putIfAbsent(k, v) }
        Net.configureDns(_data.value.settings)
        val have = history.value.mapTo(HashSet()) { it.t }; val add = b.plays.filter { it.t !in have }
        if (add.isNotEmpty()) { _history.value = (history.value + add).sortedBy { it.t }; scope.launch(Dispatchers.IO) { synchronized(plays) { plays.writeText(history.value.joinToString("\n", postfix = "\n") { json.encodeToString(it) }) } } }
        return Restored(data.value.let { it.liked.size + it.playlists.size + it.saved.size } - before, b.extras, !place || folders.size < x.musicFolders.size, queue)
    }
}
