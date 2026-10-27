package br.com.voxlibris.data

import android.annotation.SuppressLint
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import br.com.voxlibris.reader.*
import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** Isolated extractor: only packaged scripts and this import's bytes can be requested. */
class AndroidPdfExtractor(context: Context) : PdfExtractor {
    private val context = context.applicationContext

    @SuppressLint("SetJavaScriptEnabled", "JavascriptInterface")
    override suspend fun extract(file: File): PdfExtraction = withContext(Dispatchers.Main) {
        require(file.length() in 1..100_000_000)
        val view = WebView(context)
        val main = Handler(Looper.getMainLooper())
        try {
            val json = withTimeoutOrNull(120_000) {
                suspendCancellableCoroutine<String> { continuation ->
                    fun fail() { if (continuation.isActive) continuation.resumeWithException(IOException("PDF extraction failed")) }
                    view.settings.apply {
                        javaScriptEnabled = true
                        allowFileAccess = false
                        allowContentAccess = false
                        blockNetworkLoads = true
                        javaScriptCanOpenWindowsAutomatically = false
                    }
                    view.addJavascriptInterface(object {
                        @JavascriptInterface fun complete(value: String) {
                            main.post {
                                if (value.length > 16_000_000) fail()
                                else if (continuation.isActive) continuation.resume(value)
                            }
                        }
                        @JavascriptInterface fun failed() { main.post { fail() } }
                    }, "NativePdf")
                    view.webViewClient = object : WebViewClient() {
                        override fun onReceivedError(view: WebView, request: WebResourceRequest, error: android.webkit.WebResourceError) {
                            fail()
                        }
                        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest) = true
                        override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse {
                            val uri = request.url
                            val path = uri.path.orEmpty().removePrefix("/")
                            if (uri.scheme == "https" && uri.host == "pdf.voxlibris.invalid" && request.method == "GET") {
                                if (path == "document") return WebResourceResponse("application/pdf", null, file.inputStream())
                                if (path in setOf("extract.html", "pdf.mjs", "pdf.worker.mjs") ||
                                    Regex("(?:cmaps|standard_fonts|wasm)/[A-Za-z0-9_.-]+").matches(path)) {
                                    try {
                                        val mime = when {
                                            path.endsWith(".html") -> "text/html"
                                            path.endsWith(".mjs") -> "text/javascript"
                                            path.endsWith(".wasm") -> "application/wasm"
                                            else -> "application/octet-stream"
                                        }
                                        return WebResourceResponse(mime, if (mime.startsWith("text/")) "utf-8" else null,
                                            context.assets.open("pdfjs/$path"))
                                    } catch (_: IOException) { /* Missing packaged resource is refused. */ }
                                }
                            }
                            return WebResourceResponse("text/plain", "utf-8", 403, "Offline", emptyMap(), ByteArrayInputStream(byteArrayOf()))
                        }
                        override fun onRenderProcessGone(view: WebView, detail: android.webkit.RenderProcessGoneDetail): Boolean {
                            fail()
                            return true
                        }
                    }
                    view.loadUrl("https://pdf.voxlibris.invalid/extract.html")
                }
            } ?: throw IOException("PDF extraction timed out")
            withContext(Dispatchers.Default) { decode(json) }
        } finally {
            view.stopLoading()
            view.removeJavascriptInterface("NativePdf")
            view.destroy()
        }
    }

    private fun decode(json: String): PdfExtraction {
        val root = JSONObject(json)
        val pages = root.getJSONArray("pages")
        require(pages.length() in 1..2000)
        return PdfExtraction((0 until pages.length()).map { index ->
            val page = pages.getJSONObject(index)
            require(page.getInt("number") == index + 1)
            val items = page.getJSONArray("items")
            val notes = page.getJSONArray("notes")
            PdfPage(index + 1, page.getDouble("width"), page.getDouble("height"),
                (0 until items.length()).map { i -> items.getJSONObject(i).let {
                    PdfText(it.getString("text"), it.getDouble("x"), it.getDouble("y"), it.getDouble("width"),
                        it.getDouble("height"), it.getBoolean("rotated"))
                } }, (0 until notes.length()).map { notes.getString(it) }, page.optBoolean("failed"))
        }, root.getJSONArray("chapters").let { chapters ->
            (0 until chapters.length()).map { i -> chapters.getJSONObject(i).let { PdfChapter(it.getString("title"), it.getInt("page")) } }
        })
    }
}
