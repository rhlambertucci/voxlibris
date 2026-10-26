package br.com.voxlibris.catalog

import java.time.LocalDate
import java.util.UUID
import kotlinx.coroutines.CancellationException

enum class ReadingStatus { WANT_TO_READ, READING, PAUSED, COMPLETED, ABANDONED }
enum class ReaderEvent { FILE_OPENED, END_REACHED }

data class ReadingRecord(
    val id: String,
    val bookId: String,
    val number: Int,
    val status: ReadingStatus,
    val startedOn: LocalDate? = null,
    val finishedOn: LocalDate? = null,
)

data class ReadingHistory(val status: ReadingStatus = ReadingStatus.WANT_TO_READ, val records: List<ReadingRecord> = emptyList())

interface ReadingStore {
    suspend fun bookExists(bookId: String): Boolean
    suspend fun status(bookId: String): ReadingStatus
    suspend fun setStatus(bookId: String, status: ReadingStatus)
    suspend fun records(bookId: String): List<ReadingRecord>
    suspend fun put(record: ReadingRecord)
    suspend fun <T> transaction(block: suspend () -> T): T
}

sealed interface ReadingResult {
    data object Changed : ReadingResult
    data object ConfirmationRequired : ReadingResult
    data object RereadRequired : ReadingResult
    data object NoPreviousReading : ReadingResult
    data object InvalidDates : ReadingResult
    data object Missing : ReadingResult
    data object Failed : ReadingResult
}

/** Public catalog use cases for confirmed reading history, independent of a reader UI. */
class Readings(private val store: ReadingStore) {
    suspend fun history(bookId: String) = store.transaction { ReadingHistory(store.status(bookId), store.records(bookId)) }

    suspend fun changeStatus(bookId: String, status: ReadingStatus, confirmed: Boolean = false): ReadingResult =
        mutate(confirmed) {
            if (!store.bookExists(bookId)) return@mutate ReadingResult.Missing
            val records = store.records(bookId)
            val current = records.lastOrNull()
            if (store.status(bookId) == status) return@mutate ReadingResult.Changed
            if (status == ReadingStatus.WANT_TO_READ) {
                store.setStatus(bookId, status)
                return@mutate ReadingResult.Changed
            }
            if (current?.status in terminal && status in setOf(ReadingStatus.READING, ReadingStatus.PAUSED))
                return@mutate ReadingResult.RereadRequired
            val record = current?.copy(status = status)
                ?: ReadingRecord(UUID.randomUUID().toString(), bookId, 1, status)
            store.put(record)
            store.setStatus(bookId, status)
            ReadingResult.Changed
        }

    /** Reader notifications are observations, never consent to change a reading. */
    suspend fun onReaderEvent(bookId: String, event: ReaderEvent): ReadingHistory = when (event) {
        ReaderEvent.FILE_OPENED, ReaderEvent.END_REACHED -> history(bookId)
    }

    suspend fun startReread(bookId: String, confirmed: Boolean = false): ReadingResult = mutate(confirmed) {
        if (!store.bookExists(bookId)) return@mutate ReadingResult.Missing
        val previous = store.records(bookId).lastOrNull()
        if (previous == null || previous.status !in terminal) return@mutate ReadingResult.NoPreviousReading
        store.put(ReadingRecord(UUID.randomUUID().toString(), bookId, previous.number + 1, ReadingStatus.READING))
        store.setStatus(bookId, ReadingStatus.READING)
        ReadingResult.Changed
    }

    /** Recording an external reading is explicit; unknown dates stay null. */
    suspend fun recordExternal(
        bookId: String, status: ReadingStatus, startedOn: LocalDate? = null, finishedOn: LocalDate? = null,
        confirmed: Boolean = false,
    ): ReadingResult = mutate(confirmed) {
        if (!store.bookExists(bookId)) return@mutate ReadingResult.Missing
        if (!validDates(startedOn, finishedOn)) return@mutate ReadingResult.InvalidDates
        val number = (store.records(bookId).lastOrNull()?.number ?: 0) + 1
        store.put(ReadingRecord(UUID.randomUUID().toString(), bookId, number, status, startedOn, finishedOn))
        store.setStatus(bookId, status)
        ReadingResult.Changed
    }

    suspend fun correctReading(
        bookId: String, recordId: String, status: ReadingStatus, startedOn: LocalDate?, finishedOn: LocalDate?,
        confirmed: Boolean = false,
    ): ReadingResult = mutate(confirmed) {
        if (!store.bookExists(bookId)) return@mutate ReadingResult.Missing
        val record = store.records(bookId).firstOrNull { it.id == recordId } ?: return@mutate ReadingResult.Missing
        if (!validDates(startedOn, finishedOn)) return@mutate ReadingResult.InvalidDates
        store.put(record.copy(status = status, startedOn = startedOn, finishedOn = finishedOn))
        if (store.records(bookId).lastOrNull()?.id == recordId) store.setStatus(bookId, status)
        ReadingResult.Changed
    }

    private fun validDates(start: LocalDate?, end: LocalDate?) = start == null || end == null || !end.isBefore(start)

    private suspend fun mutate(confirmed: Boolean, block: suspend () -> ReadingResult): ReadingResult {
        if (!confirmed) return ReadingResult.ConfirmationRequired
        return try { store.transaction(block) }
        catch (cancelled: CancellationException) { throw cancelled }
        catch (_: Exception) { ReadingResult.Failed }
    }

    private val terminal = setOf(ReadingStatus.COMPLETED, ReadingStatus.ABANDONED)
}
