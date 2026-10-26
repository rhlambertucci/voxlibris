package br.com.voxlibris.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import br.com.voxlibris.catalog.*
import java.time.format.DateTimeFormatter
import java.time.format.ResolverStyle

internal val ReadingDateFormat: DateTimeFormatter = DateTimeFormatter.ofPattern("dd/MM/uuuu").withResolverStyle(ResolverStyle.STRICT)

enum class ReadingEditMode { STATUS, EXTERNAL, CORRECTION, REREAD }
data class ReadingDraft(
    val mode: ReadingEditMode,
    val recordId: String? = null,
    val status: ReadingStatus = ReadingStatus.WANT_TO_READ,
    val startedOn: String = "",
    val finishedOn: String = "",
)

internal val ReadingStatus.label: String get() = when (this) {
    ReadingStatus.WANT_TO_READ -> "Quero ler"
    ReadingStatus.READING -> "Lendo"
    ReadingStatus.PAUSED -> "Pausado"
    ReadingStatus.COMPLETED -> "Concluído"
    ReadingStatus.ABANDONED -> "Abandonado"
}

@Composable
internal fun BookReadings(state: CatalogState, model: CatalogViewModel) {
    Text("Leituras", style = MaterialTheme.typography.titleLarge)
    Text("Situação: ${state.readingHistory.status.label}", style = MaterialTheme.typography.titleMedium)
    val draft = state.readingDraft
    if (draft == null) {
        val enabled = !state.busy && state.membershipDraft == null && state.ratingDraft == null
        OutlinedButton(onClick = { model.editReading(ReadingEditMode.STATUS) }, enabled = enabled) { Text("Alterar situação") }
        OutlinedButton(onClick = { model.editReading(ReadingEditMode.EXTERNAL) }, enabled = enabled) { Text("Registrar leitura externa") }
        if (state.readingHistory.records.lastOrNull()?.status in setOf(ReadingStatus.COMPLETED, ReadingStatus.ABANDONED))
            OutlinedButton(onClick = { model.editReading(ReadingEditMode.REREAD) }, enabled = enabled) { Text("Iniciar releitura") }
    } else {
        Text(when (draft.mode) {
            ReadingEditMode.STATUS -> "Escolha a situação e confirme para salvar."
            ReadingEditMode.EXTERNAL -> "Registre uma leitura feita fora do aplicativo. Um novo registro será acrescentado e definirá a situação atual."
            ReadingEditMode.CORRECTION -> "Corrija este registro. Editar uma leitura anterior preserva a situação da leitura mais recente."
            ReadingEditMode.REREAD -> "Iniciar uma nova leitura? O histórico anterior e os dados atuais do livro serão preservados. As datas ficarão em branco até você informá-las."
        })
        if (draft.mode != ReadingEditMode.REREAD) {
            Column(Modifier.selectableGroup()) {
                ReadingStatus.entries.forEach { status ->
                    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp)
                        .selectable(selected = draft.status == status, enabled = !state.busy, role = Role.RadioButton,
                            onClick = { model.changeReading(draft.copy(status = status)) }), verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = draft.status == status, onClick = null, enabled = !state.busy)
                        Text(status.label, Modifier.padding(vertical = 8.dp))
                    }
                }
            }
        }
        if (draft.mode in setOf(ReadingEditMode.EXTERNAL, ReadingEditMode.CORRECTION)) {
            Text("Datas opcionais. Deixe em branco quando não souber; nenhuma data será presumida.")
            OutlinedTextField(value = draft.startedOn, onValueChange = { model.changeReading(draft.copy(startedOn = it)) },
                label = { Text("Início (opcional)") }, placeholder = { Text("dd/mm/aaaa") }, singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii, imeAction = ImeAction.Done), enabled = !state.busy, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(value = draft.finishedOn, onValueChange = { model.changeReading(draft.copy(finishedOn = it)) },
                label = { Text("Término (opcional)") }, placeholder = { Text("dd/mm/aaaa") }, singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii, imeAction = ImeAction.Done), enabled = !state.busy, modifier = Modifier.fillMaxWidth())
        }
        Button(onClick = model::saveReading, enabled = !state.busy) { Text("Confirmar leitura") }
        TextButton(onClick = model::cancelReading, enabled = !state.busy) { Text("Cancelar leitura") }
    }
    Text("Histórico de leituras", style = MaterialTheme.typography.titleMedium)
    if (state.readingHistory.records.isEmpty()) Text("Nenhuma leitura registrada. Abrir um arquivo ou chegar ao fim não altera sua situação sem confirmação.")
    state.readingHistory.records.asReversed().forEach { record ->
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Leitura ${record.number} · ${record.status.label}")
            Text("Início: ${record.startedOn?.format(ReadingDateFormat) ?: "não informado"} · Término: ${record.finishedOn?.format(ReadingDateFormat) ?: "não informado"}",
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            TextButton(onClick = { model.editReading(ReadingEditMode.CORRECTION, record) },
                enabled = !state.busy && draft == null && state.membershipDraft == null && state.ratingDraft == null) { Text("Editar leitura ${record.number}") }
        }
    }
}
