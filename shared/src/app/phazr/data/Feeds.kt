package app.phazr.data

import kotlinx.coroutines.*
import org.xml.sax.*
import org.xml.sax.helpers.DefaultHandler
import java.io.IOException
import java.io.StringReader
import javax.xml.parsers.SAXParserFactory

/** Podcasts by their own feed, straight from whoever makes them. A show's card has the id "feed:" and the feed's address. */
object Feeds {
    const val PREFIX = "feed:"; private const val MOST = 3000
    fun card(address: String, title: String = "Podcast", art: String? = null) = Card(Kind.Podcast, PREFIX + address, title, "Podcast", art)
    private val apple = Regex("https?://(?:podcasts|itunes)\\.apple\\.com/.*?/id(\\d+).*", RegexOption.IGNORE_CASE)
    /** What was typed or pasted, as an address; null when it can't be one. */
    fun address(text: String): String? { var s = text.trim(); if (s.isEmpty() || s.any { it.isWhitespace() }) return null
        s = s.replace(Regex("^(feed|podcast|pcast|itpc|rss):(//)?(?=https?://)", RegexOption.IGNORE_CASE), "").replace(Regex("^(feed|podcast|pcast|itpc|rss)://", RegexOption.IGNORE_CASE), "https://"); if ("://" !in s) s = "https://$s"
        val u = runCatching { java.net.URI(s) }.getOrNull() ?: return null; return s.takeIf { u.scheme?.lowercase() in listOf("http", "https") && u.host?.contains('.') == true } }

    /** The show behind a feed's address, a page that names its feed, or a link from Apple Podcasts. */
    suspend fun open(address: String): Collection {
        val at = apple.matchEntire(address)?.groupValues?.get(1)?.let { Net.json("https://itunes.apple.com/lookup?id=$it&entity=podcast")["results"].list.firstOrNull()["feedUrl"].str ?: throw IOException("Apple doesn't share this show's feed") } ?: address
        val text = Net.text(at); return withContext(Dispatchers.Default) { read(text, at) ?: link(text, at)?.let { read(Net.text(it), it) } ?: throw IOException("There is no podcast feed at this address") } }

    /** A web page may name its feed in its head. */
    internal fun link(html: String, base: String): String? = Regex("<link\\b[^>]*>", RegexOption.IGNORE_CASE).findAll(html.take(400_000)).map { it.value }.firstOrNull { "application/rss+xml" in it.lowercase() }
        ?.let { Regex("href\\s*=\\s*[\"']([^\"']+)", RegexOption.IGNORE_CASE).find(it)?.groupValues?.get(1) }?.let { runCatching { java.net.URI(base).resolve(it.replace("&amp;", "&")).toString() }.getOrNull() }?.takeIf { it.startsWith("http") && it != base }

    /** Reads a feed as it comes by, for some are many megabytes. Null when it is none, or holds nothing that sounds. */
    internal fun read(text: String, address: String): Collection? {
        val h = Reader(address); val s = text.trimStart('\uFEFF', ' ', '\n', '\r', '\t'); if (!s.startsWith("<") || s.startsWith("<!doctype html", true) || s.startsWith("<html", true)) return null
        // A feed with a fault further down still gives what stands before it.
        try { SAXParserFactory.newInstance().newSAXParser().xmlReader.run { contentHandler = h; errorHandler = h; entityResolver = h; parse(InputSource(StringReader(s))) } } catch (_: Enough) {} catch (e: SAXException) { if (h.songs.isEmpty()) return null }
        if (h.songs.isEmpty()) return null; val name = h.title.ifEmpty { "Podcast" }; val show = Ref(name, PREFIX + address)
        return Collection(Card(Kind.Podcast, PREFIX + address, name, h.author, h.art), h.songs.distinctBy { it.id }.map { it.copy(artists = listOf(Ref(name)), album = show, art = it.art ?: h.art) }, plain(h.about).ifEmpty { null })
    }
    private class Enough : SAXException()
    private fun plain(s: String) = s.replace(Regex("<br\\s*/?>|</p>", RegexOption.IGNORE_CASE), "\n").replace(Regex("<[^>]+>"), "").replace("&nbsp;", " ").replace("&amp;", "&").replace("&quot;", "\"").replace("&#39;", "'").replace(Regex("\n{3,}"), "\n\n").trim()
    internal fun seconds(s: String): Int = s.trim().let { if (':' in it) it.split(':').fold(0L) { a, x -> a * 60 + (x.trim().substringBefore('.').toLongOrNull() ?: 0) } else it.substringBefore('.').toLongOrNull() ?: 0 }.coerceIn(0, 360_000).toInt()
    private fun kind(type: String, url: String): String? { val t = type.lowercase(); val e = url.substringBefore('?').substringAfterLast('.').lowercase()
        return when { t.startsWith("video") || t.startsWith("image") || t.startsWith("text") || t.endsWith("pdf") -> null; "mpeg" in t || "mp3" in t || e == "mp3" -> "MP3"; "mp4" in t || "m4a" in t || "aac" in t || e == "m4a" || e == "aac" -> "AAC"; "opus" in t || e == "opus" -> "Opus"; "ogg" in t || e == "ogg" -> "OGG"; "flac" in t || e == "flac" -> "FLAC"; t.startsWith("audio") -> "MP3"; else -> null } }

    private class Reader(val address: String) : DefaultHandler() {
        val songs = ArrayList<Track>(); var title = ""; var author = ""; var about = ""; var art: String? = null
        private val path = ArrayList<String>(); private val said = StringBuilder(); private var item = false; private var name = ""; private var sound: String? = null; private var codec = ""; private var time = 0; private var pic: String? = null; private var year: String? = null
        // Nothing outside the feed itself is ever read.
        override fun resolveEntity(publicId: String?, systemId: String?) = InputSource(StringReader("")); override fun warning(e: SAXParseException) {}; override fun error(e: SAXParseException) {}
        override fun startElement(uri: String?, local: String?, q: String?, a: Attributes) { val n = (q?.ifEmpty { null } ?: local.orEmpty()).lowercase(); path += n; said.setLength(0)
            when (n) { "item", "entry" -> { item = true; name = ""; sound = null; time = 0; pic = null; year = null }
                "enclosure" -> if (item) take(a.getValue("url"), a.getValue("type").orEmpty()); "link", "atom:link" -> if (item && a.getValue("rel") == "enclosure") take(a.getValue("href"), a.getValue("type").orEmpty())
                "media:content" -> if (item && sound == null && (a.getValue("type").orEmpty().startsWith("audio") || a.getValue("medium") == "audio")) take(a.getValue("url"), a.getValue("type").orEmpty())
                "itunes:image" -> web(a.getValue("href"))?.let { if (item) pic = it else art = it } } }
        private fun web(u: String?) = u?.trim()?.replace(" ", "%20")?.let { x -> runCatching { if (x.startsWith("http", true)) x else java.net.URI(address).resolve(x).toString() }.getOrNull() }?.takeIf { it.startsWith("http", true) }
        private fun take(u: String?, type: String) { if (sound != null) return; val x = web(u) ?: return; codec = kind(type, x) ?: return; sound = x }
        override fun characters(c: CharArray, at: Int, n: Int) { if (said.length < 20_000) said.appendRange(c, at, at + n) }
        override fun endElement(uri: String?, local: String?, q: String?) { val n = path.removeLastOrNull() ?: return; val up = path.lastOrNull().orEmpty(); val s = said.toString().trim(); said.setLength(0)
            if (item) when (n) { "title" -> if (up == "item" || up == "entry") name = s; "itunes:title" -> if (name.isEmpty()) name = s; "itunes:duration" -> time = seconds(s); "pubdate", "published", "dc:date" -> year = Regex("(19|20)\\d\\d").find(s)?.value
                "item", "entry" -> { item = false; sound?.let { songs += Track(it, plain(name).ifEmpty { "Episode" }, art = pic, seconds = time, source = Source.Feed, quality = codec, year = year) }; if (songs.size >= MOST) throw Enough() } }
            else when (n) { "title" -> if (up == "channel" || up == "feed") title = plain(s); "itunes:author" -> author = plain(s); "description", "subtitle" -> if (up == "channel" || up == "feed") about = s; "itunes:summary" -> if (about.isEmpty()) about = s; "url" -> if (up == "image" && art == null) art = web(s) } }
    }
}
