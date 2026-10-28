package br.com.voxlibris.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle

@Composable
fun RestoreControls(model: RestoreViewModel) {
    val state by model.state.collectAsStateWithLifecycle()
    var password by remember { mutableStateOf("") }
    var selected by remember { mutableStateOf<android.net.Uri?>(null) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { selected = it }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Restaurar backup", style = MaterialTheme.typography.titleLarge)
        Text("A restauração substitui todos os registros, sem fusão. Primeiro validaremos o conteúdo; nada será substituído sem sua confirmação.")
        Text("Formato 1, dados compatíveis com esta versão e arquivo de até 128 MiB. Para cópias maiores, exporte sem documentos e reimporte os arquivos depois.")
        Text("No mesmo aparelho, credenciais, vozes e arquivos locais são preservados. Em aparelho novo, será necessário autenticar e instalar vozes novamente. Áudio preparado não é restaurado.")
        Button(enabled = !state.busy, onClick = { launcher.launch(arrayOf("*/*")) }) { Text("Escolher backup para inspecionar") }
        TextButton(enabled = !state.busy, onClick = model::inspectPrevious) { Text("Inspecionar cópia anterior deste aparelho") }
        if (selected != null) Text("Backup selecionado para leitura; o arquivo original não será alterado.")
        OutlinedTextField(value = password, onValueChange = { password = it },
            label = { Text("Senha para restaurar") }, visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false),
            singleLine = true, enabled = !state.busy, modifier = Modifier.fillMaxWidth())
        Button(enabled = selected != null && password.isNotEmpty() && !state.busy, onClick = {
            val secret = password.toCharArray()
            password = ""
            model.inspect(selected, secret)
        }) { Text("Inspecionar backup sem substituir") }
        if (state.busy) {
            LinearProgressIndicator(Modifier.fillMaxWidth())
            Text(if (state.applying) "Preservando cópia atual e substituindo em transação. Aguarde." else "Validando backup…")
            if (!state.applying) TextButton(onClick = model::discard) { Text("Cancelar inspeção") }
        }
        state.message?.let { Text(it) }
    }
    state.inspection?.let { preview ->
        if (!state.applying) AlertDialog(onDismissRequest = model::discard,
            title = { Text("Confirmar substituição do acervo?") },
            text = { Text("Backup validado: ${preview.summary.books} livro(s), ${preview.summary.documents} documento(s) disponíveis e " +
                "${preview.summary.missingDocuments} ausente(s). Inclui coleções, avaliações, histórico, perfil, conversas, listas, configurações e pontos. " +
                "Os registros atuais serão substituídos, sem fusão. Uma cópia anterior será preservada. " +
                "Documentos ausentes precisam ser reimportados pelo Acervo. Autentique o provedor e instale vozes em Perfil, se necessário.") },
            confirmButton = { Button(onClick = model::confirm) { Text("Substituir todos os registros") } },
            dismissButton = { TextButton(onClick = model::discard) { Text("Manter dados atuais") } })
    }
    if (state.applying) AlertDialog(onDismissRequest = {},
        title = { Text("Restaurando com proteção dos dados") },
        text = { Column {
            LinearProgressIndicator(Modifier.fillMaxWidth())
            Text("Aguarde a conclusão da cópia preventiva e da substituição. Não feche o aplicativo.")
        } }, confirmButton = {})
}
