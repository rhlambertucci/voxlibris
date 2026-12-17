package br.com.voxlibris.data

import br.com.voxlibris.access.GeminiKeyVerifier
import br.com.voxlibris.access.GeminiVerificationFailure
import br.com.voxlibris.access.GeminiVerificationProblem
import br.com.voxlibris.profile.GenerationFailure
import br.com.voxlibris.profile.GenerationProblem
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONObject

interface GeminiHttp {
    suspend fun generateContent(apiKey: String, modelId: String, body: String): GeminiHttpResponse
    suspend fun getModel(apiKey: String, modelId: String): GeminiHttpResponse
}

class GeminiHttpResponse(val status: Int, val body: String) {
    override fun toString() = "GeminiHttpResponse(status=$status, [protected])"
}

private fun isAcceptedJsonContentType(contentType: String?): Boolean {
    if (contentType.isNullOrBlank()) return true
    val mediaType = contentType.substringBefore(';').trim().lowercase()
    return mediaType.isEmpty() || mediaType == "application/json"
}

class GoogleGeminiHttp internal constructor(
    private val openConnection: (String) -> HttpURLConnection,
) : GeminiHttp {
    constructor() : this({ path ->
        URL("https://generativelanguage.googleapis.com$path").openConnection() as HttpURLConnection
    })

    override suspend fun generateContent(apiKey: String, modelId: String, body: String): GeminiHttpResponse =
        withContext(Dispatchers.IO) {
            require(MODEL_ID_REGEX.matches(modelId))
            val connection = openConnection("/v1beta/models/$modelId:generateContent")
            try {
                connection.instanceFollowRedirects = false
                connection.useCaches = false
                connection.connectTimeout = 15_000
                connection.readTimeout = 60_000
                connection.requestMethod = "POST"
                connection.setRequestProperty("x-goog-api-key", apiKey)
                connection.setRequestProperty("Content-Type", "application/json; charset=utf-8")
                connection.setRequestProperty("Accept", "application/json")
                connection.setRequestProperty("User-Agent", "VoxLibris/0.1 Android")
                connection.doOutput = true
                val bytes = body.toByteArray(Charsets.UTF_8)
                connection.setFixedLengthStreamingMode(bytes.size)
                connection.outputStream.use { it.write(bytes) }
                val status = connection.responseCode
                if (status == 200 && !isAcceptedJsonContentType(connection.contentType)) {
                    throw GenerationFailure(GenerationProblem.INVALID_RESPONSE)
                }
                val responseBody = readLimited(
                    stream = if (status in 200..299) connection.inputStream else connection.errorStream,
                    maxBytes = 1_048_576,
                    deadlineNs = System.nanoTime() + 120_000_000_000L,
                    onLimit = { GenerationFailure(GenerationProblem.INVALID_RESPONSE) },
                    onTimeout = { GenerationFailure(GenerationProblem.NETWORK) },
                )
                GeminiHttpResponse(status, responseBody)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: GenerationFailure) {
                throw failure
            } catch (_: IOException) {
                throw GenerationFailure(GenerationProblem.NETWORK)
            } finally {
                connection.disconnect()
            }
        }

    override suspend fun getModel(apiKey: String, modelId: String): GeminiHttpResponse =
        withContext(Dispatchers.IO) {
            require(MODEL_ID_REGEX.matches(modelId))
            val connection = openConnection("/v1beta/models/$modelId")
            try {
                connection.instanceFollowRedirects = false
                connection.useCaches = false
                connection.connectTimeout = 15_000
                connection.readTimeout = 15_000
                connection.requestMethod = "GET"
                connection.setRequestProperty("x-goog-api-key", apiKey)
                connection.setRequestProperty("Accept", "application/json")
                connection.setRequestProperty("User-Agent", "VoxLibris/0.1 Android")
                val status = connection.responseCode
                if (status == 200 && !isAcceptedJsonContentType(connection.contentType)) {
                    throw GeminiVerificationFailure(GeminiVerificationProblem.PROVIDER)
                }
                val responseBody = readLimited(
                    stream = if (status in 200..299) connection.inputStream else connection.errorStream,
                    maxBytes = 262_144,
                    deadlineNs = System.nanoTime() + 20_000_000_000L,
                    onLimit = { GeminiVerificationFailure(GeminiVerificationProblem.PROVIDER) },
                    onTimeout = { GeminiVerificationFailure(GeminiVerificationProblem.NETWORK) },
                )
                GeminiHttpResponse(status, responseBody)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: GeminiVerificationFailure) {
                throw failure
            } catch (_: IOException) {
                throw GeminiVerificationFailure(GeminiVerificationProblem.NETWORK)
            } finally {
                connection.disconnect()
            }
        }

    private suspend fun readLimited(
        stream: java.io.InputStream?,
        maxBytes: Int,
        deadlineNs: Long,
        onLimit: () -> Throwable,
        onTimeout: () -> Throwable,
    ): String {
        val output = ByteArrayOutputStream()
        stream?.use { input ->
            val buffer = ByteArray(4096)
            while (true) {
                currentCoroutineContext().ensureActive()
                if (System.nanoTime() > deadlineNs) throw onTimeout()
                val count = input.read(buffer)
                if (count < 0) break
                if (output.size() + count > maxBytes) throw onLimit()
                output.write(buffer, 0, count)
            }
        }
        return output.toString("UTF-8")
    }

    companion object {
        private val MODEL_ID_REGEX = Regex("[a-zA-Z0-9._-]{1,128}")
    }
}

class GeminiApiKeyVerifier(private val http: GeminiHttp = GoogleGeminiHttp()) : GeminiKeyVerifier {
    override suspend fun verify(apiKey: String, modelId: String) {
        val response = http.getModel(apiKey, modelId)
        if (response.status != 200) {
            val (errorStatus, reasons) = parseGeminiError(response.body)
            throw GeminiVerificationFailure(mapVerificationProblem(response.status, errorStatus, reasons))
        }
        val json = try {
            require(response.body.length <= 262_144)
            JSONObject(response.body)
        } catch (_: Exception) {
            throw GeminiVerificationFailure(GeminiVerificationProblem.PROVIDER)
        }
        val name = (json.opt("name") as? String)?.trim()
        if (name.isNullOrBlank() || !name.contains(modelId)) {
            throw GeminiVerificationFailure(GeminiVerificationProblem.PROVIDER)
        }
    }

    private fun mapVerificationProblem(
        httpStatus: Int,
        errorStatus: String?,
        reasons: Set<String>,
    ): GeminiVerificationProblem {
        val normalizedStatus = errorStatus?.trim()?.uppercase()?.takeIf { it.isNotEmpty() }
        val normalizedReasons = reasons.mapNotNull { it.trim().uppercase().takeIf(String::isNotEmpty) }.toSet()
        val hasApiKeyReason = "API_KEY_INVALID" in normalizedReasons ||
            normalizedReasons.any { it.startsWith("API_KEY_") }
        val hasQuotaReason = "RATE_LIMIT_EXCEEDED" in normalizedReasons ||
            "QUOTA_EXCEEDED" in normalizedReasons
        return when {
            httpStatus == 429 || normalizedStatus == "RESOURCE_EXHAUSTED" || hasQuotaReason ->
                GeminiVerificationProblem.LIMIT
            httpStatus == 401 || normalizedStatus == "UNAUTHENTICATED" || hasApiKeyReason ->
                GeminiVerificationProblem.INVALID_KEY
            httpStatus == 403 || normalizedStatus == "PERMISSION_DENIED" ||
                httpStatus == 404 || normalizedStatus == "NOT_FOUND" ||
                (httpStatus == 400 && normalizedStatus == "FAILED_PRECONDITION") ||
                normalizedStatus == "FAILED_PRECONDITION" ->
                GeminiVerificationProblem.MODEL_UNAVAILABLE
            else -> GeminiVerificationProblem.PROVIDER
        }
    }
}
