package br.com.voxlibris.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import br.com.voxlibris.access.ActiveProviderStore
import br.com.voxlibris.access.AiProvider
import br.com.voxlibris.access.GeminiAccess
import br.com.voxlibris.access.GeminiModel
import br.com.voxlibris.access.ProviderAccess
import br.com.voxlibris.data.AndroidCredentialStore
import br.com.voxlibris.data.AndroidGeminiCredentialStore
import br.com.voxlibris.data.FileActiveProviderStore
import br.com.voxlibris.data.GeminiApiKeyVerifier
import br.com.voxlibris.data.SiwcProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class AccessViewModel @JvmOverloads constructor(
    application: Application,
    private val access: ProviderAccess = ProviderAccess(AndroidCredentialStore(application), SiwcProvider()),
    private val geminiAccess: GeminiAccess = GeminiAccess(AndroidGeminiCredentialStore(application), GeminiApiKeyVerifier()),
    private val activeProviderStore: ActiveProviderStore = FileActiveProviderStore(application),
) : AndroidViewModel(application) {
    val state = access.state
    val geminiState = geminiAccess.state
    private val activeProviderFlow = MutableStateFlow(AiProvider.CHATGPT)
    val activeProvider = activeProviderFlow.asStateFlow()
    private val browserFailure = MutableStateFlow(false)
    val browserUnavailable = browserFailure.asStateFlow()
    private var waiting: Job? = null

    init { reload() }

    fun reload() {
        viewModelScope.launch {
            activeProviderFlow.value = try {
                activeProviderStore.read()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                AiProvider.CHATGPT
            }
            access.load()
            geminiAccess.load()
        }
    }

    fun selectProvider(provider: AiProvider) {
        viewModelScope.launch {
            try {
                activeProviderStore.write(provider)
                activeProviderFlow.value = provider
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                // Keep previous active provider when storage write fails.
            }
        }
    }

    fun connect(openBrowser: (String) -> Unit) {
        browserFailure.value = false
        viewModelScope.launch {
            val url = access.connect() ?: return@launch
            try {
                openBrowser(url)
            } catch (_: Exception) {
                access.cancel()
                browserFailure.value = true
                return@launch
            }
            waiting = viewModelScope.launch { access.awaitReturn() }
        }
    }

    fun complete() { viewModelScope.launch { access.complete() } }
    fun cancel() { viewModelScope.launch { access.cancel(); waiting?.cancel() } }
    fun renew() { viewModelScope.launch { access.renew() } }
    fun revoke() { viewModelScope.launch { access.revoke() } }
    fun removeLocal() { viewModelScope.launch { access.removeLocal(); waiting?.cancel() } }
    fun acknowledgePlanNotice() { viewModelScope.launch { access.acknowledgePlanNotice() } }

    fun saveGeminiKey(rawKey: String, onSaved: () -> Unit = {}) {
        viewModelScope.launch {
            if (geminiAccess.saveKey(rawKey)) onSaved()
        }
    }
    fun selectGeminiModel(model: GeminiModel) { viewModelScope.launch { geminiAccess.selectModel(model) } }
    fun verifyGeminiKey() { viewModelScope.launch { geminiAccess.verify() } }
    fun removeGeminiLocal() { viewModelScope.launch { geminiAccess.removeLocal() } }
    fun acknowledgeGeminiBillingNotice() { viewModelScope.launch { geminiAccess.acknowledgeBillingNotice() } }

    override fun onCleared() { access.close() }
}
