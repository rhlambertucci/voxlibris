package br.com.voxlibris.data

import android.database.Cursor
import android.os.FileObserver
import android.util.Base64
import android.util.JsonWriter
import androidx.room.withTransaction
import br.com.voxlibris.backup.*
import br.com.voxlibris.reader.PrivateDocuments
import java.security.DigestOutputStream
import java.io.File
import java.io.OutputStream
import java.security.MessageDigest
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge

class RoomBackupSource(private val database: CatalogDatabase, private val root: File) : BackupSource {
    fun changes(): Flow<Unit> = merge(database.invalidationTracker.createFlow(*TABLES.toTypedArray()).map { }, callbackFlow {
        val settings = File(root, "settings")
        check(settings.isDirectory || settings.mkdirs())
        val observer = object : FileObserver(settings.path, MOVED_TO or CLOSE_WRITE or DELETE or MOVED_FROM) {
            override fun onEvent(event: Int, path: String?) {
                if (path == "local-voice") trySend(Unit)
            }
        }
        observer.startWatching()
        trySend(Unit)
        awaitClose { observer.stopWatching() }
    })

    override suspend fun revision(): String = database.withTransaction {
        val digest = MessageDigest.getInstance("SHA-256")
        records(DigestOutputStream(object : OutputStream() {
            override fun write(value: Int) {}
            override fun write(buffer: ByteArray, offset: Int, count: Int) {}
        }, digest))
        documents(null, false, digest)
        digest.digest().hex()
    }

    override suspend fun capture(directory: File, includeDocuments: Boolean): BackupSnapshot = database.withTransaction {
        val digest = MessageDigest.getInstance("SHA-256")
        val records = File(directory, "records.json")
        records(DigestOutputStream(records.outputStream(), digest))
        val (inventory, files) = documents(directory, includeDocuments, digest)
        BackupSnapshot(digest.digest().hex(), database.openHelper.readableDatabase.version,
            listOf(BackupEntry("records.json", records)) + files, inventory)
    }

    private suspend fun records(output: OutputStream) {
        JsonWriter(output.bufferedWriter(Charsets.UTF_8)).use { writer ->
            writer.beginObject()
            writer.name("_schema").value(database.openHelper.readableDatabase.version)
            writer.name("_settings").beginObject().name("localVoice")
                .value(FileVoiceSelection(File(root, "settings/local-voice")).read().name).endObject()
            for (table in TABLES) {
                currentCoroutineContext().ensureActive()
                writer.name(table).beginArray()
                val query = when (table) {
                    "prepared_segments" -> "SELECT * FROM prepared_segments WHERE 0"
                    else -> "SELECT * FROM `$table` ORDER BY rowid"
                }
                database.openHelper.readableDatabase.query(query).use { cursor ->
                    while (cursor.moveToNext()) {
                        currentCoroutineContext().ensureActive()
                        writer.beginObject()
                        for (column in cursor.columnNames.indices) {
                            val name = cursor.columnNames[column]
                            writer.name(name)
                            when {
                                table == "reader_points" && name == "mediaId" -> writer.value("")
                                table == "reader_points" && name == "mediaOffsetMs" -> writer.value(0)
                                table == "audio_preparations" && name == "status" -> writer.value("PAUSED")
                                table == "audio_preparations" && name == "nextIndex" -> writer.value(cursor.getLong(cursor.getColumnIndexOrThrow("startIndex")))
                                table == "audio_preparations" && name in setOf("durationMs", "elapsedMs") -> writer.value(0)
                                table == "audio_preparations" && name == "message" -> writer.value("Áudio não incluído no backup; retome para regenerar.")
                                else -> when (cursor.getType(column)) {
                                    Cursor.FIELD_TYPE_NULL -> writer.nullValue()
                                    Cursor.FIELD_TYPE_INTEGER -> writer.value(cursor.getLong(column))
                                    Cursor.FIELD_TYPE_FLOAT -> writer.value(cursor.getDouble(column))
                                    Cursor.FIELD_TYPE_BLOB -> writer.beginObject().name("base64")
                                        .value(Base64.encodeToString(cursor.getBlob(column), Base64.NO_WRAP)).endObject()
                                    else -> writer.value(cursor.getString(column))
                                }
                            }
                        }
                        writer.endObject()
                    }
                }
                writer.endArray()
            }
            writer.endObject()
        }
    }

    private suspend fun documents(directory: File?, include: Boolean, digest: MessageDigest): Pair<List<BackupDocument>, List<BackupEntry>> {
        val inventory = mutableListOf<BackupDocument>()
        val files = linkedMapOf<String, BackupEntry>()
        val documents = PrivateDocuments(File(root, "documents"))
        for (document in database.sessionDao().documents()) {
            currentCoroutineContext().ensureActive()
            val file = documents.file(document.sha256, document.format)
            val path = "documents/${file.name}"
            digest.update("\n${document.bookId}:$path:${file.isFile}\n".toByteArray(Charsets.UTF_8))
            inventory += BackupDocument(document.bookId, path, include && file.isFile)
            if (!file.isFile) continue
            val documentDigest = MessageDigest.getInstance("SHA-256")
            val target = if (include && directory != null && path !in files) File(directory, path).also {
                check(it.parentFile!!.isDirectory || it.parentFile!!.mkdirs())
            } else null
            val output = target?.outputStream()
            try {
                file.inputStream().use { input ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val count = input.read(buffer)
                        if (count < 0) break
                        documentDigest.update(buffer, 0, count)
                        output?.write(buffer, 0, count)
                    }
                }
            } finally { output?.close() }
            val hash = documentDigest.digest()
            if (include) {
                check(hash.hex() == document.sha256) { "Documento divergente; reimporte antes de exportar." }
                check(file.length() == document.bytes) { "Tamanho de documento divergente." }
            }
            digest.update(hash)
            target?.let { files[path] = BackupEntry(path, it) }
        }
        return inventory to files.values.toList()
    }

    companion object {
        val TABLES = listOf("books", "settings", "libraries", "book_libraries", "reading_states", "readings", "ratings",
            "declared_profile", "profile_inferences", "library_contexts", "request_context", "profile_conversations",
            "profile_analyses", "generation_settings", "recommendation_lists", "recommendation_items", "blocked_works",
            "book_documents", "reader_points", "reader_appearance", "audio_preparations", "prepared_segments", "prepared_audio_preferences")
    }
}
