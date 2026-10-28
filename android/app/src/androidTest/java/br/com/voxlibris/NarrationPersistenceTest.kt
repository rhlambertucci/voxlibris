package br.com.voxlibris

import androidx.test.platform.app.InstrumentationRegistry
import br.com.voxlibris.catalog.*
import br.com.voxlibris.data.*
import br.com.voxlibris.reader.*
import br.com.voxlibris.voice.LocalVoice
import java.io.File
import java.util.UUID
import kotlinx.coroutines.*
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

/** Room and private files, including migration and actual SQLite write failure. No fake store. */
class NarrationPersistenceTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext

    @Test fun partialMediaPointSurvivesReopenAndFailedWriteWithoutMovingToAnotherOccurrence() = runBlocking {
        val name = "narration-${UUID.randomUUID()}.db"
        val directory = File(context.filesDir, "$name-documents")
        var database = CatalogDatabase.open(context, name)
        fun sessions() = ReadingSessions(RoomSessionStore(database), PrivateDocuments(directory), ReadiumPublications(context))
        try {
            val book = (Catalog(RoomBookStore(database)).save(BookDraft(title = "Ponto de áudio")) as SaveResult.Saved).book
            sessions().import(book.id, "corpus.epub") { instrumentation.context.assets.open("epub/corpus-1.epub") }
            val session = (sessions().open(book.id) as OpenResult.Opened).session
            val second = session.content.sentences.filter { it.text == "A mesma frase." }[1]
            val point = second.point("""{"href":"OPS/one.xhtml","type":"application/xhtml+xml"}""")
                .copy(mediaId = "canonical-alex-fixture", mediaOffsetMs = 1730)
            assertTrue(sessions().checkpoint(session, point))
            assertFalse(sessions().checkpoint(session, session.point, PositionOrigin.NOTE))
            assertFalse(sessions().checkpoint(session, session.point, PositionOrigin.APPEARANCE))
            database.openHelper.writableDatabase.execSQL("CREATE TRIGGER fail_point BEFORE UPDATE ON reader_points BEGIN SELECT RAISE(ABORT, 'full'); END")
            assertFalse(sessions().checkpoint(session, session.content.sentences.last().point()))
            database.openHelper.writableDatabase.execSQL("DROP TRIGGER fail_point")
            database.close(); database = CatalogDatabase.open(context, name)
            assertEquals(point, (sessions().open(book.id) as OpenResult.Opened).session.point)
            assertEquals(ReadingStatus.WANT_TO_READ, Readings(RoomReadingStore(database)).history(book.id).status)
        } finally { database.close(); context.deleteDatabase(name); directory.deleteRecursively() }
    }

    @Test fun interruptionPersistsTheMediaOffsetAndReopeningNeverStartsAudio() = runBlocking {
        val name = "interruption-${UUID.randomUUID()}.db"
        val directory = File(context.filesDir, "$name-documents")
        var database = CatalogDatabase.open(context, name)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        fun sessions() = ReadingSessions(RoomSessionStore(database), PrivateDocuments(directory), ReadiumPublications(context))
        try {
            val book = (Catalog(RoomBookStore(database)).save(BookDraft(title = "Interrupção de áudio")) as SaveResult.Saved).book
            sessions().import(book.id, "corpus.epub") { instrumentation.context.assets.open("epub/corpus-1.epub") }
            val session = (sessions().open(book.id) as OpenResult.Opened).session
            val player = InterruptingPlayer()
            val narration = NarrationSessions(sessions(), WaveFixtureSpeech(File(directory, "fixture.wav")), player, scope)
            narration.play(session, LocalVoice.ALEX, 1.0f)
            withTimeout(15000) { while (player.plays == 0) delay(20) }
            player.current = PlayerPosition(1700, audible = true)
            delay(250)
            player.current = PlayerPosition(1700, interrupted = true)
            withTimeout(15000) { while (narration.state.value.active) delay(20) }
            narration.leave()

            val saved = (sessions().open(book.id) as OpenResult.Opened).session.point
            assertEquals(session.point.contentPoint(), saved.contentPoint())
            assertEquals(1700L, saved.mediaOffsetMs)
            assertTrue(saved.mediaId.isNotBlank())

            database.close(); database = CatalogDatabase.open(context, name)
            val reopened = (sessions().open(book.id) as OpenResult.Opened).session
            assertEquals(saved, reopened.point)
            assertEquals(1, player.plays)
        } finally {
            scope.cancel(); database.close(); context.deleteDatabase(name); directory.deleteRecursively()
        }
    }

    @Test fun versionTenMigrationPreservesVisualPointAndAddsEmptyMediaFields() = runBlocking {
        val name = "narration-migration-${UUID.randomUUID()}.db"
        val schema = instrumentation.context.assets.open("br.com.voxlibris.data.CatalogDatabase/10.json")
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
            old.execSQL("INSERT INTO book_documents VALUES ('old', 'hash', 'book.epub', 2000, 0, 123, 'EPUB')")
            old.execSQL("INSERT INTO reader_points VALUES ('old', 'hash', 'one.xhtml', 2, 3, '#p', 12, 25, 'locator', 1)")
            old.version = 10
        }
        val database = CatalogDatabase.open(context, name)
        try {
            assertEquals(ReadingPoint("one.xhtml", 2, 3, "#p", 12, 25, "locator"), RoomSessionStore(database).point("old", "hash"))
            assertEquals("Anterior", Catalog(RoomBookStore(database)).book("old")!!.title)
            assertEquals("EPUB", RoomSessionStore(database).active("old")!!.format)
        } finally { database.close(); context.deleteDatabase(name) }
    }
}

/** Stands in for the media output only; Room, private files and the use cases are real. */
private class InterruptingPlayer : SentencePlayer {
    @Volatile var current = PlayerPosition(0)
    @Volatile var plays = 0
    override suspend fun play(file: File, offsetMs: Long, speed: Float) {
        plays++
        while (!current.interrupted && !current.ended) delay(20)
    }
    override fun position() = current
    override fun pause() {}
    override fun release() {}
}
