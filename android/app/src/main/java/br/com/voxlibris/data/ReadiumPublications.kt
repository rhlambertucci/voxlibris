package br.com.voxlibris.data

import android.content.Context
import br.com.voxlibris.reader.EpubContent
import br.com.voxlibris.reader.EpubReader
import br.com.voxlibris.reader.EpubIndex
import java.io.File
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.readium.r2.shared.publication.Publication
import org.readium.r2.shared.util.Try
import org.readium.r2.shared.util.asset.AssetRetriever
import org.readium.r2.shared.util.getOrElse
import org.readium.r2.shared.util.http.*
import org.readium.r2.shared.util.toUrl
import org.readium.r2.streamer.PublicationOpener
import org.readium.r2.streamer.parser.epub.EpubParser

/** Only local EPUBs. HTTP is refused even if a publication references a remote resource. */
class ReadiumPublications(context: Context) : EpubReader {
    private val http = object : HttpClient {
        override suspend fun stream(request: HttpRequest): HttpTry<HttpStreamResponse> =
            Try.failure(HttpError.IO(IOException("Offline publication")))
    }
    private val assets = AssetRetriever(context.contentResolver, http)
    private val opener = PublicationOpener(publicationParser = EpubParser())

    suspend fun open(file: File): Publication {
        val asset = assets.retrieve(file.toUrl()).getOrElse { throw IOException("Invalid EPUB asset") }
        return opener.open(asset, allowUserInteraction = false).getOrElse {
            asset.close()
            throw IOException("Unsupported or protected EPUB")
        }
    }

    override suspend fun inspect(file: File): EpubContent = withContext(Dispatchers.IO) {
        val publication = open(file)
        try {
            check(publication.readingOrder.isNotEmpty())
            EpubIndex().inspect(file)
        } finally { publication.close() }
    }
}
