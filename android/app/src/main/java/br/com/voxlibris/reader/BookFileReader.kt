package br.com.voxlibris.reader

import java.io.File

/** Dispatch on verified bytes, never a display name or MIME type supplied by a provider. */
class BookFileReader(private val epub: EpubReader, private val pdf: EpubReader) : EpubReader {
    override suspend fun inspect(file: File): EpubContent {
        val header = file.inputStream().use { input ->
            val bytes = ByteArray(5)
            if (input.read(bytes) == bytes.size) bytes.toString(Charsets.US_ASCII) else ""
        }
        return if (header == "%PDF-") pdf.inspect(file) else epub.inspect(file)
    }
}
