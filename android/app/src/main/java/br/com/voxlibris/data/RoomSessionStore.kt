package br.com.voxlibris.data

import androidx.room.*
import br.com.voxlibris.reader.*

@Entity(tableName = "book_documents", foreignKeys = [
    ForeignKey(entity = BookRow::class, parentColumns = ["id"], childColumns = ["bookId"], onDelete = ForeignKey.CASCADE),
])
data class BookDocumentRow(@PrimaryKey val bookId: String, val sha256: String, val name: String,
    val bytes: Long, val reviewRequired: Boolean, val openedAt: Long,
    @ColumnInfo(defaultValue = "'EPUB'") val format: String = "EPUB") {
    fun document() = BookDocument(bookId, sha256, name, bytes, reviewRequired, openedAt, format)
}

@Entity(tableName = "reader_points", primaryKeys = ["bookId", "sha256"], foreignKeys = [
    ForeignKey(entity = BookRow::class, parentColumns = ["id"], childColumns = ["bookId"], onDelete = ForeignKey.CASCADE),
])
data class ReaderPointRow(val bookId: String, val sha256: String, val source: String, val block: Int,
    val sentence: Int, val selector: String, val start: Int, val end: Int, val locator: String, val indexVersion: Int,
    @ColumnInfo(defaultValue = "''") val mediaId: String = "",
    @ColumnInfo(defaultValue = "0") val mediaOffsetMs: Long = 0) {
    fun point() = ReadingPoint(source, block, sentence, selector, start, end, locator, indexVersion, mediaId, mediaOffsetMs)
}

@Entity(tableName = "reader_appearance")
data class ReaderAppearanceRow(@PrimaryKey val id: Int = 1, val fontScale: Double = 1.0)

@Dao
interface SessionDao {
    @Query("SELECT * FROM book_documents WHERE bookId = :bookId")
    suspend fun active(bookId: String): BookDocumentRow?
    @Query("SELECT * FROM book_documents ORDER BY openedAt DESC, bookId")
    suspend fun documents(): List<BookDocumentRow>
    @Upsert suspend fun attach(row: BookDocumentRow)
    @Query("SELECT * FROM reader_points WHERE bookId = :bookId AND sha256 = :sha256")
    suspend fun point(bookId: String, sha256: String): ReaderPointRow?
    @Upsert suspend fun save(row: ReaderPointRow)
    @Query("SELECT * FROM reader_appearance WHERE id = 1")
    suspend fun appearance(): ReaderAppearanceRow?
    @Upsert suspend fun appearance(row: ReaderAppearanceRow)
}

class RoomSessionStore(private val database: CatalogDatabase) : SessionStore {
    private val dao = database.sessionDao()
    override suspend fun bookExists(bookId: String) = database.catalogDao().book(bookId) != null
    override suspend fun active(bookId: String) = dao.active(bookId)?.document()
    override suspend fun documents() = dao.documents().map(BookDocumentRow::document)
    override suspend fun attach(document: BookDocument) = with(document) {
        dao.attach(BookDocumentRow(bookId, sha256, name, bytes, reviewRequired, openedAt, format))
    }
    override suspend fun point(bookId: String, sha256: String) = dao.point(bookId, sha256)?.point()
    override suspend fun save(bookId: String, sha256: String, point: ReadingPoint) = with(point) {
        dao.save(ReaderPointRow(bookId, sha256, source, block, sentence, selector, start, end, locator, indexVersion, mediaId, mediaOffsetMs))
    }
    override suspend fun <T> transaction(block: suspend () -> T): T = database.withTransaction { block() }
}
