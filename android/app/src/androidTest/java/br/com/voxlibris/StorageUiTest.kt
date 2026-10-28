package br.com.voxlibris

import android.app.Application
import android.graphics.Bitmap
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.Density
import androidx.test.platform.app.InstrumentationRegistry
import br.com.voxlibris.catalog.*
import br.com.voxlibris.data.*
import br.com.voxlibris.reader.*
import br.com.voxlibris.ui.*
import java.io.File
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class StorageUiTest {
    @get:Rule val compose = createComposeRule()
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext

    @Test fun inventoryAndIndependentRemovalConfirmationsInBothThemesWithLargeFont() {
        val name = "storage-ui-${UUID.randomUUID()}.db"
        val db = CatalogDatabase.open(context, name)
        val root = File(context.filesDir, name).apply { mkdirs() }
        val reading = ReadingSessions(RoomSessionStore(db), PrivateDocuments(File(root, "documents")), EpubIndex())
        val bibliography = object : BibliographicProvider {
            override suspend fun search(query: BibliographicQuery) = emptyList<BibliographicMatch>()
            override suspend fun details(match: BibliographicMatch) = match.metadata
            override suspend fun cover(match: BibliographicMatch): ByteArray? = null
        }
        val book = runBlocking { (Catalog(RoomBookStore(db)).save(BookDraft(title = "Livro para administrar")) as SaveResult.Saved).book }
        val model = CatalogViewModel(context.applicationContext as Application, db, bibliography, root)
        fun settle() {
            compose.waitUntil(15_000) { !model.state.value.loading && !model.state.value.busy }
            compose.waitForIdle()
        }
        fun click(text: String) {
            val node = compose.onNodeWithText(text)
            if (!node.isDisplayed()) node.performScrollTo()
            node.performClick()
            settle()
        }
        fun capture(name: String) {
            val file = File(context.getExternalFilesDir(null), "qa/storage/$name.png").apply { parentFile!!.mkdirs() }
            val node = if (name.endsWith("confirmacao")) compose.onNode(isDialog()) else compose.onRoot()
            file.outputStream().use { node.captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
        try {
            compose.setContent {
                val density = LocalDensity.current
                CompositionLocalProvider(LocalDensity provides Density(density.density, 1.3f)) { VoxLibrisApp(model) }
            }
            settle()
            for ((theme, night) in listOf("papel" to false, "noturno" to true)) {
                compose.runOnIdle { model.theme(night) }; settle()
                runBlocking {
                    reading.import(book.id, "fixture.epub") { compactPreparationEpub(instrumentation.context.assets).inputStream() }
                }
                compose.runOnIdle { model.open(book) }; settle()
                click("Remover áudio preparado")
                compose.onNodeWithText("Remover áudio preparado?").assertExists()
                click("Confirmar remoção do áudio")
                assertTrue(runBlocking { reading.open(book.id) } is OpenResult.Opened)
                click("Excluir livro")
                compose.onNodeWithText("Excluir livro e seus registros?").assertExists()
                capture("$theme-confirmacao")
                click("Cancelar")
                assertNotNull(runBlocking { Catalog(RoomBookStore(db)).book(book.id) })
                click("Excluir livro")
                click("Preservar livro e remover só arquivo")
                compose.onNodeWithText("Remover somente o arquivo?").assertExists()
                click("Confirmar remoção do arquivo")
                assertEquals(OpenResult.Missing, runBlocking { reading.open(book.id) })
                assertNotNull(runBlocking { Catalog(RoomBookStore(db)).book(book.id) })
                compose.runOnIdle { model.openStorage() }; settle()
                compose.waitUntil(10_000) { model.state.value.storageInventory != null }
                compose.onNodeWithText("Documentos EPUB e PDF").assertExists()
                compose.onNodeWithText("Vozes e modelos").assertExists()
                compose.onNodeWithText("Temporários e cache").assertExists()
                capture("$theme-inventario")
            }
            compose.runOnIdle { model.open(book) }; settle()
            click("Excluir livro")
            click("Confirmar exclusão do livro")
            assertNull(runBlocking { Catalog(RoomBookStore(db)).book(book.id) })
        } finally { db.close(); context.deleteDatabase(name); root.deleteRecursively() }
    }
}
