package io.github.el_ermitanho.codelock.app.domain

import java.io.ByteArrayOutputStream
import java.io.InputStream

/** El archivo (o su contenido) supera un tope del importador; el mensaje se muestra tal cual. */
class ImportLimitException(message: String) : Exception(message)

/**
 * Topes para importar preguntas desde un JSON (reglas puras, fáciles de probar).
 * Si algo se pasa, no se importa nada: así un archivo gigante o malicioso no congela
 * la app ni llena la base de datos.
 */
object ImportLimits {
    const val MAX_BYTES = 2 * 1024 * 1024
    const val MAX_CATEGORIES = 50
    const val MAX_QUESTIONS = 5_000
    const val MAX_STATEMENT = 2_000
    const val MAX_OPTION = 500
    const val MAX_EXPLANATION = 4_000
    const val MAX_CATEGORY_NAME = 80
    const val MAX_SOURCE = 300

    /**
     * Lee todo el flujo como UTF-8 sin pasar de [maxBytes]. Lee a lo sumo maxBytes + 1 bytes,
     * así que un archivo enorme nunca se carga entero en memoria.
     * @throws ImportLimitException si el archivo es más grande que el tope.
     */
    fun readLimited(input: InputStream, maxBytes: Int = MAX_BYTES): String {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(8 * 1024)
        var total = 0
        while (true) {
            val n = input.read(buffer)
            if (n < 0) break
            total += n
            if (total > maxBytes) throw ImportLimitException(tooBig(maxBytes))
            out.write(buffer, 0, n)
        }
        return out.toString(Charsets.UTF_8.name())
    }

    fun tooBig(maxBytes: Int = MAX_BYTES): String =
        "El archivo pesa más de ${maxBytes / (1024 * 1024)} MB. No se importó nada."

    /** Mensaje si hay demasiados temas, o null si está bien. */
    fun checkCategories(count: Int): String? =
        if (count > MAX_CATEGORIES) "Hay $count temas y el máximo es $MAX_CATEGORIES. No se importó nada." else null

    /** Mensaje si hay demasiadas preguntas en total, o null si está bien. */
    fun checkQuestions(count: Int): String? =
        if (count > MAX_QUESTIONS) "Hay $count preguntas y el máximo es $MAX_QUESTIONS. No se importó nada." else null

    /** Mensaje si un texto se pasa de [max] caracteres, o null si está bien. [where] dice dónde (tema, pregunta). */
    fun checkLength(where: String, field: String, text: String?, max: Int): String? =
        if (text != null && text.length > max) {
            "$where: $field tiene ${text.length} caracteres y el máximo es $max. No se importó nada."
        } else {
            null
        }
}
