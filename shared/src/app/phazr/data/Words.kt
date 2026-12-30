package app.phazr.data

import androidx.compose.runtime.*
import java.util.Locale

/** The languages of the app. Every text is written in English where it is used, and put into the chosen language where it is shown. */
object Words {
    val languages = listOf("en" to "English", "es" to "Español", "fr" to "Français", "de" to "Deutsch", "pt" to "Português")
    /** What is spoken now. Whatever shows a text through [say] is drawn anew when it changes. */
    var now by mutableStateOf("en"); private set
    fun speak(chosen: String?, phone: String) { now = (chosen ?: phone.substringBefore('-').substringBefore('_').lowercase()).takeIf { l -> languages.any { it.first == l } } ?: "en" }

    private class Mold(val from: String, val at: Regex, val says: List<String>, val deep: Boolean)
    private class Book(lang: String) { val exact = HashMap<String, String>(1400); val molds = ArrayList<Mold>(); val known = java.util.concurrent.ConcurrentHashMap<String, String>()
        init { val n = languages.indexOfFirst { it.first == lang }; val to = Locale(lang)
            // Countries and languages have names already.
            for (c in Locale.getISOCountries()) { val l = Locale("", c); exact[l.getDisplayCountry(Locale.ENGLISH)] = l.getDisplayCountry(to) }
            for (c in Locale.getISOLanguages()) { val l = Locale(c); exact[l.getDisplayLanguage(Locale.ENGLISH)] = l.getDisplayLanguage(to).replaceFirstChar { it.titlecase(to) } }
            for (p in WordList.parts) for (line in p.lineSequence()) { val c = line.split('|'); if (c.size != languages.size) continue
                if ("{}" !in c[0]) exact[c[0]] = c[n] else molds += Mold(c[0], Regex(c[0].split("{}").joinToString("(.+?)") { Regex.escape(it) }, RegexOption.DOT_MATCHES_ALL), c[n].split("{}"), c[0] in inside) }
            // The one that says most comes first.
            molds.sortByDescending { it.at.pattern.length } } }
    /** Where what is filled in is a text of the app itself, not a name. */
    private val inside = setOf("Show {}", "Move {} up", "Move {} down", "Repeat: {}", "Sort · {}", "Kept in {}", "{} left", "Open player, {}")
    @Volatile private var book: Pair<String, Book>? = null
    private fun book(l: String) = book?.takeIf { it.first == l }?.second ?: synchronized(this) { book?.takeIf { it.first == l }?.second ?: Book(l).also { book = l to it } }

    fun say(text: String): String { val l = now; if (l == "en" || text.isEmpty()) return text; val b = book(l); b.exact[text]?.let { return it }; b.known[text]?.let { return it }
        val s = find(b, text); if (b.known.size > 3000) b.known.clear(); b.known[text] = s; return s }
    private fun find(b: Book, text: String): String { if (text.length > 400 || text.none { it.isLetter() }) return text
        // Shown in capitals, or with room around it.
        val core = text.trim(' ', '·', '•'); if (core != text) b.exact[core]?.let { return text.replace(core, it) }
        // What stands side by side is taken one by one, unless it is one text.
        val side = listOf("\n", " • ", " · ").firstOrNull { it in text }
        for (m in b.molds) { if (side != null && side.trim(' ') !in m.from) continue; val f = m.at.matchEntire(text) ?: continue; return buildString { m.says.forEachIndexed { i, s -> append(s); if (i < m.says.lastIndex) f.groupValues[i + 1].let { append(if (m.deep) b.exact[it] ?: find(b, it) else it) } } } }
        side?.let { cut -> return text.split(cut).joinToString(cut) { b.exact[it] ?: find(b, it) } }
        return text }
}
/** [text] in the language of the app. */
fun tr(text: String): String = Words.say(text)
