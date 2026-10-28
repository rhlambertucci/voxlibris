package br.com.voxlibris.reader

import br.com.voxlibris.voice.LocalVoice
import br.com.voxlibris.catalog.StorageAccess
import java.io.File
import java.util.UUID
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

sealed interface PreparationSelection {
    data class Minutes(val count: Int) : PreparationSelection
    data class Chapter(val source: String) : PreparationSelection
    data object Book : PreparationSelection
}
enum class PreparationStatus { QUEUED, RUNNING, PAUSED, FAILED, COMPLETE }
data class PreparationJob(val id: String, val bookId: String, val documentHash: String,
    val voice: LocalVoice, val configuration: String, val label: String,
    val startIndex: Int, val endIndex: Int, val nextIndex: Int, val limitMs: Long = 0,
    val durationMs: Long = 0, val elapsedMs: Long = 0,
    val status: PreparationStatus = PreparationStatus.QUEUED, val message: String? = null,
    val createdAt: Long = System.currentTimeMillis())
data class CachedAudio(val id: String, val pack: String, val byteOffset: Long, val byteLength: Long,
    val durationMs: Long, val timelineStartMs: Long, val sha256: String)
data class AudioClip(val file: File, val byteOffset: Long, val byteLength: Long, val durationMs: Long)
data class EncodedAudio(val file: File, val durationMs: Long)
interface PreparedAudioEncoder { suspend fun encode(wav: File): EncodedAudio }
interface PreparedAudioStore {
    suspend fun jobs(): List<PreparationJob>
    suspend fun save(job: PreparationJob)
    suspend fun segment(id: String): CachedAudio?
    suspend fun segments(pack: String): List<CachedAudio>
    /** Metadata and confirmed progress must commit in the same transaction, after the file sync. */
    suspend fun commit(job: PreparationJob, segment: CachedAudio?)
    suspend fun speed(): Float
    suspend fun speed(value: Float)
}
data class PreparationState(val jobs: List<PreparationJob> = emptyList(), val running: Boolean = false,
    val message: String? = null)

/** Durable preparation use cases. Starting/resuming is explicit; restored jobs never auto-run. */
class PreparedAudioSessions(private val reading: ReadingSessions, private val speech: SentenceSpeech,
    private val encoder: PreparedAudioEncoder, private val store: PreparedAudioStore,
    private val files: PackedAudioFiles, private val scope: CoroutineScope) {
    val configuration get() = "${speech.configuration}|opus32:ogg-pack1"
    private val mutable = MutableStateFlow(PreparationState())
    val state = mutable.asStateFlow()
    private val commands = Mutex()
    private var worker: Job? = null

    suspend fun restore() = commands.withLock {
        StorageAccess.gate.withLock {
            check(worker?.isActive != true)
            for (job in store.jobs()) {
                files.recover(job.id, store.segments(job.id))
                if (job.status == PreparationStatus.RUNNING || job.status == PreparationStatus.QUEUED)
                    store.save(job.copy(status = PreparationStatus.PAUSED,
                        message = "Preparo interrompido. Retome para continuar dos segmentos confirmados."))
            }
            refresh()
        }
    }

    suspend fun prepare(session: SilentSession, voice: LocalVoice, selection: PreparationSelection): String = commands.withLock {
        StorageAccess.gate.withLock {
            check(reading.isCurrent(session)) { "O arquivo mudou. Reabra o livro antes de preparar." }
            val sentences = session.content.sentences
            val currentIndex = sentences.indexOfFirst { it.point() == session.point.contentPoint() }
            val chapter = if (selection is PreparationSelection.Chapter) {
                val selectedIndex = currentIndex.takeIf { session.point.source == selection.source }
                    ?: sentences.indexOfFirst { it.source == selection.source }
                session.content.chapters.firstOrNull { selectedIndex in it.startIndex until it.endIndex }
            } else null
            val start = when (selection) {
                PreparationSelection.Book -> 0
                is PreparationSelection.Chapter -> chapter?.startIndex ?: sentences.indexOfFirst { it.source == selection.source }
                is PreparationSelection.Minutes -> currentIndex
            }
            require(start >= 0)
            val end = if (selection is PreparationSelection.Chapter)
                chapter?.endIndex ?: (start until sentences.size).firstOrNull { sentences[it].source != selection.source } ?: sentences.size
                else sentences.size
            check((start until end).all { session.canNarrate(sentences[it].point()) }) {
                "A seleção contém extração problemática. Confira o PDF ou prepare apenas uma parte anterior ao aviso."
            }
            if (selection is PreparationSelection.Minutes) require(selection.count in 1..120)
            val limit = if (selection is PreparationSelection.Minutes) selection.count * 60000L else 0L
            val label = when (selection) {
                PreparationSelection.Book -> "Livro inteiro"
                is PreparationSelection.Chapter -> chapter?.title?.takeIf { it.isNotBlank() } ?: "Parte atual"
                is PreparationSelection.Minutes -> "${selection.count} minutos a partir do ponto"
            }
            val job = PreparationJob(UUID.randomUUID().toString(), session.document.bookId, session.document.sha256,
                voice, configuration, label, start, end, start, limit)
            store.save(job)
            refresh()
            startQueue()
            job.id
        }
    }

    suspend fun resume(id: String) = commands.withLock {
        StorageAccess.gate.withLock {
            val job = store.jobs().first { it.id == id }
            check(job.configuration == configuration) { "As vozes ou configurações mudaram. Crie um novo preparo; o áudio anterior foi preservado." }
            if (job.status != PreparationStatus.COMPLETE && job.status != PreparationStatus.RUNNING) {
                store.save(job.copy(status = PreparationStatus.QUEUED, message = null))
                refresh(); startQueue()
            }
        }
    }

    suspend fun cancel() = commands.withLock {
        worker?.cancelAndJoin(); worker = null
        try {
            for (job in store.jobs()) if (job.status == PreparationStatus.QUEUED || job.status == PreparationStatus.RUNNING)
                store.save(job.copy(status = PreparationStatus.PAUSED, message = "Preparo pausado. Os segmentos confirmados foram preservados."))
            refresh()
        } catch (cancelled: CancellationException) { throw cancelled }
        catch (_: Exception) { reportStorageFailure() }
    }

    suspend fun preference(): Float = store.speed().takeIf { it in supportedSpeeds } ?: 1.15f
    suspend fun preference(speed: Float) { require(speed in supportedSpeeds); store.speed(speed) }
    fun segment(session: SilentSession, sentence: ReadingSentence, voice: LocalVoice) =
        AudioSegment(session.document.sha256, sentence, voice, configuration)

    suspend fun audio(session: SilentSession, sentence: ReadingSentence, voice: LocalVoice): AudioClip? {
        val cached = store.segment(segment(session, sentence, voice).id) ?: return null
        return files.clip(cached)
    }

    private fun startQueue() {
        if (worker?.isActive == true) return
        mutable.value = mutable.value.copy(message = null)
        val next = scope.launch(start = CoroutineStart.LAZY) {
            try {
                while (isActive) {
                    val job = store.jobs().firstOrNull { it.status == PreparationStatus.QUEUED } ?: break
                    run(job)
                    if (mutable.value.message != null) break
                }
                refresh()
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) { reportStorageFailure() }
        }
        worker = next
        // A request can arrive after the final empty-queue read, while this worker is still
        // completing. Hand off under the command lock. Never make cancelAndJoin wait for it.
        next.invokeOnCompletion {
            scope.launch {
                commands.withLock {
                    if (worker === next) {
                        worker = null
                        try {
                            if (mutable.value.message == null && store.jobs().any { it.status == PreparationStatus.QUEUED })
                                startQueue()
                        } catch (cancelled: CancellationException) { throw cancelled }
                        catch (_: Exception) { reportStorageFailure() }
                    }
                }
            }
        }
        next.start()
    }

    private suspend fun refresh() {
        val jobs = store.jobs()
        mutable.value = PreparationState(jobs, mutable.value.message == null && jobs.any {
            it.status == PreparationStatus.RUNNING || it.status == PreparationStatus.QUEUED
        }, mutable.value.message)
    }

    private suspend fun run(original: PreparationJob) {
        val lease = Any()
        val queued = StorageAccess.gate.withLock {
            // Removal may delete this job or rewind a shared preparation before it starts.
            store.jobs().firstOrNull { it.id == original.id && it.status == PreparationStatus.QUEUED }
                ?.also { StorageAccess.readerOpened(lease) }
        } ?: return
        var job = queued.copy(status = PreparationStatus.RUNNING, message = null)
        try {
            store.save(job); refresh()
            check(job.configuration == configuration) { "A configuração mudou. Crie um novo preparo." }
            val session = (reading.open(job.bookId) as? OpenResult.Opened)?.session
                ?: error("Reabra o arquivo do livro para continuar o preparo.")
            check(session.document.sha256 == job.documentHash) { "O arquivo mudou. Crie um preparo para esta edição." }
            files.recover(job.id, store.segments(job.id))
            while (job.nextIndex < job.endIndex && (job.limitMs == 0L || job.durationMs < job.limitMs)) {
                currentCoroutineContext().ensureActive()
                val started = System.nanoTime()
                val sentence = session.content.sentences[job.nextIndex]
                check(session.canNarrate(sentence.point()) && reading.isCurrent(session)) { "O arquivo mudou ou o texto exige conferência. Reabra o livro." }
                val segment = segment(session, sentence, job.voice)
                val existing = store.segment(segment.id)?.takeIf { files.clip(it) != null }
                val cached = if (existing != null) existing else {
                    files.requireSpace()
                    val wav = speech.audio(AudioSegment(session.document.sha256, sentence, job.voice, speech.configuration))
                    val encoded = encoder.encode(wav)
                    currentCoroutineContext().ensureActive()
                    check(reading.isCurrent(session)) { "O arquivo mudou. O ponto e os segmentos anteriores foram preservados." }
                    files.append(job.id, segment.id, encoded, job.durationMs)
                }
                val confirmed = job.copy(nextIndex = job.nextIndex + 1, durationMs = job.durationMs + cached.durationMs,
                    elapsedMs = job.elapsedMs + (System.nanoTime() - started) / 1000000)
                // Cancellation cannot split a successful metadata transaction from our local cursor.
                withContext(NonCancellable) { store.commit(confirmed, cached); job = confirmed }
                refresh()
            }
            job = job.copy(status = PreparationStatus.COMPLETE)
            store.save(job)
        } catch (cancelled: CancellationException) {
            withContext(NonCancellable) { recordFailure(job, PreparationStatus.PAUSED,
                "Preparo pausado. Retome dos segmentos confirmados.") }
            throw cancelled
        } catch (_: LinkageError) {
            recordFailure(job, PreparationStatus.FAILED, "O motor não abriu. Atualize o aplicativo e retome o preparo.")
        } catch (error: Exception) {
            recordFailure(job, PreparationStatus.FAILED,
                error.message ?: "Falha no preparo. Confira as vozes e o espaço livre e retome.")
        } finally {
            try {
                withContext(NonCancellable) {
                    speech.close()
                    try { refresh() } catch (_: Exception) { reportStorageFailure() }
                }
            } finally { StorageAccess.readerClosed(lease) }
        }
    }

    private suspend fun recordFailure(job: PreparationJob, status: PreparationStatus, message: String) {
        try { store.save(job.copy(status = status, message = message)) }
        catch (_: Exception) { reportStorageFailure() }
    }
    private fun reportStorageFailure() {
        mutable.value = mutable.value.copy(running = false,
            message = "Não foi possível atualizar o preparo. Libere espaço e reabra o leitor; o último progresso confirmado foi preservado.")
    }

    companion object { val supportedSpeeds = setOf(0.9f, 1.0f, 1.15f, 1.5f, 2.0f) }
}
