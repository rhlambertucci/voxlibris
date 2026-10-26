package br.com.voxlibris.data

import androidx.room.*
import br.com.voxlibris.catalog.*
import java.time.LocalDate

@Entity(tableName = "reading_states", foreignKeys = [
    ForeignKey(entity = BookRow::class, parentColumns = ["id"], childColumns = ["bookId"], onDelete = ForeignKey.CASCADE),
])
data class ReadingStateRow(@PrimaryKey val bookId: String, val status: String)

@Entity(tableName = "readings", indices = [Index(value = ["bookId", "number"], unique = true)], foreignKeys = [
    ForeignKey(entity = BookRow::class, parentColumns = ["id"], childColumns = ["bookId"], onDelete = ForeignKey.CASCADE),
])
data class ReadingRow(
    @PrimaryKey val id: String,
    val bookId: String,
    val number: Int,
    val status: String,
    val startedOn: String?,
    val finishedOn: String?,
) {
    fun toRecord() = ReadingRecord(id, bookId, number, ReadingStatus.valueOf(status),
        startedOn?.let(LocalDate::parse), finishedOn?.let(LocalDate::parse))
}

@Dao
interface ReadingDao {
    @Query("SELECT * FROM readings WHERE bookId = :bookId ORDER BY number")
    suspend fun records(bookId: String): List<ReadingRow>
    @Query("SELECT status FROM reading_states WHERE bookId = :bookId")
    suspend fun status(bookId: String): String?
    @Upsert suspend fun put(row: ReadingRow)
    @Upsert suspend fun setStatus(row: ReadingStateRow)
}

class RoomReadingStore(private val database: CatalogDatabase) : ReadingStore {
    private val dao = database.readingDao()
    override suspend fun bookExists(bookId: String) = database.catalogDao().book(bookId) != null
    override suspend fun records(bookId: String) = dao.records(bookId).map(ReadingRow::toRecord)
    override suspend fun status(bookId: String) = dao.status(bookId)?.let(ReadingStatus::valueOf) ?: ReadingStatus.WANT_TO_READ
    override suspend fun setStatus(bookId: String, status: ReadingStatus) = dao.setStatus(ReadingStateRow(bookId, status.name))
    override suspend fun put(record: ReadingRecord) = dao.put(ReadingRow(record.id, record.bookId, record.number,
        record.status.name, record.startedOn?.toString(), record.finishedOn?.toString()))
    override suspend fun <T> transaction(block: suspend () -> T): T = database.withTransaction { block() }
}
