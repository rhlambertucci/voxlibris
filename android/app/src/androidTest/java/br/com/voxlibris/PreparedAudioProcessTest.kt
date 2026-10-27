package br.com.voxlibris

import androidx.test.platform.app.InstrumentationRegistry
import br.com.voxlibris.catalog.*
import br.com.voxlibris.data.*
import br.com.voxlibris.reader.*
import br.com.voxlibris.voice.LocalVoice
import java.io.File
import java.io.RandomAccessFile
import java.util.UUID
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test

/** write leaves the worker suspended after its first commit; the script kills the process before read. */
class PreparedAudioProcessTest {
    @Test fun processDeathKeepsOnlyConfirmedSegmentsAndRequiresExplicitResume() = runBlocking {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val args = InstrumentationRegistry.getArguments()
        val phase = args.getString("processPhase", "both")
        val name = args.getString("verificationDatabase", "prepared-process-${UUID.randomUUID()}.db")!!
        require(name.startsWith("prepared-process-") && !name.contains('/') && !name.contains('\\'))
        val root = File(context.filesDir, name).apply { mkdirs() }
        var database = CatalogDatabase.open(context, name)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val speech = WaveFixtureSpeech(File(root, "source.wav"))
        val files = PackedAudioFiles(File(root, "packed"))
        val encoder = AndroidOpusEncoder(File(root, "temporary"))
        fun reading() = ReadingSessions(RoomSessionStore(database), PrivateDocuments(File(root, "documents")), EpubIndex())
        var preparation: PreparedAudioSessions? = null
        try {
            if (phase != "read") {
                val book = (Catalog(RoomBookStore(database)).save(BookDraft(title = "Preparo entre processos")) as SaveResult.Saved).book
                reading().import(book.id, "corpus.epub") { instrumentation.context.assets.open("epub/corpus-1.epub") }
                val session = (reading().open(book.id) as OpenResult.Opened).session
                val gated = object : PreparedAudioEncoder {
                    var count = 0
                    override suspend fun encode(wav: File): EncodedAudio {
                        if (count++ > 0) awaitCancellation()
                        return encoder.encode(wav)
                    }
                }
                preparation = PreparedAudioSessions(reading(), speech, gated, RoomPreparedAudioStore(database), files, scope)
                preparation.prepare(session, LocalVoice.ALEX, PreparationSelection.Chapter("OPS/two.xhtml"))
                withTimeout(30000) { while (preparation.state.value.jobs.single().nextIndex == preparation.state.value.jobs.single().startIndex) delay(20) }
                val clip = preparation.audio(session, session.content.sentences.first { it.source == "OPS/two.xhtml" }, LocalVoice.ALEX)!!
                RandomAccessFile(clip.file, "rw").use { it.seek(it.length()); it.write(ByteArray(123) { 1 }); it.fd.sync() }
                if (phase == "write") return@runBlocking
                preparation.cancel(); database.close(); database = CatalogDatabase.open(context, name)
            }
            preparation = PreparedAudioSessions(reading(), speech, encoder, RoomPreparedAudioStore(database), files, scope)
            preparation.restore()
            val job = preparation.state.value.jobs.single()
            assertEquals(PreparationStatus.PAUSED, job.status)
            assertFalse(preparation.state.value.running)
            assertEquals(1, job.nextIndex - job.startIndex)
            val book = Catalog(RoomBookStore(database)).books().single()
            val session = (reading().open(book.id) as OpenResult.Opened).session
            val first = session.content.sentences.first { it.source == "OPS/two.xhtml" }
            val clip = preparation.audio(session, first, LocalVoice.ALEX)!!
            assertEquals(clip.byteLength, clip.file.length())
            preparation.resume(job.id)
            withTimeout(30000) { while (preparation.state.value.jobs.single().status != PreparationStatus.COMPLETE) delay(20) }
            for (sentence in session.content.sentences.filter { it.source == "OPS/two.xhtml" })
                assertNotNull(preparation.audio(session, sentence, LocalVoice.ALEX))
            assertEquals(session.point, (reading().open(book.id) as OpenResult.Opened).session.point)
        } finally {
            // Deliberately keep write resources alive until instrumentation/process termination.
            if (phase != "write") {
                preparation?.cancel(); scope.cancel(); database.close(); context.deleteDatabase(name); root.deleteRecursively()
            }
        }
    }
}
