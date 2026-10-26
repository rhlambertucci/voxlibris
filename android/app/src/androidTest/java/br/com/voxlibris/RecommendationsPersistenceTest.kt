package br.com.voxlibris

import androidx.test.platform.app.InstrumentationRegistry
import br.com.voxlibris.data.*
import br.com.voxlibris.profile.GenerationFailure
import br.com.voxlibris.profile.GenerationProblem
import br.com.voxlibris.profile.GenerationResult
import br.com.voxlibris.recommendation.*
import java.math.BigDecimal
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class RecommendationsPersistenceTest {
    @Test fun versionSevenMigrationPreservesTheProfileConversationAndCostAndAddsEmptyRecommendationTables() = runBlocking {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val name = "recommendations-migration-${UUID.randomUUID()}.db"
        val schema = instrumentation.context.assets.open("br.com.voxlibris.data.CatalogDatabase/7.json")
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
            old.execSQL("INSERT INTO profile_conversations VALUES ('old', 'Conversa antiga', 0, '[]', 1)")
            old.execSQL("INSERT INTO generation_settings VALUES (1, '0.05')")
            old.version = 7
        }
        val database = CatalogDatabase.open(context, name)
        try {
            val workspace = RoomRecommendationStore(database).workspace()
            assertTrue(workspace.lists.isEmpty())
            assertTrue(workspace.blocked.isEmpty())
            assertEquals(BigDecimal("0.05"), workspace.costLimit)
            assertEquals("Poesia", database.profileDao().declared()?.interests)
            assertEquals("Conversa antiga", database.conversationDao().conversations().single().title)
        } finally { database.close(); context.deleteDatabase(name) }
    }

    @Test fun listsEvidenceBlockedWorksAndTheSharedCostLimitSurviveReopeningWithoutAnyNetwork() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val name = "recommendations-${UUID.randomUUID()}.db"
        var database = CatalogDatabase.open(context, name)
        var requests = 0
        val provider = object : RecommendationGenerationProvider {
            override fun estimate(input: RecommendationInput): BigDecimal? = null
            override suspend fun generate(input: RecommendationInput): List<RecommendedTitle> {
                requests++
                return listOf(RecommendedTitle("Obra confirmada", "Autoria Confirmada", "Sinopse breve.",
                    "Justificativa ligada ao perfil.", RecommendationCategory.CLOSE, LanguageHint.PT_BR))
            }
        }
        val confirmation = WorkConfirmation { title, author ->
            ConfirmationOutcome.Confirmed(listOf(BibliographicEvidence("Open Library",
                "https://openlibrary.org/works/OL1W", "OL1W", "2026-10-26T12:00:00Z", title, author)))
        }
        try {
            database.conversationDao().putSettings(GenerationSettingsRow(costLimitUsd = "0.05"))
            var recommendations = Recommendations(RoomRecommendationStore(database), provider, confirmation,
                CatalogKnownWorks(database))
            val preview = recommendations.prepare(RecommendationDraft("Pedido persistido",
                "Interesses: poesia", "Contexto curto", RecommendationFocus.CLOSER))!!
            assertEquals(GenerationResult.Saved, recommendations.send(preview.id, true))
            val before = recommendations.current()
            assertEquals(1, before.lists.single().items.size)
            assertEquals("Open Library", before.lists.single().items.single().evidence.single().sourceName)
            assertEquals(BigDecimal("0.05"), before.costLimit)

            database.close()
            database = CatalogDatabase.open(context, name)
            recommendations = Recommendations(RoomRecommendationStore(database), provider, confirmation,
                CatalogKnownWorks(database))
            assertEquals(before, recommendations.current())
            assertEquals("Pedido persistido", recommendations.current().latest!!.request)
            assertEquals(RecommendationState.PENDING, recommendations.current().latest!!.items.single().state)
            assertEquals("Sinopse breve.", recommendations.current().latest!!.items.single().synopsis)
            assertEquals("Justificativa ligada ao perfil.",
                recommendations.current().latest!!.items.single().justification)

            database.openHelper.writableDatabase.execSQL("INSERT INTO blocked_works VALUES " +
                "('obra confirmada|autoria confirmada', 'Obra confirmada', 'Autoria Confirmada', '2026-10-26T13:00:00Z')")
            val next = recommendations.prepare(RecommendationDraft("Outro pedido", "", "", RecommendationFocus.BALANCED))!!
            assertEquals(GenerationResult.Saved, recommendations.send(next.id, true))
            assertEquals(2, recommendations.current().lists.size)
            assertTrue(recommendations.current().latest!!.items.isEmpty())
            assertTrue(recommendations.current().latest!!.explanation.contains("bloqueadas"))
            assertEquals(2, requests)
        } finally { database.close(); context.deleteDatabase(name) }
    }

    @Test fun failedRealListWriteRollsBackItemsAndKeepsThePreviousList() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val name = "recommendations-rollback-${UUID.randomUUID()}.db"
        val database = CatalogDatabase.open(context, name)
        var title = "Primeira"
        val provider = object : RecommendationGenerationProvider {
            override fun estimate(input: RecommendationInput): BigDecimal? = null
            override suspend fun generate(input: RecommendationInput) = listOf(RecommendedTitle(title, "Autora",
                "Sinopse.", "Justificativa.", RecommendationCategory.CLOSE, LanguageHint.PT_BR))
        }
        val confirmation = WorkConfirmation { workTitle, author -> ConfirmationOutcome.Confirmed(listOf(
            BibliographicEvidence("Open Library", "https://openlibrary.org/works/OL1W", "OL1W",
                "2026-10-26T12:00:00Z", workTitle, author))) }
        try {
            val recommendations = Recommendations(RoomRecommendationStore(database), provider, confirmation,
                CatalogKnownWorks(database))
            var preview = recommendations.prepare(RecommendationDraft("Pedido", "", "", RecommendationFocus.BALANCED))!!
            assertEquals(GenerationResult.Saved, recommendations.send(preview.id, true))
            val before = recommendations.current()
            database.openHelper.writableDatabase.execSQL("CREATE TRIGGER recommendation_full BEFORE INSERT ON " +
                "recommendation_items BEGIN SELECT RAISE(ABORT, 'QA storage failure'); END")
            title = "Segunda"
            preview = recommendations.prepare(RecommendationDraft("Outro pedido", "", "", RecommendationFocus.BALANCED))!!
            assertEquals(GenerationResult.Failed, recommendations.send(preview.id, true))
            assertEquals(GenerationProblem.STORAGE, recommendations.lastProblem)
            assertEquals(before, recommendations.current())
            assertEquals(GenerationResult.PreviewRequired, recommendations.send(preview.id, true))
        } finally { database.close(); context.deleteDatabase(name) }
    }
}
