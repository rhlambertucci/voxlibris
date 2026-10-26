package br.com.voxlibris

import android.app.Application
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.SoftwareKeyboardController
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.unit.Density
import androidx.test.platform.app.InstrumentationRegistry
import br.com.voxlibris.catalog.*
import br.com.voxlibris.data.*
import br.com.voxlibris.ui.*
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID
import kotlinx.coroutines.*
import org.junit.After
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class BibliographyUiTest {
    @get:Rule val compose = createComposeRule()
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val name = "bibliography-ui-${UUID.randomUUID()}.db"
    private val database = CatalogDatabase.open(context, name)
    private val match = BibliographicMatch("/books/OL123M", BookDraft(title = "Obra de teste", author = "Autora"))
    private var keyboard: SoftwareKeyboardController? = null

    @After fun cleanup() { database.close(); context.deleteDatabase(name) }

    @Test fun suggestionsReviewCoverCorrectionAndOfflineSaveInBothThemes() {
        var offline = false
        var missingCover = false
        val image = Bitmap.createBitmap(80, 100, Bitmap.Config.ARGB_8888).let { bitmap ->
            try { ByteArrayOutputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 80, it); it.toByteArray() } }
            finally { bitmap.recycle() }
        }
        val provider = object : BibliographicProvider {
            override suspend fun search(query: BibliographicQuery): List<BibliographicMatch> {
                if (offline) error("Offline")
                return if (query.title.contains("ausente")) emptyList() else listOf(match)
            }
            override suspend fun details(match: BibliographicMatch) = match.metadata.copy(publisher = "Editora do catálogo", synopsis = "Sinopse online")
            override suspend fun cover(match: BibliographicMatch) = if (missingCover) null else image
        }
        val model = CatalogViewModel(context.applicationContext as Application, database, provider)
        val restoration = StateRestorationTester(compose)
        restoration.setContent {
            keyboard = LocalSoftwareKeyboardController.current
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, 1.3f)) { VoxLibrisApp(model) }
        }
        settle(model)
        for (night in listOf(false, true)) {
            compose.runOnIdle { model.theme(night) }
            settle(model)
            compose.runOnIdle { model.edit() }
            replace("Título (obrigatório)", "Obra")
            replace("Sinopse (opcional)", "Meu preenchimento")
            compose.waitUntil(10_000) { model.state.value.bibliographicSearch is BibliographicSearch.Found }
            tap("Revisar: Obra de teste")
            compose.waitUntil(10_000) { model.state.value.bibliographicPreview != null }
            assertEquals("Meu preenchimento", model.state.value.draft!!.synopsis)
            assertTrue(runBlocking { Catalog(RoomBookStore(database)).books() }.isEmpty())
            compose.onNodeWithText("Revisar correspondência").performScrollTo().assertIsDisplayed()
            capture("bibliografia-${if (night) "noturno" else "papel"}-previa.png")
            val coverChoice = "Usar capa online; desmarque para manter a capa atual"
            tap(coverChoice)
            compose.onNodeWithText(coverChoice).assertIsOff()
            restoration.emulateSavedInstanceStateRestore()
            compose.onNodeWithText(coverChoice).performScrollTo().assertIsOff()
            tap(coverChoice)
            tap("Incorporar ao rascunho")
            assertArrayEquals(image, model.state.value.draft!!.cover)
            replace("Editora (opcional)", "Correção manual")
            tap("Remover capa")
            assertNull(model.state.value.draft!!.cover)
            // Real content resolver and local image decoder, independent of network/picker UI.
            val file = File(context.cacheDir, "cover-${UUID.randomUUID()}.jpg")
            try {
                file.writeBytes(image)
                compose.runOnIdle { model.importCover(Uri.fromFile(file)) }
                settle(model)
                assertNotNull(model.state.value.draft!!.cover)
            } finally { file.delete() }
            missingCover = true
            replace("Título (obrigatório)", "Obra sem capa")
            compose.waitUntil(10_000) { model.state.value.bibliographicSearch is BibliographicSearch.Found }
            tap("Revisar: Obra de teste")
            compose.waitUntil(10_000) { model.state.value.bibliographicPreview != null }
            compose.onNodeWithText("Capa indisponível.", substring = true).performScrollTo().assertExists()
            tap("Continuar sem incorporar")
            replace("Título (obrigatório)", "Obra ausente")
            compose.waitUntil(10_000) { model.state.value.bibliographicSearch == BibliographicSearch.Empty }
            compose.onNodeWithText("Nenhuma correspondência.", substring = true).performScrollTo().assertExists()
            offline = true
            replace("Título (obrigatório)", "Registro offline ${if (night) "noturno" else "papel"}")
            compose.waitUntil(10_000) { model.state.value.bibliographicSearch == BibliographicSearch.Failed }
            compose.onNodeWithText("Não foi possível consultar o catálogo.", substring = true).performScrollTo().assertExists()
            assertEquals("Correção manual", model.state.value.draft!!.publisher)
            tap("Salvar livro")
            settle(model)
            assertEquals("Correção manual", model.state.value.selected!!.metadata.publisher)
            assertNotNull(model.state.value.selected!!.metadata.cover)
            assertEquals("https://openlibrary.org/books/OL123M", model.state.value.selected!!.metadata.bibliographicSource)
            // Each theme's traversal uses an isolated catalog, keeping duplicate behavior out of this UI check.
            compose.runOnIdle { model.back() }
            if (!night) runBlocking { database.clearAllTables() }
            offline = false
            missingCover = false
        }
    }

    @Test fun lateSearchAndPreviewCannotReplaceNewerInputOrReopenDiscardedDraft() {
        val searchStarted = CompletableDeferred<Unit>()
        val releaseSearch = CompletableDeferred<Unit>()
        val previewStarted = CompletableDeferred<Unit>()
        val releasePreview = CompletableDeferred<Unit>()
        val provider = object : BibliographicProvider {
            override suspend fun search(query: BibliographicQuery): List<BibliographicMatch> {
                if (query.title == "Antigo") withContext(NonCancellable) {
                    searchStarted.complete(Unit)
                    releaseSearch.await()
                }
                return listOf(match.copy(metadata = match.metadata.copy(title = query.title)))
            }
            override suspend fun details(match: BibliographicMatch): BookDraft = withContext(NonCancellable) {
                previewStarted.complete(Unit)
                releasePreview.await()
                match.metadata.copy(publisher = "Resultado atrasado")
            }
            override suspend fun cover(match: BibliographicMatch): ByteArray? = null
        }
        val model = CatalogViewModel(context.applicationContext as Application, database, provider)
        compose.setContent { keyboard = LocalSoftwareKeyboardController.current; VoxLibrisApp(model) }
        settle(model)
        compose.runOnIdle { model.edit(); model.change(BookDraft(title = "Antigo")) }
        compose.waitUntil(10_000) { searchStarted.isCompleted }
        compose.runOnIdle { model.change(model.state.value.draft!!.copy(title = "Novo")) }
        compose.waitUntil(10_000) { (model.state.value.bibliographicSearch as? BibliographicSearch.Found)?.matches?.single()?.metadata?.title == "Novo" }
        releaseSearch.complete(Unit)
        compose.waitForIdle()
        assertEquals("Novo", (model.state.value.bibliographicSearch as BibliographicSearch.Found).matches.single().metadata.title)
        compose.runOnIdle { model.previewBibliography((model.state.value.bibliographicSearch as BibliographicSearch.Found).matches.single()) }
        compose.waitUntil(10_000) { previewStarted.isCompleted }
        compose.runOnIdle { model.change(model.state.value.draft!!.copy(publisher = "Minha correção")) }
        releasePreview.complete(Unit)
        compose.waitForIdle()
        assertNull(model.state.value.bibliographicPreview)
        assertEquals("Minha correção", model.state.value.draft!!.publisher)
        compose.runOnIdle { model.onlineSuggestions(false); model.back(); model.edit() }
        assertNull(model.state.value.bibliographicSearch)
        assertNull(model.state.value.bibliographicPreview)
        assertEquals("", model.state.value.draft!!.title)
        replace("Título (obrigatório)", "Manual sem consulta")
        tap("Salvar livro")
        settle(model)
        assertEquals("Manual sem consulta", model.state.value.selected!!.title)
        assertEquals("", model.state.value.selected!!.metadata.bibliographicSource)
    }

    private fun settle(model: CatalogViewModel) { compose.waitUntil(10_000) { !model.state.value.loading && !model.state.value.busy } }
    private fun tap(text: String) = compose.onNodeWithText(text).performScrollTo().performClick()
    private fun replace(label: String, value: String) {
        compose.onNodeWithText(label).performScrollTo().performTextReplacement(value)
        compose.runOnIdle { keyboard?.hide() }
    }
    private fun capture(name: String) {
        val image = compose.onRoot().captureToImage()
        val bitmap = Bitmap.createBitmap(image.width, image.height, Bitmap.Config.ARGB_8888)
        val pixels = IntArray(image.width * image.height)
        image.readPixels(pixels)
        bitmap.setPixels(pixels, 0, image.width, 0, 0, image.width, image.height)
        val directory = File(context.getExternalFilesDir(null), "qa").apply { mkdirs() }
        try { File(directory, name).outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) } }
        finally { bitmap.recycle() }
    }
}
