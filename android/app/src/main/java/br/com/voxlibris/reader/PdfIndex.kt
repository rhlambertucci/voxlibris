package br.com.voxlibris.reader

import java.io.File
import java.text.BreakIterator
import java.util.Locale
import kotlin.math.abs

data class PdfText(val text: String, val x: Double, val y: Double, val width: Double, val height: Double,
    val rotated: Boolean = false)
data class PdfPage(val number: Int, val width: Double, val height: Double, val items: List<PdfText>,
    val notes: List<String> = emptyList(), val failed: Boolean = false)
data class PdfChapter(val title: String, val page: Int)
data class PdfExtraction(val pages: List<PdfPage>, val chapters: List<PdfChapter> = emptyList())
enum class PdfProblem { NO_TEXT, EXTRACTION, ORDER }
data class PdfPageContent(val number: Int, val problems: Set<PdfProblem>)
data class PdfContent(val pages: List<PdfPageContent>, val chapters: List<PdfChapter>, val notes: Map<Int, List<String>>) {
    val narrationStopPage: Int? get() = pages.firstOrNull { it.problems.isNotEmpty() }?.number
}
fun interface PdfExtractor { suspend fun extract(file: File): PdfExtraction }

/** Indexes extracted pages without discarding gaps or claiming universal layout detection. */
class PdfIndex(private val extractor: PdfExtractor) : EpubReader {
    override suspend fun inspect(file: File): EpubContent {
        val extracted = extractor.extract(file)
        require(extracted.pages.isNotEmpty())
        // Deliberately narrow: identical short marginal items on every page (at least three),
        // or a complete sequence matching physical page numbers. Ambiguous furniture stays.
        val marginal = extracted.pages.flatMap { page -> page.items.filter { item ->
            item.text.trim().length in 1..80 && item.height <= 18 &&
                (item.y < page.height * 0.04 || item.y > page.height * 0.96)
        }.map { item -> Triple(item.text.trim(), (item.x / 2).toInt(), (item.y / 2).toInt()) to page.number } }
        val repeated = marginal.groupBy({ it.first }, { it.second }).filterValues {
            extracted.pages.size >= 3 && it.distinct().size == extracted.pages.size
        }.keys
        val numbered = extracted.pages.size >= 3 && extracted.pages.all { page -> page.items.any {
            it.y < page.height * 0.04 && it.text.trim() == page.number.toString()
        } }
        val cleaned = extracted.pages.map { page -> page.copy(items = page.items.filterNot { item ->
            Triple(item.text.trim(), (item.x / 2).toInt(), (item.y / 2).toInt()) in repeated ||
                (numbered && item.y < page.height * 0.04 && item.text.trim() == page.number.toString())
        }) }
        val pages = cleaned.map { page ->
            PdfPageContent(page.number, buildSet {
                if (page.failed) add(PdfProblem.EXTRACTION)
                if (page.items.none { it.text.isNotBlank() }) add(PdfProblem.NO_TEXT)
                if (page.items.any { it.rotated } || page.items.zipWithNext().any { (a, b) ->
                    b.y - a.y > maxOf(a.height, b.height) * 1.5 ||
                        (abs(a.y - b.y) < maxOf(a.height, b.height) * 0.5 && b.x - a.x - a.width > page.width * 0.15)
                }) add(PdfProblem.ORDER)
                if (page.items.any { '\uFFFD' in it.text || it.text.any { c -> c.isISOControl() && !c.isWhitespace() } }) add(PdfProblem.EXTRACTION)
            })
        }
        val sentences = cleaned.flatMap { page ->
            val items = page.items.filter { it.text.isNotBlank() }
            if (items.isEmpty()) listOf(ReadingSentence("pdf:${page.number}", 0, 0, "", "[Página sem texto extraível.]", 0, 0))
            else {
                val text = buildString {
                    items.forEachIndexed { index, item ->
                        val previous = items.getOrNull(index - 1)
                        if (previous != null && (abs(previous.y - item.y) > item.height * 0.5 ||
                                item.x - previous.x - previous.width > item.height * 0.18)) append(' ')
                        append(item.text)
                    }
                }.replace(Regex("\\s+"), " ").trim()
                val iterator = BreakIterator.getSentenceInstance(Locale.forLanguageTag("pt-BR")).apply { setText(text) }
                val result = mutableListOf<ReadingSentence>()
                var start = iterator.first()
                var end = iterator.next()
                while (end != BreakIterator.DONE) {
                    val sentence = text.substring(start, end).trim()
                    if (sentence.isNotEmpty()) result += ReadingSentence("pdf:${page.number}", 0, result.size, "", sentence, start, end)
                    start = end
                    end = iterator.next()
                }
                result
            }
        }
        return EpubContent(sentences, sentences.first().source,
            pdf = PdfContent(pages, extracted.chapters, extracted.pages.associate { it.number to it.notes }))
    }
}
