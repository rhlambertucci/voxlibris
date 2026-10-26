package br.com.voxlibris.data

import br.com.voxlibris.access.*
import java.io.IOException
import java.net.InetAddress
import java.net.ServerSocket
import java.net.SocketTimeoutException
import java.net.URI
import java.net.URLDecoder
import java.net.URLEncoder
import java.net.URL
import java.net.HttpURLConnection
import java.math.BigInteger
import java.security.KeyFactory
import java.security.MessageDigest
import java.security.SecureRandom
import java.security.Signature
import java.security.spec.RSAPublicKeySpec
import java.util.Base64
import kotlinx.coroutines.*
import org.json.JSONArray
import org.json.JSONObject

fun interface SiwcHttp {
    /** A null form means GET. Paths are restricted to the documented OpenAI auth endpoints. */
    suspend fun request(path: String, form: Map<String, String>?): SiwcResponse
}
class SiwcResponse(val status: Int, val body: String) {
    override fun toString() = "SiwcResponse(status=$status, [protected])"
}

class SiwcProvider(
    private val http: SiwcHttp = OpenAiAuthHttp(),
    private val now: () -> Long = System::currentTimeMillis,
) : AccessProvider {
    override suspend fun authorize(hostId: String, registration: Registration?): SignInAttempt = withContext(Dispatchers.IO) {
        LoopbackAttempt(hostId, registration)
    }

    private inner class LoopbackAttempt(hostId: String, private val registration: Registration?) : SignInAttempt {
        private val socket = ServerSocket(0, 4, InetAddress.getByName("127.0.0.1")).apply { soTimeout = 1_000 }
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        private val returned = CompletableDeferred<Unit>()
        private val state = random()
        private val nonce = random()
        private val verifier = random()
        private val redirect = "http://127.0.0.1:${socket.localPort}/auth/callback"
        private var issuedClient = registration?.clientId.orEmpty()
        private var code: String? = null
        private val deadline = System.nanoTime() + 600_000_000_000L
        override val clientId: String get() = issuedClient
        override val url: String

        init {
            // The listener is bound before the system browser receives the authorization URL.
            val parameters = linkedMapOf(
                "client_id" to (registration?.clientId ?: "dynamic_agent_client"),
                "ext_agent_host_id" to hostId,
                "response_type" to "code", "redirect_uri" to redirect,
                "scope" to "openid profile email offline_access resource.invoke chatgpt.tokens.use.direct",
                "resource" to RESOURCE, "state" to state, "nonce" to nonce,
                "code_challenge_method" to "S256",
                "code_challenge" to encode(MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray(Charsets.US_ASCII))),
            )
            if (registration == null) parameters["agent_name_hint"] = "VoxLibris"
            else if (!registration.planEnabled) parameters["prompt"] = "consent"
            url = "$AUTH/api/accounts/authorize?${form(parameters)}"
            scope.launch {
                try {
                    while (isActive && !socket.isClosed) {
                        if (System.nanoTime() >= deadline) throw ProviderFailure(AccessProblem.ATTEMPT_EXPIRED)
                        try {
                            socket.accept().use { connection ->
                                connection.soTimeout = 3_000
                                val input = connection.getInputStream()
                                val line = StringBuilder()
                                while (line.length <= 16_384) {
                                    val byte = input.read()
                                    if (byte < 0 || byte == 10) break
                                    if (byte != 13) line.append(byte.toChar())
                                }
                                var headerBytes = 0
                                var headerLineLength = 0
                                while (true) {
                                    if (++headerBytes > 16_384) throw ProviderFailure(AccessProblem.INVALID_CALLBACK)
                                    val byte = input.read()
                                    if (byte < 0) throw ProviderFailure(AccessProblem.INVALID_CALLBACK)
                                    if (byte == 10) {
                                        if (headerLineLength <= 1) break
                                        headerLineLength = 0
                                    } else headerLineLength++
                                }
                                val parts = line.toString().split(' ')
                                val target = parts.getOrNull(1)?.let { URI(it) }
                                if (line.length > 16_384 || parts.size != 3 || parts[0] != "GET" ||
                                    target?.isAbsolute != false || target.rawAuthority != null ||
                                    target.path != "/auth/callback" || target.fragment != null) {
                                    reply(connection, "Retorno indisponivel. Volte ao VoxLibris.")
                                    return@use
                                }
                                val parameters = parseQuery(target.rawQuery ?: "")
                                if (!MessageDigest.isEqual(state.toByteArray(), parameters["state"].orEmpty().toByteArray()))
                                    throw ProviderFailure(AccessProblem.INVALID_CALLBACK)
                                reply(connection, "Retorno recebido. Volte ao VoxLibris e toque em Concluir conexao.")
                                parameters["error"]?.let {
                                    throw ProviderFailure(if (it == "access_denied") AccessProblem.DECLINED else AccessProblem.PROVIDER)
                                }
                                val issued = parameters["client_id"]
                                if (registration == null) {
                                    if (issued.isNullOrBlank() || issued == "dynamic_agent_client" || issued.length > 512)
                                        throw ProviderFailure(AccessProblem.INVALID_CALLBACK)
                                    issuedClient = issued
                                } else if (issued != null && issued != registration.clientId)
                                    throw ProviderFailure(AccessProblem.INVALID_CALLBACK)
                                code = parameters["code"]?.takeIf { it.isNotBlank() && it.length <= 8_192 }
                                    ?: throw ProviderFailure(AccessProblem.INVALID_CALLBACK)
                                socket.close()
                                returned.complete(Unit)
                            }
                        } catch (_: SocketTimeoutException) { /* bounded wait, still within this attempt */ }
                    }
                } catch (cancelled: CancellationException) { returned.cancel(); throw cancelled
                } catch (failure: Exception) {
                    returned.completeExceptionally(if (failure is ProviderFailure) failure else ProviderFailure(AccessProblem.INVALID_CALLBACK))
                } finally { socket.close() }
            }
        }

        override suspend fun awaitReturn() { returned.await() }
        override suspend fun exchange(): Credentials {
            if (!returned.isCompleted || returned.isCancelled || code == null)
                throw ProviderFailure(AccessProblem.INVALID_CALLBACK)
            if (System.nanoTime() >= deadline) throw ProviderFailure(AccessProblem.ATTEMPT_EXPIRED)
            val keys = json(http.request("/.well-known/jwks.json", null))
            val authorizationCode = code!!
            code = null // a code is single-use, including after a failed exchange
            val response = http.request("/api/accounts/oauth/token", mapOf(
                "grant_type" to "authorization_code", "client_id" to clientId, "code" to authorizationCode,
                "code_verifier" to verifier, "redirect_uri" to redirect, "resource" to RESOURCE,
            ))
            val tokens = json(response, refreshing = false)
            return credentials(tokens, keys, clientId, nonce, registration?.subject, null)
        }
        override fun close() { socket.close(); scope.cancel(); returned.cancel(); code = null }
    }

    override suspend fun renew(registration: Registration, credentials: Credentials): Credentials {
        val refresh = credentials.refreshToken ?: throw ProviderFailure(AccessProblem.PROVIDER)
        val keys = json(http.request("/.well-known/jwks.json", null))
        val response = http.request("/api/accounts/oauth/token", mapOf(
            "grant_type" to "refresh_token", "client_id" to registration.clientId,
            "refresh_token" to refresh, "resource" to RESOURCE,
        ))
        val tokens = json(response, refreshing = true)
        return try { credentials(tokens, keys, registration.clientId, null, registration.subject, credentials)
        } catch (_: Exception) {
            // The old refresh token may already have rotated. Never retry it after an invalid replacement.
            throw ProviderFailure(AccessProblem.SESSION_ENDED)
        }
    }

    override suspend fun revoke(registration: Registration, credentials: Credentials) {
        val refresh = credentials.refreshToken ?: throw ProviderFailure(AccessProblem.PROVIDER)
        val discovery = json(http.request("/.well-known/openid-configuration", null))
        if (discovery.opt("issuer") != AUTH || discovery.opt("revocation_endpoint") != "$AUTH/api/accounts/oauth/revoke")
            throw ProviderFailure(AccessProblem.PROVIDER)
        val response = http.request("/api/accounts/oauth/revoke", mapOf(
            "token" to refresh, "token_type_hint" to "refresh_token", "client_id" to registration.clientId,
        ))
        if (response.status != 200) throw ProviderFailure(AccessProblem.PROVIDER)
    }

    private fun json(response: SiwcResponse, refreshing: Boolean = false): JSONObject {
        if (response.status != 200) {
            val error = try { JSONObject(response.body).opt("error") } catch (_: Exception) { null }
            val code = if (error is JSONObject) error.opt("code") else error
            throw ProviderFailure(when (code) {
                "invalid_grant" -> if (refreshing) AccessProblem.SESSION_ENDED else AccessProblem.ATTEMPT_EXPIRED
                "invalid_refresh_token", "token_expired", "refresh_token_expired", "refresh_token_invalidated", "refresh_token_reused" -> AccessProblem.SESSION_ENDED
                "invalid_client" -> AccessProblem.INVALID_CLIENT
                else -> AccessProblem.PROVIDER
            })
        }
        return try {
            require(response.body.length <= 262_144)
            JSONObject(response.body)
        } catch (_: Exception) { throw ProviderFailure(AccessProblem.PROVIDER) }
    }

    private fun credentials(tokens: JSONObject, keys: JSONObject, client: String, nonce: String?, subject: String?, previous: Credentials?): Credentials {
        try {
            require(tokens.opt("token_type") == "Bearer")
            val access = tokens.requiredText("access_token")
            val scopes = if (tokens.has("scope")) tokens.requiredText("scope").split(' ').filter { it.isNotBlank() }.toSet()
                else previous?.scopes ?: emptySet()
            val refresh = if (tokens.has("refresh_token")) tokens.requiredText("refresh_token") else null
            require(refresh != null || (previous == null && "offline_access" !in scopes))
            val id = if (tokens.has("id_token")) tokens.requiredText("id_token") else previous?.idToken
                ?: throw IllegalArgumentException("Missing identity")
            val identity = if (tokens.has("id_token")) verifyIdentity(id, keys, client, nonce, subject)
                else previous!!.subject to previous.email
            val seconds = tokens.opt("expires_in") as? Number ?: throw IllegalArgumentException("Missing expiry")
            require(seconds.toLong() in 1..86_400 && seconds.toDouble() == seconds.toLong().toDouble())
            return Credentials(access, refresh, id, identity.first, identity.second, now() + seconds.toLong() * 1000, scopes)
        } catch (failure: ProviderFailure) { throw failure
        } catch (_: Exception) { throw ProviderFailure(AccessProblem.INVALID_IDENTITY) }
    }

    private fun verifyIdentity(jwt: String, jwks: JSONObject, client: String, nonce: String?, priorSubject: String?): Pair<String, String?> {
        val pieces = jwt.split('.')
        require(pieces.size == 3)
        val decoder = Base64.getUrlDecoder()
        val header = JSONObject(decoder.decode(pieces[0]).toString(Charsets.UTF_8))
        require(header.opt("alg") == "RS256" && !header.has("crit"))
        val kid = header.requiredText("kid")
        val keys = jwks.getJSONArray("keys")
        require(keys.length() in 1..100)
        val candidates = (0 until keys.length()).map { keys.getJSONObject(it) }.filter {
            it.opt("kid") == kid && it.opt("kty") == "RSA" &&
                (!it.has("use") || it.opt("use") == "sig") && (!it.has("alg") || it.opt("alg") == "RS256")
        }
        require(candidates.size == 1)
        val key = candidates.single()
        val modulus = BigInteger(1, decoder.decode(key.requiredText("n")))
        require(modulus.bitLength() in 2048..8192)
        val publicKey = KeyFactory.getInstance("RSA").generatePublic(RSAPublicKeySpec(modulus,
            BigInteger(1, decoder.decode(key.requiredText("e")))))
        val signature = Signature.getInstance("SHA256withRSA")
        signature.initVerify(publicKey)
        signature.update("${pieces[0]}.${pieces[1]}".toByteArray(Charsets.US_ASCII))
        require(signature.verify(decoder.decode(pieces[2])))
        val claims = JSONObject(decoder.decode(pieces[1]).toString(Charsets.UTF_8))
        require(claims.opt("iss") == AUTH)
        val audience = claims.opt("aud")
        if (audience is JSONArray) require(audience.length() in 1..20 &&
            (0 until audience.length()).all { audience.opt(it) is String })
        require(audience == client || (audience is JSONArray && (0 until audience.length()).any { audience.opt(it) == client }))
        if (audience is JSONArray && audience.length() > 1) require(claims.opt("azp") == client)
        if (claims.has("azp")) require(claims.opt("azp") == client)
        val seconds = now() / 1000
        require((claims.opt("exp") as? Number)?.toLong()?.let { it > seconds } == true)
        if (claims.has("nbf")) require((claims.opt("nbf") as? Number)?.toLong()?.let { it <= seconds + 30 } == true)
        if (claims.has("iat")) require((claims.opt("iat") as? Number)?.toLong()?.let { it <= seconds + 30 } == true)
        if (nonce != null) require(claims.opt("nonce") == nonce)
        val subject = claims.requiredText("sub")
        require(subject.length <= 512)
        if (priorSubject != null) require(subject == priorSubject)
        val email = claims.opt("email")?.let { require(it is String && it.length <= 512); it as String }
        return subject to email
    }

    private fun JSONObject.requiredText(name: String): String {
        val value = opt(name)
        require(value is String && value.isNotBlank() && value.length <= 32_768)
        return value
    }

    companion object {
        const val AUTH = "https://auth.openai.com"
        const val RESOURCE = "https://api.openai.com/v1"
        internal fun encode(bytes: ByteArray): String = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
        private fun random(): String = ByteArray(32).also { SecureRandom().nextBytes(it) }.let(::encode)
        internal fun form(values: Map<String, String>) = values.entries.joinToString("&") {
            "${URLEncoder.encode(it.key, "UTF-8")}=${URLEncoder.encode(it.value, "UTF-8")}"
        }
        private fun parseQuery(query: String): Map<String, String> {
            val result = mutableMapOf<String, String>()
            query.split('&').forEach {
                val parts = it.split('=', limit = 2)
                if (parts.size != 2) throw ProviderFailure(AccessProblem.INVALID_CALLBACK)
                val name = URLDecoder.decode(parts[0], "UTF-8")
                if (result.put(name, URLDecoder.decode(parts[1], "UTF-8")) != null)
                    throw ProviderFailure(AccessProblem.INVALID_CALLBACK)
            }
            return result
        }
        private fun reply(socket: java.net.Socket, message: String) {
            val bytes = message.toByteArray(Charsets.UTF_8)
            try {
                socket.getOutputStream().apply {
                    write(("HTTP/1.1 200 OK\r\nContent-Type: text/plain; charset=utf-8\r\nCache-Control: no-store\r\nContent-Security-Policy: default-src 'none'\r\nConnection: close\r\nContent-Length: ${bytes.size}\r\n\r\n").toByteArray(Charsets.US_ASCII))
                    write(bytes); flush()
                }
            } catch (_: IOException) { /* a closed browser must not invalidate an otherwise valid callback */ }
        }
    }
}

class OpenAiAuthHttp : SiwcHttp {
    override suspend fun request(path: String, form: Map<String, String>?): SiwcResponse = withContext(Dispatchers.IO) {
        require((path == "/.well-known/openid-configuration" || path == "/.well-known/jwks.json") && form == null ||
            (path == "/api/accounts/oauth/token" || path == "/api/accounts/oauth/revoke") && form != null)
        val connection = URL("${SiwcProvider.AUTH}$path").openConnection() as HttpURLConnection
        try {
            connection.instanceFollowRedirects = false
            connection.connectTimeout = 15_000; connection.readTimeout = 15_000
            connection.requestMethod = if (form == null) "GET" else "POST"
            connection.setRequestProperty("Accept", "application/json")
            connection.setRequestProperty("User-Agent", "VoxLibris/0.1 Android")
            if (form != null) {
                connection.doOutput = true
                connection.setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
                val body = SiwcProvider.form(form).toByteArray(Charsets.UTF_8)
                connection.setFixedLengthStreamingMode(body.size)
                connection.outputStream.use { it.write(body) }
            }
            val status = connection.responseCode
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            val bytes = java.io.ByteArrayOutputStream()
            stream?.use { input ->
                val buffer = ByteArray(4096)
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    if (bytes.size() + count > 262_144) throw ProviderFailure(AccessProblem.PROVIDER)
                    bytes.write(buffer, 0, count)
                }
            }
            SiwcResponse(status, bytes.toString("UTF-8"))
        } catch (cancelled: CancellationException) { throw cancelled
        } catch (failure: ProviderFailure) { throw failure
        } catch (_: IOException) { throw ProviderFailure(AccessProblem.NETWORK)
        } finally { connection.disconnect() }
    }
}
