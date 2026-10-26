package br.com.voxlibris

import androidx.test.platform.app.InstrumentationRegistry
import br.com.voxlibris.catalog.*
import br.com.voxlibris.data.*
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class BibliographyPersistenceTest {
    @Test fun chosenSourceCoverAndCorrectionsSurviveReopeningWithOneBookIdentity() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val name = "bibliography-${UUID.randomUUID()}.db"
        var database = CatalogDatabase.open(context, name)
        try {
            var catalog = Catalog(RoomBookStore(database))
            val match = BibliographicMatch("/books/OL123M", BookDraft(title = "Obra", publisher = "Catálogo"))
            val bibliography = Bibliography(object : BibliographicProvider {
                override suspend fun search(query: BibliographicQuery) = listOf(match)
                override suspend fun details(match: BibliographicMatch) = match.metadata
                override suspend fun cover(match: BibliographicMatch) = byteArrayOf(1, 3, 5)
            })
            val draft = bibliography.incorporate(BookDraft(), bibliography.preview(match))
            val book = (catalog.save(draft) as SaveResult.Saved).book
            catalog.save(book.metadata.copy(publisher = "Corrigida", synopsis = "Pessoal"), book.id)
            database.close()
            database = CatalogDatabase.open(context, name)
            catalog = Catalog(RoomBookStore(database))
            val restored = catalog.book(book.id)!!
            assertEquals(1, catalog.books().size)
            assertEquals("https://openlibrary.org/books/OL123M", restored.metadata.bibliographicSource)
            assertEquals("Corrigida", restored.metadata.publisher)
            assertEquals("Pessoal", restored.metadata.synopsis)
            assertArrayEquals(byteArrayOf(1, 3, 5), restored.metadata.cover)
        } finally { database.close(); context.deleteDatabase(name) }
    }

    @Test fun migrationFromVersionFourPreservesExistingDataWithoutInventingSource() = runBlocking {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val name = "bibliography-migration-${UUID.randomUUID()}.db"
        val schema = instrumentation.context.assets.open("br.com.voxlibris.data.CatalogDatabase/4.json")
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
            old.execSQL("INSERT INTO ratings VALUES ('old', 8.0, NULL, NULL, NULL, 'Pessoal')")
            old.version = 4
        }
        val database = CatalogDatabase.open(context, name)
        try {
            val catalog = Catalog(RoomBookStore(database))
            val book = catalog.book("old")!!
            assertEquals("Obra antiga", book.title)
            assertEquals("", book.metadata.bibliographicSource)
            assertEquals("Editora", book.metadata.publisher)
            assertEquals("Sinopse", book.metadata.synopsis)
            assertArrayEquals(byteArrayOf(8, 9), book.metadata.cover)
            assertTrue(catalog.night())
            assertEquals("Antiga", Libraries(RoomLibraryStore(database)).forBook("old").single().name)
            assertEquals(ReadingStatus.PAUSED, Readings(RoomReadingStore(database)).history("old").status)
            assertEquals("Pessoal", Ratings(RoomRatingStore(database)).current("old").comment)
            assertEquals(Rating(narrative = 8.0, comment = "Pessoal"), Ratings(RoomRatingStore(database)).current("old"))
        } finally { database.close(); context.deleteDatabase(name) }
    }
}
