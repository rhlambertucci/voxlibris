package br.com.voxlibris.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import br.com.voxlibris.profile.*

@Composable
fun ConversationScreen(state: ConversationState, model: ConversationViewModel) {
    val scroll = rememberScrollState()
    LaunchedEffect(state.draft != null, state.preview?.id, state.reviewDraft?.inference?.id, state.selectedId) { scroll.scrollTo(0) }
    Column(Modifier.fillMaxSize().verticalScroll(scroll).padding(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        if (state.busy) {
            LinearProgressIndicator(Modifier.fillMaxWidth())
            Text("Pedido em andamento. Aguarde; não será repetido automaticamente.")
        }
        state.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        state.message?.let { Text(it, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        when {
            state.loading -> CircularProgressIndicator(Modifier.semantics { contentDescription = "Abrindo conversas e análises" })
            state.reviewDraft != null -> InferenceEditor(state, model)
            state.preview != null -> SendPreview(state, model)
            state.draft != null -> RequestEditor(state, model)
            else -> {
                val conversation = state.workspace.conversations.firstOrNull { it.id == state.selectedId }
                if (conversation != null) ConversationDetails(conversation, state.busy, model)
                else ConversationOverview(state, model)
            }
        }
    }
    if (state.confirmDiscard) AlertDialog(onDismissRequest = { model.discard(false) },
        title = { Text("Descartar o rascunho?") },
        text = { Text("O texto ainda não confirmado será descartado. Nenhum novo pedido será enviado.") },
        confirmButton = { TextButton(onClick = { model.discard(true) }) { Text("Descartar rascunho") } },
        dismissButton = { TextButton(onClick = { model.discard(false) }) { Text("Continuar editando") } })
    if (state.deleteId != null) AlertDialog(onDismissRequest = { model.confirmDelete(null) },
        title = { Text("Apagar esta conversa?") },
        text = { Text("Apaga somente esta conversa local. Avaliações, análises e preferências incorporadas ou recusadas permanecem. Isso não apaga backups nem dados no provedor.") },
        confirmButton = { TextButton(onClick = model::delete, enabled = !state.busy) { Text("Apagar somente esta conversa") } },
        dismissButton = { TextButton(onClick = { model.confirmDelete(null) }) { Text("Manter conversa") } })
}

@Composable
private fun ConversationOverview(state: ConversationState, model: ConversationViewModel) {
    Text("No seu ritmo", style = MaterialTheme.typography.headlineMedium)
    Text("Conversar é opcional. Você pode pular perguntas, pausar e retomar sem alterar suas avaliações. Só uma nova solicitação gera análise.")
    Button(onClick = model::start, enabled = !state.busy) { Text("Nova conversa") }
    OutlinedButton(onClick = { model.editRequest(GenerationKind.ANALYSIS) }, enabled = !state.busy) { Text("Solicitar nova análise") }
    if (state.error != null) TextButton(onClick = model::reload, enabled = !state.busy) { Text("Tentar abrir novamente") }
    if (state.workspace.conversations.isEmpty()) Text("Nenhuma conversa guardada.", color = MaterialTheme.colorScheme.onSurfaceVariant)
    state.workspace.conversations.forEach { conversation ->
        HorizontalDivider()
        Text(conversation.title, style = MaterialTheme.typography.titleMedium)
        Text(if (conversation.paused) "Pausada · ${conversation.turns.size} mensagens suas" else "Ativa · ${conversation.turns.size} mensagens suas")
        OutlinedButton(onClick = { model.select(conversation.id) }, enabled = !state.busy) { Text("Abrir ${conversation.title}") }
    }
    HorizontalDivider()
    Text("Interpretações para revisar", style = MaterialTheme.typography.titleLarge)
    Text("O que você declara tem prioridade em cada campo. Aceitar uma interpretação não substitui sua declaração. Recusas são guardadas mesmo ao recomeçar o perfil.")
    val inferences = state.workspace.profile.inferences
    if (inferences.isEmpty()) Text("Nenhuma interpretação. Seu perfil pode continuar apenas com o que você declara.")
    inferences.sortedBy { it.state.ordinal }.forEach { inference ->
        Text(fieldLabel(inference.field), style = MaterialTheme.typography.titleMedium)
        Text(inference.text)
        Text(when (inference.state) {
            InferenceState.PROPOSED -> "Pendente de revisão"
            InferenceState.ACCEPTED -> "Inferida e aceita por você"
            InferenceState.REFUSED -> "Recusada por você"
        }, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text("Origem: ${inference.source}", style = MaterialTheme.typography.bodySmall)
        if (inference.text != inference.originalText) Text("Texto original: ${inference.originalText}", style = MaterialTheme.typography.bodySmall)
        if (inference.state != InferenceState.REFUSED) {
            if (inference.state == InferenceState.PROPOSED)
                Button(onClick = { model.review(inference, InferenceState.ACCEPTED) }, enabled = !state.busy,
                    modifier = Modifier.semantics { contentDescription = "Aceitar ${inference.text}" }) { Text("Aceitar interpretação") }
            OutlinedButton(onClick = { model.editInference(inference) }, enabled = !state.busy,
                modifier = Modifier.semantics { contentDescription = "Corrigir ${inference.text}" }) { Text("Corrigir antes de incorporar") }
            TextButton(onClick = { model.review(inference, InferenceState.REFUSED) }, enabled = !state.busy,
                modifier = Modifier.semantics { contentDescription = "Recusar ${inference.text}" }) { Text("Recusar interpretação") }
        }
        HorizontalDivider()
    }
    state.workspace.analyses.lastOrNull()?.let { analysis ->
        Text("Última análise", style = MaterialTheme.typography.titleLarge)
        Text(analysis.message)
        Text(if (state.workspace.analyses.size == 1) "Primeira análise: propostas iniciais" else "Mudanças desde a análise anterior",
            style = MaterialTheme.typography.titleMedium)
        if (analysis.added.isEmpty() && analysis.removed.isEmpty()) Text("Nenhuma mudança nas interpretações propostas.")
        analysis.added.forEach { Text("Nova proposta · ${fieldLabel(it.field)}: ${it.text}") }
        analysis.removed.forEach { Text("Deixou de ser proposta · ${fieldLabel(it.field)}: ${it.text}") }
        Text("Essas diferenças não apagam preferências aceitas nem incorporam propostas automaticamente.", style = MaterialTheme.typography.bodySmall)
        state.workspace.analyses.dropLast(1).lastOrNull()?.let { previous ->
            Text("Análise anterior", style = MaterialTheme.typography.titleMedium)
            Text(previous.message)
        }
        HorizontalDivider()
    }
    Text("Custo por pedido", style = MaterialTheme.typography.titleLarge)
    Text("Configure um limite de custo estimado em dólares (US$) por pedido. Valores acima dele exigem confirmação adicional. Sem estimativa confiável, o envio avisa explicitamente.")
    OutlinedTextField(value = state.costDraft, onValueChange = model::changeCost, label = { Text("Limite estimado por pedido (US$)") },
        modifier = Modifier.fillMaxWidth(), enabled = !state.busy, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
    Text("Vazio remove o limite. Zero é válido. Não é um teto mensal.", style = MaterialTheme.typography.bodySmall)
    OutlinedButton(onClick = model::saveCost, enabled = !state.busy) { Text("Salvar limite de custo") }
}

@Composable
private fun ConversationDetails(conversation: ProfileConversation, busy: Boolean, model: ConversationViewModel) {
    Text(conversation.title, style = MaterialTheme.typography.headlineMedium)
    Text(if (conversation.paused) "Conversa pausada. Retome quando quiser." else "Não é necessário responder a todas as perguntas.")
    conversation.turns.forEach { turn ->
        Text("Você", style = MaterialTheme.typography.titleMedium)
        Text(turn.request)
        Text("IA · resposta para sua revisão", style = MaterialTheme.typography.titleMedium)
        Text(turn.response)
        if (turn.skipped) Text("Pergunta pulada por você", color = MaterialTheme.colorScheme.onSurfaceVariant)
        HorizontalDivider()
    }
    if (!conversation.paused) {
        Button(onClick = { model.editRequest(GenerationKind.CONVERSATION, conversation.id) }, enabled = !busy) { Text("Escrever pedido") }
        if (conversation.turns.lastOrNull()?.skipped == false)
            OutlinedButton(onClick = { model.skip(conversation.id) }, enabled = !busy) { Text("Pular pergunta") }
    }
    OutlinedButton(onClick = { model.pause(conversation.id, !conversation.paused) }, enabled = !busy) {
        Text(if (conversation.paused) "Retomar conversa" else "Pausar conversa")
    }
    TextButton(onClick = { model.confirmDelete(conversation.id) }, enabled = !busy) { Text("Apagar conversa") }
}

@Composable
private fun RequestEditor(state: ConversationState, model: ConversationViewModel) {
    val draft = state.draft ?: return
    Text(if (draft.kind == GenerationKind.ANALYSIS) "Preparar análise" else "Seu próximo pedido", style = MaterialTheme.typography.headlineMedium)
    Text("Revise apenas o pedido atual e um resumo mínimo. A conversa local não acompanha o envio. Não inclua arquivos, trechos ou histórico completo.")
    OutlinedTextField(value = draft.request, onValueChange = { model.changeRequest(request = it) }, label = { Text("Pedido corrente") },
        modifier = Modifier.fillMaxWidth(), minLines = 3, enabled = !state.busy, isError = draft.request.length > 8_000)
    OutlinedTextField(value = draft.summary, onValueChange = { model.changeRequest(summary = it) }, label = { Text("Resumo mínimo revisável") },
        modifier = Modifier.fillMaxWidth(), minLines = 4, enabled = !state.busy, isError = draft.summary.length > 8_000)
    Text("Você pode corrigir ou apagar o resumo sugerido. Até 8.000 caracteres em cada campo. Rascunho mantido em rotação; não garantido após encerrar o app.", style = MaterialTheme.typography.bodySmall)
    Button(onClick = model::prepare, enabled = !state.busy && draft.request.isNotBlank() && draft.request.length <= 8_000 && draft.summary.length <= 8_000) { Text("Revisar envio") }
    TextButton(onClick = model::back, enabled = !state.busy) { Text("Cancelar pedido") }
}

@Composable
private fun SendPreview(state: ConversationState, model: ConversationViewModel) {
    val preview = state.preview ?: return
    var authorized by remember(preview.id) { mutableStateOf(false) }
    var confirmCost by remember(preview.id) { mutableStateOf(false) }
    val above = preview.estimatedCost != null && preview.costLimit != null && preview.estimatedCost > preview.costLimit
    Text("Autorizar este envio", style = MaterialTheme.typography.headlineMedium)
    Text("Destino: OpenAI via seu acesso SIWC · GPT-6-Luna", style = MaterialTheme.typography.titleMedium)
    Text("Pedido corrente", style = MaterialTheme.typography.titleMedium)
    Text(preview.input.request)
    Text("Resumo mínimo autorizado", style = MaterialTheme.typography.titleMedium)
    Text(preview.input.summary.ifBlank { "Resumo vazio: nenhum resumo pessoal será enviado." })
    Text("Somente esses dois textos e a finalidade do pedido acompanham as instruções fixas do aplicativo. EPUB/PDF, trechos, histórico e conversa local não são anexados.")
    Text("Não há garantia demonstrada de retenção zero, ausência de treinamento ou exclusão remota. Apagar esta conversa ou revogar acesso não apaga dados já enviados ao provedor.")
    Text(preview.estimatedCost?.let { "Custo estimado deste pedido: US$ ${it.toPlainString()}" }
        ?: "Sem estimativa confiável de custo para este pedido. O uso pode consumir seu plano ou créditos para apps conforme sua conta.",
        style = MaterialTheme.typography.titleMedium)
    Text(preview.costLimit?.let { "Limite configurado: US$ ${it.toPlainString()} por pedido." } ?: "Nenhum limite estimado configurado.")
    if (above) LabeledCheck("Confirmo o custo estimado acima do meu limite", confirmCost, !state.busy) { confirmCost = it }
    LabeledCheck(if (preview.estimatedCost == null) "Autorizo estes textos e o envio sem estimativa confiável de custo" else "Autorizo o envio destes textos", authorized, !state.busy) { authorized = it }
    Button(onClick = { model.send(confirmCost) }, enabled = !state.busy && authorized && (!above || confirmCost)) { Text("Enviar pedido autorizado") }
    OutlinedButton(onClick = model::editPreview, enabled = !state.busy) { Text("Editar pedido e resumo") }
    TextButton(onClick = model::back, enabled = !state.busy) { Text("Cancelar envio") }
}

@Composable
private fun LabeledCheck(label: String, checked: Boolean, enabled: Boolean, change: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Checkbox(checked, change, enabled = enabled, modifier = Modifier.semantics { contentDescription = label })
        Text(label, modifier = Modifier.weight(1f))
    }
}

@Composable
private fun InferenceEditor(state: ConversationState, model: ConversationViewModel) {
    val draft = state.reviewDraft ?: return
    Text("Corrigir interpretação", style = MaterialTheme.typography.headlineMedium)
    Text("${fieldLabel(draft.inference.field)} · ${draft.inference.source}")
    Text("Original: ${draft.inference.originalText}")
    OutlinedTextField(value = draft.text, onValueChange = model::changeInference, label = { Text("Interpretação corrigida") },
        modifier = Modifier.fillMaxWidth(), minLines = 3, enabled = !state.busy)
    Button(onClick = { model.review(draft.inference, InferenceState.ACCEPTED, draft.text) }, enabled = !state.busy && draft.text.isNotBlank() && draft.text.length <= 4_000) { Text("Aceitar interpretação corrigida") }
    TextButton(onClick = model::back, enabled = !state.busy) { Text("Cancelar correção") }
}

private fun fieldLabel(field: ProfileField) = when (field) {
    ProfileField.INTERESTS -> "Interesses"
    ProfileField.THEMES -> "Temas procurados ou evitados"
    ProfileField.REFERENCES -> "Livros e autores de referência"
}
