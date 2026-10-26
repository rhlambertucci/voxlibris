package br.com.voxlibris.catalog

import java.math.BigDecimal
import java.math.RoundingMode
import kotlinx.coroutines.CancellationException

data class Rating(
    val narrative: Double? = null,
    val fluency: Double? = null,
    val idea: Double? = null,
    val impact: Double? = null,
    val comment: String = "",
) {
    private val scores get() = listOfNotNull(narrative, fluency, idea, impact)
    val valid get() = scores.all { it.isFinite() && it in 0.0..10.0 && it * 2 == (it * 2).toInt().toDouble() }
    val filledCount get() = scores.size
    val average: BigDecimal? get() = scores.takeIf { it.isNotEmpty() }?.let {
        it.fold(BigDecimal.ZERO) { sum, score -> sum + BigDecimal.valueOf(score) }
            .divide(BigDecimal(it.size), 1, RoundingMode.HALF_UP)
    }
}

interface RatingStore {
    suspend fun bookExists(bookId: String): Boolean
    suspend fun rating(bookId: String): Rating?
    suspend fun put(bookId: String, rating: Rating)
    suspend fun <T> transaction(block: suspend () -> T): T
}

sealed interface RatingResult {
    data object Saved : RatingResult
    data object Invalid : RatingResult
    data object Missing : RatingResult
    data object Failed : RatingResult
}

/** One current personal judgement per work, independent of collections and reading attempts. */
class Ratings(private val store: RatingStore) {
    suspend fun current(bookId: String): Rating = store.rating(bookId) ?: Rating()

    suspend fun save(bookId: String, rating: Rating): RatingResult = try {
        store.transaction {
            if (!store.bookExists(bookId)) return@transaction RatingResult.Missing
            if (!rating.valid) return@transaction RatingResult.Invalid
            store.put(bookId, rating)
            RatingResult.Saved
        }
    } catch (cancelled: CancellationException) { throw cancelled }
    catch (_: Exception) { RatingResult.Failed }
}
