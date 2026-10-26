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
import br.com.voxlibris.ui.*
import java.io.File
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

/** UI integration on an isolated real database; physical acceptance remains a separate check. */
class RatingsUiTest {
    @get:Rule val compose = createComposeRule()
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val name = "rating-ui-${UUID.randomUUID()}.db"
    private val database = CatalogDatabase.open(context, name)

    @After fun cleanup() { database.close(); context.deleteDatabase(name) }

    @Test fun createReviseValidateAndClearRatingWithLiveAverageInBothThemes() {
        val book = runBlocking {
            val saved = (Catalog(RoomBookStore(database)).save(BookDraft(title = "Julgamento pessoal")) as SaveResult.Saved).book
            Readings(RoomReadingStore(database)).changeStatus(saved.id, ReadingStatus.READING, true)
            saved
        }
        val model = CatalogViewModel(context.applicationContext as Application, database)
        compose.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, 1.3f)) { VoxLibrisApp(model) }
        }
        fun settle() { compose.waitUntil(10_000) { !model.state.value.loading && !model.state.value.busy } }
        fun tap(text: String) = compose.onNodeWithText(text).performScrollTo().performClick()
        fun replace(label: String, value: String) {
            compose.onNodeWithText(label).performScrollTo().performTextReplacement(value)
            compose.onNodeWithText(label).performImeAction()
        }
        fun summary(text: String) = compose.onNodeWithText(text).performScrollTo().assertExists()
        settle()
        compose.onNodeWithText("Acervo").performClick()
        tap("Julgamento pessoal")
        settle()
        summary("Sem avaliação · 0/4 critérios")
        tap("Avaliar livro")
        summary("Situação da leitura: Lendo")
        replace("Narrativa (opcional)", "8")
        replace("Fluidez (opcional)", "7,5")
        replace("Ideia (opcional)", "9")
        replace("Impacto (opcional)", "8")
        summary("Média: 8,1 · 4/4 critérios")
        replace("Comentário pessoal (opcional)", "Minha impressão")
        tap("Salvar avaliação")
        settle()
        summary("Média: 8,1 · 4/4 critérios")
        capture("avaliacao-papel-salva.png")
        tap("Revisar avaliação")
        replace("Fluidez (opcional)", "8,5")
        replace("Ideia (opcional)", "")
        replace("Impacto (opcional)", "")
        summary("Média: 8,3 · 2/4 critérios")
        replace("Narrativa (opcional)", "7,25")
        compose.onNodeWithText("Salvar avaliação").performScrollTo().assertIsNotEnabled()
        summary("Corrija as notas para calcular a média.")
        replace("Narrativa (opcional)", "8")
        compose.onNodeWithContentDescription("Voltar").performClick()
        compose.onNodeWithText("Sair da avaliação?").assertExists()
        compose.onNodeWithText("Continuar editando").performClick()
        tap("Salvar avaliação")
        settle()
        summary("Média: 8,3 · 2/4 critérios")
        compose.onNodeWithContentDescription("Voltar").performClick()
        compose.onNodeWithText("Perfil").performClick()
        tap("Noturno")
        settle()
        compose.onNodeWithText("Acervo").performClick()
        tap("Julgamento pessoal")
        settle()
        summary("Média: 8,3 · 2/4 critérios")
        capture("avaliacao-noturno-revista.png")
        tap("Revisar avaliação")
        replace("Narrativa (opcional)", "0")
        replace("Fluidez (opcional)", "")
        summary("Média: 0,0 · 1/4 critérios")
        tap("Salvar avaliação")
        settle()
        tap("Revisar avaliação")
        replace("Narrativa (opcional)", "")
        summary("Sem avaliação · 0/4 critérios")
        tap("Salvar avaliação")
        settle()
        summary("Sem avaliação · 0/4 critérios")
        tap("Revisar avaliação")
        replace("Narrativa (opcional)", "10")
        tap("Cancelar avaliação")
        summary("Sem avaliação · 0/4 critérios")
        runBlocking {
            val rating = Ratings(RoomRatingStore(database)).current(book.id)
            assertNull(rating.average)
            assertEquals("Minha impressão", rating.comment)
            assertEquals(ReadingStatus.READING, Readings(RoomReadingStore(database)).history(book.id).status)
        }
    }

    private fun capture(name: String) {
        val file = File(context.getExternalFilesDir(null), "qa/$name")
        file.parentFile!!.mkdirs()
        compose.waitForIdle()
        val bitmap = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bitmap.recycle()
    }
}
