package br.com.voxlibris.data

import android.content.ComponentName
import android.content.Context
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.annotation.OptIn
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaController
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionToken
import br.com.voxlibris.playback.PlaybackService
import br.com.voxlibris.reader.AudioClip
import br.com.voxlibris.reader.PlaybackDescription
import br.com.voxlibris.reader.PlayerPosition
import br.com.voxlibris.reader.SentencePlayer
import java.io.File
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Main-thread Media3 client for [PlaybackService].
 *
 * Playback lives in a media service so screen-off and Bluetooth playback do not depend on the
 * activity. This adapter keeps the narration contract unchanged: [play] returns when audio starts,
 * ends, fails or is interrupted, and [position] is already media time at every speed.
 */
@OptIn(UnstableApi::class)
class Media3SentencePlayer(private val context: Context) : SentencePlayer {
    private var controller: MediaController? = null
    private var connected = false
    private var appPlayCommands = 0
    private var interrupted = false
    private var failure: PlaybackException? = null
    private var ready: CompletableDeferred<Unit>? = null
    private var lastPosition = 0L
    private var description = PlaybackDescription()
    private var activityBookId: String? = null

    /** Invoked when play was requested by a media controller (notification, headset or car). */
    var externalPlay: (() -> Unit)? = null

    override fun describe(description: PlaybackDescription) {
        this.description = description
        val audio = controller?.takeIf { connected && it.isConnected } ?: return
        sendActivity(audio, description.bookId)
    }

    override suspend fun play(file: File, offsetMs: Long, speed: Float) =
        start(item(Uri.fromFile(file)), offsetMs, speed)

    override suspend fun playPrepared(clip: AudioClip, offsetMs: Long, speed: Float) =
        start(item(PackedAudioDataSource.clipUri(clip)), offsetMs, speed)

    override fun adjustSpeed(speed: Float) {
        controller?.takeIf { connected && it.isConnected }
            ?.setPlaybackParameters(PlaybackParameters(speed, 1.0f))
    }

    private fun item(uri: Uri): MediaItem = MediaItem.Builder()
        .setUri(uri)
        .setMediaMetadata(MediaMetadata.Builder()
            .setTitle(description.title.ifBlank { "VoxLibris" })
            .setArtist(description.subtitle.ifBlank { "Narração local" })
            .setIsBrowsable(false)
            .setIsPlayable(true)
            .build())
        .build()

    private suspend fun start(item: MediaItem, offsetMs: Long, speed: Float) {
        val audio = connect()
        interrupted = false
        failure = null
        lastPosition = offsetMs.coerceAtLeast(0)
        val started = CompletableDeferred<Unit>()
        ready = started
        audio.setMediaItem(item, lastPosition)
        audio.setPlaybackParameters(PlaybackParameters(speed, 1.0f))
        audio.prepare()
        appPlayCommands = 1
        audio.play()
        check(withTimeoutOrNull(10000) { started.await(); true } == true) {
            "A reprodução demorou demais para iniciar. Confira a saída de áudio e toque Ouvir para tentar novamente. O ponto foi preservado."
        }
    }

    private suspend fun connect(): MediaController {
        controller?.takeIf { connected && it.isConnected }?.let { return it }
        val future = MediaController.Builder(context,
            SessionToken(context, ComponentName(context, PlaybackService::class.java)))
            .setListener(object : MediaController.Listener {
                override fun onDisconnected(controller: MediaController) {
                    if (this@Media3SentencePlayer.controller === controller) {
                        connected = false
                        this@Media3SentencePlayer.controller = null
                        activityBookId = null
                    }
                    interrupted = true
                    ready?.complete(Unit)
                }

                override fun onExtrasChanged(controller: MediaController, extras: Bundle) {
                    // The service marks focus loss, noisy output and task removal explicitly.
                    // Relying only on the playWhenReady reason can lose the cause when the service
                    // pauses again.
                    if (extras.getBoolean(PlaybackService.EXTRA_INTERRUPTED, false)) {
                        interrupted = true
                        ready?.complete(Unit)
                        // The service already paused. Sending pause back can re-emit the same interruption.
                    }
                }
            })
            .buildAsync()
        val audio = withTimeoutOrNull(TimeUnit.SECONDS.toMillis(10)) {
            suspendCancellableCoroutine<MediaController> { continuation ->
                future.addListener({
                    try {
                        continuation.resume(future.get())
                    } catch (error: Exception) {
                        continuation.resumeWithException(error)
                    }
                }, ContextCompat.getMainExecutor(context))
                continuation.invokeOnCancellation { MediaController.releaseFuture(future) }
            }
        } ?: run {
            MediaController.releaseFuture(future)
            error("O serviço de reprodução não abriu. Toque Ouvir para tentar novamente; o ponto foi preservado.")
        }
        audio.addListener(listener)
        controller = audio
        connected = true
        sendActivity(audio, description.bookId)
        return audio
    }

    private fun sendActivity(audio: MediaController, bookId: String?) {
        if (bookId.isNullOrBlank() || bookId == activityBookId) return
        activityBookId = bookId
        audio.sendCustomCommand(SessionCommand(PlaybackService.ACTION_ACTIVITY, Bundle.EMPTY),
            Bundle().apply { putString(PlaybackService.ARG_BOOK_ID, bookId) })
    }

    private val listener = object : Player.Listener {
        override fun onPlayerError(error: PlaybackException) {
            failure = error
            ready?.complete(Unit)
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            if (isPlaying) {
                appPlayCommands = 0
                ready?.complete(Unit)
            }
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            if (playbackState == Player.STATE_ENDED) ready?.complete(Unit)
        }

        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
            when {
                !playWhenReady && (reason == Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_FOCUS_LOSS ||
                    reason == Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_BECOMING_NOISY ||
                    reason == Player.PLAY_WHEN_READY_CHANGE_REASON_REMOTE) -> {
                    interrupted = true
                    ready?.complete(Unit)
                    controller?.pause()
                }
                playWhenReady && reason == Player.PLAY_WHEN_READY_CHANGE_REASON_REMOTE -> {
                    if (appPlayCommands > 0) appPlayCommands-- else externalPlay?.invoke()
                }
            }
        }

        override fun onPlaybackSuppressionReasonChanged(playbackSuppressionReason: Int) {
            if (playbackSuppressionReason != Player.PLAYBACK_SUPPRESSION_REASON_NONE) {
                interrupted = true
                ready?.complete(Unit)
                controller?.pause()
            }
        }
    }

    override fun position(): PlayerPosition {
        failure?.let { throw IllegalStateException("Não foi possível reproduzir. Confira a saída de áudio e tente Ouvir novamente.", it) }
        val audio = controller?.takeIf { connected && it.isConnected }
            ?: return PlayerPosition(lastPosition, interrupted = interrupted)
        val current = audio.currentPosition.coerceAtLeast(0)
        lastPosition = current
        return PlayerPosition(current, audio.isPlaying, audio.playbackState == Player.STATE_ENDED, interrupted)
    }

    override fun pause() {
        controller?.takeIf { connected && it.isConnected }?.pause()
    }

    override fun release() {
        val audio = controller
        controller = null
        connected = false
        activityBookId = null
        ready = null
        if (audio == null) return
        audio.removeListener(listener)
        val stopping = if (audio.isConnected) try {
            audio.pause()
            audio.sendCustomCommand(SessionCommand(PlaybackService.ACTION_STOP, Bundle.EMPTY), Bundle.EMPTY)
        } catch (_: Exception) {
            // The service may already be gone; the persisted point is what matters.
            null
        } else null
        if (stopping == null) {
            audio.release()
            return
        }
        // Releasing the controller cancels pending commands, so wait for the service to acknowledge
        // the stop before disconnecting. The fallback keeps a dead service from leaking a controller.
        val main = Handler(Looper.getMainLooper())
        var released = false
        val finish = Runnable {
            if (!released) {
                released = true
                audio.release()
            }
        }
        stopping.addListener({
            main.removeCallbacks(finish)
            finish.run()
        }, ContextCompat.getMainExecutor(context))
        main.postDelayed(finish, 3000)
    }
}
