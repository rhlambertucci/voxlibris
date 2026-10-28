package br.com.voxlibris.backup

import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

data class BackupEntry(val path: String, val file: File)
data class BackupDocument(val bookId: String, val path: String, val included: Boolean)
data class BackupSnapshot(val revision: String, val schema: Int, val entries: List<BackupEntry>,
    val documents: List<BackupDocument>)
data class BackupReport(val iterations: Int, val derivationMs: Long, val provider: String,
    val bytes: Long, val documents: Int, val missingDocuments: Int)

interface BackupSource {
    suspend fun revision(): String
    suspend fun capture(directory: File, includeDocuments: Boolean): BackupSnapshot
}

interface BackupReceipt {
    suspend fun lastRevision(): String?
    suspend fun exported(revision: String)
}

interface BackupDestination {
    suspend fun write(file: File)
    suspend fun abort()
}

class Backups(private val source: BackupSource, private val receipt: BackupReceipt, private val workspace: File) {
    private val mutex = Mutex()

    suspend fun pending() = receipt.lastRevision() != source.revision()

    suspend fun export(password: CharArray, includeDocuments: Boolean, destination: BackupDestination): BackupReport {
        try {
            return mutex.withLock {
                require(password.size >= 8) { "Use uma senha com pelo menos 8 caracteres." }
                check(workspace.isDirectory || workspace.mkdirs())
                val directory = Files.createTempDirectory(workspace.toPath(), "export-").toFile()
                try {
                    val snapshot = source.capture(directory, includeDocuments)
                    val output = File(directory, "protected.vxlbackup")
                    val coroutine = currentCoroutineContext()
                    val report = BackupContainer.write(snapshot, password, includeDocuments, output) { coroutine.ensureActive() }
                    coroutine.ensureActive()
                    destination.write(output)
                    coroutine.ensureActive()
                    receipt.exported(snapshot.revision)
                    report
                } finally { directory.deleteRecursively() }
            }
        } catch (failure: Throwable) {
            withContext(NonCancellable) { runCatching { destination.abort() } }
            throw failure
        } finally { password.fill('\u0000') }
    }
}
