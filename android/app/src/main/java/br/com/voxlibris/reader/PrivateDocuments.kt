package br.com.voxlibris.reader

import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/** Immutable, content-addressed files. A database commit never points at a partial copy. */
class PrivateDocuments(private val directory: File) {
    suspend fun stage(source: () -> InputStream): File {
        check(directory.isDirectory || directory.mkdirs())
        val temporary = File.createTempFile("import-", ".epub", directory)
        try {
            source().use { input -> FileOutputStream(temporary).use { output ->
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val count = input.read(buffer)
                    if (count < 0) break
                    output.write(buffer, 0, count)
                }
                output.fd.sync()
            } }
            return temporary
        } catch (error: Throwable) { temporary.delete(); throw error }
    }

    fun file(sha256: String, format: String = "EPUB"): File {
        require(sha256.matches(Regex("[a-f0-9]{64}")))
        require(format == "EPUB" || format == "PDF")
        return File(directory, "$sha256.${format.lowercase(java.util.Locale.ROOT)}")
    }

    fun publish(staged: File, sha256: String, format: String = "EPUB") {
        val destination = file(sha256, format)
        if (destination.exists() && digest(destination) == sha256) return
        Files.move(staged.toPath(), destination.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
    }

    fun digest(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) { val count = input.read(buffer); if (count < 0) break; digest.update(buffer, 0, count) }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }
}
