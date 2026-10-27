package br.com.voxlibris

import android.content.Intent
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.lifecycle.lifecycleScope
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import br.com.voxlibris.catalog.*
import br.com.voxlibris.data.*
import br.com.voxlibris.reader.*
import java.io.File
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.readium.r2.navigator.epub.EpubNavigatorFragment
import org.readium.r2.shared.ExperimentalReadiumApi

/** Actual Readium WebView, Compose controls and Room; no TTS/player substitutes. */
@OptIn(ExperimentalReadiumApi::class)
class EpubReaderUiTest {
    @get:Rule val compose = createEmptyComposeRule()
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext

    @Test fun readiumRendersOfflineNavigatesNotesAndChaptersAndKeepsPointAcrossAppearanceAndRecreation() {
        val database = CatalogDatabase.open(context)
        val files = PrivateDocuments(File(context.filesDir, "documents"))
        val sessions = ReadingSessions(RoomSessionStore(database), files, ReadiumPublications(context))
        val beforeSettings = runBlocking { database.catalogDao().settings() ?: SettingsRow() }
        val beforeAppearance = runBlocking { database.sessionDao().appearance() ?: ReaderAppearanceRow() }
        val book = runBlocking {
            val saved = Catalog(RoomBookStore(database)).save(BookDraft(title = "QA EPUB real")) as SaveResult.Saved
            sessions.import(saved.book.id, "corpus.epub") { instrumentation.context.assets.open("epub/corpus-1.epub") }
            database.catalogDao().settings(SettingsRow(night = false))
            saved.book
        }
        var scenario: ActivityScenario<ReaderActivity>? = null
        try {
            scenario = ActivityScenario.launch(Intent(context, ReaderActivity::class.java).putExtra("bookId", book.id))
            val launched = scenario
            fun evaluate(script: String): String? = runBlocking {
                val result = CompletableDeferred<String?>()
                launched.onActivity { activity -> activity.lifecycleScope.launch {
                    val navigator = activity.supportFragmentManager.fragments.filterIsInstance<EpubNavigatorFragment>().firstOrNull()
                    try { result.complete(navigator?.evaluateJavascript(script)) }
                    catch (error: Exception) { result.completeExceptionally(error) }
                } }
                withTimeout(10_000) { result.await() }
            }
            compose.waitUntil(20_000) { evaluate("document.body && document.body.innerText")?.contains("Capítulo um") == true }
            compose.waitUntil(10_000) { evaluate("document.getElementById('note').getBoundingClientRect().height === 0") == "true" }
            compose.onNodeWithText("Capítulos").assertExists()
            val first = runBlocking { RoomSessionStore(database).point(book.id, sessions.documents().first { it.bookId == book.id }.sha256)!! }
            evaluate("""document.querySelector('a[href="#note"]').click()""")
            compose.waitUntil(10_000) { compose.onAllNodesWithText("Conteúdo da nota, fora da narrativa.").fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithText("Voltar à narrativa").performClick()
            val hash = runBlocking { sessions.documents().first { it.bookId == book.id }.sha256 }
            assertEquals(first, runBlocking { RoomSessionStore(database).point(book.id, hash) })
            capture("epub-papel.png")
            compose.onNodeWithText("Próxima").performClick()
            compose.waitUntil(15_000) { runBlocking { RoomSessionStore(database).point(book.id, hash) } != first }
            val moved = runBlocking { RoomSessionStore(database).point(book.id, hash)!! }
            compose.onNodeWithText("A+").performClick()
            compose.onNodeWithText("Noturno").performClick()
            compose.waitUntil(10_000) { runBlocking { database.catalogDao().settings()?.night } == true }
            compose.waitForIdle()
            assertEquals(moved, runBlocking { RoomSessionStore(database).point(book.id, hash) })
            capture("epub-noturno.png")
            launched.recreate()
            compose.waitUntil(20_000) { evaluate("location.href")?.contains(moved.source) == true }
            val selector = org.json.JSONObject.quote(moved.selector)
            assertEquals("true", evaluate("""(function(){ const r = document.querySelector($selector).getBoundingClientRect(); return r.bottom > 0 && r.top < innerHeight; })()"""))
            assertEquals(moved, runBlocking { RoomSessionStore(database).point(book.id, hash) })
            compose.onNodeWithText("Capítulos").performClick()
            compose.onNodeWithText("Capítulo um").performScrollTo().performClick()
            compose.waitUntil(15_000) { runBlocking { RoomSessionStore(database).point(book.id, hash)?.source } == "OPS/one.xhtml" }
            compose.onNodeWithText("Capítulos").performClick()
            compose.onNodeWithText("Capítulo dois").performScrollTo().performClick()
            compose.waitUntil(15_000) { runBlocking { RoomSessionStore(database).point(book.id, hash)?.source } == "OPS/two.xhtml" }
            assertEquals(ReadingStatus.WANT_TO_READ, runBlocking { Readings(RoomReadingStore(database)).history(book.id).status })
            assertTrue(runBlocking { Readings(RoomReadingStore(database)).history(book.id).records }.isEmpty())
        } finally {
            scenario?.close()
            runBlocking {
                database.catalogDao().settings(beforeSettings)
                database.sessionDao().appearance(beforeAppearance)
            }
            database.openHelper.writableDatabase.execSQL("DELETE FROM books WHERE id = ?", arrayOf(book.id))
            database.close()
        }
    }

    private fun capture(name: String) {
        compose.waitForIdle()
        val directory = File(context.getExternalFilesDir(null), "qa").apply { mkdirs() }
        instrumentation.uiAutomation.takeScreenshot()?.let { bitmap ->
            File(directory, name).outputStream().use { bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
            bitmap.recycle()
        }
    }
}
