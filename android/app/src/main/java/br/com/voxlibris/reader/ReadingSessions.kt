package br.com.voxlibris.reader

import java.io.File
import java.io.InputStream
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.withLock
import br.com.voxlibris.catalog.StorageAccess

data class BookDocument(val bookId: String, val sha256: String, val name: String, val bytes: Long,
    val reviewRequired: Boolean = false, val openedAt: Long = 0, val format: String = "EPUB")

/** Offsets address the source DOM text, before whitespace normalization (UTF-16, as in WebView). */
data class ReadingSentence(val source: String, val block: Int, val sentence: Int, val selector: String,
    val text: String, val start: Int, val end: Int) {
    fun point(locator: String = "") = ReadingPoint(source, block, sentence, selector, start, end, locator)
}
data class ReadingPoint(val source: String, val block: Int, val sentence: Int, val selector: String,
    val start: Int, val end: Int, val locator: String = "", val indexVersion: Int = 1,
    val mediaId: String = "", val mediaOffsetMs: Long = 0) {
    fun contentPoint() = copy(locator = "", mediaId = "", mediaOffsetMs = 0)
}
data class ReadingChapter(val title: String, val startIndex: Int, val endIndex: Int)
data class EpubContent(val sentences: List<ReadingSentence>, val narrativeSource: String, val narrativeBlock: Int? = null,
    val pdf: PdfContent? = null, val chapters: List<ReadingChapter> = emptyList()) {
    val beginning: ReadingSentence get() = sentences.first { it.source == narrativeSource && (narrativeBlock == null || it.block >= narrativeBlock) }
}
data class SilentSession(val document: BookDocument, val file: File, val content: EpubContent, val point: ReadingPoint) {
    /** A valid visual point is not permission to synthesize past a detected extraction gap. */
    fun canNarrate(point: ReadingPoint): Boolean {
        if (content.sentences.none { it.point() == point.contentPoint() }) return false
        val pdf = content.pdf ?: return true
        val page = pdf.pages.firstOrNull { "pdf:${it.number}" == point.source } ?: return false
        return pdf.narrationStopPage?.let { page.number < it } ?: true
    }
}
enum class PositionOrigin { NAVIGATION, APPEARANCE, NOTE }

interface EpubReader { suspend fun inspect(file: File): EpubContent }
interface SessionStore {
    suspend fun bookExists(bookId: String): Boolean
    suspend fun active(bookId: String): BookDocument?
    suspend fun documents(): List<BookDocument>
    suspend fun attach(document: BookDocument)
    suspend fun point(bookId: String, sha256: String): ReadingPoint?
    suspend fun save(bookId: String, sha256: String, point: ReadingPoint)
    suspend fun <T> transaction(block: suspend () -> T): T
}
sealed interface ImportResult {
    data class Imported(val document: BookDocument) : ImportResult
    data object MissingBook : ImportResult
    data object Failed : ImportResult
}
sealed interface OpenResult {
    data class Opened(val session: SilentSession) : OpenResult
    data object Missing : OpenResult
    data object Failed : OpenResult
    data object EditionReviewRequired : OpenResult
}

/** Public session use cases. No dependency on synthesis, playback, network or reading status. */
class ReadingSessions(private val store: SessionStore, private val files: PrivateDocuments, private val reader: EpubReader) {
    suspend fun documents() = store.documents()

    suspend fun isCurrent(session: SilentSession): Boolean = store.active(session.document.bookId)?.let {
        it.sha256 == session.document.sha256 && !it.reviewRequired
    } == true

    suspend fun import(bookId: String, name: String, source: () -> InputStream): ImportResult = withContext(Dispatchers.IO) {
        StorageAccess.gate.withLock {
            try {
                if (!store.bookExists(bookId)) return@withContext ImportResult.MissingBook
                val staged = files.stage(source)
                try {
                    val content = reader.inspect(staged)
                    val format = if (content.pdf != null) "PDF" else "EPUB"
                    val hash = files.digest(staged)
                    files.publish(staged, hash, format)
                    val document = store.transaction {
                        val previous = store.active(bookId)
                        BookDocument(bookId, hash, name.take(240), files.file(hash, format).length(),
                            reviewRequired = (previous?.reviewRequired == true && previous.sha256 == hash) ||
                                (previous != null && previous.sha256 != hash && store.point(bookId, hash) == null),
                            openedAt = previous?.openedAt ?: 0, format = format).also { store.attach(it) }
                    }
                    ImportResult.Imported(document)
                } finally { staged.delete() }
            } catch (cancelled: CancellationException) { throw cancelled
            } catch (_: Exception) { ImportResult.Failed }
        }
    }

    suspend fun open(bookId: String, confirmEdition: Boolean = false): OpenResult = withContext(Dispatchers.IO) {
        try {
            val document = store.active(bookId) ?: return@withContext OpenResult.Missing
            if (document.reviewRequired && !confirmEdition) return@withContext OpenResult.EditionReviewRequired
            val file = files.file(document.sha256, document.format)
            check(files.digest(file) == document.sha256)
            val content = reader.inspect(file)
            val saved = store.point(bookId, document.sha256)
            val valid = saved != null && content.sentences.any { it.point() == saved.contentPoint() }
            if (saved != null && !valid && !confirmEdition) return@withContext OpenResult.EditionReviewRequired
            val point = saved?.takeIf { valid } ?: content.beginning.point()
            val opened = document.copy(reviewRequired = false, openedAt = System.currentTimeMillis())
            store.transaction {
                check(store.active(bookId)?.sha256 == document.sha256)
                store.save(bookId, document.sha256, point)
                store.attach(opened)
            }
            OpenResult.Opened(SilentSession(opened, file, content, point))
        } catch (cancelled: CancellationException) { throw cancelled
        } catch (_: Exception) { OpenResult.Failed }
    }

    suspend fun checkpoint(session: SilentSession, point: ReadingPoint, origin: PositionOrigin = PositionOrigin.NAVIGATION): Boolean = try {
        val valid = point.mediaOffsetMs >= 0 && (point.mediaOffsetMs == 0L || point.mediaId.isNotBlank()) &&
            session.content.sentences.any { it.point() == point.contentPoint() }
        if (!valid || origin != PositionOrigin.NAVIGATION) false else store.transaction {
            val document = store.active(session.document.bookId)
            if (document?.sha256 != session.document.sha256 || document.reviewRequired) false
            else { store.save(document.bookId, document.sha256, point); true }
        }
    } catch (cancelled: CancellationException) { throw cancelled
    } catch (_: Exception) { false }
}
