package app.phazr.audio

import app.phazr.data.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

/** The sound of a song, found and ready to be played. */
data class Stream(val url: String, val codec: String, val kbps: Int = 0, val headers: Map<String, String> = emptyMap(), val until: Long = Long.MAX_VALUE, val size: Long = 0, val hls: Boolean = false) {
    val local get() = !url.startsWith("http")
}
class Playable(val track: Track, val stream: Stream)
// A decoder may report the length of a truncated response as the whole song.
internal fun Track.expectedEnd(decoded: Long): Long {
    val known = seconds.toLong() * 1000L
    return if (source == Source.YouTube || source == Source.Server) maxOf(decoded, known)
        else decoded.takeIf { it > 0 } ?: known
}

internal fun Track.interrupted(at: Long, decoded: Long): Boolean {
    val end = expectedEnd(decoded)
    // A catalogue often counts a few seconds more than the song has: when all that came has sounded and only a little is missing, it is simply over.
    if (!live && decoded > 0 && at >= decoded - 2000L && end - at <= minOf(20_000L, end / 8)) return false
    return live || (end > 0 && end - at > minOf(4000L, end / 4))
}


/** What each platform provides: something that makes sound. It knows this song and the next one, not the queue. */
interface Engine {
    interface Listener {
        /** The next song has taken over by itself. */
        fun advanced()
        fun ended()
        fun failed(track: Track, message: String)
        /** The sound was paused from outside: a call, unplugged headphones. */
        fun changed()
        fun measured(track: Track, lufs: Double)
    }
    var listener: Listener?
    val playing: Boolean
    val waiting: Boolean
    val positionMs: Long
    val durationMs: Long
    val bufferedMs: Long
    /** "48 kHz • 24-bit" as it leaves the app. */
    val format: String?
    fun load(p: Playable?, startMs: Long, play: Boolean)
    fun next(p: Playable?)
    fun play()
    fun pause()
    fun seek(ms: Long)
    /** The sound is here and yet nothing is heard: the player is opened anew at the same place. */
    fun again() {}
    /** How this song goes over into the next one that was handed over; null: as the settings have it. */
    fun blend(b: Blend?) {}
    /** Loudness of a stretch of a song that is here, [Blend.RATE] readings a second in dB; null when it can't be had. */
    suspend fun shape(t: Track, from: Long, ms: Long): FloatArray? = null
    /** The song holds its breath without giving up its place, while another one is tasted. */
    fun hush(on: Boolean) {}
    fun taste(p: Playable?, ms: Long = 0) {}
    fun volume(v: Float)
    fun sound(s: SoundSettings)
    fun level(track: Track, lufs: Double?)
    fun release()
}

enum class Repeat { Off, All, One }
data class QueueState(val tracks: List<Track> = emptyList(), val index: Int = -1, val from: String = "", val shuffled: Boolean = false, val repeat: Repeat = Repeat.Off, val once: Boolean = false) {
    val current get() = tracks.getOrNull(index)
    val upNext get() = if (index < 0) emptyList() else tracks.drop(index + 1)
}
data class PlayState(val playing: Boolean = false, val waiting: Boolean = false, val error: String? = null, val stream: Stream? = null, val sleepAt: Long? = null, val sleepAfterSong: Boolean = false)

/** The queue, and what happens when. The same on every platform. */
class Player(private val engine: Engine, private val scope: CoroutineScope, private val library: Library, private val streams: suspend (Track, Boolean) -> Stream) : Engine.Listener {
    private val _queue = MutableStateFlow(QueueState()); val queue: StateFlow<QueueState> = _queue
    private val _state = MutableStateFlow(PlayState()); val state: StateFlow<PlayState> = _state
    private var order: List<Track> = emptyList()
    /** The songs that have had their turn in this queue, and the next time round of a queue that is repeated. */
    private val had = HashSet<String>(); private var round: List<Track>? = null; private var thinning: Job? = null
    /** A list in random order goes round and round; the same recording under a second address, which is left out; and what sounded last, the latest at the end. */
    private var loop = false; private var doubles: Set<String> = emptySet(); private val lately = ArrayList<String>()
    private var station: String? = null; private var stationSeed: String? = null
    /** One song was asked for, by search or as a station: others like it follow, always new ones, and never the same few again. */
    private var endless = false; private var single = false
    /** How lists were repeated before a station came; the next list has it back. */
    private var listRepeat: Repeat? = null
    /** Songs like one that is given, or more of a station that is under way. */
    internal var similar: suspend (String, String?) -> YtMusic.Station = { seed, token -> if (token != null) YtMusic.radioMore(token) else YtMusic.radio(seed) }
    private var loading: Job? = null; private var preparing: Job? = null; private var growing: Job? = null; private var sleeping: Job? = null
    private var prepared: Pair<String, Stream>? = null
    private var retried: String? = null
    private var retryPoint = 0L
    @Volatile private var generation = 0L
    /** Whether there is a network, and a way to keep the device awake while waiting for one. */
    var online: () -> Boolean = { true }; var awake: (Boolean) -> Unit = {}
    /** Says a word to the listener. */ var tell: (String) -> Unit = {}
    private var skipped = 0
    private var reviving: Job? = null; private var outage = 0L; private var tries = 0
    private var stalled = 0; private var lastPosition = -1L
    private var heard = 0L; private var counted = false
    /** A song waiting to be loaded once the user presses play: the app starts silently where it stopped. */
    private var resting = 0L; private var rest = false; private var kicked = -1L; private var begun = 0L; private var found = 0L
    /** Where a song that is still being fetched will begin; until then the engine speaks of the one before. */
    @Volatile private var coming: Long? = null

    val positionMs get() = coming ?: if (rest) resting else engine.positionMs
    val durationMs: Long get() = engine.durationMs.takeIf { it > 0 && !rest && coming == null } ?: ((queue.value.current?.seconds ?: 0) * 1000L)
    val bufferedMs get() = if (coming != null) 0L else engine.bufferedMs
    val format get() = engine.format

    init {
        engine.listener = this
        engine.sound(library.data.value.sound); engine.volume(library.data.value.settings.volume)
        scope.launch { library.data.map { it.sound }.distinctUntilChanged().drop(1).collect { old -> engine.sound(old) } }
        takeUp()
        // Counts what is really heard, and looks ahead.
        scope.launch { var n = 0; while (isActive) { delay(1000)
            // A short underrun may end between engine notifications. Reconcile the
            // spinner without interfering with a pending source change or a retry.
            if (coming != null || rest || tasting) continue
            if (_state.value.waiting && !engine.waiting) sync()
            val at = engine.positionMs
            val stuck = engine.playing && at == lastPosition && (engine.waiting || queue.value.current?.live == false)
            stalled = if (stuck) stalled + 1 else 0
            lastPosition = at
            // Plenty is loaded and the needle stands still: that is not the network. Waiting longer would change nothing.
            if (stalled == 2 && engine.waiting && engine.bufferedMs - at > 4000 && kicked != generation) { kicked = generation; engine.again(); continue }
            // Not one byte of a new song after so long: another address is quicker than more patience.
            if (stalled >= if (at < 500 && engine.bufferedMs < 500 && online()) 12 else 30) {
                stalled = 0
                queue.value.current?.let { failed(it, "Playback stalled. Press play to reconnect.") }
                continue
            }
            if (engine.playing && !engine.waiting && !stuck) { heard += 1000; if (heard >= 10_000 && at > retryPoint + 8000L) { retried = null; outage = 0L; tries = 0; skipped = 0 }; count(); queue.value.current?.let { Heard.mark(it.id, positionMs, durationMs, Meter.take()) }; ahead(); mingle(); if (++n % 10 == 0) { place(); remember() } } } }
    }

    // ---- moments, a taste of other songs, and how one song goes over into the next
    private val _circle = MutableStateFlow<Moment?>(null); /** The stretch that is played over and over. */ val circle: StateFlow<Moment?> = _circle
    /** The stretches of a reel, by the very entry of the queue they belong to. */
    private var clips: java.util.IdentityHashMap<Track, Moment>? = null; private var reel: java.util.IdentityHashMap<Track, Moment>? = null; private var watching: Job? = null
    private fun clip(): Moment? = clips?.let { m -> _queue.value.current?.let { m[it] } }
    /** All these stretches one after the other. */
    fun playMoments(l: List<Moment>, at: Int = 0) { if (l.isEmpty()) return; val own = l.map { it.track.copy() to it }; reel = java.util.IdentityHashMap<Track, Moment>().apply { own.forEach { (t, m) -> put(t, m) } }; play(own.map { it.first }, at, "Moments", once = true) }
    fun circle(m: Moment?) { if (m != null && _queue.value.current?.id != m.track.id) return; _circle.value = m; if (m != null) { seek(m.at); mixed = null; engine.blend(null) }; watch() }
    private fun watch() { if (watching?.isActive == true || _circle.value == null && clips == null) return
        watching = scope.launch { while (_circle.value != null || clips != null) { delay(80); if (coming != null || rest || tasting || !engine.playing) continue; val at = engine.positionMs
            val c = _circle.value; if (c != null) { if (at >= c.at + c.length || at < c.at - 1500) engine.seek(c.at); continue }
            val m = clip() ?: continue; val left = m.at + m.length - at; val v = library.data.value.settings.volume
            if (left <= 0) { if (following() != null) next(false) else { pause(); engine.volume(v); seek(m.at) } } else engine.volume(if (left < 700) v * left / 700f else v) } } }
    private var tasting = false
    /** Lets another song be heard for a moment; with null this one goes on where it was. */
    fun taste(p: Playable?, ms: Long = 0) { if (p == null && !tasting) return; if (!tasting) engine.hush(true); tasting = p != null; engine.taste(p, ms); if (p == null) engine.hush(false) }
    /** Where a song is at its best: a moment of one's own, or its loudest stretch, as far as that is known. */
    suspend fun best(t: Track): Long { library.data.value.moments.firstOrNull { it.track.id == t.id }?.let { return it.at }; val long = (t.seconds.takeIf { it > 0 } ?: 200) * 1000L
        val h = Heard.of(t.id); if (h.count { it > 0f } > Heard.N * 0.6f) { val w = (Heard.N * 12_000L / long).toInt().coerceIn(2, 40); val i = (Heard.N / 10..(Heard.N * 0.85f).toInt() - w).maxByOrNull { k -> var s = 0f; for (x in k until k + w) s += h[x]; s }; if (i != null) return long * i / Heard.N }
        val found = withTimeoutOrNull(500) { (0 until 7).mapNotNull { k -> val at = long * (22 + k * 8) / 100; engine.shape(t, at, 800)?.let { at to it.average() } }.maxByOrNull { it.second } }
        return found?.first?.minus(1000)?.coerceAtLeast(0) ?: (long * 35 / 100) }
    /** How lively a song is, measured once when it is here. */
    suspend fun feel(t: Track): Float? { library.data.value.feel[t.id]?.let { return it }; val long = (t.seconds.takeIf { it > 0 } ?: 200) * 1000L; val a = engine.shape(t, long * 38 / 100, 20_000) ?: return null; return Blend.energy(a).also { library.felt(t.id, it) } }
    private var mixing: Job? = null; private var mixed: String? = null
    /** Looks for the best place to go over into the next song, once both are here. Songs of one album keep the seam they were given. */
    private fun mingle() { val c = _queue.value.current ?: return; if (!library.data.value.sound.blend) { if (mixed != null) { mixed = null; engine.blend(null) }; return }
        val n = following() ?: return; val long = durationMs; val pair = c.id + n.id; if (mixed == pair || mixing?.isActive == true || c.live || n.live || c.id == n.id || clips != null || _circle.value != null || prepared?.first != n.id || long < 60_000 || _state.value.sleepAfterSong) return
        if (c.album != null && (c.album.id != null && c.album.id == n.album?.id || c.album.name.isNotEmpty() && c.album.name == n.album?.name && c.artist == n.artist)) return
        val at = positionMs; if (long - at < 14_000 || at < 5_000) return; val ticket = generation
        mixing = scope.launch { val from = long - 30_000; val tail = engine.shape(c, from, 30_000); val head = if (tail == null) null else engine.shape(n, 0, 16_000); if (tail == null || head == null) { delay(6000); return@launch }
            if (ticket != generation || following()?.id != n.id || prepared?.first != n.id) return@launch; mixed = pair; withContext(Dispatchers.Default) { Blend.plan(tail, from, head) }?.let { if (ticket == generation && mixed == pair) engine.blend(it) } } }
    // ---- the way that was steered
    private var astray: Pair<QueueState, Boolean>? = null
    /** Other songs come next. The way it was going before is kept for [straight]. */
    fun steer(l: List<Track>) { val q = _queue.value; if (q.current == null || l.isEmpty()) return; if (q.from != Steer.NAME) astray = q to loop; growing?.cancel(); thinning?.cancel(); station = null; stationSeed = null; endless = false; loop = false; clips = null; _circle.value = null
        _queue.value = q.copy(tracks = q.tracks.take(q.index + 1) + l, from = Steer.NAME, shuffled = false, once = false, repeat = Repeat.Off); order = _queue.value.tracks; again(); remember() }
    fun steerOn(l: List<Track>) { val q = _queue.value; if (q.from != Steer.NAME || l.isEmpty()) return; _queue.value = q.copy(tracks = q.tracks + l); order = _queue.value.tracks; remember(); ahead() }
    fun straight() { val q = _queue.value; val (was, round) = astray ?: return; astray = null; if (q.from != Steer.NAME) return; _queue.value = q.copy(tracks = q.tracks.take(q.index + 1) + was.upNext.filter { it.id != q.current?.id }, from = was.from, shuffled = was.shuffled, repeat = was.repeat, once = was.once); loop = round; order = was.tracks; refill(); again(); remember() }
    val steered get() = astray != null

    // ---- starting
    fun play(tracks: List<Track>, at: Int = 0, from: String = "", shuffle: Boolean = false, station: String? = null, once: Boolean = false) { place()
        if (tracks.isEmpty()) return
        // A song touched in the list that is being mixed, or Play pressed there, does not end the mixing.
        val stays = !shuffle && !once && station == null && _queue.value.shuffled && from.isNotEmpty() && from == _queue.value.from && tracks.size > 1; val mix = shuffle || stays
        this.station = station; stationSeed = null; growing?.cancel(); thinning?.cancel(); endless = single || station != null; single = false; val was = _queue.value.repeat
        val repeat = if (once) Repeat.Off else if (endless) { if (was != Repeat.Off) listRepeat = was; Repeat.Off } else (listRepeat ?: was).also { listRepeat = null }
        clips = reel; reel = null; astray = null; _circle.value = null; order = tracks; before = emptyList(); had.clear(); round = null; doubles = emptySet(); loop = mix && !once && !endless
        val list = if (!mix) tracks else { val first = tracks.getOrNull(at).takeIf { at > 0 || stays }; val rest = tracks - setOfNotNull(first)
            val done = if (loop) library.data.value.rounds[from].orEmpty() else emptySet(); val left = rest.filter { it.id !in done }
            // Everything has had its turn: the count begins anew.
            if (loop && left.isEmpty()) library.round(from, emptySet()); listOfNotNull(first) + spread(if (loop && (left.isNotEmpty() || first != null)) left else rest, if (first == null) 0 else 1) }
        leave(); retried = null; retryPoint = 0; _queue.value = QueueState(list, if (mix) 0 else at.coerceIn(tracks.indices), from, mix, repeat, once)
        start(0); if (mix) thin()
    }
    /** The Play button of a list: from its first song, or on with the mix when this list is being mixed already. */
    fun playAll(tracks: List<Track>, from: String) = _queue.value.let { q -> play(tracks, 0, from, shuffle = q.shuffled && !q.once && from.isNotEmpty() && q.from == from) }
    /** One song, and a station of songs like it behind. */
    fun playRadio(t: Track, from: String = "Station") {
        single = t.source == Source.YouTube; play(listOf(t), 0, from); if (endless) grow()
    }
    /** Where an episode was left, a few seconds earlier to find the thread again. */
    private fun left(t: Track): Long = if (!t.episode) 0L else library.place(t.id).let { if (it > 15_000) it - 3000 else 0L }
    /** Keeps how far the episode is. Its last words count as heard. */
    private fun place() { val t = _queue.value.current ?: return; if (!t.episode || coming != null || rest) return; val at = engine.positionMs; val all = engine.durationMs
        if (all > 0 && at > all - 30_000 && at > all * 0.95) library.place(t.id, HEARD) else if (at > 5000) library.place(t.id, at) }
    private fun start(at: Long, play: Boolean = true) {
        val t = _queue.value.current ?: return; val ms = if (t.live) 0L else if (at == 0L) clip()?.at ?: left(t) else at; mark(t); refill()
        if (_circle.value?.track?.id != t.id) _circle.value = null; if (tasting) taste(null); if (clips != null) { engine.volume(library.data.value.settings.volume); watch() }
        reviving?.cancel(); reviving = null; generation++; stalled = 0; lastPosition = -1L; rest = false; coming = ms; heard = 0; counted = false; preparing?.cancel(); loading?.cancel()
        // The old song stops at once: the tap has an answer before the network has.
        engine.pause()
        _state.update { it.copy(waiting = play, error = null, stream = null, playing = play) }; if (begun == 0L) begun = System.currentTimeMillis(); found = 0L
        loading = scope.launch {
            try {
                val s = prepared?.takeIf { it.first == t.id }?.second ?: withTimeoutOrNull(45_000L) { streams(t, retried == t.id) } ?: throw java.io.IOException("The connection timed out")
                currentCoroutineContext().ensureActive()
                prepared = null
                engine.level(t, library.loudness(t.id))
                engine.load(Playable(t, s), coming ?: ms, play); coming = null; if (play && begun > 0) found = System.currentTimeMillis() - begun
                _state.update { it.copy(stream = s) }
                sync(); remember()
                if (_queue.value.upNext.isEmpty() && library.data.value.settings.autoplay && t.source == Source.YouTube && _queue.value.repeat == Repeat.Off) grow()
            } catch (e: CancellationException) { throw e } catch (e: Exception) { currentCoroutineContext().ensureActive(); failed(t, e.message ?: "This song can't be played") }
        }
    }

    // ---- controls
    fun toggle() = if (_state.value.playing) pause() else resume()
    fun resume() { if (rest) start(resting) else if (_state.value.error != null) start(positionMs) else if (coming == null) { engine.play(); sync() } }
    fun pause() { if (reviving?.isActive == true) { reviving?.cancel(); reviving = null; _state.update { it.copy(error = null) } }; loading?.takeIf { it.isActive }?.let { it.cancel(); rest = true; resting = coming ?: 0; coming = null }; place(); engine.pause(); _state.update { it.copy(playing = false, waiting = false) }; remember() }
    fun seek(ms: Long) { if (queue.value.current?.live == true) return; queue.value.current?.let { if (it.episode) library.place(it.id, ms.coerceAtLeast(1)) }; lastPosition = ms; if (coming != null) coming = ms else if (rest) resting = ms else engine.seek(ms.coerceIn(0, durationMs.coerceAtLeast(0))) }
    fun next(byHand: Boolean = true) {
        val q = _queue.value; if (q.index < 0) return
        val i = when { !byHand && q.repeat == Repeat.One -> q.index; q.index < q.tracks.lastIndex -> q.index + 1; q.repeat == Repeat.All -> 0; else -> -1 }
        if (i == 0 && q.index == q.tracks.lastIndex) again(q)
        if (i >= 0) jump(i, byHand) else if (byHand) grow { if (_queue.value.index < _queue.value.tracks.lastIndex) jump(_queue.value.index + 1) }
    }
    fun previous() { if (positionMs > 4000 && _queue.value.current?.live != true || _queue.value.index <= 0) { seek(0); resume() } else jump(_queue.value.index - 1) }
    fun jump(i: Int, byHand: Boolean = true) { val was = _queue.value; if (i !in was.tracks.indices) return; place(); leave()
        // Chosen from further down the mix, a song comes forward: those before it still have their turn.
        if (was.shuffled && byHand && i > was.index + 1) _queue.value = was.copy(tracks = was.tracks.toMutableList().apply { add(was.index + 1, removeAt(i)) }, index = was.index + 1) else _queue.update { it.copy(index = i) }; retried = null; retryPoint = 0; begun = 0L; start(0) }
    /** Stands ready where the kept queue stopped. */
    private fun takeUp() {
        library.data.value.let { d -> if (d.queue.isNotEmpty()) { _queue.value = QueueState(d.queue, d.queueIndex.coerceIn(d.queue.indices), d.queueFrom, shuffled = d.queueShuffled, repeat = d.repeat, once = d.queueOnce); order = d.queue
            endless = !d.queueOnce && !(d.queueShuffled && d.queueLoops) && d.queue[_queue.value.index].source == Source.YouTube && (d.queueFrom == "Search" || d.queueFrom.startsWith("Search: ") || d.queueFrom == "Station" || d.queueFrom.startsWith("Station: "))
            // A search from before this was so may still go in circles.
            if (endless && d.repeat == Repeat.All) { listRepeat = Repeat.All; _queue.update { it.copy(repeat = Repeat.Off) } }
            // A list in random order is known by its name: the part of it that was not kept with the queue comes from there.
            if (d.queueShuffled && !d.queueOnce) { loop = d.queueLoops; (if (d.queueFrom == LIKED) d.liked else d.playlists.firstOrNull { it.name == d.queueFrom }?.tracks)?.takeIf { l -> loop && l.any { it.id == _queue.value.current?.id } }?.let { order = it } }
            if (loop) _queue.value.current?.let { had += it.id } else d.queue.take(d.queueIndex + 1).mapTo(had) { it.id }; d.queue.take(d.queueIndex + 1).mapTo(lately) { it.id }; resting = d.queuePosition; rest = true } }
    }
    /** A backup came back: its volume counts, and its queue when there was none. */
    fun restored(queue: Boolean) { engine.volume(library.data.value.settings.volume); if (queue && _queue.value.current == null) takeUp() }
    fun volume(v: Float) { engine.volume(v); library.settings { it.copy(volume = v) } }
    fun stop() { generation++; leave(); pause(); coming = null; engine.load(null, 0, false); _queue.value = QueueState(repeat = _queue.value.repeat); _state.value = PlayState(); rest = false; remember() }

    /** The app was closed on a television: the sound and its decoder go, the song and its place stay. Nothing on its way may still begin to play. */
    fun close() { val t = _queue.value.current ?: return pause(); val at = if (t.live) 0L else positionMs; sleep(null); growing?.cancel(); preparing?.cancel(); preparing = null; prepared = null; pause(); finish()
        rest = true; resting = at; engine.load(null, 0, false); _state.value = PlayState(); remember() }

    // ---- the queue
    fun playOnce(on: Boolean) {
        if (on) { growing?.cancel(); station = null; stationSeed = null; endless = false; order = _queue.value.tracks }
        _queue.update { if (on) it.copy(once = true, repeat = Repeat.Off, shuffled = false) else it.copy(once = false) }
        again(); remember()
    }
    fun cycleRepeat() { listRepeat = null; _queue.update { it.copy(once = false, repeat = Repeat.entries[(it.repeat.ordinal + 1) % 3]) }; again(); remember() }
    fun toggleShuffle() {
        val q = _queue.value; val c = q.current ?: return
        _queue.value = if (q.shuffled) { val i = order.indexOfFirst { it.id == c.id }; if (i >= 0) q.copy(tracks = order, index = i, shuffled = false) else q.copy(shuffled = false) }
        // Songs of the list that were passed over by starting further down belong to the mix as well.
        else { order = q.tracks; had += c.id; doubles = emptySet(); loop = !endless && station == null && stationSeed == null; val before = q.tracks.take(q.index).filter { it.id in had && it.id != c.id }; val rest = (q.tracks.take(q.index).filter { it.id !in had } + q.upNext).filter { it.id != c.id }
            q.copy(tracks = before + c + spread(if (loop) rest.filter { it.id !in done(q.from) } else rest, 0), index = before.size, shuffled = true, once = false) }
        if (_queue.value.shuffled) { mark(c); refill(); thin() } else { thinning?.cancel(); loop = false }; again(); remember()
    }
    private fun done(from: String): Set<String> = library.data.value.rounds[from].orEmpty() + had
    /** The song that plays has had its turn. */
    private fun mark(t: Track) { if (t.live) return; had += t.id; lately -= t.id; lately += t.id; val q = _queue.value; if (q.shuffled && loop && q.from.isNotEmpty()) library.data.value.rounds[q.from].orEmpty().let { if (t.id !in it) library.round(q.from, it + t.id) } }
    /** A list in random order never runs out. Songs that are still without a turn come first; when there are none, the count begins anew and all of them come again, in a new order. */
    private fun refill() { val q = _queue.value; if (!loop || !q.shuffled || q.once || q.upNext.isNotEmpty() || q.current == null) return
        val all = order.filter { it.id !in doubles && !it.live }.distinctBy { it.id }; if (all.size < 2) return; val done = done(q.from); var left = all.filter { it.id !in done }
        if (left.isEmpty()) { had.clear(); library.round(q.from, emptySet()); left = all }
        val cut = (q.index - 60).coerceAtLeast(0); _queue.value = q.copy(tracks = q.tracks.drop(cut) + spread(left, 0), index = q.index - cut) }
    /** The same recording under two addresses counts as one song. Looked up on the side: a long list must not hold up the first song. */
    private fun thin() { thinning?.cancel(); val from = _queue.value.from; val l = order; val (have, new) = done(from).let { d -> l.partition { it.id in d } }; if (new.isEmpty()) return
        thinning = scope.launch { val keep = withContext(Dispatchers.Default) { Twins.missing(new, have) }.mapTo(HashSet()) { it.id }; val twins = new.mapNotNullTo(HashSet()) { t -> t.id.takeIf { it !in keep } }; twins -= had; if (twins.isEmpty() || !_queue.value.shuffled || _queue.value.from != from || order !== l) return@launch
            doubles = twins; val next = following()?.id; _queue.update { x -> x.copy(tracks = x.tracks.filterIndexed { i, t -> i <= x.index || t.id !in twins }) }; refill(); if (following()?.id != next) again(); remember() } }
    /** The order of the next time round of a queue that is repeated. */
    private fun nextRound(q: QueueState): List<Track> = if (!q.shuffled || q.tracks.size < 2) q.tracks else round ?: spread(q.tracks, 0).also { round = it }
    private fun again(q: QueueState) { val l = nextRound(q); round = null; had.clear(); if (l !== q.tracks) _queue.value = q.copy(tracks = l) }
    /** Shuffles, keeps songs of one artist apart, and lets nothing come back soon: what sounded a moment ago waits until most of the others have been. [behind]: how many songs that have not begun yet come before these. */
    private fun spread(l: List<Track>, behind: Int): List<Track> {
        val n = l.size; val gap = if (n <= 6) maxOf(n - 1, 2) else (n * 3 + 4) / 5; val ago = HashMap<String, Int>(); if (n > 1) lately.takeLast(gap).asReversed().forEachIndexed { i, id -> ago[id] = i }
        val left = l.shuffled().toMutableList(); val out = ArrayList<Track>(n)
        while (left.isNotEmpty()) { val last = out.lastOrNull()?.artist; val here = out.size + behind; fun free(t: Track) = (ago[t.id] ?: gap) + here + 1 >= gap
            var first = -1; var best = -1; var seen = 0
            for (i in left.indices) { if (!free(left[i])) continue; if (first < 0) first = i; if (left[i].artist != last) { best = i; break }; if (++seen >= 12) break }
            out += left.removeAt(if (best >= 0) best else first.coerceAtLeast(0)) }
        return out
    }
    /** The same song with better names or a better picture. */
    fun better(t: Track) { _queue.update { q -> q.copy(tracks = q.tracks.map { if (it.id == t.id) t else it }) }; order = order.map { if (it.id == t.id) t else it } }
    fun playNext(t: List<Track>) = insert(t, _queue.value.index + 1)
    fun add(t: List<Track>) {
        if (t.isEmpty()) return
        library.editQueued { it + t }
        if (_queue.value.current == null) play(t, from = "Play later", once = true)
        else insert(t, _queue.value.tracks.size)
    }
    fun playQueued(at: Int = 0) {
        val songs = library.data.value.queuedSongs
        if (at in songs.indices) play(songs, at, "Play later", once = true)
    }
    private fun insert(t: List<Track>, at: Int) {
        if (_queue.value.index < 0) return play(t)
        _queue.update { q -> val l = q.tracks.toMutableList(); l.addAll(at, t); q.copy(tracks = l) }; order = if (_queue.value.shuffled) order + t else _queue.value.tracks; again(); remember()
    }
    fun remove(i: Int) { val q = _queue.value; if (i == q.index || i !in q.tracks.indices) return; order = order - q.tracks[i]; _queue.value = q.copy(tracks = q.tracks.filterIndexed { k, _ -> k != i }, index = if (i < q.index) q.index - 1 else q.index); refill(); again() }
    fun move(a: Int, b: Int) {
        val q = _queue.value; if (a !in q.tracks.indices || b !in q.tracks.indices) return
        val l = q.tracks.toMutableList(); l.add(b, l.removeAt(a)); val c = q.index
        _queue.value = q.copy(tracks = l, index = when { a == c -> b; a < c && b >= c -> c - 1; a > c && b <= c -> c + 1; else -> c }); if (!q.shuffled) order = l; again(); remember()
    }
    /** Empties what is still to come, and hands it back for [bring]. What was shuffled away does not come back by itself later on. */
    fun clearUpNext(): List<Track> { val q = _queue.value; val gone = q.upNext; if (gone.isEmpty()) return gone; before = order; val kept = q.tracks.take(q.index + 1); if (q.shuffled) { val ids = kept.mapTo(HashSet()) { it.id }; order = order.filter { it.id in ids } }; loop = false; _queue.value = q.copy(tracks = kept); again(); return gone }
    private var before: List<Track> = emptyList()
    /** Puts back what was cleared a moment ago. */
    fun bring(l: List<Track>) { val q = _queue.value; if (q.index < 0 || l.isEmpty()) return; if (before.isNotEmpty()) { val ids = l.mapTo(HashSet()) { it.id }; val now = order.mapTo(HashSet()) { it.id }; order = if (before.any { it.id in ids }) before + order.filter { t -> before.none { it.id == t.id } } + l.filter { t -> t.id !in now && before.none { it.id == t.id } } else order + l; before = emptyList() } else order = order + l; if (q.shuffled) loop = !endless && station == null && stationSeed == null; _queue.value = q.copy(tracks = q.tracks.take(q.index + 1) + l + q.upNext.filter { t -> l.none { it.id == t.id } }); again() }

    /** The next song changed: whatever was made ready no longer counts. */
    private fun again() { round = null; mixed = null; mixing?.cancel(); preparing?.cancel(); preparing = null; prepared = null; engine.next(null); ahead() }
    private fun following(): Track? { val q = _queue.value; return when { q.repeat == Repeat.One -> q.current; q.index < q.tracks.lastIndex -> q.tracks[q.index + 1]; q.repeat == Repeat.All -> nextRound(q).firstOrNull(); else -> null } }
    /** Gets the next song ready once this one is under way. */
    private fun ahead() {
        val n = following() ?: return
        if (n.live || prepared?.first == n.id || preparing?.isActive == true || _state.value.sleepAfterSong) return
        // While the song that was asked for is still on its way, nothing else may stand in its way. Some come without their length.
        if (coming != null || _state.value.waiting) return; val left = durationMs - positionMs
        if (positionMs < 2000 && (left > 40_000 || durationMs <= 0)) return
        val ticket = generation
        preparing = scope.launch {
            val s = runCatching { streams(n, false) }.onFailure { if (it is CancellationException) throw it }.getOrNull() ?: run { delay(8000); return@launch }
            currentCoroutineContext().ensureActive()
            if (ticket != generation || following()?.id != n.id || rest) return@launch
            prepared = n.id to s
            engine.level(n, library.loudness(n.id)); if (clips == null && left(n) == 0L) engine.next(Playable(n, s))
        }
        if (_queue.value.upNext.size < 4 && library.data.value.settings.autoplay && (endless || station != null || stationSeed != null)) grow()
    }
    /** Lets the station play on: more songs like these. */
    private fun grow(then: () -> Unit = {}) {
        if (_queue.value.once) return
        growing?.takeIf { it.isActive }?.let { g -> scope.launch { g.join(); if (!g.isCancelled) then() }; return }
        if (_queue.value.tracks.none { it.source == Source.YouTube }) return
        growing = scope.launch { var added = false
            // When a station brings only what is here already, it goes on from another song of the queue.
            for (go in 0 until 4) { val here = _queue.value.tracks.filter { it.source == Source.YouTube }; val seed = (if (go == 0) here.lastOrNull() else here.takeLast(20).randomOrNull()) ?: break
                val got = runCatching { withContext(Dispatchers.Default) { similar(seed.id, station).also { if (station == null) stationSeed = seed.id } } }.onFailure { if (it is CancellationException) throw it }.getOrNull()
                if (got == null) { if (station == null) break; station = null; continue }
                val now = _queue.value.tracks; val have = now.mapTo(HashSet()) { it.id }; val fresh = withContext(Dispatchers.Default) { library.taste().order(Twins.missing(got.tracks.filter { it.id !in have }, now), near = true) }
                station = got.next; if (fresh.isEmpty()) { station = null; continue }
                _queue.update { it.copy(tracks = it.tracks + fresh) }; order = order + fresh; remember(); added = true; break }
            if (added) { then(); ahead() }
        }
    }

    // ---- sleep
    fun sleep(minutes: Int?) {
        sleeping?.cancel(); engine.volume(library.data.value.settings.volume)
        _state.update { it.copy(sleepAt = minutes?.let { m -> System.currentTimeMillis() + m * 60_000L }, sleepAfterSong = false) }
        if (minutes != null) sleeping = scope.launch {
            delay((minutes * 60_000L - 20_000).coerceAtLeast(0)); fun v() = library.data.value.settings.volume
            for (i in 20 downTo 1) { engine.volume(v() * i / 20f); delay(1000) }
            pause(); engine.volume(v()); _state.update { it.copy(sleepAt = null) }
        }
    }
    fun sleepAfterSong() { sleep(null); preparing?.cancel(); preparing = null; prepared = null; _state.update { it.copy(sleepAfterSong = true) }; engine.next(null) }

    // ---- what the engine says
    override fun advanced() { val token = generation; scope.launch {
        if (token != generation || coming != null || rest || prepared == null || prepared?.first != following()?.id) return@launch // the user was faster and chose for himself
        heardOut(); finish(); val q = _queue.value
        val i = when { q.repeat == Repeat.One -> q.index; q.index < q.tracks.lastIndex -> q.index + 1; else -> 0 }
        if (i == 0 && q.index == q.tracks.lastIndex && q.repeat != Repeat.One) again(q); _queue.update { it.copy(index = i) }; _queue.value.current?.let(::mark); refill(); heard = 0; counted = false; generation++; retried = null; retryPoint = 0; stalled = 0; lastPosition = -1L
        _state.update { it.copy(stream = prepared?.second, error = null) }; prepared = null; preparing = null; sync(); remember()
    } }
    override fun ended() { val token = generation; scope.launch {
        if (token != generation || coming != null || rest) return@launch
        val current = _queue.value.current ?: return@launch
        val at = positionMs
        if (current.live || (current.interrupted(at, durationMs) && !library.data.value.sound.skipSilence)) {
            failed(current, "The stream ended early. Press play to reconnect.")
            return@launch
        }
        heardOut(); finish()
        if (_state.value.sleepAfterSong) { _state.update { it.copy(sleepAfterSong = false, playing = false, waiting = false) }; rest = true; resting = 0; next(false); pause(); return@launch }
        val q = _queue.value
        if (following() != null) next(false) else { rest = true; resting = 0; _state.update { it.copy(playing = false, waiting = false) }; /* Without a station the song can still be played again. */ if (library.data.value.settings.autoplay && q.current?.source == Source.YouTube) grow { if (rest && _queue.value.index == q.index) next(false) } }
    } }
    override fun failed(track: Track, message: String) {
        val token = generation
        scope.launch {
            if (token != generation || rest || track.id != _queue.value.current?.id) return@launch
            val at = if (track.live) 0L else positionMs.takeIf { it > 0 } ?: lastPosition.coerceAtLeast(0L)
            preparing?.cancel()
            preparing = null
            prepared = null
            // It went on well since the last mending: this is a new break, and gets its own.
            if (retried == track.id && at > retryPoint + 10_000) retried = null
            // The network has gone, not the song: it goes on from here by itself as soon as there is one again.
            val here = online(); val now = System.currentTimeMillis()
            val lost = !here || LOST.any { message.startsWith(it) }
            if (_state.value.playing && lost && (!here || retried == track.id) && (outage == 0L || now - outage < LONGEST) && (!here || tries < 8)) {
                if (outage == 0L) outage = now; if (here) tries++; generation++; retried = track.id; resting = at; rest = true; coming = null
                engine.pause(); _state.update { it.copy(error = "Waiting for the connection", playing = true, waiting = true) }; remember()
                reviving?.cancel(); reviving = scope.launch { try { awake(true); delay(minOf(1500L * maxOf(tries, 1), 12_000L)); while (!online() && System.currentTimeMillis() - outage < LONGEST) delay(1000) } finally { awake(false) }
                    if (rest && _queue.value.current?.id == track.id) start(resting) }
                return@launch
            }
            if (_state.value.playing && retried != track.id) {
                retryPoint = at
                retried = track.id
                start(at)
                return@launch
            }
            // One song that can't be had does not end the music: a moment to read why, and on to the next. After five in a row something else is wrong.
            val q = _queue.value
            if (_state.value.playing && here && skipped < 5 && q.repeat != Repeat.One && !track.live && following() != null) {
                generation++; retried = track.id; resting = at; rest = true; coming = null; engine.pause()
                _state.update { it.copy(error = message, playing = true, waiting = true) }
                reviving?.cancel(); reviving = scope.launch { delay(1000); if (rest && _queue.value.current?.id == track.id) { skipped++; tell("Skipped “${track.title}”. $message"); next(false) } }
                return@launch
            }
            // Pause at the last position and let Play request a fresh source.
            generation++
            retried = track.id
            resting = at
            rest = true
            coming = null
            engine.pause()
            _state.update { it.copy(error = message, playing = false, waiting = false) }
            remember()
        }
    }

    override fun changed() { sync() }
    override fun measured(track: Track, lufs: Double) { library.measured(track.id, lufs) }
    fun sync() {
        if (coming != null || rest) return
        val playing = engine.playing
        val waiting = playing && engine.waiting
        // Where the time went when a song took long: for the problem report.
        if (begun > 0 && !waiting) { val all = System.currentTimeMillis() - begun; if (playing && all > 2500) app.phazr.data.Trouble.note("slow start", "${queue.value.current?.id} address after $found ms, sound after $all ms, from ${_state.value.stream?.codec}"); begun = 0L }
        _state.update { if (coming != null) it else it.copy(playing = playing, waiting = waiting) }

    }

    private fun count() { val t = _queue.value.current ?: return; if (!counted && !t.live && heard >= minOf(30_000L, (t.seconds * 500L).coerceAtLeast(10_000L))) { counted = true; library.played(t) } }
    /** An episode came to its end by itself. */
    private fun heardOut() { _queue.value.current?.let { if (it.episode) library.place(it.id, HEARD) } }
    private fun finish() { _queue.value.current?.let { if (counted) library.listened(it, (heard / 1000).toInt()) }; counted = false; heard = 0 }
    /** The user goes on to something else. What was heard counts; a song left within its first moments was not wanted now. */
    private fun leave() { val t = _queue.value.current; if (t != null && !counted && !t.live && _state.value.error == null && library.data.value.settings.learns && heard in 1500..25_000 && positionMs < 60_000) library.passed(t); finish() }
    companion object { const val LIKED = "Liked songs"; private const val LONGEST = 20 * 60_000L; private val LOST = listOf("The connection", "No connection", "Playback stalled", "The network", "No answer", "timeout", "Unable to resolve") }
    private fun remember() { val q = _queue.value; library.keepQueue(q, positionMs, loop) }
}
