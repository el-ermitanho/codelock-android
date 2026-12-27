package io.github.el_ermitanho.codelock.app.domain

/** Un tema tal como está guardado: "Kotlin" o "MySQL desde cero · Nivel 1 Fundamentos". */
data class TopicRow(val id: Long, val name: String, val enabled: Boolean, val questionCount: Int)

/** Las preguntas de un tema que citan el mismo capítulo ("MySQL desde cero · Cap. 01 El modelo relacional"). */
data class ChapterRow(val topicId: Long, val source: String, val enabled: Boolean, val questionCount: Int)

data class BookChapter(val source: String, val name: String, val enabled: Boolean, val questionCount: Int)

data class Level(
    val id: Long,
    val name: String,
    val enabled: Boolean,
    val questionCount: Int,
    val chapters: List<BookChapter>,
) {
    /** Las que pueden salir: apagar un capítulo solo resta las suyas. */
    val activeQuestions: Int
        get() = if (enabled) questionCount - chapters.filterNot { it.enabled }.sumOf { it.questionCount } else 0

    /** Lo que muestra su interruptor: sin preguntas activas sale apagado, y al encenderlo se enciende completo. */
    val isOn: Boolean get() = activeQuestions > 0
}

/** [single]: el libro es un solo tema, sin niveles; su interruptor es el de ese tema. */
data class Book(val name: String, val enabled: Boolean, val levels: List<Level>, val single: Boolean = false) {
    /** Las preguntas generales se agrupan igual que un libro, pero no tienen capítulos. */
    val hasChapters: Boolean get() = levels.any { it.chapters.isNotEmpty() }
    val questionCount: Int get() = levels.sumOf { it.questionCount }
    val activeQuestions: Int get() = if (enabled) levels.sumOf { it.activeQuestions } else 0

    /** Igual que [Level.isOn]. */
    val isOn: Boolean get() = activeQuestions > 0
}

/**
 * Agrupa los temas en libro → nivel → capítulo (reglas puras).
 * Apagar un libro o un nivel no cambia lo elegido por dentro: al encenderlo, vuelve igual.
 */
data class Library(val books: List<Book> = emptyList(), val topics: List<TopicRow> = emptyList()) {

    val activeQuestions: Int
        get() = books.sumOf { it.activeQuestions } + topics.filter { it.enabled }.sumOf { it.questionCount }

    companion object {
        /** Separa el libro del nivel, y el libro del capítulo. La consulta de candidatas usa el mismo. */
        const val SEPARATOR = " · "

        fun build(topics: List<TopicRow>, chapters: List<ChapterRow>, disabledBooks: Set<String>): Library {
            val chaptersByTopic = chapters.groupBy { it.topicId }
            val (inBooks, loose) = topics.partition { SEPARATOR in it.name || it.id in chaptersByTopic }
            val books = inBooks.groupBy { it.name.substringBefore(SEPARATOR) }.map { (name, group) ->
                val levels = group.map { it.toLevel(chaptersByTopic[it.id].orEmpty()) }
                val single = group.size == 1 && SEPARATOR !in group[0].name
                Book(name, if (single) group[0].enabled else name !in disabledBooks, levels, single)
            }
            return Library(books, loose)
        }

        private fun TopicRow.toLevel(chapters: List<ChapterRow>) = Level(
            id = id,
            name = name.substringAfter(SEPARATOR),
            enabled = enabled,
            questionCount = questionCount,
            chapters = chapters.sortedBy { it.source }.map {
                BookChapter(it.source, it.source.substringAfter(SEPARATOR), it.enabled, it.questionCount)
            },
        )
    }
}
