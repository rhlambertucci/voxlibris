package br.com.voxlibris.data

import android.content.Context
import android.net.Uri
import androidx.media3.common.*
import androidx.media3.exoplayer.ExoPlayer
import br.com.voxlibris.reader.PlayerPosition
import br.com.voxlibris.reader.SentencePlayer
import java.io.File
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull

/** Main-thread Media3 adapter. currentPosition is already media time at every playback speed. */
class Media3SentencePlayer(private val context: Context) : SentencePlayer {
    private var player: ExoPlayer? = null
    private var interrupted = false
    private var failure: PlaybackException? = null
    private var ready: CompletableDeferred<Unit>? = null

    override suspend fun play(file: File, offsetMs: Long, speed: Float) {
        val audio = player ?: ExoPlayer.Builder(context).build().also { created ->
            player = created
            created.setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA)
                .setContentType(C.AUDIO_CONTENT_TYPE_SPEECH).build(), true)
            created.setHandleAudioBecomingNoisy(true)
            created.addListener(object : Player.Listener {
                override fun onPlayerError(error: PlaybackException) { failure = error; ready?.complete(Unit) }
                override fun onIsPlayingChanged(isPlaying: Boolean) { if (isPlaying) ready?.complete(Unit) }
                override fun onPlaybackStateChanged(playbackState: Int) {
                    if (playbackState == Player.STATE_ENDED) ready?.complete(Unit)
                }
                override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                    if (reason == Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_FOCUS_LOSS ||
                        reason == Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_BECOMING_NOISY) {
                        interrupted = true
                        ready?.complete(Unit)
                        created.pause()
                    }
                }
                override fun onPlaybackSuppressionReasonChanged(playbackSuppressionReason: Int) {
                    if (playbackSuppressionReason != Player.PLAYBACK_SUPPRESSION_REASON_NONE) {
                        interrupted = true
                        ready?.complete(Unit)
                        created.pause()
                    }
                }
            })
        }
        interrupted = false; failure = null
        val started = CompletableDeferred<Unit>()
        ready = started
        audio.setMediaItem(MediaItem.fromUri(Uri.fromFile(file)), offsetMs)
        audio.setPlaybackSpeed(speed)
        audio.prepare()
        audio.play()
        check(withTimeoutOrNull(10000) { started.await(); true } == true) {
            "A reprodução demorou demais para iniciar. Confira a saída de áudio e toque Ouvir para tentar novamente. O ponto foi preservado."
        }
    }
    override fun position(): PlayerPosition {
        failure?.let { throw IllegalStateException("Não foi possível reproduzir. Confira a saída de áudio e tente Ouvir novamente.", it) }
        val audio = player ?: return PlayerPosition(0)
        return PlayerPosition(audio.currentPosition.coerceAtLeast(0), audio.isPlaying,
            audio.playbackState == Player.STATE_ENDED, interrupted)
    }
    override fun pause() { player?.pause() }
    override fun release() { player?.release(); player = null }
}
