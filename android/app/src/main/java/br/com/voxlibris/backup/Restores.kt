package br.com.voxlibris.backup

import java.io.File
import java.io.InputStream
import java.nio.file.Files
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

data class RestoreSummary(val books: Int, val documents: Int, val missingDocuments: Int)
data class RestoreArchive(val directory: File, val schema: Int, val documents: List<BackupDocument>, val recordsHash: String)
class RestoreInspection internal constructor(val summary: RestoreSummary,
    internal val archive: RestoreArchive, internal val revision: String)

interface RestoreStore {
    suspend fun previous(destination: File): RestoreArchive?
    suspend fun revision(): String
    suspend fun validate(archive: RestoreArchive): RestoreSummary
    suspend fun replace(archive: RestoreArchive, expectedRevision: String): File
}

class Restores(private val store: RestoreStore, private val workspace: File) {
    private val mutex = Mutex()
    private var inspection: RestoreInspection? = null

    suspend fun inspectPrevious(): RestoreInspection = mutex.withLock {
        discardCurrent()
        check(workspace.isDirectory || workspace.mkdirs())
        val directory = Files.createTempDirectory(workspace.toPath(), "inspect-").toFile()
        try {
            val archive = requireNotNull(store.previous(directory)) { "Não há cópia anterior concluída neste aparelho." }
            val revision = store.revision()
            RestoreInspection(store.validate(archive), archive, revision).also { inspection = it }
        } catch (failure: Throwable) { directory.deleteRecursively(); throw failure }
    }

    suspend fun inspect(input: () -> InputStream, password: CharArray): RestoreInspection {
        try {
            return mutex.withLock {
                discardCurrent()
                check(workspace.isDirectory || workspace.mkdirs())
                val directory = Files.createTempDirectory(workspace.toPath(), "inspect-").toFile()
                try {
                    val coroutine = currentCoroutineContext()
                    val archive = RestoreContainer.read(input, password, directory) { coroutine.ensureActive() }
                    val revision = store.revision()
                    RestoreInspection(store.validate(archive), archive, revision).also { inspection = it }
                } catch (failure: Throwable) { directory.deleteRecursively(); throw failure }
            }
        } finally { password.fill('\u0000') }
    }

    suspend fun confirm(preview: RestoreInspection): File = mutex.withLock {
        check(inspection === preview) { "Inspecione novamente o backup antes de confirmar." }
        try { store.replace(preview.archive, preview.revision) }
        finally { discardCurrent() }
    }

    suspend fun discard() = mutex.withLock { discardCurrent() }

    private fun discardCurrent() {
        inspection?.archive?.directory?.deleteRecursively()
        inspection = null
    }
}
