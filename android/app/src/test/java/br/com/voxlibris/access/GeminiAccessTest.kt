package br.com.voxlibris.access

import java.io.IOException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class GeminiAccessTest {
    @Test fun initialLoadIsOfflineAndDefaultsToHydrogen() = runTest {
        val store = MemoryGeminiCredentials()
        val verifier = ControlledGeminiVerifier()
        val access = GeminiAccess(store, verifier)

        access.load()

        assertEquals(GeminiAccessStatus.DISCONNECTED, access.state.value.status)
        assertEquals(GeminiModel.HYDROGEN, access.state.value.model)
        assertFalse(access.state.value.hasCredentials)
        assertNull(access.state.value.keyPreview)
        assertEquals(0, verifier.calls)
    }

    @Test fun invalidKeyFormatsAreRejectedLocallyWithoutNetworkOrStorageWrite() = runTest {
        val store = MemoryGeminiCredentials()
        val verifier = ControlledGeminiVerifier()
        val access = GeminiAccess(store, verifier)
        access.load()

        val invalidSamples = listOf(
            "",
            "   ",
            "short-key-123",
            "AIzaSyFictitious key with spaces 123",
            "AIzaSyFictitiousKey123456\nNextLine",
        )
        for (sample in invalidSamples) {
            assertFalse("Must reject invalid key: '$sample'", access.saveKey(sample))
            assertEquals(GeminiAccessStatus.DISCONNECTED, access.state.value.status)
            assertTrue(access.state.value.message!!.contains("inválida"))
        }
        assertNull(store.record)
        assertEquals(0, verifier.calls)
    }

    @Test fun savingKeyMasksPreviewProtectsRecordAndShowsBillingNoticeOnce() = runTest {
        val store = MemoryGeminiCredentials()
        val verifier = ControlledGeminiVerifier()
        val access = GeminiAccess(store, verifier)
        access.load()

        assertTrue(access.saveKey("  AIzaSyFictitiousKey1234567890ABCD  "))
        assertEquals(GeminiAccessStatus.CONFIGURED, access.state.value.status)
        assertEquals("…ABCD", access.state.value.keyPreview)
        assertTrue(access.state.value.hasCredentials)
        assertTrue(access.state.value.showBillingNotice)
        assertTrue(access.state.value.message!!.contains("Nenhum pedido de IA foi enviado"))
        assertEquals("AIzaSyFictitiousKey1234567890ABCD", store.record!!.apiKey)
        assertFalse(store.record.toString().contains("AIzaSyFictitious"))
        assertEquals(0, verifier.calls)

        access.acknowledgeBillingNotice()
        assertFalse(access.state.value.showBillingNotice)
        assertTrue(store.record!!.billingNoticeSeen)
    }

    @Test fun selectingModelSavesOfflineAndClearsPreviousVerification() = runTest {
        val store = MemoryGeminiCredentials()
        val verifier = ControlledGeminiVerifier()
        val access = GeminiAccess(store, verifier)
        access.load()
        access.saveKey("AIzaSyFictitiousKey1234567890ABCD")
        access.verify()
        assertEquals(GeminiModel.HYDROGEN.label, access.state.value.verifiedModel)

        access.selectModel(GeminiModel.NEON)

        assertEquals(GeminiModel.NEON, access.state.value.model)
        assertNull(access.state.value.verifiedModel)
        assertEquals(GeminiModel.NEON.id, store.record!!.modelId)
        assertTrue(access.state.value.message!!.contains("Gemini 4 Neon"))
        assertEquals(1, verifier.calls)
    }

    @Test fun verifyReportsSuccessAndActionableFailuresWhileKeepingStoredKey() = runTest {
        val store = MemoryGeminiCredentials()
        val verifier = ControlledGeminiVerifier()
        val access = GeminiAccess(store, verifier)
        access.load()

        access.verify()
        assertEquals(0, verifier.calls)
        assertTrue(access.state.value.message!!.contains("Salve uma chave"))

        access.saveKey("AIzaSyFictitiousKey1234567890ABCD")
        access.selectModel(GeminiModel.CARBON)
        access.verify()
        assertEquals("AIzaSyFictitiousKey1234567890ABCD" to GeminiModel.CARBON.id, verifier.lastRequest)
        assertEquals(GeminiModel.CARBON.label, access.state.value.verifiedModel)
        assertTrue(access.state.value.message!!.contains("Nenhuma inferência"))

        val expectations = listOf(
            GeminiVerificationProblem.NETWORK to "internet",
            GeminiVerificationProblem.INVALID_KEY to "recusou esta chave",
            GeminiVerificationProblem.MODEL_UNAVAILABLE to "Gemini 4 Hydrogen",
            GeminiVerificationProblem.LIMIT to "cota excedida",
            GeminiVerificationProblem.PROVIDER to "Tente mais tarde",
        )
        for ((problem, snippet) in expectations) {
            verifier.failure = problem
            access.verify()
            assertEquals(GeminiAccessStatus.CONFIGURED, access.state.value.status)
            assertNull(access.state.value.verifiedModel)
            assertTrue("Expected '$snippet' for $problem", access.state.value.message!!.contains(snippet))
        }
    }

    @Test fun localRemovalPreservesModelPreferenceAndRecoversUnavailableVault() = runTest {
        val store = MemoryGeminiCredentials()
        val access = GeminiAccess(store, ControlledGeminiVerifier())
        access.load()
        access.saveKey("AIzaSyFictitiousKey1234567890ABCD")
        access.selectModel(GeminiModel.FLASH_38)
        access.acknowledgeBillingNotice()

        access.removeLocal()
        assertEquals(GeminiAccessStatus.DISCONNECTED, access.state.value.status)
        assertFalse(access.state.value.hasCredentials)
        assertEquals(GeminiModel.FLASH_38, access.state.value.model)
        assertNull(store.record!!.apiKey)
        assertTrue(access.state.value.message!!.contains("Google AI Studio"))

        store.failReads = true
        access.load()
        assertEquals(GeminiAccessStatus.UNAVAILABLE, access.state.value.status)
        store.failReads = false
        access.removeLocal()
        assertEquals(GeminiAccessStatus.DISCONNECTED, access.state.value.status)
        assertTrue(access.saveKey("AIzaSyFictitiousReplacement987654321"))
        assertEquals(GeminiAccessStatus.CONFIGURED, access.state.value.status)
    }

    @Test fun failedWriteCanBeRecoveredOnReloadWithoutReenteringKey() = runTest {
        val store = MemoryGeminiCredentials()
        val access = GeminiAccess(store, ControlledGeminiVerifier())
        access.load()

        store.failWrites = true
        assertFalse(access.saveKey("AIzaSyFictitiousPendingSave12345678"))
        assertEquals(GeminiAccessStatus.UNAVAILABLE, access.state.value.status)
        assertTrue(access.state.value.hasCredentials)

        store.failWrites = false
        access.load()
        assertEquals(GeminiAccessStatus.CONFIGURED, access.state.value.status)
        assertEquals("…5678", access.state.value.keyPreview)
        assertEquals("AIzaSyFictitiousPendingSave12345678", store.record!!.apiKey)
        assertTrue(access.state.value.message!!.contains("Alteração guardada"))
    }

    @Test fun overlappingVerificationsAreSerialized() = runTest {
        val store = MemoryGeminiCredentials()
        val verifier = ControlledGeminiVerifier()
        val access = GeminiAccess(store, verifier)
        access.load()
        access.saveKey("AIzaSyFictitiousKey1234567890ABCD")

        verifier.gate = CompletableDeferred()
        val first = async { access.verify() }
        runCurrent()
        assertTrue(access.state.value.busy)
        access.verify()
        verifier.gate!!.complete(Unit)
        first.await()

        assertEquals(1, verifier.calls)
        assertFalse(access.state.value.busy)
    }
}

private class MemoryGeminiCredentials : GeminiCredentialStore {
    var record: GeminiRecord? = null
    var failWrites = false
    var failReads = false

    override suspend fun read(): GeminiRecord? {
        if (failReads) throw IOException("controlled read failure")
        return record
    }

    override suspend fun write(record: GeminiRecord) {
        if (failWrites) throw IOException("controlled write failure")
        this.record = record
    }

    override suspend fun erase() {
        record = null
    }
}

private class ControlledGeminiVerifier : GeminiKeyVerifier {
    var calls = 0
    var lastRequest: Pair<String, String>? = null
    var failure: GeminiVerificationProblem? = null
    var gate: CompletableDeferred<Unit>? = null

    override suspend fun verify(apiKey: String, modelId: String) {
        calls++
        lastRequest = apiKey to modelId
        gate?.await()
        failure?.let { throw GeminiVerificationFailure(it) }
    }
}
