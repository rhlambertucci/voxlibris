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
import br.com.voxlibris.access.*
import br.com.voxlibris.catalog.*
import br.com.voxlibris.data.*
import br.com.voxlibris.profile.*
import br.com.voxlibris.ui.*
import java.io.File
import java.util.UUID
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

/** Actual Compose, Room and AndroidKeyStore; browser/provider are controlled boundaries. */
class AccessUiTest {
    @get:Rule val compose = createComposeRule()
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val name = "qa-access-ui-${UUID.randomUUID()}"
    private val database = CatalogDatabase.open(context, name)
    private val store = AndroidCredentialStore(context, name)
    private val provider = ControlledAccessProvider()
    @After fun clean() {
        runBlocking { store.erase() }
        database.close(); context.deleteDatabase(name)
    }

    @Test fun identityOnlyConnectionOffersReauthorizationAndLocalRemovalWithoutRenewal() {
        provider.identityOnly = true
        val model = CatalogViewModel(context.applicationContext as Application, database)
        val access = ProviderAccess(store, provider)
        val accessModel = AccessViewModel(context.applicationContext as Application, access)
        compose.setContent { VoxLibrisApp(model, accessModel) { } }
        compose.waitUntil(10_000) { !model.state.value.loading && access.state.value.status == AccessStatus.DISCONNECTED }
        compose.onNodeWithText("Perfil").performClick()
        tap("Continuar com ChatGPT")
        waitFor(access, AccessStatus.WAITING)
        provider.returned.complete(Unit)
        waitFor(access, AccessStatus.RETURNED)
        tap("Concluir conexão")
        waitFor(access, AccessStatus.PLAN_DISABLED)
        compose.onNodeWithText("Renovar acesso").assertDoesNotExist()
        compose.onNodeWithText("Revogar acesso no provedor").assertDoesNotExist()
        compose.onNodeWithText("Continuar com ChatGPT").assertExists()
        assertNull(runBlocking { AndroidCredentialStore(context, name).read()!!.credentials!!.refreshToken })
        tap("Apagar credenciais locais")
        compose.onNodeWithText("Apagar somente credenciais locais").performClick()
        waitFor(access, AccessStatus.DISCONNECTED)
    }

    @Test fun optionalConnectionRenewalRevocationAndLocalRemovalPreserveOfflineWorkInBothThemes() {
        val catalog = Catalog(RoomBookStore(database))
        val profiles = Profiles(RoomProfileStore(database))
        runBlocking {
            catalog.save(BookDraft(title = "Acervo preservado", author = "Autoria local"))
            profiles.save(DeclaredPreferences(interests = "Interesse local preservado"))
        }
        val model = CatalogViewModel(context.applicationContext as Application, database)
        val access = ProviderAccess(store, provider)
        val accessModel = AccessViewModel(context.applicationContext as Application, access)
        val launched = mutableListOf<String>()
        val restoration = StateRestorationTester(compose)
        restoration.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 1.3f)) {
                VoxLibrisApp(model, accessModel) { launched += it }
            }
        }
        compose.waitUntil(10_000) { !model.state.value.loading && access.state.value.status == AccessStatus.DISCONNECTED }
        compose.onNodeWithText("Perfil").performClick()
        tap("Continuar com ChatGPT")
        waitFor(access, AccessStatus.WAITING)
        assertEquals(listOf("https://provider.example.test/authorize"), launched)
        restoration.emulateSavedInstanceStateRestore()
        provider.returned.complete(Unit)
        waitFor(access, AccessStatus.RETURNED)
        tap("Concluir conexão")
        waitFor(access, AccessStatus.CONNECTED)
        compose.onNodeWithText("Você está usando seu plano do ChatGPT").assertExists()
        compose.onNodeWithText("Entendi o uso do plano").performClick()
        compose.waitUntil(10_000) { !access.state.value.showPlanNotice && !access.state.value.busy }
        tap("Sessão guardada neste aparelho")
        capture("acesso-papel-conectado.png")
        provider.failRenew = true
        tap("Renovar acesso")
        compose.waitUntil(10_000) { access.state.value.message?.contains("internet") == true }
        assertTrue(access.state.value.hasCredentials)
        provider.failRenew = false
        tap("Renovar acesso")
        compose.waitUntil(10_000) { access.state.value.message?.contains("renovado") == true }
        assertEquals("rotated-fictitious-refresh", runBlocking { store.read()!!.credentials!!.refreshToken })
        tap("Noturno")
        compose.waitUntil(10_000) { model.state.value.night && !model.state.value.busy }
        tap("Sessão guardada neste aparelho")
        capture("acesso-noturno-conectado.png")
        tap("Revogar acesso no provedor")
        compose.onNodeWithText("Cancelar", useUnmergedTree = false).performClick()
        assertTrue(access.state.value.hasCredentials)
        provider.failRevoke = true
        tap("Revogar acesso no provedor")
        compose.onNodeWithText("Confirmar revogação").performClick()
        compose.waitUntil(10_000) { access.state.value.message?.contains("não confirmada") == true }
        assertTrue(access.state.value.hasCredentials)
        tap("Apagar credenciais locais")
        compose.onNodeWithText("Apagar somente credenciais locais").performClick()
        waitFor(access, AccessStatus.DISCONNECTED)
        assertNull(runBlocking { store.read()!!.credentials })
        tap("Continuar com ChatGPT")
        waitFor(access, AccessStatus.WAITING)
        provider.returned.complete(Unit)
        waitFor(access, AccessStatus.RETURNED)
        tap("Concluir conexão")
        waitFor(access, AccessStatus.CONNECTED)
        assertFalse(access.state.value.showPlanNotice)
        provider.failRevoke = false
        tap("Revogar acesso no provedor")
        compose.onNodeWithText("Confirmar revogação").performClick()
        waitFor(access, AccessStatus.DISCONNECTED)
        assertTrue(access.state.value.message!!.contains("confirmada"))
        compose.onNodeWithText("Acervo").performClick()
        compose.onNodeWithText("Acervo preservado").assertExists()
        assertEquals("Interesse local preservado", runBlocking { profiles.current().declared.interests })
        assertEquals(1, runBlocking { catalog.books().size })
    }

    private fun waitFor(access: ProviderAccess, status: AccessStatus) {
        compose.waitUntil(10_000) { !access.state.value.busy && access.state.value.status == status }
        compose.waitForIdle()
    }
    private fun tap(text: String) = compose.onNodeWithText(text).performScrollTo().performClick()
    private fun capture(name: String) {
        val file = File(context.getExternalFilesDir(null), "qa/$name")
        file.parentFile!!.mkdirs(); compose.waitForIdle()
        val bitmap = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }; bitmap.recycle()
    }

    private class ControlledAccessProvider : AccessProvider {
        var returned = CompletableDeferred<Unit>()
        var failRenew = false
        var failRevoke = false
        var identityOnly = false
        override suspend fun authorize(hostId: String, registration: Registration?): SignInAttempt {
            returned = CompletableDeferred()
            return object : SignInAttempt {
                override val url = "https://provider.example.test/authorize"
                override val clientId = "qa-issued-client"
                override suspend fun awaitReturn() { returned.await() }
                override suspend fun exchange() = Credentials("qa-access", if (identityOnly) null else "qa-refresh", "qa-id", "qa-subject", "qa@example.test",
                    System.currentTimeMillis() + 3_600_000, if (identityOnly) setOf("openid") else setOf("chatgpt.tokens.use.direct", "resource.invoke"))
                override fun close() {}
            }
        }
        override suspend fun renew(registration: Registration, credentials: Credentials): Credentials {
            if (failRenew) throw ProviderFailure(AccessProblem.NETWORK)
            return credentials.copy(refreshToken = "rotated-fictitious-refresh")
        }
        override suspend fun revoke(registration: Registration, credentials: Credentials) {
            if (failRevoke) throw ProviderFailure(AccessProblem.NETWORK)
        }
    }
}
