package br.com.voxlibris.recommendation

import br.com.voxlibris.profile.GenerationFailure
import br.com.voxlibris.profile.GenerationPolicy
import br.com.voxlibris.profile.GenerationProblem
import br.com.voxlibris.profile.GenerationResult
import br.com.voxlibris.profile.ReaderProfile
import br.com.voxlibris.profile.validGenerationCost
import java.math.BigDecimal
import java.text.Normalizer
import java.time.Instant
import java.util.Locale
import java.util.UUID
import kotlinx.coroutines.CancellationException

/** How close the next list should stay to the reader's declared interests. */
enum class RecommendationFocus { BALANCED, CLOSER, MORE_VARIETY }

/** Three suggestions stay close to the profile; two widen the repertoire. */
enum class RecommendationCategory { CLOSE, EXPAND }

/** Pending suggestions block a repeat; dismissed ones stay recoverable; incorporated items are no longer actionable. */
enum class RecommendationState { PENDING, DISMISSED, INCORPORATED }

/** A hint authored by the model. It never proves the language of an available edition. */
enum class LanguageHint { PT_BR, PT_PT, OTHER, UNKNOWN }

data class RecommendationDraft(
    val request: String = "",
    val summary: String = "",
    val context: String = "",
    val focus: RecommendationFocus = RecommendationFocus.BALANCED,
)

/** The complete personal-data contract at the recommendation provider boundary. */
data class RecommendationInput(
    val request: String,
    val summary: String,
    val context: String,
    val focus: RecommendationFocus,
)

data class RecommendedTitle(
    val title: String,
    val author: String,
    val synopsis: String,
    val justification: String,
    val category: RecommendationCategory,
    val languageHint: LanguageHint = LanguageHint.UNKNOWN,
)

interface RecommendationGenerationProvider {
    /** Local estimate in USD per request, or null when no reliable estimate exists. */
    fun estimate(input: RecommendationInput): BigDecimal?
    suspend fun generate(input: RecommendationInput): List<RecommendedTitle>
}

/** Source, identifier and instant kept with a suggestion for offline consultation. */
data class BibliographicEvidence(
    val sourceName: String,
    val source: String,
    val identifier: String,
    val verifiedAt: String,
    val matchedTitle: String,
    val matchedAuthor: String,
)

sealed interface ConfirmationOutcome {
    data class Confirmed(val evidence: List<BibliographicEvidence>) : ConfirmationOutcome
    data object Ambiguous : ConfirmationOutcome
    data object NotFound : ConfirmationOutcome
    data object Unavailable : ConfirmationOutcome
}

/** Bibliographic queries carry title and author only, never the reader profile. */
fun interface WorkConfirmation {
    suspend fun confirm(title: String, author: String): ConfirmationOutcome
}

data class WorkIdentity(val title: String, val author: String?)

/** Read-only view of the reader's own catalog, used only to skip known works. */
fun interface KnownWorks {
    suspend fun works(): List<WorkIdentity>
}

data class BlockedWork(val workKey: String, val title: String, val author: String, val blockedAt: String)

data class ConfirmedRecommendation(
    val id: String,
    val workKey: String,
    val title: String,
    val author: String,
    val synopsis: String,
    val justification: String,
    val category: RecommendationCategory,
    val languageHint: LanguageHint,
    val state: RecommendationState = RecommendationState.PENDING,
    val evidence: List<BibliographicEvidence>,
)

data class RecommendationList(
    val id: String,
    val createdAt: String,
    val request: String,
    val summary: String,
    val context: String,
    val focus: RecommendationFocus,
    val items: List<ConfirmedRecommendation>,
    val explanation: String,
    val problem: GenerationProblem? = null,
)

data class RecommendationWorkspace(
    val lists: List<RecommendationList> = emptyList(),
    val blocked: List<BlockedWork> = emptyList(),
    val costLimit: BigDecimal? = null,
) {
    val latest: RecommendationList? get() = lists.lastOrNull()
}

/** Lists, their evidence and blocked works survive failures and reopening the app. */
interface RecommendationStore {
    suspend fun workspace(): RecommendationWorkspace
    suspend fun putList(list: RecommendationList)
    suspend fun <T> transaction(block: suspend () -> T): T
}

data class RecommendationPreview(
    val id: String,
    val input: RecommendationInput,
    val estimatedCost: BigDecimal?,
    val costLimit: BigDecimal?,
)

/**
 * Public recommendation use cases. A request uses the reader's profile and optional context,
 * never reading history or conversations. Every provider call is explicit, single-use and
 * confirmed bibliographically before entering the list.
 */
class Recommendations(
    private val store: RecommendationStore,
    private val provider: RecommendationGenerationProvider,
    private val confirmation: WorkConfirmation,
    private val knownWorks: KnownWorks,
    private val policy: GenerationPolicy = GenerationPolicy(),
    private val clock: () -> Instant = Instant::now,
    private val limitGuidance: suspend () -> String = { "os limites para apps nas configurações do ChatGPT" },
) {
    val busy = policy.busy
    private var pending: RecommendationPreview? = null
    var lastProblem: GenerationProblem? = null
        private set
    var lastRequestedCount: Int = 0
        private set

    suspend fun current(): RecommendationWorkspace = store.workspace()

    fun discardPreview() { pending = null }

    suspend fun prepare(draft: RecommendationDraft): RecommendationPreview? = policy.run(null) {
        pending = null
        lastProblem = null
        val clean = draft.copy(request = draft.request.trim(), summary = draft.summary.trim(),
            context = draft.context.trim())
        if (clean.request.isBlank() || clean.request.length > 8_000 || clean.summary.length > 8_000 ||
            clean.context.length > 8_000) null
        else {
            val input = RecommendationInput(clean.request, clean.summary, clean.context, clean.focus)
            RecommendationPreview(UUID.randomUUID().toString(), input,
                provider.estimate(input)?.takeIf(::validGenerationCost), current().costLimit).also { pending = it }
        }
    }

    suspend fun send(previewId: String, authorize: Boolean = false,
        confirmAboveLimit: Boolean = false): GenerationResult = policy.run(GenerationResult.Busy) {
        val preview = pending?.takeIf { it.id == previewId } ?: return@run GenerationResult.PreviewRequired
        if (!authorize) return@run GenerationResult.AuthorizationRequired
        val workspace = current()
        if (workspace.costLimit != preview.costLimit) {
            pending = null
            return@run GenerationResult.PreviewRequired
        }
        if (preview.estimatedCost != null && preview.costLimit != null &&
            preview.estimatedCost > preview.costLimit && !confirmAboveLimit)
            return@run GenerationResult.CostConfirmationRequired
        pending = null // single use, including failure and cancellation
        lastProblem = null
        lastRequestedCount = 0
        val created = clock().toString()
        val suggestions = try {
            provider.generate(preview.input)
        } catch (cancelled: CancellationException) { throw cancelled
        } catch (failure: Exception) {
            val problem = (failure as? GenerationFailure)?.problem ?: GenerationProblem.INVALID_RESPONSE
            val limitHint = if (problem == GenerationProblem.LIMIT) safeLimitGuidance() else ""
            return@run record(preview, created, emptyList(), problem, explanationFor(problem, 0, 0, 0, limitHint), 0)
        }
        if (!valid(suggestions))
            return@run record(preview, created, emptyList(), GenerationProblem.INVALID_RESPONSE,
                explanationFor(GenerationProblem.INVALID_RESPONSE, 0, 0, 0), 0)
        val present = current()
        val catalog = knownWorks.works()
        val blocked = present.blocked.map { it.workKey }.toSet()
        val pendingKeys = present.lists.flatMap { list -> list.items }
            .filter { it.state == RecommendationState.PENDING }.map { it.workKey }.toSet()
        val unique = suggestions.distinctBy { workKey(it.title, it.author) }
        val (excluded, candidates) = unique.partition { candidate ->
            inCatalog(candidate, catalog) || workKey(candidate.title, candidate.author) in blocked ||
                workKey(candidate.title, candidate.author) in pendingKeys
        }
        val confirmed = mutableListOf<ConfirmedRecommendation>()
        var catalogProblem: GenerationProblem? = null
        for (candidate in candidates) {
            val outcome = try { confirmation.confirm(candidate.title, candidate.author) }
            catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) { ConfirmationOutcome.Unavailable }
            when (outcome) {
                is ConfirmationOutcome.Confirmed -> if (outcome.evidence.isNotEmpty())
                    confirmed += ConfirmedRecommendation(UUID.randomUUID().toString(),
                        workKey(candidate.title, candidate.author), candidate.title, candidate.author,
                        candidate.synopsis, candidate.justification, candidate.category, candidate.languageHint,
                        evidence = outcome.evidence)
                ConfirmationOutcome.Unavailable -> { catalogProblem = GenerationProblem.UNAVAILABLE; break }
                ConfirmationOutcome.Ambiguous, ConfirmationOutcome.NotFound -> Unit
            }
        }
        val problem = catalogProblem
        val explanation = explanationFor(problem, unique.size, confirmed.size, excluded.size)
        record(preview, created, confirmed, problem, explanation, unique.size)
    }

    /** A reviewed minimum built only from profile fields the reader authorized locally. */
    companion object {
        fun summaryFor(profile: ReaderProfile): String {
            val effective = profile.effective()
            return listOf("Interesses" to effective.interests, "Temas procurados ou evitados" to effective.themes,
                "Livros e autores de referência" to effective.references)
                .filter { it.second.isNotBlank() }.joinToString("\n") { "${it.first}: ${it.second}" }
                .take(8_000)
        }

        internal fun workKey(title: String, author: String): String = "${normalize(title)}|${normalize(author)}"

        private fun normalize(value: String): String = Normalizer.normalize(value, Normalizer.Form.NFD)
            .replace(Regex("\\p{M}"), "").lowercase(Locale.ROOT)
            .replace(Regex("[^\\p{L}\\p{N}]+"), " ").trim()

        private fun inCatalog(candidate: RecommendedTitle, catalog: List<WorkIdentity>): Boolean {
            val title = normalize(candidate.title)
            val author = normalize(candidate.author)
            return catalog.any { work ->
                normalize(work.title) == title && (author.isBlank() || work.author.isNullOrBlank() ||
                    normalize(work.author) == author)
            }
        }

        private fun valid(suggestions: List<RecommendedTitle>) = suggestions.size <= 5 && suggestions.all {
            it.title.isNotBlank() && it.title.length <= 500 && it.author.isNotBlank() && it.author.length <= 500 &&
                it.synopsis.isNotBlank() && it.synopsis.length <= 2_000 &&
                it.justification.isNotBlank() && it.justification.length <= 1_500
        }

        private fun explanationFor(
            problem: GenerationProblem?,
            requested: Int,
            confirmed: Int,
            excluded: Int,
            limitHint: String = "os limites para apps nas configurações do ChatGPT",
        ): String {
            val exclusion = if (excluded > 0) " $excluded candidata(s) já estavam no acervo, bloqueadas ou pendentes e foram excluídas." else ""
            val limits = " A confirmação cobre título e autoria em catálogos colaborativos; idioma, ISBN, paginação e disponibilidade não foram verificados."
            return when (problem) {
                GenerationProblem.ACCESS -> "O acesso ao provedor não está disponível. Nenhuma sugestão foi gerada e a lista ficou vazia; tente um novo pedido depois de revisar a conexão.$exclusion"
                GenerationProblem.NETWORK -> "A conexão com o provedor falhou. Nenhuma sugestão foi gerada e nenhuma repetição automática foi feita.$exclusion"
                GenerationProblem.LIMIT -> "O provedor informou um limite de uso. Nenhuma sugestão foi gerada e não houve nova tentativa. Confira $limitHint ou tente novamente mais tarde.$exclusion"
                GenerationProblem.UNAVAILABLE -> if (requested == 0) {
                    "O uso do plano ou o provedor está indisponível para este pedido. Nenhuma sugestão foi gerada e não houve nova tentativa. Confira seu acesso em Perfil ou tente novamente mais tarde.$exclusion"
                } else {
                    "Os catálogos bibliográficos ficaram indisponíveis durante a confirmação, então apenas as obras já confirmadas permanecem. Nenhuma vaga foi preenchida com candidatos incertos. Tente um novo pedido mais tarde.$exclusion$limits"
                }
                GenerationProblem.INVALID_RESPONSE -> "A resposta do modelo não pôde ser validada e foi descartada. A lista ficou vazia e nenhum candidato incerto foi incluído.$exclusion"
                GenerationProblem.STORAGE -> "Não foi possível guardar esta lista. O estado anterior foi preservado.$exclusion"
                else -> when {
                    requested == 0 -> "O modelo não retornou sugestões. A lista ficou vazia.$exclusion"
                    confirmed == 0 -> "Nenhuma das $requested sugestões foi confirmada por Open Library e Wikidata. A lista ficou vazia para não incluir obras incertas.$exclusion$limits"
                    confirmed < requested -> "$confirmed de $requested sugestões foram confirmadas por Open Library e Wikidata; as demais ficaram fora por falta de evidência suficiente.$exclusion$limits"
                    else -> "$confirmed sugestões confirmadas por Open Library e Wikidata.$exclusion$limits"
                }
            }
        }
    }

    private suspend fun safeLimitGuidance(): String = try {
        limitGuidance()
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        "os limites do provedor"
    }

    private suspend fun record(preview: RecommendationPreview, created: String,
        items: List<ConfirmedRecommendation>, problem: GenerationProblem?, explanation: String,
        requested: Int = 0): GenerationResult {
        lastProblem = problem
        lastRequestedCount = requested
        val list = RecommendationList(UUID.randomUUID().toString(), created, preview.input.request,
            preview.input.summary, preview.input.context, preview.input.focus, items, explanation, problem)
        return try {
            store.transaction { store.putList(list) }
            if (problem == null) GenerationResult.Saved else GenerationResult.Failed
        } catch (cancelled: CancellationException) { throw cancelled
        } catch (_: Exception) {
            lastProblem = GenerationProblem.STORAGE
            GenerationResult.Failed
        }
    }
}
