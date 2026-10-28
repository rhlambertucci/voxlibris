package br.com.voxlibris.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import br.com.voxlibris.reader.*

@Composable
internal fun PreparationControls(state: PreparationState, session: SilentSession,
    prepare: (PreparationSelection) -> Unit, resume: (String) -> Unit, cancel: () -> Unit, play: () -> Unit,
    error: String? = null) {
    var expanded by remember { mutableStateOf(false) }
    val jobs = state.jobs.filter { it.bookId == session.document.bookId }
    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), horizontalArrangement = Arrangement.SpaceBetween) {
        TextButton(onClick = { expanded = true }) { Text(if (state.running) "Preparo em andamento…" else "Preparar áudio") }
        TextButton(onClick = play, enabled = !state.running) { Text("Ouvir preparado") }
    }
    if (expanded) AlertDialog(onDismissRequest = { expanded = false }, title = { Text("Preparar áudio offline") },
        text = { Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Escolha quanto preparar. Você pode enfileirar partes e retomar depois. Ao sair desta tela, o preparo pausa e conserva os segmentos confirmados. Para ouvir, o preparo será pausado e o motor de voz liberado.")
            state.message?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            FlowRow {
                listOf(5, 15, 30).forEach { minutes -> TextButton(onClick = { prepare(PreparationSelection.Minutes(minutes)) }) { Text("$minutes minutos") } }
                TextButton(onClick = { prepare(PreparationSelection.Chapter(session.point.source)) }) {
                    Text(if (session.content.pdf != null) "Página atual" else "Capítulo atual")
                }
                TextButton(onClick = { prepare(PreparationSelection.Book) }) { Text("Livro inteiro") }
            }
            if (state.running) TextButton(onClick = cancel) { Text("Cancelar preparo e guardar progresso") }
            jobs.forEach { job ->
                HorizontalDivider()
                Text("${job.label} · ${job.voice.label}", style = MaterialTheme.typography.titleSmall)
                val duration = "${job.durationMs / 60000} min ${(job.durationMs / 1000) % 60} s de áudio base"
                val progress = job.nextIndex - job.startIndex
                val status = when (job.status) {
                    PreparationStatus.QUEUED -> "Na fila"
                    PreparationStatus.RUNNING -> "Preparando"
                    PreparationStatus.PAUSED -> "Pausado"
                    PreparationStatus.FAILED -> "Interrompido"
                    PreparationStatus.COMPLETE -> "Pronto"
                }
                Text("$status · $progress segmentos confirmados · $duration", style = MaterialTheme.typography.bodySmall)
                if (job.limitMs == 0L) LinearProgressIndicator(progress = {
                    progress.toFloat() / (job.endIndex - job.startIndex).coerceAtLeast(1)
                }, modifier = Modifier.fillMaxWidth())
                else Text("Meta: ${job.limitMs / 60000} min, limitada ao texto restante e arredondada por sentença.", style = MaterialTheme.typography.bodySmall)
                Text("Tempo de preparo confirmado: ${job.elapsedMs / 1000} s", style = MaterialTheme.typography.bodySmall)
                job.message?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                if (job.status == PreparationStatus.PAUSED || job.status == PreparationStatus.FAILED)
                    TextButton(onClick = { resume(job.id) }) { Text("Retomar preparo") }
            }
        } }, confirmButton = { TextButton(onClick = { expanded = false }) { Text("Voltar ao texto") } })
}
