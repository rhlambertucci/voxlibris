package br.com.voxlibris

import android.app.Application
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import br.com.voxlibris.ui.*
import java.io.File
import java.io.IOException
import java.util.UUID
import org.junit.After
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test

class VoicesUiTest {
    @get:Rule val compose = createComposeRule()
    private val application = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as Application
    private val root = File(application.filesDir, "qa/voices-ui-${UUID.randomUUID()}")
    private var model: VoiceViewModel? = null
    @After fun cleanup() { compose.runOnIdle { model?.leave() }; root.deleteRecursively() }

    @Test fun chooseOfflineRetryAndReopenInPaperAndNightWithLargeFont() {
        val current = VoiceViewModel(application, root) { throw IOException("offline") }
        model = current
        val night = mutableStateOf(false)
        compose.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, 1.3f)) {
                ReaderTheme(night.value) {
                    Surface { Column(Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(24.dp)) { VoiceControls(current) } }
                }
            }
        }
        settle(current)
        compose.onNodeWithText("Recursos ausentes ou precisam de reparo").assertExists()
        capture("voices-paper-130.png")
        compose.onNodeWithText("Ouvir Alex").performScrollTo().assertIsNotEnabled()
        compose.onNodeWithText("Dora").performScrollTo().performClick()
        settle(current)
        assertEquals(br.com.voxlibris.voice.LocalVoice.DORA, current.state.value.selected)
        compose.onNodeWithText("Obter vozes (350 MB)").performScrollTo().performClick()
        settle(current)
        compose.onNodeWithText("Não foi possível acessar ou guardar os recursos.", substring = true).performScrollTo().assertExists()
        compose.runOnIdle { night.value = true }
        compose.onNodeWithText("Santa").performScrollTo().performClick()
        settle(current)
        compose.onNodeWithText("Ouvir Santa").performScrollTo().assertIsNotEnabled()
        compose.onNodeWithText("Vozes offline").performScrollTo()
        capture("voices-night-130.png")
        compose.onNodeWithText("Sobre as vozes e licenças").performScrollTo().performClick()
        compose.onNodeWithText("Vozes locais e condições de uso").assertExists()
        compose.onNodeWithText("GPL-3.0").assertExists()
        compose.onNodeWithText("Fechar").performClick()
        val reopened = VoiceViewModel(application, root) { throw IOException("offline") }
        settle(reopened)
        assertEquals(br.com.voxlibris.voice.LocalVoice.SANTA, reopened.state.value.selected)
        compose.runOnIdle { reopened.leave() }
    }
    @Test fun realOfflineSamplesPlayToCompletionOnDevice() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("voicesLive") == "true")
        val current = VoiceViewModel(application)
        model = current
        compose.setContent {
            ReaderTheme(false) {
                Surface { Column(Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(24.dp)) { VoiceControls(current) } }
            }
        }
        settle(current)
        assertTrue("Install the official resources before this opt-in test", current.state.value.available)
        val previous = current.state.value.selected
        try {
            for (voice in br.com.voxlibris.voice.LocalVoice.entries) {
                compose.onNodeWithText(voice.label).performScrollTo().performClick()
                settle(current)
                compose.onNodeWithText("Ouvir ${voice.label}").performScrollTo().performClick()
                compose.waitUntil(30000) { current.sample.value.playing ||
                    (!current.sample.value.generating && current.sample.value.message != null) }
                assertTrue(current.sample.value.message, current.sample.value.playing)
                compose.onNodeWithText("Parar amostra").assertExists()
                compose.waitUntil(20000) { !current.sample.value.playing }
                assertTrue(current.sample.value.message, current.sample.value.message!!.startsWith("Amostra de ${voice.label}"))
            }
        } finally {
            compose.runOnIdle { current.select(previous) }
            settle(current)
        }
    }
    private fun settle(current: VoiceViewModel) {
        compose.waitForIdle()
        compose.waitUntil(15000) { !current.state.value.busy }
        compose.waitForIdle()
    }
    private fun capture(name: String) {
        compose.waitForIdle()
        val bitmap = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
        val directory = File(application.getExternalFilesDir(null), "qa/voices-ui").apply { mkdirs() }
        File(directory, name).outputStream().use { bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
        bitmap.recycle()
    }
}
