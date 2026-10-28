package br.com.voxlibris.catalog

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext

enum class Removal { AUDIO, DOCUMENT, BOOK }
data class StorageInventory(val documents: Long, val voices: Long, val preparedAudio: Long,
    val temporary: Long, val available: Long, val pendingFiles: Int)
sealed interface RemovalResult {
    data class Removed(val cleanupPending: Boolean) : RemovalResult
    data object ConfirmationRequired : RemovalResult
    data object MissingBook : RemovalResult
    data object Busy : RemovalResult
    data object Failed : RemovalResult
}

interface StorageStore {
    suspend fun inventory(): StorageInventory
    /** Atomically detach records and journal only files explicitly selected by the reader. */
    suspend fun remove(bookId: String, removal: Removal): Boolean
    /** Retry the durable journal; never discover and delete unselected documents. */
    suspend fun cleanup(): Boolean
}

/** Shared by import, removal and reader leases in this single-process application. */
object StorageAccess {
    val gate = Mutex()
    private val readers = java.util.concurrent.ConcurrentHashMap.newKeySet<Any>()
    fun readerOpened(owner: Any) { readers.add(owner) }
    fun readerClosed(owner: Any) { readers.remove(owner) }
    val reading: Boolean get() = readers.isNotEmpty()
}

class StorageManagement(private val store: StorageStore) {
    suspend fun inventory() = withContext(Dispatchers.IO) { store.inventory() }
    suspend fun remove(bookId: String, removal: Removal, confirmed: Boolean = false): RemovalResult {
        if (removal == Removal.BOOK && !confirmed) return RemovalResult.ConfirmationRequired
        return mutate {
            if (!store.remove(bookId, removal)) RemovalResult.MissingBook else finishCleanup()
        }
    }

    suspend fun retryCleanup(): RemovalResult = mutate { finishCleanup() }

    private suspend fun finishCleanup(): RemovalResult.Removed {
        val complete = try { store.cleanup() } catch (_: Exception) { false }
        return RemovalResult.Removed(!complete)
    }

    private suspend fun mutate(action: suspend () -> RemovalResult): RemovalResult = withContext(Dispatchers.IO) {
        if (!StorageAccess.gate.tryLock()) return@withContext RemovalResult.Busy
        try {
            if (StorageAccess.reading) return@withContext RemovalResult.Busy
            currentCoroutineContext().ensureActive()
            // Once the transaction commits, cancellation must not turn success into a reported failure.
            withContext(NonCancellable) { action() }
        } catch (cancelled: CancellationException) { throw cancelled
        } catch (_: Exception) { RemovalResult.Failed
        } finally { StorageAccess.gate.unlock() }
    }
}
