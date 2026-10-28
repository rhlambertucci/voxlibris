package br.com.voxlibris.reader

import br.com.voxlibris.voice.LocalVoice
import java.io.ByteArrayInputStream
import kotlinx.coroutines.*
import kotlinx.coroutines.test.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class PdfNarrationSessionsTest {
    @get:Rule val temporary = TemporaryFolder()

    @Test fun `PDF visual point becomes the audible repeated occurrence and resumes partial media after reopening`() = runTest {
        val reading = reading(listOf(page(1, "A mesma frase. A mesma frase."), page(2, "Outra página.")))
        val session = (reading.open("book") as OpenResult.Opened).session
        val repeated = session.content.sentences[1].point()
        assertTrue(reading.checkpoint(session, repeated))
        val visual = (reading.open("book") as OpenResult.Opened).session
        val speech = ControlledSpeech(temporary.newFile())
        val player = ControlledSentencePlayer()
        val presented = mutableListOf<ReadingPoint>()
        val narration = NarrationSessions(reading, speech, player, backgroundScope, present = { presented += it })
        narration.play(visual, LocalVoice.ALEX, 0.9f); runCurrent()
        player.current = PlayerPosition(730, audible = true)
        advanceTimeBy(200); runCurrent()
        assertEquals(repeated, narration.state.value.audible?.contentPoint())
        assertEquals(repeated, presented.single().contentPoint())
        narration.leave()
        val reopened = (reading.open("book") as OpenResult.Opened).session
        assertEquals(repeated, reopened.point.contentPoint())
        assertEquals(730L, reopened.point.mediaOffsetMs)
        assertFalse(reading.checkpoint(reopened, session.point, PositionOrigin.NOTE))
        assertFalse(reading.checkpoint(reopened, session.point, PositionOrigin.APPEARANCE))
        val resumed = NarrationSessions(reading, speech, player, backgroundScope)
        resumed.play(reopened, LocalVoice.ALEX, 1.0f); runCurrent()
        assertEquals(730L, player.startedAt)
        assertEquals(1.0f, player.speed)
        resumed.leave()
    }

    @Test fun `narration and lookahead stop before every detected PDF problem even after visual navigation past it`() = runTest {
        val problems = listOf(
            PdfPage(2, 600.0, 800.0, emptyList()),
            PdfPage(2, 600.0, 800.0, emptyList(), failed = true),
            page(2, "Texto corrompido \uFFFD."),
            PdfPage(2, 600.0, 800.0, listOf(PdfText("Esquerda.", 50.0, 700.0, 50.0, 12.0),
                PdfText("Direita.", 350.0, 700.0, 50.0, 12.0))),
            PdfPage(2, 600.0, 800.0, listOf(PdfText("Inferior.", 50.0, 300.0, 80.0, 12.0),
                PdfText("Superior.", 50.0, 700.0, 80.0, 12.0))))
        for (problem in problems) {
            val reading = reading(listOf(page(1, "Antes do problema."), problem, page(3, "Depois do problema.")))
            val session = (reading.open("book") as OpenResult.Opened).session
            val speech = ControlledSpeech(temporary.newFile())
            val player = ControlledSentencePlayer()
            val narration = NarrationSessions(reading, speech, player, backgroundScope)
            narration.play(session, LocalVoice.ALEX, 1.0f); runCurrent()
            assertEquals(listOf("Antes do problema."), speech.requests.map { it.sentence.text })
            player.current = PlayerPosition(1000, ended = true)
            advanceTimeBy(200); runCurrent()
            assertFalse(narration.state.value.active)
            assertTrue(narration.state.value.message.orEmpty().contains("página 2"))
            assertTrue(narration.state.value.message.orEmpty().contains("substitua"))
            assertEquals(session.point, (reading.open("book") as OpenResult.Opened).session.point.contentPoint())
            val beyond = session.content.sentences.last().point()
            assertTrue(narration.navigate(session, beyond))
            narration.play(session.copy(point = beyond), LocalVoice.ALEX, 1.0f); runCurrent()
            assertFalse(narration.state.value.active)
            assertEquals(listOf("Antes do problema."), speech.requests.map { it.sentence.text })
            narration.leave()
        }
    }

    @Test fun `PDF prepared audio shares playback speeds and partial position without requiring a voice`() = runTest {
        val reading = reading(listOf(page(1, "Primeira frase. A mesma frase."), page(2, "A mesma frase.")))
        val session = (reading.open("book") as OpenResult.Opened).session
        val speech = ControlledSpeech(temporary.newFile())
        val preparation = PreparedAudioSessions(reading, speech,
            FixtureEncoder(temporary.newFile().apply { writeText("Opus fixture") }), MemoryPreparedAudioStore(),
            PackedAudioFiles(temporary.newFolder()), backgroundScope)
        preparation.prepare(session, LocalVoice.ALEX, PreparationSelection.Book)
        withContext(Dispatchers.Default) {
            withTimeout(10000) { while (preparation.state.value.jobs.single().status != PreparationStatus.COMPLETE) {
                testScheduler.runCurrent(); delay(5)
            } }
        }
        speech.available = false
        val player = ControlledSentencePlayer()
        val narration = NarrationSessions(reading, speech, player, backgroundScope, preparation)
        val selected = session.content.sentences.last().point()
        assertTrue(narration.navigate(session, selected))
        narration.playPrepared(session.copy(point = selected), LocalVoice.ALEX)
        withContext(Dispatchers.Default) {
            withTimeout(10000) { while (player.startedAt < 0) { testScheduler.runCurrent(); delay(5) } }
        }
        assertEquals(1.15f, player.speed)
        player.current = PlayerPosition(420, audible = true)
        narration.changeSpeed(2.0f)
        assertEquals(420L, player.position().offsetMs)
        narration.pause()
        val reopened = (reading.open("book") as OpenResult.Opened).session
        assertEquals(selected, reopened.point.contentPoint())
        assertEquals(420L, reopened.point.mediaOffsetMs)
        assertEquals(2.0f, preparation.preference())
        narration.leave()
    }

    @Test fun `PDF audio keeps extracted hyphens and page order while notes and appearance leave narrative position intact`() = runTest {
        val reading = reading(listOf(PdfPage(1, 600.0, 800.0, listOf(
            PdfText("Guarda-chuva. Palavra-", 50.0, 700.0, 180.0, 12.0),
            PdfText("partida continua.", 50.0, 680.0, 150.0, 12.0)), notes = listOf("Nota sob demanda.")),
            page(2, "Última frase.")))
        val session = (reading.open("book") as OpenResult.Opened).session
        val speech = ControlledSpeech(temporary.newFile())
        val player = ControlledSentencePlayer()
        val narration = NarrationSessions(reading, speech, player, backgroundScope)
        narration.play(session, LocalVoice.ALEX, 1.0f); runCurrent()
        val heard = mutableListOf<String>()
        repeat(3) {
            player.current = PlayerPosition(100, audible = true)
            advanceTimeBy(200); runCurrent()
            val point = narration.state.value.audible!!.contentPoint()
            heard += session.content.sentences.single { it.point() == point }.text
            assertFalse(reading.checkpoint(session, session.point, PositionOrigin.NOTE))
            assertFalse(reading.checkpoint(session, session.point, PositionOrigin.APPEARANCE))
            player.current = PlayerPosition(500, ended = true)
            advanceTimeBy(200); runCurrent()
        }
        assertEquals(listOf("Guarda-chuva.", "Palavra- partida continua.", "Última frase."), heard)
        assertEquals(listOf("Nota sob demanda."), session.content.pdf!!.notes[1])
        assertFalse(speech.requests.any { "Nota" in it.sentence.text })
        assertFalse(narration.state.value.active)
        narration.leave()
    }

    private fun page(number: Int, text: String) = PdfPage(number, 600.0, 800.0,
        listOf(PdfText(text, 50.0, 700.0, 250.0, 12.0)))

    private suspend fun reading(pages: List<PdfPage>): ReadingSessions {
        val reading = ReadingSessions(MemorySessionStore(), PrivateDocuments(temporary.newFolder()),
            PdfIndex { PdfExtraction(pages) })
        assertTrue(reading.import("book", "book.pdf") { ByteArrayInputStream("%PDF-controlled".toByteArray()) } is ImportResult.Imported)
        return reading
    }
}
