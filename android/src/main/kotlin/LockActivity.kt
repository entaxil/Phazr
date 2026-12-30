package app.phazr

import android.app.*
import android.content.*
import android.os.*
import android.provider.Settings
import android.view.WindowManager
import androidx.activity.*
import androidx.activity.compose.setContent
import androidx.core.view.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import app.phazr.ui.LockView

/** The full-screen player over the locked screen. It shows the song and its keys, and nothing else of the app; Back leads to the phone's own lock screen. */
class LockActivity : ComponentActivity() {
    private val app get() = (application as PhazrApplication).phazr
    private val woken = object : BroadcastReceiver() { override fun onReceive(c: Context, i: Intent) { if (i.action == Intent.ACTION_USER_PRESENT || getSystemService(KeyguardManager::class.java)?.isKeyguardLocked == false) leave() } }
    override fun onCreate(b: Bundle?) { enableEdgeToEdge(SystemBarStyle.dark(0), SystemBarStyle.dark(0)); super.onCreate(b); if (Build.VERSION.SDK_INT >= 27) setShowWhenLocked(true) else @Suppress("DEPRECATION") window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED)
        if (app.player.queue.value.current == null) return leave(); top = this; here = true; blocked = false; getSystemService(NotificationManager::class.java)?.cancel(NOTE); WindowCompat.getInsetsController(window, window.decorView).hide(WindowInsetsCompat.Type.navigationBars())
        val f = IntentFilter(Intent.ACTION_USER_PRESENT).apply { addAction(Intent.ACTION_SCREEN_ON) }; if (Build.VERSION.SDK_INT >= 33) registerReceiver(woken, f, RECEIVER_NOT_EXPORTED) else registerReceiver(woken, f); listening = true
        setContent { LockView(app, android.text.format.DateFormat.is24HourFormat(this), ::unlock) }
        observe = app.scope.launch { app.player.queue.takeWhile { !isDestroyed }.collect { if (it.current == null) leave() } } }
    private var observe: Job? = null
    private var listening = false
    /** Whether it is really in sight; a player that was left, or is slow to go, must not keep the next one away. */
    override fun onStart() { super.onStart(); if (!isFinishing) { here = true; blocked = false } }
    override fun onStop() { here = false; super.onStop() }
    private fun leave() { here = false; if (top === this) top = null; finish(); @Suppress("DEPRECATION") overridePendingTransition(0, android.R.anim.fade_out) }
    /** The phone asks for its own code or finger; only when that was right does this picture go. */
    private fun unlock() { val k = getSystemService(KeyguardManager::class.java); if (k == null || !k.isKeyguardLocked) leave() else k.requestDismissKeyguard(this, object : KeyguardManager.KeyguardDismissCallback() { override fun onDismissSucceeded() = leave(); override fun onDismissError() = leave() }) }
    override fun onDestroy() { if (top === this) top = null; observe?.cancel(); if (listening) runCatching { unregisterReceiver(woken) }; super.onDestroy() }
    companion object { @Volatile var here = false; private set
        private const val WAY = "lockscreen"; private const val NOTE = 64
        private fun wanted(app: Phazr) = !here && app.library.data.value.settings.lockPlayer && !app.car && app.player.state.value.playing && app.player.queue.value.current != null
        private fun way(a: Context) = Intent(a, LockActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION or Intent.FLAG_ACTIVITY_NO_USER_ACTION)
        private fun locked(a: Context) = a.getSystemService(KeyguardManager::class.java)?.isKeyguardLocked == true
        fun full(a: Context) = a.getSystemService(NotificationManager::class.java)?.let { n -> n.areNotificationsEnabled() && (Build.VERSION.SDK_INT < 34 || n.canUseFullScreenIntent()) } == true
        /** What keeps the player away right now, as far as an app can see it. */
        fun trouble(a: PhazrApplication): String? { val app = a.phazr; return when {
            app.car -> "Off while Phazr thinks you are in a car (${a.car.status}). See In the car."
            !Settings.canDrawOverlays(a) && !full(a) -> "Android is blocking this. Allow display over other apps below."
            !full(a) -> "It may only open right after you used Phazr. Allow notifications and full-screen notifications below, so that it opens every time."
            blocked -> "Your phone blocked the last try. In Android's settings, open Apps, Phazr, Permissions, and allow showing on the lock screen and opening from the background."
            else -> null } }
        /** The last time it should have opened, it did not. */ private var blocked = false
        /** The second way in: a notification that carries the whole screen, as a call does. */
        private fun knock(a: PhazrApplication) { val n = a.getSystemService(NotificationManager::class.java) ?: return; if (!full(a)) return
            n.createNotificationChannel(NotificationChannel(WAY, "Lock screen player", NotificationManager.IMPORTANCE_HIGH).apply { setSound(null, null); enableVibration(false); setShowBadge(false) })
            val open = PendingIntent.getActivity(a, NOTE, way(a), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT); val t = a.phazr.player.queue.value.current ?: return
            runCatching { n.notify(NOTE, Notification.Builder(a, WAY).setSmallIcon(R.drawable.ic_note).setContentTitle(t.title).setContentText("Open the full-screen player").setCategory(Notification.CATEGORY_TRANSPORT).setContentIntent(open).setFullScreenIntent(open, true).setAutoCancel(true).setTimeoutAfter(8000).build()) } }
        private fun awake(a: Context) = a.getSystemService(PowerManager::class.java)?.isInteractive == true
        /** Opens in the dark when the phone was in use and is put away with music playing, so that it stands ready; else when the screen wakes, for some phones allow only one of the two.
         *  Dark stays dark: nothing is opened, tried again or announced once the screen was switched off on the lock screen. A player that is open there simply waits. */
        fun watch(a: PhazrApplication) { val f = IntentFilter(Intent.ACTION_SCREEN_OFF).apply { addAction(Intent.ACTION_SCREEN_ON); addAction(Intent.ACTION_USER_PRESENT) }; var tries: Job? = null; var used = awake(a) && !locked(a)
            val r = object : BroadcastReceiver() { override fun onReceive(c: Context, i: Intent) { val app = a.phazr; tries?.cancel(); tries = null
                fun open() { runCatching { a.startActivity(way(a)) } }; fun still() = awake(a) && locked(a) && wanted(app)
                when (i.action) {
                    Intent.ACTION_USER_PRESENT -> { used = true; quiet(a) }
                    Intent.ACTION_SCREEN_OFF -> { quiet(a); val from = used; used = false; if (from && top == null) tries = app.scope.launch { delay(900); if (!awake(a) && top == null && wanted(app)) open() } }
                    Intent.ACTION_SCREEN_ON -> if (!locked(a)) used = true else tries = app.scope.launch { if (top != null) delay(300); if (still()) open(); delay(700); if (still()) knock(a); delay(1500)
                        if (still()) { blocked = true; if (!app.library.data.value.settings.lockAsked && !Settings.canDrawOverlays(a)) app.askLock = true } } } } }
            if (Build.VERSION.SDK_INT >= 33) a.registerReceiver(r, f, Context.RECEIVER_NOT_EXPORTED) else a.registerReceiver(r, f) }
        private fun quiet(a: Context) { a.getSystemService(NotificationManager::class.java)?.cancel(NOTE) }
        /** The player that is open, in sight or waiting in the dark. */ private var top: LockActivity? = null
    }
}
