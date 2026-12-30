package app.phazr.data

import kotlin.math.*
import kotlin.random.Random

/** Where the music goes from here. [fresh] 0: songs one knows, 1: songs one has not heard. [power] 0: calm, 1: full of energy. */
data class Course(val fresh: Float = 0.5f, val power: Float = 0.5f) {
    val words: String get() { val a = when { fresh < 0.2f -> "Songs you know"; fresh < 0.45f -> "Mostly songs you know"; fresh <= 0.55f -> "A mix of old and new"; fresh <= 0.8f -> "Mostly new songs"; else -> "New songs" }; val b = when { power < 0.2f -> "very calm"; power < 0.42f -> "calmer"; power <= 0.58f -> ""; power <= 0.8f -> "livelier"; else -> "full of energy" }; return if (b.isEmpty()) a else "$a, $b" }
}

object Steer {
    const val NAME = "Steered by you"
    private val Calm = Regex("""\b(acoustic|piano|lullaby|sleep|slow(ed)?|unplugged|ballad|ambient|lo-?fi|instrumental|quiet|strings|stripped)\b""", RegexOption.IGNORE_CASE)
    private val Lively = Regex("""\b(remix|club|dance|party|workout|hardstyle|techno|house|bass|extended|sped up|rave|rock|drill|jump)\b""", RegexOption.IGNORE_CASE)
    /** How lively a song is, 0 to 1: as measured, or like others of the same singer, or by its name. */
    fun power(t: Track, feel: Map<String, Float>, singers: Map<String, Float>): Float { feel[t.id]?.let { return it }; val s = t.artists.firstNotNullOfOrNull { singers[it.name.lowercase()] } ?: 0.5f; val n = when { Calm.containsMatchIn(t.title) -> 0.2f; Lively.containsMatchIn(t.title) -> 0.8f; else -> null }; return if (n == null) s else (n * 2 + s) / 3 }
    fun singers(l: Iterable<Track>, feel: Map<String, Float>): Map<String, Float> = l.asSequence().distinctBy { it.id }.mapNotNull { t -> val f = feel[t.id] ?: return@mapNotNull null; t.artists.firstOrNull()?.let { it.name.lowercase() to f } }.groupBy({ it.first }, { it.second }).mapValues { it.value.average().toFloat() }
    /** Chooses [n] songs: as many new ones as asked for, those that fit the wanted energy first, and no singer twice in a row where it can be helped. [fits]: how much the listener likes a song, -1 to 1. */
    fun pick(known: List<Track>, new: List<Track>, c: Course, n: Int, feel: Map<String, Float>, fits: (Track) -> Double, dice: Random = Random.Default): List<Track> {
        val who = singers(known + new, feel); val pull = abs(c.power - 0.5f) * 2
        fun rank(l: List<Track>) = l.distinctBy { it.id }.map { t -> t to (fits(t) * 0.5 - (0.4 + 2.2 * pull) * abs(power(t, feel, who) - c.power) + dice.nextDouble() * 0.45) }.sortedByDescending { it.second }.map { it.first }.toMutableList()
        val old = rank(known); val add = rank(new.filter { t -> known.none { it.id == t.id } }); val out = ArrayList<Track>(n); var owed = dice.nextFloat() * 0.5f
        fun take(l: MutableList<Track>) { val last = out.lastOrNull()?.artists?.firstOrNull()?.name; val i = l.take(8).indexOfFirst { it.artists.firstOrNull()?.name != last }; out += l.removeAt(if (i < 0) 0 else i) }
        while (out.size < n && (old.isNotEmpty() || add.isNotEmpty())) { owed += c.fresh; val fresh = owed >= 1f; if (fresh) owed -= 1f; if (fresh && add.isNotEmpty() || old.isEmpty()) take(add) else take(old) }
        return out }
}
