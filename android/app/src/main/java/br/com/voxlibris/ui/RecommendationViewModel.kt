package br.com.voxlibris.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import br.com.voxlibris.profile.GenerationProblem
import br.com.voxlibris.profile.GenerationResult
import br.com.voxlibris.profile.ReaderProfile
import br.com.voxlibris.recommendation.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class RecommendationState(
    val loading: Boolean = true,
    val busy: Boolean = false,
    val workspace: RecommendationWorkspace = RecommendationWorkspace(),
    val request: String = "Sugira minhas próximas leituras",
    val summary: String = "",
    val context: String = "",
    val focus: RecommendationFocus = RecommendationFocus.BALANCED,
    val preview: RecommendationPreview? = null,
    val error: String? = null,
    val message: String? = null,
)

/** Explicit review and authorization around a single recommendation request. */
class RecommendationViewModel(
    private val recommendations: Recommendations,
    private val profile: suspend () -> ReaderProfile = { ReaderProfile() },
    private val requestContext: suspend () -> String = { "" },
) : ViewModel() {
    private val mutable = MutableStateFlow(RecommendationState())
    val state = mutable.asStateFlow()

    init {
        viewModelScope.launch {
            recommendations.busy.collect { busy -> mutable.update { it.copy(busy = busy) } }
        }
        reload()
    }

    fun reload() {
        viewModelScope.launch {
            mutable.update { it.copy(loading = true, error = null) }
            try {
                val declared = profile()
                mutable.update { it.copy(workspace = recommendations.current(),
                    summary = Recommendations.summaryFor(declared), context = requestContext(), loading = false) }
            } catch (cancelled: CancellationException) { throw cancelled
            } catch (_: Exception) {
                mutable.update { it.copy(loading = false,
                    error = "Não foi possível abrir as recomendações. Seus dados continuam guardados neste aparelho.") }
            }
        }
    }

    fun contextChanged(text: String) {
        if (text != mutable.value.context) mutable.update { it.copy(context = text, preview = null) }
    }

    fun changeRequest(text: String) {
        if (!state.value.busy) mutable.update { it.copy(request = text, preview = null, error = null) }
    }

    fun changeFocus(focus: RecommendationFocus) {
        if (!state.value.busy) mutable.update { it.copy(focus = focus, preview = null, error = null) }
    }

    fun prepare() {
        if (state.value.busy) return
        val request = state.value.request.trim()
        if (request.isBlank() || request.length > 8_000) {
            mutable.update { it.copy(error = "Informe um pedido de até 8.000 caracteres.") }
            return
        }
        recommendations.discardPreview()
        viewModelScope.launch {
            mutable.update { it.copy(error = null, message = null) }
            try {
                val declared = profile()
                val summary = Recommendations.summaryFor(declared)
                val preview = recommendations.prepare(RecommendationDraft(request, summary, requestContext(),
                    state.value.focus))
                if (preview == null) mutable.update { it.copy(error = "Revise o pedido e tente novamente.") }
                else mutable.update { it.copy(preview = preview, summary = summary, context = preview.input.context) }
            } catch (cancelled: CancellationException) { throw cancelled
            } catch (_: Exception) {
                mutable.update { it.copy(error = "Não foi possível preparar a prévia. Tente novamente.") }
            }
        }
    }

    fun editPreview() {
        recommendations.discardPreview()
        mutable.update { it.copy(preview = null, error = null) }
    }

    fun send(confirmAboveLimit: Boolean) {
        val preview = state.value.preview ?: return
        if (state.value.busy) return
        viewModelScope.launch {
            mutable.update { it.copy(error = null, message = null) }
            try {
                val result = recommendations.send(preview.id, authorize = true, confirmAboveLimit = confirmAboveLimit)
                if (result != GenerationResult.CostConfirmationRequired && result != GenerationResult.Busy) {
                    mutable.update { it.copy(preview = null, workspace = recommendations.current()) }
                }
                if (result == GenerationResult.Saved) {
                    mutable.update { it.copy(message = "Lista guardada neste aparelho para consulta offline.") }
                } else if (result == GenerationResult.Failed) {
                    mutable.update { it.copy(error = failure(result)) }
                }
            } catch (cancelled: CancellationException) { throw cancelled
            } catch (_: Exception) {
                mutable.update { it.copy(error = "Não foi possível concluir. O estado anterior foi preservado.") }
            }
        }
    }

    private fun failure(result: GenerationResult): String = when (result) {
        GenerationResult.Busy -> "Já há um pedido em andamento. Aguarde a conclusão."
        GenerationResult.PreviewRequired -> "A prévia mudou ou já foi usada. Revise o pedido e autorize novamente."
        GenerationResult.CostConfirmationRequired -> "O custo estimado ultrapassa seu limite. Confirme esse custo para enviar."
        GenerationResult.Invalid -> "Confira o pedido e o contexto antes de continuar."
        GenerationResult.Failed -> when (recommendations.lastProblem) {
            GenerationProblem.ACCESS -> "Conecte ou renove o acesso em Perfil antes de pedir recomendações. Nenhuma renovação é automática."
            GenerationProblem.NETWORK -> "A conexão com o provedor falhou. A lista anterior foi preservada e não houve repetição automática."
            GenerationProblem.LIMIT -> "O provedor informou um limite de uso. Nenhuma nova tentativa foi feita."
            GenerationProblem.UNAVAILABLE -> "Os catálogos bibliográficos ficaram indisponíveis. Somente obras já confirmadas permanecem; nenhuma vaga foi preenchida."
            GenerationProblem.INVALID_RESPONSE -> "A resposta do modelo não pôde ser validada. A lista anterior foi preservada e nenhum candidato incerto entrou."
            else -> "Não foi possível guardar a lista. O estado anterior foi preservado."
        }
        else -> "Revise e autorize o pedido para continuar."
    }

    companion object {
        fun factory(catalog: CatalogViewModel) = viewModelFactory {
            initializer { RecommendationViewModel(catalog.recommendations(), catalog::recommendationProfile,
                catalog::recommendationContext) }
        }
    }
}
