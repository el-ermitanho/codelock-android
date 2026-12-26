package io.github.el_ermitanho.codelock.app.domain

import java.io.File
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ChaptersTest {
    private val docker = "Docker y contenedores: guía práctica · Cap. 03 Imágenes pequeñas"
    private val books = mapOf("Docker y contenedores: guía práctica" to "docker-practico")
    private fun answers(vararg ok: Boolean, source: String = docker) = ok.mapIndexed { i, b -> LastAnswer(source, b, 100L + i) }

    @Test fun `lee el codigo de un capitulo`() {
        assertEquals("docker-practico/03", Chapter.parse("docker-practico/03")?.code)
        listOf(null, "", "docker-practico", "docker-practico/3", "../x/03", "Docker/03", "a/03/04", "a%/03").forEach { assertNull("$it", Chapter.parse(it)) }
    }

    @Test fun `cuenta los aciertos de las ultimas cinco`() {
        val s = ChapterRules.scores(answers(true, true, false, true, true), mapOf(docker to 5), books).single()
        assertEquals(ChapterScore(Chapter("docker-practico", 3), 4, 104), s)
        // Seis respondidas: la más vieja (un error) ya no cuenta.
        assertEquals(5, ChapterRules.scores(answers(false, true, true, true, true, true), mapOf(docker to 6), books).single().correct)
    }

    @Test fun `un capitulo a medias todavia no cuenta, y uno corto si`() {
        assertTrue(ChapterRules.scores(answers(true, true, true, true), mapOf(docker to 5), books).isEmpty())
        assertEquals(4, ChapterRules.scores(answers(true, true, true, true), mapOf(docker to 4), books).single().correct)
    }

    @Test fun `lo que no es de un libro conocido no cuenta`() {
        val five = booleanArrayOf(true, true, true, true, true)
        assertTrue(ChapterRules.scores(answers(*five, source = "NASA · Apollo 11"), emptyMap(), books).isEmpty())
        assertTrue(ChapterRules.scores(answers(*five, source = "Otro libro · Cap. 01 Algo"), emptyMap(), books).isEmpty())
    }

    /** Si un banco nuevo no sigue el formato, su capítulo nunca quedaría dominado: que falle aquí. */
    @Test fun `todos los bancos de libros dicen su libro y su capitulo`() {
        val dir = listOf(File("src/main/assets"), File("app/src/main/assets")).first { it.isDirectory }
        val banks = dir.listFiles { f -> f.name.endsWith(".json") && f.name != "questions_seed.json" }!!
        val titles = banks.map { ChapterSource.titleOf(it.readText().take(4_000)) ?: error(it.name) }
        assertEquals("títulos repetidos", banks.size, titles.toSet().size)
        val source = Regex(""""source"\s*:\s*"((?:[^"\\]|\\.)*)"""")
        banks.zip(titles).forEach { (bank, title) ->
            val perChapter = source.findAll(bank.readText()).map { ChapterSource.parse(it.groupValues[1]) ?: error("${bank.name}: ${it.groupValues[1]}") }.groupBy { it }
            assertTrue(bank.name, perChapter.keys.all { it.first == title })
            assertTrue("${bank.name}: un capítulo con menos de ${ChapterRules.TO_MASTER}", perChapter.values.all { it.size >= ChapterRules.TO_MASTER })
        }
    }

    @Test fun `lo que falta dominar sale mas`() {
        val all = (1L..100L).map { QuestionStats(it, 0, 0, null) }
        val random = Random(1)
        val hits = (1..1_000).count { QuestionPicker.pick(all, emptyList(), 0, random, setOf(1, 2, 3, 4, 5))!! <= 5 }
        assertTrue("$hits", hits in 400..620)
    }

    @Test fun `solo se conecta a la red de la casa y con https`() {
        assertEquals(BueyConnection("https://192.168.1.5:8443", "ABCD-2345"), BueyLink.parse("https://192.168.1.5:8443/", "abcd-2345"))
        listOf(
            "http://192.168.1.5:8080", "https://malo.com", "https://8.8.8.8", "https://192.168.1.5.malo.com", "https://192.168.1.5@malo.com",
            "https://192.168.1.5:8443/otra", "https://192.168.1", "https://192.168.1.500", "https://172.32.0.1", "", null,
        ).forEach { assertNull("$it", BueyLink.parse(it, "ABCD-2345")) }
        assertNull(BueyLink.parse("https://192.168.1.5:8443", "x"))
    }
}
