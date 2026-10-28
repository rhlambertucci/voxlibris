package br.com.voxlibris.backup

import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.File
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Properties
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import javax.crypto.Cipher
import javax.crypto.CipherOutputStream
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

internal object BackupContainer {
    fun write(snapshot: BackupSnapshot, password: CharArray, includeDocuments: Boolean, output: File,
        checkActive: () -> Unit): BackupReport {
        val random = SecureRandom()
        val salt = ByteArray(32).also(random::nextBytes)
        val nonce = ByteArray(12).also(random::nextBytes)
        val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        val calibrationStart = System.nanoTime()
        derive(factory, password, salt, 100_000).fill(0)
        val calibrationNs = (System.nanoTime() - calibrationStart).coerceAtLeast(1)
        val iterations = (100_000L * 750_000_000L / calibrationNs).coerceIn(600_000L, 3_000_000L).toInt()
        checkActive()
        val started = System.nanoTime()
        val key = derive(factory, password, salt, iterations)
        val derivationMs = (System.nanoTime() - started) / 1_000_000
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        try { cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, nonce)) }
        finally { key.fill(0) }
        val header = ByteArrayOutputStream().apply {
            DataOutputStream(this).apply {
                write("VXLBAK01".toByteArray(Charsets.US_ASCII))
                writeInt(1)
                writeInt(iterations)
                write(salt)
                write(nonce)
            }
        }.toByteArray()
        cipher.updateAAD(header)
        val manifest = Properties().apply {
            setProperty("format", "1")
            setProperty("schema", snapshot.schema.toString())
            setProperty("createdAt", System.currentTimeMillis().toString())
            setProperty("documentsRequested", includeDocuments.toString())
            setProperty("audioIncluded", "false")
            setProperty("credentialsIncluded", "false")
            setProperty("voicesIncluded", "false")
            setProperty("cipher", "AES-256-GCM")
            setProperty("kdf", "PBKDF2-HMAC-SHA-256")
            setProperty("iterations", iterations.toString())
            setProperty("derivationMs", derivationMs.toString())
            setProperty("provider", "${cipher.provider.name}/${factory.provider.name}")
            setProperty("entry.count", snapshot.entries.size.toString())
            setProperty("document.count", snapshot.documents.size.toString())
            snapshot.documents.forEachIndexed { index, document ->
                setProperty("document.$index.bookId", document.bookId)
                setProperty("document.$index.path", document.path)
                setProperty("document.$index.included", document.included.toString())
            }
        }
        require(snapshot.entries.map { it.path }.distinct().size == snapshot.entries.size)
        output.outputStream().buffered().use { target ->
            target.write(header)
            ZipOutputStream(CipherOutputStream(target, cipher)).use { zip ->
                snapshot.entries.forEachIndexed { index, entry ->
                    checkActive()
                    require(entry.path == "records.json" || entry.path.matches(Regex("documents/[a-f0-9]{64}\\.(epub|pdf)")))
                    zip.putNextEntry(ZipEntry(entry.path))
                    val digest = MessageDigest.getInstance("SHA-256")
                    var bytes = 0L
                    entry.file.inputStream().use { input ->
                        val buffer = ByteArray(64 * 1024)
                        while (true) {
                            checkActive()
                            val count = input.read(buffer)
                            if (count < 0) break
                            digest.update(buffer, 0, count)
                            zip.write(buffer, 0, count)
                            bytes += count
                        }
                    }
                    zip.closeEntry()
                    manifest.setProperty("entry.$index.path", entry.path)
                    manifest.setProperty("entry.$index.bytes", bytes.toString())
                    manifest.setProperty("entry.$index.sha256", digest.digest().hex())
                }
                zip.putNextEntry(ZipEntry("manifest.properties"))
                manifest.store(zip, null)
                zip.closeEntry()
                checkActive()
            }
        }
        return BackupReport(iterations, derivationMs, cipher.provider.name, output.length(),
            snapshot.documents.count { it.included }, if (includeDocuments) snapshot.documents.count { !it.included } else 0)
    }

    private fun derive(factory: SecretKeyFactory, password: CharArray, salt: ByteArray, iterations: Int): ByteArray {
        val spec = PBEKeySpec(password, salt, iterations, 256)
        return try { factory.generateSecret(spec).encoded } finally { spec.clearPassword() }
    }
}

internal fun ByteArray.hex() = joinToString("") { "%02x".format(it) }
