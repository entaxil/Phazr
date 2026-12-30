package app.phazr.data

import app.phazr.audio.Stream
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withContext
import okhttp3.RequestBody.Companion.toRequestBody
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.downloader.Downloader
import org.schabi.newpipe.extractor.downloader.Response
import org.schabi.newpipe.extractor.exceptions.ReCaptchaException
import org.schabi.newpipe.extractor.stream.DeliveryMethod
import java.io.File

/** Finds the sound behind a song: what is on the device first, then YouTube, then the second reader. */
class Streams(private val library: Library, private val cache: SongCache, private val metered: () -> Boolean, private val second: (suspend (String) -> List<Stream>)?, private val server: () -> Server?,
    /** For tests: another first reader, and another clock. */ private val first: (suspend (String) -> List<Stream>)? = null, private val clock: () -> Long = System::currentTimeMillis, private val third: (suspend (Track) -> Stream?)? = null, /** So long the first reader is waited for alone. */ private val patience: Long = 4000L, /** After this long without an answer from YouTube, SoundCloud is asked beside it. */ private val enough: Long = 7000L) {
    val readers = Readers()
    /** YouTube turned an address down that was found here. */
    fun refused(id: String) { Bridge.forget(); if (second != null && readers.refused(id, clock())) Trouble.note("reader", "addresses are refused, both readers are asked at once for a while"); forgetOptions(id) }
    /** One look for a song's sound. The library also asks for what a video page shows: its description, its numbers, what else there is to see. Nothing of that is needed here, and the listener would wait for every answer. */
    private class Ask { var answered = false }
    internal object Bridge : Downloader() {
        private val asking = ThreadLocal<Ask?>()
        /** For tests: another line to YouTube. */ @Volatile var line: (okhttp3.Request) -> okhttp3.Response = { Net.client.newCall(it).execute() }
        /** The visitor's number that YouTube gives out before the first question holds for a while: one question less for every song. */
        @Volatile private var visitor: Pair<Long, Response>? = null
        fun forget() { visitor = null }
        fun <T> onlySound(f: () -> T): T { asking.set(Ask()); try { return f() } catch (e: Exception) { forget(); throw e } finally { asking.remove() } }
        private fun nothing(u: String) = Response(200, "OK", mapOf("content-type" to listOf("application/json")), """{"responseContext":{"note":"not asked for, only the sound is needed here"}}""", u)
        /** The number of the web page's own version, in the form it comes in. It is only wanted for the questions that are left out. */
        private fun version(u: String) = Response(200, "OK", mapOf("content-type" to listOf("application/json")), "[[0,0,[[[" + "0,".repeat(16) + "\"2.20261201.00.00\"]]]]]", u)
        override fun execute(q: org.schabi.newpipe.extractor.downloader.Request): Response { val a = asking.get() ?: return send(q); val u = q.url()
            val number = "/youtubei/v1/visitor_id" in u; val player = "/youtubei/v1/player" in u
            if (a.answered) { if ("/youtubei/v1/next" in u) return nothing(u); if ("/sw.js" in u) return version(u); if (number || player) throw java.io.IOException("not needed for the sound") }
            if (number) { visitor?.let { (at, r) -> if (System.currentTimeMillis() - at < 45 * 60_000L) return r }; return send(q).also { if (it.responseCode() == 200) visitor = System.currentTimeMillis() to it } }
            return send(q).also { if (player) a.answered = true } }
        private fun send(q: org.schabi.newpipe.extractor.downloader.Request): Response {
            val data = q.dataToSend(); val m = q.httpMethod()
            val b = okhttp3.Request.Builder().url(q.url()).method(m, data?.toRequestBody() ?: if (m == "POST") ByteArray(0).toRequestBody() else null).header("User-Agent", Net.BROWSER)
            for ((k, v) in q.headers()) { b.removeHeader(k); v.forEach { b.addHeader(k, it) } }
            line(b.build()).use { r -> if (r.code == 429) throw ReCaptchaException("Too many requests", q.url()); return Response(r.code, r.message, r.headers.toMultimap(), r.body.string(), r.request.url.toString()) }
        }
    }
    private val found = object : LinkedHashMap<String, Pair<Long, List<Stream>>>(32, 0.75f, true) { override fun removeEldestEntry(e: MutableMap.MutableEntry<String, Pair<Long, List<Stream>>>?) = size > 60 }
    @Volatile private var ready = false

    /** Looks at the disk, so never on the screen's thread. */
    suspend fun of(t: Track, again: Boolean = false): Stream = withContext(Dispatchers.IO) { find(t, again) }
    private suspend fun find(t: Track, again: Boolean): Stream {
        // A file that would not play may have been deleted by another app: then the song comes from its source again.
        library.data.value.downloads[t.id]?.takeIf { !again || t.source == Source.File }?.let { d -> if (File(d.file).exists() || d.file.startsWith("content:")) return Stream(d.file, d.codec, d.kbps, size = d.size) }
        when (t.source) {
            Source.File -> return Stream(t.id, t.quality ?: "File")
            Source.Radio -> return Stream(t.id, t.quality ?: "Radio", hls = ".m3u8" in t.id)
            Source.Archive, Source.Feed -> return cache.finished(t.id)?.let { Stream(it.path, t.quality.orEmpty()) } ?: Stream(t.id, t.quality.orEmpty())
            Source.Server -> return Stream((server() ?: throw java.io.IOException("Your music server isn't set up")).stream(t.id), t.quality.orEmpty())
            Source.YouTube -> Unit
        }
        val s = library.data.value.settings; val q = if (metered()) s.mobile else s.quality
        if (!again) Quality.entries.filter { it <= q }.forEach { k -> cache.finished("${t.id}:$k")?.let { return Stream(it.path, KEPT, size = it.length()) } }
        fun kept() = Quality.entries.firstNotNullOfOrNull { k -> cache.finished("${t.id}:$k") }?.let { Stream(it.path, KEPT, size = it.length()) } ?: cache.finished("cloud:${t.id}")?.let { Stream(it.path, Cloud.NAME, size = it.length()) }
        if (readers.hopeless(t.id, clock())) { kept()?.let { return it }; cloud(t)?.let { return it } }
        // Without a network a song that is here in another quality is better than none; and one that YouTube won't give may be on SoundCloud.
        return try { choose(answer(t, again)?.let { return it.also { _ -> clouded += t.id } } ?: options(t.id), q).also { clouded -= t.id } } catch (e: CancellationException) { throw e } catch (e: Exception) { kept() ?: (if (e.message.orEmpty().startsWith("No connection")) null else cloud(t)) ?: throw e }
    }
    /** Waits for YouTube's answer; null once it is there. When it takes too long, SoundCloud is asked as well, and the first of the two that has the song is taken. */
    private suspend fun answer(t: Track, again: Boolean): Stream? = kotlinx.coroutines.coroutineScope {
        val a = async { runCatching { options(t.id, again) }.onFailure { if (it is CancellationException) throw it } }
        kotlinx.coroutines.withTimeoutOrNull(enough) { a.await() }?.let { it.getOrThrow(); return@coroutineScope null }
        if (!library.data.value.settings.cloud) { a.await().getOrThrow(); return@coroutineScope null }
        Trouble.note("reader", "slow answer, SoundCloud is asked as well"); val b = async { cloud(t) }
        val first = kotlinx.coroutines.selects.select<Stream?> { a.onAwait { null }; b.onAwait { it } }
        if (first != null) { a.cancel(); return@coroutineScope first }
        if (a.isCompleted && a.await().isSuccess) { b.cancel(); clouded -= t.id; return@coroutineScope null }
        b.await()?.let { a.cancel(); return@coroutineScope it }; a.await().getOrThrow(); null }
    /** Songs that sound from SoundCloud right now. They are kept apart, so that YouTube's version is back as soon as it can be had. */
    private val clouded: MutableSet<String> = java.util.concurrent.ConcurrentHashMap.newKeySet()
    private suspend fun cloud(t: Track): Stream? { if (!library.data.value.settings.cloud) return null
        val s = try { kotlinx.coroutines.withTimeoutOrNull(20_000L) { third?.invoke(t) ?: if (third != null) null else withContext(Dispatchers.IO) { init(); runInterruptible { Cloud.find(t) } } } } catch (e: CancellationException) { throw e } catch (e: Exception) { called(); Trouble.note("soundcloud", e); null }
        if (s != null) { clouded += t.id; Trouble.note("reader", "${t.id} came from SoundCloud") }; return s }

    /** The same version of a song at a new address, for one that is half here. */
    suspend fun renew(key: String, url: String): Pair<String, Map<String, String>>? { val id = key.substringBeforeLast(':', ""); if (!id.matches(Regex("[\\w-]{11}"))) return null
        val old = synchronized(found) { found[id]?.second?.firstOrNull { it.url == url } }; val age = synchronized(found) { found[id] }?.let { System.currentTimeMillis() - it.first } ?: 0L
        // An address that has grown old or came from another network was simply used up: that says nothing about the reader.
        if (age < 10 * 60_000L) refused(id) else forgetOptions(id); if (readers.hopeless(id, clock())) return null; val l = options(id, true)
        fun tag(u: String) = Regex("[?&]itag=(\\d+)").find(u)?.groupValues?.get(1)
        return (tag(url)?.let { t -> l.firstOrNull { tag(it.url) == t } } ?: old?.let { o -> l.firstOrNull { it.codec == o.codec && it.kbps == o.kbps } })?.let { it.url to it.headers } }

    /** Every version of the sound that YouTube has. */
    internal fun forgetOptions(id: String) { synchronized(found) { found.remove(id) } }

    /** Whether a song would sound without a network. */
    fun here(t: Track): Boolean = t.source == Source.File || t.id in library.data.value.downloads || when (t.source) { Source.YouTube -> Quality.entries.any { cache.has("${t.id}:$it") } || cache.has("cloud:${t.id}"); Source.Server -> cache.has("server:${t.id}"); else -> cache.has(t.id) }
    /** Two that ask for the same song at once share one answer. */
    private val asking = java.util.concurrent.ConcurrentHashMap<String, kotlinx.coroutines.sync.Mutex>()
    suspend fun options(id: String, again: Boolean = false): List<Stream> { if (asking.size > 200) asking.clear(); val m = asking.getOrPut(id) { kotlinx.coroutines.sync.Mutex() }; m.lock(); try { return ask(id, again) } finally { m.unlock() } }
    private suspend fun ask(id: String, again: Boolean): List<Stream> {
        if (!again) synchronized(found) { found[id] }?.let { (at, l) -> if (System.currentTimeMillis() - at < 3 * 3600_000L) return l }
        var why: Exception? = null
        suspend fun one(): List<Stream> = try { (first?.invoke(id) ?: timed(id)).also { if (it.isNotEmpty()) readers.worked() else if (second != null) readers.failed(clock()) } } catch (e: CancellationException) { throw e } catch (e: Exception) { called(); why = e; Trouble.note("reader 1", e); if (second != null && Readers.atFault(e) && readers.failed(clock())) Trouble.note("reader", "both readers are asked at once for a while"); emptyList() }
        suspend fun two(): List<Stream> = try { second?.invoke(id).orEmpty() } catch (e: CancellationException) { throw e } catch (e: Exception) { called(); Trouble.note("reader 2", e); if (why == null) why = e; emptyList() }
        val l = if (second == null) one() else if (readers.turnedDown(id, clock())) two().ifEmpty { one() }
            // Out of order lately, the first is no longer waited for alone. It is still asked: it takes a moment where the second takes many seconds, and only so is it noticed when it is back.
            else race(::one, ::two, if (readers.secondFirst(clock())) 0L else patience)
        if (l.isEmpty()) throw java.io.IOException(plain(why))
        synchronized(found) { found[id] = System.currentTimeMillis() to l }
        return l
    }
    /** A search that was called off, because another was quicker or the listener went on, comes back as a broken line. That is nobody's failure, and must never be counted as one. */
    private suspend fun called() = currentCoroutineContext().ensureActive()
    private suspend fun timed(id: String): List<Stream> { val t = System.nanoTime(); return newPipe(id).also { val ms = (System.nanoTime() - t) / 1_000_000; if (ms > 1500) Trouble.note("reader 1", "$id took $ms ms") } }
    /** A first reader that is slow today is not waited for: the second starts beside it, and the first good answer counts. */
    private suspend fun race(one: suspend () -> List<Stream>, two: suspend () -> List<Stream>, patience: Long): List<Stream> = kotlinx.coroutines.coroutineScope {
        val a = async { one() }; if (patience > 0) kotlinx.coroutines.withTimeoutOrNull(patience) { a.await() }?.let { return@coroutineScope it.ifEmpty { two() } }
        val b = async { two() }; val (l, late) = kotlinx.coroutines.selects.select<Pair<List<Stream>, kotlinx.coroutines.Deferred<List<Stream>>>> { a.onAwait { it to b }; b.onAwait { it to a } }
        if (l.isNotEmpty()) { late.cancel(); l } else late.await() }
    /** Finds the address of a song that will probably be asked for next, so that the touch is answered at once. */
    suspend fun warm(t: Track) { if (t.source != Source.YouTube || withContext(Dispatchers.IO) { here(t) } || synchronized(found) { found[t.id] }?.let { System.currentTimeMillis() - it.first < 3 * 3600_000L } == true) return; options(t.id) }
    @Synchronized private fun init() { if (!ready) { NewPipe.init(Bridge, org.schabi.newpipe.extractor.localization.Localization(YtMusic.language), org.schabi.newpipe.extractor.localization.ContentCountry(YtMusic.region)); ready = true } }
    private suspend fun newPipe(id: String): List<Stream> = withContext(Dispatchers.IO) {
        init()
        // Only the sound is asked for. Working out every size of the picture as well would take longer than all the rest.
        val page = runInterruptible { Bridge.onlySound { ServiceList.YouTube.getStreamExtractor("https://www.youtube.com/watch?v=$id").apply { fetchPage() } } }
        val best = runInterruptible { page.audioStreams }.filter { it.isUrl && it.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP && it.audioTrackType != org.schabi.newpipe.extractor.stream.AudioTrackType.DUBBED }
        best.map { a -> Stream(a.content, if (a.codec.orEmpty().contains("opus")) "Opus" else "AAC", (a.bitrate.takeIf { it > 0 }?.div(1000)) ?: a.averageBitrate.coerceAtLeast(0)) }
            .ifEmpty { runCatching { page.hlsUrl }.getOrNull()?.takeIf { it.isNotEmpty() }?.let { listOf(Stream(it, "AAC", hls = true)) }.orEmpty() }
    }
    companion object {
        const val KEPT = "Kept on this device"
        fun choose(l: List<Stream>, q: Quality): Stream = when (q) {
            // Opus holds more of the music than AAC at the same rate.
            Quality.Best -> l.maxWith(compareBy<Stream> {
                it.codec.substringBefore(' ').lowercase() in setOf("flac", "alac", "pcm", "aiff")
            }.thenBy { it.kbps * if (it.codec == "Opus") 1.25 else 1.0 })
            Quality.Balanced -> l.filter { it.kbps in 90..140 }.maxByOrNull { it.kbps } ?: l.minBy { kotlin.math.abs(it.kbps - 128) }
            Quality.Saver -> l.minBy { it.kbps.takeIf { k -> k > 0 } ?: 999 }
        }
        fun plain(e: Throwable?): String { val m = generateSequence(e) { it.cause }.mapNotNull { it.message }.joinToString(" ")
            return when {
                "not a bot" in m || "LOGIN_REQUIRED" in m -> "YouTube wants to check this network for robots. Wait a little, or switch between Wi-Fi and mobile data"
                "country" in m || "region" in m -> "This song isn't released in your country"
                "age" in m.lowercase() && "restrict" in m.lowercase() -> "YouTube asks for an account for this one"
                "private" in m.lowercase() -> "This song is private"
                e is java.net.UnknownHostException || "Unable to resolve" in m || "timeout" in m.lowercase() -> "No connection. Downloads still play"
                "unavailable" in m.lowercase() -> "This song is no longer on YouTube"
                else -> "This song can't be played right now"
            } }
    }
    fun key(t: Track): String = when (t.source) { Source.YouTube -> if (t.id in clouded) "cloud:${t.id}" else "${t.id}:${library.data.value.settings.let { if (metered()) it.mobile else it.quality }}"; Source.Server -> "server:${t.id}"; else -> t.id }
}

/** What yt-dlp says about a song's sound. */
fun parseReader(out: String): List<Stream> { val d = runCatching { json.parseToJsonElement(out.lineSequence().last { it.startsWith("{") }) }.getOrNull() ?: return emptyList()
    return d["formats"].list.filter { it["vcodec"].str == "none" && it["acodec"].str !in listOf(null, "none") && it["protocol"].str in listOf("https", "http") }.map { f -> Stream(f["url"].str!!, if (f["acodec"].str!!.contains("opus")) "Opus" else "AAC", f["abr"].str?.toDoubleOrNull()?.toInt() ?: 0, headers = (f["http_headers"] as? kotlinx.serialization.json.JsonObject)?.mapNotNull { (k, v) -> v.str?.let { k to it } }?.toMap().orEmpty()) } }
