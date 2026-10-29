package br.com.voxlibris.backup

import java.io.DataInputStream
import java.io.File
import java.io.InputStream
import java.security.MessageDigest
import java.util.Properties
import java.util.zip.ZipFile
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

internal object RestoreContainer {
    private data class EntryIntegrity(val bytes: Long, val sha256: String)

    fun read(source: () -> InputStream, password: CharArray, directory: File, checkActive: () -> Unit): RestoreArchive {
        val payload = File(directory, "payload.zip")
        val encrypted = File(directory, "input.vxlbackup")
        source().use { input -> encrypted.outputStream().buffered().use { output ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                checkActive()
                val count = input.read(buffer)
                if (count < 0) break
                requireSpace(directory, count)
                output.write(buffer, 0, count)
            }
        } }
        val iterations = encrypted.inputStream().use { raw ->
            val input = DataInputStream(raw.buffered())
            val header = ByteArray(60)
            input.readFully(header)
            val values = DataInputStream(header.inputStream())
            val magic = ByteArray(8).also(values::readFully)
            require(magic.contentEquals("VXLBAK01".toByteArray(Charsets.US_ASCII))) { "Formato de backup desconhecido." }
            require(values.readInt() == 1) { "Versão de backup incompatível." }
            val iterations = values.readInt()
            require(iterations in 600_000..3_000_000) { "Parâmetros de senha incompatíveis." }
            val salt = ByteArray(32).also(values::readFully)
            val nonce = ByteArray(12).also(values::readFully)
            val spec = PBEKeySpec(password, salt, iterations, 256)
            val key = try { SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded }
                finally { spec.clearPassword() }
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            try { cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, nonce)) }
            finally { key.fill(0) }
            cipher.updateAAD(header)
            payload.outputStream().buffered().use { output ->
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    checkActive()
                    val count = input.read(buffer)
                    if (count < 0) break
                    cipher.update(buffer, 0, count)?.let { bytes ->
                        requireSpace(directory, bytes.size)
                        output.write(bytes)
                    }
                }
                checkActive()
                val finalBytes = cipher.doFinal()
                requireSpace(directory, finalBytes.size)
                output.write(finalBytes)
            }
            iterations
        }
        return unpack(payload, directory, iterations, checkActive)
    }

    private fun unpack(payload: File, directory: File, iterations: Int, checkActive: () -> Unit): RestoreArchive {
        val hashes = linkedMapOf<String, EntryIntegrity>()
        ZipFile(payload).use { zip ->
            val entries = zip.entries()
            while (entries.hasMoreElements()) {
                checkActive()
                val entry = entries.nextElement()
                val path = entry.name
                require(hashes.size < 20_002 && !entry.isDirectory && path !in hashes)
                require(path in setOf("records.json", "manifest.properties") || BackupPaths.DOCUMENT.matches(path)) { "Caminho inválido no backup." }
                val limit = when (path) {
                    "records.json" -> 64L * 1024 * 1024
                    "manifest.properties" -> 4L * 1024 * 1024
                    else -> Long.MAX_VALUE
                }
                val file = File(directory, path)
                check(file.parentFile!!.isDirectory || file.parentFile!!.mkdirs())
                var bytes = 0L
                val digest = MessageDigest.getInstance("SHA-256")
                zip.getInputStream(entry).use { input -> file.outputStream().buffered().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        checkActive()
                        val count = input.read(buffer)
                        if (count < 0) break
                        bytes += count
                        require(bytes <= limit) { "Conteúdo de registros ou manifesto excede os limites." }
                        requireSpace(directory, count)
                        digest.update(buffer, 0, count)
                        output.write(buffer, 0, count)
                    }
                } }
                hashes[path] = EntryIntegrity(bytes, digest.digest().hex())
            }
        }
        val manifest = object : Properties() {
            override fun put(key: Any, value: Any): Any? {
                require(!containsKey(key)) { "Manifesto com chave duplicada." }
                return super.put(key, value)
            }
        }
        File(directory, "manifest.properties").inputStream().use(manifest::load)
        require(manifest.getProperty("format") == "1")
        require(manifest.getProperty("cipher") == "AES-256-GCM" && manifest.getProperty("kdf") == "PBKDF2-HMAC-SHA-256")
        require(manifest.getProperty("iterations").toInt() == iterations)
        for (excluded in listOf("audioIncluded", "credentialsIncluded", "voicesIncluded")) require(manifest.getProperty(excluded) == "false")
        val count = manifest.getProperty("entry.count").toInt()
        require(count in 1..20_001 && hashes.size == count + 1)
        val declared = mutableSetOf<String>()
        repeat(count) { index ->
            val path = manifest.getProperty("entry.$index.path")
            require(path != "manifest.properties" && declared.add(path))
            val actual = requireNotNull(hashes[path])
            require(actual.bytes == manifest.getProperty("entry.$index.bytes").toLong())
            require(actual.sha256 == manifest.getProperty("entry.$index.sha256")) { "Integridade divergente." }
            if (BackupPaths.DOCUMENT.matches(path)) require(actual.sha256 == path.substringAfter('/').substringBefore('.'))
        }
        require("records.json" in declared)
        val documentCount = manifest.getProperty("document.count").toInt()
        require(documentCount in 0..20_000)
        val books = mutableSetOf<String>()
        val documents = List(documentCount) { index ->
            val book = manifest.getProperty("document.$index.bookId")
            val path = manifest.getProperty("document.$index.path")
            require(!book.isNullOrBlank() && books.add(book) && BackupPaths.DOCUMENT.matches(path))
            val included = manifest.getProperty("document.$index.included").toBooleanStrict()
            require(included == (path in declared)) { "Inventário de documentos divergente." }
            BackupDocument(book, path, included)
        }
        require(declared.filter { BackupPaths.DOCUMENT.matches(it) }.toSet() == documents.filter { it.included }.map { it.path }.toSet())
        require(manifest.getProperty("documentsRequested") in listOf("true", "false"))
        if (manifest.getProperty("documentsRequested") == "false") require(documents.none { it.included })
        check(payload.delete())
        check(File(directory, "input.vxlbackup").delete())
        return RestoreArchive(directory, manifest.getProperty("schema").toInt(), documents,
            requireNotNull(hashes["records.json"]).sha256)
    }

    private fun requireSpace(directory: File, bytes: Int) {
        check(directory.usableSpace >= bytes.toLong()) { "Espaço insuficiente para inspecionar o backup." }
    }
}
