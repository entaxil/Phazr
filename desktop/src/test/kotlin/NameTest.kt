import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.unit.Density
import app.phazr.*
import app.phazr.data.*
import app.phazr.ui.*
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test
import java.io.File

/** The app's name: a wave runs through its letters, and then it rests. */
class NameTest {
    @Test fun theWaveRunsAndRests() = runBlocking(Dispatchers.Main) { val a = Phazr(Shots.Fake(Form.Phone, File("build/name-${System.nanoTime()}"))); a.library.settings { it.copy(welcomed = true, lookForUpdates = false, tuned = 1, theme = Themes.SIGNATURE) }
        val sc = ImageComposeScene(500, 200, Density(2f), coroutineContext = Dispatchers.Main) { PhazrApp(a, Form.Phone) }; sc.close()
        val s2 = ImageComposeScene(824, 1830, Density(2f), coroutineContext = Dispatchers.Main) { PhazrApp(a, Form.Phone) }; var t = 0L; val seen = HashSet<Int>(); val start = System.nanoTime(); var k = 0
        fun word(b: ByteArray): IntArray { val m = javax.imageio.ImageIO.read(b.inputStream()); return m.getRGB(120, 40, 170, 90, null, 0, 170) }
        val rest = ArrayList<Int>()
        while (System.nanoTime() - start < 6_500_000_000L) { t = System.nanoTime() - start; val im = sc2(s2, t); val h = word(im).contentHashCode(); val ms = t / 1_000_000; if (ms in 400..3000) seen += h; if (ms in 4200..5200) rest += h; if (ms in 500..2900 && k++ % 4 == 0) File(Shots.out, "own-name-%04d.png".format(ms)).writeBytes(im); delay(25) }
        s2.close(); a.scope.cancel(); assertTrue("it moves: ${seen.size}", seen.size > 8); assertEquals("it rests", 1, rest.toSet().size) }
    private fun sc2(s: ImageComposeScene, t: Long) = s.render(t).let { val b = it.encodeToData()!!.bytes; it.close(); b }
}
