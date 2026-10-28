package br.com.voxlibris.data

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.room.Room
import androidx.room.withTransaction
import br.com.voxlibris.backup.*
import br.com.voxlibris.reader.PrivateDocuments
import br.com.voxlibris.voice.LocalVoice
import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files
import java.util.zip.ZipFile
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

enum class RestoreSwapPhase { RECORDS_REMOVED, VOICE_PUBLISHED, COMMITTED }

class RoomRestoreStore(private val context: Context, private val database: CatalogDatabase,
    private val root: File, private val recovery: File,
    private val duringSwap: suspend (RestoreSwapPhase) -> Unit = {}) : RestoreStore {
    private val source = RoomBackupSource(database, root)
    override suspend fun previous(destination: File): RestoreArchive? = PreviousRestore.copyLatest(recovery, destination)

    override suspend fun revision(): String {
        RestorePublication(root).recover(database.openHelper.writableDatabase)
        return source.revision()
    }

    override suspend fun validate(archive: RestoreArchive): RestoreSummary = candidate(archive) { staged, _ ->
        val documents = staged.sessionDao().documents()
        val privateDocuments = PrivateDocuments(File(root, "documents"))
        val inventory = documents.map { row ->
            val path = "documents/${row.sha256}.${row.format.lowercase(java.util.Locale.ROOT)}"
            require(row.sha256.matches(Regex("[a-f0-9]{64}")) && row.format in listOf("EPUB", "PDF") && row.bytes >= 0)
            val declared = requireNotNull(archive.documents.singleOrNull { it.bookId == row.bookId })
            require(declared.path == path)
            val file = File(archive.directory, path)
            if (declared.included) {
                require(file.length() == row.bytes && privateDocuments.digest(file) == row.sha256)
                validateDocument(file, row.format)
            }
            declared
        }
        require(inventory.toSet() == archive.documents.toSet())
        val available = documents.count { row ->
            val declared = inventory.single { it.bookId == row.bookId }
            if (declared.included) true else {
                val file = privateDocuments.file(row.sha256, row.format)
                file.isFile && file.length() == row.bytes && privateDocuments.digest(file) == row.sha256
            }
        }
        RestoreSummary(staged.catalogDao().books().size, available, documents.size - available)
    }

    override suspend fun replace(archive: RestoreArchive, expectedRevision: String): File {
        validate(archive)
        return candidate(archive) { staged, voice ->
            val publication = RestorePublication(root)
            val safety = try {
                database.withTransaction {
                    check(source.revision() == expectedRevision) { "Os dados atuais mudaram. Inspecione o backup novamente." }
                    check(recovery.isDirectory || recovery.mkdirs())
                    val previous = Files.createTempDirectory(recovery.toPath(), "before-restore-").toFile()
                    val snapshot = source.capture(previous, true)
                    PreviousRestore.seal(previous, snapshot)
                    previous.walkTopDown().filter { it.isFile }.forEach { file -> FileOutputStream(file, true).use { it.fd.sync() } }
                    FileOutputStream(File(previous, "READY")).use { it.write("schema=${archive.schema}".toByteArray()); it.fd.sync() }
                    previous.walkBottomUp().filter { it.isDirectory }.forEach(RestorePublication::syncDirectory)
                    RestorePublication.syncDirectory(recovery)
                    RestorePublication.syncDirectory(recovery.parentFile!!)
                    val privateDocuments = PrivateDocuments(File(root, "documents"))
                    for (document in staged.sessionDao().documents()) {
                        currentCoroutineContext().ensureActive()
                        val declared = archive.documents.single { it.bookId == document.bookId }
                        if (declared.included) {
                            val existing = privateDocuments.file(document.sha256, document.format)
                            require(!existing.exists() || privateDocuments.digest(existing) == document.sha256) {
                                "Há um arquivo local divergente; reimporte o documento antes de restaurar."
                            }
                            val input = File(archive.directory, declared.path)
                            val pending = privateDocuments.stage { input.inputStream() }
                            try {
                                require(pending.length() == document.bytes && privateDocuments.digest(pending) == document.sha256)
                                privateDocuments.publish(pending, document.sha256, document.format)
                            }
                            finally { pending.delete() }
                        }
                    }
                    if (archive.documents.any { it.included }) {
                        RestorePublication.syncDirectory(File(root, "documents"))
                        RestorePublication.syncDirectory(root)
                    }
                    val target = database.openHelper.writableDatabase
                    target.execSQL("PRAGMA defer_foreign_keys = ON")
                    for (table in RoomBackupSource.TABLES.asReversed()) target.execSQL("DELETE FROM `$table`")
                    target.execSQL("DELETE FROM pending_file_removals")
                    duringSwap(RestoreSwapPhase.RECORDS_REMOVED)
                    for (table in RoomBackupSource.TABLES) {
                        currentCoroutineContext().ensureActive()
                        staged.openHelper.readableDatabase.query("SELECT * FROM `$table` ORDER BY rowid").use { cursor ->
                            while (cursor.moveToNext()) {
                                currentCoroutineContext().ensureActive()
                                target.insert(table, SQLiteDatabase.CONFLICT_ABORT, cursor.values())
                            }
                        }
                    }
                    target.query("PRAGMA foreign_key_check").use { require(!it.moveToFirst()) }
                    publication.publish(target, voice)
                    duringSwap(RestoreSwapPhase.VOICE_PUBLISHED)
                    previous
                }
            } catch (failure: Exception) {
                withContext(NonCancellable) { publication.recover(database.openHelper.writableDatabase) }
                throw failure
            }
            duringSwap(RestoreSwapPhase.COMMITTED)
            runCatching { publication.recover(database.openHelper.writableDatabase) }
            safety
        }
    }

    private suspend fun <T> candidate(archive: RestoreArchive, block: suspend (CatalogDatabase, LocalVoice) -> T): T {
        require(archive.schema == database.openHelper.readableDatabase.version) { "Versão de dados incompatível." }
        val records = File(archive.directory, "records.json")
        require(records.length() <= 64L * 1024 * 1024 && PrivateDocuments(root).digest(records) == archive.recordsHash)
        val directory = Files.createTempDirectory(archive.directory.toPath(), "validation-").toFile()
        val staged = Room.databaseBuilder(context.applicationContext, CatalogDatabase::class.java,
            File(directory, "candidate.db").absolutePath).build()
        try {
            val voice = staged.withTransaction {
                val selected = RestoreRecords.load(File(archive.directory, "records.json"), staged.openHelper.writableDatabase, archive.schema)
                RestoreRecords.validate(staged)
                selected
            }
            return block(staged, voice)
        } finally { staged.close(); directory.deleteRecursively() }
    }

    private suspend fun validateDocument(file: File, format: String) {
        if (format == "PDF") {
            file.inputStream().use { input ->
                val header = ByteArray(5)
                require(input.read(header) == 5 && header.toString(Charsets.US_ASCII) == "%PDF-")
            }
            ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { descriptor ->
                PdfRenderer(descriptor).use { require(it.pageCount > 0) }
            }
        } else ZipFile(file).use { zip ->
            val mime = requireNotNull(zip.getEntry("mimetype"))
            zip.getInputStream(mime).use { input ->
                val content = ByteArray(20)
                java.io.DataInputStream(input).readFully(content)
                require(content.toString(Charsets.US_ASCII) == "application/epub+zip" && input.read() == -1)
            }
            require(zip.getEntry("META-INF/container.xml") != null)
        }
        if (format == "EPUB") ReadiumPublications(context).inspect(file)
    }

    private fun Cursor.values() = ContentValues().also { values ->
        columnNames.forEachIndexed { index, name -> when (getType(index)) {
            Cursor.FIELD_TYPE_NULL -> values.putNull(name)
            Cursor.FIELD_TYPE_INTEGER -> values.put(name, getLong(index))
            Cursor.FIELD_TYPE_FLOAT -> values.put(name, getDouble(index))
            Cursor.FIELD_TYPE_BLOB -> values.put(name, getBlob(index))
            else -> values.put(name, getString(index))
        } }
    }
}
