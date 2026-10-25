package br.com.voxlibris

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import br.com.voxlibris.catalog.*
import br.com.voxlibris.data.*
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.IOException
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class CatalogPersistenceTest {
    @Test fun roomPersistsMetadataCoverAndThemeAfterReopen() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val name = "persistence-${UUID.randomUUID()}.db"
        var database = CatalogDatabase.open(context, name)
        try {
            val catalog = Catalog(RoomBookStore(database))
            val draft = BookDraft(title = "Obra offline", synopsis = "Sinopse revisável", genre = "Romance",
                language = "pt-BR", publisher = "Editora", year = "2026", isbn = "9780000000001", cover = byteArrayOf(1, 2, 3))
            val saved = catalog.save(draft) as SaveResult.Saved
            database.catalogDao().settings(SettingsRow(night = true))
            database.close()
            database = CatalogDatabase.open(context, name)
            val reopened = Catalog(RoomBookStore(database))
            val book = reopened.book(saved.book.id)!!
            assertEquals("Obra offline", book.title)
            assertNull(book.author)
            assertEquals("Sinopse revisável", book.metadata.synopsis)
            assertEquals("Romance", book.metadata.genre)
            assertEquals("pt-BR", book.metadata.language)
            assertEquals("Editora", book.metadata.publisher)
            assertEquals("2026", book.metadata.year)
            assertEquals("9780000000001", book.metadata.isbn)
            assertArrayEquals(byteArrayOf(1, 2, 3), book.metadata.cover)
            assertEquals(1, reopened.books().size)
            assertTrue(database.catalogDao().settings()!!.night)
            assertTrue(reopened.save(draft) is SaveResult.Duplicate)
            assertTrue(reopened.save(draft.copy(title = "Correção"), id = saved.book.id) is SaveResult.Saved)
            assertEquals(1, reopened.books().size)
        } finally {
            database.close()
            context.deleteDatabase(name)
        }
    }

    @Test fun realRoomRollsBackFailureAfterWrite() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val name = "rollback-${UUID.randomUUID()}.db"
        var database = CatalogDatabase.open(context, name)
        try {
            val store = RoomBookStore(database)
            val original = (Catalog(store).save(BookDraft(title = "Preservado")) as SaveResult.Saved).book
            val failing = object : BookStore by store {
                override suspend fun put(book: Book) {
                    store.put(book)
                    throw IOException("Injected storage failure after SQL write")
                }
            }
            assertTrue(Catalog(failing).save(BookDraft(title = "Não deve persistir"), id = original.id) is SaveResult.Failed)
            assertTrue(Catalog(failing).save(BookDraft(title = "Novo parcial")) is SaveResult.Failed)
            database.close()
            database = CatalogDatabase.open(context, name)
            val reopened = Catalog(RoomBookStore(database))
            assertEquals("Preservado", reopened.book(original.id)!!.title)
            assertEquals(1, reopened.books().size)
        } finally {
            database.close()
            context.deleteDatabase(name)
        }
    }
}
