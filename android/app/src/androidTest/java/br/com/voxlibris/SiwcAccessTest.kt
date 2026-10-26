package br.com.voxlibris

import br.com.voxlibris.access.*
import br.com.voxlibris.data.*
import java.net.Socket
import java.net.URI
import java.net.URLDecoder
import java.math.BigInteger
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.Signature
import java.security.interfaces.RSAPublicKey
import java.util.Base64
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

/** Controlled provider HTTP and actual loopback/Android JSON; no real login or inference. */
class SiwcAccessTest {
    @Test fun validIdentityOnlyGrantDoesNotRequireARefreshToken() = runBlocking {
        val fixture = SignedProvider().apply { identityOnly = true }
        val attempt = SiwcProvider(fixture).authorize("urn:uuid:00000000-0000-4000-8000-000000000001", null)
        try {
            fixture.authorization = query(attempt.url)
            returnCode(fixture.authorization); attempt.awaitReturn()
            val credentials = attempt.exchange()
            assertEquals("signed-subject", credentials.subject)
            assertNull(credentials.refreshToken)
            assertFalse(credentials.scopes.contains("chatgpt.tokens.use.direct"))
        } finally { attempt.close() }
    }

    @Test fun terminalRefreshErrorsRequireReconnectionAndTemporaryErrorsDoNotBecomeTokenErrors() = runBlocking {
        val credentials = Credentials("fictitious-access", "fictitious-refresh", "fictitious-id", "signed-subject", null,
            System.currentTimeMillis() + 3_600_000, setOf("resource.invoke", "chatgpt.tokens.use.direct"))
        for ((code, expected) in listOf("invalid_grant" to AccessProblem.SESSION_ENDED,
            "refresh_token_reused" to AccessProblem.SESSION_ENDED, "invalid_client" to AccessProblem.INVALID_CLIENT,
            "temporarily_unavailable" to AccessProblem.PROVIDER)) {
            val fixture = SignedProvider().apply { tokenError = code }
            try { SiwcProvider(fixture).renew(Registration("issued-siwc-test", "signed-subject"), credentials); fail("Error was ignored")
            } catch (failure: ProviderFailure) { assertEquals(expected, failure.problem) }
        }
    }

    @Test fun invalidSignedClaimsAndSignatureNeverReturnUsableCredentials() = runBlocking {
        for (field in listOf("iss", "aud", "nonce", "exp", "signature")) {
            val fixture = SignedProvider().apply { invalidField = field }
            val attempt = SiwcProvider(fixture).authorize("urn:uuid:00000000-0000-4000-8000-000000000001", null)
            try {
                fixture.authorization = query(attempt.url)
                returnCode(fixture.authorization)
                attempt.awaitReturn()
                try { attempt.exchange(); fail("Invalid $field was accepted")
                } catch (failure: ProviderFailure) { assertEquals(AccessProblem.INVALID_IDENTITY, failure.problem) }
            } finally { attempt.close() }
        }
    }

    @Test fun wrongStateDuplicateParametersAndChangedClientAreRejectedWithoutHttp() = runBlocking {
        for (extra in listOf("&state=duplicate", "&client_id=another-client")) {
            val fixture = SignedProvider()
            val attempt = SiwcProvider(fixture).authorize("urn:uuid:00000000-0000-4000-8000-000000000001", Registration("issued-siwc-test", "signed-subject"))
            try {
                val parameters = query(attempt.url)
                returnCode(parameters, extra)
                try { attempt.awaitReturn(); fail("Ambiguous callback was accepted")
                } catch (failure: ProviderFailure) { assertEquals(AccessProblem.INVALID_CALLBACK, failure.problem) }
                assertTrue(fixture.paths.isEmpty())
            } finally { attempt.close() }
        }
        val fixture = SignedProvider()
        val attempt = SiwcProvider(fixture).authorize("urn:uuid:00000000-0000-4000-8000-000000000001", null)
        try {
            returnCode(query(attempt.url) + ("state" to "wrong-state"))
            try { attempt.awaitReturn(); fail("Unbound callback was accepted")
            } catch (failure: ProviderFailure) { assertEquals(AccessProblem.INVALID_CALLBACK, failure.problem) }
            assertTrue(fixture.paths.isEmpty())
        } finally { attempt.close() }
    }

    @Test fun renewUsesTheIssuedClientAndRotatingTokenAndRevokeAcceptsAnEmpty200() = runBlocking {
        val fixture = SignedProvider()
        val provider = SiwcProvider(fixture)
        val attempt = provider.authorize("urn:uuid:00000000-0000-4000-8000-000000000001", null)
        try {
            fixture.authorization = query(attempt.url)
            returnCode(fixture.authorization); attempt.awaitReturn()
            val credentials = attempt.exchange()
            val registration = Registration(attempt.clientId, credentials.subject)
            val renewed = provider.renew(registration, credentials)
            assertEquals("fictitious-rotated-refresh", renewed.refreshToken)
            provider.revoke(registration, renewed)
            assertEquals("/api/accounts/oauth/revoke", fixture.paths.last())
        } finally { attempt.close() }
    }

    @Test fun signedIdentityPkceAndIssuedRegistrationAreValidatedBeforeCredentialsAreInstalled() = runBlocking {
        val fixture = SignedProvider()
        val attempt = SiwcProvider(fixture).authorize("urn:uuid:00000000-0000-4000-8000-000000000001", null)
        try {
            fixture.authorization = query(attempt.url)
            returnCode(fixture.authorization)
            attempt.awaitReturn()
            val credentials = attempt.exchange()
            assertEquals("signed-subject", credentials.subject)
            assertEquals("reader@example.test", credentials.email)
            assertEquals("issued-siwc-test", attempt.clientId)
            assertEquals("fictitious-refresh", credentials.refreshToken)
            assertTrue(credentials.scopes.contains("chatgpt.tokens.use.direct"))
            assertEquals(setOf("/.well-known/jwks.json", "/api/accounts/oauth/token"), fixture.paths.toSet())
        } finally { attempt.close() }
    }

    @Test fun declinedConsentNeverExchangesACode() = runBlocking {
        val requests = mutableListOf<String>()
        val provider = SiwcProvider(SiwcHttp { path, _ ->
            requests += path
            error("No HTTP request is authorized in this test")
        })
        val attempt = provider.authorize("urn:uuid:00000000-0000-4000-8000-000000000001", null)
        try {
            val parameters = query(attempt.url)
            assertEquals("dynamic_agent_client", parameters["client_id"])
            assertEquals("VoxLibris", parameters["agent_name_hint"])
            assertEquals("S256", parameters["code_challenge_method"])
            val callback = URI(parameters.getValue("redirect_uri"))
            Socket(callback.host, callback.port).use { socket ->
                socket.getOutputStream().write(("GET /auth/callback?error=access_denied&state=${parameters["state"]} HTTP/1.1\r\nHost: 127.0.0.1\r\n\r\n").toByteArray())
                socket.getOutputStream().flush()
                socket.getInputStream().readBytes()
            }
            try { attempt.awaitReturn(); fail("Consent was declined")
            } catch (failure: ProviderFailure) { assertEquals(AccessProblem.DECLINED, failure.problem) }
            assertTrue(requests.isEmpty())
        } finally { attempt.close() }
    }

    private fun query(url: String) = URI(url).rawQuery.split('&').associate {
        val pair = it.split('=', limit = 2)
        URLDecoder.decode(pair[0], "UTF-8") to URLDecoder.decode(pair[1], "UTF-8")
    }

    private fun returnCode(parameters: Map<String, String>, extra: String = "") {
        val callback = URI(parameters.getValue("redirect_uri"))
        Socket(callback.host, callback.port).use { socket ->
            socket.getOutputStream().write(("GET /auth/callback?code=fictitious-code&state=${parameters["state"]}&client_id=issued-siwc-test$extra HTTP/1.1\r\nHost: 127.0.0.1\r\n\r\n").toByteArray())
            socket.getOutputStream().flush()
            socket.getInputStream().readBytes()
        }
    }

    private class SignedProvider : SiwcHttp {
        var authorization = emptyMap<String, String>()
        var invalidField: String? = null
        var tokenError: String? = null
        var identityOnly = false
        val paths = mutableListOf<String>()
        private val pair = KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair()
        override suspend fun request(path: String, form: Map<String, String>?): SiwcResponse {
            paths += path
            if (path == "/.well-known/openid-configuration") return SiwcResponse(200,
                "{\"issuer\":\"https://auth.openai.com\",\"revocation_endpoint\":\"https://auth.openai.com/api/accounts/oauth/revoke\"}")
            if (path == "/api/accounts/oauth/revoke") {
                assertEquals("fictitious-rotated-refresh", form!!["token"])
                assertEquals("refresh_token", form["token_type_hint"])
                assertEquals("issued-siwc-test", form["client_id"])
                return SiwcResponse(200, "")
            }
            if (path == "/.well-known/jwks.json") {
                val key = pair.public as RSAPublicKey
                val jwk = JSONObject().put("kty", "RSA").put("kid", "test-signature").put("alg", "RS256").put("use", "sig")
                    .put("n", b64(unsigned(key.modulus))).put("e", b64(unsigned(key.publicExponent)))
                return SiwcResponse(200, JSONObject().put("keys", JSONArray().put(jwk)).toString())
            }
            assertEquals("/api/accounts/oauth/token", path)
            tokenError?.let { return SiwcResponse(400, JSONObject().put("error", it).toString()) }
            assertNotNull(form)
            assertEquals("issued-siwc-test", form!!["client_id"])
            assertFalse(form.containsKey("client_secret"))
            val refreshing = form["grant_type"] == "refresh_token"
            if (refreshing) {
                assertEquals("fictitious-refresh", form["refresh_token"])
                assertFalse(form.containsKey("scope"))
                assertFalse(form.containsKey("code_verifier"))
            } else {
                assertEquals(authorization["redirect_uri"], form["redirect_uri"])
                assertEquals("fictitious-code", form["code"])
                assertEquals(authorization["code_challenge"], b64(MessageDigest.getInstance("SHA-256").digest(form.getValue("code_verifier").toByteArray(Charsets.US_ASCII))))
            }
            val claims = JSONObject().put("iss", "https://auth.openai.com").put("aud", "issued-siwc-test")
                .put("sub", "signed-subject").put("email", "reader@example.test")
                .put("nonce", authorization["nonce"]).put("exp", System.currentTimeMillis() / 1000 + 3600)
            if (invalidField != null && invalidField != "signature") claims.put(invalidField!!, if (invalidField == "exp") 0 else "wrong-value")
            val payload = b64("{\"alg\":\"RS256\",\"kid\":\"test-signature\"}".toByteArray()) + "." + b64(claims.toString().toByteArray())
            val signature = Signature.getInstance("SHA256withRSA").apply { initSign(pair.private); update(payload.toByteArray(Charsets.US_ASCII)) }.sign()
            val tokens = JSONObject().put("id_token", "$payload.${b64(if (invalidField == "signature") ByteArray(256) else signature)}").put("access_token", "fictitious-access")
                .put("refresh_token", if (refreshing) "fictitious-rotated-refresh" else "fictitious-refresh").put("token_type", "Bearer").put("expires_in", 3600)
                .put("scope", "openid resource.invoke chatgpt.tokens.use.direct offline_access")
            if (identityOnly) { tokens.remove("refresh_token"); tokens.put("scope", "openid profile email") }
            return SiwcResponse(200, tokens.toString())
        }
        private fun unsigned(value: BigInteger) = value.toByteArray().let { if (it[0] == 0.toByte()) it.copyOfRange(1, it.size) else it }
        private fun b64(value: ByteArray) = Base64.getUrlEncoder().withoutPadding().encodeToString(value)
    }
}
