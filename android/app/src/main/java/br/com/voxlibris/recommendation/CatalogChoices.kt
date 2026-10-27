package br.com.voxlibris.recommendation

import br.com.voxlibris.catalog.*

data class CatalogChoice(val book: Book, val status: ReadingStatus, val reread: Boolean)

/** A separate local request. No catalog, history or ratings leave the device. */
class CatalogChoices(private val catalog: Catalog, private val libraries: Libraries,
    private val readings: Readings, private val suggestions: RecommendationStore) {
    suspend fun choose(includeRereads: Boolean = false, libraryId: String? = null): List<CatalogChoice> =
        suggestions.transaction {
            val blocked = suggestions.workspace().blocked.map { it.workKey }.toSet()
            val books = if (libraryId == null) catalog.books() else libraries.books(libraryId)
            books.mapNotNull { book ->
                if (Recommendations.workKey(book.title, book.author.orEmpty()) in blocked) return@mapNotNull null
                val history = readings.history(book.id)
                val reread = history.records.any { it.status == ReadingStatus.COMPLETED || it.status == ReadingStatus.ABANDONED }
                if (reread && !includeRereads) null else CatalogChoice(book, history.status, reread)
            }.sortedBy { it.book.title.lowercase(java.util.Locale.ROOT) }
        }
}
