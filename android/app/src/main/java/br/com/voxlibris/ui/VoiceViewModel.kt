package br.com.voxlibris.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import br.com.voxlibris.data.*
import br.com.voxlibris.voice.*
import java.io.File
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

data class SampleState(val generating: Boolean = false, val playing: Boolean = false,
    val bytes: Long = 0, val message: String? = null)

class VoiceViewModel @JvmOverloads constructor(application: Application,
    storageRoot: File = application.filesDir,
    download: () -> java.io.InputStream = VoiceDownload::open,
) : AndroidViewModel(application) {
    private val resources = FileVoiceResources(File(storageRoot, "voice-resources"),
        VoiceBundle.kokoro(application.assets.open("voices/kokoro-v1.0.tsv")), download)
    private val voices = LocalVoices(resources, FileVoiceSelection(File(storageRoot, "settings/local-voice")))
    private val samples = SherpaVoiceSamples(resources, File(storageRoot, "audio/voice-samples"))
    val state = voices.state
    private val mutableSample = MutableStateFlow(SampleState())
    val sample = mutableSample.asStateFlow()
    private var operation: Job? = null
    private var synthesis: Job? = null
    private var player: ExoPlayer? = null

    init { reload() }
    fun reload() {
        if (operation?.isActive == true || synthesis?.isActive == true) return
        operation = viewModelScope.launch {
            voices.load()
            mutableSample.value = mutableSample.value.copy(bytes = withContext(Dispatchers.IO) { samples.bytes() })
        }
    }
    fun select(voice: LocalVoice) {
        if (state.value.busy || sample.value.generating) return
        stopPlayback()
        mutableSample.value = mutableSample.value.copy(message = null)
        viewModelScope.launch { voices.select(voice) }
    }
    fun install() {
        if (state.value.busy || sample.value.generating) return
        stopPlayback()
        operation = viewModelScope.launch { voices.install() }
    }
    fun cancel() { operation?.cancel() }
    fun audition() {
        if (state.value.busy || sample.value.generating || !state.value.available) return
        stopPlayback()
        mutableSample.value = mutableSample.value.copy(generating = true, message = null)
        val voice = state.value.selected
        synthesis = viewModelScope.launch {
            try {
                val file = samples.generate(voice)
                ensureActive()
                mutableSample.value = mutableSample.value.copy(bytes = withContext(Dispatchers.IO) { samples.bytes() })
                val audio = ExoPlayer.Builder(getApplication()).build()
                player = audio
                audio.setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_SPEECH).build(), true)
                audio.setHandleAudioBecomingNoisy(true)
                audio.addListener(object : Player.Listener {
                    override fun onPlaybackStateChanged(playbackState: Int) {
                        if (playbackState == Player.STATE_ENDED)
                            mutableSample.value = mutableSample.value.copy(playing = false)
                    }
                    override fun onPlayerError(error: PlaybackException) {
                        mutableSample.value = mutableSample.value.copy(playing = false,
                            message = "Não foi possível reproduzir. Confira a saída e o volume de mídia e tente ouvir novamente.")
                    }
                    override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                        if (reason == Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_FOCUS_LOSS ||
                            reason == Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_BECOMING_NOISY) stopPlayback()
                    }
                })
                audio.setMediaItem(MediaItem.fromUri(android.net.Uri.fromFile(file)))
                audio.prepare()
                audio.play()
                mutableSample.value = mutableSample.value.copy(playing = true,
                    message = "Amostra de ${voice.label}, gerada neste aparelho em 1,0×.")
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (error: VoiceResourceException) { mutableSample.value = mutableSample.value.copy(message = error.message) }
            catch (_: Exception) { mutableSample.value = mutableSample.value.copy(message = "Não foi possível gerar a amostra. Verifique os recursos e o espaço livre e tente novamente.") }
            catch (_: LinkageError) { mutableSample.value = mutableSample.value.copy(message = "O motor de voz não abriu neste aparelho. Atualize o aplicativo e tente novamente.") }
            finally { mutableSample.value = mutableSample.value.copy(generating = false) }
        }
    }
    fun stopPlayback() {
        player?.release()
        player = null
        mutableSample.value = mutableSample.value.copy(playing = false)
    }
    fun leave() { operation?.cancel(); synthesis?.cancel(); stopPlayback() }
    override fun onCleared() { leave() }
}
