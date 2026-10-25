package br.com.voxlibris.catalog

import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class CatalogTest {
    @Test fun `cadastro offline com autor desconhecido fica disponivel no acervo`() = runBlocking {
        val catalog = Catalog(MemoryBookStore())
        val saved = catalog.save(BookDraft(title = "  Livro sem arquivo  ")) as SaveResult.Saved
        assertEquals("Livro sem arquivo", catalog.book(saved.book.id)?.title)
        assertNull(catalog.book(saved.book.id)?.author)
        assertEquals(listOf(saved.book), catalog.books())
    }

    @Test fun `titulo vazio nao deixa cadastro parcial`() = runBlocking {
        val catalog = Catalog(MemoryBookStore())
        assertTrue(catalog.save(BookDraft(title = "  ")) is SaveResult.Invalid)
        assertTrue(catalog.books().isEmpty())
    }

    @Test fun `possivel duplicata exige decisao sem fundir obras`() = runBlocking {
        val catalog = Catalog(MemoryBookStore())
        val first = catalog.save(BookDraft(title = "Memórias Póstumas", author = "Machado de Assis")) as SaveResult.Saved
        val draft = BookDraft(title = " memorias  postumas ", author = "MACHADO DE ASSIS")
        val warning = catalog.save(draft) as SaveResult.Duplicate
        assertEquals(first.book.id, warning.candidates.single().id)
        assertEquals(1, catalog.books().size)
        assertTrue(catalog.save(draft, allowDuplicate = true) is SaveResult.Saved)
        assertEquals(2, catalog.books().size)
    }

    @Test fun `corrigir edicao ou traducao preserva identidade da obra e metadados`() = runBlocking {
        val catalog = Catalog(MemoryBookStore())
        val saved = catalog.save(BookDraft(title = "Livro", author = "Autora")) as SaveResult.Saved
        val corrected = BookDraft(title = "Livro revisado", synopsis = "Sinopse", genre = "Romance",
            language = "pt-BR", publisher = "Editora", year = "2026", isbn = "9780000000001")
        val result = catalog.save(corrected, id = saved.book.id) as SaveResult.Saved
        assertEquals(saved.book.id, result.book.id)
        assertEquals(corrected, catalog.book(saved.book.id)?.metadata)
        assertEquals(1, catalog.books().size)
        assertTrue(catalog.save(corrected, id = "ausente") is SaveResult.Missing)
    }

    @Test fun `falha de armazenamento oferece nova tentativa e preserva cadastro anterior`() = runBlocking {
        val memory = MemoryBookStore()
        val original = (Catalog(memory).save(BookDraft(title = "Original")) as SaveResult.Saved).book
        val failing = object : BookStore by memory {
            override suspend fun put(book: Book) {
                memory.put(book)
                throw java.io.IOException("storage full")
            }
        }
        assertTrue(Catalog(failing).save(BookDraft(title = "Alterado"), id = original.id) is SaveResult.Failed)
        assertEquals(original, Catalog(memory).book(original.id))
    }

    @Test fun `tema noturno fica na fronteira do acervo`() = runBlocking {
        val catalog = Catalog(MemoryBookStore())
        assertFalse(catalog.night())
        catalog.setNight(true)
        assertTrue(catalog.night())
    }

    @Test fun `isbn coincidente avisa mesmo com variacao de titulo e autoria`() = runBlocking {
        val catalog = Catalog(MemoryBookStore())
        catalog.save(BookDraft(title = "Primeiro título", author = " Nome ", isbn = "978-0-00-000000-1"))
        assertTrue(catalog.save(BookDraft(title = "Outro título", isbn = "9780000000001")) is SaveResult.Duplicate)
        assertEquals("Nome", catalog.books().single().author)
    }
}
