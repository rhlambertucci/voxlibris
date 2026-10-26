package br.com.voxlibris

import android.app.Application
import android.graphics.Bitmap
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.unit.Density
import androidx.test.platform.app.InstrumentationRegistry
import br.com.voxlibris.catalog.*
import br.com.voxlibris.data.*
import br.com.voxlibris.profile.*
import br.com.voxlibris.ui.*
import java.io.File
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

/** Android integration on isolated Room storage; this does not replace physical acceptance. */
class ProfilesUiTest {
    @get:Rule val compose = createComposeRule()
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val name = "profile-ui-${UUID.randomUUID()}.db"
    private val database = CatalogDatabase.open(context, name)
    @After fun cleanup() { database.close(); context.deleteDatabase(name) }

    @Test fun editContextDiscardAndConfirmedRestartWorkOfflineInBothThemesWithLargeText() {
        val library = runBlocking { (Libraries(RoomLibraryStore(database)).save("Coleção de ensaios") as LibraryResult.Saved).library }
        var requests = 0
        val provider = object : BibliographicProvider {
            override suspend fun search(query: BibliographicQuery): List<BibliographicMatch> { requests++; error("No network allowed") }
            override suspend fun details(match: BibliographicMatch): BookDraft { requests++; error("No network allowed") }
            override suspend fun cover(match: BibliographicMatch): ByteArray? { requests++; error("No network allowed") }
        }
        val model = CatalogViewModel(context.applicationContext as Application, database, provider)
        val restoration = StateRestorationTester(compose)
        restoration.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, 1.3f)) { VoxLibrisApp(model) }
        }
        settle(model)
        compose.onNodeWithText("Perfil").performClick()
        tap("Editar interesses")
        replace("Interesses (opcional)", "Contos brasileiros")
        replace("Temas procurados ou evitados (opcional)", "Memória; evitar finais previsíveis")
        replace("Livros e autores de referência (opcional)", "Conceição Evaristo")
        restoration.emulateSavedInstanceStateRestore()
        compose.onNodeWithText("Conceição Evaristo").performScrollTo().assertExists()
        tap("Salvar perfil")
        settle(model)
        tap("Editar interesses")
        replace("Interesses (opcional)", "Rascunho para descartar")
        compose.onNodeWithContentDescription("Voltar").performClick()
        compose.onNodeWithText("Sair da edição do perfil?").assertExists()
        compose.onNodeWithText("Continuar editando").performClick()
        compose.onNodeWithContentDescription("Voltar").performClick()
        compose.onNodeWithText("Descartar alterações").performClick()
        compose.onNodeWithText("Contos brasileiros").performScrollTo().assertExists()
        tap("Noturno")
        settle(model)
        tap("Editar interesses")
        replace("Interesses (opcional)", "Poesia e contos")
        capture("perfil-noturno-edicao.png")
        tap("Salvar perfil")
        settle(model)
        compose.onNodeWithText("Descobrir").performClick()
        tap("Editar contexto do pedido")
        replace("Contexto pontual (opcional)", "Uma leitura curta para hoje")
        tap("Salvar contexto")
        waitForContextToClose()
        settle(model)
        compose.onNodeWithText("Uma leitura curta para hoje").performScrollTo().assertExists()
        tap("Editar contexto do pedido")
        replace("Contexto pontual (opcional)", "Descartar este contexto")
        compose.onNodeWithContentDescription("Voltar").performClick()
        compose.onNodeWithText("Sair da edição do contexto?").assertExists()
        compose.onNodeWithText("Descartar alterações").performClick()
        compose.onNodeWithText("Uma leitura curta para hoje").performScrollTo().assertExists()
        compose.onNodeWithText("Acervo").performClick()
        tap("Coleção de ensaios")
        settle(model)
        tap("Editar contexto da biblioteca")
        replace("Contexto pontual (opcional)", "Ensaios de ciência")
        tap("Salvar contexto")
        waitForContextToClose()
        settle(model)
        compose.onNodeWithText("Ensaios de ciência").performScrollTo().assertExists()
        compose.onNodeWithText("Editar contexto da biblioteca").performScrollTo().assertExists()
        compose.onNodeWithText("Perfil").performClick()
        tap("Recomeçar perfil")
        compose.onNodeWithText("Manter meu perfil").performClick()
        compose.onNodeWithText("Poesia e contos").performScrollTo().assertExists()
        tap("Papel")
        settle(model)
        tap("Editar interesses")
        compose.onNodeWithText("Interesses (opcional)").performScrollTo().performClick()
        capture("perfil-papel-edicao.png")
        tap("Cancelar edição do perfil")
        tap("Recomeçar perfil")
        compose.onNodeWithText("Confirmar recomeço").performClick()
        settle(model)
        tap("Editar interesses")
        compose.onNodeWithText("Interesses (opcional)").assert(
            SemanticsMatcher.expectValue(SemanticsProperties.EditableText, AnnotatedString("")))
        tap("Cancelar edição do perfil")
        runBlocking {
            val profiles = Profiles(RoomProfileStore(database))
            assertEquals(DeclaredPreferences(), profiles.current().declared)
            assertEquals("Uma leitura curta para hoje", profiles.context(ContextScope.Request))
            assertEquals("Ensaios de ciência", profiles.context(ContextScope.Library(library.id)))
            assertFalse(Catalog(RoomBookStore(database)).night())
        }
        assertEquals(0, requests)
    }

    @Test fun failedSaveKeepsTheDraftAndAllowsAnExplicitRetry() {
        val model = CatalogViewModel(context.applicationContext as Application, database)
        compose.setContent { VoxLibrisApp(model) }
        settle(model)
        compose.onNodeWithText("Perfil").performClick()
        tap("Editar interesses")
        replace("Interesses (opcional)", "Preservar meu texto")
        database.openHelper.writableDatabase.execSQL("CREATE TRIGGER profile_full BEFORE INSERT ON declared_profile BEGIN SELECT RAISE(ABORT, 'QA storage failure'); END")
        tapAction("Salvar perfil")
        settle(model)
        compose.onNodeWithText("Não foi possível salvar. Libere espaço e tente novamente. Suas alterações continuam aqui.").assertExists()
        compose.onNodeWithText("Preservar meu texto").performScrollTo().assertExists()
        assertEquals(DeclaredPreferences(), runBlocking { Profiles(RoomProfileStore(database)).current().declared })
        database.openHelper.writableDatabase.execSQL("DROP TRIGGER profile_full")
        tapAction("Salvar perfil")
        settle(model)
        compose.onNodeWithText("Preservar meu texto").performScrollTo().assertExists()
        assertEquals("Preservar meu texto", runBlocking { Profiles(RoomProfileStore(database)).current().declared.interests })
    }

    private fun settle(model: CatalogViewModel) { compose.waitUntil(10_000) { !model.state.value.loading && !model.state.value.busy } }
    private fun waitForContextToClose() {
        compose.waitUntil(10_000) { compose.onAllNodesWithText("Salvar contexto").fetchSemanticsNodes().isEmpty() }
    }
    private fun tap(text: String) = compose.onNodeWithText(text).performScrollTo().performClick()
    private fun tapAction(text: String) = compose.onNodeWithText(text).performScrollTo()
        .performSemanticsAction(SemanticsActions.OnClick) { it() }
    private fun replace(label: String, value: String) = compose.onNodeWithText(label).performScrollTo().performTextReplacement(value)
    private fun capture(name: String) {
        val file = File(context.getExternalFilesDir(null), "qa/$name")
        file.parentFile!!.mkdirs()
        compose.waitForIdle()
        val bitmap = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bitmap.recycle()
    }
}
