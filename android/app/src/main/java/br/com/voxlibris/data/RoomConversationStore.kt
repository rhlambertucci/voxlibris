package br.com.voxlibris.data

import androidx.room.*
import br.com.voxlibris.profile.*
import java.math.BigDecimal
import org.json.JSONArray
import org.json.JSONObject

@Entity(tableName = "profile_conversations")
data class ConversationRow(@PrimaryKey val id: String, val title: String, val paused: Boolean,
    val turns: String, val ordinal: Long)

@Entity(tableName = "profile_analyses")
data class AnalysisRow(@PrimaryKey val id: String, val message: String, val interpretations: String,
    val added: String, val removed: String, val ordinal: Long)

@Entity(tableName = "generation_settings")
data class GenerationSettingsRow(@PrimaryKey val id: Int = 1, val costLimitUsd: String?)

@Dao
interface ConversationDao {
    @Query("SELECT * FROM profile_conversations ORDER BY ordinal, id") suspend fun conversations(): List<ConversationRow>
    @Upsert suspend fun putConversation(row: ConversationRow)
    @Query("DELETE FROM profile_conversations WHERE id = :id") suspend fun deleteConversation(id: String)
    @Query("SELECT * FROM profile_analyses ORDER BY ordinal, id") suspend fun analyses(): List<AnalysisRow>
    @Upsert suspend fun putAnalysis(row: AnalysisRow)
    @Query("SELECT costLimitUsd FROM generation_settings WHERE id = 1") suspend fun costLimit(): String?
    @Upsert suspend fun putSettings(row: GenerationSettingsRow)
}

/** All conversation, analysis and profile mutations participate in the same Room transaction. */
class RoomConversationStore(private val database: CatalogDatabase) : ConversationStore {
    private val dao = database.conversationDao()
    override suspend fun current(): ConversationWorkspace = database.withTransaction {
        ConversationWorkspace(RoomProfileStore(database).current(), dao.conversations().map {
            val turns = JSONArray(it.turns)
            ProfileConversation(it.id, it.title, it.paused, (0 until turns.length()).map { index ->
                val turn = turns.getJSONObject(index)
                ConversationTurn(turn.getString("request"), turn.getString("response"), turn.optBoolean("skipped", false))
            })
        }, dao.analyses().map { ProfileAnalysis(it.id, it.message, decode(it.interpretations), decode(it.added), decode(it.removed)) },
            dao.costLimit()?.let(::BigDecimal))
    }
    override suspend fun putConversation(conversation: ProfileConversation) {
        val rows = dao.conversations()
        val ordinal = rows.firstOrNull { it.id == conversation.id }?.ordinal ?: ((rows.maxOfOrNull { it.ordinal } ?: 0) + 1)
        val turns = JSONArray()
        conversation.turns.forEach { turns.put(JSONObject().put("request", it.request).put("response", it.response).put("skipped", it.skipped)) }
        dao.putConversation(ConversationRow(conversation.id, conversation.title, conversation.paused, turns.toString(), ordinal))
    }
    override suspend fun deleteConversation(id: String) = dao.deleteConversation(id)
    override suspend fun putAnalysis(analysis: ProfileAnalysis) {
        val ordinal = (dao.analyses().maxOfOrNull { it.ordinal } ?: 0) + 1
        dao.putAnalysis(AnalysisRow(analysis.id, analysis.message, encode(analysis.interpretations),
            encode(analysis.added), encode(analysis.removed), ordinal))
    }
    override suspend fun putInference(inference: ProfileInference) = database.profileDao().putInference(
        ProfileInferenceRow(inference.id, inference.field.name, inference.text, inference.source,
            inference.state.name, inference.originalText))
    override suspend fun putCostLimit(limit: BigDecimal?) = dao.putSettings(GenerationSettingsRow(costLimitUsd = limit?.toPlainString()))
    override suspend fun <T> transaction(block: suspend () -> T): T = database.withTransaction { block() }

    private fun encode(items: List<SuggestedInterpretation>): String = JSONArray().also { array ->
        items.forEach { array.put(JSONObject().put("field", it.field.name).put("text", it.text)) }
    }.toString()
    private fun decode(text: String): List<SuggestedInterpretation> {
        val array = JSONArray(text)
        return (0 until array.length()).map { index ->
            val item = array.getJSONObject(index)
            SuggestedInterpretation(ProfileField.valueOf(item.getString("field")), item.getString("text"))
        }
    }
}
