package br.com.voxlibris.ui

import br.com.voxlibris.access.ActiveDestination
import br.com.voxlibris.access.GeminiModel
import br.com.voxlibris.profile.GenerationFailure
import br.com.voxlibris.profile.GenerationProblem
import br.com.voxlibris.recommendation.ConfirmationOutcome
import br.com.voxlibris.recommendation.KnownWorks
import br.com.voxlibris.recommendation.LanguageHint
import br.com.voxlibris.recommendation.RecommendationCategory
import br.com.voxlibris.recommendation.RecommendationGenerationProvider
import br.com.voxlibris.recommendation.RecommendationInput
import br.com.voxlibris.recommendation.RecommendationList
import br.com.voxlibris.recommendation.RecommendationStore
import br.com.voxlibris.recommendation.RecommendationWorkspace
import br.com.voxlibris.recommendation.Recommendations
import br.com.voxlibris.recommendation.RecommendedTitle
import br.com.voxlibris.recommendation.WorkConfirmation
import br.com.voxlibris.recommendation.WorkIdentity
import java.math.BigDecimal
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class RecommendationViewModelFailureTest {
    private val mainDispatcher = UnconfinedTestDispatcher()

    @Before fun setUp() {
        Dispatchers.setMain(mainDispatcher)
    }

    @After fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test fun limitAndUnavailableProviderVsCatalogProduceActionableUiErrors() = runTest {
        val provider = StubProvider()
        val confirmation = StubConfirmation()
        val store = InMemoryStore()
        val recommendations = Recommendations(
            store,
            provider,
            confirmation,
            KnownWorks { emptyList<WorkIdentity>() },
        )
        val model = RecommendationViewModel(recommendations)

        // 1. LIMIT
        provider.failure = GenerationProblem.LIMIT
        model.prepare()
        assertNotNull(model.state.value.preview)
        model.send(confirmAboveLimit = false)
        val limitError = model.state.value.error.orEmpty()
        assertTrue(limitError.contains("limite de uso"))
        assertTrue(limitError.contains("ChatGPT"))

        // 2. UNAVAILABLE at provider (requested == 0)
        provider.failure = GenerationProblem.UNAVAILABLE
        model.prepare()
        model.send(confirmAboveLimit = false)
        val providerError = model.state.value.error.orEmpty()
        assertTrue(providerError.contains("provedor"))
        assertTrue(providerError.contains("Perfil"))
        assertFalse(providerError.contains("catálogos bibliográficos"))

        // 3. UNAVAILABLE at catalog confirmation (requested > 0)
        provider.failure = null
        confirmation.unavailable = true
        model.prepare()
        model.send(confirmAboveLimit = false)
        val catalogError = model.state.value.error.orEmpty()
        assertTrue(catalogError.contains("catálogos bibliográficos"))
        assertTrue(catalogError.contains("Tente um novo pedido mais tarde"))
    }

    @Test fun geminiDestinationUpdatesFailureGuidanceAndInvalidatesChangedPreview() = runTest {
        val provider = StubProvider()
        val confirmation = StubConfirmation()
        val store = InMemoryStore()
        var currentDestination = ActiveDestination.gemini(GeminiModel.NEON)
        val recommendations = Recommendations(
            store,
            provider,
            confirmation,
            KnownWorks { emptyList<WorkIdentity>() },
            limitGuidance = { "os limites e créditos no Google AI Studio" },
        )
        val model = RecommendationViewModel(
            recommendations,
            destination = { currentDestination },
        )

        provider.failure = GenerationProblem.LIMIT
        model.prepare()
        assertEquals("Google Gemini API (AI Studio) · Gemini 4 Neon", model.state.value.destination.label)
        model.send(confirmAboveLimit = false)
        val limitError = model.state.value.error.orEmpty()
        assertTrue(limitError.contains("Google AI Studio"))
        assertFalse(limitError.contains("ChatGPT"))

        provider.failure = GenerationProblem.UNAVAILABLE
        model.prepare()
        model.send(confirmAboveLimit = false)
        val providerError = model.state.value.error.orEmpty()
        assertTrue(providerError.contains("Gemini"))
        assertTrue(providerError.contains("Perfil"))
        assertFalse(providerError.contains("catálogos bibliográficos"))

        // Switching provider after prepare must discard stale preview before sending.
        provider.failure = null
        model.prepare()
        assertNotNull(model.state.value.preview)
        currentDestination = ActiveDestination.CHATGPT_DEFAULT
        model.send(confirmAboveLimit = false)
        assertNull(model.state.value.preview)
        assertEquals(ActiveDestination.CHATGPT_DEFAULT, model.state.value.destination)
        assertTrue(model.state.value.error.orEmpty().contains("prévia mudou"))
    }

    private class StubProvider : RecommendationGenerationProvider {
        var failure: GenerationProblem? = null
        override fun estimate(input: RecommendationInput): BigDecimal? = null
        override suspend fun generate(input: RecommendationInput): List<RecommendedTitle> {
            failure?.let { throw GenerationFailure(it) }
            return listOf(
                RecommendedTitle(
                    "Dom Casmurro",
                    "Machado de Assis",
                    "Romance clássico brasileiro.",
                    "Dialoga com o interesse em clássicos.",
                    RecommendationCategory.CLOSE,
                    LanguageHint.PT_BR,
                ),
            )
        }
    }

    private class StubConfirmation : WorkConfirmation {
        var unavailable: Boolean = false
        override suspend fun confirm(title: String, author: String): ConfirmationOutcome =
            if (unavailable) ConfirmationOutcome.Unavailable else ConfirmationOutcome.NotFound
    }

    private class InMemoryStore : RecommendationStore {
        private var workspace = RecommendationWorkspace()
        override suspend fun workspace() = workspace
        override suspend fun putList(list: RecommendationList) {
            workspace = workspace.copy(lists = workspace.lists + list)
        }
        override suspend fun <T> transaction(block: suspend () -> T): T = block()
    }
}
