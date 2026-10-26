package br.com.voxlibris.catalog

import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class ReadingsTest {
    private val store = MemoryReadingStore()
    private val readings = Readings(store)

    @Test fun statusChangesRequireExplicitConfirmation() = runTest {
        assertEquals(ReadingStatus.WANT_TO_READ, readings.history("book").status)
        assertEquals(ReadingResult.ConfirmationRequired, readings.changeStatus("book", ReadingStatus.READING))
        assertTrue(readings.history("book").records.isEmpty())
        assertEquals(ReadingResult.Changed, readings.changeStatus("book", ReadingStatus.READING, confirmed = true))
        assertEquals(ReadingStatus.READING, readings.history("book").status)
        assertNull(readings.history("book").records.single().startedOn)
    }

    @Test fun readerEventsNeverStartOrCompleteAReading() = runTest {
        assertTrue(readings.onReaderEvent("book", ReaderEvent.FILE_OPENED).records.isEmpty())
        readings.changeStatus("book", ReadingStatus.READING, true)
        val before = readings.history("book")
        assertEquals(before, readings.onReaderEvent("book", ReaderEvent.END_REACHED))
        assertEquals(before, readings.onReaderEvent("book", ReaderEvent.FILE_OPENED))
        assertEquals(before, readings.history("book"))
    }

    @Test fun transitionsKeepOneAttemptUntilExplicitReread() = runTest {
        for (status in listOf(ReadingStatus.READING, ReadingStatus.PAUSED, ReadingStatus.READING, ReadingStatus.COMPLETED)) {
            assertEquals(ReadingResult.Changed, readings.changeStatus("book", status, true))
            assertEquals(status, readings.history("book").status)
            assertEquals(1, readings.history("book").records.size)
        }
        val previous = readings.history("book").records.single()
        readings.changeStatus("book", ReadingStatus.WANT_TO_READ, true)
        assertEquals(previous, readings.history("book").records.single())
        assertEquals(ReadingResult.RereadRequired, readings.changeStatus("book", ReadingStatus.READING, true))
        assertEquals(ReadingResult.ConfirmationRequired, readings.startReread("book"))
        assertEquals(ReadingResult.Changed, readings.startReread("book", true))
        val history = readings.history("book")
        assertEquals(previous, history.records.first())
        assertEquals(2, history.records.last().number)
        assertNull(history.records.last().startedOn)
        assertNull(history.records.last().finishedOn)
        assertEquals(ReadingResult.NoPreviousReading, readings.startReread("book", true))
        readings.changeStatus("book", ReadingStatus.ABANDONED, true)
        assertEquals(ReadingStatus.ABANDONED, readings.history("book").status)
    }

    @Test fun externalReadingAllowsUnknownDatesAndCorrectionsWithoutChangingOlderAttempts() = runTest {
        assertEquals(ReadingResult.ConfirmationRequired, readings.recordExternal("book", ReadingStatus.COMPLETED))
        assertTrue(readings.history("book").records.isEmpty())
        readings.recordExternal("book", ReadingStatus.COMPLETED, confirmed = true)
        val old = readings.history("book").records.single()
        assertNull(old.startedOn)
        assertNull(old.finishedOn)
        val start = LocalDate.of(2020, 2, 1)
        val end = LocalDate.of(2020, 2, 20)
        assertEquals(ReadingResult.ConfirmationRequired,
            readings.correctReading("book", old.id, old.status, start, end))
        assertEquals(ReadingResult.Changed, readings.correctReading("book", old.id, old.status, start, end, true))
        assertEquals(start, readings.history("book").records.single().startedOn)
        assertEquals(end, readings.history("book").records.single().finishedOn)
        readings.startReread("book", true)
        val current = readings.history("book").records.last()
        readings.correctReading("book", old.id, ReadingStatus.ABANDONED, null, null, true)
        assertEquals(current, readings.history("book").records.last())
        assertEquals(ReadingStatus.READING, readings.history("book").status)
        assertNull(readings.history("book").records.first().finishedOn)
    }

    @Test fun invalidDatesMissingBooksAndFailuresLeaveHistoryIntact() = runTest {
        readings.recordExternal("book", ReadingStatus.COMPLETED, confirmed = true)
        val before = readings.history("book")
        assertEquals(ReadingResult.InvalidDates, readings.recordExternal("book", ReadingStatus.COMPLETED,
            LocalDate.of(2024, 3, 2), LocalDate.of(2024, 3, 1), true))
        assertEquals(ReadingResult.Missing, readings.changeStatus("missing", ReadingStatus.READING, true))
        assertEquals(ReadingResult.Missing, readings.correctReading("book", "missing", ReadingStatus.COMPLETED, null, null, true))
        val failing = object : ReadingStore by store {
            override suspend fun setStatus(bookId: String, status: ReadingStatus) {
                store.setStatus(bookId, status)
                throw java.io.IOException("Storage full")
            }
        }
        assertEquals(ReadingResult.Failed, Readings(failing).startReread("book", true))
        assertEquals(before, readings.history("book"))
    }
}

/** Storage double only; Android tests separately prove Room transactions and persistence. */
class MemoryReadingStore : ReadingStore {
    private val rows = linkedMapOf<String, ReadingRecord>()
    private val states = mutableMapOf<String, ReadingStatus>()
    override suspend fun status(bookId: String) = states[bookId] ?: ReadingStatus.WANT_TO_READ
    override suspend fun setStatus(bookId: String, status: ReadingStatus) { states[bookId] = status }
    override suspend fun bookExists(bookId: String) = bookId == "book"
    override suspend fun records(bookId: String) = rows.values.filter { it.bookId == bookId }.sortedBy { it.number }
    override suspend fun put(record: ReadingRecord) { rows[record.id] = record }
    override suspend fun <T> transaction(block: suspend () -> T): T {
        val previous = rows.toMap()
        val previousStates = states.toMap()
        try { return block() } catch (failure: Throwable) {
            rows.clear(); rows.putAll(previous); states.clear(); states.putAll(previousStates); throw failure
        }
    }
}
