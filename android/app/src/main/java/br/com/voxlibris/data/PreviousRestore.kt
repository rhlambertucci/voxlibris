package br.com.voxlibris.data

import br.com.voxlibris.backup.BackupSnapshot
import br.com.voxlibris.reader.PrivateDocuments
import java.io.File
import java.io.FileOutputStream
import java.util.Properties

internal object PreviousRestore {
    fun seal(directory: File, snapshot: BackupSnapshot) {
        val records = File(directory, "records.json")
        require(records.length() <= 64L * 1024 * 1024 && snapshot.documents.size <= 20_000)
        val metadata = Properties().apply {
            setProperty("schema", snapshot.schema.toString())
            setProperty("records.sha256", PrivateDocuments(directory).digest(records))
            setProperty("document.count", snapshot.documents.size.toString())
            snapshot.documents.forEachIndexed { index, document ->
                setProperty("document.$index.book", document.bookId)
                setProperty("document.$index.path", document.path)
                setProperty("document.$index.included", document.included.toString())
            }
        }
        FileOutputStream(File(directory, "recovery.properties")).use { metadata.store(it, null); it.fd.sync() }
    }
}
