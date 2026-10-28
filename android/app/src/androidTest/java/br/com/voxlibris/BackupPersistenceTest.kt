package br.com.voxlibris

import androidx.test.platform.app.InstrumentationRegistry
import br.com.voxlibris.backup.*
import br.com.voxlibris.catalog.*
import br.com.voxlibris.data.*
import br.com.voxlibris.profile.*
import br.com.voxlibris.reader.*
import br.com.voxlibris.voice.LocalVoice
import java.io.DataInputStream
import java.io.File
import java.security.MessageDigest
import java.util.Properties
import java.util.UUID
import java.util.zip.ZipInputStream
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.async
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.flow.first
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class BackupPersistenceTest {
    @Test fun realRoomAndFilesExportWithAndWithoutDocumentsExcludingSecretsAndUnavailableAudio() = runBlocking {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val name = "backup-${UUID.randomUUID()}"
        val root = File(context.filesDir, name).apply { mkdirs() }
        var database = CatalogDatabase.open(context, "$name.db")
        try {
            val catalog = Catalog(RoomBookStore(database))
            val book = (catalog.save(BookDraft(title = "Livro protegido", cover = byteArrayOf(1, 2, 3))) as SaveResult.Saved).book
            Profiles(RoomProfileStore(database)).save(DeclaredPreferences(interests = "História"))
            val libraries = Libraries(RoomLibraryStore(database))
            val library = (libraries.save("Favoritos") as LibraryResult.Saved).library
            libraries.setMemberships(book.id, setOf(library.id))
            Ratings(RoomRatingStore(database)).save(book.id, Rating(narrative = 8.5, comment = "Comentário pessoal"))
            Readings(RoomReadingStore(database)).changeStatus(book.id, ReadingStatus.READING, confirmed = true)
            RoomBookStore(database).setNight(true)
            Profiles(RoomProfileStore(database)).saveContext(ContextScope.Library(library.id), "Contexto da biblioteca")
            Profiles(RoomProfileStore(database)).saveContext(ContextScope.Request, "Contexto pontual")
            val conversations = RoomConversationStore(database)
            conversations.putInference(ProfileInference("refused", ProfileField.INTERESTS, "Recusada", "Teste", InferenceState.REFUSED))
            conversations.putConversation(ProfileConversation("conversation", "Conversa pessoal", turns = listOf(ConversationTurn("Pedido", "Resposta"))))
            conversations.putAnalysis(ProfileAnalysis("analysis", "Análise", emptyList()))
            conversations.putCostLimit(java.math.BigDecimal("0.03"))
            database.recommendationDao().putList(RecommendationListRow("list", "2026-10-28", "Pedido", "Resumo", "Contexto", "Foco", "Motivo", null, 1))
            database.recommendationDao().putItems(listOf(RecommendationItemRow("item", "list", "work", "Sugestão", "Autor", "Sinopse", "Motivo",
                "FICTION", "pt", "PENDING", "[{\"sourceName\":\"Open Library\"}]", 1)))
            database.recommendationDao().putBlock(BlockedWorkRow("blocked", "Recusado", "Autor", "2026-10-28"))
            val sessions = ReadingSessions(RoomSessionStore(database), PrivateDocuments(File(root, "documents")), EpubIndex())
            sessions.import(book.id, "teste.epub") { compactPreparationEpub(instrumentation.context.assets).inputStream() }
            val session = (sessions.open(book.id) as OpenResult.Opened).session
            sessions.checkpoint(session, session.content.sentences.last().point())
            database.sessionDao().save(ReaderPointRow(book.id, session.document.sha256, "source", 1, 1,
                "selector", 0, 1, "locator", 1, "missing-audio", 5432))
            database.preparedAudioDao().save(PreparationRow("job", book.id, session.document.sha256,
                "ALEX", "config", "Livro", 0, 10, 10, 10000, 10000, 4000, "COMPLETE", null, 1))
            database.preparedAudioDao().save(PreparedSegmentRow("segment", "absent-pack", 0, 100, 1000, 0, "hash"))
            File(root, "voice-resources/secret-model").apply { parentFile!!.mkdirs(); writeText("VOICE_SENTINEL") }
            File(root, "siwc/credentials").apply { parentFile!!.mkdirs(); writeText("TOKEN_SENTINEL") }
            File(root, "audio/prepared/pack").apply { parentFile!!.mkdirs(); writeText("AUDIO_SENTINEL") }
            database.close()
            database = CatalogDatabase.open(context, "$name.db")
            val source = RoomBackupSource(database, root)
            val voiceSelection = FileVoiceSelection(File(root, "settings/local-voice"))
            voiceSelection.write(LocalVoice.DORA)
            val receipt = AndroidBackupReceipt(File(root, "receipt"))
            val backups = Backups(source, receipt, File(root, "staging"))
            assertTrue(backups.pending())
            for (includeDocuments in listOf(true, false)) {
                val destination = File(root, "result-$includeDocuments.vxlbackup")
                val report = backups.export("senha de teste".toCharArray(), includeDocuments, object : BackupDestination {
                    override suspend fun write(file: File) { file.copyTo(destination, true) }
                    override suspend fun abort() { destination.delete() }
                })
                val entries = inspect(destination)
                val manifest = Properties().apply { load(entries.getValue("manifest.properties").inputStream()) }
                val records = JSONObject(entries.getValue("records.json").toString(Charsets.UTF_8))
                assertEquals("DORA", records.getJSONObject("_settings").getString("localVoice"))
                assertEquals("Livro protegido", records.getJSONArray("books").getJSONObject(0).getString("title"))
                assertEquals("História", records.getJSONArray("declared_profile").getJSONObject(0).getString("interests"))
                assertEquals(1, records.getJSONArray("reader_points").length())
                assertEquals(1, records.getJSONArray("book_libraries").length())
                assertEquals("Comentário pessoal", records.getJSONArray("ratings").getJSONObject(0).getString("comment"))
                assertEquals(1, records.getJSONArray("readings").length())
                assertEquals("REFUSED", records.getJSONArray("profile_inferences").getJSONObject(0).getString("state"))
                assertEquals("Conversa pessoal", records.getJSONArray("profile_conversations").getJSONObject(0).getString("title"))
                assertEquals(1, records.getJSONArray("profile_analyses").length())
                assertEquals(1, records.getJSONArray("blocked_works").length())
                assertEquals("PENDING", records.getJSONArray("recommendation_items").getJSONObject(0).getString("state"))
                assertTrue(records.getJSONArray("recommendation_items").getJSONObject(0).getString("evidence").contains("Open Library"))
                assertEquals("0.03", records.getJSONArray("generation_settings").getJSONObject(0).getString("costLimitUsd"))
                assertFalse(records.has("pending_file_removals"))
                assertEquals("AQID", records.getJSONArray("books").getJSONObject(0).getJSONObject("cover").getString("base64"))
                assertEquals("", records.getJSONArray("reader_points").getJSONObject(0).getString("mediaId"))
                assertEquals(0, records.getJSONArray("prepared_segments").length())
                assertEquals("PAUSED", records.getJSONArray("audio_preparations").getJSONObject(0).getString("status"))
                assertEquals(0, records.getJSONArray("audio_preparations").getJSONObject(0).getInt("nextIndex"))
                assertEquals(includeDocuments, manifest.getProperty("document.0.included").toBoolean())
                assertEquals(if (includeDocuments) 3 else 2, entries.size)
                for (index in 0 until manifest.getProperty("entry.count").toInt()) {
                    val content = entries.getValue(manifest.getProperty("entry.$index.path"))
                    assertEquals(content.size.toString(), manifest.getProperty("entry.$index.bytes"))
                    assertEquals(MessageDigest.getInstance("SHA-256").digest(content).joinToString("") { "%02x".format(it) },
                        manifest.getProperty("entry.$index.sha256"))
                }
                assertFalse(entries.values.any { bytes -> listOf("TOKEN_SENTINEL", "VOICE_SENTINEL", "AUDIO_SENTINEL")
                    .any { bytes.toString(Charsets.UTF_8).contains(it) } })
                assertFalse(backups.pending())
                val evidence = File(context.getExternalFilesDir(null), "qa/issue43-backup.txt")
                evidence.parentFile!!.mkdirs()
                evidence.appendText("${android.os.Build.MODEL} Android ${android.os.Build.VERSION.RELEASE}; documents=$includeDocuments; iterations=${report.iterations}; derivationMs=${report.derivationMs}; provider=${report.provider}; bytes=${report.bytes}\n")
            }
            assertTrue(session.file.exists())
            assertEquals(1, Catalog(RoomBookStore(database)).books().size)
            assertEquals("missing-audio", database.sessionDao().point(book.id, session.document.sha256)!!.mediaId)
            assertEquals("COMPLETE", database.preparedAudioDao().jobs().single().status)
            val changed = async(start = CoroutineStart.UNDISPATCHED) { source.changes().first { backups.pending() } }
            voiceSelection.write(LocalVoice.SANTA)
            withTimeout(10_000) { changed.await() }
            assertTrue(backups.pending())
            voiceSelection.write(LocalVoice.DORA)
            assertFalse(backups.pending())
            val beforeFailure = source.revision()
            val partial = File(root, "partial")
            try {
                backups.export("senha de teste".toCharArray(), true, object : BackupDestination {
                    override suspend fun write(file: File) { partial.writeText("partial"); throw java.io.IOException("no space") }
                    override suspend fun abort() { partial.delete() }
                })
                fail("Expected publication failure")
            } catch (_: java.io.IOException) { }
            assertFalse(partial.exists())
            assertEquals(beforeFailure, source.revision())
            assertFalse(backups.pending())
            assertTrue(inspect(File(root, "result-true.vxlbackup")).containsKey("records.json"))
            Catalog(RoomBookStore(database)).save(BookDraft(title = "Alteração posterior"))
            assertTrue(backups.pending())
        } finally {
            database.close()
            context.deleteDatabase("$name.db")
            root.deleteRecursively()
        }
    }

    private fun inspect(file: File): Map<String, ByteArray> {
        val bytes = file.readBytes()
        val input = DataInputStream(bytes.inputStream())
        assertEquals("VXLBAK01", ByteArray(8).also(input::readFully).toString(Charsets.US_ASCII))
        assertEquals(1, input.readInt())
        val iterations = input.readInt()
        val salt = ByteArray(32).also(input::readFully)
        val nonce = ByteArray(12).also(input::readFully)
        val key = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
            .generateSecret(PBEKeySpec("senha de teste".toCharArray(), salt, iterations, 256)).encoded
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, nonce))
        cipher.updateAAD(bytes.copyOfRange(0, 60))
        val plaintext = cipher.doFinal(bytes.copyOfRange(60, bytes.size))
        return buildMap { ZipInputStream(plaintext.inputStream()).use { zip ->
            while (true) { val entry = zip.nextEntry ?: break; put(entry.name, zip.readBytes()) }
        } }
    }
}
