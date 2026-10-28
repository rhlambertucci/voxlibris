package br.com.voxlibris.data

import br.com.voxlibris.backup.BackupDocument
import br.com.voxlibris.backup.BackupSnapshot
import br.com.voxlibris.backup.RestoreArchive
import br.com.voxlibris.reader.PrivateDocuments
import java.io.File
import java.io.FileOutputStream
import java.util.Properties
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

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

    suspend fun copyLatest(recovery: File, destination: File): RestoreArchive? {
        val directory = recovery.listFiles()?.filter {
            it.isDirectory && it.name.startsWith("before-restore-") && File(it, "READY").isFile
        }?.maxByOrNull { File(it, "READY").lastModified() } ?: return null
        val metadataFile = File(directory, "recovery.properties")
        require(metadataFile.isFile && metadataFile.length() <= 16L * 1024 * 1024)
        val metadata = Properties().apply { metadataFile.inputStream().use(::load) }
        val count = requireNotNull(metadata.getProperty("document.count")).toInt()
        require(count in 0..20_000)
        val documents = (0 until count).map { index ->
            val path = requireNotNull(metadata.getProperty("document.$index.path"))
            require(path.matches(Regex("documents/[a-f0-9]{64}\\.(epub|pdf)")))
            BackupDocument(requireNotNull(metadata.getProperty("document.$index.book")), path,
                requireNotNull(metadata.getProperty("document.$index.included")).toBooleanStrict())
        }
        require(File(directory, "records.json").length() <= 64L * 1024 * 1024)
        val paths = listOf("records.json") + documents.filter { it.included }.map { it.path }.distinct()
        for (path in paths) {
            currentCoroutineContext().ensureActive()
            val source = File(directory, path)
            require(source.canonicalPath.startsWith(directory.canonicalPath + File.separator) && source.isFile)
            val target = File(destination, path)
            check(target.parentFile!!.isDirectory || target.parentFile!!.mkdirs())
            source.inputStream().use { input -> target.outputStream().use { output ->
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val length = input.read(buffer)
                    if (length < 0) break
                    output.write(buffer, 0, length)
                }
            } }
        }
        return RestoreArchive(destination, requireNotNull(metadata.getProperty("schema")).toInt(), documents,
            requireNotNull(metadata.getProperty("records.sha256")))
    }
}
