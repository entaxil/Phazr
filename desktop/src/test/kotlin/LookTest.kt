package app.phazr

import androidx.compose.ui.*
import androidx.compose.ui.graphics.Color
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

/** The Material look, and the player and bar as someone set them. */
@OptIn(ExperimentalComposeUiApi::class, InternalComposeUiApi::class)
class LookTest {
    @Test fun theBarKeepsTheWayBack() { val s = Settings(); assertEquals(listOf("home", "explore", "library", "search"), NavParts.shown(s)); assertFalse(NavParts.own(s))
        val bare = s.copy(navHidden = NavParts.all.map { it.first }.toSet()); assertEquals("home and search cannot go", listOf("home", "search"), NavParts.shown(bare))
        val full = s.copy(navHidden = emptySet(), navOrder = listOf("search", "nonsense", "studio", "search", "library")); val l = NavParts.shown(full); assertEquals(NavParts.MOST, l.size); assertEquals(listOf("search", "studio", "library"), l.take(3)); assertTrue("home" in l); assertEquals(l.size, l.toSet().size) }
    @Test fun oldSettingsStayAsTheyWere() { val s = json.decodeFromString(Settings.serializer(), """{"stage":"Vinyl","theme":"phazr-arctic"}"""); assertEquals(Stage.Vinyl, s.stage); assertNull(s.seek); assertNull(s.coverShape); assertTrue(s.shows("shuffle")); assertFalse(s.shows("mini-previous")); assertTrue(s.navLabels)
        val n = s.copy(seek = Seek.Wave, coverShape = CoverShape.Cookie, theme = Themes.MATERIAL, playerHidden = setOf("repeat")); assertEquals(n, json.decodeFromString(Settings.serializer(), json.encodeToString(Settings.serializer(), n))) }
    @Test fun materialCanBeRead() { for (dark in listOf(true, false)) for (black in listOf(false, true)) { if (black && !dark) continue; val p = paintOf(goldScheme(dark), dark, black)
        for (g in listOf(p.ground, p.panel, p.high)) { assertTrue(contrast(p.text, g) >= 6.5f); assertTrue("soft", contrast(p.soft, g) >= 4.4f); assertTrue("faint", contrast(p.faint, g) >= 3f); assertTrue("accent", contrast(p.accent, g) >= 4.4f) }; assertTrue(contrast(p.onAccent, p.accent) >= 4.4f); assertTrue(contrast(p.onTonal, p.tonal) >= 4.4f) } }

    private fun cover(i: Int): String { val f = File("build/look-$i.png"); val m = BufferedImage(640, 640, 1); val g = m.createGraphics(); g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON); val h = listOf(0.45f, 0.07f, 0.60f, 0.92f, 0.33f, 0.13f, 0.78f)[i % 7]
        g.paint = GradientPaint(0f, 0f, Color2(h, 0.55f, 0.72f), 640f, 640f, Color2(h + 0.09f, 0.75f, 0.22f)); g.fillRect(0, 0, 640, 640); val r = java.util.Random(i * 31L + 5); for (k in 0..5) { g.color = Color2(h + r.nextFloat() * 0.16f, 0.45f, 0.92f, 60 + r.nextInt(80)); val z = 120 + r.nextInt(260); g.fill(if ((i + k) % 2 == 0) Ellipse2D.Float(r.nextInt(560) - 60f, r.nextInt(560) - 60f, z.toFloat(), z.toFloat()) else RoundRectangle2D.Float((r.nextInt(560) - 60f), (r.nextInt(560) - 60f), z * 1.4f, z * 0.5f, 90f, 90f)) }; g.dispose(); javax.imageio.ImageIO.write(m, "png", f); return f.absoluteFile.toURI().toString() }
    private fun Color2(h: Float, s: Float, b: Float, a: Int = 255) = java.awt.Color(java.awt.Color.HSBtoRGB(h, s, b)).let { java.awt.Color(it.red, it.green, it.blue, a) }
    private val songs by lazy { listOf("Midnight Phase", "Glass Harbour", "Paper Lanterns", "Slow Orbit", "Copper Sky", "Afterglow", "Northbound").mapIndexed { i, n -> Track("look%07d".format(i), n, listOf(Ref(listOf("Nova Demo", "Test Pattern", "The Placeholders")[i % 3])), art = cover(i), seconds = 180 + i * 7) } }
    /** What a phone with a green wallpaper would lend. */
    private fun sage(dark: Boolean) = if (dark) darkColorScheme(primary = Color(0xFF9CD49F), onPrimary = Color(0xFF003914), primaryContainer = Color(0xFF1D5128), onPrimaryContainer = Color(0xFFB8F1B9), secondary = Color(0xFFB8CCB4), onSecondary = Color(0xFF243424), secondaryContainer = Color(0xFF3A4B39), onSecondaryContainer = Color(0xFFD4E8D0), surface = Color(0xFF101510), onSurface = Color(0xFFDFE4DB), onSurfaceVariant = Color(0xFFC2C9BD), outline = Color(0xFF8C9388), outlineVariant = Color(0xFF424940), surfaceContainerLow = Color(0xFF181D18), surfaceContainer = Color(0xFF1C211C), surfaceContainerHigh = Color(0xFF272B26), surfaceContainerHighest = Color(0xFF323630))
        else lightColorScheme(primary = Color(0xFF36693E), onPrimary = Color.White, primaryContainer = Color(0xFFB8F1B9), onPrimaryContainer = Color(0xFF002109), secondary = Color(0xFF516350), secondaryContainer = Color(0xFFD4E8D0), onSecondaryContainer = Color(0xFF0F1F10), surface = Color(0xFFF7FBF2), onSurface = Color(0xFF181D18), onSurfaceVariant = Color(0xFF424940), outline = Color(0xFF727970), outlineVariant = Color(0xFFC2C9BD), surfaceContainerLow = Color(0xFFF1F5EC), surfaceContainer = Color(0xFFEBEFE6), surfaceContainerHigh = Color(0xFFE5E9E1), surfaceContainerHighest = Color(0xFFDFE4DB))

    private suspend fun shot(name: String, w: Int = 824, h: Int = 1830, lent: Boolean = true, open: Boolean = false, start: app.phazr.ui.Menu? = null, set: (Settings) -> Settings, go: (Phazr) -> Unit = {}) { val fake = Shots.Fake(Form.Phone, File("build/look-$name-${System.nanoTime()}")); val a = Phazr(object : Platform by fake { override fun wallpaper(dark: Boolean) = if (lent) sage(dark) else null; override val floats get() = true })
        a.library.settings { set(it.copy(welcomed = true, lookForUpdates = false, tuned = 1)) }; songs.take(6).forEach { a.library.like(it); a.library.played(it); repeat(3) { _ -> a.library.listened(it, 200) } }; a.library.create("Road trip", songs.take(5)); a.library.create("Late nights", songs.drop(2))
        hold("home:IN:en:null", Feed(listOf(Shelf("Quick picks", songs.map { Song(it) }), Shelf("Albums for you", songs.map { Tile(Card(Kind.Album, "a" + it.id, it.title, it.artist + " • 2026", it.art)) })), chips = listOf("Relax", "Energise", "Focus", "Workout").map { Mood(it, 0, "x", it) })); hold("charts:IN:en", Feed(emptyList()))
        val now = songs[2].copy(id = File(java.net.URI(songs[2].art!!)).path, source = Source.File); a.player.play(listOf(now) + songs, 0, "Road trip"); delay(200); fake.mute.let { it.at = 82_000; it.load(Playable(now, Stream("x", "Opus", 160)), 82_000, true) }; delay(200); go(a); if (open) { a.nav.open = true; a.nav.side = a.nav.side ?: "cover" }
        val sc = ImageComposeScene(w, h, Density(2f), coroutineContext = Dispatchers.Main) { PhazrApp(a, Form.Phone, still = true, start = start) }; for (k in 0..60) { sc.render(k * 60_000_000L).close(); delay(15) }; File(Shots.out, "own-look-$name.png").writeBytes(sc.render(3_700_000_000L).encodeToData()!!.bytes); sc.close(); a.scope.cancel() }
    private val m = { s: Settings -> s.copy(theme = Themes.MATERIAL, look = Look.Dark) }

    @Test fun pictures() = runBlocking(Dispatchers.Main) {
        shot("home", set = m); shot("home-light", set = { m(it).copy(look = Look.Light) }); shot("home-gold", lent = false, set = m); shot("library", set = m) { it.nav.go(Page.Mine) }
        shot("player", open = true, set = m); shot("player-gold", lent = false, open = true, set = { m(it).copy(look = Look.Light) }); shot("player-queue", open = true, set = m) { it.nav.side = "queue" }
        shot("player-cookie", open = true, set = { m(it).copy(coverShape = CoverShape.Cookie, coverSize = CoverSize.Medium, seek = Seek.Sound, playerHidden = setOf("shuffle", "faces", "download", "float")) })
        shot("gold-wave", open = true, set = { it.copy(seek = Seek.Wave, coverShape = CoverShape.Circle, playerHidden = setOf("repeat", "like", "volume")) }); shot("gold-player", open = true, set = { it })
        shot("bar", set = { m(it).copy(navHidden = emptySet(), navOrder = listOf("library", "home", "search")) }) { it.nav.go(Page.BarEdit) }; shot("bar-gold", set = { it.copy(navLabels = false, navHidden = setOf("explore", "studio", "settings", "radio")) }) { it.nav.go(Page.BarEdit) }
        shot("edit", h = 3300, set = m) { it.nav.go(Page.PlayerEdit) }; shot("edit-gold", h = 3300, set = { it }) { it.nav.go(Page.PlayerEdit) }
        shot("settings", set = m) { it.nav.part = "Look"; it.nav.go(Page.SettingsPage) }; shot("settings-player", set = m) { it.nav.part = "Player"; it.nav.go(Page.SettingsPage) }; shot("fold", 1500, 1600, set = m); shot("small", 640, 1136, open = true, set = m); shot("menu", open = true, set = { m(it).copy(playerHidden = setOf("shuffle", "repeat", "volume", "float")) }, start = app.phazr.ui.Menu.ForSong(songs[2], playing = true)); shot("search", set = m) { it.nav.spot = true } }
}
