package br.com.voxlibris.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp

@Composable
internal fun LibraryForm(state: CatalogState, model: CatalogViewModel) {
    Column(Modifier.fillMaxWidth().padding(vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        OutlinedTextField(value = state.libraryDraft.orEmpty(), onValueChange = model::changeLibrary,
            label = { Text("Nome da biblioteca") }, enabled = !state.busy, modifier = Modifier.fillMaxWidth())
        Button(onClick = model::saveLibrary, enabled = !state.busy) { Text("Salvar biblioteca") }
        TextButton(onClick = model::cancelLibrary, enabled = !state.busy) { Text("Cancelar edição") }
    }
}

@Composable
internal fun BookLibraries(state: CatalogState, model: CatalogViewModel) {
    Text("Bibliotecas", style = MaterialTheme.typography.titleLarge)
    val draft = state.membershipDraft
    if (draft == null) {
        Text(if (state.bookLibraries.isEmpty()) "Sem biblioteca. Este livro continua no acervo."
            else "Bibliotecas: ${state.bookLibraries.joinToString { it.name }}")
        OutlinedButton(onClick = model::organize, enabled = !state.busy && state.readingDraft == null && state.ratingDraft == null) { Text("Organizar em bibliotecas") }
    } else {
        Text("Marque as coleções desejadas. Desmarcar significa retirar da coleção; não exclui o livro nem seus dados do acervo.")
        if (state.libraries.isEmpty()) Text("Nenhuma biblioteca criada. Cancele e volte ao Acervo para criar uma.")
        state.libraries.forEach { library ->
            Row(Modifier.fillMaxWidth().heightIn(min = 56.dp)
                .toggleable(value = library.id in draft, enabled = !state.busy, role = Role.Checkbox,
                    onValueChange = { model.toggleMembership(library.id) }),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Checkbox(checked = library.id in draft, onCheckedChange = null, enabled = !state.busy)
                Text(library.name, Modifier.weight(1f).padding(vertical = 12.dp))
            }
        }
        Button(onClick = model::saveMemberships, enabled = !state.busy) { Text("Salvar associações") }
        TextButton(onClick = model::cancelMemberships, enabled = !state.busy) { Text("Cancelar associações") }
    }
}
