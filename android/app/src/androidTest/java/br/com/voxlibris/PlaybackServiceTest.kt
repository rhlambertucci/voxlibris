package br.com.voxlibris

import android.Manifest
import android.app.NotificationManager
import android.content.ComponentName
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.Lifecycle
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import br.com.voxlibris.data.AndroidOpusEncoder
import br.com.voxlibris.data.Media3SentencePlayer
import br.com.voxlibris.playback.PlaybackService
import br.com.voxlibris.reader.AudioSegment
import br.com.voxlibris.reader.PackedAudioFiles
import br.com.voxlibris.reader.PlaybackDescription
import br.com.voxlibris.reader.ReadingSentence
import br.com.voxlibris.voice.LocalVoice
import java.io.File
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Android integration for the media service. It uses real Media3, ExoPlayer, a real Ogg/Opus pack,
 * the media notification and audio focus. It does not prove audible quality, Bluetooth/AVRCP
 * hardware behaviour or a real phone call; those remain manual acceptance on the S24 FE.
 */
@RunWith(AndroidJUnit4::class)
class PlaybackServiceTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val audioManager get() = context.getSystemService(AudioManager::class.java)
    private val notifications get() = context.getSystemService(NotificationManager::class.java)
    private val root = File(context.filesDir, "playback-test-${UUID.randomUUID()}").apply { mkdirs() }

    @Before fun allowNotifications() {
        if (Build.VERSION.SDK_INT >= 33) try {
            instrumentation.uiAutomation.grantRuntimePermission(context.packageName, Manifest.permission.POST_NOTIFICATIONS)
        } catch (_: Exception) {
            // Media session notifications are exempt; the declaration above is only explicit.
        }
    }

    @After fun cleanup() {
        root.deleteRecursively()
    }

    @Test fun preparedAudioKeepsPlayingWhenTheActivityStopsAndShowsMediaControls() = runBlocking {
        val clip = packedClip()
        val player = Media3SentencePlayer(context)
        player.describe(PlaybackDescription("Livro de teste", "Alex · VoxLibris", "book-1"))
        try {
            withContext(Dispatchers.Main) { player.playPrepared(clip, 0, 1.15f) }
            await("playback starts") { withContext(Dispatchers.Main) { player.position().audible } }
            await("media notification appears") { notifications.activeNotifications.isNotEmpty() }
            val before = withContext(Dispatchers.Main) { player.position().offsetMs }

            compose.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
            delay(1200)

            val after = withContext(Dispatchers.Main) { player.position() }
            assertTrue("media time advanced while the activity was stopped: $before -> ${after.offsetMs}",
                after.offsetMs > before)
            assertTrue(after.audible)
        } finally {
            withContext(Dispatchers.Main) { player.release() }
        }
        try {
            withTimeout(15000) { while (notifications.activeNotifications.isNotEmpty()) delay(50) }
        } catch (_: Exception) {
            fail("Timeout: media notification is removed; active=" + notifications.activeNotifications.joinToString {
                "${it.id}/${it.tag}/${it.notification.channelId}"
            })
        }
    }

    @Test fun audioFocusLossPausesAtTheMediaPointAndFocusGainDoesNotResume() = runBlocking {
        val wav = WaveFixtureSpeech(File(root, "focus.wav"), seconds = 4).audio(AudioSegment(
            "fixture", ReadingSentence("one.xhtml", 0, 0, "#p", "Frase de teste.", 0, 15), LocalVoice.ALEX, "fixture"))
        val player = Media3SentencePlayer(context)
        player.describe(PlaybackDescription("Livro de teste", "Alex · VoxLibris", "book-1"))
        val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
            .setAudioAttributes(android.media.AudioAttributes.Builder()
                .setUsage(android.media.AudioAttributes.USAGE_VOICE_COMMUNICATION)
                .setContentType(android.media.AudioAttributes.CONTENT_TYPE_SPEECH)
                .build())
            .setOnAudioFocusChangeListener { }.build()
        try {
            withContext(Dispatchers.Main) { player.play(wav, 0, 1.0f) }
            await("playback starts") { withContext(Dispatchers.Main) { player.position().audible } }
            val before = withContext(Dispatchers.Main) { player.position().offsetMs }

            withContext(Dispatchers.Main) { assertEquals(AudioManager.AUDIOFOCUS_REQUEST_GRANTED, audioManager.requestAudioFocus(request)) }
            await("audio focus loss pauses") {
                val position = withContext(Dispatchers.Main) { player.position() }
                !position.audible && position.interrupted
            }
            val paused = withContext(Dispatchers.Main) { player.position() }
            assertTrue("the media point was lost: $before -> ${paused.offsetMs}", paused.offsetMs >= before)

            withContext(Dispatchers.Main) { audioManager.abandonAudioFocusRequest(request) }
            delay(1200)
            val afterGain = withContext(Dispatchers.Main) { player.position() }
            assertFalse("focus gain must not resume audio by itself", afterGain.audible)
            assertEquals(paused.offsetMs, afterGain.offsetMs)
        } finally {
            withContext(Dispatchers.Main) { audioManager.abandonAudioFocusRequest(request) }
            withContext(Dispatchers.Main) { player.release() }
        }
    }

    @Test fun aMediaControllerCanPauseAndPlayExplicitlyWithoutChangingThePoint() = runBlocking {
        val wav = WaveFixtureSpeech(File(root, "controller.wav"), seconds = 4).audio(AudioSegment(
            "fixture", ReadingSentence("one.xhtml", 0, 0, "#p", "Frase de teste.", 0, 15), LocalVoice.ALEX, "fixture"))
        var controller: MediaController? = null
        try {
            controller = connect()
            val audio = controller
            withContext(Dispatchers.Main) {
                audio.setMediaItem(androidx.media3.common.MediaItem.fromUri(android.net.Uri.fromFile(wav)))
                audio.prepare()
                audio.play()
            }
            await("controller playback starts") { withContext(Dispatchers.Main) { audio.isPlaying } }
            val before = withContext(Dispatchers.Main) { audio.currentPosition }
            withContext(Dispatchers.Main) { audio.pause() }
            await("controller pause") { withContext(Dispatchers.Main) { !audio.isPlaying } }
            // The session reports the final paused position in a later player update.
            delay(300)
            val paused = withContext(Dispatchers.Main) { audio.currentPosition }
            assertTrue("pause reset the media point: $before -> $paused", paused >= before)
            delay(400)
            assertEquals(paused, withContext(Dispatchers.Main) { audio.currentPosition })
            withContext(Dispatchers.Main) { audio.play() }
            await("explicit controller play resumes") { withContext(Dispatchers.Main) { audio.isPlaying } }
        } finally {
            controller?.let { audio -> withContext(Dispatchers.Main) { audio.release() } }
        }
    }

    private suspend fun packedClip(): br.com.voxlibris.reader.AudioClip {
        val wav = WaveFixtureSpeech(File(root, "packed.wav"), seconds = 4).audio(AudioSegment(
            "fixture", ReadingSentence("one.xhtml", 0, 0, "#p", "Frase de teste.", 0, 15), LocalVoice.ALEX, "fixture"))
        val encoded = AndroidOpusEncoder(File(root, "temporary")).encode(wav)
        val files = PackedAudioFiles(File(root, "packed"))
        return files.clip(files.append("playback-pack", "segment-1", encoded, 0))!!
    }

    private suspend fun connect(): MediaController {
        lateinit var future: com.google.common.util.concurrent.ListenableFuture<MediaController>
        withContext(Dispatchers.Main) {
            future = MediaController.Builder(context,
                SessionToken(context, ComponentName(context, PlaybackService::class.java))).buildAsync()
        }
        return future.get(15, TimeUnit.SECONDS)
    }

    private suspend fun await(message: String, condition: suspend () -> Boolean) {
        try {
            withTimeout(15000) { while (!condition()) delay(50) }
        } catch (timeout: Exception) {
            fail("Timeout: $message")
        }
    }
}
