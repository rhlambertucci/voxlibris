package br.com.voxlibris.data

import androidx.room.*
import br.com.voxlibris.catalog.*
import java.io.File
import java.nio.file.Files

@Entity(tableName = "pending_file_removals")
data class PendingFileRemoval(@PrimaryKey val path: String)

@Dao
interface StorageDao {
    @Query("SELECT * FROM pending_file_removals") suspend fun pending(): List<PendingFileRemoval>
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun enqueue(row: PendingFileRemoval)
    @Query("DELETE FROM pending_file_removals WHERE path = :path") suspend fun forget(path: String)
    @Query("DELETE FROM book_documents WHERE bookId = :bookId") suspend fun detach(bookId: String)
    @Query("DELETE FROM books WHERE id = :bookId") suspend fun deleteBook(bookId: String)
    @Query("SELECT DISTINCT sha256 FROM reader_points WHERE bookId = :bookId") suspend fun pointHashes(bookId: String): List<String>
    @Query("DELETE FROM prepared_segments WHERE pack = :pack") suspend fun clearSegments(pack: String)
    @Query("DELETE FROM audio_preparations WHERE id = :id") suspend fun clearJob(id: String)
    @Query("UPDATE audio_preparations SET nextIndex = startIndex, durationMs = 0, elapsedMs = 0, status = 'PAUSED', message = 'Áudio removido. Retome para regenerar os segmentos ausentes.' WHERE documentHash IN (:hashes)")
    suspend fun resetSharedJobs(hashes: List<String>)
    @Query("SELECT COUNT(*) FROM book_documents WHERE sha256 = :hash AND format = :format")
    suspend fun documentReferences(hash: String, format: String): Int
    @Query("SELECT COUNT(*) FROM prepared_segments WHERE pack = :pack") suspend fun packReferences(pack: String): Int
}

/** SQL commits first; only then unlink explicitly journalled, unreferenced files.
 * A crash can leave reclaimable bytes, never a committed reference to a removed file.
 */
class RoomStorageStore(private val database: CatalogDatabase, private val root: File,
    private val cache: File, private val unlink: (File) -> Boolean = File::delete) : StorageStore {
    private val dao = database.storageDao()

    override suspend fun inventory(): StorageInventory {
        var documents = 0L
        var voices = 0L
        var audio = 0L
        var temporary = size(cache)
        for (file in regularFiles(File(root, "documents"))) {
            if (file.name.startsWith("import-")) temporary += file.length() else documents += file.length()
        }
        for (file in regularFiles(File(root, "voice-resources"))) {
            val relative = file.relativeTo(File(root, "voice-resources")).invariantSeparatorsPath
            if (relative.startsWith("staging-")) temporary += file.length() else voices += file.length()
        }
        for (file in regularFiles(File(root, "audio"))) {
            if (file.parentFile == File(root, "audio/prepared")) audio += file.length() else temporary += file.length()
        }
        return StorageInventory(documents, voices, audio, temporary, root.usableSpace, dao.pending().size)
    }

    override suspend fun remove(bookId: String, removal: Removal): Boolean = database.withTransaction {
        if (database.catalogDao().book(bookId) == null) return@withTransaction false
        val document = database.sessionDao().active(bookId)
        val allJobs = database.preparedAudioDao().jobs()
        val ownedJobs = allJobs.filter { it.bookId == bookId }
        val hashes = (ownedJobs.map { it.documentHash } + listOfNotNull(document?.sha256)).toSet()
        val jobs = if (removal == Removal.AUDIO) allJobs.filter { it.bookId == bookId || it.documentHash in hashes }
            else ownedJobs
        if (removal == Removal.AUDIO || removal == Removal.BOOK) {
            for (job in jobs) {
                // Segment IDs can be reused by another preparation of the same content.
                // Invalidate those cursors too; their remaining segments are reusable on resume.
                dao.clearSegments(job.id)
                dao.enqueue(PendingFileRemoval("audio/prepared/${job.id}.pack"))
                dao.clearJob(job.id)
            }
            dao.resetSharedJobs(jobs.map { it.documentHash }.distinct())
        }
        if (removal == Removal.DOCUMENT || removal == Removal.BOOK) {
            val hashes = if (removal == Removal.BOOK)
                (dao.pointHashes(bookId) + jobs.map { it.documentHash } + listOfNotNull(document?.sha256)).distinct()
                else listOfNotNull(document?.sha256)
            dao.detach(bookId)
            for (hash in hashes) for (format in listOf("EPUB", "PDF")) {
                if (dao.documentReferences(hash, format) == 0)
                    dao.enqueue(PendingFileRemoval("documents/$hash.${format.lowercase(java.util.Locale.ROOT)}"))
            }
        }
        if (removal == Removal.BOOK) dao.deleteBook(bookId)
        true
    }

    override suspend fun cleanup(): Boolean {
        var complete = true
        for (entry in dao.pending()) {
            try {
                database.withTransaction {
                    val document = Regex("documents/([a-f0-9]{64})\\.(epub|pdf)").matchEntire(entry.path)
                    val pack = Regex("audio/prepared/([a-zA-Z0-9-]+)\\.pack").matchEntire(entry.path)
                    check(document != null || pack != null)
                    val referenced = if (document != null)
                        dao.documentReferences(document.groupValues[1], document.groupValues[2].uppercase(java.util.Locale.ROOT)) > 0
                        else dao.packReferences(pack!!.groupValues[1]) > 0
                    val file = File(root, entry.path)
                    check(file.canonicalPath.startsWith(root.canonicalPath + File.separator))
                    if (referenced || !file.exists() || unlink(file)) dao.forget(entry.path)
                    else complete = false
                }
            } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled
            } catch (_: Exception) { complete = false }
        }
        return complete
    }

    private fun regularFiles(directory: File): List<File> {
        if (!directory.exists()) return emptyList()
        return Files.walk(directory.toPath()).use { paths ->
            paths.filter { Files.isRegularFile(it, java.nio.file.LinkOption.NOFOLLOW_LINKS) }
                .map { it.toFile() }.iterator().asSequence().toList()
        }
    }
    private fun size(directory: File) = regularFiles(directory).sumOf { it.length() }
}
