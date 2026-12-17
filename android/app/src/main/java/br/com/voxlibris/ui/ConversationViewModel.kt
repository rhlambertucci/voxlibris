package br.com.voxlibris.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import br.com.voxlibris.access.ActiveDestination
import br.com.voxlibris.access.AiProvider
import br.com.voxlibris.profile.*
import java.math.BigDecimal
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class ProfileRequestDraft(val kind: GenerationKind, val request: String, val summary: String, val conversationId: String?)
data class InferenceReviewDraft(val inference: ProfileInference, val text: String = inference.text)
data class ConversationState(
    val open: Boolean = false, val loading: Boolean = false, val busy: Boolean = false,
    val workspace: ConversationWorkspace = ConversationWorkspace(), val selectedId: String? = null,
    val draft: ProfileRequestDraft? = null, val preview: GenerationPreview? = null,
    val reviewDraft: InferenceReviewDraft? = null, val costDraft: String = "",
    val error: String? = null, val message: String? = null, val deleteId: String? = null,
    val confirmDiscard: Boolean = false,
    val destination: ActiveDestination = ActiveDestination.CHATGPT_DEFAULT,
)

class ConversationViewModel(
    private val conversations: ProfileConversations,
    private val profileChanged: () -> Unit = {},
    private val destination: suspend () -> ActiveDestination = { ActiveDestination.CHATGPT_DEFAULT },
) : ViewModel() {
    private val mutable = MutableStateFlow(ConversationState())
    val state = mutable.asStateFlow()
    init { viewModelScope.launch { conversations.busy.collect { busy -> mutable.update { it.copy(busy = busy) } } } }

    fun open() { mutable.update { it.copy(open = true) }; reload() }
    fun reload() { viewModelScope.launch {
        mutable.update { it.copy(loading = true, error = null) }
        try { refresh() }
        catch (cancelled: CancellationException) { throw cancelled }
        catch (_: Exception) { mutable.update { it.copy(loading = false, error = "Não foi possível abrir conversas e análises. Tente abrir novamente; seus dados não foram apagados.") } }
    } }
    private suspend fun refresh() {
        val workspace = conversations.current()
        val activeDestination = safeDestination()
        val destinationChanged = activeDestination != state.value.destination
        if (destinationChanged && state.value.preview != null) {
            conversations.discardPreview()
        }
        mutable.update {
            it.copy(
                workspace = workspace,
                loading = false,
                costDraft = workspace.costLimit?.toPlainString().orEmpty(),
                destination = activeDestination,
                preview = if (destinationChanged) null else it.preview,
            )
        }
    }
    fun back() {
        if (state.value.busy) return
        when {
            state.value.draft != null || state.value.reviewDraft != null -> mutable.update { it.copy(confirmDiscard = true) }
            state.value.selectedId != null -> mutable.update { it.copy(selectedId = null, error = null, message = null) }
            else -> { mutable.update { it.copy(open = false) }; profileChanged() }
        }
    }
    fun discard(confirmed: Boolean) {
        if (confirmed) {
            conversations.discardPreview()
            mutable.update { it.copy(draft = null, preview = null, reviewDraft = null, error = null, confirmDiscard = false) }
        } else mutable.update { it.copy(confirmDiscard = false) }
    }
    fun select(id: String) { if (!state.value.busy) mutable.update { it.copy(selectedId = id, error = null, message = null) } }
    fun start() { operation {
        val id = conversations.start("Conversa ${state.value.workspace.conversations.size + 1}") ?: return@operation GenerationResult.Failed
        mutable.update { it.copy(selectedId = id) }
        GenerationResult.Saved
    } }
    fun pause(id: String, paused: Boolean) { operation { conversations.pause(id, paused) } }
    fun skip(id: String) { operation { conversations.skipQuestion(id) } }
    fun confirmDelete(id: String?) { mutable.update { it.copy(deleteId = id) } }
    fun delete() {
        val id = state.value.deleteId ?: return
        operation {
            val result = conversations.delete(id, true)
            if (result == GenerationResult.Saved) mutable.update { it.copy(deleteId = null, selectedId = null) }
            result
        }
    }
    fun editRequest(kind: GenerationKind, conversationId: String? = null) {
        if (state.value.busy) return
        conversations.discardPreview()
        val effective = state.value.workspace.profile.effective()
        val summary = listOf("Interesses" to effective.interests, "Temas" to effective.themes, "Referências" to effective.references)
            .filter { it.second.isNotBlank() }.joinToString("\n") { "${it.first}: ${it.second}" }
        mutable.update { it.copy(draft = ProfileRequestDraft(kind,
            if (kind == GenerationKind.ANALYSIS) "Analise meu resumo de preferências literárias e proponha interpretações para minha revisão." else "",
            summary, conversationId), preview = null, error = null, message = null) }
    }
    fun changeRequest(request: String? = null, summary: String? = null) {
        if (state.value.busy) return
        conversations.discardPreview()
        mutable.update { it.copy(draft = it.draft?.let { draft -> draft.copy(request = request ?: draft.request,
            summary = summary ?: draft.summary) }, preview = null, error = null) }
    }
    fun prepare() { operation {
        val draft = state.value.draft ?: return@operation GenerationResult.Invalid
        val activeDestination = safeDestination()
        val preview = conversations.prepare(draft.kind, draft.request, draft.summary, draft.conversationId)
            ?: return@operation GenerationResult.Invalid
        mutable.update { it.copy(preview = preview, destination = activeDestination) }
        GenerationResult.Saved
    } }
    fun editPreview() {
        conversations.discardPreview()
        mutable.update { it.copy(preview = null) }
    }
    fun send(confirmAboveLimit: Boolean) {
        val preview = state.value.preview ?: return
        operation {
            val activeDestination = safeDestination()
            if (activeDestination != state.value.destination) {
                conversations.discardPreview()
                mutable.update { it.copy(preview = null, destination = activeDestination) }
                return@operation GenerationResult.PreviewRequired
            }
            val result = conversations.send(preview.id, authorize = true, confirmAboveLimit = confirmAboveLimit)
            if (result != GenerationResult.CostConfirmationRequired && result != GenerationResult.Busy)
                mutable.update { it.copy(preview = null, draft = if (result == GenerationResult.Saved) null else it.draft) }
            if (result == GenerationResult.Saved) profileChanged()
            result
        }
    }
    fun changeCost(text: String) { if (!state.value.busy) mutable.update { it.copy(costDraft = text, error = null) } }
    fun saveCost() {
        val text = state.value.costDraft.trim()
        val limit = if (text.isEmpty()) null else text.replace(',', '.').toBigDecimalOrNull()
        if (text.isNotEmpty() && (limit == null || !validGenerationCost(limit) || text.length > 32)) {
            mutable.update { it.copy(error = "Informe um valor em US$ maior ou igual a zero, ou deixe vazio para remover o limite.") }
            return
        }
        operation { conversations.configureCostLimit(limit) }
    }
    fun editInference(inference: ProfileInference) {
        if (!state.value.busy) mutable.update { it.copy(reviewDraft = InferenceReviewDraft(inference), error = null) }
    }
    fun changeInference(text: String) { mutable.update { it.copy(reviewDraft = it.reviewDraft?.copy(text = text)) } }
    fun review(inference: ProfileInference, decision: InferenceState, correctedText: String? = null) { operation {
        val result = conversations.review(inference.id, decision, correctedText)
        if (result == GenerationResult.Saved) {
            mutable.update { it.copy(reviewDraft = null) }
            profileChanged()
        }
        result
    } }
    private fun operation(action: suspend () -> GenerationResult) {
        if (state.value.busy || state.value.loading) return
        viewModelScope.launch {
            mutable.update { it.copy(error = null, message = null) }
            try {
                val result = action()
                if (result == GenerationResult.Saved) refresh()
                mutable.update { it.copy(error = if (result == GenerationResult.Saved) null else failure(result),
                    message = if (result == GenerationResult.Saved) "Alteração guardada neste aparelho." else null) }
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) { mutable.update { it.copy(error = "Não foi possível concluir. Libere espaço e tente novamente; o estado anterior foi preservado.") } }
        }
    }
    private fun failure(result: GenerationResult): String = when (result) {
        GenerationResult.Busy -> "Já há um pedido em andamento. Aguarde a conclusão."
        GenerationResult.PreviewRequired -> "A prévia mudou ou já foi usada. Revise o pedido e autorize uma nova prévia."
        GenerationResult.CostConfirmationRequired -> "O custo estimado ultrapassa seu limite. Confirme esse custo para enviar."
        GenerationResult.Invalid -> "Confira o texto: pedido obrigatório, pedido e resumo até 8.000 caracteres, interpretação até 4.000. A conversa deve estar ativa."
        GenerationResult.Missing -> "Este registro não está mais disponível. Volte e abra novamente."
        GenerationResult.Failed -> when (conversations.lastProblem) {
            GenerationProblem.ACCESS -> "Conecte ou renove o acesso em Perfil antes de revisar e enviar outro pedido. Nenhuma renovação é automática."
            GenerationProblem.NETWORK -> "A conexão falhou. A resposta anterior foi preservada. Confira a internet e revise outro envio quando quiser."
            GenerationProblem.LIMIT -> when (state.value.destination.provider) {
                AiProvider.CHATGPT ->
                    "O provedor informou um limite de uso. Confira os limites para apps nas configurações do ChatGPT antes de outro pedido."
                AiProvider.GEMINI ->
                    "O provedor informou um limite de uso. Confira os limites e créditos no Google AI Studio antes de outro pedido."
            }
            GenerationProblem.UNAVAILABLE -> when (state.value.destination.provider) {
                AiProvider.CHATGPT ->
                    "O uso do plano está indisponível para este pedido. Confira o acesso e tente mais tarde; não há troca de cobrança."
                AiProvider.GEMINI ->
                    "O modelo ou acesso Gemini está indisponível para este pedido. Confira o modelo, os créditos ou faturamento no Google AI Studio; não há troca automática de provedor."
            }
            GenerationProblem.INVALID_RESPONSE -> "A resposta não pôde ser validada ou ficou incompleta. O estado anterior foi preservado. Revise outro envio se quiser tentar novamente."
            else -> "Não foi possível guardar a alteração. Libere espaço e tente novamente; o estado anterior foi preservado."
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
            initializer { ConversationViewModel(catalog.profileConversations(), catalog::reload, catalog::activeDestination) }
        }
    }
}
