package br.com.voxlibris

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import br.com.voxlibris.backup.Backups
import br.com.voxlibris.data.*
import br.com.voxlibris.ui.BackupControls
import br.com.voxlibris.ui.BackupViewModel
import java.io.File
import java.util.UUID
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class BackupUiTest {
    @get:Rule val compose = createComposeRule()

    @Test fun documentsDefaultOnWarningsAndPasswordConfirmationAreVisibleBeforeChoosingDestination() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val name = "backup-ui-${UUID.randomUUID()}"
        val root = File(context.filesDir, name).apply { mkdirs() }
        val database = CatalogDatabase.open(context, "$name.db")
        val model = BackupViewModel(Backups(RoomBackupSource(database, root),
            AndroidBackupReceipt(File(root, "receipt")), File(root, "staging")), context.contentResolver, flowOf(Unit))
        try {
            compose.setContent { MaterialTheme {
                Column(Modifier.verticalScroll(rememberScrollState())) { BackupControls(model) }
            } }
            compose.waitUntil(10_000) { model.state.value.pending == true }
            compose.onNodeWithText("Há alterações ainda não exportadas.").assertExists()
            compose.onNode(isToggleable()).assertIsOn().performScrollTo().performClick().assertIsOff()
            compose.onNodeWithText("Cópia menor, sem documentos:", substring = true).assertExists()
            compose.onNodeWithText("Não há recuperação", substring = true).assertExists()
            compose.onNodeWithText("Senha do backup (mínimo 8 caracteres)").performScrollTo().performTextInput("senha teste")
            compose.onNodeWithText("Confirme a senha do backup").performScrollTo().performTextInput("diferente")
            compose.onNodeWithText("Escolher destino e exportar backup").performScrollTo().performClick()
            compose.onNodeWithText("As senhas não coincidem.").assertExists()
            assertFalse(model.state.value.choosingDestination)
        } finally { database.close(); context.deleteDatabase("$name.db"); root.deleteRecursively() }
    }
}
