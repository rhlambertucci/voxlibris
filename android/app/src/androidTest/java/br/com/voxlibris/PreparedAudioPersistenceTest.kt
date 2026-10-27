package br.com.voxlibris

import android.os.Build
import android.os.SystemClock
import androidx.test.platform.app.InstrumentationRegistry
import br.com.voxlibris.catalog.*
import br.com.voxlibris.data.*
import br.com.voxlibris.reader.*
import br.com.voxlibris.voice.LocalVoice
import java.io.*
import java.util.UUID
import java.util.zip.*
import kotlinx.coroutines.*
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

/** Real Room, files, platform Opus and Media3; synthetic PCM is not proof of Kokoro/listening quality. */
class PreparedAudioPersistenceTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext

    @Test fun confirmedAudioSurvivesReopenUncommittedTailAndActualSqlFailure() = runBlocking {
        val name = "prepared-${UUID.randomUUID()}.db"
        val root = File(context.filesDir, name).apply { mkdirs() }
        var database = CatalogDatabase.open(context, name)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val speech = WaveFixtureSpeech(File(root, "source.wav"))
        val files = PackedAudioFiles(File(root, "packed"))
        fun reading() = ReadingSessions(RoomSessionStore(database), PrivateDocuments(File(root, "documents")), EpubIndex())
        val encoder = AndroidOpusEncoder(File(root, "temporary"))
        var preparation: PreparedAudioSessions? = null
        try {
            val book = (Catalog(RoomBookStore(database)).save(BookDraft(title = "Preparo transacional")) as SaveResult.Saved).book
            assertTrue(reading().import(book.id, "compact.epub") { compactPreparationEpub().inputStream() } is ImportResult.Imported)
            val session = (reading().open(book.id) as OpenResult.Opened).session
            val gatedEncoder = object : PreparedAudioEncoder {
                var count = 0
                override suspend fun encode(wav: File): EncodedAudio {
                    if (count++ > 0) awaitCancellation()
                    return encoder.encode(wav)
                }
            }
            preparation = PreparedAudioSessions(reading(), speech, gatedEncoder, RoomPreparedAudioStore(database), files, scope)
            val id = preparation.prepare(session, LocalVoice.ALEX, PreparationSelection.Book)
            withTimeout(30000) { while (preparation.state.value.jobs.single().nextIndex < 1) delay(20) }
            preparation.cancel()
            val previous = preparation.audio(session, session.content.sentences.first(), LocalVoice.ALEX)!!
            val confirmedLength = previous.byteLength
            RandomAccessFile(previous.file, "rw").use { it.seek(it.length()); it.write(ByteArray(100) { 7 }); it.fd.sync() }
            database.close(); database = CatalogDatabase.open(context, name)
            preparation = PreparedAudioSessions(reading(), speech, encoder, RoomPreparedAudioStore(database), files, scope)
            preparation.restore()
            assertEquals(confirmedLength, previous.file.length())
            assertEquals(1, preparation.state.value.jobs.single().nextIndex)
            database.openHelper.writableDatabase.execSQL("CREATE TRIGGER fail_audio BEFORE INSERT ON prepared_segments BEGIN SELECT RAISE(ABORT, 'full'); END")
            preparation.resume(id)
            withTimeout(30000) { while (preparation.state.value.jobs.single().status != PreparationStatus.FAILED) delay(20) }
            assertEquals(1, preparation.state.value.jobs.single().nextIndex)
            assertNull(preparation.audio(session, session.content.sentences[1], LocalVoice.ALEX))
            assertNotNull(preparation.audio(session, session.content.sentences.first(), LocalVoice.ALEX))
            database.openHelper.writableDatabase.execSQL("DROP TRIGGER fail_audio")
            preparation.resume(id)
            withTimeout(60000) { while (preparation.state.value.jobs.single().status != PreparationStatus.COMPLETE) delay(20) }
            assertEquals(session.content.sentences.size, preparation.state.value.jobs.single().nextIndex)
            preparation.preference(2.0f)
            preparation.cancel()
            database.close(); database = CatalogDatabase.open(context, name)
            preparation = PreparedAudioSessions(reading(), speech, encoder, RoomPreparedAudioStore(database), files, scope)
            preparation.restore()
            assertEquals(2.0f, preparation.preference())
            for (sentence in session.content.sentences) assertNotNull(preparation.audio(session, sentence, LocalVoice.ALEX))
            assertEquals(session.point, (reading().open(book.id) as OpenResult.Opened).session.point)
            assertEquals(ReadingStatus.WANT_TO_READ, Readings(RoomReadingStore(database)).history(book.id).status)
        } finally { preparation?.cancel(); scope.cancel(); database.close(); context.deleteDatabase(name); root.deleteRecursively() }
    }

    @Test fun media3ReadsIndexedOpusWithoutTtsAndKeepsPartialPositionAtEverySpeed() = runBlocking {
        val name = "prepared-player-${UUID.randomUUID()}.db"
        val root = File(context.filesDir, name).apply { mkdirs() }
        val database = CatalogDatabase.open(context, name)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        val reading = ReadingSessions(RoomSessionStore(database), PrivateDocuments(File(root, "documents")), EpubIndex())
        val speech = WaveFixtureSpeech(File(root, "source.wav"))
        val preparation = PreparedAudioSessions(reading, speech, AndroidOpusEncoder(File(root, "temporary")),
            RoomPreparedAudioStore(database), PackedAudioFiles(File(root, "packed")), scope)
        val player = Media3SentencePlayer(context)
        val narration = NarrationSessions(reading, speech, player, scope, preparation)
        try {
            val book = (Catalog(RoomBookStore(database)).save(BookDraft(title = "Player Opus")) as SaveResult.Saved).book
            reading.import(book.id, "compact.epub") { compactPreparationEpub().inputStream() }
            val session = (reading.open(book.id) as OpenResult.Opened).session
            preparation.prepare(session, LocalVoice.ALEX, PreparationSelection.Book)
            withTimeout(60000) { while (preparation.state.value.jobs.single().status != PreparationStatus.COMPLETE) delay(20) }
            speech.available = false
            val selected = session.content.sentences[1].point()
            assertTrue(reading.checkpoint(session, selected))
            assertTrue(preparation.audio(session, session.content.sentences[1], LocalVoice.ALEX)!!.byteOffset > 0)
            val start = SystemClock.elapsedRealtime()
            withContext(Dispatchers.Main) { narration.playPrepared(session.copy(point = selected), LocalVoice.ALEX) }
            withTimeout(15000) {
                while (narration.state.value.audible == null) {
                    check(narration.state.value.active) { narration.state.value.message.orEmpty() }; delay(10)
                }
            }
            val latency = SystemClock.elapsedRealtime() - start
            assertEquals(1.15f, narration.state.value.speed)
            delay(300)
            withContext(Dispatchers.Main) { narration.changeSpeed(1.5f) }
            delay(200)
            withContext(Dispatchers.Main) { narration.changeSpeed(2.0f) }
            delay(200)
            withContext(Dispatchers.Main) { narration.pause() }
            val partial = (reading.open(book.id) as OpenResult.Opened).session
            assertEquals(selected, partial.point.contentPoint())
            assertTrue(partial.point.mediaOffsetMs > 0)
            val resumeOffset = partial.point.mediaOffsetMs
            withContext(Dispatchers.Main) { narration.playPrepared(partial, LocalVoice.ALEX, 1.5f) }
            withTimeout(15000) { while (narration.state.value.audible == null) delay(10) }
            withContext(Dispatchers.Main) { narration.pause() }
            val resumed = (reading.open(book.id) as OpenResult.Opened).session.point
            assertEquals(selected, resumed.contentPoint())
            assertTrue(resumed.mediaOffsetMs >= resumeOffset)
            val evidence = File(context.getExternalFilesDir(null), "qa/preparation").apply { mkdirs() }
            File(evidence, "synthetic-opus.json").writeText(JSONObject().put("device", Build.MODEL).put("sdk", Build.VERSION.SDK_INT)
                .put("firstObservedMedia3AudioMs", latency).put("synthesis", "synthetic mono PCM16 24kHz sine; no Kokoro")
                .put("speeds", "1.15, 1.5, 2.0").put("nonzeroPackOffset", true)
                .put("physicalAcceptance", false).put("listeningAcceptance", false).toString(2))
        } finally {
            preparation.cancel(); withContext(Dispatchers.Main) { narration.leave() }; scope.cancel()
            database.close(); context.deleteDatabase(name); root.deleteRecursively()
        }
    }

    @Test fun versionElevenMigrationPreservesBooksPointsAndStartsWithoutPreparedAudio() = runBlocking {
        val name = "prepared-migration-${UUID.randomUUID()}.db"
        val schema = instrumentation.context.assets.open("br.com.voxlibris.data.CatalogDatabase/11.json")
            .bufferedReader().use { JSONObject(it.readText()).getJSONObject("database") }
        context.openOrCreateDatabase(name, 0, null).use { old ->
            val entities = schema.getJSONArray("entities")
            for (i in 0 until entities.length()) {
                val entity = entities.getJSONObject(i)
                val table = entity.getString("tableName")
                old.execSQL(entity.getString("createSql").replace("\${TABLE_NAME}", table))
                val indices = entity.optJSONArray("indices")
                for (j in 0 until (indices?.length() ?: 0)) old.execSQL(indices!!.getJSONObject(j).getString("createSql").replace("\${TABLE_NAME}", table))
            }
            val setup = schema.getJSONArray("setupQueries")
            for (i in 0 until setup.length()) old.execSQL(setup.getString(i))
            old.execSQL("INSERT INTO books VALUES ('old', 'Anterior', NULL, '', '', '', '', '', '', NULL, '')")
            old.execSQL("INSERT INTO reader_points VALUES ('old', 'hash', 'one.xhtml', 2, 3, '#p', 12, 25, 'locator', 1, 'media', 1730)")
            old.version = 11
        }
        val database = CatalogDatabase.open(context, name)
        try {
            assertEquals("Anterior", Catalog(RoomBookStore(database)).book("old")!!.title)
            assertEquals(1730L, RoomSessionStore(database).point("old", "hash")!!.mediaOffsetMs)
            assertTrue(RoomPreparedAudioStore(database).jobs().isEmpty())
            assertEquals(1.15f, RoomPreparedAudioStore(database).speed())
        } finally { database.close(); context.deleteDatabase(name) }
    }

    private fun compactPreparationEpub(): ByteArray {
        val bytes = ByteArrayOutputStream()
        ZipOutputStream(bytes).use { output ->
            output.setComment(UUID.randomUUID().toString())
            ZipInputStream(instrumentation.context.assets.open("epub/corpus-1.epub")).use { input ->
                while (true) {
                    val entry = input.nextEntry ?: break
                    output.putNextEntry(ZipEntry(entry.name))
                    val original = input.readBytes()
                    output.write(if (entry.name == "OPS/one.xhtml") original.toString(Charsets.UTF_8)
                        .replace(Regex("<p>Parágrafo .*?</p>"), "").toByteArray(Charsets.UTF_8) else original)
                    output.closeEntry()
                }
            }
        }
        return bytes.toByteArray()
    }
}

internal class WaveFixtureSpeech(private val file: File) : SentenceSpeech {
    override val configuration = "synthetic-pcm24k-base1.0"
    var available = true
    override suspend fun audio(segment: AudioSegment): File {
        check(available) { "O motor de teste está descarregado; reprodução não pode chamar síntese." }
        if (!file.isFile) DataOutputStream(file.outputStream()).use { out ->
            val count = 24000 * 4
            fun int(value: Int) = out.writeInt(Integer.reverseBytes(value))
            fun short(value: Int) = out.writeShort(java.lang.Short.reverseBytes(value.toShort()).toInt())
            out.writeBytes("RIFF"); int(36 + count * 2); out.writeBytes("WAVEfmt "); int(16)
            short(1); short(1); int(24000); int(48000); short(2); short(16)
            out.writeBytes("data"); int(count * 2)
            repeat(count) { short((kotlin.math.sin(it * 2 * Math.PI * 440 / 24000) * 2500).toInt()) }
        }
        return file
    }
    override suspend fun close() {}
}
