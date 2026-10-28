package br.com.voxlibris.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import br.com.voxlibris.profile.*

@Composable
fun ProfileScreen(state: CatalogState, model: CatalogViewModel, onConversations: () -> Unit = {}, access: @Composable () -> Unit = {}) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp)) {
        Text("Seu perfil de leitura", style = MaterialTheme.typography.headlineMedium)
        Text("Conte o que gosta de ler, no seu ritmo. Sem login, histórico ou questionário obrigatório.")
        Text("Declarado por você", style = MaterialTheme.typography.titleLarge)
        val declared = state.profile.declared
        ProfileText("Interesses", declared.interests)
        ProfileText("Temas procurados ou evitados", declared.themes)
        ProfileText("Livros e autores de referência", declared.references)
        Button(onClick = model::editProfile, enabled = !state.busy) { Text("Editar interesses") }
        Text("O que você declara tem prioridade sobre interpretações. Editar ou salvar não inicia consultas.",
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        state.profile.inferences.groupBy { it.state }.forEach { (status, entries) ->
            HorizontalDivider()
            Text(when (status) {
                InferenceState.PROPOSED -> "Interpretações pendentes"
                InferenceState.ACCEPTED -> "Preferências inferidas e aceitas"
                InferenceState.REFUSED -> "Interpretações recusadas"
            }, style = MaterialTheme.typography.titleLarge)
            entries.forEach { inference ->
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(inference.text)
                    Text("Origem: ${inference.source}", style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        OutlinedButton(onClick = onConversations, enabled = !state.busy) { Text("Conversas e interpretações da IA") }
        OutlinedButton(onClick = { model.confirmRestartProfile(true) }, enabled = !state.busy) { Text("Recomeçar perfil") }
        HorizontalDivider()
        access()
        HorizontalDivider()
        OutlinedButton(onClick = model::openStorage, enabled = !state.busy) { Text("Armazenamento") }
        Text("Aparência", style = MaterialTheme.typography.titleLarge)
        Column(Modifier.selectableGroup()) {
            listOf("Papel" to false, "Noturno" to true).forEach { (label, night) ->
                Row(Modifier.fillMaxWidth().heightIn(min = 56.dp)
                    .selectable(selected = state.night == night, enabled = !state.busy, role = Role.RadioButton,
                        onClick = { model.theme(night) }), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    RadioButton(selected = state.night == night, onClick = null, enabled = !state.busy)
                    Text(label)
                }
            }
        }
    }
}

@Composable
private fun ProfileText(label: String, text: String) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(label, style = MaterialTheme.typography.titleMedium)
        Text(text.ifBlank { "Não informado" }, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
fun ProfileForm(state: CatalogState, model: CatalogViewModel) {
    val draft = state.profileDraft ?: return
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text("Declarado por você", style = MaterialTheme.typography.titleLarge)
        Text("Todos os campos são opcionais. Escreva livremente; salvar guarda seu perfil global apenas neste aparelho.")
        ProfileField("Interesses (opcional)", draft.interests, state.busy) { model.changeProfile(draft.copy(interests = it)) }
        ProfileField("Temas procurados ou evitados (opcional)", draft.themes, state.busy) { model.changeProfile(draft.copy(themes = it)) }
        ProfileField("Livros e autores de referência (opcional)", draft.references, state.busy) { model.changeProfile(draft.copy(references = it)) }
        Button(onClick = model::saveProfile, enabled = !state.busy) { Text("Salvar perfil") }
        TextButton(onClick = model::back, enabled = !state.busy) { Text("Cancelar edição do perfil") }
    }
}

@Composable
fun ContextForm(state: CatalogState, model: CatalogViewModel) {
    val draft = state.contextDraft ?: return
    val title = when (val scope = draft.scope) {
        ContextScope.Request -> "Contexto do próximo pedido"
        is ContextScope.Library -> "Contexto de ${state.libraries.firstOrNull { it.id == scope.id }?.name.orEmpty()}"
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text(title, style = MaterialTheme.typography.headlineMedium)
        Text("Este texto vale apenas para este contexto. Não será incorporado ao seu perfil global. Salvar não inicia consultas nem envia dados.")
        ProfileField("Contexto pontual (opcional)", draft.text, state.busy, model::changeContext)
        Text("Apague o texto e salve para remover o contexto.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        Button(onClick = model::saveContext, enabled = !state.busy) { Text("Salvar contexto") }
        TextButton(onClick = model::back, enabled = !state.busy) { Text("Cancelar edição do contexto") }
    }
}

@Composable
private fun ProfileField(label: String, text: String, busy: Boolean, change: (String) -> Unit) {
    OutlinedTextField(value = text, onValueChange = change, label = { Text(label) },
        modifier = Modifier.fillMaxWidth(), minLines = 3, enabled = !busy)
}
