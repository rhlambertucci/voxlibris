package br.com.voxlibris.data

import br.com.voxlibris.voice.LocalVoice
import br.com.voxlibris.voice.VoiceResourceException
import com.k2fsa.sherpa.onnx.*
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext

/** Only this fixed, non-personal text is used for voice auditions. */
class SherpaVoiceSamples(private val resources: FileVoiceResources, private val directory: File) {
    companion object {
        const val TEXT = "Ao abrir o livro, encontrei uma nova história. A manhã estava tranquila, e as palavras convidavam a continuar a leitura."
    }
    suspend fun generate(voice: LocalVoice): File = withContext(Dispatchers.IO) {
        if (!resources.inspect().available) throw VoiceResourceException("As vozes estão ausentes ou inválidas. Obtenha os recursos para ouvir uma amostra offline.")
        val root = resources.directory() ?: throw VoiceResourceException("Obtenha os recursos de voz novamente.")
        check(directory.isDirectory || directory.mkdirs())
        directory.listFiles()?.filter { it.name.startsWith("sample-") }?.forEach { it.delete() }
        if (directory.usableSpace < 8L * 1024 * 1024)
            throw VoiceResourceException("Falta espaço para a amostra. Libere alguns megabytes e tente novamente.")
        val context = currentCoroutineContext()
        var engine: OfflineTts? = null
        val temporary = File.createTempFile("sample-", ".wav", directory)
        try {
            context.ensureActive()
            engine = OfflineTts(config = OfflineTtsConfig(model = OfflineTtsModelConfig(
                kokoro = OfflineTtsKokoroModelConfig(model = File(root, "model.onnx").path,
                    voices = File(root, "voices.bin").path, tokens = File(root, "tokens.txt").path,
                    dataDir = File(root, "espeak-ng-data").path, lang = "pt-br"),
                numThreads = 4, debug = false, provider = "cpu")))
            context.ensureActive()
            if (engine.numSpeakers() != 54 || engine.sampleRate() != 24000)
                throw VoiceResourceException("O motor não reconheceu estes recursos. Tente verificar as vozes novamente.")
            val audio = engine.generateWithCallback(TEXT, voice.speaker, 1.0f, VoiceSampleCallback(context))
            context.ensureActive()
            if (audio.samples.isEmpty() || audio.samples.any { !it.isFinite() } || !audio.save(temporary.path))
                throw VoiceResourceException("Não foi possível gerar a amostra. Confira o espaço livre e tente novamente.")
            val target = File(directory, "kokoro-v1.0-${voice.name.lowercase(java.util.Locale.ROOT)}.wav")
            Files.move(temporary.toPath(), target.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
            target
        } finally { engine?.release(); temporary.delete() }
    }
    fun bytes(): Long = directory.listFiles()?.filter { it.isFile && it.name.startsWith("kokoro-v1.0-") }
        ?.sumOf { it.length() } ?: 0
}

// Sherpa JNI reflects invoke(float[]): Integer. Kotlin's invokedynamic lambdas expose only
// invoke(Object), which aborts Android's JNI. Keep the typed method, including under R8.
@androidx.annotation.Keep
private class VoiceSampleCallback(private val context: kotlin.coroutines.CoroutineContext) : (FloatArray) -> Int {
    override fun invoke(samples: FloatArray): Int = if (context.isActive) 1 else 0
}
