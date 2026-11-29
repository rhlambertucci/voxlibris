package br.com.voxlibris.data

import br.com.voxlibris.access.AccessRecord
import br.com.voxlibris.access.CredentialStore
import br.com.voxlibris.access.Credentials
import br.com.voxlibris.access.Registration
import br.com.voxlibris.profile.GenerationFailure
import br.com.voxlibris.profile.GenerationInput
import br.com.voxlibris.profile.GenerationKind
import br.com.voxlibris.profile.GenerationProblem
import br.com.voxlibris.recommendation.RecommendationFocus
import br.com.voxlibris.recommendation.RecommendationInput
import java.net.InetAddress
import java.net.ServerSocket
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class SiwcErrorMappingTest {
    @Test fun mapsKnownQuotaAndLimitSignalsToLimit() {
        val quotaCodes = listOf(
            "subscription_sharing_usage_limit_exceeded",
            "rate_limit_exceeded",
            "insufficient_quota",
            "usage_limit_reached",
            "RATE_LIMIT_EXCEEDED",
        )
        for (code in quotaCodes) {
            assertEquals(GenerationProblem.LIMIT, siwcProblem(400, code))
            assertEquals(GenerationProblem.LIMIT, siwcProblem(402, code))
            assertEquals(GenerationProblem.LIMIT, siwcProblem(0, null, code))
        }
        assertEquals(GenerationProblem.LIMIT, siwcProblem(429, null))
        assertEquals(GenerationProblem.INVALID_RESPONSE, siwcProblem(402, null))
        assertEquals(GenerationProblem.INVALID_RESPONSE, siwcProblem(402, "payment_method_invalid"))
    }

    @Test fun mapsTransientAndUnavailableErrorsWithoutCollapsingToInvalidResponse() {
        for (status in listOf(403, 500, 502, 503, 504)) {
            assertEquals("status=$status", GenerationProblem.UNAVAILABLE, siwcProblem(status, null))
        }
        for (code in listOf(
            "subscription_sharing_user_not_eligible",
            "subscription_sharing_usage_unavailable",
            "model_not_found",
            "server_error",
        )) {
            assertEquals("code=$code", GenerationProblem.UNAVAILABLE, siwcProblem(404, code))
            assertEquals("type=$code", GenerationProblem.UNAVAILABLE, siwcProblem(0, null, code))
        }
        assertEquals(GenerationProblem.ACCESS, siwcProblem(401, "invalid_api_key"))
        assertEquals(GenerationProblem.INVALID_RESPONSE, siwcProblem(400, "invalid_request_error"))
    }

    @Test fun profileProviderMapsHttpAndSseQuotaAndUnavailableErrors() = runTest {
        val cases = listOf(
            ProfileHttpResponse(400, """{"error":{"code":"rate_limit_exceeded"}}""") to GenerationProblem.LIMIT,
            ProfileHttpResponse(402, """{"error":{"code":"insufficient_quota"}}""") to GenerationProblem.LIMIT,
            ProfileHttpResponse(402, """{"error":{"type":"usage_limit_reached","code":null}}""") to GenerationProblem.LIMIT,
            ProfileHttpResponse(402, """{"error":{"code":"card_declined"}}""") to GenerationProblem.INVALID_RESPONSE,
            ProfileHttpResponse(502, """{"error":{"message":"bad gateway"}}""") to GenerationProblem.UNAVAILABLE,
            ProfileHttpResponse(504, "") to GenerationProblem.UNAVAILABLE,
            ProfileHttpResponse(404, """{"error":{"code":"model_not_found"}}""") to GenerationProblem.UNAVAILABLE,
            ProfileHttpResponse(
                200,
                "data: {\"type\":\"response.failed\",\"response\":{\"error\":{\"code\":\"insufficient_quota\"}}}\n\n",
            ) to GenerationProblem.LIMIT,
            ProfileHttpResponse(
                200,
                "data: {\"type\":\"error\",\"error\":{\"type\":\"server_error\",\"code\":null}}\n\n",
            ) to GenerationProblem.UNAVAILABLE,
        )
        for ((index, pair) in cases.withIndex()) {
            val (response, expected) = pair
            val provider = SiwcProfileProvider(credentials(), ProfileHttp { _, _ -> response }, now = { 100 })
            try {
                provider.generate(GenerationInput(GenerationKind.ANALYSIS, "Pedido", "Resumo"))
                fail("Expected GenerationFailure at index $index")
            } catch (failure: GenerationFailure) {
                assertEquals("case=$index", expected, failure.problem)
            }
        }
    }

    @Test fun recommendationProviderMapsHttpAndSseQuotaAndUnavailableErrors() = runTest {
        val cases = listOf(
            ProfileHttpResponse(400, """{"error":{"code":"usage_limit_reached"}}""") to GenerationProblem.LIMIT,
            ProfileHttpResponse(402, """{"error":{"code":"insufficient_quota"}}""") to GenerationProblem.LIMIT,
            ProfileHttpResponse(500, """{"error":{"code":"server_error"}}""") to GenerationProblem.UNAVAILABLE,
            ProfileHttpResponse(502, "") to GenerationProblem.UNAVAILABLE,
            ProfileHttpResponse(404, """{"error":{"code":"model_not_found"}}""") to GenerationProblem.UNAVAILABLE,
            ProfileHttpResponse(
                200,
                "data: {\"type\":\"response.failed\",\"response\":{\"error\":{\"code\":\"rate_limit_exceeded\"}}}\n\n",
            ) to GenerationProblem.LIMIT,
            ProfileHttpResponse(
                200,
                "data: {\"type\":\"error\",\"error\":{\"code\":\"model_not_found\"}}\n\n",
            ) to GenerationProblem.UNAVAILABLE,
        )
        val input = RecommendationInput("Sugira leituras", "Interesses: ficção", "", RecommendationFocus.BALANCED)
        for ((index, pair) in cases.withIndex()) {
            val (response, expected) = pair
            val provider = SiwcRecommendationProvider(credentials(), ProfileHttp { _, _ -> response }, now = { 100 })
            try {
                provider.generate(input)
                fail("Expected GenerationFailure at index $index")
            } catch (failure: GenerationFailure) {
                assertEquals("case=$index", expected, failure.problem)
            }
        }
    }

    @Test fun httpResponseStringNeverExposesBody() {
        val rendered = ProfileHttpResponse(500, "secret-token-or-private-body").toString()
        assertFalse(rendered.contains("secret-token-or-private-body"))
    }

    @Test fun sseContentTypeAllowsEmptyOrEventStreamAndRejectsIncompatibleTypes() = runTest {
        assertTrue(isAcceptedSseContentType(null))
        assertTrue(isAcceptedSseContentType(""))
        assertTrue(isAcceptedSseContentType("   "))
        assertTrue(isAcceptedSseContentType("text/event-stream"))
        assertTrue(isAcceptedSseContentType("TEXT/EVENT-STREAM; charset=utf-8"))
        assertFalse(isAcceptedSseContentType("text/html; charset=utf-8"))
        assertFalse(isAcceptedSseContentType("application/json"))

        val validSse = "data: {\"type\":\"response.completed\",\"response\":{\"status\":\"completed\",\"output\":[{\"type\":\"message\",\"role\":\"assistant\",\"content\":[{\"type\":\"output_text\",\"text\":\"ok\"}]}]}}\n\n"
        for (headerLine in listOf("", "Content-Type: TEXT/EVENT-STREAM; charset=utf-8\r\n")) {
            val response = postToLocalHttp(headerLine, validSse)
            assertEquals(200, response.status)
            assertEquals("ok", response.completedAnswerText())
        }

        for (badHeader in listOf("Content-Type: text/html; charset=utf-8\r\n", "Content-Type: application/json\r\n")) {
            try {
                postToLocalHttp(badHeader, "<html>error</html>")
                fail("Incompatible Content-Type must fail: $badHeader")
            } catch (failure: GenerationFailure) {
                assertEquals(GenerationProblem.INVALID_RESPONSE, failure.problem)
            }
        }
    }

    private suspend fun postToLocalHttp(contentTypeHeader: String, body: String): ProfileHttpResponse {
        ServerSocket(0, 1, InetAddress.getByName("127.0.0.1")).use { server ->
            val thread = Thread {
                server.accept().use { socket ->
                    val input = socket.getInputStream()
                    val buf = ByteArray(2048)
                    input.read(buf)
                    val payload = body.toByteArray(Charsets.UTF_8)
                    val headers = "HTTP/1.1 200 OK\r\n${contentTypeHeader}Content-Length: ${payload.size}\r\nConnection: close\r\n\r\n"
                    socket.getOutputStream().apply {
                        write(headers.toByteArray(Charsets.US_ASCII))
                        write(payload)
                        flush()
                    }
                }
            }
            thread.start()
            return try {
                OpenAiProfileHttp("http://127.0.0.1:${server.localPort}/v1/responses")
                    .responses("fictitious-token", "{}")
            } finally {
                thread.join(2_000)
            }
        }
    }

    private fun credentials() = object : CredentialStore {
        override suspend fun read() = AccessRecord(
            registration = Registration("fictitious-client", "fictitious-subject"),
            credentials = Credentials(
                "fictitious-access",
                null,
                "fictitious-id",
                "fictitious-subject",
                null,
                10_000,
                setOf("chatgpt.tokens.use.direct", "resource.invoke"),
            ),
        )

        override suspend fun write(record: AccessRecord) = error("Test must not write tokens")
        override suspend fun erase() = error("Test must not erase tokens")
    }
}
