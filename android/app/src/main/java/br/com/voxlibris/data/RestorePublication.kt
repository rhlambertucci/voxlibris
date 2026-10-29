package br.com.voxlibris.data

import android.system.Os
import android.system.OsConstants
import android.util.AtomicFile
import androidx.room.RoomDatabase
import androidx.sqlite.db.SupportSQLiteDatabase
import br.com.voxlibris.voice.LocalVoice
import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.Properties
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

internal class RestorePublication(private val root: File) {
    private val settings = File(root, "settings")
    private val selection = File(settings, "local-voice")
    private val journal = AtomicFile(File(settings, "restore-publication"))

    fun publish(database: SupportSQLiteDatabase, voice: LocalVoice) = synchronized(selectionLock(selection)) {
        check(!hasJournal()) { "Há uma recuperação pendente. Reabra o aplicativo antes de restaurar." }
        check(settings.isDirectory || settings.mkdirs())
        syncDirectory(root)
        val token = UUID.randomUUID().toString()
        val previous = if (selection.exists()) selection.readText() else ""
        val record = Properties().apply {
            setProperty("database", database.path)
            setProperty("token", token)
            setProperty("previous", previous)
            setProperty("next", voice.name)
        }
        val output = journal.startWrite()
        try { record.store(output, null); output.fd.sync(); journal.finishWrite(output) }
        catch (failure: Throwable) { journal.failWrite(output); throw failure }
        val persisted = Properties().apply { journal.openRead().use(::load) }
        check(persisted.getProperty("token") == token)
        syncDirectory(settings)
        database.execSQL("CREATE TABLE IF NOT EXISTS restore_publication (id INTEGER PRIMARY KEY NOT NULL, token TEXT NOT NULL)")
        database.execSQL("INSERT OR REPLACE INTO restore_publication (id, token) VALUES (1, ?)", arrayOf(token))
        writeSelection(voice.name)
    }

    fun recover(database: SupportSQLiteDatabase) {
        while (true) {
            val token = synchronized(selectionLock(selection)) {
                if (!hasJournal()) return
                val record = Properties().apply { journal.openRead().use(::load) }
                if (record.getProperty("database") != database.path) return
                record.getProperty("token")
            }
            database.query("PRAGMA wal_checkpoint(FULL)").use { cursor ->
                check(cursor.moveToFirst() && cursor.getInt(0) == 0 && cursor.getInt(1) == cursor.getInt(2)) {
                    "Não foi possível sincronizar a restauração. Reabra o aplicativo para recuperar."
                }
            }
            var completed = false
            database.beginTransaction()
            try {
                synchronized(selectionLock(selection)) {
                    if (!hasJournal()) completed = true
                    else {
                        val current = Properties().apply { journal.openRead().use(::load) }
                        if (current.getProperty("token") == token) {
                            recoverLocked(database)
                            completed = true
                        }
                    }
                }
                database.setTransactionSuccessful()
            } finally { database.endTransaction() }
            if (completed) return
        }
    }

    private fun hasJournal() = journal.baseFile.exists() || File(journal.baseFile.path + ".bak").exists()

    private fun recoverLocked(database: SupportSQLiteDatabase) {
        val record = Properties().apply { journal.openRead().use(::load) }
        if (record.getProperty("database") != database.path) return
        val hasMarker = database.query("SELECT 1 FROM sqlite_master WHERE type = 'table' AND name = 'restore_publication'").use { it.moveToFirst() }
        val committed = hasMarker && database.query("SELECT token FROM restore_publication WHERE id = 1").use {
            it.moveToFirst() && it.getString(0) == record.getProperty("token")
        }
        val selected = record.getProperty(if (committed) "next" else "previous")
        if (selected.isNotEmpty()) LocalVoice.valueOf(selected)
        writeSelection(selected)
        journal.delete()
        check(!hasJournal())
        syncDirectory(settings)
        if (hasMarker) database.execSQL("DROP TABLE restore_publication")
    }

    private fun writeSelection(value: String) {
        if (value.isEmpty() && !selection.exists()) return
        if (selection.isFile && selection.readText() == value) return
        if (value.isEmpty()) {
            check(!selection.exists() || selection.delete())
        } else {
            val temporary = File.createTempFile("restore-voice-", ".tmp", settings)
            try {
                FileOutputStream(temporary).use { it.write(value.toByteArray(Charsets.UTF_8)); it.fd.sync() }
                Files.move(temporary.toPath(), selection.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
            } finally { temporary.delete() }
        }
        syncDirectory(settings)
    }

    companion object {
        private val selectionLocks = ConcurrentHashMap<String, Any>()

        internal fun selectionLock(file: File): Any = selectionLocks.getOrPut(file.canonicalPath) { Any() }

        internal fun checkSelectionWritable(file: File) {
            val journal = File(file.parentFile, "restore-publication")
            check(!journal.exists() && !File(journal.path + ".bak").exists()) {
                "Há uma restauração pendente. Reabra o aplicativo antes de selecionar outra voz."
            }
        }

        fun callback(root: File) = object : RoomDatabase.Callback() {
            override fun onOpen(db: SupportSQLiteDatabase) { RestorePublication(root).recover(db) }
        }

        fun syncDirectory(directory: File) {
            val descriptor = Os.open(directory.path, OsConstants.O_RDONLY, 0)
            try { Os.fsync(descriptor) } finally { Os.close(descriptor) }
        }
    }
}
