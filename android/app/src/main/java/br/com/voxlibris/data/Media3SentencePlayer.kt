package br.com.voxlibris.data

import android.content.Context
import android.net.Uri
import androidx.media3.common.*
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.media3.datasource.BaseDataSource
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import br.com.voxlibris.reader.AudioClip
import br.com.voxlibris.reader.PlayerPosition
import br.com.voxlibris.reader.SentencePlayer
import java.io.File
import java.io.RandomAccessFile
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull

/** Main-thread Media3 adapter. currentPosition is already media time at every playback speed. */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class Media3SentencePlayer(private val context: Context) : SentencePlayer {
    private var player: ExoPlayer? = null
    private var interrupted = false
    private var failure: PlaybackException? = null
    private var ready: CompletableDeferred<Unit>? = null

    override suspend fun play(file: File, offsetMs: Long, speed: Float) = start(file, null, offsetMs, speed)
    override suspend fun playPrepared(clip: AudioClip, offsetMs: Long, speed: Float) = start(clip.file, clip, offsetMs, speed)
    override fun adjustSpeed(speed: Float) { player?.setPlaybackParameters(PlaybackParameters(speed, 1.0f)) }

    private suspend fun start(file: File, clip: AudioClip?, offsetMs: Long, speed: Float) {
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
        if (clip == null) audio.setMediaItem(MediaItem.fromUri(Uri.fromFile(file)), offsetMs)
        else {
            val source = ProgressiveMediaSource.Factory(DataSource.Factory { PackedOpusSource(clip) })
                .createMediaSource(MediaItem.fromUri(Uri.fromFile(file)))
            audio.setMediaSource(source, offsetMs)
        }
        audio.setPlaybackParameters(PlaybackParameters(speed, 1.0f))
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

/** Exposes one indexed Ogg stream as its own seekable media, without unpacking/copying it. */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
private class PackedOpusSource(private val clip: AudioClip) : BaseDataSource(false) {
    private var input: RandomAccessFile? = null
    private var remaining = 0L
    override fun open(dataSpec: DataSpec): Long {
        transferInitializing(dataSpec)
        require(dataSpec.position <= clip.byteLength)
        val available = clip.byteLength - dataSpec.position
        remaining = if (dataSpec.length == C.LENGTH_UNSET.toLong()) available else minOf(available, dataSpec.length)
        val opened = RandomAccessFile(clip.file, "r")
        try {
            check(clip.byteOffset <= opened.length() - clip.byteLength)
            opened.seek(clip.byteOffset + dataSpec.position)
            input = opened
            transferStarted(dataSpec)
            return remaining
        } catch (error: Exception) { opened.close(); throw error }
    }
    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        if (remaining == 0L) return C.RESULT_END_OF_INPUT
        val count = input!!.read(buffer, offset, minOf(length.toLong(), remaining).toInt())
        check(count >= 0) { "Áudio preparado incompleto. Prepare novamente este trecho." }
        remaining -= count; bytesTransferred(count)
        return count
    }
    override fun getUri(): Uri = Uri.fromFile(clip.file)
    override fun close() {
        val opened = input ?: return
        input = null
        try { opened.close() } finally { transferEnded() }
    }
}
