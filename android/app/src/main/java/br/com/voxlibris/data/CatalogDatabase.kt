package br.com.voxlibris.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.*
import br.com.voxlibris.catalog.*
import java.io.File

@Entity(tableName = "books")
data class BookRow(
    @PrimaryKey val id: String,
    val title: String,
    val author: String?,
    val synopsis: String,
    val genre: String,
    val language: String,
    val publisher: String,
    val year: String,
    val isbn: String,
    @ColumnInfo(typeAffinity = ColumnInfo.BLOB) val cover: ByteArray?,
    @ColumnInfo(defaultValue = "''") val bibliographicSource: String = "",
) {
    fun toBook() = Book(id, title, author,
        BookDraft(title, author.orEmpty(), synopsis, genre, language, publisher, year, isbn, cover, bibliographicSource))
}

@Entity(tableName = "settings")
data class SettingsRow(@PrimaryKey val id: Int = 1, val night: Boolean = false)

@Dao
interface CatalogDao {
    @Query("SELECT * FROM books ORDER BY title COLLATE NOCASE, id")
    suspend fun books(): List<BookRow>
    @Query("SELECT * FROM books WHERE id = :id")
    suspend fun book(id: String): BookRow?
    @Upsert suspend fun put(book: BookRow)
    @Query("SELECT * FROM settings WHERE id = 1")
    suspend fun settings(): SettingsRow?
    @Upsert suspend fun settings(value: SettingsRow)
}

@Database(entities = [BookRow::class, SettingsRow::class, LibraryRow::class, MembershipRow::class,
    ReadingStateRow::class, ReadingRow::class, RatingRow::class,
    DeclaredProfileRow::class, ProfileInferenceRow::class, LibraryContextRow::class, RequestContextRow::class,
    ConversationRow::class, AnalysisRow::class, GenerationSettingsRow::class,
    RecommendationListRow::class, RecommendationItemRow::class, BlockedWorkRow::class,
    BookDocumentRow::class, ReaderPointRow::class, ReaderAppearanceRow::class,
    PreparationRow::class, PreparedSegmentRow::class, PreparedAudioPreferenceRow::class, PendingFileRemoval::class],
    version = 13, exportSchema = true,
    autoMigrations = [AutoMigration(from = 1, to = 2), AutoMigration(from = 2, to = 3), AutoMigration(from = 3, to = 4),
        AutoMigration(from = 4, to = 5), AutoMigration(from = 5, to = 6), AutoMigration(from = 6, to = 7),
        AutoMigration(from = 7, to = 8), AutoMigration(from = 8, to = 9), AutoMigration(from = 9, to = 10),
        AutoMigration(from = 10, to = 11), AutoMigration(from = 11, to = 12), AutoMigration(from = 12, to = 13)])
abstract class CatalogDatabase : RoomDatabase() {
    abstract fun catalogDao(): CatalogDao
    abstract fun libraryDao(): LibraryDao
    abstract fun readingDao(): ReadingDao
    abstract fun ratingDao(): RatingDao
    abstract fun profileDao(): ProfileDao
    abstract fun conversationDao(): ConversationDao
    abstract fun recommendationDao(): RecommendationDao
    abstract fun sessionDao(): SessionDao
    abstract fun preparedAudioDao(): PreparedAudioDao
    abstract fun storageDao(): StorageDao
    companion object {
        fun open(context: Context, name: String = "voxlibris.db", storageRoot: java.io.File = context.filesDir): CatalogDatabase =
            Room.databaseBuilder(context.applicationContext, CatalogDatabase::class.java, name)
                .addCallback(RestorePublication.callback(storageRoot)).build()

        fun readNightSync(context: Context, name: String = "voxlibris.db"): Boolean =
            readNightFromDatabaseFile(context.applicationContext.getDatabasePath(name))

        internal fun readNightFromDatabaseFile(file: File): Boolean {
            if (!file.isFile) return false
            return try {
                SQLiteDatabase.openDatabase(
                    file.path,
                    null,
                    SQLiteDatabase.OPEN_READONLY or SQLiteDatabase.NO_LOCALIZED_COLLATORS,
                ).use { db ->
                    db.rawQuery("SELECT night FROM settings WHERE id = 1 LIMIT 1", null).use { cursor ->
                        if (cursor.moveToFirst()) cursor.getInt(0) != 0 else false
                    }
                }
            } catch (_: Exception) {
                false
            }
        }
    }
}

class RoomBookStore(private val database: CatalogDatabase) : BookStore {
    private val dao = database.catalogDao()
    override suspend fun books() = dao.books().map(BookRow::toBook)
    override suspend fun book(id: String) = dao.book(id)?.toBook()
    override suspend fun night() = dao.settings()?.night ?: false
    override suspend fun setNight(night: Boolean) = dao.settings(SettingsRow(night = night))
    override suspend fun put(book: Book) {
        val draft = book.metadata
        dao.put(BookRow(book.id, book.title, book.author, draft.synopsis, draft.genre,
            draft.language, draft.publisher, draft.year, draft.isbn, draft.cover, draft.bibliographicSource))
    }
    override suspend fun <T> transaction(block: suspend () -> T): T = database.withTransaction { block() }
}
