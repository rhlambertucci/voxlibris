package br.com.voxlibris

import android.media.MediaMetadataRetriever
import android.os.Build
import androidx.test.platform.app.InstrumentationRegistry
import br.com.voxlibris.data.*
import br.com.voxlibris.voice.*
import java.io.File
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test

/** Opt-in real downloads/native synthesis; never counts as physical or listening acceptance. */
class VoiceIntegrationTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private fun optIn() = assumeTrue(InstrumentationRegistry.getArguments().getString("voicesLive") == "true")
    private fun resources(download: () -> java.io.InputStream) = FileVoiceResources(
        File(context.filesDir, "voice-resources"), VoiceBundle.kokoro(context.assets.open("voices/kokoro-v1.0.tsv")), download)

    @Test fun downloadVerifiedResources() = runBlocking {
        optIn()
        val voices = LocalVoices(resources(VoiceDownload::open), FileVoiceSelection(File(context.filesDir, "qa/voice-choice")))
        voices.install()
        assertTrue(voices.state.value.message, voices.state.value.available)
        assertEquals(401239297L, voices.state.value.installedBytes)
    }

    @Test fun generateThreeOfflineSamples() = runBlocking {
        optIn()
        val offline = resources { throw AssertionError("Offline synthesis must not download") }
        assertTrue("Install resources with downloadVerifiedResources first", offline.inspect().available)
        val directory = File(context.getExternalFilesDir(null), "qa/voices")
        val samples = SherpaVoiceSamples(offline, directory)
        val results = JSONArray()
        for (voice in LocalVoice.entries) {
            val start = android.os.SystemClock.elapsedRealtime()
            val file = samples.generate(voice)
            val elapsed = android.os.SystemClock.elapsedRealtime() - start
            val metadata = MediaMetadataRetriever()
            val duration = try {
                metadata.setDataSource(file.path)
                metadata.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)!!.toLong()
            } finally { metadata.release() }
            assertTrue("Must contain audible-duration audio", duration > 1000)
            val bytes = file.readBytes()
            assertEquals("RIFF", bytes.copyOfRange(0, 4).toString(Charsets.US_ASCII))
            assertTrue("PCM must not be silence", bytes.drop(44).any { it != 0.toByte() })
            results.put(JSONObject().put("voice", voice.name).put("speaker", voice.speaker)
                .put("file", file.name).put("bytes", file.length()).put("durationMs", duration).put("generationMs", elapsed))
        }
        File(directory, "evidence.json").writeText(JSONObject().put("device", Build.MODEL)
            .put("sdk", Build.VERSION.SDK_INT).put("abis", Build.SUPPORTED_ABIS.joinToString())
            .put("engine", "Sherpa-ONNX 1.12.32").put("model", "Kokoro 82M v1.0")
            .put("speed", 1.0).put("text", SherpaVoiceSamples.TEXT).put("samples", results)
            .put("physicalAcceptance", false).put("listeningAcceptance", false).toString(2))
    }
}
