package app.phazr

import androidx.compose.ui.*
import androidx.compose.ui.unit.*
import app.phazr.data.*
import app.phazr.ui.*
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test
import java.io.File

/** What the update screen tells. */
class ChangesTest {
    private val file = File("../CHANGELOG.md").readText()
    private val now = File("../gradle.properties").readLines().first { it.startsWith("app.version=") }.substringAfter('=')
    @Test fun thisVersionIsInTheChangelog() { val l = Changes.read(file); assertEquals("the newest entry is this version", now, l[0].version); assertTrue(l.all { e -> e.lines.any { it.startsWith("- ") } }); for ((a, b) in l.zipWithNext()) assertTrue("${a.version} before ${b.version}", Updates.newer(a.version, b.version)) }
    @Test fun everythingSinceTheOwnVersion() { val one = Changes.between(file, "1.6.0", "1.7.0")!!; assertTrue("### Faster" in one && "liked songs at once" in one); assertFalse("own version is not news", "Side-by-side" in one); assertFalse("nothing of what is not out yet", "every change since your version" in one)
        val two = Changes.between(file, "1.5.0", "1.7.0")!!; assertTrue("## Version 1.7.0" in two && "## Version 1.6.0" in two && "Side-by-side" in two); assertFalse("## Version 1.5.0" in two); assertTrue(two.indexOf("1.7.0") < two.indexOf("1.6.0"))
        assertNotNull("someone on a test version", Changes.between(file, "1.6.3", "1.7.0")); assertNull("an unknown version falls back to the release's words", Changes.between(file, "1.6.0", "9.9.9")); assertNull(Changes.between("404: Not Found", "1.6.0", "1.7.0")); assertEquals("- x", Changes.between("## [v2.0]\n\n- x\n", "1.0", "2.0")) }
    @Test fun picture() = runBlocking(Dispatchers.Main) { val a = Phazr(Shots.Fake(Form.Phone, File("build/ch-${System.nanoTime()}"))); a.library.settings { it.copy(welcomed = true, lookForUpdates = false) }; a.updates.found = Updates.Release("1.7.1", Changes.between(file, "1.6.0", "1.7.1")!!, "Phazr.apk", "x", 28_000_000, "x")
        val sc = ImageComposeScene(824, 1830, Density(2f), coroutineContext = Dispatchers.Main) { PhazrApp(a, Form.Phone, still = true, start = Menu.Update) }; for (k in 0..50) { sc.render(k * 60_000_000L).close(); delay(10) }; File(Shots.out, "own-changes.png").writeBytes(sc.render(3_200_000_000L).encodeToData()!!.bytes); sc.close(); a.scope.cancel() }
}
