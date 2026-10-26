package br.com.voxlibris.data

import androidx.room.*
import br.com.voxlibris.catalog.*

@Entity(tableName = "ratings", foreignKeys = [
    ForeignKey(entity = BookRow::class, parentColumns = ["id"], childColumns = ["bookId"], onDelete = ForeignKey.CASCADE),
])
data class RatingRow(
    @PrimaryKey val bookId: String,
    val narrative: Double?,
    val fluency: Double?,
    val idea: Double?,
    val impact: Double?,
    val comment: String,
) {
    fun toRating() = Rating(narrative, fluency, idea, impact, comment)
}

@Dao
interface RatingDao {
    @Query("SELECT * FROM ratings WHERE bookId = :bookId")
    suspend fun rating(bookId: String): RatingRow?
    @Upsert suspend fun put(row: RatingRow)
}

class RoomRatingStore(private val database: CatalogDatabase) : RatingStore {
    private val dao = database.ratingDao()
    override suspend fun bookExists(bookId: String) = database.catalogDao().book(bookId) != null
    override suspend fun rating(bookId: String) = dao.rating(bookId)?.toRating()
    override suspend fun put(bookId: String, rating: Rating) = dao.put(RatingRow(bookId,
        rating.narrative, rating.fluency, rating.idea, rating.impact, rating.comment))
    override suspend fun <T> transaction(block: suspend () -> T): T = database.withTransaction { block() }
}
