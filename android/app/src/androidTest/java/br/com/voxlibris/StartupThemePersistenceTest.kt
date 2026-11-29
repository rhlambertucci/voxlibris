package br.com.voxlibris

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import br.com.voxlibris.catalog.Catalog
import br.com.voxlibris.data.CatalogDatabase
import br.com.voxlibris.data.RoomBookStore
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class StartupThemePersistenceTest {
    @Test
    fun synchronousThemeReadMatchesPersistedRoomSettingAcrossPaperAndNight() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val name = "startup-theme-${UUID.randomUUID()}.db"
        assertFalse(CatalogDatabase.readNightSync(context, name))

        var database = CatalogDatabase.open(context, name)
        try {
            val catalog = Catalog(RoomBookStore(database))
            catalog.setNight(true)
            assertTrue(CatalogDatabase.readNightSync(context, name))
            database.close()
            assertTrue(CatalogDatabase.readNightSync(context, name))

            database = CatalogDatabase.open(context, name)
            Catalog(RoomBookStore(database)).setNight(false)
            assertFalse(CatalogDatabase.readNightSync(context, name))
            database.close()
            assertFalse(CatalogDatabase.readNightSync(context, name))
        } finally {
            database.close()
            context.deleteDatabase(name)
        }
    }
}
