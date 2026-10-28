package br.com.voxlibris.ui

import android.content.ContentResolver
import android.net.Uri
import android.provider.DocumentsContract
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import br.com.voxlibris.backup.*
import java.io.File
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

data class BackupState(val pending: Boolean? = null, val busy: Boolean = false,
    val choosingDestination: Boolean = false, val message: String? = null)

class BackupViewModel(private val backups: Backups, private val resolver: ContentResolver,
    private val changes: Flow<Unit>) : ViewModel() {
    private val mutable = MutableStateFlow(BackupState())
    val state = mutable.asStateFlow()
    private var password: CharArray? = null
    private var includeDocuments = true
    private var job: Job? = null

    suspend fun observeChanges() {
        try { changes.conflate().collectLatest { refresh() } }
        catch (cancelled: CancellationException) { throw cancelled }
        catch (_: Exception) { mutable.update { it.copy(pending = null) } }
    }

    suspend fun refresh() {
        try {
            val pending = withContext(Dispatchers.IO) { backups.pending() }
            mutable.update { it.copy(pending = pending) }
        } catch (cancelled: CancellationException) { throw cancelled }
        catch (_: Exception) { mutable.update { it.copy(pending = null) } }
    }

    fun chooseDestination(secret: CharArray, documents: Boolean): Boolean {
        if (state.value.busy || state.value.choosingDestination) { secret.fill('\u0000'); return false }
        if (secret.size < 8) {
            secret.fill('\u0000')
            mutable.update { it.copy(message = "Use uma senha com pelo menos 8 caracteres.") }
            return false
        }
        password?.fill('\u0000')
        password = secret
        includeDocuments = documents
        mutable.update { it.copy(choosingDestination = true, message = null) }
        return true
    }

    fun destination(uri: Uri?) {
        val secret = password
        password = null
        mutable.update { it.copy(choosingDestination = false) }
        if (uri == null || secret == null) {
            secret?.fill('\u0000')
            if (uri != null) viewModelScope.launch(Dispatchers.IO) { runCatching { DocumentsContract.deleteDocument(resolver, uri) } }
            mutable.update { it.copy(message = "Exportação cancelada. Os dados e backups anteriores foram preservados.") }
            return
        }
        mutable.update { it.copy(busy = true, message = "Preparando cópia protegida…") }
        var exportStarted = false
        job = viewModelScope.launch(start = CoroutineStart.UNDISPATCHED) {
            try {
                val report = withContext(Dispatchers.IO) {
                    exportStarted = true
                    backups.export(secret, includeDocuments, object : BackupDestination {
                        override suspend fun write(file: File) {
                            val output = resolver.openOutputStream(uri, "w") ?: error("Destino indisponível")
                            output.use { target -> file.inputStream().use { input ->
                                val buffer = ByteArray(64 * 1024)
                                while (true) {
                                    currentCoroutineContext().ensureActive()
                                    val count = input.read(buffer)
                                    if (count < 0) break
                                    target.write(buffer, 0, count)
                                }
                            } }
                        }
                        override suspend fun abort() { DocumentsContract.deleteDocument(resolver, uri) }
                    })
                }
                mutable.update { it.copy(message = "Backup exportado: ${report.documents} documento(s), ${report.bytes} bytes. " +
                    "PBKDF2: ${report.iterations} iterações em ${report.derivationMs} ms (${report.provider})." +
                    (if (!includeDocuments) " Documentos não incluídos; será necessário reimportá-los em outro aparelho." else "") +
                    (if (report.missingDocuments > 0) " ${report.missingDocuments} documento(s) estavam ausentes e precisam ser reimportados." else "")) }
            } catch (cancelled: CancellationException) {
                mutable.update { it.copy(message = "Exportação cancelada. Dados e backups anteriores preservados.") }
                throw cancelled
            } catch (_: Exception) {
                mutable.update { it.copy(message = "Não foi possível exportar. Confira espaço, destino e integridade dos documentos. " +
                    "Dados e backups anteriores preservados; um arquivo parcial pode precisar ser removido do destino.") }
            } finally {
                secret.fill('\u0000')
                mutable.update { it.copy(busy = false) }
                withContext(NonCancellable) {
                    if (!exportStarted) withContext(Dispatchers.IO) { runCatching { DocumentsContract.deleteDocument(resolver, uri) } }
                    refresh()
                }
            }
        }
    }

    fun cancel() { job?.cancel() }
    override fun onCleared() { password?.fill('\u0000') }

    companion object {
        fun factory(model: CatalogViewModel) = object : ViewModelProvider.Factory {
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                require(modelClass.isAssignableFrom(BackupViewModel::class.java))
                @Suppress("UNCHECKED_CAST")
                return BackupViewModel(model.backups(), model.getApplication<android.app.Application>().contentResolver,
                    model.backupChanges()) as T
            }
        }
    }
}
