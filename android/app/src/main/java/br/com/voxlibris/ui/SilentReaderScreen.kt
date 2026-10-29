package br.com.voxlibris.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.fragment.app.FragmentContainerView
import androidx.fragment.app.Fragment
import androidx.fragment.app.FragmentManager
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.webkit.WebView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import br.com.voxlibris.R
import br.com.voxlibris.ReaderActivity
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import org.jsoup.Jsoup
import org.readium.r2.navigator.HyperlinkNavigator
import org.readium.r2.navigator.epub.*
import org.readium.r2.navigator.input.*
import org.readium.r2.navigator.preferences.Theme
import org.readium.r2.shared.ExperimentalReadiumApi
import org.readium.r2.shared.publication.Link
import org.readium.r2.shared.publication.Locator
import org.readium.r2.shared.util.AbsoluteUrl

@OptIn(ExperimentalMaterial3Api::class, ExperimentalReadiumApi::class)
@Composable
internal fun SilentReaderScreen(activity: ReaderActivity, model: ReaderViewModel, bookId: String) {
    val state by model.state.collectAsStateWithLifecycle()
    val narration by model.narrationState.collectAsStateWithLifecycle()
    val preparation by model.preparationState.collectAsStateWithLifecycle()
    SideEffect {
        WindowCompat.getInsetsController(activity.window, activity.window.decorView).apply {
            isAppearanceLightStatusBars = !state.night
            isAppearanceLightNavigationBars = !state.night
        }
    }
    val scope = rememberCoroutineScope()
    var chapters by rememberSaveable { mutableStateOf(false) }
    fun close() { scope.launch { model.flush(); activity.finish() } }
    BackHandler { close() }
    ReaderTheme(state.night) {
        Scaffold(topBar = {
            TopAppBar(title = { Text(state.title, maxLines = 2) }, navigationIcon = {
                IconButton(onClick = ::close) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Voltar ao livro") }
            })
        }) { padding ->
            Column(Modifier.fillMaxSize().padding(padding)) {
                when {
                    state.loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                    state.review -> Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        Text("Revisar a posição", style = MaterialTheme.typography.headlineMedium)
                        Text("Este arquivo tem conteúdo diferente ou um índice incompatível. O ponto anterior permanece guardado e não será aplicado a este conteúdo. Comece nesta edição e escolha sua posição pelos capítulos ou páginas.")
                        Button(onClick = { model.load(bookId, confirmEdition = true) }) { Text("Começar nesta edição") }
                        TextButton(onClick = ::close) { Text("Voltar sem abrir") }
                    }
                    state.session?.content?.pdf != null -> PdfFlowReader(state, model)
                    state.session != null && model.publication != null -> {
                        val publication = model.publication!!
                        val session = state.session!!
                        val holder = remember(publication) { arrayOfNulls<EpubNavigatorFragment>(1) }
                        var restored by remember(publication) { mutableStateOf(false) }
                        var attached by remember(publication) { mutableStateOf(false) }
                        val navigator = remember(publication) {
                            EpubNavigatorFactory(publication).createFragmentFactory(
                                initialLocator = session.point.readiumLocator(),
                                initialPreferences = EpubPreferences(scroll = true, fontSize = state.font,
                                    theme = if (state.night) Theme.DARK else Theme.SEPIA),
                                listener = object : EpubNavigatorFragment.Listener {
                                    override fun shouldFollowInternalLink(link: Link, context: HyperlinkNavigator.LinkContext?): Boolean {
                                        if (context is HyperlinkNavigator.FootnoteContext) {
                                            model.note(Jsoup.parse(context.noteContent).text())
                                            return false
                                        }
                                        model.navigationEnabled = true
                                        return true
                                    }
                                    override fun onExternalLinkActivated(url: AbsoluteUrl) {
                                        model.note("Este link é externo ao EPUB. A leitura permanece offline; nenhum site foi aberto.")
                                    }
                                },
                                paginationListener = object : EpubNavigatorFragment.PaginationListener {
                                    override fun onPageLoaded() {
                                        scope.launch {
                                            val nav = holder[0] ?: return@launch
                                            EpubViewport.prepare(nav)
                                            if (!restored && nav.currentLocator.value.href.toString() == session.point.source) {
                                                EpubViewport.restore(nav, session.point)
                                                restored = true
                                            }
                                            val audible = model.narrationState.value.audible
                                            if (audible != null && nav.currentLocator.value.href.toString().substringBefore('#') == audible.source)
                                                EpubViewport.highlight(nav, audible, model.state.value.night)
                                        }
                                    }
                                }
                            ).instantiate(activity.classLoader, EpubNavigatorFragment::class.java.name) as EpubNavigatorFragment
                        }.also { holder[0] = it }
                        DisposableEffect(navigator) {
                            model.navigationEnabled = false
                            val callbacks = object : FragmentManager.FragmentLifecycleCallbacks() {
                                override fun onFragmentViewCreated(manager: FragmentManager, fragment: Fragment, view: View, saved: Bundle?) {
                                    // Readium's WebView server lets non-Readium URLs fall through to WebView.
                                    // Block those loads at the platform boundary as well as in the EPUB validator.
                                    fun offline(view: View) {
                                        if (view is WebView) view.settings.apply {
                                            blockNetworkLoads = true
                                            allowFileAccess = false
                                            allowContentAccess = false
                                        }
                                        if (view is ViewGroup) for (index in 0 until view.childCount) offline(view.getChildAt(index))
                                    }
                                    offline(view)
                                    if (fragment === navigator) attached = true
                                }
                            }
                            activity.supportFragmentManager.registerFragmentLifecycleCallbacks(callbacks, true)
                            val input = object : InputListener {
                                override fun onTap(event: TapEvent): Boolean { model.pauseNarration(); model.navigationEnabled = true; return false }
                                override fun onDrag(event: DragEvent): Boolean { model.pauseNarration(); model.navigationEnabled = true; return false }
                                override fun onKey(event: KeyEvent): Boolean { model.pauseNarration(); model.navigationEnabled = true; return false }
                            }
                            navigator.addInputListener(input)
                            onDispose {
                                model.presentSentence = null
                                activity.supportFragmentManager.unregisterFragmentLifecycleCallbacks(callbacks)
                                navigator.removeInputListener(input)
                                if (navigator.isAdded) activity.supportFragmentManager.beginTransaction().remove(navigator).commitNowAllowingStateLoss()
                            }
                        }
                        DisposableEffect(navigator, attached) {
                            if (attached) model.presentSentence = { point ->
                                model.navigationEnabled = false
                                if (navigator.currentLocator.value.href.toString().substringBefore('#') != point.source)
                                    navigator.go(point.readiumLocator(), animated = false)
                                var ready = false
                                repeat(40) {
                                    if (!ready && model.state.value.readerVisible) {
                                        EpubViewport.prepare(navigator)
                                        ready = EpubViewport.showSentence(navigator, point) &&
                                            EpubViewport.highlight(navigator, point, model.state.value.night)
                                        if (!ready) kotlinx.coroutines.delay(25)
                                    }
                                }
                                check(ready || !model.state.value.readerVisible) { "Não foi possível mostrar a sentença. Reabra o leitor para continuar; o ponto foi preservado." }
                            }
                            onDispose { model.presentSentence = null }
                        }
                        LaunchedEffect(navigator, attached, state.night, state.font) {
                            if (!attached) return@LaunchedEffect
                            navigator.submitPreferences(EpubPreferences(scroll = true, fontSize = state.font,
                                theme = if (state.night) Theme.DARK else Theme.SEPIA,
                                backgroundColor = org.readium.r2.navigator.preferences.Color(if (state.night) 0xFF12100D.toInt() else 0xFFF6F1E5.toInt()),
                                textColor = org.readium.r2.navigator.preferences.Color(if (state.night) 0xFFF2EAD8.toInt() else 0xFF171310.toInt())))
                        }
                        LaunchedEffect(navigator, attached) {
                            if (!attached) return@LaunchedEffect
                            navigator.currentLocator.collectLatest { locator ->
                                EpubViewport.prepare(navigator)
                                if (model.navigationEnabled && state.note == null) {
                                    val point = EpubViewport.visible(navigator, session, locator)
                                    if (point != null && navigator.currentLocator.value.href == locator.href) model.checkpoint(point)
                                }
                            }
                        }
                        LaunchedEffect(navigator, attached, narration.audible?.contentPoint(), narration.preparing, state.night, state.font, state.readerVisible) {
                            if (!attached || !state.readerVisible) return@LaunchedEffect
                            if (model.narrationState.value.preparing) return@LaunchedEffect
                            val point = model.narrationState.value.audible
                            if (point != null) {
                                model.navigationEnabled = false
                                if (navigator.currentLocator.value.href.toString().substringBefore('#') != point.source)
                                    navigator.go(point.readiumLocator(), animated = false)
                                // Navigation and preference changes can replace the rendered DOM asynchronously.
                                repeat(12) {
                                    if (navigator.currentLocator.value.href.toString().substringBefore('#') == point.source &&
                                        EpubViewport.highlight(navigator, point, state.night)) return@LaunchedEffect
                                    kotlinx.coroutines.delay(50)
                                }
                            } else EpubViewport.clearHighlight(navigator)
                        }
                        FlowRow(Modifier.fillMaxWidth().padding(horizontal = 12.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                            TextButton(onClick = { model.pauseNarration(); chapters = true }) { Text("Capítulos") }
                            TextButton(onClick = { model.appearance(font = state.font - 0.1) }, enabled = state.font > 0.8,
                                modifier = Modifier.semantics { contentDescription = "Diminuir fonte" }) { Text("A−") }
                            TextButton(onClick = { model.appearance(font = state.font + 0.1) }, enabled = state.font < 2.0,
                                modifier = Modifier.semantics { contentDescription = "Aumentar fonte" }) { Text("A+") }
                            TextButton(onClick = { model.appearance(night = !state.night) }) { Text(if (state.night) "Papel" else "Noturno") }
                        }
                        state.error?.let { Text(it, Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.error) }
                        NarrationControls(narration, state.voice, model::narrate, model::pauseNarration, model::restartSentence, model::narratePrepared)
                        PreparationControls(preparation, session, model::prepare, model::resumePreparation,
                            model::cancelPreparation, { model.narratePrepared() }, state.error)
                        AndroidView(factory = { context -> FragmentContainerView(context).apply { id = R.id.epub_navigator } },
                            modifier = Modifier.fillMaxWidth().weight(1f), update = {
                                if (!navigator.isAdded) activity.supportFragmentManager.beginTransaction()
                                    .replace(R.id.epub_navigator, navigator, "silent-reader").commit()
                            })
                        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                            TextButton(onClick = { model.pauseNarration(); model.navigationEnabled = true; navigator.goBackward() }) { Text("Anterior") }
                            TextButton(onClick = { model.pauseNarration(); model.navigationEnabled = true; navigator.goForward() }) { Text("Próxima") }
                        }
                        if (chapters) AlertDialog(onDismissRequest = { chapters = false }, title = { Text("Capítulos e partes do livro") },
                            text = { Column(Modifier.verticalScroll(rememberScrollState())) {
                                fun flatten(links: List<Link>): List<Link> = links.flatMap { listOf(it) + flatten(it.children) }
                                val entries = (flatten(publication.tableOfContents) + publication.readingOrder).distinctBy { it.href }
                                entries.forEachIndexed { index, link ->
                                    TextButton(onClick = { model.pauseNarration(); model.navigationEnabled = true; navigator.go(link); chapters = false }) {
                                        Text(link.title?.takeIf(String::isNotBlank) ?: "Parte ${index + 1}")
                                    }
                                }
                            } }, confirmButton = { TextButton(onClick = { chapters = false }) { Text("Fechar capítulos") } })
                    }
                    else -> Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        Text(state.error ?: "Arquivo indisponível.")
                        Button(onClick = { model.load(bookId) }) { Text("Tentar abrir novamente") }
                    }
                }
            }
        }
        state.note?.let { note -> AlertDialog(onDismissRequest = { model.note(null) }, title = { Text("Nota") },
            text = { Text(note, Modifier.verticalScroll(rememberScrollState())) },
            confirmButton = { TextButton(onClick = { model.note(null) }) { Text("Voltar à narrativa") } }) }
    }
}
