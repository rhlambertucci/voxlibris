package br.com.voxlibris.reader

import java.io.File
import java.io.ByteArrayOutputStream
import java.net.URI
import java.text.BreakIterator
import java.util.Locale
import java.util.zip.ZipFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import org.jsoup.nodes.Node
import org.jsoup.nodes.TextNode
import org.jsoup.parser.Parser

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
            if (navigation != null) {
                val navPath = resolve(opf, navigation.attr("href"))
                val nav = html(navPath)
                nav.select("a").firstOrNull { it.hasType("bodymatter") }?.let {
                    narrativeLink = resolve(navPath, it.attr("href"))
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
            var narrativeBlock: Int? = null
            val narrativeSource = narrativeLink?.substringBefore('#')?.takeIf { it in readingOrder }
                ?: documents.entries.firstOrNull { (_, dom) -> dom.select("body, section").any { it.hasType("bodymatter") } }?.key
                ?: readingOrder.firstOrNull { path ->
                    val dom = documents.getValue(path)
                    val title = dom.selectFirst("h1, h2, title")?.text().orEmpty().lowercase(Locale.ROOT)
                    !Regex("^(créditos|copyright|sumário|índice|contents|title|capa|cover|dedicatória|ficha)").containsMatchIn(title) &&
                        dom.select("p").any { it.text().isNotBlank() }
                } ?: readingOrder.first()
            for ((path, dom) in documents) {
                val noteTargets = dom.select("a").filter { it.hasType("noteref") || it.attr("role") == "doc-noteref" }
                    .mapNotNull { it.attr("href").takeIf { href -> href.startsWith('#') }?.removePrefix("#") }.toSet()
                val blocks = dom.select("body p, body h1, body h2, body h3, body h4, body h5, body h6, body li, body blockquote, body div")
                    .filter { element -> element.select("p, h1, h2, h3, h4, h5, h6, li, blockquote, div").none { it !== element } }
                val target = narrativeLink?.substringAfter('#', "")?.takeIf { path == narrativeSource && it.isNotBlank() }
                    ?.let(dom::getElementById)
                for ((block, element) in blocks.withIndex()) {
                    if ((element.parents() + element).any { it.isNote() || it.id() in noteTargets || it.tagName() == "nav" }) continue
                    if (target != null && narrativeBlock == null && (element === target || target in element.parents() || element in target.parents()))
                        narrativeBlock = block
                    val raw = sourceText(element)
                    val boundaries = BreakIterator.getSentenceInstance(Locale.forLanguageTag("pt-BR")).apply { setText(raw) }
                    var start = boundaries.first()
                    var end = boundaries.next()
                    var sentence = 0
                    while (end != BreakIterator.DONE) {
                        val segment = raw.substring(start, end)
                        val leading = segment.indexOfFirst { !it.isWhitespace() && it != '\u00a0' }
                        val trailing = segment.indexOfLast { !it.isWhitespace() && it != '\u00a0' }
                        if (leading >= 0) all += ReadingSentence(path, block, sentence++, selector(element),
                            segment.trim().replace(Regex("[\\s\u00a0]+"), " "), start + leading, start + trailing + 1)
                        start = end
                        end = boundaries.next()
                    }
                }
            }
            require(all.any { it.source == narrativeSource })
            EpubContent(all, narrativeSource, narrativeBlock)
        }
    }

    private fun resolve(base: String, href: String): String {
        val uri = URI(base).resolve(href).normalize()
        require(!uri.isAbsolute && uri.authority == null && !uri.path.startsWith('/') && !uri.path.startsWith("../"))
        return uri.toASCIIString()
    }

    private fun Element.hasType(type: String) = type in attr("epub:type").split(' ')
    private fun Element.isNote() = attr("epub:type").split(' ').any { it in setOf("footnote", "endnote", "rearnote") } ||
        attr("role") in setOf("doc-footnote", "doc-endnote")

    private fun selector(element: Element): String = (element.parents().reversed() + element)
        .filter { it.tagName() != "#root" }.joinToString(" > ") { current ->
            "${current.tagName()}:nth-of-type(${current.previousElementSiblings().count { it.tagName() == current.tagName() } + 1})"
        }

    private fun sourceText(node: Node): String = when (node) {
        is TextNode -> node.wholeText
        is Element -> node.childNodes().joinToString("") { child ->
            val text = sourceText(child)
            if (node.hasType("noteref") || node.attr("role") == "doc-noteref") " ".repeat(text.length) else text
        }
        else -> ""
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
