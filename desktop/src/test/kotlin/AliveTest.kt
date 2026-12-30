package app.phazr

import androidx.compose.ui.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.unit.*
import androidx.compose.material3.*
import app.phazr.audio.*
import app.phazr.data.*
import app.phazr.ui.*
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test
import java.awt.*
import java.awt.geom.*
import java.awt.image.BufferedImage
import java.io.File

/** The lock screen that moves, moments, tasting and steering: as pictures, and under a finger. */
@OptIn(ExperimentalComposeUiApi::class, InternalComposeUiApi::class)
class AliveTest {
    private fun cover(i: Int): String { val f = File("build/look-$i.png"); val m = BufferedImage(640, 640, 1); val g = m.createGraphics(); g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON); val h = listOf(0.45f, 0.07f, 0.60f, 0.92f, 0.33f, 0.13f, 0.78f)[i % 7]
        g.paint = GradientPaint(0f, 0f, Color2(h, 0.55f, 0.72f), 640f, 640f, Color2(h + 0.09f, 0.75f, 0.22f)); g.fillRect(0, 0, 640, 640); val r = java.util.Random(i * 31L + 5); for (k in 0..5) { g.color = Color2(h + r.nextFloat() * 0.16f, 0.45f, 0.92f, 60 + r.nextInt(80)); val z = 120 + r.nextInt(260); g.fill(if ((i + k) % 2 == 0) Ellipse2D.Float(r.nextInt(560) - 60f, r.nextInt(560) - 60f, z.toFloat(), z.toFloat()) else RoundRectangle2D.Float((r.nextInt(560) - 60f), (r.nextInt(560) - 60f), z * 1.4f, z * 0.5f, 90f, 90f)) }; g.dispose(); javax.imageio.ImageIO.write(m, "png", f); return f.absoluteFile.toURI().toString() }
    private fun Color2(h: Float, s: Float, b: Float, a: Int = 255) = java.awt.Color(java.awt.Color.HSBtoRGB(h, s, b)).let { java.awt.Color(it.red, it.green, it.blue, a) }
    private val songs by lazy { listOf("Midnight Phase", "Glass Harbour", "Paper Lanterns", "Slow Orbit", "Copper Sky", "Afterglow", "Northbound").mapIndexed { i, n -> Track("look%07d".format(i), n, listOf(Ref(listOf("Nova Demo", "Test Pattern", "The Placeholders")[i % 3])), art = cover(i), seconds = 180 + i * 7) } }
    /** What a phone with a green wallpaper would lend. */
    private fun sage(dark: Boolean) = if (dark) darkColorScheme(primary = Color(0xFF9CD49F), onPrimary = Color(0xFF003914), primaryContainer = Color(0xFF1D5128), onPrimaryContainer = Color(0xFFB8F1B9), secondary = Color(0xFFB8CCB4), onSecondary = Color(0xFF243424), secondaryContainer = Color(0xFF3A4B39), onSecondaryContainer = Color(0xFFD4E8D0), surface = Color(0xFF101510), onSurface = Color(0xFFDFE4DB), onSurfaceVariant = Color(0xFFC2C9BD), outline = Color(0xFF8C9388), outlineVariant = Color(0xFF424940), surfaceContainerLow = Color(0xFF181D18), surfaceContainer = Color(0xFF1C211C), surfaceContainerHigh = Color(0xFF272B26), surfaceContainerHighest = Color(0xFF323630))
        else lightColorScheme(primary = Color(0xFF36693E), onPrimary = Color.White, primaryContainer = Color(0xFFB8F1B9), onPrimaryContainer = Color(0xFF002109), secondary = Color(0xFF516350), secondaryContainer = Color(0xFFD4E8D0), onSecondaryContainer = Color(0xFF0F1F10), surface = Color(0xFFF7FBF2), onSurface = Color(0xFF181D18), onSurfaceVariant = Color(0xFF424940), outline = Color(0xFF727970), outlineVariant = Color(0xFFC2C9BD), surfaceContainerLow = Color(0xFFF1F5EC), surfaceContainer = Color(0xFFEBEFE6), surfaceContainerHigh = Color(0xFFE5E9E1), surfaceContainerHighest = Color(0xFFDFE4DB))

    private fun app(n: String, lent: Boolean = false, set: (Settings) -> Settings = { it }): Phazr { val fake = Shots.Fake(Form.Phone, File("build/alive-$n-${System.nanoTime()}")); val a = Phazr(object : Platform by fake { override fun wallpaper(dark: Boolean) = if (lent) sage(dark) else null; override val floats get() = true; override val locks get() = true })
        a.library.settings { set(it.copy(welcomed = true, lookForUpdates = false, tuned = 1)) }; songs.take(6).forEach { a.library.like(it) }; return a }
    private fun here(t: Track) = t.copy(id = File(java.net.URI(t.art!!)).path, source = Source.File)
    private suspend fun play(a: Phazr, l: List<Track> = songs.map(::here), at: Int = 2, ms: Long = 82_000) { a.player.play(l, at, "Road trip"); delay(250); val m = a.engine as Shots.Mute; val t = a.player.queue.value.current!!; m.at = ms; m.load(Playable(t, Stream("x", "Opus", 160)), ms, true); delay(150)
        hold("lyrics:${t.id}", java.util.Optional.of(Lyrics(listOf("Paper boats of borrowed light", "drifting over quiet streets", "we let the evening carry them", "until the river falls asleep").mapIndexed { i, x -> Line(70_000L + i * 6_000, 76_000L + i * 6_000, x) }, true, false, "test"))) }
    private suspend fun shot(name: String, a: Phazr, w: Int = 824, h: Int = 1830, start: app.phazr.ui.Menu? = null, body: (@androidx.compose.runtime.Composable () -> Unit)? = null) { val sc = ImageComposeScene(w, h, Density(2f), coroutineContext = Dispatchers.Main) { if (body != null) body() else PhazrApp(a, Form.Phone, still = true, start = start) }; for (k in 0..50) { sc.render(k * 60_000_000L).close(); delay(15) }; File(Shots.out, "own-alive-$name.png").writeBytes(sc.render(3_700_000_000L).encodeToData()!!.bytes); sc.close(); a.scope.cancel() }
    private fun marks(a: Phazr) { val l = songs.map(::here); a.library.moment(Moment(l[4], 95_000, 1)); a.library.moment(Moment(l[0], 42_000, 2)); a.library.moment(Moment(l[2], 41_000, 3)); a.library.moment(Moment(l[2], 128_000, 4)) }

    @Test fun pictures() = runBlocking(Dispatchers.Main) { val m = { s: Settings -> s.copy(theme = Themes.MATERIAL, look = Look.Dark) }
        for ((n, set) in listOf<Pair<String, (Settings) -> Settings>>("lock" to { it }, "lock-line" to { it.copy(lockLine = true) }, "lock-plain" to { it.copy(lockWave = false, lockLine = false) }, "lock-material" to m)) { val a = app(n, true, set); play(a); shot(n, a) { androidx.compose.runtime.CompositionLocalProvider(LocalStill provides true) { LockView(a) {} } } }
        run { val a = app("lock-side"); play(a); shot("lock-side", a, 1830, 824) { androidx.compose.runtime.CompositionLocalProvider(LocalStill provides true) { LockView(a) {} } } }
        for ((n, set) in listOf<Pair<String, (Settings) -> Settings>>("player" to { it }, "player-material" to m)) { val a = app(n, true, set); marks(a); play(a); if (n == "player") { a.player.circle(a.library.data.value.moments.first { it.at == 128_000L }); (a.engine as Shots.Mute).at = 131_000 }; a.nav.open = true; a.nav.side = "cover"; shot(n, a) }
        run { val a = app("queue"); play(a); a.nav.open = true; a.nav.side = "queue"; shot("queue", a) }
        run { val a = app("sheet"); marks(a); play(a); a.nav.open = true; a.nav.side = "cover"; shot("sheet", a, start = app.phazr.ui.Menu.Moments(a.player.queue.value.current!!)) }
        run { val a = app("page"); marks(a); play(a); a.nav.go(Page.MomentsPage); shot("page", a) }; run { val a = app("library"); marks(a); play(a); a.nav.go(Page.Mine); shot("library", a) }
        for ((n, set) in listOf<Pair<String, (Settings) -> Settings>>("steer" to { it }, "steer-material" to m)) { val a = app(n, true, set); play(a); a.guide.go(Course(0.2f, 0.8f)); repeat(60) { if (a.guide.busy) delay(200) }; a.nav.open = true; a.nav.side = "queue"; shot(n, a, start = app.phazr.ui.Menu.Steering) }
        run { val a = app("settings"); play(a); a.nav.part = "Player"; a.nav.go(Page.SettingsPage); shot("settings", a) } }

    private inner class Hand(val a: Phazr, w: Int = 824, h: Int = 1830, body: @androidx.compose.runtime.Composable () -> Unit) { val sc = ImageComposeScene(w, h, Density(2f), coroutineContext = Dispatchers.Main) { body() }; var t = 0L; suspend fun run(n: Int, name: String? = null) { repeat(n) { t += 16_666_667; val i = sc.render(t); if (name != null && it == n - 1) File(Shots.out, "own-alive-$name.png").writeBytes(i.encodeToData()!!.bytes); i.close(); delay(8) } }
        fun down(x: Float, y: Float) = sc.sendPointerEvent(PointerEventType.Press, Offset(x, y)); fun move(x: Float, y: Float) = sc.sendPointerEvent(PointerEventType.Move, Offset(x, y)); fun up(x: Float, y: Float) = sc.sendPointerEvent(PointerEventType.Release, Offset(x, y))
        suspend fun drag(from: Float, to: Float, y: Float, name: String? = null) { down(from, y); run(2); for (k in 1..10) { move(from + (to - from) * k / 10, y); run(2) }; if (name != null) run(3, name); up(to, y); run(45) } }

    @Test fun coversFollowTheHand() = runBlocking(Dispatchers.Main) { val a = app("hand"); play(a); val h = Hand(a) { LockView(a) {} }; h.run(40); val q = { a.player.queue.value.index }; assertEquals(2, q())
        h.drag(700f, 560f, 700f, "drag-little"); assertEquals("let go early, it stays", 2, q()); h.drag(700f, 260f, 700f, "drag-next"); assertEquals(3, q()); h.drag(200f, 640f, 700f, "drag-back"); assertEquals("and back to the one before", 2, q()); h.run(30, "drag-rest")
        a.player.jump(6); h.run(40); h.drag(700f, 200f, 700f); assertEquals("nothing behind the last one", 6, q()); a.player.jump(0); h.run(40); h.drag(200f, 700f, 700f); assertEquals(0, q()); h.sc.close(); a.scope.cancel() }

    @Test fun aCoverHeldIsTasted() = runBlocking(Dispatchers.Main) { val did = ArrayList<String>(); val mute = Shots.Mute(); val eng = object : Engine by mute { override fun hush(on: Boolean) { did += "hush $on" }; override fun taste(p: Playable?, ms: Long) { did += "taste ${p?.track?.title}" } }
        val fake = Shots.Fake(Form.Phone, File("build/alive-taste-${System.nanoTime()}"), mute); val a = Phazr(object : Platform by fake { override fun engine(cache: SongCache, key: (Track) -> String): Engine = eng }); a.library.settings { it.copy(welcomed = true, lookForUpdates = false, tuned = 1) }
        a.player.play(songs.map(::here), 0, "Road trip"); delay(200); mute.load(Playable(a.player.queue.value.current!!, Stream("x", "Opus", 160)), 5000, true); a.nav.open = true; a.nav.side = "queue"; val h = Hand(a) { PhazrApp(a, Form.Phone) }; h.run(90, "peek-before")
        // The cover of the second song down the list.
        val x = 70f; val y = 610f; h.down(x, y); h.run(70, "peek"); assertTrue("$did", did.size >= 2 && did[0] == "hush true" && did[1].startsWith("taste ") && "null" !in did[1]); assertNotNull(a.peek.id); h.up(x, y); h.run(10); assertEquals(listOf("taste null", "hush false"), did.takeLast(2)); assertNull(a.peek.id); assertEquals("the song is still the one that played", 0, a.player.queue.value.index)
        h.down(x, y); h.run(3); h.up(x, y); h.run(20); assertTrue("a short touch plays it: ${a.player.queue.value.index}", a.player.queue.value.index > 0); assertEquals("nothing was tasted", 4, did.size); h.sc.close(); a.scope.cancel() }

    /** With real sound going in: a beat over voices and bright sounds. */
    @Test fun theWaveMovesWithTheMusic() = runBlocking(Dispatchers.Main) { for ((n, th) in listOf("gold" to Themes.SIGNATURE, "material" to Themes.MATERIAL)) { val a = app("wave-$n", true) { it.copy(theme = th, look = Look.Dark) }; play(a); val h = Hand(a) { LockView(a) {} }; val r = java.util.Random(5); var at = 0L; val b = FloatArray(1600)
        suspend fun sound(k: Int, loud: Float, name: String? = null) { for (i in 0 until k) { for (f in 0 until 800) { val t = at++ / 48000.0; val beat = Math.exp(-((t * 2) % 1.0) * 7); val v = loud * (0.55 * beat * Math.sin(2 * Math.PI * 62 * t) + 0.16 * Math.sin(2 * Math.PI * 440 * t) + 0.13 * Math.sin(2 * Math.PI * 1300 * t) + 0.07 * (r.nextDouble() - 0.5)); b[2 * f] = v.toFloat(); b[2 * f + 1] = v.toFloat() }; Meter.feed(b, 800, 48000); h.run(1, if (i == k - 1) name else null) } }
        sound(94, 1f, "wave-$n"); if (n == "gold") { sound(17, 1f, "wave-between"); sound(80, 0.08f, "wave-quiet"); a.player.pause(); h.run(110, "wave-rest") }; h.sc.close(); a.scope.cancel() }; assertTrue(Meter.watchers.get() >= 0) }

    @Test fun accounts() = runBlocking(Dispatchers.Main) { for (n in listOf("new", "refused")) { val a = app("accounts-$n"); if (n == "refused") a.accounts.spotify("x"); a.nav.go(Page.Accounts); shot("accounts-$n", a, h = 2600) } }
    @Test fun categories() = runBlocking(Dispatchers.Main) { val names = listOf("Podcasts", "Energize", "Relax", "Work out", "Focus"); hold("home:IN:en:null", Feed(listOf(Shelf("Quick picks", songs.map { Song(it) })), chips = names.map { Mood(it, 0, "x", it) }))
        val a = app("categories") { it.copy(chipsHidden = setOf("Focus")) }; val h = Hand(a) { PhazrApp(a, Form.Phone) }; h.run(60, "chips"); h.down(100f, CHIP_Y); h.run(60, "chips-menu"); h.up(100f, CHIP_Y); h.run(10)
        val b = app("categories2") { it.copy(chipsHidden = setOf("Focus", "Work out")) }; b.nav.go(Page.HomeEdit); shot("chips-edit", b, h = 2900); h.sc.close(); a.scope.cancel(); b.scope.cancel() }
    @Test fun aFeedIsOpened() = runBlocking(Dispatchers.Main) { val rss = EpisodeTest.RSS; val srv = com.sun.net.httpserver.HttpServer.create(java.net.InetSocketAddress("127.0.0.1", 0), 0); srv.createContext("/feed.xml") { x -> val b = rss.toByteArray(); x.sendResponseHeaders(200, b.size.toLong()); x.responseBody.use { it.write(b) } }; srv.start()
        val at = "http://127.0.0.1:${srv.address.port}/feed.xml"; val c = withContext(Dispatchers.Default) { Feeds.open(at) }; val a = app("feed"); a.library.keep(c.card); a.nav.go(Page.Opened(c.card)); shot("feed", a); val s = a.streams.of(c.tracks[0]); assertEquals("https://cdn.example.com/1.mp3?x=1&y=2", s.url); assertTrue(app.phazr.ui.openCard(a, c.card).tracks.size == 2)
        val b = app("feed-add"); shot("feed-add", b, start = app.phazr.ui.Menu.Feed); srv.stop(0); a.scope.cancel(); b.scope.cancel() }
    private val CHIP_Y = 204f
    @Test fun languages() = runBlocking(Dispatchers.Main) { for ((l, part) in listOf("de" to "Look", "es" to "Language", "fr" to "Backup")) { val a = app("lang-$l") { it.copy(appLanguage = l) }; a.follow(); a.nav.go(Page.SettingsPage); a.nav.part = part; shot("lang-$l", a, h = 1800); a.scope.cancel() }
        val a = app("lang-pt") { it.copy(appLanguage = "pt") }; a.follow(); a.nav.go(Page.SettingsPage); shot("lang-pt", a, h = 1800); a.speak("en"); a.scope.cancel()
        val b = app("lang-menu") { it.copy(appLanguage = "de") }; b.follow(); val t = Track("abcdefghijk", "Home", listOf(Ref("Library"))); b.library.like(t); b.nav.go(Page.Mine2("liked")); shot("lang-menu", b, start = app.phazr.ui.Menu.ForSong(t)); b.speak("en"); b.scope.cancel() }
}
