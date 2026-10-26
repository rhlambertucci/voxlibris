package br.com.voxlibris.catalog

import java.util.UUID
import kotlinx.coroutines.CancellationException

data class Library(val id: String, val name: String)

/** Storage boundary for collections. Books remain owned by the catalog. */
interface LibraryStore {
    suspend fun collections(): List<Library>
    suspend fun collection(id: String): Library?
    suspend fun put(library: Library)
    suspend fun books(libraryId: String): List<Book>
    suspend fun forBook(bookId: String): List<Library>
    suspend fun bookExists(bookId: String): Boolean
    suspend fun replaceMemberships(bookId: String, libraryIds: Set<String>)
    suspend fun delete(libraryId: String)
    suspend fun <T> transaction(block: suspend () -> T): T
}

sealed interface LibraryResult {
    data class Saved(val library: Library) : LibraryResult
    data object Changed : LibraryResult
    data object Invalid : LibraryResult
    data object Missing : LibraryResult
    data object Failed : LibraryResult
}

/** Public offline collection use cases, independent of Android and screens. */
class Libraries(private val store: LibraryStore) {
    suspend fun collections(): List<Library> = store.collections()
    suspend fun books(libraryId: String): List<Book> = store.books(libraryId)
    suspend fun forBook(bookId: String): List<Library> = store.forBook(bookId)

    suspend fun delete(id: String): LibraryResult = mutate {
        if (store.collection(id) == null) return@mutate LibraryResult.Missing
        store.delete(id)
        LibraryResult.Changed
    }

    /** Replace all memberships atomically, including the choice of no collection. */
    suspend fun setMemberships(bookId: String, libraryIds: Set<String>): LibraryResult = mutate {
        if (!store.bookExists(bookId)) return@mutate LibraryResult.Missing
        for (id in libraryIds) {
            if (store.collection(id) == null) return@mutate LibraryResult.Missing
        }
        store.replaceMemberships(bookId, libraryIds)
        LibraryResult.Changed
    }

    suspend fun save(name: String, id: String? = null): LibraryResult = mutate {
        if (name.isBlank()) return@mutate LibraryResult.Invalid
        if (id != null && store.collection(id) == null) return@mutate LibraryResult.Missing
        val library = Library(id ?: UUID.randomUUID().toString(), name.trim())
        store.put(library)
        LibraryResult.Saved(library)
    }

    private suspend fun mutate(block: suspend () -> LibraryResult): LibraryResult = try {
        store.transaction(block)
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        LibraryResult.Failed
    }
}
