package br.com.voxlibris.voice

import br.com.voxlibris.data.FileVoiceResources
import br.com.voxlibris.data.FileVoiceSelection
import br.com.voxlibris.data.VoiceBundle
import br.com.voxlibris.data.VoiceFile
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import kotlinx.coroutines.CancellationException
import java.security.MessageDigest
import kotlinx.coroutines.test.runTest
import org.apache.commons.compress.archivers.tar.TarArchiveEntry
import org.apache.commons.compress.archivers.tar.TarArchiveOutputStream
import org.apache.commons.compress.compressors.bzip2.BZip2CompressorOutputStream
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class VoiceFilesTest {
    @get:Rule val temporary = TemporaryFolder()

    @Test fun reopeningReclaimsFilesLeftAfterPublicationWithoutTouchingValidResources() = runTest {
        val fixture = bundle()
        val root = temporary.newFolder()
        fixture.open(root).install()
        // Disk image of a process stopped after publishing current but before staging cleanup.
        File(root, "voices/staging-interrupted").mkdirs()
        File(root, "voices/staging-interrupted/download.tar.bz2").writeText("leftover")
        val reopened = fixture.open(root, download = { throw IOException("offline") })
        reopened.load()
        assertTrue(reopened.state.value.available)
        assertEquals(5L, reopened.state.value.installedBytes)
        assertEquals(0L, reopened.state.value.temporaryBytes)
    }

    @Test fun retryReclaimsUnpublishedDirectoryBeforeCheckingSpace() = runTest {
        val fixture = bundle()
        val root = temporary.newFolder()
        // Disk image of a process stopped after moving resources but before publishing current.
        val orphan = File(root, "voices/installed-00000000-0000-0000-0000-000000000001").apply { mkdirs() }
        File(orphan, "model.onnx").writeText("model")
        val voices = LocalVoices(FileVoiceResources(File(root, "voices"), fixture.descriptor,
            { fixture.archive.inputStream() }, { if (orphan.exists()) 0 else Long.MAX_VALUE }),
            FileVoiceSelection(File(root, "voice-selection")))
        voices.install()
        assertTrue(voices.state.value.message, voices.state.value.available)
        assertEquals(0L, voices.state.value.temporaryBytes)
    }

    @Test fun unwritableResourceDirectoryOffersRecoveryInsteadOfThrowing() = runTest {
        val fixture = bundle()
        val root = temporary.newFolder()
        File(root, "voices").writeText("blocked")
        val voices = fixture.open(root)
        voices.install()
        assertFalse(voices.state.value.busy)
        assertFalse(voices.state.value.available)
        assertNotNull(voices.state.value.message)
    }

    @Test fun corruptOrInterruptedDownloadsCanBeRetriedWithoutChangingOtherFiles() = runTest {
        val fixture = bundle()
        val root = temporary.newFolder()
        val document = File(root, "book.epub").apply { writeText("my book") }
        var input: () -> InputStream = { "broken".byteInputStream() }
        val voices = fixture.open(root, { input() })
        voices.select(LocalVoice.DORA)
        voices.install()
        assertFalse(voices.state.value.available)
        assertNotNull(voices.state.value.message)
        input = { object : InputStream() { override fun read(): Int = throw IOException("interrupted") } }
        voices.install()
        assertFalse(voices.state.value.available)
        assertEquals(0L, voices.state.value.temporaryBytes)
        input = { fixture.archive.inputStream() }
        voices.install()
        assertTrue(voices.state.value.available)
        assertEquals(LocalVoice.DORA, voices.state.value.selected)
        assertEquals("my book", document.readText())
    }

    @Test fun validInstallationNeedsNoNetworkAndDetectsSameLengthCorruptionOnReopen() = runTest {
        val fixture = bundle()
        val root = temporary.newFolder()
        fixture.open(root).install()
        val offline = fixture.open(root, { throw IOException("offline") })
        offline.load()
        offline.install()
        assertTrue(offline.state.value.available)
        val resources = FileVoiceResources(File(root, "voices"), fixture.descriptor, { fixture.archive.inputStream() })
        File(resources.directory()!!, "model.onnx").writeText("wrong")
        offline.load()
        assertFalse(offline.state.value.available)
        offline.install()
        assertFalse(offline.state.value.available)
        assertEquals("wrong", File(resources.directory()!!, "model.onnx").readText())
        fixture.open(root).install()
        val reopened = fixture.open(root)
        reopened.load()
        assertTrue(reopened.state.value.available)
    }

    @Test fun cancellationAndInsufficientSpaceLeaveNoPartialInstallationAndKeepSelection() = runTest {
        val fixture = bundle()
        val root = temporary.newFolder()
        val cancelled = fixture.open(root, { throw CancellationException("cancelled") })
        cancelled.select(LocalVoice.SANTA)
        try { cancelled.install(); fail("expected cancellation") } catch (_: CancellationException) { }
        assertFalse(cancelled.state.value.busy)
        assertEquals(0L, cancelled.state.value.temporaryBytes)
        val full = fixture.open(root, { fail("must not download when full"); fixture.archive.inputStream() }, 0)
        full.load()
        full.install()
        assertFalse(full.state.value.available)
        assertTrue(full.state.value.message!!.contains("Espaço insuficiente"))
        assertEquals(LocalVoice.SANTA, full.state.value.selected)
    }

    @Test fun verifiedInstallationAndSelectionReopenWithRealPrivateFiles() = runTest {
        val fixture = bundle()
        val root = temporary.newFolder()
        val voices = fixture.open(root)
        voices.load()
        assertFalse(voices.state.value.available)
        voices.install()
        assertTrue(voices.state.value.available)
        voices.select(LocalVoice.SANTA)
        val reopened = fixture.open(root)
        reopened.load()
        assertTrue(reopened.state.value.available)
        assertEquals(LocalVoice.SANTA, reopened.state.value.selected)
        assertEquals(5L, reopened.state.value.installedBytes)
        assertEquals(0L, reopened.state.value.temporaryBytes)
    }

    private fun bundle(): Fixture {
        val bytes = ByteArrayOutputStream()
        TarArchiveOutputStream(BZip2CompressorOutputStream(bytes)).use { tar ->
            tar.putArchiveEntry(TarArchiveEntry("kokoro-multi-lang-v1_0/model.onnx").apply { size = 5 })
            tar.write("model".toByteArray())
            tar.closeArchiveEntry()
        }
        val archive = bytes.toByteArray()
        return Fixture(archive, VoiceBundle(archive.size.toLong(), hash(archive),
            listOf(VoiceFile("model.onnx", 5, hash("model".toByteArray())))))
    }
    private data class Fixture(val archive: ByteArray, val descriptor: VoiceBundle) {
        fun open(root: File, download: () -> InputStream = { archive.inputStream() }, free: Long = Long.MAX_VALUE): LocalVoices = LocalVoices(
            FileVoiceResources(File(root, "voices"), descriptor, download, { free }),
            FileVoiceSelection(File(root, "voice-selection")))
    }
    private fun hash(bytes: ByteArray) = MessageDigest.getInstance("SHA-256").digest(bytes)
        .joinToString("") { "%02x".format(it) }
}
