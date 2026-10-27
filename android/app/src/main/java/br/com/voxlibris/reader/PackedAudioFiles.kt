package br.com.voxlibris.reader

import java.io.File
import java.io.RandomAccessFile
import java.security.MessageDigest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** One append-only pack per preparation, with individually indexed Ogg/Opus streams. */
class PackedAudioFiles(private val directory: File) {
    private fun pack(id: String): File {
        require(id.matches(Regex("[a-zA-Z0-9-]+")))
        check(directory.isDirectory || directory.mkdirs()) { "Não foi possível abrir o áudio preparado. Libere espaço e tente novamente." }
        return File(directory, "$id.pack")
    }
    suspend fun requireSpace() = withContext(Dispatchers.IO) {
        check(directory.isDirectory || directory.mkdirs())
        check(directory.usableSpace >= 64L * 1024 * 1024) {
            "Falta espaço para preparar áudio. Libere espaço e retome; documentos, dados e segmentos confirmados foram preservados."
        }
    }
    suspend fun append(pack: String, id: String, encoded: EncodedAudio, startMs: Long): CachedAudio = withContext(Dispatchers.IO) {
        requireSpace()
        require(encoded.durationMs > 0 && encoded.file.length() > 0)
        RandomAccessFile(pack(pack), "rw").use { target ->
            val offset = target.length()
            val hash = MessageDigest.getInstance("SHA-256")
            try {
                target.seek(offset)
                encoded.file.inputStream().use { input ->
                    val buffer = ByteArray(65536)
                    while (true) {
                        val count = input.read(buffer); if (count < 0) break
                        target.write(buffer, 0, count); hash.update(buffer, 0, count)
                    }
                }
                target.fd.sync()
                CachedAudio(id, pack, offset, target.length() - offset, encoded.durationMs, startMs,
                    hash.digest().joinToString("") { "%02x".format(it) })
            } catch (error: Exception) { target.setLength(offset); throw error }
        }
    }
    suspend fun clip(cached: CachedAudio): AudioClip? = withContext(Dispatchers.IO) {
        val file = pack(cached.pack)
        if (!file.isFile || cached.byteOffset < 0 || cached.byteLength <= 0 ||
            cached.byteOffset > file.length() - cached.byteLength) return@withContext null
        val hash = MessageDigest.getInstance("SHA-256")
        RandomAccessFile(file, "r").use { input ->
            input.seek(cached.byteOffset)
            var left = cached.byteLength
            val buffer = ByteArray(65536)
            while (left > 0) {
                val count = input.read(buffer, 0, minOf(left, buffer.size.toLong()).toInt())
                if (count < 0) return@withContext null
                hash.update(buffer, 0, count); left -= count
            }
        }
        if (hash.digest().joinToString("") { "%02x".format(it) } != cached.sha256) null
        else AudioClip(file, cached.byteOffset, cached.byteLength, cached.durationMs)
    }
    suspend fun recover(id: String, confirmed: List<CachedAudio>) = withContext(Dispatchers.IO) {
        val file = pack(id)
        val end = confirmed.maxOfOrNull { it.byteOffset + it.byteLength } ?: 0
        if (file.isFile && file.length() > end) RandomAccessFile(file, "rw").use { it.setLength(end); it.fd.sync() }
    }
}
