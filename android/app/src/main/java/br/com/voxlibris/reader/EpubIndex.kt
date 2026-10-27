package br.com.voxlibris.reader

import java.io.File
import java.io.ByteArrayOutputStream
import java.net.URI
import java.text.BreakIterator
import java.util.Locale
import java.util.IdentityHashMap
import java.util.zip.ZipFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import org.jsoup.nodes.Node
import org.jsoup.nodes.TextNode
import org.jsoup.nodes.DataNode
import org.jsoup.parser.Parser
import org.jsoup.select.NodeTraversor
import org.jsoup.select.NodeVisitor

/** Deterministic index of the original DOM, never a rewritten EPUB. All public use is via sessions. */
class EpubIndex : EpubReader {
    override suspend fun inspect(file: File): EpubContent = withContext(Dispatchers.IO) {
        ZipFile(file).use { zip ->
            var decoded = 0L
            fun bytes(path: String): ByteArray {
                val entry = zip.getEntry(URI(path).path) ?: error("Missing EPUB resource")
                require(entry.size in 0..8_000_000)
                decoded += entry.size
                require(decoded <= 64_000_000)
                return zip.getInputStream(entry).use { input ->
                    val output = ByteArrayOutputStream()
                    val buffer = ByteArray(16 * 1024)
                    while (true) {
                        val count = input.read(buffer)
                        if (count < 0) break
                        require(output.size() + count <= 8_000_000)
                        output.write(buffer, 0, count)
                    }
                    output.toByteArray()
                }
            }
            fun text(path: String) = bytes(path).toString(Charsets.UTF_8)
            fun xml(path: String) = bytes(path).inputStream().use { Jsoup.parse(it, null, "", Parser.xmlParser()) }
            fun html(path: String) = bytes(path).inputStream().use { Jsoup.parse(it, null, "") }
            require(zip.size() <= 10_000)
            val container = xml("META-INF/container.xml")
            val opf = container.selectFirst("rootfile")?.attr("full-path") ?: error("Missing package")
            val packageDocument = xml(opf)
            val manifest = packageDocument.select("manifest > item").associateBy { it.attr("id") }
            val readingOrder = packageDocument.select("spine > itemref").map { ref ->
                val item = manifest[ref.attr("idref")] ?: error("Missing spine item")
                require(item.attr("media-type") == "application/xhtml+xml")
                resolve(opf, item.attr("href"))
            }.distinct()
            require(readingOrder.isNotEmpty())
            var narrativeLink: String? = packageDocument.select("guide > reference")
                .firstOrNull { it.attr("type") == "text" }?.let { resolve(opf, it.attr("href")) }
            val navigation = manifest.values.firstOrNull { "nav" in it.attr("properties").split(' ') }
            val chapterLinks = mutableListOf<Pair<String, String>>()
            if (navigation != null) {
                val navPath = resolve(opf, navigation.attr("href"))
                val nav = html(navPath)
                nav.select("a").firstOrNull { it.hasType("bodymatter") }?.let {
                    narrativeLink = resolve(navPath, it.attr("href"))
                }
                nav.select("nav").firstOrNull { it.hasType("toc") }?.select("a[href]")?.forEach { link ->
                    runCatching { resolve(navPath, link.attr("href")) }.getOrNull()?.let { href ->
                        chapterLinks += href to link.text()
                    }
                }
            }
            if (chapterLinks.isEmpty()) {
                val ncx = manifest.values.firstOrNull { it.attr("media-type") == "application/x-dtbncx+xml" }
                if (ncx != null) {
                    val path = resolve(opf, ncx.attr("href"))
                    for (point in xml(path).select("navPoint")) {
                        val href = point.selectFirst("content")?.attr("src") ?: continue
                        runCatching { resolve(path, href) }.getOrNull()?.let { target ->
                            chapterLinks += target to point.selectFirst("navLabel > text")?.text().orEmpty()
                        }
                    }
                }
            }
            val documents = readingOrder.associateWith { path -> html(path).also(::validateMarkup) }
            manifest.values.filter { it.attr("media-type") == "application/xhtml+xml" }
                .map { resolve(opf, it.attr("href")) }.filter { it !in documents }.forEach { validateMarkup(html(it)) }
            // Reject remote stylesheets/resources without ever fetching them.
            manifest.values.filter { it.attr("media-type") == "text/css" }.forEach {
                require(!Regex("(?i)(https?:|//)").containsMatchIn(text(resolve(opf, it.attr("href")))))
            }
            val all = mutableListOf<ReadingSentence>()
            val chapterStarts = sortedMapOf<Int, String>()
            var narrativeBlock: Int? = null
            val narrativeSource = narrativeLink?.substringBefore('#')?.takeIf { it in readingOrder }
                ?: documents.entries.firstOrNull { (_, dom) -> dom.allElements.any { it.hasType("bodymatter") } }?.key
                ?: readingOrder.firstOrNull { path ->
                    val dom = documents.getValue(path)
                    val title = dom.selectFirst("h1, h2, title")?.text().orEmpty().lowercase(Locale.ROOT)
                    !Regex("^(créditos|copyright|sumário|índice|contents|title|capa|cover|dedicatória|ficha)").containsMatchIn(title) &&
                        dom.select("p").any { it.text().isNotBlank() }
                } ?: readingOrder.first()
            for ((path, dom) in documents) {
                val sourceStart = all.size
                val sentenceEnds = mutableListOf<Pair<Int, Int>>()
                val noteTargets = dom.select("a").filter { it.hasType("noteref") || it.attr("role") == "doc-noteref" }
                    .mapNotNull { it.attr("href").takeIf { href -> href.startsWith('#') }?.removePrefix("#") }.toSet()
                val indexed = textRuns(dom.body(), noteTargets)
                val target = narrativeLink?.let { URI(it).fragment }?.takeIf { path == narrativeSource && it.isNotBlank() }
                    ?.let(dom::getElementById)
                    ?: dom.allElements.firstOrNull { path == narrativeSource && it.hasType("bodymatter") }
                val targetStart = target?.let { indexed.starts[it] }
                val targetEnd = target?.let { indexed.ends[it] }
                for ((block, run) in indexed.runs.withIndex()) {
                    if (targetStart != null && targetEnd != null && narrativeBlock == null &&
                        run.globalStart < targetEnd && run.globalStart + run.text.length > targetStart)
                        narrativeBlock = block
                    val raw = run.text.toString()
                    val boundaries = BreakIterator.getSentenceInstance(Locale.forLanguageTag("pt-BR")).apply { setText(raw) }
                    var start = boundaries.first()
                    var end = boundaries.next()
                    var sentence = 0
                    while (end != BreakIterator.DONE) {
                        val segment = raw.substring(start, end)
                        val leading = segment.indexOfFirst { !it.isWhitespace() && it != '\u00a0' }
                        val trailing = segment.indexOfLast { !it.isWhitespace() && it != '\u00a0' }
                        if (leading >= 0) {
                            sentenceEnds += all.size to (run.globalStart + start + trailing + 1)
                            all += ReadingSentence(path, block, sentence++, selector(run.owner),
                                segment.trim().replace(Regex("[\\s\u00a0]+"), " "), run.start + start + leading, run.start + start + trailing + 1)
                        }
                        start = end
                        end = boundaries.next()
                    }
                }
                if (all.size > sourceStart) chapterStarts[sourceStart] = dom.selectFirst("h1, h2, title")?.text().orEmpty()
                for ((href, title) in chapterLinks.filter { it.first.substringBefore('#') == path }) {
                    val anchor = URI(href).fragment
                    val offset = if (anchor.isNullOrEmpty()) 0 else dom.getElementById(anchor)?.let { indexed.starts[it] } ?: continue
                    sentenceEnds.firstOrNull { it.second > offset }?.let { chapterStarts[it.first] = title }
                }
            }
            require(all.any { it.source == narrativeSource })
            val starts = chapterStarts.keys.toList()
            val chapters = starts.mapIndexed { index, start ->
                ReadingChapter(chapterStarts.getValue(start), start, starts.getOrNull(index + 1) ?: all.size)
            }
            EpubContent(all, narrativeSource, narrativeBlock, chapters = chapters)
        }
    }

    private fun resolve(base: String, href: String): String {
        val uri = URI(base).resolve(href.replace(" ", "%20")).normalize()
        require(!uri.isAbsolute && uri.authority == null && !uri.path.startsWith('/') && !uri.path.startsWith("../"))
        return uri.toASCIIString()
    }

    private fun Element.hasType(type: String) = type in attr("epub:type").split(' ')
    private fun Element.isNote() = attr("epub:type").split(' ').any { it in setOf("footnote", "endnote", "rearnote") } ||
        attr("role") in setOf("doc-footnote", "doc-endnote")

    // Element is Iterable<Element>; adding it directly also appends its descendants.
    private fun selector(element: Element): String = (element.parents().reversed() + listOf(element))
        .filter { it.tagName() != "#root" }.joinToString(" > ") { current ->
            "${current.tagName()}:nth-of-type(${current.previousElementSiblings().count { it.tagName() == current.tagName() } + 1})"
        }

    private data class TextRun(val owner: Element, val start: Int, val globalStart: Int, val text: StringBuilder)
    private data class SourceRuns(val runs: List<TextRun>, val starts: Map<Element, Int>, val ends: Map<Element, Int>)

    /** Assign each text node to its nearest block, splitting parent text around nested blocks. */
    private fun textRuns(body: Element, noteTargets: Set<String>): SourceRuns {
        val starts = IdentityHashMap<Element, Int>()
        val ends = IdentityHashMap<Element, Int>()
        val runs = mutableListOf<TextRun>()
        val blocks = setOf("body", "section", "article", "div", "p", "h1", "h2", "h3", "h4", "h5", "h6",
            "li", "blockquote", "pre", "td", "th", "dd", "dt", "figcaption")
        var cursor = 0
        var previous: TextRun? = null
        NodeTraversor.traverse(object : NodeVisitor {
            override fun head(node: Node, depth: Int) {
                if (node is Element) {
                    starts[node] = cursor
                    if (node.tagName() == "br") previous = null
                }
                if (node is DataNode) cursor += node.wholeData.length
                if (node !is TextNode) return
                val global = cursor
                val text = node.wholeText
                cursor += text.length
                val parent = node.parentNode() as? Element ?: return
                val ancestors = listOf(parent) + parent.parents()
                if (ancestors.any { it.isNote() || it.id() in noteTargets || it.tagName() == "nav" }) { previous = null; return }
                val owner = ancestors.firstOrNull { it.tagName() in blocks } ?: body
                val offset = global - starts.getValue(owner)
                val normalized = if (ancestors.any { it.hasType("noteref") || it.attr("role") == "doc-noteref" }) " ".repeat(text.length) else text
                val last = previous
                if (last != null && last.owner === owner && last.start + last.text.length == offset) last.text.append(normalized)
                else TextRun(owner, offset, global, StringBuilder(normalized)).also { runs += it; previous = it }
            }
            override fun tail(node: Node, depth: Int) { if (node is Element) ends[node] = cursor }
        }, body)
        return SourceRuns(runs.filter { it.text.isNotBlank() }, starts, ends)
    }

    private fun validateMarkup(dom: Element) {
        require(dom.select("script, iframe, object, embed, base, audio, video").isEmpty())
        for (element in dom.allElements) for (attribute in element.attributes()) {
            require(!attribute.key.startsWith("on", ignoreCase = true))
            val reference = attribute.key == "href" || attribute.key.endsWith(":href")
            if (reference) require(!Regex("(?i)^(javascript:|vbscript:|data:)").containsMatchIn(attribute.value.trim()))
            if (attribute.key in setOf("src", "srcset", "poster", "data") || (reference && element.tagName() != "a"))
                require(!Regex("(?i)^([a-z][a-z0-9+.-]*:|//)").containsMatchIn(attribute.value.trim()))
            if (attribute.key == "style") require(!Regex("(?i)(https?:|//)").containsMatchIn(attribute.value))
        }
        require(dom.select("style").none { Regex("(?i)(https?:|//)").containsMatchIn(it.data()) })
    }
}
