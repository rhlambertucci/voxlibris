package br.com.voxlibris.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import br.com.voxlibris.catalog.Book
import br.com.voxlibris.recommendation.ConfirmedRecommendation
import br.com.voxlibris.recommendation.RecommendationState as ItemState

@Composable
internal fun SuggestionNavigation(state: RecommendationState, model: RecommendationViewModel) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    Text("Descobrir e escolher", style = MaterialTheme.typography.headlineMedium)
    Box {
        OutlinedButton(onClick = { expanded = true }, enabled = !state.busy && !state.managing) {
            Text("${state.section.label} · Alterar seção")
        }
        DropdownMenu(expanded, onDismissRequest = { expanded = false }) {
            SuggestionSection.entries.forEach { section ->
                DropdownMenuItem(text = { Text(section.label) }, onClick = { expanded = false; model.section(section) })
            }
        }
    }
}

@Composable
internal fun SuggestionActions(item: ConfirmedRecommendation, state: RecommendationState,
    model: RecommendationViewModel, onWant: (String) -> Unit) {
    val enabled = !state.busy && !state.managing && !state.loading
    val blocked = state.workspace.blocked.any { it.workKey == item.workKey }
    when {
        blocked -> {
            Text("Obra bloqueada. Autor e gênero continuam disponíveis para outras sugestões.")
            OutlinedButton(onClick = { model.unblock(item.workKey) }, enabled = enabled) { Text("Desbloquear obra") }
        }
        item.state == ItemState.INCORPORATED -> Text("Incorporada ao acervo · sem alteração da avaliação")
        else -> {
            Button(onClick = { onWant(item.id) }, enabled = enabled) { Text("Quero ler") }
            Text("Abre um cadastro para revisão; não atribui nota ao livro.", style = MaterialTheme.typography.bodySmall)
            if (item.state == ItemState.DISMISSED) {
                OutlinedButton(onClick = { model.recover(item.id) }, enabled = enabled) { Text("Recuperar sugestão") }
            } else {
                OutlinedButton(onClick = { model.postpone(item.id) }, enabled = enabled) { Text("Agora não") }
            }
            TextButton(onClick = { model.block(item.id) }, enabled = enabled) { Text("Não recomendar esta obra") }
        }
    }
}

@Composable
internal fun SavedSuggestions(state: RecommendationState, model: RecommendationViewModel, onWant: (String) -> Unit) {
    Text(state.section.label, style = MaterialTheme.typography.titleLarge)
    when (state.section) {
        SuggestionSection.BLOCKED -> {
            Text("O bloqueio vale somente para a obra. Apagar a lista não desfaz o bloqueio.")
            if (state.workspace.blocked.isEmpty()) Text("Nenhuma obra bloqueada.")
            state.workspace.blocked.forEach { work ->
                HorizontalDivider()
                Text(work.title, style = MaterialTheme.typography.titleLarge)
                Text(work.author)
                OutlinedButton(onClick = { model.unblock(work.workKey) }, enabled = !state.managing) { Text("Desbloquear obra") }
            }
        }
        SuggestionSection.DEFERRED -> {
            Text("Agora não significa apenas adiar. Nenhum desinteresse é inferido e seu perfil permanece igual.")
            val lists = state.workspace.lists.map { list -> list.copy(items = list.items.filter { item ->
                item.state == ItemState.DISMISSED && state.workspace.blocked.none { it.workKey == item.workKey }
            }) }.filter { it.items.isNotEmpty() }
            if (lists.isEmpty()) Text("Nenhuma sugestão adiada. Obras bloqueadas estão na seção própria.")
            lists.reversed().forEach { list ->
                Text("Lista de ${list.createdAt} · ${list.request}", style = MaterialTheme.typography.titleMedium)
                RecommendationItems(list) { SuggestionActions(it, state, model, onWant) }
            }
        }
        SuggestionSection.HISTORY -> {
            val selected = state.workspace.lists.firstOrNull { it.id == state.selectedListId }
            if (selected == null) {
                if (state.workspace.lists.isEmpty()) Text("Nenhuma lista guardada. Um pedido autorizado em Descobrir cria a primeira.")
                state.workspace.lists.reversed().forEach { list ->
                    HorizontalDivider()
                    Text(list.request, style = MaterialTheme.typography.titleMedium)
                    Text("${list.createdAt} · ${list.items.size} sugestões")
                    OutlinedButton(onClick = { model.selectList(list.id) }) { Text("Abrir lista") }
                }
            } else {
                TextButton(onClick = { model.selectList(null) }) { Text("Voltar ao histórico") }
                Text(selected.request, style = MaterialTheme.typography.titleLarge)
                Text(selected.createdAt)
                Text("Resumo autorizado: ${selected.summary.ifBlank { "vazio" }}")
                Text("Contexto: ${selected.context.ifBlank { "nenhum" }}")
                Text("Foco: ${focusLabel(selected.focus)}")
                Text(selected.explanation)
                TextButton(onClick = { model.confirmDelete(selected.id) }, enabled = !state.managing) { Text("Apagar esta lista") }
                RecommendationItems(selected) { SuggestionActions(it, state, model, onWant) }
            }
        }
        else -> Unit
    }
}

@Composable
internal fun DeleteSuggestionListDialog(state: RecommendationState, model: RecommendationViewModel) {
    if (state.deleteListId == null) return
    AlertDialog(onDismissRequest = { model.confirmDelete(null) }, title = { Text("Apagar esta lista?") },
        text = { Text("Remove esta lista e suas sugestões deste aparelho. Livros incorporados, avaliações, perfil e bloqueios permanecem. A exclusão local não apaga backups nem dados no provedor.") },
        confirmButton = { TextButton(onClick = model::deleteList, enabled = !state.managing) { Text("Confirmar exclusão da lista") } },
        dismissButton = { TextButton(onClick = { model.confirmDelete(null) }, enabled = !state.managing) { Text("Cancelar") } })
}

@Composable
internal fun OwnCatalogChoices(catalog: CatalogState, state: RecommendationState, model: RecommendationViewModel,
    onOpen: (Book) -> Unit) {
    Text("O que ler do meu acervo", style = MaterialTheme.typography.titleLarge)
    Text("Consulte os livros já cadastrados, em ordem de título. Esta escolha é local, funciona offline e não envia seu acervo à IA.")
    FilterChip(selected = state.libraryId == null, onClick = { model.library(null) }, enabled = !state.managing,
        label = { Text("Todo o acervo") })
    catalog.libraries.forEach { library ->
        FilterChip(selected = state.libraryId == library.id, onClick = { model.library(library.id) }, enabled = !state.managing,
            label = { Text(library.name) })
    }
    FilterChip(selected = state.includeRereads, onClick = { model.rereads(!state.includeRereads) }, enabled = !state.managing,
        label = { Text("Incluir releituras") })
    Text("Leituras concluídas ou abandonadas ficam fora até você incluir releituras. Bloqueios valem só para novas descobertas e não removem livros já cadastrados.",
        style = MaterialTheme.typography.bodySmall)
    Button(onClick = model::chooseCatalog, enabled = !state.managing && !catalog.loading) { Text("Consultar meu acervo") }
    state.choices?.let { choices ->
        if (choices.isEmpty()) Text("Nenhum livro disponível com estas opções. Escolha outra biblioteca ou inclua releituras.")
        choices.forEach { choice ->
            HorizontalDivider()
            Text(choice.book.title, style = MaterialTheme.typography.titleLarge)
            Text(choice.book.author ?: "Autoria desconhecida")
            Text("${choice.status.label}${if (choice.reread) " · Releitura" else ""}")
            OutlinedButton(onClick = { onOpen(choice.book) }) { Text("Abrir livro do acervo") }
        }
    }
}
