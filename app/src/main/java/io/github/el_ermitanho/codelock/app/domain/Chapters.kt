package io.github.el_ermitanho.codelock.app.domain

import java.net.URI

/** Un capítulo: «docker-practico/03». Es el mismo código en todas las apps; el libro es el nombre de su banco de preguntas. */
data class Chapter(val book: String, val number: Int) {
    val code: String get() = "$book/%02d".format(number)

    companion object {
        private val CODE = Regex("""([a-z0-9]+(?:-[a-z0-9]+)*)/(\d{2})""")

        fun parse(code: String?): Chapter? =
            CODE.matchEntire(code.orEmpty())?.destructured?.let { (book, n) -> Chapter(book, n.toInt()) }
    }
}

/** De dónde sale una pregunta de un libro: «Docker y contenedores: guía práctica · Cap. 03 Imágenes pequeñas». */
object ChapterSource {
    private val SOURCE = Regex("""(.+?) · Cap\. (\d{2}) .+""")
    private val IN_JSON = Regex(""""source"\s*:\s*"((?:[^"\\]|\\.)*)"""")

    /** Título del libro y número de capítulo, o null si la pregunta no es de un libro. */
    fun parse(source: String?): Pair<String, Int>? =
        SOURCE.matchEntire(source.orEmpty())?.destructured?.let { (title, n) -> title to n.toInt() }

    /** Con lo que empieza la fuente de todas las preguntas del capítulo. */
    fun prefix(title: String, number: Int) = "$title · Cap. %02d ".format(number)

    /** El título del libro, leído del comienzo de su banco (sin abrir el archivo entero). */
    fun titleOf(startOfBank: String): String? = IN_JSON.find(startOfBank)?.let { parse(it.groupValues[1])?.first }
}

/** La última vez que respondiste una pregunta (las saltadas no cuentan). */
data class LastAnswer(val source: String, val correct: Boolean, val answeredAt: Long)

/** Cómo vas en un capítulo: aciertos en las últimas 5 preguntas distintas que respondiste. */
data class ChapterScore(val chapter: Chapter, val correct: Int, val answeredAt: Long)

object ChapterRules {
    const val QUESTIONS = 5
    const val TO_MASTER = 4

    /**
     * Un capítulo cuenta cuando ya respondiste 5 de sus preguntas, o todas si tiene menos. Da igual si fue practicando el
     * capítulo o de a una al desbloquear.
     * [totals]: cuántas preguntas hay por fuente. [books]: el nombre del banco por título de libro.
     */
    fun scores(answers: List<LastAnswer>, totals: Map<String, Int>, books: Map<String, String>): List<ChapterScore> =
        answers.groupBy { it.source }.mapNotNull { (source, all) ->
            val (title, number) = ChapterSource.parse(source) ?: return@mapNotNull null
            val book = books[title] ?: return@mapNotNull null
            if (all.size < minOf(QUESTIONS, totals[source] ?: QUESTIONS)) return@mapNotNull null
            val last = all.sortedByDescending { it.answeredAt }.take(QUESTIONS)
            ChapterScore(Chapter(book, number), last.count { it.correct }, last.first().answeredAt)
        }.sortedBy { it.chapter.code }
}

/** El PC de la casa donde corre El Buey: su dirección segura y la clave que muestra. */
data class BueyConnection(val address: String, val key: String)

object BueyLink {
    private val HOME = Regex("""(10|192\.168|172\.(1[6-9]|2\d|3[01]))(\.\d{1,3})+""")
    private val KEY = Regex("[A-Z0-9]{4}-?[A-Z0-9]{4}")

    /**
     * `codelock://conectar?direccion=https://192.168.1.5:8443&clave=ABCD-2345`. Cualquier página puede abrir un enlace así:
     * por eso solo valen direcciones de la red de la casa, con https, y la app pregunta antes. Es la misma regla de La Luna.
     */
    fun parse(address: String?, key: String?): BueyConnection? {
        val u = runCatching { URI(address.orEmpty().trim().trimEnd('/')) }.getOrNull() ?: return null
        val host = u.host ?: return null
        val k = key.orEmpty().trim().uppercase()
        val atHome = HOME.matches(host) && host.split('.').let { p -> p.size == 4 && p.all { it.toInt() <= 255 } }
        val clean = u.scheme == "https" && u.userInfo == null && u.path.isNullOrEmpty() && u.query == null && u.fragment == null
        return if (atHome && clean && KEY.matches(k)) BueyConnection("https://$host" + (if (u.port > 0) ":${u.port}" else ""), k) else null
    }
}
