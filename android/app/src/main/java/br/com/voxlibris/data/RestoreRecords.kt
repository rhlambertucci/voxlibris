package br.com.voxlibris.data

import android.content.ContentValues
import android.util.Base64
import android.util.JsonReader
import android.util.JsonToken
import androidx.sqlite.db.SupportSQLiteDatabase
import br.com.voxlibris.voice.LocalVoice
import java.io.File
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

internal object RestoreRecords {
    private data class Column(val name: String, val type: String, val required: Boolean)

    suspend fun load(file: File, target: SupportSQLiteDatabase, schema: Int): LocalVoice {
        target.execSQL("PRAGMA defer_foreign_keys = ON")
        val seen = mutableSetOf<String>()
        var rows = 0
        var voice: LocalVoice? = null
        JsonReader(file.reader(Charsets.UTF_8)).use { reader ->
            reader.beginObject()
            while (reader.hasNext()) {
                currentCoroutineContext().ensureActive()
                val table = reader.nextName()
                require(seen.add(table)) { "Conjunto duplicado." }
                when (table) {
                    "_schema" -> require(reader.nextInt() == schema)
                    "_settings" -> {
                        reader.beginObject()
                        require(reader.nextName() == "localVoice")
                        voice = LocalVoice.valueOf(reader.nextString())
                        reader.endObject()
                    }
                    else -> {
                        require(table in RoomBackupSource.TABLES) { "Conjunto desconhecido." }
                        val columns = mutableMapOf<String, Column>()
                        target.query("PRAGMA table_info(`$table`)").use { cursor ->
                            while (cursor.moveToNext()) {
                                val name = cursor.getString(1)
                                columns[name] = Column(name, cursor.getString(2), cursor.getInt(3) != 0)
                            }
                        }
                        reader.beginArray()
                        while (reader.hasNext()) {
                            currentCoroutineContext().ensureActive()
                            require(++rows <= 200_000) { "Quantidade de registros excede o limite." }
                            require(table != "prepared_segments") { "Áudio não é conteúdo restaurável." }
                            val values = ContentValues()
                            reader.beginObject()
                            while (reader.hasNext()) {
                                val name = reader.nextName()
                                val column = requireNotNull(columns[name]) { "Coluna desconhecida." }
                                require(!values.containsKey(name)) { "Coluna duplicada." }
                                if (reader.peek() == JsonToken.NULL) {
                                    require(!column.required)
                                    reader.nextNull()
                                    values.putNull(name)
                                } else when (column.type) {
                                    "TEXT" -> { require(reader.peek() == JsonToken.STRING); values.put(name, reader.nextString()) }
                                    "INTEGER" -> {
                                        require(reader.peek() == JsonToken.NUMBER)
                                        val number = reader.nextString().toLong()
                                        if (name !in setOf("bytes", "openedAt", "mediaOffsetMs", "limitMs", "durationMs", "elapsedMs", "createdAt", "ordinal"))
                                            require(number in Int.MIN_VALUE..Int.MAX_VALUE)
                                        values.put(name, number)
                                    }
                                    "REAL" -> {
                                        require(reader.peek() == JsonToken.NUMBER)
                                        val number = reader.nextDouble()
                                        require(number.isFinite())
                                        values.put(name, number)
                                    }
                                    "BLOB" -> {
                                        reader.beginObject()
                                        require(reader.nextName() == "base64" && reader.peek() == JsonToken.STRING)
                                        values.put(name, Base64.decode(reader.nextString(), Base64.NO_WRAP))
                                        reader.endObject()
                                    }
                                    else -> error("Tipo de coluna incompatível.")
                                }
                            }
                            reader.endObject()
                            require(values.keySet() == columns.keys) { "Registro incompleto." }
                            insert(target, table, values)
                        }
                        reader.endArray()
                    }
                }
            }
            reader.endObject()
            require(reader.peek() == JsonToken.END_DOCUMENT)
        }
        require(seen == RoomBackupSource.TABLES.toSet() + setOf("_schema", "_settings")) { "Backup incompleto." }
        target.query("PRAGMA foreign_key_check").use { require(!it.moveToFirst()) { "Relações inválidas." } }
        return requireNotNull(voice)
    }

    fun insert(target: SupportSQLiteDatabase, table: String, values: ContentValues) {
        val columns = values.keySet().toList()
        val identifiers = columns.joinToString(", ") { identifier(it) }
        val placeholders = columns.joinToString(", ") { "?" }
        target.execSQL("INSERT OR ABORT INTO ${identifier(table)} ($identifiers) VALUES ($placeholders)",
            columns.map { values.get(it) }.toTypedArray())
    }

    private fun identifier(name: String) = "`${name.replace("`", "``")}`"

    suspend fun validate(staged: CatalogDatabase) {
        val sql = staged.openHelper.readableDatabase
        val invalid = mapOf(
            "books" to "length(trim(id)) = 0 OR length(trim(title)) = 0",
            "libraries" to "length(trim(id)) = 0 OR length(trim(name)) = 0",
            "settings" to "id != 1 OR night NOT IN (0,1)",
            "declared_profile" to "id != 1",
            "request_context" to "id != 1",
            "generation_settings" to "id != 1",
            "reader_appearance" to "id != 1 OR fontScale < 0.5 OR fontScale > 3",
            "prepared_audio_preferences" to "id != 1 OR speed < 0.5 OR speed > 3",
            "profile_conversations" to "paused NOT IN (0,1)",
            "book_documents" to "bytes < 0 OR reviewRequired NOT IN (0,1) OR format NOT IN ('EPUB','PDF')",
            "reader_points" to "length(sha256) != 64 OR sha256 GLOB '*[^a-f0-9]*' OR block < 0 OR sentence < 0 OR start < 0 OR end < start OR indexVersion < 1 OR mediaId != '' OR mediaOffsetMs != 0",
            "audio_preparations" to "id = '' OR id GLOB '*[^a-zA-Z0-9-]*' OR length(documentHash) != 64 OR documentHash GLOB '*[^a-f0-9]*' OR startIndex < 0 OR endIndex < startIndex OR nextIndex != startIndex OR durationMs != 0 OR elapsedMs != 0 OR status != 'PAUSED' OR limitMs < 0",
            "readings" to "number < 1"
        )
        for ((table, predicate) in invalid) sql.query("SELECT 1 FROM `$table` WHERE $predicate LIMIT 1").use {
            require(!it.moveToFirst()) { "Conteúdo inválido em $table." }
        }
        val readings = RoomReadingStore(staged)
        val ratings = RoomRatingStore(staged)
        for (book in staged.catalogDao().books()) {
            readings.status(book.id)
            val records = readings.records(book.id)
            require(records.map { it.number }.distinct().size == records.size)
            require(records.all { it.startedOn == null || it.finishedOn == null || it.finishedOn >= it.startedOn })
            require(ratings.rating(book.id)?.valid != false)
        }
        RoomConversationStore(staged).current()
        RoomRecommendationStore(staged).workspace()
        RoomPreparedAudioStore(staged).jobs()
    }
}
