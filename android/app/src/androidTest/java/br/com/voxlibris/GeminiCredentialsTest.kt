package br.com.voxlibris

import androidx.test.platform.app.InstrumentationRegistry
import br.com.voxlibris.access.GeminiModel
import br.com.voxlibris.access.GeminiRecord
import br.com.voxlibris.data.AndroidGeminiCredentialStore
import java.io.File
import java.security.GeneralSecurityException
import java.security.KeyStore
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class GeminiCredentialsTest {
    @Test fun platformVaultReopensAuthenticatedCiphertextAndRejectsTampering() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val name = "qa-gemini-${UUID.randomUUID()}"
        val store = AndroidGeminiCredentialStore(context, name)
        val record = GeminiRecord(
            apiKey = "FICTITIOUS_GEMINI_KEY_MARKER_123456",
            modelId = GeminiModel.NEON.id,
            billingNoticeSeen = true,
        )
        try {
            store.write(record)
            val file = File(context.noBackupFilesDir, "gemini/$name")
            val encrypted = file.readBytes()
            val raw = encrypted.toString(Charsets.ISO_8859_1)
            assertFalse(raw.contains("FICTITIOUS_"))
            assertFalse(raw.contains("gemini-4-neon"))
            val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
            assertNull(keyStore.getKey("br.com.voxlibris.gemini.$name", null).encoded)
            val reopened = AndroidGeminiCredentialStore(context, name).read()!!
            assertEquals(record, reopened)
            file.writeBytes(encrypted.also { it[it.lastIndex] = (it.last().toInt() xor 1).toByte() })
            try {
                store.read()
                fail("Tampering must fail authentication")
            } catch (_: GeneralSecurityException) {
            }
            store.erase()
            assertNull(store.read())
        } finally {
            store.erase()
        }
    }
}
