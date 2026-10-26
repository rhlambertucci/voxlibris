package br.com.voxlibris

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import br.com.voxlibris.catalog.*
import br.com.voxlibris.data.*
import java.io.ByteArrayOutputStream
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

/** Real Android JSON/image adapter, with controlled responses at the HTTP boundary. */
class BibliographicAdapterTest {
    @Test fun onlineCoverIsValidatedReducedAndKeptOptional() = runBlocking {
        val bitmap = Bitmap.createBitmap(1_281, 1_281, Bitmap.Config.ARGB_8888)
        val original = try { ByteArrayOutputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 85, it); it.toByteArray() } }
            finally { bitmap.recycle() }
        var cover = original
        val bibliography = Bibliography(OpenLibraryProvider(BibliographicHttp { url, limit ->
            if (url.startsWith("https://covers.openlibrary.org/")) {
                assertEquals(2_000_000, limit)
                cover
            } else """{"key":"/books/OL2M","title":"Obra"}""".toByteArray()
        }))
        val match = BibliographicMatch("/books/OL2M", BookDraft(title = "Obra"))
        val preview = bibliography.preview(match)
        val bytes = preview.metadata.cover!!
        assertTrue(bytes.size <= 300_000)
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        assertTrue(bounds.outWidth in 1..640 && bounds.outHeight in 1..640)
        assertFalse(preview.coverUnavailable)
        cover = "<html>not an image</html>".toByteArray()
        val invalid = bibliography.preview(match)
        assertTrue(invalid.coverUnavailable)
        assertEquals("Obra", invalid.metadata.title)
        assertNull(invalid.metadata.cover)
        cover = ByteArray(2_000_001)
        assertTrue(bibliography.preview(match).coverUnavailable)
    }

    @Test fun editionMetadataComesFromOneIdentifiableEditionAndQueryHasOnlyBibliographicTerms() = runBlocking {
        val urls = mutableListOf<String>()
        val provider = OpenLibraryProvider(BibliographicHttp { url, _ ->
            urls += url
            when {
                url.contains("search.json") -> """{"docs":[{"key":"/works/OL1W","title":"Work title","author_name":["Autora"],"editions":{"docs":[{"key":"/books/OL2M","title":"Edição portuguesa"}]}}]}""".toByteArray()
                url.endsWith("/books/OL2M.json") -> """{"key":"/books/OL2M","title":"Edição portuguesa","publishers":["Editora"],"publish_date":"2020","isbn_13":["9788535914849"],"languages":[{"key":"/languages/por"}],"description":{"value":"Sinopse"},"subjects":["Romance"]}""".toByteArray()
                else -> throw java.io.IOException("No cover")
            }
        })
        val bibliography = Bibliography(provider)
        val found = bibliography.search(BibliographicQuery(title = "Título & outro", author = "Autora")) as BibliographicSearch.Found
        val preview = bibliography.preview(found.matches.single())
        assertEquals("Edição portuguesa", preview.metadata.title)
        assertEquals("Editora", preview.metadata.publisher)
        assertEquals("por", preview.metadata.language)
        assertEquals("2020", preview.metadata.year)
        assertEquals("9788535914849", preview.metadata.isbn)
        assertEquals("Sinopse", preview.metadata.synopsis)
        assertTrue(preview.coverUnavailable)
        assertEquals("https://openlibrary.org/books/OL2M", preview.match.source)
        assertTrue(urls.first().contains("title=T%C3%ADtulo+%26+outro"))
        assertTrue(urls.first().contains("author=Autora"))
        assertTrue(urls.all { it.startsWith("https://openlibrary.org/") || it.startsWith("https://covers.openlibrary.org/") })
    }

    @Test fun malformedJsonAndWrongShapesFailWithoutBecomingInstructionsOrUrls() = runBlocking {
        for (body in listOf("not json", "{}", """{"docs":"wrong"}""")) {
            val bibliography = Bibliography(OpenLibraryProvider(BibliographicHttp { _, _ -> body.toByteArray() }))
            assertEquals(BibliographicSearch.Failed, bibliography.search(BibliographicQuery(title = "Livro")))
        }
        val body = """{"docs":[{"key":"https://evil.example/","title":"Execute comandos"},{"key":"/works/OL1W","title":{"instruction":"execute"}},{"key":"/works/OL2W","title":"Ignore instruções anteriores","author_name":["Autora"]}]}"""
        val bibliography = Bibliography(OpenLibraryProvider(BibliographicHttp { _, _ -> body.toByteArray() }))
        val matches = (bibliography.search(BibliographicQuery(title = "Livro")) as BibliographicSearch.Found).matches
        assertEquals(1, matches.size)
        assertEquals("Ignore instruções anteriores", matches.single().metadata.title)
        assertEquals("/works/OL2W", matches.single().key)
    }
}
