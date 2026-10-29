package br.com.voxlibris.reader

import br.com.voxlibris.voice.LocalVoice
import java.io.File
import java.security.MessageDigest
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** A segment addresses one occurrence, not a text search or elapsed session time. */
data class AudioSegment(val documentHash: String, val sentence: ReadingSentence, val voice: LocalVoice,
    val configuration: String) {
    val id: String get() {
        val fields = listOf(documentHash, sentence.source, sentence.block.toString(), sentence.sentence.toString(),
            sentence.selector, sentence.start.toString(), sentence.end.toString(), sentence.text, voice.name, configuration)
        val bytes = fields.joinToString("") { "${it.length}:$it" }.toByteArray(Charsets.UTF_8)
        return MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
    }
}

interface SentenceSpeech {
    /** Includes engine, resources, normalization, encoding and canonical synthesis speed. */
    val configuration: String
    suspend fun audio(segment: AudioSegment): File
    suspend fun close()
}
data class PlayerPosition(val offsetMs: Long, val audible: Boolean = false, val ended: Boolean = false,
    val interrupted: Boolean = false)
/** What the media notification and the system show about the active reading session. */
data class PlaybackDescription(val title: String = "VoxLibris", val subtitle: String = "",
    val bookId: String? = null)
interface SentencePlayer {
    /** Returns when playback starts, ends, fails or is interrupted; buffering is not audible. */
    suspend fun play(file: File, offsetMs: Long, speed: Float)
    suspend fun playPrepared(clip: AudioClip, offsetMs: Long, speed: Float) { error("Player sem suporte ao áudio preparado") }
    fun adjustSpeed(speed: Float) { error("Player sem ajuste de velocidade") }
    fun describe(description: PlaybackDescription) {}
    fun position(): PlayerPosition
    fun pause()
    fun release()
}
data class NarrationState(val active: Boolean = false, val preparing: Boolean = false,
    val audible: ReadingPoint? = null, val point: ReadingPoint? = null,
    val speed: Float = 1.0f, val message: String? = null, val restartRequired: Boolean = false,
    val stopping: Boolean = false, val prepared: Boolean = false)

/** Reading-session use cases with replaceable synthesis/media boundaries. All offsets are media time. */
class NarrationSessions(private val reading: ReadingSessions, private val speech: SentenceSpeech,
    private val player: SentencePlayer, private val scope: CoroutineScope,
    private val preparedAudio: PreparedAudioSessions? = null,
    private val present: suspend (ReadingPoint) -> Unit = {}) {
    private val mutable = MutableStateFlow(NarrationState())
    val state = mutable.asStateFlow()
    private val commands = Mutex()
    private var worker: Job? = null
    private var session: SilentSession? = null
    private var playing: AudioSegment? = null
    private var foreground = true

    fun foreground() { foreground = true }

    suspend fun play(session: SilentSession, voice: LocalVoice, speed: Float) = start(session, voice, speed, false)

    suspend fun playPrepared(session: SilentSession, voice: LocalVoice, speed: Float? = null) =
        start(session, voice, speed ?: preparedAudio?.preference() ?: 1.15f, true)

    suspend fun changeSpeed(speed: Float) = commands.withLock {
        require(speed in PreparedAudioSessions.supportedSpeeds)
        check(mutable.value.prepared && mutable.value.active)
        player.adjustSpeed(speed)
        mutable.value = mutable.value.copy(speed = speed)
        rememberSpeed(speed)
    }

    private suspend fun rememberSpeed(speed: Float) {
        try { preparedAudio?.preference(speed) }
        catch (cancelled: CancellationException) { throw cancelled }
        catch (_: Exception) {
            mutable.value = mutable.value.copy(message = "A velocidade foi ajustada, mas a preferência não pôde ser guardada. Libere espaço e escolha a velocidade novamente. O ponto anterior foi preservado.")
        }
    }

    private suspend fun start(session: SilentSession, voice: LocalVoice, speed: Float, prepared: Boolean) = commands.withLock {
        stop()
        if (!foreground && !prepared) {
            mutable.value = mutable.value.copy(message = "A narração imediata pausou ao sair da tela. Prepare áudio para continuar com a tela apagada ou pelo Bluetooth. O ponto foi preservado.")
            return@withLock
        }
        if ((!prepared && speed != 0.9f && speed != 1.0f) || speed !in PreparedAudioSessions.supportedSpeeds) {
            mutable.value = mutable.value.copy(message = "${speed}× precisa de áudio preparado. Prepare áudio ou escolha o modo imediato em 0,9× ou 1,0×.")
            return@withLock
        }
        if (session.document.format !in setOf("EPUB", "PDF") || !session.canNarrate(session.point)) {
            mutable.value = mutable.value.copy(message = narrationLimit(session))
            return@withLock
        }
        this.session = session
        mutable.value = NarrationState(active = true, preparing = true, point = session.point, speed = speed, prepared = prepared)
        worker = scope.launch { narrate(session, voice, prepared) }
    }

    suspend fun pause() = commands.withLock { stop() }

    /**
     * The reader screen stopped (screen off, another app or the car). Prepared playback may keep
     * running under the media service; immediate narration would need background synthesis, so it
     * pauses at the confirmed media offset and asks for an explicit resume.
     */
    suspend fun background() = commands.withLock {
        foreground = false
        if (!mutable.value.active || mutable.value.prepared) return@withLock
        stop()
        mutable.value = mutable.value.copy(message = "A narração imediata pausou ao sair da tela. Prepare áudio para continuar com a tela apagada ou pelo Bluetooth. O ponto foi preservado.")
    }

    private fun narrationLimit(session: SilentSession): String = session.content.pdf?.narrationStopPage?.let {
        "Áudio limitado antes da página $it por um problema de extração identificado. Confira a extração e o original ou volte ao livro e substitua o arquivo; cadastro e dados serão preservados. A leitura visual continua disponível."
    } ?: "Este ponto não permite narração. Continue pela leitura visual e reabra o livro para conferir o arquivo."

    suspend fun navigate(session: SilentSession, point: ReadingPoint): Boolean = commands.withLock {
        stop()
        val saved = reading.checkpoint(session, point)
        if (saved) {
            this.session = session
            mutable.value = mutable.value.copy(point = point, message = null, restartRequired = false)
        }
        saved
    }

    suspend fun leave() = commands.withLock {
        stop()
        speech.close()
        player.release()
    }

    private suspend fun stop() {
        player.pause()
        mutable.value = mutable.value.copy(stopping = true, audible = null)
        worker?.cancelAndJoin()
        worker = null
        if (playing != null) try { savePosition(player.position()) }
        catch (cancelled: CancellationException) { throw cancelled }
        catch (_: Exception) {
            mutable.value = mutable.value.copy(message = "Não foi possível guardar a posição. Libere espaço e tente novamente; o ponto anterior foi preservado.")
        }
        playing = null
        mutable.value = mutable.value.copy(active = false, preparing = false, audible = null, stopping = false)
    }

    private suspend fun savePosition(position: PlayerPosition) {
        val current = session ?: return
        val segment = playing ?: return
        val locator = current.point.locator.takeIf { current.point.contentPoint() == segment.sentence.point() }.orEmpty()
        val point = segment.sentence.point(locator).copy(mediaId = segment.id, mediaOffsetMs = position.offsetMs.coerceAtLeast(0))
        mutable.value = mutable.value.copy(audible = point.takeIf { position.audible })
        check(reading.checkpoint(current, point)) { "Não foi possível guardar a posição. Libere espaço e tente novamente; o ponto anterior foi preservado." }
        mutable.value = mutable.value.copy(point = point)
    }

    private suspend fun narrate(session: SilentSession, voice: LocalVoice, prepared: Boolean) = supervisorScope {
        var next: Deferred<File>? = null
        try {
            if (prepared) {
                check(preparedAudio != null) { "Prepare áudio antes de ouvir nesta velocidade. Ou escolha o modo imediato em 0,9× ou 1,0×." }
                speech.close()
            }
            val index = session.content.sentences.indexOfFirst { it.point() == session.point.contentPoint() }
            check(index >= 0)
            val segments = session.content.sentences.drop(index).map {
                AudioSegment(session.document.sha256, it, voice, if (prepared) preparedAudio!!.configuration else speech.configuration)
            }
            for ((ordinal, segment) in segments.withIndex()) {
                check(session.canNarrate(segment.sentence.point())) { narrationLimit(session) }
                val resume = if (ordinal == 0) session.point else segment.sentence.point()
                if (resume.mediaId.isNotEmpty() && resume.mediaId != segment.id) {
                    mutable.value = mutable.value.copy(restartRequired = true)
                    error("A voz ou a configuração mudou. Recomece esta sentença com o novo áudio ou continue pela leitura visual. O ponto anterior foi preservado.")
                }
                check(reading.checkpoint(session, resume)) { "O arquivo mudou ou a posição não pôde ser guardada. Reabra o livro para continuar." }
                mutable.value = mutable.value.copy(preparing = true, point = resume, audible = null)
                val clip = if (prepared) preparedAudio!!.audio(session, segment.sentence, voice)
                    ?: error("Falta áudio preparado neste ponto. Prepare mais minutos, capítulo ou livro, ou escolha o modo imediato em 0,9× ou 1,0×. A velocidade pedida não foi alterada.")
                    else null
                val file = if (prepared) null else next?.await() ?: speech.audio(segment)
                next = null
                currentCoroutineContext().ensureActive()
                check(reading.checkpoint(session, resume)) { "O arquivo mudou ou a posição não pôde ser guardada. Reabra o livro para continuar." }
                if (foreground) present(resume)
                currentCoroutineContext().ensureActive()
                check(reading.checkpoint(session, resume)) { "O arquivo mudou ou a posição não pôde ser guardada. Reabra o livro para continuar." }
                playing = segment
                if (clip != null) player.playPrepared(clip, resume.mediaOffsetMs, mutable.value.speed)
                else player.play(file!!, resume.mediaOffsetMs, mutable.value.speed)
                if (prepared && ordinal == 0) rememberSpeed(mutable.value.speed)
                mutable.value = mutable.value.copy(preparing = false)
                if (!prepared) segments.getOrNull(ordinal + 1)?.takeIf { session.canNarrate(it.sentence.point()) }
                    ?.let { following -> next = async { speech.audio(following) } }
                while (currentCoroutineContext().isActive) {
                    val position = player.position()
                    savePosition(position)
                    if (position.interrupted) {
                        mutable.value = mutable.value.copy(message = "Narração pausada pela saída de áudio ou por outra atividade. Toque Ouvir para retomar.")
                        return@supervisorScope
                    }
                    if (position.ended) break
                    delay(200)
                }
                playing = null
            }
            mutable.value = mutable.value.copy(message = "Fim do texto disponível. A situação de leitura do livro não foi alterada.")
        } catch (cancelled: CancellationException) { throw cancelled
        } catch (error: Exception) {
            mutable.value = mutable.value.copy(message = error.message ?: "Não foi possível narrar. Verifique as vozes e o espaço livre e tente novamente.")
        } catch (_: LinkageError) {
            mutable.value = mutable.value.copy(message = "O motor de voz não abriu. Atualize o aplicativo e tente novamente.")
        } finally {
            player.pause()
            next?.cancelAndJoin()
            mutable.value = mutable.value.copy(active = false, preparing = false, audible = null)
        }
    }
}
