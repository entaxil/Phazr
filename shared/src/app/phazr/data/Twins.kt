package app.phazr.data

import kotlin.math.abs

/** Finds the same recording under two addresses: a song and its official video, or the same single from an album. A remix, a live take or a remaster says so in its name, and stays a song of its own. */
object Twins {
    private val Noise = setOf("official", "music", "video", "audio", "lyric", "lyrics", "visualizer", "visualiser", "hd", "hq", "4k", "full", "song", "with", "explicit", "clean", "mv", "clip")
    private val Bracket = Regex("""[(\[]([^()\[\]]*)[)\]]"""); private val Guest = Regex("""(?i)\s[(\[]?\b(feat|ft|featuring)\b\.?\s.*$""")
    private fun words(s: String) = java.text.Normalizer.normalize(s.lowercase(), java.text.Normalizer.Form.NFKD).replace(Regex("\\p{Mn}+"), "").replace(Regex("['’`]"), "").split(Regex("[^\\p{L}\\p{M}\\p{N}]+")).filter { it.isNotEmpty() }
    private fun plain(s: String) = words(s).joinToString(" ")
    /** What the song is called, without who sings along and what kind of video it is. */
    fun name(t: Track): String { val by = names(t); var s = t.title
        s = Bracket.replace(s) { m -> val w = words(m.groupValues[1]); if (w.isEmpty() || w.all { it in Noise } || w[0] in setOf("feat", "ft", "featuring")) " " else m.value }.let { Guest.replace(it, "") }
        s.split(Regex("\\s[-–—|]\\s"), 2).let { if (it.size == 2 && plain(it[0]).replace(" ", "") in by) s = it[1] }
        return plain(s).ifEmpty { plain(t.title) } }
    private fun names(t: Track): Set<String> = t.artists.flatMap { it.name.split(',', '&') }.mapTo(HashSet()) { plain(it.replace(Regex("(?i)( - topic|vevo)$"), "")).replace(" ", "") }.apply { remove("") }.let { x -> x + t.artists.map { plain(it.name) }.filter { it.isNotEmpty() } }
    private class Mark(val by: Set<String>, val seconds: Int)
    private fun like(a: Mark, b: Mark) = a.by.any { it in b.by } && (a.seconds <= 0 || b.seconds <= 0 || abs(a.seconds - b.seconds) <= 4)

    /** Those of [l] that are missing: each recording once, and none that is among [have] already, under whatever address. */
    fun missing(l: List<Track>, have: List<Track>): List<Track> { val ids = have.mapTo(HashSet()) { it.id }; val seen = HashMap<String, MutableList<Mark>>()
        fun first(t: Track): Boolean { val n = name(t); val m = Mark(names(t), t.seconds); if (n.isEmpty() || m.by.isEmpty()) return true; val x = seen.getOrPut(n) { ArrayList() }; return x.none { like(it, m) }.also { x += m } }
        have.forEach { first(it) }
        // Of two that are the same, the plain song goes before its video.
        val keep = l.sortedBy { t -> if (Bracket.findAll(t.title).any { m -> words(m.groupValues[1]).let { w -> w.isNotEmpty() && w.all { it in Noise } } }) 1 else 0 }.filter { it.id !in ids && ids.add(it.id) && first(it) }.mapTo(HashSet()) { it.id }
        return l.filter { keep.remove(it.id) } }
}
