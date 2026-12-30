package app.phazr.data

import java.io.File
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

/** What went wrong lately, kept on this device only. It leaves it when the user sends it, and never holds a password, a sign-in or a whole address. */
object Trouble {
    private const val MOST = 200
    private var file: File? = null; private val lines = ArrayDeque<String>()
    private val stamp = DateTimeFormatter.ofPattern("MM-dd HH:mm:ss")
    @Synchronized fun open(dir: File) { file = File(dir, "trouble.txt"); lines.clear(); runCatching { file!!.takeIf { it.exists() }?.readLines()?.takeLast(MOST)?.let(lines::addAll) } }
    @Synchronized fun note(where: String, what: String) { val text = clean(what).take(400); if (text.isBlank()) return; val body = "$where: $text"; if (lines.lastOrNull()?.substringAfter("  ") == body) return
        lines.addLast(LocalDateTime.now().format(stamp) + "  " + body); while (lines.size > MOST) lines.removeFirst(); runCatching { file?.writeText(lines.joinToString("\n", postfix = "\n")) } }
    fun note(where: String, e: Throwable?) { if (e == null) return; note(where, generateSequence(e) { it.cause }.take(4).joinToString(" < ") { "${it.javaClass.simpleName} ${it.message.orEmpty()}" }) }
    /** The app fell over: where, in its own words. */
    fun crash(e: Throwable) { note("CRASH", generateSequence(e) { it.cause }.take(4).joinToString(" < ") { x -> "${x.javaClass.name} ${x.message.orEmpty().take(120)} at " + x.stackTrace.take(4).joinToString(" ") { "${it.fileName}:${it.lineNumber}" } }) }
    @Synchronized fun recent(): List<String> = lines.toList()
    @Synchronized fun clear() { lines.clear(); runCatching { file?.delete() } }
    /** Addresses lose everything behind the host, and long secrets, mail addresses and folders go. */
    fun clean(s: String): String = s.replace(Regex("""(https?://[^/\s"'<>)]+)[^\s"'<>)]*"""), "$1/…").replace(Regex("""(?i)\b(set-cookie|cookie|authorization|bearer)\b.*"""), "$1 …").replace(Regex("""(?i)(token|password|sapisid\w*|client[_ ]?id|secret|key)(["']?\s*[:=]\s*|\s+)\S+"""), "$1 …")
        .replace(Regex("""[\w.+-]+@[\w-]+\.[\w.]+"""), "…@…").replace(Regex("""(content://|/storage/|/data/|/home/|/Users/)[^\s"']*"""), "[file]").replace(Regex("""[A-Za-z0-9_\-./+]{40,}"""), "…").replace('\n', ' ').replace('\r', ' ')
}
