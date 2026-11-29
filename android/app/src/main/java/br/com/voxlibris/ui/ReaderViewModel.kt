package br.com.voxlibris.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.room.withTransaction
import br.com.voxlibris.data.*
import br.com.voxlibris.catalog.StorageAccess
import br.com.voxlibris.reader.*
import br.com.voxlibris.voice.LocalVoice
import java.io.File
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.readium.r2.shared.publication.Publication

data class ReaderState(val loading: Boolean = true, val title: String = "Leitura silenciosa",
    val session: SilentSession? = null, val night: Boolean = false, val font: Double = 1.0,
    val review: Boolean = false, val error: String? = null, val note: String? = null,
    val voice: LocalVoice = LocalVoice.ALEX, val readerVisible: Boolean = false)

class ReaderViewModel(application: Application) : AndroidViewModel(application) {
    private val database = CatalogDatabase.open(application)
    private val publications = ReadiumPublications(application)
    private val sessions = ReadingSessions(RoomSessionStore(database),
        PrivateDocuments(File(application.filesDir, "documents")),
        BookFileReader(publications, PdfIndex(AndroidPdfExtractor(application))))
    private val mutable = MutableStateFlow(ReaderState(night = CatalogDatabase.readNightSync(application)))
    val state = mutable.asStateFlow()
    private val voiceSelection = FileVoiceSelection(File(application.filesDir, "settings/local-voice"))
    private val speech = SherpaSentenceSpeech(FileVoiceResources(File(application.filesDir, "voice-resources"),
        VoiceBundle.kokoro(application.assets.open("voices/kokoro-v1.0.tsv")), VoiceDownload::open),
        File(application.filesDir, "audio/epub-immediate"))
    private val player = Media3SentencePlayer(application)
    private val preparation = PreparedAudioSessions(sessions, speech,
        AndroidOpusEncoder(File(application.filesDir, "audio/preparation-temporary")),
        RoomPreparedAudioStore(database), PackedAudioFiles(File(application.filesDir, "audio/prepared")), viewModelScope)
    val preparationState = preparation.state
    var presentSentence: (suspend (ReadingPoint) -> Unit)? = null
    private val narration = NarrationSessions(sessions, speech, player, viewModelScope, preparation) { point ->
        // Prepared playback may continue while the screen is off and the Compose tree is detached.
        if (state.value.readerVisible) presentSentence?.invoke(point)
    }
    val narrationState = narration.state
    var publication: Publication? = null
        private set
    private val writes = Mutex()
    private var loading = false
    var navigationEnabled = false

    init {
        viewModelScope.launch {
            narration.state.collect { audio ->
                audio.point?.let { point -> mutable.update { it.copy(session = it.session?.copy(point = point)) } }
            }
        }
        player.externalPlay = { resumeFromMediaControls() }
    }

    fun load(bookId: String, confirmEdition: Boolean = false) {
        if (loading || state.value.session != null) return
        loading = true
        mutable.update { it.copy(loading = true, review = false, error = null) }
        viewModelScope.launch {
            try {
                StorageAccess.gate.withLock { StorageAccess.readerOpened(this@ReaderViewModel) }
                val book = database.catalogDao().book(bookId) ?: error("Missing book")
                val night = database.catalogDao().settings()?.night ?: false
                val font = database.sessionDao().appearance()?.fontScale ?: 1.0
                val voice = try { withContext(Dispatchers.IO) { voiceSelection.read() } }
                catch (cancelled: CancellationException) { throw cancelled }
                catch (_: java.io.IOException) { LocalVoice.ALEX }
                mutable.update { it.copy(title = book.title, night = night, font = font, voice = voice) }
                preparation.restore()
                when (val result = sessions.open(bookId, confirmEdition)) {
                    is OpenResult.Opened -> {
                        if (result.session.document.format == "EPUB") publication = publications.open(result.session.file)
                        navigationEnabled = result.session.document.format == "PDF"
                        mutable.update { it.copy(session = result.session, loading = false) }
                    }
                    OpenResult.EditionReviewRequired -> mutable.update { it.copy(loading = false, review = true) }
                    else -> error("Cannot open document")
                }
            } catch (cancelled: CancellationException) { throw cancelled
            } catch (_: Exception) {
                mutable.update { it.copy(loading = false, error = "Não foi possível abrir o arquivo. Volte ao livro e importe uma cópia válida. Seus dados e o ponto anterior foram preservados.") }
            } finally { loading = false }
        }
    }

    fun checkpoint(point: ReadingPoint) {
        val session = state.value.session ?: return
        if (!navigationEnabled) return
        viewModelScope.launch {
            writes.withLock {
                if (narration.navigate(session, point)) mutable.update { it.copy(session = it.session?.copy(point = point), error = null) }
                else mutable.update { it.copy(error = "Não foi possível guardar a posição. Libere espaço e avance novamente para tentar salvar.") }
            }
        }
    }

    fun appearance(night: Boolean = state.value.night, font: Double = state.value.font) {
        navigationEnabled = false
        viewModelScope.launch {
            writes.withLock {
                try {
                    database.withTransaction {
                        database.catalogDao().settings(SettingsRow(night = night))
                        database.sessionDao().appearance(ReaderAppearanceRow(fontScale = font.coerceIn(0.8, 2.0)))
                    }
                    mutable.update { it.copy(night = night, font = font.coerceIn(0.8, 2.0), error = null) }
                } catch (cancelled: CancellationException) { throw cancelled
                } catch (_: Exception) { mutable.update { it.copy(error = "Não foi possível guardar a aparência. Libere espaço e tente novamente.") } }
            }
        }
    }

    fun narrate(speed: Float = narration.state.value.speed) = startNarration(speed, false)
    fun narratePrepared(speed: Float? = null) = startNarration(speed, true)
    private fun startNarration(speed: Float?, prepared: Boolean) {
        viewModelScope.launch {
            try {
                writes.withLock {
                    if (prepared && speed != null && narration.state.value.prepared && narration.state.value.active) {
                        narration.changeSpeed(speed)
                        return@withLock
                    }
                    preparation.cancel()
                    narration.pause()
                    val current = state.value.session ?: return@withLock
                    try {
                        val selected = withContext(Dispatchers.IO) { voiceSelection.read() }
                        mutable.update { it.copy(voice = selected, error = null) }
                    } catch (cancelled: CancellationException) { throw cancelled }
                    catch (_: java.io.IOException) {
                        mutable.update { it.copy(error = "Não foi possível ler a voz escolhida. Selecione uma voz em Perfil → Vozes offline e tente ouvir novamente. A leitura visual continua disponível.") }
                        return@withLock
                    }
                    val point = narration.state.value.point?.takeIf { it.contentPoint() == current.point.contentPoint() } ?: current.point
                    player.describe(PlaybackDescription(state.value.title,
                        "${state.value.voice.label} · VoxLibris", current.document.bookId))
                    navigationEnabled = false
                    if (prepared) narration.playPrepared(current.copy(point = point), state.value.voice, speed)
                    else narration.play(current.copy(point = point), state.value.voice, speed ?: 1.0f)
                }
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) {
                mutable.update { it.copy(error = "Não foi possível ajustar a reprodução. Confira espaço e saída de áudio e toque Ouvir novamente; o ponto confirmado foi preservado.") }
            }
        }
    }
    fun pauseNarration() { viewModelScope.launch { narration.pause() } }
    fun foreground() {
        narration.foreground()
        mutable.update { it.copy(readerVisible = true) }
    }
    /**
     * The reader screen stopped: prepared playback continues under the media service, immediate
     * narration pauses safely and preparation stops because it still needs the active screen.
     */
    fun background() {
        mutable.update { it.copy(readerVisible = false) }
        viewModelScope.launch {
            narration.background()
            writes.withLock { preparation.cancel() }
        }
    }

    /** A notification, headset or car play command is an explicit resume, never automatic audio. */
    private fun resumeFromMediaControls() {
        viewModelScope.launch {
            try {
                writes.withLock {
                    val current = state.value.session
                    if (current == null) {
                        player.pause()
                        return@withLock
                    }
                    val audio = narration.state.value
                    if (audio.active) return@withLock
                    val point = audio.point?.takeIf { it.contentPoint() == current.point.contentPoint() } ?: current.point
                    if (audio.prepared) narration.playPrepared(current.copy(point = point), state.value.voice, audio.speed)
                    else narration.play(current.copy(point = point), state.value.voice, audio.speed)
                }
            } catch (cancelled: CancellationException) { throw cancelled
            } catch (_: Exception) {
                mutable.update { it.copy(error = "Não foi possível retomar pelos controles de mídia. Confira espaço e saída de áudio e toque Ouvir; o ponto confirmado foi preservado.") }
            }
        }
    }
    fun restartSentence() {
        if (!narration.state.value.restartRequired) return
        viewModelScope.launch {
            writes.withLock {
                val current = state.value.session ?: return@withLock
                val point = current.point.contentPoint()
                if (narration.navigate(current, point)) {
                    if (narration.state.value.prepared) narration.playPrepared(current.copy(point = point), state.value.voice, narration.state.value.speed)
                    else narration.play(current.copy(point = point), state.value.voice, narration.state.value.speed)
                }
            }
        }
    }
    fun prepare(selection: PreparationSelection) {
        viewModelScope.launch { writes.withLock {
            try {
                narration.leave()
                val session = state.value.session ?: return@withLock
                val voice = withContext(Dispatchers.IO) { voiceSelection.read() }
                mutable.update { it.copy(voice = voice, error = null) }
                preparation.prepare(session, voice, selection)
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (error: Exception) { mutable.update { it.copy(error = error.message ?: "Não foi possível preparar. Confira espaço e vozes e tente novamente.") } }
        } }
    }
    fun resumePreparation(id: String) {
        viewModelScope.launch { writes.withLock {
            try { narration.leave(); preparation.resume(id); mutable.update { it.copy(error = null) } }
            catch (cancelled: CancellationException) { throw cancelled }
            catch (error: Exception) { mutable.update { it.copy(error = error.message ?: "Não foi possível retomar o preparo. Reabra o livro e tente novamente.") } }
        } }
    }
    fun cancelPreparation() { viewModelScope.launch { writes.withLock { preparation.cancel() } } }
    fun leave() { viewModelScope.launch { flush() } }
    fun note(text: String?) {
        if (text != null) pauseNarration()
        mutable.update { it.copy(note = text) }
    }
    suspend fun flush() { writes.withLock { preparation.cancel(); narration.leave() } }
    override fun onCleared() {
        // ViewModel scope cancellation stops the session. Never block Main waiting for a
        // suspended leave() that must return to Main after native-engine cleanup.
        CoroutineScope(Dispatchers.Main.immediate).launch {
            writes.withLock {
                try {
                    preparation.cancel()
                    narration.leave()
                    publication?.close(); database.close()
                }
                finally { StorageAccess.readerClosed(this@ReaderViewModel) }
            }
        }
    }
}
