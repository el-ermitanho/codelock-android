package io.github.el_ermitanho.codelock.app.domain

import java.io.ByteArrayInputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class ImportLimitsTest {

    @Test
    fun `los topes son los de la auditoria`() {
        assertEquals(2 * 1024 * 1024, ImportLimits.MAX_BYTES)
        assertEquals(50, ImportLimits.MAX_CATEGORIES)
        assertEquals(5_000, ImportLimits.MAX_QUESTIONS)
        assertEquals(2_000, ImportLimits.MAX_STATEMENT)
        assertEquals(500, ImportLimits.MAX_OPTION)
        assertEquals(4_000, ImportLimits.MAX_EXPLANATION)
        assertEquals(80, ImportLimits.MAX_CATEGORY_NAME)
        assertEquals(300, ImportLimits.MAX_SOURCE)
    }

    @Test
    fun `lee un archivo que cabe en el tope`() {
        val texto = "{\"categories\": []} ñ"
        assertEquals(texto, ImportLimits.readLimited(ByteArrayInputStream(texto.toByteArray(Charsets.UTF_8))))
    }

    @Test
    fun `acepta un archivo justo del tamano del tope`() {
        val bytes = ByteArray(100) { 'a'.code.toByte() }
        assertEquals(100, ImportLimits.readLimited(ByteArrayInputStream(bytes), maxBytes = 100).length)
    }

    @Test
    fun `rechaza un archivo un byte mas grande que el tope`() {
        val bytes = ByteArray(101) { 'a'.code.toByte() }
        try {
            ImportLimits.readLimited(ByteArrayInputStream(bytes), maxBytes = 100)
            fail("debía rechazar el archivo")
        } catch (e: ImportLimitException) {
            assertTrue(e.message!!.contains("No se importó nada"))
        }
    }

    @Test
    fun `no carga en memoria mas de lo necesario para rechazar`() {
        // Un flujo "infinito": si se leyera entero, la prueba no terminaría.
        val infinito = object : java.io.InputStream() {
            override fun read(): Int = 'a'.code
            override fun read(b: ByteArray, off: Int, len: Int): Int {
                b.fill('a'.code.toByte(), off, off + len)
                return len
            }
        }
        try {
            ImportLimits.readLimited(infinito)
            fail("debía rechazar el archivo")
        } catch (e: ImportLimitException) {
            assertTrue(e.message!!.contains("2 MB"))
        }
    }

    @Test
    fun `tope de temas`() {
        assertNull(ImportLimits.checkCategories(50))
        assertTrue(ImportLimits.checkCategories(51)!!.contains("máximo es 50"))
    }

    @Test
    fun `tope de preguntas`() {
        assertNull(ImportLimits.checkQuestions(5_000))
        assertTrue(ImportLimits.checkQuestions(5_001)!!.contains("máximo es 5000"))
    }

    @Test
    fun `topes de longitud por campo`() {
        val casos = listOf(
            ImportLimits.MAX_STATEMENT, ImportLimits.MAX_OPTION, ImportLimits.MAX_EXPLANATION,
            ImportLimits.MAX_CATEGORY_NAME, ImportLimits.MAX_SOURCE,
        )
        for (max in casos) {
            assertNull(ImportLimits.checkLength("Tema 1", "el campo", "a".repeat(max), max))
            val mensaje = ImportLimits.checkLength("Tema 1", "el campo", "a".repeat(max + 1), max)
            assertTrue(mensaje, mensaje!!.startsWith("Tema 1: el campo tiene ${max + 1} caracteres"))
            assertTrue(mensaje, mensaje.contains("máximo es $max"))
        }
    }

    @Test
    fun `un campo ausente no se pasa del tope`() {
        assertNull(ImportLimits.checkLength("Tema 1", "la fuente", null, 300))
        assertNull(ImportLimits.checkLength("Tema 1", "la fuente", "", 300))
    }
}
