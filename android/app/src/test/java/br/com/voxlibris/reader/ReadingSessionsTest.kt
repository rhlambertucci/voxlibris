package br.com.voxlibris.reader

import java.io.ByteArrayInputStream
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ReadingSessionsTest {
    @get:Rule val temporary = TemporaryFolder()

    @Test fun `imported copy remains readable after original is deleted`() = runTest {
        val original = temporary.newFile("original.epub").apply { writeText("private book") }
        val store = MemorySessionStore()
        val sessions = ReadingSessions(store, PrivateDocuments(temporary.newFolder()), TestEpubReader())
        assertTrue(sessions.import("book", "original.epub", original::inputStream) is ImportResult.Imported)
        original.delete()
        val opened = sessions.open("book") as OpenResult.Opened
        assertEquals("private book", opened.session.file.readText())
        assertEquals("chapter.xhtml", opened.session.point.source)
        assertEquals(64, opened.session.document.sha256.length)
        assertEquals("book", opened.session.document.bookId)
    }

    @Test fun `same bytes recover point and another edition requires review`() = runTest {
        val sessions = ReadingSessions(MemorySessionStore(), PrivateDocuments(temporary.newFolder()), TestEpubReader())
        suspend fun import(text: String) = sessions.import("book", "book.epub") { ByteArrayInputStream(text.toByteArray()) }
        import("edition one")
        val first = (sessions.open("book") as OpenResult.Opened).session
        val point = first.content.sentences.last().point("precise-locator")
        assertTrue(sessions.checkpoint(first, point))
        import("edition one")
        assertEquals(point, (sessions.open("book") as OpenResult.Opened).session.point)
        import("edition two")
        assertEquals(OpenResult.EditionReviewRequired, sessions.open("book"))
        assertNotEquals(point, (sessions.open("book", confirmEdition = true) as OpenResult.Opened).session.point)
        import("edition one")
        assertEquals(point, (sessions.open("book") as OpenResult.Opened).session.point)
    }

    @Test fun `interrupted copy preserves document and narrative point`() = runTest {
        val store = MemorySessionStore()
        val folder = temporary.newFolder()
        val sessions = ReadingSessions(store, PrivateDocuments(folder), TestEpubReader())
        sessions.import("book", "good.epub") { ByteArrayInputStream("safe".toByteArray()) }
        val session = (sessions.open("book") as OpenResult.Opened).session
        val point = session.content.sentences.last().point("kept")
        sessions.checkpoint(session, point)
        val result = sessions.import("book", "broken.epub") {
            object : java.io.InputStream() { override fun read(): Int = throw java.io.IOException("No space") }
        }
        assertEquals(ImportResult.Failed, result)
        val reopened = (sessions.open("book") as OpenResult.Opened).session
        assertEquals(session.document.sha256, reopened.document.sha256)
        assertEquals("safe", reopened.file.readText())
        assertEquals(point, reopened.point)
        assertFalse(folder.listFiles()!!.any { it.name.startsWith("import-") })
    }

    @Test fun `appearance and notes cannot overwrite narrative position`() = runTest {
        val sessions = ReadingSessions(MemorySessionStore(), PrivateDocuments(temporary.newFolder()), TestEpubReader())
        sessions.import("book", "book.epub") { ByteArrayInputStream("safe".toByteArray()) }
        val session = (sessions.open("book") as OpenResult.Opened).session
        val point = session.content.sentences.last().point("narrative")
        sessions.checkpoint(session, point)
        sessions.checkpoint(session, session.point, PositionOrigin.APPEARANCE)
        sessions.checkpoint(session, session.point, PositionOrigin.NOTE)
        assertEquals(point, (sessions.open("book") as OpenResult.Opened).session.point)
    }

    @Test fun `reimporting an unreviewed edition does not bypass review`() = runTest {
        val sessions = ReadingSessions(MemorySessionStore(), PrivateDocuments(temporary.newFolder()), TestEpubReader())
        suspend fun import(text: String) = sessions.import("book", "book.epub") { ByteArrayInputStream(text.toByteArray()) }
        import("first")
        sessions.open("book")
        import("another")
        import("another")
        assertEquals(OpenResult.EditionReviewRequired, sessions.open("book"))
    }

    @Test fun `an obsolete index point requires review instead of silently relocating`() = runTest {
        val store = MemorySessionStore()
        val sessions = ReadingSessions(store, PrivateDocuments(temporary.newFolder()), TestEpubReader())
        val imported = sessions.import("book", "book.epub") { ByteArrayInputStream("book".toByteArray()) } as ImportResult.Imported
        store.points["book" to imported.document.sha256] = ReadingPoint("gone.xhtml", 9, 9, "p", 0, 1, indexVersion = 0)
        assertEquals(OpenResult.EditionReviewRequired, sessions.open("book"))
        val reopened = sessions.open("book", confirmEdition = true) as OpenResult.Opened
        assertEquals("chapter.xhtml", reopened.session.point.source)
    }

    @Test fun `late events from a replaced file and corrupt private bytes never move the new session`() = runTest {
        val sessions = ReadingSessions(MemorySessionStore(), PrivateDocuments(temporary.newFolder()), TestEpubReader())
        sessions.import("book", "one.epub") { ByteArrayInputStream("one".toByteArray()) }
        val old = (sessions.open("book") as OpenResult.Opened).session
        sessions.import("book", "two.epub") { ByteArrayInputStream("two".toByteArray()) }
        val current = (sessions.open("book", confirmEdition = true) as OpenResult.Opened).session
        assertFalse(sessions.checkpoint(old, old.content.sentences.last().point()))
        assertEquals(current.point, (sessions.open("book") as OpenResult.Opened).session.point)
        current.file.writeText("tampered")
        assertEquals(OpenResult.Failed, sessions.open("book"))
    }
}

internal class TestEpubReader : EpubReader {
    override suspend fun inspect(file: java.io.File) = EpubContent(listOf(
        ReadingSentence("chapter.xhtml", 0, 0, "body > p:nth-of-type(1)", "One sentence.", 0, 13),
        ReadingSentence("chapter.xhtml", 1, 0, "body > p:nth-of-type(2)", "One sentence.", 0, 13)
    ), "chapter.xhtml")
}

internal class MemorySessionStore : SessionStore {
    val documents = mutableMapOf<String, BookDocument>()
    val points = mutableMapOf<Pair<String, String>, ReadingPoint>()
    override suspend fun bookExists(bookId: String) = bookId == "book"
    override suspend fun active(bookId: String) = documents[bookId]
    override suspend fun documents() = documents.values.toList()
    override suspend fun attach(document: BookDocument) { documents[document.bookId] = document }
    override suspend fun point(bookId: String, sha256: String) = points[bookId to sha256]
    override suspend fun save(bookId: String, sha256: String, point: ReadingPoint) { points[bookId to sha256] = point }
    override suspend fun <T> transaction(block: suspend () -> T): T = block()
}
