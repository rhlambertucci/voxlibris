package br.com.voxlibris

import android.app.Application
import android.graphics.Bitmap
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.Density
import androidx.test.platform.app.InstrumentationRegistry
import br.com.voxlibris.catalog.*
import br.com.voxlibris.data.*
import br.com.voxlibris.recommendation.*
import br.com.voxlibris.ui.*
import java.io.File
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class SuggestionsUiTest {
    @get:Rule val compose = createComposeRule()
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val name = "suggestions-ui-${UUID.randomUUID()}.db"
    private val database = CatalogDatabase.open(context, name)
    private val store = RoomRecommendationStore(database)
    private val catalog = Catalog(RoomBookStore(database))
    private val libraries = Libraries(RoomLibraryStore(database))
    private val suggestions = Suggestions(store, catalog, libraries)
    private val choices = CatalogChoices(catalog, libraries, Readings(RoomReadingStore(database)), store)
    private var calls = 0
    private val provider = object : RecommendationGenerationProvider {
        override fun estimate(input: RecommendationInput) = null
        override suspend fun generate(input: RecommendationInput): List<RecommendedTitle> { calls++; return emptyList() }
    }
    private val recommendations = Recommendations(store, provider, WorkConfirmation { _, _ ->
        error("local actions must not contact catalogs") }, CatalogKnownWorks(database))
    private val model = RecommendationViewModel(recommendations, suggestions = suggestions, catalogChoices = choices)
    private val catalogModel = CatalogViewModel(context.applicationContext as Application, database)

    @After fun clean() { database.close(); context.deleteDatabase(name) }

    @Test fun postponeRecoverBlockAndDeleteInPaperAndNightWithoutNetwork() {
        show()
        for (night in listOf(false, true)) {
            runBlocking { store.putList(storedSuggestion()); catalog.setNight(night) }
            catalogModel.reload(); model.reload(); settle()
            compose.onNode(hasText("Descobrir") and hasClickAction()).performClick()
            section(SuggestionSection.DISCOVER)
            tap("Agora não")
            settle()
            section(SuggestionSection.DEFERRED)
            compose.onNodeWithText("Livro").performScrollTo().assertExists()
            capture("adiadas-${if (night) "noturno" else "papel"}.png")
            tap("Recuperar sugestão"); settle()
            compose.onNodeWithText("Nenhuma sugestão adiada. Obras bloqueadas estão na seção própria.").assertExists()
            section(SuggestionSection.DISCOVER)
            tap("Não recomendar esta obra"); settle()
            section(SuggestionSection.BLOCKED)
            tap("Desbloquear obra"); settle()
            section(SuggestionSection.HISTORY)
            tap("Abrir lista")
            tap("Apagar esta lista")
            compose.onNodeWithText("Cancelar").performClick()
            tap("Apagar esta lista")
            compose.onNodeWithText("Confirmar exclusão da lista").performClick()
            settle()
            assertTrue(runBlocking { suggestions.current().lists.isEmpty() })
            assertEquals(0, calls)
        }
    }

    @Test fun reviewedRegistrationChoosesCollectionAndCatalogRequestDoesNotGenerate() {
        runBlocking { store.putList(storedSuggestion()); libraries.save("Férias") }
        catalogModel.reload(); model.reload()
        show(); settle()
        compose.onNode(hasText("Descobrir") and hasClickAction()).performClick()
        tap("Quero ler")
        settle()
        compose.onNodeWithText("Título (obrigatório)").performScrollTo().performTextReplacement("Livro revisado")
        tap("Férias")
        compose.onNodeWithText("Salvar livro").performScrollTo()
        capture("cadastro-sugestao.png")
        tap("Salvar livro"); settle()
        val book = runBlocking { catalog.books().single() }
        assertEquals("Livro revisado", book.title)
        assertEquals("Férias", runBlocking { libraries.forBook(book.id).single().name })
        assertEquals(Rating(), runBlocking { Ratings(RoomRatingStore(database)).current(book.id) })
        compose.onNodeWithContentDescription("Voltar").performClick()
        settle()
        compose.onNode(hasText("Descobrir") and hasClickAction()).performClick()
        section(SuggestionSection.CATALOG)
        tap("Consultar meu acervo"); settle()
        compose.onNodeWithText("Livro revisado").performScrollTo().assertExists()
        capture("escolha-acervo.png")
        tap("Abrir livro do acervo"); settle()
        assertEquals(book.id, catalogModel.state.value.selected!!.id)
        assertEquals(0, calls)
    }

    private fun show() {
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 1.3f)) {
                VoxLibrisApp(catalogModel, recommendationModel = model)
            }
        }
        settle()
    }
    private fun section(section: SuggestionSection) {
        tap("${model.state.value.section.label} · Alterar seção")
        compose.onNodeWithText(section.label).performClick()
        settle()
    }
    private fun settle() {
        compose.waitUntil(10_000) { !catalogModel.state.value.loading && !catalogModel.state.value.busy &&
            !model.state.value.loading && !model.state.value.busy && !model.state.value.managing }
        compose.waitForIdle()
    }
    private fun tap(text: String) = compose.onNodeWithText(text).performScrollTo().performClick()
    private fun capture(name: String) {
        val file = File(context.getExternalFilesDir(null), "qa/issue34-$name")
        file.parentFile!!.mkdirs(); compose.waitForIdle()
        val bitmap = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }; bitmap.recycle()
    }
}
