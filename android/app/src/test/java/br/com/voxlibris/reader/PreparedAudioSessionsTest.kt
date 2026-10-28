package br.com.voxlibris.reader

import br.com.voxlibris.voice.LocalVoice
import java.io.ByteArrayInputStream
import java.io.File
import java.io.ByteArrayOutputStream
import java.util.zip.ZipFile
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.*
import kotlinx.coroutines.test.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

@OptIn(ExperimentalCoroutinesApi::class)
class PreparedAudioSessionsTest {
    @get:Rule val temporary = TemporaryFolder()

    @Test fun `cancel and reopen retain confirmed audio and resume only missing sentences`() = runTest {
        val reading = ReadingSessions(MemorySessionStore(), PrivateDocuments(temporary.newFolder()), TestEpubReader())
        reading.import("book", "book.epub") { ByteArrayInputStream("book".toByteArray()) }
        val session = (reading.open("book") as OpenResult.Opened).session
        val store = MemoryPreparedAudioStore()
        val files = PackedAudioFiles(temporary.newFolder())
        val speech = ControlledSpeech(temporary.newFile())
        val encoder = FixtureEncoder(temporary.newFile().apply { writeText("encoded Opus fixture") })
        val preparation = PreparedAudioSessions(reading, speech, encoder, store, files, backgroundScope)
        encoder.afterFirst = CompletableDeferred()
        val id = preparation.prepare(session, LocalVoice.ALEX, PreparationSelection.Book)
        awaitCondition { preparation.state.value.jobs.single().nextIndex == 1 }
        preparation.cancel()
        assertEquals(1, preparation.state.value.jobs.single().nextIndex)
        assertEquals(1000L, preparation.state.value.jobs.single().durationMs)
        val reopened = PreparedAudioSessions(reading, speech, FixtureEncoder(encoder.file), store, files, backgroundScope)
        reopened.restore()
        reopened.resume(id)
        awaitCondition { reopened.state.value.jobs.single().status == PreparationStatus.COMPLETE }
        assertEquals(PreparationStatus.COMPLETE, reopened.state.value.jobs.single().status)
        assertEquals(2000L, reopened.state.value.jobs.single().durationMs)
        assertEquals(session.point, (reading.open("book") as OpenResult.Opened).session.point)
        assertNotNull(reopened.audio(session, session.content.sentences.first(), LocalVoice.ALEX))
        assertNull(reopened.audio(session, session.content.sentences.first(), LocalVoice.DORA))
    }

    private suspend fun TestScope.awaitCondition(condition: () -> Boolean) {
        withContext(Dispatchers.Default) {
            withTimeout(10000) {
                while (!condition()) { testScheduler.runCurrent(); delay(5) }
            }
        }
    }

    @Test fun `queued preparation invalidated by storage waits for explicit resume`() = runTest {
        val reading = ReadingSessions(MemorySessionStore(), PrivateDocuments(temporary.newFolder()), TestEpubReader())
        reading.import("book", "book.epub") { ByteArrayInputStream("book".toByteArray()) }
        val session = (reading.open("book") as OpenResult.Opened).session
        val delegate = MemoryPreparedAudioStore()
        var invalidateNextRead = false
        val store = object : PreparedAudioStore by delegate {
            override suspend fun jobs(): List<PreparationJob> {
                val snapshot = delegate.jobs()
                if (invalidateNextRead && snapshot.any { it.status == PreparationStatus.QUEUED }) {
                    invalidateNextRead = false
                    delegate.save(snapshot.single().copy(status = PreparationStatus.PAUSED, nextIndex = 0))
                }
                return snapshot
            }
        }
        val preparation = PreparedAudioSessions(reading, ControlledSpeech(temporary.newFile()),
            FixtureEncoder(temporary.newFile().apply { writeText("opus") }), store,
            PackedAudioFiles(temporary.newFolder()), backgroundScope)
        val id = preparation.prepare(session, LocalVoice.ALEX, PreparationSelection.Book)
        invalidateNextRead = true
        awaitCondition { preparation.state.value.jobs.single().status == PreparationStatus.PAUSED }
        assertNull(preparation.audio(session, session.content.sentences.first(), LocalVoice.ALEX))
        preparation.resume(id)
        awaitCondition { preparation.state.value.jobs.single().status == PreparationStatus.COMPLETE }
        assertNotNull(preparation.audio(session, session.content.sentences.first(), LocalVoice.ALEX))
    }

    @Test fun `prepared playback works without voices and changes speed without resetting media position`() = runTest {
        val reading = ReadingSessions(MemorySessionStore(), PrivateDocuments(temporary.newFolder()), TestEpubReader())
        reading.import("book", "book.epub") { ByteArrayInputStream("book".toByteArray()) }
        val session = (reading.open("book") as OpenResult.Opened).session
        val speech = ControlledSpeech(temporary.newFile())
        val preparation = PreparedAudioSessions(reading, speech,
            FixtureEncoder(temporary.newFile().apply { writeText("opus fixture") }), MemoryPreparedAudioStore(),
            PackedAudioFiles(temporary.newFolder()), backgroundScope)
        preparation.prepare(session, LocalVoice.ALEX, PreparationSelection.Book)
        awaitCondition { preparation.state.value.jobs.single().status == PreparationStatus.COMPLETE }
        speech.available = false
        val player = ControlledSentencePlayer()
        val narration = NarrationSessions(reading, speech, player, backgroundScope, preparation)
        narration.playPrepared(session, LocalVoice.ALEX)
        awaitCondition { player.startedAt == 0L }
        assertEquals(1.15f, player.speed)
        player.current = PlayerPosition(670, audible = true)
        narration.changeSpeed(2.0f)
        assertEquals(2.0f, player.speed)
        assertEquals(670L, player.position().offsetMs)
        narration.pause()
        val reopened = (reading.open("book") as OpenResult.Opened).session
        assertEquals(670L, reopened.point.mediaOffsetMs)
        narration.playPrepared(reopened, LocalVoice.ALEX, 1.5f)
        awaitCondition { player.startedAt == 670L }
        assertEquals(1.5f, player.speed)
        narration.pause()
    }

    @Test fun `prepared playback keeps running when the reader screen is stopped`() = runTest {
        val reading = ReadingSessions(MemorySessionStore(), PrivateDocuments(temporary.newFolder()), TestEpubReader())
        reading.import("book", "book.epub") { ByteArrayInputStream("book".toByteArray()) }
        val session = (reading.open("book") as OpenResult.Opened).session
        val speech = ControlledSpeech(temporary.newFile())
        val preparation = PreparedAudioSessions(reading, speech,
            FixtureEncoder(temporary.newFile().apply { writeText("opus fixture") }), MemoryPreparedAudioStore(),
            PackedAudioFiles(temporary.newFolder()), backgroundScope)
        preparation.prepare(session, LocalVoice.ALEX, PreparationSelection.Book)
        awaitCondition { preparation.state.value.jobs.single().status == PreparationStatus.COMPLETE }
        speech.available = false
        val player = ControlledSentencePlayer()
        var presentations = 0
        val narration = NarrationSessions(reading, speech, player, backgroundScope, preparation) { presentations++ }
        narration.playPrepared(session, LocalVoice.ALEX)
        awaitCondition { player.startedAt == 0L }
        player.pauses = 0
        player.current = PlayerPosition(2300, audible = true)
        advanceTimeBy(250); runCurrent()
        narration.background()
        assertTrue(narration.state.value.active)
        assertTrue(narration.state.value.prepared)
        assertEquals(0, player.pauses)
        assertEquals(2300L, player.position().offsetMs)
        player.startedAt = -1
        player.current = PlayerPosition(2400, ended = true)
        advanceTimeBy(250); runCurrent()
        awaitCondition { player.startedAt == 0L }
        assertTrue(narration.state.value.active)
        assertEquals(session.content.sentences[1].point(), narration.state.value.point?.contentPoint())
        assertEquals(1, presentations)
        narration.pause()
    }

    @Test fun `queue preserves its order and minutes stop at the first whole sentence beyond the target`() = runTest {
        val reading = ReadingSessions(MemorySessionStore(), PrivateDocuments(temporary.newFolder()), TestEpubReader())
        reading.import("book", "book.epub") { ByteArrayInputStream("book".toByteArray()) }
        val session = (reading.open("book") as OpenResult.Opened).session
        val encoder = FixtureEncoder(temporary.newFile().apply { writeText("opus") }, 40000)
        val preparation = PreparedAudioSessions(reading, ControlledSpeech(temporary.newFile()), encoder,
            MemoryPreparedAudioStore(), PackedAudioFiles(temporary.newFolder()), backgroundScope)
        val first = preparation.prepare(session, LocalVoice.ALEX, PreparationSelection.Minutes(1))
        val second = preparation.prepare(session, LocalVoice.DORA, PreparationSelection.Chapter("chapter.xhtml"))
        awaitCondition { preparation.state.value.jobs.all { it.status == PreparationStatus.COMPLETE } }
        val jobs = preparation.state.value.jobs
        assertEquals(listOf(first, second), jobs.map { it.id })
        assertEquals(80000L, jobs.first().durationMs)
        assertNotNull(preparation.audio(session, session.content.sentences.last(), LocalVoice.DORA))
    }

    @Test fun `failed commit and an unconfirmed file tail preserve earlier audio for explicit resume`() = runTest {
        val reading = ReadingSessions(MemorySessionStore(), PrivateDocuments(temporary.newFolder()), TestEpubReader())
        reading.import("book", "book.epub") { ByteArrayInputStream("book".toByteArray()) }
        val session = (reading.open("book") as OpenResult.Opened).session
        val store = MemoryPreparedAudioStore().apply { failAfter = 1 }
        val folder = temporary.newFolder()
        val files = PackedAudioFiles(folder)
        val speech = ControlledSpeech(temporary.newFile())
        val encoder = FixtureEncoder(temporary.newFile().apply { writeText("1234567890") })
        val preparation = PreparedAudioSessions(reading, speech, encoder, store, files, backgroundScope)
        val id = preparation.prepare(session, LocalVoice.ALEX, PreparationSelection.Book)
        awaitCondition { preparation.state.value.jobs.single().status == PreparationStatus.FAILED }
        assertEquals(1, preparation.state.value.jobs.single().nextIndex)
        assertNotNull(preparation.audio(session, session.content.sentences.first(), LocalVoice.ALEX))
        assertNull(preparation.audio(session, session.content.sentences.last(), LocalVoice.ALEX))
        val reopened = PreparedAudioSessions(reading, speech, encoder, store, files, backgroundScope)
        reopened.restore()
        assertEquals(10L, folder.listFiles()!!.single().length())
        store.failAfter = Int.MAX_VALUE
        reopened.resume(id)
        awaitCondition { reopened.state.value.jobs.single().status == PreparationStatus.COMPLETE }
        assertEquals(20L, folder.listFiles()!!.single().length())
        assertEquals(session.point, (reading.open("book") as OpenResult.Opened).session.point)
    }

    @Test fun `corrupt bytes and another engine voice or edition cannot be reused as prepared audio`() = runTest {
        val reading = ReadingSessions(MemorySessionStore(), PrivateDocuments(temporary.newFolder()), TestEpubReader())
        reading.import("book", "book.epub") { ByteArrayInputStream("book".toByteArray()) }
        val session = (reading.open("book") as OpenResult.Opened).session
        val speech = ControlledSpeech(temporary.newFile())
        val store = MemoryPreparedAudioStore()
        val folder = temporary.newFolder()
        val files = PackedAudioFiles(folder)
        val encoder = FixtureEncoder(temporary.newFile().apply { writeText("opus") })
        val preparation = PreparedAudioSessions(reading, speech, encoder, store, files, backgroundScope)
        preparation.prepare(session, LocalVoice.ALEX, PreparationSelection.Book)
        awaitCondition { preparation.state.value.jobs.single().status == PreparationStatus.COMPLETE }
        val sentence = session.content.sentences.first()
        val otherEngine = PreparedAudioSessions(reading, ControlledSpeech(temporary.newFile(), "other-engine"),
            encoder, store, files, backgroundScope)
        assertNull(otherEngine.audio(session, sentence, LocalVoice.ALEX))
        assertNull(preparation.audio(session, sentence, LocalVoice.SANTA))
        reading.import("book", "new.epub") { ByteArrayInputStream("new edition".toByteArray()) }
        val edition = (reading.open("book", true) as OpenResult.Opened).session
        assertNull(preparation.audio(edition, sentence, LocalVoice.ALEX))
        folder.listFiles()!!.single().writeText("corrupt")
        assertNull(preparation.audio(session, sentence, LocalVoice.ALEX))
        assertEquals(edition.point, (reading.open("book") as OpenResult.Opened).session.point)
    }

    @Test fun `missing prepared audio never starts synthesis or silently reduces speed`() = runTest {
        val reading = ReadingSessions(MemorySessionStore(), PrivateDocuments(temporary.newFolder()), TestEpubReader())
        reading.import("book", "book.epub") { ByteArrayInputStream("book".toByteArray()) }
        val session = (reading.open("book") as OpenResult.Opened).session
        val speech = ControlledSpeech(temporary.newFile()).apply { available = false }
        val player = ControlledSentencePlayer()
        val preparation = PreparedAudioSessions(reading, speech, FixtureEncoder(temporary.newFile()),
            MemoryPreparedAudioStore(), PackedAudioFiles(temporary.newFolder()), backgroundScope)
        val narration = NarrationSessions(reading, speech, player, backgroundScope, preparation)
        narration.playPrepared(session, LocalVoice.ALEX, 2.0f)
        runCurrent()
        assertFalse(narration.state.value.active)
        assertEquals(2.0f, narration.state.value.speed)
        assertEquals(-1L, player.startedAt)
        assertTrue(narration.state.value.message!!.contains("Prepare mais"))
        assertTrue(speech.requests.isEmpty())
    }

    @Test fun `a request arriving as the queue finishes starts without another user action`() = runTest {
        val reading = ReadingSessions(MemorySessionStore(), PrivateDocuments(temporary.newFolder()), TestEpubReader())
        reading.import("book", "book.epub") { ByteArrayInputStream("book".toByteArray()) }
        val session = (reading.open("book") as OpenResult.Opened).session
        val database = MemoryPreparedAudioStore()
        val idle = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val store = object : PreparedAudioStore by database {
            var completedReads = 0
            override suspend fun jobs(): List<PreparationJob> {
                val jobs = database.jobs()
                if (jobs.isNotEmpty() && jobs.all { it.status == PreparationStatus.COMPLETE } && ++completedReads == 2) {
                    idle.complete(Unit); release.await()
                }
                return jobs
            }
        }
        val preparation = PreparedAudioSessions(reading, ControlledSpeech(temporary.newFile()),
            FixtureEncoder(temporary.newFile().apply { writeText("opus") }), store,
            PackedAudioFiles(temporary.newFolder()), backgroundScope)
        preparation.prepare(session, LocalVoice.ALEX, PreparationSelection.Book)
        awaitCondition { idle.isCompleted }
        val next = preparation.prepare(session, LocalVoice.DORA, PreparationSelection.Book)
        release.complete(Unit)
        awaitCondition { preparation.state.value.jobs.first { it.id == next }.status == PreparationStatus.COMPLETE }
    }

    @Test fun `failure to save the speed preference warns without crashing or losing the media point`() = runTest {
        val reading = ReadingSessions(MemorySessionStore(), PrivateDocuments(temporary.newFolder()), TestEpubReader())
        reading.import("book", "book.epub") { ByteArrayInputStream("book".toByteArray()) }
        val session = (reading.open("book") as OpenResult.Opened).session
        val store = MemoryPreparedAudioStore()
        val speech = ControlledSpeech(temporary.newFile())
        val preparation = PreparedAudioSessions(reading, speech, FixtureEncoder(temporary.newFile().apply { writeText("opus") }),
            store, PackedAudioFiles(temporary.newFolder()), backgroundScope)
        preparation.prepare(session, LocalVoice.ALEX, PreparationSelection.Book)
        awaitCondition { preparation.state.value.jobs.single().status == PreparationStatus.COMPLETE }
        val player = ControlledSentencePlayer()
        val narration = NarrationSessions(reading, speech, player, backgroundScope, preparation)
        narration.playPrepared(session, LocalVoice.ALEX)
        awaitCondition { player.startedAt == 0L }
        player.current = PlayerPosition(420, audible = true)
        store.failSpeed = true
        narration.changeSpeed(2.0f)
        assertTrue(narration.state.value.message!!.contains("Libere espaço"))
        assertEquals(2.0f, player.speed)
        narration.pause()
        assertEquals(420L, (reading.open("book") as OpenResult.Opened).session.point.mediaOffsetMs)
    }

    @Test fun `current chapter respects toc anchors within the same XHTML without preparing its neighbours`() = runTest {
        verifyAnchoredChapter(false)
    }

    @Test fun `EPUB2 NCX chapters in one XHTML prepare only the current chapter`() = runTest {
        verifyAnchoredChapter(true)
    }

    private suspend fun TestScope.verifyAnchoredChapter(ncx: Boolean) {
        val bytes = ByteArrayOutputStream()
        ZipOutputStream(bytes).use { output ->
            ZipFile("src/androidTest/assets/epub/corpus-1.epub").use { input ->
                for (entry in input.entries()) {
                    output.putNextEntry(ZipEntry(entry.name))
                    val original = input.getInputStream(entry).use { it.readBytes() }
                    val replacement = when (entry.name) {
                        "OPS/one.xhtml" -> """<html><head><title>História</title></head><body><p id="first">Primeiro capítulo.</p><p id="second">Segundo capítulo.</p><p>Continuação do segundo.</p><p id="third">Terceiro capítulo.</p></body></html>"""
                        "OPS/nav.xhtml" -> """<html xmlns:epub="http://www.idpf.org/2007/ops"><body><nav epub:type="toc"><ol><li><a href="one.xhtml#first">Um</a></li><li><a href="one.xhtml#second">Dois</a></li><li><a href="one.xhtml#third">Três</a></li></ol></nav></body></html>"""
                            .takeUnless { ncx } ?: "<html><body><nav>Sumário NCX</nav></body></html>"
                        "OPS/book.opf" -> if (ncx) original.toString(Charsets.UTF_8)
                            .replace("version=\"3.0\"", "version=\"2.0\"")
                            .replace(" properties=\"nav\"", "")
                            .replace("</manifest>", "<item id=\"ncx\" href=\"toc.ncx\" media-type=\"application/x-dtbncx+xml\"/></manifest>")
                            .replace("<spine>", "<spine toc=\"ncx\">") else null
                        else -> null
                    }
                    output.write(replacement?.toByteArray(Charsets.UTF_8) ?: original)
                    output.closeEntry()
                }
                if (ncx) {
                    output.putNextEntry(ZipEntry("OPS/toc.ncx"))
                    output.write("""<ncx xmlns="http://www.daisy.org/z3986/2005/ncx/" version="2005-1"><navMap><navPoint id="one"><navLabel><text>Um</text></navLabel><content src="one.xhtml#first"/></navPoint><navPoint id="two"><navLabel><text>Dois</text></navLabel><content src="one.xhtml#second"/></navPoint><navPoint id="three"><navLabel><text>Três</text></navLabel><content src="one.xhtml#third"/></navPoint></navMap></ncx>""".toByteArray(Charsets.UTF_8))
                    output.closeEntry()
                }
            }
        }
        val reading = ReadingSessions(MemorySessionStore(), PrivateDocuments(temporary.newFolder()), EpubIndex())
        assertTrue(reading.import("book", "chapters.epub") { bytes.toByteArray().inputStream() } is ImportResult.Imported)
        val opened = (reading.open("book") as OpenResult.Opened).session
        val selected = opened.content.sentences.first { it.text == "Segundo capítulo." }
        val session = opened.copy(point = selected.point())
        val preparation = PreparedAudioSessions(reading, ControlledSpeech(temporary.newFile()),
            FixtureEncoder(temporary.newFile().apply { writeText("opus") }), MemoryPreparedAudioStore(),
            PackedAudioFiles(temporary.newFolder()), backgroundScope)
        preparation.prepare(session, LocalVoice.ALEX, PreparationSelection.Chapter(selected.source))
        awaitCondition { preparation.state.value.jobs.single().status == PreparationStatus.COMPLETE }
        assertEquals(2000L, preparation.state.value.jobs.single().durationMs)
        for (sentence in opened.content.sentences) {
            val audio = preparation.audio(session, sentence, LocalVoice.ALEX)
            if (sentence.text in listOf("Segundo capítulo.", "Continuação do segundo.")) assertNotNull(audio)
            else assertNull(audio)
        }
    }
}

internal class FixtureEncoder(val file: File, private val durationMs: Long = 1000) : PreparedAudioEncoder {
    var afterFirst: CompletableDeferred<Unit>? = null
    private var count = 0
    override suspend fun encode(wav: File): EncodedAudio {
        if (count++ > 0) afterFirst?.await()
        return EncodedAudio(file, durationMs)
    }
}

internal class MemoryPreparedAudioStore : PreparedAudioStore {
    private val queue = linkedMapOf<String, PreparationJob>()
    private val audio = mutableMapOf<String, CachedAudio>()
    var failAfter = Int.MAX_VALUE
    var failSpeed = false
    private var preferredSpeed = 1.15f
    override suspend fun jobs() = queue.values.toList()
    override suspend fun save(job: PreparationJob) { queue[job.id] = job }
    override suspend fun segment(id: String) = audio[id]
    override suspend fun segments(pack: String) = audio.values.filter { it.pack == pack }
    override suspend fun commit(job: PreparationJob, segment: CachedAudio?) {
        check(job.nextIndex <= failAfter) { "Falta espaço. Retome o preparo depois de liberar espaço." }
        segment?.let { audio[it.id] = it }; save(job)
    }
    override suspend fun speed() = preferredSpeed
    override suspend fun speed(value: Float) { check(!failSpeed) { "full" }; preferredSpeed = value }
}
