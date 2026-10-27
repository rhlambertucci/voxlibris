package br.com.voxlibris

import androidx.test.platform.app.InstrumentationRegistry
import br.com.voxlibris.catalog.*
import br.com.voxlibris.data.*
import br.com.voxlibris.reader.*
import java.io.File
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

/** Run write/read in separate instrumentation processes; the read phase only uses the private copy. */
class EpubProcessPersistenceTest {
    @Test fun privateEpubAndExactNarrativePointSurviveProcessDeath() = runBlocking {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val args = InstrumentationRegistry.getArguments()
        val phase = args.getString("processPhase", "both")
        val name = args.getString("verificationDatabase", "epub-process-${UUID.randomUUID()}.db")!!
        val directory = File(context.filesDir, "$name-documents")
        var database = CatalogDatabase.open(context, name)
        fun sessions() = ReadingSessions(RoomSessionStore(database), PrivateDocuments(directory), ReadiumPublications(context))
        try {
            if (phase != "read") {
                val book = (Catalog(RoomBookStore(database)).save(BookDraft(title = "EPUB entre processos")) as SaveResult.Saved).book
                val original = File(context.cacheDir, "$name-original.epub")
                instrumentation.context.assets.open("epub/corpus-1.epub").use { input -> original.outputStream().use { input.copyTo(it) } }
                assertTrue(sessions().import(book.id, "corpus.epub", original::inputStream) is ImportResult.Imported)
                assertTrue(original.delete())
                val session = (sessions().open(book.id) as OpenResult.Opened).session
                val second = session.content.sentences.filter { it.text == "A mesma frase." }[1]
                val point = second.point().copy(mediaId = "canonical-alex-fixture", mediaOffsetMs = 1730)
                assertTrue(sessions().checkpoint(session, point))
            }
            if (phase == "both") { database.close(); database = CatalogDatabase.open(context, name) }
            if (phase != "write") {
                val book = Catalog(RoomBookStore(database)).books().single()
                val session = (sessions().open(book.id) as OpenResult.Opened).session
                val repeated = session.content.sentences.filter { it.text == "A mesma frase." }
                assertEquals(repeated[1].point().copy(mediaId = "canonical-alex-fixture", mediaOffsetMs = 1730), session.point)
                assertNotEquals(repeated[0].point(), session.point)
                assertTrue(session.file.isFile)
                assertEquals(ReadingStatus.WANT_TO_READ, Readings(RoomReadingStore(database)).history(book.id).status)
                assertTrue(Readings(RoomReadingStore(database)).history(book.id).records.isEmpty())
            }
        } finally {
            database.close()
            if (phase != "write") { context.deleteDatabase(name); directory.deleteRecursively() }
        }
    }
}
