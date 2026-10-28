package br.com.voxlibris.data

import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.BaseDataSource
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import br.com.voxlibris.reader.AudioClip
import java.io.File
import java.io.RandomAccessFile

/**
 * Exposes one indexed Ogg/Opus stream from a preparation pack as its own seekable media.
 *
 * The playback service owns the ExoPlayer instance, so the clip cannot be passed as an object.
 * Its file, byte offset and length travel in the URI instead; the bytes stay in the original pack
 * and are never unpacked or copied. Media3 asks for ranges relative to the clip, so the reported
 * position is media time inside that sentence.
 */
@OptIn(UnstableApi::class)
class PackedAudioDataSource : BaseDataSource(false) {
    private var input: RandomAccessFile? = null
    private var remaining = 0L
    private var uri: Uri? = null

    override fun open(dataSpec: DataSpec): Long {
        transferInitializing(dataSpec)
        require(dataSpec.uri.scheme == SCHEME) { "Endereço de áudio preparado inválido." }
        val path = dataSpec.uri.getQueryParameter(PATH) ?: error("Áudio preparado sem arquivo. Prepare novamente este trecho.")
        val offset = dataSpec.uri.getQueryParameter(OFFSET)?.toLongOrNull()
            ?: error("Áudio preparado sem deslocamento. Prepare novamente este trecho.")
        val length = dataSpec.uri.getQueryParameter(LENGTH)?.toLongOrNull()
            ?: error("Áudio preparado sem comprimento. Prepare novamente este trecho.")
        require(offset >= 0 && length > 0 && dataSpec.position in 0..length) {
            "Áudio preparado incompleto. Prepare novamente este trecho."
        }
        val available = length - dataSpec.position
        remaining = if (dataSpec.length == C.LENGTH_UNSET.toLong()) available else minOf(available, dataSpec.length)
        val opened = RandomAccessFile(File(path), "r")
        try {
            check(offset <= opened.length() - length) { "Áudio preparado incompleto. Prepare novamente este trecho." }
            opened.seek(offset + dataSpec.position)
            input = opened
            uri = dataSpec.uri
            transferStarted(dataSpec)
            return remaining
        } catch (error: Exception) {
            opened.close()
            throw error
        }
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        if (remaining == 0L) return C.RESULT_END_OF_INPUT
        val count = input!!.read(buffer, offset, minOf(length.toLong(), remaining).toInt())
        check(count >= 0) { "Áudio preparado incompleto. Prepare novamente este trecho." }
        remaining -= count
        bytesTransferred(count)
        return count
    }

    override fun getUri(): Uri? = uri

    override fun close() {
        val opened = input ?: return
        input = null
        uri = null
        try {
            opened.close()
        } finally {
            transferEnded()
        }
    }

    class Factory : DataSource.Factory {
        override fun createDataSource(): DataSource = PackedAudioDataSource()
    }

    companion object {
        const val SCHEME = "voxlibris-packed"
        private const val PATH = "path"
        private const val OFFSET = "offset"
        private const val LENGTH = "length"

        fun clipUri(clip: AudioClip): Uri = Uri.Builder().scheme(SCHEME).authority("clip")
            .appendQueryParameter(PATH, clip.file.absolutePath)
            .appendQueryParameter(OFFSET, clip.byteOffset.toString())
            .appendQueryParameter(LENGTH, clip.byteLength.toString())
            .build()
    }
}
