package br.com.voxlibris.catalog

import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test
import kotlinx.coroutines.CancellationException

class LibrariesTest {
    @Test fun missingReferencesLeaveExistingMembershipsUntouched() = runTest {
        val books = MemoryBookStore()
        val book = (Catalog(books).save(BookDraft(title = "Preservado")) as SaveResult.Saved).book
        val libraries = Libraries(MemoryLibraryStore(books))
        val library = (libraries.save("Mantida") as LibraryResult.Saved).library
        libraries.setMemberships(book.id, setOf(library.id))
        assertEquals(LibraryResult.Missing, libraries.setMemberships(book.id, setOf(library.id, "missing")))
        assertEquals(LibraryResult.Missing, libraries.setMemberships("missing", emptySet()))
        assertEquals(listOf(library), libraries.forBook(book.id))
        assertEquals(listOf(book), Catalog(books).books())
    }

    @Test fun failedRenameKeepsCollectionAndCancellationIsNotReportedAsFailure() = runTest {
        val store = MemoryLibraryStore(MemoryBookStore())
        val library = (Libraries(store).save("Original") as LibraryResult.Saved).library
        val failing = object : LibraryStore by store {
            override suspend fun put(library: Library) {
                store.put(library)
                throw java.io.IOException("After write")
            }
        }
        assertEquals(LibraryResult.Failed, Libraries(failing).save("Alterada", library.id))
        assertEquals(listOf(library), Libraries(store).collections())
        val cancelled = object : LibraryStore by store {
            override suspend fun put(library: Library) { throw CancellationException("Cancelled") }
        }
        try { Libraries(cancelled).save("Cancelada"); fail("Cancellation must propagate") }
        catch (_: CancellationException) { /* expected */ }
        assertEquals(listOf(library), Libraries(store).collections())
    }

    @Test fun deletingCollectionPreservesBookAndOtherMemberships() = runTest {
        val store = MemoryBookStore()
        val catalog = Catalog(store)
        val book = (catalog.save(BookDraft(title = "Preservado", author = "Autora", isbn = "123")) as SaveResult.Saved).book
        val libraries = Libraries(MemoryLibraryStore(store))
        val first = (libraries.save("Excluir") as LibraryResult.Saved).library
        val second = (libraries.save("Manter") as LibraryResult.Saved).library
        libraries.setMemberships(book.id, setOf(first.id, second.id))
        assertEquals(LibraryResult.Changed, libraries.delete(first.id))
        assertEquals(listOf(second), libraries.collections())
        assertEquals(listOf(second), libraries.forBook(book.id))
        assertEquals(listOf(book), libraries.books(second.id))
        libraries.delete(second.id)
        assertTrue(libraries.forBook(book.id).isEmpty())
        assertEquals(listOf(book), catalog.books())
        assertEquals(LibraryResult.Missing, libraries.delete(first.id))
    }

    @Test fun multipleCollectionsAndNoCollectionKeepOneIntactBook() = runTest {
        val store = MemoryBookStore()
        val catalog = Catalog(store)
        val book = (catalog.save(BookDraft(title = "Uma obra", synopsis = "Minha sinopse", cover = byteArrayOf(1, 2))) as SaveResult.Saved).book
        val libraries = Libraries(MemoryLibraryStore(store))
        val first = (libraries.save("Romance") as LibraryResult.Saved).library
        val second = (libraries.save("Favoritos") as LibraryResult.Saved).library
        assertTrue(libraries.forBook(book.id).isEmpty())
        assertEquals(LibraryResult.Changed, libraries.setMemberships(book.id, setOf(first.id, second.id)))
        assertEquals(setOf(first.id, second.id), libraries.forBook(book.id).map { it.id }.toSet())
        assertEquals(listOf(book), libraries.books(first.id))
        assertEquals(listOf(book), libraries.books(second.id))
        assertEquals(LibraryResult.Changed, libraries.setMemberships(book.id, setOf(second.id)))
        assertTrue(libraries.books(first.id).isEmpty())
        assertEquals(listOf(book), libraries.books(second.id))
        assertEquals(LibraryResult.Changed, libraries.setMemberships(book.id, emptySet()))
        assertTrue(libraries.forBook(book.id).isEmpty())
        assertEquals(listOf(book), catalog.books())
        assertEquals(book, catalog.book(book.id))
    }

    @Test fun createRenameAndConsultOfflineCollection() = runTest {
        val libraries = Libraries(MemoryLibraryStore(MemoryBookStore()))
        val created = libraries.save("  Ficção  ") as LibraryResult.Saved
        assertEquals("Ficção", libraries.collections().single().name)
        assertTrue(libraries.books(created.library.id).isEmpty())
        assertTrue(libraries.save("Romances", created.library.id) is LibraryResult.Saved)
        assertEquals(Library(created.library.id, "Romances"), libraries.collections().single())
        assertTrue(libraries.save("   ") is LibraryResult.Invalid)
        assertTrue(libraries.save("Ausente", "missing") is LibraryResult.Missing)
    }
}
