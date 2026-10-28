package br.com.voxlibris.backup

import java.io.File
import java.io.ByteArrayInputStream
import java.io.DataInputStream
import java.io.IOException
import java.util.Properties
import java.util.zip.ZipInputStream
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

class BackupsTest {
    @get:Rule val temporary = TemporaryFolder()

    @Test fun successfulExportPublishesProtectedCopyAndClearsOnlyCapturedRevision() = runBlocking {
        val source = Records()
        val receipt = Receipt()
        val backups = Backups(source, receipt, temporary.newFolder())
        val destination = temporary.newFile()
        assertTrue(backups.pending())
        backups.export("senha segura".toCharArray(), true, object : BackupDestination {
            override suspend fun write(file: File) { file.copyTo(destination, overwrite = true) }
            override suspend fun abort() { destination.delete() }
        })
        assertFalse(backups.pending())
        assertFalse(destination.readText(Charsets.ISO_8859_1).contains("private reading notes"))
        source.revision = "changed"
        assertTrue(backups.pending())
    }

    private class Records : BackupSource {
        var revision = "initial"
        override suspend fun revision() = revision
        override suspend fun capture(directory: File, includeDocuments: Boolean): BackupSnapshot {
            val records = File(directory, "records.json").apply { writeText("private reading notes") }
            return BackupSnapshot(revision, 13, listOf(BackupEntry("records.json", records)), emptyList())
        }
    }

    @Test fun exportCanBeAuthenticatedAndInventoriedWithoutTheApplication() = runBlocking {
        val destination = temporary.newFile()
        val password = "senha segura".toCharArray()
        val report = Backups(Records(), Receipt(), temporary.newFolder()).export(password, false, target(destination))
        assertTrue(password.all { it == '\u0000' })
        assertTrue(report.iterations in 600_000..3_000_000)
        val bytes = destination.readBytes()
        val files = unzip(decrypt(bytes, "senha segura"))
        assertEquals("private reading notes", files.getValue("records.json").toString(Charsets.UTF_8))
        val manifest = Properties().apply { load(files.getValue("manifest.properties").inputStream()) }
        assertEquals("false", manifest.getProperty("documentsRequested"))
        assertEquals("false", manifest.getProperty("credentialsIncluded"))
        assertEquals("records.json", manifest.getProperty("entry.0.path"))
        assertEquals("abd8a9840c4032d72e6a8f7e2b2f3147e94c4125b3dffa05d15e9ca5064f1d68", manifest.getProperty("entry.0.sha256"))
        assertThrows(Exception::class.java) { decrypt(bytes, "senha errada") }
        assertThrows(Exception::class.java) { decrypt(bytes.copyOf(bytes.size - 1), "senha segura") }
        assertThrows(Exception::class.java) {
            decrypt(bytes.clone().apply { this[lastIndex - 20] = (this[lastIndex - 20].toInt() xor 1).toByte() }, "senha segura")
        }
        assertThrows(Exception::class.java) {
            decrypt(bytes.clone().apply { this[20] = (this[20].toInt() xor 1).toByte() }, "senha segura")
        }
        Unit
    }

    @Test fun failedOrCancelledPublicationPreservesReceiptRecordsAndEarlierBackup() = runBlocking {
        for (failure in listOf(IOException("full"), CancellationException("cancelled"))) {
            val source = Records()
            val receipt = Receipt().apply { revision = "previous" }
            val workspace = temporary.newFolder()
            val earlier = temporary.newFile().apply { writeText("earlier backup") }
            val partial = temporary.newFile()
            val password = "senha segura".toCharArray()
            try {
                Backups(source, receipt, workspace).export(password, true, object : BackupDestination {
                    override suspend fun write(file: File) { partial.writeText("partial"); throw failure }
                    override suspend fun abort() { partial.delete() }
                })
                fail("Export must fail")
            } catch (caught: Exception) { assertSame(failure, caught) }
            assertEquals("earlier backup", earlier.readText())
            assertEquals("initial", source.revision)
            assertEquals("previous", receipt.revision)
            assertFalse(partial.exists())
            assertTrue(workspace.listFiles()!!.isEmpty())
            assertTrue(password.all { it == '\u0000' })
        }
    }

    @Test fun editsDuringPublicationRemainPendingAndEachExportHasFreshRandomness() = runBlocking {
        val source = Records()
        val receipt = Receipt()
        val backups = Backups(source, receipt, temporary.newFolder())
        val first = temporary.newFile()
        val second = temporary.newFile()
        backups.export("senha segura".toCharArray(), true, object : BackupDestination {
            override suspend fun write(file: File) { file.copyTo(first, true); source.revision = "later" }
            override suspend fun abort() { first.delete() }
        })
        assertTrue(backups.pending())
        backups.export("senha segura".toCharArray(), true, target(second))
        assertFalse(backups.pending())
        assertFalse(first.readBytes().copyOfRange(16, 60).contentEquals(second.readBytes().copyOfRange(16, 60)))
    }

    private fun target(destination: File) = object : BackupDestination {
        override suspend fun write(file: File) { file.copyTo(destination, true) }
        override suspend fun abort() { destination.delete() }
    }

    private fun decrypt(bytes: ByteArray, password: String): ByteArray {
        val input = DataInputStream(ByteArrayInputStream(bytes))
        val magic = ByteArray(8).also(input::readFully)
        assertEquals("VXLBAK01", magic.toString(Charsets.US_ASCII))
        assertEquals(1, input.readInt())
        val iterations = input.readInt()
        val salt = ByteArray(32).also(input::readFully)
        val nonce = ByteArray(12).also(input::readFully)
        val key = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
            .generateSecret(PBEKeySpec(password.toCharArray(), salt, iterations, 256)).encoded
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, nonce))
        cipher.updateAAD(bytes.copyOfRange(0, 60))
        return cipher.doFinal(bytes.copyOfRange(60, bytes.size))
    }

    private fun unzip(bytes: ByteArray): Map<String, ByteArray> = buildMap {
        ZipInputStream(bytes.inputStream()).use { zip ->
            while (true) { val entry = zip.nextEntry ?: break; put(entry.name, zip.readBytes()) }
        }
    }

    private class Receipt : BackupReceipt {
        var revision: String? = null
        override suspend fun lastRevision() = revision
        override suspend fun exported(revision: String) { this.revision = revision }
    }

    @Test fun documentSelectionAndAbsentFilesAreExplicitInTheProtectedInventory() = runBlocking {
        val document = temporary.newFile().apply { writeText("EPUB fixture") }
        val path = "documents/${"a".repeat(64)}.epub"
        val source = object : BackupSource {
            override suspend fun revision() = "same"
            override suspend fun capture(directory: File, includeDocuments: Boolean): BackupSnapshot {
                val records = File(directory, "records.json").apply { writeText("records") }
                return BackupSnapshot("same", 13,
                    listOf(BackupEntry("records.json", records)) + if (includeDocuments) listOf(BackupEntry(path, document)) else emptyList(),
                    listOf(BackupDocument("book", path, includeDocuments), BackupDocument("missing", "documents/${"b".repeat(64)}.pdf", false)))
            }
        }
        for (include in listOf(true, false)) {
            val destination = temporary.newFile()
            val report = Backups(source, Receipt(), temporary.newFolder()).export("senha segura".toCharArray(), include, target(destination))
            val entries = unzip(decrypt(destination.readBytes(), "senha segura"))
            val manifest = Properties().apply { load(entries.getValue("manifest.properties").inputStream()) }
            assertEquals(include, path in entries)
            assertEquals(include.toString(), manifest.getProperty("document.0.included"))
            assertEquals("false", manifest.getProperty("document.1.included"))
            assertEquals(if (include) 1 else 0, report.missingDocuments)
        }
    }

    @Test fun failedCaptureAndInvalidPasswordNeverAdvanceTheReceipt() = runBlocking {
        val receipt = Receipt()
        val source = object : BackupSource {
            override suspend fun revision() = "unchanged"
            override suspend fun capture(directory: File, includeDocuments: Boolean): BackupSnapshot = throw IOException("full staging")
        }
        val workspace = temporary.newFolder()
        for (password in listOf("short", "senha segura")) {
            val destination = temporary.newFile()
            val secret = password.toCharArray()
            try { Backups(source, receipt, workspace).export(secret, true, target(destination)); fail("Expected failure") }
            catch (_: Exception) { }
            assertNull(receipt.revision)
            assertFalse(destination.exists())
            assertTrue(secret.all { it == '\u0000' })
            assertTrue(workspace.listFiles()!!.isEmpty())
        }
    }
}
