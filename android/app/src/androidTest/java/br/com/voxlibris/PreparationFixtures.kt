package br.com.voxlibris

import android.content.res.AssetManager
import java.io.ByteArrayOutputStream
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/** Same compact authored book for synthetic-codec and opt-in Kokoro integration tests. */
internal fun compactPreparationEpub(assets: AssetManager): ByteArray {
    val bytes = ByteArrayOutputStream()
    ZipOutputStream(bytes).use { output ->
        output.setComment(UUID.randomUUID().toString())
        ZipInputStream(assets.open("epub/corpus-1.epub")).use { input ->
            while (true) {
                val entry = input.nextEntry ?: break
                output.putNextEntry(ZipEntry(entry.name))
                val original = input.readBytes()
                output.write(if (entry.name == "OPS/one.xhtml") original.toString(Charsets.UTF_8)
                    .replace(Regex("<p>Parágrafo .*?</p>"), "").toByteArray(Charsets.UTF_8) else original)
                output.closeEntry()
            }
        }
    }
    return bytes.toByteArray()
}
