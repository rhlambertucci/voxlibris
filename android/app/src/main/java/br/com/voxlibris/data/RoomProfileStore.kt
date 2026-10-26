package br.com.voxlibris.data

import androidx.room.*
import br.com.voxlibris.profile.*

/** The singleton is exclusively reader-authored. Inferences never write these fields. */
@Entity(tableName = "declared_profile")
data class DeclaredProfileRow(
    @PrimaryKey val id: Int = 1,
    val interests: String,
    val themes: String,
    val references: String,
) {
    fun toPreferences() = DeclaredPreferences(interests, themes, references)
}

@Entity(tableName = "profile_inferences")
data class ProfileInferenceRow(
    @PrimaryKey val id: String,
    val field: String,
    val text: String,
    val source: String,
    val state: String,
    @ColumnInfo(defaultValue = "''") val originalText: String = "",
) {
    fun toInference() = ProfileInference(id, ProfileField.valueOf(field), text, source, InferenceState.valueOf(state), originalText.ifBlank { text })
}

@Entity(tableName = "library_contexts", foreignKeys = [
    ForeignKey(entity = LibraryRow::class, parentColumns = ["id"], childColumns = ["libraryId"], onDelete = ForeignKey.CASCADE),
])
data class LibraryContextRow(@PrimaryKey val libraryId: String, val text: String)

@Entity(tableName = "request_context")
data class RequestContextRow(@PrimaryKey val id: Int = 1, val text: String)

@Dao
interface ProfileDao {
    @Query("SELECT * FROM declared_profile WHERE id = 1") suspend fun declared(): DeclaredProfileRow?
    @Upsert suspend fun putDeclared(row: DeclaredProfileRow)
    @Query("SELECT * FROM profile_inferences ORDER BY id") suspend fun inferences(): List<ProfileInferenceRow>
    @Upsert suspend fun putInference(row: ProfileInferenceRow)
    @Query("DELETE FROM declared_profile") suspend fun clearDeclared()
    @Query("DELETE FROM profile_inferences WHERE state != 'REFUSED'") suspend fun clearUnrefusedInferences()
    @Query("SELECT text FROM library_contexts WHERE libraryId = :id") suspend fun libraryContext(id: String): String?
    @Query("SELECT text FROM request_context WHERE id = 1") suspend fun requestContext(): String?
    @Upsert suspend fun putLibraryContext(row: LibraryContextRow)
    @Upsert suspend fun putRequestContext(row: RequestContextRow)
}

class RoomProfileStore(private val database: CatalogDatabase) : ProfileStore {
    private val dao = database.profileDao()
    override suspend fun current(): ReaderProfile = database.withTransaction {
        ReaderProfile(dao.declared()?.toPreferences() ?: DeclaredPreferences(), dao.inferences().map { it.toInference() })
    }
    override suspend fun putDeclared(preferences: DeclaredPreferences) = dao.putDeclared(
        DeclaredProfileRow(interests = preferences.interests, themes = preferences.themes, references = preferences.references))
    override suspend fun clearProfile() {
        dao.clearDeclared()
        dao.clearUnrefusedInferences()
    }
    override suspend fun libraryExists(id: String) = database.libraryDao().collection(id) != null
    override suspend fun context(scope: ContextScope): String = when (scope) {
        is ContextScope.Library -> dao.libraryContext(scope.id)
        ContextScope.Request -> dao.requestContext()
    }.orEmpty()
    override suspend fun putContext(scope: ContextScope, text: String) = when (scope) {
        is ContextScope.Library -> dao.putLibraryContext(LibraryContextRow(scope.id, text))
        ContextScope.Request -> dao.putRequestContext(RequestContextRow(text = text))
    }
    override suspend fun <T> transaction(block: suspend () -> T): T = database.withTransaction { block() }
}
