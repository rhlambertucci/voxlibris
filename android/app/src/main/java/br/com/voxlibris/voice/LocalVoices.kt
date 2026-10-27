package br.com.voxlibris.voice

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import java.io.IOException

enum class LocalVoice(val label: String, val speaker: Int, val role: String) {
    ALEX("Alex", 43, "Principal"), SANTA("Santa", 44, "Secundária"), DORA("Dora", 42, "Alternativa feminina")
}

data class ResourceStatus(val available: Boolean, val installedBytes: Long, val temporaryBytes: Long)
interface VoiceResources {
    suspend fun inspect(): ResourceStatus
    suspend fun install(progress: (Long, Long) -> Unit)
}
interface VoiceSelection {
    suspend fun read(): LocalVoice
    suspend fun write(voice: LocalVoice)
}

data class VoicesState(val selected: LocalVoice = LocalVoice.ALEX, val available: Boolean = false,
    val installedBytes: Long = 0, val temporaryBytes: Long = 0, val busy: Boolean = false,
    val received: Long = 0, val total: Long = 0, val message: String? = null)

/** Voice use cases; no book text, provider credentials or catalogue data enter this boundary. */
class LocalVoices(private val resources: VoiceResources, private val selection: VoiceSelection) {
    private val mutable = MutableStateFlow(VoicesState())
    val state = mutable.asStateFlow()
    private val operation = Mutex()
    suspend fun load() {
        runOperation { refresh(); mutable.value = mutable.value.copy(selected = selection.read()) }
    }
    private suspend fun refresh() {
        val status = resources.inspect()
        mutable.value = mutable.value.copy(available = status.available,
            installedBytes = status.installedBytes, temporaryBytes = status.temporaryBytes)
    }
    suspend fun select(voice: LocalVoice) {
        runOperation {
            selection.write(voice)
            mutable.value = mutable.value.copy(selected = voice)
        }
    }
    suspend fun install() {
        runOperation {
            try {
                resources.install { received, total ->
                    mutable.value = mutable.value.copy(received = received, total = total)
                }
            } finally { withContext(NonCancellable) { refresh() } }
        }
    }
    private suspend fun runOperation(block: suspend () -> Unit) {
        if (!operation.tryLock()) return
        mutable.value = mutable.value.copy(busy = true, message = null, received = 0, total = 0)
        try { block() }
        catch (cancelled: CancellationException) {
            mutable.value = mutable.value.copy(message = "Operação cancelada. Você pode tentar obter os recursos novamente.")
            throw cancelled
        } catch (error: VoiceResourceException) {
            mutable.value = mutable.value.copy(message = error.message)
        } catch (_: IOException) {
            mutable.value = mutable.value.copy(message = "Não foi possível acessar ou guardar os recursos. Confira a conexão e o espaço livre e tente novamente.")
        } finally {
            mutable.value = mutable.value.copy(busy = false)
            operation.unlock()
        }
    }
}

class VoiceResourceException(message: String) : IOException(message)
