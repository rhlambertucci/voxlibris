package br.com.voxlibris.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import br.com.voxlibris.access.GeminiCredentialStore
import br.com.voxlibris.access.GeminiModel
import br.com.voxlibris.access.GeminiRecord
import java.io.File
import java.io.IOException
import java.security.GeneralSecurityException
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

/** Platform-bound key and authenticated ciphertext; deliberately outside Room and every backup. */
class AndroidGeminiCredentialStore(context: Context, name: String = "credentials-v1") : GeminiCredentialStore {
    init { require(name.matches(Regex("[a-zA-Z0-9-]{1,100}"))) }
    private val directory = File(context.noBackupFilesDir, "gemini")
    private val file = AtomicFile(File(directory, name))
    private val alias = "br.com.voxlibris.gemini.$name"

    override suspend fun read(): GeminiRecord? = withContext(Dispatchers.IO) {
        synchronized(this@AndroidGeminiCredentialStore) {
            if (!file.baseFile.exists() && !File("${file.baseFile}.bak").exists()) return@synchronized null
            if (file.baseFile.length() > MAX_BYTES || File("${file.baseFile}.bak").length() > MAX_BYTES) {
                throw GeneralSecurityException("Invalid protected record")
            }
            val encrypted = file.readFully()
            if (encrypted.size !in 30..MAX_BYTES || encrypted[0] != 1.toByte()) {
                throw GeneralSecurityException("Invalid protected record")
            }
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key(create = false), GCMParameterSpec(128, encrypted.copyOfRange(1, 13)))
            cipher.updateAAD(alias.toByteArray(Charsets.UTF_8))
            decode(JSONObject(cipher.doFinal(encrypted.copyOfRange(13, encrypted.size)).toString(Charsets.UTF_8)))
        }
    }

    override suspend fun write(record: GeminiRecord) = withContext(Dispatchers.IO) {
        synchronized(this@AndroidGeminiCredentialStore) {
            if (!directory.isDirectory && !directory.mkdirs()) throw IOException("Protected directory unavailable")
            val cleartext = encode(record).toString().toByteArray(Charsets.UTF_8)
            if (cleartext.size > MAX_BYTES - 29) throw IOException("Protected record too large")
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, key(create = true))
            cipher.updateAAD(alias.toByteArray(Charsets.UTF_8))
            val encrypted = cipher.doFinal(cleartext)
            val output = file.startWrite()
            try {
                output.write(1)
                output.write(cipher.iv)
                output.write(encrypted)
                file.finishWrite(output)
            } catch (failure: Exception) {
                file.failWrite(output)
                throw failure
            }
        }
    }

    override suspend fun erase() = withContext(Dispatchers.IO) {
        synchronized(this@AndroidGeminiCredentialStore) {
            file.delete()
            if (file.baseFile.exists() || File("${file.baseFile}.bak").exists() || File("${file.baseFile}.new").exists()) {
                throw IOException("Protected record could not be removed")
            }
            KeyStore.getInstance("AndroidKeyStore").apply { load(null); deleteEntry(alias) }
            Unit
        }
    }

    private fun key(create: Boolean): SecretKey {
        val keys = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (keys.getKey(alias, null) as? SecretKey)?.let { return it }
        if (!create) throw GeneralSecurityException("Protected key unavailable")
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply {
            init(
                KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                    .setKeySize(256)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setRandomizedEncryptionRequired(true)
                    .build(),
            )
        }.generateKey()
    }

    private fun encode(record: GeminiRecord) = JSONObject().apply {
        put("version", 1)
        put("api_key", record.apiKey)
        put("model_id", record.modelId)
        put("billing_notice_seen", record.billingNoticeSeen)
    }

    private fun decode(json: JSONObject): GeminiRecord {
        require(json.getInt("version") == 1)
        val modelId = json.optionalText("model_id") ?: GeminiModel.DEFAULT.id
        return GeminiRecord(
            apiKey = json.optionalText("api_key"),
            modelId = modelId,
            billingNoticeSeen = json.optBoolean("billing_notice_seen", false),
        )
    }

    private fun JSONObject.optionalText(name: String): String? =
        if (has(name) && !isNull(name)) getString(name) else null

    companion object {
        private const val MAX_BYTES = 65_536
    }
}
