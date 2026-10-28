package br.com.voxlibris

import android.net.Uri
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import br.com.voxlibris.backup.*
import br.com.voxlibris.catalog.*
import br.com.voxlibris.data.*
import br.com.voxlibris.ui.RestoreControls
import br.com.voxlibris.ui.RestoreViewModel
import java.io.File
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class RestoreUiTest {
    @get:Rule val compose = createComposeRule()

    @Test fun validatedSummaryRequiresExplicitConfirmationAndCancelKeepsCurrentCatalog() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val name = "restore-ui-${UUID.randomUUID()}.db"
        val root = File(context.cacheDir, name).apply { mkdirs() }
        val database = CatalogDatabase.open(context, name, root)
        try {
            val backup = File(root, "test.vxlbackup")
            runBlocking {
                Catalog(RoomBookStore(database)).save(BookDraft(title = "Livro do backup"))
                Backups(RoomBackupSource(database, root), AndroidBackupReceipt(File(root, "receipt")), File(root, "export"))
                    .export("senha segura".toCharArray(), false, object : BackupDestination {
                        override suspend fun write(file: File) { file.copyTo(backup) }
                        override suspend fun abort() {}
                    })
                Catalog(RoomBookStore(database)).save(BookDraft(title = "Livro posterior"))
            }
            val model = RestoreViewModel(Restores(RoomRestoreStore(context, database, root, File(root, "recovery")),
                File(root, "inspection")), context.contentResolver)
            compose.setContent { MaterialTheme {
                Column(Modifier.verticalScroll(rememberScrollState())) { RestoreControls(model) }
            } }
            compose.onNodeWithText("Inspecionar backup sem substituir").assertIsNotEnabled()
            compose.onNodeWithText("A restauração substitui todos os registros", substring = true).assertExists()
            compose.onNodeWithText("Em aparelho novo", substring = true).assertExists()
            compose.runOnIdle { model.inspect(Uri.fromFile(backup), "senha segura".toCharArray()) }
            compose.waitUntil(60_000) { !model.state.value.busy }
            compose.onNodeWithText("Confirmar substituição do acervo?").assertExists()
            assertEquals(2, runBlocking { Catalog(RoomBookStore(database)).books().size })
            compose.onNodeWithText("Manter dados atuais").performClick()
            compose.waitUntil(10_000) { model.state.value.inspection == null }
            assertEquals(2, runBlocking { Catalog(RoomBookStore(database)).books().size })
            compose.runOnIdle { model.inspect(Uri.fromFile(backup), "senha segura".toCharArray()) }
            compose.waitUntil(60_000) { !model.state.value.busy }
            compose.onNodeWithText("Substituir todos os registros").performClick()
            compose.waitUntil(60_000) { !model.state.value.busy }
            compose.onNodeWithText("Restauração concluída sem fusão.", substring = true).assertExists()
            assertEquals(listOf("Livro do backup"), runBlocking { Catalog(RoomBookStore(database)).books().map { it.title } })
            compose.onNodeWithText("Inspecionar cópia anterior deste aparelho").performScrollTo().performClick()
            compose.waitUntil(60_000) { !model.state.value.busy }
            compose.onNodeWithText("Backup validado: 2 livro(s)", substring = true).assertExists()
            compose.onNodeWithText("Substituir todos os registros").performClick()
            compose.waitUntil(60_000) { !model.state.value.busy }
            assertEquals(2, runBlocking { Catalog(RoomBookStore(database)).books().size })
        } finally { database.close(); context.deleteDatabase(name); root.deleteRecursively() }
    }
}
