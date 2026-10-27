package br.com.voxlibris.data

import br.com.voxlibris.recommendation.BibliographicEvidence
import br.com.voxlibris.recommendation.ConfirmationOutcome
import br.com.voxlibris.recommendation.WorkConfirmation
import java.net.URLEncoder
import java.text.Normalizer
import java.time.Instant
import java.util.Locale
import org.json.JSONArray
import org.json.JSONObject

/**
 * Confirms a model candidate against Open Library and, when that catalog has no exact match,
 * Wikidata. Only title and author leave the app. A collaborative catalog entry is identifiable
 * evidence, never an edition, ISBN, pagination or availability guarantee.
 */
class OpenLibraryWikidataConfirmation(
    private val http: BibliographicHttp = HttpsBibliographicHttp(),
    private val clock: () -> Instant = Instant::now,
) : WorkConfirmation {
    override suspend fun confirm(title: String, author: String): ConfirmationOutcome {
        val openLibrary = try {
            openLibrary(title, author)
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            return ConfirmationOutcome.Unavailable
        }
        if (openLibrary != null) return openLibrary
        return try {
            wikidata(title, author)
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            ConfirmationOutcome.Unavailable
        }
    }

    /** Null means no exact Open Library match, so Wikidata may complement the search. */
    private suspend fun openLibrary(title: String, author: String): ConfirmationOutcome? {
        val url = "https://openlibrary.org/search.json?title=${encode(title)}&author=${encode(author)}" +
            "&limit=10&lang=pt&fields=key,title,author_name,editions,editions.key,editions.title"
        val body = json(url)
        if (body.has("error")) return ConfirmationOutcome.Unavailable
        val docs = body.optJSONArray("docs") ?: return ConfirmationOutcome.Unavailable
        val authorKey = authorKey(author)
        val matches = LinkedHashMap<String, BibliographicEvidence>()
        for (index in 0 until minOf(docs.length(), 10)) {
            val doc = docs.optJSONObject(index) ?: continue
            val work = doc.text("key", 80)
            if (!WORK.matches(work)) continue
            val names = doc.strings("author_name")
            val matchedAuthor = names.firstOrNull { authorKey(it) == authorKey } ?: continue
            val sameTitle = normalize(doc.text("title", 500)) == normalize(title)
            val edition = if (sameTitle) null else linkedEdition(doc, title)
            if (!sameTitle && edition == null) continue
            matches[work] = BibliographicEvidence("Open Library",
                "https://openlibrary.org$work", work, clock().toString(),
                edition?.second ?: doc.text("title", 500), matchedAuthor)
        }
        return when (matches.size) {
            0 -> null
            1 -> ConfirmationOutcome.Confirmed(matches.values.toList())
            else -> ConfirmationOutcome.Ambiguous
        }
    }

    private suspend fun wikidata(title: String, author: String): ConfirmationOutcome {
        val searchUrl = "https://www.wikidata.org/w/api.php?format=json&maxlag=5&action=wbsearchentities" +
            "&search=${encode(title)}&language=pt&uselang=pt&type=item&limit=5"
        val search = json(searchUrl)
        if (search.has("error")) return ConfirmationOutcome.Unavailable
        val hits = search.optJSONArray("search") ?: return ConfirmationOutcome.Unavailable
        if (hits.length() == 0) return ConfirmationOutcome.NotFound
        val ids = (0 until minOf(hits.length(), 5)).mapNotNull { index ->
            hits.optJSONObject(index)?.optString("id")?.takeIf { QID.matches(it) }
        }.distinct()
        if (ids.isEmpty()) return ConfirmationOutcome.NotFound
        val detail = entities(ids, withClaims = true) ?: return ConfirmationOutcome.Unavailable
        val key = authorKey(author)
        val candidates = mutableListOf<Triple<String, String, List<String>>>()
        val authorIds = LinkedHashSet<String>()
        for (id in ids) {
            val item = detail.optJSONObject(id) ?: continue
            if (!literary(item) || hasP629(item)) continue
            val matchedTitle = titleIn(item, title) ?: continue
            val people = p50(item)
            if (people.isEmpty()) continue
            authorIds += people
            candidates += Triple(id, matchedTitle, people)
        }
        if (candidates.isEmpty()) return ConfirmationOutcome.NotFound
        val people = entities(authorIds.toList(), withClaims = false) ?: return ConfirmationOutcome.Unavailable
        val confirmed = candidates.mapNotNull { (id, matchedTitle, peopleIds) ->
            val authorId = peopleIds.firstOrNull { person ->
                authorNames(people.optJSONObject(person)).any { authorKey(it) == key }
            } ?: return@mapNotNull null
            val matchedAuthor = authorNames(people.optJSONObject(authorId))
                .firstOrNull { authorKey(it) == key } ?: author
            BibliographicEvidence("Wikidata", "https://www.wikidata.org/wiki/$id", id,
                clock().toString(), matchedTitle, matchedAuthor)
        }
        return when (confirmed.size) {
            0 -> ConfirmationOutcome.NotFound
            1 -> ConfirmationOutcome.Confirmed(confirmed)
            else -> ConfirmationOutcome.Ambiguous
        }
    }

    private suspend fun entities(ids: List<String>, withClaims: Boolean): JSONObject? {
        if (ids.isEmpty()) return JSONObject()
        val props = if (withClaims) "info|labels|aliases|claims" else "info|labels|aliases"
        val url = "https://www.wikidata.org/w/api.php?format=json&maxlag=5&action=wbgetentities" +
            "&ids=${encode(ids.joinToString("|"))}&props=${encode(props)}&languages=pt|en&languagefallback=1"
        val body = json(url)
        if (body.has("error")) return null
        return body.optJSONObject("entities") ?: return null
    }

    private fun linkedEdition(doc: JSONObject, title: String): Pair<String, String>? {
        val editions = doc.optJSONObject("editions")?.optJSONArray("docs") ?: return null
        for (index in 0 until minOf(editions.length(), 10)) {
            val edition = editions.optJSONObject(index) ?: continue
            val key = edition.text("key", 80)
            val editionTitle = edition.text("title", 500)
            if (KEY.matches(key) && normalize(editionTitle) == normalize(title)) return key to editionTitle
        }
        return null
    }

    private fun literary(item: JSONObject) = values(item, "P31").any {
        (it as? JSONObject)?.optString("id") in LITERARY_TYPES
    }

    private fun hasP629(item: JSONObject) = values(item, "P629").isNotEmpty()

    private fun p50(item: JSONObject): List<String> = values(item, "P50").mapNotNull {
        (it as? JSONObject)?.optString("id")?.takeIf { id -> QID.matches(id) }
    }

    private fun titleIn(item: JSONObject, title: String): String? {
        val wanted = normalize(title)
        return authorNames(item).firstOrNull { normalize(it) == wanted } ?: values(item, "P1476")
            .mapNotNull { (it as? JSONObject)?.optString("text")?.takeIf { text -> text.isNotBlank() } }
            .firstOrNull { normalize(it) == wanted }
    }

    private fun authorNames(item: JSONObject?): List<String> {
        if (item == null) return emptyList()
        return labels(item) + aliases(item)
    }

    private fun labels(item: JSONObject): List<String> {
        val labels = item.optJSONObject("labels") ?: return emptyList()
        return labels.keys().asSequence().mapNotNull { labels.optJSONObject(it)?.optString("value") }
            .filter { it.isNotBlank() }.toList()
    }

    private fun aliases(item: JSONObject): List<String> {
        val aliases = item.optJSONObject("aliases") ?: return emptyList()
        return aliases.keys().asSequence().flatMap { language ->
            val values = aliases.optJSONArray(language)
            (0 until (values?.length() ?: 0)).mapNotNull { values?.optJSONObject(it)?.optString("value") }
        }.filter { it.isNotBlank() }.toList()
    }

    private fun values(item: JSONObject, property: String): List<Any> {
        val claims = item.optJSONObject("claims")?.optJSONArray(property) ?: return emptyList()
        return (0 until minOf(claims.length(), 20)).mapNotNull { index ->
            val claim = claims.optJSONObject(index) ?: return@mapNotNull null
            if (claim.optString("rank") == "deprecated") return@mapNotNull null
            val snak = claim.optJSONObject("mainsnak") ?: return@mapNotNull null
            if (snak.optString("snaktype") != "value") return@mapNotNull null
            snak.optJSONObject("datavalue")?.opt("value")
        }
    }

    private suspend fun json(url: String): JSONObject {
        val bytes = http.get(url, 1_000_000)
        require(bytes.size <= 1_000_000)
        return JSONObject(bytes.toString(Charsets.UTF_8))
    }

    private fun encode(value: String) = URLEncoder.encode(value, "UTF-8")

    private fun JSONObject.text(key: String, limit: Int): String = (opt(key) as? String)
        ?.takeIf { it.length <= limit }?.trim().orEmpty()

    private fun JSONObject.strings(key: String): List<String> {
        val values = optJSONArray(key) ?: return emptyList()
        return (0 until minOf(values.length(), 10)).mapNotNull {
            (values.opt(it) as? String)?.takeIf { text -> text.length <= 500 }?.trim()
        }.filter { it.isNotBlank() }
    }

    companion object {
        private val WORK = Regex("/works/OL[0-9]+W")
        private val KEY = Regex("/(books/OL[0-9]+M|works/OL[0-9]+W)")
        private val QID = Regex("Q[0-9]+")
        private val LITERARY_TYPES = setOf("Q571", "Q8261", "Q7725634", "Q47461344", "Q149537", "Q49084")

        internal fun normalize(value: String?): String = Normalizer.normalize(value.orEmpty(), Normalizer.Form.NFD)
            .replace(Regex("\\p{M}"), "").lowercase(Locale.ROOT)
            .replace(Regex("[^\\p{L}\\p{N}]+"), " ").trim()

        private fun authorKey(value: String) = normalize(value).replace(" ", "")
    }
}
