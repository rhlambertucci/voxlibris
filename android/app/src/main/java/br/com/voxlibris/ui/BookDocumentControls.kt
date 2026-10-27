package br.com.voxlibris.ui

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import br.com.voxlibris.ReaderActivity

@Composable
internal fun BookDocumentControls(state: CatalogState, model: CatalogViewModel) {
    val book = state.selected ?: return
    val context = LocalContext.current
    val document = state.documents.firstOrNull { it.bookId == book.id }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) model.importDocument(uri)
    }
    val enabled = !state.busy && state.membershipDraft == null && state.readingDraft == null && state.ratingDraft == null
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(if (document == null) "Sem narração" else "Leitura silenciosa", style = MaterialTheme.typography.titleLarge)
        if (document == null) Text("O cadastro é válido sem arquivo. Adicione um EPUB ou PDF textual para ler offline neste aparelho.")
        else {
            Text(document.name)
            Text("Cópia privada · ${document.bytes / 1024} KB. O original pode ser removido de Downloads.")
            if (document.reviewRequired) Text("Arquivo diferente: revise a posição ao abrir. O ponto da edição anterior continua guardado.")
            Button(onClick = { context.startActivity(Intent(context, ReaderActivity::class.java).putExtra("bookId", book.id)) }, enabled = enabled) {
                Text(if (document.reviewRequired) "Revisar e ler ${document.format}" else "Ler ${document.format}")
            }
        }
        OutlinedButton(onClick = { picker.launch(arrayOf("application/epub+zip", "application/octet-stream")) }, enabled = enabled) {
            Text(if (document == null) "Adicionar EPUB" else if (document.format == "PDF") "Substituir por EPUB" else "Substituir EPUB")
        }
        OutlinedButton(onClick = { picker.launch(arrayOf("application/pdf")) }, enabled = enabled) {
            Text(if (document == null) "Adicionar PDF" else if (document.format == "PDF") "Conferir ou substituir PDF" else "Substituir por PDF")
        }
        if (document?.format == "PDF") Text("PDF em fluxo, sem a diagramação original. Confira os avisos no leitor; páginas sem texto não têm OCR.")
        Text("Leitura sem voz ou modelo instalado. A narração será disponibilizada em outra etapa.", color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
