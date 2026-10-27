package br.com.voxlibris.data

import androidx.room.*
import br.com.voxlibris.profile.GenerationProblem
import br.com.voxlibris.recommendation.*
import java.math.BigDecimal
import org.json.JSONArray
import org.json.JSONObject

@Entity(tableName = "recommendation_lists")
data class RecommendationListRow(
    @PrimaryKey val id: String,
    val createdAt: String,
    val request: String,
    val summary: String,
    val context: String,
    val focus: String,
    val explanation: String,
    val problem: String?,
    val ordinal: Long,
)

@Entity(tableName = "recommendation_items", foreignKeys = [ForeignKey(entity = RecommendationListRow::class,
    parentColumns = ["id"], childColumns = ["listId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("listId")])
data class RecommendationItemRow(
    @PrimaryKey val id: String,
    val listId: String,
    val workKey: String,
    val title: String,
    val author: String,
    val synopsis: String,
    val justification: String,
    val category: String,
    val languageHint: String,
    val state: String,
    val evidence: String,
    val ordinal: Long,
)

/** Blocks survive deletion of the list that originated them. */
@Entity(tableName = "blocked_works")
data class BlockedWorkRow(
    @PrimaryKey val workKey: String,
    val title: String,
    val author: String,
    val blockedAt: String,
)

@Dao
interface RecommendationDao {
    @Query("SELECT * FROM recommendation_lists ORDER BY ordinal, id") suspend fun lists(): List<RecommendationListRow>
    @Upsert suspend fun putList(row: RecommendationListRow)
    @Query("SELECT * FROM recommendation_items WHERE listId = :listId ORDER BY ordinal, id")
    suspend fun items(listId: String): List<RecommendationItemRow>
    @Query("SELECT * FROM recommendation_items ORDER BY listId, ordinal, id") suspend fun allItems(): List<RecommendationItemRow>
    @Query("DELETE FROM recommendation_items WHERE listId = :listId") suspend fun deleteItems(listId: String)
    @Insert suspend fun putItems(rows: List<RecommendationItemRow>)
    @Query("SELECT * FROM blocked_works ORDER BY blockedAt, workKey") suspend fun blocked(): List<BlockedWorkRow>
    @Query("SELECT costLimitUsd FROM generation_settings WHERE id = 1") suspend fun costLimit(): String?
    @Query("DELETE FROM recommendation_lists WHERE id = :id") suspend fun deleteList(id: String)
    @Upsert suspend fun putBlock(row: BlockedWorkRow)
    @Query("DELETE FROM blocked_works WHERE workKey = :workKey") suspend fun removeBlock(workKey: String)
}

/** Lists, evidence, origins and blocked works remain consultable offline. */
class RoomRecommendationStore(private val database: CatalogDatabase) : SuggestionStore {
    private val dao = database.recommendationDao()

    override suspend fun workspace(): RecommendationWorkspace = database.withTransaction {
        val rows = dao.allItems().groupBy { it.listId }
        RecommendationWorkspace(dao.lists().map { list ->
            RecommendationList(list.id, list.createdAt, list.request, list.summary, list.context,
                RecommendationFocus.valueOf(list.focus), rows[list.id].orEmpty().map { item ->
                    ConfirmedRecommendation(item.id, item.workKey, item.title, item.author, item.synopsis,
                        item.justification, RecommendationCategory.valueOf(item.category),
                        LanguageHint.valueOf(item.languageHint), RecommendationState.valueOf(item.state),
                        evidence(item.evidence))
                }, list.explanation, list.problem?.let(GenerationProblem::valueOf))
        }, dao.blocked().map { BlockedWork(it.workKey, it.title, it.author, it.blockedAt) },
            dao.costLimit()?.let(::BigDecimal))
    }

    override suspend fun putList(list: RecommendationList) = database.withTransaction {
        val lists = dao.lists()
        val ordinal = lists.firstOrNull { it.id == list.id }?.ordinal ?: ((lists.maxOfOrNull { it.ordinal } ?: 0) + 1)
        dao.putList(RecommendationListRow(list.id, list.createdAt, list.request, list.summary, list.context,
            list.focus.name, list.explanation, list.problem?.name, ordinal))
        dao.deleteItems(list.id)
        dao.putItems(list.items.mapIndexed { index, item -> RecommendationItemRow(item.id, list.id, item.workKey,
            item.title, item.author, item.synopsis, item.justification, item.category.name, item.languageHint.name,
            item.state.name, encode(item.evidence), index.toLong()) })
    }

    override suspend fun <T> transaction(block: suspend () -> T): T = database.withTransaction { block() }

    override suspend fun deleteList(id: String) = dao.deleteList(id)
    override suspend fun putBlock(work: BlockedWork) = dao.putBlock(
        BlockedWorkRow(work.workKey, work.title, work.author, work.blockedAt))
    override suspend fun removeBlock(workKey: String) = dao.removeBlock(workKey)

    private fun encode(evidence: List<BibliographicEvidence>): String = JSONArray().also { array ->
        evidence.forEach { array.put(JSONObject().put("sourceName", it.sourceName).put("source", it.source)
            .put("identifier", it.identifier).put("verifiedAt", it.verifiedAt)
            .put("matchedTitle", it.matchedTitle).put("matchedAuthor", it.matchedAuthor)) }
    }.toString()

    private fun evidence(text: String): List<BibliographicEvidence> {
        val array = JSONArray(text)
        return (0 until array.length()).map { index ->
            val item = array.getJSONObject(index)
            BibliographicEvidence(item.getString("sourceName"), item.getString("source"),
                item.getString("identifier"), item.getString("verifiedAt"),
                item.getString("matchedTitle"), item.getString("matchedAuthor"))
        }
    }
}

/** Read-only catalog names; never sends catalog contents to any provider. */
class CatalogKnownWorks(private val database: CatalogDatabase) : KnownWorks {
    override suspend fun works() = database.catalogDao().books().map { WorkIdentity(it.title, it.author) }
}
