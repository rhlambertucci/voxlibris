package br.com.voxlibris.recommendation

import br.com.voxlibris.catalog.*
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

class CatalogChoicesTest {
    @Test fun blockingHidesAWorkFromDiscoveryButNotFromTheOwnCatalog() = runTest {
        val books = MemoryBookStore()
        val libraries = MemoryLibraryStore(books)
        val store = SuggestionMemoryStore(books, libraries)
        val catalog = Catalog(books)
        val readings = Readings(MemoryReadingStore())
        val owned = (catalog.save(BookDraft("Livro", "Autora")) as SaveResult.Saved).book
        store.putList(sampleList())
        assertEquals(SuggestionResult.Changed, Suggestions(store, catalog, Libraries(libraries)).block("item"))
        val choices = CatalogChoices(catalog, Libraries(libraries), readings, store)
        assertEquals(listOf(owned.id), choices.choose().map { it.book.id })
    }

    @Test fun ownCatalogRequestExcludesPreviousReadingsUnlessRereadsAreExplicit() = runTest {
        val books = MemoryBookStore()
        val libraries = MemoryLibraryStore(books)
        val store = SuggestionMemoryStore(books, libraries)
        val catalog = Catalog(books)
        val readings = Readings(MemoryReadingStore())
        books.put(Book("book", "Já lido", "Autora", BookDraft("Já lido", "Autora")))
        val unread = (catalog.save(BookDraft("Novo", "Autora")) as SaveResult.Saved).book
        readings.recordExternal("book", ReadingStatus.COMPLETED, confirmed = true)
        readings.changeStatus("book", ReadingStatus.WANT_TO_READ, confirmed = true)
        val choices = CatalogChoices(catalog, Libraries(libraries), readings, store)
        assertEquals(listOf(unread.id), choices.choose().map { it.book.id })
        assertEquals(2, choices.choose(includeRereads = true).size)
        assertTrue(choices.choose(includeRereads = true).first { it.book.id == "book" }.reread)
        assertTrue(store.workspace().lists.isEmpty())
        assertEquals(1, readings.history("book").records.size)
    }
}
