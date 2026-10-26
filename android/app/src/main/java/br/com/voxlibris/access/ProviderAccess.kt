package br.com.voxlibris.access

import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex

enum class AccessStatus { LOADING, DISCONNECTED, WAITING, RETURNED, CONNECTED, EXPIRED, PLAN_DISABLED, UNAVAILABLE }

data class AccessState(
    val status: AccessStatus = AccessStatus.LOADING,
    val busy: Boolean = false,
    val email: String? = null,
    val hasCredentials: Boolean = false,
    val message: String? = null,
    val showPlanNotice: Boolean = false,
    val canRenew: Boolean = false,
)

data class Registration(val clientId: String, val subject: String? = null, val email: String? = null, val planEnabled: Boolean = true)

/** Never render or log a credential record. Only AccessState is suitable for presentation. */
data class Credentials(
    val accessToken: String, val refreshToken: String?, val idToken: String,
    val subject: String, val email: String?, val expiresAt: Long, val scopes: Set<String>,
) {
    override fun toString() = "Credentials([protected])"
}

data class AccessRecord(
    val hostId: String = "urn:uuid:${UUID.randomUUID()}",
    val registration: Registration? = null,
    val credentials: Credentials? = null,
    val planNoticeSeen: Boolean = false,
) {
    override fun toString() = "AccessRecord([protected])"
}

interface CredentialStore {
    suspend fun read(): AccessRecord?
    suspend fun write(record: AccessRecord)
    suspend fun erase()
}

/** External provider boundary. There is deliberately no inference or billing operation here. */
interface AccessProvider {
    suspend fun authorize(hostId: String, registration: Registration?): SignInAttempt
    suspend fun renew(registration: Registration, credentials: Credentials): Credentials
    suspend fun revoke(registration: Registration, credentials: Credentials)
}

interface SignInAttempt {
    val url: String
    val clientId: String
    suspend fun awaitReturn()
    suspend fun exchange(): Credentials
    fun close()
}

enum class AccessProblem { NETWORK, DECLINED, ATTEMPT_EXPIRED, INVALID_CALLBACK, INVALID_IDENTITY, SESSION_ENDED, INVALID_CLIENT, PROVIDER }
class ProviderFailure(val problem: AccessProblem) : Exception(problem.name)

/** Public use cases for the optional online connection, independent of the local catalog. */
class ProviderAccess(
    private val store: CredentialStore,
    private val provider: AccessProvider,
    private val now: () -> Long = System::currentTimeMillis,
) {
    private val mutex = Mutex()
    private val mutable = MutableStateFlow(AccessState())
    val state = mutable.asStateFlow()
    private var record: AccessRecord? = null
    private var attempt: SignInAttempt? = null
    private var pendingSave: AccessRecord? = null

    suspend fun load() = operation(clearMessage = false) {
        if (attempt != null) return@operation
        val recoveredWrite = pendingSave != null
        pendingSave?.let { save(it) }
        record = try { store.read() ?: AccessRecord()
        } catch (failure: Exception) { record = null; throw failure }
        publish(message = if (recoveredWrite) "Alteração guardada com segurança neste aparelho." else state.value.message)
    }

    suspend fun connect(): String? {
        var url: String? = null
        operation {
            val current = record ?: return@operation
            if (attempt != null || pendingSave != null) return@operation
            // Persist the stable host identifier before opening the first authorization.
            store.write(current)
            attempt = provider.authorize(current.hostId, current.registration)
            url = attempt!!.url
            publish(AccessStatus.WAITING)
        }
        return url
    }

    suspend fun awaitReturn() {
        val pending = attempt ?: return
        try {
            pending.awaitReturn()
            operation {
                if (attempt !== pending) return@operation
                val current = record ?: return@operation
                val registration = current.registration ?: Registration(pending.clientId)
                try { save(current.copy(registration = registration))
                } catch (failure: Exception) { closeAttempt(); throw failure }
                publish(AccessStatus.RETURNED)
            }
        } catch (cancelled: CancellationException) { throw cancelled
        } catch (failure: Exception) {
            operation {
                if (attempt === pending) {
                    closeAttempt()
                    publish(message = failureMessage(failure))
                }
            }
        }
    }

    suspend fun complete() = operation {
        if (state.value.status != AccessStatus.RETURNED) return@operation
        val pending = attempt ?: return@operation
        try {
            val grant = pending.exchange()
            val previous = record!!
            val registration = previous.registration!!
            if (registration.subject != null && registration.subject != grant.subject)
                throw ProviderFailure(AccessProblem.INVALID_IDENTITY)
            save(previous.copy(registration = registration.copy(subject = grant.subject, email = grant.email,
                planEnabled = grant.scopes.containsAll(PLAN_SCOPES)), credentials = grant))
            publish(message = "Conexão guardada neste aparelho. Nenhum pedido de IA foi enviado.")
        } finally { closeAttempt() }
    }

    suspend fun cancel() = operation {
        closeAttempt()
        publish(message = "Conexão cancelada. Você pode continuar usando o acervo.")
    }

    suspend fun renew() = operation {
        if (attempt != null) return@operation
        val waitingToSave = pendingSave
        if (waitingToSave != null) save(waitingToSave)
        else {
            val current = record ?: return@operation
            val credentials = current.credentials ?: return@operation
            if (credentials.refreshToken == null) {
                publish(message = "Esta conexão não tem sessão renovável. Toque em Continuar com ChatGPT para autorizar o acesso novamente.")
                return@operation
            }
            try {
                val renewed = provider.renew(current.registration!!, credentials)
                if (renewed.subject != credentials.subject) throw ProviderFailure(AccessProblem.INVALID_IDENTITY)
                save(current.copy(credentials = renewed, registration = current.registration.copy(
                    planEnabled = renewed.scopes.containsAll(PLAN_SCOPES))))
            } catch (failure: ProviderFailure) {
                if (failure.problem == AccessProblem.SESSION_ENDED) save(current.copy(credentials = null))
                throw failure
            }
        }
        publish(message = "Acesso renovado e guardado. Nenhum pedido de IA foi enviado.")
    }

    suspend fun revoke() = operation {
        closeAttempt()
        val current = pendingSave ?: record ?: return@operation
        val credentials = current.credentials ?: return@operation
        if (credentials.refreshToken == null) {
            publish(message = "Não há sessão renovável para revogar neste aparelho. Apague as credenciais locais e desconecte o VoxLibris nas configurações do ChatGPT.")
            return@operation
        }
        // If remote revocation fails, retain the token for an explicit retry or local removal.
        try { provider.revoke(current.registration!!, credentials)
        } catch (cancelled: CancellationException) { throw cancelled
        } catch (_: Exception) {
            publish(message = "Revogação remota não confirmada. Confira a internet e tente revogar novamente, ou apague apenas as credenciais locais. Você também pode desconectar o VoxLibris nas configurações do ChatGPT.")
            return@operation
        }
        save(current.copy(credentials = null))
        publish(message = "Revogação confirmada pelo provedor e tokens locais apagados. Isso não comprova exclusão de pedidos anteriores no provedor.")
    }

    suspend fun removeLocal() = operation {
        closeAttempt()
        val current = record
        if (current == null) {
            store.erase()
            pendingSave = null
            record = AccessRecord()
        } else save(current.copy(credentials = null))
        publish(message = "Credenciais locais apagadas. Isso não revoga o acesso remoto nem apaga pedidos anteriores. Desconecte o VoxLibris nas configurações do ChatGPT se necessário.")
    }

    suspend fun acknowledgePlanNotice() = operation {
        val current = record ?: return@operation
        save(current.copy(planNoticeSeen = true))
        publish()
    }

    private suspend fun save(updated: AccessRecord) {
        pendingSave = updated
        store.write(updated)
        record = updated
        pendingSave = null
    }

    private fun publish(status: AccessStatus? = null, message: String? = null) {
        val credentials = record?.credentials
        mutable.value = AccessState(status ?: when {
            credentials == null -> AccessStatus.DISCONNECTED
            credentials.expiresAt <= now() -> AccessStatus.EXPIRED
            !credentials.scopes.containsAll(PLAN_SCOPES) -> AccessStatus.PLAN_DISABLED
            else -> AccessStatus.CONNECTED
        }, email = record?.registration?.email, hasCredentials = credentials != null, message = message,
            showPlanNotice = credentials?.scopes?.containsAll(PLAN_SCOPES) == true && record?.planNoticeSeen == false,
            canRenew = credentials?.refreshToken != null)
    }

    private suspend fun operation(clearMessage: Boolean = true, action: suspend () -> Unit) {
        if (!mutex.tryLock()) return
        mutable.value = mutable.value.copy(busy = true, message = if (clearMessage) null else mutable.value.message)
        try { action()
        } catch (cancelled: CancellationException) { throw cancelled
        } catch (failure: Exception) {
            if (record == null) mutable.value = AccessState(AccessStatus.UNAVAILABLE,
                message = "Não foi possível abrir a proteção de credenciais. Tente abrir novamente ou apague as credenciais locais para reconectar.")
            else if (pendingSave != null) mutable.value = AccessState(AccessStatus.UNAVAILABLE,
                hasCredentials = pendingSave?.credentials != null,
                message = "A operação foi recebida, mas não foi guardada. Libere espaço e toque em Tentar abrir acesso novamente. Evite fechar o app; se fechar, pode ser necessário reconectar.")
            else publish(message = failureMessage(failure))
        } finally {
            mutable.value = mutable.value.copy(busy = false)
            mutex.unlock()
        }
    }

    private fun closeAttempt() { attempt?.close(); attempt = null }
    fun close() { closeAttempt() }

    private fun failureMessage(failure: Exception): String = when ((failure as? ProviderFailure)?.problem) {
        AccessProblem.NETWORK -> "Sem conexão com o provedor. Confira a internet e tente novamente; o acervo continua disponível."
        AccessProblem.DECLINED -> "Conexão recusada no navegador. Continue sem IA ou conecte novamente quando quiser."
        AccessProblem.ATTEMPT_EXPIRED -> "A tentativa de conexão expirou. Toque em Continuar com ChatGPT para começar novamente."
        AccessProblem.INVALID_CALLBACK, AccessProblem.INVALID_IDENTITY -> "O retorno do provedor não pôde ser validado. Nenhuma credencial nova foi ativada. Conecte novamente."
        AccessProblem.SESSION_ENDED -> "A sessão não pode mais ser renovada. Conecte novamente para usar funções online."
        AccessProblem.INVALID_CLIENT -> "O registro do aplicativo não foi aceito. Verifique a integração antes de tentar novamente."
        AccessProblem.PROVIDER -> "O provedor não concluiu a operação. Tente mais tarde; não há repetição automática."
        null -> "Não foi possível guardar a alteração com segurança. Libere espaço e tente novamente; o acervo foi preservado."
    }

    companion object { private val PLAN_SCOPES = setOf("chatgpt.tokens.use.direct", "resource.invoke") }
}
