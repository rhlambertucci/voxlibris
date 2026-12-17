package br.com.voxlibris.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import br.com.voxlibris.access.ActiveDestination
import br.com.voxlibris.access.AiProvider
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
    val section: SuggestionSection = SuggestionSection.DISCOVER,
    val selectedListId: String? = null,
    val deleteListId: String? = null,
    val managing: Boolean = false,
    val choices: List<CatalogChoice>? = null,
    val includeRereads: Boolean = false,
    val libraryId: String? = null,
    val destination: ActiveDestination = ActiveDestination.CHATGPT_DEFAULT,
)

enum class SuggestionSection(val label: String) {
    DISCOVER("Descobrir novas obras"), CATALOG("O que ler do meu acervo"), HISTORY("Histórico de listas"),
    DEFERRED("Sugestões adiadas"), BLOCKED("Obras bloqueadas")
}

/** Explicit review and authorization around a single recommendation request. */
class RecommendationViewModel(
    private val recommendations: Recommendations,
    private val profile: suspend () -> ReaderProfile = { ReaderProfile() },
    private val requestContext: suspend () -> String = { "" },
    private val suggestions: Suggestions? = null,
    private val catalogChoices: CatalogChoices? = null,
    private val destination: suspend () -> ActiveDestination = { ActiveDestination.CHATGPT_DEFAULT },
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
                val activeDestination = safeDestination()
                val destinationChanged = activeDestination != state.value.destination
                if (destinationChanged && state.value.preview != null) {
                    recommendations.discardPreview()
                }
                mutable.update {
                    it.copy(
                        workspace = recommendations.current(),
                        summary = Recommendations.summaryFor(declared),
                        context = requestContext(),
                        destination = activeDestination,
                        preview = if (destinationChanged) null else it.preview,
                        loading = false,
                    )
                }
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

    fun section(section: SuggestionSection) {
        if (state.value.busy || state.value.managing) return
        editPreview()
        mutable.update { it.copy(section = section, selectedListId = null, choices = null, message = null, error = null) }
        reload()
    }
    fun selectList(id: String?) { mutable.update { it.copy(selectedListId = id) } }
    fun confirmDelete(id: String?) { if (!state.value.managing) mutable.update { it.copy(deleteListId = id) } }
    fun postpone(id: String) = manage { postpone(id) }
    fun recover(id: String) = manage { recover(id) }
    fun block(id: String) = manage { block(id) }
    fun unblock(key: String) = manage { unblock(key) }
    fun deleteList() {
        val id = state.value.deleteListId ?: return
        manage { deleteList(id, confirmed = true) }
    }

    private fun manage(action: suspend Suggestions.() -> SuggestionResult) {
        val useCases = suggestions ?: return
        if (state.value.managing || state.value.busy) return
        mutable.update { it.copy(managing = true, error = null, message = null) }
        viewModelScope.launch {
            try {
                val result = useCases.action()
                mutable.update { it.copy(managing = false, workspace = useCases.current(), deleteListId = null,
                    message = if (result == SuggestionResult.Changed) "Escolha guardada neste aparelho." else null,
                    error = if (result != SuggestionResult.Changed) "Não foi possível alterar esta sugestão. Atualize as listas e tente novamente." else null) }
            } catch (cancelled: CancellationException) { throw cancelled
            } catch (_: Exception) {
                mutable.update { it.copy(managing = false, error = "Não foi possível atualizar as listas. Tente novamente.") }
            }
        }
    }

    fun rereads(include: Boolean) { mutable.update { it.copy(includeRereads = include, choices = null) } }
    fun library(id: String?) { mutable.update { it.copy(libraryId = id, choices = null) } }
    fun chooseCatalog() {
        val useCases = catalogChoices ?: return
        if (state.value.managing) return
        val current = state.value
        mutable.update { it.copy(managing = true, error = null) }
        viewModelScope.launch {
            try {
                val choices = useCases.choose(current.includeRereads, current.libraryId)
                mutable.update { it.copy(managing = false, choices = choices) }
            } catch (cancelled: CancellationException) { throw cancelled
            } catch (_: Exception) {
                mutable.update { it.copy(managing = false, error = "Não foi possível consultar o acervo. Tente novamente.") }
            }
        }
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
                val activeDestination = safeDestination()
                val preview = recommendations.prepare(RecommendationDraft(request, summary, requestContext(),
                    state.value.focus))
                if (preview == null) mutable.update { it.copy(error = "Revise o pedido e tente novamente.", destination = activeDestination) }
                else mutable.update { it.copy(preview = preview, summary = summary, context = preview.input.context, destination = activeDestination) }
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
                val activeDestination = safeDestination()
                if (activeDestination != state.value.destination) {
                    recommendations.discardPreview()
                    mutable.update {
                        it.copy(
                            preview = null,
                            destination = activeDestination,
                            error = failure(GenerationResult.PreviewRequired),
                        )
                    }
                    return@launch
                }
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
            GenerationProblem.LIMIT -> when (state.value.destination.provider) {
                AiProvider.CHATGPT ->
                    "O provedor informou um limite de uso. Nenhuma nova tentativa foi feita. Confira os limites para apps nas configurações do ChatGPT ou tente novamente mais tarde."
                AiProvider.GEMINI ->
                    "O provedor informou um limite de uso. Nenhuma nova tentativa foi feita. Confira os limites e créditos no Google AI Studio ou tente novamente mais tarde."
            }
            GenerationProblem.UNAVAILABLE -> if (recommendations.lastRequestedCount == 0) {
                when (state.value.destination.provider) {
                    AiProvider.CHATGPT ->
                        "O uso do plano ou o provedor está indisponível para este pedido. Nenhuma nova tentativa foi feita. Confira seu acesso em Perfil ou tente novamente mais tarde."
                    AiProvider.GEMINI ->
                        "O modelo ou provedor Gemini está indisponível para este pedido. Nenhuma nova tentativa foi feita. Confira o modelo e os créditos em Perfil ou tente novamente mais tarde."
                }
            } else {
                "Os catálogos bibliográficos ficaram indisponíveis. Somente obras já confirmadas permanecem; nenhuma vaga foi preenchida. Tente um novo pedido mais tarde."
            }
            GenerationProblem.INVALID_RESPONSE -> "A resposta do modelo não pôde ser validada. A lista anterior foi preservada e nenhum candidato incerto entrou."
            else -> "Não foi possível guardar a lista. O estado anterior foi preservado."
        }
        else -> "Revise e autorize o pedido para continuar."
    }

    private suspend fun safeDestination(): ActiveDestination = try {
        destination()
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        state.value.destination
    }

    companion object {
        fun factory(catalog: CatalogViewModel) = viewModelFactory {
            initializer {
                RecommendationViewModel(
                    catalog.recommendations(),
                    catalog::recommendationProfile,
                    catalog::recommendationContext,
                    catalog.suggestions(),
                    catalog.catalogChoices(),
                    catalog::activeDestination,
                )
            }
        }
    }
}
