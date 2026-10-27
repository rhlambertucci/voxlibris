package br.com.voxlibris.recommendation

import br.com.voxlibris.catalog.*
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

class SuggestionsTest {
    private val books = MemoryBookStore()
    private val collections = MemoryLibraryStore(books)
    private val store = SuggestionMemoryStore(books, collections)
    private val catalog = Catalog(books)
    private val libraries = Libraries(collections)
    private val suggestions = Suggestions(store, catalog, libraries)

    @Test fun deletingListPreservesLaterCatalogCorrectionsToIncorporatedBook() = runTest {
        store.putList(sampleList())
        val book = (suggestions.incorporate("item", suggestions.registration("item")!!) as SaveResult.Saved).book
        val corrected = "https://openlibrary.org/books/OL2M"
        val edited = (catalog.save(book.metadata.copy(bibliographicSource = corrected), book.id) as SaveResult.Saved).book
        assertEquals(SuggestionResult.Changed, suggestions.deleteList("list", true))
        assertEquals(edited, catalog.book(edited.id))
    }

    @Test fun decisionsControlNewDiscoveryWithoutBlockingOtherWorksByTheAuthor() = runTest {
        store.putList(sampleList())
        val provider = object : RecommendationGenerationProvider {
            override fun estimate(input: RecommendationInput) = null
            override suspend fun generate(input: RecommendationInput) = listOf("Livro", "Outro").map {
                RecommendedTitle(it, "Autora", "Sinopse", "Justificativa", RecommendationCategory.CLOSE)
            }
        }
        val discovery = Recommendations(store, provider, WorkConfirmation { _, _ ->
            ConfirmationOutcome.Confirmed(sampleList().items.single().evidence)
        }, KnownWorks { catalog.books().map { WorkIdentity(it.title, it.author) } })
        suspend fun send(): List<String> {
            val preview = discovery.prepare(RecommendationDraft("Novas obras"))!!
            discovery.send(preview.id, authorize = true)
            return discovery.current().latest!!.items.map { it.title }
        }
        suggestions.block("item")
        assertEquals(listOf("Outro"), send())
        suggestions.deleteList(discovery.current().latest!!.id, true)
        suggestions.unblock("livro|autora")
        assertEquals(listOf("Outro"), send()) // Livro is still pending, not blocked.
        suggestions.postpone("item")
        assertEquals(listOf("Livro"), send()) // Outro remains pending.
        suggestions.incorporate("item", suggestions.registration("item")!!)
        assertTrue(send().isEmpty())
    }

    @Test fun failedIncorporationLeavesNoBookOrMembershipAndCanBeRetried() = runTest {
        store.putList(sampleList())
        val library = (libraries.save("Férias") as LibraryResult.Saved).library
        val draft = suggestions.registration("item")!!
        store.fail = true
        assertEquals(SaveResult.Failed, suggestions.incorporate("item", draft, setOf(library.id)))
        assertTrue(catalog.books().isEmpty())
        assertTrue(libraries.books(library.id).isEmpty())
        assertEquals(RecommendationState.PENDING, suggestions.current().latest!!.items.single().state)
        store.fail = false
        assertTrue(suggestions.incorporate("item", draft, setOf(library.id)) is SaveResult.Saved)
    }

    @Test fun invalidDraftMissingCollectionAndDuplicateLeaveSuggestionPending() = runTest {
        store.putList(sampleList())
        assertTrue(suggestions.incorporate("item", BookDraft()) is SaveResult.Invalid)
        assertEquals(SaveResult.Missing, suggestions.incorporate("item", BookDraft("Livro"), setOf("missing")))
        catalog.save(BookDraft("Livro", "Autora"))
        assertTrue(suggestions.incorporate("item", suggestions.registration("item")!!) is SaveResult.Duplicate)
        assertEquals(1, catalog.books().size)
        assertEquals(RecommendationState.PENDING, suggestions.current().latest!!.items.single().state)
        assertTrue(suggestions.incorporate("item", suggestions.registration("item")!!, allowDuplicate = true) is SaveResult.Saved)
        assertEquals(2, catalog.books().size)
    }

    @Test fun wantToReadIsReviewedAndSavesCollectionsAndOriginAtomically() = runTest {
        store.putList(sampleList())
        val library = (libraries.save("Férias") as LibraryResult.Saved).library
        val draft = suggestions.registration("item")!!
        assertTrue(catalog.books().isEmpty())
        val result = suggestions.incorporate("item", draft.copy(title = "Livro corrigido"), setOf(library.id)) as SaveResult.Saved
        assertEquals("Livro corrigido", catalog.book(result.book.id)!!.title)
        assertEquals(listOf(library), libraries.forBook(result.book.id))
        assertTrue(result.book.metadata.bibliographicSource.contains("OL1W"))
        assertTrue(result.book.metadata.bibliographicSource.contains("list"))
        assertEquals(RecommendationState.INCORPORATED, suggestions.current().latest!!.items.single().state)
        assertEquals(SuggestionResult.Unavailable, suggestions.recover("item"))
        assertEquals(SaveResult.Missing, suggestions.incorporate("item", draft))
        suggestions.deleteList("list", true)
        assertEquals(result.book, catalog.book(result.book.id))
    }

    @Test fun blockingIsReversibleAndSurvivesDeletingItsOriginList() = runTest {
        store.putList(sampleList())
        assertEquals(SuggestionResult.Changed, suggestions.block("item"))
        assertEquals("livro|autora", suggestions.current().blocked.single().workKey)
        assertEquals(SuggestionResult.Unavailable, suggestions.recover("item"))
        assertEquals(SuggestionResult.ConfirmationRequired, suggestions.deleteList("list"))
        assertEquals(SuggestionResult.Changed, suggestions.deleteList("list", confirmed = true))
        assertTrue(suggestions.current().lists.isEmpty())
        assertEquals(1, suggestions.current().blocked.size)
        assertEquals(SuggestionResult.Changed, suggestions.unblock("livro|autora"))
        assertTrue(suggestions.current().blocked.isEmpty())
    }

    @Test fun postponingKeepsEvidenceAndCanBeRecoveredWithoutChangingCatalog() = runTest {
        store.putList(sampleList())
        assertEquals(SuggestionResult.Changed, suggestions.postpone("item"))
        assertEquals("item", suggestions.deferred().single().id)
        assertEquals("OL1W", suggestions.deferred().single().evidence.single().identifier)
        assertTrue(catalog.books().isEmpty())
        assertEquals(SuggestionResult.Changed, suggestions.recover("item"))
        assertTrue(suggestions.deferred().isEmpty())
        assertEquals(RecommendationState.PENDING, suggestions.current().latest!!.items.single().state)
    }
}

internal fun sampleList() = RecommendationList("list", "2026-10-26T12:00:00Z", "Pedido", "Resumo",
    "Contexto", RecommendationFocus.BALANCED, listOf(ConfirmedRecommendation("item", "livro|autora",
        "Livro", "Autora", "Sinopse", "Justificativa", RecommendationCategory.CLOSE, LanguageHint.UNKNOWN,
        evidence = listOf(BibliographicEvidence("Open Library", "https://openlibrary.org/works/OL1W",
            "OL1W", "2026-10-26T12:00:00Z", "Livro", "Autora")))), "Confirmada")

internal class SuggestionMemoryStore(private val books: BookStore, private val libraries: LibraryStore) : SuggestionStore {
    var data = RecommendationWorkspace()
    var fail = false
    override suspend fun workspace() = data
    override suspend fun putList(list: RecommendationList) {
        data = data.copy(lists = data.lists.filterNot { it.id == list.id } + list)
        if (fail) error("write failure")
    }
    override suspend fun deleteList(id: String) { data = data.copy(lists = data.lists.filterNot { it.id == id }) }
    override suspend fun putBlock(work: BlockedWork) { data = data.copy(blocked = data.blocked.filterNot { it.workKey == work.workKey } + work) }
    override suspend fun removeBlock(workKey: String) { data = data.copy(blocked = data.blocked.filterNot { it.workKey == workKey }) }
    override suspend fun <T> transaction(block: suspend () -> T): T {
        val before = data
        try { return books.transaction { libraries.transaction(block) } }
        catch (failure: Throwable) { data = before; throw failure }
    }
}
