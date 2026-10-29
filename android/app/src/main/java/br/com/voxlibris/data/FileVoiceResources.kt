package br.com.voxlibris.data

import br.com.voxlibris.voice.*
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.apache.commons.compress.compressors.bzip2.BZip2CompressorInputStream

data class VoiceFile(val path: String, val size: Long, val sha256: String)
data class VoiceBundle(val archiveBytes: Long, val sha256: String, val files: List<VoiceFile>) {
    val unpackedBytes: Long get() = files.sumOf { it.size }
    companion object {
        const val URL = "https://github.com/k2-fsa/sherpa-onnx/releases/download/tts-models/kokoro-multi-lang-v1_0.tar.bz2"
        fun kokoro(inventory: InputStream): VoiceBundle = inventory.bufferedReader().useLines { lines ->
            VoiceBundle(349886476, "60703707bc05ccd48d60e1eb723f38b07d6e474795a0b6a588d7220400e0f7a4",
                lines.filter { it.isNotBlank() }.map { line ->
                    val (hash, size, path) = line.split('\t')
                    VoiceFile(path, size.toLong(), hash)
                }.toList())
        }
    }
}

/** A verified directory is published by replacing one small pointer atomically. */
class FileVoiceResources(private val root: File, private val bundle: VoiceBundle,
    private val download: () -> InputStream,
    private val freeBytes: (File) -> Long = { it.usableSpace },
) : VoiceResources {
    companion object {
        private val storageLocks = ConcurrentHashMap<String, Mutex>()
    }
    private val storageLock = storageLocks.computeIfAbsent(root.canonicalPath) { Mutex() }
    private val pointer get() = File(root, "current")
    fun directory(): File? {
        if (!pointer.isFile) return null
        val name = pointer.readText()
        if (!name.matches(Regex("installed-[a-f0-9-]{36}"))) return null
        return File(root, name).takeIf { it.isDirectory }
    }
    override suspend fun inspect(): ResourceStatus = withContext(Dispatchers.IO) {
        storageLock.withLock {
            val current = directory()
            cleanAbandoned(current)
            ResourceStatus(current != null && verified(current), size(current),
                abandoned(current).sumOf { size(it) })
        }
    }
    override suspend fun install(progress: (Long, Long) -> Unit) = withContext(Dispatchers.IO) {
        storageLock.withLock {
            ensureDirectory(root)
            cleanAbandoned(directory())
            if (directory()?.let { verified(it) } == true) return@withContext
            if (freeBytes(root) < bundle.archiveBytes + bundle.unpackedBytes + 32L * 1024 * 1024)
                throw VoiceResourceException("Espaço insuficiente. Libere cerca de 800 MB e tente obter as vozes novamente. Seus dados foram preservados.")
            val staging = File(root, "staging-${UUID.randomUUID()}")
            ensureDirectory(staging)
            try {
                val archive = File(staging, "download.tar.bz2")
                download().use { input -> FileOutputStream(archive).use { output ->
                    val digest = MessageDigest.getInstance("SHA-256")
                    val buffer = ByteArray(65536)
                    var received = 0L
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val count = input.read(buffer)
                        if (count < 0) break
                        received += count
                        if (received > bundle.archiveBytes) invalid()
                        output.write(buffer, 0, count)
                        digest.update(buffer, 0, count)
                        progress(received, bundle.archiveBytes)
                    }
                    output.fd.sync()
                    if (received != bundle.archiveBytes || hex(digest.digest()) != bundle.sha256) invalid()
                } }
                val extracted = File(staging, "resources").apply { ensureDirectory(this) }
                extract(archive, extracted)
                if (!verified(extracted)) invalid()
                currentCoroutineContext().ensureActive()
                val destination = File(root, "installed-${UUID.randomUUID()}")
                Files.move(extracted.toPath(), destination.toPath(), StandardCopyOption.ATOMIC_MOVE)
                val next = File(staging, "current")
                FileOutputStream(next).use { it.write(destination.name.toByteArray(Charsets.UTF_8)); it.fd.sync() }
                Files.move(next.toPath(), pointer.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
                // A crash before publication leaves an unreferenced directory, never a partial current one.
                cleanAbandoned(destination, keepStaging = staging)
            } finally { staging.deleteRecursively() }
        }
    }
    private fun abandoned(current: File?): List<File> = root.listFiles()?.filter {
        it != current && (it.name.startsWith("staging-") || it.name.matches(Regex("installed-[a-f0-9-]{36}")))
    } ?: emptyList()
    private fun cleanAbandoned(current: File?, keepStaging: File? = null) {
        // Shared by every repository instance for this root: inspection cannot erase an active download.
        abandoned(current).filter { it != keepStaging }.forEach { file ->
            if (file.canonicalPath.startsWith(root.canonicalPath + File.separator)) file.deleteRecursively()
        }
    }
    private suspend fun extract(archive: File, destination: File) {
        val expected = bundle.files.associateBy { it.path }
        val seen = mutableSetOf<String>()
        TarArchiveInputStream(BZip2CompressorInputStream(archive.inputStream().buffered())).use { tar ->
            while (true) {
                currentCoroutineContext().ensureActive()
                val entry = tar.nextEntry ?: break
                val name = entry.name.removeSuffix("/")
                if (entry.isDirectory) {
                    if (name != "kokoro-multi-lang-v1_0" && !name.startsWith("kokoro-multi-lang-v1_0/")) invalid()
                    continue
                }
                if (!entry.isFile || !name.startsWith("kokoro-multi-lang-v1_0/")) invalid()
                val relative = name.removePrefix("kokoro-multi-lang-v1_0/")
                val record = expected[relative] ?: invalid()
                val file = File(destination, relative)
                if (!file.canonicalPath.startsWith(destination.canonicalPath + File.separator) ||
                    !seen.add(relative) || record.size != entry.size) invalid()
                ensureDirectory(file.parentFile!!)
                FileOutputStream(file).use { output ->
                    val buffer = ByteArray(65536)
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val count = tar.read(buffer)
                        if (count < 0) break
                        output.write(buffer, 0, count)
                    }
                    output.fd.sync()
                }
            }
        }
        if (seen != expected.keys) invalid()
    }
    private suspend fun verified(directory: File): Boolean {
        for (record in bundle.files) {
            currentCoroutineContext().ensureActive()
            val file = File(directory, record.path)
            if (!file.isFile || file.length() != record.size) return false
            val digest = MessageDigest.getInstance("SHA-256")
            file.inputStream().use { input ->
                val buffer = ByteArray(65536)
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val count = input.read(buffer)
                    if (count < 0) break
                    digest.update(buffer, 0, count)
                }
            }
            if (hex(digest.digest()) != record.sha256) return false
        }
        return true
    }
    private fun size(directory: File?): Long = directory?.walkTopDown()?.filter { it.isFile }?.sumOf { it.length() } ?: 0
    private fun hex(bytes: ByteArray) = bytes.joinToString("") { "%02x".format(it) }
    private fun invalid(): Nothing = throw VoiceResourceException("O pacote de vozes está incompleto ou inválido. Tente obter novamente com uma conexão estável.")
}

class FileVoiceSelection(private val file: File) : VoiceSelection {
    override suspend fun read(): LocalVoice = withContext(Dispatchers.IO) {
        if (!file.exists()) LocalVoice.ALEX else LocalVoice.entries.firstOrNull { it.name == file.readText() }
            ?: throw VoiceResourceException("Não foi possível ler a escolha de voz. Selecione uma voz novamente para recuperá-la.")
    }
    override suspend fun write(voice: LocalVoice) = withContext(Dispatchers.IO) {
        synchronized(RestorePublication.selectionLock(file)) {
            RestorePublication.checkSelectionWritable(file)
            ensureDirectory(file.parentFile!!)
            val next = File.createTempFile("selection-", ".tmp", file.parentFile)
            try {
                FileOutputStream(next).use { it.write(voice.name.toByteArray(Charsets.UTF_8)); it.fd.sync() }
                Files.move(next.toPath(), file.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
                Unit
            } finally { next.delete() }
        }
    }
}

private fun ensureDirectory(directory: File) {
    if (!directory.isDirectory && !directory.mkdirs()) throw IOException("Cannot create voice storage")
}
