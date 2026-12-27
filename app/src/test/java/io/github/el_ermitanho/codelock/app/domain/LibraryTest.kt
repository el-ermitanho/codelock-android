package io.github.el_ermitanho.codelock.app.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LibraryTest {

    private val topics = listOf(
        TopicRow(1, "Kotlin", true, 6),
        TopicRow(2, "MySQL desde cero · Nivel 1 Fundamentos", true, 10),
        TopicRow(3, "MySQL desde cero · Nivel 2 Consultas", true, 10),
        TopicRow(4, "Redes desde cero · Nivel 1 Fundamentos", true, 5),
    )
    private val chapters = listOf(
        ChapterRow(2, "MySQL desde cero · Cap. 02 Tipos: texto · fechas", true, 5),
        ChapterRow(2, "MySQL desde cero · Cap. 01 Tablas", true, 5),
    )

    private fun build(
        topics: List<TopicRow> = this.topics,
        chapters: List<ChapterRow> = this.chapters,
        disabledBooks: Set<String> = emptySet(),
    ) = Library.build(topics, chapters, disabledBooks)

    @Test
    fun `agrupa los niveles bajo el titulo del libro y deja aparte los temas sueltos`() {
        val library = build()
        assertEquals(listOf("MySQL desde cero", "Redes desde cero"), library.books.map { it.name })
        assertEquals(listOf("Nivel 1 Fundamentos", "Nivel 2 Consultas"), library.books[0].levels.map { it.name })
        assertEquals(listOf("Kotlin"), library.topics.map { it.name })
    }

    @Test
    fun `los capitulos salen en orden y sin repetir el titulo del libro`() {
        assertEquals(
            listOf("Cap. 01 Tablas", "Cap. 02 Tipos: texto · fechas"),
            build().books[0].levels[0].chapters.map { it.name },
        )
    }

    @Test
    fun `un libro sin niveles es un libro y su interruptor es el del tema`() {
        val library = build(
            topics = listOf(TopicRow(5, "Docker: guía práctica", false, 5)),
            chapters = listOf(ChapterRow(5, "Docker: guía práctica · Cap. 01 Contenedores", true, 5)),
        )
        val book = library.books.single()
        assertTrue(book.single)
        assertFalse(book.enabled)
        assertEquals(listOf("Cap. 01 Contenedores"), book.levels.single().chapters.map { it.name })
        assertEquals(0, library.activeQuestions)
        assertEquals(emptyList<TopicRow>(), library.topics)
    }

    @Test
    fun `sin preguntas activas el interruptor sale apagado`() {
        val sinNiveles = build(topics = topics.map { it.copy(enabled = false) }).books[0]
        assertTrue(sinNiveles.enabled)
        assertFalse(sinNiveles.isOn)

        val sinCapitulos = build(chapters = chapters.map { it.copy(enabled = false) }).books[0]
        assertFalse(sinCapitulos.levels[0].isOn)
        assertTrue("queda el nivel 2", sinCapitulos.isOn)
    }

    @Test
    fun `todo encendido cuenta todas las preguntas`() {
        assertEquals(31, build().activeQuestions)
    }

    @Test
    fun `un tema suelto apagado no cuenta`() {
        assertEquals(25, build(topics = topics.map { if (it.id == 1L) it.copy(enabled = false) else it }).activeQuestions)
    }

    @Test
    fun `apagar un libro lo resta entero y conserva lo elegido por dentro`() {
        val library = build(disabledBooks = setOf("MySQL desde cero"))
        val book = library.books[0]
        assertFalse(book.enabled)
        assertEquals(11, library.activeQuestions)
        assertEquals(20, book.questionCount)
        assertEquals(listOf(true, true), book.levels.map { it.enabled })
    }

    @Test
    fun `apagar un nivel o un capitulo solo resta sus preguntas`() {
        val sinNivel = build(topics = topics.map { if (it.id == 3L) it.copy(enabled = false) else it })
        assertEquals(10, sinNivel.books[0].activeQuestions)
        val sinCapitulo = build(chapters = listOf(chapters[0], chapters[1].copy(enabled = false)))
        assertEquals(15, sinCapitulo.books[0].activeQuestions)
    }
}
