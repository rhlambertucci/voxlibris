package br.com.voxlibris.data

import br.com.voxlibris.profile.GenerationFailure
import br.com.voxlibris.profile.GenerationProblem
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.ServerSocket
import java.net.URL
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.fail
import org.junit.Test

class OpenAiProfileHttpTest {
    @Test fun http200AcceptsMissingOrEventStreamContentTypeAndRejectsIncompatibleTypes() = runTest {
        val validSse =
            "data: {\"type\":\"response.completed\",\"response\":{\"status\":\"completed\",\"output\":[{\"type\":\"message\",\"role\":\"assistant\",\"content\":[{\"type\":\"output_text\",\"text\":\"ok\"}]}]}}\n\n"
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
                    val headers =
                        "HTTP/1.1 200 OK\r\n${contentTypeHeader}Content-Length: ${payload.size}\r\nConnection: close\r\n\r\n"
                    socket.getOutputStream().apply {
                        write(headers.toByteArray(Charsets.US_ASCII))
                        write(payload)
                        flush()
                    }
                }
            }
            thread.start()
            return try {
                val http = OpenAiProfileHttp {
                    URL("http://127.0.0.1:${server.localPort}/v1/responses").openConnection() as HttpURLConnection
                }
                http.responses("fictitious-token", "{}")
            } finally {
                thread.join(2_000)
            }
        }
    }
}
