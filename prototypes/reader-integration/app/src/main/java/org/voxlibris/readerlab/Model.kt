@file:OptIn(org.readium.r2.shared.ExperimentalReadiumApi::class)
package org.voxlibris.readerlab

import org.json.JSONArray
import org.json.JSONObject
import org.readium.r2.shared.publication.Locator
import java.io.File
import java.security.MessageDigest

fun sha(bytes: ByteArray) = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
fun jsonArray(values: Iterable<Any?>) = JSONArray().apply { values.forEach { put(it) } }

/** Offsets are UTF-16, end-exclusive. The source file is immutable, identified by hash. */
data class Block(val id: Int, val raw: String, val locator: Locator?, val page: Int = 0,
                 val items: JSONArray = JSONArray(), val narrated: Boolean = true,
                 val label: String = "", val warning: String = "") {
    val normalized: String
    val sourceOffsets: List<Int>
    init {
        val text = StringBuilder(); val offsets = mutableListOf<Int>()
        raw.forEachIndexed { index, ch ->
            if (ch.isWhitespace() || ch == '\u00a0') {
                if (text.isNotEmpty() && text.last() != ' ') { text.append(' '); offsets.add(index) }
            } else { text.append(ch); offsets.add(index) }
        }
        if (text.endsWith(" ")) { text.deleteCharAt(text.lastIndex); offsets.removeAt(offsets.lastIndex) }
        normalized = text.toString(); sourceOffsets = offsets
    }
    fun json() = JSONObject().put("id", id).put("raw", raw).put("normalized", normalized)
        .put("normalized_to_source_utf16", jsonArray(sourceOffsets)).put("locator", locator?.toJSON())
        .put("page", page).put("items", items).put("narrated", narrated).put("label", label).put("warning", warning)
}

data class Sentence(val id: Int, val block: Block, val start: Int, val end: Int) {
    val text get() = block.normalized.substring(start, end)
    val rawStart get() = block.sourceOffsets[start]
    val rawEnd get() = block.sourceOffsets[end - 1] + 1
    val sourceText get() = block.raw.substring(rawStart, rawEnd)
    val locator: Locator? get() = block.locator?.let { base ->
        base.copy(text = Locator.Text(
            before = ((base.text.before ?: "") + block.raw.substring(0, rawStart)).takeLast(120),
            highlight = sourceText,
            after = (block.raw.substring(rawEnd) + (base.text.after ?: "")).take(120)))
    }
    fun json() = JSONObject().put("id", id).put("block_id", block.id).put("text", text)
        .put("normalized_start_utf16", start).put("normalized_end_utf16", end)
        .put("source_start_utf16", rawStart).put("source_end_utf16", rawEnd)
        .put("source_text", sourceText).put("locator", locator?.toJSON()).put("page", block.page)
}

/** Small explicit rule for this experiment, not a general Portuguese linguistic segmenter. */
fun sentences(blocks: List<Block>): List<Sentence> {
    val output = mutableListOf<Sentence>()
    val abbreviations = setOf("sr", "sra", "srta", "dr", "dra", "prof", "profa", "etc", "p", "ex", "av", "d")
    blocks.forEach { block ->
        val text = block.normalized
        var start = 0; var i = 0
        while (i < text.length) {
            val ch = text[i]
            var boundary = ch in ".!?…"
            if (ch == '.') {
                val word = text.substring(0, i).takeLastWhile { it.isLetter() }.lowercase()
                if (word in abbreviations || word.length == 1 ||
                    (i > 0 && i + 1 < text.length && text[i-1].isDigit() && text[i+1].isDigit())) boundary = false
            }
            if (boundary) {
                var end = i + 1
                while (end < text.length && text[end] in "\"'”’!?…") end++
                if (end == text.length || text[end].isWhitespace()) {
                    if (end > start) output.add(Sentence(output.size, block, start, end))
                    start = end
                    while (start < text.length && text[start].isWhitespace()) start++
                    i = start - 1
                }
            }
            i++
        }
        if (start < text.length) output.add(Sentence(output.size, block, start, text.length))
    }
    return output
}

data class Book(val name: String, val hash: String, val blocks: List<Block>, val sentences: List<Sentence>) {
    fun json() = JSONObject().put("schema", "reader-lab-v1").put("file", name).put("file_sha256", hash)
        .put("pipeline", "Readium3.1.2-or-PDFjs6.4.299/whitespace-map-v1/sentence-v1/UTF16")
        .put("blocks", jsonArray(blocks.map { it.json() })).put("sentences", jsonArray(sentences.map { it.json() }))
}

/** Sole point: text anchor plus offset in that anchor's canonical media segment. */
data class ReadingPoint(val fileHash: String, val sentence: Int?, val locator: Locator?, val offsetMs: Long = 0) {
    fun json() = JSONObject().put("file_sha256", fileHash).put("sentence", sentence ?: JSONObject.NULL)
        .put("locator", locator?.toJSON()).put("segment_offset_ms", offsetMs)
    companion object {
        fun read(file: File, hash: String): ReadingPoint? = runCatching {
            val j = JSONObject(file.readText()); check(j.getString("file_sha256") == hash)
            ReadingPoint(hash, if (j.isNull("sentence")) null else j.getInt("sentence"),
                Locator.fromJSON(j.optJSONObject("locator")), j.optLong("segment_offset_ms"))
        }.getOrNull()
    }
}
