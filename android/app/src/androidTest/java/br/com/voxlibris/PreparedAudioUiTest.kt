package br.com.voxlibris

import android.content.Intent
import android.content.IntentFilter
import android.os.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import br.com.voxlibris.catalog.*
import br.com.voxlibris.data.*
import br.com.voxlibris.reader.*
import br.com.voxlibris.ui.ReaderViewModel
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID
import java.util.zip.*
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test

/** Opt-in real Kokoro/Opus/Media3/Readium/Room/Compose; a compact corpus is not a representative novel. */
class PreparedAudioUiTest {
    @get:Rule val compose = createEmptyComposeRule()
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext

    @Test fun partialAndWholePreparationResumeThenPlayWithoutResynthesis() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("preparationLive") == "true")
        val database = CatalogDatabase.open(context)
        val originalSpeed = runBlocking { RoomPreparedAudioStore(database).speed() }
        val reading = ReadingSessions(RoomSessionStore(database), PrivateDocuments(File(context.filesDir, "documents")), ReadiumPublications(context))
        val resources = FileVoiceResources(File(context.filesDir, "voice-resources"),
            VoiceBundle.kokoro(context.assets.open("voices/kokoro-v1.0.tsv")), VoiceDownload::open)
        assertTrue("Install offline voices before this explicitly opted-in test", runBlocking { resources.inspect().available })
        runBlocking { RoomPreparedAudioStore(database).speed(1.15f) }
        val evidence = File(context.getExternalFilesDir(null), "qa/preparation").apply { mkdirs() }
        val measurements = JSONArray()
        fun measure(stage: String) {
            val battery = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            val manager = context.getSystemService(android.content.Context.BATTERY_SERVICE) as BatteryManager
            measurements.put(JSONObject().put("stage", stage).put("elapsedRealtimeMs", SystemClock.elapsedRealtime())
                .put("pssKb", Debug.getPss()).put("nativeHeapBytes", Debug.getNativeHeapAllocatedSize())
                .put("batteryLevel", battery?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1))
                .put("batteryScale", battery?.getIntExtra(BatteryManager.EXTRA_SCALE, -1))
                .put("plugged", battery?.getIntExtra(BatteryManager.EXTRA_PLUGGED, -1))
                .put("chargeCounterMicroAh", manager.getIntProperty(BatteryManager.BATTERY_PROPERTY_CHARGE_COUNTER)))
        }
        val book = runBlocking {
            val saved = Catalog(RoomBookStore(database)).save(BookDraft(title = "QA preparo real #39")) as SaveResult.Saved
            val bytes = ByteArrayOutputStream()
            ZipOutputStream(bytes).use { output ->
                output.setComment(UUID.randomUUID().toString())
                ZipInputStream(instrumentation.context.assets.open("epub/corpus-1.epub")).use { input ->
                    while (true) {
                        val entry = input.nextEntry ?: break
                        output.putNextEntry(ZipEntry(entry.name))
                        val original = input.readBytes()
                        output.write(if (entry.name == "OPS/one.xhtml") original.toString(Charsets.UTF_8)
                            .replace(Regex("<p>Parágrafo .*?</p>"), "").toByteArray(Charsets.UTF_8) else original)
                        output.closeEntry()
                    }
                }
            }
            check(reading.import(saved.book.id, "compact.epub") { bytes.toByteArray().inputStream() } is ImportResult.Imported)
            saved.book
        }
        var scenario: ActivityScenario<ReaderActivity>? = null
        var model: ReaderViewModel? = null
        try {
            scenario = ActivityScenario.launch(Intent(context, ReaderActivity::class.java).putExtra("bookId", book.id))
            val launched = scenario
            launched.onActivity { model = ViewModelProvider(it)[ReaderViewModel::class.java]; it.window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
            compose.waitUntil(20000) { model!!.state.value.session != null }
            val initial = runBlocking { (reading.open(book.id) as OpenResult.Opened).session.point }
            measure("before-preparation")
            compose.onNodeWithText("Preparar áudio").performClick()
            compose.onNodeWithText("Livro inteiro").performClick()
            compose.waitUntil(60000) { model!!.preparationState.value.jobs.any { it.bookId == book.id && it.nextIndex > it.startIndex } }
            compose.onNodeWithText("Cancelar preparo e guardar progresso").performClick()
            compose.waitUntil(30000) { !model!!.preparationState.value.running }
            val partial = model!!.preparationState.value.jobs.first { it.bookId == book.id }
            assertTrue(partial.nextIndex > partial.startIndex)
            measure("partial-confirmed-and-paused")
            compose.onNodeWithText("Retomar preparo").performClick()
            compose.waitUntil(180000) {
                val job = model!!.preparationState.value.jobs.first { it.bookId == book.id }
                if (job.status == PreparationStatus.FAILED) throw AssertionError(job.message)
                job.status == PreparationStatus.COMPLETE
            }
            val complete = model!!.preparationState.value.jobs.first { it.bookId == book.id }
            assertEquals(complete.endIndex, complete.nextIndex)
            assertEquals(initial, runBlocking { (reading.open(book.id) as OpenResult.Opened).session.point })
            measure("whole-compact-corpus-prepared-engine-released")
            compose.onNodeWithText("Voltar ao texto").performClick()
            val started = SystemClock.elapsedRealtime()
            compose.onNodeWithText("Ouvir preparado").performClick()
            compose.waitUntil(15000) { model!!.narrationState.value.audible != null || model!!.narrationState.value.message != null }
            assertNotNull(model!!.narrationState.value.message, model!!.narrationState.value.audible)
            val latency = SystemClock.elapsedRealtime() - started
            measurements.put(JSONObject().put("stage", "prepared-first-audio").put("observedLatencyMs", latency)
                .put("targetMs", 1000).put("withinTarget", latency <= 1000))
            assertTrue("Prepared start observed ${latency}ms", latency <= 1000)
            assertEquals(1.15f, model!!.narrationState.value.speed)
            listOf(1.5f, 2.0f).forEach { speed ->
                launched.onActivity { model!!.narratePrepared(speed) }
                compose.waitUntil(10000) { model!!.narrationState.value.speed == speed }
                assertTrue(model!!.narrationState.value.prepared)
            }
            compose.onNodeWithText("Pausar").performClick()
            compose.waitUntil(10000) { !model!!.narrationState.value.active && !model!!.narrationState.value.stopping }
            measure("prepared-playback-paused")
            val point = runBlocking { (reading.open(book.id) as OpenResult.Opened).session.point }
            launched.recreate()
            compose.waitUntil(20000) { model!!.state.value.session != null }
            assertEquals(point, runBlocking { (reading.open(book.id) as OpenResult.Opened).session.point })
            assertFalse(model!!.narrationState.value.active)
        } finally {
            scenario?.close()
            File(evidence, "live-compact-corpus.json").writeText(JSONObject().put("device", Build.MODEL)
                .put("sdk", Build.VERSION.SDK_INT).put("measurements", measurements)
                .put("corpus", "compact authored EPUB, not a representative full novel")
                .put("latencyMeasurement", "gesture to first observed Media3 isPlaying; no acoustic measurement")
                .put("listeningAcceptance", false).put("representativeBookAcceptance", false).toString(2))
            runBlocking {
                model?.flush()
                RoomPreparedAudioStore(database).speed(originalSpeed)
                // Remove only this test's cache files/rows and book; leave all user books and preferences intact.
                val jobs = database.preparedAudioDao().jobs().filter { it.bookId == book.id }
                jobs.forEach { job ->
                    database.openHelper.writableDatabase.execSQL("DELETE FROM prepared_segments WHERE pack = ?", arrayOf(job.id))
                    File(context.filesDir, "audio/prepared/${job.id}.pack").delete()
                }
                database.openHelper.writableDatabase.execSQL("DELETE FROM books WHERE id = ?", arrayOf(book.id))
            }
            database.close()
        }
    }
}
