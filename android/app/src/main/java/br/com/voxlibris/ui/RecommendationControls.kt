package br.com.voxlibris.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import br.com.voxlibris.recommendation.*

/** Discover page: explicit request, authorization preview, confirmed list and offline evidence. */
@Composable
fun RecommendationScreen(catalog: CatalogState, state: RecommendationState, model: RecommendationViewModel,
    onWantToRead: (String) -> Unit = {}, onOpenBook: (br.com.voxlibris.catalog.Book) -> Unit = {},
    onEditContext: () -> Unit) {
    val scroll = rememberScrollState()
    LaunchedEffect(state.section, state.selectedListId, state.preview?.id) { scroll.scrollTo(0) }
    Column(Modifier.fillMaxSize().verticalScroll(scroll).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)) {
        SuggestionNavigation(state, model)
        if (catalog.loadError != null) Text(catalog.loadError, color = MaterialTheme.colorScheme.error)
        catalog.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        state.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        state.message?.let { Text(it, color = MaterialTheme.colorScheme.primary) }
        if (state.loading) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                Text("Abrindo recomendações guardadas…")
            }
        }
        when (state.section) {
            SuggestionSection.DISCOVER -> {
                Text("Novas leituras, com conferência bibliográfica", style = MaterialTheme.typography.headlineMedium)
                Text("Peça sugestões ao seu perfil declarado. Título e autoria de cada obra serão conferidos em catálogos colaborativos antes de entrar na lista.")
                if (state.preview != null) SendPreview(state, model)
                else RequestForm(catalog, state, model, onEditContext)
                LatestList(state.workspace.latest, state.workspace.lists.lastOrNull { it.items.isNotEmpty() }) { list ->
                    val pending = list.copy(items = list.items.filter { it.state == br.com.voxlibris.recommendation.RecommendationState.PENDING &&
                        state.workspace.blocked.none { block -> block.workKey == it.workKey } })
                    if (pending.items.isEmpty()) Text("Sem sugestões pendentes nesta lista. Consulte o histórico, as adiadas ou as bloqueadas.")
                    RecommendationItems(pending) { SuggestionActions(it, state, model, onWantToRead) }
                }
            }
            SuggestionSection.CATALOG -> OwnCatalogChoices(catalog, state, model, onOpenBook)
            else -> SavedSuggestions(state, model, onWantToRead)
        }
    }
    DeleteSuggestionListDialog(state, model)
}

@Composable
private fun RequestForm(catalog: CatalogState, state: RecommendationState, model: RecommendationViewModel,
    onEditContext: () -> Unit) {
    Text("Contexto do próximo pedido", style = MaterialTheme.typography.titleLarge)
    Text(catalog.requestContext.ifBlank { "Nenhum contexto informado. Você pode direcionar uma leitura sem alterar seu perfil global." })
    OutlinedButton(onClick = onEditContext, enabled = !state.busy) { Text("Editar contexto do pedido") }
    Text("Salvar o contexto apenas guarda o texto neste aparelho; não solicita nem envia um pedido.",
        color = MaterialTheme.colorScheme.onSurfaceVariant)
    HorizontalDivider()
    Text("Pedir recomendações", style = MaterialTheme.typography.titleLarge)
    OutlinedTextField(value = state.request, onValueChange = model::changeRequest,
        label = { Text("Pedido de recomendações") }, modifier = Modifier.fillMaxWidth(), minLines = 2,
        enabled = !state.busy, isError = state.request.trim().isEmpty() || state.request.length > 8_000)
    Text("Foco do pedido", style = MaterialTheme.typography.titleMedium)
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        RecommendationFocus.values().forEach { focus ->
            FilterChip(selected = state.focus == focus, onClick = { model.changeFocus(focus) }, enabled = !state.busy,
                label = { Text(focusLabel(focus)) })
        }
    }
    Text("O pedido ao provedor leva apenas o pedido, o resumo do perfil declarado, o contexto pontual e o foco. Histórico de leitura, conversas, arquivos e trechos não são enviados.",
        color = MaterialTheme.colorScheme.onSurfaceVariant)
    Button(onClick = model::prepare, enabled = !state.busy && state.request.isNotBlank() && state.request.length <= 8_000) {
        Text("Revisar pedido")
    }
    Text("A confirmação consulta a Open Library e o Wikidata apenas com título e autoria. Essas consultas não são anônimas: os serviços recebem dados de conexão, inclusive IP.",
        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun SendPreview(state: RecommendationState, model: RecommendationViewModel) {
    val preview = state.preview ?: return
    var authorized by remember(preview.id) { mutableStateOf(false) }
    var confirmCost by remember(preview.id) { mutableStateOf(false) }
    val above = preview.estimatedCost != null && preview.costLimit != null &&
        preview.estimatedCost > preview.costLimit
    Text("Autorizar este pedido", style = MaterialTheme.typography.headlineMedium)
    Text("Pedido", style = MaterialTheme.typography.titleMedium)
    Text(preview.input.request)
    Text("Resumo do perfil que acompanhará o pedido", style = MaterialTheme.typography.titleMedium)
    Text(preview.input.summary.ifBlank { "Resumo vazio: nenhum dado do perfil será enviado." })
    Text("Contexto pontual", style = MaterialTheme.typography.titleMedium)
    Text(preview.input.context.ifBlank { "Nenhum contexto adicional será enviado." })
    Text("Foco: ${focusLabel(preview.input.focus)}")
    Text("Destino: OpenAI via seu acesso SIWC · GPT-6-Luna. Arquivos, trechos e histórico completo ficam fora deste envio.",
        style = MaterialTheme.typography.bodySmall)
    Text(preview.estimatedCost?.let { "Custo estimado deste pedido: US$ ${it.toPlainString()}" }
        ?: "Sem estimativa confiável de custo para este pedido. O uso pode consumir seu plano ou créditos conforme sua conta.",
        style = MaterialTheme.typography.titleMedium)
    Text(preview.costLimit?.let { "Limite configurado: US$ ${it.toPlainString()} por pedido." }
        ?: "Nenhum limite estimado configurado.")
    if (above) LabeledCheck("Confirmo o custo estimado acima do meu limite", confirmCost, !state.busy) { confirmCost = it }
    LabeledCheck("Autorizo este pedido e as consultas bibliográficas só com título e autoria", authorized, !state.busy) {
        authorized = it
    }
    Button(onClick = { model.send(confirmCost) }, enabled = !state.busy && authorized && (!above || confirmCost)) {
        Text("Enviar pedido autorizado")
    }
    OutlinedButton(onClick = model::editPreview, enabled = !state.busy) { Text("Corrigir pedido") }
    Text("A lista anterior permanece guardada se a geração falhar. Nenhuma vaga é preenchida com candidato sem confirmação.",
        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun LatestList(list: RecommendationList?, lastConfirmed: RecommendationList?,
    content: @Composable (RecommendationList) -> Unit) {
    if (list == null) return
    HorizontalDivider()
    Text("Lista mais recente", style = MaterialTheme.typography.titleLarge)
    Text(list.explanation)
    if (list.items.isEmpty()) {
        Text("Nenhuma obra entrou nesta lista.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (lastConfirmed != null && lastConfirmed.id != list.id) {
            HorizontalDivider()
            Text("Última lista com sugestões confirmadas", style = MaterialTheme.typography.titleMedium)
            Text(lastConfirmed.explanation)
            content(lastConfirmed)
        }
        return
    }
    content(list)
    Text("O catálogo confirma somente a correspondência de título e autoria. Sinopse e justificativa vêm do modelo e não foram verificadas pelo catálogo.",
        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
internal fun RecommendationItems(list: RecommendationList, actions: @Composable (ConfirmedRecommendation) -> Unit = {}) {
    list.items.forEach { item ->
        HorizontalDivider()
        Text(item.title, style = MaterialTheme.typography.titleLarge)
        Text(item.author, style = MaterialTheme.typography.titleMedium)
        Text(if (item.category == RecommendationCategory.CLOSE) "Próxima dos interesses" else "Ampliação de repertório",
            style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        Text(item.synopsis)
        Text("Por que foi sugerida", style = MaterialTheme.typography.labelLarge)
        Text(item.justification)
        Text("Idioma provável: ${languageLabel(item.languageHint)}. A conferência não confirma a edição, o ISBN, a paginação nem a disponibilidade.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        item.evidence.forEach { evidence ->
            Text("${evidence.sourceName} · ${evidence.identifier}", style = MaterialTheme.typography.labelLarge)
            Text("Correspondência: ${evidence.matchedTitle} — ${evidence.matchedAuthor}",
                style = MaterialTheme.typography.bodySmall)
            Text("Conferido em ${evidence.verifiedAt}", style = MaterialTheme.typography.bodySmall)
            Text(evidence.source, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
        }
        actions(item)
    }
}

@Composable
private fun LabeledCheck(label: String, checked: Boolean, enabled: Boolean, change: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Checkbox(checked, change, enabled = enabled, modifier = Modifier.semantics { contentDescription = label })
        Text(label, modifier = Modifier.weight(1f))
    }
}

internal fun focusLabel(focus: RecommendationFocus) = when (focus) {
    RecommendationFocus.BALANCED -> "Equilibrado"
    RecommendationFocus.CLOSER -> "Mais perto dos interesses"
    RecommendationFocus.MORE_VARIETY -> "Mais variedade"
}

private fun languageLabel(language: LanguageHint) = when (language) {
    LanguageHint.PT_BR -> "português do Brasil"
    LanguageHint.PT_PT -> "português de Portugal"
    LanguageHint.OTHER -> "outro idioma"
    LanguageHint.UNKNOWN -> "não indicado"
}
