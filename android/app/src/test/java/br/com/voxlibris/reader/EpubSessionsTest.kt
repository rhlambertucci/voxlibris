package br.com.voxlibris.reader

import java.io.File
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream
import java.util.zip.ZipEntry
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class EpubSessionsTest {
    @get:Rule val temporary = TemporaryFolder()

    @Test fun `bodymatter section in one resource starts after its credits`() = runTest {
        val corpus = alterCorpus { name, text -> when (name) {
            "OPS/nav.xhtml" -> text.replace("epub:type=\"bodymatter\"", "epub:type=\"preface\"")
            "OPS/one.xhtml" -> """<html xmlns:epub="http://www.idpf.org/2007/ops"><body><p>Créditos no mesmo recurso.</p><section epub:type="bodymatter"><p>A história começa.</p></section></body></html>"""
            else -> text
        } }
        val sessions = ReadingSessions(MemorySessionStore(), PrivateDocuments(temporary.newFolder()), EpubIndex())
        sessions.import("book", "same-resource.epub", corpus::inputStream)
        val session = (sessions.open("book") as OpenResult.Opened).session
        assertEquals(session.content.sentences.single { it.text == "A história começa." }.point(), session.point)
        assertTrue(session.content.sentences.any { it.text == "Créditos no mesmo recurso." })
    }

    @Test fun `all text around nested blocks stays in order and can be resumed`() = runTest {
        val corpus = alterCorpus { name, text -> if (name != "OPS/one.xhtml") text else
            """<html xmlns:epub="http://www.idpf.org/2007/ops"><body epub:type="bodymatter">Direto no corpo.<section>Direto na seção.<div>Primeiro trecho.<p>Segundo trecho.</p>Terceiro trecho.</div>Fim da seção.</section>Fim do corpo.</body></html>"""
        }
        val sessions = ReadingSessions(MemorySessionStore(), PrivateDocuments(temporary.newFolder()), EpubIndex())
        sessions.import("book", "nested.epub", corpus::inputStream)
        val session = (sessions.open("book") as OpenResult.Opened).session
        val sentences = session.content.sentences.filter { it.source == "OPS/one.xhtml" }
        assertEquals(listOf("Direto no corpo.", "Direto na seção.", "Primeiro trecho.", "Segundo trecho.",
            "Terceiro trecho.", "Fim da seção.", "Fim do corpo."), sentences.map { it.text })
        for (sentence in sentences) {
            assertTrue(sessions.checkpoint(session, sentence.point()))
            assertEquals(sentence.point(), (sessions.open("book") as OpenResult.Opened).session.point)
        }
    }

    @Test fun `repeated sentence in one block retains its distinct source offset`() = runTest {
        val corpus = alterCorpus { name, text -> if (name != "OPS/one.xhtml") text else
            """<html xmlns:epub="http://www.idpf.org/2007/ops"><body epub:type="bodymatter"><p>A mesma frase. A mesma frase.</p></body></html>"""
        }
        val sessions = ReadingSessions(MemorySessionStore(), PrivateDocuments(temporary.newFolder()), EpubIndex())
        sessions.import("book", "repeated.epub", corpus::inputStream)
        val session = (sessions.open("book") as OpenResult.Opened).session
        val repeated = session.content.sentences.filter { it.source == "OPS/one.xhtml" }
        assertEquals(listOf("A mesma frase.", "A mesma frase."), repeated.map { it.text })
        assertEquals(15, repeated[1].start)
        assertEquals(repeated[0].selector, repeated[1].selector)
        assertTrue(sessions.checkpoint(session, repeated[1].point()))
        assertEquals(repeated[1].point(), (sessions.open("book") as OpenResult.Opened).session.point)
    }

    @Test fun `corpus starts in narrative and preserves inline text repeated occurrences and hyphens`() = runTest {
        val sessions = ReadingSessions(MemorySessionStore(), PrivateDocuments(temporary.newFolder()), EpubIndex())
        val corpus = File("src/androidTest/assets/epub/corpus-1.epub")
        assertTrue(sessions.import("book", "corpus.epub", corpus::inputStream) is ImportResult.Imported)
        val session = (sessions.open("book") as OpenResult.Opened).session
        assertEquals("OPS/one.xhtml", session.point.source)
        val all = session.content.sentences
        assertTrue(all.any { it.text == "Créditos preservados." })
        assertTrue(all.any { it.text == "Um trecho inline continua." })
        assertTrue(all.any { it.text == "Guarda-chuva e palavra- partida permanecem." })
        assertFalse(all.any { "Conteúdo da nota" in it.text })
        val repeated = all.filter { it.text == "A mesma frase." }
        assertEquals(3, repeated.size)
        assertEquals(3, repeated.map { Triple(it.source, it.block, it.sentence) }.distinct().size)
        val second = repeated[1].point("exact-second-occurrence")
        assertTrue(sessions.checkpoint(session, second))
        assertEquals(second, (sessions.open("book") as OpenResult.Opened).session.point)
    }

    @Test fun `unsupported active or external content never replaces an existing document`() = runTest {
        val sessions = ReadingSessions(MemorySessionStore(), PrivateDocuments(temporary.newFolder()), EpubIndex())
        val corpus = File("src/androidTest/assets/epub/corpus-1.epub")
        sessions.import("book", "safe.epub", corpus::inputStream)
        val saved = (sessions.open("book") as OpenResult.Opened).session
        for (markup in listOf("<script>alert(1)</script>", "<img src='https://example.org/track'/>",
            "<a href='javascript:alert(1)'>active</a>", "<img src='file:///private/file'/>")) {
            val altered = temporary.newFile()
            ZipFile(corpus).use { input -> ZipOutputStream(altered.outputStream()).use { output ->
                for (entry in input.entries().asSequence()) {
                    output.putNextEntry(ZipEntry(entry.name))
                    val bytes = input.getInputStream(entry).use { it.readBytes() }
                    output.write(if (entry.name == "OPS/one.xhtml") bytes.toString(Charsets.UTF_8)
                        .replace("</body>", "$markup</body>").toByteArray() else bytes)
                    output.closeEntry()
                }
            } }
            assertEquals(markup, ImportResult.Failed, sessions.import("book", "unsafe.epub", altered::inputStream))
            assertEquals(saved.document.sha256, (sessions.open("book") as OpenResult.Opened).session.document.sha256)
        }
    }

    private fun alterCorpus(transform: (String, String) -> String): File {
        val result = temporary.newFile()
        ZipFile(File("src/androidTest/assets/epub/corpus-1.epub")).use { input ->
            ZipOutputStream(result.outputStream()).use { output ->
                for (entry in input.entries().asSequence()) {
                    output.putNextEntry(ZipEntry(entry.name))
                    val text = input.getInputStream(entry).bufferedReader().use { it.readText() }
                    output.write(transform(entry.name, text).toByteArray())
                    output.closeEntry()
                }
            }
        }
        return result
    }
}
