package br.com.voxlibris.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import br.com.voxlibris.access.ProviderAccess
import br.com.voxlibris.data.AndroidCredentialStore
import br.com.voxlibris.data.SiwcProvider
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class AccessViewModel @JvmOverloads constructor(
    application: Application,
    private val access: ProviderAccess = ProviderAccess(AndroidCredentialStore(application), SiwcProvider()),
) : AndroidViewModel(application) {
    val state = access.state
    private val browserFailure = MutableStateFlow(false)
    val browserUnavailable = browserFailure.asStateFlow()
    private var waiting: Job? = null

    init { reload() }
    fun reload() { viewModelScope.launch { access.load() } }
    fun connect(openBrowser: (String) -> Unit) {
        browserFailure.value = false
        viewModelScope.launch {
            val url = access.connect() ?: return@launch
            try { openBrowser(url)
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
    override fun onCleared() { access.close() }
}
