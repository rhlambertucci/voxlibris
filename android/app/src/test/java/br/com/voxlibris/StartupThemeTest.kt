package br.com.voxlibris

import br.com.voxlibris.data.CatalogDatabase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import java.io.File
import java.util.UUID

class StartupThemeTest {
    @Test
    fun themeResourcesAndWindowColorsMatchPaperAndNight() {
        assertEquals(R.style.AppTheme_Paper, StartupTheme.themeResId(false))
        assertEquals(R.style.AppTheme_Night, StartupTheme.themeResId(true))
        assertEquals(0xFFF6F1E5.toInt(), StartupTheme.windowBackgroundColor(false))
        assertEquals(0xFF12100D.toInt(), StartupTheme.windowBackgroundColor(true))
    }

    @Test
    fun missingDatabaseFileDefaultsToPaperWithoutError() {
        val missing = File(System.getProperty("java.io.tmpdir"), "missing-${UUID.randomUUID()}.db")
        assertFalse(CatalogDatabase.readNightFromDatabaseFile(missing))
    }
}
