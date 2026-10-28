package br.com.voxlibris.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import br.com.voxlibris.reader.*
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull

private class PdfPresentation(val point: ReadingPoint, val ready: CompletableDeferred<Unit> = CompletableDeferred())

@Composable
internal fun PdfFlowReader(state: ReaderState, model: ReaderViewModel) {
    val session = state.session ?: return
    val pdf = session.content.pdf ?: return
    val narration by model.narrationState.collectAsState()
    val preparation by model.preparationState.collectAsState()
    var presentation by remember(session.document.sha256) { mutableStateOf<PdfPresentation?>(null) }
    DisposableEffect(session.document.sha256) {
        model.presentSentence = { point ->
            model.navigationEnabled = false
            val request = PdfPresentation(point.contentPoint())
            presentation = request
            check(withTimeoutOrNull(5000) { request.ready.await() } != null) {
                "Não foi possível mostrar a sentença. Reabra o leitor e toque Ouvir novamente; o ponto foi preservado."
            }
        }
        onDispose { model.presentSentence = null }
    }
    val page = pdf.pages.first { "pdf:${it.number}" == session.point.source }
    val sentences = session.content.sentences.filter { it.source == session.point.source }
    var navigation by rememberSaveable { mutableStateOf(false) }
    var notices by rememberSaveable { mutableStateOf(false) }
    var requestedPage by remember { mutableStateOf<Int?>(null) }
    fun go(number: Int) {
        val target = session.content.sentences.first { it.source == "pdf:$number" }
        requestedPage = number
        model.navigationEnabled = true
        model.checkpoint(target.point())
    }
    Column(Modifier.fillMaxSize()) {
        FlowRow(Modifier.fillMaxWidth().padding(horizontal = 12.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            TextButton(onClick = { model.pauseNarration(); navigation = true }) { Text("Páginas e capítulos") }
            TextButton(onClick = { model.appearance(font = state.font - 0.1) }, enabled = state.font > 0.8,
                modifier = Modifier.semantics { contentDescription = "Diminuir fonte" }) { Text("A−") }
            TextButton(onClick = { model.appearance(font = state.font + 0.1) }, enabled = state.font < 2.0,
                modifier = Modifier.semantics { contentDescription = "Aumentar fonte" }) { Text("A+") }
            TextButton(onClick = { model.appearance(night = !state.night) }) { Text(if (state.night) "Papel" else "Noturno") }
        }
        Text("Página ${page.number} de ${pdf.pages.size} · PDF em fluxo", Modifier.padding(horizontal = 20.dp),
            style = MaterialTheme.typography.labelLarge)
        Text("Destaque por sentença no texto extraído, sem correspondência com a diagramação original ou realce por palavra.",
            Modifier.padding(horizontal = 20.dp), style = MaterialTheme.typography.bodySmall)
        TextButton(onClick = { model.pauseNarration(); notices = true }, Modifier.padding(horizontal = 12.dp)) {
            Text(pdf.narrationStopPage?.let { "Conferir extração · áudio limitado antes da página $it" } ?: "Conferir extração")
        }
        if (page.problems.isNotEmpty()) Text(page.problems.joinToString(" ") { it.label },
            Modifier.padding(horizontal = 20.dp, vertical = 8.dp), color = MaterialTheme.colorScheme.error)
        state.error?.let { Text(it, Modifier.padding(20.dp), color = MaterialTheme.colorScheme.error) }
        NarrationControls(narration, state.voice, model::narrate, model::pauseNarration,
            model::restartSentence, model::narratePrepared, format = "PDF")
        PreparationControls(preparation, session, model::prepare, model::resumePreparation,
            model::cancelPreparation, { model.narratePrepared() }, state.error)
        key(page.number) {
            val list = rememberLazyListState(initialFirstVisibleItemIndex = sentences.indexOfFirst { it.point() == session.point.contentPoint() }.coerceAtLeast(0))
            LaunchedEffect(presentation, session.point.contentPoint(), state.font, state.night) {
                val request = presentation
                val index = sentences.indexOfFirst { it.point() == request?.point }
                if (narration.active && index >= 0 && request?.point == session.point.contentPoint()) {
                    list.scrollToItem(index)
                    withFrameNanos { }
                    request.ready.complete(Unit)
                }
            }
            LaunchedEffect(requestedPage) {
                if (requestedPage == page.number) {
                    list.scrollToItem(0)
                    requestedPage = null
                }
            }
            LaunchedEffect(list) {
                snapshotFlow { list.firstVisibleItemIndex to list.isScrollInProgress }.collect { (index, scrolling) ->
                    if (scrolling && model.navigationEnabled && model.state.value.note == null) model.checkpoint(sentences[index].point())
                }
            }
            LazyColumn(state = list, modifier = Modifier.weight(1f).fillMaxWidth().pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    model.pauseNarration()
                    model.navigationEnabled = true
                }
            }, contentPadding = PaddingValues(horizontal = 24.dp, vertical = 20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                itemsIndexed(sentences) { _, sentence ->
                    val audible = narration.audible?.contentPoint() == sentence.point()
                    Text(sentence.text, fontSize = (20 * state.font).sp, lineHeight = (31 * state.font).sp,
                        color = if (audible) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.fillMaxWidth()
                            .background(if (audible) MaterialTheme.colorScheme.primaryContainer else androidx.compose.ui.graphics.Color.Transparent)
                            .semantics { selected = audible }
                            .clickable(onClickLabel = "Guardar ponto nesta frase") {
                            model.navigationEnabled = true
                            model.checkpoint(sentence.point())
                        })
                }
            }
        }
        if (pdf.notes[page.number].orEmpty().isNotEmpty()) TextButton(onClick = { model.note(pdf.notes[page.number]!!.joinToString("\n\n")) },
            Modifier.padding(horizontal = 12.dp)) { Text("Notas desta página") }
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            TextButton(onClick = { model.pauseNarration(); go(page.number - 1) }, enabled = page.number > 1) { Text("Página anterior") }
            TextButton(onClick = { model.pauseNarration(); go(page.number + 1) }, enabled = page.number < pdf.pages.size) { Text("Próxima página") }
        }
    }
    if (navigation) AlertDialog(onDismissRequest = { navigation = false }, title = { Text("Páginas e capítulos") },
        text = { Column(Modifier.verticalScroll(rememberScrollState())) {
            pdf.chapters.forEach { chapter -> TextButton(onClick = { go(chapter.page); navigation = false }) { Text(chapter.title) } }
            pdf.pages.forEach { entry -> TextButton(onClick = { go(entry.number); navigation = false }) {
                Text("Página ${entry.number}${if (entry.problems.isNotEmpty()) " · conferir" else ""}")
            } }
        } }, confirmButton = { TextButton(onClick = { navigation = false }) { Text("Fechar páginas") } })
    if (notices) AlertDialog(onDismissRequest = { notices = false }, title = { Text("Conferir a extração") }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Os avisos indicam problemas detectados, sem garantir que todos foram encontrados. Confira o original; se necessário, volte ao livro e substitua o arquivo. Cadastro e dados serão preservados. Não há OCR.")
            if (pdf.narrationStopPage == null) Text("Nenhum problema foi detectado pelas verificações disponíveis. Isso não comprova fidelidade ao original. Notas desenhadas como texto comum e hifens ambíguos são preservados no fluxo; anotações identificadas ficam sob demanda.")
            pdf.pages.filter { it.problems.isNotEmpty() }.forEach { entry ->
                TextButton(onClick = { go(entry.number); notices = false }) { Text("Página ${entry.number}: ${entry.problems.joinToString { it.label }}") }
            }
            if (pdf.narrationStopPage != null) Text("A leitura visual continua disponível. O áudio para antes da primeira página sinalizada, mesmo ao navegar depois dela. Para substituir o arquivo, volte ao livro; cadastro, avaliações e histórico serão preservados.")
        }
    }, confirmButton = { TextButton(onClick = { notices = false }) { Text("Voltar à leitura") } })
}

private val PdfProblem.label: String get() = when (this) {
    PdfProblem.NO_TEXT -> "Página sem texto extraível."
    PdfProblem.EXTRACTION -> "Falha ou caracteres problemáticos na extração."
    PdfProblem.ORDER -> "Ordem ou colunas suspeitas; confira o original."
}
