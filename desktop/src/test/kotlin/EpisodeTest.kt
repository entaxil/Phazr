package app.phazr
import app.phazr.data.*
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

/** Laid out as ytmusicapi, which reads the same pages, describes a podcast. */
class EpisodeTest {
    private fun ep(id: String, t: String, time: String, tap: Boolean = true) = """{"musicMultiRowListItemRenderer":{"title":{"runs":[{"text":"$t","navigationEndpoint":{"browseEndpoint":{"browseId":"MPED$id"}}}]},"subtitle":{"runs":[{"text":"3 Dec 2026"}]},"description":{"runs":[{"text":"About"}]},${if (tap) """"onTap":{"watchEndpoint":{"videoId":"$id","watchEndpointMusicSupportedConfigs":{"watchEndpointMusicConfig":{"musicVideoType":"MUSIC_VIDEO_TYPE_PODCAST_EPISODE"}}}},""" else ""}"playbackProgress":{"musicPlaybackProgressRenderer":{"playbackProgressPercentage":0,"durationText":{"runs":[{"text":" • "},{"text":"$time"}]}}}}}"""
    @Test fun aShowHoldsItsEpisodes() {
        val page = """{"contents":{"twoColumnBrowseResultsRenderer":{"tabs":[{"tabRenderer":{"content":{"sectionListRenderer":{"contents":[{"musicResponsiveHeaderRenderer":{"title":{"runs":[{"text":"Fast Soul"}]},"straplineTextOne":{"runs":[{"text":"London","navigationEndpoint":{"browseEndpoint":{"browseId":"UCx"}}}]}}}]}}}}],"secondaryContents":{"sectionListRenderer":{"contents":[{"musicShelfRenderer":{"contents":[${ep("aaaaaaaaaaa", "One", "1 hr 5 min")},${ep("bbbbbbbbbbb", "Two", "36 min", tap = false)}]}}]}}}}}"""
        val c = YtMusic.collection(Card(Kind.Podcast, "MPSPx", "Fast Soul"), Json.parseToJsonElement(page))
        assertEquals(listOf("aaaaaaaaaaa", "bbbbbbbbbbb"), c.tracks.map { it.id }); assertEquals(listOf("One", "Two"), c.tracks.map { it.title }); assertEquals(listOf(3900, 2160), c.tracks.map { it.seconds }); assertEquals("Fast Soul", c.tracks[0].artist) }
    @Test fun times() { for ((t, s) in listOf("36 min" to 2160, "2 hr" to 7200, "45 sec" to 45, "1 Std. 5 Min." to 3900, "1:05:00" to 3900, "" to 0, "Played" to 0)) assertEquals(t, s, YtMusic.spoken(t)) }
    companion object { val RSS = """<?xml version="1.0" encoding="UTF-8"?>
<!DOCTYPE rss [<!ENTITY secret SYSTEM "file:///etc/hostname">]>
<rss version="2.0" xmlns:itunes="http://www.itunes.com/dtds/podcast-1.0.dtd"><channel><title>Night &amp; Day</title><itunes:author>Someone</itunes:author><description><![CDATA[<p>All about <b>nights</b>.</p>]]></description><image><url>https://cdn.example.com/a.jpg</url><title>Not the name</title></image><itunes:image href="https://cdn.example.com/big.jpg"/>
<item><title>First &secret;one</title><enclosure url="https://cdn.example.com/1.mp3?x=1&amp;y=2" type="audio/mpeg" length="5"/><itunes:duration>1:02:03</itunes:duration><pubDate>Tue, 01 Dec 2026 05:00:00 GMT</pubDate></item>
<item><title>Only words</title><link>https://example.com/words</link></item><item><title>A film</title><enclosure url="https://cdn.example.com/f.mp4" type="video/mp4"/></item>
<item><title><![CDATA[Second]]></title><enclosure url="/two.m4a" type="audio/x-m4a"/><itunes:duration>1800</itunes:duration><itunes:image href="https://cdn.example.com/2.jpg"/></item></channel></rss>""" }
    @Test fun feedsAreRead() { val c = Feeds.read(RSS, "https://example.com/feed.xml")!!; assertEquals("Night & Day", c.card.title); assertEquals("Someone", c.card.subtitle); assertEquals("feed:https://example.com/feed.xml", c.card.id); assertEquals("All about nights.", c.about); assertEquals("https://cdn.example.com/big.jpg", c.card.art)
        assertEquals(listOf("First one", "Second"), c.tracks.map { it.title }); assertEquals(listOf(3723, 1800), c.tracks.map { it.seconds }); assertEquals("https://example.com/two.m4a", c.tracks[1].id); assertEquals(listOf("MP3", "AAC"), c.tracks.map { it.quality }); assertEquals("https://cdn.example.com/2.jpg", c.tracks[1].art); assertEquals("https://cdn.example.com/big.jpg", c.tracks[0].art); assertEquals("Night & Day", c.tracks[0].artist); assertEquals(Source.Feed, c.tracks[0].source)
        assertEquals("a feed cut short still gives its first songs", 1, Feeds.read(RSS.substringBefore("<item><title><![CDATA[Second"), "https://example.com/")!!.tracks.size); for (t in listOf("", "hello", "<html><body>x</body></html>", "<rss><channel><title>x</title></channel></rss>", "{}")) assertNull(t, Feeds.read(t, "https://example.com/"))
        assertEquals("https://example.com/rss?a=1&b=2", Feeds.link("""<html><head><link rel="alternate" type="application/rss+xml" href="/rss?a=1&amp;b=2"></head>""", "https://example.com/show")) }
    @Test fun feedAddresses() { for ((t, a) in listOf(" https://example.com/f.xml " to "https://example.com/f.xml", "feed://example.com/f" to "https://example.com/f", "feed:https://example.com/f" to "https://example.com/f", "example.com/rss" to "https://example.com/rss")) assertEquals(t, a, Feeds.address(t)); for (t in listOf("", "my show", "file:///etc/passwd", "ftp://example.com/x", "podcast")) assertNull(t, Feeds.address(t)) }
}
