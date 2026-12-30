package app.phazr.ui

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.interaction.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.*
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.focus.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.layout.*
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import app.phazr.*
import app.phazr.data.*
import coil3.compose.AsyncImage
import coil3.compose.LocalPlatformContext
import coil3.request.ImageRequest
import dev.chrisbanes.haze.*
import kotlin.math.*
import app.phazr.audio.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.ui.text.style.TextAlign
import kotlinx.coroutines.*
import java.time.*

/** The listening of the last [days], worked out beside the screen; until then the last answer stays. */
private val looks = HashMap<Int, Library.Look>(); private val rooted = HashMap<String, List<String>>()
@Composable private fun look(days: Int, n: Int): Library.Look { val app = LocalApp.current; val v by produceState(looks[days] ?: Library.Look(0, 0, emptyList(), emptyList(), List(24) { 0 }, emptyMap(), 0, 0), days, n) { value = withContext(Dispatchers.Default) { app.library.lookBack(System.currentTimeMillis() - days * 86_400_000L) }.also { looks[days] = it } }; return v }

@Composable
fun PageView(page: Page, modifier: Modifier = Modifier) = Box(modifier.fillMaxSize()) { val swipe = LocalApp.current.library.data.collectAsState().value.settings.swipe
    // Songs that are found by searching or shown on a mixed page can be chosen too; "all" is known where a page is one list.
    if (page !is Page.OwnList && page !is Page.Mine2 && page !is Page.Opened) Picked(emptyList())
    CompositionLocalProvider(LocalHands provides if (LocalForm.current == Form.Phone && swipe) Hands.Swipe else Hands.Pick) { when (page) {
        Page.Home -> HomePage(); Page.Explore -> ExplorePage(); Page.Mine -> MinePage()
        is Page.Opened -> OpenedPage(page.card); is Page.ArtistPage -> ArtistView(page); is Page.Listing -> ListingPage(page.title, page.more); is Page.Mine2 -> MineList(page.what); is Page.OwnList -> OwnListPage(page.id)
        Page.RadioPage -> RadioView(); Page.ConcertsPage -> ConcertsView(); Page.Studio -> StudioView(Modifier.widthIn(max = 1180.dp), PaddingValues(top = LocalHead.current + 14.dp, bottom = LocalFoot.current + 24.dp)); Page.Rotation -> LookBack(); Page.SettingsPage -> SettingsView(); is Page.ImportPage -> ImportView(page.link); Page.Licences -> LicencesView(); Page.About -> AboutView(); Page.HomeEdit -> HomeEditor(); Page.PlayerEdit -> PlayerEditor(); Page.BarEdit -> BarEditor(); Page.MomentsPage -> MomentsView(); Page.Accounts -> AccountsView(); is Page.ThemeEdit -> ThemeEditor(page.id); is Page.Rematch -> RematchView(page.list, page.wrong)
    } }
}
@Composable fun pads() = PaddingValues(top = LocalHead.current + 12.dp, bottom = LocalFoot.current + 28.dp)

/** The name of the page; pages opened from others get a way back. */
@Composable
fun PageTop(title: String, back: Boolean = true, sub: String? = null, end: (@Composable RowScope.() -> Unit)? = null) {
    val app = LocalApp.current
    Row(Modifier.fillMaxWidth().padding(horizontal = side(), vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        if (back && LocalForm.current != Form.Tv) { RoundB(Icons.AutoMirrored.Rounded.ArrowBack, "Back", 44.dp, 23.dp, fill = paint.high.part(0.8f)) { app.nav.back() }; Spacer(Modifier.width(14.dp)) }
        Column(Modifier.weight(1f)) { T(title, Type.title, Modifier.semantics { heading() }); if (sub != null) T(sub, Type.small, color = paint.soft) }
        end?.invoke(this)
    }
}
@Composable
fun BigPlay(list: List<Track>, from: String, modifier: Modifier = Modifier, radio: Boolean = false) {
    val app = LocalApp.current
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Pill("Play", Icons.Rounded.PlayArrow, true, true) { app.player.playAll(list, from) }
        Pill("Shuffle", Icons.Rounded.Shuffle, big = true) { app.player.play(list, 0, from, shuffle = true) }
    }
}
/** Starts reading the next part shortly before the end of the list is reached. */
@Composable
fun NearEnd(st: LazyListState, key: Any?, more: () -> Unit) {
    val near by remember(st) { derivedStateOf { val i = st.layoutInfo; i.totalItemsCount > 0 && (i.visibleItemsInfo.lastOrNull()?.index ?: 0) >= i.totalItemsCount - 5 } }
    LaunchedEffect(near, key) { if (near) more() }
}

// ---- home
@Composable
fun HomePage() {
    val app = LocalApp.current
    val data by app.library.data.collectAsState()
    val country = data.settings.region ?: app.platform.country
    val language = data.settings.language ?: data.settings.appLanguage ?: app.platform.language
    key(country, language) { HomeFeed("$country:$language") }
}

@Composable
private fun HomeFeed(regionKey: String) {
    val menu = LocalMenu.current; val app = LocalApp.current; val d by app.library.data.collectAsState(); val hist by app.library.history.collectAsState(); val form = LocalForm.current; val st = rememberLazyListState(); val sc = rememberCoroutineScope()
    var refresh by rememberSaveable(regionKey) { mutableLongStateOf(0L) }
    val market = if (refresh == 0L) regionKey else regionKey + ":" + refresh
    fun reloadHome() { refresh = System.nanoTime() }
    var seenRise by rememberSaveable { mutableIntStateOf(app.nav.rise) }
    LaunchedEffect(app.nav.rise) { if (seenRise != app.nav.rise) { seenRise = app.nav.rise; st.scrollToItem(0); reloadHome() } }

    var mood by remember(app.nav.rise) { mutableStateOf<Mood?>(null) }
    val selected = mood; val podcasts = selected?.title?.contains(Regex("^p[oó]dcast", RegexOption.IGNORE_CASE)) == true
    // A category that is hidden while it is open closes.
    LaunchedEffect(d.settings.chipsHidden) { if (mood?.title in d.settings.chipsHidden) mood = null }
    val home = load("home:$market:${selected?.params}") { YtMusic.home(selected?.params) }; val chips = remember(market) { mutableStateListOf<Mood>() }
    LaunchedEffect(home.state.value) { (home.state.value as? Load.Done)?.v?.shelves?.firstOrNull { x -> x.entries.count { it is Song } > 3 }?.let { x -> app.warm.songs(x.entries.filterIsInstance<Song>().map { it.track }) } }
    val later = remember(home.state, home.state.value) { mutableStateListOf<Shelf>() }; var next by remember(home.state, home.state.value) { mutableStateOf((home.state.value as? Load.Done)?.v?.next) }; var busy by remember(home.state) { mutableStateOf(false) }
    (home.state.value as? Load.Done)?.v?.chips?.let { c -> LaunchedEffect(c) { if (chips.isEmpty()) chips += c } }
    val lately = look(45, hist.size); val repeat = remember(lately) { lately.songs.filter { it.plays > 1 && it.id?.length == 11 }.take(12).map { x -> Track(x.id!!, x.name, listOf(Ref(x.sub)), art = x.art) } }
    val seed = remember(hist.size / 5) { hist.takeLast(40).filter { it.i.length == 11 }.groupBy { it.a }.maxByOrNull { it.value.size }?.value?.last() }
    // A page of songs one has not heard yet, near to all that one loves; made anew each morning, afternoon and evening.
    val rk = "$market ${hist.size / 12} ${d.liked.size / 6} ${LocalDate.now()} ${LocalTime.now().hour / 6} ${d.settings.learns}"; val roots by produceState(rooted[rk] ?: emptyList(), rk) { value = rooted[rk] ?: (if (d.settings.learns && hist.size + d.liked.size >= 6) withContext(Dispatchers.Default) { app.library.taste().seeds(3) } else emptyList()).also { rooted[rk] = it } }
    val likely = remember(d.recent) { d.recent.take(2) }; LaunchedEffect(likely.map { it.id }) { app.warm.songs(likely) }
    val country = regionKey.substringBefore(':')
    val local = Regions.firstOrNull { it.first == country }?.second ?: country
    val charts = if (selected == null) load("charts:$market") { YtMusic.charts() } else null
    val offline = app.offline; val parts = homeParts(d.settings).let { l -> if (offline) l.filter { it != "feed" && it != "chart" && it != "new" && it != "because" } else l }; fun shown(x: String) = selected == null && x in parts
    val fresh = if (shown("new") && roots.isNotEmpty()) load("foryou:$market:${roots.joinToString()}", 6 * 60) { val taste = app.library.taste(); val l = roots.map { runCatching { YtMusic.radio(it).tracks }.getOrDefault(emptyList()) }; taste.order((0 until (l.maxOfOrNull { it.size } ?: 0)).flatMap { i -> l.mapNotNull { it.getOrNull(i) } }.filterNot(taste::known)).take(24) } else null
    val because = if (shown("because") && seed != null) load("because:$market:${seed.i}", 24 * 60) { YtMusic.radio(seed.i).tracks.filter { it.id != seed.i && it.id !in d.hidden }.take(24) } else null
    val refreshing = refresh != 0L && home.state.value is Load.Busy; var whole by rememberSaveable(regionKey) { mutableStateOf(false) }
    // The dock already carries the song; it is not shown twice.
    val loaded = app.player.queue.collectAsState().value.current != null; val card = if (loaded) form != Form.Phone || LocalLow.current else d.recent.isNotEmpty()
    // The feed of YouTube Music has no end: a few shelves of it, and the rest when it is asked for.
    val few = if (selected != null || whole || form == Form.Tv) Int.MAX_VALUE else if (d.recent.size < 4) 8 else 3
    androidx.compose.material3.pulltorefresh.PullToRefreshBox(
        isRefreshing = refreshing, onRefresh = { if (!refreshing) reloadHome() },
        modifier = Modifier.fillMaxSize()
    ) {
    Rows(Modifier.fillMaxSize(), st, pads(), verticalArrangement = Arrangement.spacedBy(if (LocalLow.current) 16.dp else 26.dp)) {
        item { HomeTop() }
        if (offline) item("offline") { OfflineCard() }
        val shown = chips.filter { it.title !in d.settings.chipsHidden }
        if (shown.isNotEmpty() && !offline) item { Chips(shown.map { it.title }, shown.indexOf(mood), onHold = { menu(Menu.Categories(chips.map { it.title })) }) { i -> mood = if (mood == shown[i]) null else shown[i] } }
        fun feed() { when (val s = home.state.value) {
            Load.Busy -> item { Ghosts() }; is Load.Failed -> item { Sorry(s.why) { home.again() } }
            is Load.Done -> { val l = s.v.shelves + later; items(l.size.coerceAtMost(few)) { ShelfView(l[it]) }
                if (few == Int.MAX_VALUE) { if (next != null) item { Busy() } } else if (l.size > few || next != null) item { Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { Pill("Show more music", Icons.Rounded.KeyboardArrowDown, big = true) { whole = true } } } } } }
        if (selected == null) {
            if (card) item { ContinueCard() }
            for (x in parts) when (x) {
                "quick" -> item { QuickGrid(d) }
                "recent" -> if (d.recent.isNotEmpty()) item("recent-artwork") { RecentCovers(d.recent) }
                "artists" -> { val artists = lately.artists.take(12); if (artists.isNotEmpty()) item("top-artists") { ShelfView(Shelf("Top artists", artists.map { Tile(Card(Kind.Artist, it.id.orEmpty(), it.name, art = it.art)) }), tile = if (form == Form.Phone) 104.dp else 124.dp) } }
                "chart" -> { val regional = (charts?.state?.value as? Load.Done)?.v?.shelves; val chart = regional?.firstOrNull { shelf -> shelf.entries.any { it is Song } } ?: regional?.firstOrNull { it.entries.isNotEmpty() }
                    if (chart != null) item("country:$market") { ShelfView(chart.copy(title = chart.title + " · " + local, strap = null)) } }
                "repeat" -> if (repeat.size >= 6) item { ShelfView(Shelf("On repeat", repeat.map { Song(it) })) }
                "new" -> { val r = fresh?.state?.value; if (r is Load.Done && r.v.size > 5) item { ShelfView(Shelf("New for you", r.v.map { Song(it) })) } }
                "because" -> { val r = because?.state?.value; if (seed != null && r is Load.Done && r.v.size > 5) item { ShelfView(Shelf("Because you played ${seed.a}", r.v.map { Song(it) })) } }
                "feed" -> feed()
            }
            item { Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { Pill("Edit Home", Icons.Rounded.Edit) { app.nav.go(Page.HomeEdit) } } }
        }
        if (podcasts) { val mine = d.saved.filter { it.kind == Kind.Podcast }; if (mine.isNotEmpty()) item("my-podcasts") { ShelfView(Shelf("Your podcasts", mine.map { Tile(it) })) }
            item("add-podcast") { Box(Modifier.padding(horizontal = side())) { Pill("Add by RSS link", Icons.Rounded.Add) { menu(Menu.Feed) } } } }
        if (podcasts) item {
            val world = load("podcast-world:$market", 180) { YtMusic.worldPodcasts(selected?.params) }
            when (val result = world.state.value) {
                Load.Busy -> Busy()
                is Load.Failed -> Sorry("Couldn’t load international podcasts") { world.again() }
                is Load.Done -> Column(verticalArrangement = Arrangement.spacedBy(22.dp)) {
                    result.v.forEach { ShelfView(it) }
                }
            }
        }
        if (selected != null) feed()
    }
    }
    if (few == Int.MAX_VALUE) key(home.state) { val pageScope = rememberCoroutineScope(); NearEnd(st, next) { val n = next; if (n != null && !busy) { busy = true; pageScope.launch { try { val f = withContext(Dispatchers.Default) { YtMusic.feedMore(n) }; later += f.shelves; next = f.next.takeIf { f.shelves.isNotEmpty() } } catch (e: CancellationException) { throw e } catch (_: Exception) { next = null } finally { busy = false } } } } }
}

/** What Home is made of, in the order it comes with. */
internal val HomeParts = listOf("quick" to "Shortcuts", "recent" to "Recently played", "repeat" to "On repeat", "new" to "New for you", "because" to "Because you played", "artists" to "Top artists", "chart" to "Top songs in your country", "feed" to "From YouTube Music")
/** All parts in the user's order; one that is newer than that order comes last but for the feed. */
internal fun homeAll(s: Settings): List<String> { val all = HomeParts.map { it.first }; val own = s.homeOrder.filter { it in all }.distinct(); val new = all.filter { it !in own }; return if (own.isEmpty()) all else if (own.last() == "feed") own.dropLast(1) + new + "feed" else own + new }
internal fun homeParts(s: Settings) = homeAll(s).filter { it !in s.homeHidden }

/** What Home shows, and in which order. */
@Composable private fun HomeEditor() { val app = LocalApp.current; val s = app.library.data.collectAsState().value.settings; val p = paint; val l = homeAll(s); val names = HomeParts.toMap()
    val feed = load("home:${s.region ?: app.platform.country}:${s.language ?: s.appLanguage ?: app.platform.language}:null") { YtMusic.home(null) }; val moods = (feed.state.value as? Load.Done)?.v?.chips?.map { it.title }.orEmpty().let { now -> (now + s.chipsHidden).distinct() }
    fun move(i: Int, to: Int) { if (to !in l.indices) return; app.library.settings { it.copy(homeOrder = l.toMutableList().apply { add(to, removeAt(i)) }) } }
    Rows(contentPadding = pads()) { item { PageTop("Edit Home", sub = "Choose what you see, and in which order") }
        item { Box(Modifier.padding(horizontal = side(), vertical = 10.dp).widthIn(max = 720.dp)) { Grouped(radius = 20.dp) { l.forEachIndexed { i, x -> val on = x !in s.homeHidden; val name = names.getValue(x)
            Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp).height(62.dp), verticalAlignment = Alignment.CenterVertically) { T(name, Type.item, Modifier.weight(1f), if (on) p.text else p.faint, 2)
                RoundB(Icons.Rounded.ChevronUp, "Move $name up", 42.dp, 19.dp, if (i > 0) p.soft else p.faint.copy(0.3f)) { move(i, i - 1) }; RoundB(Icons.Rounded.KeyboardArrowDown, "Move $name down", 42.dp, 19.dp, if (i < l.lastIndex) p.soft else p.faint.copy(0.3f)) { move(i, i + 1) }
                Box(Modifier.tap(RoundedCornerShape(16.dp), role = Role.Switch, label = "Show $name") { app.library.settings { it.copy(homeHidden = if (on) it.homeHidden + x else it.homeHidden - x) } }.semantics { selected = on }.padding(8.dp)) { Switch(on) } } } } } }
        if (moods.isNotEmpty()) { item { Heading("Categories") }
            item { Box(Modifier.padding(horizontal = side(), vertical = 10.dp).widthIn(max = 720.dp)) { Grouped(radius = 20.dp) { moods.forEach { CategoryRow(it, 16.dp) } } } } }
        item { Box(Modifier.padding(horizontal = side(), vertical = 6.dp)) { Pill("Back to the original", Icons.Rounded.Refresh) { val o = Settings(); app.library.settings { it.copy(homeOrder = o.homeOrder, homeHidden = o.homeHidden, chipsHidden = o.chipsHidden) } } } }
        item { T("A section appears once there is something to put in it.", Type.small, Modifier.padding(horizontal = side(), vertical = 8.dp), p.soft, 3) } } }

/** The name, and the two ways out of here. Nothing else stands above the music. */
@Composable private fun HomeTop() { val app = LocalApp.current
    Row(Modifier.fillMaxWidth().padding(start = side(), end = (side() - 6.dp).coerceAtLeast(0.dp), top = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        Logo(34.dp); Spacer(Modifier.width(11.dp)); T("Phazr", Type.title.copy(fontSize = 25.sp, lineHeight = 30.sp), Modifier.weight(1f).semantics { heading() })
        if (LocalForm.current == Form.Phone) { RoundB(Icons.Rounded.Insights, "My music in numbers", 44.dp, 22.dp, paint.soft) { app.nav.go(Page.Rotation) }; RoundB(Icons.Rounded.Settings, "Settings", 44.dp, 22.dp, paint.soft) { app.nav.part = ""; app.nav.go(Page.SettingsPage) } } } }

@Composable
private fun RecentCovers(recent: List<Track>) { val app = LocalApp.current; val menu = LocalMenu.current; val p = paint; val state = rememberLazyListState(); val picks = remember(recent) { recent.asSequence().distinctBy { it.id }.take(16).toList() }; val w = if (LocalForm.current == Form.Phone) 124.dp else 150.dp
    Column { Heading("Recently played"); Spacer(Modifier.height(10.dp))
        LazyRow(Modifier.grab(state, true), state, contentPadding = PaddingValues(horizontal = side()), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            items(picks.size, key = { picks[it].id }) { i -> val t = picks[i]; val sh = RoundedCornerShape(12.dp)
                Column(Modifier.width(w).tap(sh, label = t.title, hold = { menu(Menu.ForSong(t)) }) { app.player.play(picks, i, "Recently played") }) { Art(t, Modifier.fillMaxWidth().aspectRatio(1f), sh, 448); Spacer(Modifier.height(8.dp)); N(t.title, Type.item.copy(fontSize = 14.5.sp, lineHeight = 19.sp)); N(t.artist, Type.small.copy(fontSize = 13.sp, lineHeight = 17.sp), color = p.soft) } } } } }

@Composable
private fun ContinueCard() {
    val app = LocalApp.current
    val q by app.player.queue.collectAsState()
    val state by app.player.state.collectAsState()
    val library by app.library.data.collectAsState()
    val current = q.current
    val recent = library.recent
    val song = current ?: recent.firstOrNull() ?: return
    val playing = current != null && state.playing
    val shape = RoundedCornerShape(18.dp)
    val p = paint
    val large = LocalWide.current || LocalForm.current == Form.Tv
    val cover = RoundedCornerShape(if (large) 12.dp else 10.dp)
    val title = remember(song) { playerCredits(song).first }
    Column(Modifier.padding(horizontal = side()).widthIn(max = 840.dp).fillMaxWidth().raisedCard(shape)
        .padding(horizontal = if (large) 16.dp else 12.dp)
        .padding(top = 12.dp, bottom = if (current == null || song.live) 12.dp else 3.dp)) {
        Row(Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.weight(1f).tap(cover, label = "Open player, $title") {
            if (current == null) app.continueListening()
            app.nav.show()
        }, verticalAlignment = Alignment.CenterVertically) {
            Art(song, Modifier.size(if (large) 84.dp else 60.dp), cover, 320)
            Column(Modifier.weight(1f).padding(horizontal = if (large) 20.dp else 12.dp)) {
                T(if (playing) "Now playing" else if (current == null) "Continue listening" else "Paused", Type.small.copy(fontSize = 12.5.sp, lineHeight = 16.sp), color = p.accent)
                T(title, if (large) Type.head else Type.item.copy(fontSize = 16.5.sp, lineHeight = 21.sp))
                val subtitle = song.artist.ifBlank { song.album?.name.orEmpty() }
                if (subtitle.isNotBlank()) T(subtitle, Type.small, Modifier.padding(top = 3.dp), p.soft)
            }
        }
        RoundB(if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
            if (playing) "Pause" else "Play", if (large) 58.dp else 48.dp,
            if (large) 30.dp else 25.dp, p.ground, p.text) {
            if (playing) app.player.pause() else app.continueListening()
        }
    }
        if (current != null && !song.live) key(song.id, q.index) {
            HomeTimeline(song.id)
        } else if (song.live) {
            T("LIVE", Type.tag, Modifier.padding(top = 6.dp), p.soft)
        } else if (song.seconds > 0) {
            T(time(song.seconds * 1000L), Type.tag, Modifier.padding(top = 6.dp), p.soft)
        }
    }
}

@Composable
private fun HomeTimeline(trackId: String) {
    val player = LocalApp.current.player
    val position by rememberPosition(500)
    val duration = player.durationMs
    var preview by remember(duration) { mutableStateOf<Float?>(null) }
    val at = (preview?.toLong() ?: position).coerceIn(0L, duration.coerceAtLeast(0L))
    val p = paint
    val stamp = Type.small.copy(fontSize = 12.sp, lineHeight = 16.sp, fontFeatureSettings = "tnum")
    if (duration <= 0L) {
        T(time(position.coerceAtLeast(0L)), stamp, Modifier.padding(vertical = 7.dp), p.soft)
        return
    }
    Row(Modifier.fillMaxWidth().padding(horizontal = 3.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        T(time(at), stamp, color = if (preview != null) p.text else p.soft)
        Slide(at.toFloat(), 0f..duration.toFloat(), "Seek within song",
            Modifier.weight(1f).height(40.dp), step = 10000f, thick = 4.dp,
            onDone = {
                val target = preview
                preview = null
                if (target != null && player.queue.value.current?.id == trackId)
                    player.seek(target.toLong().coerceIn(0L, duration))
            }, onCancel = { preview = null }) { preview = it }
        T(time(duration), stamp, color = p.soft)
    }
}

/** What is pinned stands first in the library. */
internal fun pin(app: Phazr, id: String) = app.library.settings { it.copy(pinned = if (id in it.pinned) it.pinned - id else it.pinned + id) }
/** What a longer press on a list of songs offers. */
fun listMenu(app: Phazr, name: String, l: List<Track>, own: Playlist? = null, menu: (Menu?) -> Unit = {}) = Menu.Quick(name, songs(l.size), l.firstOrNull()?.art, listOfNotNull(
    if (l.isEmpty()) null else QuickAct(Icons.Rounded.PlayArrow, "Play") { app.player.playAll(l, name) }, if (l.size < 2) null else QuickAct(Icons.Rounded.Shuffle, "Shuffle") { app.player.play(l, 0, name, shuffle = true) }, if (l.isEmpty()) null else QuickAct(Icons.AutoMirrored.Rounded.PlaylistPlay, "Play next") { app.player.playNext(l); app.say("Plays next") },
    if (l.isEmpty()) null else QuickAct(Icons.AutoMirrored.Rounded.QueueMusic, "Add to Play later") { app.player.add(l); app.say("Added to Play later") },
    if (l.isEmpty() || l.all { it.id in app.library.data.value.downloads || it.live || it.source == Source.File }) null else QuickAct(Icons.Rounded.Download, "Download all") { app.downloads.add(l) }, if (own == null || l.isEmpty()) null else QuickAct(Icons.Rounded.IosShare, "Export playlist", stays = true) { menu(exportMenu(app, name, l)) }, own?.let { o -> QuickAct(Icons.Rounded.PushPin, if (o.id in app.library.data.value.settings.pinned) "Unpin" else "Pin to the top") { pin(app, o.id) } }, own?.let { o -> QuickAct(Icons.Rounded.Edit, "Rename", stays = true) { menu(Menu.Name(o)) } }))
@Composable
private fun QuickGrid(d: LibraryData) { val app = LocalApp.current; val p = paint; val sh = RoundedCornerShape(14.dp)
    @Composable fun RowScope.shortcut(title: String, sub: String, icon: ImageVector, to: Page) = Row(Modifier.weight(1f).height(58.dp).tap(sh, label = "$title, $sub") { app.nav.go(to) }.raisedCard(sh).padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) { Ic(icon, 21.dp, p.accent); Spacer(Modifier.width(12.dp)); Column(Modifier.weight(1f)) { T(title, Type.item.copy(fontSize = 14.5.sp, lineHeight = 19.sp)); T(sub, Type.small.copy(fontSize = 12.5.sp, lineHeight = 16.sp), color = p.soft) } }
    Column(Modifier.padding(horizontal = side()).widthIn(max = 840.dp).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { shortcut("Liked songs", songs(d.liked.size), Icons.Rounded.Favorite, Page.Mine2("liked")); shortcut("Downloads", songs(d.downloads.size), Icons.Rounded.Download, Page.Mine2("downloads")) }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { shortcut("Playlists", if (d.playlists.size == 1) "1 playlist" else "${d.playlists.size} playlists", Icons.AutoMirrored.Rounded.QueueMusic, Page.Mine); if (d.queuedSongs.isNotEmpty()) shortcut("Play later", songs(d.queuedSongs.size), Icons.Rounded.Bookmark, Page.Mine2("queued")) else shortcut("On this device", "Your own files", Icons.Rounded.Folder, Page.Mine2("own")) } } }

// ---- explore
@Composable
fun ExplorePage() {
    val app = LocalApp.current
    val data by app.library.data.collectAsState()
    val country = data.settings.region ?: app.platform.country
    val language = data.settings.language ?: data.settings.appLanguage ?: app.platform.language
    key(country, language) { ExploreFeed("$country:$language") }
}

@Composable
private fun ExploreFeed(market: String) {
    val app = LocalApp.current; val ex = load("explore:$market") { YtMusic.explore() }; val ch = load("charts:$market") { YtMusic.charts() }; val moods = load("moods:$market", 24 * 60) { YtMusic.moods() }
    Rows(Modifier.fillMaxSize(), contentPadding = pads(), verticalArrangement = Arrangement.spacedBy(22.dp)) {
        item { PageTop("Explore", false) { RoundB(Icons.Rounded.Refresh, "Refresh Explore") { ex.again(); ch.again(); moods.again() }; if (LocalForm.current == Form.Phone && !LocalWide.current) GearB() } }
        item { val l = listOf(Quad("New releases", "Albums and singles", Icons.Rounded.NewReleases) to Page.Listing("New releases", More("FEmusic_new_releases_albums")), Quad("Lossless concerts", "FLAC, up to 24-bit", Icons.Rounded.Stadium) to Page.ConcertsPage, Quad("Radio", "50,000 stations", Icons.Rounded.Radio) to Page.RadioPage, Quad("Studio", "Shape your sound", Icons.Rounded.Tune) to Page.Studio)
            BoxWithConstraints(Modifier.padding(horizontal = side())) { val n = if (maxWidth > 760.dp) 4 else 2; Column(Modifier.focusGroup(), verticalArrangement = Arrangement.spacedBy(12.dp)) { l.chunked(n).forEach { r -> Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) { r.forEach { (q, to) -> val sh = RoundedCornerShape(24.dp)
                Column(Modifier.weight(1f).height(if (LocalLow.current) 104.dp else 112.dp).tap(sh, grow = 1.03f) { app.nav.go(to) }.clip(sh).background(paint.panel.part(if (paint.dark) 0.72f else 0.92f)).border(1.dp, paint.line, sh).padding(15.dp)) { Lens(q.icon, 35.dp); Spacer(Modifier.weight(1f)); N(q.title, Type.item); T(q.sub, Type.small, color = paint.soft) } } } } } } }
        (ch.state.value as? Load.Done)?.v?.shelves?.forEach { s -> item { ShelfView(s.copy(strap = s.strap ?: "CHARTS")) } }
        when (val s = ex.state.value) { Load.Busy -> item { Ghosts() }; is Load.Failed -> item { Sorry(s.why) { ex.again() } }; is Load.Done -> items(s.v.shelves.size) { ShelfView(s.v.shelves[it]) } }
        (moods.state.value as? Load.Done)?.v?.moods?.forEach { (name, l) -> item { Heading(name); Spacer(Modifier.height(6.dp)); MoodGrid(l) } }
    }
}
/** A picture sign on its own colour, the same size everywhere. */
private class Quad(val title: String, val sub: String, val icon: ImageVector)
@Composable
private fun MoodGrid(l: List<Mood>) { val app = LocalApp.current
    BoxWithConstraints(Modifier.padding(horizontal = side())) { val n = (maxWidth / 172.dp).toInt().coerceIn(2, 7); Column(Modifier.focusGroup(), verticalArrangement = Arrangement.spacedBy(10.dp)) { l.chunked(n).forEach { r -> Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { r.forEach { m -> val c = Color(m.color).copy(alpha = 1f); val sh = RoundedCornerShape(16.dp)
        Row(Modifier.weight(1f).height(56.dp).tap(sh) { app.nav.go(Page.Listing(m.title, More(m.browse, m.params))) }.clip(sh).background(paint.panel.part(if (paint.dark) 0.72f else 0.92f)).border(1.dp, paint.line, sh).padding(start = 14.dp), verticalAlignment = Alignment.CenterVertically) { Box(Modifier.size(10.dp).clip(CircleShape).background(c)); T(m.title, Type.item.copy(fontSize = 14.sp), Modifier.padding(horizontal = 13.dp), lines = 2) } }; repeat(n - r.size) { Spacer(Modifier.weight(1f)) } } } } }
}

@Composable
fun ListingPage(title: String, more: More) {
    val l = load("list:${more.browse}:${more.params}") { YtMusic.page(more) }
    when (val s = l.state.value) {
        is Load.Done -> { val one = s.v.shelves.singleOrNull(); if (one != null && one.entries.size > 8 && one.entries.all { it is Tile }) CardGrid(title, one.entries.map { (it as Tile).card }) else Rows(contentPadding = pads(), verticalArrangement = Arrangement.spacedBy(22.dp)) { item { PageTop(title) }; items(s.v.shelves.size) { ShelfView(s.v.shelves[it]) }; if (s.v.shelves.isEmpty()) item { Sorry("Nothing here right now", Icons.Rounded.MusicOff, null) } } }
        else -> Column(Modifier.padding(pads())) { PageTop(title); if (s is Load.Failed) Sorry(s.why) { l.again() } else Ghosts() }
    }
}
@Composable
fun CardGrid(title: String, cards: List<Card>, head: (@Composable () -> Unit)? = null) = BoxWithConstraints { val sd = side(); val gap = 16.dp; val n = ((maxWidth - sd * 2 + gap) / (tile() + gap)).toInt().coerceAtLeast(2); val w = (maxWidth - sd * 2 - gap * (n - 1)) / n
    Rows(contentPadding = pads(), verticalArrangement = Arrangement.spacedBy(20.dp)) { item { PageTop(title); head?.invoke() }; items((cards.size + n - 1) / n) { r -> Row(Modifier.padding(horizontal = sd), horizontalArrangement = Arrangement.spacedBy(gap)) { for (i in r * n until minOf((r + 1) * n, cards.size)) TileView(cards[i], w) } } } }

@Composable
fun EntryRow(e: Entry, all: List<Entry>, from: String = "Search", radio: Boolean = true, songs: List<Track> = all.filterIsInstance<Song>().map { it.track }) { val app = LocalApp.current
    when (e) { is Song -> SongRow(e.track) { if (radio) app.player.playRadio(e.track, from) else app.player.play(songs, songs.indexOf(e.track).coerceAtLeast(0), from) }; is Tile -> CardRow(e.card) } }
@Composable
fun CardRow(c: Card, end: (@Composable () -> Unit)? = null) { val app = LocalApp.current; val menu = LocalMenu.current; val sh: Shape = if (c.kind == Kind.Artist) CircleShape else RoundedCornerShape(11.dp); val stop = rememberStop(c.id); val trip = LocalJourney.current
    Row(Modifier.fillMaxWidth().padding(horizontal = side() - 8.dp).tap(RoundedCornerShape(16.dp), sink = 0.985f, hold = { menu(Menu.ForCard(c)) }) { if (c.kind != Kind.Artist) trip?.leave(stop); app.open(c) }.padding(start = 8.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) { Resting(stop) { Art(c.art, Modifier.size(58.dp), sh, 200, icon(c.kind)) }; Spacer(Modifier.width(14.dp)); Column(Modifier.weight(1f)) { N(c.title, Type.item); T(c.subtitle.ifEmpty { c.kind.name }, Type.small, color = paint.soft) }; end?.invoke() ?: Ic(Icons.AutoMirrored.Rounded.KeyboardArrowRight, 22.dp, paint.faint, Modifier.padding(end = 10.dp)) } }
@Composable
fun TopHit(e: Entry, onClick: () -> Unit) { val sh = RoundedCornerShape(26.dp); val p = paint; val c = (e as? Tile)?.card; val t = (e as? Song)?.track
    Row(Modifier.fillMaxWidth().widthIn(max = 760.dp).padding(horizontal = side(), vertical = 6.dp).tap(sh, sink = 0.985f, onClick = onClick).clip(sh).background(p.panel.part(if (p.dark) 0.72f else 0.92f)).border(1.dp, p.line, sh).padding(16.dp), verticalAlignment = Alignment.CenterVertically) { Art(c?.art ?: t?.art, Modifier.size(96.dp), if (c?.kind == Kind.Artist) CircleShape else RoundedCornerShape(18.dp), 400); Spacer(Modifier.width(18.dp)); Column(Modifier.weight(1f)) { T("TOP RESULT", Type.tag, color = p.accent); N(c?.title ?: t!!.title, Type.title.copy(fontSize = 25.sp, lineHeight = 29.sp), lines = 2); N(c?.subtitle?.ifEmpty { c.kind.name } ?: t!!.artist, Type.small, color = p.soft) }; if (t != null) Box(Modifier.size(50.dp).clip(CircleShape).background(p.text), contentAlignment = Alignment.Center) { Ic(Icons.Rounded.PlayArrow, 30.dp, p.ground) } } }

// ---- albums, playlists, concerts
/** The light of a cover falls on the head of its page, up to the rim of the screen. */
@Composable private fun Modifier.lit(tones: Tones?): Modifier { val p = paint; if (p.pure) return this; val head = LocalHead.current + 12.dp; val c by animateColorAsState(tones?.let { if (p.dark) calm(it.glow, 0.10f) else lerp(it.glow, Color.White, 0.45f) } ?: Color.Transparent, tween(MELT), label = "lit")
    return drawBehind { val up = head.toPx(); val h = size.height + up; drawRect(Brush.verticalGradient(0f to c.copy(c.alpha * 0.85f), 0.45f to c.copy(c.alpha * 0.42f), 1f to c.copy(0f), startY = -up, endY = size.height), Offset(0f, -up), Size(size.width, h)) } }
/** Once the head of a list has gone, its name and its Play stay at the top of the screen. */
@Composable private fun BoxScope.PinnedPlay(st: LazyListState, title: String, l: List<Track>, tones: Tones?) { val app = LocalApp.current; val p = paint; if (LocalForm.current == Form.Tv) return; val far = with(LocalDensity.current) { 190.dp.toPx() }; val on by remember(st, far) { derivedStateOf { st.firstVisibleItemIndex > 0 || st.firstVisibleItemScrollOffset > far } }
    // The bar has a ground of its own: the veil under the clock stays away.
    if (on) DisposableEffect(Unit) { app.nav.bare = true; onDispose { app.nav.bare = false } }
    val c by animateColorAsState(lerp(p.ground, tones?.let { if (p.dark) calm(it.glow, 0.10f) else it.glow } ?: p.ground, if (p.pure) 0f else if (p.dark) 0.45f else 0.14f), tween(MELT), label = "bar")
    AnimatedVisibility(on, Modifier.align(Alignment.TopCenter), enter = fadeIn(tween(160)) + slideInVertically(tween(200)) { -it / 3 }, exit = fadeOut(tween(140))) {
        Row(Modifier.fillMaxWidth().background(c).padding(top = LocalHead.current).height(60.dp).padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) { RoundB(Icons.AutoMirrored.Rounded.ArrowBack, "Back", 44.dp, 23.dp) { app.nav.back() }; T(title, Type.head.copy(fontSize = 18.sp), Modifier.weight(1f).padding(horizontal = 10.dp))
            if (l.isNotEmpty()) RoundB(Icons.Rounded.PlayArrow, "Play $title", 46.dp, 25.dp, p.ground, p.text) { app.player.playAll(l, title) } } } }
/** The head of Liked songs, Downloads and one's own files. */
@Composable private fun ListHead(title: String, sub: String, icon: ImageVector, art: List<String>, tones: Tones?, end: @Composable RowScope.() -> Unit) { val app = LocalApp.current; val p = paint; val sh = RoundedCornerShape(16.dp); val z = if (LocalWide.current) 168.dp else 116.dp
    Column(Modifier.lit(tones)) { Row(Modifier.fillMaxWidth().padding(horizontal = side(), vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) { if (LocalForm.current != Form.Tv) RoundB(Icons.AutoMirrored.Rounded.ArrowBack, "Back", 44.dp, 23.dp, fill = p.high.part(0.8f)) { app.nav.back() }; Spacer(Modifier.weight(1f)); end() }
        Row(Modifier.fillMaxWidth().padding(horizontal = side()).padding(top = 10.dp, bottom = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(z).shadow(14.dp, sh, spotColor = Color.Black).clip(sh)) { if (art.size < 4) Box(Modifier.fillMaxSize().background(Brush.linearGradient(listOf(p.accent, lerp(p.accent, p.ground, 0.55f)))), contentAlignment = Alignment.Center) { Ic(icon, z * 0.40f, p.onAccent) }
                else { Column { for (r in 0..1) Row(Modifier.weight(1f)) { for (c in 0..1) Art(art[r * 2 + c], Modifier.weight(1f).fillMaxHeight(), RectangleShape, 300) } }; Box(Modifier.align(Alignment.BottomEnd).padding(8.dp).size(34.dp).clip(CircleShape).background(p.accent), contentAlignment = Alignment.Center) { Ic(icon, 18.dp, p.onAccent) } } }
            Spacer(Modifier.width(18.dp)); Column(Modifier.weight(1f)) { T(title, Type.title.copy(fontSize = 27.sp, lineHeight = 32.sp), Modifier.semantics { heading() }, lines = 2); Spacer(Modifier.height(4.dp)); T(sub, Type.small, color = p.soft, lines = 2) } } } }
@Composable
private fun CollectionPage(c: Card, tracks: List<Track>, facts: String, about: String? = null, by: Ref? = null, own: String? = null, shelves: List<Shelf> = emptyList(), numbers: Boolean, state: Load<*>, again: () -> Unit, st: LazyListState = rememberLazyListState(), more: Boolean = false, picture: (@Composable (Dp) -> Unit)? = null, extra: (@Composable () -> Unit)? = null) {
    val app = LocalApp.current; val d by app.library.data.collectAsState(); val p = paint; val menu = LocalMenu.current; val art = c.art ?: tracks.firstOrNull()?.art; var find by remember { mutableStateOf("") }; var finding by remember { mutableStateOf(false) }; OnBack(finding) { finding = false; find = "" }; var full by remember { mutableStateOf(false) }; val reach = reach(tracks); val there = reach.l
    BoxWithConstraints { val wide = maxWidth > 700.dp; val shown = if (find.isBlank()) there else there.filter { it.title.contains(find, true) || it.artist.contains(find, true) }; val size = if (wide) 240.dp else (maxWidth * 0.58f).coerceAtMost(280.dp)
        val names = rememberKeys(shown); val tones = if (art == null) tonesOf(tracks.firstOrNull()) else rememberTones(art)
        Rows(Modifier.fillMaxSize(), st, pads()) {
            item { Column(Modifier.lit(tones)) {
                Row(Modifier.fillMaxWidth().padding(horizontal = side(), vertical = 4.dp)) { if (LocalForm.current != Form.Tv) RoundB(Icons.AutoMirrored.Rounded.ArrowBack, "Back", 44.dp, 23.dp, fill = p.high.part(0.8f)) { app.nav.back() }; Spacer(Modifier.weight(1f)); own?.let { id -> d.playlists.firstOrNull { it.id == id && it.link != null } }?.let { l -> val sc = rememberCoroutineScope(); var busy by remember { mutableStateOf(false) }; if (busy) Box(Modifier.size(44.dp), contentAlignment = Alignment.Center) { Ic(Icons.Rounded.Refresh, 22.dp, p.faint) } else RoundB(Icons.Rounded.Refresh, "Look for new songs", 44.dp, 22.dp, fill = p.high.part(0.8f)) { busy = true; sc.launch { val n = app.accounts.update(l.id); busy = false; app.say(when (n) { null -> "The playlist can't be read right now"; 0 -> "Already up to date"; 1 -> "1 new song added"; else -> "$n new songs added" }) } }; Spacer(Modifier.width(8.dp)) }
                    if (tracks.size > 8 && LocalForm.current != Form.Tv) RoundB(Icons.Rounded.Search, "Find in this list", 44.dp, 22.dp, fill = p.high.part(0.8f)) { finding = !finding; find = "" } }
                val info = @Composable { al: Alignment.Horizontal -> Column(horizontalAlignment = al) { val ta = if (al == Alignment.CenterHorizontally) TextAlign.Center else TextAlign.Start
                    if (c.kind == Kind.Concert) { Tag("LOSSLESS CONCERT"); Spacer(Modifier.height(8.dp)) }
                    N(c.title, Type.title.copy(fontSize = if (wide) 40.sp else 27.sp, lineHeight = if (wide) 44.sp else 31.sp), lines = 3, align = ta); val who = by?.name ?: c.subtitle
                    if (who.isNotEmpty()) Box(if (by?.id?.startsWith("UC") == true) Modifier.tap(RoundedCornerShape(8.dp)) { app.nav.go(Page.ArtistPage(by.id, by.name)) }.padding(vertical = 3.dp) else Modifier.padding(vertical = 3.dp)) { if (by?.id?.startsWith("UC") == true) Plate(by.name, Type.item.copy(fontSize = 15.sp)) { app.nav.artist(by) } else T(who, Type.item.copy(fontSize = 16.sp), color = p.soft, lines = 2, align = ta) }
                    T(facts.ifEmpty { if (tracks.isEmpty()) "" else if (c.kind == Kind.Podcast) (if (tracks.size == 1) "1 episode" else "${tracks.size} episodes") else facts(tracks) }, Type.small, color = p.soft, lines = 2, align = ta); Spacer(Modifier.height(16.dp))
                    Row(Modifier.focusGroup(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) { if (tracks.isNotEmpty()) { Pill("Play", Icons.Rounded.PlayArrow, true, true) { app.player.playAll(there.ifEmpty { tracks }, c.title) }; RoundB(Icons.Rounded.Shuffle, "Shuffle", 48.dp, 23.dp, fill = p.high) { app.player.play(there.ifEmpty { tracks }, 0, c.title, shuffle = true) }
                        SaveButton(tracks) }
                        if (own == null) { val k = d.saved.any { it.id == c.id }; RoundB(if (k) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder, if (k) "Remove from your library" else "Keep in your library", 48.dp, 23.dp, if (k) p.accent else p.text, p.high) { app.library.keep(c.copy(art = art)) } } else RoundB(Icons.Rounded.MoreHoriz, "More", 48.dp, 23.dp, fill = p.high) { d.playlists.firstOrNull { it.id == own }?.let { pl -> menu(Menu.Pick(pl.name, listOf("Rename", "Copy as text", "Export playlist", "Delete", if (app.along.keeps(own)) "Stop keeping it offline" else "Keep it offline (downloads)"), -1) { i -> when (i) { 4 -> app.along.keep(own, !app.along.keeps(own)); 0 -> app.scope.launch { delay(250); menu(Menu.Name(pl)) }; 1 -> { app.platform.copy(pl.tracks.joinToString("\n") { "${it.artist} - ${it.title}" }); app.say("Copied") }; 2 -> app.scope.launch { delay(250); menu(exportMenu(app, pl.name, pl.tracks)) }; 3 -> { app.library.delete(own); app.nav.back() }; else -> Unit } }) } } } } }
                val pic = @Composable { Resting(rememberStop(remember { c.id }), true) { picture?.invoke(size) ?: Art(art, Modifier.size(size).shadow(18.dp, RoundedCornerShape(16.dp), spotColor = Color.Black), RoundedCornerShape(16.dp), 900, icon(c.kind)) } }
                if (wide) Row(Modifier.fillMaxWidth().padding(horizontal = side(), vertical = 14.dp), verticalAlignment = Alignment.Bottom) { pic(); Spacer(Modifier.width(30.dp)); Box(Modifier.weight(1f)) { info(Alignment.Start) } } else Column(Modifier.fillMaxWidth().padding(horizontal = side()), horizontalAlignment = Alignment.CenterHorizontally) { pic(); Spacer(Modifier.height(20.dp)); info(Alignment.CenterHorizontally) }
                if (finding) Field(find, "Find in this list", Modifier.fillMaxWidth().padding(horizontal = side(), vertical = 10.dp)) { find = it }
                if (!about.isNullOrBlank()) Box(Modifier.padding(horizontal = side(), vertical = 10.dp).tap(RoundedCornerShape(10.dp), sink = 0.99f) { full = !full }) { T(about, Type.body, color = p.soft, lines = if (full) 60 else 2) }
                extra?.invoke(); Spacer(Modifier.height(12.dp)); reach.note?.invoke(); Picked(shown, own?.let { "list:$it" })
            } }
            if (state is Load.Busy) item { Busy() }; if (state is Load.Failed) item { Sorry(state.why, again = again) }
            items(shown.size, { names[it] }) { i -> val t = shown[i]; SongRow(t, glides(), number = if (numbers) i + 1 else null, art = !numbers, sub = if (c.kind == Kind.Podcast && t.seconds > 0) listOfNotNull(t.year, d.episodes[t.id].let { at -> if (at == HEARD) "Played" else if (at != null && at > 15_000 && t.seconds * 1000L > at) long(t.seconds - (at / 1000).toInt()) + " left" else long(t.seconds) }).joinToString(" • ") else t.artist.takeIf { numbers && it.isNotEmpty() }, list = own) { app.player.play(shown, i, c.title) } }
            if (state is Load.Done && tracks.isEmpty()) item { Sorry("Nothing in here yet", Icons.Rounded.MusicOff, null) }
            if (more) item { Busy() }
            items(shelves.size) { Box(Modifier.padding(top = 24.dp)) { ShelfView(shelves[it]) } }
        }
        PinnedPlay(st, c.title, there, tones) }
}
@Composable
fun OpenedPage(card: Card) { val app = LocalApp.current; val sc = rememberCoroutineScope(); val l = load("open:${card.id}") { openCard(app, card) }; val s = l.state.value; val c = (s as? Load.Done)?.v; val later = remember(c) { mutableStateListOf<Track>() }; var next by remember(c) { mutableStateOf(c?.next) }; var busy by remember { mutableStateOf(false) }; val st = rememberLazyListState()
    CollectionPage(c?.card?.let { x -> x.copy(art = x.art ?: card.art) } ?: card, c?.tracks.orEmpty() + later, c?.facts.orEmpty(), c?.about, c?.by, shelves = c?.shelves.orEmpty(), numbers = card.kind == Kind.Album || card.kind == Kind.Concert, state = s, again = l.again, st = st, more = next != null)
    LaunchedEffect(c, next) { val n = next; if (n != null && !busy) { busy = true; try { val (t, m) = withContext(Dispatchers.Default) { YtMusic.collectionMore(n) }; later += t; next = m.takeIf { t.isNotEmpty() && later.size < 5000 } } catch (e: CancellationException) { throw e } catch (_: Exception) { next = null } finally { busy = false } } } }
@Composable
fun OwnListPage(id: String) { val app = LocalApp.current; val d by app.library.data.collectAsState(); val pl = d.playlists.firstOrNull { it.id == id } ?: return Column(Modifier.padding(pads())) { PageTop("Playlist"); Sorry("This playlist is gone", Icons.Rounded.MusicOff, null) }
    CollectionPage(Card(Kind.Playlist, id, pl.name, if (pl.link != null) "Kept up to date" else "Your playlist", pl.tracks.firstOrNull()?.art), pl.tracks, "", pl.about, own = id, numbers = false, state = Load.Done(Unit), again = {}, picture = { Cover(pl, it, RoundedCornerShape(16.dp)) }) }

// ---- radio and concerts
private val Genres = listOf("bollywood", "pop", "rock", "jazz", "classical", "electronic", "chillout", "lofi", "hiphop", "news", "metal", "ambient", "country", "blues", "reggae", "oldies")
private val radioLanguages = listOf("Any language", "Hindi", "English", "Punjabi", "Urdu", "Bengali", "Tamil", "Telugu", "Marathi", "Gujarati", "Kannada", "Malayalam", "Nepali", "Arabic", "French", "Spanish", "German", "Italian", "Portuguese", "Russian", "Japanese", "Korean", "Chinese", "Turkish", "Dutch", "Indonesian")
private val radioSorts = listOf("Clicks", "Trend", "Votes", "Name")
private val radioCountries by lazy {
    listOf("" to "All countries") + java.util.Locale.getISOCountries().map {
        it to java.util.Locale("", it).getDisplayCountry(java.util.Locale.ENGLISH)
    }.sortedBy { it.second }
}

@Composable
fun RadioView() {
    val app = LocalApp.current
    val d by app.library.data.collectAsState()
    val menu = LocalMenu.current
    val c = d.settings.region ?: app.platform.country
    val tabs = listOf("Mine", "Near you", "Lossless", "World")
    var pick by rememberSaveable { mutableIntStateOf(if (d.stations.isNotEmpty()) 0 else 1) }
    var tag by rememberSaveable { mutableIntStateOf(0) }
    var language by rememberSaveable { mutableIntStateOf(0) }
    var country by rememberSaveable { mutableIntStateOf(0) }
    var sort by rememberSaveable { mutableIntStateOf(0) }
    var descending by rememberSaveable { mutableStateOf(true) }
    var q by rememberSaveable { mutableStateOf("") }
    var ask by remember { mutableStateOf(q.trim()) }
    LaunchedEffect(q) { delay(350); ask = q.trim() }
    val tags = remember { listOf("All tags") + Genres.map { it.replaceFirstChar(Char::uppercase) } }
    val countries = remember { radioCountries.map { it.second } }
    val code = if (pick == 1) c else radioCountries[country].first
    val query = Radio.filterQuery(ask, Genres.getOrNull(tag - 1).orEmpty(),
        if (language == 0) "" else radioLanguages[language], code, pick == 2, sort, descending)
    val l = load("radio:$pick:$query", 30) { if (pick == 0) emptyList() else Radio.filtered(query) }
    Rows(contentPadding = pads()) {
        item {
            PageTop("Radio", sub = "Live from everywhere")
            Field(q, "Station name", Modifier.fillMaxWidth().padding(horizontal = side(), vertical = 6.dp)) {
                q = it
                if (pick == 0 && it.isNotBlank()) pick = 3
            }
            Spacer(Modifier.height(6.dp))
            Chips(tabs, pick) {
                pick = it
                if (it == 0) { q = ""; ask = "" }
                if (it == 1 || it == 3) country = 0
            }
            if (pick != 0) {
                Spacer(Modifier.height(8.dp))
                Chips(listOf(tags[tag], radioLanguages[language], if (pick == 1) "Near you · $code" else countries[country],
                    "Sort · " + radioSorts[sort], if (descending) "↓ Descending" else "↑ Ascending", "Reset"), -1) {
                    when (it) {
                        0 -> menu(Menu.Pick("Station tag", tags, tag) { tag = it })
                        1 -> menu(Menu.Pick("Station language", radioLanguages, language) { language = it })
                        2 -> menu(Menu.Pick("Country", countries, if (pick == 1) radioCountries.indexOfFirst { it.first == code } else country) {
                            country = it
                            if (pick == 1) pick = 3
                        })
                        3 -> menu(Menu.Pick("Sort stations by", radioSorts, sort) { sort = it; descending = it != 3 })
                        4 -> descending = !descending
                        else -> { tag = 0; language = 0; country = 0; sort = 0; descending = true; pick = 3; q = ""; ask = "" }
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
        }
        if (pick == 0) { val s = d.stations; items(s.size) { i -> SongRow(s[i], sub = s[i].quality) { app.player.play(listOf(s[i]), 0, "Radio") } }; if (s.isEmpty()) item { Sorry("Stations you keep appear here. Hold a station to keep it", Icons.Rounded.Radio, null) } }
        else when (val s = l.state.value) { Load.Busy -> item { Busy() }; is Load.Failed -> item { Sorry(s.why) { l.again() } }; is Load.Done -> { items(s.v.size) { i -> val t = s.v[i]; SongRow(t, sub = listOfNotNull(t.quality?.takeIf { !t.lossless }, t.artist.ifEmpty { null }).joinToString(" • "), trailing = if (LocalForm.current == Form.Tv) null else ({ val on = d.stations.any { it.id == t.id }; RoundB(if (on) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder, if (on) "Remove from your stations" else "Keep this station", 42.dp, 21.dp, if (on) Color(0xFFFF4D6D) else paint.soft) { app.library.station(t) } })) { app.player.play(listOf(t), 0, "Radio") } }; if (s.v.isEmpty()) item { Sorry("No stations found", Icons.Rounded.Radio, null) } } } } }
@Composable
fun ConcertsView() { var q by rememberSaveable { mutableStateOf("") }; var ask by remember { mutableStateOf(q) }; LaunchedEffect(q) { delay(500); ask = q.trim() }
    if (ask.length > 2) { val l = load("concerts:$ask") { Concerts.search(ask) }; val s = l.state.value; if (s is Load.Done && s.v.isNotEmpty()) { CardGrid("Lossless concerts", s.v.map { (it as Tile).card }) { ConcertField(q) { q = it } }; return }; Column(Modifier.padding(pads())) { PageTop("Lossless concerts"); ConcertField(q) { q = it }; when (s) { is Load.Failed -> Sorry(s.why) { l.again() }; is Load.Done -> Sorry("No concerts found. Bands decide themselves whether their shows may be shared", Icons.Rounded.Stadium, null); else -> Busy() } }; return }
    val all = Concerts.Pick.entries.map { p -> load("concerts:${p.name}") { Concerts.shelf(p) } }
    Rows(contentPadding = pads(), verticalArrangement = Arrangement.spacedBy(22.dp)) { item { PageTop("Lossless concerts"); T("Whole shows in FLAC, many in 24-bit, shared with the bands' blessing. Every detail of the recording arrives.", Type.body, Modifier.padding(horizontal = side(), vertical = 4.dp).widthIn(max = 700.dp), paint.soft, 4); ConcertField(q) { q = it } }; items(all.size) { i -> when (val s = all[i].state.value) { is Load.Done -> ShelfView(s.v); is Load.Failed -> if (i == 0) Sorry(s.why) { all.forEach { it.again() } }; else -> if (i == 0) Ghosts() } } } }
@Composable private fun ConcertField(q: String, f: (String) -> Unit) = Field(q, "Band, place or year", Modifier.fillMaxWidth().widthIn(max = 760.dp).padding(horizontal = side(), vertical = 8.dp), onChange = f)

// ---- library
@Composable
fun MinePage() { val app = LocalApp.current; val d by app.library.data.collectAsState(); val menu = LocalMenu.current; val p = paint; val form = LocalForm.current; var f by rememberSaveable { mutableIntStateOf(0) }; val kinds = listOf("Playlists", "Albums", "Artists")
    Rows(Modifier.sweep { w -> val n = f + w; if (n in kinds.indices) { f = n; true } else if (n < 0) { app.nav.go(Page.Explore); true } else false }, contentPadding = pads()) {
        item { PageTop("Library", false) { if (form != Form.Tv) { RoundB(Icons.Rounded.FileDownload, "Bring playlists from elsewhere", 44.dp, 23.dp) { app.nav.go(Page.ImportPage()) }; RoundB(Icons.Rounded.Add, "Add to your library", 44.dp, 26.dp) { menu(Menu.Quick("Add to your library", acts = listOf(QuickAct(Icons.AutoMirrored.Rounded.QueueMusic, "New playlist") { menu(Menu.Name(null)) }, QuickAct(Icons.Rounded.Podcasts, "Podcast", "By its RSS link") { menu(Menu.Feed) }))) } }; if (form == Form.Phone && !LocalWide.current) GearB() }
            Segments(kinds, f, Modifier.padding(horizontal = side(), vertical = 6.dp).widthIn(max = 460.dp).fillMaxWidth()) { f = it }
            Row(Modifier.fillMaxWidth().padding(start = side() - 6.dp, end = side() - 10.dp, top = 4.dp, bottom = 2.dp), verticalAlignment = Alignment.CenterVertically) { val names = listOf("Recently added", "Name", "Most songs").let { if (f == 0) it else it.take(2) }; val at = d.settings.librarySort.coerceIn(names.indices)
                Row(Modifier.tap(RoundedCornerShape(12.dp), label = "Sort by") { menu(Menu.Pick("Sort by", names, at) { i -> app.library.settings { it.copy(librarySort = i) } }) }.padding(horizontal = 8.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) { Ic(Icons.Rounded.Sort, 17.dp, p.soft); Spacer(Modifier.width(8.dp)); T(names[at], Type.small.copy(fontWeight = FontWeight.Medium), color = p.soft) }
                Spacer(Modifier.weight(1f)); if (form != Form.Tv) RoundB(if (d.settings.libraryGrid) Icons.Rounded.ListView else Icons.Rounded.GridView, if (d.settings.libraryGrid) "Show as list" else "Show as tiles", 44.dp, 20.dp, p.soft) { app.library.settings { it.copy(libraryGrid = !it.libraryGrid) } } } }
        // The lists that everyone has stand first, small and always in the same place.
        if (f == 0) { val jobs = app.downloads.jobs.size
            class B(val t: String, val n: String, val i: ImageVector, val to: Page)
            val l = listOfNotNull(B("Liked songs", songs(d.liked.size), Icons.Rounded.Favorite, Page.Mine2("liked")), B("Downloads", if (jobs > 0) "$jobs on their way" else songs(d.downloads.size), Icons.Rounded.Download, Page.Mine2("downloads")), if (d.queuedSongs.isNotEmpty()) B("Play later", songs(d.queuedSongs.size), Icons.Rounded.Bookmark, Page.Mine2("queued")) else null, if (d.moments.isNotEmpty()) B("Moments", if (d.moments.size == 1) "1 moment" else "${d.moments.size} moments", Icons.Rounded.Star, Page.MomentsPage) else null, B("On this device", "Your own files", Icons.Rounded.Folder, Page.Mine2("own")))
            items(l.size) { i -> val b = l[i]; Row(Modifier.fillMaxWidth().padding(horizontal = side() - 8.dp).tap(RoundedCornerShape(16.dp), sink = 0.985f, label = b.t) { app.nav.go(b.to) }.padding(horizontal = 8.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) { Box(Modifier.size(58.dp).clip(RoundedCornerShape(10.dp)).background(Brush.linearGradient(listOf(p.accent.copy(0.34f), p.accent.copy(0.12f)))), contentAlignment = Alignment.Center) { Ic(b.i, 24.dp, p.accent) }; Spacer(Modifier.width(14.dp)); Column(Modifier.weight(1f)) { T(b.t, Type.item); T(b.n, Type.small, color = p.soft) } } } }
        if (f == 0) item("made") { MadeForYou() }
        val pins = d.settings.pinned; class Found(val id: String, val name: String, val count: Int, val own: Playlist?, val card: Card?)
        val s = d.saved.filter { when (f) { 0 -> it.kind == Kind.Playlist || it.kind == Kind.Podcast; 1 -> it.kind == Kind.Album || it.kind == Kind.Concert; else -> it.kind == Kind.Artist } }; val all = ((if (f == 0) d.playlists.map { Found(it.id, it.name, it.tracks.size, it, null) } else emptyList()) + s.map { Found(it.id, it.title, 0, null, it) }).let { x -> when (d.settings.librarySort) { 1 -> x.sortedBy { it.name.lowercase() }; 2 -> if (f == 0) x.sortedByDescending { it.count } else x; else -> x } }.sortedByDescending { it.id in pins }
        if (d.settings.libraryGrid && form != Form.Tv) item { BoxWithConstraints(Modifier.padding(horizontal = side(), vertical = 12.dp)) { val gap = 16.dp; val n = ((maxWidth + gap) / (tile() + gap)).toInt().coerceAtLeast(2); val w = (maxWidth - gap * (n - 1)) / n
            Column(verticalArrangement = Arrangement.spacedBy(20.dp)) { all.chunked(n).forEach { r -> Row(horizontalArrangement = Arrangement.spacedBy(gap)) { r.forEach { x -> x.card?.let { TileView(it, w) } ?: x.own!!.let { pl -> val stop = rememberStop(pl.id); val trip = LocalJourney.current; Column(Modifier.width(w).tap(RoundedCornerShape(12.dp), label = pl.name, hold = { menu(listMenu(app, pl.name, pl.tracks, pl, menu)) }) { trip?.leave(stop); app.nav.go(Page.OwnList(pl.id)) }) { Resting(stop) { Cover(pl, w, RoundedCornerShape(12.dp)) }; Spacer(Modifier.height(9.dp)); N(pl.name, Type.item.copy(fontSize = 15.sp, lineHeight = 20.sp), lines = 2); T(songs(pl.tracks.size), Type.small.copy(fontSize = 13.sp), color = p.soft) } } } } } } } }
        else { val names = rowKeys(all.map { it.id }); items(all.size, { names[it] }) { i -> Box(glides()) { val x = all[i]; val mark = @Composable { if (x.id in pins) Ic(Icons.Rounded.PushPin, 16.dp, p.accent, Modifier.padding(end = 6.dp), "Pinned") else Ic(Icons.AutoMirrored.Rounded.KeyboardArrowRight, 22.dp, p.faint, Modifier.padding(end = 2.dp)) }; x.card?.let { CardRow(it) { mark(); Spacer(Modifier.width(8.dp)) } }
            ?: x.own!!.let { pl -> val stop = rememberStop(pl.id); val trip = LocalJourney.current; Row(Modifier.fillMaxWidth().padding(horizontal = side() - 8.dp).tap(RoundedCornerShape(16.dp), sink = 0.985f, hold = { menu(listMenu(app, pl.name, pl.tracks, pl, menu)) }) { trip?.leave(stop); app.nav.go(Page.OwnList(pl.id)) }.padding(horizontal = 8.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) { Resting(stop) { Cover(pl, 58.dp, RoundedCornerShape(10.dp)) }; Spacer(Modifier.width(14.dp)); Column(Modifier.weight(1f)) { N(pl.name, Type.item); T(songs(pl.tracks.size), Type.small, color = p.soft) }; mark() } } } } }
        if (f == 1 && app.server() != null) item { val a = load("server:new", 10) { app.server()!!.albums("newest") }.state.value; if (a is Load.Done) Box(Modifier.padding(top = 16.dp)) { ShelfView(Shelf("On your server", a.v, strap = "YOUR OWN MUSIC")) } }
        if (s.isEmpty() && (f != 0 || d.playlists.isEmpty())) item { Sorry(when (f) { 0 -> "Make your first playlist, or bring yours from another service"; 1 -> "Albums you keep appear here"; else -> "Artists you follow appear here" }, icon(when (f) { 0 -> Kind.Playlist; 1 -> Kind.Album; else -> Kind.Artist }), if (f == 0 && form != Form.Tv) "Bring my playlists" else null) { app.nav.go(Page.ImportPage()) } }
    } }
@Composable
fun MineList(what: String) { if (what == "queued") { QueuedSongs(); return }; val export = LocalMenu.current; val app = LocalApp.current; val d by app.library.data.collectAsState(); val p = paint; if (what == "own" && app.own == null) LaunchedEffect(Unit) { app.readOwn() }
    val (title, l) = when (what) { "liked" -> "Liked songs" to d.liked; "downloads" -> "Downloads" to remember(d.downloads) { d.downloads.values.sortedByDescending { it.at }.map { it.track } }; "own" -> "On this device" to app.own.orEmpty(); else -> { val id = what.removePrefix("smart:"); val h = app.library.history.collectAsState().value.size / 5; Smart.name(id) to remember(id, h, d.liked.size, d.hidden.size) { Smart.list(id, d, app.library.history.value) } } }; var sort by rememberSaveable(what) { mutableIntStateOf(0) }; var q by rememberSaveable(what) { mutableStateOf("") }
    var folders by rememberSaveable(what) { mutableStateOf(false) }
    if (what == "own" && folders) { FolderBrowser(l) { folders = false }; return }
    var format by rememberSaveable(what) { mutableIntStateOf(0) }
    val filtered = remember(l, format) { when (format) {
        1 -> l.filter { it.lossless }
        2 -> l.filter { it.flac }
        else -> l
    } }
    val reach = reach(filtered); val there = reach.l
    val shown = remember(there, sort, q) { (if (q.isBlank()) there else there.filter { it.title.contains(q, true) || it.artist.contains(q, true) || it.album?.name.orEmpty().contains(q, true) }).let { x -> when (sort) { 1 -> x.sortedBy { it.title.lowercase() }; 2 -> x.sortedBy { it.artist.lowercase() }; 3 -> x.sortedBy { it.album?.name.orEmpty().lowercase() }; else -> x } } }
    val art = remember(l) { l.asSequence().mapNotNull { it.art }.distinct().take(4).toList() }; val tones = if (art.isEmpty()) tonesOf(l.firstOrNull()) else rememberTones(art.first()); val st = rememberLazyListState(); val names = rememberKeys(shown)
    Box(Modifier.fillMaxSize()) {
    Rows(Modifier.fillMaxSize().sweep { step ->
        val next = sort + step
        if (next in 0..3 && l.isNotEmpty()) { sort = next; true }
        else if (step < 0) app.nav.back() else false
    }, st, contentPadding = pads()) { item { val sz = if (what == "downloads") remember(d.downloads) { d.downloads.values.sumOf { it.size } } else 0L; ListHead(title, facts(l) + if (what == "downloads" && sz > 0) " · ${sz shr 20} MB" else "", when (what) { "liked" -> Icons.Rounded.Favorite; "downloads" -> Icons.Rounded.Download; "own" -> Icons.Rounded.Folder; "smart:morning" -> Icons.Rounded.LightMode; "smart:night" -> Icons.Rounded.Bedtime; "smart:forgotten" -> Icons.Rounded.History; "smart:fresh" -> Icons.Rounded.Favorite; else -> Icons.Rounded.Insights }, art, tones) { if (shown.isNotEmpty() && LocalForm.current != Form.Tv) RoundB(Icons.Rounded.IosShare, "Export playlist", 44.dp, 23.dp) { export(exportMenu(app, title, shown)) }; if (what == "own") { if (LocalForm.current != Form.Tv) RoundB(Icons.Rounded.CreateNewFolder, "Add a folder", 44.dp, 23.dp) { app.platform.pickFolder { f -> app.library.settings { it.copy(musicFolders = (it.musicFolders + f).distinct()) }; app.readOwn() } }; RoundB(Icons.Rounded.Refresh, "Look again", 44.dp, 23.dp) { app.readOwn() } } }
            if (l.isNotEmpty()) {
        if (what == "own") Box(Modifier.padding(horizontal = side(), vertical = 6.dp)) {
            Pill("Browse folders", Icons.Rounded.Folder) { folders = true }
        }
        if (what == "downloads" || what == "own") {
            Chips(listOf("All · " + l.size, "Lossless · " + remember(l) { l.count { it.lossless } }, "FLAC · " + remember(l) { l.count { it.flac } }), format) { format = it }
            if (shown.isEmpty()) T("No matching songs", Type.small, Modifier.padding(horizontal = side(), vertical = 10.dp), p.soft)
        }
        if (shown.isNotEmpty()) BigPlay(shown, title, Modifier.padding(horizontal = side(), vertical = 10.dp)); if (what == "liked") SaveAll(l); if (what.startsWith("smart:")) Box(Modifier.padding(horizontal = side()).padding(bottom = 8.dp)) { Pill("Save as a playlist", Icons.AutoMirrored.Rounded.PlaylistAdd) { app.library.create(title, l); app.say("Saved as $title") } }; reach.note?.invoke(); Picked(shown, what.takeIf { it == "liked" || it == "downloads" }); if (l.size > 12 && LocalForm.current != Form.Tv) Field(q, "Find", Modifier.fillMaxWidth().widthIn(max = 760.dp).padding(horizontal = side(), vertical = 6.dp)) { q = it }; Segments(listOf(if (what.startsWith("smart:")) "Top" else "Newest", "Title", "Artist", "Album"), sort, Modifier.padding(horizontal = side(), vertical = 8.dp).widthIn(max = 460.dp).fillMaxWidth()) { sort = it } } }
        if (what == "downloads") { val j = app.downloads.jobs; if (j.isNotEmpty()) { item { LoadHead(Modifier.widthIn(max = 900.dp).padding(horizontal = side(), vertical = 10.dp)) }; items(j.size, { "job:" + j[it].track.id }) { i -> Box(Modifier.animateItem().widthIn(max = 900.dp)) { LoadRow(j[i], side() - 8.dp, i == 0) } } }; item { PlaceRow(Modifier.widthIn(max = 900.dp).padding(horizontal = side() - 8.dp, vertical = 10.dp)) } }
        if (what == "own" && app.own == null) item { Busy() } else if (l.isEmpty() && app.downloads.jobs.isEmpty()) item { Sorry(when (what) { "liked" -> "Touch the heart on a song you love"; "downloads" -> "Songs you download play without a network"; "own" -> "No music files found on this device"; else -> "This list fills up as you listen" }, Icons.Rounded.MusicOff, null) }
        items(shown.size, { names[it] }) { i -> val x = if (what == "downloads") d.downloads[shown[i].id] else null; if (x != null) Box(glides()) { KeptRow(x, side()) { app.player.play(shown, i, title) } } else SongRow(shown[i], glides()) { app.player.play(shown, i, title) } } }
    PinnedPlay(st, title, shown, tones) } }

@Composable
private fun QueuedSongs() {
    val app = LocalApp.current
    val data by app.library.data.collectAsState()
    val songs = data.queuedSongs
    val p = paint
    val menu = LocalMenu.current; val names = rememberKeys(songs)
    fun move(from: Int, to: Int) {
        app.library.editQueued { list ->
            if (list !== songs || to !in list.indices) list
            else list.toMutableList().apply { add(to, removeAt(from)) }
        }
    }
    Rows(contentPadding = pads()) {
        item {
            PageTop("Play later", sub = songs.size.toString() + " selected") {
                if (songs.isNotEmpty()) RoundB(Icons.Rounded.DeleteSweep, "Clear selection") {
                    menu(Menu.Quick("Clear Play later?", "Playback will continue", acts = listOf(
                        QuickAct(Icons.Rounded.Close, "Cancel") {},
                        QuickAct(Icons.Rounded.DeleteSweep, "Clear list") { app.library.editQueued { emptyList() } }
                    )))
                }
            }
            T(if (songs.isEmpty()) "Open a song's menu and choose Add to Play later."
              else "Plays in order and stops after the last song. Edits apply next time you start this list.",
              Type.body, Modifier.padding(horizontal = side(), vertical = 10.dp), p.soft, lines = 4)
            if (songs.isNotEmpty()) Pill("Play in order", Icons.Rounded.PlayArrow, filled = true,
                modifier = Modifier.padding(horizontal = side(), vertical = 8.dp)) { app.player.playQueued() }
        }
        items(songs.size, { names[it] }) { i ->
            SongRow(songs[i], glides(), trailing = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (i > 0) RoundB(Icons.Rounded.KeyboardArrowUp, "Move up", 44.dp, 20.dp) { move(i, i - 1) }
                    if (i < songs.lastIndex) RoundB(Icons.Rounded.KeyboardArrowDown, "Move down", 44.dp, 20.dp) { move(i, i + 1) }
                    RoundB(Icons.Rounded.Close, "Remove from Play later", 44.dp, 19.dp, p.soft) {
                        app.library.editQueued { list ->
                            if (list !== songs) list else list.filterIndexed { n, _ -> n != i }
                        }
                    }
                }
            }) { app.player.playQueued(i) }
        }
    }
}

// ---- looking back
@Composable
fun LookBack() { val app = LocalApp.current; val h by app.library.history.collectAsState(); val p = paint; var span by rememberSaveable { mutableIntStateOf(1) }; val days = listOf(7, 30, 365, 36500)
    val l = remember(h.size, span) { app.library.lookBack(System.currentTimeMillis() - days[span] * 86_400_000L) }
    Rows(contentPadding = pads(), verticalArrangement = Arrangement.spacedBy(14.dp)) { item { PageTop("In numbers", sub = "Counted on this device, seen by nobody else"); Spacer(Modifier.height(8.dp)); Segments(listOf("Week", "Month", "Year", "All time"), span, Modifier.padding(horizontal = side()).widthIn(max = 460.dp).fillMaxWidth()) { span = it } }
        if (l.plays == 0) item { Sorry("Play some music, and your story begins here", Icons.Rounded.Insights, null) } else {
            item { val sh = RoundedCornerShape(28.dp); Column(Modifier.fillMaxWidth().padding(horizontal = side()).clip(sh).background(p.panel.part(if (p.dark) 0.72f else 0.92f)).border(1.dp, p.line, sh)) { Box(Modifier.fillMaxWidth().height(170.dp), contentAlignment = Alignment.Center) { Tide(0.42f); Column(horizontalAlignment = Alignment.CenterHorizontally) { val m = l.seconds / 60; Rolling(if (m >= 120) "${m / 60} h ${m % 60} min" else "$m min", Type.hero, p.text); T("of music", Type.item, color = p.soft) } }
                Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min).padding(vertical = 15.dp)) { listOf("${l.plays}" to "Songs", "${l.artists.size}" to "Artists", "${l.fresh}" to "New to you", "${l.streak}" to if (l.streak == 1) "Day" else "Days in a row").forEachIndexed { i, (n, t) -> if (i > 0) Box(Modifier.width(1.dp).fillMaxHeight().background(p.line)); Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) { Rolling(n, Type.head.copy(fontSize = 19.sp), p.text); T(t, Type.small, color = p.faint) } } } } }
            item { Heading("When you listen"); val top = (l.hours.maxOrNull() ?: 1).coerceAtLeast(1); Row(Modifier.fillMaxWidth().padding(horizontal = side(), vertical = 8.dp).height(110.dp), horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.Bottom) { l.hours.forEachIndexed { i, s -> Column(Modifier.weight(1f).semantics(true) { contentDescription = "$i o'clock: ${s / 60} minutes" }, horizontalAlignment = Alignment.CenterHorizontally) { Box(Modifier.fillMaxWidth().height((4 + 82f * s / top).dp).clip(RoundedCornerShape(5.dp)).background(if (s == top) p.accent else p.accent.copy(0.38f))); T(if (i % 6 == 0) "$i" else "", Type.tag, color = p.faint) } } } }
            item { ShelfView(Shelf("Your artists", l.artists.take(15).map { Tile(Card(Kind.Artist, it.id.orEmpty(), it.name, "${it.seconds / 60} min", it.art)) })) }
            item { Heading("Your songs") }; val songs = l.songs.take(50).map { x -> Track(x.id!!, x.name, listOf(Ref(x.sub)), art = x.art, source = if (x.id.length == 11) Source.YouTube else if ("archive.org" in x.id) Source.Archive else if (x.id.startsWith("http")) Source.Feed else Source.File) }; items(songs.size) { i -> SongRow(songs[i], number = i + 1, sub = "${songs[i].artist} • ${l.songs[i].plays} times") { app.player.play(songs, i, "Your songs") } } } } }

// ---- bringing playlists
private fun exportMenu(app: Phazr, name: String, songs: List<Track>): Menu.Quick {
    fun save(ext: String) {
        app.scope.launch {
            val content = withContext(Dispatchers.Default) {
                val doc = PlaylistFiles.document(name, songs)
                when (ext) {
                    "json" -> PlaylistFiles.encode(doc)
                    "csv" -> PlaylistFiles.csv(doc.songs)
                    else -> songs.joinToString("\n") { it.artist + " - " + it.title }
                }
            }
            val safe = name.filter { it.isLetterOrDigit() || it in " -_" }.take(70).trim()
            app.platform.saveText("Phazr " + safe + "." + ext, content) { app.say(if (it) "Playlist saved" else "Not saved") }
        }
    }
    return Menu.Quick("Export playlist", "Song details only", acts = listOf(
        QuickAct(Icons.Rounded.FileDownload, "Phazr playlist", "JSON with YouTube Music IDs") { save("json") },
        QuickAct(Icons.Rounded.IosShare, "CSV", "For spreadsheets and transfer tools") { save("csv") },
        QuickAct(Icons.AutoMirrored.Rounded.QueueMusic, "Text", "One artist and song per line") { save("txt") }
    ))
}

@Composable
fun ImportView(link: String) {
    val app = LocalApp.current
    val p = paint
    var text by remember { mutableStateOf(link) }
    val sc = rememberCoroutineScope()
    var note by remember { mutableStateOf("") }
    var name by remember { mutableStateOf("") }
    var done by remember { mutableFloatStateOf(-1f) }
    var missed by remember { mutableStateOf<List<Import.Wanted>>(emptyList()) }
    var tracks by remember { mutableStateOf<List<Track>>(emptyList()) }
    var job by remember { mutableStateOf<Job?>(null) }
    var onlyFlac by remember { mutableStateOf(false) }
    /** The link these songs came by. */
    var came by remember { mutableStateOf<String?>(null) }
    var choices by remember { mutableStateOf<List<Import.Found>>(emptyList()) }
    fun reset() { tracks = emptyList(); missed = emptyList(); choices = emptyList(); note = "" }
    fun go(raw: String, selected: Import.Found? = null) {
        if (job != null) return
        reset()
        if (selected == null && raw.isBlank()) { note = "Paste a playlist link or select a file"; return }
        job = sc.launch(start = CoroutineStart.LAZY) {
            note = "Reading playlist."; came = if (selected == null && !onlyFlac) Import.address(raw) else null
            try {
                val lists = withContext(Dispatchers.Default) {
                    val input = raw.trim().removePrefix("\uFEFF")
                    when {
                        selected != null -> listOf(selected)
                        !input.startsWith("{") -> listOf(Import.read(input))
                        else -> Import.spotifyFile(input).ifEmpty {
                            val file = PlaylistFiles.read(input)
                            listOf(Import.Found(file.name, file.songs.map { Import.Wanted(it.title, it.artist, it.seconds, it.video) }))
                        }
                    }
                }
                if (lists.size > 1) {
                    choices = lists
                    note = "Choose a Spotify playlist"
                    return@launch
                }
                val found = lists.single()
                val card = found.card
                var extra = found.notice.orEmpty()
                var wanted = found.wanted
                name = found.name
                if (card != null) {
                    val c = withContext(Dispatchers.Default) { YtMusic.collection(card) }
                    name = c.card.title
                    val all = c.tracks.toMutableList()
                    val seen = mutableSetOf<String>()
                    var n = c.next
                    while (all.size < PlaylistFiles.LIMIT) {
                        val token = n ?: break
                        if (!seen.add(token)) break
                        note = "${all.size} songs found."
                        val (chunk, next) = withContext(Dispatchers.Default) { YtMusic.collectionMore(token) }
                        all.addAll(chunk)
                        n = next
                        if (chunk.isEmpty()) break
                    }
                    if (n != null || all.size > PlaylistFiles.LIMIT) extra = "Only the first available songs are shown (up to 10,000)."
                    val visible = all.take(PlaylistFiles.LIMIT)
                    if (onlyFlac) wanted = visible.map { Import.Wanted(it.title, it.artist, it.seconds) }
                    else tracks = visible
                }
                if (wanted.isNotEmpty()) {
                    note = if (onlyFlac) "Checking FLAC files on this device…" else "Matching songs…"
                    val local = if (onlyFlac) withContext(Dispatchers.IO) {
                        app.platform.ownMusic(app.library.data.value.settings.musicFolders)
                            .filter { it.flac || it.id.endsWith(".flac", true) }
                            .groupBy { Import.matchKey(it.title, it.artist) }
                    } else emptyMap()
                    val unique = withContext(Dispatchers.Default) { wanted.distinct() }
                    val matches = HashMap<Import.Wanted, Track?>()
                    var start = 0
                    while (start < unique.size) {
                        ensureActive()
                        val end = minOf(unique.size, start + if (onlyFlac || unique[start].video != null) 128 else 8)
                        val block = unique.subList(start, end)
                        val results = withContext(Dispatchers.IO) {
                            block.chunked(4).flatMap { batch ->
                                batch.map { w -> async {
                                    val id = w.video
                                    try {
                                        when {
                                            onlyFlac -> local[Import.matchKey(w.title, w.artist)]?.firstNotNullOfOrNull { t ->
                                                if (w.seconds > 0 && t.seconds > 0 && kotlin.math.abs(w.seconds - t.seconds) > 4) null
                                                else app.platform.localFlac(t.id)?.let { t.copy(quality = it) }
                                            }
                                            id != null -> Track(id, w.title, listOf(Ref(w.artist)), art = "https://i.ytimg.com/vi/$id/hqdefault.jpg", seconds = w.seconds)
                                            else -> YtMusic.match(w.title, w.artist, w.seconds)
                                        }
                                    } catch (e: CancellationException) { throw e }
                                    catch (_: Exception) { null }
                                } }.awaitAll()
                            }
                        }
                        block.forEachIndexed { i, w -> matches[w] = results[i] }
                        start = end
                        done = end.toFloat() / unique.size
                        note = "Checked $end of ${unique.size} distinct songs"
                    }
                    missed = wanted.filter { matches[it] == null }
                    tracks = wanted.mapNotNull { matches[it] }
                }
                note = (if (tracks.isEmpty()) "No matches. Try another link or file." else name + " · " + tracks.size + " matched") +
                    (if (missed.isEmpty()) "" else " · " + missed.size + " unmatched") + "\n" + extra
            } catch (e: CancellationException) { reset(); note = "Import cancelled"; throw e }
            catch (e: Exception) { note = plain(e) }
            finally { done = -1f; job = null }
        }
        job?.start()
    }
    LaunchedEffect(link) { if (link.isNotEmpty()) go(link) }
    Rows(contentPadding = pads()) {
        item {
            PageTop("Import playlist")
            Column(Modifier.padding(horizontal = side()).widthIn(max = 760.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                T("Import up to 10,000 songs from Spotify playlist JSON, Phazr JSON, CSV or text. Public Spotify, Apple Music, Deezer, Tidal, YouTube Music, Gaana and JioSaavn links may show only a preview.", Type.body, color = p.soft, lines = 8)
                if (job == null) {
                    if (LocalForm.current != Form.Tv) Pill("Use my Spotify or YouTube Music account", Icons.Rounded.Person) { app.nav.go(Page.Accounts) }
                    Toggle("FLAC only", "Match files on this device by title and artist. Skip songs without a FLAC header.", onlyFlac) { onlyFlac = !onlyFlac; tracks = emptyList(); missed = emptyList() }
                    Field(text, "Playlist link or song list", Modifier.fillMaxWidth(), Icons.Rounded.Link, lines = 4) { reset(); text = it }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Pill("Preview", Icons.Rounded.Link, true) { go(text) }
                        Pill("Open file", Icons.Rounded.FileOpen) { app.platform.pickText { sc.launch { text = ""; go(it) } } }
                    }
                } else {
                    if (done >= 0f) Filling(done, "Matching songs", Modifier.fillMaxWidth())
                    Pill("Cancel", Icons.Rounded.Close) { job?.cancel() }
                }
                if (note.isNotBlank()) T(note.trim(), Type.item, lines = 8)
                if (tracks.isNotEmpty()) {
                    Pill("Save playlist", Icons.Rounded.Check, true, true) {
                        val at = came; val pl = if (at == null) app.library.create(name.ifBlank { "Imported songs" }, tracks) else app.library.follow(at, name.ifBlank { "Imported songs" }, tracks).let { (p, n) -> app.say(if (p.made > System.currentTimeMillis() - 5000) "Playlist saved" else if (n == 0) "Already up to date" else if (n == 1) "1 new song added" else "$n new songs added"); p }
                        app.nav.back()
                        app.nav.go(Page.OwnList(pl.id))
                    }
                }
                if (missed.isNotEmpty()) Pill("Export unmatched", Icons.Rounded.FileDownload) {
                    val pending = missed
                    sc.launch {
                        val csv = withContext(Dispatchers.Default) { PlaylistFiles.csv(pending.map { PlaylistFiles.Item(it.title, it.artist, it.seconds, it.video) }) }
                        app.platform.saveText("unmatched.csv", csv) { if (it) app.say("Saved") }
                    }
                }
            }
        }
        items(choices.size) { i ->
            val choice = choices[i]
            Box(Modifier.padding(horizontal = side(), vertical = 4.dp)) {
                Pill(choice.name + " · " + choice.wanted.size, Icons.AutoMirrored.Rounded.QueueMusic) { go("", choice) }
            }
        }
        items(missed.size) { i -> T("Missing · " + missed[i].title + "  " + missed[i].artist, Type.small, Modifier.padding(horizontal = side(), vertical = 6.dp), color = p.soft) }
        items(tracks.size) { i -> T((i+1).toString() + "   " + tracks[i].title + " · " + tracks[i].artist, Type.body, Modifier.padding(horizontal = side(), vertical = 8.dp), lines = 2) }
    }
}

/** An import guesses by names. Where it guessed wrong, the right song is looked up here. */
@Composable private fun RematchView(list: String, wrong: Track) { val app = LocalApp.current; val p = paint; var q by rememberSaveable { mutableStateOf(wrong.title + " " + wrong.artist) }; var asked by rememberSaveable { mutableStateOf(q) }
    val found = load("rematch:$asked") { (YtMusic.search(asked, SearchKind.Songs).entries + YtMusic.search(asked, SearchKind.Videos).entries).filterIsInstance<Song>().map { it.track }.distinctBy { it.id } }
    Rows(contentPadding = pads()) { item { PageTop("Choose the right song", sub = "Instead of ${wrong.title} by ${wrong.artist}") }
        item { Column(Modifier.padding(horizontal = side(), vertical = 8.dp).widthIn(max = 760.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) { Field(q, "Song and artist", Modifier.fillMaxWidth(), onDone = { asked = q.trim() }) { q = it }; T("Touch a song to hear it. The one you choose is also used when this list is imported again.", Type.small, color = p.soft, lines = 3) } }
        when (val s = found.state.value) { Load.Busy -> item { Busy() }; is Load.Failed -> item { Sorry(s.why) { found.again() } }
            is Load.Done -> { val l = s.v.filter { it.id != wrong.id }; if (l.isEmpty()) item { Sorry("Nothing found. Try other words", Icons.Rounded.MusicOff, null) }; items(l.size) { i -> SongRow(l[i], trailing = { Pill("Use", Icons.Rounded.Check) { app.accounts.correct(list, wrong, l[i]); app.say("Changed to ${l[i].title}"); app.nav.back() } }) { app.player.play(listOf(l[i]), 0, "Preview", once = true) } } } } } }

// ---- settings
val Accents = listOf(null, 0xFFFF7A45, 0xFFFF4D6D, 0xFFE0368C, 0xFFA855F7, 0xFF5B6CFF, 0xFF1FA2FF, 0xFF14B8A6, 0xFF22B455, 0xFFE5B100)
internal val Regions = listOf("IN" to "India", "US" to "United States", "GB" to "United Kingdom", "CA" to "Canada", "AU" to "Australia", "AE" to "United Arab Emirates", "PK" to "Pakistan", "BD" to "Bangladesh", "NP" to "Nepal", "DE" to "Germany", "FR" to "France", "ES" to "Spain", "IT" to "Italy", "NL" to "Netherlands", "SE" to "Sweden", "BR" to "Brazil", "MX" to "Mexico", "JP" to "Japan", "KR" to "South Korea", "ID" to "Indonesia", "TR" to "Turkey", "ZA" to "South Africa", "NG" to "Nigeria", "EG" to "Egypt", "SA" to "Saudi Arabia", "SG" to "Singapore", "PH" to "Philippines", "PL" to "Poland", "PT" to "Portugal")
internal val Looks = listOf("System", "Dark", "Black", "Light")
internal fun round20(v: Float) = (v * 20).roundToInt() / 20f
@Composable fun LicencesView() { val app = LocalApp.current; val t = remember { app.platform.licences().split("\n\n") }; Rows(contentPadding = pads()) { item { PageTop("Open-source licences") }; items(t.size) { Box(Modifier.focusable()) { T(t[it], Type.small, Modifier.padding(horizontal = side(), vertical = 6.dp), paint.soft, 1000) } } } }

internal data class FolderContents(val children: List<Pair<String, List<Track>>>, val direct: List<Track>, val all: List<Track>)

internal fun folderContents(library: List<Track>, path: String, search: String): FolderContents {
    val prefix = if (path.isEmpty()) "" else "$path/"
    val groups = LinkedHashMap<String, MutableList<Track>>()
    val direct = ArrayList<Track>()
    for (t in library) {
        val folder = t.localFolder ?: if (t.id.startsWith("/") || t.id.getOrNull(1) == ':' || t.id.startsWith("\\\\")) {
            val parent = t.id.replace('\\', '/').substringBeforeLast('/', "").ifEmpty { "/" }
            when { parent.startsWith("//") -> "Network/" + parent.trimStart('/'); parent.startsWith("/") -> "Filesystem$parent"; else -> parent }
        } else "Other files"
        val location = folder.trimEnd('/')
        if (location != path && !location.startsWith(prefix)) continue
        if (search.isNotBlank() && !location.contains(search, true) && !t.title.contains(search, true) && !t.artist.contains(search, true)) continue
        if (location == path) direct.add(t)
        else groups.getOrPut(location.substring(prefix.length).substringBefore('/')) { ArrayList() }.add(t)
    }
    val children = groups.toList().sortedBy { it.first.lowercase() }
    val here = direct.sortedBy { it.title.lowercase() }
    return FolderContents(children, here, here + children.flatMap { it.second })
}

@Composable
private fun FolderBrowser(library: List<Track>, exit: () -> Unit) {
    val app = LocalApp.current
    val p = paint
    var path by rememberSaveable { mutableStateOf("") }
    var query by rememberSaveable { mutableStateOf("") }
    var recursive by rememberSaveable { mutableStateOf(false) }
    fun open(value: String) { path = value; recursive = false; query = "" }
    fun up() { if (path.isEmpty()) exit() else open(path.substringBeforeLast('/', "")) }
    OnBack(true) { up() }
    val contents by key(path, query, library) {
        produceState<FolderContents?>(null) {
            if (query.isNotBlank()) delay(180)
            value = withContext(Dispatchers.Default) { folderContents(library, path, query.trim()) }
        }
    }
    val state = rememberLazyListState()
    LaunchedEffect(path, query) { state.scrollToItem(0) }
    val current = contents
    val title = path.substringAfterLast('/').ifEmpty { "Folders" }
    val tracks = if (recursive) current?.all.orEmpty() else current?.direct.orEmpty()
    Rows(Modifier.fillMaxSize(), state, pads()) {
        item {
            Column(Modifier.padding(horizontal = side(), vertical = 10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    RoundB(Icons.AutoMirrored.Rounded.ArrowBack, "Back", 48.dp, 24.dp, fill = p.panel) { up() }
                    Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                        T(title, Type.title, lines = 2)
                        T(path.ifBlank { "On this device" }, Type.small, color = p.soft, lines = 3)
                    }
                    RoundB(Icons.Rounded.Refresh, "Rescan music", 48.dp, 22.dp) { app.readOwn() }
                }
                Field(query, "Find folders, songs or artists", Modifier.fillMaxWidth().padding(vertical = 12.dp)) { query = it }
                if (current != null && current.children.isNotEmpty()) {
                    Toggle("Include subfolders", "${current.direct.size} here · ${current.all.size} in total", recursive) { recursive = !recursive }
                }
                if (tracks.isNotEmpty()) Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Pill("Play · ${tracks.size}", Icons.Rounded.PlayArrow, true) { app.player.play(tracks, 0, title, once = true) }
                    Pill("Shuffle", Icons.Rounded.Shuffle) { app.player.play(tracks, 0, title, shuffle = true, once = true) }
                }
            }
        }
        if (current == null) item { Busy() }
        else if (current.all.isEmpty()) item { T("No music found here", Type.body, Modifier.padding(side()), p.soft) }
        else if (!recursive) {
            items(current.children.size) { index ->
                val (name, songs) = current.children[index]
                val shape = RoundedCornerShape(22.dp)
                Row(Modifier.padding(horizontal = side(), vertical = 6.dp).fillMaxWidth().raisedCard(shape)
                    .tap(shape, label = "Open $name") { open(if (path.isEmpty()) name else "$path/$name") }
                    .padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(78.dp, 66.dp), contentAlignment = Alignment.Center) {
                        val covers = remember(songs) { songs.asSequence().mapNotNull { it.art }.distinct().take(3).toList() }
                        if (covers.isEmpty()) Ic(Icons.Rounded.Folder, 44.dp, p.soft)
                        covers.forEachIndexed { i, cover ->
                            val offset = i - (covers.size - 1) * .5f
                            val corner = RoundedCornerShape(10.dp)
                            Art(cover, Modifier.offset(x = (offset * 11).dp).rotate(offset * 12f).size(50.dp)
                                .shadow(3.dp, corner).border(1.dp, Color.White.copy(.78f), corner), corner, 180)
                        }
                    }
                    Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                        T(name, Type.item, lines = 2)
                        T(if (songs.size == 1) "1 song" else "${songs.size} songs", Type.small, color = p.soft)
                    }
                    Ic(Icons.AutoMirrored.Rounded.KeyboardArrowRight, 22.dp, p.soft)
                }
            }
        }
        items(tracks.size) { i -> SongRow(tracks[i]) { app.player.play(tracks, i, title, once = true) } }
    }
}

/** How long an episode is, in words. */
private fun long(s: Int): String { val m = (s + 30) / 60; return if (m < 1) "$s sec" else if (m < 60) "$m min" else if (m % 60 == 0) "${m / 60} h" else "${m / 60} h ${m % 60} min" }
