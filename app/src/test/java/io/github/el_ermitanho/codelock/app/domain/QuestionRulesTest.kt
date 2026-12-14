package io.github.el_ermitanho.codelock.app.domain

import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class QuestionRulesTest {

    private val now = 1_800_000_000_000L
    private val day = 24 * 60 * 60 * 1000L

    private fun stats(id: Long, asked: Int = 0, wrong: Int = 0, lastAsked: Long? = null) =
        QuestionStats(id, asked, wrong, lastAsked)

    // ------------------------------------------------------------ frecuencia
    @Test
    fun `no pregunta si esta desactivado`() {
        assertFalse(FrequencyPolicy.shouldAsk(enabled = false, lastShownAt = null, now = now, minIntervalMinutes = 0))
    }

    @Test
    fun `pregunta la primera vez`() {
        assertTrue(FrequencyPolicy.shouldAsk(true, null, now, 30))
    }

    @Test
    fun `respeta el intervalo minimo`() {
        assertFalse(FrequencyPolicy.shouldAsk(true, now - 4 * 60_000, now, 5))
        assertTrue(FrequencyPolicy.shouldAsk(true, now - 5 * 60_000, now, 5))
    }

    @Test
    fun `intervalo cero pregunta en cada desbloqueo`() {
        assertTrue(FrequencyPolicy.shouldAsk(true, now, now, 0))
    }

    // --------------------------------------------------------------- pesos
    @Test
    fun `las nuevas pesan mas que las acertadas recientes`() {
        val nueva = QuestionPicker.weight(stats(1), now)
        val acertadaHoy = QuestionPicker.weight(stats(2, asked = 3, wrong = 0, lastAsked = now), now)
        assertTrue(nueva > acertadaHoy)
    }

    @Test
    fun `las falladas pesan mas que las acertadas`() {
        val fallada = QuestionPicker.weight(stats(1, asked = 2, wrong = 2, lastAsked = now), now)
        val acertada = QuestionPicker.weight(stats(2, asked = 2, wrong = 0, lastAsked = now), now)
        assertTrue(fallada > acertada)
    }

    @Test
    fun `el tiempo sin verla aumenta el peso hasta una semana`() {
        val ayer = QuestionPicker.weight(stats(1, asked = 1, lastAsked = now - day), now)
        val semana = QuestionPicker.weight(stats(1, asked = 1, lastAsked = now - 7 * day), now)
        val mes = QuestionPicker.weight(stats(1, asked = 1, lastAsked = now - 30 * day), now)
        assertTrue(semana > ayer)
        assertEquals(semana, mes, 0.0001)
    }

    // ------------------------------------------------------------- elección
    @Test
    fun `sin candidatas no hay pregunta`() {
        assertNull(QuestionPicker.pick(emptyList(), emptyList(), now))
    }

    @Test
    fun `no repite las recientes si hay otras`() {
        val candidates = (1L..20L).map { stats(it) }
        val recent = (1L..10L).toList()
        repeat(200) { seed ->
            val picked = QuestionPicker.pick(candidates, recent, now, Random(seed))!!
            assertFalse(picked in recent)
        }
    }

    @Test
    fun `con pocas preguntas al menos no repite la ultima`() {
        val candidates = listOf(stats(1), stats(2))
        repeat(50) { seed ->
            assertNotEquals(2L, QuestionPicker.pick(candidates, listOf(2L, 1L), now, Random(seed)))
        }
    }

    @Test
    fun `con una sola pregunta la repite`() {
        assertEquals(7L, QuestionPicker.pick(listOf(stats(7)), listOf(7L), now, Random(1)))
    }

    @Test
    fun `elige mas seguido las preguntas con mas peso`() {
        val candidates = listOf(
            stats(1, asked = 5, wrong = 5, lastAsked = now - 7 * day), // fallada y olvidada
            stats(2, asked = 5, wrong = 0, lastAsked = now), // acertada hoy
        )
        val counts = (0 until 2000).groupingBy {
            QuestionPicker.pick(candidates, emptyList(), now, Random(it))
        }.eachCount()
        assertTrue((counts[1L] ?: 0) > (counts[2L] ?: 0) * 3)
    }

    // ------------------------------------------------- "no sé" y documentación
    @Test
    fun `no se tiene su propio codigo guardado`() {
        assertEquals(2, AnswerResult.DONT_KNOW.code)
        assertEquals(4, AnswerResult.values().map { it.code }.toSet().size)
    }

    @Test
    fun `ver documentacion usa el enlace de la pregunta`() {
        val url = "https://kotlinlang.org/docs/data-classes.html"
        assertEquals(url, SourceLinks.linkFor("¿Qué genera una data class?", "Kotlin", url))
    }

    @Test
    fun `sin enlace valido busca la pregunta en la web`() {
        for (malo in listOf(null, "", "kotlinlang.org", "javascript:alert(1)", "https://a b.com/x", "http://kotlinlang.org/docs")) {
            val link = SourceLinks.linkFor("¿Qué hace git stash?", "Git", malo)
            assertTrue(link, link.startsWith("https://www.google.com/search?q="))
            assertTrue(link, link.contains("Git+%C2%BFQu%C3%A9+hace+git+stash%3F"))
        }
    }

    @Test
    fun `limpia espacios del enlace y rechaza los que no son web`() {
        assertEquals("https://git-scm.com/book/es/v2", SourceLinks.cleanUrl("  https://git-scm.com/book/es/v2 "))
        assertNull(SourceLinks.cleanUrl("file:///sdcard/x.html"))
    }

    // ------------------------------------------------ enlaces: solo https y seguros
    @Test
    fun `exige https y rechaza http y otros esquemas`() {
        assertTrue(SourceLinks.isWebUrl("https://kotlinlang.org/docs/home.html"))
        for (malo in listOf(
            "http://kotlinlang.org/docs", "ftp://kotlinlang.org", "file:///sdcard/x.html",
            "intent://scan/#Intent;scheme=zxing;end", "content://com.x/y", "javascript:alert(1)",
            "HTTP://kotlinlang.org", "https://", "https:///docs", "//kotlinlang.org",
        )) {
            assertFalse(malo, SourceLinks.isWebUrl(malo))
            assertNull(malo, SourceLinks.cleanUrl(malo))
        }
    }

    @Test
    fun `rechaza caracteres de control y espacios dentro del enlace`() {
        for (c in listOf('\u0000', '\u0007', '\n', '\r', '\t', '\u001b', '\u007f', '\u0085', ' ')) {
            val url = "https://kotlinlang.org/a${c}b"
            assertFalse("código ${c.code}", SourceLinks.isWebUrl(url))
            assertNull("código ${c.code}", SourceLinks.cleanUrl(url))
        }
        assertFalse(SourceLinks.isWebUrl("https://kotlin\nlang.org/"))
    }

    @Test
    fun `cleanUrl recorta solo los extremos`() {
        assertEquals("https://kotlinlang.org/", SourceLinks.cleanUrl("\n  https://kotlinlang.org/\t"))
        assertNull(SourceLinks.cleanUrl("   "))
        assertNull(SourceLinks.cleanUrl(null))
    }

    @Test
    fun `rechaza el truco de usuario arroba que disfraza el dominio`() {
        assertFalse(SourceLinks.isWebUrl("https://kotlinlang.org@malo.example/docs"))
        assertFalse(SourceLinks.isWebUrl("https://kotlinlang.org\\@malo.example/"))
    }

    @Test
    fun `rechaza dominios raros y enlaces enormes`() {
        for (malo in listOf(
            "https://-malo.com/", "https://malo..com/", "https://malo.com./x/..", "https://mál.com/",
            "https://exa_mple.com/", "https://kotlinlang.org:abc/", "https://kotlinlang.org:123456/",
        )) {
            assertFalse(malo, SourceLinks.isWebUrl(malo))
        }
        assertFalse(SourceLinks.isWebUrl("https://kotlinlang.org/" + "a".repeat(2048)))
    }

    @Test
    fun `muestra el dominio al que abre el enlace`() {
        assertEquals("kotlinlang.org", SourceLinks.domainOf("https://kotlinlang.org/docs/data-classes.html"))
        assertEquals("developer.android.com", SourceLinks.domainOf("https://Developer.Android.com/guide?x=1#y"))
        assertEquals("git-scm.com", SourceLinks.domainOf("https://git-scm.com:443/book"))
        assertEquals("kotlinlang.org", SourceLinks.domainOf("https://kotlinlang.org?q=1"))
        assertNull(SourceLinks.domainOf("http://kotlinlang.org"))
        assertNull(SourceLinks.domainOf(null))
    }

    @Test
    fun `el dominio mostrado es el del enlace que realmente se abre`() {
        val propio = SourceLinks.linkFor("¿Qué es val?", "Kotlin", "https://kotlinlang.org/docs/basic-syntax.html")
        assertEquals("kotlinlang.org", SourceLinks.domainOf(propio))
        val busqueda = SourceLinks.linkFor("¿Qué es val?", "Kotlin", "http://kotlinlang.org/")
        assertEquals("www.google.com", SourceLinks.domainOf(busqueda))
    }
}
