package br.com.voxlibris.ui

import android.text.format.Formatter
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import br.com.voxlibris.catalog.Removal

@Composable
internal fun StorageScreen(state: CatalogState, model: CatalogViewModel) {
    val context = LocalContext.current
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp)) {
        Text("Armazenamento neste aparelho", style = MaterialTheme.typography.headlineMedium)
        Text("Escolha um livro no Acervo para remover somente seu áudio, seu arquivo ou o livro completo.")
        state.storageInventory?.let { inventory ->
            listOf("Documentos EPUB e PDF" to inventory.documents,
                "Vozes e modelos" to inventory.voices,
                "Áudio preparado" to inventory.preparedAudio,
                "Temporários e cache" to inventory.temporary,
                "Espaço disponível no aparelho" to inventory.available).forEach { (label, bytes) ->
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(label, style = MaterialTheme.typography.titleMedium)
                    Text(Formatter.formatFileSize(context, bytes))
                }
            }
            if (inventory.pendingFiles > 0) {
                Text("Há ${inventory.pendingFiles} arquivo(s) com remoção pendente. Os registros já foram atualizados; estes arquivos ainda podem ocupar espaço.")
                OutlinedButton(onClick = model::retryStorageCleanup, enabled = !state.busy) { Text("Tentar concluir limpeza") }
            }
        }
        OutlinedButton(onClick = model::refreshStorage, enabled = !state.busy) { Text("Atualizar espaço") }
        Text("125–150 MB por livro é uma estimativa de áudio preparado que varia com a duração. Não é teto nem limite de importação.")
        Text("Temporários incluem importações em andamento, cache de leitura, amostras de voz e preparo. Documentos nunca são apagados automaticamente para liberar espaço.")
        Text("Exclusões locais não apagam backups exportados nem dados no provedor de IA.")
        Button(onClick = { model.navigate("Acervo") }, enabled = !state.busy) { Text("Escolher livro no Acervo") }
    }
}

@Composable
internal fun BookStorageControls(state: CatalogState, model: CatalogViewModel) {
    val enabled = !state.busy && state.membershipDraft == null && state.readingDraft == null && state.ratingDraft == null
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Administrar dados deste livro", style = MaterialTheme.typography.titleLarge)
        OutlinedButton(onClick = { model.confirmRemoval(Removal.AUDIO) }, enabled = enabled) { Text("Remover áudio preparado") }
        OutlinedButton(onClick = { model.confirmRemoval(Removal.DOCUMENT) },
            enabled = enabled && state.documents.any { it.bookId == state.selected?.id }) { Text("Remover somente arquivo") }
        OutlinedButton(onClick = { model.confirmRemoval(Removal.BOOK) }, enabled = enabled) { Text("Excluir livro") }
    }
}

@Composable
internal fun StorageRemovalDialog(state: CatalogState, model: CatalogViewModel) {
    val removal = state.removal ?: return
    val book = state.selected ?: return
    val title = when (removal) {
        Removal.AUDIO -> "Remover áudio preparado?"
        Removal.DOCUMENT -> "Remover somente o arquivo?"
        Removal.BOOK -> "Excluir livro e seus registros?"
    }
    AlertDialog(onDismissRequest = { model.confirmRemoval(null) }, title = { Text(title) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(book.title)
                Text(when (removal) {
                    Removal.AUDIO -> "Remove o áudio preparado. Preserva documento, cadastro, avaliação, histórico e ponto. Você poderá preparar o áudio novamente. Preparos de cópias idênticas podem precisar regenerar segmentos compartilhados."
                    Removal.DOCUMENT -> "Remove a cópia privada do EPUB ou PDF. Preserva livro, coleções, avaliação, histórico, ponto e áudio preparado. Para ler novamente, adicione o arquivo; o mesmo arquivo recupera seu ponto. O original em Downloads permanece intacto."
                    Removal.BOOK -> "Remove cadastro, capa, associações com bibliotecas, avaliação, histórico de leituras, pontos, documento e áudio preparado deste livro. As bibliotecas e o perfil são preservados; o perfil não é reescrito. Cópias idênticas em outros livros preservam o documento, mas podem precisar regenerar segmentos de áudio compartilhados."
                })
                Text("Esta ação é local: não apaga backups exportados nem dados no provedor de IA.")
                if (removal == Removal.BOOK) OutlinedButton(onClick = { model.confirmRemoval(Removal.DOCUMENT) }, enabled = !state.busy) {
                    Text("Preservar livro e remover só arquivo")
                }
            }
        },
        confirmButton = { TextButton(onClick = model::removeSelected, enabled = !state.busy) {
            Text(when (removal) { Removal.BOOK -> "Confirmar exclusão do livro"; Removal.AUDIO -> "Confirmar remoção do áudio"; Removal.DOCUMENT -> "Confirmar remoção do arquivo" })
        } },
        dismissButton = { TextButton(onClick = { model.confirmRemoval(null) }, enabled = !state.busy) { Text("Cancelar") } })
}
