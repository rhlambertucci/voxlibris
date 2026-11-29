package br.com.voxlibris.playback

import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.os.Bundle
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionError
import androidx.media3.session.SessionResult
import br.com.voxlibris.R
import br.com.voxlibris.ReaderActivity
import br.com.voxlibris.data.PackedAudioDataSource
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture

/**
 * Hosts the single media player used by narration, including while the reader screen is stopped.
 *
 * The service separates playback from preparation: the reading activity still owns synthesis and
 * the sentence cursor, while this service owns ExoPlayer, the media session, the notification and
 * audio focus. It is started only when a sentence starts playing, keeps the process alive during
 * playback and stops when the reader closes the book or the task is removed. There is no automatic
 * resumption after process death or reconnection: the persisted point is restored by the reading
 * session and an explicit play action is still required.
 */
@OptIn(UnstableApi::class)
class PlaybackService : MediaSessionService() {
    private var session: MediaSession? = null
    private var stopRequested = false

    override fun onCreate() {
        super.onCreate()
        val player = ExoPlayer.Builder(this)
            .setMediaSourceFactory(DefaultMediaSourceFactory(
                DefaultDataSource.Factory(this, PackedAudioDataSource.Factory())))
            .build()
        player.setAudioAttributes(AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_SPEECH)
            .build(), true)
        player.setHandleAudioBecomingNoisy(true)
        // A local partial wake lock is held by ExoPlayer only while playback is active.
        player.setWakeMode(C.WAKE_MODE_LOCAL)
        player.addListener(object : Player.Listener {
            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                if (playWhenReady) stopRequested = false
                if (!playWhenReady && (reason == Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_FOCUS_LOSS ||
                        reason == Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_BECOMING_NOISY)) {
                    // ExoPlayer already paused for focus loss or a disconnected output. The explicit
                    // session event is what lets the reader keep the media point without resuming.
                    markInterrupted()
                }
            }

            override fun onPlaybackSuppressionReasonChanged(playbackSuppressionReason: Int) {
                if (playbackSuppressionReason != Player.PLAYBACK_SUPPRESSION_REASON_NONE) {
                    player.pause()
                    markInterrupted()
                }
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                // A new explicit play clears the previous interruption for every controller.
                if (isPlaying) session?.setSessionExtras(Bundle.EMPTY)
            }
        })
        setMediaNotificationProvider(DefaultMediaNotificationProvider.Builder(this)
            .setChannelId(CHANNEL_ID)
            .setChannelName(R.string.playback_channel_name)
            .build())
        session = MediaSession.Builder(this, player)
            .setCallback(object : MediaSession.Callback {
                override fun onConnect(session: MediaSession, controller: MediaSession.ControllerInfo):
                    MediaSession.ConnectionResult {
                    val commands = MediaSession.ConnectionResult.DEFAULT_SESSION_COMMANDS.buildUpon()
                        .add(SessionCommand(ACTION_STOP, Bundle.EMPTY))
                        .add(SessionCommand(ACTION_ACTIVITY, Bundle.EMPTY))
                        .build()
                    return MediaSession.ConnectionResult.AcceptedResultBuilder(session)
                        .setAvailableSessionCommands(commands)
                        .build()
                }

                override fun onCustomCommand(session: MediaSession, controller: MediaSession.ControllerInfo,
                    customCommand: SessionCommand, args: Bundle): ListenableFuture<SessionResult> =
                    when (customCommand.customAction) {
                        ACTION_STOP -> {
                            stopRequested = true
                            session.player.stop()
                            session.player.clearMediaItems()
                            stopSelf()
                            Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
                        }
                        ACTION_ACTIVITY -> {
                            val bookId = args.getString(ARG_BOOK_ID)
                            if (bookId.isNullOrBlank()) Futures.immediateFuture(
                                SessionResult(SessionError.ERROR_BAD_VALUE))
                            else {
                                session.setSessionActivity(readerIntent(bookId))
                                Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
                            }
                        }
                        else -> Futures.immediateFuture(SessionResult(SessionError.ERROR_NOT_SUPPORTED))
                    }
            })
            .build()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val result = super.onStartCommand(intent, flags, startId)
        val player = session?.player
        if (player != null && !player.playWhenReady && (stopRequested || player.mediaItemCount == 0)) {
            stopSelfResult(startId)
        }
        return result
    }

    /** Removing the task must not leave audio playing without a visible reading session. */
    override fun onTaskRemoved(rootIntent: Intent?) {
        stopRequested = true
        session?.player?.pause()
        markInterrupted()
        stopSelf()
    }

    override fun onDestroy() {
        session?.run {
            player.release()
            release()
        }
        session = null
        // The media notification is not owned by the service lifecycle by itself; removing it here
        // keeps a closed book from leaving stale controls in the shade.
        stopForeground(STOP_FOREGROUND_REMOVE)
        getSystemService(NotificationManager::class.java)
            .cancel(DefaultMediaNotificationProvider.DEFAULT_NOTIFICATION_ID)
        super.onDestroy()
    }

    /** Focus loss, a noisy output or a remote interruption must pause without authorizing a resume. */
    private fun markInterrupted() {
        val activeSession = session ?: return
        if (activeSession.sessionExtras.getBoolean(EXTRA_INTERRUPTED)) return
        activeSession.setSessionExtras(Bundle().apply { putBoolean(EXTRA_INTERRUPTED, true) })
    }

    private fun readerIntent(bookId: String): PendingIntent = PendingIntent.getActivity(this, bookId.hashCode(),
        Intent(this, ReaderActivity::class.java).putExtra("bookId", bookId)
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    companion object {
        const val ACTION_STOP = "br.com.voxlibris.playback.STOP"
        const val ACTION_ACTIVITY = "br.com.voxlibris.playback.ACTIVITY"
        const val ARG_BOOK_ID = "bookId"
        const val EXTRA_INTERRUPTED = "br.com.voxlibris.playback.INTERRUPTED"
        private const val CHANNEL_ID = "voxlibris_playback"
    }
}
