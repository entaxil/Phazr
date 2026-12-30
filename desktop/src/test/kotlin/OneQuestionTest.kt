package app.phazr

import app.phazr.data.*
import kotlinx.coroutines.*
import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.*
import org.junit.Test
import java.io.File

/** The sound of a song costs one question once the app is open, and not the five of a whole video page. */
class OneQuestionTest {
    private fun say(q: Request, body: String, type: String = "application/json") = Response.Builder().request(q).protocol(Protocol.HTTP_2).code(200).message("OK").header("Content-Type", type).body(body.toResponseBody(type.toMediaType())).build()
    @Test fun oneQuestionForEachSong() = runBlocking { val sc = CoroutineScope(coroutineContext + Job()); val d = File("build/one-${System.nanoTime()}"); val lib = Library(d, sc); val asked = ArrayList<String>(); var bad = false
        Streams.Bridge.line = { q -> val u = q.url.toString(); synchronized(asked) { asked += u.substringAfter("//").substringBefore('?') }; Thread.sleep(50)
            when { "visitor_id" in u -> say(q, """{"responseContext":{"visitorData":"CgtBQkNERUZHSElKSyjQ0dHLBg%3D%3D","serviceTrackingParams":[]}}""")
                "/player" in u && "fields" !in u -> { val id = q.url.queryParameter("id")!!; say(q, if (bad) """{"playabilityStatus":{"status":"LOGIN_REQUIRED","reason":"Sign in to confirm you're not a bot"},"videoDetails":{"videoId":"$id"}}""" else """{"playabilityStatus":{"status":"OK"},"videoDetails":{"videoId":"$id","title":"A","lengthSeconds":"200","thumbnail":{"thumbnails":[]}},"streamingData":{"expiresInSeconds":"21540","adaptiveFormats":[
                    {"itag":251,"url":"https://rr1.googlevideo.com/videoplayback?itag=251&id=$id","mimeType":"audio/webm; codecs=\"opus\"","bitrate":141000,"averageBitrate":130000,"contentLength":"3300000","approxDurationMs":"200000","audioQuality":"AUDIO_QUALITY_MEDIUM","audioSampleRate":"48000","audioChannels":2,"initRange":{"start":"0","end":"265"},"indexRange":{"start":"266","end":"600"}},
                    {"itag":140,"url":"https://rr1.googlevideo.com/videoplayback?itag=140&id=$id","mimeType":"audio/mp4; codecs=\"mp4a.40.2\"","bitrate":130000,"averageBitrate":129000,"contentLength":"3200000","approxDurationMs":"200000","audioQuality":"AUDIO_QUALITY_MEDIUM","audioSampleRate":"44100","audioChannels":2,"initRange":{"start":"0","end":"640"},"indexRange":{"start":"641","end":"900"}}]}}""") }
                "sw.js" in u -> say(q, """self.x={"INNERTUBE_CONTEXT_CLIENT_VERSION":"2.20261220.01.00","INNERTUBE_CLIENT_VERSION":"2.20261220.01.00","clientVersion":"2.20261220.01.00"};// padding padding padding padding""", "text/javascript")
                else -> say(q, """{"responseContext":{"serviceTrackingParams":[{"service":"CSI","params":[{"key":"cver","value":"2.20261220.01.00"}]}]},"padding":"${"x".repeat(5200)}"}""") } }
        val s = Streams(lib, SongCache(File(d, "c"), sc) { 1L shl 20 }, { false }, null, { null }); val a = try { s.options("abcdefghijk") } catch (e: Exception) { println("WHY $asked " + Trouble.recent().joinToString()); throw e }; println("FIRST ${asked.size} $asked"); assertEquals(listOf("Opus", "AAC"), a.map { it.codec }); assertTrue("itag=251" in a[0].url); assertEquals("the number and the song", 2, asked.size); assertFalse("nothing about related videos", asked.any { "next" in it })
        for (id in listOf("bbbbbbbbbbb", "ccccccccccc")) { asked.clear(); val n = System.nanoTime(); assertEquals(2, s.options(id).size); println("THEN ${asked.size} $asked ${(System.nanoTime() - n) / 1_000_000} ms"); assertEquals("one question", 1, asked.size) }
        // Turned away, the next song starts with a new visitor's number.
        bad = true; assertTrue(runCatching { s.options("ddddddddddd") }.exceptionOrNull()!!.message!!.contains("robots")); bad = false; asked.clear(); assertEquals(2, s.options("eeeeeeeeeee").size); println("AFTER $asked"); assertEquals(1, asked.count { "visitor_id" in it }); sc.cancel(); Streams.Bridge.line = { Net.client.newCall(it).execute() } }
}
