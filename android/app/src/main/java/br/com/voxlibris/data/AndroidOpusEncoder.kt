package br.com.voxlibris.data

import android.media.*
import android.os.Build
import br.com.voxlibris.reader.EncodedAudio
import br.com.voxlibris.reader.PreparedAudioEncoder
import java.io.File
import java.io.RandomAccessFile
import kotlinx.coroutines.*

/** Platform Opus encoder, mono PCM16 WAV in, nominal 32 kbps Ogg out. No network or native dependency. */
class AndroidOpusEncoder(private val directory: File) : PreparedAudioEncoder {
    override suspend fun encode(wav: File): EncodedAudio = withContext(Dispatchers.IO) {
        if (Build.VERSION.SDK_INT < 29) error("O preparo Opus requer Android 10 ou posterior. Use a leitura imediata em 0,9×/1,0×.")
        check(directory.isDirectory || directory.mkdirs())
        // One bounded temporary per encoder, overwritten after cancellation/process death.
        val output = File(directory, "encoding.ogg")
        output.delete()
        try {
            RandomAccessFile(wav, "r").use { input ->
                val header = ByteArray(12).also { input.readFully(it) }
                check(String(header, 0, 4, Charsets.US_ASCII) == "RIFF" && String(header, 8, 4, Charsets.US_ASCII) == "WAVE")
                var sampleRate = 0
                var dataOffset = 0L
                var dataLength = 0L
                while (input.filePointer + 8 <= input.length()) {
                    val tag = ByteArray(4).also { input.readFully(it) }.toString(Charsets.US_ASCII)
                    val length = Integer.reverseBytes(input.readInt()).toLong() and 0xffffffffL
                    val next = input.filePointer + length + length % 2
                    check(next <= input.length() + 1)
                    if (tag == "fmt ") {
                        check(length >= 16)
                        check(java.lang.Short.reverseBytes(input.readShort()).toInt() == 1) { "O áudio de origem precisa ser PCM16." }
                        check(java.lang.Short.reverseBytes(input.readShort()).toInt() == 1)
                        sampleRate = Integer.reverseBytes(input.readInt())
                        input.skipBytes(6)
                        check(java.lang.Short.reverseBytes(input.readShort()).toInt() == 16)
                    }
                    if (tag == "data") { dataOffset = input.filePointer; dataLength = length; break }
                    input.seek(next)
                }
                check(sampleRate == 24000 && dataLength > 0 && dataLength % 2 == 0L)
                val codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_OPUS)
                try {
                    val format = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_OPUS, sampleRate, 1).apply {
                        setInteger(MediaFormat.KEY_BIT_RATE, 32000)
                        setInteger(MediaFormat.KEY_PCM_ENCODING, AudioFormat.ENCODING_PCM_16BIT)
                    }
                    codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                    codec.start()
                    val muxer = MediaMuxer(output.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_OGG)
                    var track = -1
                    try {
                        input.seek(dataOffset)
                        var read = 0L
                        var inputEnded = false
                        var outputEnded = false
                        val info = MediaCodec.BufferInfo()
                        var lastProgress = System.nanoTime()
                        while (!outputEnded) {
                            currentCoroutineContext().ensureActive()
                            check(System.nanoTime() - lastProgress < 15_000_000_000L) { "O codificador não respondeu. Retome o preparo; segmentos confirmados foram preservados." }
                            if (!inputEnded) {
                                val index = codec.dequeueInputBuffer(10000)
                                if (index >= 0) {
                                    val buffer = codec.getInputBuffer(index)!!.apply { clear() }
                                    val count = minOf(buffer.remaining().toLong(), dataLength - read).toInt() and -2
                                    if (count > 0) {
                                        val bytes = ByteArray(count); input.readFully(bytes); buffer.put(bytes)
                                    }
                                    inputEnded = count == 0
                                    codec.queueInputBuffer(index, 0, count, read / 2 * 1000000 / sampleRate,
                                        if (inputEnded) MediaCodec.BUFFER_FLAG_END_OF_STREAM else 0)
                                    read += count; lastProgress = System.nanoTime()
                                }
                            }
                            val index = codec.dequeueOutputBuffer(info, 10000)
                            if (index == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                                track = muxer.addTrack(codec.outputFormat); muxer.start(); lastProgress = System.nanoTime()
                            } else if (index >= 0) {
                                try {
                                    if (info.size > 0 && info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0) {
                                        check(track >= 0)
                                        muxer.writeSampleData(track, codec.getOutputBuffer(index)!!, info)
                                    }
                                    outputEnded = info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0
                                } finally { codec.releaseOutputBuffer(index, false) }
                                lastProgress = System.nanoTime()
                            }
                        }
                        check(track >= 0)
                        muxer.stop()
                    } finally { muxer.release() }
                } finally { codec.release() }
                check(output.length() > 0)
                EncodedAudio(output, dataLength / 2 * 1000 / sampleRate)
            }
        } catch (error: Exception) { output.delete(); throw error }
    }
}
