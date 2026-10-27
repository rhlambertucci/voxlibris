package br.com.voxlibris

import androidx.test.platform.app.InstrumentationRegistry
import br.com.voxlibris.catalog.*
import br.com.voxlibris.data.*
import br.com.voxlibris.reader.*
import java.io.File
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class PdfPersistenceTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext

    @Test fun corpusPreservesEveryPageAndMarksOnlyDetectedExtractionLimits() = runBlocking {
        val name = "pdf-corpus-${UUID.randomUUID()}.db"
        val database = CatalogDatabase.open(context, name)
        val directory = File(context.filesDir, name).apply { mkdirs() }
        val sessions = ReadingSessions(RoomSessionStore(database), PrivateDocuments(directory), PdfIndex(AndroidPdfExtractor(context)))
        try {
            val book = (Catalog(RoomBookStore(database)).save(BookDraft(title = "Corpus")) as SaveResult.Saved).book
            for ((file, stop, count) in listOf(Triple("one-column", null, 3), Triple("columns", 1, 1),
                Triple("reverse", 1, 1), Triple("gap", 2, 3), Triple("blank", 1, 1))) {
                assertTrue(file, sessions.import(book.id, "$file.pdf") { instrumentation.context.assets.open("pdf/$file.pdf") } is ImportResult.Imported)
                val session = (sessions.open(book.id, confirmEdition = true) as OpenResult.Opened).session
                assertEquals(file, count, session.content.pdf!!.pages.size)
                assertEquals(file, stop, session.content.pdf!!.narrationStopPage)
                if (file == "one-column") assertFalse(session.content.sentences.any { "Corpus autoral" in it.text })
                if (file == "gap") {
                    assertTrue(session.content.sentences.any { it.source == "pdf:2" })
                    assertFalse(session.canNarrate(session.content.sentences.last().point()))
                }
            }
        } finally { database.close(); context.deleteDatabase(name); directory.deleteRecursively() }
    }

    @Test fun replacementReviewAndDatabaseFailurePreserveThePreviousDocumentAndPoint() = runBlocking {
        val name = "pdf-rollback-${UUID.randomUUID()}.db"
        val database = CatalogDatabase.open(context, name)
        val directory = File(context.filesDir, name).apply { mkdirs() }
        val sessions = ReadingSessions(RoomSessionStore(database), PrivateDocuments(directory),
            BookFileReader(ReadiumPublications(context), PdfIndex(AndroidPdfExtractor(context))))
        suspend fun import(book: String, file: String) = sessions.import(book, file) { instrumentation.context.assets.open(file) }
        try {
            val book = (Catalog(RoomBookStore(database)).save(BookDraft(title = "Substituição")) as SaveResult.Saved).book
            import(book.id, "pdf/one-column.pdf")
            val old = (sessions.open(book.id) as OpenResult.Opened).session
            val point = old.content.sentences.last().point()
            sessions.checkpoint(old, point)
            database.openHelper.writableDatabase.execSQL("CREATE TRIGGER fail_pdf BEFORE UPDATE ON book_documents BEGIN SELECT RAISE(ABORT, 'full'); END")
            assertEquals(ImportResult.Failed, import(book.id, "pdf/gap.pdf"))
            database.openHelper.writableDatabase.execSQL("DROP TRIGGER fail_pdf")
            assertEquals(point, (sessions.open(book.id) as OpenResult.Opened).session.point)
            assertEquals(ImportResult.Failed, sessions.import(book.id, "broken.pdf") { object : java.io.InputStream() {
                override fun read(): Int = throw java.io.IOException("No space")
            } })
            assertEquals(ImportResult.Failed, sessions.import(book.id, "invalid.pdf") { "%PDF-invalid".byteInputStream() })
            assertEquals(point, (sessions.open(book.id) as OpenResult.Opened).session.point)
            import(book.id, "pdf/gap.pdf")
            assertEquals(OpenResult.EditionReviewRequired, sessions.open(book.id))
            val replacement = (sessions.open(book.id, confirmEdition = true) as OpenResult.Opened).session
            assertNotEquals(old.document.sha256, replacement.document.sha256)
            assertFalse(sessions.checkpoint(old, point))
            import(book.id, "pdf/one-column.pdf")
            assertEquals(point, (sessions.open(book.id) as OpenResult.Opened).session.point)
            import(book.id, "epub/corpus-1.epub")
            assertEquals(OpenResult.EditionReviewRequired, sessions.open(book.id))
            assertEquals("EPUB", (sessions.open(book.id, confirmEdition = true) as OpenResult.Opened).session.document.format)
            assertEquals(book, Catalog(RoomBookStore(database)).book(book.id))
        } finally { database.close(); context.deleteDatabase(name); directory.deleteRecursively() }
    }

    @Test fun migrationFromNineRetainsEpubDocumentAndItsExactPoint() = runBlocking {
        val name = "pdf-migration-${UUID.randomUUID()}.db"
        val schema = instrumentation.context.assets.open("br.com.voxlibris.data.CatalogDatabase/9.json")
            .bufferedReader().use { JSONObject(it.readText()).getJSONObject("database") }
        context.openOrCreateDatabase(name, 0, null).use { old ->
            val entities = schema.getJSONArray("entities")
            for (i in 0 until entities.length()) {
                val entity = entities.getJSONObject(i)
                old.execSQL(entity.getString("createSql").replace("\${TABLE_NAME}", entity.getString("tableName")))
                val indices = entity.optJSONArray("indices")
                for (j in 0 until (indices?.length() ?: 0)) old.execSQL(indices!!.getJSONObject(j).getString("createSql")
                    .replace("\${TABLE_NAME}", entity.getString("tableName")))
            }
            val setup = schema.getJSONArray("setupQueries")
            for (i in 0 until setup.length()) old.execSQL(setup.getString(i))
            old.execSQL("INSERT INTO books VALUES ('old', 'EPUB anterior', NULL, '', '', '', '', '', '', NULL, '')")
            old.execSQL("INSERT INTO book_documents VALUES ('old', 'hash', 'old.epub', 42, 0, 1)")
            old.execSQL("INSERT INTO reader_points VALUES ('old', 'hash', 'chapter.xhtml', 3, 2, 'p', 10, 20, 'locator', 1)")
            old.version = 9
        }
        val database = CatalogDatabase.open(context, name)
        try {
            val store = RoomSessionStore(database)
            assertEquals("EPUB", store.active("old")!!.format)
            assertEquals(ReadingPoint("chapter.xhtml", 3, 2, "p", 10, 20, "locator"), store.point("old", "hash"))
            assertEquals("EPUB anterior", Catalog(RoomBookStore(database)).book("old")!!.title)
        } finally { database.close(); context.deleteDatabase(name) }
    }

    @Test fun realPdfJsRoomAndPrivateFilesKeepExactPointAndBookAcrossReopen() = runBlocking {
        val name = "pdf-${UUID.randomUUID()}.db"
        val directory = File(context.filesDir, name).apply { mkdirs() }
        var database = CatalogDatabase.open(context, name)
        fun sessions() = ReadingSessions(RoomSessionStore(database), PrivateDocuments(directory),
            BookFileReader(ReadiumPublications(context), PdfIndex(AndroidPdfExtractor(context))))
        try {
            val book = (Catalog(RoomBookStore(database)).save(BookDraft(title = "PDF preservado")) as SaveResult.Saved).book
            Ratings(RoomRatingStore(database)).save(book.id, Rating(8.0, comment = "Mantida"))
            val original = File(context.cacheDir, "$name.pdf")
            instrumentation.context.assets.open("pdf/one-column.pdf").use { input -> original.outputStream().use { input.copyTo(it) } }
            assertTrue(sessions().import(book.id, "original.pdf", original::inputStream) is ImportResult.Imported)
            assertTrue(original.delete())
            val session = (sessions().open(book.id) as OpenResult.Opened).session
            assertEquals("PDF", session.document.format)
            assertTrue(session.content.sentences.any { it.text == "Guarda-chuva." })
            assertTrue(session.content.sentences.any { it.text == "Palavra- partida continua." })
            assertEquals(listOf("Nota sob demanda."), session.content.pdf!!.notes[1])
            assertEquals("Primeiro capitulo", session.content.pdf!!.chapters.single().title)
            val repeated = session.content.sentences.filter { it.text == "A mesma frase." }
            assertEquals(2, repeated.size)
            val point = repeated.last().point()
            assertTrue(sessions().checkpoint(session, point))
            database.close()
            database = CatalogDatabase.open(context, name)
            assertEquals(point, (sessions().open(book.id) as OpenResult.Opened).session.point)
            assertEquals(book, Catalog(RoomBookStore(database)).book(book.id))
            assertEquals("Mantida", Ratings(RoomRatingStore(database)).current(book.id).comment)
        } finally { database.close(); context.deleteDatabase(name); directory.deleteRecursively() }
    }
}
