package br.com.voxlibris.data

import androidx.room.*
import br.com.voxlibris.reader.*
import br.com.voxlibris.voice.LocalVoice

@Entity(tableName = "audio_preparations", foreignKeys = [ForeignKey(entity = BookRow::class,
    parentColumns = ["id"], childColumns = ["bookId"], onDelete = ForeignKey.CASCADE)], indices = [Index("bookId")])
data class PreparationRow(@PrimaryKey val id: String, val bookId: String, val documentHash: String,
    val voice: String, val configuration: String, val label: String, val startIndex: Int, val endIndex: Int,
    val nextIndex: Int, val limitMs: Long, val durationMs: Long, val elapsedMs: Long,
    val status: String, val message: String?, val createdAt: Long) {
    fun job() = PreparationJob(id, bookId, documentHash, LocalVoice.valueOf(voice), configuration, label,
        startIndex, endIndex, nextIndex, limitMs, durationMs, elapsedMs, PreparationStatus.valueOf(status), message, createdAt)
}
@Entity(tableName = "prepared_segments", indices = [Index("pack")])
data class PreparedSegmentRow(@PrimaryKey val id: String, val pack: String, val byteOffset: Long,
    val byteLength: Long, val durationMs: Long, val timelineStartMs: Long, val sha256: String) {
    fun audio() = CachedAudio(id, pack, byteOffset, byteLength, durationMs, timelineStartMs, sha256)
}
@Entity(tableName = "prepared_audio_preferences")
data class PreparedAudioPreferenceRow(@PrimaryKey val id: Int = 1, val speed: Float = 1.15f)

@Dao
interface PreparedAudioDao {
    @Query("SELECT * FROM audio_preparations ORDER BY createdAt, rowid") suspend fun jobs(): List<PreparationRow>
    @Upsert suspend fun save(job: PreparationRow)
    @Query("SELECT * FROM prepared_segments WHERE id = :id") suspend fun segment(id: String): PreparedSegmentRow?
    @Query("SELECT * FROM prepared_segments WHERE pack = :pack") suspend fun segments(pack: String): List<PreparedSegmentRow>
    @Upsert suspend fun save(segment: PreparedSegmentRow)
    @Query("SELECT * FROM prepared_audio_preferences WHERE id = 1") suspend fun preference(): PreparedAudioPreferenceRow?
    @Upsert suspend fun preference(value: PreparedAudioPreferenceRow)
}

class RoomPreparedAudioStore(private val database: CatalogDatabase) : PreparedAudioStore {
    private val dao = database.preparedAudioDao()
    override suspend fun jobs() = dao.jobs().map(PreparationRow::job)
    override suspend fun save(job: PreparationJob) = with(job) {
        dao.save(PreparationRow(id, bookId, documentHash, voice.name, configuration, label, startIndex, endIndex,
            nextIndex, limitMs, durationMs, elapsedMs, status.name, message, createdAt))
    }
    override suspend fun segment(id: String) = dao.segment(id)?.audio()
    override suspend fun segments(pack: String) = dao.segments(pack).map(PreparedSegmentRow::audio)
    override suspend fun commit(job: PreparationJob, segment: CachedAudio?) = database.withTransaction {
        segment?.let { dao.save(PreparedSegmentRow(it.id, it.pack, it.byteOffset, it.byteLength,
            it.durationMs, it.timelineStartMs, it.sha256)) }
        save(job)
    }
    override suspend fun speed() = dao.preference()?.speed ?: 1.15f
    override suspend fun speed(value: Float) = dao.preference(PreparedAudioPreferenceRow(speed = value))
}
