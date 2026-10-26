package br.com.voxlibris

import br.com.voxlibris.access.*
import br.com.voxlibris.data.*
import br.com.voxlibris.profile.*
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class SiwcProfileGenerationTest {
    @Test fun interruptedMalformedIncompleteAndLateFailedStreamsNeverBecomeSuccessfulAnswers() = runBlocking {
        val failed = "data: ${JSONObject().put("type", "response.failed").put("response", JSONObject()
            .put("error", JSONObject().put("code", "subscription_sharing_usage_limit_exceeded")))}\n\n"
        val samples = listOf("data: {\"type\":\"response.output_text.delta\",\"delta\":\"parcial\"}\n\n",
            "data: {invalid}\n\n", "data: {\"type\":\"response.incomplete\"}\n\n", completed("UNKNOWN"), completed() + failed)
        for ((index, stream) in samples.withIndex()) {
            var calls = 0
            val provider = SiwcProfileProvider(credentials(), ProfileHttp { _, _ -> calls++; ProfileHttpResponse(200, stream) }, now = { 100 })
            try {
                provider.generate(GenerationInput(GenerationKind.ANALYSIS, "Teste", "Fictício"))
                fail("Invalid stream must fail: $index")
            } catch (failure: GenerationFailure) {
                assertEquals(if (index == samples.lastIndex) GenerationProblem.LIMIT else GenerationProblem.INVALID_RESPONSE, failure.problem)
            }
            assertEquals(1, calls)
        }
    }

    @Test fun expiredOrUnpermittedCredentialsDoNotStartInferenceAndQuotaErrorsDoNotFallback() = runBlocking {
        var calls = 0
        val http = ProfileHttp { _, _ -> calls++; ProfileHttpResponse(429, "{\"error\":{\"code\":\"subscription_sharing_usage_limit_exceeded\"}}") }
        for (store in listOf(credentials(expiresAt = 1), credentials(scopes = setOf("openid")))) {
            try { SiwcProfileProvider(store, http, now = { 100 }).generate(GenerationInput(GenerationKind.ANALYSIS, "Teste", "")); fail("Access must be checked") }
            catch (failure: GenerationFailure) { assertEquals(GenerationProblem.ACCESS, failure.problem) }
        }
        assertEquals(0, calls)
        try { SiwcProfileProvider(credentials(), http, now = { 100 }).generate(GenerationInput(GenerationKind.ANALYSIS, "Teste", "")); fail("Quota must stop generation") }
        catch (failure: GenerationFailure) { assertEquals(GenerationProblem.LIMIT, failure.problem) }
        assertEquals(1, calls)
    }

    @Test fun authorizedSummaryAndRequestUseOnlyTheApprovedModelAndCompletedStream() = runBlocking {
        var body: JSONObject? = null
        var calls = 0
        val provider = SiwcProfileProvider(credentials(), ProfileHttp { token, request ->
            assertEquals("fictitious-access", token)
            body = JSONObject(request); calls++
            ProfileHttpResponse(200, completed())
        }, now = { 100 })
        val input = GenerationInput(GenerationKind.ANALYSIS, "Pedido revisado", "Resumo mínimo")
        assertNull(provider.estimate(input))
        assertEquals(ProfileReply("Interpretação proposta", listOf(SuggestedInterpretation(ProfileField.THEMES, "Memória"))), provider.generate(input))
        assertEquals(1, calls)
        val sent = body!!
        assertEquals("gpt-6-luna", sent.getString("model"))
        assertFalse(sent.getBoolean("store"))
        assertTrue(sent.getBoolean("stream"))
        assertFalse(sent.has("previous_response_id"))
        assertFalse(sent.has("conversation"))
        val messages = sent.getJSONArray("input")
        assertEquals(1, messages.length())
        val payload = JSONObject(messages.getJSONObject(0).getString("content"))
        assertEquals(setOf("kind", "request", "summary"), payload.keys().asSequence().toSet())
        assertEquals("Pedido revisado", payload.getString("request"))
        assertEquals("Resumo mínimo", payload.getString("summary"))
    }

    private fun credentials(expiresAt: Long = 10_000, scopes: Set<String> = setOf("chatgpt.tokens.use.direct", "resource.invoke")) = object : CredentialStore {
        override suspend fun read() = AccessRecord(registration = Registration("fictitious-client", "fictitious-subject"),
            credentials = Credentials("fictitious-access", null, "fictitious-id", "fictitious-subject", null, expiresAt, scopes))
        override suspend fun write(record: AccessRecord) = error("Generation must not write tokens")
        override suspend fun erase() = error("Generation must not erase tokens")
    }

    private fun completed(field: String = "THEMES"): String {
        val answer = JSONObject().put("message", "Interpretação proposta").put("interpretations", JSONArray().put(
            JSONObject().put("field", field).put("text", "Memória")))
        val response = JSONObject().put("status", "completed").put("output", JSONArray().put(JSONObject()
            .put("type", "message").put("role", "assistant").put("content", JSONArray().put(JSONObject()
                .put("type", "output_text").put("text", answer.toString())))))
        return "data: ${JSONObject().put("type", "response.completed").put("response", response)}\n\n"
    }
}
