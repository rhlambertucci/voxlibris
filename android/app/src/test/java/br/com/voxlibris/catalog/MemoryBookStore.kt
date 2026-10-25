package br.com.voxlibris.catalog

/** Storage boundary double; real persistence is tested separately on Android. */
class MemoryBookStore : BookStore {
    private val rows = linkedMapOf<String, Book>()
    private var night = false
    override suspend fun books() = rows.values.toList()
    override suspend fun book(id: String) = rows[id]
    override suspend fun night() = night
    override suspend fun setNight(night: Boolean) { this.night = night }
    override suspend fun put(book: Book) { rows[book.id] = book }
    override suspend fun <T> transaction(block: suspend () -> T): T {
        val previous = rows.toMap()
        try { return block() } catch (failure: Throwable) {
            rows.clear()
            rows.putAll(previous)
            throw failure
        }
    }
}
