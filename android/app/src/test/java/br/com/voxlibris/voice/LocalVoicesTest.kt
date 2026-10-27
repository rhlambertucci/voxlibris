package br.com.voxlibris.voice

import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

class LocalVoicesTest {
    @Test fun failedDownloadPreservesAvailabilityAndSelectionAndOffersRetry() = runTest {
        val resources = MemoryResources()
        val voices = LocalVoices(resources, MemorySelection())
        voices.load()
        voices.select(LocalVoice.SANTA)
        resources.failure = java.io.IOException("offline")
        voices.install()
        assertFalse(voices.state.value.busy)
        assertFalse(voices.state.value.available)
        assertEquals(LocalVoice.SANTA, voices.state.value.selected)
        assertNotNull(voices.state.value.message)
        resources.failure = null
        voices.install()
        assertTrue(voices.state.value.available)
        assertEquals(LocalVoice.SANTA, voices.state.value.selected)
    }
    @Test fun selectionIsAvailableOfflineAndSurvivesReopening() = runTest {
        val resources = MemoryResources()
        val preferences = MemorySelection()
        val voices = LocalVoices(resources, preferences)
        voices.load()
        assertEquals(LocalVoice.ALEX, voices.state.value.selected)
        assertFalse(voices.state.value.available)
        voices.select(LocalVoice.DORA)
        val reopened = LocalVoices(resources, preferences)
        reopened.load()
        assertEquals(LocalVoice.DORA, reopened.state.value.selected)
        assertFalse(reopened.state.value.available)
    }

    private class MemorySelection : VoiceSelection {
        var selected = LocalVoice.ALEX
        override suspend fun read() = selected
        override suspend fun write(voice: LocalVoice) { selected = voice }
    }
    private class MemoryResources : VoiceResources {
        var available = false
        var failure: java.io.IOException? = null
        override suspend fun inspect() = ResourceStatus(available, 0, 0)
        override suspend fun install(progress: (Long, Long) -> Unit) {
            failure?.let { throw it }
            available = true
        }
    }
}
