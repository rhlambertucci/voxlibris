package br.com.voxlibris

import android.Manifest
import android.app.NotificationManager
import android.app.ActivityManager
import android.content.ComponentName
import android.content.Intent
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build
import androidx.activity.ComponentActivity
import androidx.lifecycle.Lifecycle
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import androidx.test.ext.junit.rules.ActivityScenarioRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import br.com.voxlibris.data.AndroidOpusEncoder
import br.com.voxlibris.data.Media3SentencePlayer
import br.com.voxlibris.data.CatalogDatabase
import br.com.voxlibris.data.RoomBookStore
import br.com.voxlibris.data.RoomSessionStore
import br.com.voxlibris.data.RoomPreparedAudioStore
import br.com.voxlibris.catalog.Catalog
import br.com.voxlibris.catalog.BookDraft
import br.com.voxlibris.catalog.SaveResult
import br.com.voxlibris.reader.*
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
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Assume.assumeFalse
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
    @get:Rule val activity = ActivityScenarioRule(ComponentActivity::class.java)
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val audioManager get() = context.getSystemService(AudioManager::class.java)
    private val notifications get() = context.getSystemService(NotificationManager::class.java)
    private val root = File(context.filesDir, "playback-test-${UUID.randomUUID()}").apply { mkdirs() }
    private var ownsSession = false

    @Before fun allowNotifications() {
        assumeFalse("Use an idle test install without an existing playback session", serviceRunning())
        ownsSession = true
        assertFalse("PlaybackService must not accept direct connections from other apps",
            context.packageManager.getServiceInfo(ComponentName(context, PlaybackService::class.java), 0).exported)
        if (Build.VERSION.SDK_INT >= 33) try {
            instrumentation.uiAutomation.grantRuntimePermission(context.packageName, Manifest.permission.POST_NOTIFICATIONS)
        } catch (_: Exception) {
            // Media session notifications are exempt; the declaration above is only explicit.
        }
    }

    @After fun cleanup() = runBlocking {
        if (ownsSession) {
            context.stopService(Intent(context, PlaybackService::class.java))
            await("service and media notification disappear before the next case") {
                !serviceRunning() && notifications.activeNotifications.none { it.id == 1001 }
            }
        }
        root.deleteRecursively()
        Unit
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

            activity.scenario.moveToState(Lifecycle.State.CREATED)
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

    @Test fun firstPreparedResumeAfterFocusLossPlaysAndNextLossRequiresExplicitResume() = runBlocking {
        val clip = packedClip()
        val player = Media3SentencePlayer(context)
        var interruptionSignals = 0
        val observer = connect(object : MediaController.Listener {
            override fun onExtrasChanged(controller: MediaController, extras: android.os.Bundle) {
                if (extras.getBoolean(PlaybackService.EXTRA_INTERRUPTED)) interruptionSignals++
            }
        })
        val competingMedia = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(android.media.AudioAttributes.Builder()
                .setUsage(android.media.AudioAttributes.USAGE_MEDIA)
                .build())
            .setOnAudioFocusChangeListener { }.build()

        suspend fun loseFocus(): PlayerPosition {
            withContext(Dispatchers.Main) {
                assertEquals(AudioManager.AUDIOFOCUS_REQUEST_GRANTED, audioManager.requestAudioFocus(competingMedia))
            }
            await("competing media interrupts prepared playback") {
                val point = withContext(Dispatchers.Main) { player.position() }
                point.interrupted && !point.audible
            }
            return withContext(Dispatchers.Main) { player.position() }
        }

        suspend fun resumeAt(point: PlayerPosition) {
            val firstAudible = withContext(Dispatchers.Main) {
                player.playPrepared(clip, point.offsetMs, 1.0f)
                withTimeout(15000) {
                    var current = player.position()
                    while (!current.audible) {
                        delay(10)
                        current = player.position()
                    }
                    current
                }
            }
            assertFalse(firstAudible.interrupted)
            assertTrue("first audible offset ${firstAudible.offsetMs} ms differs from the saved point ${point.offsetMs} ms",
                firstAudible.offsetMs in (point.offsetMs - 150)..(point.offsetMs + 150))
        }

        try {
            withContext(Dispatchers.Main) { player.playPrepared(clip, 1200, 1.0f) }
            await("prepared playback advances beyond the initial seek") {
                withContext(Dispatchers.Main) { player.position().offsetMs >= 1500 }
            }
            val firstPause = loseFocus()
            assertTrue("saved point must be distinct from a restart", firstPause.offsetMs >= 800)
            await("the media session publishes the interruption") {
                withContext(Dispatchers.Main) { interruptionSignals > 0 }
            }
            delay(300)
            assertEquals("acknowledging the interruption must not publish another one",
                1, withContext(Dispatchers.Main) { interruptionSignals })
            // A paused competing app can retain its focus until our next explicit play request.
            resumeAt(firstPause)

            val secondPause = loseFocus()
            assertTrue(secondPause.offsetMs >= firstPause.offsetMs)
            withContext(Dispatchers.Main) { audioManager.abandonAudioFocusRequest(competingMedia) }
            delay(500)
            assertEquals(secondPause, withContext(Dispatchers.Main) { player.position() })
            assertEquals(2, withContext(Dispatchers.Main) { interruptionSignals })
            resumeAt(secondPause)
        } finally {
            withContext(Dispatchers.Main) {
                audioManager.abandonAudioFocusRequest(competingMedia)
                observer.release()
                player.release()
            }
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
            lateinit var stopped: com.google.common.util.concurrent.ListenableFuture<androidx.media3.session.SessionResult>
            withContext(Dispatchers.Main) {
                stopped = audio.sendCustomCommand(
                    androidx.media3.session.SessionCommand(PlaybackService.ACTION_STOP, android.os.Bundle.EMPTY),
                    android.os.Bundle.EMPTY)
            }
            assertEquals(androidx.media3.session.SessionResult.RESULT_SUCCESS, stopped.get(15, TimeUnit.SECONDS).resultCode)
            withContext(Dispatchers.Main) {
                audio.setMediaItem(androidx.media3.common.MediaItem.fromUri(android.net.Uri.fromFile(wav)))
                audio.prepare()
                audio.play()
            }
            await("new playback starts after stop acknowledgement") { withContext(Dispatchers.Main) { audio.isPlaying } }
            await("new playback owns a started service") { serviceInfo()?.started == true }
            delay(1500)
            assertTrue("an old stop request must not pause new playback", withContext(Dispatchers.Main) { audio.isPlaying })
            assertTrue("an old stop request must not stop the newly started service", serviceInfo()?.started == true)
        } finally {
            controller?.let { audio -> withContext(Dispatchers.Main) { audio.pause(); audio.release() } }
        }
    }

    @Test fun preparedSentencesPersistAcrossBackgroundPauseAndExplicitRemoteResume() = runBlocking {
        val name = "playback-${UUID.randomUUID()}.db"
        val database = CatalogDatabase.open(context, name)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        val reading = ReadingSessions(RoomSessionStore(database), PrivateDocuments(File(root, "documents")), EpubIndex())
        val speech = WaveFixtureSpeech(File(root, "narration.wav"), seconds = 2)
        val preparation = PreparedAudioSessions(reading, speech, AndroidOpusEncoder(File(root, "encoder")),
            RoomPreparedAudioStore(database), PackedAudioFiles(File(root, "packs")), scope)
        val player = Media3SentencePlayer(context)
        var presentations = 0
        val narration = NarrationSessions(reading, speech, player, scope, preparation) { presentations++ }
        var remote: MediaController? = null
        try {
            val book = (Catalog(RoomBookStore(database)).save(BookDraft(title = "Background integration")) as SaveResult.Saved).book
            reading.import(book.id, "corpus.epub") { instrumentation.context.assets.open("epub/corpus-1.epub") }
            val session = (reading.open(book.id) as OpenResult.Opened).session
            withContext(Dispatchers.Main) { preparation.prepare(session, LocalVoice.ALEX, PreparationSelection.Book) }
            await("all fixture sentences are prepared") {
                preparation.state.value.jobs.singleOrNull()?.status == PreparationStatus.COMPLETE
            }
            player.externalPlay = {
                scope.launch {
                    if (!narration.state.value.active)
                        narration.playPrepared((reading.open(book.id) as OpenResult.Opened).session, LocalVoice.ALEX)
                }
            }
            withContext(Dispatchers.Main) { narration.playPrepared(session, LocalVoice.ALEX) }
            await("first sentence is audible") { narration.state.value.audible != null }
            val first = narration.state.value.point!!.contentPoint()
            withContext(Dispatchers.Main) { narration.background() }
            activity.scenario.moveToState(Lifecycle.State.CREATED)
            await("next prepared sentence plays without presenting the stopped screen") {
                narration.state.value.audible?.contentPoint()?.let { it != first } == true
            }
            assertEquals(1, presentations)
            remote = connect()
            val controller = remote
            withContext(Dispatchers.Main) { controller.pause() }
            await("remote pause checkpoints the cursor") { !narration.state.value.active }
            val saved = (reading.open(book.id) as OpenResult.Opened).session.point
            assertTrue(saved.mediaId.isNotBlank())
            delay(400)
            assertEquals(saved, (reading.open(book.id) as OpenResult.Opened).session.point)
            withContext(Dispatchers.Main) { controller.play() }
            await("explicit remote play resumes the public narration session") {
                narration.state.value.active && narration.state.value.audible != null
            }
            assertEquals(saved.contentPoint(), narration.state.value.point!!.contentPoint())
            assertTrue(narration.state.value.point!!.mediaOffsetMs >= saved.mediaOffsetMs)
            withContext(Dispatchers.Main) { narration.pause() }
            val reopened = CatalogDatabase.open(context, name)
            try {
                val sessions = ReadingSessions(RoomSessionStore(reopened), PrivateDocuments(File(root, "documents")), EpubIndex())
                assertEquals(narration.state.value.point, (sessions.open(book.id) as OpenResult.Opened).session.point)
            } finally { reopened.close() }
        } finally {
            withContext(Dispatchers.Main) { remote?.release(); narration.leave(); preparation.cancel() }
            scope.cancel()
            database.close()
            context.deleteDatabase(name)
        }
    }

    private suspend fun packedClip(): br.com.voxlibris.reader.AudioClip {
        val wav = WaveFixtureSpeech(File(root, "packed.wav"), seconds = 4).audio(AudioSegment(
            "fixture", ReadingSentence("one.xhtml", 0, 0, "#p", "Frase de teste.", 0, 15), LocalVoice.ALEX, "fixture"))
        val encoded = AndroidOpusEncoder(File(root, "temporary")).encode(wav)
        val files = PackedAudioFiles(File(root, "packed"))
        return files.clip(files.append("playback-pack", "segment-1", encoded, 0))!!
    }

    private suspend fun connect(listener: MediaController.Listener = object : MediaController.Listener {}): MediaController {
        lateinit var future: com.google.common.util.concurrent.ListenableFuture<MediaController>
        withContext(Dispatchers.Main) {
            future = MediaController.Builder(context,
                SessionToken(context, ComponentName(context, PlaybackService::class.java))).setListener(listener).buildAsync()
        }
        return future.get(15, TimeUnit.SECONDS)
    }

    private fun serviceInfo() = context.getSystemService(ActivityManager::class.java)
        .getRunningServices(Int.MAX_VALUE).firstOrNull { it.service.className == PlaybackService::class.java.name }

    private fun serviceRunning() = serviceInfo() != null

    private suspend fun await(message: String, condition: suspend () -> Boolean) {
        try {
            withTimeout(15000) { while (!condition()) delay(50) }
        } catch (timeout: Exception) {
            fail("Timeout: $message")
        }
    }
}
