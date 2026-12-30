package app.phazr
import app.phazr.data.*
import app.phazr.audio.*
import kotlinx.coroutines.*
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.descriptors.*
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test
import java.io.File

@OptIn(ExperimentalSerializationApi::class)
class RestoreTest {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default); private val full = Json { encodeDefaults = true }
    private fun lib(n: String) = Library(File("build/restore-$n-${System.nanoTime()}"), scope)
    private fun song(id: String) = Track(id, id, listOf(Ref("Someone")))
    /** Another value for every single setting, also for those that are still to come. */
    private fun other(d: SerialDescriptor, was: JsonElement): JsonElement? = when { was is JsonObject -> null
        d.kind == PrimitiveKind.BOOLEAN -> JsonPrimitive(!was.jsonPrimitive.boolean); d.kind == PrimitiveKind.INT || d.kind == PrimitiveKind.LONG -> JsonPrimitive((was.jsonPrimitive.longOrNull ?: 0) + 3)
        d.kind == PrimitiveKind.FLOAT -> JsonPrimitive(was.jsonPrimitive.float * 0.5f); d.kind == PrimitiveKind.STRING -> JsonPrimitive("other")
        d.kind == SerialKind.ENUM -> JsonPrimitive((0 until d.elementsCount).map(d::getElementName).first { it != was.jsonPrimitive.contentOrNull })
        d.kind == StructureKind.LIST && d.getElementDescriptor(0).kind == PrimitiveKind.STRING -> buildJsonArray { add(JsonPrimitive("other")) }; else -> null }

    @Test fun everySettingComesBack() {
        val was = full.encodeToJsonElement(Settings.serializer(), Settings()).jsonObject; val d = Settings.serializer().descriptor; val same = ArrayList<String>()
        val changed = JsonObject(was.mapValues { (k, v) -> other(d.getElementDescriptor(d.getElementIndex(k)), v) ?: v.also { same += k } })
        println("not varied: $same"); assertEquals(setOf("homeSound", "themes"), same.toSet())
        val old = lib("old"); val s = full.decodeFromJsonElement(Settings.serializer(), changed); old.settings { s }; val now = lib("now"); val r = now.import(old.export()) { true }
        val got = full.encodeToJsonElement(Settings.serializer(), now.data.value.settings).jsonObject
        // When a backup was last made and likes last synced is this device's own; the mix's songs count only with their files.
        assertEquals(setOf("backupAt", "syncedAt", "smartIds"), changed.keys.filter { changed[it] != got[it] }.toSet()); assertFalse(r.lostFolder)
    }
    @Test fun allElseComesBackToo() {
        val old = lib("old"); listOf("a", "b", "c").forEach { old.like(song(it)); old.played(song(it)); old.listened(song(it), 100); Thread.sleep(3) }; val p = old.create("Trip", listOf(song("x"), song("y"))); old.hide("h"); old.searched("jazz"); old.sound { it.copy(speed = 1.25f, crossfade = 4) }; old.keepSound("Mine", old.data.value.sound); old.moment(Moment(song("a"), 5000)); old.measured("a", -9.0)
        val here = File.createTempFile("song", ".m4a"); old.downloaded(Downloaded(song("a"), here.path, 1, "AAC", 128, 1)); old.downloaded(Downloaded(song("b"), "/gone/b.m4a", 1, "AAC", 128, 1)); old.keepQueue(QueueState(listOf(song("a"), song("b")), 1, "Trip", repeat = Repeat.All), 42_000); old.round("Trip", setOf("x"))
        val now = lib("now"); now.like(song("mine")); val r = now.import(old.export(mapOf("car" to "true"))); val d = now.data.value; val o = old.data.value
        assertEquals(listOf("mine", "c", "b", "a"), d.liked.map { it.id }); assertEquals(o.playlists, d.playlists); assertEquals(o.recent, d.recent); assertEquals(o.hidden, d.hidden); assertEquals(o.searches, d.searches); assertEquals(o.sound, d.sound); assertEquals(o.sounds, d.sounds); assertEquals(o.moments, d.moments); assertEquals(o.rounds, d.rounds)
        assertEquals(setOf("a"), d.downloads.keys); assertEquals(3, now.history.value.size); assertEquals(-9.0, now.loudness("a")!!, 0.0); assertEquals(mapOf("car" to "true"), r.extras); assertEquals(4, r.added); assertTrue(r.queue); assertEquals(o.queue, d.queue); assertEquals(1, d.queueIndex); assertEquals(Repeat.All, d.repeat)
        // Twice is no more than once, and what was changed since comes back as it was.
        now.playlist(p.id) { it.copy(name = "Other", tracks = listOf(song("z"), song("y"))) }; assertEquals(0, now.import(old.export()).added); assertEquals("Trip", now.data.value.playlists[0].name); assertEquals(listOf("x", "y", "z"), now.data.value.playlists[0].tracks.map { it.id }); assertEquals(3, now.history.value.size)
    }
    @Test fun whatCannotBeReachedIsSaid() { val old = lib("old"); old.settings { it.copy(downloadPlace = "/gone", musicFolders = listOf("/gone2"), backupCopy = "/gone3", theme = "phazr-arctic") }; val now = lib("now"); val r = now.import(old.export()); assertTrue(r.lostFolder); now.data.value.settings.let { assertEquals("", it.downloadPlace); assertEquals(emptyList<String>(), it.musicFolders); assertEquals("", it.backupCopy); assertEquals("phazr-arctic", it.theme) } }
    @Test fun olderBackupsAndOtherFiles() { val now = lib("now"); now.settings { it.copy(likeSync = true) }; now.import("""{"app":"Phazr","library":{"settings":{"theme":"phazr-crimson"}}}"""); assertEquals("phazr-crimson", now.data.value.settings.theme); assertTrue(now.data.value.settings.likeSync)
        for (t in listOf("{}", "hello", "")) assertTrue(runCatching { now.import(t) }.isFailure); assertEquals("phazr-crimson", now.data.value.settings.theme) }
}
