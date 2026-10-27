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
}
