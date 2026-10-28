package br.com.voxlibris.ui

import android.content.ContentResolver
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import br.com.voxlibris.backup.RestoreInspection
import br.com.voxlibris.backup.Restores
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

data class RestoreState(val busy: Boolean = false, val applying: Boolean = false,
    val inspection: RestoreInspection? = null, val message: String? = null)

class RestoreViewModel(private val restores: Restores, private val resolver: ContentResolver,
    private val restored: () -> Unit = {}) : ViewModel() {
    private val mutable = MutableStateFlow(RestoreState())
    val state = mutable.asStateFlow()
    private var job: Job? = null

    fun inspectPrevious() {
        if (state.value.busy) return
        mutable.value = RestoreState(busy = true, message = "Validando a cópia anterior deste aparelho…")
        job = viewModelScope.launch(start = CoroutineStart.UNDISPATCHED) {
            try {
                val preview = withContext(Dispatchers.IO) { restores.inspectPrevious() }
                mutable.value = RestoreState(inspection = preview)
            } catch (cancelled: CancellationException) {
                mutable.value = RestoreState(message = "Inspeção cancelada. Os dados atuais foram mantidos.")
                throw cancelled
            } catch (_: Exception) {
                mutable.value = RestoreState(message = "Não há cópia anterior válida disponível ou falta espaço para inspecioná-la. Os dados atuais foram mantidos.")
            } finally {
                if (!isActive) withContext(NonCancellable + Dispatchers.IO) { restores.discard() }
            }
        }
    }

    fun inspect(uri: Uri?, password: CharArray) {
        if (uri == null || state.value.busy) { password.fill('\u0000'); return }
        mutable.value = RestoreState(busy = true, message = "Autenticando e validando o backup…")
        job = viewModelScope.launch(start = CoroutineStart.UNDISPATCHED) {
            try {
                val preview = withContext(Dispatchers.IO) {
                    restores.inspect({ resolver.openInputStream(uri) ?: error("Arquivo indisponível") }, password)
                }
                mutable.value = RestoreState(inspection = preview)
            } catch (cancelled: CancellationException) {
                mutable.value = RestoreState(message = "Inspeção cancelada. Os dados atuais não foram substituídos.")
                throw cancelled
            } catch (_: Exception) {
                mutable.value = RestoreState(message = "Backup inválido ou incompatível. Confira a senha, a integridade e o espaço disponível. Os dados atuais não foram substituídos.")
            } finally {
                password.fill('\u0000')
                if (!isActive) withContext(NonCancellable + Dispatchers.IO) { restores.discard() }
            }
        }
    }

    fun confirm() {
        val preview = state.value.inspection ?: return
        if (state.value.busy) return
        mutable.update { it.copy(busy = true, applying = true) }
        job = viewModelScope.launch(start = CoroutineStart.UNDISPATCHED) {
            withContext(NonCancellable) {
                try {
                    withContext(Dispatchers.IO) { restores.confirm(preview) }
                    runCatching(restored)
                    mutable.value = RestoreState(message = "Restauração concluída sem fusão. Cópia de segurança anterior preservada no armazenamento privado. " +
                        "Credenciais, vozes e arquivos locais foram mantidos; áudio preparado precisa ser regenerado. " +
                        "Se faltar documento, reimporte o mesmo EPUB/PDF pelo Acervo. Em aparelho novo, conecte novamente o provedor em Perfil e instale a voz em Vozes.")
                } catch (_: Exception) {
                    mutable.value = RestoreState(message = "Não foi possível concluir a restauração. Os registros são protegidos por transação e a cópia anterior foi preservada quando preparada. " +
                        "Confira espaço disponível e reabra o app para recuperar configurações pendentes. Depois inspecione novamente; os dados podem ter mudado desde a confirmação.")
                }
            }
        }
    }

    fun discard() {
        if (state.value.applying) return
        job?.cancel()
        mutable.value = RestoreState()
        viewModelScope.launch(Dispatchers.IO) { restores.discard() }
    }

    override fun onCleared() {
        if (!state.value.applying) CoroutineScope(Dispatchers.IO).launch { restores.discard() }
    }

    companion object {
        fun factory(model: CatalogViewModel) = object : ViewModelProvider.Factory {
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                require(modelClass.isAssignableFrom(RestoreViewModel::class.java))
                @Suppress("UNCHECKED_CAST")
                return RestoreViewModel(model.restores(), model.getApplication<android.app.Application>().contentResolver,
                    model::restored) as T
            }
        }
    }
}
