package br.com.voxlibris.catalog

import java.util.UUID
import java.text.Normalizer
import java.util.Locale
import kotlinx.coroutines.CancellationException

data class BookDraft(
    val title: String = "",
    val author: String = "",
    val synopsis: String = "",
    val genre: String = "",
    val language: String = "",
    val publisher: String = "",
    val year: String = "",
    val isbn: String = "",
    val cover: ByteArray? = null,
    val bibliographicSource: String = "",
)

data class Book(val id: String, val title: String, val author: String?, val metadata: BookDraft)

interface BookStore {
    suspend fun books(): List<Book>
    suspend fun book(id: String): Book?
    suspend fun put(book: Book)
    suspend fun night(): Boolean
    suspend fun setNight(night: Boolean)
    suspend fun <T> transaction(block: suspend () -> T): T
}

sealed interface SaveResult {
    data class Saved(val book: Book) : SaveResult
    data class Invalid(val field: String, val message: String) : SaveResult
    data class Duplicate(val candidates: List<Book>) : SaveResult
    data object Missing : SaveResult
    data object Failed : SaveResult
}

/** Public catalog use cases; no Android, screen, file, or network dependency. */
class Catalog(private val store: BookStore) {
    suspend fun books(): List<Book> = store.books()
    suspend fun book(id: String): Book? = store.book(id)
    suspend fun night(): Boolean = store.night()
    suspend fun setNight(night: Boolean) = store.setNight(night)

    suspend fun save(draft: BookDraft, id: String? = null, allowDuplicate: Boolean = false): SaveResult = try {
        store.transaction {
        if (draft.title.isBlank()) return@transaction SaveResult.Invalid("title", "Informe o título para salvar.")
        if (id != null && store.book(id) == null) return@transaction SaveResult.Missing
        val clean = draft.copy(title = draft.title.trim(), author = draft.author.trim(),
            synopsis = draft.synopsis.trim(), genre = draft.genre.trim(), language = draft.language.trim(),
            publisher = draft.publisher.trim(), year = draft.year.trim(), isbn = draft.isbn.trim())
        val candidates = store.books().filter {
            it.id != id && (
                (clean.isbn.isNotBlank() && isbnKey(it.metadata.isbn) == isbnKey(clean.isbn)) ||
                (normalize(it.title) == normalize(clean.title) &&
                    (it.author.isNullOrBlank() || clean.author.isBlank() || normalize(it.author) == normalize(clean.author)))
                )
        }
        if (!allowDuplicate && candidates.isNotEmpty()) return@transaction SaveResult.Duplicate(candidates)
        val book = Book(id ?: UUID.randomUUID().toString(), clean.title, clean.author.ifBlank { null }, clean)
        store.put(book)
        SaveResult.Saved(book)
        }
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        SaveResult.Failed
    }

    private fun normalize(value: String): String = Normalizer.normalize(value, Normalizer.Form.NFD)
        .replace(Regex("\\p{M}"), "").lowercase(Locale.ROOT)
        .replace(Regex("[^\\p{L}\\p{N}]+"), " ").trim()

    private fun isbnKey(value: String) = value.filter { it.isLetterOrDigit() }.uppercase(Locale.ROOT)
}
