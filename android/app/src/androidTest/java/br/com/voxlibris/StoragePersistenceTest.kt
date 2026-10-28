package br.com.voxlibris

import androidx.test.platform.app.InstrumentationRegistry
import br.com.voxlibris.catalog.*
import br.com.voxlibris.data.*
import br.com.voxlibris.profile.*
import br.com.voxlibris.reader.*
import br.com.voxlibris.voice.LocalVoice
import java.io.File
import java.util.UUID
import kotlinx.coroutines.*
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

/** Storage integration is deliberately separate from the in-memory use-case tests. */
class StoragePersistenceTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext

    @Test fun independentRemovalsPreserveRecordsAndSameFileRecoversItsPoint() = fixture { f ->
        val point = f.session.content.sentences.last().point()
        assertTrue(f.reading().checkpoint(f.session, point))
        val beforeProfile = Profiles(RoomProfileStore(f.db)).current()
        val beforeRating = Ratings(RoomRatingStore(f.db)).current(f.book.id)
        val beforeHistory = Readings(RoomReadingStore(f.db)).history(f.book.id)
        assertEquals(RemovalResult.Removed(false), f.storage().remove(f.book.id, Removal.AUDIO))
        assertFalse(f.pack.exists())
        assertNotNull(f.db.sessionDao().active(f.book.id))
        assertTrue(RoomPreparedAudioStore(f.db).jobs().isEmpty())
        assertNull(RoomPreparedAudioStore(f.db).segment("segment"))
        assertEquals(point, (f.reading().open(f.book.id) as OpenResult.Opened).session.point)
        assertEquals(beforeRating, Ratings(RoomRatingStore(f.db)).current(f.book.id))
        assertEquals(beforeHistory, Readings(RoomReadingStore(f.db)).history(f.book.id))
        assertEquals(RemovalResult.Removed(false), f.storage().remove(f.book.id, Removal.DOCUMENT))
        assertFalse(f.session.file.exists())
        assertEquals(OpenResult.Missing, f.reading().open(f.book.id))
        f.reopen()
        assertEquals(f.book.id, Catalog(RoomBookStore(f.db)).books().single().id)
        assertTrue(f.reading().import(f.book.id, "again.epub", f::epub) is ImportResult.Imported)
        assertEquals(point, (f.reading().open(f.book.id) as OpenResult.Opened).session.point)
        assertEquals(beforeProfile, Profiles(RoomProfileStore(f.db)).current())
        assertEquals(beforeRating, Ratings(RoomRatingStore(f.db)).current(f.book.id))
        assertEquals(beforeHistory, Readings(RoomReadingStore(f.db)).history(f.book.id))
    }

    @Test fun transactionFailurePreservesFilesAndAllRecordsThenConfirmedDeletionCascadesOnlyBook() = fixture { f ->
        val profile = Profiles(RoomProfileStore(f.db)).current()
        assertEquals(RemovalResult.ConfirmationRequired, f.storage().remove(f.book.id, Removal.BOOK))
        f.db.openHelper.writableDatabase.execSQL("CREATE TRIGGER fail_removal BEFORE DELETE ON books BEGIN SELECT RAISE(ABORT, 'full'); END")
        assertEquals(RemovalResult.Failed, f.storage().remove(f.book.id, Removal.BOOK, true))
        f.reopen()
        assertTrue(f.session.file.exists())
        assertTrue(f.pack.exists())
        assertEquals(1, Catalog(RoomBookStore(f.db)).books().size)
        assertEquals(1, RoomPreparedAudioStore(f.db).jobs().size)
        f.db.openHelper.writableDatabase.execSQL("DROP TRIGGER fail_removal")
        assertEquals(RemovalResult.Removed(false), f.storage().remove(f.book.id, Removal.BOOK, true))
        f.reopen()
        assertTrue(Catalog(RoomBookStore(f.db)).books().isEmpty())
        assertTrue(f.db.sessionDao().documents().isEmpty())
        assertTrue(f.db.libraryDao().books("collection").isEmpty())
        assertNull(f.db.ratingDao().rating(f.book.id))
        assertTrue(f.db.readingDao().records(f.book.id).isEmpty())
        assertNull(f.db.sessionDao().point(f.book.id, f.session.document.sha256))
        assertFalse(f.session.file.exists())
        assertFalse(f.pack.exists())
        assertEquals(profile, Profiles(RoomProfileStore(f.db)).current())
        assertEquals(1, Libraries(RoomLibraryStore(f.db)).collections().size)
    }

    @Test fun failedUnlinkSurvivesReopenAndNeverDeletesReimportedOrSharedDocument() = fixture { f ->
        val other = (Catalog(RoomBookStore(f.db)).save(BookDraft(title = "Outra obra")) as SaveResult.Saved).book
        f.reading().import(other.id, "shared.epub", f::epub)
        assertEquals(RemovalResult.Removed(false), f.storage().remove(f.book.id, Removal.DOCUMENT))
        assertTrue(f.session.file.exists())
        val failing = StorageManagement(RoomStorageStore(f.db, f.root, f.cache) { false })
        assertEquals(RemovalResult.Removed(true), failing.remove(other.id, Removal.DOCUMENT))
        f.reopen()
        assertEquals(1, f.storage().inventory().pendingFiles)
        f.reading().import(f.book.id, "reimport.epub", f::epub)
        assertEquals(RemovalResult.Removed(false), f.storage().retryCleanup())
        assertTrue(f.session.file.exists())
        assertTrue(f.reading().open(f.book.id) is OpenResult.Opened)
        assertEquals(0, f.storage().inventory().pendingFiles)
    }

    @Test fun inventoryMeasuresSeparateCategoriesWithoutDeletingUnknownDocuments() = fixture { f ->
        File(f.root, "documents/unknown.epub").writeBytes(ByteArray(9))
        File(f.root, "documents/import-interrupted.epub").writeBytes(ByteArray(11))
        File(f.root, "voice-resources/installed-fixture/model.onnx").apply { parentFile!!.mkdirs(); writeBytes(ByteArray(13)) }
        File(f.root, "voice-resources/staging-fixture/download").apply { parentFile!!.mkdirs(); writeBytes(ByteArray(17)) }
        File(f.root, "audio/epub-immediate/clip.wav").apply { parentFile!!.mkdirs(); writeBytes(ByteArray(19)) }
        val inventory = f.storage().inventory()
        assertEquals(f.session.file.length() + 9, inventory.documents)
        assertEquals(13, inventory.voices)
        assertEquals(f.pack.length(), inventory.preparedAudio)
        assertEquals(47, inventory.temporary)
        f.storage().retryCleanup()
        assertTrue(File(f.root, "documents/unknown.epub").exists())
    }

    @Test fun removingAudioFromIdenticalCopyAlsoInvalidatesItsSharedPack() = fixture { f ->
        val other = (Catalog(RoomBookStore(f.db)).save(BookDraft(title = "Cópia idêntica")) as SaveResult.Saved).book
        f.reading().import(other.id, "same.epub", f::epub)
        val store = RoomPreparedAudioStore(f.db)
        store.save(store.jobs().single().copy(id = "shared", bookId = other.id))
        assertEquals(RemovalResult.Removed(false), f.storage().remove(other.id, Removal.AUDIO))
        assertFalse(f.pack.exists())
        assertTrue(store.jobs().isEmpty())
        assertNull(store.segment("segment"))
        assertTrue(f.reading().open(f.book.id) is OpenResult.Opened)
        assertTrue(f.reading().open(other.id) is OpenResult.Opened)
        assertEquals(2, Catalog(RoomBookStore(f.db)).books().size)
    }

    @Test fun removedAudioCanBePreparedAgainWithoutChangingDocumentOrPoint() = fixture { f ->
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val prepared = PreparedAudioSessions(f.reading(), WaveFixtureSpeech(File(f.root, "source.wav"), 1),
            AndroidOpusEncoder(File(f.root, "audio/preparation-temporary")), RoomPreparedAudioStore(f.db),
            PackedAudioFiles(File(f.root, "audio/prepared")), scope)
        try {
            f.storage().remove(f.book.id, Removal.AUDIO)
            val point = f.session.point
            prepared.prepare(f.session, LocalVoice.ALEX, PreparationSelection.Book)
            withTimeout(60_000) { while (prepared.state.value.jobs.single().status != PreparationStatus.COMPLETE) delay(25) }
            prepared.cancel()
            assertNotNull(prepared.audio(f.session, f.session.content.sentences.first(), LocalVoice.ALEX))
            assertEquals(point, (f.reading().open(f.book.id) as OpenResult.Opened).session.point)
            assertTrue(f.session.file.exists())
        } finally { prepared.cancel(); scope.cancel() }
    }

    @Test fun versionTwelveMigrationPreservesExistingDataAndStartsWithNoPendingRemovals() = runBlocking {
        val name = "storage-migration-${UUID.randomUUID()}.db"
        val schema = instrumentation.context.assets.open("br.com.voxlibris.data.CatalogDatabase/12.json")
            .bufferedReader().use { JSONObject(it.readText()).getJSONObject("database") }
        context.openOrCreateDatabase(name, 0, null).use { old ->
            val entities = schema.getJSONArray("entities")
            for (i in 0 until entities.length()) {
                val entity = entities.getJSONObject(i)
                val table = entity.getString("tableName")
                old.execSQL(entity.getString("createSql").replace("\${TABLE_NAME}", table))
                val indices = entity.optJSONArray("indices")
                for (j in 0 until (indices?.length() ?: 0))
                    old.execSQL(indices!!.getJSONObject(j).getString("createSql").replace("\${TABLE_NAME}", table))
            }
            val setup = schema.getJSONArray("setupQueries")
            for (i in 0 until setup.length()) old.execSQL(setup.getString(i))
            old.execSQL("INSERT INTO books VALUES ('old', 'Preservado', NULL, '', '', '', '', '', '', NULL, '')")
            old.execSQL("INSERT INTO reader_points VALUES ('old', 'hash', 'one.xhtml', 2, 3, '#p', 12, 25, 'locator', 1, 'media', 1730)")
            old.execSQL("INSERT INTO prepared_audio_preferences VALUES (1, 1.5)")
            old.version = 12
        }
        val database = CatalogDatabase.open(context, name)
        try {
            assertEquals("Preservado", Catalog(RoomBookStore(database)).book("old")!!.title)
            assertEquals(1730L, RoomSessionStore(database).point("old", "hash")!!.mediaOffsetMs)
            assertEquals(1.5f, RoomPreparedAudioStore(database).speed())
            assertTrue(database.storageDao().pending().isEmpty())
        } finally { database.close(); context.deleteDatabase(name) }
    }

    private fun fixture(action: suspend (Fixture) -> Unit) = runBlocking {
        val f = Fixture()
        try { f.seed(); action(f) } finally { f.db.close(); context.deleteDatabase(f.name); f.root.deleteRecursively(); f.cache.deleteRecursively() }
    }
    private inner class Fixture {
        val name = "storage-${UUID.randomUUID()}.db"
        val root = File(context.filesDir, name).apply { mkdirs() }
        val cache = File(context.cacheDir, name).apply { mkdirs() }
        var db = CatalogDatabase.open(context, name)
        lateinit var book: Book
        lateinit var session: SilentSession
        val pack get() = File(root, "audio/prepared/preparation.pack")
        fun reading() = ReadingSessions(RoomSessionStore(db), PrivateDocuments(File(root, "documents")), EpubIndex())
        fun storage() = StorageManagement(RoomStorageStore(db, root, cache))
        private val epubBytes by lazy { compactPreparationEpub(instrumentation.context.assets) }
        fun epub() = epubBytes.inputStream()
        fun reopen() { db.close(); db = CatalogDatabase.open(context, name) }
        suspend fun seed() {
            book = (Catalog(RoomBookStore(db)).save(BookDraft(title = "Livro com registros")) as SaveResult.Saved).book
            reading().import(book.id, "fixture.epub", ::epub)
            session = (reading().open(book.id) as OpenResult.Opened).session
            db.libraryDao().put(LibraryRow("collection", "Coleção preservada"))
            Libraries(RoomLibraryStore(db)).setMemberships(book.id, setOf("collection"))
            db.ratingDao().put(RatingRow(book.id, 8.0, null, null, null, "Comentário"))
            Readings(RoomReadingStore(db)).recordExternal(book.id, ReadingStatus.COMPLETED, confirmed = true)
            Profiles(RoomProfileStore(db)).save(DeclaredPreferences(interests = "Interesse preservado"))
            pack.parentFile!!.mkdirs(); pack.writeBytes(ByteArray(23))
            val job = PreparationJob("preparation", book.id, session.document.sha256, LocalVoice.ALEX,
                "fixture", "Livro inteiro", 0, 1, 1, status = PreparationStatus.COMPLETE)
            RoomPreparedAudioStore(db).commit(job, CachedAudio("segment", job.id, 0, 23, 1000, 0, "fixture"))
        }
    }
}
