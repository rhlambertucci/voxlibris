package br.com.voxlibris.access

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex

enum class GeminiAccessStatus { LOADING, DISCONNECTED, CONFIGURED, UNAVAILABLE }

data class GeminiAccessState(
    val status: GeminiAccessStatus = GeminiAccessStatus.LOADING,
    val busy: Boolean = false,
    val keyPreview: String? = null,
    val model: GeminiModel = GeminiModel.DEFAULT,
    val hasCredentials: Boolean = false,
    val verifiedModel: String? = null,
    val message: String? = null,
    val showBillingNotice: Boolean = false,
)

/** Never render or log a credential record. Only GeminiAccessState is suitable for presentation. */
data class GeminiRecord(
    val apiKey: String? = null,
    val modelId: String = GeminiModel.DEFAULT.id,
    val billingNoticeSeen: Boolean = false,
) {
    override fun toString() = "GeminiRecord([protected])"
}

interface GeminiCredentialStore {
    suspend fun read(): GeminiRecord?
    suspend fun write(record: GeminiRecord)
    suspend fun erase()
}

enum class GeminiVerificationProblem { NETWORK, INVALID_KEY, MODEL_UNAVAILABLE, LIMIT, PROVIDER }

class GeminiVerificationFailure(val problem: GeminiVerificationProblem) : Exception(problem.name)

fun interface GeminiKeyVerifier {
    suspend fun verify(apiKey: String, modelId: String)
}

/** Public use cases for the optional Google AI Studio (BYOK) connection, independent of SIWC and catalog. */
class GeminiAccess(
    private val store: GeminiCredentialStore,
    private val verifier: GeminiKeyVerifier,
) {
    private val mutex = Mutex()
    private val mutable = MutableStateFlow(GeminiAccessState())
    val state = mutable.asStateFlow()
    private var record: GeminiRecord? = null
    private var pendingSave: GeminiRecord? = null
    private var verifiedModel: String? = null

    suspend fun load() = operation(clearMessage = false) {
        val recoveredWrite = pendingSave != null
        pendingSave?.let { save(it) }
        record = try {
            store.read() ?: GeminiRecord()
        } catch (failure: Exception) {
            record = null
            throw failure
        }
        publish(message = if (recoveredWrite) "Alteração guardada com segurança neste aparelho." else state.value.message)
    }

    suspend fun saveKey(rawKey: String): Boolean {
        var saved = false
        operation {
            val current = record ?: run {
                publishUnavailable()
                return@operation
            }
            val key = rawKey.trim()
            if (!KEY_FORMAT.matches(key)) {
                publish(message = "Chave inválida. Cole a chave completa do Google AI Studio sem espaços ou quebras de linha.")
                return@operation
            }
            verifiedModel = null
            save(current.copy(apiKey = key))
            saved = true
            publish(message = "Chave guardada com segurança neste aparelho. Nenhum pedido de IA foi enviado.")
        }
        return saved
    }

    suspend fun selectModel(model: GeminiModel) = operation {
        val current = record ?: run {
            publishUnavailable()
            return@operation
        }
        if (current.modelId == model.id && pendingSave == null) {
            publish()
            return@operation
        }
        verifiedModel = null
        save(current.copy(modelId = model.id))
        publish(message = "Modelo Gemini atualizado para ${model.label}. Nenhum pedido foi enviado.")
    }

    suspend fun verify() = operation {
        val current = record ?: run {
            publishUnavailable()
            return@operation
        }
        val apiKey = current.apiKey
        if (apiKey.isNullOrBlank()) {
            publish(message = "Salve uma chave do Google AI Studio antes de testar a conexão.")
            return@operation
        }
        val model = GeminiModel.fromId(current.modelId)
        try {
            verifier.verify(apiKey, model.id)
            verifiedModel = model.label
            publish(message = "Chave aceita pelo Google AI Studio para ${model.label}. Nenhuma inferência ou dado pessoal foi enviado.")
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: GeminiVerificationFailure) {
            verifiedModel = null
            publish(message = verificationFailureMessage(failure.problem, model))
        } catch (_: Exception) {
            verifiedModel = null
            publish(message = verificationFailureMessage(GeminiVerificationProblem.PROVIDER, model))
        }
    }

    suspend fun removeLocal() = operation {
        verifiedModel = null
        val current = record
        if (current == null) {
            store.erase()
            pendingSave = null
            record = GeminiRecord()
        } else {
            save(current.copy(apiKey = null))
        }
        publish(message = "Chave local do Gemini apagada. Isso não revoga a chave no Google AI Studio nem apaga pedidos anteriores. Revogue ou exclua a chave no Google AI Studio se necessário.")
    }

    suspend fun acknowledgeBillingNotice() = operation {
        val current = record ?: run {
            publishUnavailable()
            return@operation
        }
        save(current.copy(billingNoticeSeen = true))
        publish()
    }

    private suspend fun save(updated: GeminiRecord) {
        pendingSave = updated
        store.write(updated)
        record = updated
        pendingSave = null
    }

    private fun publish(status: GeminiAccessStatus? = null, message: String? = null) {
        val current = record
        val key = current?.apiKey?.takeIf { it.isNotBlank() }
        val model = GeminiModel.fromId(current?.modelId)
        mutable.value = GeminiAccessState(
            status = status ?: when {
                current == null -> GeminiAccessStatus.UNAVAILABLE
                key == null -> GeminiAccessStatus.DISCONNECTED
                else -> GeminiAccessStatus.CONFIGURED
            },
            keyPreview = key?.let(::maskApiKey),
            model = model,
            hasCredentials = key != null,
            verifiedModel = if (key != null) verifiedModel else null,
            message = message,
            showBillingNotice = key != null && current?.billingNoticeSeen == false,
        )
    }

    private fun publishUnavailable() {
        mutable.value = GeminiAccessState(
            status = GeminiAccessStatus.UNAVAILABLE,
            model = GeminiModel.fromId(pendingSave?.modelId),
            hasCredentials = pendingSave?.apiKey != null,
            keyPreview = pendingSave?.apiKey?.let(::maskApiKey),
            message = if (pendingSave != null) {
                "A operação foi recebida, mas não foi guardada. Libere espaço e toque em Tentar abrir acesso novamente. Evite fechar o app; se fechar, pode ser necessário salvar a chave novamente."
            } else {
                "Não foi possível abrir a proteção de credenciais do Gemini. Tente abrir novamente ou apague a chave local para recomeçar."
            },
        )
    }

    private suspend fun operation(clearMessage: Boolean = true, action: suspend () -> Unit) {
        if (!mutex.tryLock()) return
        mutable.value = mutable.value.copy(busy = true, message = if (clearMessage) null else mutable.value.message)
        try {
            action()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            publishUnavailable()
        } finally {
            mutable.value = mutable.value.copy(busy = false)
            mutex.unlock()
        }
    }

    private fun verificationFailureMessage(problem: GeminiVerificationProblem, model: GeminiModel): String =
        when (problem) {
            GeminiVerificationProblem.NETWORK ->
                "Sem conexão com o Google AI Studio. Confira a internet e tente novamente; o acervo continua disponível."
            GeminiVerificationProblem.INVALID_KEY ->
                "O Google AI Studio recusou esta chave. Confira a chave copiada ou gere uma nova chave e substitua neste aparelho."
            GeminiVerificationProblem.MODEL_UNAVAILABLE ->
                "O modelo ${model.label} não está disponível para esta chave ou plano. Experimente Gemini 4 Hydrogen ou Gemini 3.8 Flash, ou confira os créditos e o faturamento no Google AI Studio."
            GeminiVerificationProblem.LIMIT ->
                "O Google AI Studio informou limite ou cota excedida para esta chave. Confira os limites e créditos no Google AI Studio."
            GeminiVerificationProblem.PROVIDER ->
                "O Google AI Studio não concluiu a verificação. Tente mais tarde; não há repetição automática."
        }

    companion object {
        private val KEY_FORMAT = Regex("[\\x21-\\x7E]{16,512}")
        internal fun maskApiKey(key: String): String = if (key.length >= 8) "…${key.takeLast(4)}" else "••••"
    }
}
