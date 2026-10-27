package br.com.voxlibris.recommendation

import br.com.voxlibris.catalog.*
import kotlinx.coroutines.CancellationException
import java.time.Instant

/** Implementations share a transaction with catalog and collections during incorporation. */
interface SuggestionStore : RecommendationStore {
    suspend fun deleteList(id: String)
    suspend fun putBlock(work: BlockedWork)
    suspend fun removeBlock(workKey: String)
}

sealed interface SuggestionResult {
    data object Changed : SuggestionResult
    data object Missing : SuggestionResult
    data object Unavailable : SuggestionResult
    data object ConfirmationRequired : SuggestionResult
    data object Failed : SuggestionResult
}

/** Offline decisions on suggestions; never writes preferences or ratings. */
class Suggestions(private val store: SuggestionStore, private val catalog: Catalog, private val libraries: Libraries) {
    suspend fun current() = store.workspace()
    suspend fun deferred() = current().lists.flatMap { it.items }.filter { it.state == RecommendationState.DISMISSED }

    suspend fun postpone(id: String): SuggestionResult = changeState(id, RecommendationState.DISMISSED)
    suspend fun recover(id: String): SuggestionResult = changeState(id, RecommendationState.PENDING)

    /** A draft only: opening it neither registers a book nor signals a positive rating. */
    suspend fun registration(id: String): BookDraft? {
        val workspace = current()
        val item = workspace.lists.flatMap { it.items }.firstOrNull { it.id == id } ?: return null
        if (workspace.unavailable(item)) return null
        return BookDraft(title = item.title, author = item.author, synopsis = item.synopsis)
    }

    /** The store, catalog and libraries must use the same database transaction. */
    suspend fun incorporate(id: String, draft: BookDraft, libraryIds: Set<String> = emptySet(),
        allowDuplicate: Boolean = false): SaveResult = try {
        store.transaction {
            val workspace = current()
            val list = workspace.lists.firstOrNull { list -> list.items.any { it.id == id } }
                ?: return@transaction SaveResult.Missing
            val item = list.items.first { it.id == id }
            if (workspace.unavailable(item)) return@transaction SaveResult.Missing
            if (!libraries.collections().map { it.id }.containsAll(libraryIds)) return@transaction SaveResult.Missing
            val origin = buildString {
                append("Sugestão da lista ${list.id}, criada em ${list.createdAt}\n")
                append("Obra sugerida: ${item.title} — ${item.author}\n")
                append("Justificativa: ${item.justification}\n")
                item.evidence.forEach { append("${it.sourceName} · ${it.identifier} · ${it.source} · ${it.verifiedAt}\n") }
            }
            val saved = catalog.save(draft.copy(bibliographicSource = listOf(draft.bibliographicSource, origin)
                .filter { it.isNotBlank() }.joinToString("\n")), allowDuplicate = allowDuplicate)
            if (saved == SaveResult.Failed) error("catalog write failed")
            if (saved !is SaveResult.Saved) return@transaction saved
            check(libraries.setMemberships(saved.book.id, libraryIds) == LibraryResult.Changed)
            store.putList(list.copy(items = list.items.map {
                if (it.id == id) it.copy(state = RecommendationState.INCORPORATED) else it
            }))
            saved
        }
    } catch (cancelled: CancellationException) { throw cancelled
    } catch (_: Exception) { SaveResult.Failed }

    suspend fun block(id: String): SuggestionResult = mutate {
        val item = current().lists.flatMap { it.items }.firstOrNull { it.id == id }
            ?: return@mutate SuggestionResult.Missing
        store.putBlock(BlockedWork(item.workKey, item.title, item.author, Instant.now().toString()))
        SuggestionResult.Changed
    }

    suspend fun unblock(workKey: String): SuggestionResult = mutate {
        store.removeBlock(workKey)
        SuggestionResult.Changed
    }

    suspend fun deleteList(id: String, confirmed: Boolean = false): SuggestionResult {
        if (!confirmed) return SuggestionResult.ConfirmationRequired
        return mutate {
            store.deleteList(id)
            SuggestionResult.Changed
        }
    }

    private suspend fun changeState(id: String, state: RecommendationState): SuggestionResult = mutate {
        val workspace = current()
        val list = workspace.lists.firstOrNull { list -> list.items.any { it.id == id } }
            ?: return@mutate SuggestionResult.Missing
        val item = list.items.first { it.id == id }
        if (workspace.unavailable(item)) return@mutate SuggestionResult.Unavailable
        store.putList(list.copy(items = list.items.map { if (it.id == id) it.copy(state = state) else it }))
        SuggestionResult.Changed
    }

    private suspend fun mutate(block: suspend () -> SuggestionResult): SuggestionResult = try {
        store.transaction(block)
    } catch (cancelled: CancellationException) { throw cancelled
    } catch (_: Exception) { SuggestionResult.Failed }
}

/** An incorporated suggestion is already in the catalog, and a blocked work accepts no new decision. */
private fun RecommendationWorkspace.unavailable(item: ConfirmedRecommendation): Boolean =
    item.state == RecommendationState.INCORPORATED || blocked.any { it.workKey == item.workKey }
