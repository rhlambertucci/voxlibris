package br.com.voxlibris.profile

import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

class ProfilesTest {
    @Test fun failedMutationsAndCancellationKeepThePreviousState() = runTest {
        val store = MemoryProfileStore()
        val profiles = Profiles(store)
        val declared = DeclaredPreferences("Preservar")
        profiles.save(declared)
        profiles.saveContext(ContextScope.Request, "Pedido original")
        val failing = object : ProfileStore by store {
            override suspend fun putDeclared(preferences: DeclaredPreferences) {
                store.putDeclared(preferences)
                throw java.io.IOException("Storage failure")
            }
            override suspend fun clearProfile() {
                store.clearProfile()
                throw java.io.IOException("Storage failure")
            }
            override suspend fun putContext(scope: ContextScope, text: String) {
                store.putContext(scope, text)
                throw java.io.IOException("Storage failure")
            }
        }
        assertEquals(ProfileResult.Failed, Profiles(failing).save(DeclaredPreferences("Não salvar")))
        assertEquals(ProfileResult.Failed, Profiles(failing).restart(true))
        assertEquals(ProfileResult.Failed, Profiles(failing).saveContext(ContextScope.Request, "Não salvar"))
        assertEquals(declared, profiles.current().declared)
        assertEquals("Pedido original", profiles.context(ContextScope.Request))
        val cancelled = object : ProfileStore by store {
            override suspend fun putDeclared(preferences: DeclaredPreferences) { throw kotlinx.coroutines.CancellationException() }
        }
        try {
            Profiles(cancelled).save(DeclaredPreferences("Cancelado"))
            fail("Expected cancellation")
        } catch (_: kotlinx.coroutines.CancellationException) {
            assertEquals(declared, profiles.current().declared)
        }
    }

    @Test fun declaredTextWinsAndOnlyAcceptedInferencesCanFillUndeclaredFields() = runTest {
        val store = MemoryProfileStore()
        store.profile = ReaderProfile(DeclaredPreferences(interests = "Não quero terror"), listOf(
            ProfileInference("1", ProfileField.INTERESTS, "Terror", "Análise revista", InferenceState.ACCEPTED),
            ProfileInference("2", ProfileField.THEMES, "Memória", "Conversa revista", InferenceState.ACCEPTED),
            ProfileInference("3", ProfileField.REFERENCES, "Autor recusado", "Conversa", InferenceState.REFUSED),
            ProfileInference("4", ProfileField.REFERENCES, "Autor pendente", "Conversa"),
        ))
        val profiles = Profiles(store)
        assertEquals(DeclaredPreferences("Não quero terror", "Memória", ""), profiles.current().effective())
        profiles.save(DeclaredPreferences("Não quero terror", "Outro tema"))
        assertEquals("Outro tema", profiles.current().effective().themes)
        assertEquals(4, profiles.current().inferences.size)
    }

    @Test fun restartRequiresConfirmationAndRetainsRefusalsAndSeparateContexts() = runTest {
        val store = MemoryProfileStore()
        val refused = ProfileInference("refused", ProfileField.INTERESTS, "Terror", "Análise anterior", InferenceState.REFUSED)
        store.profile = ReaderProfile(DeclaredPreferences(interests = "Poesia"), listOf(
            refused,
            ProfileInference("accepted", ProfileField.THEMES, "Viagens", "Análise anterior", InferenceState.ACCEPTED),
            ProfileInference("pending", ProfileField.REFERENCES, "Autora", "Conversa", InferenceState.PROPOSED),
        ))
        val profiles = Profiles(store)
        profiles.saveContext(ContextScope.Request, "Para hoje")
        val before = profiles.current()
        assertEquals(ProfileResult.ConfirmationRequired, profiles.restart())
        assertEquals(before, profiles.current())
        assertEquals(ProfileResult.Saved, profiles.restart(confirmed = true))
        assertEquals(DeclaredPreferences(), profiles.current().declared)
        assertEquals(listOf(refused), profiles.current().inferences)
        assertEquals("Para hoje", profiles.context(ContextScope.Request))
    }

    @Test fun libraryAndRequestContextsNeverRewriteTheGlobalProfile() = runTest {
        val profiles = Profiles(MemoryProfileStore())
        val declared = DeclaredPreferences(interests = "Poesia")
        profiles.save(declared)
        val library = ContextScope.Library("library")
        assertEquals(ProfileResult.Saved, profiles.saveContext(library, "Ciência para esta coleção"))
        assertEquals(ProfileResult.Saved, profiles.saveContext(ContextScope.Request, "Uma leitura curta"))
        assertEquals("Ciência para esta coleção", profiles.context(library))
        assertEquals("Uma leitura curta", profiles.context(ContextScope.Request))
        assertEquals(declared, profiles.current().declared)
        assertEquals(ProfileResult.MissingLibrary, profiles.saveContext(ContextScope.Library("missing"), "Não salvar"))
        profiles.saveContext(ContextScope.Request, "")
        assertEquals("", profiles.context(ContextScope.Request))
        assertEquals("Ciência para esta coleção", profiles.context(library))
    }

    @Test fun readerCanDeclareAndReviseFreeTextWithoutAnyReadingHistory() = runTest {
        val profiles = Profiles(MemoryProfileStore())
        assertEquals(DeclaredPreferences(), profiles.current().declared)
        val first = DeclaredPreferences("História e ciência", "Evitar finais previsíveis", "Conceição Evaristo")
        assertEquals(ProfileResult.Saved, profiles.save(first))
        assertEquals(first, profiles.current().declared)
        val revised = first.copy(interests = "Contos brasileiros", references = "")
        assertEquals(ProfileResult.Saved, profiles.save(revised))
        assertEquals(revised, profiles.current().declared)
    }
}
