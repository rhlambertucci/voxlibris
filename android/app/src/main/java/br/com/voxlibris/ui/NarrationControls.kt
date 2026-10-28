package br.com.voxlibris.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import br.com.voxlibris.reader.NarrationState
import br.com.voxlibris.voice.LocalVoice

@Composable
internal fun NarrationControls(state: NarrationState, voice: LocalVoice,
    play: (Float) -> Unit, pause: () -> Unit, restart: () -> Unit, prepared: (Float?) -> Unit,
    format: String = "EPUB") {
    var speeds by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Button(onClick = { if (state.active) pause() else if (state.prepared) prepared(state.speed) else play(state.speed) }, enabled = !state.stopping) {
                Text(if (state.stopping) "Parando…" else if (state.preparing) "Cancelar início" else if (state.active) "Pausar" else "Ouvir $format")
            }
            Box {
                TextButton(onClick = { speeds = true }, enabled = !state.stopping) {
                    Text("${voice.label} · ${state.speed.toString().replace('.', ',')}×")
                }
                DropdownMenu(expanded = speeds, onDismissRequest = { speeds = false }) {
                    val lowSpeedMode = if (state.prepared && state.active) "preparado" else "imediato"
                    listOf(0.9f to "0,9× · $lowSpeedMode", 1.0f to "1,0× · $lowSpeedMode",
                        1.15f to "1,15× · preparado", 1.5f to "1,5× · preparado",
                        2.0f to "2,0× · preparado").forEach { (speed, label) ->
                        DropdownMenuItem(text = { Text(label) }, onClick = {
                            speeds = false
                            if (state.prepared && state.active || speed > 1.0f) prepared(speed) else play(speed)
                        })
                    }
                }
            }
        }
        if (state.preparing) Text(if (state.prepared) "Abrindo áudio preparado…" else "Gerando áudio neste aparelho…", style = MaterialTheme.typography.bodySmall)
        if (state.prepared) Text("Áudio preparado · velocidade aplicada na reprodução", style = MaterialTheme.typography.bodySmall)
        if (!state.active && state.point != null) Text("Leitura visual · ponto de áudio preservado", style = MaterialTheme.typography.bodySmall)
        state.message?.let { Text(it, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(vertical = 4.dp)) }
        if (state.restartRequired) TextButton(onClick = restart) { Text("Recomeçar esta sentença") }
    }
}
