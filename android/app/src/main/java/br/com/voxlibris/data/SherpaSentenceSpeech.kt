package br.com.voxlibris.data

import br.com.voxlibris.reader.AudioSegment
import br.com.voxlibris.reader.SentenceSpeech
import br.com.voxlibris.voice.VoiceResourceException
import com.k2fsa.sherpa.onnx.*
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Bounded, regenerable immediate audio. Never mixes player speed with synthesis speed. */
class SherpaSentenceSpeech(private val resources: FileVoiceResources, private val directory: File) : SentenceSpeech {
    override val configuration = "sherpa-1.12.32:kokoro-60703707bc05ccd48d60e1eb723f38b07d6e474795a0b6a588d7220400e0f7a4:pt-br:cpu4:base1.0:pcm24k:dom-index1"
    private val synthesis = Mutex()
    private var engine: OfflineTts? = null

    override suspend fun audio(segment: AudioSegment): File = withContext(Dispatchers.IO) {
        synthesis.withLock {
            require(segment.configuration == configuration)
            check(directory.isDirectory || directory.mkdirs())
            val target = File(directory, "${segment.id}.wav")
            val checksum = File(directory, "${segment.id}.sha256")
            if (target.isFile && checksum.isFile && checksum.readText() == digest(target)) {
                target.setLastModified(System.currentTimeMillis())
                return@withLock target
            }
            if (engine == null) {
                if (!resources.inspect().available) throw VoiceResourceException(
                    "Obtenha os recursos em Perfil → Vozes offline para ouvir. A leitura visual continua disponível.")
                val root = resources.directory() ?: throw VoiceResourceException("Verifique as vozes em Perfil → Vozes offline.")
                engine = OfflineTts(config = OfflineTtsConfig(model = OfflineTtsModelConfig(
                    kokoro = OfflineTtsKokoroModelConfig(model = File(root, "model.onnx").path,
                        voices = File(root, "voices.bin").path, tokens = File(root, "tokens.txt").path,
                        dataDir = File(root, "espeak-ng-data").path, lang = "pt-br"),
                    numThreads = 4, debug = false, provider = "cpu")))
                check(engine!!.numSpeakers() == 54 && engine!!.sampleRate() == 24000)
            }
            if (directory.usableSpace < 64L * 1024 * 1024)
                throw VoiceResourceException("Falta espaço para narrar. Libere espaço e toque Ouvir novamente. Seu documento e ponto foram preservados.")
            if (segment.sentence.text.length > 12000)
                throw VoiceResourceException("Esta sentença é longa demais para a narração imediata. Continue pela leitura visual ou escolha outra posição.")
            val temporary = File.createTempFile("sentence-", ".wav", directory)
            try {
                val context = currentCoroutineContext()
                val audio = engine!!.generateWithCallback(segment.sentence.text, segment.voice.speaker, 1.0f, NarrationCallback(context))
                context.ensureActive()
                if (audio.samples.isEmpty() || audio.samples.any { !it.isFinite() } || !audio.save(temporary.path))
                    throw VoiceResourceException("Não foi possível gerar áudio. Confira o espaço livre e verifique as vozes antes de tentar novamente.")
                val hash = digest(temporary)
                Files.move(temporary.toPath(), target.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
                checksum.writeText(hash)
                // Keep a small working window; preparation and its packed Opus index are separate.
                directory.listFiles()?.filter { it.extension == "wav" && it != target }
                    ?.sortedByDescending { it.lastModified() }?.drop(3)?.forEach {
                        it.delete(); File(directory, "${it.nameWithoutExtension}.sha256").delete()
                    }
                target
            } finally { temporary.delete() }
        }
    }

    private fun digest(file: File): String {
        val hash = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(65536)
            while (true) { val count = input.read(buffer); if (count < 0) break; hash.update(buffer, 0, count) }
        }
        return hash.digest().joinToString("") { "%02x".format(it) }
    }

    override suspend fun close() = withContext(Dispatchers.IO) {
        synthesis.withLock { engine?.release(); engine = null }
    }
}

// Typed invoke(float[]): Integer is required by Sherpa JNI, including when R8 is enabled.
@androidx.annotation.Keep
private class NarrationCallback(private val context: kotlin.coroutines.CoroutineContext) : (FloatArray) -> Int {
    override fun invoke(samples: FloatArray): Int = if (context.isActive) 1 else 0
}
