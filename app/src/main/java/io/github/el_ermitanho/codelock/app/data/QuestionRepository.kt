package io.github.el_ermitanho.codelock.app.data

import io.github.el_ermitanho.codelock.app.data.db.AnswerLogEntity
import io.github.el_ermitanho.codelock.app.data.db.DisabledBookEntity
import io.github.el_ermitanho.codelock.app.data.db.DisabledChapterEntity
import io.github.el_ermitanho.codelock.app.data.db.QuestionDao
import io.github.el_ermitanho.codelock.app.data.db.QuestionEntity
import io.github.el_ermitanho.codelock.app.data.db.QuestionWithCategory
import io.github.el_ermitanho.codelock.app.data.db.StatsRow
import io.github.el_ermitanho.codelock.app.domain.AnswerResult
import io.github.el_ermitanho.codelock.app.domain.Chapter
import io.github.el_ermitanho.codelock.app.domain.ChapterRules
import io.github.el_ermitanho.codelock.app.domain.ChapterScore
import io.github.el_ermitanho.codelock.app.domain.ChapterSource
import io.github.el_ermitanho.codelock.app.domain.LastAnswer
import io.github.el_ermitanho.codelock.app.domain.Book
import io.github.el_ermitanho.codelock.app.domain.Level
import io.github.el_ermitanho.codelock.app.domain.Library
import io.github.el_ermitanho.codelock.app.domain.QuestionPicker
import io.github.el_ermitanho.codelock.app.domain.QuestionStats
import io.github.el_ermitanho.codelock.app.domain.RepeatedQuestions
import javax.inject.Inject
import javax.inject.Singleton
import io.github.el_ermitanho.codelock.app.registro.Registro
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.combine

@Singleton
class QuestionRepository @Inject constructor(
    private val dao: QuestionDao,
    private val books: BookIndex,
) {
    /** Preguntas de capítulos que ya viste y te falta dominar (lo dice El Buey): salen más. */
    @Volatile
    private var priority: Set<Long> = emptySet()

    suspend fun setPriorityChapters(codes: Set<String>) {
        priority = codes.mapNotNull(Chapter::parse).flatMap { questionsOf(it) }.toSet()
    }

    /** Las preguntas de un capítulo, o ninguna si la app no trae ese libro. */
    suspend fun questionsOf(chapter: Chapter): List<Long> = withContext(Dispatchers.IO) {
        val title = books.titleByBook[chapter.book] ?: return@withContext emptyList()
        dao.questionIdsBySource(ChapterSource.prefix(title, chapter.number))
    }

    suspend fun question(id: Long): QuestionWithCategory? = dao.questionWithCategory(id)

    /** Cómo vas en cada capítulo que ya respondiste completo. */
    suspend fun chapterScores(): List<ChapterScore> = withContext(Dispatchers.IO) {
        ChapterRules.scores(
            dao.lastAnswers().map { LastAnswer(it.source, it.result == AnswerResult.CORRECT.code, it.answeredAt) },
            dao.questionsBySource().associate { it.source to it.total },
            books.bookByTitle,
        )
    }

    fun observeLibrary(): Flow<Library> =
        combine(dao.observeCategories(), dao.observeChapters(), dao.observeDisabledBooks()) { topics, chapters, disabled ->
            Library.build(topics, chapters, disabled.toSet())
        }

    fun observeStats(): Flow<StatsRow> = dao.observeStats()

    suspend fun setTopicEnabled(id: Long, enabled: Boolean) = dao.setCategoryEnabled(id, enabled)

    suspend fun setBookEnabled(book: Book, enabled: Boolean) = when {
        book.single -> setLevelEnabled(book.levels.single(), enabled)
        enabled -> dao.turnOnBook(book)
        else -> dao.disableBook(DisabledBookEntity(book.name))
    }

    suspend fun setLevelEnabled(level: Level, enabled: Boolean) =
        if (enabled) dao.turnOnLevel(level) else dao.setCategoryEnabled(level.id, false)

    suspend fun setChapterEnabled(levelId: Long, source: String, enabled: Boolean) =
        if (enabled) dao.enableChapter(levelId, source) else dao.disableChapter(DisabledChapterEntity(levelId, source))

    /** La siguiente pregunta de los temas activos, o null si no hay ninguna. */
    suspend fun nextQuestion(now: Long = System.currentTimeMillis()): QuestionWithCategory? {
        val candidates = dao.candidateStats().map {
            QuestionStats(it.questionId, it.timesAsked, it.timesWrong, it.lastAskedAt)
        }
        val recent = dao.recentQuestionIds(QuestionPicker.RECENT_WINDOW)
        // Si una pregunta no se puede leer (fila dañada), se salta y se prueba con otra.
        val danadas = mutableSetOf<Long>()
        repeat(MAX_READ_ATTEMPTS) {
            val id = QuestionPicker.pick(candidates.filter { it.questionId !in danadas }, recent, now, priority = priority) ?: return null
            try {
                dao.questionWithCategory(id)?.let { return it }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Una fila que no se puede leer (p. ej. más de 2 MB en el CursorWindow) nunca se muestra, así que
                // tampoco se podría borrar desde la pantalla: se borra aquí para que no vuelva a salir en el sorteo.
                Registro.error("CODELOCK", e, "detalle" to "No se pudo leer la pregunta $id; se borra")
                runCatching { dao.deleteQuestionById(id) }
            }
            danadas += id
        }
        return null
    }

    /** Quita las preguntas sueltas que ya están en un libro. Se puede repetir sin efecto. */
    suspend fun mergeRepeated() = dao.mergeRepeated(RepeatedQuestions.ALL)

    /** Borra una pregunta (y su historial). */
    suspend fun deleteQuestion(question: QuestionEntity) = dao.deleteQuestion(question)

    private companion object {
        const val MAX_READ_ATTEMPTS = 5
    }

    suspend fun recordAnswer(questionId: Long, result: AnswerResult, responseMs: Long) {
        dao.insertAnswer(
            AnswerLogEntity(
                questionId = questionId,
                result = result.code,
                responseMs = responseMs.coerceAtLeast(0),
                answeredAt = System.currentTimeMillis(),
            ),
        )
    }
}
