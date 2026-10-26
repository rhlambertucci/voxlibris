package br.com.voxlibris.catalog

import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

class BibliographyTest {
    private val match = BibliographicMatch("/books/OL123M", BookDraft(title = "Dom Casmurro", author = "Machado de Assis"))
    private class Provider(var matches: List<BibliographicMatch> = emptyList()) : BibliographicProvider {
        var failure = false
        var cover: ByteArray? = null
        var query: BibliographicQuery? = null
        override suspend fun search(query: BibliographicQuery): List<BibliographicMatch> {
            this.query = query
            if (failure) error("Offline")
            return matches
        }
        override suspend fun details(match: BibliographicMatch): BookDraft {
            if (failure) error("Offline")
            return match.metadata
        }
        override suspend fun cover(match: BibliographicMatch): ByteArray? {
            if (failure) error("Offline")
            return cover
        }
    }

    @Test fun emptyOfflineAndInvalidResultsLeaveManualRegistrationAvailable() = runTest {
        val provider = Provider()
        val bibliography = Bibliography(provider)
        assertEquals(BibliographicSearch.Empty, bibliography.search(BibliographicQuery(title = "Ausente")))
        provider.failure = true
        assertEquals(BibliographicSearch.Failed, bibliography.search(BibliographicQuery(title = "Ausente")))
        val preview = bibliography.preview(match)
        assertTrue(preview.detailsUnavailable)
        assertTrue(preview.coverUnavailable)
        val draft = BookDraft(title = "Manual", publisher = "Minha editora", cover = byteArrayOf(9))
        val catalog = Catalog(MemoryBookStore())
        val saved = (catalog.save(draft) as SaveResult.Saved).book
        assertEquals("Minha editora", catalog.book(saved.id)!!.metadata.publisher)
        assertArrayEquals(byteArrayOf(9), catalog.book(saved.id)!!.metadata.cover)
        provider.failure = false
        provider.matches = listOf(match.copy(key = "https://evil.example/"), match.copy(metadata = BookDraft()), match)
        assertEquals(listOf(match), (bibliography.search(BibliographicQuery(title = "Dom")) as BibliographicSearch.Found).matches)
    }

    @Test fun bibliographicQueryIsLimitedAndContainsNoOtherDraftFields() = runTest {
        val provider = Provider(listOf(match))
        Bibliography(provider).search(BibliographicQuery(title = "  Dom Casmurro  ", author = "Machado", isbn = "123"))
        assertEquals(BibliographicQuery("Dom Casmurro", "Machado", "123"), provider.query)
    }

    @Test fun correctionsAndCoverChoiceSurviveLaterSearchesAndDuplicateDecision() = runTest {
        val provider = Provider(listOf(match))
        provider.cover = byteArrayOf(1, 2)
        val bibliography = Bibliography(provider)
        val catalog = Catalog(MemoryBookStore())
        val original = (catalog.save(match.metadata) as SaveResult.Saved).book
        val preview = bibliography.preview(match)
        val reviewed = bibliography.incorporate(BookDraft(cover = byteArrayOf(9)), preview, useCover = false)
            .copy(publisher = "Correção do leitor", synopsis = "Texto pessoal")
        bibliography.search(BibliographicQuery(title = "Dom Casmurro"))
        assertEquals("Correção do leitor", reviewed.publisher)
        assertArrayEquals(byteArrayOf(9), reviewed.cover)
        assertTrue(catalog.save(reviewed) is SaveResult.Duplicate)
        assertEquals(1, catalog.books().size)
        val separate = (catalog.save(reviewed, allowDuplicate = true) as SaveResult.Saved).book
        assertNotEquals(original.id, separate.id)
        catalog.save(reviewed.copy(author = "Autoria corrigida"), separate.id)
        assertEquals("Autoria corrigida", catalog.book(separate.id)!!.author)
        assertEquals("Texto pessoal", catalog.book(separate.id)!!.metadata.synopsis)
    }

    @Test fun searchAndReviewDoNotWriteUntilTheReaderSaves() = runTest {
        val catalog = Catalog(MemoryBookStore())
        val match = BibliographicMatch("/books/OL123M", BookDraft(title = "Dom Casmurro", author = "Machado de Assis"))
        val bibliography = Bibliography(object : BibliographicProvider {
            override suspend fun search(query: BibliographicQuery) = listOf(match)
            override suspend fun details(match: BibliographicMatch) = match.metadata.copy(publisher = "Editora", isbn = "9788535914849")
            override suspend fun cover(match: BibliographicMatch) = byteArrayOf(1, 2)
        })
        val found = bibliography.search(BibliographicQuery(title = "Dom Casmurro")) as BibliographicSearch.Found
        val preview = bibliography.preview(found.matches.single())
        assertTrue(catalog.books().isEmpty())
        val draft = bibliography.incorporate(BookDraft(synopsis = "Minha sinopse"), preview)
        assertEquals("Minha sinopse", draft.synopsis)
        assertEquals("Editora", draft.publisher)
        assertEquals("https://openlibrary.org/books/OL123M", draft.bibliographicSource)
        assertArrayEquals(byteArrayOf(1, 2), draft.cover)
        val saved = (catalog.save(draft) as SaveResult.Saved).book
        assertEquals("Dom Casmurro", catalog.book(saved.id)!!.title)
    }
}
