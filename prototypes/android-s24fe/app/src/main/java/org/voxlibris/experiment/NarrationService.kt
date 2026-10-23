package org.voxlibris.experiment

import android.app.*
import android.content.*
import android.media.*
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.*
import android.util.Log
import com.k2fsa.sherpa.onnx.*
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.RandomAccessFile
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.*

/** DISCARDABLE: measures this particular pipeline, never a product architecture decision. */
class NarrationService : Service() {
    companion object { @Volatile var status = "Prepare os arquivos locais para começar." }
    private val main = Handler(Looper.getMainLooper())
    private val control = Executors.newSingleThreadExecutor()
    private val engineLock = Any()
    private var engine: OfflineTts? = null
    private lateinit var manager: AudioManager
    private lateinit var media: MediaSession
    private lateinit var focus: AudioFocusRequest
    private lateinit var wake: PowerManager.WakeLock
    private val live = AtomicBoolean(false)
    @Volatile private var initializing = false
    private val paused = AtomicBoolean(true)
    private var producer: Thread? = null
    private var consumer: Thread? = null
    private val producerDone = AtomicBoolean(false)
    private val queue = ArrayBlockingQueue<Chunk>(2)
    @Volatile private var track: AudioTrack? = null
    @Volatile private var sessionLog: File? = null
    @Volatile private var sessionId = ""
    @Volatile private var synthesisError = ""
    @Volatile private var currentText = ""
    private var sid = 43
    private var mode = "reference"
    private var synthSpeed = 1.15f
    private var playbackSpeed = 1f
    private var limitSeconds = 1800
    @Volatile private var preparing = false
    @Volatile private var preparedSeconds = 0.0
    private var preparePeakPssKb = 0
    private var commandNs = 0L
    private var firstFrame = -1L
    private var firstAudioMs: Double? = null
    private var written = 0L
    private var targetFrames = Long.MAX_VALUE
    private var underruns = 0
    private var lastUnderruns = 0
    private var starvationNs = 0L
    private var starvationStart = 0L
    private var peakPssKb = 0
    private var peakRssKb = 0L
    private var pendingRestoreIndex = 0
    private var pendingRestoreOffset = 0
    private val timeline = ArrayList<Span>()
    private data class Chunk(val index: Int, val samples: FloatArray, val skip: Int)
    private data class Span(val index: Int, val start: Long, val end: Long, val sourceOffset: Int)
    private val prefs by lazy { getSharedPreferences("discardable-point", MODE_PRIVATE) }
    private val attributes by lazy {
        AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()
    }
    private val noisy = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) { pause("audio_becoming_noisy") }
    }
    private val devices = object : AudioDeviceCallback() {
        override fun onAudioDevicesRemoved(removed: Array<out AudioDeviceInfo>) {
            if (removed.any { it.isSink && it.type in setOf(
                    AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, AudioDeviceInfo.TYPE_BLUETOOTH_SCO,
                    AudioDeviceInfo.TYPE_BLE_HEADSET, AudioDeviceInfo.TYPE_BLE_SPEAKER,
                    AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_WIRED_HEADSET,
                    AudioDeviceInfo.TYPE_USB_HEADSET) }) pause("output_removed")
        }
    }

    override fun onCreate() {
        super.onCreate()
        manager = getSystemService(AudioManager::class.java)
        wake = getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "VoxLibris:experiment")
        wake.setReferenceCounted(false)
        media = MediaSession(this, "VoxLibrisExperiment").apply {
            setCallback(object : MediaSession.Callback() {
                override fun onPause() { pause("media_button") }
                override fun onPlay() { resume() }
                override fun onStop() { stopSession("media_stop") }
            })
            isActive = true
        }
        focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(attributes).setWillPauseWhenDucked(true)
            .setOnAudioFocusChangeListener({ change ->
                event("audio_focus", "change" to change)
                if (change != AudioManager.AUDIOFOCUS_GAIN) pause("focus_loss_$change")
                // Focus gain NEVER resumes narration automatically.
            }, main).build()
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(noisy, IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY), RECEIVER_NOT_EXPORTED)
        else registerReceiver(noisy, IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY))
        manager.registerAudioDeviceCallback(devices, main)
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel("experiment", "Ensaio de narração", NotificationManager.IMPORTANCE_LOW))
        foreground("Ensaio pronto")
        main.post(sample)
    }

    override fun onBind(intent: Intent?) = null
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            "prepare" -> control.execute { guarded { prepareFiles() } }
            "warm" -> control.execute { guarded { if (!live.get()) { loadEngine(); status = "Motor carregado. Próxima tentativa será quente." } } }
            "unload" -> if (!live.get()) control.execute { guarded {
                synchronized(engineLock) { engine?.release(); engine = null }
                status = "Motor descarregado. Próxima tentativa será fria (cache do sistema pode estar quente)."
            } }
            "prepare-bench" -> {
                val minutes = intent.getIntExtra("minutes", 5)
                val speed = intent.getFloatExtra("speed", 1.15f)
                val label = intent.getStringExtra("label") ?: "${minutes}min"
                control.execute { guarded { prepareToDisk(minutes, speed, label) } }
            }
            "play-prepared" -> {
                val folder = intent.getStringExtra("folder") ?: "5min"
                val speed = intent.getFloatExtra("speed", 2f)
                val loop = intent.getBooleanExtra("loop", false)
                val seconds = intent.getIntExtra("limit_seconds", 1800)
                val requestedNs = intent.getLongExtra("command_ns", System.nanoTime())
                control.execute { guarded { playPrepared(folder, speed, loop, seconds, requestedNs) } }
            }
            "start" -> {
                val selectedSid = intent.getIntExtra("sid", 43)
                val selectedMode = intent.getStringExtra("mode") ?: "reference"
                val requestedNs = intent.getLongExtra("command_ns", System.nanoTime())
                val seconds = intent.getIntExtra("limit_seconds", 0)
                control.execute { guarded { begin(selectedSid, selectedMode, requestedNs, seconds, false) } }
            }
            "restore" -> control.execute { guarded {
                begin(prefs.getInt("sid", 43), prefs.getString("mode", "reference")!!,
                    intent.getLongExtra("command_ns", System.nanoTime()), 0, true)
            } }
            "pause" -> pause("reader")
            "resume" -> resume()
            "stop" -> stopSession("reader")
        }
        return START_NOT_STICKY
    }

    private inline fun guarded(block: () -> Unit) {
        try { block() } catch (e: Exception) {
            initializing = false
            status = "Falha: ${e.message}"
            event("error", "message" to e.toString())
            Log.e("VoxExperiment", "experiment failed", e)
        }
    }

    private fun prepareFiles() {
        if (live.get()) { status = "Encerre a sessão antes de preparar arquivos."; return }
        status = "Copiando recursos locais; esta preparação não entra no primeiro áudio…"
        val root = File(filesDir, "kokoro")
        fun copy(asset: String, output: File) {
            val children = assets.list(asset) ?: emptyArray()
            if (children.isNotEmpty()) { output.mkdirs(); children.forEach { copy("$asset/$it", File(output, it)) } }
            else assets.open(asset).use { src -> output.parentFile?.mkdirs(); output.outputStream().use { src.copyTo(it) } }
        }
        if (!File(root, "ready-v1").exists()) {
            copy("kokoro", root)
            File(root, "ready-v1").writeText("sherpa-onnx 1.13.8; FP32; local assets; pt-br\n")
        }
        status = "Arquivos prontos. Selecione a voz e inicie um ensaio."
    }

    // ---------- Bancada: preparação antecipada e reprodução do áudio preparado ----------

    private class WavWriter(file: File, private val rate: Int) : java.io.Closeable {
        private val out = RandomAccessFile(file, "rw")
        private var frames = 0L

        init {
            out.setLength(0)
            out.write(ByteArray(44))
        }

        fun append(samples: FloatArray) {
            val bytes = ByteArray(samples.size * 2)
            var index = 0
            for (sample in samples) {
                val value = (sample.coerceIn(-1f, 1f) * 32767f).roundToInt()
                bytes[index++] = (value and 0xff).toByte()
                bytes[index++] = ((value shr 8) and 0xff).toByte()
            }
            out.write(bytes)
            frames += samples.size
        }

        fun seconds() = frames.toDouble() / rate

        override fun close() {
            val bytes = (frames * 2).toInt()
            out.seek(0)
            out.write("RIFF".toByteArray()); out.write(le32(36 + bytes))
            out.write("WAVEfmt ".toByteArray())
            out.write(le32(16)); out.write(le16(1)); out.write(le16(1))
            out.write(le32(rate)); out.write(le32(rate * 2)); out.write(le16(2)); out.write(le16(16))
            out.write("data".toByteArray()); out.write(le32(bytes))
            out.close()
        }

        private fun le16(value: Int) = byteArrayOf((value and 0xff).toByte(), ((value shr 8) and 0xff).toByte())

        private fun le32(value: Int) = byteArrayOf((value and 0xff).toByte(), ((value shr 8) and 0xff).toByte(),
            ((value shr 16) and 0xff).toByte(), ((value shr 24) and 0xff).toByte())
    }

    /** Sintetiza `minutes` de áudio em arquivos WAV, mede RTF/PSS e devolve a RAM do motor. */
    private fun prepareToDisk(minutes: Int, speed: Float, label: String) {
        if (live.get() || preparing) { status = "Ocupe o serviço com uma coisa de cada vez."; return }
        val targetSeconds = minutes * 60.0
        sessionId = "${System.currentTimeMillis()}-prepare-$label"
        sessionLog = File(File(filesDir, "logs").apply { mkdirs() }, "$sessionId.jsonl")
        val folder = File(File(filesDir, "prepared").apply { mkdirs() }, label)
        folder.listFiles()?.forEach { it.delete() }
        folder.mkdirs()
        val written = ArrayList<String>()
        var currentName = "000.wav"
        var sr = 24000
        var writer = WavWriter(File(folder, currentName), sr)
        peakPssKb = 0; preparePeakPssKb = 0; preparedSeconds = 0.0; synthesisError = ""
        var chunks = 0
        var began = System.nanoTime()
        var monitor: Thread? = null
        preparing = true
        wake.acquire(6 * 60 * 60 * 1000L)
        status = "Preparando $label · sintetizando no aparelho…"
        try {
            event("prepare_start", "label" to label, "target_audio_seconds" to targetSeconds,
                "speed" to speed, "sid" to sid, "voice" to voiceName(), "model" to Build.MODEL,
                "android" to Build.VERSION.RELEASE, "sdk" to Build.VERSION.SDK_INT,
                "format" to "PCM 16-bit mono 24000 Hz WAV", "threads" to 4,
                "engine_loaded_at_command" to (engine != null))
            monitor = Thread({
                while (preparing) {
                    guarded {
                        val pss = Debug.getPss()
                        preparePeakPssKb = max(preparePeakPssKb, pss.toInt())
                        event("prepare_sample", "pss_kb" to pss, "peak_pss_kb" to preparePeakPssKb,
                            "audio_seconds" to preparedSeconds)
                    }
                    Thread.sleep(2000)
                }
            }, "VoxPrepareMonitor").also { it.start() }
            began = System.nanoTime()
            val tts = loadEngine()
            sr = tts.sampleRate()
            check(sr == 24000) { "Taxa inesperada: $sr" }
            val corpusRoot = JSONObject(assets.open("corpus.json").bufferedReader().use { source -> source.readText() })
            val texts = corpusRoot.getJSONArray("sustained")
            var index = 0
            while (preparedSeconds < targetSeconds) {
                val text = texts.getString(index % texts.length())
                val started = System.nanoTime()
                val generated = synchronized(engineLock) {
                    tts.generateWithConfig(text, GenerationConfig(sid = sid, speed = speed,
                        silenceScale = 1f, extra = mapOf("lang" to "pt-br")))
                }
                val duration = generated.samples.size.toDouble() / sr
                check(generated.samples.isNotEmpty() && duration <= 90) { "Áudio vazio ou acima de 90 s." }
                val elapsedMs = (System.nanoTime() - started) / 1e6
                writer.append(generated.samples)
                preparedSeconds += duration
                chunks++
                event("prepare_synthesis", "index" to index, "characters" to text.length,
                    "ms" to elapsedMs, "audio_seconds" to duration, "rtf" to elapsedMs / 1000.0 / duration,
                    "file" to currentName, "pss_kb" to Debug.getPss(),
                    "total_audio_seconds" to preparedSeconds)
                if (writer.seconds() >= 300.0) {
                    writer.close(); written.add(currentName)
                    currentName = "%03d.wav".format(written.size)
                    writer = WavWriter(File(folder, currentName), sr)
                }
                index++
            }
        } finally {
            preparing = false
            monitor?.join(4000)
            val lastSeconds = writer.seconds()
            writer.close()
            if (lastSeconds > 0) written.add(currentName) else File(folder, currentName).delete()
            val wallMs = (System.nanoTime() - began) / 1e6
            val pssBefore = Debug.getPss()
            synchronized(engineLock) { engine?.release(); engine = null }
            System.gc()
            Thread.sleep(750)
            val pssAfter = Debug.getPss()
            val bytes = written.sumOf { File(folder, it).length() }
            val manifest = JSONObject()
                .put("label", label).put("minutes", minutes).put("speed", speed)
                .put("sample_rate", sr).put("format", "PCM 16-bit mono WAV")
                .put("files", written.size).put("chunks", chunks)
                .put("audio_seconds", preparedSeconds).put("wall_ms", wallMs)
                .put("rtf", if (preparedSeconds > 0) wallMs / 1000.0 / preparedSeconds else -1.0)
                .put("bytes", bytes).put("created_at_ms", System.currentTimeMillis())
            File(folder, "manifest.json").writeText(manifest.toString(2) + "\n", Charsets.UTF_8)
            event("prepare_end", "label" to label, "files" to written.size, "chunks" to chunks,
                "audio_seconds" to preparedSeconds, "wall_ms" to wallMs,
                "rtf" to if (preparedSeconds > 0) wallMs / 1000.0 / preparedSeconds else -1.0,
                "bytes" to bytes, "sampled_peak_pss_kb" to preparePeakPssKb,
                "pss_before_release_kb" to pssBefore, "pss_after_release_kb" to pssAfter,
                "native_after_release_bytes" to Debug.getNativeHeapAllocatedSize(),
                "engine_released" to (engine == null), "synthesis_error" to synthesisError)
            if (wake.isHeld) wake.release()
            status = "Preparação $label: ${(preparedSeconds / 60).roundToInt()} min de áudio, " +
                "RTF ${if (preparedSeconds > 0) "%.2f".format(wallMs / 1000.0 / preparedSeconds) else "?"}, " +
                "PSS pico ${preparePeakPssKb / 1024} MiB → ${pssAfter / 1024} MiB após liberar o motor."
            main.post { foreground("Preparação concluída · exporte os registros") }
        }
    }

    /** Reproduz os WAV preparados sem sintetizar. O motor precisa estar fora da RAM. */
    private fun playPrepared(folderName: String, speed: Float, loop: Boolean, requestedSeconds: Int, requestedNs: Long) {
        if (live.get() || preparing) { status = "Ocupe o serviço com uma coisa de cada vez."; return }
        val folder = File(File(filesDir, "prepared"), folderName)
        val files = folder.listFiles { file -> file.name.endsWith(".wav") }?.sortedBy { it.name } ?: emptyList()
        check(files.isNotEmpty()) { "Nenhum WAV preparado em ${folder.path}. Rode a preparação primeiro." }
        sessionId = "${System.currentTimeMillis()}-prepared-$folderName"
        sessionLog = File(File(filesDir, "logs").apply { mkdirs() }, "$sessionId.jsonl")
        commandNs = requestedNs
        mode = "prepared"
        playbackSpeed = speed
        firstFrame = -1; firstAudioMs = null; written = 0; underruns = 0; lastUnderruns = 0
        targetFrames = Long.MAX_VALUE
        starvationNs = 0; starvationStart = 0; peakPssKb = 0; synthesisError = ""
        synchronized(timeline) { timeline.clear() }
        val engineBefore = engine != null
        event("session_start", "mode" to "prepared", "folder" to folderName, "files" to files.size,
            "playback_speed" to speed, "loop" to loop, "limit_seconds" to requestedSeconds,
            "engine_loaded_at_command" to engineBefore, "model" to Build.MODEL,
            "android" to Build.VERSION.RELEASE, "sdk" to Build.VERSION.SDK_INT,
            "buffer_target_ms" to 250, "sample_format" to "PCM 16-bit mono 24000 Hz")
        if (engineBefore) {
            synchronized(engineLock) { engine?.release(); engine = null }
            event("engine_released", "by" to "play_prepared", "pss_kb" to Debug.getPss())
        }
        val sr = 24000
        val minBytes = AudioTrack.getMinBufferSize(sr, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT)
        val output = AudioTrack.Builder().setAudioAttributes(attributes)
            .setAudioFormat(AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                .setSampleRate(sr).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
            .setBufferSizeInBytes(max(minBytes, sr / 4 * 2)).setTransferMode(AudioTrack.MODE_STREAM).build()
        output.playbackParams = PlaybackParams().setSpeed(speed).setPitch(1f)
        track = output
        live.set(true); paused.set(true)
        firstFrame = 0
        main.post { resume() }
        val deadline = System.nanoTime() + requestedSeconds * 1_000_000_000L
        val block = ShortArray(960)
        var cycles = 0
        var reason = "duration_reached"
        try {
            while (live.get() && System.nanoTime() < deadline) {
                for (file in files) {
                    if (!live.get() || System.nanoTime() >= deadline) break
                    playWav(file, output, block)
                }
                cycles++
                event("prepared_cycle", "cycle" to cycles,
                    "played_seconds" to head(output) / sr.toDouble() / speed,
                    "written_frames" to written, "underruns" to underruns)
                if (!loop) { reason = "files_finished"; break }
            }
            while (live.get() && head(output) < written) {
                if (!paused.get()) observe(output, sr)
                Thread.sleep(10)
            }
        } catch (_: InterruptedException) {
            reason = "reader"
        } catch (e: Throwable) {
            reason = "playback_error"; event(reason, "message" to e.toString())
        } finally {
            val played = head(output).coerceAtMost(written)
            live.set(false); paused.set(true)
            if (starvationStart != 0L) starvationNs += System.nanoTime() - starvationStart
            event("session_end", "reason" to reason, "played_frames" to played,
                "listened_seconds_estimate" to played / sr.toDouble() / speed,
                "first_presentation_estimate_ms" to firstAudioMs,
                "underrun_events_observed" to underruns, "starvation_observed_ms" to starvationNs / 1e6,
                "sampled_peak_pss_kb" to peakPssKb, "cycles" to cycles,
                "engine_loaded_at_end" to (engine != null),
                "synthesis_error" to synthesisError, "physical_audibility_verified" to false)
            output.pause(); output.flush(); output.release(); track = null
            if (wake.isHeld) wake.release()
            main.post {
                manager.abandonAudioFocusRequest(focus)
                setPlaybackState(PlaybackState.STATE_STOPPED)
                status = "Reprodução encerrada: $reason\nPrimeiro áudio ≈ ${firstAudioMs?.roundToInt() ?: "pendente"} ms\n" +
                    "Faltas de áudio: $underruns; PSS pico ${peakPssKb / 1024} MiB\n" +
                    "Motor na RAM ao terminar: ${if (engine != null) "sim" else "não"}"
                foreground("Reprodução encerrada · exporte os registros")
            }
        }
    }

    private fun playWav(file: File, output: AudioTrack, block: ShortArray) {
        file.inputStream().buffered(128 * 1024).use { stream ->
            val header = ByteArray(44)
            if (stream.read(header) != 44) return
            val bytes = ByteArray(block.size * 2)
            event("prepared_file", "file" to file.name, "written_frames" to written)
            while (live.get()) {
                var filled = 0
                while (filled < bytes.size) {
                    val read = stream.read(bytes, filled, bytes.size - filled)
                    if (read < 0) break
                    filled += read
                }
                if (filled <= 0) break
                val count = filled / 2
                for (i in 0 until count) {
                    block[i] = ((bytes[2 * i].toInt() and 0xff) or (bytes[2 * i + 1].toInt() shl 8)).toShort()
                }
                var offset = 0
                while (live.get() && offset < count) {
                    if (paused.get()) { Thread.sleep(15); continue }
                    val writtenNow = output.write(block, offset, min(960, count - offset), AudioTrack.WRITE_NON_BLOCKING)
                    check(writtenNow >= 0) { "AudioTrack.write falhou: $writtenNow" }
                    if (writtenNow == 0) {
                        if (starvationStart == 0L) { starvationStart = System.nanoTime(); event("starvation_start", "written_frames" to written) }
                        Thread.sleep(5)
                    } else if (starvationStart != 0L) {
                        starvationNs += System.nanoTime() - starvationStart
                        event("starvation_end", "ms" to (System.nanoTime() - starvationStart) / 1e6)
                        starvationStart = 0
                    }
                    offset += writtenNow; written += writtenNow
                    observe(output, 24000)
                }
            }
        }
    }

    private fun loadEngine(): OfflineTts = synchronized(engineLock) {
        engine?.let { return@synchronized it }
        val root = File(filesDir, "kokoro")
        check(File(root, "ready-v1").exists()) { "Use Preparar arquivos locais primeiro." }
        status = "Carregando Kokoro FP32 no aparelho…"
        val start = System.nanoTime()
        OfflineTts(config = OfflineTtsConfig(
            model = OfflineTtsModelConfig(kokoro = OfflineTtsKokoroModelConfig(
                model = File(root, "model.onnx").path,
                voices = File(root, "voices.bin").path,
                tokens = File(root, "tokens.txt").path,
                dataDir = File(root, "espeak-ng-data").path,
                lang = "pt-br"), numThreads = 4, provider = "cpu"),
            maxNumSentences = 1, silenceScale = 1f
        )).also {
            val expected = JSONObject(assets.open("inputs.json").bufferedReader().use { source -> source.readText() })
            check(it.numSpeakers() == expected.getInt("num_speakers") && it.sampleRate() == 24000) { "Pacote ou catálogo diferente do esperado." }
            engine = it
            event("engine_loaded", "ms" to (System.nanoTime() - start) / 1e6,
                "speakers" to it.numSpeakers(), "sample_rate" to it.sampleRate())
        }
    }

    private fun begin(selectedSid: Int, selectedMode: String, requestedNs: Long, requestedSeconds: Int, restore: Boolean) {
        if (live.get()) { status = "Já há uma sessão. Pause/retome ou encerre antes de iniciar outra."; return }
        producer?.join(); consumer?.join()
        sid = selectedSid
        mode = selectedMode
        synthSpeed = if (mode == "fast") 1f else 1.15f
        playbackSpeed = if (mode == "fast") 2f else 1f
        val onePass = mode == "short" || mode == "continuity-probe" || mode == "first-audio"
        limitSeconds = when { requestedSeconds > 0 -> requestedSeconds.coerceIn(5, 1800); mode == "fast" -> 600; onePass -> 0; else -> 1800 }
        pendingRestoreIndex = if (restore) prefs.getInt("index", 0) else 0
        pendingRestoreOffset = if (restore) prefs.getInt("offset", 0) else 0
        commandNs = requestedNs
        sessionId = "${System.currentTimeMillis()}-$mode-$sid"
        sessionLog = File(File(filesDir, "logs").apply { mkdirs() }, "$sessionId.jsonl")
        firstFrame = -1; firstAudioMs = null; written = 0; underruns = 0; lastUnderruns = 0
        peakPssKb = 0; peakRssKb = 0; starvationNs = 0; starvationStart = 0; synthesisError = ""
        queue.clear(); synchronized(timeline) { timeline.clear() }
        producerDone.set(false)
        val memory = ActivityManager.MemoryInfo().also { getSystemService(ActivityManager::class.java).getMemoryInfo(it) }
        event("session_start", "model" to Build.MODEL, "manufacturer" to Build.MANUFACTURER,
            "app_version" to packageManager.getPackageInfo(packageName, 0).versionName,
            "producer_policy" to "two_queued_plus_one_inflight_or_pending",
            "android" to Build.VERSION.RELEASE, "sdk" to Build.VERSION.SDK_INT,
            "build_fingerprint" to Build.FINGERPRINT, "abis" to Build.SUPPORTED_ABIS.joinToString(),
            "system_total_ram_bytes" to memory.totalMem, "sid" to sid,
            "voice" to voiceName(), "mode" to mode, "synthesis_speed" to synthSpeed,
            "playback_speed" to playbackSpeed, "limit_seconds" to limitSeconds,
            "engine_loaded_at_command" to (engine != null), "restore" to restore,
            "queue_capacity_chunks" to 2, "max_chunk_seconds" to 90,
            "inputs" to JSONObject(assets.open("inputs.json").bufferedReader().use { it.readText() }))
        initializing = true
        val tts = loadEngine()
        val sr = tts.sampleRate()
        targetFrames = if (limitSeconds > 0) (limitSeconds * sr * playbackSpeed).toLong() else Long.MAX_VALUE
        val minBytes = AudioTrack.getMinBufferSize(sr, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_FLOAT)
        val output = AudioTrack.Builder().setAudioAttributes(attributes)
            .setAudioFormat(AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_FLOAT)
                .setSampleRate(sr).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
            .setBufferSizeInBytes(max(minBytes, sr / 5 * 4)).setTransferMode(AudioTrack.MODE_STREAM).build()
        output.playbackParams = PlaybackParams().setSpeed(playbackSpeed).setPitch(1f)
        output.addOnRoutingChangedListener({ _ ->
            event("audio_route", "device_type" to (output.routedDevice?.type ?: -1))
        }, main)
        track = output
        live.set(true); paused.set(true)
        initializing = false
        main.post { resume() }
        val corpusRoot = JSONObject(assets.open("corpus.json").bufferedReader().use { it.readText() })
        val texts = corpusRoot.getJSONArray(when (mode) {
            "short" -> "diagnostics"
            "continuity-probe" -> "continuity_probe"
            "first-audio" -> "first_audio"
            else -> "sustained"
        })
        producer = Thread({
            try {
                var index = pendingRestoreIndex
                while (live.get()) {
                    if (onePass && index >= texts.length()) break
                    // Backpressure is queue.put below: two queued, one in-flight/pending, one playing.
                    // Checking queue capacity before inference wasted the intended lookahead slot.
                    while (live.get() && paused.get()) Thread.sleep(20)
                    if (!live.get()) break
                    val text = texts.getString(index % texts.length())
                    val started = System.nanoTime()
                    val generated = synchronized(engineLock) {
                        tts.generateWithConfig(text, GenerationConfig(sid = sid, speed = synthSpeed,
                            silenceScale = 1f, extra = mapOf("lang" to "pt-br")))
                    }
                    val duration = generated.samples.size.toDouble() / sr
                    check(generated.samples.isNotEmpty() && duration <= 90 && generated.samples.all { it.isFinite() }) {
                        "Áudio vazio, não finito ou acima do limite de 90 s; sessão interrompida sem cortar texto."
                    }
                    event("synthesis", "index" to index, "text" to text, "characters" to text.length,
                        "ms" to (System.nanoTime() - started) / 1e6, "audio_seconds" to duration,
                        "rtf" to (System.nanoTime() - started) / 1e9 / duration)
                    val skip = if (index == pendingRestoreIndex) pendingRestoreOffset.coerceAtMost(generated.samples.size) else 0
                    if (live.get()) queue.put(Chunk(index, generated.samples, skip))
                    index++
                }
            } catch (_: InterruptedException) {
                // Reader stopped the session. Native calls return before cleanup can release the engine.
            } catch (e: Throwable) {
                synthesisError = e.toString(); event("synthesis_error", "message" to synthesisError)
            } finally { producerDone.set(true) }
        }, "VoxSynthesis").also { it.start() }
        consumer = Thread({ consume(output, sr, texts) }, "VoxPlayback").also { it.start() }
    }

    private fun consume(output: AudioTrack, sr: Int, texts: JSONArray) {
        var reason = "reader"
        try {
            while (live.get() && written < targetFrames) {
                if (paused.get()) { Thread.sleep(20); continue }
                observe(output, sr)
                val chunk = queue.poll(15, TimeUnit.MILLISECONDS)
                if (chunk == null) {
                    if (producerDone.get()) { reason = if (synthesisError.isEmpty()) "corpus_finished" else "synthesis_error"; break }
                    if (firstAudioMs != null && head(output) >= written && starvationStart == 0L) {
                        starvationStart = System.nanoTime(); event("starvation_start", "written_frames" to written)
                    }
                    continue
                }
                if (starvationStart != 0L) {
                    starvationNs += System.nanoTime() - starvationStart
                    event("starvation_end", "ms" to (System.nanoTime() - starvationStart) / 1e6)
                    starvationStart = 0
                }
                val available = min(chunk.samples.size - chunk.skip, (targetFrames - written).coerceAtMost(Int.MAX_VALUE.toLong()).toInt())
                val start = written
                synchronized(timeline) { timeline.add(Span(chunk.index, start, start + available, chunk.skip)) }
                currentText = texts.getString(chunk.index % texts.length())
                if (firstFrame < 0) {
                    val nonzero = (chunk.skip until chunk.skip + available).firstOrNull { abs(chunk.samples[it]) > 0.002f }
                    if (nonzero != null) firstFrame = start + nonzero - chunk.skip
                }
                var offset = chunk.skip
                val end = offset + available
                while (live.get() && offset < end) {
                    if (paused.get()) { Thread.sleep(15); continue }
                    val count = output.write(chunk.samples, offset, min(960, end - offset), AudioTrack.WRITE_NON_BLOCKING)
                    check(count >= 0) { "AudioTrack.write falhou: $count" }
                    offset += count; written += count
                    observe(output, sr)
                    if (count == 0) Thread.sleep(5)
                }
            }
            if (written >= targetFrames) reason = "duration_reached"
            // Drain real submitted frames; stopping early would truncate the final words.
            while (live.get() && head(output) < written) {
                if (!paused.get()) observe(output, sr)
                Thread.sleep(10)
            }
        } catch (_: InterruptedException) { reason = "reader" }
        catch (e: Throwable) { reason = "playback_error"; event(reason, "message" to e.toString()) }
        finally {
            val played = head(output).coerceAtMost(written)
            savePoint(played)
            live.set(false); paused.set(true); producer?.interrupt()
            if (starvationStart != 0L) starvationNs += System.nanoTime() - starvationStart
            event("session_end", "reason" to reason, "played_frames" to played,
                "listened_seconds_estimate" to played / sr.toDouble() / playbackSpeed,
                "first_presentation_estimate_ms" to firstAudioMs,
                "underrun_events_observed" to underruns, "starvation_observed_ms" to starvationNs / 1e6,
                "sampled_peak_pss_kb" to peakPssKb, "sampled_peak_rss_kb" to peakRssKb,
                "synthesis_error" to synthesisError, "physical_audibility_verified" to false)
            output.pause(); output.flush(); output.release(); track = null
            main.post {
                manager.abandonAudioFocusRequest(focus)
                if (wake.isHeld) wake.release()
                setPlaybackState(PlaybackState.STATE_STOPPED)
                status = "Sessão encerrada: $reason\nPrimeiro áudio estimado: ${firstAudioMs?.roundToInt() ?: "pendente"} ms\nFaltas de áudio: $underruns; PSS amostrado: ${peakPssKb / 1024} MiB\nExporte os registros. Aceite auditivo e físico continuam manuais."
                foreground("Sessão encerrada · exporte os registros")
            }
        }
    }

    private fun head(output: AudioTrack): Long = output.playbackHeadPosition.toLong() and 0xffffffffL

    private fun observe(output: AudioTrack, sr: Int) {
        if (paused.get()) return
        val played = head(output)
        if (firstAudioMs == null && firstFrame >= 0 && played > firstFrame) {
            val stamp = AudioTimestamp()
            val valid = output.getTimestamp(stamp)
            val presentation = if (valid) stamp.nanoTime + ((firstFrame - stamp.framePosition) * 1e9 / sr / playbackSpeed).toLong() else System.nanoTime()
            firstAudioMs = max(0.0, (presentation - commandNs) / 1e6)
            event("first_presentation_estimate", "ms" to firstAudioMs, "method" to if (valid) "AudioTrack_timestamp" else "playback_head_poll",
                "route_type" to (output.routedDevice?.type ?: -1), "acoustic_measurement" to false)
            lastUnderruns = output.underrunCount
        }
        val count = output.underrunCount
        if (firstAudioMs != null && count > lastUnderruns && written < targetFrames) {
            underruns += count - lastUnderruns
            event("underrun", "delta" to count - lastUnderruns, "played_frames" to played, "written_frames" to written)
        }
        lastUnderruns = count
    }

    private fun pause(reason: String) {
        if (!live.get() || paused.getAndSet(true)) return
        track?.pause()
        track?.let { savePoint(head(it)) }
        if (starvationStart != 0L) {
            starvationNs += System.nanoTime() - starvationStart; starvationStart = 0
        }
        if (wake.isHeld) wake.release()
        event("paused", "reason" to reason)
        setPlaybackState(PlaybackState.STATE_PAUSED)
        status = "Pausado: $reason. A retomada depende de você."
        foreground("Pausado · retomada manual")
    }

    private fun resume() {
        if (!live.get() || !paused.get()) return
        if (manager.requestAudioFocus(focus) != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) {
            status = "Sem foco de áudio. Tente Retomar depois da interrupção."; return
        }
        wake.acquire(3 * 60 * 60 * 1000L)
        track?.play()
        paused.set(false)
        event("resumed", "by" to "explicit_command_or_session_start")
        setPlaybackState(PlaybackState.STATE_PLAYING)
        foreground("Narrando ${voiceName()} · toque para abrir")
    }

    private fun stopSession(reason: String) {
        event("stop_requested", "reason" to reason)
        live.set(false); paused.set(true); track?.pause()
        producer?.interrupt(); consumer?.interrupt()
    }

    private fun savePoint(played: Long) {
        synchronized(timeline) {
            val span = timeline.lastOrNull { played >= it.start } ?: return
            val offset = span.sourceOffset + (played.coerceAtMost(span.end) - span.start).toInt()
            prefs.edit().putInt("index", span.index).putInt("offset", offset)
                .putInt("sid", sid).putString("mode", mode).apply()
        }
    }

    private val sample = object : Runnable {
        override fun run() {
            guarded {
                if (live.get() || initializing || preparing) {
                    val pss = Debug.getPss()
                    val proc = File("/proc/self/status").readLines().filter { it.startsWith("VmRSS:") || it.startsWith("VmHWM:") }
                    val rss = proc.firstOrNull { it.startsWith("VmRSS:") }?.split(Regex("\\s+"))?.getOrNull(1)?.toLongOrNull() ?: 0L
                    peakPssKb = max(peakPssKb, pss.toInt()); peakRssKb = max(peakRssKb, rss)
                    val battery = registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
                    val memory = ActivityManager.MemoryInfo().also { getSystemService(ActivityManager::class.java).getMemoryInfo(it) }
                    val output = track
                    val played = output?.let { head(it) } ?: 0L
                    savePoint(played)
                    event("sample", "pss_kb" to pss, "rss_kb" to rss, "proc_status" to proc.joinToString("; "),
                        "stage" to if (initializing) "engine_loading" else if (preparing) "preparing" else "playback",
                        "prepared_audio_seconds" to preparedSeconds,
                        "java_used_bytes" to Runtime.getRuntime().totalMemory() - Runtime.getRuntime().freeMemory(),
                        "native_allocated_bytes" to Debug.getNativeHeapAllocatedSize(),
                        "system_available_bytes" to memory.availMem, "system_low_memory" to memory.lowMemory,
                        "queued_chunks" to queue.size, "queued_seconds" to queue.sumOf { (it.samples.size - it.skip) / 24000.0 },
                        "written_frames" to written, "played_frames" to played, "paused" to paused.get(),
                        "screen_interactive" to getSystemService(PowerManager::class.java).isInteractive,
                        "battery_level" to (battery?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1),
                        "battery_temperature_tenths_c" to (battery?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, -1) ?: -1),
                        "plugged" to (battery?.getIntExtra(BatteryManager.EXTRA_PLUGGED, -1) ?: -1))
                    if (!paused.get() && !initializing) status = "Narrando ${voiceName()} · $mode\nOuvido ≈ ${played / 24000 / playbackSpeed.toInt()} s\nPrimeiro áudio ≈ ${firstAudioMs?.roundToInt() ?: "…"} ms\nPSS ${pss / 1024} MiB; pico amostrado ${peakPssKb / 1024} MiB\nFila ${queue.size}/2; faltas de áudio $underruns\n$currentText"
                }
            }
            main.postDelayed(this, 2000)
        }
    }

    private fun voiceName() = when (sid) { 42 -> "Dora (pf_dora)"; 44 -> "Santa (pm_santa)"; else -> "Alex (pm_alex)" }

    @Synchronized private fun event(type: String, vararg fields: Pair<String, Any?>) {
        val obj = JSONObject().put("event", type).put("session", sessionId)
            .put("wall_time_ms", System.currentTimeMillis()).put("monotonic_ns", System.nanoTime())
        fields.forEach { (key, value) -> obj.put(key, value ?: JSONObject.NULL) }
        sessionLog?.appendText(obj.toString() + "\n", Charsets.UTF_8)
        Log.i("VoxExperiment", obj.toString())
    }

    private fun setPlaybackState(state: Int) {
        media.setPlaybackState(PlaybackState.Builder().setActions(PlaybackState.ACTION_PLAY or PlaybackState.ACTION_PAUSE or PlaybackState.ACTION_STOP)
            .setState(state, PlaybackState.PLAYBACK_POSITION_UNKNOWN, playbackSpeed).build())
    }

    private fun foreground(text: String) {
        fun action(label: String, command: String) = Notification.Action.Builder(
            android.R.drawable.ic_media_pause, label,
            PendingIntent.getService(this, command.hashCode(), Intent(this, NarrationService::class.java).setAction(command),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)).build()
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val notification = Notification.Builder(this, "experiment").setSmallIcon(android.R.drawable.ic_media_play)
            .setContentTitle("VoxLibris · ensaio descartável").setContentText(text).setContentIntent(open)
            .addAction(action("Pausar", "pause")).addAction(action("Retomar", "resume")).addAction(action("Encerrar", "stop"))
            .setStyle(Notification.MediaStyle().setMediaSession(media.sessionToken).setShowActionsInCompactView(0, 1, 2))
            .setOngoing(live.get()).build()
        startForeground(9, notification)
    }

    override fun onDestroy() {
        stopSession("service_destroy")
        main.removeCallbacks(sample)
        unregisterReceiver(noisy); manager.unregisterAudioDeviceCallback(devices)
        manager.abandonAudioFocusRequest(focus)
        media.release()
        if (wake.isHeld) wake.release()
        control.execute {
            producer?.join(); consumer?.join()
            synchronized(engineLock) { engine?.release(); engine = null }
        }
        control.shutdown()
        super.onDestroy()
    }
}
