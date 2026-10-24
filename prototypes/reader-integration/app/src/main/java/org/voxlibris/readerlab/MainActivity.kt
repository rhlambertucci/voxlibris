@file:OptIn(org.readium.r2.shared.ExperimentalReadiumApi::class, androidx.media3.common.util.UnstableApi::class)
package org.voxlibris.readerlab

import android.content.Intent
import android.os.*
import android.webkit.*
import android.view.View
import android.view.MotionEvent
import android.view.WindowManager
import android.graphics.Rect
import androidx.activity.compose.setContent
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.*
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.boundsInWindow
import androidx.fragment.app.FragmentContainerView
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.Lifecycle
import androidx.core.view.WindowCompat
import androidx.media3.common.*
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.webkit.WebViewAssetLoader
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.drop
import org.json.JSONArray
import org.json.JSONObject
import org.readium.r2.navigator.*
import org.readium.r2.navigator.epub.*
import org.readium.r2.navigator.input.*
import org.readium.r2.navigator.util.DirectionalNavigationAdapter
import org.readium.r2.navigator.preferences.Theme
import org.readium.r2.shared.publication.*
import org.readium.r2.shared.publication.services.content.*
import org.readium.r2.shared.util.*
import org.readium.r2.shared.util.asset.AssetRetriever
import org.readium.r2.shared.util.http.DefaultHttpClient
import org.readium.r2.streamer.PublicationOpener
import org.readium.r2.streamer.parser.DefaultPublicationParser
import java.io.File

/** DISCARDABLE integration bench: independent package and scratch state, no production code. */
class MainActivity : AppCompatActivity() {
    private var status by mutableStateOf("Escolha um arquivo para o ensaio.")
    private var book by mutableStateOf<Book?>(null)
    private var point by mutableStateOf<ReadingPoint?>(null)
    private var mode by mutableStateOf("Texto")
    private var dark by mutableStateOf(false)
    private var fontSize by mutableStateOf(20)
    private var speed by mutableStateOf(1f)
    private var playing by mutableStateOf(false)
    private var busy by mutableStateOf(false)
    private var tocVisible by mutableStateOf(false)
    private var diagnostics by mutableStateOf(false)
    private var noteText by mutableStateOf<String?>(null)
    private val readerBounds=Rect()
    private var segments by mutableStateOf<List<Segment>>(emptyList())
    private var mediaPosition by mutableStateOf(0L)
    private var selectedName by mutableStateOf("")
    private var publication: Publication? = null
    private var navigator: EpubNavigatorFragment? = null
    private var navCollect: Job? = null
    private lateinit var player: ExoPlayer
    private lateinit var audio: AudioLab
    private var pdfWeb: WebView? = null
    private val pdfPages = mutableListOf<JSONObject>()
    private var inputHash = ""
    private var loadGeneration = 0
    private var ignoreNavUntil = 0L
    private var syncJob: Job? = null
    private val prefs by lazy { getSharedPreferences("scratch-reader", MODE_PRIVATE) }
    private val logFile by lazy { File(filesDir, "events.jsonl") }
    private val scrollState = LazyListState()
    private var lastRendered = -1
    private var lastSample = 0L

    override fun onCreate(savedInstanceState: Bundle?) {
        // Reopen from our disk anchor instead of restoring an in-memory Readium publication.
        super.onCreate(null)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        getExternalFilesDir(null)?.mkdirs()
        dark = prefs.getBoolean("dark", false); fontSize = prefs.getInt("font", 20)
        WindowCompat.getInsetsController(window,window.decorView).isAppearanceLightStatusBars=!dark
        audio = AudioLab(this, ::event)
        player = ExoPlayer.Builder(this).build().apply {
            setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_SPEECH).build(), true)
            setHandleAudioBecomingNoisy(true)
            addListener(object : Player.Listener {
                override fun onIsPlayingChanged(value: Boolean) { playing=value; event("playing", JSONObject().put("value",value)) }
                override fun onPlayerError(error: PlaybackException) { status="Falha no áudio: ${error.message}"; event("player_error",JSONObject().put("error",error.toString())) }
                override fun onPlaybackStateChanged(state: Int) { event("playback_state",JSONObject().put("state",state)) }
            })
            addAnalyticsListener(object : AnalyticsListener {
                override fun onAudioUnderrun(eventTime: AnalyticsListener.EventTime, bufferSize: Int, bufferSizeMs: Long, elapsedSinceLastFeedMs: Long) {
                    event("audio_underrun", JSONObject().put("buffer_ms",bufferSizeMs).put("since_feed_ms",elapsedSinceLastFeedMs))
                }
            })
        }
        event("session_start", JSONObject().put("model",Build.MODEL).put("sdk",Build.VERSION.SDK_INT)
            .put("apk_version",packageManager.getPackageInfo(packageName,0).versionName)
            .put("readium","3.1.2").put("media3","1.7.1").put("abi",Build.SUPPORTED_ABIS.joinToString()))
        setContent { LabScreen() }
        lifecycleScope.launch {
            while (isActive) {
                if (player.mediaItemCount > 0 && player.playbackState != Player.STATE_IDLE) updateFromMedia()
                if (SystemClock.elapsedRealtime()-lastSample > 1500) {
                    lastSample=SystemClock.elapsedRealtime()
                    val memory=Debug.MemoryInfo(); Debug.getMemoryInfo(memory)
                    event("sample", JSONObject().put("app_pss_kb",memory.totalPss).put("java_used_bytes",Runtime.getRuntime().totalMemory()-Runtime.getRuntime().freeMemory())
                        .put("playing",player.isPlaying).put("media_index",player.currentMediaItemIndex)
                        .put("media_position_ms",player.currentPosition).put("speed",speed).put("point",point?.json()))
                    if(player.isPlaying) savePoint()
                    snapshot()
                }
                delay(150)
            }
        }
        lifecycleScope.launch {
            var manualScroll=false
            snapshotFlow { scrollState.isScrollInProgress }.drop(1).collect { scrolling ->
                if(selectedName.endsWith(".pdf") && book!=null) {
                    if(scrolling && SystemClock.elapsedRealtime()>ignoreNavUntil) { pause(); manualScroll=true }
                    if(!scrolling && manualScroll) {
                        manualScroll=false
                        val value=book!!; val sentence=value.sentences.getOrNull(scrollState.firstVisibleItemIndex)
                        if(sentence!=null) {
                            point=ReadingPoint(value.hash,sentence.id,null); seekPlayer(); savePoint()
                            event("pdf_manual_navigation",JSONObject().put("point",point?.json()).put("page",sentence.block.page))
                        }
                    }
                }
            }
        }
        val name = intent.getStringExtra("book") ?: prefs.getString("book", "vinculo.epub")!!
        openBook(name)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent); setIntent(intent)
        if (intent.hasExtra("book") && intent.getStringExtra("book") != selectedName) { openBook(intent.getStringExtra("book")!!); return }
        when (intent.getStringExtra("command")) {
            "reload" -> openBook(selectedName)
            "seek" -> choose(intent.getIntExtra("sentence",0))
            "prepare" -> prepare(intent.getIntExtra("count",16))
            "remux", "compact" -> {
                val value=book
                if(!busy && value!=null && segments.isNotEmpty()) {
                    pause(); busy=true
                    lifecycleScope.launch {
                        try {
                            val compact=intent.getStringExtra("command")=="compact"
                            segments=withContext(Dispatchers.IO) { if(compact) audio.compact(value,segments) else audio.remux(value,segments) }
                            loadPlaylist(); status=if(compact) "Mesmo Opus, com páginas Ogg agrupadas." else "Mesmo áudio Opus, agora em WebM."
                        } catch(e:Exception) { status="Falha no reempacotamento: ${e.message}"; event("remux_error",JSONObject().put("error",e.toString())) }
                        finally { busy=false }
                    }
                }
            }
            "play" -> play()
            "pause" -> pause()
            "mode" -> switchMode(intent.getStringExtra("mode") ?: "Acompanhar")
            "speed" -> changeSpeed(intent.getFloatExtra("speed",1f))
            "theme" -> { dark=!dark; changePreferences() }
            "font" -> { fontSize=intent.getIntExtra("size",26); changePreferences() }
            "audit" -> lifecycleScope.launch { audit() }
            "toc" -> tocVisible=true
        }
        snapshot()
    }

    private fun event(name: String, values: JSONObject = JSONObject()) {
        synchronized(logFile) {
            logFile.appendText(values.put("event",name).put("wall_ms",System.currentTimeMillis())
                .put("elapsed_ms",SystemClock.elapsedRealtime()).toString()+"\n")
        }
    }
    private fun snapshot() {
        File(filesDir,"state.json").writeText(JSONObject().put("file",selectedName).put("hash",book?.hash)
            .put("status",status).put("mode",mode).put("dark",dark).put("font",fontSize).put("busy",busy)
            .put("point",point?.json()).put("sentences",book?.sentences?.size).put("prepared",segments.size)
            .put("playing",playing).put("speed",speed).put("media_index",player.currentMediaItemIndex)
            .put("media_position_ms",player.currentPosition).put("duration_ms",player.duration).toString(2))
    }
    private fun pointFile(hash: String) = File(filesDir,"points/$hash.json").apply { parentFile!!.mkdirs() }
    private fun savePoint() { point?.let { pointFile(it.fileHash).writeText(it.json().toString(2)) } }

    private fun pause() { val active=player.playWhenReady; player.pause(); if(active) updateFromMedia(true); savePoint() }
    private fun switchMode(value: String) {
        if (value=="Texto") pause()
        mode=value; event("mode",JSONObject().put("mode",mode).put("point",point?.json()))
        renderPoint(false)
    }
    private fun changeSpeed(value: Float) {
        speed=value.coerceIn(.9f,2f); player.setPlaybackSpeed(speed)
        event("speed",JSONObject().put("speed",speed).put("media_position_ms",player.currentPosition))
    }
    private fun changePreferences() {
        ignoreNavUntil=SystemClock.elapsedRealtime()+2000
        navigator?.submitPreferences(epubPrefs())
        WindowCompat.getInsetsController(window,window.decorView).isAppearanceLightStatusBars=!dark
        prefs.edit().putBoolean("dark",dark).putInt("font",fontSize).apply()
        event("preferences",JSONObject().put("font",fontSize).put("dark",dark).put("point",point?.json()))
        lifecycleScope.launch { delay(1000); renderPoint(true) }
    }
    private fun epubPrefs() = EpubPreferences(fontSize=fontSize/16.0, theme=if(dark) Theme.DARK else Theme.SEPIA,
        publisherStyles=false, scroll=false, pageMargins=1.0, lineHeight=1.6)

    private fun openBook(name: String) {
        if (busy) return
        if(supportFragmentManager.isStateSaved) {
            lifecycleScope.launch {
                while(!lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) delay(100)
                openBook(name)
            }
            return
        }
        pause(); savePoint(); selectedName=name; prefs.edit().putString("book",name).apply()
        player.clearMediaItems(); segments=emptyList(); book=null; point=null
        navCollect?.cancel(); navigator?.let { supportFragmentManager.beginTransaction().remove(it).commitNow() }; navigator=null
        publication?.close(); publication=null; pdfWeb?.destroy(); pdfWeb=null
        loadGeneration++; val generation=loadGeneration
        status="Abrindo $name…"; busy=true; pdfPages.clear()
        lifecycleScope.launch {
            try {
                val file=withContext(Dispatchers.IO) {
                    File(filesDir,"inputs/$name").apply { parentFile!!.mkdirs(); assets.open("corpus/$name").use { input -> outputStream().use { input.copyTo(it) } } }
                }
                inputHash=withContext(Dispatchers.IO) { sha(file.readBytes()) }
                event("open",JSONObject().put("file",name).put("sha256",inputHash))
                if (name.endsWith(".epub")) {
                    val http=DefaultHttpClient(); val retriever=AssetRetriever(contentResolver,http)
                    val opener=PublicationOpener(DefaultPublicationParser(this@MainActivity,http,retriever,pdfFactory=null))
                    val asset=retriever.retrieve(file.toUrl()).getOrNull() ?: error("Asset EPUB indisponível.")
                    val pub=opener.open(asset,allowUserInteraction=false).getOrNull() ?: error("Readium não abriu este EPUB.")
                    publication=pub
                    val blocks=withContext(Dispatchers.IO) {
                        val iterator=pub.content()?.iterator() ?: error("Content API ausente.")
                        val result=mutableListOf<Block>()
                        while (iterator.hasNext()) {
                            val element=iterator.next()
                            if (element is Content.TextElement) {
                                val raw=element.locator.text.highlight ?: element.text
                                val href=element.locator.href.toString()
                                val narrated=when(name) {
                                    "vinculo.epub" -> href.contains("capitulo")
                                    "dom-casmurro.epub" -> (5..9).any { href.contains("Miolo-$it.xhtml") }
                                    else -> true
                                }
                                if (raw.isNotBlank()) result.add(Block(result.size,raw,element.locator,narrated=narrated,label=href))
                            }
                        }
                        result
                    }
                    if(generation!=loadGeneration) return@launch
                    installBook(Book(name,inputHash,blocks,sentences(blocks)))
                    val factory=EpubNavigatorFactory(pub).createFragmentFactory(initialLocator=point?.locator,initialPreferences=epubPrefs(),
                        listener=object : EpubNavigatorFragment.Listener {
                            override fun onExternalLinkActivated(url: AbsoluteUrl) { status="Link externo: $url" }
                            override fun onJumpToLocator(locator: Locator) {
                                event("navigator_jump",JSONObject().put("locator",locator.toJSON()))
                            }
                            override fun shouldFollowInternalLink(link: Link, context: HyperlinkNavigator.LinkContext?): Boolean {
                                if(context is HyperlinkNavigator.FootnoteContext) {
                                    syncJob?.cancel()
                                    pause()
                                    noteText=android.text.Html.fromHtml(context.noteContent,android.text.Html.FROM_HTML_MODE_LEGACY).toString()
                                    event("footnote_open",JSONObject().put("href",link.href.toString()).put("point",point?.json()))
                                    return false
                                }
                                pause(); event("internal_link",JSONObject().put("href",link.href.toString())); captureManual(); return true
                            }
                        })
                    val nav=factory.instantiate(classLoader,EpubNavigatorFragment::class.java.name) as EpubNavigatorFragment
                    navigator=nav
                    // Container is created by Compose; wait one frame before attaching Fragment.
                    while(findViewById<View>(R.id.reader_container)==null) delay(16)
                    while(!lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) delay(100)
                    ignoreNavUntil=SystemClock.elapsedRealtime()+2000
                    supportFragmentManager.beginTransaction().replace(R.id.reader_container,nav,"readium").commitNow()
                    nav.addInputListener(DirectionalNavigationAdapter(nav))
                    lifecycleScope.launch { delay(1400); renderPoint(true); audit() }
                } else {
                    pdfWeb=makePdfWeb(name)
                }
            } catch(error:Exception) { busy=false; status="Falha: ${error.message}"; event("open_error",JSONObject().put("error",error.toString())) }
        }
    }

    private fun installBook(value: Book) {
        book=value
        val restored=ReadingPoint.read(pointFile(value.hash),value.hash)
        val first=value.sentences.firstOrNull { it.block.narrated }
        point=restored ?: ReadingPoint(value.hash,first?.id,first?.locator)
        segments=audio.cached(value); loadPlaylist()
        File(filesDir,"book-${value.hash}.json").writeText(value.json().toString(2))
        busy=false; status="${value.blocks.size} blocos · ${value.sentences.size} sentenças · ${segments.size} preparadas"
        event("book_ready",JSONObject().put("file",value.name).put("blocks",value.blocks.size).put("sentences",value.sentences.size)
            .put("restored",restored!=null).put("point",point?.json()))
        savePoint(); snapshot()
    }

    private fun makePdfWeb(name:String):WebView {
        val loader=WebViewAssetLoader.Builder().addPathHandler("/assets/",WebViewAssetLoader.AssetsPathHandler(this))
            .addPathHandler("/inputs/",WebViewAssetLoader.InternalStoragePathHandler(this,File(filesDir,"inputs"))).build()
        return WebView(this).apply {
            settings.javaScriptEnabled=true
            settings.allowFileAccess=false; settings.allowContentAccess=false
            webViewClient=object:WebViewClient() {
                override fun shouldInterceptRequest(view:WebView,request:WebResourceRequest):WebResourceResponse? =
                    loader.shouldInterceptRequest(request.url) ?: WebResourceResponse("text/plain","UTF-8",403,"Local only",emptyMap(),"blocked".byteInputStream())
                override fun shouldOverrideUrlLoading(view:WebView,request:WebResourceRequest)=true
            }
            webChromeClient=object:WebChromeClient() {
                override fun onConsoleMessage(message:ConsoleMessage):Boolean { event("pdf_console",JSONObject().put("message",message.message())); return true }
            }
            addJavascriptInterface(object {
                @JavascriptInterface fun started(json:String) { event("pdf_started",JSONObject(json)) }
                @JavascriptInterface fun page(json:String) { runOnUiThread { pdfPages.add(JSONObject(json)); status="PDF.js no Android · página ${pdfPages.size}" } }
                @JavascriptInterface fun failed(error:String) { runOnUiThread { busy=false; status="Falha no PDF: $error"; event("pdf_error",JSONObject().put("error",error)) } }
                @JavascriptInterface fun finished() { runOnUiThread { finishPdf() } }
            },"Lab")
            loadUrl("https://appassets.androidplatform.net/assets/pdf-lab.html?file=$name")
        }
    }

    private fun finishPdf() {
        val blocks=mutableListOf<Block>()
        val headers=mutableMapOf<String,Int>()
        pdfPages.forEach { page ->
            val items=page.getJSONArray("items"); val height=page.getJSONArray("view").getDouble(3)
            (0 until items.length()).map { items.getJSONObject(it) }.filter { it.getJSONArray("transform").getDouble(5)>height*.92 }
                .map { it.getString("str").trim() }.filter { it.isNotBlank() }.distinct().forEach { headers[it]=(headers[it]?:0)+1 }
        }
        pdfPages.forEach { page ->
            val n=page.getInt("page"); val items=page.getJSONArray("items"); val body=StringBuilder(); val refs=JSONArray()
            var warning=""; var previousY=Double.MAX_VALUE; var previousX=0.0
            val excluded=mutableListOf<Block>()
            for(i in 0 until items.length()) {
                val item=items.getJSONObject(i); val text=item.getString("str"); if(text.isBlank()) continue
                val transform=item.getJSONArray("transform"); val x=transform.getDouble(4); val y=transform.getDouble(5)
                val height=page.getJSONArray("view").getDouble(3)
                val isHeader=y>height*.92 && (headers[text.trim()]?:0)>=2
                val isNumber=y<45 && text.trim().matches(Regex("\\d+"))
                val isNote=y<120 && text.trim().matches(Regex("\\[\\d+].*"))
                if(isHeader || isNumber || isNote) {
                    excluded.add(Block(0,text,null,n,JSONArray().put(item),false,if(isNote) "Nota sob demanda" else "Cabeçalho / paginação")); continue
                }
                if(previousY != Double.MAX_VALUE && (y>previousY+8 || (kotlin.math.abs(y-previousY)<4 && x-previousX>160)))
                    warning="Ordem ou colunas suspeitas. Confira o original ou substitua o arquivo; narração desta página indisponível."
                if(body.isNotEmpty() && !body.endsWith(" ")) body.append(' ')
                refs.put(JSONObject().put("item",item).put("raw_start_utf16",body.length).put("raw_end_utf16",body.length+text.length))
                body.append(text)
                previousX=x; previousY=y
            }
            if(body.isEmpty()) {
                blocks.add(Block(blocks.size,"Página $n sem texto extraível. Confira o original; não há OCR neste ensaio.",null,n,narrated=false,label="Página $n",warning="Sem texto"))
            } else blocks.add(Block(blocks.size,body.toString(),null,n,refs,warning.isEmpty(),"Página $n",warning))
            excluded.forEach { blocks.add(it.copy(id=blocks.size)) }
        }
        File(filesDir,"pdf-raw-$inputHash.json").writeText(jsonArray(pdfPages).toString(2))
        installBook(Book(selectedName,inputHash,blocks,sentences(blocks)))
        event("pdf_finished",JSONObject().put("pages",pdfPages.size).put("warnings",blocks.count { it.warning.isNotEmpty() }))
        pdfWeb?.destroy(); pdfWeb=null
    }

    private fun loadPlaylist() {
        player.setMediaItems(segments.map { MediaItem.fromUri(android.net.Uri.fromFile(it.file)) })
        if(segments.isNotEmpty()) { player.prepare(); seekPlayer() }
    }
    private fun seekPlayer() {
        val p=point ?: return; val index=segments.indexOfFirst { it.sentence==p.sentence }
        if(index>=0) player.seekTo(index,p.offsetMs.coerceIn(0,segments[index].durationMs.coerceAtLeast(1)-1))
    }
    private fun choose(id:Int) {
        val value=book ?: return; val sentence=value.sentences.getOrNull(id) ?: return
        pause(); point=ReadingPoint(value.hash,id,sentence.locator); seekPlayer(); savePoint(); renderPoint(true)
        event("choose",JSONObject().put("point",point?.json()).put("text",sentence.text))
    }
    private fun renderPoint(navigate:Boolean) {
        val value=book ?: return
        val s=point?.sentence?.let { value.sentences.getOrNull(it) }
        lifecycleScope.launch {
            if(navigate && s?.locator!=null) {
                syncJob?.cancel()
                ignoreNavUntil=SystemClock.elapsedRealtime()+1400
                navigator?.go(s.locator!!,false)
            }
            navigator?.applyDecorations(if(mode=="Acompanhar" && s?.locator!=null && s.block.narrated)
                listOf(Decoration("sentence",s.locator!!,Decoration.Style.Highlight(0xFFDAC96D.toInt()))) else emptyList(),"lab-speech")
            if(navigate && navigator==null && s!=null) {
                ignoreNavUntil=SystemClock.elapsedRealtime()+1000
                scrollState.scrollToItem(s.id)
            }
        }
    }
    private fun captureManual() {
        if(SystemClock.elapsedRealtime()<ignoreNavUntil) return
        player.pause(); syncJob?.cancel()
        syncJob=lifecycleScope.launch {
            delay(800)
            if(noteText!=null) return@launch
            if(SystemClock.elapsedRealtime()<ignoreNavUntil) return@launch
            val nav=navigator ?: return@launch; val value=book ?: return@launch
            val location=nav.firstVisibleElementLocator() ?: nav.currentLocator.value
            val css=location.locations.otherLocations["cssSelector"]
            val candidates=value.sentences.filter { it.locator?.href==location.href }
            val text=location.text.highlight.orEmpty().trim()
            val selectors=candidates.map { it.block }.distinctBy { it.id }.mapNotNull { block ->
                block.locator?.locations?.otherLocations?.get("cssSelector")?.toString()?.let {
                    JSONObject().put("id",block.id).put("css",it)
                }
            }
            val domMatches=if(css!=null) runCatching {
                val result=nav.evaluateJavascript("""(()=>{const target=document.querySelector(${JSONObject.quote(css.toString())});
                    return ${jsonArray(selectors)}.filter(x=>target&&document.querySelector(x.css)===target).map(x=>x.id);})()""")
                val array=JSONArray(result ?: "[]"); (0 until array.length()).map { array.getInt(it) }
            }.getOrDefault(emptyList()) else emptyList()
            val scoped=candidates.filter { it.block.id in domMatches || (css!=null && it.locator?.locations?.otherLocations?.get("cssSelector")==css) }
            val quote=Block(-1,text,null).normalized
            val before=Block(-1,location.text.before.orEmpty(),null).normalized
            val match=scoped.map { it.block }.distinctBy { it.id }.firstNotNullOfOrNull { block ->
                val offsets=mutableListOf<Int>(); var offset=if(quote.isEmpty()) -1 else block.normalized.indexOf(quote)
                while(offset>=0) { offsets.add(offset); offset=block.normalized.indexOf(quote,offset+1) }
                val selected=offsets.singleOrNull() ?: offsets.firstOrNull { before.isNotEmpty() && block.normalized.substring(0,it).trimEnd().endsWith(before.takeLast(40)) }
                selected?.let { index -> scoped.firstOrNull { it.block.id==block.id && index>=it.start && index<it.end } }
            } ?: if(quote.isEmpty()) scoped.firstOrNull() else candidates.firstOrNull { quote.length>3 && quote.contains(it.text) }
            point=ReadingPoint(value.hash,match?.id,location)
            seekPlayer(); savePoint(); renderPoint(false)
            event("manual_navigation",JSONObject().put("point",point?.json()).put("visible_locator",location.toJSON()).put("matched",match!=null))
            status=if(match==null) "Posição visual salva; selecione uma sentença para narrar." else "Ponto compartilhado: ${match.text.take(70)}"
        }
    }
    private fun updateFromMedia(force:Boolean=false) {
        if(!force && !player.isPlaying && !playing) return
        val value=book ?: return; val segment=segments.getOrNull(player.currentMediaItemIndex) ?: return
        val sentence=value.sentences[segment.sentence]
        mediaPosition=segment.startMs+player.currentPosition
        point=ReadingPoint(value.hash,sentence.id,sentence.locator,player.currentPosition)
        if(lastRendered!=sentence.id) { lastRendered=sentence.id; renderPoint(true); event("media_sentence",sentence.json().put("base_position_ms",mediaPosition)); savePoint() }
    }
    private fun play() {
        val id=point?.sentence ?: run { status="Selecione uma sentença para ouvir."; return }
        val sentence=book?.sentences?.getOrNull(id) ?: return
        if(!sentence.block.narrated) { status="Trecho acessível em texto, fora da narração. Escolha outra sentença."; return }
        if(segments.none { it.sentence==id }) { status="Prepare o trecho a partir deste ponto antes de ouvir."; return }
        if(mode=="Texto") mode="Acompanhar"
        seekPlayer(); player.play(); renderPoint(true)
        event("play_requested",JSONObject().put("point",point?.json()).put("speed",speed))
    }
    private fun prepare(count:Int=16) {
        if(busy) return
        val value=book ?: return; pause(); busy=true
        val start=point?.sentence ?: 0
        // Stop at a problematic page. Excluding a note is allowed; silently jumping an unreadable page is not.
        val selected=value.sentences.drop(start).takeWhile { it.block.warning.isEmpty() }.filter { it.block.narrated }.take(count)
        lifecycleScope.launch {
            try {
                val result=withContext(Dispatchers.Default) { audio.prepare(value,selected) { message -> runOnUiThread { status=message } } }
                segments=result; loadPlaylist(); status="${segments.size} sentenças em Opus preparadas. Motor liberado."
            } catch(e:Exception) { status="Falha no preparo: ${e.message}"; event("prepare_error",JSONObject().put("error",e.toString())) }
            finally { busy=false; snapshot() }
        }
    }

    private suspend fun audit() {
        val value=book ?: return; val id=point?.sentence ?: return; val s=value.sentences[id]
        val css=s.locator?.locations?.otherLocations?.get("cssSelector")?.toString()
        val script="""(()=>{const el=document.querySelector(${JSONObject.quote(css?:"body")});if(!el)return {found:false};
            const raw=el.textContent;const expected=${JSONObject.quote(s.sourceText)};
            return {found:true,css:${JSONObject.quote(css)},source:expected,dom:raw,contains:raw.includes(expected),font:getComputedStyle(el).fontSize,
            matches:raw.split(expected).length-1,rects:Array.from(el.getClientRects()).map(r=>({x:r.x,y:r.y,w:r.width,h:r.height}))};})()"""
        val dom=navigator?.evaluateJavascript(script)
        event("locator_audit",s.json().put("dom_result",dom).put("font",fontSize).put("dark",dark))
        File(filesDir,"audit.json").writeText(s.json().put("dom_result",dom).toString(2))
    }

    @Composable private fun LabScreen() {
        val colors=if(dark) darkColorScheme(primary=Color(0xFFB6D1BF),background=Color(0xFF18221E))
            else lightColorScheme(primary=Color(0xFF35564A),background=Color(0xFFF5F0E5))
        MaterialTheme(colorScheme=colors) {
            Surface(Modifier.fillMaxSize()) {
                Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
                    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal=12.dp),horizontalArrangement=Arrangement.SpaceBetween) {
                        Text("Leitor · ensaio",style=MaterialTheme.typography.titleMedium,modifier=Modifier.padding(top=14.dp))
                        TextButton(onClick={ diagnostics=!diagnostics }) { Text(if(diagnostics) "Fechar detalhes" else "Detalhes") }
                    }
                    Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal=8.dp),horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                        listOf("vinculo.epub" to "A carta", "dom-casmurro.epub" to "Dom Casmurro EPUB", "casos-controlados.pdf" to "PDF de casos", "dom-casmurro.pdf" to "Dom Casmurro PDF").forEach { (name,title) ->
                            FilterChip(selected=selectedName==name,onClick={ openBook(name) },enabled=!busy,label={Text(title)})
                        }
                    }
                    Row(Modifier.fillMaxWidth().padding(horizontal=8.dp),horizontalArrangement=Arrangement.spacedBy(4.dp)) {
                        listOf("Texto","Áudio","Acompanhar").forEach { label ->
                            FilterChip(selected=mode==label,onClick={switchMode(label)},label={Text(label)})
                        }
                    }
                    Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal=4.dp)) {
                        TextButton(onClick={tocVisible=true}) { Text("Sumário") }
                        TextButton(onClick={fontSize=(fontSize-2).coerceAtLeast(14);changePreferences()}) { Text("A−") }
                        TextButton(onClick={fontSize=(fontSize+2).coerceAtMost(34);changePreferences()}) { Text("A+") }
                        TextButton(onClick={dark=!dark;changePreferences()}) { Text(if(dark) "Papel" else "Noturno") }
                        TextButton(onClick={savePoint();finish()}) { Text("Sair") }
                    }
                    Text(status,Modifier.fillMaxWidth().padding(horizontal=16.dp,vertical=4.dp),style=MaterialTheme.typography.bodySmall)
                    if(busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                    if(diagnostics) Text("${selectedName}\nSentença ${point?.sentence} · fonte $fontSize · ${speed}×\nMídia base ${mediaPosition} ms · segmento ${point?.offsetMs} ms\n${book?.hash?.take(16)} · protótipo descartável",Modifier.padding(12.dp),style=MaterialTheme.typography.bodySmall)
                    Box(Modifier.weight(1f).fillMaxWidth().onGloballyPositioned {
                        val bounds=it.boundsInWindow()
                        readerBounds.set(bounds.left.toInt(),bounds.top.toInt(),bounds.right.toInt(),bounds.bottom.toInt())
                    }) {
                        if(selectedName.endsWith(".epub")) {
                            AndroidView(factory={ context -> FragmentContainerView(context).apply { id=R.id.reader_container } },Modifier.fillMaxSize())
                        } else {
                            val sentences=book?.sentences.orEmpty()
                            LaunchedEffect(book?.hash) { if(book!=null) renderPoint(true) }
                            LazyColumn(state=scrollState,modifier=Modifier.fillMaxSize(),contentPadding=PaddingValues(20.dp),verticalArrangement=Arrangement.spacedBy(12.dp)) {
                                items(sentences,key={it.id}) { s ->
                                    Column(Modifier.fillMaxWidth().clickable { choose(s.id) }.background(
                                        if(mode=="Acompanhar" && point?.sentence==s.id) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent).padding(8.dp)) {
                                        if(s.start==0) Text(s.block.label,style=MaterialTheme.typography.labelMedium)
                                        if(s.block.warning.isNotEmpty()) Text(s.block.warning,color=MaterialTheme.colorScheme.error,style=MaterialTheme.typography.bodySmall)
                                        Text(s.text,fontSize=fontSize.sp,lineHeight=(fontSize*1.55).sp)
                                        if(!s.block.narrated) Text("Fora da narração · disponível em texto",style=MaterialTheme.typography.labelSmall)
                                    }
                                }
                            }
                        }
                    }
                    HorizontalDivider()
                    Row(Modifier.fillMaxWidth().padding(horizontal=8.dp),horizontalArrangement=Arrangement.SpaceBetween) {
                        TextButton(onClick={choose(((point?.sentence?:0)-1).coerceAtLeast(0))},enabled=!busy) {Text("Anterior")}
                        Button(onClick={if(playing) pause() else play()},enabled=!busy) {Text(if(playing) "Pausar" else "Ouvir")}
                        TextButton(onClick={choose((point?.sentence?:0)+1)},enabled=!busy) {Text("Próxima")}
                    }
                    Row(Modifier.fillMaxWidth().padding(horizontal=12.dp),horizontalArrangement=Arrangement.SpaceBetween) {
                        TextButton(onClick={prepare()},enabled=!busy) { Text("Preparar trecho") }
                        Row {
                            listOf(1f,1.15f,1.5f,2f).forEach { rate -> TextButton(onClick={changeSpeed(rate)}) {Text("${rate}×")} }
                        }
                    }
                }
                if(noteText!=null) AlertDialog(onDismissRequest={noteText=null;renderPoint(true)},
                    title={Text("Nota sob demanda")},text={Text(noteText!!)},
                    confirmButton={TextButton(onClick={noteText=null;renderPoint(true)}){Text("Voltar à leitura")}})
                if(tocVisible) AlertDialog(onDismissRequest={tocVisible=false},confirmButton={TextButton(onClick={tocVisible=false}){Text("Fechar")}},title={Text("Sumário")},text={
                    LazyColumn {
                        val pub=publication
                        if(pub!=null) {
                            fun flatten(links:List<Link>):List<Link> = links.flatMap { listOf(it)+flatten(it.children) }
                            items(flatten(pub.tableOfContents)) { link -> TextButton(onClick={
                                pause(); ignoreNavUntil=0; navigator?.go(link,false); tocVisible=false
                                lifecycleScope.launch { delay(400); captureManual() }
                            }) {Text(link.title ?: link.href.toString())} }
                        } else {
                            items(book?.blocks.orEmpty().filter { it.label.startsWith("Página") }) { block -> TextButton(onClick={
                                val sentence=book?.sentences?.firstOrNull { it.block.id==block.id }; if(sentence!=null) choose(sentence.id); tocVisible=false
                            }) {Text(block.label)} }
                        }
                    }
                })
            }
        }
    }
    override fun onPause() { savePoint(); super.onPause() }
    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        if(ev.actionMasked==MotionEvent.ACTION_DOWN && selectedName.endsWith(".pdf") && readerBounds.contains(ev.rawX.toInt(),ev.rawY.toInt())) {
            pause(); ignoreNavUntil=0
        }
        val handled=super.dispatchTouchEvent(ev)
        if(ev.actionMasked==MotionEvent.ACTION_UP && noteText==null) {
            val rect=Rect()
            if(navigator?.view?.getGlobalVisibleRect(rect)==true && rect.contains(ev.rawX.toInt(),ev.rawY.toInt())) {
                event("native_reader_touch",JSONObject().put("x",ev.rawX).put("y",ev.rawY))
                ignoreNavUntil=0; captureManual()
            }
        }
        return handled
    }
    override fun onDestroy() { navCollect?.cancel(); syncJob?.cancel(); player.release(); pdfWeb?.destroy(); publication?.close(); super.onDestroy() }
}
