package io.github.el_ermitanho.codelock.app.domain

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Revisa la lista contra los bancos reales de la app. */
class RepeatedQuestionsTest {

    private val banks = File("src/main/assets").listFiles { f -> f.extension == "json" }.orEmpty()
    private val general = banks.single { it.name == SEED }.readText()
    private val books = banks.filter { it.name != SEED }.map { it.readText() }

    private fun String.hasStatement(statement: String) =
        contains(Regex("\"statement\":\\s*" + Regex.escape("\"" + statement.replace("\"", "\\\"") + "\"")))

    @Test
    fun `las repetidas ya no estan en el banco general`() {
        RepeatedQuestions.ALL.forEach { assertFalse(it.statement, general.hasStatement(it.statement)) }
    }

    @Test
    fun `cada repetida tiene una sola equivalente en los libros`() {
        RepeatedQuestions.ALL.forEach { r ->
            assertEquals(r.bookStatement, 1, books.count { it.hasStatement(r.bookStatement) })
        }
    }

    @Test
    fun `el banco general queda unido en un solo grupo`() {
        val names = Regex("\"name\":\\s*\"([^\"]*)\"").findAll(general).map { it.groupValues[1] }.toList()
        assertEquals(6, names.size)
        assertTrue(names.all { it.startsWith(RepeatedQuestions.GENERAL + Library.SEPARATOR) })
    }

    private companion object {
        const val SEED = "questions_seed.json"
    }
}
