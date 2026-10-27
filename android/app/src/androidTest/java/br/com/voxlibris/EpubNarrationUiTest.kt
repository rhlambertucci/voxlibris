package br.com.voxlibris

import android.content.Intent
import android.graphics.Bitmap
import android.os.Build
import android.os.SystemClock
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import br.com.voxlibris.catalog.*
import br.com.voxlibris.data.*
import br.com.voxlibris.reader.*
import br.com.voxlibris.ui.ReaderViewModel
import br.com.voxlibris.voice.LocalVoice
import java.io.File
import java.io.ByteArrayOutputStream
import java.util.UUID
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import java.util.zip.ZipEntry
import kotlinx.coroutines.*
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.readium.r2.navigator.epub.EpubNavigatorFragment
import org.readium.r2.shared.ExperimentalReadiumApi

/** Opt-in: real Sherpa, Media3, Readium, Room and Compose. Never grants human listening acceptance. */
@OptIn(ExperimentalReadiumApi::class)
class EpubNarrationUiTest {
    @get:Rule val compose = createEmptyComposeRule()
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext

    @Test fun realLocalNarrationHighlightsExactSentencesAndResumesPartialMediaAcrossPresentationAndRecreation() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("narrationLive") == "true")
        val database = CatalogDatabase.open(context)
        val sessions = ReadingSessions(RoomSessionStore(database), PrivateDocuments(File(context.filesDir, "documents")), ReadiumPublications(context))
        val selection = FileVoiceSelection(File(context.filesDir, "settings/local-voice"))
        val directory = File(context.getExternalFilesDir(null), "qa/narration").apply { mkdirs() }
        val recovery = File(directory, "fixture.json")
        // A killed instrumentation process must not leave its book or appearance behind.
        fun recover() = runBlocking {
            if (recovery.isFile) {
                val previous = JSONObject(recovery.readText())
                val id = previous.getString("bookId")
                if (database.catalogDao().book(id)?.title == "QA narração EPUB #38")
                    database.openHelper.writableDatabase.execSQL("DELETE FROM books WHERE id = ?", arrayOf(id))
                selection.write(LocalVoice.valueOf(previous.getString("voice")))
                database.catalogDao().settings(SettingsRow(night = previous.getBoolean("night")))
                database.sessionDao().appearance(ReaderAppearanceRow(fontScale = previous.getDouble("font")))
                recovery.delete()
            }
        }
        recover()
        val originalVoice = runBlocking { selection.read() }
        val settings = runBlocking { database.catalogDao().settings() ?: SettingsRow() }
        val appearance = runBlocking { database.sessionDao().appearance() ?: ReaderAppearanceRow() }
        val book = runBlocking {
            selection.write(LocalVoice.ALEX)
            val saved = Catalog(RoomBookStore(database)).save(BookDraft(title = "QA narração EPUB #38")) as SaveResult.Saved
            // Different bytes on each run avoid mislabelling retained audio as cold synthesis.
            val bytes = ByteArrayOutputStream()
            ZipOutputStream(bytes).use { output ->
                output.setComment(UUID.randomUUID().toString())
                ZipInputStream(instrumentation.context.assets.open("epub/corpus-1.epub")).use { input ->
                    while (true) {
                        val entry = input.nextEntry ?: break
                        output.putNextEntry(ZipEntry(entry.name))
                        val original = input.readBytes()
                        if (entry.name == "OPS/one.xhtml") output.write(original.toString(Charsets.UTF_8)
                            .replace(Regex("<p>Parágrafo .*?</p>"), "").toByteArray(Charsets.UTF_8))
                        else output.write(original)
                        output.closeEntry()
                    }
                }
            }
            sessions.import(saved.book.id, "corpus.epub") { bytes.toByteArray().inputStream() }
            database.catalogDao().settings(SettingsRow(night = false))
            database.sessionDao().appearance(ReaderAppearanceRow(fontScale = 1.3))
            saved.book
        }
        recovery.writeText(JSONObject().put("bookId", book.id).put("voice", originalVoice.name)
            .put("night", settings.night).put("font", appearance.fontScale).toString())
        val measurements = JSONArray()
        var scenario: ActivityScenario<ReaderActivity>? = null
        var model: ReaderViewModel? = null
        try {
            scenario = ActivityScenario.launch(Intent(context, ReaderActivity::class.java).putExtra("bookId", book.id))
            val launched = scenario
            launched.onActivity { it.window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
            fun bind() { launched.onActivity { model = ViewModelProvider(it)[ReaderViewModel::class.java] } }
            bind()
            fun evaluate(script: String): String? = runBlocking {
                val result = CompletableDeferred<String?>()
                launched.onActivity { activity -> activity.lifecycleScope.launch {
                    val navigator = activity.supportFragmentManager.fragments.filterIsInstance<EpubNavigatorFragment>().firstOrNull()
                    try { result.complete(navigator?.evaluateJavascript(script)) }
                    catch (error: Exception) { result.completeExceptionally(error) }
                } }
                withTimeout(10000) { result.await() }
            }
            compose.waitUntil(20000) {
                model!!.state.value.error?.let { throw AssertionError(it) }
                model!!.state.value.session != null && evaluate("document.body && document.body.innerText")?.contains("Capítulo um") == true
            }
            fun point() = runBlocking { (sessions.open(book.id) as OpenResult.Opened).session.point }
            fun paused() = !model!!.narrationState.value.active && !model!!.narrationState.value.stopping
            fun start(label: String, limit: Long, speed: Float = 1.0f) {
                val start = SystemClock.elapsedRealtime()
                if (speed == 1.0f) compose.onNodeWithText("Ouvir EPUB").performClick()
                else {
                    compose.onNodeWithText("Alex · 1,0×").performClick()
                    compose.onNodeWithText("0,9× · imediato").performClick()
                }
                compose.waitUntil(20000) { model!!.narrationState.value.audible != null || model!!.narrationState.value.message != null }
                assertNotNull(model!!.narrationState.value.message, model!!.narrationState.value.audible)
                val elapsed = SystemClock.elapsedRealtime() - start
                measurements.put(JSONObject().put("condition", label).put("observedFirstAudioMs", elapsed).put("limitMs", limit)
                    .put("withinLimit", elapsed <= limit).put("speed", speed))
                assertTrue("$label: ${elapsed}ms exceeds ${limit}ms", elapsed <= limit)
            }
            // Cold motor, no audio for this new document/sentence identity.
            start("cold-engine-local-document-and-voice", 5000)
            compose.waitUntil(15000) {
                val audio = model!!.narrationState.value.audible
                val text = audio?.let { p -> model!!.state.value.session!!.content.sentences.first { it.point() == p.contentPoint() }.text }
                val highlighted = evaluate("(function(){const h=CSS.highlights.get('vox-sentence'); return h && [...h][0].toString();})()")
                text != null && highlighted?.let { runCatching { JSONArray("[$it]").getString(0).replace(Regex("\\s+"), " ").trim() }.getOrNull() } == text
            }
            measurements.put(JSONObject().put("paperHighlightRects", evaluate("document.getElementById('vox-sentence-overlay')?.childElementCount")))
            instrumentation.uiAutomation.takeScreenshot().let { bitmap ->
                File(directory, "papel-audible.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            }
            compose.onNodeWithText("Pausar").performClick()
            compose.waitUntil(10000, ::paused)
            val paused = point()
            assertTrue(paused.mediaId.isNotBlank())

            // The engine remains loaded; choose an uncached occurrence through session navigation.
            val repeated = model!!.state.value.session!!.content.sentences.filter { it.text == "A mesma frase." }[1]
            launched.onActivity { model!!.navigationEnabled = true; model!!.checkpoint(repeated.point()) }
            compose.waitUntil(10000) { model!!.state.value.session?.point?.contentPoint() == repeated.point() }
            start("warm-engine-uncached-sentence", 3000)
            compose.onNodeWithText("Pausar").performClick()
            compose.waitUntil(10000, ::paused)

            // Keep a partial sentence and compare it after font, theme and note changes.
            start("warm-engine-cached-segment", 1000)
            compose.waitUntil(10000) { model!!.narrationState.value.point!!.mediaOffsetMs > 200 }
            compose.onNodeWithText("Pausar").performClick()
            compose.waitUntil(10000, ::paused)
            val partial = point()
            assertTrue(partial.mediaOffsetMs > 0)
            compose.onNodeWithText("A+").performClick()
            compose.onNodeWithText("Noturno").performClick()
            compose.waitUntil(10000) { model!!.state.value.night }
            evaluate("""document.querySelector('a[href="#note"]').click()""")
            compose.waitUntil(10000) { model!!.state.value.note != null }
            compose.onNodeWithText("Voltar à narrativa").performClick()
            compose.waitForIdle()
            assertEquals(partial, point())
            instrumentation.uiAutomation.takeScreenshot().let { bitmap ->
                File(directory, "noturno-paused.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            }
            launched.recreate(); bind()
            compose.waitUntil(20000) { model!!.state.value.session != null }
            assertEquals(partial, point())
            assertFalse(model!!.narrationState.value.active)

            start("unloaded-engine-cached-segment", 1000, 0.9f)
            val observed = linkedSetOf<ReadingPoint>()
            val inline = model!!.state.value.session!!.content.sentences.first { it.text == "Um trecho inline continua." }.point()
            var inlineHighlighted = false
            var inlineCaptured = false
            compose.waitUntil(45000) {
                val audio = model!!.narrationState.value.audible
                if (audio != null) {
                    observed += audio.contentPoint()
                    if (audio.contentPoint() == inline) {
                        val highlighted = evaluate("(function(){const h=CSS.highlights.get('vox-sentence'); return h && [...h][0].toString();})()")
                        if (highlighted?.contains("inline") == true && highlighted.contains("continua")) {
                            inlineHighlighted = true
                            if (!inlineCaptured) {
                                measurements.put(JSONObject().put("nightHighlightRects", evaluate("document.getElementById('vox-sentence-overlay')?.childElementCount")))
                                compose.waitForIdle()
                                instrumentation.uiAutomation.takeScreenshot().let { bitmap ->
                                    File(directory, "inline-current.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
                                    var painted = 0
                                    for (y in bitmap.height * 35 / 100 until bitmap.height * 85 / 100 step 2)
                                        for (x in 0 until bitmap.width step 2) {
                                            val color = bitmap.getPixel(x, y)
                                            val r = android.graphics.Color.red(color)
                                            val g = android.graphics.Color.green(color)
                                            val b = android.graphics.Color.blue(color)
                                            if (r > 60 && r > g * 1.15 && g > b * 1.15) painted++
                                        }
                                    measurements.put(JSONObject().put("paintedHighlightPixelsSampled", painted))
                                    assertTrue("The sentence highlight must actually paint in the WebView screenshot", painted > 100)
                                }
                                inlineCaptured = true
                            }
                        }
                    }
                }
                audio?.source == "OPS/two.xhtml"
            }
            assertTrue("Real inline range must be highlighted", inlineHighlighted)
            assertTrue(observed.any { it.source == "OPS/one.xhtml" })
            measurements.put(JSONObject().put("observedSentencePoints", JSONArray(observed.map { "${it.source}:${it.block}:${it.sentence}" })))
            instrumentation.uiAutomation.takeScreenshot().let { bitmap ->
                File(directory, "noturno-audible.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            }
            val audio = model!!.narrationState.value.audible!!
            compose.onNodeWithText("Pausar").performClick()
            compose.waitUntil(10000, ::paused)
            assertEquals(audio.contentPoint(), point().contentPoint())
            assertEquals(0.9f, model!!.narrationState.value.speed)
            assertEquals(ReadingStatus.WANT_TO_READ, runBlocking { Readings(RoomReadingStore(database)).history(book.id).status })
        } finally {
            File(directory, "last-state.txt").writeText("error=${model?.state?.value?.error}\n${model?.narrationState?.value}")
            File(directory, "evidence.json").writeText(JSONObject().put("device", Build.MODEL).put("sdk", Build.VERSION.SDK_INT)
                .put("voice", "Alex").put("corpus", "compact corpus-1.epub; filler paragraphs removed; unique ZIP comment").put("measurements", measurements)
                .put("measurement", "gesture dispatch to first observed Media3 isPlaying checkpoint; includes polling/test overhead")
                .put("physicalAcceptance", false).put("listeningAcceptance", false).toString(2))
            scenario?.close()
            runBlocking {
                selection.write(originalVoice)
                database.catalogDao().settings(settings)
                database.sessionDao().appearance(appearance)
            }
            database.openHelper.writableDatabase.execSQL("DELETE FROM books WHERE id = ?", arrayOf(book.id))
            recovery.delete()
            database.close()
        }
    }
}
