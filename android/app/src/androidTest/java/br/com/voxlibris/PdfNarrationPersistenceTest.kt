package br.com.voxlibris

import androidx.test.platform.app.InstrumentationRegistry
import br.com.voxlibris.catalog.*
import br.com.voxlibris.data.*
import br.com.voxlibris.reader.*
import br.com.voxlibris.voice.LocalVoice
import java.io.File
import java.util.UUID
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.junit.Assert.*
import org.junit.Test

/** Real PDF.js, private PDFs and Room. Speech/player doubles do not prove audible synchronization. */
class PdfNarrationPersistenceTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext

    @Test fun pdfCorpusNarrationHonorsExtractionBoundariesAndReplacementPreservesBookData() = runBlocking {
        val name = "pdf-narration-corpus-${UUID.randomUUID()}.db"
        val database = CatalogDatabase.open(context, name)
        val root = File(context.filesDir, name).apply { mkdirs() }
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val reading = ReadingSessions(RoomSessionStore(database), PrivateDocuments(File(root, "documents")), PdfIndex(AndroidPdfExtractor(context)))
        val speech = PdfFixtureSpeech(File(root, "audio"))
        val presented = mutableListOf<ReadingPoint>()
        val player = PdfFixturePlayer().apply { finish = true }
        val narration = NarrationSessions(reading, speech, player, scope, present = { presented += it })
        try {
            val book = (Catalog(RoomBookStore(database)).save(BookDraft(title = "Corpus PDF narrado")) as SaveResult.Saved).book
            Ratings(RoomRatingStore(database)).save(book.id, Rating(8.0, comment = "Preservada"))
            for ((file, allowed) in listOf("one-column" to 5, "columns" to 0, "reverse" to 0, "gap" to 1, "blank" to 0)) {
                assertTrue(reading.import(book.id, "$file.pdf") { instrumentation.context.assets.open("pdf/$file.pdf") } is ImportResult.Imported)
                val session = (reading.open(book.id, confirmEdition = true) as OpenResult.Opened).session
                presented.clear(); speech.requests.clear()
                narration.play(session, LocalVoice.ALEX, 1.0f)
                withTimeout(10000) { narration.state.first { !it.active } }
                assertEquals(file, allowed, presented.size)
                assertEquals(file, allowed, speech.requests.size)
                assertFalse(speech.requests.any { "Nota sob demanda" in it.sentence.text })
                if (file == "one-column") assertEquals(listOf("Guarda-chuva.", "Palavra- partida continua.",
                    "A mesma frase.", "A mesma frase.", "Fim do corpus."), speech.requests.map { it.sentence.text })
                else {
                    assertTrue(narration.state.value.message.orEmpty().contains("substitua"))
                    val later = session.content.sentences.last().point()
                    assertTrue(narration.navigate(session, later))
                    narration.play(session.copy(point = later), LocalVoice.ALEX, 1.0f)
                    assertFalse(narration.state.value.active)
                    assertEquals(file, allowed, speech.requests.size)
                }
                assertEquals(book, Catalog(RoomBookStore(database)).book(book.id))
                assertEquals("Preservada", Ratings(RoomRatingStore(database)).current(book.id).comment)
            }
        } finally { narration.leave(); scope.cancel(); database.close(); context.deleteDatabase(name); root.deleteRecursively() }
    }

    @Test fun pdfPartialPlaybackAndRepeatedOccurrenceSurviveRealRoomReopenAndFailedCheckpoint() = runBlocking {
        val name = "pdf-narration-point-${UUID.randomUUID()}.db"
        var database = CatalogDatabase.open(context, name)
        val root = File(context.filesDir, name).apply { mkdirs() }
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        fun reading() = ReadingSessions(RoomSessionStore(database), PrivateDocuments(File(root, "documents")), PdfIndex(AndroidPdfExtractor(context)))
        val player = PdfFixturePlayer()
        var narration = NarrationSessions(reading(), PdfFixtureSpeech(File(root, "audio")), player, scope)
        try {
            val book = (Catalog(RoomBookStore(database)).save(BookDraft(title = "Retomada PDF")) as SaveResult.Saved).book
            reading().import(book.id, "corpus.pdf") { instrumentation.context.assets.open("pdf/one-column.pdf") }
            val session = (reading().open(book.id) as OpenResult.Opened).session
            val second = session.content.sentences.filter { it.text == "A mesma frase." }[1].point()
            assertTrue(narration.navigate(session, second))
            narration.play(session.copy(point = second), LocalVoice.ALEX, 0.9f)
            withTimeout(10000) { narration.state.first { it.audible != null } }
            narration.leave()
            val saved = (reading().open(book.id) as OpenResult.Opened).session.point
            assertEquals(second, saved.contentPoint())
            assertEquals(730L, saved.mediaOffsetMs)
            database.close(); database = CatalogDatabase.open(context, name)
            val reopened = (reading().open(book.id) as OpenResult.Opened).session
            assertEquals(saved, reopened.point)
            assertFalse(reading().checkpoint(reopened, session.point, PositionOrigin.APPEARANCE))
            assertFalse(reading().checkpoint(reopened, session.point, PositionOrigin.NOTE))
            database.openHelper.writableDatabase.execSQL("CREATE TRIGGER fail_pdf_audio BEFORE UPDATE ON reader_points BEGIN SELECT RAISE(ABORT, 'full'); END")
            assertFalse(reading().checkpoint(reopened, session.point))
            database.openHelper.writableDatabase.execSQL("DROP TRIGGER fail_pdf_audio")
            assertEquals(saved, (reading().open(book.id) as OpenResult.Opened).session.point)
            narration = NarrationSessions(reading(), PdfFixtureSpeech(File(root, "audio")), player, scope)
            narration.play(reopened, LocalVoice.ALEX, 1.0f)
            withTimeout(10000) { narration.state.first { it.audible != null } }
            assertEquals(730L, player.startedAt)
            narration.leave()
            assertEquals(ReadingStatus.WANT_TO_READ, Readings(RoomReadingStore(database)).history(book.id).status)
        } finally { narration.leave(); scope.cancel(); database.close(); context.deleteDatabase(name); root.deleteRecursively() }
    }
}

private class PdfFixtureSpeech(private val file: File) : SentenceSpeech {
    override val configuration = "pdf-controlled-base1.0"
    val requests = java.util.Collections.synchronizedList(mutableListOf<AudioSegment>())
    override suspend fun audio(segment: AudioSegment): File { requests += segment; return file }
    override suspend fun close() {}
}

private class PdfFixturePlayer : SentencePlayer {
    var finish = false
    @Volatile var startedAt = -1L
    override suspend fun play(file: File, offsetMs: Long, speed: Float) { startedAt = offsetMs }
    override fun position() = PlayerPosition(730, audible = true, ended = finish)
    override fun pause() {}
    override fun release() {}
}
