package br.com.voxlibris

import androidx.test.platform.app.InstrumentationRegistry
import br.com.voxlibris.catalog.*
import br.com.voxlibris.data.*
import br.com.voxlibris.profile.*
import java.math.BigDecimal
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.json.JSONObject

class ConversationsPersistenceTest {
    @Test fun versionSixMigrationPreservesProfileAndRefusalsWithoutAssumingAnyConversationOrAnalysis() = runBlocking {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val name = "conversations-migration-${UUID.randomUUID()}.db"
        val schema = instrumentation.context.assets.open("br.com.voxlibris.data.CatalogDatabase/6.json")
            .bufferedReader().use { JSONObject(it.readText()).getJSONObject("database") }
        context.openOrCreateDatabase(name, 0, null).use { old ->
            val entities = schema.getJSONArray("entities")
            for (index in 0 until entities.length()) {
                val entity = entities.getJSONObject(index)
                old.execSQL(entity.getString("createSql").replace("\${TABLE_NAME}", entity.getString("tableName")))
                val indices = entity.optJSONArray("indices")
                for (i in 0 until (indices?.length() ?: 0)) old.execSQL(indices!!.getJSONObject(i).getString("createSql")
                    .replace("\${TABLE_NAME}", entity.getString("tableName")))
            }
            val setup = schema.getJSONArray("setupQueries")
            for (index in 0 until setup.length()) old.execSQL(setup.getString(index))
            old.execSQL("INSERT INTO declared_profile VALUES (1, 'Poesia', '', '')")
            old.execSQL("INSERT INTO profile_inferences VALUES ('old', 'THEMES', 'Memória', 'Anterior', 'REFUSED')")
            old.version = 6
        }
        val database = CatalogDatabase.open(context, name)
        try {
            val workspace = RoomConversationStore(database).current()
            assertEquals(DeclaredPreferences("Poesia"), workspace.profile.declared)
            assertEquals(ProfileInference("old", ProfileField.THEMES, "Memória", "Anterior", InferenceState.REFUSED), workspace.profile.inferences.single())
            assertTrue(workspace.conversations.isEmpty())
            assertTrue(workspace.analyses.isEmpty())
            assertNull(workspace.costLimit)
        } finally { database.close(); context.deleteDatabase(name) }
    }

    @Test fun failedRealAnalysisWriteRollsBackItsProposedInterpretationsAndPreservesTheLastAnalysis() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val name = "conversations-rollback-${UUID.randomUUID()}.db"
        val database = CatalogDatabase.open(context, name)
        var text = "Primeira"
        val provider = object : ProfileGenerationProvider {
            override fun estimate(input: GenerationInput): BigDecimal? = null
            override suspend fun generate(input: GenerationInput) = ProfileReply(text, listOf(SuggestedInterpretation(ProfileField.THEMES, text)))
        }
        try {
            val conversations = ProfileConversations(RoomConversationStore(database), provider)
            var preview = conversations.prepare(GenerationKind.ANALYSIS, "Analisar", "")!!
            assertEquals(GenerationResult.Saved, conversations.send(preview.id, true))
            val before = conversations.current()
            database.openHelper.writableDatabase.execSQL("CREATE TRIGGER full_analysis BEFORE INSERT ON profile_analyses BEGIN SELECT RAISE(ABORT, 'QA storage failure'); END")
            text = "Segunda"
            preview = conversations.prepare(GenerationKind.ANALYSIS, "Outra análise", "")!!
            assertEquals(GenerationResult.Failed, conversations.send(preview.id, true))
            assertEquals(before, conversations.current())
            assertEquals(GenerationResult.PreviewRequired, conversations.send(preview.id, true))
        } finally { database.close(); context.deleteDatabase(name) }
    }

    @Test fun conversationsAnalysesCorrectionsRefusalsAndCostSurviveReopeningWithoutChangingTheCatalog() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val name = "conversations-${UUID.randomUUID()}.db"
        var database = CatalogDatabase.open(context, name)
        val provider = object : ProfileGenerationProvider {
            override fun estimate(input: GenerationInput): BigDecimal? = null
            override suspend fun generate(input: GenerationInput) = ProfileReply("Resposta local de teste", listOf(
                SuggestedInterpretation(ProfileField.THEMES, "Memória"),
                SuggestedInterpretation(if (input.kind == GenerationKind.ANALYSIS) ProfileField.REFERENCES else ProfileField.INTERESTS, "Terror")))
        }
        try {
            val book = (Catalog(RoomBookStore(database)).save(BookDraft(title = "Preservado")) as SaveResult.Saved).book
            Ratings(RoomRatingStore(database)).save(book.id, Rating(narrative = 8.0, comment = "Meu comentário"))
            Profiles(RoomProfileStore(database)).save(DeclaredPreferences("Poesia"))
            var conversations = ProfileConversations(RoomConversationStore(database), provider)
            val id = conversations.start("Conversa preservada")!!
            val preview = conversations.prepare(GenerationKind.CONVERSATION, "Pergunta atual", "Resumo autorizado", id)!!
            assertEquals(GenerationResult.Saved, conversations.send(preview.id, true))
            var profile = conversations.current().profile
            conversations.review(profile.inferences.first { it.field == ProfileField.THEMES }.id, InferenceState.ACCEPTED, "Memória familiar")
            conversations.review(profile.inferences.first { it.field == ProfileField.INTERESTS }.id, InferenceState.REFUSED)
            conversations.configureCostLimit(BigDecimal("0.05"))
            val analysis = conversations.prepare(GenerationKind.ANALYSIS, "Analisar", "Resumo mínimo")!!
            assertEquals(GenerationResult.Saved, conversations.send(analysis.id, true))
            assertEquals(2, conversations.current().profile.inferences.size)
            conversations.pause(id, true)
            val before = conversations.current()
            database.close()
            database = CatalogDatabase.open(context, name)
            conversations = ProfileConversations(RoomConversationStore(database), provider)
            assertEquals(before, conversations.current())
            assertEquals("Memória", conversations.current().profile.inferences.first { it.field == ProfileField.THEMES }.originalText)
            conversations.delete(id, true)
            assertEquals(before.profile, conversations.current().profile)
            assertEquals(before.analyses, conversations.current().analyses)
            Profiles(RoomProfileStore(database)).restart(true)
            database.close()
            database = CatalogDatabase.open(context, name)
            conversations = ProfileConversations(RoomConversationStore(database), provider)
            profile = conversations.current().profile
            assertEquals(listOf(InferenceState.REFUSED), profile.inferences.map { it.state })
            assertTrue(profile.effective().interests.isBlank())
            assertEquals("Preservado", Catalog(RoomBookStore(database)).book(book.id)!!.title)
            assertEquals(Rating(narrative = 8.0, comment = "Meu comentário"), Ratings(RoomRatingStore(database)).current(book.id))
        } finally { database.close(); context.deleteDatabase(name) }
    }
}
