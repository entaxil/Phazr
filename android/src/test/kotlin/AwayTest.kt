package app.phazr

import android.app.KeyguardManager
import android.app.NotificationManager
import android.content.*
import android.os.Looper
import android.os.PowerManager
import android.view.KeyEvent
import androidx.media3.session.*
import androidx.test.core.app.ApplicationProvider
import app.phazr.audio.QueueState
import app.phazr.data.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.*
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File
import java.nio.*

/** The phone lies away: a car takes up a paused song, and a dark screen stays dark. */
@RunWith(RobolectricTestRunner::class) @Config(sdk = [36])
class AwayTest {
    init { android.graphics.Bitmap.createBitmap(2, 2, android.graphics.Bitmap.Config.ARGB_8888).copyPixelsToBuffer(ByteBuffer.allocateDirect(16)) }
    private val a get() = ApplicationProvider.getApplicationContext<PhazrApplication>(); private val app get() = a.phazr
    private fun pass(ms: Long) { var n = ms; while (n > 0) { shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(minOf(n, 20))); n -= 20; Thread.sleep(1) } }
    private fun until(what: String, f: () -> Boolean) { val t = System.nanoTime(); while (!f()) { if (System.nanoTime() - t > 15_000_000_000L) fail(what); pass(20) } }
    private fun still(name: String): Track { val n = 60 * 16000; val b = ByteBuffer.allocate(44 + n).order(ByteOrder.LITTLE_ENDIAN); b.put("RIFF".toByteArray()).putInt(36 + n).put("WAVEfmt ".toByteArray()).putInt(16).putShort(1).putShort(1).putInt(8000).putInt(16000).putShort(2).putShort(16).put("data".toByteArray()).putInt(n); val f = File(a.cacheDir, name).apply { writeBytes(b.array()) }; return Track(f.path, name, listOf(Ref("Nobody")), seconds = 60, source = Source.File) }
    /** As after a fresh start: three songs, the first one paused, and nothing played yet. */
    private fun paused() { shadowOf(a).declareComponentUnbindable(ComponentName(a, PlayService::class.java)); app.library.settings { it.copy(welcomed = true, findCovers = false, lookForUpdates = false) }; app.library.keepQueue(songs(), 5_000); app.player.restored(true); pass(50); assertNotNull(app.player.queue.value.current); assertFalse(app.player.state.value.playing) }
    private fun songs() = QueueState((0..2).map { still("still$it.wav") }, 0, "Trip")
    private fun key(code: Int, up: Boolean = false) = Intent(Intent.ACTION_MEDIA_BUTTON).putExtra(Intent.EXTRA_KEY_EVENT, KeyEvent(if (up) KeyEvent.ACTION_UP else KeyEvent.ACTION_DOWN, code))

    @Test fun openedAndPausedItIsAnnounced() { while (shadowOf(a).nextStartedService != null) {}; a.attend(); assertNull("nothing to announce", shadowOf(a).nextStartedService); paused(); assertNull(shadowOf(a).nextStartedService); a.attend(); assertEquals(PlayService::class.java.name, shadowOf(a).nextStartedService.component!!.className); assertFalse("and stays paused", app.player.state.value.playing); a.hush() }

    @Test fun aCarResumesAndSkips() { paused(); val s = Robolectric.buildService(PlayService::class.java).create().get(); val session = PlayService::class.java.getDeclaredField("session").apply { isAccessible = true }.get(s) as MediaLibraryService.MediaLibrarySession
        val f = MediaController.Builder(s, session.token).buildAsync(); until("connects") { f.isDone }; val c = f.get(); assertEquals("still0.wav", c.mediaMetadata.title.toString()); assertFalse(c.playWhenReady); assertEquals(androidx.media3.common.Player.STATE_READY, c.playbackState)
        c.play(); until("resumes") { app.player.state.value.playing }; assertEquals(0, app.player.queue.value.index); c.pause(); until("pauses") { !app.player.state.value.playing }
        c.seekToNext(); until("skips") { app.player.queue.value.index == 1 && app.player.state.value.playing }; c.pause(); until("pauses") { !app.player.state.value.playing }
        // The way of Bluetooth: keys, not commands.
        for (x in listOf(androidx.media3.common.Player.COMMAND_PLAY_PAUSE, androidx.media3.common.Player.COMMAND_SEEK_TO_NEXT, androidx.media3.common.Player.COMMAND_SEEK_TO_PREVIOUS)) assertTrue("offers $x", c.isCommandAvailable(x))
        s.onStartCommand(key(KeyEvent.KEYCODE_MEDIA_PLAY), 0, 1); until("resumes by key") { app.player.state.value.playing }; app.player.pause(); pass(50)
        s.onStartCommand(key(KeyEvent.KEYCODE_MEDIA_NEXT), 0, 2); until("skips by key") { app.player.queue.value.index == 2 && app.player.state.value.playing }; c.release(); s.end() }

    @Test fun aClosedAppIsSkippedToo() { paused(); while (shadowOf(a).nextStartedService != null) {}; HeadsetKey().onReceive(a, key(KeyEvent.KEYCODE_MEDIA_NEXT)); assertEquals(1, app.player.queue.value.index); assertTrue(app.player.state.value.playing)
        val i = generateSequence { shadowOf(a).nextStartedService }.first { it.hasExtra(Intent.EXTRA_KEY_EVENT) }; assertEquals(PlayService::class.java.name, i.component!!.className); @Suppress("DEPRECATION") assertEquals(KeyEvent.KEYCODE_MEDIA_PLAY, i.getParcelableExtra<KeyEvent>(Intent.EXTRA_KEY_EVENT)!!.keyCode)
        HeadsetKey().onReceive(a, key(KeyEvent.KEYCODE_MEDIA_NEXT, up = true)); assertEquals("once for one press", 1, app.player.queue.value.index); a.hush() }

    @Test fun darkStaysDark() { paused(); app.player.resume(); until("plays") { app.player.state.value.playing }; val power = shadowOf(a.getSystemService(PowerManager::class.java)); val guard = shadowOf(a.getSystemService(KeyguardManager::class.java)); val notes = shadowOf(a.getSystemService(NotificationManager::class.java)); shadowOf(a.getSystemService(NotificationManager::class.java)).setNotificationsEnabled(true)
        fun opened(): Boolean { var n = false; while (true) { val i = shadowOf(a).nextStartedActivity ?: break; if (i.component?.className == LockActivity::class.java.name) n = true }; return n }
        fun screen(on: Boolean) { power.turnScreenOn(on); pass(20) }
        guard.setKeyguardLocked(false); power.turnScreenOn(true); a.sendBroadcast(Intent(Intent.ACTION_USER_PRESENT)); pass(20); opened()
        // Put away with music playing: the player gets ready in the dark.
        screen(false); guard.setKeyguardLocked(true); pass(1500); assertTrue("ready", opened())
        // It did not come up. Woken for a moment and switched off again: nothing follows into the dark.
        screen(true); pass(100); assertTrue("asked for on waking", opened()); screen(false); pass(4000); assertFalse("nothing opens in the dark", opened()); assertEquals("nothing lights the screen", 0, notes.size())
        // Open, it waits in the dark, and power brings it back without another start.
        screen(true); pass(20); opened(); val act = Robolectric.buildActivity(LockActivity::class.java).create().start().resume(); pass(3000); assertEquals(0, notes.size()); opened()
        act.pause().stop(); screen(false); pass(4000); assertFalse("waits", opened()); assertEquals(0, notes.size()); assertFalse(act.get().isFinishing); app.player.pause(); power.turnScreenOn(true); act.restart().start().resume(); pass(3000); assertFalse("still there, paused as well", act.get().isFinishing); assertFalse(opened())
        act.get().finish(); act.pause().stop().destroy(); a.hush() }

    @Test fun theTilePlaysAndPauses() { paused(); val t = Robolectric.buildService(PlayTile::class.java).create().get(); t.onStartListening(); pass(50); t.onClick(); until("plays") { app.player.state.value.playing }; t.onClick(); until("pauses") { !app.player.state.value.playing }; t.onStopListening(); a.hush() }
}
