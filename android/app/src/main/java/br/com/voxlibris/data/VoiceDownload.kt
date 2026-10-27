package br.com.voxlibris.data

import br.com.voxlibris.voice.VoiceResourceException
import java.io.FilterInputStream
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URI
import javax.net.ssl.HttpsURLConnection

/** Downloads public, fixed model resources. No text or credentials are part of the request. */
object VoiceDownload {
    fun open(): InputStream {
        var uri = URI(VoiceBundle.URL)
        repeat(5) {
            if (uri.scheme != "https" || uri.host !in setOf("github.com", "release-assets.githubusercontent.com",
                    "objects.githubusercontent.com", "github-releases.githubusercontent.com") || uri.userInfo != null)
                throw VoiceResourceException("O endereço de download não pôde ser verificado. Tente novamente mais tarde.")
            val connection = uri.toURL().openConnection() as HttpsURLConnection
            connection.instanceFollowRedirects = false
            connection.connectTimeout = 20000
            connection.readTimeout = 20000
            connection.setRequestProperty("User-Agent", "VoxLibris/0.1 local-voice-resources")
            try {
                val code = connection.responseCode
                if (code in setOf(301, 302, 303, 307, 308)) {
                    val target = connection.getHeaderField("Location") ?: throw java.io.IOException("redirect")
                    uri = uri.resolve(target)
                    connection.disconnect()
                } else {
                    if (code != HttpURLConnection.HTTP_OK) throw java.io.IOException("download unavailable")
                    return object : FilterInputStream(connection.inputStream) {
                        override fun close() { try { super.close() } finally { connection.disconnect() } }
                    }
                }
            } catch (error: Exception) { connection.disconnect(); throw error }
        }
        throw VoiceResourceException("Não foi possível iniciar o download. Confira a conexão e tente novamente.")
    }
}
