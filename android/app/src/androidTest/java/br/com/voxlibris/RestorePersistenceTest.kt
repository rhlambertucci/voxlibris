package br.com.voxlibris

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import br.com.voxlibris.backup.*
import br.com.voxlibris.catalog.*
import br.com.voxlibris.data.*
import br.com.voxlibris.reader.*
import br.com.voxlibris.voice.LocalVoice
import br.com.voxlibris.profile.*
import br.com.voxlibris.recommendation.*
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class RestorePersistenceTest {
    @Test fun replacesWithoutMergeAndRollsBackFailedSwapAfterReopening() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val name = "restore-${UUID.randomUUID()}.db"
        val root = File(context.cacheDir, "restore-${UUID.randomUUID()}").apply { mkdirs() }
        var database = CatalogDatabase.open(context, name, root)
        try {
            Catalog(RoomBookStore(database)).save(BookDraft(title = "Livro do backup"))
            val source = RoomBackupSource(database, root)
            val receipt = object : BackupReceipt {
                override suspend fun lastRevision(): String? = null
                override suspend fun exported(revision: String) {}
            }
            val backup = File(root, "old.vxlbackup")
            Backups(source, receipt, File(root, "export")).export("senha segura".toCharArray(), false,
                object : BackupDestination {
                    override suspend fun write(file: File) { file.copyTo(backup) }
                    override suspend fun abort() {}
                })
            Catalog(RoomBookStore(database)).save(BookDraft(title = "Livro posterior"))
            val before = source.revision()
            val failed = Restores(RoomRestoreStore(context, database, root, File(root, "safety")) {
                throw java.io.IOException("Injected full disk during replacement")
            }, File(root, "inspection"))
            val preview = failed.inspect({ backup.inputStream() }, "senha segura".toCharArray())
            assertEquals(1, preview.summary.books)
            assertEquals(2, Catalog(RoomBookStore(database)).books().size)
            try { failed.confirm(preview); fail("Expected rollback") } catch (_: java.io.IOException) {}
            database.close()
            database = CatalogDatabase.open(context, name, root)
            assertEquals(before, RoomBackupSource(database, root).revision())
            val restores = Restores(RoomRestoreStore(context, database, root, File(root, "safety")), File(root, "inspection"))
            val confirmed = restores.inspect({ backup.inputStream() }, "senha segura".toCharArray())
            val safety = restores.confirm(confirmed)
            assertTrue(File(safety, "records.json").isFile)
            database.close()
            database = CatalogDatabase.open(context, name, root)
            assertEquals(listOf("Livro do backup"), Catalog(RoomBookStore(database)).books().map { it.title })
            val recovery = Restores(RoomRestoreStore(context, database, root, File(root, "safety")), File(root, "inspection"))
            val previous = recovery.inspectPrevious()
            assertEquals(2, previous.summary.books)
            recovery.discard()
            assertEquals(1, Catalog(RoomBookStore(database)).books().size)
            recovery.confirm(recovery.inspectPrevious())
            assertEquals(setOf("Livro do backup", "Livro posterior"), Catalog(RoomBookStore(database)).books().map { it.title }.toSet())
            assertTrue(backup.isFile)
        } finally { database.close(); context.deleteDatabase(name); root.deleteRecursively() }
    }

    @Test fun documentsAndAllDomainSetsRestoreWhileDeviceResourcesAndUnrelatedFilesRemain() = runBlocking {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val name = "restore-documents-${UUID.randomUUID()}.db"
        val root = File(context.cacheDir, name).apply { mkdirs() }
        var database = CatalogDatabase.open(context, name, root)
        try {
            val book = (Catalog(RoomBookStore(database)).save(BookDraft(title = "Livro completo", cover = byteArrayOf(3, 2, 1))) as SaveResult.Saved).book
            val libraries = Libraries(RoomLibraryStore(database))
            val library = (libraries.save("Coleção restaurada") as LibraryResult.Saved).library
            libraries.setMemberships(book.id, setOf(library.id))
            Ratings(RoomRatingStore(database)).save(book.id, Rating(narrative = 8.5, comment = "Comentário restaurado"))
            Readings(RoomReadingStore(database)).changeStatus(book.id, ReadingStatus.READING, confirmed = true)
            Profiles(RoomProfileStore(database)).save(DeclaredPreferences(interests = "História"))
            Profiles(RoomProfileStore(database)).saveContext(ContextScope.Library(library.id), "Contexto da coleção")
            Profiles(RoomProfileStore(database)).saveContext(ContextScope.Request, "Contexto da busca")
            RoomBookStore(database).setNight(true)
            val conversations = RoomConversationStore(database)
            conversations.putInference(ProfileInference("refused", ProfileField.INTERESTS, "Recusada", "Teste", InferenceState.REFUSED))
            conversations.putConversation(ProfileConversation("conversation", "Conversa", turns = listOf(ConversationTurn("Pedido", "Resposta"))))
            conversations.putAnalysis(ProfileAnalysis("analysis", "Análise", emptyList()))
            conversations.putCostLimit(java.math.BigDecimal("0.03"))
            RoomRecommendationStore(database).putList(RecommendationList("list", "2026-10-28", "Pedido", "Resumo", "Contexto",
                RecommendationFocus.BALANCED, emptyList(), "Motivo", null))
            RoomRecommendationStore(database).putBlock(BlockedWork("blocked", "Recusado", "Autor", "2026-10-28"))
            val sessions = ReadingSessions(RoomSessionStore(database), PrivateDocuments(File(root, "documents")), EpubIndex())
            sessions.import(book.id, "livro.epub") { compactPreparationEpub(instrumentation.context.assets).inputStream() }
            val session = (sessions.open(book.id) as OpenResult.Opened).session
            sessions.checkpoint(session, session.content.sentences.last().point())
            val point = RoomSessionStore(database).point(book.id, session.document.sha256)
            RoomPreparedAudioStore(database).save(PreparationJob("job", book.id, session.document.sha256, LocalVoice.DORA,
                "old-configuration", "Preparo", 0, 10, 8, 10000, 5000, 4000, PreparationStatus.PAUSED, null, 1))
            val selection = FileVoiceSelection(File(root, "settings/local-voice"))
            selection.write(LocalVoice.DORA)
            val source = RoomBackupSource(database, root)
            val sentinels = listOf("siwc/credentials", "voice-resources/local-model", "audio/prepared/unrelated.pack", "documents/unrelated.txt")
            sentinels.forEach { File(root, it).apply { parentFile!!.mkdirs(); writeText("PRESERVE:$it") } }
            for (include in listOf(false, true)) {
                val backup = File(root, "backup-$include.vxlbackup")
                export(source, File(root, "exports"), backup, include)
                val freshName = "fresh-${UUID.randomUUID()}.db"
                val freshRoot = File(root, "fresh-$include").apply { mkdirs() }
                var fresh = CatalogDatabase.open(context, freshName, freshRoot)
                try {
                    val restores = Restores(RoomRestoreStore(context, fresh, freshRoot, File(freshRoot, "recovery")), File(freshRoot, "inspection"))
                    val preview = restores.inspect({ backup.inputStream() }, "senha segura".toCharArray())
                    assertEquals(if (include) 1 else 0, preview.summary.documents)
                    assertEquals(if (include) 0 else 1, preview.summary.missingDocuments)
                    restores.confirm(preview)
                    fresh.close()
                    fresh = CatalogDatabase.open(context, freshName, freshRoot)
                    assertEquals(listOf("Livro completo"), Catalog(RoomBookStore(fresh)).books().map { it.title })
                    assertEquals("Coleção restaurada", Libraries(RoomLibraryStore(fresh)).forBook(book.id).single().name)
                    assertEquals("Comentário restaurado", RoomRatingStore(fresh).rating(book.id)!!.comment)
                    assertEquals(ReadingStatus.READING, RoomReadingStore(fresh).status(book.id))
                    assertTrue(RoomBookStore(fresh).night())
                    assertEquals("História", RoomProfileStore(fresh).current().declared.interests)
                    assertEquals(InferenceState.REFUSED, RoomProfileStore(fresh).current().inferences.single().state)
                    assertEquals("Resposta", RoomConversationStore(fresh).current().conversations.single().turns.single().response)
                    assertEquals("list", RoomRecommendationStore(fresh).workspace().lists.single().id)
                    assertEquals(point, RoomSessionStore(fresh).point(book.id, session.document.sha256))
                    val job = RoomPreparedAudioStore(fresh).jobs().single()
                    assertEquals(0, job.nextIndex)
                    assertEquals(0L, job.durationMs)
                    assertEquals(PreparationStatus.PAUSED, job.status)
                    assertNull(RoomPreparedAudioStore(fresh).segment("old-segment"))
                    assertEquals(LocalVoice.DORA, FileVoiceSelection(File(freshRoot, "settings/local-voice")).read())
                    val documentFile = PrivateDocuments(File(freshRoot, "documents")).file(session.document.sha256)
                    assertEquals(include, documentFile.isFile)
                    if (include) assertEquals(session.document.sha256, PrivateDocuments(freshRoot).digest(documentFile))
                } finally { fresh.close(); context.deleteDatabase(freshName) }
                selection.write(LocalVoice.ALEX)
                Catalog(RoomBookStore(database)).save(BookDraft(title = "Não deve fundir"))
                val sameDevice = Restores(RoomRestoreStore(context, database, root, File(root, "recovery")), File(root, "inspection"))
                val preview = sameDevice.inspect({ backup.inputStream() }, "senha segura".toCharArray())
                assertEquals(1, preview.summary.documents)
                assertEquals(0, preview.summary.missingDocuments)
                sameDevice.confirm(preview)
                assertEquals(LocalVoice.DORA, selection.read())
                sentinels.forEach { assertEquals("PRESERVE:$it", File(root, it).readText()) }
                database.close()
                database = CatalogDatabase.open(context, name, root)
                assertEquals(listOf("Livro completo"), Catalog(RoomBookStore(database)).books().map { it.title })
            }
        } finally { database.close(); context.deleteDatabase(name); root.deleteRecursively() }
    }

    @Test fun interruptedVoicePublicationRecoversOriginalSelectionAndDatabaseOnReopen() = runBlocking {
        for (failurePhase in listOf(RestoreSwapPhase.VOICE_PUBLISHED, RestoreSwapPhase.COMMITTED)) {
            verifyInterruptionRecovery(failurePhase)
        }
    }

    private suspend fun verifyInterruptionRecovery(failurePhase: RestoreSwapPhase) {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val name = "restore-interrupted-${UUID.randomUUID()}.db"
        val root = File(context.cacheDir, name).apply { mkdirs() }
        var database = CatalogDatabase.open(context, name, root)
        try {
            Catalog(RoomBookStore(database)).save(BookDraft(title = "Backup"))
            val selection = FileVoiceSelection(File(root, "settings/local-voice"))
            selection.write(LocalVoice.DORA)
            val backup = File(root, "backup.vxlbackup")
            export(RoomBackupSource(database, root), File(root, "export"), backup, false)
            selection.write(LocalVoice.ALEX)
            Catalog(RoomBookStore(database)).save(BookDraft(title = "Estado atual"))
            val before = RoomBackupSource(database, root).revision()
            val restores = Restores(RoomRestoreStore(context, database, root, File(root, "recovery")) { phase ->
                if (phase == failurePhase) throw SimulatedInterruption()
            }, File(root, "inspection"))
            val preview = restores.inspect({ backup.inputStream() }, "senha segura".toCharArray())
            try { restores.confirm(preview); fail("Simulated interruption") } catch (_: SimulatedInterruption) {}
            assertTrue(File(root, "settings/restore-publication").isFile)
            try { selection.write(LocalVoice.SANTA); fail("Selection must wait for journal recovery") }
            catch (_: IllegalStateException) {}
            database.close()
            database = CatalogDatabase.open(context, name, root)
            if (failurePhase == RestoreSwapPhase.VOICE_PUBLISHED) {
                assertEquals(before, RoomBackupSource(database, root).revision())
                assertEquals(LocalVoice.ALEX, selection.read())
            } else {
                assertEquals(listOf("Backup"), Catalog(RoomBookStore(database)).books().map { it.title })
                assertEquals(LocalVoice.DORA, selection.read())
            }
            assertFalse(File(root, "settings/restore-publication").exists())
            selection.write(LocalVoice.SANTA)
            database.close()
            database = CatalogDatabase.open(context, name, root)
            Catalog(RoomBookStore(database)).books()
            assertEquals(LocalVoice.SANTA, selection.read())
        } finally { database.close(); context.deleteDatabase(name); root.deleteRecursively() }
    }

    private class SimulatedInterruption : Error("Simulated abrupt publication interruption")

    @Test fun authenticatedInvalidContentAndStaleConfirmationNeverReplaceCurrentData() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val name = "restore-invalid-${UUID.randomUUID()}.db"
        val root = File(context.cacheDir, name).apply { mkdirs() }
        val database = CatalogDatabase.open(context, name, root)
        try {
            Catalog(RoomBookStore(database)).save(BookDraft(title = "Dados atuais"))
            RoomBookStore(database).setNight(false)
            val source = RoomBackupSource(database, root)
            val before = source.revision()
            val mutations = listOf<Pair<String, (JSONObject) -> Unit>>(
                "missing-table" to { json -> json.remove("ratings") },
                "unknown-table" to { json -> json.put("other", JSONArray()) },
                "wrong-type" to { json -> json.getJSONArray("books").getJSONObject(0).put("title", 42) },
                "wrong-boolean" to { json -> json.getJSONArray("settings").getJSONObject(0).put("night", 4) },
                "overflow" to { json -> json.getJSONArray("settings").getJSONObject(0).put("id", 4294967297L) },
                "wrong-schema" to { json -> json.put("_schema", 999) },
                "orphan" to { json -> json.getJSONArray("book_libraries").put(JSONObject().put("bookId", "missing").put("libraryId", "missing")) },
                "wrong-blob" to { json -> json.getJSONArray("books").getJSONObject(0).put("cover", "not a blob") }
            )
            for ((label, mutate) in mutations) {
                val invalid = object : BackupSource {
                    override suspend fun revision() = source.revision()
                    override suspend fun capture(directory: File, includeDocuments: Boolean): BackupSnapshot {
                        val snapshot = source.capture(directory, includeDocuments)
                        val records = File(directory, "records.json")
                        val json = JSONObject(records.readText())
                        mutate(json)
                        records.writeText(json.toString())
                        return snapshot
                    }
                }
                val backup = File(root, "$label.vxlbackup")
                export(invalid, File(root, "export"), backup, false)
                val restores = Restores(RoomRestoreStore(context, database, root, File(root, "recovery")), File(root, "inspection"))
                try { restores.inspect({ backup.inputStream() }, "senha segura".toCharArray()); fail("Invalid content: $label") }
                catch (_: Exception) {}
                assertEquals(label, before, source.revision())
                assertFalse(File(root, "recovery").exists())
            }
            val backup = File(root, "valid.vxlbackup")
            export(source, File(root, "export"), backup, false)
            val restores = Restores(RoomRestoreStore(context, database, root, File(root, "recovery")), File(root, "inspection"))
            val preview = restores.inspect({ backup.inputStream() }, "senha segura".toCharArray())
            Catalog(RoomBookStore(database)).save(BookDraft(title = "Mudança após inspeção"))
            try { restores.confirm(preview); fail("Stale confirmation") } catch (_: IllegalStateException) {}
            assertEquals(2, Catalog(RoomBookStore(database)).books().size)
        } finally { database.close(); context.deleteDatabase(name); root.deleteRecursively() }
    }

    private suspend fun export(source: BackupSource, workspace: File, destination: File, documents: Boolean) {
        val receipt = object : BackupReceipt {
            override suspend fun lastRevision(): String? = null
            override suspend fun exported(revision: String) {}
        }
        Backups(source, receipt, workspace).export("senha segura".toCharArray(), documents, object : BackupDestination {
            override suspend fun write(file: File) { file.copyTo(destination) }
            override suspend fun abort() {}
        })
    }
}
