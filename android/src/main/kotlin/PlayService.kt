package app.phazr

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.*
import android.graphics.Bitmap
import android.net.Uri
import android.os.Bundle
import android.os.Looper
import android.view.KeyEvent
import android.widget.RemoteViews
import androidx.annotation.OptIn
import androidx.media3.common.*
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.*
import app.phazr.audio.Repeat
import app.phazr.data.*
import app.phazr.ui.*
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import coil3.SingletonImageLoader
import coil3.request.*
import coil3.toBitmap
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import app.phazr.audio.Player.Companion.LIKED

/** Shows the app's player to Android: notification, lock screen, headsets, watches and cars. */
@OptIn(UnstableApi::class)
class SessionPlayer(private val app: Phazr, private val select: (List<MediaItem>) -> Unit = {}) : SimpleBasePlayer(Looper.getMainLooper()) {
    private val ears = app.scope.launch { combine(app.player.queue, app.player.state, app.verse.line, app.library.data.map { it.liked }.distinctUntilChanged { a, b -> a === b }) { q, s, l, h -> listOf(q, s, l, q.current?.let { t -> h.any { it.id == t.id } }) }.collect { invalidateState() } }
    override fun getState(): State {
        val q = app.player.queue.value; val s = app.player.state.value; val from = (q.index - 20).coerceAtLeast(0); val near = q.tracks.drop(from).take(80)
        val cmd = Player.Commands.Builder().addAll(COMMAND_PLAY_PAUSE, COMMAND_PREPARE, COMMAND_STOP, COMMAND_SEEK_TO_DEFAULT_POSITION, COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM, COMMAND_SEEK_TO_PREVIOUS, COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM, COMMAND_SEEK_TO_NEXT, COMMAND_SEEK_TO_NEXT_MEDIA_ITEM, COMMAND_SEEK_TO_MEDIA_ITEM, COMMAND_SEEK_BACK, COMMAND_SEEK_FORWARD, COMMAND_SET_REPEAT_MODE, COMMAND_SET_SHUFFLE_MODE, COMMAND_GET_CURRENT_MEDIA_ITEM, COMMAND_GET_TIMELINE, COMMAND_GET_METADATA, COMMAND_SET_MEDIA_ITEM, COMMAND_CHANGE_MEDIA_ITEMS, COMMAND_RELEASE).build()
        val b = State.Builder().setAvailableCommands(cmd).setPlayWhenReady(s.playing, PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST).setShuffleModeEnabled(q.shuffled).setRepeatMode(when (q.repeat) { Repeat.Off -> REPEAT_MODE_OFF; Repeat.All -> REPEAT_MODE_ALL; Repeat.One -> REPEAT_MODE_ONE })
            .setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build())
        if (near.isEmpty()) return b.setPlaybackState(STATE_IDLE).build()
        val i = (q.index - from).coerceIn(near.indices)
        return b.setPlaylist(near.mapIndexed { k, t -> val dur = if (k == i) app.player.durationMs else t.seconds * 1000L; MediaItemData.Builder("${from + k}:${t.id}").setMediaItem(item(app, t, line = if (k == i) app.verse.line.value else null, rated = k == i)).setDurationUs(if (dur > 0 && !t.live) dur * 1000 else C.TIME_UNSET).setIsSeekable(!t.live).build() })
            .setCurrentMediaItemIndex(i).setPlaybackState(if (s.waiting) STATE_BUFFERING else STATE_READY).setContentPositionMs(PositionSupplier { app.player.positionMs }).setContentBufferedPositionMs(PositionSupplier { app.player.bufferedMs }).build()
    }
    private fun done(f: () -> Unit): ListenableFuture<*> { f(); return Futures.immediateVoidFuture() }
    override fun handleSetPlayWhenReady(on: Boolean) = done { if (on) app.player.resume() else app.player.pause() }
    override fun handleSetMediaItems(mediaItems: MutableList<MediaItem>, startIndex: Int, startPositionMs: Long) = done {
        val item = mediaItems.getOrNull(startIndex.coerceAtLeast(0)) ?: return@done
        if (item.mediaId == app.player.queue.value.current?.id && item.requestMetadata.searchQuery == null) {
            if (startPositionMs > 0) app.player.seek(startPositionMs)
        } else select(listOf(item))
    }
    override fun handleAddMediaItems(index: Int, mediaItems: MutableList<MediaItem>) = done { select(mediaItems) }
    override fun handlePrepare() = done { }
    override fun handleStop() = done { app.player.pause() }
    override fun handleRelease() = done { ears.cancel() }
    override fun handleSetRepeatMode(m: Int) = done { val w = when (m) { REPEAT_MODE_ALL -> Repeat.All; REPEAT_MODE_ONE -> Repeat.One; else -> Repeat.Off }; repeat(3) { if (app.player.queue.value.repeat != w) app.player.cycleRepeat() } }
    override fun handleSetShuffleModeEnabled(on: Boolean) = done { if (on != app.player.queue.value.shuffled) app.player.toggleShuffle() }
    override fun handleSeek(i: Int, ms: Long, cmd: Int) = done { when (cmd) {
        COMMAND_SEEK_TO_NEXT, COMMAND_SEEK_TO_NEXT_MEDIA_ITEM -> app.player.next(); COMMAND_SEEK_TO_PREVIOUS, COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM -> app.player.previous()
        else -> { val q = app.player.queue.value; val at = (q.index - 20).coerceAtLeast(0) + i; if (at != q.index && i != C.INDEX_UNSET) app.player.jump(at) else app.player.seek(if (ms == C.TIME_UNSET) 0 else ms) } } }
    companion object { fun item(app: Phazr, t: Track, prefix: String = "", browse: Boolean = false, line: String? = null, rated: Boolean = false): MediaItem = MediaItem.Builder().setMediaId(prefix + t.id).setMediaMetadata(MediaMetadata.Builder().setTitle(if (line == null) t.title else "${t.title} • ${t.artist}").setArtist(line?.ifEmpty { null } ?: t.artist).setAlbumTitle(t.album?.name).setArtworkUri(resolveArt(app, t.art, 1000)?.let(Uri::parse)).setIsPlayable(true).setIsBrowsable(false).setMediaType(MediaMetadata.MEDIA_TYPE_MUSIC)
        // OxygenOS and ColorOS leave custom buttons out of their media card and draw a heart of their own, but only for a session that carries a heart rating.
        .setUserRating(if (rated && !t.live) HeartRating(app.library.isLiked(t.id)) else null).build()).build() }
}

/** The cover in full size for the lock screen and the notification, from the same place as in the app; the app's own mark when a song has none. */
@OptIn(UnstableApi::class)
private class Covers(private val c: Context, private val app: Phazr) : androidx.media3.common.util.BitmapLoader {
    private fun mark(seed: String? = null) = seed?.let { runCatching { drawnCover(it, 800).asAndroidBitmap().copy(Bitmap.Config.ARGB_8888, false) }.getOrNull() } ?: android.graphics.BitmapFactory.decodeResource(c.resources, R.drawable.ic_badge)
    override fun supportsMimeType(m: String) = m.startsWith("image/")
    override fun decodeBitmap(d: ByteArray): ListenableFuture<Bitmap> = Futures.immediateFuture(android.graphics.BitmapFactory.decodeByteArray(d, 0, d.size) ?: mark())
    override fun loadBitmap(u: Uri): ListenableFuture<Bitmap> { val f = SettableFuture.create<Bitmap>(); app.scope.launch { try { val b = (SingletonImageLoader.get(c).execute(ImageRequest.Builder(c).data(u.toString()).size(1000).allowHardware(false).build()) as? SuccessResult)?.image?.toBitmap(); f.set(b ?: mark()) } catch (e: Exception) { f.setException(e) } }; return f }
    /** Without a picture's address there is still something to show. */
    override fun loadBitmapFromMetadata(m: MediaMetadata): ListenableFuture<Bitmap>? = m.artworkUri?.let { loadBitmap(it) } ?: Futures.immediateFuture(mark(app.player.queue.value.current?.takeIf { it.art == null }?.seed))
}

@OptIn(UnstableApi::class)
class PlayService : MediaLibraryService() {
    private var session: MediaLibrarySession? = null
    private val app get() = (application as PhazrApplication).phazr
    override fun onCreate() {
        super.onCreate(); (application as PhazrApplication).service = this; setMediaNotificationProvider(DefaultMediaNotificationProvider(this).apply { setSmallIcon(R.drawable.ic_note) }); begin() }
    private var buttons: Job? = null
    private fun begin() { if (session != null) return
        val tree = Tree()
        session = MediaLibrarySession.Builder(this, SessionPlayer(app, tree::start), tree).setBitmapLoader(CacheBitmapLoader(Covers(this, app))).setSessionActivity(PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java).putExtra("player", true), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)).build()
        // Beside play and skip: like, shuffle, repeat, the sound, and more music like this. Android puts as many of them in the bar as fit, the rest behind the dots.
        buttons = app.scope.launch { combine(app.player.queue, app.library.data) { q, d -> listOf(q.current?.let { t -> d.liked.any { it.id == t.id } }, q.shuffled, q.repeat, app.soundNow(), q.current?.live) }.distinctUntilChanged().collect { (on, mix, again, sound, live) ->
            fun b(icon: Int, name: String, cmd: SessionCommand, pic: Int = 0) = CommandButton.Builder(icon).setDisplayName(name).setSessionCommand(cmd).apply { if (pic != 0) setCustomIconResId(pic) }.build()
            session?.setMediaButtonPreferences(ImmutableList.copyOf(listOfNotNull(b(if (on == true) CommandButton.ICON_HEART_FILLED else CommandButton.ICON_HEART_UNFILLED, if (on == true) "Remove from liked songs" else "Like", LIKE), if (live == true) null else b(CommandButton.ICON_RADIO, "More like this", STATION),
                b(if (mix == true) CommandButton.ICON_SHUFFLE_ON else CommandButton.ICON_SHUFFLE_OFF, if (mix == true) "Shuffle is on" else "Shuffle", MIX), b(when (again) { Repeat.One -> CommandButton.ICON_REPEAT_ONE; Repeat.All -> CommandButton.ICON_REPEAT_ALL; else -> CommandButton.ICON_REPEAT_OFF }, "Repeat", AGAIN), b(CommandButton.ICON_UNDEFINED, "Sound: ${sound ?: "own"}", SOUND, R.drawable.car_sound)))) } }
    }
    override fun onGetSession(c: MediaSession.ControllerInfo): MediaLibrarySession? { begin(); return session }
    /** A television doesn't call the service back by itself. */
    override fun onStartCommand(i: Intent?, f: Int, id: Int): Int { begin(); val r = super.onStartCommand(i, f, id); return if (BuildConfig.TV) START_NOT_STICKY else r }
    /** Taken out first, the session's notification goes with it and can't come back. */
    fun end() { buttons?.cancel(); if (carHosts.isNotEmpty()) { carHosts.clear(); (application as PhazrApplication).car.controller(false) }; session?.let { session = null; if (isSessionAdded(it)) removeSession(it); it.player.release(); it.release() } }
    override fun onTaskRemoved(i: Intent?) { val a = application as PhazrApplication; if (BuildConfig.TV) a.curtain.fall() else if (!app.player.state.value.playing) a.hush(); app.library.save() }
    override fun onDestroy() { end(); (application as PhazrApplication).let { if (it.service === this) it.service = null }; super.onDestroy() }

    /** What a car's screen can browse, and what a voice can ask for. */
    private val carHosts = mutableSetOf<MediaSession.ControllerInfo>()
    private inner class Tree : MediaLibrarySession.Callback {
        override fun onPostConnect(session: MediaSession, controller: MediaSession.ControllerInfo) {
            if (!BuildConfig.TV && session.isAutoCompanionController(controller) && carHosts.add(controller)) {
                (application as PhazrApplication).car.controller(true)
            }
        }
        override fun onDisconnected(session: MediaSession, controller: MediaSession.ControllerInfo) {
            if (carHosts.remove(controller) && carHosts.isEmpty()) (application as PhazrApplication).car.controller(false)
        }
        private fun <T> List<T>.pageAt(number: Int, count: Int): List<T> {
            if (number < 0 || count <= 0) return emptyList()
            val offset = number.toLong() * count
            return if (offset >= size) emptyList() else drop(offset.toInt()).take(count)
        }
        private fun pic(id: Int) = Uri.parse("android.resource://$packageName/$id")
        /** How a car lays things out: covers in a grid or rows, and headings between them. */
        private fun look(group: String? = null, folders: Int = 0, songs: Int = 0) = Bundle().apply { group?.let { putString("android.media.browse.CONTENT_STYLE_GROUP_TITLE_HINT", it) }; if (folders > 0) putInt("android.media.browse.CONTENT_STYLE_BROWSABLE_HINT", folders); if (songs > 0) putInt("android.media.browse.CONTENT_STYLE_PLAYABLE_HINT", songs) }
        private fun folder(id: String, name: String, art: String? = null, icon: Int = 0, sub: String? = null, group: String? = null, folders: Int = 0, songs: Int = 0) = MediaItem.Builder().setMediaId(id).setMediaMetadata(MediaMetadata.Builder().setTitle(name).setSubtitle(sub).setArtworkUri(resolveArt(app, art, 400)?.let(Uri::parse) ?: icon.takeIf { it != 0 }?.let(::pic)).setIsBrowsable(true).setIsPlayable(false).setMediaType(MediaMetadata.MEDIA_TYPE_FOLDER_MIXED).setExtras(look(group, folders, songs)).build()).build()
        /** Something to touch that isn't a song. */
        private fun act(id: String, name: String, icon: Int, sub: String? = null, group: String? = null) = MediaItem.Builder().setMediaId(id).setMediaMetadata(MediaMetadata.Builder().setTitle(name).setArtist(sub).setSubtitle(sub).setArtworkUri(pic(icon)).setIsBrowsable(false).setIsPlayable(true).setMediaType(MediaMetadata.MEDIA_TYPE_MUSIC).setExtras(look(group)).build()).build()
        private fun song(t: Track, from: String, group: String? = null) = SessionPlayer.item(app, t, "$from\n").let { x -> if (group == null) x else x.buildUpon().setMediaMetadata(x.mediaMetadata.buildUpon().setExtras(look(group)).build()).build() }
        /** Four tabs, as many as every car shows; all rows large enough for the road. */
        private suspend fun list(id: String): List<MediaItem> { val d = app.library.data.value; return when (id) {
            "root" -> listOf(folder("home", "Home", icon = R.drawable.car_home, folders = 2, songs = 2), folder("lists", "Library", icon = R.drawable.car_library, folders = 2, songs = 1), folder("radio", "Radio", icon = R.drawable.car_radio, songs = 1), folder("sound", "Sound", icon = R.drawable.car_sound, songs = 1))
            "home" -> listOfNotNull(if (app.player.queue.value.current == null && d.recent.isEmpty()) null else act("do\nresume", "Resume playback", R.drawable.car_station, "Continue listening", "Start"), if (d.liked.isEmpty()) null else act("do\nliked", "Shuffle liked songs", R.drawable.car_shuffle, "${d.liked.size} songs", "Start"), if (d.downloads.isEmpty()) null else act("do\ndownloads", "Shuffle downloads", R.drawable.car_load, "Without a network", "Start")) +
                d.recent.take(12).map { song(it, "recent", "Play it again") } + d.playlists.take(6).map { folder("pl:${it.id}", it.name, it.tracks.firstOrNull()?.art, R.drawable.car_list, "${it.tracks.size} songs", "Your playlists") }
            "lists" -> listOf(folder("liked", "Liked songs", icon = R.drawable.car_heart, sub = "${d.liked.size} songs", group = "Yours"), folder("downloads", "Downloads", icon = R.drawable.car_load, sub = "${d.downloads.size} songs", group = "Yours"), folder("recent", "Play it again", icon = R.drawable.car_recent, sub = "What you heard lately", group = "Yours"), folder("own", "On this device", icon = R.drawable.car_library, sub = "Your own files", group = "Yours")) +
                d.playlists.map { folder("pl:${it.id}", it.name, it.tracks.firstOrNull()?.art, R.drawable.car_list, "${it.tracks.size} songs", "Playlists") } + d.saved.sortedBy { it.kind.ordinal }.map { folder("card:${it.id}", it.title, it.art, R.drawable.car_list, it.subtitle, if (it.kind == Kind.Artist) "Artists" else if (it.kind == Kind.Album) "Albums" else "Saved") }
            "sound" -> { val now = app.soundNow(); app.sounds().map { n -> act("sound\n$n", if (n == now) "✓ $n" else n, R.drawable.car_sound, if (n == now) "Playing now" else null, if (d.sounds.any { it.name == n }) "My sounds" else "Studio") } }
            else -> songs(id).take(300).let { l -> (if (l.size > 3 && id != "radio") listOf(act("mix\n$id", "Shuffle all", R.drawable.car_shuffle, "${l.size} songs")) else emptyList()) + l.map { song(it, id) } } } }
        private fun <T> later(f: suspend () -> T): ListenableFuture<T> { val s = SettableFuture.create<T>(); app.scope.launch { try { s.set(f()) } catch (e: Exception) { s.setException(e) } }; return s }
        private suspend fun songs(id: String): List<Track> { val d = app.library.data.value; return when { id == "liked" -> d.liked; id == "recent" -> d.recent; id == "downloads" -> d.downloads.values.sortedByDescending { it.at }.map { it.track }; id == "own" -> app.own ?: runCatching { app.platform.ownMusic(d.settings.musicFolders) }.getOrDefault(emptyList()); id == "radio" -> d.stations.ifEmpty { Radio.near(app.platform.country) }; id.startsWith("pl:") -> d.playlists.firstOrNull { it.id == id.drop(3) }?.tracks.orEmpty(); id.startsWith("card:") -> d.saved.firstOrNull { it.id == id.drop(5) }?.let { if (it.kind == Kind.Artist) YtMusic.artist(it.id).top else openCard(app, it).tracks }.orEmpty(); id.startsWith("find:") -> YtMusic.search(id.drop(5), SearchKind.Songs).entries.filterIsInstance<Song>().map { it.track }; else -> emptyList() } }
        override fun onConnect(s: MediaSession, c: MediaSession.ControllerInfo) = MediaSession.ConnectionResult.AcceptedResultBuilder(s).setAvailableSessionCommands(MediaSession.ConnectionResult.DEFAULT_SESSION_AND_LIBRARY_COMMANDS.buildUpon().add(LIKE).add(STATION).add(MIX).add(AGAIN).add(SOUND).build()).build()
        /** The heart that the phone itself draws, in its media card or on a watch. */
        private fun rate(id: String?, r: Rating): ListenableFuture<SessionResult> { val t = app.player.queue.value.current; if (t == null || t.live || r !is HeartRating || !r.isRated || id != null && id.substringAfterLast('\n') != t.id) return Futures.immediateFuture(SessionResult(SessionError.ERROR_BAD_VALUE))
            if (app.library.isLiked(t.id) != r.isHeart) app.like(t); return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS)) }
        override fun onSetRating(s: MediaSession, c: MediaSession.ControllerInfo, rating: Rating) = rate(null, rating)
        override fun onSetRating(s: MediaSession, c: MediaSession.ControllerInfo, mediaId: String, rating: Rating) = rate(mediaId, rating)
        override fun onCustomCommand(s: MediaSession, c: MediaSession.ControllerInfo, cmd: SessionCommand, a: Bundle): ListenableFuture<SessionResult> { when (cmd.customAction) { LIKE.customAction -> app.player.queue.value.current?.let { app.library.like(it) }; STATION.customAction -> app.player.queue.value.current?.let { app.player.playRadio(it, "Station: ${it.title}") }; MIX.customAction -> app.player.toggleShuffle(); AGAIN.customAction -> app.player.cycleRepeat()
            SOUND.customAction -> { val l = app.sounds(); val n = l[(l.indexOf(app.soundNow()) + 1) % l.size]; app.library.sound { app.sound(n, it) }; (s as? MediaLibrarySession)?.notifyChildrenChanged("sound", l.size, null) } }; return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS)) }
        override fun onGetLibraryRoot(s: MediaLibrarySession, c: MediaSession.ControllerInfo, p: LibraryParams?) = Futures.immediateFuture(LibraryResult.ofItem(folder("root", "Phazr", folders = 1, songs = 1), LibraryParams.Builder().setExtras(Bundle().apply { putBoolean("android.media.browse.SEARCH_SUPPORTED", true); putAll(look(null, 1, 1)) }).build()))
        override fun onGetItem(s: MediaLibrarySession, c: MediaSession.ControllerInfo, id: String) = Futures.immediateFuture(LibraryResult.ofItem(folder(id, "Phazr"), null))
        override fun onGetChildren(s: MediaLibrarySession, c: MediaSession.ControllerInfo, id: String, page: Int, size: Int, p: LibraryParams?): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> = later { val l = list(id)
            LibraryResult.ofItemList(l.pageAt(page, size), p) }
        override fun onSearch(s: MediaLibrarySession, c: MediaSession.ControllerInfo, q: String, p: LibraryParams?) = later { s.notifySearchResultChanged(c, q, songs("find:$q").size, p); LibraryResult.ofVoid() }
        override fun onGetSearchResult(s: MediaLibrarySession, c: MediaSession.ControllerInfo, q: String, page: Int, size: Int, p: LibraryParams?) = later { LibraryResult.ofItemList(songs("find:$q").pageAt(page, size).map { SessionPlayer.item(app, it, "find:$q\n") }, p) }
        // The app's own player takes the songs; the session only mirrors it.
        override fun onAddMediaItems(s: MediaSession, c: MediaSession.ControllerInfo, l: MutableList<MediaItem>): ListenableFuture<MutableList<MediaItem>> = Futures.immediateFuture(l)
        override fun onSetMediaItems(s: MediaSession, c: MediaSession.ControllerInfo, l: MutableList<MediaItem>, i: Int, ms: Long): ListenableFuture<MediaSession.MediaItemsWithStartPosition> = Futures.immediateFuture(MediaSession.MediaItemsWithStartPosition(l, i, ms))
        /** The name a list has in the app as well: what has had its turn there counts here. */
        private fun title(id: String) = when { id == "liked" -> LIKED; id == "downloads" -> "Downloads"; id.startsWith("pl:") -> app.library.data.value.playlists.firstOrNull { it.id == id.drop(3) }?.name; else -> null } ?: "Phazr"
        fun start(l: List<MediaItem>) { val f = l.firstOrNull() ?: return; val q = f.requestMetadata.searchQuery; app.scope.launch { runCatching { if (q != null) { if (q.isBlank()) app.continueListening() else songs("find:$q").firstOrNull()?.let { app.player.playRadio(it, "Search: $q") } } else { val from = f.mediaId.substringBefore('\n'); val id = f.mediaId.substringAfter('\n')
            when (from) { "sound" -> { app.library.sound { app.sound(id, it) }; session?.notifyChildrenChanged("sound", app.sounds().size, null); return@runCatching }
                "do" -> { if (id == "resume" || id == "station") app.continueListening() else songs(id).let { if (it.isNotEmpty()) app.player.play(it, 0, if (id == "liked") "Liked songs" else "Downloads", shuffle = true) }; return@runCatching }; "mix" -> { songs(id).let { if (it.isNotEmpty()) app.player.play(it, 0, title(id), shuffle = true) }; return@runCatching } }
            if (from == id) { val at = app.player.queue.value.tracks.indexOfFirst { it.id == id }; if (at >= 0) app.player.jump(at); return@runCatching }; val t = songs(from); val index = t.indexOfFirst { it.id == id }; if (index >= 0) app.player.play(t, index, title(from)) } } } }
        override fun onPlaybackResumption(s: MediaSession, c: MediaSession.ControllerInfo): ListenableFuture<MediaSession.MediaItemsWithStartPosition> { val q = app.player.queue.value; val t = q.current ?: return Futures.immediateFailedFuture(UnsupportedOperationException()); app.player.resume(); return Futures.immediateFuture(MediaSession.MediaItemsWithStartPosition(listOf(SessionPlayer.item(app, t)), 0, app.player.positionMs)) }
    }
    companion object { val LIKE = SessionCommand("app.phazr.LIKE", Bundle.EMPTY); val STATION = SessionCommand("app.phazr.STATION", Bundle.EMPTY); val MIX = SessionCommand("app.phazr.MIX", Bundle.EMPTY); val AGAIN = SessionCommand("app.phazr.AGAIN", Bundle.EMPTY); val SOUND = SessionCommand("app.phazr.SOUND", Bundle.EMPTY) }
}

/** The song on the home screen, in the colours of its cover: a tile, a row or a large card, whatever room it is given. */
class Widget : AppWidgetProvider() {
    override fun onUpdate(c: Context, m: AppWidgetManager, ids: IntArray) { val app = (c.applicationContext as PhazrApplication).phazr; app.scope.launch { draw(c.applicationContext, app) } }
    override fun onReceive(c: Context, i: Intent) { val app = (c.applicationContext as PhazrApplication).phazr; when (i.action) { "play" -> if (app.player.queue.value.current == null) app.continueListening() else app.player.toggle(); "next" -> app.player.next(); "prev" -> app.player.previous(); "like" -> app.player.queue.value.current?.takeIf { !it.live }?.let { app.like(it) }; else -> super.onReceive(c, i) } }
    companion object { private class Look(val key: String?, val picture: Bitmap?, val ground: Int); private var last: Look? = null
        private suspend fun look(c: Context, app: Phazr, t: Track?): Look { val key = t?.let { it.art ?: it.seed }; last?.takeIf { it.key == key && (it.picture != null || t == null) }?.let { return it }
            val b = t?.art?.let { a -> (SingletonImageLoader.get(c).execute(ImageRequest.Builder(c).data(resolveArt(app, a, 400)).size(320).allowHardware(false).build()) as? SuccessResult)?.image?.toBitmap() } ?: t?.seed?.let { withContext(Dispatchers.Default) { drawnCover(it, 320).asAndroidBitmap().copy(Bitmap.Config.ARGB_8888, false) } }
            val ground = withContext(Dispatchers.Default) { runCatching { b?.let { androidx.compose.ui.graphics.lerp(calm(tones(Bitmap.createScaledBitmap(it, 40, 40, true).copy(Bitmap.Config.ARGB_8888, false).asImageBitmap()).glow, 0.08f), androidx.compose.ui.graphics.Color(0xFF0F0F12), 0.35f).toArgb() } }.getOrNull() } ?: 0xFF17140F.toInt()
            return Look(key, b, ground).also { last = it } }
        private fun one(c: Context, app: Phazr, layout: Int, t: Track?, look: Look): RemoteViews { val v = RemoteViews(c.packageName, layout)
            fun act(a: String) = PendingIntent.getBroadcast(c, a.hashCode(), Intent(c, Widget::class.java).setAction(a), PendingIntent.FLAG_IMMUTABLE)
            v.setTextViewText(R.id.w_title, t?.title ?: "Phazr"); v.setTextViewText(R.id.w_artist, t?.artist ?: "Press play"); v.setInt(R.id.w_back, "setColorFilter", look.ground)
            val on = app.player.state.value.playing; v.setImageViewResource(R.id.w_play, if (on) R.drawable.ic_pause else R.drawable.ic_play); v.setContentDescription(R.id.w_play, if (on) "Pause" else "Play"); v.setOnClickPendingIntent(R.id.w_play, act("play"))
            if (layout != R.layout.widget_small) { v.setOnClickPendingIntent(R.id.w_next, act("next")); val loved = t != null && app.library.isLiked(t.id); v.setImageViewResource(R.id.w_like, if (loved) R.drawable.car_heart else R.drawable.ic_heart); v.setInt(R.id.w_like, "setColorFilter", if (loved) 0xFFFF4D6D.toInt() else 0xFFFFFFFF.toInt()); v.setContentDescription(R.id.w_like, if (loved) "Remove from liked songs" else "Like"); v.setViewVisibility(R.id.w_like, if (t == null || t.live) android.view.View.INVISIBLE else android.view.View.VISIBLE); v.setOnClickPendingIntent(R.id.w_like, act("like")) }
            if (layout == R.layout.widget_large) v.setOnClickPendingIntent(R.id.w_prev, act("prev"))
            v.setOnClickPendingIntent(R.id.w_root, PendingIntent.getActivity(c, 1, Intent(c, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)); if (look.picture != null) v.setImageViewBitmap(R.id.w_art, look.picture) else v.setImageViewResource(R.id.w_art, R.drawable.ic_badge); return v }
        suspend fun draw(c: Context, app: Phazr) { val m = AppWidgetManager.getInstance(c) ?: return; val ids = m.getAppWidgetIds(ComponentName(c, Widget::class.java)); if (ids.isEmpty()) return; val t = app.player.queue.value.current; val look = look(c, app, t)
            // From Android 12 on the home screen itself picks the shape that fits, also while the widget is being resized.
            val v = if (android.os.Build.VERSION.SDK_INT >= 31) RemoteViews(mapOf(android.util.SizeF(100f, 100f) to one(c, app, R.layout.widget_small, t, look), android.util.SizeF(200f, 48f) to one(c, app, R.layout.widget, t, look), android.util.SizeF(200f, 118f) to one(c, app, R.layout.widget_large, t, look))) else one(c, app, R.layout.widget, t, look)
            runCatching { m.updateAppWidget(ids, v) }.onFailure { Trouble.note("widget", it) } } }
}
/** Play on a headset wakes the app only when there is a song: a service called to the front that stays silent takes the app down. */
@OptIn(UnstableApi::class) class HeadsetKey : MediaButtonReceiver() {
    override fun shouldStartForegroundService(c: Context, i: Intent) = (c.applicationContext as PhazrApplication).phazr.player.queue.value.current != null
    /** Media3 wakes a closed app for play alone. A car's skip counts too: the song changes, and the start goes on as a play. */
    @Suppress("DEPRECATION") override fun onReceive(c: Context, i: Intent?) { val k = i?.takeIf { it.action == Intent.ACTION_MEDIA_BUTTON }?.getParcelableExtra<KeyEvent>(Intent.EXTRA_KEY_EVENT); val p = (c.applicationContext as PhazrApplication).phazr.player
        val skip = k?.keyCode == KeyEvent.KEYCODE_MEDIA_NEXT || k?.keyCode == KeyEvent.KEYCODE_MEDIA_PREVIOUS
        if (k == null || !skip || k.action != KeyEvent.ACTION_DOWN || k.repeatCount != 0 || p.queue.value.current == null) return super.onReceive(c, i)
        if (k.keyCode == KeyEvent.KEYCODE_MEDIA_NEXT) p.next() else p.previous()
        super.onReceive(c, Intent(i).putExtra(Intent.EXTRA_KEY_EVENT, KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_PLAY))) }
}
