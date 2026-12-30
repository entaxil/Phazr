package app.phazr

import android.app.PendingIntent
import android.content.Intent
import android.graphics.drawable.Icon
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import app.phazr.data.tr
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

/** The tile in the notification shade: one touch plays or pauses. Held, it opens the app. */
class PlayTile : TileService() {
    private val app get() = (application as PhazrApplication).phazr; private var looks: Job? = null
    override fun onStartListening() { looks?.cancel(); looks = app.scope.launch { combine(app.player.queue.map { it.current }, app.player.state.map { it.playing }) { t, on -> t to on }.distinctUntilChanged().collect { (t, on) -> show(t?.title, on) } } }
    override fun onStopListening() { looks?.cancel(); looks = null }
    override fun onDestroy() { looks?.cancel(); super.onDestroy() }
    private fun show(title: String?, on: Boolean) { val q = qsTile ?: return; q.state = if (on) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE; q.label = title ?: "Phazr"; q.icon = Icon.createWithResource(this, if (title == null) R.drawable.ic_mono else if (on) R.drawable.ic_pause else R.drawable.ic_play)
        val now = tr(if (on) "Now playing" else if (title != null) "Paused" else "Play"); if (Build.VERSION.SDK_INT >= 29) q.subtitle = if (title == null) null else now; q.contentDescription = "Phazr, $now"; q.updateTile() }
    override fun onClick() { val p = app.player; if (p.queue.value.current == null) return open(); if (p.state.value.playing) p.pause() else { (application as PhazrApplication).attend(); p.resume() } }
    /** Nothing to go on with: the app opens instead. */
    @Suppress("DEPRECATION", "StartActivityAndCollapseDeprecated") private fun open() { val i = Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        unlockAndRun { runCatching { if (Build.VERSION.SDK_INT >= 34) startActivityAndCollapse(PendingIntent.getActivity(this, 7, i, PendingIntent.FLAG_IMMUTABLE)) else startActivityAndCollapse(i) } } }
}
