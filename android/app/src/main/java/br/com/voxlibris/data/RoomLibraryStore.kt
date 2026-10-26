package br.com.voxlibris.data

import androidx.room.*
import br.com.voxlibris.catalog.*

@Entity(tableName = "libraries")
data class LibraryRow(@PrimaryKey val id: String, val name: String) {
    fun toLibrary() = Library(id, name)
}

@Entity(tableName = "book_libraries", primaryKeys = ["bookId", "libraryId"],
    indices = [Index("libraryId")],
    foreignKeys = [
        ForeignKey(entity = BookRow::class, parentColumns = ["id"], childColumns = ["bookId"], onDelete = ForeignKey.CASCADE),
        ForeignKey(entity = LibraryRow::class, parentColumns = ["id"], childColumns = ["libraryId"], onDelete = ForeignKey.CASCADE),
    ])
data class MembershipRow(val bookId: String, val libraryId: String)

@Dao
interface LibraryDao {
    @Query("SELECT * FROM libraries ORDER BY name COLLATE NOCASE, id")
    suspend fun collections(): List<LibraryRow>
    @Query("SELECT * FROM libraries WHERE id = :id")
    suspend fun collection(id: String): LibraryRow?
    @Upsert suspend fun put(library: LibraryRow)
    @Query("SELECT books.* FROM books INNER JOIN book_libraries ON books.id = book_libraries.bookId WHERE libraryId = :libraryId ORDER BY title COLLATE NOCASE, books.id")
    suspend fun books(libraryId: String): List<BookRow>
    @Query("SELECT libraries.* FROM libraries INNER JOIN book_libraries ON libraries.id = book_libraries.libraryId WHERE bookId = :bookId ORDER BY name COLLATE NOCASE, libraries.id")
    suspend fun forBook(bookId: String): List<LibraryRow>
    @Query("DELETE FROM book_libraries WHERE bookId = :bookId")
    suspend fun clearMemberships(bookId: String)
    @Insert suspend fun addMemberships(rows: List<MembershipRow>)
    @Query("DELETE FROM libraries WHERE id = :libraryId")
    suspend fun delete(libraryId: String)
}

class RoomLibraryStore(private val database: CatalogDatabase) : LibraryStore {
    private val dao = database.libraryDao()
    override suspend fun collections() = dao.collections().map(LibraryRow::toLibrary)
    override suspend fun collection(id: String) = dao.collection(id)?.toLibrary()
    override suspend fun put(library: Library) = dao.put(LibraryRow(library.id, library.name))
    override suspend fun books(libraryId: String) = dao.books(libraryId).map(BookRow::toBook)
    override suspend fun forBook(bookId: String) = dao.forBook(bookId).map(LibraryRow::toLibrary)
    override suspend fun bookExists(bookId: String) = database.catalogDao().book(bookId) != null
    override suspend fun replaceMemberships(bookId: String, libraryIds: Set<String>) = database.withTransaction {
        dao.clearMemberships(bookId)
        dao.addMemberships(libraryIds.map { MembershipRow(bookId, it) })
    }
    override suspend fun delete(libraryId: String) = dao.delete(libraryId)
    override suspend fun <T> transaction(block: suspend () -> T): T = database.withTransaction { block() }
}
