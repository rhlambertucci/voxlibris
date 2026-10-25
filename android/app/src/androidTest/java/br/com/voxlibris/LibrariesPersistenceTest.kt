package br.com.voxlibris

import androidx.test.platform.app.InstrumentationRegistry
import br.com.voxlibris.catalog.*
import br.com.voxlibris.data.*
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import java.io.IOException
import java.util.UUID
import org.json.JSONObject

class LibrariesPersistenceTest {
    @Test fun migrateVersionOnePreservesExistingBookCoverAndTheme() = runBlocking {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val name = "migration-${UUID.randomUUID()}.db"
        val schema = instrumentation.context.assets.open("br.com.voxlibris.data.CatalogDatabase/1.json")
            .bufferedReader().use { JSONObject(it.readText()).getJSONObject("database") }
        context.openOrCreateDatabase(name, 0, null).use { old ->
            val entities = schema.getJSONArray("entities")
            for (index in 0 until entities.length()) {
                val entity = entities.getJSONObject(index)
                old.execSQL(entity.getString("createSql").replace("\${TABLE_NAME}", entity.getString("tableName")))
            }
            val setup = schema.getJSONArray("setupQueries")
            for (index in 0 until setup.length()) old.execSQL(setup.getString(index))
            old.execSQL("INSERT INTO books VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                arrayOf("old-book", "Livro anterior", "Autora", "Sinopse antiga", "Romance", "pt-BR", "Editora", "2025", "123", byteArrayOf(8, 9)))
            old.execSQL("INSERT INTO settings VALUES (1, 1)")
            old.version = 1
        }
        val database = CatalogDatabase.open(context, name)
        try {
            val catalog = Catalog(RoomBookStore(database))
            val book = catalog.book("old-book")!!
            assertEquals("Livro anterior", book.title)
            assertEquals("Sinopse antiga", book.metadata.synopsis)
            assertEquals("123", book.metadata.isbn)
            assertArrayEquals(byteArrayOf(8, 9), book.metadata.cover)
            assertTrue(catalog.night())
            val libraries = Libraries(RoomLibraryStore(database))
            assertTrue(libraries.forBook(book.id).isEmpty())
            val collection = (libraries.save("Depois da atualização") as LibraryResult.Saved).library
            assertEquals(LibraryResult.Changed, libraries.setMemberships(book.id, setOf(collection.id)))
            assertEquals(listOf(book.id), libraries.books(collection.id).map { it.id })
        } finally { database.close(); context.deleteDatabase(name) }
    }

    @Test fun roomRejectsOrphanAndDuplicateAssociations() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val name = "library-integrity-${UUID.randomUUID()}.db"
        val database = CatalogDatabase.open(context, name)
        try {
            val book = (Catalog(RoomBookStore(database)).save(BookDraft(title = "Único")) as SaveResult.Saved).book
            val libraries = Libraries(RoomLibraryStore(database))
            val collection = (libraries.save("Única") as LibraryResult.Saved).library
            val dao = database.libraryDao()
            // Adapter-level constraints, separate from the public use-case assertions.
            suspend fun rejected(row: MembershipRow) {
                try { dao.addMemberships(listOf(row)); fail("Invalid association was accepted") }
                catch (_: android.database.sqlite.SQLiteConstraintException) { /* expected */ }
            }
            rejected(MembershipRow("missing", collection.id))
            rejected(MembershipRow(book.id, "missing"))
            libraries.setMemberships(book.id, setOf(collection.id))
            rejected(MembershipRow(book.id, collection.id))
            assertEquals(listOf(book), libraries.books(collection.id))
        } finally { database.close(); context.deleteDatabase(name) }
    }

    @Test fun roomPreservesAssociationsAndConfirmedDeletionsAfterReopen() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val name = "libraries-${UUID.randomUUID()}.db"
        var database = CatalogDatabase.open(context, name)
        try {
            var catalog = Catalog(RoomBookStore(database))
            var libraries = Libraries(RoomLibraryStore(database))
            val draft = BookDraft(title = "Obra preservada", author = "Autora", synopsis = "Sinopse", cover = byteArrayOf(3, 4))
            val book = (catalog.save(draft) as SaveResult.Saved).book
            val first = (libraries.save("Primeira") as LibraryResult.Saved).library
            val second = (libraries.save("Segunda") as LibraryResult.Saved).library
            assertEquals(LibraryResult.Changed, libraries.setMemberships(book.id, setOf(first.id, second.id)))
            // Updating the book/collection must not cascade away associations.
            catalog.save(draft.copy(title = "Obra corrigida"), book.id)
            libraries.save("Renomeada", first.id)
            database.close()
            database = CatalogDatabase.open(context, name)
            catalog = Catalog(RoomBookStore(database))
            libraries = Libraries(RoomLibraryStore(database))
            assertEquals(setOf(first.id, second.id), libraries.forBook(book.id).map { it.id }.toSet())
            assertEquals("Renomeada", libraries.collections().first { it.id == first.id }.name)
            assertEquals("Obra corrigida", libraries.books(first.id).single().title)
            assertEquals(LibraryResult.Changed, libraries.delete(first.id))
            assertEquals(listOf(second), libraries.forBook(book.id))
            assertEquals(LibraryResult.Changed, libraries.setMemberships(book.id, emptySet()))
            database.close()
            database = CatalogDatabase.open(context, name)
            libraries = Libraries(RoomLibraryStore(database))
            catalog = Catalog(RoomBookStore(database))
            assertEquals(listOf(second), libraries.collections())
            assertTrue(libraries.forBook(book.id).isEmpty())
            val preserved = catalog.books().single()
            assertEquals(book.id, preserved.id)
            assertEquals("Sinopse", preserved.metadata.synopsis)
            assertEquals("Autora", preserved.author)
            assertArrayEquals(byteArrayOf(3, 4), preserved.metadata.cover)
        } finally { database.close(); context.deleteDatabase(name) }
    }

    @Test fun invalidMembershipAndFailureAfterSqlPreservePreviousAssociations() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val name = "library-rollback-${UUID.randomUUID()}.db"
        val database = CatalogDatabase.open(context, name)
        try {
            val book = (Catalog(RoomBookStore(database)).save(BookDraft(title = "Intacto")) as SaveResult.Saved).book
            val store = RoomLibraryStore(database)
            val libraries = Libraries(store)
            val first = (libraries.save("Primeira") as LibraryResult.Saved).library
            val second = (libraries.save("Segunda") as LibraryResult.Saved).library
            libraries.setMemberships(book.id, setOf(first.id))
            assertEquals(LibraryResult.Missing, libraries.setMemberships(book.id, setOf(second.id, "missing")))
            assertEquals(LibraryResult.Missing, libraries.setMemberships("missing", setOf(first.id)))
            val failing = object : LibraryStore by store {
                override suspend fun replaceMemberships(bookId: String, libraryIds: Set<String>) {
                    store.replaceMemberships(bookId, libraryIds)
                    throw IOException("Injected failure after SQL")
                }
                override suspend fun delete(libraryId: String) {
                    store.delete(libraryId)
                    throw IOException("Injected failure after SQL")
                }
            }
            assertEquals(LibraryResult.Failed, Libraries(failing).setMemberships(book.id, setOf(second.id)))
            assertEquals(LibraryResult.Failed, Libraries(failing).delete(first.id))
            assertEquals(listOf(first), libraries.forBook(book.id))
            assertEquals(setOf(first, second), libraries.collections().toSet())
            assertEquals(listOf(book), libraries.books(first.id))
        } finally { database.close(); context.deleteDatabase(name) }
    }
}
