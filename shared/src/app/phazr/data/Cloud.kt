package app.phazr.data

import app.phazr.audio.Stream
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.search.SearchInfo
import org.schabi.newpipe.extractor.stream.DeliveryMethod
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.stream.StreamInfoItem

/** SoundCloud, for a song that YouTube won't give. Much there is a cover, a remix or a faster version, so only what is plainly the same recording is taken; better nothing than something else. */
object Cloud {
    const val NAME = "SoundCloud"
    data class Hit(val url: String, val title: String, val by: String, val seconds: Int)
    private val other = listOf("cover", "remix", "sped", "speed", "slowed", "reverb", "nightcore", "live", "instrumental", "karaoke", "edit", "mashup", "8d", "bootleg", "flip", "acoustic", "tribute", "preview", "snippet", "teaser", "demo", "vip", "extended", "mix", "rework", "acapella", "type", "loop", "pitched", "bass", "boosted")
    private fun words(s: String): List<String> = java.text.Normalizer.normalize(s.lowercase(), java.text.Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "").replace(Regex("['’`]"), "").split(Regex("[^\\p{L}\\p{N}]+")).filter { it.isNotEmpty() }
    /** What stands in brackets, like "Official Video", belongs to the entry and not to the name; a featured singer neither. */
    private fun name(s: String) = words(s.replace(Regex("""(?i)[\[(][^\])]*(official|video|audio|lyric|visuali[sz]er|remaster|feat\.?|ft\.?|with )[^\])]*[\])]"""), " ").replace(Regex("""(?i)\s(feat\.?|ft\.?)\s.*"""), " "))
    fun best(t: Track, l: List<Hit>): Hit? { val title = name(t.title); val who = t.artists.map { words(it.name) }.filter { it.isNotEmpty() }; if (title.isEmpty() || who.isEmpty() || t.seconds <= 0) return null
        val first = who[0].joinToString(""); val all = words(t.title).toSet() + who.flatten()
        return l.filter { h -> val x = words(h.title); val near = maxOf(3, t.seconds / 60); val by = words(h.by).joinToString("")
            kotlin.math.abs(h.seconds - t.seconds) <= near && title.all { it in x } && (first in x.joinToString("") || by.isNotEmpty() && (first == by || first.length >= 4 && (by.startsWith(first) || by.removePrefix("the") == first.removePrefix("the")))) && other.none { it in x && it !in all }
                // More words than the names account for mean that it is something else.
                && x.count { w -> w !in all && w !in listOf("official", "audio", "video", "music", "lyrics", "lyric", "hd", "hq", "feat", "ft", "prod", "by", "the", "and", "remastered", "remaster") } <= 2 }
            .minByOrNull { h -> kotlin.math.abs(h.seconds - t.seconds) * 2 + (if (words(h.by).joinToString("") == first) 0 else 3) + words(h.title).count { it !in all } } }
    fun search(q: String): List<Hit> { val s = ServiceList.SoundCloud; return SearchInfo.getInfo(s, s.searchQHFactory.fromQuery(q, listOf("tracks"), "")).relatedItems.filterIsInstance<StreamInfoItem>().map { Hit(it.url, it.name.orEmpty(), it.uploaderName.orEmpty(), it.duration.toInt()) } }
    fun open(h: Hit): Stream? { val i = StreamInfo.getInfo(ServiceList.SoundCloud, h.url)
        // Some songs give only half a minute to those without a subscription.
        if (i.duration in 1 until h.seconds - 5L) return null
        val a = i.audioStreams.filter { it.isUrl }; fun rate(x: org.schabi.newpipe.extractor.stream.AudioStream) = x.averageBitrate.coerceAtLeast(0)
        return a.filter { it.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP }.maxByOrNull(::rate)?.let { Stream(it.content, NAME, rate(it)) } ?: a.filter { it.deliveryMethod == DeliveryMethod.HLS }.maxByOrNull(::rate)?.let { Stream(it.content, NAME, rate(it), hls = true) } }
    fun find(t: Track): Stream? { val h = best(t, search("${t.artists.firstOrNull()?.name.orEmpty()} ${t.title}".trim())) ?: return null; return open(h) }
}
