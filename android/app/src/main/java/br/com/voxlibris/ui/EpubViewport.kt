package br.com.voxlibris.ui

import br.com.voxlibris.reader.ReadingPoint
import br.com.voxlibris.reader.SilentSession
import org.json.JSONArray
import org.json.JSONObject
import org.readium.r2.navigator.epub.EpubNavigatorFragment
import org.readium.r2.shared.ExperimentalReadiumApi
import org.readium.r2.shared.publication.Locator
import org.readium.r2.shared.util.Url
import org.readium.r2.shared.util.mediatype.MediaType

internal fun ReadingPoint.readiumLocator(): Locator = Locator.fromJSON(runCatching { JSONObject(locator) }.getOrNull())
    ?: Locator(href = Url(source)!!, mediaType = MediaType.XHTML,
        locations = Locator.Locations(otherLocations = mapOf("cssSelector" to selector)))

/** Source offsets, rather than string search, disambiguate repeated sentences and inline nodes. */
@OptIn(ExperimentalReadiumApi::class)
internal object EpubViewport {
    suspend fun prepare(navigator: EpubNavigatorFragment) {
        // Presentation only: typed notes remain in the original EPUB and in Readium's link context.
        navigator.evaluateJavascript("""(function(){
            if (window.__voxNotesPrepared) return true;
            for (const element of document.querySelectorAll('*')) {
                const types = (element.getAttribute('epub:type') || '').split(/\s+/);
                if (types.some(type => ['footnote','endnote','rearnote'].includes(type)) ||
                    ['doc-footnote','doc-endnote'].includes(element.getAttribute('role'))) element.style.setProperty('display', 'none', 'important');
                if (types.includes('noteref')) {
                    const href = element.getAttribute('href') || '';
                    if (href.startsWith('#')) {
                        let id = href.substring(1); try { id = decodeURIComponent(id); } catch (_) {}
                        const target = document.getElementById(id);
                        if (target) target.style.setProperty('display', 'none', 'important');
                    }
                }
            }
            window.__voxNotesPrepared = true;
            return true;
        })()""")
    }

    private val rangeFunction = """
        function sourceRange(item) {
          const element = document.querySelector(item.css);
          if (!element) return null;
          const walker = document.createTreeWalker(element, NodeFilter.SHOW_TEXT);
          let node, count = 0, first = null, last = null;
          while ((node = walker.nextNode())) {
            const end = count + node.textContent.length;
            if (first === null && item.start < end) first = [node, Math.max(0, item.start-count)];
            if (item.end <= end) { last = [node, Math.max(0, item.end-count)]; break; }
            count = end;
          }
          if (!first || !last) return null;
          const range = document.createRange();
          range.setStart(first[0], first[1]); range.setEnd(last[0], last[1]);
          return range;
        }
    """.trimIndent()

    private fun item(point: ReadingPoint) = JSONObject().put("css", point.selector)
        .put("start", point.start).put("end", point.end).put("b", point.block).put("s", point.sentence)

    suspend fun restore(navigator: EpubNavigatorFragment, point: ReadingPoint) {
        navigator.evaluateJavascript("""(function(){ $rangeFunction
            const range = sourceRange(${item(point)}); if (!range) return false;
            const rect = range.getBoundingClientRect(); window.scrollBy(0, rect.top - 24); return true;
        })()""")
    }

    suspend fun clearHighlight(navigator: EpubNavigatorFragment) {
        navigator.evaluateJavascript("""(function(){
            if (CSS.highlights) CSS.highlights.delete('vox-sentence');
            window.__voxAudible = null;
            const overlay = document.getElementById('vox-sentence-overlay');
            if (overlay) overlay.remove();
        })()""")
    }

    suspend fun showSentence(navigator: EpubNavigatorFragment, point: ReadingPoint): Boolean =
        navigator.evaluateJavascript("""(function(){ $rangeFunction
            if (!decodeURIComponent(location.pathname).endsWith('/' + decodeURIComponent(${JSONObject.quote(point.source)}))) return false;
            const range = sourceRange(${item(point)}); if (!range) return false;
            const rect = range.getBoundingClientRect();
            if (rect.height <= 0) return false;
            if (rect.top < 24 || rect.bottom > innerHeight - 24) window.scrollBy(0, rect.top - 32);
            return true;
        })()""") == "true"

    suspend fun highlight(navigator: EpubNavigatorFragment, point: ReadingPoint, night: Boolean): Boolean {
        val background = if (night) "#6C4700" else "#FFD180"
        val blend = if (night) "screen" else "multiply"
        return navigator.evaluateJavascript("""(function(){ $rangeFunction
            if (!decodeURIComponent(location.pathname).endsWith('/' + decodeURIComponent(${JSONObject.quote(point.source)}))) return false;
            const range = sourceRange(${item(point)}); if (!range) return false;
            // Some Android WebViews expose CSS.highlights without painting it. Empty overlays
            // use the same source Range and leave all source text nodes/offsets untouched.
            if (CSS.highlights) CSS.highlights.set('vox-sentence', new Highlight(range));
            const rect = range.getBoundingClientRect();
            if (rect.top < 24 || rect.bottom > innerHeight - 24) window.scrollBy(0, rect.top - 32);
            window.__voxAudible = { item: ${item(point)}, color: '$background', blend: '$blend' };
            if (!window.__voxDrawHighlight) {
                window.__voxDrawHighlight = function() {
                    const current = window.__voxAudible;
                    if (!current) return;
                    const range = sourceRange(current.item); if (!range) return;
                    let overlay = document.getElementById('vox-sentence-overlay');
                    if (!overlay) { overlay = document.createElement('div'); overlay.id = 'vox-sentence-overlay'; document.body.appendChild(overlay); }
                    overlay.style.cssText = 'all:initial!important;display:block!important;position:fixed!important;inset:0!important;pointer-events:none!important;z-index:2147483646!important;mix-blend-mode:' + current.blend + '!important;';
                    overlay.replaceChildren();
                    const origin = overlay.getBoundingClientRect();
                    const seen = new Set();
                    for (const rect of range.getClientRects()) {
                        const key = [rect.left,rect.top,rect.width,rect.height].map(Math.round).join(',');
                        if (!rect.width || !rect.height || seen.has(key)) continue;
                        seen.add(key);
                        const mark = document.createElement('span');
                        mark.style.cssText = 'all:initial!important;display:block!important;position:absolute!important;pointer-events:none!important;background-color:' + current.color + '!important;left:' + (rect.left - origin.left) + 'px!important;top:' + (rect.top - origin.top) + 'px!important;width:' + rect.width + 'px!important;height:' + rect.height + 'px!important;';
                        overlay.appendChild(mark);
                    }
                };
                window.addEventListener('scroll', window.__voxDrawHighlight, {passive:true});
                window.addEventListener('resize', window.__voxDrawHighlight, {passive:true});
            }
            window.__voxDrawHighlight();
            return true;
        })()""") == "true"
    }

    suspend fun visible(navigator: EpubNavigatorFragment, session: SilentSession, locator: Locator): ReadingPoint? {
        val source = locator.href.toString().substringBefore('#')
        val sentences = session.content.sentences.filter { it.source == source }
        if (sentences.isEmpty()) return null
        val items = JSONArray(sentences.map { item(it.point()) })
        val result = navigator.evaluateJavascript("""(function(){ $rangeFunction
            const items = $items;
            for (const item of items) {
              const range = sourceRange(item); if (!range) continue;
              for (const rect of range.getClientRects()) {
                if (rect.width > 0 && rect.height > 0 && rect.bottom > 24 && rect.top < window.innerHeight && rect.right > 0 && rect.left < window.innerWidth)
                  return [item.b, item.s];
              }
            }
            return null;
        })()""") ?: return null
        if (!result.startsWith('[')) return null
        val found = JSONArray(result)
        val sentence = sentences.firstOrNull { it.block == found.getInt(0) && it.sentence == found.getInt(1) } ?: return null
        val precise = locator.copy(locations = locator.locations.copy(otherLocations = locator.locations.otherLocations +
            mapOf("cssSelector" to sentence.selector, "voxBlock" to sentence.block, "voxSentence" to sentence.sentence,
                "voxStart" to sentence.start, "voxEnd" to sentence.end)))
        return sentence.point(precise.toJSON().toString())
    }
}
