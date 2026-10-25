package br.com.voxlibris.catalog

/** Database boundary double. Disk persistence is verified separately with Room. */
class MemoryLibraryStore(private val books: BookStore) : LibraryStore {
    private val rows = linkedMapOf<String, Library>()
    private val memberships = linkedMapOf<String, Set<String>>()
    override suspend fun collections() = rows.values.sortedBy { it.name }
    override suspend fun collection(id: String) = rows[id]
    override suspend fun put(library: Library) { rows[library.id] = library }
    override suspend fun books(libraryId: String) = books.books().filter { libraryId in memberships[it.id].orEmpty() }
    override suspend fun forBook(bookId: String) = collections().filter { it.id in memberships[bookId].orEmpty() }
    override suspend fun bookExists(bookId: String) = books.book(bookId) != null
    override suspend fun replaceMemberships(bookId: String, libraryIds: Set<String>) {
        check(bookExists(bookId) && libraryIds.all { it in rows })
        memberships[bookId] = libraryIds.toSet()
    }
    override suspend fun delete(libraryId: String) {
        rows.remove(libraryId)
        memberships.replaceAll { _, ids -> ids - libraryId }
    }
    override suspend fun <T> transaction(block: suspend () -> T): T {
        val previousRows = rows.toMap()
        val previousMemberships = memberships.toMap()
        try { return block() } catch (failure: Throwable) {
            rows.clear(); rows.putAll(previousRows)
            memberships.clear(); memberships.putAll(previousMemberships)
            throw failure
        }
    }
}
