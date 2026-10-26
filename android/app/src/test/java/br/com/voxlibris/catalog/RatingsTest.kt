package br.com.voxlibris.catalog

import java.math.BigDecimal
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

class RatingsTest {
    private val store = MemoryRatingStore()
    private val ratings = Ratings(store)

    @Test fun personalRatingUsesOnlyFilledCriteriaAndRoundsHalfUp() = runTest {
        assertEquals(RatingResult.Saved, ratings.save("book", Rating(8.0, 7.5, 9.0, 8.0, "Minha impressão")))
        val current = ratings.current("book")
        assertEquals(BigDecimal("8.1"), current.average)
        assertEquals(4, current.filledCount)
        assertEquals("Minha impressão", current.comment)
    }

    @Test fun revisionRemovalAndZeroAlwaysRecalculateTheCurrentRating() = runTest {
        assertEquals(Rating(), ratings.current("book"))
        ratings.save("book", Rating(narrative = 8.0, idea = 9.0))
        assertEquals(BigDecimal("8.5"), ratings.current("book").average)
        assertEquals(2, ratings.current("book").filledCount)
        ratings.save("book", Rating(narrative = 8.0, fluency = 8.5))
        assertEquals(BigDecimal("8.3"), ratings.current("book").average)
        ratings.save("book", Rating(narrative = 0.0, fluency = 8.5))
        assertEquals(BigDecimal("4.3"), ratings.current("book").average)
        ratings.save("book", Rating(narrative = 0.0))
        assertEquals(BigDecimal("0.0"), ratings.current("book").average)
        assertEquals(1, ratings.current("book").filledCount)
        ratings.save("book", Rating(comment = "Ainda pensando"))
        assertNull(ratings.current("book").average)
        assertEquals(0, ratings.current("book").filledCount)
        assertEquals("Ainda pensando", ratings.current("book").comment)
    }

    @Test fun invalidCriteriaDoNotReplaceThePersonalRating() = runTest {
        val before = Rating(10.0, 0.0, 0.5, 9.5, "Preservar")
        ratings.save("book", before)
        for (invalid in listOf(-0.5, 10.5, 7.25, Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY)) {
            for (draft in listOf(Rating(narrative = invalid), Rating(fluency = invalid), Rating(idea = invalid), Rating(impact = invalid))) {
                assertEquals(RatingResult.Invalid, ratings.save("book", draft))
                assertEquals(before, ratings.current("book"))
            }
        }
    }

    @Test fun missingBookAndStorageFailurePreserveTheLastSavedJudgement() = runTest {
        val before = Rating(idea = 7.0, comment = "Intacto")
        ratings.save("book", before)
        assertEquals(RatingResult.Missing, ratings.save("missing", Rating(narrative = 9.0)))
        val failing = object : RatingStore by store {
            override suspend fun put(bookId: String, rating: Rating) {
                store.put(bookId, rating)
                throw java.io.IOException("Storage full")
            }
        }
        assertEquals(RatingResult.Failed, Ratings(failing).save("book", Rating(impact = 2.0)))
        assertEquals(before, ratings.current("book"))
    }

    @Test fun coroutineCancellationIsNeverReportedAsASavedRating() = runTest {
        val cancelled = object : RatingStore by store {
            override suspend fun put(bookId: String, rating: Rating) { throw kotlinx.coroutines.CancellationException() }
        }
        try {
            Ratings(cancelled).save("book", Rating(impact = 2.0))
            fail("Expected cancellation")
        } catch (_: kotlinx.coroutines.CancellationException) {
            assertEquals(Rating(), ratings.current("book"))
        }
    }
}

/** Storage double; real persistence and rollback are checked separately on Android. */
class MemoryRatingStore : RatingStore {
    private val rows = mutableMapOf<String, Rating>()
    override suspend fun bookExists(bookId: String) = bookId == "book"
    override suspend fun rating(bookId: String) = rows[bookId]
    override suspend fun put(bookId: String, rating: Rating) { rows[bookId] = rating }
    override suspend fun <T> transaction(block: suspend () -> T): T {
        val previous = rows.toMap()
        try { return block() } catch (failure: Throwable) {
            rows.clear(); rows.putAll(previous); throw failure
        }
    }
}
