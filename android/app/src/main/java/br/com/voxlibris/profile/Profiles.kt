package br.com.voxlibris.profile

import kotlinx.coroutines.CancellationException

/** Free text authored by the reader, never filled from reading records or AI output. */
data class DeclaredPreferences(
    val interests: String = "",
    val themes: String = "",
    val references: String = "",
)

enum class ProfileField { INTERESTS, THEMES, REFERENCES }
enum class InferenceState { PROPOSED, ACCEPTED, REFUSED }

/** Reader-reviewed interpretation, retaining its original wording after correction. */
data class ProfileInference(
    val id: String,
    val field: ProfileField,
    val text: String,
    val source: String,
    val state: InferenceState = InferenceState.PROPOSED,
    val originalText: String = text,
)

data class ReaderProfile(
    val declared: DeclaredPreferences = DeclaredPreferences(),
    val inferences: List<ProfileInference> = emptyList(),
) {
    /** A declaration governs its entire free-text field; no inferred text can contradict it. */
    fun effective(): DeclaredPreferences {
        fun resolve(declaredText: String, field: ProfileField): String =
            declaredText.takeIf { it.isNotBlank() } ?: inferences
                .filter { it.field == field && it.state == InferenceState.ACCEPTED }
                .joinToString("\n") { it.text }
        return DeclaredPreferences(resolve(declared.interests, ProfileField.INTERESTS),
            resolve(declared.themes, ProfileField.THEMES), resolve(declared.references, ProfileField.REFERENCES))
    }
}

sealed interface ContextScope {
    data class Library(val id: String) : ContextScope
    /** A local draft for the next request, not a saved request or authorization to send it. */
    data object Request : ContextScope
}

interface ProfileStore {
    suspend fun current(): ReaderProfile
    suspend fun putDeclared(preferences: DeclaredPreferences)
    suspend fun clearProfile()
    suspend fun libraryExists(id: String): Boolean
    suspend fun context(scope: ContextScope): String
    suspend fun putContext(scope: ContextScope, text: String)
    suspend fun <T> transaction(block: suspend () -> T): T
}

sealed interface ProfileResult {
    data object Saved : ProfileResult
    data object Failed : ProfileResult
    data object MissingLibrary : ProfileResult
    data object ConfirmationRequired : ProfileResult
}

/** Public local profile use cases. There is deliberately no provider or analysis trigger here. */
class Profiles(private val store: ProfileStore) {
    suspend fun current(): ReaderProfile = store.current()
    suspend fun restart(confirmed: Boolean = false): ProfileResult {
        if (!confirmed) return ProfileResult.ConfirmationRequired
        return mutate {
            store.clearProfile()
            ProfileResult.Saved
        }
    }
    suspend fun context(scope: ContextScope): String = store.context(scope)

    suspend fun saveContext(scope: ContextScope, text: String): ProfileResult = mutate {
        if (scope is ContextScope.Library && !store.libraryExists(scope.id)) ProfileResult.MissingLibrary
        else {
            store.putContext(scope, text)
            ProfileResult.Saved
        }
    }

    suspend fun save(preferences: DeclaredPreferences): ProfileResult = mutate {
        store.putDeclared(preferences)
        ProfileResult.Saved
    }

    private suspend fun mutate(action: suspend () -> ProfileResult): ProfileResult = try {
        store.transaction { action() }
    } catch (cancelled: CancellationException) { throw cancelled }
    catch (_: Exception) { ProfileResult.Failed }
}
