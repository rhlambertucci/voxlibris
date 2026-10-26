package br.com.voxlibris.catalog

import kotlinx.coroutines.CancellationException

/** Only these bibliographic terms cross the network boundary. */
data class BibliographicQuery(val title: String = "", val author: String = "", val isbn: String = "")

data class BibliographicMatch(val key: String, val metadata: BookDraft) {
    val source: String get() = "https://openlibrary.org$key"
}

interface BibliographicProvider {
    suspend fun search(query: BibliographicQuery): List<BibliographicMatch>
    suspend fun details(match: BibliographicMatch): BookDraft
    suspend fun cover(match: BibliographicMatch): ByteArray?
}

sealed interface BibliographicSearch {
    data class Found(val matches: List<BibliographicMatch>) : BibliographicSearch
    data object Empty : BibliographicSearch
    data object Failed : BibliographicSearch
}

data class BibliographicPreview(val match: BibliographicMatch, val metadata: BookDraft,
    val detailsUnavailable: Boolean = false, val coverUnavailable: Boolean = false)

/** Search and review never write to the catalog. Incorporation returns an editable draft. */
class Bibliography(private val provider: BibliographicProvider) {
    suspend fun search(query: BibliographicQuery): BibliographicSearch {
        val clean = BibliographicQuery(query.title.trim().take(200), query.author.trim().take(200), query.isbn.trim().take(32))
        if (clean.title.length < 3 && clean.isbn.length < 3 && clean.author.length < 3) return BibliographicSearch.Empty
        return try {
            val matches = provider.search(clean).filter { valid(it) }.distinctBy { it.key }.take(5)
            if (matches.isEmpty()) BibliographicSearch.Empty else BibliographicSearch.Found(matches)
        } catch (cancelled: CancellationException) { throw cancelled
        } catch (_: Exception) { BibliographicSearch.Failed }
    }

    suspend fun preview(match: BibliographicMatch): BibliographicPreview {
        require(valid(match))
        var detailsUnavailable = false
        val metadata = try {
            provider.details(match).also { require(it.title.isNotBlank() && it.title.length <= 500) }
        } catch (cancelled: CancellationException) { throw cancelled
        } catch (_: Exception) { detailsUnavailable = true; match.metadata }
        val cover = try { provider.cover(match)?.also { require(it.isNotEmpty() && it.size <= 300_000) }
        } catch (cancelled: CancellationException) { throw cancelled
        } catch (_: Exception) { null }
        return BibliographicPreview(match, metadata.copy(cover = cover, bibliographicSource = match.source),
            detailsUnavailable, coverUnavailable = cover == null)
    }

    fun incorporate(draft: BookDraft, preview: BibliographicPreview, useCover: Boolean = true): BookDraft {
        val remote = preview.metadata
        return draft.copy(title = remote.title.ifBlank { draft.title }, author = remote.author.ifBlank { draft.author },
            synopsis = remote.synopsis.ifBlank { draft.synopsis }, genre = remote.genre.ifBlank { draft.genre },
            language = remote.language.ifBlank { draft.language }, publisher = remote.publisher.ifBlank { draft.publisher },
            year = remote.year.ifBlank { draft.year }, isbn = remote.isbn.ifBlank { draft.isbn },
            cover = if (useCover) remote.cover ?: draft.cover else draft.cover,
            bibliographicSource = preview.match.source)
    }

    private fun valid(match: BibliographicMatch) = Regex("/(books/OL[0-9]+M|works/OL[0-9]+W)").matches(match.key) &&
        match.metadata.title.isNotBlank() && match.metadata.title.length <= 500
}
