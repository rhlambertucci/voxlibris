package br.com.voxlibris.profile

class MemoryProfileStore : ProfileStore {
    var profile = ReaderProfile()
    private var contexts = mapOf<ContextScope, String>()
    override suspend fun current() = profile
    override suspend fun clearProfile() {
        profile = ReaderProfile(inferences = profile.inferences.filter { it.state == InferenceState.REFUSED })
    }
    override suspend fun libraryExists(id: String) = id == "library"
    override suspend fun context(scope: ContextScope) = contexts[scope].orEmpty()
    override suspend fun putContext(scope: ContextScope, text: String) { contexts = contexts + (scope to text) }
    override suspend fun putDeclared(preferences: DeclaredPreferences) { profile = profile.copy(declared = preferences) }
    override suspend fun <T> transaction(block: suspend () -> T): T {
        val before = profile
        val beforeContexts = contexts
        try { return block() }
        catch (failure: Exception) { profile = before; contexts = beforeContexts; throw failure }
    }
}
