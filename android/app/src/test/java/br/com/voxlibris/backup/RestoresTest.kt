package br.com.voxlibris.backup

import java.io.File
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.security.MessageDigest
import java.util.Properties
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class RestoresTest {
    @get:Rule val temporary = TemporaryFolder()
    private class State : RestoreStore {
        var current = "current"
        override suspend fun revision() = current
        override suspend fun validate(archive: RestoreArchive) = RestoreSummary(1,
            archive.documents.count { it.included }, archive.documents.count { !it.included })
        override suspend fun replace(archive: RestoreArchive, expectedRevision: String): File {
            check(current == expectedRevision)
            current = "restored"
            return archive.directory
        }
    }

    @Test fun inputAboveFormerSizeCeilingStillRequiresValidFormatAndLeavesNoStaging() = runBlocking {
        val state = State()
        val workspace = temporary.newFolder()
        var remaining = 129L * 1024 * 1024
        val input = object : java.io.InputStream() {
            override fun read(): Int = if (remaining-- > 0) 0 else -1
            override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
                if (remaining <= 0) return -1
                val count = minOf(remaining, length.toLong()).toInt()
                buffer.fill(0, offset, offset + count)
                remaining -= count
                return count
            }
        }
        try { Restores(state, workspace).inspect({ input }, "senha segura".toCharArray()); fail("Invalid format") }
        catch (failure: IllegalArgumentException) { assertEquals("Formato de backup desconhecido.", failure.message) }
        assertEquals(0L, remaining)
        assertEquals("current", state.current)
        assertTrue(workspace.listFiles()!!.isEmpty())
    }

    @Test fun productionExportCanBeInspectedAndRestoredWithoutChangingBackupBytes() = runBlocking {
        val source = object : BackupSource {
            override suspend fun revision() = "source"
            override suspend fun capture(directory: File, includeDocuments: Boolean): BackupSnapshot {
                val records = File(directory, "records.json").apply { writeText("{}") }
                return BackupSnapshot("source", 13, listOf(BackupEntry("records.json", records)), emptyList())
            }
        }
        val receipt = object : BackupReceipt {
            override suspend fun lastRevision(): String? = null
            override suspend fun exported(revision: String) {}
        }
        val backup = temporary.newFile()
        Backups(source, receipt, temporary.newFolder()).export("senha segura".toCharArray(), false,
            object : BackupDestination {
                override suspend fun write(file: File) { file.copyTo(backup, overwrite = true) }
                override suspend fun abort() {}
            })
        val original = backup.readBytes()
        val state = State()
        val restores = Restores(state, temporary.newFolder())
        val preview = restores.inspect({ backup.inputStream() }, "senha segura".toCharArray())
        restores.confirm(preview)
        assertEquals("restored", state.current)
        assertArrayEquals(original, backup.readBytes())
    }

    @Test fun duplicateManifestKeysAreRejectedEvenWhenEnvelopeIsAuthenticated() = runBlocking {
        val state = State()
        val backup = fixture(duplicateManifest = true)
        try { Restores(state, temporary.newFolder()).inspect({ backup.inputStream() }, "senha segura".toCharArray()); fail("Duplicate manifest key") }
        catch (_: IllegalArgumentException) {}
        assertEquals("current", state.current)
    }

    @Test fun productionExportWithMultipleLargeDocumentsCanBeInspectedAndConfirmed() = runBlocking {
        val source = object : BackupSource {
            override suspend fun revision() = "large-library"
            override suspend fun capture(directory: File, includeDocuments: Boolean): BackupSnapshot {
                val records = File(directory, "records.json").apply { writeText("{}") }
                val entries = mutableListOf(BackupEntry("records.json", records))
                val documents = (0 until 2).map { index ->
                    val file = File(directory, "book-$index")
                    val digest = MessageDigest.getInstance("SHA-256")
                    file.outputStream().use { output ->
                        val buffer = ByteArray(1024 * 1024)
                        buffer[0] = index.toByte()
                        repeat(129) { output.write(buffer); digest.update(buffer) }
                    }
                    val hash = digest.digest().joinToString("") { "%02x".format(it) }
                    val path = "documents/$hash.pdf"
                    entries += BackupEntry(path, file)
                    BackupDocument("book-$index", path, true)
                }
                return BackupSnapshot("large-library", 13, entries, documents)
            }
        }
        val backup = temporary.newFile()
        Backups(source, object : BackupReceipt {
            override suspend fun lastRevision(): String? = null
            override suspend fun exported(revision: String) {}
        }, temporary.newFolder()).export("senha segura".toCharArray(), true, object : BackupDestination {
            override suspend fun write(file: File) { file.copyTo(backup, overwrite = true) }
            override suspend fun abort() {}
        })
        val state = State()
        val restores = Restores(state, temporary.newFolder())
        val preview = restores.inspect({ backup.inputStream() }, "senha segura".toCharArray())
        assertEquals(RestoreSummary(1, 2, 0), preview.summary)
        assertEquals("current", state.current)
        restores.confirm(preview)
        assertEquals("restored", state.current)
        assertTrue(backup.isFile)
    }

    @Test fun authenticatedInspectionDoesNotReplaceUntilConfirmedAndConfirmationCannotBeReplayed() = runBlocking {
        val state = State()
        val restores = Restores(state, temporary.newFolder())
        val backup = fixture()
        val preview = restores.inspect({ backup.inputStream() }, "senha segura".toCharArray())
        assertEquals(RestoreSummary(1, 0, 0), preview.summary)
        assertEquals("current", state.current)
        restores.confirm(preview)
        assertEquals("restored", state.current)
        try { restores.confirm(preview); fail("Replayed confirmation") } catch (_: IllegalStateException) {}
    }

    @Test fun wrongPasswordTamperingTruncationAndIncompatibleHeadersLeaveCurrentStateAndNoStaging() = runBlocking {
        val backup = fixture()
        val invalid = listOf(backup to "wrong password",
            backup.copyOf().also { it[it.lastIndex] = (it.last().toInt() xor 1).toByte() } to "senha segura",
            backup.copyOf(backup.size - 8) to "senha segura",
            backup.copyOf().also { it[11] = 2 } to "senha segura",
            backup.copyOf().also { it[12] = 127 } to "senha segura")
        for ((bytes, secret) in invalid) {
            val state = State()
            val workspace = temporary.newFolder()
            val password = secret.toCharArray()
            try { Restores(state, workspace).inspect({ bytes.inputStream() }, password); fail("Invalid backup") }
            catch (_: Exception) {}
            assertEquals("current", state.current)
            assertTrue(password.all { it == '\u0000' })
            assertTrue(workspace.listFiles()!!.isEmpty())
        }
    }

    @Test fun authenticatedButDivergentInventoryHashAndUnsafePathsAreRejected() = runBlocking {
        for (backup in listOf(
            fixture(manifestChange = { setProperty("entry.0.sha256", "0".repeat(64)) }),
            fixture(manifestChange = { setProperty("entry.count", "2") }),
            fixture(manifestChange = { setProperty("document.count", "1") }),
            fixture(path = "../outside"),
            fixture(manifestChange = { setProperty("schema", "future") })
        )) {
            val state = State()
            try { Restores(state, temporary.newFolder()).inspect({ backup.inputStream() }, "senha segura".toCharArray()); fail("Divergent archive") }
            catch (_: Exception) {}
            assertEquals("current", state.current)
        }
        assertFalse(File(temporary.root, "outside").exists())
    }

    @Test fun changedCurrentStateDiscardAndForeignInspectionRequireReinspection() = runBlocking {
        val state = State()
        val restores = Restores(state, temporary.newFolder())
        val backup = fixture()
        val preview = restores.inspect({ backup.inputStream() }, "senha segura".toCharArray())
        val other = Restores(state, temporary.newFolder())
        try { other.confirm(preview); fail("Foreign inspection") } catch (_: IllegalStateException) {}
        state.current = "changed"
        try { restores.confirm(preview); fail("Current state changed") } catch (_: IllegalStateException) {}
        assertEquals("changed", state.current)
        val discarded = restores.inspect({ backup.inputStream() }, "senha segura".toCharArray())
        restores.discard()
        try { restores.confirm(discarded); fail("Discarded preview") } catch (_: IllegalStateException) {}
    }

    @Test fun cancellationDuringInputLeavesCurrentStateAndClearsPassword() = runBlocking {
        val state = State()
        val workspace = temporary.newFolder()
        val password = "senha segura".toCharArray()
        try {
            Restores(state, workspace).inspect({ throw CancellationException("interrupted") }, password)
            fail("Cancelled inspection")
        } catch (_: CancellationException) {}
        assertEquals("current", state.current)
        assertTrue(workspace.listFiles()!!.isEmpty())
        assertTrue(password.all { it == '\u0000' })
    }

    private fun fixture(path: String = "records.json", duplicateManifest: Boolean = false,
        manifestChange: Properties.() -> Unit = {}): ByteArray {
        val records = "{}".toByteArray()
        val manifest = Properties().apply {
            setProperty("format", "1"); setProperty("schema", "13")
            setProperty("cipher", "AES-256-GCM"); setProperty("kdf", "PBKDF2-HMAC-SHA-256")
            setProperty("iterations", "600000"); setProperty("documentsRequested", "false")
            for (excluded in listOf("audioIncluded", "credentialsIncluded", "voicesIncluded")) setProperty(excluded, "false")
            setProperty("entry.count", "1"); setProperty("document.count", "0")
            setProperty("entry.0.path", path); setProperty("entry.0.bytes", "2")
            setProperty("entry.0.sha256", MessageDigest.getInstance("SHA-256").digest(records).joinToString("") { "%02x".format(it) })
            manifestChange()
        }
        val zip = ByteArrayOutputStream().apply { ZipOutputStream(this).use { output ->
            output.putNextEntry(ZipEntry(path)); output.write(records); output.closeEntry()
            output.putNextEntry(ZipEntry("manifest.properties")); manifest.store(output, null)
            if (duplicateManifest) output.write("\nformat=1\n".toByteArray())
            output.closeEntry()
        } }.toByteArray()
        val header = ByteArrayOutputStream().apply { DataOutputStream(this).apply {
            writeBytes("VXLBAK01"); writeInt(1); writeInt(600_000); write(ByteArray(32)); write(ByteArray(12))
        } }.toByteArray()
        val key = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(
            PBEKeySpec("senha segura".toCharArray(), ByteArray(32), 600_000, 256)).encoded
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, ByteArray(12)))
        cipher.updateAAD(header)
        return header + cipher.doFinal(zip)
    }
    @Test fun requiresInspectionBeforeConfirmation() = runBlocking {
        val store = object : RestoreStore {
            override suspend fun revision() = "current"
            override suspend fun validate(archive: RestoreArchive) = RestoreSummary(1, 0, 0)
            override suspend fun replace(archive: RestoreArchive, expectedRevision: String): File = error("must not replace")
        }
        val restores = Restores(store, temporary.newFolder())
        val password = "senha segura".toCharArray()
        try { restores.inspect({ byteArrayOf(1, 2, 3).inputStream() }, password); fail("Invalid archive") }
        catch (_: Exception) {}
        assertTrue(password.all { it == '\u0000' })
    }
}
