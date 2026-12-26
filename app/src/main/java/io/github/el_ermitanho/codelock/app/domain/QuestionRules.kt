package io.github.el_ermitanho.codelock.app.domain

import kotlin.random.Random

/** Estadísticas de una pregunta, calculadas desde el historial de respuestas. */
data class QuestionStats(
    val questionId: Long,
    val timesAsked: Int,
    val timesWrong: Int,
    val lastAskedAt: Long?,
)

/**
 * Elige la siguiente pregunta (reglas puras, sin Android, fáciles de probar):
 * - Evita repetir las últimas preguntas mostradas.
 * - Prioriza las que nunca se han preguntado.
 * - Repite más las que fallaste.
 * - Las que no ves hace días vuelven a ganar peso.
 * - Las de un capítulo que estudiaste y te falta dominar pesan mucho más.
 */
object QuestionPicker {
    const val RECENT_WINDOW = 10
    private const val PRIORITY = 20.0
    private const val DAY_MS = 24 * 60 * 60 * 1000L

    fun weight(stats: QuestionStats, now: Long): Double {
        if (stats.timesAsked == 0) return 4.0
        val errorRate = stats.timesWrong.toDouble() / stats.timesAsked
        val daysSince = stats.lastAskedAt?.let { ((now - it).coerceAtLeast(0) / DAY_MS.toDouble()) } ?: 7.0
        return 1.0 + errorRate * 4.0 + daysSince.coerceAtMost(7.0) / 7.0 * 2.0
    }

    fun pick(
        candidates: List<QuestionStats>,
        recentIds: List<Long>,
        now: Long,
        random: Random = Random.Default,
        priority: Set<Long> = emptySet(),
    ): Long? {
        if (candidates.isEmpty()) return null
        val recent = recentIds.toSet()
        val pool = candidates.filter { it.questionId !in recent }.ifEmpty {
            // Hay pocas preguntas: al menos no repetir la última.
            candidates.filter { it.questionId != recentIds.firstOrNull() }.ifEmpty { candidates }
        }
        val weights = pool.map { weight(it, now) * if (it.questionId in priority) PRIORITY else 1.0 }
        var target = random.nextDouble() * weights.sum()
        for ((index, w) in weights.withIndex()) {
            target -= w
            if (target <= 0) return pool[index].questionId
        }
        return pool.last().questionId
    }
}

/** Cuándo mostrar una pregunta al desbloquear. */
object FrequencyPolicy {
    fun shouldAsk(enabled: Boolean, lastShownAt: Long?, now: Long, minIntervalMinutes: Int): Boolean {
        if (!enabled) return false
        if (lastShownAt == null) return true
        return now - lastShownAt >= minIntervalMinutes * 60_000L
    }
}

/** Resultado guardado de una respuesta. */
enum class AnswerResult(val code: Int) {
    CORRECT(1),
    WRONG(0),
    /** "No sé": vuelve pronto como una fallada, pero no baja tu porcentaje de aciertos. */
    DONT_KNOW(2),
    SKIPPED(-1),
}

/**
 * El enlace para "Ver documentación": el de la pregunta, o una búsqueda si no tiene.
 * Solo se aceptan enlaces https:// (sin http, sin otros esquemas), sin caracteres de control
 * ni espacios, sin usuario@ en la dirección y con un dominio ASCII legible.
 */
object SourceLinks {
    private const val PREFIX = "https://"
    private const val MAX_LENGTH = 2048
    private val CONTROL = Regex("\\p{Cntrl}")
    private val HOST = Regex("[a-z0-9]([a-z0-9-]*[a-z0-9])?(\\.[a-z0-9]([a-z0-9-]*[a-z0-9])?)*")

    fun isWebUrl(url: String?): Boolean = url != null && domainOf(url) != null

    /** Recorta los espacios de los extremos y devuelve el enlace solo si es válido. */
    fun cleanUrl(url: String?): String? = url?.trim()?.takeIf { isWebUrl(it) }

    /**
     * El dominio al que abre el enlace (en minúsculas), o null si el enlace no es válido.
     * Es lo que se muestra bajo el botón: "Abre: dominio".
     */
    fun domainOf(url: String?): String? {
        if (url == null || url.length > MAX_LENGTH) return null
        if (!url.startsWith(PREFIX)) return null
        if (CONTROL.containsMatchIn(url) || url.any { it.isWhitespace() || it.isISOControl() }) return null
        val authority = url.substring(PREFIX.length).substringBefore('/').substringBefore('?').substringBefore('#')
        if ('@' in authority || '\\' in authority) return null
        val host = authority.substringBefore(':').lowercase()
        val port = authority.substringAfter(':', "")
        if (port.isNotEmpty() && (port.length > 5 || !port.all { it in '0'..'9' })) return null
        return host.takeIf { it.length <= 253 && HOST.matches(it) }
    }

    fun linkFor(statement: String, category: String, sourceUrl: String?): String =
        cleanUrl(sourceUrl) ?: ("https://www.google.com/search?q=" +
            java.net.URLEncoder.encode("$category $statement", "UTF-8"))
}
