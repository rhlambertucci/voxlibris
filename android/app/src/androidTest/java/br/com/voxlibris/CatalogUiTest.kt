package br.com.voxlibris

import android.app.Application
import android.graphics.Bitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.semantics.SemanticsActions
import androidx.test.platform.app.InstrumentationRegistry
import br.com.voxlibris.data.CatalogDatabase
import br.com.voxlibris.catalog.*
import br.com.voxlibris.data.RoomBookStore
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
    private val bibliography = object : BibliographicProvider {
        override suspend fun search(query: BibliographicQuery) = emptyList<BibliographicMatch>()
        override suspend fun details(match: BibliographicMatch) = match.metadata
        override suspend fun cover(match: BibliographicMatch): ByteArray? = null
    }

    @After fun cleanup() { database.close(); context.deleteDatabase(name) }

    @Test fun organizeBookInCollectionsAndDeleteOnlyCollection() {
        runBlocking { Catalog(RoomBookStore(database)).save(BookDraft(title = "Livro preservado")) }
        val model = CatalogViewModel(context.applicationContext as Application, database, bibliography)
        compose.setContent { VoxLibrisApp(model) }
        fun settle() {
            compose.waitUntil(10_000) { !model.state.value.loading && !model.state.value.busy }
            compose.waitForIdle()
        }
        settle()
        compose.onNodeWithText("Acervo").performClick()
        compose.onNodeWithText("Nova biblioteca").performScrollTo().performClick()
        compose.onNodeWithText("Salvar biblioteca").performScrollTo().performClick()
        settle()
        compose.onNodeWithText("Informe o nome da biblioteca para salvar.").assertExists()
        compose.onNodeWithText("Nome da biblioteca").performTextInput("Favoritos")
        compose.onNodeWithText("Salvar biblioteca").performScrollTo()
            .performSemanticsAction(SemanticsActions.OnClick) { it() }
        settle()
        compose.onNodeWithText("Nova biblioteca").performScrollTo().performClick()
        compose.onNodeWithText("Nome da biblioteca").performTextInput("Romances")
        compose.onNodeWithText("Salvar biblioteca").performScrollTo()
            .performSemanticsAction(SemanticsActions.OnClick) { it() }
        settle()
        compose.onNodeWithTag("catalog-list").performScrollToNode(hasText("Nova biblioteca"))
        capture("bibliotecas-papel-acervo.png")
        compose.onNodeWithTag("catalog-list").performScrollToNode(hasText("Livro preservado"))
        compose.onNodeWithText("Livro preservado").performScrollTo().performClick()
        settle()
        compose.onNodeWithText("Organizar em bibliotecas").performScrollTo()
            .performSemanticsAction(SemanticsActions.OnClick) { it() }
        compose.onNodeWithText("Favoritos").performScrollTo().performClick()
        compose.onNodeWithText("Romances").performScrollTo().performClick()
        capture("bibliotecas-papel-associacoes.png")
        compose.onNodeWithText("Salvar associações").performScrollTo().performClick()
        settle()
        compose.onNodeWithText("Bibliotecas: Favoritos, Romances").performScrollTo().assertExists()
        capture("bibliotecas-papel-detalhe.png")
        compose.onNodeWithText("Organizar em bibliotecas").performScrollTo().performClick()
        compose.onNodeWithText("Favoritos").performScrollTo().performClick()
        compose.onNodeWithText("Salvar associações").performScrollTo().performClick()
        settle()
        compose.onNodeWithText("Bibliotecas: Romances").performScrollTo().assertExists()
        compose.onNodeWithText("Organizar em bibliotecas").performScrollTo().performClick()
        compose.onNodeWithText("Romances").performScrollTo().performClick()
        compose.onNodeWithText("Cancelar associações").performScrollTo().performClick()
        compose.onNodeWithText("Bibliotecas: Romances").performScrollTo().assertExists()
        compose.onNodeWithContentDescription("Voltar").performClick()
        compose.onNodeWithText("Perfil").performClick()
        compose.onNodeWithText("Noturno").performScrollTo().performClick()
        settle()
        compose.onNodeWithText("Acervo").performClick()
        compose.onNodeWithTag("catalog-list").performScrollToNode(hasText("Romances"))
        compose.onNodeWithText("Romances", substring = false).performScrollTo().performClick()
        settle()
        compose.onNodeWithText("Renomear biblioteca").performScrollTo().performClick()
        compose.onNodeWithText("Nome da biblioteca").performTextReplacement("Leituras")
        // The IME can cover the button; invoke its semantics action to avoid a hit-test flake.
        compose.onNodeWithText("Salvar biblioteca").performScrollTo()
            .performSemanticsAction(SemanticsActions.OnClick) { it() }
        settle()
        compose.onNodeWithTag("catalog-list").performScrollToNode(hasText("Leituras · 1"))
        compose.onNodeWithText("Leituras · 1").assertIsDisplayed()
        capture("bibliotecas-noturno-colecao.png")
        compose.onNodeWithText("Excluir coleção").performScrollTo().performClick()
        capture("bibliotecas-noturno-exclusao.png")
        compose.onNodeWithText("Cancelar").performClick()
        compose.onNodeWithTag("catalog-list").performScrollToNode(hasText("Leituras · 1"))
        compose.onNodeWithText("Leituras · 1").assertIsDisplayed()
        compose.onNodeWithText("Excluir coleção").performScrollTo().performClick()
        compose.onNodeWithText("Excluir somente a coleção").performClick()
        settle()
        compose.onNodeWithTag("catalog-list").performScrollToNode(hasText("Todos os livros · 1"))
        compose.onNodeWithText("Todos os livros · 1").assertIsDisplayed()
        compose.onNodeWithText("Livro preservado").performScrollTo().performClick()
        settle()
        compose.onNodeWithText("Sem biblioteca. Este livro continua no acervo.").performScrollTo().assertExists()
    }

    @Test fun failedCatalogLoadKeepsRecoveryAcrossNavigation() {
        // Inject a missing-table read failure only in this disposable QA database.
        runBlocking { database.catalogDao().books() }
        database.openHelper.writableDatabase.execSQL("DROP TABLE books")
        val model = CatalogViewModel(context.applicationContext as Application, database, bibliography)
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
        val model = CatalogViewModel(context.applicationContext as Application, database, bibliography)
        compose.setContent { VoxLibrisApp(model) }
        compose.waitUntil(10_000) { !model.state.value.loading }
        compose.onNodeWithText("Cadastrar primeiro livro").performClick()
        compose.onNodeWithText("Salvar livro").performScrollTo().performClick()
        compose.waitUntil(10_000) { model.state.value.invalidField == "title" && !model.state.value.busy }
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
        compose.onNodeWithText("Noturno").performScrollTo().performClick()
        compose.waitUntil(10_000) { model.state.value.night && !model.state.value.busy }
        compose.onNodeWithText("Noturno").assertIsSelected()
        capture("noturno-perfil.png")
        compose.onNodeWithText("Acervo").performClick()
        compose.onNodeWithText("Livro corrigido").performClick()
        compose.onNodeWithText("Editar livro").performScrollTo().performClick()
        compose.onNodeWithText("Título (obrigatório)").performTextClearance()
        compose.onNodeWithText("Título (obrigatório)").assertTextEquals("Título (obrigatório)", "")
        compose.onNodeWithText("Salvar livro").performScrollTo().performSemanticsAction(SemanticsActions.OnClick) { it() }
        compose.waitUntil(10_000) { model.state.value.invalidField == "title" && !model.state.value.busy }
        compose.onNodeWithText("Título (obrigatório)").assertIsFocused()
        compose.onNodeWithText("Informe o título para salvar.").assertExists()
        compose.onNodeWithContentDescription("Voltar").performClick()
        compose.onNodeWithText("Descartar alterações").performClick()
        compose.onNodeWithContentDescription("Voltar").performClick()
        compose.onNodeWithText("Descobrir").performClick()
        compose.onNodeWithText("Novas leituras, com conferência bibliográfica").assertExists()
        compose.onNodeWithText("Acervo").performClick()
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
