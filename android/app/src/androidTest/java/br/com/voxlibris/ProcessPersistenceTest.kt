package br.com.voxlibris

import androidx.test.platform.app.InstrumentationRegistry
import br.com.voxlibris.catalog.*
import br.com.voxlibris.data.*
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import java.util.UUID

/** Run in two separate instrumentation processes using verify-process-persistence.ps1. */
class ProcessPersistenceTest {
    @Test fun catalogSurvivesProcessRestart() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val args = InstrumentationRegistry.getArguments()
        val phase = args.getString("processPhase", "both")
        val name = args.getString("verificationDatabase", "process-${UUID.randomUUID()}.db")!!
        var database = CatalogDatabase.open(context, name)
        try {
            if (phase != "read") {
                val saved = Catalog(RoomBookStore(database)).save(BookDraft(title = "Persistência entre processos", author = "Autora de teste"))
                assertTrue(saved is SaveResult.Saved)
                database.catalogDao().settings(SettingsRow(night = true))
            }
            if (phase == "both") {
                database.close()
                database = CatalogDatabase.open(context, name)
            }
            if (phase != "write") {
                val catalog = Catalog(RoomBookStore(database))
                val book = catalog.books().single()
                assertEquals("Persistência entre processos", catalog.book(book.id)!!.title)
                assertEquals("Autora de teste", book.author)
                assertTrue(database.catalogDao().settings()!!.night)
            }
        } finally {
            database.close()
            if (phase != "write") context.deleteDatabase(name)
        }
    }
}
