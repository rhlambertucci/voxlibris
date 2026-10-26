package br.com.voxlibris

import androidx.test.platform.app.InstrumentationRegistry
import br.com.voxlibris.catalog.*
import br.com.voxlibris.data.*
import java.io.IOException
import java.time.LocalDate
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class ReadingsPersistenceTest {
    @Test fun confirmedHistoryAndCorrectionsSurviveReopenWithoutChangingBookOrCollections() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val name = "readings-${UUID.randomUUID()}.db"
        var database = CatalogDatabase.open(context, name)
        try {
            val draft = BookDraft(title = "Trajetória", author = "Autora", synopsis = "Preservada", cover = byteArrayOf(3, 7))
            val book = (Catalog(RoomBookStore(database)).save(draft) as SaveResult.Saved).book
            val libraries = Libraries(RoomLibraryStore(database))
            val library = (libraries.save("Coleção") as LibraryResult.Saved).library
            libraries.setMemberships(book.id, setOf(library.id))
            var readings = Readings(RoomReadingStore(database))
            assertEquals(ReadingResult.ConfirmationRequired, readings.changeStatus(book.id, ReadingStatus.COMPLETED))
            assertTrue(readings.history(book.id).records.isEmpty())
            assertEquals(ReadingResult.Changed, readings.recordExternal(book.id, ReadingStatus.COMPLETED, confirmed = true))
            val old = readings.history(book.id).records.single()
            assertNull(old.startedOn)
            assertNull(old.finishedOn)
            readings.correctReading(book.id, old.id, old.status, null, LocalDate.of(2020, 6, 15), true)
            val corrected = readings.history(book.id).records.single()
            assertEquals(ReadingResult.Changed, readings.startReread(book.id, true))
            readings.changeStatus(book.id, ReadingStatus.PAUSED, true)
            val expected = readings.history(book.id)
            database.close()
            database = CatalogDatabase.open(context, name)
            readings = Readings(RoomReadingStore(database))
            assertEquals(expected, readings.history(book.id))
            assertEquals(corrected, readings.history(book.id).records.first())
            assertEquals(ReadingStatus.PAUSED, readings.history(book.id).status)
            assertNull(readings.history(book.id).records.last().startedOn)
            assertEquals(expected, readings.onReaderEvent(book.id, ReaderEvent.FILE_OPENED))
            assertEquals(expected, readings.onReaderEvent(book.id, ReaderEvent.END_REACHED))
            val preserved = Catalog(RoomBookStore(database)).book(book.id)!!
            assertEquals(book.id, preserved.id)
            assertEquals(draft.title, preserved.title)
            assertEquals(draft.synopsis, preserved.metadata.synopsis)
            assertArrayEquals(draft.cover, preserved.metadata.cover)
            assertEquals(listOf(library), Libraries(RoomLibraryStore(database)).forBook(book.id))
            val latest = expected.records.last()
            readings.correctReading(book.id, latest.id, ReadingStatus.ABANDONED, LocalDate.of(2024, 1, 1), null, true)
            readings.correctReading(book.id, latest.id, ReadingStatus.ABANDONED, null, null, true)
            val cleared = readings.history(book.id)
            database.close()
            database = CatalogDatabase.open(context, name)
            assertEquals(cleared, Readings(RoomReadingStore(database)).history(book.id))
            assertNull(cleared.records.last().startedOn)
        } finally { database.close(); context.deleteDatabase(name) }
    }

    @Test fun roomRollsBackHistoryAndStatusTogetherAfterSqlFailure() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val name = "reading-rollback-${UUID.randomUUID()}.db"
        val database = CatalogDatabase.open(context, name)
        try {
            val book = (Catalog(RoomBookStore(database)).save(BookDraft(title = "Intacto")) as SaveResult.Saved).book
            val store = RoomReadingStore(database)
            val readings = Readings(store)
            readings.recordExternal(book.id, ReadingStatus.COMPLETED, confirmed = true)
            val before = readings.history(book.id)
            val failing = object : ReadingStore by store {
                override suspend fun setStatus(bookId: String, status: ReadingStatus) {
                    store.setStatus(bookId, status)
                    throw IOException("Injected failure after both SQL writes")
                }
            }
            assertEquals(ReadingResult.Failed, Readings(failing).startReread(book.id, true))
            assertEquals(before, readings.history(book.id))
            assertEquals(ReadingResult.InvalidDates, readings.correctReading(book.id, before.records.single().id,
                ReadingStatus.ABANDONED, LocalDate.of(2024, 2, 2), LocalDate.of(2024, 2, 1), true))
            assertEquals(ReadingResult.Missing, readings.correctReading(book.id, "other-book-record", ReadingStatus.COMPLETED, null, null, true))
            assertEquals(before, readings.history(book.id))
        } finally { database.close(); context.deleteDatabase(name) }
    }

    @Test fun migrationFromVersionTwoPreservesCatalogAndCreatesNoInventedReadings() = runBlocking {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val name = "reading-migration-${UUID.randomUUID()}.db"
        val schema = instrumentation.context.assets.open("br.com.voxlibris.data.CatalogDatabase/2.json")
            .bufferedReader().use { JSONObject(it.readText()).getJSONObject("database") }
        context.openOrCreateDatabase(name, 0, null).use { old ->
            old.execSQL("PRAGMA foreign_keys=ON")
            val entities = schema.getJSONArray("entities")
            for (index in 0 until entities.length()) {
                val entity = entities.getJSONObject(index)
                old.execSQL(entity.getString("createSql").replace("\${TABLE_NAME}", entity.getString("tableName")))
                val indices = entity.optJSONArray("indices")
                for (i in 0 until (indices?.length() ?: 0)) old.execSQL(indices!!.getJSONObject(i).getString("createSql")
                    .replace("\${TABLE_NAME}", entity.getString("tableName")))
            }
            val setup = schema.getJSONArray("setupQueries")
            for (index in 0 until setup.length()) old.execSQL(setup.getString(index))
            old.execSQL("INSERT INTO books VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                arrayOf("old", "Livro antigo", "Autora", "Sinopse", "Romance", "pt-BR", "Editora", "2020", "123", byteArrayOf(8, 9)))
            old.execSQL("INSERT INTO libraries VALUES ('library', 'Antiga')")
            old.execSQL("INSERT INTO book_libraries VALUES ('old', 'library')")
            old.execSQL("INSERT INTO settings VALUES (1, 1)")
            old.version = 2
        }
        val database = CatalogDatabase.open(context, name)
        try {
            val catalog = Catalog(RoomBookStore(database))
            assertEquals("Livro antigo", catalog.book("old")!!.title)
            assertArrayEquals(byteArrayOf(8, 9), catalog.book("old")!!.metadata.cover)
            assertTrue(catalog.night())
            assertEquals("Antiga", Libraries(RoomLibraryStore(database)).forBook("old").single().name)
            val readings = Readings(RoomReadingStore(database))
            assertEquals(ReadingHistory(), readings.history("old"))
            assertEquals(ReadingResult.Changed, readings.changeStatus("old", ReadingStatus.READING, true))
            assertNull(readings.history("old").records.single().startedOn)
        } finally { database.close(); context.deleteDatabase(name) }
    }
}
