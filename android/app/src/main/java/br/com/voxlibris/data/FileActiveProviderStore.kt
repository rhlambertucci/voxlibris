package br.com.voxlibris.data

import android.content.Context
import br.com.voxlibris.access.ActiveProviderStore
import br.com.voxlibris.access.AiProvider
import java.io.File
import java.io.IOException
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Persists the selected online provider outside Room and backups, defaulting safely to CHATGPT. */
class FileActiveProviderStore internal constructor(private val target: File) : ActiveProviderStore {
    constructor(context: Context) : this(File(context.noBackupFilesDir, "ai-provider/active"))

    private val lock = locks.computeIfAbsent(target.canonicalPath) { Any() }

    override suspend fun read(): AiProvider = withContext(Dispatchers.IO) {
        synchronized(lock) {
            if (!target.isFile) return@synchronized AiProvider.CHATGPT
            val value = try {
                target.readText(Charsets.UTF_8).trim()
            } catch (_: IOException) {
                return@synchronized AiProvider.CHATGPT
            }
            if (value == AiProvider.GEMINI.name) AiProvider.GEMINI else AiProvider.CHATGPT
        }
    }

    override suspend fun write(provider: AiProvider) {
        withContext(Dispatchers.IO) {
            synchronized(lock) {
                val parent = target.parentFile
                if (parent != null && !parent.isDirectory && !parent.mkdirs()) {
                    throw IOException("Provider preference directory unavailable")
                }
                val staging = File(parent ?: File("."), "${target.name}.tmp")
                staging.writeText(provider.name, Charsets.UTF_8)
                try {
                    Files.move(
                        staging.toPath(),
                        target.toPath(),
                        StandardCopyOption.ATOMIC_MOVE,
                        StandardCopyOption.REPLACE_EXISTING,
                    )
                } catch (_: AtomicMoveNotSupportedException) {
                    Files.move(staging.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
                } catch (failure: Exception) {
                    staging.delete()
                    throw failure
                }
            }
        }
    }

    companion object {
        private val locks = ConcurrentHashMap<String, Any>()
    }
}
