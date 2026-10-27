package br.com.voxlibris.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.room.withTransaction
import br.com.voxlibris.data.*
import br.com.voxlibris.reader.*
import java.io.File
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.readium.r2.shared.publication.Publication

data class ReaderState(val loading: Boolean = true, val title: String = "Leitura silenciosa",
    val session: SilentSession? = null, val night: Boolean = false, val font: Double = 1.0,
    val review: Boolean = false, val error: String? = null, val note: String? = null)

class ReaderViewModel(application: Application) : AndroidViewModel(application) {
    private val database = CatalogDatabase.open(application)
    private val publications = ReadiumPublications(application)
    private val sessions = ReadingSessions(RoomSessionStore(database),
        PrivateDocuments(File(application.filesDir, "documents")),
        BookFileReader(publications, PdfIndex(AndroidPdfExtractor(application))))
    private val mutable = MutableStateFlow(ReaderState())
    val state = mutable.asStateFlow()
    var publication: Publication? = null
        private set
    private val writes = Mutex()
    private var loading = false
    var navigationEnabled = false

    fun load(bookId: String, confirmEdition: Boolean = false) {
        if (loading || state.value.session != null) return
        loading = true
        mutable.update { it.copy(loading = true, review = false, error = null) }
        viewModelScope.launch {
            try {
                val book = database.catalogDao().book(bookId) ?: error("Missing book")
                val night = database.catalogDao().settings()?.night ?: false
                val font = database.sessionDao().appearance()?.fontScale ?: 1.0
                mutable.update { it.copy(title = book.title, night = night, font = font) }
                when (val result = sessions.open(bookId, confirmEdition)) {
                    is OpenResult.Opened -> {
                        if (result.session.document.format == "EPUB") publication = publications.open(result.session.file)
                        navigationEnabled = result.session.document.format == "PDF"
                        mutable.update { it.copy(session = result.session, loading = false) }
                    }
                    OpenResult.EditionReviewRequired -> mutable.update { it.copy(loading = false, review = true) }
                    else -> error("Cannot open document")
                }
            } catch (cancelled: CancellationException) { throw cancelled
            } catch (_: Exception) {
                mutable.update { it.copy(loading = false, error = "Não foi possível abrir o arquivo. Volte ao livro e importe uma cópia válida. Seus dados e o ponto anterior foram preservados.") }
            } finally { loading = false }
        }
    }

    fun checkpoint(point: ReadingPoint) {
        val session = state.value.session ?: return
        if (!navigationEnabled) return
        viewModelScope.launch {
            writes.withLock {
                if (sessions.checkpoint(session, point)) mutable.update { it.copy(session = it.session?.copy(point = point), error = null) }
                else mutable.update { it.copy(error = "Não foi possível guardar a posição. Libere espaço e avance novamente para tentar salvar.") }
            }
        }
    }

    fun appearance(night: Boolean = state.value.night, font: Double = state.value.font) {
        navigationEnabled = false
        viewModelScope.launch {
            writes.withLock {
                try {
                    database.withTransaction {
                        database.catalogDao().settings(SettingsRow(night = night))
                        database.sessionDao().appearance(ReaderAppearanceRow(fontScale = font.coerceIn(0.8, 2.0)))
                    }
                    mutable.update { it.copy(night = night, font = font.coerceIn(0.8, 2.0), error = null) }
                } catch (cancelled: CancellationException) { throw cancelled
                } catch (_: Exception) { mutable.update { it.copy(error = "Não foi possível guardar a aparência. Libere espaço e tente novamente.") } }
            }
        }
    }

    fun note(text: String?) { mutable.update { it.copy(note = text) } }
    suspend fun flush() { writes.withLock { } }
    override fun onCleared() { publication?.close(); database.close() }
}
