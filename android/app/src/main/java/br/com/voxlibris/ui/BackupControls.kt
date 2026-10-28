package br.com.voxlibris.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch

@Composable
fun BackupControls(model: BackupViewModel) {
    val state by model.state.collectAsStateWithLifecycle()
    var password by remember { mutableStateOf("") }
    var confirmation by remember { mutableStateOf("") }
    var documents by remember { mutableStateOf(true) }
    var mismatch by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val lifecycle = LocalLifecycleOwner.current
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { model.destination(it) }
    LaunchedEffect(model) { model.observeChanges() }
    DisposableEffect(lifecycle, model) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) scope.launch { model.refresh() }
        }
        lifecycle.lifecycle.addObserver(observer)
        onDispose { lifecycle.lifecycle.removeObserver(observer) }
    }
    val enabled = !state.busy && !state.choosingDestination
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Backup com senha", style = MaterialTheme.typography.titleLarge)
        Text(when (state.pending) {
            true -> "Há alterações ainda não exportadas."
            false -> "Os registros atuais foram exportados. Guarde a cópia e sua senha em local seguro."
            null -> "Ainda não foi possível verificar alterações não exportadas."
        })
        Text("Inclui livros e metadados, bibliotecas, avaliações, leituras, perfil e recusas, conversas, listas, configurações e pontos de leitura. " +
            "EPUB/PDF são incluídos por padrão. Credenciais, vozes/modelos e áudio preparado ficam de fora.")
        Row {
            Checkbox(checked = documents, onCheckedChange = { documents = it }, enabled = enabled)
            Text("Incluir documentos EPUB/PDF")
        }
        if (!documents) Text("Cópia menor, sem documentos: em outro aparelho, reimporte os mesmos arquivos para retomar a leitura.")
        Text("Não há recuperação se você esquecer a senha. Um backup no mesmo aparelho não protege contra a perda dele.")
        OutlinedTextField(value = password, onValueChange = { password = it; mismatch = false },
            label = { Text("Senha do backup (mínimo 8 caracteres)") }, visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false),
            singleLine = true, enabled = enabled, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(value = confirmation, onValueChange = { confirmation = it; mismatch = false },
            label = { Text("Confirme a senha do backup") }, visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false),
            singleLine = true, enabled = enabled, modifier = Modifier.fillMaxWidth())
        if (mismatch) Text("As senhas não coincidem.", color = MaterialTheme.colorScheme.error)
        Button(enabled = enabled, onClick = {
            if (password != confirmation) mismatch = true
            else {
                val secret = password.toCharArray()
                password = ""
                confirmation = ""
                if (model.chooseDestination(secret, documents)) {
                    try { launcher.launch("VoxLibris-${System.currentTimeMillis()}.vxlbackup") }
                    catch (_: Exception) { model.destination(null) }
                }
            }
        }) { Text("Escolher destino e exportar backup") }
        if (state.busy) {
            LinearProgressIndicator(Modifier.fillMaxWidth())
            TextButton(onClick = model::cancel) { Text("Cancelar exportação") }
        }
        state.message?.let { Text(it) }
    }
}
