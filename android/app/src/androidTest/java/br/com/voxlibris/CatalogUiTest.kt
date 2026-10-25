package br.com.voxlibris

import android.app.Application
import android.graphics.Bitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import br.com.voxlibris.data.CatalogDatabase
import br.com.voxlibris.ui.*
import org.junit.After
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.util.UUID
import kotlinx.coroutines.runBlocking

/** Android UI integration: real Compose and Room, isolated from the reader's catalog. */
class CatalogUiTest {
    @get:Rule val compose = createComposeRule()
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val name = "ui-${UUID.randomUUID()}.db"
    private val database = CatalogDatabase.open(context, name)

    @After fun cleanup() { database.close(); context.deleteDatabase(name) }

    @Test fun failedCatalogLoadKeepsRecoveryAcrossNavigation() {
        // Inject a missing-table read failure only in this disposable QA database.
        runBlocking { database.catalogDao().books() }
        database.openHelper.writableDatabase.execSQL("DROP TABLE books")
        val model = CatalogViewModel(context.applicationContext as Application, database)
        compose.setContent { VoxLibrisApp(model) }
        compose.waitUntil(10_000) { !model.state.value.loading }
        compose.onNodeWithText("Tentar abrir acervo novamente").assertExists()
        compose.onNodeWithText("Acervo").performClick()
        compose.onNodeWithText("Tentar abrir acervo novamente").assertExists()
        compose.onNodeWithText("Seu acervo está vazio.", substring = true).assertDoesNotExist()
        compose.onNodeWithText("Cadastrar livro").assertDoesNotExist()
        compose.onNodeWithText("Perfil").performClick()
        compose.onNodeWithText("Início").performClick()
        compose.onNodeWithText("Tentar abrir acervo novamente").assertExists()
    }

    @Test fun navigateRegisterCorrectAndSwitchThemes() {
        val model = CatalogViewModel(context.applicationContext as Application, database)
        compose.setContent { VoxLibrisApp(model) }
        compose.waitUntil(10_000) { !model.state.value.loading }
        compose.onNodeWithText("Cadastrar primeiro livro").performClick()
        compose.onNodeWithText("Salvar livro").performScrollTo().performClick()
        compose.onNodeWithText("Título (obrigatório)").assertIsFocused()
        compose.onNodeWithText("Título (obrigatório)").performTextInput("Livro de teste offline")
        compose.onNodeWithText("Sinopse (opcional)").performScrollTo().performTextInput("Uma sinopse de teste.")
        compose.onNodeWithText("Salvar livro").performScrollTo().performClick()
        compose.waitUntil(10_000) { model.state.value.selected != null }
        compose.onNodeWithText("Autor desconhecido").assertExists()
        compose.onNodeWithText("Sem narração").assertExists()
        compose.onNodeWithText("Uma sinopse de teste.").performScrollTo().assertIsDisplayed()
        capture("papel-detalhe.png")
        compose.onNodeWithText("Editar livro").performScrollTo().performClick()
        compose.onNodeWithText("Título (obrigatório)").performTextReplacement("Livro corrigido")
        compose.onNodeWithText("Autoria (ou deixe desconhecida)").performTextInput("Autora de teste")
        compose.onNodeWithText("Salvar livro").performScrollTo().performClick()
        compose.waitUntil(10_000) { model.state.value.draft == null }
        compose.onNodeWithText("Livro corrigido").assertExists()
        compose.onNodeWithContentDescription("Voltar").performClick()
        compose.onNodeWithText("Todos os livros · 1").assertExists()
        compose.onNodeWithText("Perfil").performClick()
        compose.onNodeWithText("Noturno").performClick()
        compose.waitUntil(10_000) { model.state.value.night && !model.state.value.busy }
        compose.onNodeWithText("Noturno").assertIsSelected()
        capture("noturno-perfil.png")
        compose.onNodeWithText("Acervo").performClick()
        compose.onNodeWithText("Livro corrigido").performClick()
        compose.onNodeWithText("Editar livro").performScrollTo().performClick()
        compose.onNodeWithText("Título (obrigatório)").performTextClearance()
        compose.onNodeWithText("Salvar livro").performScrollTo().performClick()
        compose.onNodeWithText("Título (obrigatório)").assertIsFocused()
        compose.onNodeWithText("Informe o título para salvar.").assertExists()
        compose.onNodeWithContentDescription("Voltar").performClick()
        compose.onNodeWithText("Descartar alterações").performClick()
        compose.onNodeWithContentDescription("Voltar").performClick()
        compose.onNodeWithText("Descobrir").performClick()
        compose.onNodeWithText("Novas leituras, no seu tempo").assertExists()
        compose.onNodeWithText("Ver meu acervo").performClick()
        compose.onNodeWithText("Livro corrigido").performClick()
        compose.onNodeWithText("Autora de teste").assertExists()
        capture("noturno-detalhe.png")
    }

    private fun capture(name: String) {
        compose.waitForIdle()
        val bitmap = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
        val folder = File(context.getExternalFilesDir(null), "qa").apply { mkdirs() }
        File(folder, name).outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bitmap.recycle()
    }
}
