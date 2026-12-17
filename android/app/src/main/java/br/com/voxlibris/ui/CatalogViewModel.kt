package br.com.voxlibris.ui

import android.app.Application
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import br.com.voxlibris.access.ActiveDestination
import br.com.voxlibris.access.AiProvider
import br.com.voxlibris.access.GeminiModel
import br.com.voxlibris.catalog.*
import br.com.voxlibris.data.*
import br.com.voxlibris.profile.*
import br.com.voxlibris.recommendation.Recommendations
import br.com.voxlibris.recommendation.Suggestions
import br.com.voxlibris.recommendation.CatalogChoices
import br.com.voxlibris.reader.*
import android.provider.OpenableColumns
import java.io.File
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

data class CatalogState(
    val loading: Boolean = true,
    val loadError: String? = null,
    val books: List<Book> = emptyList(),
    val libraries: List<Library> = emptyList(),
    val collectionId: String? = null,
    val collectionBooks: List<Book> = emptyList(),
    val bookLibraries: List<Library> = emptyList(),
    val libraryDraft: String? = null,
    val libraryEditingId: String? = null,
    val membershipDraft: Set<String>? = null,
    val deleteLibraryId: String? = null,
    val night: Boolean = false,
    val page: String = "Início",
    val selected: Book? = null,
    val draft: BookDraft? = null,
    val editingId: String? = null,
    val suggestionId: String? = null,
    val suggestionLibraries: Set<String> = emptySet(),
    val busy: Boolean = false,
    val error: String? = null,
    val invalidField: String? = null,
    val duplicates: List<Book> = emptyList(),
    val readingHistory: ReadingHistory = ReadingHistory(),
    val readingDraft: ReadingDraft? = null,
    val rating: Rating = Rating(),
    val ratingDraft: RatingDraft? = null,
    val onlineSuggestions: Boolean = true,
    val searching: Boolean = false,
    val bibliographicSearch: BibliographicSearch? = null,
    val previewing: Boolean = false,
    val bibliographicPreview: BibliographicPreview? = null,
    val profile: ReaderProfile = ReaderProfile(),
    val profileDraft: DeclaredPreferences? = null,
    val contextDraft: ContextDraft? = null,
    val requestContext: String = "",
    val libraryContext: String = "",
    val restartProfile: Boolean = false,
    val documents: List<BookDocument> = emptyList(),
    val storageInventory: StorageInventory? = null,
    val storageMessage: String? = null,
    val removal: Removal? = null,
)

data class ContextDraft(val scope: ContextScope, val text: String)

class CatalogViewModel @JvmOverloads constructor(
    application: Application,
    private val database: CatalogDatabase = CatalogDatabase.open(application),
    private val bibliographicProvider: BibliographicProvider = OpenLibraryProvider(),
    private val storageRoot: File = application.filesDir,
) : AndroidViewModel(application) {
    private val catalog = Catalog(RoomBookStore(database))
    internal fun backups() = br.com.voxlibris.backup.Backups(RoomBackupSource(database, storageRoot),
        AndroidBackupReceipt(File(getApplication<Application>().noBackupFilesDir, "last-backup-revision")),
        File(getApplication<Application>().cacheDir, "backup-export"))
    internal fun backupChanges(): Flow<Unit> = RoomBackupSource(database, storageRoot).changes()
    internal fun restores() = br.com.voxlibris.backup.Restores(
        RoomRestoreStore(getApplication(), database, storageRoot,
            File(getApplication<Application>().noBackupFilesDir, "restore-recovery")),
        File(getApplication<Application>().cacheDir, "backup-restore"))
    internal fun restored() {
        searchJob?.cancel()
        previewJob?.cancel()
        mutable.value = CatalogState(page = "Perfil")
        reload()
    }
    private val libraries = Libraries(RoomLibraryStore(database))
    private val readings = Readings(RoomReadingStore(database))
    private val ratings = Ratings(RoomRatingStore(database))
    private val profiles = Profiles(RoomProfileStore(database))
    private val siwcStore = AndroidCredentialStore(application)
    private val geminiStore = AndroidGeminiCredentialStore(application)
    private val activeProviderStore = FileActiveProviderStore(application)
    private val storage = StorageManagement(RoomStorageStore(database, storageRoot, application.cacheDir))
    private val sessions = ReadingSessions(RoomSessionStore(database),
        PrivateDocuments(File(storageRoot, "documents")),
        BookFileReader(ReadiumPublications(application), PdfIndex(AndroidPdfExtractor(application))))
    internal fun profileConversations() = ProfileConversations(
        RoomConversationStore(database),
        RoutingProfileProvider(activeProviderStore, SiwcProfileProvider(siwcStore), GeminiProfileProvider(geminiStore)),
        onlineGenerations,
    )
    internal fun recommendations() = Recommendations(
        RoomRecommendationStore(database),
        RoutingRecommendationProvider(activeProviderStore, SiwcRecommendationProvider(siwcStore), GeminiRecommendationProvider(geminiStore)),
        OpenLibraryWikidataConfirmation(),
        CatalogKnownWorks(database),
        onlineGenerations,
        limitGuidance = {
            when (activeProviderStore.read()) {
                AiProvider.CHATGPT -> "os limites para apps nas configurações do ChatGPT"
                AiProvider.GEMINI -> "os limites e créditos no Google AI Studio"
            }
        },
    )
    internal suspend fun activeDestination(): ActiveDestination = when (activeProviderStore.read()) {
        AiProvider.CHATGPT -> ActiveDestination.CHATGPT_DEFAULT
        AiProvider.GEMINI -> {
            val model = try {
                GeminiModel.fromId(geminiStore.read()?.modelId)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                GeminiModel.DEFAULT
            }
            ActiveDestination.gemini(model)
        }
    }
    internal suspend fun recommendationProfile() = profiles.current()
    internal suspend fun recommendationContext() = profiles.context(ContextScope.Request)
    internal fun suggestions() = Suggestions(RoomRecommendationStore(database), catalog, libraries)
    internal fun catalogChoices() = CatalogChoices(catalog, libraries, readings, RoomRecommendationStore(database))
    private val mutable = MutableStateFlow(CatalogState(night = CatalogDatabase.readNightSync(application)))
    val state: StateFlow<CatalogState> = mutable.asStateFlow()
    private val bibliography = Bibliography(bibliographicProvider)
    private var searchJob: Job? = null
    private var previewJob: Job? = null
    private var searchGeneration = 0L
    private var draftRevision = 0L

    companion object { private val onlineGenerations = GenerationPolicy() }

    init { reload() }

    fun openStorage() {
        navigate("Armazenamento")
        refreshStorage()
    }

    fun refreshStorage() {
        if (state.value.busy) return
        viewModelScope.launch {
            try { val inventory = storage.inventory(); mutable.update { it.copy(storageInventory = inventory) } }
            catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) { mutable.update { it.copy(error = "Não foi possível medir o armazenamento. Toque em Atualizar espaço para tentar novamente.") } }
        }
    }

    fun confirmRemoval(removal: Removal?) {
        if (!state.value.busy && state.value.selected != null)
            mutable.update { it.copy(removal = removal, error = null, storageMessage = null) }
    }

    fun removeSelected() {
        val current = state.value
        val book = current.selected ?: return
        val removal = current.removal ?: return
        storageMutation(removal) { storage.remove(book.id, removal, confirmed = true) }
    }

    fun retryStorageCleanup() = storageMutation(null) { storage.retryCleanup() }

    private fun storageMutation(removal: Removal?, action: suspend () -> RemovalResult) {
        if (state.value.busy || state.value.loading) return
        mutable.update { it.copy(busy = true, error = null, storageMessage = null) }
        viewModelScope.launch {
            when (val result = action()) {
                is RemovalResult.Removed -> {
                    mutable.update { it.copy(removal = null,
                        selected = if (removal == Removal.BOOK) null else it.selected,
                        storageMessage = if (result.cleanupPending)
                            "Alteração salva. Alguns arquivos ainda ocupam espaço. Abra Armazenamento e toque em Tentar concluir limpeza."
                        else when (removal) {
                            Removal.AUDIO -> "Áudio preparado removido. Documento, cadastro, avaliação, histórico e ponto preservados. Você pode preparar o áudio novamente."
                            Removal.DOCUMENT -> "Arquivo removido. Livro, avaliação, histórico, ponto e áudio preparado preservados. Adicione o arquivo novamente para ler."
                            Removal.BOOK -> "Livro excluído deste aparelho. Perfil preservado. Backups e dados no provedor não foram apagados."
                            null -> "Limpeza concluída."
                        }) }
                    try { refresh() }
                    catch (cancelled: CancellationException) { throw cancelled }
                    catch (_: Exception) { mutable.update { it.copy(loadError = "Alteração salva. Toque em Tentar abrir acervo novamente para atualizar a tela.") } }
                }
                RemovalResult.Busy -> mutable.update { it.copy(removal = null,
                    error = "Há uma leitura, importação ou preparo em uso. Feche o leitor e aguarde a operação terminar antes de remover dados.") }
                RemovalResult.MissingBook -> mutable.update { it.copy(removal = null, error = "Livro indisponível. Abra o acervo novamente.") }
                RemovalResult.ConfirmationRequired -> mutable.update { it.copy(error = "Confirme as perdas para excluir o livro.") }
                RemovalResult.Failed -> mutable.update { it.copy(removal = null,
                    error = "Não foi possível remover os dados. Confira o espaço e tente novamente. Os registros e arquivos anteriores foram preservados.") }
            }
            mutable.update { it.copy(busy = false) }
            refreshStorage()
        }
    }

    fun reload() {
        mutable.update { it.copy(loading = true, loadError = null, error = null) }
        viewModelScope.launch {
            try {
                refresh()
            } catch (cancelled: CancellationException) { throw cancelled
            } catch (_: Exception) {
                mutable.update { it.copy(loading = false, loadError = "Não foi possível abrir o acervo. Tente novamente. Seus dados não foram apagados.") }
            }
        }
    }

    private suspend fun refresh() {
        val current = state.value
        val books = catalog.books()
        val collections = libraries.collections()
        val collectionId = current.collectionId?.takeIf { id -> collections.any { it.id == id } }
        val collectionBooks = collectionId?.let { libraries.books(it) }.orEmpty()
        val bookLibraries = current.selected?.let { libraries.forBook(it.id) }.orEmpty()
        val night = catalog.night()
        val readingHistory = current.selected?.let { readings.history(it.id) } ?: ReadingHistory()
        val rating = current.selected?.let { ratings.current(it.id) } ?: Rating()
        val profile = profiles.current()
        val requestContext = profiles.context(ContextScope.Request)
        val libraryContext = collectionId?.let { profiles.context(ContextScope.Library(it)) }.orEmpty()
        val documents = sessions.documents()
        mutable.update { it.copy(books = books, libraries = collections, collectionId = collectionId,
            collectionBooks = collectionBooks, bookLibraries = bookLibraries, readingHistory = readingHistory,
            rating = rating, night = night, loading = false, loadError = null,
            profile = profile, requestContext = requestContext, libraryContext = libraryContext, documents = documents) }
    }

    fun refreshDocuments() {
        viewModelScope.launch {
            try { val documents = sessions.documents(); mutable.update { it.copy(documents = documents) } }
            catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) { mutable.update { it.copy(error = "Não foi possível consultar os arquivos. Abra o acervo novamente.") } }
        }
    }

    fun importDocument(uri: Uri) {
        val book = state.value.selected ?: return
        if (state.value.busy) return
        mutable.update { it.copy(busy = true, error = null) }
        viewModelScope.launch {
            val resolver = getApplication<Application>().contentResolver
            val result = try {
                val name = withContext(Dispatchers.IO) {
                    resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
                        if (it.moveToFirst()) it.getString(0) else null
                    } ?: "Livro.epub"
                }
                sessions.import(book.id, name) { resolver.openInputStream(uri) ?: error("Arquivo indisponível") }
            } catch (cancelled: CancellationException) { throw cancelled
            } catch (_: Exception) { ImportResult.Failed }
            if (result is ImportResult.Imported) {
                refreshDocuments()
                mutable.update { it.copy(busy = false) }
            } else mutable.update { it.copy(busy = false, error = "Não foi possível importar o arquivo. Confira o espaço e escolha um EPUB válido ou PDF textual sem senha. O arquivo e os dados anteriores foram preservados.") }
        }
    }

    fun editProfile() {
        if (state.value.busy || state.value.loading || state.value.loadError != null) return
        mutable.update { it.copy(profileDraft = it.profile.declared, error = null) }
    }
    fun changeProfile(draft: DeclaredPreferences) {
        if (!state.value.busy) mutable.update { it.copy(profileDraft = draft, error = null) }
    }
    fun editContext(scope: ContextScope) {
        val current = state.value
        if (current.busy || current.loading || current.loadError != null) return
        if (scope is ContextScope.Library && scope.id != current.collectionId) return
        mutable.update { it.copy(contextDraft = ContextDraft(scope,
            if (scope == ContextScope.Request) current.requestContext else current.libraryContext), error = null) }
    }
    fun changeContext(text: String) {
        if (!state.value.busy) mutable.update { it.copy(contextDraft = it.contextDraft?.copy(text = text), error = null) }
    }
    fun confirmRestartProfile(show: Boolean) {
        if (!state.value.busy && !state.value.loading && state.value.loadError == null)
            mutable.update { it.copy(restartProfile = show, error = null) }
    }
    fun saveProfile() {
        val draft = state.value.profileDraft ?: return
        profileMutation { profiles.save(draft) }
    }
    fun saveContext() {
        val draft = state.value.contextDraft ?: return
        profileMutation { profiles.saveContext(draft.scope, draft.text) }
    }
    fun restartProfile() {
        if (!state.value.restartProfile) return
        profileMutation { profiles.restart(confirmed = true) }
    }
    private fun profileMutation(action: suspend () -> ProfileResult) {
        if (state.value.busy || state.value.loading) return
        mutable.update { it.copy(busy = true, error = null) }
        viewModelScope.launch {
            when (action()) {
                ProfileResult.Saved -> {
                    mutable.update { it.copy(profileDraft = null, contextDraft = null, restartProfile = false) }
                    try { refresh() }
                    catch (cancelled: CancellationException) { throw cancelled }
                    catch (_: Exception) { mutable.update { it.copy(loading = false,
                        loadError = "Alteração salva. Não foi possível atualizar a tela. Toque em Tentar abrir acervo novamente.") } }
                    mutable.update { it.copy(busy = false) }
                }
                ProfileResult.MissingLibrary -> mutable.update { it.copy(busy = false,
                    error = "Esta biblioteca não está disponível. Cancele e abra o acervo novamente.") }
                ProfileResult.ConfirmationRequired -> mutable.update { it.copy(busy = false,
                    error = "Confirme a decisão de recomeçar o perfil para continuar.") }
                ProfileResult.Failed -> mutable.update { it.copy(busy = false,
                    error = "Não foi possível salvar. Libere espaço e tente novamente. Suas alterações continuam aqui.") }
            }
        }
    }

    fun collection(id: String?) {
        if (state.value.busy || state.value.loading) return
        mutable.update { it.copy(collectionId = id, libraryDraft = null, libraryEditingId = null) }
        reload()
    }

    fun editLibrary(library: Library? = null) {
        if (state.value.busy) return
        mutable.update { it.copy(libraryDraft = library?.name.orEmpty(), libraryEditingId = library?.id, error = null) }
    }
    fun changeLibrary(name: String) { mutable.update { it.copy(libraryDraft = name, error = null) } }
    fun cancelLibrary() { if (!state.value.busy) mutable.update { it.copy(libraryDraft = null, libraryEditingId = null, error = null) } }
    fun saveLibrary() {
        val current = state.value
        val name = current.libraryDraft ?: return
        libraryMutation { libraries.save(name, current.libraryEditingId) }
    }
    fun confirmDeleteLibrary(id: String?) { if (!state.value.busy) mutable.update { it.copy(deleteLibraryId = id) } }
    fun deleteLibrary() {
        val id = state.value.deleteLibraryId ?: return
        libraryMutation { libraries.delete(id) }
    }
    fun organize() {
        if (!state.value.busy && state.value.ratingDraft == null) mutable.update { it.copy(membershipDraft = it.bookLibraries.map { library -> library.id }.toSet(), error = null) }
    }
    fun toggleMembership(id: String) {
        if (state.value.busy) return
        mutable.update { current -> current.copy(membershipDraft = current.membershipDraft?.let { if (id in it) it - id else it + id }) }
    }
    fun cancelMemberships() { if (!state.value.busy) mutable.update { it.copy(membershipDraft = null, error = null) } }
    fun saveMemberships() {
        val current = state.value
        val book = current.selected ?: return
        val ids = current.membershipDraft ?: return
        libraryMutation { libraries.setMemberships(book.id, ids) }
    }

    private fun libraryMutation(action: suspend () -> LibraryResult) {
        if (state.value.busy || state.value.loading) return
        mutable.update { it.copy(busy = true, error = null) }
        viewModelScope.launch {
            when (action()) {
                is LibraryResult.Saved, LibraryResult.Changed -> {
                    mutable.update { it.copy(libraryDraft = null, libraryEditingId = null,
                        membershipDraft = null, deleteLibraryId = null) }
                    try { refresh() }
                    catch (cancelled: CancellationException) { throw cancelled }
                    catch (_: Exception) {
                        mutable.update { it.copy(loadError = "Alteração salva. Não foi possível atualizar a tela. Toque em Tentar abrir acervo novamente.", loading = false) }
                    }
                    mutable.update { it.copy(busy = false) }
                }
                LibraryResult.Invalid -> mutable.update { it.copy(busy = false, error = "Informe o nome da biblioteca para salvar.") }
                LibraryResult.Missing -> mutable.update { it.copy(busy = false, error = "Livro ou biblioteca indisponível. Cancele a edição e abra o acervo novamente.") }
                LibraryResult.Failed -> mutable.update { it.copy(busy = false, error = "Não foi possível alterar as bibliotecas. Libere espaço e tente novamente. Suas escolhas continuam aqui.") }
            }
        }
    }

    fun navigate(page: String) {
        if (state.value.busy || state.value.loading || state.value.profileDraft != null || state.value.contextDraft != null) return
        mutable.update { it.copy(page = page, selected = null, error = null, removal = null, storageMessage = null, libraryDraft = null, membershipDraft = null, readingDraft = null, ratingDraft = null) }
    }
    fun open(book: Book) {
        if (state.value.busy || state.value.loading) return
        mutable.update { it.copy(selected = book, bookLibraries = emptyList(), readingHistory = ReadingHistory(), readingDraft = null,
            rating = Rating(), ratingDraft = null, error = null, libraryDraft = null, storageMessage = null) }
        reload()
    }
    fun edit(book: Book? = null) {
        if (state.value.busy || state.value.loading || state.value.ratingDraft != null) return
        stopBibliography()
        mutable.update { it.copy(draft = book?.metadata ?: BookDraft(), editingId = book?.id, suggestionId = null,
            suggestionLibraries = emptySet(),
            error = null, invalidField = null, duplicates = emptyList()) }
    }
    fun wantToRead(id: String) {
        if (state.value.busy || state.value.loading) return
        stopBibliography()
        mutable.update { it.copy(busy = true, error = null) }
        viewModelScope.launch {
            try {
                val draft = suggestions().registration(id)
                mutable.update { it.copy(busy = false, draft = draft, editingId = null,
                    suggestionId = if (draft != null) id else null, suggestionLibraries = emptySet(),
                    onlineSuggestions = false, invalidField = null, duplicates = emptyList(),
                    error = if (draft == null) "Esta sugestão não está disponível para cadastro. Atualize as listas." else null) }
            } catch (cancelled: CancellationException) { throw cancelled
            } catch (_: Exception) {
                mutable.update { it.copy(busy = false, error = "Não foi possível abrir a sugestão. Tente novamente.") }
            }
        }
    }
    fun toggleSuggestionLibrary(id: String) {
        if (!state.value.busy) mutable.update { it.copy(suggestionLibraries =
            if (id in it.suggestionLibraries) it.suggestionLibraries - id else it.suggestionLibraries + id) }
    }
    fun change(draft: BookDraft) {
        val current = state.value
        if (current.busy || current.draft == null) return
        draftRevision++
        previewJob?.cancel()
        mutable.update { it.copy(draft = draft, error = null, invalidField = null, duplicates = emptyList(),
            previewing = false, bibliographicPreview = null) }
        if (query(draft) != query(current.draft)) searchBibliography()
    }

    fun onlineSuggestions(enabled: Boolean) {
        if (state.value.busy) return
        stopBibliography()
        mutable.update { it.copy(onlineSuggestions = enabled) }
        if (enabled) searchBibliography()
    }

    fun searchBibliography() {
        val current = state.value
        val draft = current.draft ?: return
        searchJob?.cancel()
        val generation = ++searchGeneration
        mutable.update { it.copy(bibliographicSearch = null, searching = false) }
        if (!current.onlineSuggestions || current.busy) return
        val query = query(draft)
        if (query.title.trim().length < 3 && query.author.trim().length < 3 && query.isbn.trim().length < 3) return
        searchJob = viewModelScope.launch {
            delay(800)
            if (generation != searchGeneration) return@launch
            mutable.update { it.copy(searching = true) }
            val result = bibliography.search(query)
            if (generation == searchGeneration && state.value.draft != null)
                mutable.update { it.copy(searching = false, bibliographicSearch = result) }
        }
    }

    fun previewBibliography(match: BibliographicMatch) {
        val current = state.value
        if (current.busy || current.draft == null || !current.onlineSuggestions ||
            (current.bibliographicSearch as? BibliographicSearch.Found)?.matches?.contains(match) != true) return
        previewJob?.cancel()
        val revision = ++draftRevision
        mutable.update { it.copy(previewing = true, bibliographicPreview = null) }
        previewJob = viewModelScope.launch {
            val preview = bibliography.preview(match)
            if (revision == draftRevision && state.value.draft != null && !state.value.busy)
                mutable.update { it.copy(previewing = false, bibliographicPreview = preview) }
        }
    }

    fun cancelBibliographicPreview() {
        draftRevision++
        previewJob?.cancel()
        mutable.update { it.copy(previewing = false, bibliographicPreview = null) }
    }

    fun incorporateBibliography(useCover: Boolean) {
        val current = state.value
        val draft = current.draft ?: return
        val preview = current.bibliographicPreview ?: return
        if (current.busy) return
        val reviewed = bibliography.incorporate(draft, preview, useCover)
        stopBibliography()
        mutable.update { it.copy(draft = reviewed, error = null, invalidField = null, duplicates = emptyList()) }
    }

    private fun query(draft: BookDraft) = BibliographicQuery(draft.title, draft.author, draft.isbn)

    private fun stopBibliography() {
        searchGeneration++
        draftRevision++
        searchJob?.cancel()
        previewJob?.cancel()
        mutable.update { it.copy(searching = false, bibliographicSearch = null, previewing = false, bibliographicPreview = null) }
    }
    fun cancelDuplicates() { mutable.update { it.copy(duplicates = emptyList()) } }
    fun back() {
        if (state.value.busy || state.value.loading) return
        if (state.value.draft != null) stopBibliography()
        mutable.update {
            when {
                it.profileDraft != null -> it.copy(profileDraft = null, error = null)
                it.contextDraft != null -> it.copy(contextDraft = null, error = null)
                it.ratingDraft != null -> it.copy(ratingDraft = null, error = null)
                it.readingDraft != null -> it.copy(readingDraft = null, error = null)
                it.membershipDraft != null -> it.copy(membershipDraft = null, error = null)
                it.libraryDraft != null -> it.copy(libraryDraft = null, libraryEditingId = null, error = null)
                it.draft != null -> it.copy(draft = null, editingId = null, suggestionId = null,
                    suggestionLibraries = emptySet(), error = null, invalidField = null, duplicates = emptyList())
                it.selected != null -> it.copy(selected = null, error = null)
                else -> it.copy(page = "Início", error = null)
            }
        }
    }

    fun save(allowDuplicate: Boolean = false) {
        val current = state.value
        val draft = current.draft ?: return
        if (current.busy) return
        stopBibliography()
        mutable.update { it.copy(busy = true, error = null, duplicates = emptyList()) }
        viewModelScope.launch {
            val saved = current.suggestionId?.let { suggestions().incorporate(it, draft, current.suggestionLibraries, allowDuplicate) }
                ?: catalog.save(draft, current.editingId, allowDuplicate)
            when (val result = saved) {
                is SaveResult.Saved -> {
                    // A successful commit is never reported as a failed write if a later refresh fails.
                    mutable.update { it.copy(busy = false, draft = null, editingId = null, suggestionId = null, suggestionLibraries = emptySet(),
                        selected = result.book, page = "Acervo", invalidField = null,
                        readingHistory = if (current.editingId == null) ReadingHistory() else it.readingHistory,
                        rating = if (current.editingId == null) Rating() else it.rating,
                        bookLibraries = if (current.suggestionId != null) it.libraries.filter { library -> library.id in current.suggestionLibraries }
                            else if (current.editingId == null) emptyList() else it.bookLibraries,
                        collectionId = if (current.editingId == null) null else it.collectionId,
                        collectionBooks = it.collectionBooks.map { book -> if (book.id == result.book.id) result.book else book }.sortedBy { book -> book.title.lowercase() },
                        books = (it.books.filterNot { book -> book.id == result.book.id } + result.book).sortedBy { book -> book.title.lowercase() }) }
                }
                is SaveResult.Invalid -> mutable.update { it.copy(busy = false, error = result.message, invalidField = result.field) }
                is SaveResult.Duplicate -> mutable.update { it.copy(busy = false, duplicates = result.candidates) }
                SaveResult.Missing -> mutable.update { it.copy(busy = false, error = "Este livro não está disponível. Volte ao acervo e abra o cadastro novamente.") }
                SaveResult.Failed -> mutable.update { it.copy(busy = false, error = "Não foi possível salvar. Libere espaço no aparelho e toque em Salvar livro para tentar novamente. Suas alterações continuam aqui.") }
            }
        }
    }

    fun editReading(mode: ReadingEditMode, record: ReadingRecord? = null) {
        val current = state.value
        if (current.busy || current.loading || current.selected == null || current.ratingDraft != null) return
        mutable.update { it.copy(readingDraft = ReadingDraft(mode, record?.id,
            record?.status ?: when (mode) {
                ReadingEditMode.EXTERNAL -> ReadingStatus.COMPLETED
                ReadingEditMode.REREAD -> ReadingStatus.READING
                else -> current.readingHistory.status
            }, record?.startedOn?.format(ReadingDateFormat).orEmpty(), record?.finishedOn?.format(ReadingDateFormat).orEmpty()), error = null) }
    }

    fun changeReading(draft: ReadingDraft) {
        if (!state.value.busy) mutable.update { it.copy(readingDraft = draft, error = null) }
    }

    fun cancelReading() { if (!state.value.busy) mutable.update { it.copy(readingDraft = null, error = null) } }

    fun saveReading() {
        val current = state.value
        val book = current.selected ?: return
        val draft = current.readingDraft ?: return
        if (current.busy || current.loading) return
        val start: java.time.LocalDate?
        val end: java.time.LocalDate?
        try {
            start = draft.startedOn.takeIf { it.isNotBlank() }?.let { java.time.LocalDate.parse(it.trim(), ReadingDateFormat) }
            end = draft.finishedOn.takeIf { it.isNotBlank() }?.let { java.time.LocalDate.parse(it.trim(), ReadingDateFormat) }
        } catch (_: java.time.format.DateTimeParseException) {
            mutable.update { it.copy(error = "Data inválida. Use dia/mês/ano (ex.: 25/10/2026) ou deixe em branco.") }
            return
        }
        mutable.update { it.copy(busy = true, error = null) }
        viewModelScope.launch {
            val result = when (draft.mode) {
                ReadingEditMode.STATUS -> readings.changeStatus(book.id, draft.status, confirmed = true)
                ReadingEditMode.REREAD -> readings.startReread(book.id, confirmed = true)
                ReadingEditMode.EXTERNAL -> readings.recordExternal(book.id, draft.status, start, end, confirmed = true)
                ReadingEditMode.CORRECTION -> readings.correctReading(book.id, draft.recordId!!, draft.status, start, end, confirmed = true)
            }
            if (result == ReadingResult.Changed) {
                mutable.update { it.copy(readingDraft = null) }
                try { refresh() }
                catch (cancelled: CancellationException) { throw cancelled }
                catch (_: Exception) { mutable.update { it.copy(loading = false,
                    loadError = "Leitura salva. Não foi possível atualizar a tela. Toque em Tentar abrir acervo novamente.") } }
                mutable.update { it.copy(busy = false) }
            } else mutable.update { it.copy(busy = false, error = when (result) {
                ReadingResult.InvalidDates -> "O término deve ser igual ou posterior ao início. Corrija as datas ou deixe em branco."
                ReadingResult.RereadRequired -> "Para preservar a leitura anterior, cancele e escolha Iniciar releitura. Para corrigir um registro, use Editar leitura."
                ReadingResult.NoPreviousReading -> "Conclua ou abandone a leitura atual antes de iniciar uma releitura."
                ReadingResult.Missing -> "Livro ou leitura indisponível. Cancele e abra o acervo novamente."
                ReadingResult.ConfirmationRequired -> "Confirme a alteração para salvar a leitura."
                else -> "Não foi possível salvar a leitura. Libere espaço e tente novamente. Suas alterações continuam aqui."
            }) }
        }
    }

    fun editRating() {
        val current = state.value
        if (current.busy || current.loading || current.selected == null || current.readingDraft != null || current.membershipDraft != null) return
        mutable.update { it.copy(ratingDraft = it.rating.toDraft(), error = null) }
    }

    fun changeRating(draft: RatingDraft) {
        if (!state.value.busy) mutable.update { it.copy(ratingDraft = draft, error = null) }
    }

    fun cancelRating() { if (!state.value.busy) mutable.update { it.copy(ratingDraft = null, error = null) } }

    fun saveRating() {
        val current = state.value
        val book = current.selected ?: return
        val draft = current.ratingDraft ?: return
        if (current.busy || current.loading) return
        val rating = draft.toRatingOrNull()
        if (rating == null) {
            mutable.update { it.copy(error = "Corrija as notas: use 0 a 10 em passos de 0,5 ou deixe em branco.") }
            return
        }
        mutable.update { it.copy(busy = true, error = null) }
        viewModelScope.launch {
            when (ratings.save(book.id, rating)) {
                RatingResult.Saved -> mutable.update { it.copy(busy = false, rating = rating, ratingDraft = null) }
                RatingResult.Invalid -> mutable.update { it.copy(busy = false, error = "Corrija as notas: use 0 a 10 em passos de 0,5 ou deixe em branco.") }
                RatingResult.Missing -> mutable.update { it.copy(busy = false, error = "Livro indisponível. Cancele e abra o acervo novamente.") }
                RatingResult.Failed -> mutable.update { it.copy(busy = false, error = "Não foi possível salvar a avaliação. Libere espaço e tente novamente. Suas alterações continuam aqui.") }
            }
        }
    }

    fun theme(night: Boolean) {
        if (state.value.busy) return
        mutable.update { it.copy(busy = true, error = null) }
        viewModelScope.launch {
            try {
                catalog.setNight(night)
                mutable.update { it.copy(night = night, busy = false) }
            } catch (cancelled: CancellationException) { throw cancelled
            } catch (_: Exception) {
                mutable.update { it.copy(busy = false, error = "Não foi possível guardar o tema. Libere espaço e tente selecionar o tema novamente.") }
            }
        }
    }

    fun importCover(uri: Uri) {
        if (state.value.busy || state.value.draft == null) return
        cancelBibliographicPreview()
        mutable.update { it.copy(busy = true, error = null) }
        viewModelScope.launch {
            try {
                val bytes = withContext(Dispatchers.IO) { readCover(uri) }
                mutable.update { it.copy(busy = false, draft = it.draft?.copy(cover = bytes)) }
            } catch (cancelled: CancellationException) { throw cancelled
            } catch (_: Exception) {
                mutable.update { it.copy(busy = false, error = "Não foi possível abrir essa imagem. Escolha outra capa ou continue sem capa.") }
            }
        }
    }

    private fun readCover(uri: Uri): ByteArray {
        val resolver = getApplication<Application>().contentResolver
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri).use { BitmapFactory.decodeStream(it, null, bounds) }
        return CoverImages.encode(bounds) { options ->
            resolver.openInputStream(uri).use { BitmapFactory.decodeStream(it, null, options) }
        }
    }

    override fun onCleared() { database.close() }
}
