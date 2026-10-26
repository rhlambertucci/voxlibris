package br.com.voxlibris

import android.app.Application
import android.graphics.Bitmap
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.Density
import androidx.test.platform.app.InstrumentationRegistry
import br.com.voxlibris.catalog.*
import br.com.voxlibris.data.*
import br.com.voxlibris.profile.*
import br.com.voxlibris.ui.*
import java.io.File
import java.math.BigDecimal
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class ConversationsUiTest {
    @get:Rule val compose = createComposeRule()
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val name = "qa-conversations-${UUID.randomUUID()}.db"
    private val database = CatalogDatabase.open(context, name)
    private val requests = mutableListOf<GenerationInput>()
    private var reply = ProfileReply("Que assunto gostaria de explorar?")
    private var fail = false
    private val provider = object : ProfileGenerationProvider {
        override fun estimate(input: GenerationInput): BigDecimal? = null
        override suspend fun generate(input: GenerationInput): ProfileReply {
            requests += input
            if (fail) throw GenerationFailure(GenerationProblem.NETWORK)
            return reply
        }
    }
    private val conversations = ProfileConversations(RoomConversationStore(database), provider)
    private val catalogModel = CatalogViewModel(context.applicationContext as Application, database)
    private val conversationModel = ConversationViewModel(conversations, catalogModel::reload)
    @After fun clean() { database.close(); context.deleteDatabase(name) }

    @Test fun authorizationAndReviewWorkInBothThemesAtLargeFontWithoutAnyPassiveRequest() {
        runBlocking { Profiles(RoomProfileStore(database)).save(DeclaredPreferences("Poesia declarada")) }
        catalogModel.reload()
        val restoration = StateRestorationTester(compose)
        restoration.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 1.3f)) {
                VoxLibrisApp(catalogModel, conversationModel = conversationModel)
            }
        }
        settle()
        compose.onNodeWithText("Perfil").performClick()
        tap("Conversas e interpretações da IA")
        settle()
        for ((index, night) in listOf(false, true).withIndex()) {
            val theme = if (night) "Noturno" else "Papel"
            compose.runOnIdle { catalogModel.theme(night) }
            settle()
            reply = ProfileReply("Análise $theme", listOf(SuggestedInterpretation(ProfileField.INTERESTS, "Terror $theme"),
                SuggestedInterpretation(ProfileField.THEMES, "Memória $theme")))
            tap("Solicitar nova análise")
            replace("Pedido corrente", "Analise este pedido $theme")
            replace("Resumo mínimo revisável", "Resumo autorizado $theme")
            assertEquals(index, requests.size)
            tap("Revisar envio")
            settle()
            compose.onNodeWithText("Enviar pedido autorizado").performScrollTo().assertIsNotEnabled()
            capture("interpretacoes-$theme-previa.png")
            restoration.emulateSavedInstanceStateRestore()
            compose.onNodeWithText("Enviar pedido autorizado").performScrollTo().assertIsNotEnabled()
            compose.onNodeWithContentDescription("Autorizo estes textos e o envio sem estimativa confiável de custo").performScrollTo().performClick()
            tap("Enviar pedido autorizado")
            compose.waitUntil(10_000) { conversationModel.state.value.workspace.analyses.size == index + 1 }
            settle()
            assertEquals(GenerationInput(GenerationKind.ANALYSIS, "Analise este pedido $theme", "Resumo autorizado $theme"), requests.last())
            compose.onNodeWithContentDescription("Recusar Terror $theme").performScrollTo().performClick()
            settle()
            compose.onNodeWithContentDescription("Corrigir Memória $theme").performScrollTo().performClick()
            replace("Interpretação corrigida", "Memória familiar $theme")
            tap("Aceitar interpretação corrigida")
            settle()
            assertEquals("Poesia declarada", runBlocking { conversations.current().profile.effective().interests })
            compose.onNodeWithText("Memória familiar $theme").performScrollTo().assertExists()
            capture("interpretacoes-$theme-revisao.png")
        }
        assertEquals(2, requests.size)
    }

    @Test fun optionalConversationCanSkipPauseResumeAndDeleteWhileFailurePreservesItsLastResponse() {
        val book = runBlocking { (Catalog(RoomBookStore(database)).save(BookDraft(title = "Meu acervo")) as SaveResult.Saved).book }
        runBlocking { Ratings(RoomRatingStore(database)).save(book.id, Rating(narrative = 8.0)) }
        compose.setContent { VoxLibrisApp(catalogModel, conversationModel = conversationModel) }
        settle()
        compose.onNodeWithText("Perfil").performClick()
        tap("Conversas e interpretações da IA")
        settle()
        replace("Limite estimado por pedido (US$)", "0,05")
        tap("Salvar limite de custo")
        settle()
        assertEquals(BigDecimal("0.05"), runBlocking { conversations.current().costLimit })
        tap("Nova conversa")
        settle()
        tap("Escrever pedido")
        replace("Pedido corrente", "Uma pergunta opcional")
        tap("Revisar envio")
        settle()
        compose.onNodeWithContentDescription("Autorizo estes textos e o envio sem estimativa confiável de custo").performScrollTo().performClick()
        tap("Enviar pedido autorizado")
        compose.waitUntil(10_000) { conversationModel.state.value.workspace.conversations.singleOrNull()?.turns?.size == 1 }
        settle()
        tap("Pular pergunta")
        settle()
        compose.onNodeWithText("Pergunta pulada por você").assertExists()
        tap("Pausar conversa")
        settle()
        compose.onNodeWithText("Escrever pedido").assertDoesNotExist()
        tap("Retomar conversa")
        settle()
        fail = true
        tap("Escrever pedido")
        replace("Pedido corrente", "Pedido que falhará")
        tap("Revisar envio")
        settle()
        compose.onNodeWithContentDescription("Autorizo estes textos e o envio sem estimativa confiável de custo").performScrollTo().performClick()
        tap("Enviar pedido autorizado")
        compose.waitUntil(10_000) { conversationModel.state.value.error?.contains("conexão falhou") == true }
        assertEquals(1, runBlocking { conversations.current().conversations.single().turns.size })
        assertEquals(2, requests.size)
        tap("Cancelar pedido")
        compose.onNodeWithText("Descartar rascunho").performClick()
        tap("Apagar conversa")
        compose.onNodeWithText("Apagar somente esta conversa").performClick()
        settle()
        assertTrue(runBlocking { conversations.current().conversations.isEmpty() })
        assertEquals(Rating(narrative = 8.0), runBlocking { Ratings(RoomRatingStore(database)).current(book.id) })
    }

    private fun settle() {
        compose.waitUntil(10_000) { !catalogModel.state.value.loading && !catalogModel.state.value.busy &&
            !conversationModel.state.value.loading && !conversationModel.state.value.busy }
        compose.waitForIdle()
    }
    private fun tap(text: String) = compose.onNodeWithText(text).performScrollTo().performClick()
    private fun replace(label: String, value: String) = compose.onNodeWithText(label).performScrollTo().performTextReplacement(value)
    private fun capture(name: String) {
        val file = File(context.getExternalFilesDir(null), "qa/$name")
        file.parentFile!!.mkdirs(); compose.waitForIdle()
        val bitmap = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }; bitmap.recycle()
    }
}
