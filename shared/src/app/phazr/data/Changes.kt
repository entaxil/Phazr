package app.phazr.data

import app.phazr.Updates

/** Reads the changelog of the project (CHANGELOG.md): one "## version" for each release, the newest first. */
object Changes {
    class Entry(val version: String, val lines: List<String>)
    private val Head = Regex("""^##\s+\[?v?(\d+(?:\.\d+)*)]?.*$""")
    fun read(text: String): List<Entry> { val out = ArrayList<Entry>(); var at: String? = null; var l = ArrayList<String>()
        fun put() { at?.let { v -> out += Entry(v, l.filter { it.isNotBlank() }) }; l = ArrayList() }
        for (x in text.lines()) { val m = Head.find(x.trim()); if (m != null) { put(); at = m.groupValues[1] } else if (at != null) l += x.trim() }; put(); return out }
    /** All that is new for someone who has [mine] and gets [new]; null when the file does not know the new version, so that nobody reads old news as new. */
    fun between(text: String, mine: String, new: String): String? { val l = read(text).filter { Updates.newer(it.version, mine) && !Updates.newer(it.version, new) }.sortedWith { a, b -> if (Updates.newer(a.version, b.version)) -1 else if (Updates.newer(b.version, a.version)) 1 else 0 }
        if (l.none { !Updates.newer(new, it.version) && it.lines.any { x -> x.startsWith("- ") } }) return null
        // Over several versions the versions are the headings; within one it is the parts.
        return if (l.size == 1) l[0].lines.joinToString("\n") else l.joinToString("\n") { e -> (listOf("## Version ${e.version}") + e.lines.filter { it.startsWith("- ") }).joinToString("\n") } }
}
