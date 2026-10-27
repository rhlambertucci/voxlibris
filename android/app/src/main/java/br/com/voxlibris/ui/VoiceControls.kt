package br.com.voxlibris.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import br.com.voxlibris.data.SherpaVoiceSamples
import br.com.voxlibris.voice.LocalVoice
import java.util.Locale

@Composable
fun VoiceControls(model: VoiceViewModel = viewModel()) {
    val state by model.state.collectAsStateWithLifecycle()
    val sample by model.sample.collectAsStateWithLifecycle()
    var notices by rememberSaveable { mutableStateOf(false) }
    LifecycleResumeEffect(model) {
        model.reload()
        onPauseOrDispose { model.leave() }
    }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Vozes offline", style = MaterialTheme.typography.titleLarge)
        Text(if (state.available) "Recursos disponíveis neste aparelho" else "Recursos ausentes ou precisam de reparo",
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
        Text("Uma instalação para Alex, Santa e Dora. Depois de obter os recursos, ouça as amostras sem internet ou conta de IA.")
        Column(Modifier.selectableGroup()) {
            LocalVoice.entries.forEach { voice ->
                Row(Modifier.fillMaxWidth().heightIn(min = 64.dp).selectable(
                    selected = state.selected == voice, enabled = !state.busy && !sample.generating,
                    role = Role.RadioButton, onClick = { model.select(voice) }),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    RadioButton(selected = state.selected == voice, onClick = null, enabled = !state.busy && !sample.generating)
                    Column {
                        Text(voice.label, style = MaterialTheme.typography.titleMedium)
                        Text(voice.role, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
        if (state.busy) {
            if (state.total > 0 && state.received < state.total) {
                LinearProgressIndicator(progress = { state.received.toFloat() / state.total }, modifier = Modifier.fillMaxWidth())
                Text("Obtendo vozes: ${megabytes(state.received)} de ${megabytes(state.total)}")
            } else {
                LinearProgressIndicator(Modifier.fillMaxWidth())
                Text("Verificando e preparando recursos…")
            }
            TextButton(onClick = model::cancel) { Text("Cancelar obtenção ou verificação") }
        } else if (!state.available) {
            Button(onClick = model::install, enabled = !sample.generating) { Text("Obter vozes (350 MB)") }
            Text("Use uma conexão estável e mantenha esta tela aberta. Reserve cerca de 800 MB durante a instalação. Ao sair ou interromper, tente obter novamente.",
                style = MaterialTheme.typography.bodySmall)
        } else {
            OutlinedButton(onClick = model::reload, enabled = !sample.generating && !sample.playing) { Text("Verificar recursos") }
        }
        state.message?.let { Text(it, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, color = MaterialTheme.colorScheme.error) }
        Text("Amostra de ${state.selected.label}", style = MaterialTheme.typography.titleMedium)
        Text(SherpaVoiceSamples.TEXT)
        if (sample.generating) {
            LinearProgressIndicator(Modifier.fillMaxWidth())
            Text("Gerando amostra neste aparelho…")
            TextButton(onClick = model::leave) { Text("Cancelar amostra") }
        } else if (sample.playing) {
            Button(onClick = model::stopPlayback) { Text("Parar amostra") }
        } else {
            OutlinedButton(onClick = model::audition, enabled = state.available && !state.busy) { Text("Ouvir ${state.selected.label}") }
        }
        sample.message?.let { Text(it, Modifier.semantics { liveRegion = LiveRegionMode.Polite }) }
        Text("Recursos: ${megabytes(state.installedBytes)} · Temporários: ${megabytes(state.temporaryBytes)} · Amostras: ${megabytes(sample.bytes)}",
            style = MaterialTheme.typography.bodySmall)
        Text("A amostra usa somente o texto acima. Pronúncia e conforto variam: escute cada voz; a escolha de Alex não aprova automaticamente Santa ou Dora.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        TextButton(onClick = { notices = true }) { Text("Sobre as vozes e licenças") }
    }
    if (notices) VoiceNotices { notices = false }
}

private fun megabytes(bytes: Long) = String.format(Locale.forLanguageTag("pt-BR"), "%.1f MB", bytes / 1_000_000.0)

@Composable
private fun VoiceNotices(close: () -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    var license by remember { mutableStateOf<String?>(null) }
    AlertDialog(onDismissRequest = close, title = { Text("Vozes locais e condições de uso") }, text = {
        Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Kokoro 82M v1.0, Sherpa-ONNX 1.12.32. Vozes brasileiras pm_alex, pm_santa e pf_dora, com os mesmos pesos. Síntese no aparelho; a obtenção consulta o GitHub e sua infraestrutura de downloads.")
            Text("Kokoro e Sherpa-ONNX: Apache-2.0. ONNX Runtime: MIT. O motor inclui eSpeak NG (GPL-3.0) e outros componentes; a distribuição deve cumprir também essas condições e disponibilizar o código-fonte correspondente.")
            listOf("Avisos e fontes" to "NOTICE.txt", "Apache-2.0" to "APACHE-2.0.txt", "GPL-3.0" to "GPL-3.0.txt", "ONNX Runtime" to "ONNXRUNTIME-LICENSE.txt").forEach { (label, file) ->
                TextButton(onClick = { license = context.assets.open("voice-notices/$file").bufferedReader().use { it.readText() } }) { Text(label) }
            }
            license?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
        }
    }, confirmButton = { TextButton(onClick = close) { Text("Fechar") } })
}

