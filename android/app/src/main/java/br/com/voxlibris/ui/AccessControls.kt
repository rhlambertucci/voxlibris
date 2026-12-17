package br.com.voxlibris.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import br.com.voxlibris.R
import br.com.voxlibris.access.AccessState
import br.com.voxlibris.access.AccessStatus
import br.com.voxlibris.access.AiProvider
import br.com.voxlibris.access.GeminiAccessState
import br.com.voxlibris.access.GeminiAccessStatus
import br.com.voxlibris.access.GeminiModel

/** A section of the existing Profile screen; access operations never lock local navigation. */
@Composable
fun AccessControls(model: AccessViewModel, openUrl: ((String) -> Unit)? = null) {
    val state by model.state.collectAsStateWithLifecycle()
    val geminiState by model.geminiState.collectAsStateWithLifecycle()
    val activeProvider by model.activeProvider.collectAsStateWithLifecycle()
    val browserUnavailable by model.browserUnavailable.collectAsStateWithLifecycle()
    val context = LocalContext.current
    LifecycleResumeEffect(model) {
        model.reload() // local expiry and protected storage only; no provider probe
        onPauseOrDispose { }
    }
    fun open(url: String) {
        if (openUrl != null) openUrl(url) else context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
    }
    val anyBusy = state.busy || geminiState.busy
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Conexão para IA", style = MaterialTheme.typography.titleLarge)
        Text("Provedor ativo para funções online", style = MaterialTheme.typography.titleMedium)
        Column(Modifier.selectableGroup()) {
            listOf(
                AiProvider.CHATGPT to "ChatGPT (SIWC)",
                AiProvider.GEMINI to "Google Gemini (AI Studio)",
            ).forEach { (provider, label) ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 56.dp)
                        .selectable(
                            selected = activeProvider == provider,
                            enabled = !anyBusy,
                            role = Role.RadioButton,
                            onClick = { model.selectProvider(provider) },
                        ),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    RadioButton(selected = activeProvider == provider, onClick = null, enabled = !anyBusy)
                    Text(label)
                }
            }
        }
        Text(
            "As funções online usam somente o provedor selecionado acima, sem troca automática em caso de falha ou limite.",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        HorizontalDivider()
        when (activeProvider) {
            AiProvider.CHATGPT -> ChatGptAccessSection(state, browserUnavailable, model, ::open)
            AiProvider.GEMINI -> GeminiAccessSection(geminiState, model, ::open)
        }
    }
}

@Composable
private fun ChatGptAccessSection(
    state: AccessState,
    browserUnavailable: Boolean,
    model: AccessViewModel,
    open: (String) -> Unit,
) {
    var confirmation by rememberSaveable { mutableStateOf<String?>(null) }
    var privacy by rememberSaveable { mutableStateOf(false) }
    var linkFailed by rememberSaveable { mutableStateOf(false) }
    Text(
        when (state.status) {
            AccessStatus.LOADING -> "Abrindo proteção de credenciais…"
            AccessStatus.DISCONNECTED -> "Sem conexão com ChatGPT"
            AccessStatus.WAITING -> "Aguardando autorização no navegador"
            AccessStatus.RETURNED -> "Retorno recebido. Conclua a conexão neste app."
            AccessStatus.CONNECTED -> "Sessão guardada neste aparelho"
            AccessStatus.EXPIRED -> "Acesso expirado. Renove ou conecte novamente."
            AccessStatus.PLAN_DISABLED -> "Conta conectada; uso do plano não autorizado"
            AccessStatus.UNAVAILABLE -> "Proteção de credenciais indisponível"
        },
        style = MaterialTheme.typography.titleMedium,
        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
    )
    state.email?.let { Text("Conta ChatGPT: $it") }
    Text("Esta conexão é opcional e serve apenas às funções online. Seu acervo e perfil local continuam disponíveis sem sessão, internet ou saldo.")
    if (state.status == AccessStatus.CONNECTED) Text(
        "O estado é verificado localmente; não consulta saldo ou disponibilidade do provedor. Configuração inicial: GPT-6-Luna. Conversas, análises e recomendações usam este acesso somente após sua autorização.",
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    if (state.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
    state.message?.let { Text(it, Modifier.semantics { liveRegion = LiveRegionMode.Polite }) }
    if (browserUnavailable) Text(
        "Não foi possível abrir o navegador. Instale ou habilite um navegador e tente conectar novamente.",
        color = MaterialTheme.colorScheme.error,
    )
    when (state.status) {
        AccessStatus.WAITING -> {
            Text("No navegador, confira o nome VoxLibris e a permissão de uso do plano. Após o retorno, volte a este app. A tentativa dura até 10 minutos e é descartada se o processo encerrar.")
            OutlinedButton(onClick = model::cancel, enabled = !state.busy) { Text("Cancelar conexão") }
        }
        AccessStatus.RETURNED -> {
            Button(onClick = model::complete, enabled = !state.busy) { Text("Concluir conexão") }
            TextButton(onClick = model::cancel, enabled = !state.busy) { Text("Cancelar conexão") }
        }
        AccessStatus.UNAVAILABLE -> OutlinedButton(onClick = model::reload, enabled = !state.busy) { Text("Tentar abrir acesso novamente") }
        AccessStatus.LOADING -> Unit
        else -> {
            val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
            Button(
                onClick = { model.connect(open) },
                enabled = !state.busy,
                shape = RoundedCornerShape(8.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (dark) Color.White else Color.Black,
                    contentColor = if (dark) Color.Black else Color.White,
                ),
            ) {
                Icon(painterResource(R.drawable.ic_chatgpt), contentDescription = null, modifier = Modifier.size(24.dp))
                Spacer(Modifier.width(8.dp))
                Text("Continuar com ChatGPT")
            }
            if (state.canRenew) OutlinedButton(onClick = model::renew, enabled = !state.busy) { Text("Renovar acesso") }
        }
    }
    if (state.canRenew && state.status != AccessStatus.UNAVAILABLE) {
        OutlinedButton(onClick = { confirmation = "revoke" }, enabled = !state.busy) { Text("Revogar acesso no provedor") }
    }
    if (state.hasCredentials && !state.canRenew && state.status != AccessStatus.UNAVAILABLE)
        Text("Esta conexão não tem sessão renovável. Para autorizar o plano, continue com ChatGPT. Para desconectar o acesso remoto, use as configurações do ChatGPT.")
    if (state.hasCredentials || state.status == AccessStatus.UNAVAILABLE || state.status == AccessStatus.WAITING || state.status == AccessStatus.RETURNED) {
        TextButton(onClick = { confirmation = "remove" }, enabled = !state.busy) { Text("Apagar credenciais locais") }
    }
    Text(
        "Conectar e renovar não enviam pedidos de IA. Pedidos futuros dependerão de sua iniciativa e do resumo mínimo revisado e autorizado; arquivos, trechos e histórico completo ficam fora do envio.",
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Text(
        "Não há garantia demonstrada de retenção zero ou ausência de treinamento nesta rota. Revogar ou apagar credenciais não comprova exclusão de dados já enviados ao provedor.",
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    TextButton(onClick = { privacy = !privacy }) { Text(if (privacy) "Ocultar limites do acesso" else "Privacidade e limites do acesso") }
    if (privacy) {
        Text("As credenciais ficam cifradas com uma chave protegida pelo Android e fora do backup. O registro do aplicativo é conservado para reconectar a mesma conta. Não há conta obrigatória do VoxLibris.")
        Text("A documentação exige store:false para pedidos SIWC; isso não prova retenção zero, cobertura de opt-out de treinamento ou exclusão remota. As políticas gerais de outros produtos não garantem o tratamento desta rota pessoal.")
        Text("A elegibilidade e os limites dependem do plano e do provedor. Confira o uso de créditos para apps nas configurações do ChatGPT antes de futuros pedidos. O VoxLibris não ativa outra forma de cobrança.")
    }
    TextButton(onClick = {
        linkFailed = false
        try { open("https://chatgpt.com/settings/usage") } catch (_: Exception) { linkFailed = true }
    }) { Text("Gerenciar uso no ChatGPT") }
    TextButton(onClick = {
        linkFailed = false
        try { open("https://chatgpt.com/") } catch (_: Exception) { linkFailed = true }
    }) { Text("Abrir ChatGPT para desconectar o app") }
    Text(
        "Para desconectar: no ChatGPT, abra Configurações, Segurança e login, Sign in with ChatGPT e selecione VoxLibris.",
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    if (linkFailed) Text("Não foi possível abrir o link. Acesse as configurações do ChatGPT no navegador.", color = MaterialTheme.colorScheme.error)
    if (confirmation != null) {
        val revoke = confirmation == "revoke"
        AlertDialog(
            onDismissRequest = { confirmation = null },
            title = { Text(if (revoke) "Revogar o acesso?" else "Apagar credenciais deste aparelho?") },
            text = {
                Text(
                    if (revoke) "O app tentará encerrar a sessão renovável no provedor e depois apagará os tokens locais. Se falhar, você poderá tentar de novo ou apagar apenas a cópia local. Isso não apaga pedidos anteriores. Acervo e perfil são preservados."
                    else "Os tokens locais serão apagados e a tentativa de conexão será cancelada. Isso não revoga o acesso remoto nem exclui pedidos no provedor. Acervo e perfil são preservados.",
                )
            },
            confirmButton = {
                TextButton(
                    onClick = { confirmation = null; if (revoke) model.revoke() else model.removeLocal() },
                    enabled = !state.busy,
                ) { Text(if (revoke) "Confirmar revogação" else "Apagar somente credenciais locais") }
            },
            dismissButton = { TextButton(onClick = { confirmation = null }) { Text("Cancelar") } },
        )
    }
    if (state.showPlanNotice) AlertDialog(
        onDismissRequest = model::acknowledgePlanNotice,
        title = { Text("Você está usando seu plano do ChatGPT") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Pedidos de IA elegíveis usarão seu plano e poderão estar sujeitos ao saldo de créditos e aos controles configurados no ChatGPT. Você pode gerenciar o uso nas configurações do ChatGPT.")
                Text("Nenhum pedido foi enviado ao conectar. O acesso não é requisito para o acervo local.")
            }
        },
        confirmButton = { TextButton(onClick = model::acknowledgePlanNotice, enabled = !state.busy) { Text("Entendi o uso do plano") } },
    )
}

@Composable
private fun GeminiAccessSection(
    state: GeminiAccessState,
    model: AccessViewModel,
    open: (String) -> Unit,
) {
    // Keep transient key input strictly in memory; never persist it via rememberSaveable.
    var keyInput by remember { mutableStateOf("") }
    var revealKey by remember { mutableStateOf(false) }
    var confirmRemove by rememberSaveable { mutableStateOf(false) }
    var privacy by rememberSaveable { mutableStateOf(false) }
    var linkFailed by rememberSaveable { mutableStateOf(false) }

    Text(
        when (state.status) {
            GeminiAccessStatus.LOADING -> "Abrindo proteção de credenciais do Gemini…"
            GeminiAccessStatus.DISCONNECTED -> "Sem chave do Google AI Studio"
            GeminiAccessStatus.CONFIGURED -> "Chave do Gemini guardada neste aparelho"
            GeminiAccessStatus.UNAVAILABLE -> "Proteção de credenciais do Gemini indisponível"
        },
        style = MaterialTheme.typography.titleMedium,
        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
    )
    state.keyPreview?.let { Text("Chave salva: $it") }
    state.verifiedModel?.let {
        Text("Última verificação aprovada: $it", color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    Text("Esta conexão é opcional e usa sua chave pessoal da Gemini Developer API (Google AI Studio). Seu acervo e perfil local continuam disponíveis sem chave, internet ou créditos.")
    Text(
        "Assinantes Google AI Pro (US$ 10/mês) e Google AI Ultra (US$ 40–100/mês) podem resgatar créditos mensais de API no Google AI Studio (requer pré-pago mínimo de US$ 5, consumindo os créditos primeiro). Também é possível usar o Free Tier em modelos elegíveis.",
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    if (state.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
    state.message?.let { Text(it, Modifier.semantics { liveRegion = LiveRegionMode.Polite }) }

    when (state.status) {
        GeminiAccessStatus.LOADING -> Unit
        GeminiAccessStatus.UNAVAILABLE -> {
            OutlinedButton(onClick = model::reload, enabled = !state.busy) { Text("Tentar abrir acesso novamente") }
            TextButton(onClick = { confirmRemove = true }, enabled = !state.busy) { Text("Apagar chave local do Gemini") }
        }
        else -> {
            OutlinedTextField(
                value = keyInput,
                onValueChange = { keyInput = it },
                label = { Text(if (state.hasCredentials) "Nova chave do Google AI Studio" else "Chave da API do Google AI Studio") },
                modifier = Modifier.fillMaxWidth(),
                enabled = !state.busy,
                singleLine = true,
                visualTransformation = if (revealKey) VisualTransformation.None else PasswordVisualTransformation(),
            )
            TextButton(onClick = { revealKey = !revealKey }, enabled = !state.busy) {
                Text(if (revealKey) "Ocultar chave" else "Mostrar chave")
            }
            Button(
                onClick = {
                    model.saveGeminiKey(keyInput) {
                        keyInput = ""
                        revealKey = false
                    }
                },
                enabled = !state.busy && keyInput.isNotBlank(),
            ) {
                Text(if (state.hasCredentials) "Substituir chave do Gemini" else "Salvar chave do Gemini")
            }

            Text("Modelo Gemini selecionado", style = MaterialTheme.typography.titleMedium)
            Column(Modifier.selectableGroup()) {
                GeminiModel.entries.forEach { geminiModel ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .heightIn(min = 56.dp)
                            .selectable(
                                selected = state.model == geminiModel,
                                enabled = !state.busy,
                                role = Role.RadioButton,
                                onClick = { model.selectGeminiModel(geminiModel) },
                            ),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        RadioButton(selected = state.model == geminiModel, onClick = null, enabled = !state.busy)
                        Column(Modifier.weight(1f).padding(vertical = 8.dp)) {
                            Text(geminiModel.label)
                            Text(
                                geminiModel.tierHint,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }

            if (state.hasCredentials) {
                OutlinedButton(onClick = model::verifyGeminiKey, enabled = !state.busy) {
                    Text("Testar chave (sem inferência)")
                }
                TextButton(onClick = { confirmRemove = true }, enabled = !state.busy) {
                    Text("Apagar chave local do Gemini")
                }
            }
        }
    }

    Text(
        "Salvar chave, escolher modelo e testar conexão não enviam pedidos de IA nem dados do seu perfil. Pedidos futuros dependerão de sua autorização prévia e enviarão apenas o resumo mínimo revisado.",
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    TextButton(onClick = { privacy = !privacy }) {
        Text(if (privacy) "Ocultar privacidade e limites do Gemini" else "Privacidade e limites do acesso")
    }
    if (privacy) {
        Text("A chave fica cifrada com uma chave protegida pelo AndroidKeyStore em noBackupFilesDir, fora do banco local e de todos os backups.")
        Text("No Free Tier da Gemini Developer API, a Google informa que solicitações podem ser usadas para melhorar seus produtos. No Paid Tier (incluindo uso com créditos mensais do Google AI Pro/Ultra), os dados enviados pela API não são usados para treinar modelos segundo os termos da Google.")
        Text("Apagar a chave neste aparelho não a revoga no Google AI Studio nem exclui pedidos já enviados. O VoxLibris não troca automaticamente para o ChatGPT.")
    }
    TextButton(onClick = {
        linkFailed = false
        try { open("https://aistudio.google.com/apikey") } catch (_: Exception) { linkFailed = true }
    }) { Text("Abrir Google AI Studio (chaves e créditos)") }
    if (linkFailed) {
        Text("Não foi possível abrir o link. Acesse aistudio.google.com/apikey no navegador.", color = MaterialTheme.colorScheme.error)
    }

    if (confirmRemove) AlertDialog(
        onDismissRequest = { confirmRemove = false },
        title = { Text("Apagar chave do Gemini deste aparelho?") },
        text = { Text("A chave local será apagada. Isso não revoga a chave no Google AI Studio nem apaga pedidos anteriores. Acervo e perfil são preservados.") },
        confirmButton = {
            TextButton(
                onClick = { confirmRemove = false; model.removeGeminiLocal() },
                enabled = !state.busy,
            ) { Text("Apagar somente chave local") }
        },
        dismissButton = { TextButton(onClick = { confirmRemove = false }) { Text("Cancelar") } },
    )

    if (state.showBillingNotice) AlertDialog(
        onDismissRequest = model::acknowledgeGeminiBillingNotice,
        title = { Text("Sobre créditos e privacidade no Google Gemini") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("O VoxLibris envia seus pedidos diretamente à Gemini Developer API usando apenas a chave informada, com envio no cabeçalho x-goog-api-key.")
                Text("No Free Tier, a Google pode usar prompts para melhorar produtos. Se você resgatou créditos mensais do Google AI Pro/Ultra no Google AI Studio (Paid Tier), os pedidos usam esses créditos primeiro.")
                Text("Nenhum dado literário foi enviado ao salvar a chave. Toda geração continua exigindo sua autorização por pedido.")
            }
        },
        confirmButton = {
            TextButton(onClick = model::acknowledgeGeminiBillingNotice, enabled = !state.busy) {
                Text("Entendi o uso da chave")
            }
        },
    )
}
