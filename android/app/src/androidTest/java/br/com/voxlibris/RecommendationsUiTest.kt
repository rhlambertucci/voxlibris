package br.com.voxlibris

import android.app.Application
import android.graphics.Bitmap
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.Density
import androidx.test.platform.app.InstrumentationRegistry
import br.com.voxlibris.data.*
import br.com.voxlibris.profile.*
import br.com.voxlibris.recommendation.*
import br.com.voxlibris.ui.*
import java.io.File
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

/** Isolated Room + controlled provider; physical acceptance is still manual. */
class RecommendationsUiTest {
    @get:Rule val compose = createComposeRule()
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val name = "recommendations-ui-${UUID.randomUUID()}.db"
    private val database = CatalogDatabase.open(context, name)
    private val profiles = Profiles(RoomProfileStore(database))
    private val provider = ControlledRecommendations()
    private val confirmation = ControlledConfirmation()
    private val recommendations = Recommendations(RoomRecommendationStore(database), provider, confirmation,
        CatalogKnownWorks(database))
    private val recommendationModel = RecommendationViewModel(recommendations,
        { profiles.current() }, { profiles.context(ContextScope.Request) })
    private val catalogModel = CatalogViewModel(context.applicationContext as Application, database)
    private val summary = Recommendations.summaryFor(ReaderProfile(DeclaredPreferences("Poesia", "Memória",
        "Conceição Evaristo")))

    @After fun clean() { database.close(); context.deleteDatabase(name) }

    @Test fun reviewedRequestIsAuthorizedOnceAndDeclaredPartialListsStayReadableOffline() {
        runBlocking {
            profiles.save(DeclaredPreferences("Poesia", "Memória", "Conceição Evaristo"))
            profiles.saveContext(ContextScope.Request, "Uma leitura curta para hoje")
        }
        catalogModel.reload()
        provider.titles = listOf(title("Perto 1"), title("Perto 2"), title("Perto 3"),
            expand("Amplia 1"), expand("Amplia 2"))
        confirmation.outcomes = listOf("Perto 1", "Perto 2", "Perto 3", "Amplia 1", "Amplia 2")
            .associateWith { ConfirmationOutcome.Confirmed(listOf(evidence(it))) }
        val restoration = StateRestorationTester(compose)
        restoration.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 1.3f)) {
                VoxLibrisApp(catalogModel, recommendationModel = recommendationModel)
            }
        }
        settle()
        compose.onNodeWithText("Descobrir").performClick()
        compose.onNodeWithText("Uma leitura curta para hoje").performScrollTo().assertExists()
        compose.onNodeWithText("Editar contexto do pedido").performScrollTo().assertExists()
        assertEquals(0, provider.inputs.size)

        replace("Pedido de recomendações", "Quero algo novo")
        tapEnabled("Mais perto dos interesses")
        tapEnabled("Revisar pedido")
        compose.waitUntil(10_000) { recommendationModel.state.value.preview != null }
        settle()
        assertEquals(0, provider.inputs.size)
        compose.onNodeWithText(summary).performScrollTo().assertExists()
        compose.onNodeWithText("Uma leitura curta para hoje").performScrollTo().assertExists()
        capture("recomendacoes-previa.png")
        restoration.emulateSavedInstanceStateRestore()
        compose.onNodeWithText("Enviar pedido autorizado").performScrollTo().assertIsNotEnabled()
        compose.onNodeWithContentDescription("Autorizo este pedido e as consultas bibliográficas só com título e autoria")
            .performScrollTo().performClick()
        tap("Enviar pedido autorizado")
        compose.waitUntil(10_000) { recommendationModel.state.value.workspace.lists.size == 1 }
        settle()
        assertEquals(RecommendationInput("Quero algo novo", summary, "Uma leitura curta para hoje",
            RecommendationFocus.CLOSER), provider.inputs.single())
        compose.onNodeWithText("Perto 1").performScrollTo().assertExists()
        compose.onNodeWithText("Open Library · OL-Perto1").performScrollTo().assertExists()
        compose.onNodeWithText("5 sugestões confirmadas", substring = true).performScrollTo().assertExists()
        capture("recomendacoes-lista.png")

        compose.runOnIdle { catalogModel.theme(true) }
        settle()
        provider.titles = listOf(title("Perto 10"), title("Perto 11"), title("Perto 12"))
        confirmation.outcomes = mapOf("Perto 10" to ConfirmationOutcome.Confirmed(listOf(evidence("Perto 10"))),
            "Perto 11" to ConfirmationOutcome.NotFound, "Perto 12" to ConfirmationOutcome.NotFound)
        replace("Pedido de recomendações", "Segundo pedido")
        tapEnabled("Revisar pedido")
        compose.waitUntil(10_000) { recommendationModel.state.value.preview != null }
        settle()
        compose.onNodeWithContentDescription("Autorizo este pedido e as consultas bibliográficas só com título e autoria")
            .performScrollTo().performClick()
        tap("Enviar pedido autorizado")
        compose.waitUntil(10_000) { recommendationModel.state.value.workspace.lists.size == 2 }
        settle()
        assertEquals(5, recommendationModel.state.value.workspace.lists.first().items.size)
        assertEquals(listOf("Perto 10"), recommendationModel.state.value.workspace.latest!!.items.map { it.title })
        compose.onNodeWithText("1 de 3 sugestões foram confirmadas", substring = true).performScrollTo().assertExists()
        compose.onNodeWithText("Perto 10").performScrollTo().assertExists()
        assertEquals("Segundo pedido", recommendationModel.state.value.workspace.latest!!.request)
        capture("recomendacoes-noturno-parcial.png")

        provider.titles = emptyList()
        replace("Pedido de recomendações", "Terceiro pedido")
        tapEnabled("Revisar pedido")
        compose.waitUntil(10_000) { recommendationModel.state.value.preview != null }
        settle()
        compose.onNodeWithContentDescription("Autorizo este pedido e as consultas bibliográficas só com título e autoria")
            .performScrollTo().performClick()
        tap("Enviar pedido autorizado")
        compose.waitUntil(10_000) { recommendationModel.state.value.workspace.lists.size == 3 }
        settle()
        assertTrue(recommendationModel.state.value.workspace.latest!!.items.isEmpty())
        compose.onNodeWithText("O modelo não retornou sugestões", substring = true).performScrollTo().assertExists()
        compose.onNodeWithText("Última lista com sugestões confirmadas").performScrollTo().assertExists()
        compose.onNodeWithText("Perto 10").performScrollTo().assertExists()
        capture("recomendacoes-lista-anterior.png")

        val calls = provider.inputs.size
        replace("Pedido de recomendações", "Pedido cancelado")
        tapEnabled("Revisar pedido")
        compose.waitUntil(10_000) { recommendationModel.state.value.preview != null }
        settle()
        compose.onNodeWithText("Corrigir pedido").performScrollTo().performClick()
        compose.waitUntil(10_000) { recommendationModel.state.value.preview == null }
        assertEquals(calls, provider.inputs.size)
        compose.onNodeWithText("Pedido de recomendações").performScrollTo().assertExists()
    }

    private fun title(name: String) = RecommendedTitle(name, "Autoria $name",
        "Sinopse breve sem revelar o desfecho.", "Justificativa ligada ao perfil revisado.",
        RecommendationCategory.CLOSE, LanguageHint.PT_BR)

    private fun expand(name: String) = title(name).copy(category = RecommendationCategory.EXPAND)

    private fun evidence(title: String) = BibliographicEvidence("Open Library",
        "https://openlibrary.org/works/OL-${title.replace(" ", "")}", "OL-${title.replace(" ", "")}",
        "2026-10-26T12:00:00Z", title, "Autoria $title")

    private fun settle() {
        compose.waitUntil(10_000) { !catalogModel.state.value.loading && !catalogModel.state.value.busy &&
            !recommendationModel.state.value.loading && !recommendationModel.state.value.busy }
        compose.waitForIdle()
    }

    private fun tap(text: String) = compose.onNodeWithText(text).performScrollTo().performClick()
    private fun tapEnabled(text: String) {
        compose.onNodeWithText(text).performScrollTo().assertIsEnabled()
            .performSemanticsAction(SemanticsActions.OnClick) { it() }
    }
    private fun replace(label: String, value: String) =
        compose.onNodeWithText(label).performScrollTo().performTextReplacement(value)

    private fun capture(name: String) {
        val file = File(context.getExternalFilesDir(null), "qa/$name")
        file.parentFile!!.mkdirs(); compose.waitForIdle()
        val bitmap = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }; bitmap.recycle()
    }

    private class ControlledRecommendations : RecommendationGenerationProvider {
        val inputs = mutableListOf<RecommendationInput>()
        var titles: List<RecommendedTitle> = emptyList()
        override fun estimate(input: RecommendationInput) = null
        override suspend fun generate(input: RecommendationInput): List<RecommendedTitle> {
            inputs += input
            return titles
        }
    }

    private class ControlledConfirmation : WorkConfirmation {
        var outcomes = emptyMap<String, ConfirmationOutcome>()
        override suspend fun confirm(title: String, author: String) =
            outcomes[title] ?: ConfirmationOutcome.NotFound
    }
}
