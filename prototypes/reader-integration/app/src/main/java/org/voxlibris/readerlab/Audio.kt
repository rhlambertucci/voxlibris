package org.voxlibris.readerlab

import android.content.Context
import android.media.*
import com.k2fsa.sherpa.onnx.*
import org.json.JSONObject
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.*

/** Only this prototype's scratch cache; never a production cache contract. */
data class Segment(val sentence: Int, val file: File, val durationMs: Long, val startMs: Long,
                   val inputHash: String, val fileHash: String) {
    fun json() = JSONObject().put("sentence", sentence).put("file", file.name).put("duration_ms", durationMs)
        .put("base_start_ms", startMs).put("input_sha256", inputHash).put("opus_sha256", fileHash)
}

class AudioLab(private val context: Context, private val event: (String, JSONObject) -> Unit) {
    private val expected = JSONObject(context.assets.open("inputs.json").bufferedReader().use { it.readText() }).getJSONObject("tts_inputs")
    val identity = "sherpa1.13.8/kokoro-fp32/pm_alex43/pt-br/speed1.0/rms-23/opus32000/v1/" + sha(expected.toString().toByteArray())
    private val root get() = File(context.filesDir, "audio").apply { mkdirs() }

    fun cached(book: Book): List<Segment> {
        val dir = File(root, book.hash)
        val manifest = File(dir, "segments.json")
        if (!manifest.exists()) return emptyList()
        return runCatching {
            val json = JSONObject(manifest.readText())
            check(json.getString("engine_identity") == identity)
            check(json.getString("file_sha256") == book.hash)
            val a = json.getJSONArray("segments")
            (0 until a.length()).map { index ->
                val j = a.getJSONObject(index); val file = File(dir, j.getString("file"))
                val sentence = book.sentences[j.getInt("sentence")]
                check(j.getString("input_sha256") == inputHash(book, sentence))
                check(file.exists() && sha(file.readBytes()) == j.getString("opus_sha256"))
                Segment(sentence.id, file, j.getLong("duration_ms"), j.getLong("base_start_ms"),
                    j.getString("input_sha256"), j.getString("opus_sha256"))
            }
        }.getOrElse { event("cache_invalid", JSONObject().put("error", it.toString())); emptyList() }
    }

    private fun inputHash(book: Book, sentence: Sentence) = sha((book.hash + ":" + sentence.json() + ":" + identity).toByteArray())

    fun compact(book: Book, segments: List<Segment>): List<Segment> {
        var start=0L
        val output=segments.map { segment ->
            val original=File(segment.file.parentFile,"s${segment.sentence}.ogg")
            val target=File(segment.file.parentFile,"s${segment.sentence}.compact.ogg")
            compactOgg(original,target)
            val reader=MediaMetadataRetriever()
            val duration=try { reader.setDataSource(target.path); reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)!!.toLong() } finally { reader.release() }
            val result=segment.copy(file=target,durationMs=duration,startMs=start,fileHash=sha(target.readBytes())); start+=duration
            event("ogg_repaged",result.json().put("original_bytes",original.length()).put("compact_bytes",target.length()))
            result
        }
        val manifest=JSONObject().put("engine_identity",identity).put("model_inputs",expected).put("file_sha256",book.hash)
            .put("container","ogg-repaged-discardable-v1").put("canonical_speed",1.0)
            .put("segments",jsonArray(output.map { it.json().put("source",book.sentences[it.sentence].json()) }))
        File(File(root,book.hash),"segments.json").writeText(manifest.toString(2))
        return output
    }

    /** Lossless packaging experiment: same Opus packets, Android WebM muxer instead of Ogg pages. */
    fun remux(book: Book, segments: List<Segment>): List<Segment> {
        var start=0L
        val output=segments.map { original ->
            val target=File(original.file.parentFile,original.file.nameWithoutExtension+".webm")
            val extractor=MediaExtractor(); extractor.setDataSource(original.file.path); extractor.selectTrack(0)
            val muxer=MediaMuxer(target.path,MediaMuxer.OutputFormat.MUXER_OUTPUT_WEBM)
            try {
                val format=extractor.getTrackFormat(0); check(format.getString(MediaFormat.KEY_MIME)==MediaFormat.MIMETYPE_AUDIO_OPUS)
                val track=muxer.addTrack(format); muxer.start()
                val buffer=ByteBuffer.allocate(64*1024); val info=MediaCodec.BufferInfo()
                while(true) {
                    buffer.clear(); val size=extractor.readSampleData(buffer,0); if(size<0) break
                    info.set(0,size,extractor.sampleTime,extractor.sampleFlags)
                    muxer.writeSampleData(track,buffer,info); extractor.advance()
                }
                muxer.stop()
            } finally { extractor.release(); muxer.release() }
            val reader=MediaMetadataRetriever()
            val duration=try { reader.setDataSource(target.path); reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)!!.toLong() } finally { reader.release() }
            val result=original.copy(file=target,durationMs=duration,startMs=start,fileHash=sha(target.readBytes())); start+=duration
            event("container_comparison",result.json().put("ogg_bytes",original.file.length()).put("webm_bytes",target.length())
                .put("ogg_duration_ms",original.durationMs).put("same_opus_packets",true))
            result
        }
        val manifest=JSONObject().put("engine_identity",identity).put("file_sha256",book.hash).put("container","webm")
            .put("canonical_speed",1.0).put("segments",jsonArray(output.map { it.json().put("source",book.sentences[it.sentence].json()) }))
        File(File(root,book.hash),"segments.json").writeText(manifest.toString(2))
        return output
    }

    fun prepare(book: Book, selected: List<Sentence>, update: (String) -> Unit): List<Segment> {
        check(selected.isNotEmpty()) { "Nenhuma sentença narrável nesta seleção." }
        val dir = File(root, book.hash).apply { mkdirs() }
        val model = File(context.getExternalFilesDir(null), "kokoro")
        check(File(model, "model.onnx").exists()) { "Recursos de voz ausentes. Execute lab.py install." }
        val manifest = File(dir, "segments.json")
        val modelHash = File(model, "model.onnx").inputStream().use { input ->
            val digest = java.security.MessageDigest.getInstance("SHA-256")
            val buffer = ByteArray(1024*1024); var count = input.read(buffer)
            while (count >= 0) { digest.update(buffer, 0, count); count = input.read(buffer) }
            digest.digest().joinToString("") { "%02x".format(it) }
        }
        check(modelHash == expected.getString("model.onnx")) { "Modelo diferente do manifesto do ensaio." }
        for (name in listOf("voices.bin", "tokens.txt")) check(sha(File(model,name).readBytes())==expected.getString(name)) { "Insumo diferente: $name" }
        val engine = OfflineTts(config = OfflineTtsConfig(
            model = OfflineTtsModelConfig(kokoro = OfflineTtsKokoroModelConfig(
                model = File(model,"model.onnx").path, voices = File(model,"voices.bin").path,
                tokens = File(model,"tokens.txt").path, dataDir = File(model,"espeak-ng-data").path,
                lang = "pt-br"), numThreads = 4, provider = "cpu"), maxNumSentences = 1, silenceScale = 1f))
        val output = mutableListOf<Segment>(); var start = 0L
        event("engine_loaded", JSONObject().put("model_sha256", modelHash).put("identity", identity))
        try {
            selected.forEachIndexed { i, sentence ->
                update("Preparando ${i+1}/${selected.size} · ${sentence.text.take(55)}")
                val before = System.nanoTime()
                val result = engine.generate(text = sentence.text, sid = 43, speed = 1f)
                check(result.samples.isNotEmpty()) { "Síntese vazia." }
                val file = File(dir, "s${sentence.id}.ogg")
                encode(result.samples, result.sampleRate, file)
                val retriever = MediaMetadataRetriever()
                val duration = try {
                    retriever.setDataSource(file.path)
                    retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLong()
                        ?: error("Duração ausente no Opus.")
                } finally { retriever.release() }
                val segment = Segment(sentence.id, file, duration, start, inputHash(book, sentence), sha(file.readBytes()))
                output.add(segment); start += duration
                val data = JSONObject().put("engine_identity", identity).put("model_sha256", modelHash)
                    .put("file_sha256", book.hash).put("sample_rate", result.sampleRate).put("canonical_speed", 1.0)
                    .put("segments", jsonArray(output.map { it.json().put("source", book.sentences[it.sentence].json()) }))
                val temp = File(dir, "segments.partial"); temp.writeText(data.toString(2)); check(temp.renameTo(manifest))
                event("segment_prepared", segment.json().put("wall_ms", (System.nanoTime()-before)/1e6)
                    .put("samples", result.samples.size).put("sample_rate", result.sampleRate))
            }
        } finally { engine.release(); event("engine_released", JSONObject()) }
        return compact(book,output)
    }

    /** Android's real Opus encoder and Ogg muxer; samples and timestamps stay at base speed. */
    private fun encode(samples: FloatArray, rate: Int, file: File) {
        check(android.os.Build.VERSION.SDK_INT >= 29) { "Este codificador do ensaio exige API 29." }
        val rms = sqrt(samples.fold(0.0) { sum, v -> sum + v*v } / samples.size).coerceAtLeast(1e-9)
        val peak = samples.maxOf { abs(it) }.toDouble().coerceAtLeast(1e-9)
        val gain = min(10.0.pow(-23.0/20)/rms, 10.0.pow(-1.0/20)/peak)
        val pcm = ByteBuffer.allocate(samples.size * 2).order(ByteOrder.LITTLE_ENDIAN)
        samples.forEach { pcm.putShort((it * gain * 32767).roundToInt().coerceIn(-32768,32767).toShort()) }
        pcm.flip()
        val codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_OPUS)
        val format = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_OPUS, rate, 1)
        format.setInteger(MediaFormat.KEY_BIT_RATE, 32000)
        val muxer = MediaMuxer(file.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_OGG)
        var started = false; var track = -1
        try {
            codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE); codec.start()
            val info = MediaCodec.BufferInfo(); var inputDone = false; var outputDone = false; var bytes = 0
            while (!outputDone) {
                if (!inputDone) {
                    val id = codec.dequeueInputBuffer(10000)
                    if (id >= 0) {
                        val buffer = codec.getInputBuffer(id)!!; buffer.clear()
                        val count = min(buffer.remaining(), pcm.remaining()) / 2 * 2
                        if (count > 0) {
                            val slice = pcm.slice(); slice.limit(count); buffer.put(slice); pcm.position(pcm.position()+count)
                            codec.queueInputBuffer(id, 0, count, bytes / 2L * 1_000_000 / rate, 0); bytes += count
                        } else {
                            codec.queueInputBuffer(id, 0, 0, bytes / 2L * 1_000_000 / rate, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        }
                    }
                }
                val id = codec.dequeueOutputBuffer(info, 10000)
                if (id == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    track = muxer.addTrack(codec.outputFormat); muxer.start(); started = true
                } else if (id >= 0) {
                    if (info.size > 0 && info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0) {
                        check(started); val buffer = codec.getOutputBuffer(id)!!
                        buffer.position(info.offset); buffer.limit(info.offset+info.size); muxer.writeSampleData(track, buffer, info)
                    }
                    outputDone = info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0
                    codec.releaseOutputBuffer(id, false)
                }
            }
        } finally { codec.stop(); codec.release(); if (started) muxer.stop(); muxer.release() }
    }
}
