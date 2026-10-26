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

/** Compose + real Room with an isolated catalog; does not replace physical-device acceptance. */
class ReadingsUiTest {
    @get:Rule val compose = createComposeRule()
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val name = "reading-ui-${UUID.randomUUID()}.db"
    private val database = CatalogDatabase.open(context, name)

    @After fun cleanup() { database.close(); context.deleteDatabase(name) }

    @Test fun confirmExternalReadingCorrectDatesAndRereadInBothThemesWithLargeFont() {
        val book = runBlocking { (Catalog(RoomBookStore(database)).save(BookDraft(title = "História preservada")) as SaveResult.Saved).book }
        val model = CatalogViewModel(context.applicationContext as Application, database)
        compose.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, 1.3f)) { VoxLibrisApp(model) }
        }
        fun settle() { compose.waitUntil(10_000) { !model.state.value.loading && !model.state.value.busy } }
        fun tap(text: String) = compose.onNodeWithText(text).performScrollTo().performClick()
        settle()
        compose.onNodeWithText("Acervo").performClick()
        tap("História preservada")
        settle()
        compose.onNodeWithText("Situação: Quero ler").performScrollTo().assertExists()
        tap("Alterar situação")
        tap("Lendo")
        tap("Cancelar leitura")
        compose.onNodeWithText("Situação: Quero ler").performScrollTo().assertExists()
        tap("Registrar leitura externa")
        tap("Confirmar leitura")
        settle()
        compose.onNodeWithText("Situação: Concluído").performScrollTo().assertExists()
        compose.onNodeWithText("Início: não informado · Término: não informado").performScrollTo().assertExists()
        capture("leituras-papel-historico.png")
        tap("Editar leitura 1")
        compose.onNodeWithText("Início (opcional)").performScrollTo().performTextInput("31/02/2020")
        compose.onNodeWithText("Início (opcional)").performImeAction()
        tap("Confirmar leitura")
        compose.onNodeWithText("Data inválida. Use dia/mês/ano (ex.: 25/10/2026) ou deixe em branco.").assertExists()
        compose.onNodeWithText("Início (opcional)").performScrollTo().performTextReplacement("01/02/2020")
        compose.onNodeWithText("Término (opcional)").performScrollTo().performTextInput("20/02/2020")
        compose.onNodeWithText("Término (opcional)").performImeAction()
        tap("Confirmar leitura")
        settle()
        compose.onNodeWithText("Início: 01/02/2020 · Término: 20/02/2020").performScrollTo().assertExists()
        tap("Iniciar releitura")
        compose.onNodeWithContentDescription("Voltar").performClick()
        compose.onNodeWithText("Sair da edição de leitura?").assertExists()
        compose.onNodeWithText("Descartar alterações").performClick()
        compose.onNodeWithText("Situação: Concluído").performScrollTo().assertExists()
        tap("Iniciar releitura")
        tap("Confirmar leitura")
        settle()
        compose.onNodeWithText("Situação: Lendo").performScrollTo().assertExists()
        tap("Alterar situação")
        tap("Pausado")
        tap("Confirmar leitura")
        settle()
        compose.onNodeWithText("Leitura 2 · Pausado").performScrollTo().assertExists()
        compose.onNodeWithText("Leitura 1 · Concluído").performScrollTo().assertExists()
        compose.onNodeWithContentDescription("Voltar").performClick()
        compose.onNodeWithText("Perfil").performClick()
        tap("Noturno")
        settle()
        compose.onNodeWithText("Acervo").performClick()
        tap("História preservada")
        settle()
        compose.onNodeWithText("Situação: Pausado").performScrollTo().assertExists()
        tap("Editar leitura 2")
        compose.onNodeWithText("Início (opcional)").performScrollTo().assertExists()
        capture("leituras-noturno-edicao.png")
        tap("Cancelar leitura")
        compose.onNodeWithText("Leitura 2 · Pausado").performScrollTo().assertExists()
        capture("leituras-noturno-historico.png")
        runBlocking {
            val history = Readings(RoomReadingStore(database)).history(book.id)
            assertEquals(2, history.records.size)
            assertEquals(ReadingStatus.PAUSED, history.status)
            assertNull(history.records.last().startedOn)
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
