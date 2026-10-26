package br.com.voxlibris

import androidx.test.platform.app.InstrumentationRegistry
import br.com.voxlibris.catalog.*
import br.com.voxlibris.data.*
import java.io.IOException
import java.math.BigDecimal
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class RatingsPersistenceTest {
    @Test fun currentRatingSurvivesRevisionCollectionsEditionsRereadAndReopening() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val name = "rating-${UUID.randomUUID()}.db"
        var database = CatalogDatabase.open(context, name)
        try {
            val catalog = Catalog(RoomBookStore(database))
            val book = (catalog.save(BookDraft(title = "Uma obra", cover = byteArrayOf(4, 8))) as SaveResult.Saved).book
            val libraries = Libraries(RoomLibraryStore(database))
            val first = (libraries.save("Primeira") as LibraryResult.Saved).library
            val second = (libraries.save("Segunda") as LibraryResult.Saved).library
            libraries.setMemberships(book.id, setOf(first.id, second.id))
            var ratings = Ratings(RoomRatingStore(database))
            val readings = Readings(RoomReadingStore(database))
            for (status in listOf(ReadingStatus.READING, ReadingStatus.COMPLETED, ReadingStatus.ABANDONED)) {
                readings.changeStatus(book.id, status, true)
                assertEquals(RatingResult.Saved, ratings.save(book.id, Rating(8.0, 7.5, 9.0, 8.0, "Pessoal")))
                assertEquals(BigDecimal("8.1"), ratings.current(book.id).average)
            }
            val expected = Rating(8.0, 8.5, comment = "Revista após leitura")
            ratings.save(book.id, expected)
            readings.startReread(book.id, true)
            catalog.save(book.metadata.copy(language = "pt-BR", publisher = "Outra edição"), book.id)
            libraries.delete(first.id)
            libraries.setMemberships(book.id, emptySet())
            database.close()
            database = CatalogDatabase.open(context, name)
            ratings = Ratings(RoomRatingStore(database))
            assertEquals(expected, ratings.current(book.id))
            assertEquals(BigDecimal("8.3"), ratings.current(book.id).average)
            assertEquals(2, ratings.current(book.id).filledCount)
            assertEquals(2, Readings(RoomReadingStore(database)).history(book.id).records.size)
            assertArrayEquals(byteArrayOf(4, 8), Catalog(RoomBookStore(database)).book(book.id)!!.metadata.cover)
            assertEquals("Outra edição", Catalog(RoomBookStore(database)).book(book.id)!!.metadata.publisher)
            assertTrue(Libraries(RoomLibraryStore(database)).forBook(book.id).isEmpty())
            ratings.save(book.id, Rating(narrative = 0.0))
            assertEquals(BigDecimal("0.0"), ratings.current(book.id).average)
            ratings.save(book.id, Rating(comment = "Sem notas"))
            database.close()
            database = CatalogDatabase.open(context, name)
            val cleared = Ratings(RoomRatingStore(database)).current(book.id)
            assertNull(cleared.average)
            assertEquals(0, cleared.filledCount)
            assertEquals("Sem notas", cleared.comment)
        } finally { database.close(); context.deleteDatabase(name) }
    }

    @Test fun sqlFailureRollsBackRatingAndCommentTogether() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val name = "rating-rollback-${UUID.randomUUID()}.db"
        val database = CatalogDatabase.open(context, name)
        try {
            val book = (Catalog(RoomBookStore(database)).save(BookDraft(title = "Intacto")) as SaveResult.Saved).book
            val store = RoomRatingStore(database)
            val ratings = Ratings(store)
            val before = Rating(0.0, 10.0, comment = "Preservar")
            ratings.save(book.id, before)
            val failing = object : RatingStore by store {
                override suspend fun put(bookId: String, rating: Rating) {
                    store.put(bookId, rating)
                    throw IOException("Injected failure after SQL")
                }
            }
            assertEquals(RatingResult.Failed, Ratings(failing).save(book.id, Rating(impact = 9.0, comment = "Não salvar")))
            assertEquals(before, ratings.current(book.id))
            assertEquals(RatingResult.Missing, ratings.save("missing", Rating(idea = 9.0)))
        } finally { database.close(); context.deleteDatabase(name) }
    }

    @Test fun migrationFromVersionThreePreservesBooksCollectionsAndReadingsWithoutInventingRatings() = runBlocking {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val name = "rating-migration-${UUID.randomUUID()}.db"
        val schema = instrumentation.context.assets.open("br.com.voxlibris.data.CatalogDatabase/3.json")
            .bufferedReader().use { JSONObject(it.readText()).getJSONObject("database") }
        context.openOrCreateDatabase(name, 0, null).use { old ->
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
                arrayOf("old", "Obra antiga", "Autora", "Sinopse", "Romance", "pt-BR", "Editora", "2020", "123", byteArrayOf(8, 9)))
            old.execSQL("INSERT INTO libraries VALUES ('library', 'Antiga')")
            old.execSQL("INSERT INTO book_libraries VALUES ('old', 'library')")
            old.execSQL("INSERT INTO settings VALUES (1, 1)")
            old.execSQL("INSERT INTO reading_states VALUES ('old', 'PAUSED')")
            old.execSQL("INSERT INTO readings VALUES ('reading', 'old', 1, 'PAUSED', NULL, NULL)")
            old.version = 3
        }
        val database = CatalogDatabase.open(context, name)
        try {
            val catalog = Catalog(RoomBookStore(database))
            assertEquals("Obra antiga", catalog.book("old")!!.title)
            assertArrayEquals(byteArrayOf(8, 9), catalog.book("old")!!.metadata.cover)
            assertTrue(catalog.night())
            assertEquals("Antiga", Libraries(RoomLibraryStore(database)).forBook("old").single().name)
            val history = Readings(RoomReadingStore(database)).history("old")
            assertEquals(ReadingStatus.PAUSED, history.status)
            assertEquals("reading", history.records.single().id)
            assertNull(history.records.single().startedOn)
            val ratings = Ratings(RoomRatingStore(database))
            assertEquals(Rating(), ratings.current("old"))
            assertEquals(RatingResult.Saved, ratings.save("old", Rating(idea = 8.5)))
            assertEquals(BigDecimal("8.5"), ratings.current("old").average)
        } finally { database.close(); context.deleteDatabase(name) }
    }
}
