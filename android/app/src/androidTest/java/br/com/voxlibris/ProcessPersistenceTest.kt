package br.com.voxlibris

import androidx.test.platform.app.InstrumentationRegistry
import br.com.voxlibris.catalog.*
import br.com.voxlibris.data.*
import br.com.voxlibris.profile.*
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
                val libraries = Libraries(RoomLibraryStore(database))
                val kept = (libraries.save("Mantida") as LibraryResult.Saved).library
                val deleted = (libraries.save("Excluída") as LibraryResult.Saved).library
                val withoutCollection = Catalog(RoomBookStore(database)).save(BookDraft(title = "Sem coleção")) as SaveResult.Saved
                libraries.setMemberships((saved as SaveResult.Saved).book.id, setOf(kept.id, deleted.id))
                val readings = Readings(RoomReadingStore(database))
                readings.recordExternal(saved.book.id, ReadingStatus.COMPLETED, finishedOn = java.time.LocalDate.of(2020, 6, 15), confirmed = true)
                val ratings = Ratings(RoomRatingStore(database))
                assertEquals(RatingResult.Saved, ratings.save(saved.book.id, Rating(8.0, 7.5, 9.0, 8.0, "Primeira impressão")))
                readings.startReread(saved.book.id, confirmed = true)
                readings.changeStatus(saved.book.id, ReadingStatus.PAUSED, confirmed = true)
                assertEquals(RatingResult.Saved, ratings.save(saved.book.id, Rating(8.0, 8.5, comment = "Revisada")))
                libraries.setMemberships(withoutCollection.book.id, setOf(deleted.id))
                assertEquals(LibraryResult.Changed, libraries.delete(deleted.id))
                database.catalogDao().settings(SettingsRow(night = true))
                val profiles = Profiles(RoomProfileStore(database))
                profiles.save(DeclaredPreferences("Antes de recomeçar"))
                profiles.saveContext(ContextScope.Library(kept.id), "Ensaios nesta coleção")
                profiles.saveContext(ContextScope.Request, "Uma leitura curta")
                database.profileDao().putInference(ProfileInferenceRow("refused", "THEMES", "Recusado", "Conversa anterior", "REFUSED"))
                assertEquals(ProfileResult.Saved, profiles.restart(true))
                profiles.save(DeclaredPreferences("Poesia revista", "Memória", "Autora de referência"))
            }
            if (phase == "both") {
                database.close()
                database = CatalogDatabase.open(context, name)
            }
            if (phase != "write") {
                val catalog = Catalog(RoomBookStore(database))
                val book = catalog.books().single { it.title == "Persistência entre processos" }
                assertEquals("Persistência entre processos", catalog.book(book.id)!!.title)
                assertEquals("Autora de teste", book.author)
                val history = Readings(RoomReadingStore(database)).history(book.id)
                assertEquals(ReadingStatus.PAUSED, history.status)
                assertEquals(2, history.records.size)
                assertEquals(ReadingStatus.COMPLETED, history.records.first().status)
                assertNull(history.records.first().startedOn)
                assertEquals(java.time.LocalDate.of(2020, 6, 15), history.records.first().finishedOn)
                assertNull(history.records.last().startedOn)
                assertNull(history.records.last().finishedOn)
                val rating = Ratings(RoomRatingStore(database)).current(book.id)
                assertEquals(Rating(8.0, 8.5, comment = "Revisada"), rating)
                assertEquals(java.math.BigDecimal("8.3"), rating.average)
                assertEquals(2, rating.filledCount)
                assertTrue(database.catalogDao().settings()!!.night)
                val libraries = Libraries(RoomLibraryStore(database))
                val kept = libraries.collections().single()
                assertEquals("Mantida", kept.name)
                assertEquals(listOf(book.id), libraries.books(kept.id).map { it.id })
                val profiles = Profiles(RoomProfileStore(database))
                assertEquals(DeclaredPreferences("Poesia revista", "Memória", "Autora de referência"), profiles.current().declared)
                assertEquals(InferenceState.REFUSED, profiles.current().inferences.single().state)
                assertEquals("Conversa anterior", profiles.current().inferences.single().source)
                assertEquals("Ensaios nesta coleção", profiles.context(ContextScope.Library(kept.id)))
                assertEquals("Uma leitura curta", profiles.context(ContextScope.Request))
                assertEquals(listOf(kept), libraries.forBook(book.id))
                val withoutCollection = catalog.books().single { it.title == "Sem coleção" }
                assertTrue(libraries.forBook(withoutCollection.id).isEmpty())
            }
        } finally {
            database.close()
            if (phase != "write") context.deleteDatabase(name)
        }
    }
}
