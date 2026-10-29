package br.com.voxlibris

import android.content.Intent
import android.graphics.Color
import android.graphics.Bitmap
import android.graphics.Rect
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import android.view.View
import android.view.ViewGroup
import android.webkit.WebView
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
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID
import java.util.concurrent.CopyOnWriteArrayList
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.math.ceil
import kotlin.math.floor
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.readium.r2.navigator.epub.EpubNavigatorFragment
import org.readium.r2.shared.ExperimentalReadiumApi

@OptIn(ExperimentalReadiumApi::class)
class EpubNarrationTimingTest {
    @get:Rule val compose = createEmptyComposeRule()
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext

    @Test fun paperReaderHighlightsEachSentenceBeforeAndDuringItsPreparedAudio() = checkTiming(night = false)

    @Test fun nightReaderHighlightsEachSentenceBeforeAndDuringItsPreparedAudio() = checkTiming(night = true)

    @Test fun readerClearsPresentedHighlightWhenPausedBeforeAudioStarts() =
        checkTiming(night = false, abort = PresentationAbort.PAUSE)

    @Test fun readerClearsPresentedHighlightWhenPresentationFailsBeforeAudioStarts() =
        checkTiming(night = true, abort = PresentationAbort.FAILURE)

    private enum class PresentationAbort { PAUSE, FAILURE }

    private fun checkTiming(night: Boolean, abort: PresentationAbort? = null) {
        assumeTrue("Use an emulator or the isolated QA package", Build.MODEL.startsWith("sdk") ||
            context.packageName == "br.com.voxlibris.qa46")
        val cleanups = mutableListOf<() -> Unit>()
        var failure: Throwable? = null
        try {
            val database = CatalogDatabase.open(context)
            cleanups += { database.close() }
            val emptyQueue = runBlocking { database.preparedAudioDao().jobs().isEmpty() }
            assumeTrue("Use a test install without preparation jobs", emptyQueue)
            val documents = PrivateDocuments(File(context.filesDir, "documents"))
            val reading = ReadingSessions(RoomSessionStore(database), documents, ReadiumPublications(context))
            val selection = FileVoiceSelection(File(context.filesDir, "settings/local-voice"))
            val originalVoice = runBlocking { selection.read() }
            val settings = runBlocking { database.catalogDao().settings() ?: SettingsRow() }
            val appearance = runBlocking { database.sessionDao().appearance() ?: ReaderAppearanceRow() }
            val originalSpeed = runBlocking { RoomPreparedAudioStore(database).speed() }
            cleanups += { runBlocking { selection.write(originalVoice) } }
            cleanups += { runBlocking { RoomPreparedAudioStore(database).speed(originalSpeed) } }
            cleanups += { runBlocking { database.catalogDao().settings(settings) } }
            cleanups += { runBlocking { database.sessionDao().appearance(appearance) } }
            val root = File(context.cacheDir, "epub-timing-${UUID.randomUUID()}")
            cleanups += { root.deleteRecursively(); Unit }
            check(root.mkdirs())
            val resources = FileVoiceResources(File(context.filesDir, "voice-resources"),
                VoiceBundle.kokoro(context.assets.open("voices/kokoro-v1.0.tsv")), VoiceDownload::open)
            val native = SherpaSentenceSpeech(resources, File(root, "native"))
            val waveform = WaveFixtureSpeech(File(root, "fixture.wav"), seconds = 1)
            val fixture = object : SentenceSpeech by waveform { override val configuration = native.configuration }
            val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
            cleanups += { scope.cancel() }
            val preparation = PreparedAudioSessions(reading, fixture, AndroidOpusEncoder(File(root, "temporary")),
                RoomPreparedAudioStore(database), PackedAudioFiles(File(context.filesDir, "audio/prepared")), scope)
            cleanups += { runBlocking { preparation.cancel() } }
            val bytes = ByteArrayOutputStream().use { output ->
                ZipOutputStream(output).use { destination ->
                    destination.setComment(UUID.randomUUID().toString())
                    ZipInputStream(instrumentation.context.assets.open("epub/corpus-1.epub")).use { source ->
                        while (true) {
                            val entry = source.nextEntry ?: break
                            destination.putNextEntry(ZipEntry(entry.name))
                            source.copyTo(destination)
                            destination.closeEntry()
                        }
                    }
                }
                output.toByteArray()
            }
            val book = runBlocking {
                val saved = Catalog(RoomBookStore(database)).save(BookDraft(title = "QA EPUB timing")) as SaveResult.Saved
                cleanups += { runBlocking {
                    database.openHelper.writableDatabase.execSQL("DELETE FROM books WHERE id = ?", arrayOf(saved.book.id))
                } }
                val hash = java.security.MessageDigest.getInstance("SHA-256").digest(bytes)
                    .joinToString("") { "%02x".format(it) }
                cleanups += { documents.file(hash, "EPUB").delete(); Unit }
                cleanups += { runBlocking {
                    database.preparedAudioDao().jobs().filter { it.bookId == saved.book.id }.forEach { job ->
                        database.openHelper.writableDatabase.execSQL("DELETE FROM prepared_segments WHERE pack = ?", arrayOf(job.id))
                        File(context.filesDir, "audio/prepared/${job.id}.pack").delete()
                    }
                } }
                check(reading.import(saved.book.id, "timing.epub") { bytes.inputStream() } is ImportResult.Imported)
                selection.write(LocalVoice.ALEX)
                database.catalogDao().settings(SettingsRow(night = night))
                saved.book
            }
            var scenario: ActivityScenario<ReaderActivity>? = null
            var model: ReaderViewModel? = null
            var observer: Job? = null
            cleanups += { scenario?.close() }
            cleanups += { runBlocking { withContext(Dispatchers.Main) { model?.flush() } } }
            cleanups += { observer?.cancel() }
            cleanups += { runBlocking { preparation.cancel() } }
            val presented = CopyOnWriteArrayList<Pair<ReadingPoint, List<ReadingPoint>>>()
            val audible = CopyOnWriteArrayList<Pair<ReadingPoint, List<ReadingPoint>>>()
            val observationFailure = CompletableDeferred<Throwable>()
            val presentationGate = CompletableDeferred<Unit>()
            val session = runBlocking { (reading.open(book.id) as OpenResult.Opened).session }
            val expected = session.content.sentences.dropWhile { it.point() != session.point.contentPoint() }.take(3)
            val points = expected.map { it.point() }
            runBlocking {
                val jobId = preparation.prepare(session, LocalVoice.ALEX, PreparationSelection.Book)
                withTimeout(60000) { preparation.state.first { state ->
                    state.jobs.any { it.id == jobId && it.status == PreparationStatus.COMPLETE }
                } }
                preparation.cancel()
            }
            scenario = ActivityScenario.launch(Intent(context, ReaderActivity::class.java).putExtra("bookId", book.id))
            val launched = scenario!!
            launched.onActivity { model = ViewModelProvider(it)[ReaderViewModel::class.java] }
            compose.waitUntil(20000) { model!!.presentSentence != null && model!!.state.value.session != null }
            lateinit var navigator: EpubNavigatorFragment
            launched.onActivity { activity ->
                activity.window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                val present = model!!.presentSentence!!
                navigator = activity.supportFragmentManager.fragments.filterIsInstance<EpubNavigatorFragment>().first()
                model!!.presentSentence = { point ->
                    present(point)
                    presented += point to paintedSentences(navigator, points)
                    if (abort != null) {
                        presentationGate.await()
                        error("QA46 presentation aborted")
                    }
                }
                observer = activity.lifecycleScope.launch {
                    try {
                        model!!.narrationState.map { it.audible?.contentPoint() }.distinctUntilChanged()
                            .filterNotNull().collect { point -> audible += point to paintedSentences(navigator, points) }
                    } catch (cancelled: CancellationException) { throw cancelled
                    } catch (error: Throwable) { observationFailure.complete(error) }
                }
            }
            compose.onNodeWithText("Ouvir preparado").performClick()
            if (abort != null) {
                compose.waitUntil(45000) { presented.isNotEmpty() || model!!.narrationState.value.message != null }
                assertEquals(listOf(points.first()), presented.single().second)
                assertTrue(model!!.narrationState.value.preparing)
                assertNull(model!!.narrationState.value.audible)
                if (abort == PresentationAbort.PAUSE) launched.onActivity { model!!.pauseNarration() }
                else presentationGate.complete(Unit)
                compose.waitUntil(10000) { model!!.narrationState.value.let { !it.active && !it.preparing && !it.stopping } }
                compose.waitForIdle()
                assertTrue(audible.isEmpty())
                if (abort == PresentationAbort.FAILURE)
                    assertEquals("QA46 presentation aborted", model!!.narrationState.value.message)
                assertEquals(emptyList<ReadingPoint>(), runBlocking { withContext(Dispatchers.Main) {
                    paintedSentences(navigator, points)
                } })
                return
            }
            compose.waitUntil(45000) { presented.size >= 3 && audible.size >= 3 ||
                model!!.narrationState.value.message != null || observationFailure.isCompleted }
            if (observationFailure.isCompleted) throw runBlocking { observationFailure.await() }
            assertTrue(model!!.narrationState.value.message, presented.size >= 3)
            assertEquals(points, presented.take(3).map { it.first.contentPoint() })
            assertEquals(points.map { listOf(it) }, presented.take(3).map { it.second })
            assertEquals(points, audible.take(3).map { it.first })
            assertEquals(points.map { listOf(it) }, audible.take(3).map { it.second })
        } catch (error: Throwable) {
            failure = error
            throw error
        } finally {
            var cleanupFailure: Throwable? = null
            cleanups.asReversed().forEach { cleanup ->
                try { cleanup() } catch (error: Throwable) {
                    val previous = failure ?: cleanupFailure
                    if (previous != null) previous.addSuppressed(error) else cleanupFailure = error
                }
            }
            cleanupFailure?.let { throw it }
        }
    }

    private suspend fun paintedSentences(navigator: EpubNavigatorFragment, points: List<ReadingPoint>): List<ReadingPoint> {
        fun webViews(view: View): List<WebView> = when (view) {
            is WebView -> listOf(view).filter { it.isShown && it.getGlobalVisibleRect(Rect()) }
            is ViewGroup -> (0 until view.childCount).flatMap { webViews(view.getChildAt(it)) }
            else -> emptyList()
        }
        val webView = webViews(navigator.requireView()).single()
        withTimeout(5000) { suspendCancellableCoroutine<Unit> { continuation ->
            webView.postVisualStateCallback(0, object : WebView.VisualStateCallback() {
                override fun onComplete(requestId: Long) {
                    if (Build.VERSION.SDK_INT >= 29) {
                        webView.viewTreeObserver.registerFrameCommitCallback {
                            if (continuation.isActive) continuation.resume(Unit)
                        }
                        webView.invalidate()
                    } else webView.postOnAnimation { webView.postOnAnimation {
                        if (continuation.isActive) continuation.resume(Unit)
                    } }
                }
            })
            webView.invalidate()
        } }
        val items = JSONArray(points.map { point -> JSONObject().put("selector", point.selector)
            .put("start", point.start).put("end", point.end) })
        val geometry = JSONArray(checkNotNull(navigator.evaluateJavascript("""(function(){
            const rectangles = $items.map(item => {
                const element = document.querySelector(item.selector);
                if (!element) return [];
                const walker = document.createTreeWalker(element, NodeFilter.SHOW_TEXT);
                const range = document.createRange();
                let node, offset = 0, started = false;
                while ((node = walker.nextNode())) {
                    const end = offset + node.length;
                    if (!started && item.start < end) {
                        range.setStart(node, item.start - offset); started = true;
                    }
                    if (started && item.end <= end) {
                        range.setEnd(node, item.end - offset);
                        return [...range.getClientRects()].map(rect => [rect.left, rect.top, rect.right, rect.bottom]);
                    }
                    offset = end;
                }
                return [];
            });
            return [innerWidth, rectangles];
        })()""")))
        val origin = IntArray(2).also { webView.getLocationInWindow(it) }
        val scale = webView.width / geometry.getDouble(0)
        val rectangles = geometry.getJSONArray(1)
        val window = navigator.requireActivity().window
        val screenshot = withTimeout(5000) { suspendCancellableCoroutine<Bitmap> { continuation ->
            val bitmap = Bitmap.createBitmap(window.decorView.width, window.decorView.height, Bitmap.Config.ARGB_8888)
            PixelCopy.request(window, bitmap, { result ->
                if (!continuation.isActive) bitmap.recycle()
                else if (result == PixelCopy.SUCCESS)
                    continuation.resume(bitmap, onCancellation = { _, captured, _ -> captured.recycle() })
                else {
                    bitmap.recycle()
                    continuation.resumeWithException(IllegalStateException("PixelCopy failed: $result"))
                }
            }, Handler(Looper.getMainLooper()))
        } }
        return try {
            withContext(Dispatchers.Default) {
                points.filterIndexed { index, _ ->
                    var amber = 0
                    var total = 0
                    val ranges = rectangles.getJSONArray(index)
                    for (rangeIndex in 0 until ranges.length()) {
                        val bounds = ranges.getJSONArray(rangeIndex)
                        val left = ceil(origin[0] + bounds.getDouble(0) * scale).toInt().coerceAtLeast(0)
                        val top = ceil(origin[1] + bounds.getDouble(1) * scale).toInt().coerceAtLeast(0)
                        val right = floor(origin[0] + bounds.getDouble(2) * scale).toInt().coerceAtMost(screenshot.width)
                        val bottom = floor(origin[1] + bounds.getDouble(3) * scale).toInt().coerceAtMost(screenshot.height)
                        for (pixelY in top until bottom) for (pixelX in left until right) {
                            val pixel = screenshot.getPixel(pixelX, pixelY)
                            if (Color.red(pixel) > Color.blue(pixel) * 1.5 &&
                                Color.green(pixel) > Color.blue(pixel) * 1.3) amber++
                            total++
                        }
                    }
                    total > 0 && amber.toDouble() / total > 0.3
                }
            }
        } finally { screenshot.recycle() }
    }
}
