package br.com.voxlibris.data

import br.com.voxlibris.catalog.*
import java.io.ByteArrayOutputStream
import java.net.URL
import java.net.URLEncoder
import javax.net.ssl.HttpsURLConnection
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONObject

fun interface BibliographicHttp {
    suspend fun get(url: String, maxBytes: Int): ByteArray
}

/** HTTPS only, fixed hosts, no redirects/cookies/logging, bounded responses and timeouts. */
class HttpsBibliographicHttp : BibliographicHttp {
    private val gate = Mutex()
    private var lastRequest = 0L
    override suspend fun get(url: String, maxBytes: Int): ByteArray = withContext(Dispatchers.IO) {
        val target = URL(url)
        require(target.protocol == "https" && target.host in setOf("openlibrary.org", "covers.openlibrary.org", "www.wikidata.org") &&
            target.port == -1 && target.userInfo == null)
        gate.withLock {
            val remaining = 1_000 - (System.nanoTime() - lastRequest) / 1_000_000
            if (remaining > 0) delay(remaining)
            lastRequest = System.nanoTime()
        }
        ensureActive()
        val connection = target.openConnection() as HttpsURLConnection
        val started = System.nanoTime()
        try {
            connection.instanceFollowRedirects = false
            connection.connectTimeout = 7_000
            connection.readTimeout = 7_000
            connection.useCaches = false
            connection.setRequestProperty("User-Agent", "VoxLibris/0.1 (https://github.com/rhlambertucci/voxlibris)")
            connection.setRequestProperty("Accept", if (target.host == "covers.openlibrary.org") "image/jpeg" else "application/json")
            check(connection.responseCode == 200)
            require(connection.contentLengthLong <= maxBytes)
            connection.inputStream.use { input ->
                ByteArrayOutputStream().use { output ->
                    val buffer = ByteArray(8_192)
                    while (true) {
                        ensureActive()
                        check((System.nanoTime() - started) / 1_000_000 < 15_000)
                        val count = input.read(buffer)
                        if (count < 0) break
                        require(output.size() + count <= maxBytes)
                        output.write(buffer, 0, count)
                    }
                    output.toByteArray()
                }
            }
        } finally { connection.disconnect() }
    }
}

class OpenLibraryProvider(private val http: BibliographicHttp = HttpsBibliographicHttp()) : BibliographicProvider {
    override suspend fun search(query: BibliographicQuery): List<BibliographicMatch> {
        val terms = listOf("title" to query.title, "author" to query.author, "isbn" to query.isbn)
            .filter { it.second.isNotBlank() }.joinToString("&") { "${it.first}=${URLEncoder.encode(it.second, "UTF-8")}" }
        val response = json("https://openlibrary.org/search.json?$terms&lang=pt&limit=5&fields=key,title,author_name,editions,editions.key,editions.title")
        val docs = response.getJSONArray("docs")
        return (0 until minOf(docs.length(), 5)).mapNotNull { index ->
            val work = docs.optJSONObject(index) ?: return@mapNotNull null
            val edition = work.optJSONObject("editions")?.optJSONArray("docs")?.optJSONObject(0)
            val entry = edition ?: work
            val key = entry.text("key", 80)
            val title = entry.text("title", 500)
            if (!validKey(key) || title.isBlank()) null else BibliographicMatch(key,
                BookDraft(title = title, author = work.strings("author_name").joinToString(", ").take(500)))
        }
    }

    override suspend fun details(match: BibliographicMatch): BookDraft {
        require(validKey(match.key))
        val record = json("https://openlibrary.org${match.key}.json")
        require(record.text("key", 80) == match.key)
        val description = record.description()
        // An edition's ISBN, language and publisher stay together, never taken from work-wide arrays.
        val workKey = record.optJSONArray("works")?.optJSONObject(0)?.text("key", 80)
        val work = if (description.isBlank() && workKey != null && Regex("/works/OL[0-9]+W").matches(workKey)) {
            try { json("https://openlibrary.org$workKey.json").also { require(it.text("key", 80) == workKey) }
            } catch (cancelled: CancellationException) { throw cancelled
            } catch (_: Exception) { null }
        } else null
        val language = record.optJSONArray("languages")?.optJSONObject(0)?.text("key", 40)
            ?.takeIf { Regex("/languages/[a-z]{3}").matches(it) }?.substringAfterLast('/').orEmpty()
        val isbn = (record.strings("isbn_13") + record.strings("isbn_10"))
            .firstOrNull { Regex("[0-9Xx-]{10,17}").matches(it) }.orEmpty()
        val year = Regex("(?<![0-9])[0-9]{4}(?![0-9])").find(record.text("publish_date", 100))?.value.orEmpty()
        return match.metadata.copy(title = record.text("title", 500).ifBlank { match.metadata.title },
            synopsis = description.ifBlank { work?.description().orEmpty() },
            genre = (record.strings("subjects") + work?.strings("subjects").orEmpty()).firstOrNull().orEmpty(),
            language = language, publisher = record.strings("publishers").joinToString(", ").take(500),
            year = year, isbn = isbn)
    }

    override suspend fun cover(match: BibliographicMatch): ByteArray? {
        require(validKey(match.key))
        if (!match.key.startsWith("/books/")) return null
        val bytes = http.get("https://covers.openlibrary.org/b/olid/${match.key.substringAfterLast('/')}-M.jpg?default=false", 2_000_000)
        return withContext(Dispatchers.Default) { CoverImages.fromBytes(bytes) }
    }

    private suspend fun json(url: String): JSONObject {
        val bytes = http.get(url, 1_000_000)
        require(bytes.size <= 1_000_000)
        return JSONObject(bytes.toString(Charsets.UTF_8))
    }

    private fun validKey(key: String) = Regex("/(books/OL[0-9]+M|works/OL[0-9]+W)").matches(key)
    private fun JSONObject.text(key: String, limit: Int): String = (opt(key) as? String)?.takeIf { it.length <= limit }
        ?.filter { !it.isISOControl() || it == '\n' || it == '\t' }?.trim().orEmpty()
    private fun JSONObject.description(): String = when (val value = opt("description")) {
        is String -> value.take(10_000)
        is JSONObject -> value.text("value", 10_000)
        else -> ""
    }
    private fun JSONObject.strings(key: String): List<String> {
        val values = optJSONArray(key) ?: return emptyList()
        return (0 until minOf(values.length(), 10)).mapNotNull { (values.opt(it) as? String)?.takeIf { it.length <= 500 }?.trim() }
            .filter { it.isNotBlank() }
    }
}
