package br.com.voxlibris.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import br.com.voxlibris.access.AccessStatus
import br.com.voxlibris.R

/** A section of the existing Profile screen; access operations never lock local navigation. */
@Composable
fun AccessControls(model: AccessViewModel, openUrl: ((String) -> Unit)? = null) {
    val state by model.state.collectAsStateWithLifecycle()
    val browserUnavailable by model.browserUnavailable.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var confirmation by rememberSaveable { mutableStateOf<String?>(null) }
    var privacy by rememberSaveable { mutableStateOf(false) }
    var linkFailed by rememberSaveable { mutableStateOf(false) }
    LifecycleResumeEffect(model) {
        model.reload() // local expiry and protected storage only; no provider probe
        onPauseOrDispose { }
    }
    fun open(url: String) {
        if (openUrl != null) openUrl(url) else context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
    }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Conexão para IA", style = MaterialTheme.typography.titleLarge)
        Text(when (state.status) {
            AccessStatus.LOADING -> "Abrindo proteção de credenciais…"
            AccessStatus.DISCONNECTED -> "Sem conexão com ChatGPT"
            AccessStatus.WAITING -> "Aguardando autorização no navegador"
            AccessStatus.RETURNED -> "Retorno recebido. Conclua a conexão neste app."
            AccessStatus.CONNECTED -> "Sessão guardada neste aparelho"
            AccessStatus.EXPIRED -> "Acesso expirado. Renove ou conecte novamente."
            AccessStatus.PLAN_DISABLED -> "Conta conectada; uso do plano não autorizado"
            AccessStatus.UNAVAILABLE -> "Proteção de credenciais indisponível"
        }, style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
        state.email?.let { Text("Conta ChatGPT: $it") }
        Text("Esta conexão é opcional e serve apenas às funções online. Seu acervo e perfil local continuam disponíveis sem sessão, internet ou saldo.")
        if (state.status == AccessStatus.CONNECTED) Text(
            "O estado é verificado localmente; não consulta saldo ou disponibilidade do provedor. Configuração inicial: GPT-6-Luna. Recomendações e conversas ainda não estão disponíveis nesta versão.",
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (state.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        state.message?.let { Text(it, Modifier.semantics { liveRegion = LiveRegionMode.Polite }) }
        if (browserUnavailable) Text("Não foi possível abrir o navegador. Instale ou habilite um navegador e tente conectar novamente.", color = MaterialTheme.colorScheme.error)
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
                Button(onClick = { model.connect(::open) }, enabled = !state.busy,
                    shape = RoundedCornerShape(8.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = if (dark) Color.White else Color.Black,
                        contentColor = if (dark) Color.Black else Color.White)) {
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
        Text("Conectar e renovar não enviam pedidos de IA. Pedidos futuros dependerão de sua iniciativa e do resumo mínimo revisado e autorizado; arquivos, trechos e histórico completo ficam fora do envio.",
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text("Não há garantia demonstrada de retenção zero ou ausência de treinamento nesta rota. Revogar ou apagar credenciais não comprova exclusão de dados já enviados ao provedor.",
            color = MaterialTheme.colorScheme.onSurfaceVariant)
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
        Text("Para desconectar: no ChatGPT, abra Configurações, Segurança e login, Sign in with ChatGPT e selecione VoxLibris.",
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (linkFailed) Text("Não foi possível abrir o link. Acesse as configurações do ChatGPT no navegador.", color = MaterialTheme.colorScheme.error)
    }
    if (confirmation != null) {
        val revoke = confirmation == "revoke"
        AlertDialog(onDismissRequest = { confirmation = null }, title = { Text(if (revoke) "Revogar o acesso?" else "Apagar credenciais deste aparelho?") },
            text = { Text(if (revoke) "O app tentará encerrar a sessão renovável no provedor e depois apagará os tokens locais. Se falhar, você poderá tentar de novo ou apagar apenas a cópia local. Isso não apaga pedidos anteriores. Acervo e perfil são preservados."
                else "Os tokens locais serão apagados e a tentativa de conexão será cancelada. Isso não revoga o acesso remoto nem exclui pedidos no provedor. Acervo e perfil são preservados.") },
            confirmButton = { TextButton(onClick = { confirmation = null; if (revoke) model.revoke() else model.removeLocal() }, enabled = !state.busy) { Text(if (revoke) "Confirmar revogação" else "Apagar somente credenciais locais") } },
            dismissButton = { TextButton(onClick = { confirmation = null }) { Text("Cancelar") } })
    }
    if (state.showPlanNotice) AlertDialog(onDismissRequest = model::acknowledgePlanNotice,
        title = { Text("Você está usando seu plano do ChatGPT") },
        text = { Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Pedidos de IA elegíveis usarão seu plano e poderão estar sujeitos ao saldo de créditos e aos controles configurados no ChatGPT. Você pode gerenciar o uso nas configurações do ChatGPT.")
            Text("Nenhum pedido foi enviado ao conectar. O acesso não é requisito para o acervo local.")
        } },
        confirmButton = { TextButton(onClick = model::acknowledgePlanNotice, enabled = !state.busy) { Text("Entendi o uso do plano") } })
}
