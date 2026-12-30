package app.phazr.data

import java.time.Instant
import java.time.ZoneId

/** Lists that make themselves out of what was heard on this device. They are counted anew whenever they are opened. */
object Smart {
    val all = listOf("most" to "Most played", "fresh" to "Recently liked", "forgotten" to "Forgotten favourites", "morning" to "Morning mix", "night" to "Late-night mix")
    fun name(id: String) = all.firstOrNull { it.first == id }?.second ?: "Mix"
    private const val DAY = 86_400_000L
    /** Songs as the library knows them best; what is only in the history is put together from there. */
    private fun known(d: LibraryData): Map<String, Track> = HashMap<String, Track>().apply { d.playlists.forEach { p -> p.tracks.forEach { put(it.id, it) } }; d.recent.forEach { put(it.id, it) }; d.downloads.values.forEach { put(it.track.id, it.track) }; d.liked.forEach { put(it.id, it) } }
    private fun song(p: Play) = Track(p.i, p.n, if (p.a.isEmpty()) emptyList() else listOf(Ref(p.a, p.ai)), art = p.p, seconds = p.l, source = if (p.i.length == 11) Source.YouTube else if ("archive.org" in p.i) Source.Archive else if (p.i.startsWith("http")) Source.Feed else Source.File)
    fun list(id: String, d: LibraryData, history: List<Play>, now: Long = System.currentTimeMillis(), zone: ZoneId = ZoneId.systemDefault(), most: Int = 50): List<Track> {
        if (id == "fresh") return d.liked.take(most)
        val known = known(d); fun out(l: List<List<Play>>) = l.take(most).map { known[it[0].i] ?: song(it.last()) }.filter { it.id !in d.hidden }
        val plays = history.filterNot { it.i.startsWith("http") && "archive.org" !in it.i }
        return when (id) {
            "most" -> out(plays.filter { it.t > now - 90 * DAY }.groupBy { it.i }.values.filter { it.size > 1 }.sortedByDescending { it.size })
            // Loved once, and not heard for two months.
            "forgotten" -> { val loved = d.liked.mapTo(HashSet()) { it.id }; out(plays.groupBy { it.i }.values.filter { g -> (g.size >= 3 || g[0].i in loved && g.size >= 2) && g.maxOf { it.t } < now - 60 * DAY }.sortedByDescending { it.size }) }
            "morning", "night" -> { val hours = if (id == "morning") 5..10 else setOf(22, 23, 0, 1, 2, 3); fun fits(p: Play) = Instant.ofEpochMilli(p.t).atZone(zone).hour.let { h -> h in hours }
                out(plays.filter { it.t > now - 180 * DAY && fits(it) }.groupBy { it.i }.values.sortedByDescending { it.size }).takeIf { it.size >= 8 }.orEmpty() }
            else -> emptyList()
        }
    }
    /** What is worth having along without a network. */
    fun along(d: LibraryData, history: List<Play>, now: Long = System.currentTimeMillis()): List<Track> = list("most", d, history, now).filter { it.source == Source.YouTube || it.source == Source.Server }
}
