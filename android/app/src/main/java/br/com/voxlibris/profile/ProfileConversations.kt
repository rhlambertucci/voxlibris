package br.com.voxlibris.profile

import java.math.BigDecimal
import java.util.UUID
import java.util.Locale
import java.text.Normalizer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex

enum class GenerationKind { CONVERSATION, ANALYSIS }
enum class GenerationProblem { ACCESS, NETWORK, LIMIT, UNAVAILABLE, INVALID_RESPONSE, STORAGE }
class GenerationFailure(val problem: GenerationProblem) : Exception(problem.name)

internal fun validGenerationCost(cost: BigDecimal) = cost.signum() >= 0 && cost.precision() <= 32 && cost.scale() in -18..18

/** The complete personal-data contract at the provider boundary. Never carries local history. */
data class GenerationInput(val kind: GenerationKind, val request: String, val summary: String)
data class SuggestedInterpretation(val field: ProfileField, val text: String)
data class ProfileReply(val message: String, val interpretations: List<SuggestedInterpretation> = emptyList())

interface ProfileGenerationProvider {
    /** Local estimate in USD per request, or null when no reliable estimate is available. */
    fun estimate(input: GenerationInput): BigDecimal?
    suspend fun generate(input: GenerationInput): ProfileReply
}

data class ConversationTurn(val request: String, val response: String, val skipped: Boolean = false)
data class ProfileConversation(val id: String, val title: String, val paused: Boolean = false,
    val turns: List<ConversationTurn> = emptyList())
data class ProfileAnalysis(val id: String, val message: String, val interpretations: List<SuggestedInterpretation>,
    val added: List<SuggestedInterpretation> = interpretations, val removed: List<SuggestedInterpretation> = emptyList())
data class ConversationWorkspace(val profile: ReaderProfile = ReaderProfile(),
    val conversations: List<ProfileConversation> = emptyList(), val analyses: List<ProfileAnalysis> = emptyList(),
    val costLimit: BigDecimal? = null)

interface ConversationStore {
    suspend fun current(): ConversationWorkspace
    suspend fun putConversation(conversation: ProfileConversation)
    suspend fun deleteConversation(id: String)
    suspend fun putAnalysis(analysis: ProfileAnalysis)
    suspend fun putInference(inference: ProfileInference)
    suspend fun putCostLimit(limit: BigDecimal?)
    suspend fun <T> transaction(block: suspend () -> T): T
}

data class GenerationPreview(val id: String, val input: GenerationInput, val conversationId: String?,
    val estimatedCost: BigDecimal?, val costLimit: BigDecimal?)

enum class GenerationResult { Saved, Failed, Busy, PreviewRequired, AuthorizationRequired, ConfirmationRequired,
    Missing, Invalid, CostConfirmationRequired }

/** Share this policy with every online generation group, including future recommendations. */
class GenerationPolicy {
    private val mutex = Mutex()
    private val mutableBusy = MutableStateFlow(false)
    val busy = mutableBusy.asStateFlow()
    suspend fun <T> run(ifBusy: T, action: suspend () -> T): T {
        if (!mutex.tryLock()) return ifBusy
        mutableBusy.value = true
        try { return action() } finally { mutableBusy.value = false; mutex.unlock() }
    }
}

/** Optional local conversation and explicit analysis use cases, independent of the catalog. */
class ProfileConversations(private val store: ConversationStore, private val provider: ProfileGenerationProvider,
    private val policy: GenerationPolicy = GenerationPolicy()) {
    val busy = policy.busy
    private var pending: GenerationPreview? = null
    var lastProblem: GenerationProblem? = null
        private set
    suspend fun current() = store.current()

    suspend fun start(title: String): String? = policy.run(null) {
        lastProblem = null
        try {
            val id = UUID.randomUUID().toString()
            store.transaction { store.putConversation(ProfileConversation(id, title.ifBlank { "Conversa" })) }
            id
        } catch (cancelled: CancellationException) { throw cancelled }
        catch (_: Exception) { lastProblem = GenerationProblem.STORAGE; null }
    }

    fun discardPreview() { pending = null }

    suspend fun configureCostLimit(limit: BigDecimal?): GenerationResult {
        if (limit != null && !validGenerationCost(limit)) return GenerationResult.Invalid
        return mutate { discardPreview(); store.putCostLimit(limit); GenerationResult.Saved }
    }

    suspend fun review(id: String, decision: InferenceState, correctedText: String? = null): GenerationResult = mutate {
        val inference = current().profile.inferences.firstOrNull { it.id == id } ?: return@mutate GenerationResult.Missing
        val text = correctedText ?: inference.text
        if (decision == InferenceState.PROPOSED || text.isBlank() || text.length > 4_000 || inference.state == InferenceState.REFUSED)
            return@mutate GenerationResult.Invalid
        store.putInference(inference.copy(text = text, state = decision))
        GenerationResult.Saved
    }

    suspend fun pause(id: String, paused: Boolean): GenerationResult = mutate {
        val conversation = current().conversations.firstOrNull { it.id == id } ?: return@mutate GenerationResult.Missing
        discardPreview()
        store.putConversation(conversation.copy(paused = paused))
        GenerationResult.Saved
    }

    suspend fun skipQuestion(id: String): GenerationResult = mutate {
        val conversation = current().conversations.firstOrNull { it.id == id } ?: return@mutate GenerationResult.Missing
        val last = conversation.turns.lastOrNull() ?: return@mutate GenerationResult.Invalid
        discardPreview()
        store.putConversation(conversation.copy(turns = conversation.turns.dropLast(1) + last.copy(skipped = true)))
        GenerationResult.Saved
    }

    suspend fun delete(id: String, confirmed: Boolean = false): GenerationResult {
        if (!confirmed) return GenerationResult.ConfirmationRequired
        return mutate { discardPreview(); store.deleteConversation(id); GenerationResult.Saved }
    }

    private suspend fun mutate(action: suspend () -> GenerationResult): GenerationResult = policy.run(GenerationResult.Busy) {
        lastProblem = null
        try { store.transaction { action() }
        } catch (cancelled: CancellationException) { throw cancelled }
        catch (_: Exception) { lastProblem = GenerationProblem.STORAGE; GenerationResult.Failed }
    }

    suspend fun prepare(kind: GenerationKind, request: String, summary: String,
        conversationId: String? = null): GenerationPreview? = policy.run(null) {
        pending = null
        val input = GenerationInput(kind, request, summary)
        val workspace = current()
        if (request.isBlank() || request.length > 8_000 || summary.length > 8_000 ||
            kind == GenerationKind.ANALYSIS && conversationId != null ||
            kind == GenerationKind.CONVERSATION && workspace.conversations.none { it.id == conversationId && !it.paused }) null
        else GenerationPreview(UUID.randomUUID().toString(), input, conversationId, provider.estimate(input)?.takeIf(::validGenerationCost), workspace.costLimit)
            .also { pending = it }
    }

    suspend fun send(previewId: String, authorize: Boolean = false,
        confirmAboveLimit: Boolean = false): GenerationResult = policy.run(GenerationResult.Busy) {
        val preview = pending?.takeIf { it.id == previewId } ?: return@run GenerationResult.PreviewRequired
        if (!authorize) return@run GenerationResult.AuthorizationRequired
        val workspace = current()
        if (workspace.costLimit != preview.costLimit || preview.input.kind == GenerationKind.CONVERSATION &&
            workspace.conversations.none { it.id == preview.conversationId && !it.paused }) {
            pending = null
            return@run GenerationResult.PreviewRequired
        }
        if (preview.estimatedCost != null && preview.costLimit != null && preview.estimatedCost > preview.costLimit && !confirmAboveLimit)
            return@run GenerationResult.CostConfirmationRequired
        pending = null // single use, including failure and cancellation
        lastProblem = null
        try {
            val reply = provider.generate(preview.input)
            if (reply.message.isBlank() || reply.message.length > 16_000 || reply.interpretations.size > 20 ||
                reply.interpretations.any { it.text.isBlank() || it.text.length > 4_000 })
                throw GenerationFailure(GenerationProblem.INVALID_RESPONSE)
            store.transaction {
                val workspace = current()
                val source = if (preview.input.kind == GenerationKind.ANALYSIS) "Análise ${workspace.analyses.size + 1}"
                    else "Conversa: ${workspace.conversations.first { it.id == preview.conversationId }.title}"
                val candidates = reply.interpretations.distinctBy { key(it.field, it.text) }.filter { suggestion ->
                    workspace.profile.inferences.none { it.state == InferenceState.REFUSED && matchesText(it, suggestion.text) }
                }
                candidates.forEach { suggestion ->
                    if (workspace.profile.inferences.none { matches(it, suggestion) })
                        store.putInference(ProfileInference(UUID.randomUUID().toString(), suggestion.field, suggestion.text, source))
                }
                if (preview.input.kind == GenerationKind.ANALYSIS) {
                    val previous = workspace.analyses.lastOrNull()?.interpretations.orEmpty()
                    val priorKeys = previous.map { key(it.field, it.text) }.toSet()
                    val nextKeys = candidates.map { key(it.field, it.text) }.toSet()
                    store.putAnalysis(ProfileAnalysis(UUID.randomUUID().toString(), reply.message, candidates,
                        candidates.filterNot { key(it.field, it.text) in priorKeys }, previous.filterNot { key(it.field, it.text) in nextKeys }))
                }
                else {
                    val conversation = workspace.conversations.first { it.id == preview.conversationId }
                    store.putConversation(conversation.copy(turns = conversation.turns + ConversationTurn(preview.input.request, reply.message)))
                }
            }
            GenerationResult.Saved
        } catch (cancelled: CancellationException) { throw cancelled }
        catch (failure: Exception) {
            lastProblem = (failure as? GenerationFailure)?.problem ?: GenerationProblem.STORAGE
            GenerationResult.Failed
        }
    }

    private fun matches(inference: ProfileInference, suggestion: SuggestedInterpretation): Boolean =
        inference.field == suggestion.field && matchesText(inference, suggestion.text)

    private fun matchesText(inference: ProfileInference, text: String): Boolean =
        normalize(inference.originalText) == normalize(text) || normalize(inference.text) == normalize(text)

    private fun key(field: ProfileField, text: String): Pair<ProfileField, String> = field to normalize(text)

    private fun normalize(text: String): String = Normalizer.normalize(text, Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "")
            .lowercase(Locale.ROOT).replace(Regex("[^\\p{L}\\p{N}]+"), " ").trim()
}
