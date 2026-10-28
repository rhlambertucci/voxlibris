package br.com.voxlibris.catalog

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

class StorageManagementTest {
    @Test fun `book deletion requires confirmation before any change`() = runTest {
        val store = StorageFixture()
        assertEquals(RemovalResult.ConfirmationRequired, StorageManagement(store).remove("book", Removal.BOOK))
        assertTrue(store.book)
        assertTrue(store.pending)
    }

    @Test fun `audio removal preserves document and book and reports pending cleanup honestly`() = runTest {
        val store = StorageFixture().apply { cleanupFails = true }
        val storage = StorageManagement(store)
        assertEquals(RemovalResult.Removed(true), storage.remove("book", Removal.AUDIO))
        assertTrue(store.book)
        assertTrue(store.document)
        assertFalse(store.audio)
        store.cleanupFails = false
        assertEquals(RemovalResult.Removed(false), storage.retryCleanup())
        assertFalse(store.pending)
    }

    @Test fun `transaction failure leaves book and document available`() = runTest {
        val store = StorageFixture().apply { writeFails = true }
        assertEquals(RemovalResult.Failed, StorageManagement(store).remove("book", Removal.BOOK, true))
        assertTrue(store.book)
        assertTrue(store.document)
        assertTrue(store.audio)
    }

    @Test fun `active reader and ongoing import prevent removal without changing data`() = runTest {
        val store = StorageFixture()
        val storage = StorageManagement(store)
        val reader = Any()
        StorageAccess.readerOpened(reader)
        try { assertEquals(RemovalResult.Busy, storage.remove("book", Removal.DOCUMENT)) }
        finally { StorageAccess.readerClosed(reader) }
        StorageAccess.gate.lock()
        try { assertEquals(RemovalResult.Busy, storage.remove("book", Removal.AUDIO)) }
        finally { StorageAccess.gate.unlock() }
        assertTrue(store.document)
        assertTrue(store.audio)
    }

    @Test fun `missing book is reported and document removal keeps book and audio`() = runTest {
        val store = StorageFixture()
        val storage = StorageManagement(store)
        assertEquals(RemovalResult.Removed(false), storage.remove("book", Removal.DOCUMENT))
        assertFalse(store.document)
        assertTrue(store.book)
        assertTrue(store.audio)
        assertEquals(RemovalResult.Removed(false), storage.remove("book", Removal.BOOK, true))
        assertEquals(RemovalResult.MissingBook, storage.remove("book", Removal.AUDIO))
    }

    private class StorageFixture : StorageStore {
        var book = true
        var document = true
        var audio = true
        var pending = true
        var cleanupFails = false
        var writeFails = false
        override suspend fun inventory() = StorageInventory(10, 20, 30, 40, 50, if (pending) 1 else 0)
        override suspend fun remove(bookId: String, removal: Removal): Boolean {
            if (writeFails) error("Full")
            if (!book) return false
            when (removal) {
                Removal.AUDIO -> audio = false
                Removal.DOCUMENT -> document = false
                Removal.BOOK -> { book = false; document = false; audio = false }
            }
            return true
        }
        override suspend fun cleanup(): Boolean {
            if (cleanupFails) error("Cannot unlink")
            pending = false
            return true
        }
    }
}
