package br.com.voxlibris.ui

import android.graphics.BitmapFactory
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.core.view.WindowCompat
import android.app.Activity
import android.content.Intent
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import br.com.voxlibris.ReaderActivity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import br.com.voxlibris.catalog.*
import br.com.voxlibris.profile.ContextScope

private val Paper = lightColorScheme(
    primary = Color(0xFFA33A22), onPrimary = Color(0xFFFFF8EC),
    primaryContainer = Color(0xFFF0DFD6), onPrimaryContainer = Color(0xFF57200F),
    background = Color(0xFFF6F1E5), onBackground = Color(0xFF171310),
    surface = Color(0xFFF6F1E5), onSurface = Color(0xFF171310),
    surfaceVariant = Color(0xFFEDE5D3), onSurfaceVariant = Color(0xFF6B6152),
    secondaryContainer = Color(0xFFEDE5D3), onSecondaryContainer = Color(0xFF171310),
    secondary = Color(0xFF6B6152), onSecondary = Color(0xFFFFF8EC),
    surfaceTint = Color(0xFFA33A22), surfaceBright = Color(0xFFFFFCF4), surfaceDim = Color(0xFFE5DDCD),
    surfaceContainerLowest = Color(0xFFFFFCF4), surfaceContainerLow = Color(0xFFF6F1E5),
    surfaceContainer = Color(0xFFF0E9DA), surfaceContainerHigh = Color(0xFFEDE5D3),
    surfaceContainerHighest = Color(0xFFE5DDCD),
    outline = Color(0xFF81735F), outlineVariant = Color(0xFFDDD2BA), error = Color(0xFF9B2C1C),
)
private val Night = darkColorScheme(
    primary = Color(0xFFE4815F), onPrimary = Color(0xFF1B120D),
    primaryContainer = Color(0xFF33241C), onPrimaryContainer = Color(0xFFF2EAD8),
    background = Color(0xFF12100D), onBackground = Color(0xFFF2EAD8),
    surface = Color(0xFF12100D), onSurface = Color(0xFFF2EAD8),
    surfaceVariant = Color(0xFF28221B), onSurfaceVariant = Color(0xFFBDB09A),
    secondaryContainer = Color(0xFF28221B), onSecondaryContainer = Color(0xFFF2EAD8),
    secondary = Color(0xFFBDB09A), onSecondary = Color(0xFF1B120D),
    surfaceTint = Color(0xFFE4815F), surfaceBright = Color(0xFF332B22), surfaceDim = Color(0xFF12100D),
    surfaceContainerLowest = Color(0xFF0C0A08), surfaceContainerLow = Color(0xFF1D1914),
    surfaceContainer = Color(0xFF211C16), surfaceContainerHigh = Color(0xFF28221B),
    surfaceContainerHighest = Color(0xFF332B22),
    outline = Color(0xFF93836C), outlineVariant = Color(0xFF372E24), error = Color(0xFFE58B77),
)
private val AppTypography = Typography().let {
    it.copy(headlineLarge = it.headlineLarge.copy(fontFamily = FontFamily.Serif),
        headlineMedium = it.headlineMedium.copy(fontFamily = FontFamily.Serif),
        titleLarge = it.titleLarge.copy(fontFamily = FontFamily.Serif))
}
private val Destinations = listOf(
    "Início" to Icons.Default.Home, "Acervo" to Icons.Default.List,
    "Descobrir" to Icons.Default.Search, "Perfil" to Icons.Default.Person,
)

@Composable
internal fun ReaderTheme(night: Boolean, content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (night) Night else Paper, typography = AppTypography, content = content)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VoxLibrisApp(model: CatalogViewModel, accessModel: AccessViewModel = viewModel(),
    conversationModel: ConversationViewModel = viewModel(factory = ConversationViewModel.factory(model)),
    recommendationModel: RecommendationViewModel = viewModel(factory = RecommendationViewModel.factory(model)),
    openAccessUrl: ((String) -> Unit)? = null) {
    val state by model.state.collectAsStateWithLifecycle()
    val conversationState by conversationModel.state.collectAsStateWithLifecycle()
    val recommendationState by recommendationModel.state.collectAsStateWithLifecycle()
    val lifecycle = LocalLifecycleOwner.current
    DisposableEffect(lifecycle, model) {
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_RESUME) model.refreshDocuments() }
        lifecycle.lifecycle.addObserver(observer)
        onDispose { lifecycle.lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(state.requestContext) { recommendationModel.contextChanged(state.requestContext) }
    LaunchedEffect(state.page, state.draft) {
        if (state.page == "Descobrir" && state.draft == null) recommendationModel.reload()
    }
    val view = LocalView.current
    SideEffect {
        (view.context as? Activity)?.window?.let { window ->
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = !state.night
                isAppearanceLightNavigationBars = !state.night
            }
        }
    }
    var confirmLeave by rememberSaveable { mutableStateOf(false) }
    fun back() {
        if (conversationState.open) { conversationModel.back(); return }
        if (state.page == "Descobrir" && recommendationState.preview != null) { recommendationModel.editPreview(); return }
        if (state.draft != null || state.readingDraft != null || state.ratingDraft != null ||
            state.profileDraft != null || state.contextDraft != null) confirmLeave = true else model.back()
    }
    MaterialTheme(colorScheme = if (state.night) Night else Paper, typography = AppTypography) {
        BackHandler(enabled = conversationState.open || state.draft != null || state.selected != null || state.page != "Início") {
            if (!state.busy && !state.loading) back()
        }
        val root = !conversationState.open && state.draft == null && state.selected == null && state.profileDraft == null && state.contextDraft == null
        BoxWithConstraints {
            val rail = maxWidth >= 600.dp
            Row(Modifier.fillMaxSize()) {
                if (root && rail) NavigationRail {
                    Destinations.forEach { (label, icon) ->
                        NavigationRailItem(selected = state.page == label, onClick = { model.navigate(label) }, enabled = !state.busy && !state.loading,
                            icon = { Icon(icon, null) }, label = { Text(label) })
                    }
                }
                Scaffold(
                    topBar = {
                        TopAppBar(title = {
                            Text(when { conversationState.open -> "Conversas e análises"
                                state.draft != null -> if (state.editingId == null) "Cadastrar livro" else "Editar livro"
                                state.profileDraft != null -> "Editar interesses"
                                state.contextDraft != null -> "Editar contexto"
                                state.selected != null -> "Detalhes do livro"
                                else -> state.page }, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }, navigationIcon = {
                            if (!root) IconButton(onClick = ::back, enabled = !state.busy && !state.loading) {
                                Icon(Icons.AutoMirrored.Filled.ArrowBack, "Voltar")
                            }
                        })
                    },
                    bottomBar = {
                        if (root && !rail) NavigationBar {
                            Destinations.forEach { (label, icon) ->
                                NavigationBarItem(selected = state.page == label, onClick = { model.navigate(label) }, enabled = !state.busy && !state.loading,
                                    icon = { Icon(icon, null) }, label = { Text(label) })
                            }
                        }
                    },
                    floatingActionButton = {
                        if (root && state.page == "Acervo" && !state.loading && state.loadError == null && state.error == null)
                            ExtendedFloatingActionButton(onClick = { model.edit() }, icon = { Icon(Icons.Default.Add, null) }, text = { Text("Cadastrar livro") })
                    },
                ) { insets ->
                    Column(Modifier.fillMaxSize().padding(insets).imePadding()) {
                        if (state.loadError != null) ErrorMessage(state.loadError!!)
                        if (state.error != null) ErrorMessage(state.error!!)
                        state.storageMessage?.let { message ->
                            Text(message, Modifier.fillMaxWidth().padding(16.dp).semantics { liveRegion = LiveRegionMode.Polite })
                        }
                        if (state.busy && state.draft == null) LinearProgressIndicator(Modifier.fillMaxWidth())
                        when {
                            conversationState.open -> ConversationScreen(conversationState, conversationModel)
                            state.loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                CircularProgressIndicator(Modifier.semantics { contentDescription = "Abrindo acervo" })
                            }
                            state.draft != null -> BookForm(state, model)
                            state.profileDraft != null -> ProfileForm(state, model)
                            state.contextDraft != null -> ContextForm(state, model)
                            state.loadError != null ->
                                TextButton(onClick = model::reload, modifier = Modifier.padding(16.dp)) { Text("Tentar abrir acervo novamente") }
                            state.selected != null -> BookDetails(state, model)
                            else -> when (state.page) {
                                "Início" -> Home(state, onCatalog = { model.navigate("Acervo") }, onAdd = { model.edit() })
                                "Acervo" -> CatalogList(state, model)
                                "Armazenamento" -> StorageScreen(state, model)
                                "Descobrir" -> RecommendationScreen(state, recommendationState, recommendationModel,
                                    onWantToRead = model::wantToRead, onOpenBook = model::open) {
                                    model.editContext(ContextScope.Request)
                                }
                                "Perfil" -> ProfileScreen(state, model, conversationModel::open) {
                                    BackupControls(viewModel(factory = BackupViewModel.factory(model)))
                                    RestoreControls(viewModel(factory = RestoreViewModel.factory(model)))
                                    HorizontalDivider()
                                    VoiceControls()
                                    HorizontalDivider()
                                    AccessControls(accessModel, openAccessUrl)
                                }
                            }
                        }
                    }
                }
            }
        }
        StorageRemovalDialog(state, model)
        if (state.restartProfile) AlertDialog(
            onDismissRequest = { model.confirmRestartProfile(false) },
            title = { Text("Recomeçar seu perfil?") },
            text = { Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Seus interesses, temas, referências e interpretações aceitas ou pendentes serão apagados. Recusas anteriores continuam guardadas para não voltarem automaticamente.")
                Text("Acervo, avaliações, histórico, contextos pontuais e aparência serão preservados. Nenhuma análise ou transmissão será iniciada.")
                state.error?.let { ErrorMessage(it) }
            } },
            confirmButton = { TextButton(onClick = model::restartProfile, enabled = !state.busy) { Text("Confirmar recomeço") } },
            dismissButton = { TextButton(onClick = { model.confirmRestartProfile(false) }, enabled = !state.busy) { Text("Manter meu perfil") } },
        )
        if (state.deleteLibraryId != null) AlertDialog(
            onDismissRequest = { model.confirmDeleteLibrary(null) },
            title = { Text("Excluir coleção?") },
            text = { Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                val library = state.libraries.firstOrNull { it.id == state.deleteLibraryId }
                Text("Excluir a biblioteca ‘${library?.name.orEmpty()}’ remove a coleção, seu contexto e suas associações. Os livros e seus dados permanecem em Todos os livros. Excluir livro do acervo é uma ação diferente.")
                state.error?.let { ErrorMessage(it) }
            } },
            confirmButton = { TextButton(onClick = model::deleteLibrary, enabled = !state.busy) { Text("Excluir somente a coleção") } },
            dismissButton = { TextButton(onClick = { model.confirmDeleteLibrary(null) }, enabled = !state.busy) { Text("Cancelar") } })
        if (confirmLeave) AlertDialog(onDismissRequest = { confirmLeave = false },
            title = { Text(when { state.ratingDraft != null -> "Sair da avaliação?"
                state.profileDraft != null -> "Sair da edição do perfil?"
                state.contextDraft != null -> "Sair da edição do contexto?"
                state.readingDraft != null -> "Sair da edição de leitura?"
                else -> "Sair do cadastro?" }) }, text = { Text("As alterações ainda não foram salvas.") },
            confirmButton = { TextButton(onClick = { confirmLeave = false; model.back() }) { Text("Descartar alterações") } },
            dismissButton = { TextButton(onClick = { confirmLeave = false }) { Text("Continuar editando") } })
        if (state.duplicates.isNotEmpty()) AlertDialog(onDismissRequest = model::cancelDuplicates,
            title = { Text("Possível duplicata") },
            text = { Column(Modifier.verticalScroll(rememberScrollState())) {
                Text("Já existe um cadastro semelhante:")
                state.duplicates.take(5).forEach { Text("${it.title} · ${it.author ?: "Autor desconhecido"}", Modifier.padding(top = 8.dp)) }
                Text("Se for outra edição ou tradução da mesma obra, você pode cancelar e editar o cadastro existente. Nenhum livro será unido automaticamente.", Modifier.padding(top = 16.dp))
            } },
            confirmButton = { TextButton(onClick = { model.save(allowDuplicate = true) }) { Text("Salvar separado") } },
            dismissButton = { TextButton(onClick = model::cancelDuplicates) { Text("Revisar cadastro") } })
    }
}

@Composable
private fun ErrorMessage(message: String) {
    Text(message, color = MaterialTheme.colorScheme.error,
        modifier = Modifier.fillMaxWidth().padding(16.dp).semantics { liveRegion = LiveRegionMode.Assertive })
}

@Composable
private fun EmptyPage(title: String, description: String, icon: ImageVector, action: @Composable () -> Unit = {}) {
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(24.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
        Icon(icon, null, Modifier.size(40.dp), tint = MaterialTheme.colorScheme.primary)
        Text(title, style = MaterialTheme.typography.headlineMedium)
        Text(description, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        action()
    }
}

@Composable
private fun Home(state: CatalogState, onCatalog: () -> Unit, onAdd: () -> Unit) {
    val count = state.books.size
    val context = LocalContext.current
    val resume = state.documents.firstOrNull { it.openedAt > 0 && !it.reviewRequired }
    val book = state.books.firstOrNull { it.id == resume?.bookId }
    EmptyPage("Sua próxima história começa aqui", "O VoxLibris guarda seus livros neste aparelho. Cadastre uma obra mesmo sem arquivo, internet ou acesso à IA.", Icons.Default.Home) {
        if (book != null) {
            Text(book.title, style = MaterialTheme.typography.titleLarge)
            Button(onClick = { context.startActivity(Intent(context, ReaderActivity::class.java).putExtra("bookId", book.id)) }) { Text("Retomar leitura") }
        } else Text("Nenhuma leitura para retomar. Adicione um EPUB ou PDF textual nos detalhes de um livro para ler offline.")
        Button(onClick = if (count == 0) onAdd else onCatalog) { Text(if (count == 0) "Cadastrar primeiro livro" else "Abrir acervo") }
    }
}

@Composable
private fun CatalogList(state: CatalogState, model: CatalogViewModel) {
    val collection = state.libraries.firstOrNull { it.id == state.collectionId }
    val books = if (collection == null) state.books else state.collectionBooks
    LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 100.dp),
        modifier = Modifier.testTag("catalog-list")) {
        item {
            Column(Modifier.padding(vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Bibliotecas", style = MaterialTheme.typography.headlineMedium)
                Text("Coleções temáticas dos seus livros. Um livro pode estar em várias bibliotecas ou em nenhuma.")
                OutlinedButton(onClick = { model.editLibrary() }, enabled = !state.busy) { Text("Nova biblioteca") }
                TextButton(onClick = { model.collection(null) }, enabled = !state.busy) { Text("Ver todos os livros") }
            }
        }
        if (state.libraryDraft != null) item { LibraryForm(state, model) }
        items(state.libraries, key = { "library-${it.id}" }) { library ->
            Row(Modifier.fillMaxWidth().heightIn(min = 56.dp)
                .selectable(selected = library.id == state.collectionId, enabled = !state.busy,
                    role = Role.RadioButton, onClick = { model.collection(library.id) }),
                verticalAlignment = Alignment.CenterVertically) {
                RadioButton(selected = library.id == state.collectionId, onClick = null, enabled = !state.busy)
                Text(library.name, Modifier.weight(1f).padding(vertical = 12.dp))
            }
        }
        if (collection != null) item {
            Column(Modifier.padding(vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = { model.editLibrary(collection) }, enabled = !state.busy) { Text("Renomear biblioteca") }
                Text("Contexto desta biblioteca", style = MaterialTheme.typography.titleMedium)
                Text(state.libraryContext.ifBlank { "Nenhum contexto informado." })
                TextButton(onClick = { model.editContext(ContextScope.Library(collection.id)) }, enabled = !state.busy) { Text("Editar contexto da biblioteca") }
                TextButton(onClick = { model.confirmDeleteLibrary(collection.id) }, enabled = !state.busy) { Text("Excluir coleção") }
                Text("Retirar da coleção preserva o livro. Para escolher associações, abra os detalhes do livro.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        item {
            HorizontalDivider()
            Text("${collection?.name ?: "Todos os livros"} · ${books.size}", Modifier.padding(vertical = 16.dp), style = MaterialTheme.typography.titleLarge)
            if (books.isEmpty()) Text(if (collection == null) "Seu acervo está vazio. Use Cadastrar livro para começar. Livros sem biblioteca ou arquivo também fazem parte do acervo."
                else "Esta biblioteca está vazia. Abra um livro em Todos os livros e escolha Organizar em bibliotecas.", Modifier.padding(bottom = 16.dp))
        }
        items(books, key = { it.id }) { book ->
            Row(Modifier.fillMaxWidth().clickable(enabled = !state.busy, onClickLabel = "Abrir detalhes de ${book.title}") { model.open(book) }
                .padding(vertical = 16.dp).semantics(mergeDescendants = true) {},
                horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Cover(book.metadata.cover, Modifier.size(48.dp, 68.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(book.title, style = MaterialTheme.typography.titleLarge)
                    Text(book.author ?: "Autor desconhecido", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(if (state.documents.any { it.bookId == book.id }) "${state.documents.first { it.bookId == book.id }.format} · leitura silenciosa" else "Sem arquivo · sem narração", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            HorizontalDivider()
        }
    }
}

@Composable
internal fun Cover(bytes: ByteArray?, modifier: Modifier = Modifier) {
    val bitmap = remember(bytes) { bytes?.let { BitmapFactory.decodeByteArray(it, 0, it.size)?.asImageBitmap() } }
    if (bitmap != null) Image(bitmap, "Capa do livro", modifier, contentScale = ContentScale.Fit)
    else Surface(modifier, color = MaterialTheme.colorScheme.surfaceVariant) {
        Box(contentAlignment = Alignment.Center) { Icon(Icons.Default.List, "Sem capa", tint = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
}

@Composable
private fun BookDetails(state: CatalogState, model: CatalogViewModel) {
    val book = state.selected!!
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
        Cover(book.metadata.cover, Modifier.size(100.dp, 144.dp))
        Text(book.title, style = MaterialTheme.typography.headlineLarge)
        Text(book.author ?: "Autor desconhecido", style = MaterialTheme.typography.titleMedium)
        OutlinedButton(onClick = { model.edit(book) }, enabled = !state.busy && state.membershipDraft == null && state.readingDraft == null && state.ratingDraft == null) { Icon(Icons.Default.Edit, null); Spacer(Modifier.width(8.dp)); Text("Editar livro") }
        BookRating(state, model)
        HorizontalDivider()
        BookReadings(state, model)
        HorizontalDivider()
        BookLibraries(state, model)
        HorizontalDivider()
        BookDocumentControls(state, model)
        HorizontalDivider()
        BookStorageControls(state, model)
        Text("Edições e traduções pertencem à mesma obra. Você pode corrigir os dados neste cadastro.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        val draft = book.metadata
        listOf("Sinopse" to draft.synopsis, "Gênero" to draft.genre, "Idioma" to draft.language,
            "Editora" to draft.publisher, "Ano" to draft.year, "ISBN" to draft.isbn,
            "Fonte bibliográfica escolhida" to draft.bibliographicSource).forEach { (label, value) ->
            if (value.isNotBlank()) Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(value, style = MaterialTheme.typography.bodyLarge)
            }
        }
    }
}

@Composable
private fun BookForm(state: CatalogState, model: CatalogViewModel) {
    val draft = state.draft!!
    val titleFocus = remember { FocusRequester() }
    val coverPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri -> uri?.let(model::importCover) }
    LaunchedEffect(state.invalidField) { if (state.invalidField == "title") titleFocus.requestFocus() }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text("Uma obra, com ou sem arquivo", style = MaterialTheme.typography.headlineMedium)
        Text("Só o título é obrigatório. Deixe a autoria vazia se for desconhecida. Os demais dados podem ser acrescentados depois.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        OutlinedTextField(value = draft.title, onValueChange = { model.change(draft.copy(title = it)) },
            label = { Text("Título (obrigatório)") }, isError = state.invalidField == "title",
            modifier = Modifier.fillMaxWidth().focusRequester(titleFocus), enabled = !state.busy)
        DraftField("Autoria (ou deixe desconhecida)", draft.author, state.busy) { model.change(draft.copy(author = it)) }
        BibliographicControls(state, model)
        Cover(draft.cover, Modifier.size(80.dp, 110.dp))
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { coverPicker.launch("image/*") }, enabled = !state.busy) { Text("Escolher capa") }
            if (draft.cover != null) TextButton(onClick = { model.change(draft.copy(cover = null)) }, enabled = !state.busy) { Text("Remover capa") }
        }
        DraftField("Sinopse (opcional)", draft.synopsis, state.busy, lines = 3) { model.change(draft.copy(synopsis = it)) }
        DraftField("Gênero (opcional)", draft.genre, state.busy) { model.change(draft.copy(genre = it)) }
        DraftField("Idioma (opcional)", draft.language, state.busy) { model.change(draft.copy(language = it)) }
        DraftField("Editora (opcional)", draft.publisher, state.busy) { model.change(draft.copy(publisher = it)) }
        DraftField("Ano (opcional)", draft.year, state.busy, keyboard = KeyboardType.Number) { model.change(draft.copy(year = it)) }
        DraftField("ISBN (opcional)", draft.isbn, state.busy) { model.change(draft.copy(isbn = it)) }
        if (state.suggestionId != null) {
            Text("Quero ler · escolher bibliotecas", style = MaterialTheme.typography.titleLarge)
            Text("Salvar incorpora a sugestão ao acervo como Quero ler e preserva a origem. Não atribui nota nem altera seu perfil.")
            if (state.libraries.isEmpty()) Text("Nenhuma biblioteca criada. Você poderá organizar o livro depois no Acervo.")
            state.libraries.forEach { library ->
                FilterChip(selected = library.id in state.suggestionLibraries,
                    onClick = { model.toggleSuggestionLibrary(library.id) }, enabled = !state.busy,
                    label = { Text(library.name) })
            }
        }
        Button(onClick = { model.save() }, enabled = !state.busy, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
            if (state.busy) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
            else Text("Salvar livro")
        }
    }
}

@Composable
private fun DraftField(label: String, value: String, busy: Boolean, lines: Int = 1, keyboard: KeyboardType = KeyboardType.Text, change: (String) -> Unit) {
    OutlinedTextField(value = value, onValueChange = change, label = { Text(label) },
        modifier = Modifier.fillMaxWidth(), enabled = !busy, minLines = lines,
        keyboardOptions = KeyboardOptions(keyboardType = keyboard))
}
