package br.com.voxlibris

import android.content.Intent
import android.graphics.Bitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import br.com.voxlibris.catalog.*
import br.com.voxlibris.data.*
import br.com.voxlibris.reader.*
import br.com.voxlibris.ui.ReaderViewModel
import br.com.voxlibris.voice.LocalVoice
import java.io.File
import java.util.UUID
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test

/** Real PDF.js/Room/Opus/Media3/Compose. Default audio is synthetic, never a listening acceptance. */
class PdfNarrationUiTest {
    @get:Rule val compose = createEmptyComposeRule()
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext

    @Test fun preparedPdfHighlightsOneOccurrenceAndKeepsMediaPointAcrossAppearanceNotesAndReopen() {
        val database = CatalogDatabase.open(context)
        // Preparation/reader restore own the app-wide queue. Never let this synthetic
        // integration fixture process or recover another book's preparation.
        val emptyQueue = runBlocking { database.preparedAudioDao().jobs().isEmpty() }
        if (!emptyQueue) database.close()
        assumeTrue("Run the synthetic UI test on an emulator/test install with no existing preparation jobs", emptyQueue)
        val documents = PrivateDocuments(File(context.filesDir, "documents"))
        val reading = ReadingSessions(RoomSessionStore(database), documents, PdfIndex(AndroidPdfExtractor(context)))
        val selection = FileVoiceSelection(File(context.filesDir, "settings/local-voice"))
        val originalVoice = runBlocking { selection.read() }
        val originalSpeed = runBlocking { RoomPreparedAudioStore(database).speed() }
        val settings = runBlocking { database.catalogDao().settings() ?: SettingsRow() }
        val appearance = runBlocking { database.sessionDao().appearance() ?: ReaderAppearanceRow() }
        val root = File(context.cacheDir, "pdf-ui-${UUID.randomUUID()}").apply { mkdirs() }
        val resources = FileVoiceResources(File(context.filesDir, "voice-resources"),
            VoiceBundle.kokoro(context.assets.open("voices/kokoro-v1.0.tsv")), VoiceDownload::open)
        val native = SherpaSentenceSpeech(resources, File(root, "native"))
        val waveform = WaveFixtureSpeech(File(root, "fixture.wav"), seconds = 12)
        // This controlled synthesis boundary seeds a unique test document only. It never
        // replaces audio belonging to an existing document or claims to be Kokoro output.
        val fixture = object : SentenceSpeech by waveform { override val configuration = native.configuration }
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val preparation = PreparedAudioSessions(reading, fixture, AndroidOpusEncoder(File(root, "temporary")),
            RoomPreparedAudioStore(database), PackedAudioFiles(File(context.filesDir, "audio/prepared")), scope)
        val book = runBlocking {
            val saved = Catalog(RoomBookStore(database)).save(BookDraft(title = "QA PDF #40 ${UUID.randomUUID()}")) as SaveResult.Saved
            val bytes = instrumentation.context.assets.open("pdf/one-column.pdf").use { it.readBytes() } +
                "\n% QA ${UUID.randomUUID()}\n".toByteArray()
            check(reading.import(saved.book.id, "qa.pdf") { bytes.inputStream() } is ImportResult.Imported)
            selection.write(LocalVoice.ALEX)
            database.catalogDao().settings(SettingsRow(night = false))
            database.sessionDao().appearance(ReaderAppearanceRow(fontScale = 1.3))
            RoomPreparedAudioStore(database).speed(1.15f)
            saved.book
        }
        var scenario: ActivityScenario<ReaderActivity>? = null
        var model: ReaderViewModel? = null
        fun point() = runBlocking { (reading.open(book.id) as OpenResult.Opened).session.point }
        fun paused() = !model!!.narrationState.value.active && !model!!.narrationState.value.stopping
        fun launch() {
            scenario = ActivityScenario.launch(Intent(context, ReaderActivity::class.java).putExtra("bookId", book.id))
            scenario!!.onActivity { model = ViewModelProvider(it)[ReaderViewModel::class.java] }
            compose.waitUntil(20000) { model!!.state.value.session != null || model!!.state.value.error != null }
            assertNull(model!!.state.value.error)
        }
        fun play() {
            compose.onNodeWithText("Ouvir preparado").performClick()
            compose.waitUntil(20000) { model!!.narrationState.value.audible != null || model!!.narrationState.value.message != null }
            assertNotNull(model!!.narrationState.value.message, model!!.narrationState.value.audible)
        }
        fun capture(label: String) {
            val output = File(context.getExternalFilesDir(null), "qa/pdf-narration").apply { mkdirs() }
            instrumentation.uiAutomation.takeScreenshot().let { bitmap ->
                File(output, "$label.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
                bitmap.recycle()
            }
        }
        try {
            val session = runBlocking { (reading.open(book.id) as OpenResult.Opened).session }
            val selected = session.content.sentences.filter { it.text == "A mesma frase." }[1].point()
            runBlocking {
                val id = preparation.prepare(session, LocalVoice.ALEX, PreparationSelection.Book)
                withTimeout(60000) { preparation.state.first { it.jobs.any { job -> job.id == id && job.status == PreparationStatus.COMPLETE } } }
                preparation.cancel()
            }
            assertTrue(runBlocking { reading.checkpoint(session, selected) })
            launch()
            compose.onNodeWithText("Ouvir PDF").assertIsDisplayed()
            play()
            compose.onAllNodes(isSelected()).assertCountEquals(1)
            compose.onNode(isSelected()).assertTextEquals("A mesma frase.")
            assertEquals(selected, model!!.narrationState.value.audible!!.contentPoint())
            capture("synthetic-paper")
            compose.onNodeWithText("Noturno").performClick()
            compose.onNodeWithContentDescription("Aumentar fonte").performClick()
            compose.waitUntil(10000) { model!!.state.value.night && model!!.state.value.font > 1.3 }
            compose.onAllNodes(isSelected()).assertCountEquals(1)
            capture("synthetic-night")
            compose.onNodeWithText("Pausar").performClick()
            compose.waitUntil(10000) { paused() }
            val partial = point()
            assertEquals(selected, partial.contentPoint())
            assertTrue(partial.mediaOffsetMs > 0)
            scenario!!.close(); scenario = null
            launch()
            assertEquals(partial, point())
            assertFalse(model!!.narrationState.value.active)
            play()
            for (speed in listOf(1.5f, 2.0f)) {
                scenario!!.onActivity { model!!.narratePrepared(speed) }
                compose.waitUntil(10000) { model!!.narrationState.value.speed == speed }
                assertEquals(selected, model!!.narrationState.value.audible!!.contentPoint())
            }
            compose.onNodeWithText("Pausar").performClick()
            compose.waitUntil(10000) { paused() }
            assertTrue(point().mediaOffsetMs >= partial.mediaOffsetMs)
            play()
            compose.waitUntil(20000) { model!!.narrationState.value.audible?.source == "pdf:3" }
            compose.onNode(isSelected()).assertTextEquals("Fim do corpus.")
            // Both page buttons must pause active audio before changing the displayed page.
            compose.onNodeWithText("Página anterior").performClick()
            compose.waitUntil(10000) { paused() && model!!.state.value.session!!.point.source == "pdf:2" }
            compose.onAllNodes(isSelected()).assertCountEquals(0)
            assertNull(model!!.narrationState.value.message)
            play()
            compose.onNodeWithText("Próxima página").performClick()
            compose.waitUntil(10000) { paused() && model!!.state.value.session!!.point.source == "pdf:3" }
            compose.onAllNodes(isSelected()).assertCountEquals(0)
            assertNull(model!!.narrationState.value.message)
            // Notes on page 1 remain on demand and do not replace the narrative point.
            compose.onNodeWithText("Página anterior").performClick()
            compose.waitUntil(10000) { model!!.state.value.session!!.point.source == "pdf:2" }
            compose.onNodeWithText("Página anterior").performClick()
            compose.waitUntil(10000) { model!!.state.value.session!!.point.source == "pdf:1" }
            val beforeNote = point()
            compose.onNodeWithText("Notas desta página").performClick()
            compose.onNodeWithText("Nota sob demanda.").assertIsDisplayed()
            compose.onNodeWithText("Voltar à narrativa").performClick()
            assertEquals(beforeNote, point())
        } finally {
            runBlocking { withContext(Dispatchers.Main) { model?.flush() }; preparation.cancel() }
            scenario?.close(); scope.cancel()
            runBlocking {
                selection.write(originalVoice)
                RoomPreparedAudioStore(database).speed(originalSpeed)
                database.catalogDao().settings(settings)
                database.sessionDao().appearance(appearance)
                database.preparedAudioDao().jobs().filter { it.bookId == book.id }.forEach { job ->
                    database.openHelper.writableDatabase.execSQL("DELETE FROM prepared_segments WHERE pack = ?", arrayOf(job.id))
                    File(context.filesDir, "audio/prepared/${job.id}.pack").delete()
                }
                val document = reading.documents().firstOrNull { it.bookId == book.id }
                database.openHelper.writableDatabase.execSQL("DELETE FROM books WHERE id = ?", arrayOf(book.id))
                document?.let { documents.file(it.sha256, it.format).delete() }
            }
            database.close(); root.deleteRecursively()
        }
    }
}
