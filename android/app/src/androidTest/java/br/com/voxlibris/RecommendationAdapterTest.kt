package br.com.voxlibris

import br.com.voxlibris.data.BibliographicHttp
import br.com.voxlibris.data.OpenLibraryWikidataConfirmation
import br.com.voxlibris.recommendation.ConfirmationOutcome
import java.io.IOException
import java.time.Instant
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

/** Controlled HTTP doubles: no catalog is queried by the automated suite. */
class RecommendationAdapterTest {
    private val instant = Instant.parse("2026-10-26T12:00:00Z")

    @Test fun openLibraryConfirmsOnlyTheSameWorkAndAuthorFromTitleAndAuthorAlone() = runBlocking {
        val http = FakeHttp { url ->
            if (url.contains("openlibrary.org/search.json")) openLibrary(
                doc("/works/OL26415828W", "A Máquina do Tempo", "H. G. Wells")) else error("Unexpected $url")
        }
        val outcome = OpenLibraryWikidataConfirmation(http, { instant })
            .confirm("A maquina do tempo", "H.G. Wells")
        val evidence = (outcome as ConfirmationOutcome.Confirmed).evidence.single()
        assertEquals("Open Library", evidence.sourceName)
        assertEquals("/works/OL26415828W", evidence.identifier)
        assertEquals("A Máquina do Tempo", evidence.matchedTitle)
        assertEquals(instant.toString(), evidence.verifiedAt)
        assertEquals(1, http.urls.size)
        assertTrue(http.urls.single().contains("title=A+maquina+do+tempo"))
        assertTrue(http.urls.single().contains("author=H.G.+Wells"))
        assertFalse(http.urls.single().contains("summary"))
        assertFalse(http.urls.single().contains("profile"))
    }

    @Test fun linkedEditionTitleConfirmsTheWorkWithoutBorrowingEditionMetadata() = runBlocking {
        val http = FakeHttp { openLibrary(JSONObject().put("key", "/works/OL26415828W")
            .put("title", "The Time Machine").put("author_name", JSONArray().put("H. G. Wells"))
            .put("editions", JSONObject().put("docs", JSONArray().put(JSONObject()
                .put("key", "/books/OL26415437M").put("title", "A Maquina do Tempo")
                .put("isbn", "9780000000000").put("language", "eng"))))) }
        val outcome = OpenLibraryWikidataConfirmation(http, { instant })
            .confirm("A Maquina do Tempo", "H. G. Wells")
        val evidence = (outcome as ConfirmationOutcome.Confirmed).evidence.single()
        assertEquals("/works/OL26415828W", evidence.identifier)
        assertEquals("A Maquina do Tempo", evidence.matchedTitle)
        assertFalse(evidence.toString().contains("9780000000000"))
        assertFalse(evidence.toString().contains("eng"))
    }

    @Test fun twoExactWorksAreAmbiguousAndDoNotFallBackToAWikidataGuess() = runBlocking {
        val http = FakeHttp {
            openLibrary(doc("/works/OL1W", "Um corpo na biblioteca", "Agatha Christie"),
                doc("/works/OL2W", "Um corpo na biblioteca", "Agatha Christie"))
        }
        assertEquals(ConfirmationOutcome.Ambiguous, OpenLibraryWikidataConfirmation(http, { instant })
            .confirm("Um corpo na biblioteca", "Agatha Christie"))
        assertEquals(1, http.urls.size)
    }

    @Test fun wikidataConfirmsLiteraryWorkByTitleAndP50AndRejectsFilmsEditionsAndUnknownTitles() = runBlocking {
        val film = FakeHttp { url -> wikidata(url, "Q64166529", item("A vida invisível de Eurídice Gusmão",
            "Q11424", "Q123"), author = "Martha Batalha") }
        assertEquals(ConfirmationOutcome.NotFound, OpenLibraryWikidataConfirmation(film, { instant })
            .confirm("A vida invisível de Eurídice Gusmão", "Martha Batalha"))

        val edition = FakeHttp { url -> wikidata(url, "Q100", item("Uma obra", "Q571", "Q200",
            editionOf = "Q999"), author = "Autora") }
        assertEquals(ConfirmationOutcome.NotFound, OpenLibraryWikidataConfirmation(edition, { instant })
            .confirm("Uma obra", "Autora"))

        val unknown = FakeHttp { url -> wikidata(url, "Q100", item("Outro título", "Q571", "Q200"),
            author = "Autora") }
        assertEquals(ConfirmationOutcome.NotFound, OpenLibraryWikidataConfirmation(unknown, { instant })
            .confirm("Uma obra", "Autora"))

        val homonym = FakeHttp { url -> wikidata(url, "Q100", item("Uma obra", "Q571", "Q200"),
            author = "Outra Pessoa") }
        assertEquals(ConfirmationOutcome.NotFound, OpenLibraryWikidataConfirmation(homonym, { instant })
            .confirm("Uma obra", "Autora"))

        val confirmed = FakeHttp { url -> wikidata(url, "Q741407", item("Um corpo na biblioteca",
            "Q571", "Q35064"), author = "Agatha Christie") }
        val outcome = OpenLibraryWikidataConfirmation(confirmed, { instant })
            .confirm("Um corpo na biblioteca", "Agatha Christie")
        val evidence = (outcome as ConfirmationOutcome.Confirmed).evidence.single()
        assertEquals("Wikidata", evidence.sourceName)
        assertEquals("Q741407", evidence.identifier)
        assertEquals("https://www.wikidata.org/wiki/Q741407", evidence.source)
        assertEquals("Agatha Christie", evidence.matchedAuthor)
    }

    @Test fun unavailableCatalogResponsesAreExplicitAndNeverBecomeConfirmations() = runBlocking {
        var calls = 0
        val network = FakeHttp { calls++; throw IOException("offline") }
        assertEquals(ConfirmationOutcome.Unavailable, OpenLibraryWikidataConfirmation(network, { instant })
            .confirm("Uma obra", "Autora"))
        assertEquals(1, calls)

        val maxlag = FakeHttp { url ->
            if (url.contains("openlibrary.org")) openLibrary()
            else JSONObject().put("error", JSONObject().put("code", "maxlag")).toString().toByteArray()
        }
        assertEquals(ConfirmationOutcome.Unavailable, OpenLibraryWikidataConfirmation(maxlag, { instant })
            .confirm("Uma obra", "Autora"))
    }

    private fun openLibrary(vararg docs: JSONObject) = JSONObject().put("docs", JSONArray().apply {
        docs.forEach { put(it) }
    }).toString().toByteArray()

    private fun doc(key: String, title: String, author: String) = JSONObject().put("key", key)
        .put("title", title).put("author_name", JSONArray().put(author))

    private fun item(title: String, type: String, author: String, editionOf: String? = null): JSONObject {
        val claims = JSONObject().put("P31", JSONArray().put(claim(JSONObject().put("id", type))))
            .put("P50", JSONArray().put(claim(JSONObject().put("id", author))))
            .put("P1476", JSONArray().put(claim(JSONObject().put("text", title))))
        if (editionOf != null) claims.put("P629", JSONArray().put(claim(JSONObject().put("id", editionOf))))
        return JSONObject().put("labels", JSONObject().put("pt", JSONObject().put("value", title)))
            .put("aliases", JSONObject()).put("claims", claims)
    }

    private fun claim(value: JSONObject) = JSONObject().put("rank", "normal").put("mainsnak",
        JSONObject().put("snaktype", "value").put("datavalue", JSONObject().put("value", value)))

    private fun wikidata(url: String, id: String, item: JSONObject, author: String): ByteArray {
        return when {
            url.contains("openlibrary.org") -> openLibrary()
            url.contains("wbsearchentities") -> JSONObject()
                .put("search", JSONArray().put(JSONObject().put("id", id))).toString().toByteArray()
            url.contains("%7Cclaims") -> JSONObject().put("entities", JSONObject().put(id, item))
                .toString().toByteArray()
            else -> JSONObject().put("entities", JSONObject()
                .put(itemAuthor(item), person(author))).toString().toByteArray()
        }
    }

    private fun itemAuthor(item: JSONObject): String = item.getJSONObject("claims").getJSONArray("P50")
        .getJSONObject(0).getJSONObject("mainsnak").getJSONObject("datavalue").getJSONObject("value")
        .getString("id")

    private fun person(name: String) = JSONObject().put("labels", JSONObject().put("pt", JSONObject().put("value", name)))
        .put("aliases", JSONObject())

    private class FakeHttp(private val respond: (String) -> ByteArray) : BibliographicHttp {
        val urls = mutableListOf<String>()
        override suspend fun get(url: String, maxBytes: Int): ByteArray {
            urls += url
            return respond(url).also { require(it.size <= maxBytes) }
        }
    }
}
