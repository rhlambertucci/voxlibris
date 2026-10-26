package br.com.voxlibris

import androidx.test.platform.app.InstrumentationRegistry
import br.com.voxlibris.catalog.*
import br.com.voxlibris.data.*
import br.com.voxlibris.profile.*
import java.util.UUID
import java.io.IOException
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class ProfilesPersistenceTest {
    @Test fun inferenceOriginsRefusalsAndDeclaredPrioritySurviveReopeningAndRestart() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val name = "profile-origins-${UUID.randomUUID()}.db"
        var database = CatalogDatabase.open(context, name)
        try {
            // Stored fixtures for future inference support, not an AI or review use case in this slice.
            database.profileDao().putInference(ProfileInferenceRow("accepted", "INTERESTS", "Terror", "Análise revista", "ACCEPTED"))
            database.profileDao().putInference(ProfileInferenceRow("pending", "REFERENCES", "Autor proposto", "Conversa", "PROPOSED"))
            database.profileDao().putInference(ProfileInferenceRow("refused", "THEMES", "Tema recusado", "Conversa anterior", "REFUSED"))
            Profiles(RoomProfileStore(database)).save(DeclaredPreferences(interests = "Prefiro poesia"))
            database.close()
            database = CatalogDatabase.open(context, name)
            var profiles = Profiles(RoomProfileStore(database))
            val current = profiles.current()
            assertEquals(DeclaredPreferences("Prefiro poesia"), current.effective())
            assertEquals(listOf(InferenceState.ACCEPTED, InferenceState.PROPOSED, InferenceState.REFUSED), current.inferences.map { it.state })
            assertEquals("Conversa anterior", current.inferences.last().source)
            profiles.restart(true)
            database.close()
            database = CatalogDatabase.open(context, name)
            profiles = Profiles(RoomProfileStore(database))
            assertEquals(DeclaredPreferences(), profiles.current().effective())
            assertEquals(listOf(ProfileInference("refused", ProfileField.THEMES, "Tema recusado", "Conversa anterior", InferenceState.REFUSED)), profiles.current().inferences)
        } finally { database.close(); context.deleteDatabase(name) }
    }

    @Test fun realTransactionsRollBackProfileContextAndRestartFailuresAfterSql() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val name = "profile-rollback-${UUID.randomUUID()}.db"
        val database = CatalogDatabase.open(context, name)
        try {
            val store = RoomProfileStore(database)
            val profiles = Profiles(store)
            val before = DeclaredPreferences("Preservar", "Temas", "Referências")
            profiles.save(before)
            profiles.saveContext(ContextScope.Request, "Antes da falha")
            database.profileDao().putInference(ProfileInferenceRow("accepted", "THEMES", "Aceito", "Análise", "ACCEPTED"))
            val failing = Profiles(object : ProfileStore by store {
                override suspend fun putDeclared(preferences: DeclaredPreferences) {
                    store.putDeclared(preferences); throw IOException("After SQL")
                }
                override suspend fun putContext(scope: ContextScope, text: String) {
                    store.putContext(scope, text); throw IOException("After SQL")
                }
                override suspend fun clearProfile() { store.clearProfile(); throw IOException("After SQL") }
            })
            assertEquals(ProfileResult.Failed, failing.save(DeclaredPreferences("Não salvar")))
            assertEquals(ProfileResult.Failed, failing.saveContext(ContextScope.Request, "Não salvar"))
            assertEquals(ProfileResult.Failed, failing.restart(true))
            assertEquals(before, profiles.current().declared)
            assertEquals("Antes da falha", profiles.context(ContextScope.Request))
            assertEquals(InferenceState.ACCEPTED, profiles.current().inferences.single().state)
        } finally { database.close(); context.deleteDatabase(name) }
    }

    @Test fun versionFiveMigrationPreservesExistingRecordsAndStartsWithNoAssumedInterests() = runBlocking {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val name = "profile-migration-${UUID.randomUUID()}.db"
        val schema = instrumentation.context.assets.open("br.com.voxlibris.data.CatalogDatabase/5.json")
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
            old.execSQL("INSERT INTO books VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)", arrayOf(
                "old", "Obra antiga", "Autora", "Sinopse", "Romance", "pt-BR", "Editora", "2020", "123", byteArrayOf(8, 9), "https://openlibrary.org/books/OL123M"))
            old.execSQL("INSERT INTO libraries VALUES ('library', 'Antiga')")
            old.execSQL("INSERT INTO book_libraries VALUES ('old', 'library')")
            old.execSQL("INSERT INTO settings VALUES (1, 1)")
            old.execSQL("INSERT INTO reading_states VALUES ('old', 'PAUSED')")
            old.execSQL("INSERT INTO readings VALUES ('reading', 'old', 1, 'PAUSED', NULL, NULL)")
            old.execSQL("INSERT INTO ratings VALUES ('old', 8.0, NULL, NULL, NULL, 'Pessoal')")
            old.version = 5
        }
        val database = CatalogDatabase.open(context, name)
        try {
            val profiles = Profiles(RoomProfileStore(database))
            assertEquals(ReaderProfile(), profiles.current())
            assertEquals("", profiles.context(ContextScope.Request))
            assertEquals("", profiles.context(ContextScope.Library("library")))
            profiles.save(DeclaredPreferences("Interesses novos"))
            profiles.restart(true)
            val catalog = Catalog(RoomBookStore(database))
            val book = catalog.book("old")!!
            assertEquals("Obra antiga", book.title)
            assertEquals("Autora", book.author)
            assertEquals("Sinopse", book.metadata.synopsis)
            assertEquals("Romance", book.metadata.genre)
            assertEquals("pt-BR", book.metadata.language)
            assertEquals("Editora", book.metadata.publisher)
            assertEquals("2020", book.metadata.year)
            assertEquals("123", book.metadata.isbn)
            assertEquals("https://openlibrary.org/books/OL123M", book.metadata.bibliographicSource)
            assertArrayEquals(byteArrayOf(8, 9), book.metadata.cover)
            assertTrue(catalog.night())
            assertEquals("Antiga", Libraries(RoomLibraryStore(database)).forBook("old").single().name)
            assertEquals("reading", Readings(RoomReadingStore(database)).history("old").records.single().id)
            assertEquals(ReadingStatus.PAUSED, Readings(RoomReadingStore(database)).history("old").status)
            assertEquals(Rating(narrative = 8.0, comment = "Pessoal"), Ratings(RoomRatingStore(database)).current("old"))
        } finally { database.close(); context.deleteDatabase(name) }
    }

    @Test fun profileAndContextsSurviveReopeningAndRestartPreservesTheReadersRecords() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val name = "profile-${UUID.randomUUID()}.db"
        var database = CatalogDatabase.open(context, name)
        try {
            val catalog = Catalog(RoomBookStore(database))
            val book = (catalog.save(BookDraft(title = "Memórias", cover = byteArrayOf(2, 4))) as SaveResult.Saved).book
            catalog.setNight(true)
            val libraries = Libraries(RoomLibraryStore(database))
            val library = (libraries.save("Referências") as LibraryResult.Saved).library
            libraries.setMemberships(book.id, setOf(library.id))
            val rating = Rating(8.0, 8.5, comment = "Pessoal")
            Ratings(RoomRatingStore(database)).save(book.id, rating)
            Readings(RoomReadingStore(database)).recordExternal(book.id, ReadingStatus.COMPLETED, confirmed = true)
            val history = Readings(RoomReadingStore(database)).history(book.id)
            var profiles = Profiles(RoomProfileStore(database))
            val declared = DeclaredPreferences("Poesia", "Memória", "Autoras brasileiras")
            assertEquals(ProfileResult.Saved, profiles.save(declared))
            profiles.saveContext(ContextScope.Library(library.id), "Ensaios")
            profiles.saveContext(ContextScope.Request, "Uma leitura curta")
            database.close()
            database = CatalogDatabase.open(context, name)
            profiles = Profiles(RoomProfileStore(database))
            assertEquals(declared, profiles.current().declared)
            assertEquals("Ensaios", profiles.context(ContextScope.Library(library.id)))
            assertEquals("Uma leitura curta", profiles.context(ContextScope.Request))
            assertEquals(ProfileResult.ConfirmationRequired, profiles.restart())
            assertEquals(declared, profiles.current().declared)
            assertEquals(ProfileResult.Saved, profiles.restart(true))
            database.close()
            database = CatalogDatabase.open(context, name)
            profiles = Profiles(RoomProfileStore(database))
            assertEquals(DeclaredPreferences(), profiles.current().declared)
            assertEquals("Uma leitura curta", profiles.context(ContextScope.Request))
            assertEquals("Ensaios", profiles.context(ContextScope.Library(library.id)))
            assertEquals(book.title, Catalog(RoomBookStore(database)).book(book.id)!!.title)
            assertArrayEquals(byteArrayOf(2, 4), Catalog(RoomBookStore(database)).book(book.id)!!.metadata.cover)
            assertTrue(Catalog(RoomBookStore(database)).night())
            assertEquals(rating, Ratings(RoomRatingStore(database)).current(book.id))
            assertEquals(history, Readings(RoomReadingStore(database)).history(book.id))
            assertEquals(listOf(library), Libraries(RoomLibraryStore(database)).forBook(book.id))
            Libraries(RoomLibraryStore(database)).delete(library.id)
            assertEquals("", profiles.context(ContextScope.Library(library.id)))
            assertEquals(ProfileResult.MissingLibrary, profiles.saveContext(ContextScope.Library(library.id), "Órfão"))
        } finally { database.close(); context.deleteDatabase(name) }
    }
}
