package br.com.voxlibris

import androidx.test.platform.app.InstrumentationRegistry
import br.com.voxlibris.catalog.*
import br.com.voxlibris.data.*
import br.com.voxlibris.profile.*
import br.com.voxlibris.recommendation.*
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class SuggestionsPersistenceTest {
    @Test fun decisionsAndIncorporationSurviveReopeningAndListDeletionPreservesBookRatingAndProfile() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val name = "suggestions-${UUID.randomUUID()}.db"
        var db = CatalogDatabase.open(context, name)
        try {
            var catalog = Catalog(RoomBookStore(db))
            var libraries = Libraries(RoomLibraryStore(db))
            var suggestions = Suggestions(RoomRecommendationStore(db), catalog, libraries)
            RoomRecommendationStore(db).putList(storedSuggestion())
            val library = (libraries.save("Viagem") as LibraryResult.Saved).library
            Profiles(RoomProfileStore(db)).save(DeclaredPreferences("Poesia"))
            suggestions.postpone("item")
            suggestions.block("item")
            db.close()
            db = CatalogDatabase.open(context, name)
            catalog = Catalog(RoomBookStore(db))
            libraries = Libraries(RoomLibraryStore(db))
            suggestions = Suggestions(RoomRecommendationStore(db), catalog, libraries)
            assertEquals("item", suggestions.deferred().single().id)
            assertEquals("livro|autora", suggestions.current().blocked.single().workKey)
            assertNull(suggestions.registration("item"))
            suggestions.unblock("livro|autora")
            suggestions.recover("item")
            val result = suggestions.incorporate("item", suggestions.registration("item")!!.copy(title = "Revisado"),
                setOf(library.id)) as SaveResult.Saved
            assertEquals(ReadingStatus.WANT_TO_READ, Readings(RoomReadingStore(db)).history(result.book.id).status)
            assertTrue(Readings(RoomReadingStore(db)).history(result.book.id).records.isEmpty())
            val ratings = Ratings(RoomRatingStore(db))
            assertEquals(Rating(), ratings.current(result.book.id))
            ratings.save(result.book.id, Rating(comment = "Comentário preservado"))
            suggestions.block("item")
            suggestions.deleteList("list", true)
            db.close()
            db = CatalogDatabase.open(context, name)
            val book = Catalog(RoomBookStore(db)).book(result.book.id)!!
            assertEquals("Revisado", book.title)
            assertTrue(book.metadata.bibliographicSource.contains("OL1W"))
            assertTrue(book.metadata.bibliographicSource.contains("lista list"))
            assertEquals(listOf(library), Libraries(RoomLibraryStore(db)).forBook(book.id))
            assertEquals("Comentário preservado", Ratings(RoomRatingStore(db)).current(book.id).comment)
            assertEquals("Poesia", Profiles(RoomProfileStore(db)).current().declared.interests)
            val workspace = RoomRecommendationStore(db).workspace()
            assertTrue(workspace.lists.isEmpty())
            assertEquals(1, workspace.blocked.size)
        } finally { db.close(); context.deleteDatabase(name) }
    }

    @Test fun failureAfterWritingSuggestionRollsBackBookCollectionsAndStateInRealRoom() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val name = "suggestions-rollback-${UUID.randomUUID()}.db"
        val db = CatalogDatabase.open(context, name)
        try {
            val catalog = Catalog(RoomBookStore(db))
            val libraries = Libraries(RoomLibraryStore(db))
            val store = RoomRecommendationStore(db)
            store.putList(storedSuggestion())
            val library = (libraries.save("Viagem") as LibraryResult.Saved).library
            val failing = object : SuggestionStore by store {
                override suspend fun putList(list: RecommendationList) {
                    store.putList(list)
                    error("failure after SQL")
                }
            }
            val suggestions = Suggestions(failing, catalog, libraries)
            assertEquals(SaveResult.Failed, suggestions.incorporate("item", BookDraft("Corrigido", "Autora"), setOf(library.id)))
            assertTrue(catalog.books().isEmpty())
            assertTrue(libraries.books(library.id).isEmpty())
            assertEquals(RecommendationState.PENDING, suggestions.current().latest!!.items.single().state)
            assertEquals("OL1W", suggestions.current().latest!!.items.single().evidence.single().identifier)
        } finally { db.close(); context.deleteDatabase(name) }
    }

    @Test fun catalogSelectionUsesPersistedHistoryAndCollectionsWithoutChangingThem() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val name = "catalog-choices-${UUID.randomUUID()}.db"
        val db = CatalogDatabase.open(context, name)
        try {
            val catalog = Catalog(RoomBookStore(db))
            val libraries = Libraries(RoomLibraryStore(db))
            val readings = Readings(RoomReadingStore(db))
            val store = RoomRecommendationStore(db)
            val read = (catalog.save(BookDraft("Lido")) as SaveResult.Saved).book
            val unread = (catalog.save(BookDraft("Novo")) as SaveResult.Saved).book
            val library = (libraries.save("Viagem") as LibraryResult.Saved).library
            libraries.setMemberships(read.id, setOf(library.id))
            readings.recordExternal(read.id, ReadingStatus.COMPLETED, confirmed = true)
            val choices = CatalogChoices(catalog, libraries, readings, store)
            assertEquals(listOf(unread.id), choices.choose().map { it.book.id })
            assertTrue(choices.choose(libraryId = library.id).isEmpty())
            assertEquals(read.id, choices.choose(includeRereads = true, libraryId = library.id).single().book.id)
            assertEquals(1, readings.history(read.id).records.size)
            assertTrue(store.workspace().lists.isEmpty())
        } finally { db.close(); context.deleteDatabase(name) }
    }
}

internal fun storedSuggestion() = RecommendationList("list", "2026-10-26T12:00:00Z", "Pedido de teste", "Poesia",
    "", RecommendationFocus.BALANCED, listOf(ConfirmedRecommendation("item", "livro|autora", "Livro", "Autora",
        "Uma história sobre memória.", "Dialoga com seus interesses.", RecommendationCategory.CLOSE,
        LanguageHint.UNKNOWN, evidence = listOf(BibliographicEvidence("Open Library",
            "https://openlibrary.org/works/OL1W", "OL1W", "2026-10-26T12:00:00Z", "Livro", "Autora")))), "Confirmada")
