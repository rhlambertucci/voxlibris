package br.com.voxlibris

import androidx.test.platform.app.InstrumentationRegistry
import android.app.Application
import android.content.ContentValues
import android.provider.MediaStore
import br.com.voxlibris.catalog.*
import br.com.voxlibris.data.*
import br.com.voxlibris.reader.*
import br.com.voxlibris.ui.CatalogViewModel
import java.io.File
import java.util.UUID
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.flow.first
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class EpubPersistenceTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private fun corpus(edition: Int = 1) = instrumentation.context.assets.open("epub/corpus-$edition.epub")

    @androidx.test.filters.SdkSuppress(minSdkVersion = 29)
    @Test fun androidImportReadsADownloadsContentUriAndNeedsNoOriginalPermissionAfterCopy() = runBlocking {
        val name = "epub-download-${UUID.randomUUID()}.db"
        val database = CatalogDatabase.open(context, name)
        val resolver = context.contentResolver
        val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, "$name.epub")
            put(MediaStore.MediaColumns.MIME_TYPE, "application/epub+zip")
            put(MediaStore.MediaColumns.RELATIVE_PATH, "Download/")
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        })!!
        try {
            corpus().use { input -> resolver.openOutputStream(uri)!!.use { input.copyTo(it) } }
            resolver.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
            val book = (Catalog(RoomBookStore(database)).save(BookDraft(title = "Downloads real")) as SaveResult.Saved).book
            val model = CatalogViewModel(context.applicationContext as Application, database)
            withTimeout(15_000) { model.state.first { !it.loading } }
            withContext(Dispatchers.Main) { model.open(book) }
            withTimeout(15_000) { model.state.first { !it.loading && it.selected?.id == book.id } }
            withContext(Dispatchers.Main) { model.importDocument(uri) }
            val state = withTimeout(15_000) { model.state.first { !it.busy && (it.documents.isNotEmpty() || it.error != null) } }
            assertNull(state.error)
            assertEquals("$name.epub", state.documents.single().name)
            assertEquals(1, resolver.delete(uri, null, null))
            val sessions = ReadingSessions(RoomSessionStore(database), PrivateDocuments(File(context.filesDir, "documents")), ReadiumPublications(context))
            assertTrue(sessions.open(book.id) is OpenResult.Opened)
            assertEquals(book, Catalog(RoomBookStore(database)).book(book.id))
        } finally { resolver.delete(uri, null, null); database.close(); context.deleteDatabase(name) }
    }

    @Test fun realReadiumFilesAndRoomPreserveBookHistoryAndExactRepeatedOccurrenceAfterReopen() = runBlocking {
        val name = "epub-${UUID.randomUUID()}.db"
        val directory = File(context.filesDir, name).apply { mkdirs() }
        var database = CatalogDatabase.open(context, name)
        fun sessions() = ReadingSessions(RoomSessionStore(database), PrivateDocuments(directory), ReadiumPublications(context))
        try {
            val book = (Catalog(RoomBookStore(database)).save(BookDraft(title = "Livro preservado", author = "Autora")) as SaveResult.Saved).book
            val libraries = Libraries(RoomLibraryStore(database))
            val library = (libraries.save("Coleção") as LibraryResult.Saved).library
            libraries.setMemberships(book.id, setOf(library.id))
            Ratings(RoomRatingStore(database)).save(book.id, Rating(8.0, comment = "Mantida"))
            val readings = Readings(RoomReadingStore(database))
            readings.recordExternal(book.id, ReadingStatus.PAUSED, confirmed = true)
            val history = readings.history(book.id)
            val original = File(context.cacheDir, "$name-original.epub")
            corpus().use { input -> original.outputStream().use { input.copyTo(it) } }
            assertTrue(sessions().import(book.id, "original.epub", original::inputStream) is ImportResult.Imported)
            assertTrue(original.delete())
            val session = (sessions().open(book.id) as OpenResult.Opened).session
            assertEquals("OPS/one.xhtml", session.point.source)
            val repeated = session.content.sentences.filter { it.text == "A mesma frase." }
            val point = repeated[1].point("""{"href":"OPS/one.xhtml","type":"application/xhtml+xml","locations":{"cssSelector":"${repeated[1].selector}"}}""")
            assertTrue(sessions().checkpoint(session, point))
            assertFalse(sessions().checkpoint(session, session.point, PositionOrigin.NOTE))
            database.sessionDao().appearance(ReaderAppearanceRow(fontScale = 1.3))
            database.catalogDao().settings(SettingsRow(night = true))
            database.close()
            database = CatalogDatabase.open(context, name)
            val reopened = (sessions().open(book.id) as OpenResult.Opened).session
            assertEquals(point, reopened.point)
            assertEquals(book, Catalog(RoomBookStore(database)).book(book.id))
            assertEquals(history, Readings(RoomReadingStore(database)).history(book.id))
            assertEquals("Mantida", Ratings(RoomRatingStore(database)).current(book.id).comment)
            assertEquals(listOf(library.id), Libraries(RoomLibraryStore(database)).forBook(book.id).map { it.id })
            assertEquals(1.3, database.sessionDao().appearance()!!.fontScale, 0.0)
            assertTrue(database.catalogDao().settings()!!.night)
            sessions().import(book.id, "another.epub") { corpus(2) }
            assertEquals(OpenResult.EditionReviewRequired, sessions().open(book.id))
            assertTrue(sessions().open(book.id, confirmEdition = true) is OpenResult.Opened)
            sessions().import(book.id, "original-again.epub") { corpus() }
            assertEquals(point, (sessions().open(book.id) as OpenResult.Opened).session.point)
        } finally { database.close(); context.deleteDatabase(name); directory.deleteRecursively() }
    }

    @Test fun databaseAndFilesystemFailuresLeavePreviousCopyAndPointUsable() = runBlocking {
        val name = "epub-rollback-${UUID.randomUUID()}.db"
        val directory = File(context.filesDir, name).apply { mkdirs() }
        val database = CatalogDatabase.open(context, name)
        val files = PrivateDocuments(directory)
        val sessions = ReadingSessions(RoomSessionStore(database), files, ReadiumPublications(context))
        try {
            val book = (Catalog(RoomBookStore(database)).save(BookDraft(title = "Anterior")) as SaveResult.Saved).book
            sessions.import(book.id, "safe.epub") { corpus() }
            val before = (sessions.open(book.id) as OpenResult.Opened).session
            val point = before.content.sentences.last().point()
            sessions.checkpoint(before, point)
            database.openHelper.writableDatabase.execSQL("CREATE TRIGGER fail_document BEFORE UPDATE ON book_documents BEGIN SELECT RAISE(ABORT, 'full'); END")
            assertEquals(ImportResult.Failed, sessions.import(book.id, "other.epub") { corpus(2) })
            database.openHelper.writableDatabase.execSQL("DROP TRIGGER fail_document")
            val after = (sessions.open(book.id) as OpenResult.Opened).session
            assertEquals(before.document.sha256, after.document.sha256)
            assertEquals(point, after.point)
            // A real filesystem replacement failure (a nonempty directory occupies the destination).
            val other = File(context.cacheDir, "$name-other.epub")
            corpus(2).use { input -> other.outputStream().use { input.copyTo(it) } }
            val occupied = files.file(files.digest(other))
            occupied.delete()
            check(occupied.mkdirs())
            File(occupied, "occupied").writeText("cannot replace")
            assertEquals(ImportResult.Failed, sessions.import(book.id, "blocked.epub", other::inputStream))
            other.delete()
            val kept = (sessions.open(book.id) as OpenResult.Opened).session
            assertEquals(before.document.sha256, kept.document.sha256)
            assertEquals(point, kept.point)
            assertTrue(kept.file.isFile)
        } finally { database.close(); context.deleteDatabase(name); directory.deleteRecursively() }
    }

    @Test fun versionEightMigrationKeepsExistingDataAndDoesNotInventDocumentsOrSessions() = runBlocking {
        val name = "epub-migration-${UUID.randomUUID()}.db"
        val schema = instrumentation.context.assets.open("br.com.voxlibris.data.CatalogDatabase/8.json")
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
            old.execSQL("INSERT INTO books VALUES ('old', 'Antigo', NULL, '', '', '', '', '', '', NULL, '')")
            old.execSQL("INSERT INTO settings VALUES (1, 1)")
            old.execSQL("INSERT INTO declared_profile VALUES (1, 'Poesia', '', '')")
            old.version = 8
        }
        val database = CatalogDatabase.open(context, name)
        try {
            assertEquals("Antigo", Catalog(RoomBookStore(database)).book("old")!!.title)
            assertEquals("Poesia", database.profileDao().declared()!!.interests)
            assertTrue(database.catalogDao().settings()!!.night)
            assertTrue(RoomSessionStore(database).documents().isEmpty())
            assertNull(RoomSessionStore(database).point("old", "missing"))
        } finally { database.close(); context.deleteDatabase(name) }
    }
}
