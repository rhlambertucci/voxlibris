package br.com.voxlibris.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import br.com.voxlibris.access.*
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
import org.json.JSONArray
import org.json.JSONObject

/** Platform-bound key and authenticated ciphertext; deliberately outside Room and every backup. */
class AndroidCredentialStore(context: Context, name: String = "credentials-v1") : CredentialStore {
    init { require(name.matches(Regex("[a-zA-Z0-9-]{1,100}"))) }
    private val directory = File(context.noBackupFilesDir, "siwc")
    private val file = AtomicFile(File(directory, name))
    private val alias = "br.com.voxlibris.siwc.$name"

    override suspend fun read(): AccessRecord? = withContext(Dispatchers.IO) {
        synchronized(this@AndroidCredentialStore) {
            if (!file.baseFile.exists() && !File("${file.baseFile}.bak").exists()) return@synchronized null
            if (file.baseFile.length() > MAX_BYTES || File("${file.baseFile}.bak").length() > MAX_BYTES)
                throw GeneralSecurityException("Invalid protected record")
            val encrypted = file.readFully()
            if (encrypted.size !in 30..MAX_BYTES || encrypted[0] != 1.toByte())
                throw GeneralSecurityException("Invalid protected record")
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key(create = false), GCMParameterSpec(128, encrypted.copyOfRange(1, 13)))
            cipher.updateAAD(alias.toByteArray(Charsets.UTF_8))
            decode(JSONObject(cipher.doFinal(encrypted.copyOfRange(13, encrypted.size)).toString(Charsets.UTF_8)))
        }
    }

    override suspend fun write(record: AccessRecord) = withContext(Dispatchers.IO) {
        synchronized(this@AndroidCredentialStore) {
            if (!directory.isDirectory && !directory.mkdirs()) throw IOException("Protected directory unavailable")
            val cleartext = encode(record).toString().toByteArray(Charsets.UTF_8)
            if (cleartext.size > MAX_BYTES - 29) throw IOException("Protected record too large")
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, key(create = true))
            cipher.updateAAD(alias.toByteArray(Charsets.UTF_8))
            val encrypted = cipher.doFinal(cleartext)
            val output = file.startWrite()
            try {
                output.write(1); output.write(cipher.iv); output.write(encrypted)
                file.finishWrite(output)
            } catch (failure: Exception) { file.failWrite(output); throw failure }
        }
    }

    override suspend fun erase() = withContext(Dispatchers.IO) {
        synchronized(this@AndroidCredentialStore) {
            file.delete()
            if (file.baseFile.exists() || File("${file.baseFile}.bak").exists() || File("${file.baseFile}.new").exists())
                throw IOException("Protected record could not be removed")
            KeyStore.getInstance("AndroidKeyStore").apply { load(null); deleteEntry(alias) }
            Unit
        }
    }

    private fun key(create: Boolean): SecretKey {
        val keys = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (keys.getKey(alias, null) as? SecretKey)?.let { return it }
        if (!create) throw GeneralSecurityException("Protected key unavailable")
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply {
            init(KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setKeySize(256).setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setRandomizedEncryptionRequired(true).build())
        }.generateKey()
    }

    private fun encode(record: AccessRecord) = JSONObject().apply {
        put("version", 1); put("host", record.hostId); put("plan_notice_seen", record.planNoticeSeen)
        record.registration?.let { registration -> put("registration", JSONObject().apply {
            put("client", registration.clientId); put("subject", registration.subject); put("email", registration.email)
            put("plan_enabled", registration.planEnabled)
        }) }
        record.credentials?.let { credentials -> put("credentials", JSONObject().apply {
            put("access", credentials.accessToken); put("refresh", credentials.refreshToken); put("id", credentials.idToken)
            put("subject", credentials.subject); put("email", credentials.email)
            put("expires", credentials.expiresAt); put("scopes", JSONArray(credentials.scopes.toList()))
        }) }
    }

    private fun decode(json: JSONObject): AccessRecord {
        require(json.getInt("version") == 1)
        val registration = json.optJSONObject("registration")?.let {
            Registration(it.getString("client"), it.optionalText("subject"), it.optionalText("email"), it.optBoolean("plan_enabled", true))
        }
        val credentials = json.optJSONObject("credentials")?.let {
            val scopes = it.getJSONArray("scopes")
            Credentials(it.getString("access"), it.optionalText("refresh"), it.getString("id"),
                it.getString("subject"), it.optionalText("email"), it.getLong("expires"),
                (0 until scopes.length()).map { index -> scopes.getString(index) }.toSet())
        }
        require(credentials == null || registration?.subject == credentials.subject)
        return AccessRecord(json.getString("host"), registration, credentials, json.optBoolean("plan_notice_seen", false))
    }

    private fun JSONObject.optionalText(name: String): String? = if (has(name) && !isNull(name)) getString(name) else null
    companion object { private const val MAX_BYTES = 262_144 }
}
