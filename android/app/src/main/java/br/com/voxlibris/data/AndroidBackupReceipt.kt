package br.com.voxlibris.data

import android.util.AtomicFile
import br.com.voxlibris.backup.BackupReceipt
import java.io.File

class AndroidBackupReceipt(path: File) : BackupReceipt {
    private val file = AtomicFile(path)
    override suspend fun lastRevision(): String? = synchronized(this) {
        try { file.readFully().toString(Charsets.US_ASCII) }
        catch (_: java.io.FileNotFoundException) { null }
    }
    override suspend fun exported(revision: String) = synchronized(this) {
        val output = file.startWrite()
        try { output.write(revision.toByteArray(Charsets.US_ASCII)); file.finishWrite(output) }
        catch (failure: Throwable) { file.failWrite(output); throw failure }
    }
}
