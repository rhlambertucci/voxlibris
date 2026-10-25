package br.com.voxlibris.ui

import android.app.Application
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import br.com.voxlibris.catalog.*
import br.com.voxlibris.data.*
import java.io.ByteArrayOutputStream
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

data class CatalogState(
    val loading: Boolean = true,
    val loadError: String? = null,
    val books: List<Book> = emptyList(),
    val night: Boolean = false,
    val page: String = "Início",
    val selected: Book? = null,
    val draft: BookDraft? = null,
    val editingId: String? = null,
    val busy: Boolean = false,
    val error: String? = null,
    val invalidField: String? = null,
    val duplicates: List<Book> = emptyList(),
)

class CatalogViewModel @JvmOverloads constructor(
    application: Application,
    private val database: CatalogDatabase = CatalogDatabase.open(application),
) : AndroidViewModel(application) {
    private val catalog = Catalog(RoomBookStore(database))
    private val mutable = MutableStateFlow(CatalogState())
    val state: StateFlow<CatalogState> = mutable.asStateFlow()

    init { reload() }

    fun reload() {
        mutable.update { it.copy(loading = true, loadError = null, error = null) }
        viewModelScope.launch {
            try {
                val books = catalog.books()
                val night = database.catalogDao().settings()?.night ?: false
                mutable.update { it.copy(books = books, night = night, loading = false) }
            } catch (cancelled: CancellationException) { throw cancelled
            } catch (_: Exception) {
                mutable.update { it.copy(loading = false, loadError = "Não foi possível abrir o acervo. Tente novamente. Seus dados não foram apagados.") }
            }
        }
    }

    fun navigate(page: String) { mutable.update { it.copy(page = page, selected = null, error = null) } }
    fun open(book: Book) { mutable.update { it.copy(selected = book, error = null) } }
    fun edit(book: Book? = null) {
        mutable.update { it.copy(draft = book?.metadata ?: BookDraft(), editingId = book?.id,
            error = null, invalidField = null, duplicates = emptyList()) }
    }
    fun change(draft: BookDraft) { mutable.update { it.copy(draft = draft, error = null, invalidField = null, duplicates = emptyList()) } }
    fun cancelDuplicates() { mutable.update { it.copy(duplicates = emptyList()) } }
    fun back() {
        if (state.value.busy) return
        mutable.update {
            when {
                it.draft != null -> it.copy(draft = null, editingId = null, error = null, invalidField = null, duplicates = emptyList())
                it.selected != null -> it.copy(selected = null, error = null)
                else -> it.copy(page = "Início", error = null)
            }
        }
    }

    fun save(allowDuplicate: Boolean = false) {
        val current = state.value
        val draft = current.draft ?: return
        if (current.busy) return
        mutable.update { it.copy(busy = true, error = null, duplicates = emptyList()) }
        viewModelScope.launch {
            when (val result = catalog.save(draft, current.editingId, allowDuplicate)) {
                is SaveResult.Saved -> {
                    // A successful commit is never reported as a failed write if a later refresh fails.
                    mutable.update { it.copy(busy = false, draft = null, editingId = null,
                        selected = result.book, page = "Acervo", invalidField = null,
                        books = (it.books.filterNot { book -> book.id == result.book.id } + result.book).sortedBy { book -> book.title.lowercase() }) }
                }
                is SaveResult.Invalid -> mutable.update { it.copy(busy = false, error = result.message, invalidField = result.field) }
                is SaveResult.Duplicate -> mutable.update { it.copy(busy = false, duplicates = result.candidates) }
                SaveResult.Missing -> mutable.update { it.copy(busy = false, error = "Este livro não está disponível. Volte ao acervo e abra o cadastro novamente.") }
                SaveResult.Failed -> mutable.update { it.copy(busy = false, error = "Não foi possível salvar. Libere espaço no aparelho e toque em Salvar livro para tentar novamente. Suas alterações continuam aqui.") }
            }
        }
    }

    fun theme(night: Boolean) {
        if (state.value.busy) return
        mutable.update { it.copy(busy = true, error = null) }
        viewModelScope.launch {
            try {
                database.catalogDao().settings(SettingsRow(night = night))
                mutable.update { it.copy(night = night, busy = false) }
            } catch (cancelled: CancellationException) { throw cancelled
            } catch (_: Exception) {
                mutable.update { it.copy(busy = false, error = "Não foi possível guardar o tema. Libere espaço e tente selecionar o tema novamente.") }
            }
        }
    }

    fun importCover(uri: Uri) {
        if (state.value.busy || state.value.draft == null) return
        mutable.update { it.copy(busy = true, error = null) }
        viewModelScope.launch {
            try {
                val bytes = withContext(Dispatchers.IO) { readCover(uri) }
                mutable.update { it.copy(busy = false, draft = it.draft?.copy(cover = bytes)) }
            } catch (cancelled: CancellationException) { throw cancelled
            } catch (_: Exception) {
                mutable.update { it.copy(busy = false, error = "Não foi possível abrir essa imagem. Escolha outra capa ou continue sem capa.") }
            }
        }
    }

    private fun readCover(uri: Uri): ByteArray {
        val resolver = getApplication<Application>().contentResolver
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri).use { BitmapFactory.decodeStream(it, null, bounds) }
        require(bounds.outWidth > 0 && bounds.outHeight > 0)
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / sample > 640) sample *= 2
        val options = BitmapFactory.Options().apply { inSampleSize = sample }
        val bitmap = resolver.openInputStream(uri).use { BitmapFactory.decodeStream(it, null, options) }
            ?: error("Invalid image")
        return try {
            ByteArrayOutputStream().use { output ->
                check(bitmap.compress(Bitmap.CompressFormat.JPEG, 80, output))
                output.toByteArray().also { require(it.size <= 300_000) }
            }
        } finally { bitmap.recycle() }
    }

    override fun onCleared() { database.close() }
}
