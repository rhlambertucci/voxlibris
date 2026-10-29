package br.com.voxlibris.reader

import br.com.voxlibris.voice.LocalVoice
import java.io.ByteArrayInputStream
import java.io.File
import java.util.zip.ZipFile
import org.jsoup.Jsoup
import kotlinx.coroutines.test.*
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class NarrationSessionsTest {
    @get:Rule val temporary = TemporaryFolder()

    @Test fun `pause during checkpoint after presentation never starts audio`() =
        checkCheckpointAfterPresentation(fail = false)

    @Test fun `failed checkpoint after presentation never starts audio`() =
        checkCheckpointAfterPresentation(fail = true)

    private fun checkCheckpointAfterPresentation(fail: Boolean) = runTest {
        val memory = MemorySessionStore()
        var presented = false
        val saving = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val store = object : SessionStore by memory {
            override suspend fun save(bookId: String, sha256: String, point: ReadingPoint) {
                if (presented) {
                    saving.complete(Unit)
                    release.await()
                    if (fail) error("QA46 checkpoint failed")
                }
                memory.save(bookId, sha256, point)
            }
        }
        val sessions = ReadingSessions(store, PrivateDocuments(temporary.newFolder()), TestEpubReader())
        sessions.import("book", "book.epub") { ByteArrayInputStream("book".toByteArray()) }
        val session = (sessions.open("book") as OpenResult.Opened).session
        val player = ControlledSentencePlayer()
        val narration = NarrationSessions(sessions, ControlledSpeech(temporary.newFile()), player, backgroundScope,
            present = { presented = true })
        narration.play(session, LocalVoice.DORA, 1.0f)
        runCurrent()
        assertTrue(saving.isCompleted)
        assertTrue(narration.state.value.active)
        assertTrue(narration.state.value.preparing)
        assertNull(narration.state.value.audible)
        assertEquals(-1L, player.startedAt)
        if (fail) { release.complete(Unit); runCurrent() } else narration.pause()
        assertFalse(narration.state.value.active)
        assertFalse(narration.state.value.preparing)
        assertFalse(narration.state.value.stopping)
        assertNull(narration.state.value.audible)
        assertEquals(-1L, player.startedAt)
        if (fail) assertNotNull(narration.state.value.message)
        presented = false
        assertEquals(session.point, (sessions.open("book") as OpenResult.Opened).session.point)
        narration.leave()
    }

    @Test fun `audible sentence is published without waiting for slow position persistence`() = runTest {
        val memory = MemorySessionStore()
        val saving = CompletableDeferred<Unit>()
        val saved = CompletableDeferred<Unit>()
        val store = object : SessionStore by memory {
            override suspend fun save(bookId: String, sha256: String, point: ReadingPoint) {
                if (point.mediaOffsetMs > 0) {
                    saving.complete(Unit)
                    saved.await()
                }
                memory.save(bookId, sha256, point)
            }
        }
        val sessions = ReadingSessions(store, PrivateDocuments(temporary.newFolder()), TestEpubReader())
        sessions.import("book", "book.epub") { ByteArrayInputStream("book".toByteArray()) }
        val session = (sessions.open("book") as OpenResult.Opened).session
        val player = ControlledSentencePlayer()
        val narration = NarrationSessions(sessions, ControlledSpeech(temporary.newFile()), player, backgroundScope)
        narration.play(session, LocalVoice.DORA, 1.0f)
        runCurrent()
        player.current = PlayerPosition(600, audible = true)
        advanceTimeBy(200)
        runCurrent()
        assertTrue(saving.isCompleted)
        assertEquals(session.point.contentPoint(), narration.state.value.audible?.contentPoint())
        assertEquals(600L, narration.state.value.audible!!.mediaOffsetMs)
        assertEquals(0L, narration.state.value.point!!.mediaOffsetMs)
        saved.complete(Unit)
        runCurrent()
        assertEquals(600L, narration.state.value.point!!.mediaOffsetMs)
        narration.pause()
    }

    @Test fun `pause and reopen resume the repeated occurrence at the player media offset`() = runTest {
        val sessions = ReadingSessions(MemorySessionStore(), PrivateDocuments(temporary.newFolder()), TestEpubReader())
        sessions.import("book", "book.epub") { ByteArrayInputStream("book".toByteArray()) }
        val session = (sessions.open("book") as OpenResult.Opened).session
        val repeated = session.content.sentences.last().point()
        sessions.checkpoint(session, repeated)
        val reopened = (sessions.open("book") as OpenResult.Opened).session
        val player = ControlledSentencePlayer()
        val narration = NarrationSessions(sessions, ControlledSpeech(temporary.newFile()), player, backgroundScope)
        narration.play(reopened, LocalVoice.ALEX, 0.9f)
        runCurrent()
        player.current = PlayerPosition(1730, audible = true)
        advanceTimeBy(250); runCurrent()
        narration.pause()
        val saved = (sessions.open("book") as OpenResult.Opened).session
        assertEquals(repeated.contentPoint(), saved.point.contentPoint())
        assertEquals(1730L, saved.point.mediaOffsetMs)
        assertTrue(saved.point.mediaId.isNotBlank())
        narration.play(saved, LocalVoice.ALEX, 1.0f)
        runCurrent()
        assertEquals(1730L, player.startedAt)
        assertEquals(1.0f, player.speed)
        narration.pause()
    }

    @Test fun `audible sentences follow corpus order across inline nodes repeated phrases and chapters`() = runTest {
        val sessions = ReadingSessions(MemorySessionStore(), PrivateDocuments(temporary.newFolder()), EpubIndex())
        sessions.import("book", "corpus.epub") { File("src/androidTest/assets/epub/corpus-1.epub").inputStream() }
        val session = (sessions.open("book") as OpenResult.Opened).session
        val player = ControlledSentencePlayer()
        val speech = ControlledSpeech(temporary.newFile())
        val narration = NarrationSessions(sessions, speech, player, backgroundScope)
        narration.play(session, LocalVoice.ALEX, 1.0f); runCurrent()
        val heard = mutableListOf<ReadingPoint>()
        repeat(session.content.sentences.size) {
            if (narration.state.value.active) {
                player.current = PlayerPosition(500, audible = true)
                advanceTimeBy(200); runCurrent()
                narration.state.value.audible?.let(heard::add)
                player.current = PlayerPosition(2000, ended = true)
                advanceTimeBy(200); runCurrent()
            }
        }
        val expected = session.content.sentences.dropWhile { it.point() != session.point.contentPoint() }
        assertEquals(expected.map { it.point() }, heard.map { it.contentPoint() })
        assertTrue(expected.any { it.text == "Um trecho inline continua." })
        assertTrue(heard.any { it.source == "OPS/two.xhtml" })
        assertFalse(narration.state.value.active)
        assertFalse(speech.requests.any { "Conteúdo da nota" in it.sentence.text })
        narration.pause()
    }

    @Test fun `unsupported speed pauses at the reported media time and offers explicit immediate options`() = runTest {
        val sessions = ReadingSessions(MemorySessionStore(), PrivateDocuments(temporary.newFolder()), TestEpubReader())
        sessions.import("book", "book.epub") { ByteArrayInputStream("book".toByteArray()) }
        val original = (sessions.open("book") as OpenResult.Opened).session
        val player = ControlledSentencePlayer()
        val narration = NarrationSessions(sessions, ControlledSpeech(temporary.newFile()), player, backgroundScope)
        narration.play(original, LocalVoice.ALEX, 1.0f); runCurrent()
        player.current = PlayerPosition(2400, audible = true)
        narration.play(original, LocalVoice.ALEX, 1.5f); runCurrent()
        assertFalse(narration.state.value.active)
        assertEquals(2400L, (sessions.open("book") as OpenResult.Opened).session.point.mediaOffsetMs)
        assertEquals(1.0f, player.speed)
        assertTrue(narration.state.value.message!!.contains("0,9× ou 1,0×"))
    }

    @Test fun `missing voice fails narration while visual navigation notes and appearance preserve the point`() = runTest {
        val sessions = ReadingSessions(MemorySessionStore(), PrivateDocuments(temporary.newFolder()), TestEpubReader())
        sessions.import("book", "book.epub") { ByteArrayInputStream("book".toByteArray()) }
        val session = (sessions.open("book") as OpenResult.Opened).session
        val speech = ControlledSpeech(temporary.newFile()).apply { available = false }
        val narration = NarrationSessions(sessions, speech, ControlledSentencePlayer(), backgroundScope)
        narration.play(session, LocalVoice.ALEX, 1.0f); runCurrent()
        assertFalse(narration.state.value.active)
        assertTrue(narration.state.value.message!!.contains("leitura visual"))
        val visual = session.content.sentences.last().point()
        assertTrue(narration.navigate(session, visual))
        assertFalse(sessions.checkpoint(session, session.point, PositionOrigin.NOTE))
        assertFalse(sessions.checkpoint(session, session.point, PositionOrigin.APPEARANCE))
        assertEquals(visual, (sessions.open("book") as OpenResult.Opened).session.point)
        narration.leave()
    }

    @Test fun `changed voice cannot silently apply an incompatible partial offset`() = runTest {
        val sessions = ReadingSessions(MemorySessionStore(), PrivateDocuments(temporary.newFolder()), TestEpubReader())
        sessions.import("book", "book.epub") { ByteArrayInputStream("book".toByteArray()) }
        val session = (sessions.open("book") as OpenResult.Opened).session
        val player = ControlledSentencePlayer()
        val narration = NarrationSessions(sessions, ControlledSpeech(temporary.newFile()), player, backgroundScope)
        narration.play(session, LocalVoice.ALEX, 1.0f); runCurrent()
        player.current = PlayerPosition(987, audible = true)
        narration.pause()
        val saved = (sessions.open("book") as OpenResult.Opened).session
        narration.play(saved, LocalVoice.DORA, 1.0f); runCurrent()
        assertTrue(narration.state.value.message!!.contains("configuração mudou"))
        assertEquals(saved.point, (sessions.open("book") as OpenResult.Opened).session.point)
        // Explicitly choosing a visual sentence authorizes restarting that sentence in the new voice.
        assertTrue(narration.navigate(saved, saved.point.contentPoint()))
        narration.play(saved.copy(point = saved.point.contentPoint()), LocalVoice.DORA, 0.9f); runCurrent()
        assertTrue(narration.state.value.active)
        assertEquals(0L, player.startedAt)
        narration.pause()
    }

    @Test fun `audio interruption never advances to the next sentence or restarts by itself`() = runTest {
        val sessions = ReadingSessions(MemorySessionStore(), PrivateDocuments(temporary.newFolder()), TestEpubReader())
        sessions.import("book", "book.epub") { ByteArrayInputStream("book".toByteArray()) }
        val session = (sessions.open("book") as OpenResult.Opened).session
        val player = ControlledSentencePlayer()
        val narration = NarrationSessions(sessions, ControlledSpeech(temporary.newFile()), player, backgroundScope)
        narration.play(session, LocalVoice.ALEX, 0.9f); runCurrent()
        player.current = PlayerPosition(1210, interrupted = true)
        advanceTimeBy(200); runCurrent()
        assertFalse(narration.state.value.active)
        val saved = (sessions.open("book") as OpenResult.Opened).session.point
        assertEquals(session.point.contentPoint(), saved.contentPoint())
        assertEquals(1210L, saved.mediaOffsetMs)
        advanceTimeBy(2000); runCurrent()
        assertEquals(saved, (sessions.open("book") as OpenResult.Opened).session.point)
        narration.leave()
    }

    @Test fun `leaving the reader pauses immediate narration at the media offset and asks for prepared audio`() = runTest {
        val sessions = ReadingSessions(MemorySessionStore(), PrivateDocuments(temporary.newFolder()), TestEpubReader())
        sessions.import("book", "book.epub") { ByteArrayInputStream("book".toByteArray()) }
        val session = (sessions.open("book") as OpenResult.Opened).session
        val player = ControlledSentencePlayer()
        val speech = ControlledSpeech(temporary.newFile())
        val narration = NarrationSessions(sessions, speech, player, backgroundScope)
        narration.play(session, LocalVoice.ALEX, 0.9f); runCurrent()
        player.current = PlayerPosition(1450, audible = true)
        advanceTimeBy(250); runCurrent()
        narration.background()
        assertFalse(narration.state.value.active)
        assertTrue(player.pauses > 0)
        assertTrue(narration.state.value.message!!.contains("Prepare áudio"))
        val saved = (sessions.open("book") as OpenResult.Opened).session.point
        assertEquals(session.point.contentPoint(), saved.contentPoint())
        assertEquals(1450L, saved.mediaOffsetMs)
        val requests = speech.requests.size
        narration.play((sessions.open("book") as OpenResult.Opened).session, LocalVoice.ALEX, 0.9f)
        runCurrent()
        assertFalse(narration.state.value.active)
        assertEquals(requests, speech.requests.size)
        advanceTimeBy(2000); runCurrent()
        assertEquals(1450L, (sessions.open("book") as OpenResult.Opened).session.point.mediaOffsetMs)
        narration.foreground()
        narration.play((sessions.open("book") as OpenResult.Opened).session, LocalVoice.ALEX, 0.9f)
        runCurrent()
        assertTrue(narration.state.value.active)
        assertEquals(1450L, player.startedAt)
        narration.leave()
    }

    @Test fun `replacing a document while synthesis runs must not start its obsolete audio`() = runTest {
        val sessions = ReadingSessions(MemorySessionStore(), PrivateDocuments(temporary.newFolder()), TestEpubReader())
        sessions.import("book", "one.epub") { ByteArrayInputStream("one".toByteArray()) }
        val old = (sessions.open("book") as OpenResult.Opened).session
        val player = ControlledSentencePlayer()
        val gate = CompletableDeferred<Unit>()
        val speech = ControlledSpeech(temporary.newFile()).apply { waiting = gate }
        val narration = NarrationSessions(sessions, speech, player, backgroundScope)
        narration.play(old, LocalVoice.ALEX, 1.0f); runCurrent()
        sessions.import("book", "two.epub") { ByteArrayInputStream("two".toByteArray()) }
        val current = (sessions.open("book", confirmEdition = true) as OpenResult.Opened).session
        gate.complete(Unit); runCurrent()
        assertEquals(-1L, player.startedAt)
        assertEquals(current.point, (sessions.open("book") as OpenResult.Opened).session.point)
        assertFalse(narration.state.value.active)
        narration.leave()
    }

    @Test fun `public sentence locator spans the original inline nodes rather than a descendant element`() = runTest {
        val sessions = ReadingSessions(MemorySessionStore(), PrivateDocuments(temporary.newFolder()), EpubIndex())
        sessions.import("book", "corpus.epub") { File("src/androidTest/assets/epub/corpus-1.epub").inputStream() }
        val session = (sessions.open("book") as OpenResult.Opened).session
        val sentence = session.content.sentences.first { it.text == "Um trecho inline continua." }
        val raw = ZipFile(session.file).use { zip -> zip.getInputStream(zip.getEntry(sentence.source)).bufferedReader().use { it.readText() } }
        val dom = Jsoup.parse(raw)
        // The authored source places this sentence in the third paragraph, across an em node.
        assertEquals("html:nth-of-type(1) > body:nth-of-type(1) > p:nth-of-type(3)", sentence.selector)
        val target = dom.select("p")[2]
        assertEquals("Um trecho inline continua.", target.wholeText().substring(sentence.start, sentence.end))
    }
}

internal class ControlledSpeech(private val file: File, override val configuration: String = "controlled-canonical-1.0") : SentenceSpeech {
    var available = true
    var waiting: CompletableDeferred<Unit>? = null
    val requests = mutableListOf<AudioSegment>()
    override suspend fun audio(segment: AudioSegment): File {
        check(available) { "Obtenha as vozes em Perfil → Vozes offline para ouvir. A leitura visual continua disponível." }
        requests += segment
        waiting?.await()
        return file
    }
    override suspend fun close() {}
}

internal class ControlledSentencePlayer : SentencePlayer {
    var current = PlayerPosition(0)
    var startedAt = -1L
    var speed = 0f
    var pauses = 0
    override suspend fun play(file: File, offsetMs: Long, speed: Float) {
        startedAt = offsetMs; this.speed = speed; current = PlayerPosition(offsetMs)
    }
    override fun position() = current
    override suspend fun playPrepared(clip: AudioClip, offsetMs: Long, speed: Float) = play(clip.file, offsetMs, speed)
    override fun adjustSpeed(speed: Float) { this.speed = speed }
    override fun pause() { pauses++; current = current.copy(audible = false) }
    override fun release() {}
}
