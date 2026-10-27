package br.com.voxlibris.reader

import java.io.ByteArrayInputStream
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class PdfSessionsTest {
    @get:Rule val temporary = TemporaryFolder()

    @Test fun `only repeated marginal lines and matching page numbers are removed from narrative`() = runTest {
        val reader = PdfIndex { PdfExtraction((1..3).map { number ->
            PdfPage(number, 600.0, 800.0, listOf(
                PdfText("Cabeçalho conhecido", 50.0, 780.0, 140.0, 12.0),
                PdfText("Texto preservado $number.", 50.0, 700.0, 160.0, 12.0),
                PdfText("Ambíguo $number", 50.0, 40.0, 100.0, 12.0),
                PdfText(number.toString(), 290.0, 20.0, 10.0, 12.0)))
        }) }
        val sessions = ReadingSessions(MemorySessionStore(), PrivateDocuments(temporary.newFolder()), reader)
        sessions.import("book", "cabecalhos.pdf") { ByteArrayInputStream("%PDF-margins".toByteArray()) }
        val session = (sessions.open("book") as OpenResult.Opened).session
        assertEquals(listOf("Texto preservado 1.", "Ambíguo 1", "Texto preservado 2.", "Ambíguo 2", "Texto preservado 3.", "Ambíguo 3"), session.content.sentences.map { it.text })
        assertNull(session.content.pdf!!.narrationStopPage)
    }

    @Test fun `suspect order is visible while hyphens and notes remain available without moving the point`() = runTest {
        val reader = PdfIndex { PdfExtraction(listOf(
            PdfPage(1, 600.0, 800.0, listOf(
                PdfText("Guarda-chuva. Palavra-", 50.0, 700.0, 180.0, 12.0),
                PdfText("partida continua.", 50.0, 680.0, 150.0, 12.0)), notes = listOf("Uma nota sob demanda.")),
            PdfPage(2, 600.0, 800.0, listOf(
                PdfText("Linha inferior.", 50.0, 300.0, 130.0, 12.0),
                PdfText("Linha superior.", 50.0, 700.0, 130.0, 12.0)))
        ), listOf(PdfChapter("Começo", 1))) }
        val sessions = ReadingSessions(MemorySessionStore(), PrivateDocuments(temporary.newFolder()), reader)
        sessions.import("book", "hifens.pdf") { ByteArrayInputStream("%PDF-hyphens".toByteArray()) }
        val session = (sessions.open("book") as OpenResult.Opened).session
        assertEquals(listOf("Guarda-chuva.", "Palavra- partida continua."), session.content.sentences.filter { it.source == "pdf:1" }.map { it.text })
        assertEquals(setOf(PdfProblem.ORDER), session.content.pdf!!.pages[1].problems)
        assertEquals(listOf("Uma nota sob demanda."), session.content.pdf!!.notes[1])
        assertEquals(listOf(PdfChapter("Começo", 1)), session.content.pdf!!.chapters)
        assertFalse(sessions.checkpoint(session, session.content.sentences.last().point(), PositionOrigin.NOTE))
        assertEquals(session.point, (sessions.open("book") as OpenResult.Opened).session.point)
    }

    @Test fun `a blank page remains visible and stops narration before later valid text`() = runTest {
        val reader = PdfIndex { PdfExtraction(listOf(
            PdfPage(1, 600.0, 800.0, listOf(PdfText("Primeira frase.", 50.0, 700.0, 120.0, 12.0))),
            PdfPage(2, 600.0, 800.0, emptyList()),
            PdfPage(3, 600.0, 800.0, listOf(PdfText("Depois da lacuna.", 50.0, 700.0, 140.0, 12.0)))
        )) }
        val sessions = ReadingSessions(MemorySessionStore(), PrivateDocuments(temporary.newFolder()), reader)
        assertTrue(sessions.import("book", "livro.pdf") { ByteArrayInputStream("%PDF-test".toByteArray()) } is ImportResult.Imported)
        val session = (sessions.open("book") as OpenResult.Opened).session
        assertEquals("PDF", session.document.format)
        assertEquals(listOf(1, 2, 3), session.content.pdf!!.pages.map { it.number })
        assertEquals(2, session.content.pdf!!.narrationStopPage)
        assertTrue(session.canNarrate(session.content.sentences.first().point()))
        assertFalse(session.canNarrate(session.content.sentences.last().point()))
        assertTrue(sessions.checkpoint(session, session.content.sentences.last().point()))
        assertEquals(session.content.sentences.last().point(), (sessions.open("book") as OpenResult.Opened).session.point)
    }
}
