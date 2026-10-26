package br.com.voxlibris

import androidx.test.platform.app.InstrumentationRegistry
import br.com.voxlibris.access.*
import br.com.voxlibris.data.AndroidCredentialStore
import java.io.File
import java.security.KeyStore
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class AccessCredentialsTest {
    @Test fun platformVaultReopensAuthenticatedCiphertextAndRejectsTampering() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val name = "qa-access-${UUID.randomUUID()}"
        val store = AndroidCredentialStore(context, name)
        val record = AccessRecord(registration = Registration("test-issued-client", "test-subject", "qa@example.test"),
            credentials = Credentials("FICTITIOUS_ACCESS_MARKER", "FICTITIOUS_REFRESH_MARKER", "FICTITIOUS_ID_MARKER",
                "test-subject", "qa@example.test", 9_999_999_999_999L, setOf("chatgpt.tokens.use.direct")))
        try {
            store.write(record)
            val file = File(context.noBackupFilesDir, "siwc/$name")
            val encrypted = file.readBytes()
            val raw = encrypted.toString(Charsets.ISO_8859_1)
            assertFalse(raw.contains("FICTITIOUS_"))
            assertFalse(raw.contains("qa@example.test"))
            val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
            assertNull(keyStore.getKey("br.com.voxlibris.siwc.$name", null).encoded)
            val reopened = AndroidCredentialStore(context, name).read()!!
            assertEquals(record.hostId, reopened.hostId)
            assertEquals("FICTITIOUS_REFRESH_MARKER", reopened.credentials!!.refreshToken)
            file.writeBytes(encrypted.also { it[it.lastIndex] = (it.last().toInt() xor 1).toByte() })
            try { store.read(); fail("Tampering must fail authentication") } catch (_: java.security.GeneralSecurityException) { }
            store.erase()
            assertNull(store.read())
        } finally { store.erase() }
    }
}
