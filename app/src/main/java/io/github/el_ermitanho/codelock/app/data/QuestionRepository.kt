package io.github.el_ermitanho.codelock.app.data

import io.github.el_ermitanho.codelock.app.data.db.AnswerLogEntity
import io.github.el_ermitanho.codelock.app.data.db.CategoryWithCount
import io.github.el_ermitanho.codelock.app.data.db.QuestionDao
import io.github.el_ermitanho.codelock.app.data.db.QuestionEntity
import io.github.el_ermitanho.codelock.app.data.db.QuestionWithCategory
import io.github.el_ermitanho.codelock.app.data.db.StatsRow
import io.github.el_ermitanho.codelock.app.domain.AnswerResult
import io.github.el_ermitanho.codelock.app.domain.QuestionPicker
import io.github.el_ermitanho.codelock.app.domain.QuestionStats
import javax.inject.Inject
import javax.inject.Singleton
import io.github.el_ermitanho.codelock.app.registro.Registro
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow

@Singleton
class QuestionRepository @Inject constructor(
    private val dao: QuestionDao,
) {
    fun observeCategories(): Flow<List<CategoryWithCount>> = dao.observeCategories()

    fun observeStats(): Flow<StatsRow> = dao.observeStats()

    suspend fun setCategoryEnabled(id: Long, enabled: Boolean) = dao.setCategoryEnabled(id, enabled)

    /** La siguiente pregunta de los temas activos, o null si no hay ninguna. */
    suspend fun nextQuestion(now: Long = System.currentTimeMillis()): QuestionWithCategory? {
        val candidates = dao.candidateStats().map {
            QuestionStats(it.questionId, it.timesAsked, it.timesWrong, it.lastAskedAt)
        }
        val recent = dao.recentQuestionIds(QuestionPicker.RECENT_WINDOW)
        // Si una pregunta no se puede leer (fila dañada), se salta y se prueba con otra.
        val danadas = mutableSetOf<Long>()
        repeat(MAX_READ_ATTEMPTS) {
            val id = QuestionPicker.pick(candidates.filter { it.questionId !in danadas }, recent, now) ?: return null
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
