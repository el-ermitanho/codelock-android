package io.github.el_ermitanho.codelock.app.ui.question

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.el_ermitanho.codelock.app.buey.BueySync
import io.github.el_ermitanho.codelock.app.data.QuestionRepository
import io.github.el_ermitanho.codelock.app.data.db.QuestionWithCategory
import io.github.el_ermitanho.codelock.app.di.ApplicationScope
import io.github.el_ermitanho.codelock.app.domain.AnswerResult
import io.github.el_ermitanho.codelock.app.domain.Chapter
import io.github.el_ermitanho.codelock.app.domain.ChapterRules
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import io.github.el_ermitanho.codelock.app.registro.Registro
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** Practicar un capítulo: sus preguntas seguidas. */
data class Practice(
    val chapter: Chapter,
    val ids: List<Long> = emptyList(),
    /** La pregunta que se muestra; al llegar a ids.size, se muestra el resultado. */
    val position: Int = 0,
    val correct: Int = 0,
) {
    val finished: Boolean get() = ids.isNotEmpty() && position >= ids.size
    val last: Boolean get() = position == ids.size - 1
    val mastered: Boolean get() = correct >= ChapterRules.TO_MASTER
}

data class QuestionUiState(
    val loading: Boolean = true,
    val question: QuestionWithCategory? = null,
    val selected: Int? = null,
    /** Pulsó "No sé": se muestra la respuesta sin marcarla como error. */
    val dontKnow: Boolean = false,
    val practice: Practice? = null,
) {
    val empty: Boolean get() = !loading && question == null && practice?.finished != true
    val answered: Boolean get() = selected != null || dontKnow
    val correct: Boolean get() = question != null && selected == question.question.correctIndex
}

@HiltViewModel
class QuestionViewModel @Inject constructor(
    private val repository: QuestionRepository,
    private val buey: BueySync,
    // Las respuestas se guardan en el alcance de la app: no se pierden si la pantalla se cierra.
    @ApplicationScope private val appScope: CoroutineScope,
) : ViewModel() {

    private val _state = MutableStateFlow(QuestionUiState())
    val state: StateFlow<QuestionUiState> = _state.asStateFlow()

    private var shownAt = 0L

    private var started = false

    /** La primera vez que se abre la pantalla (al girarla no empieza de nuevo). */
    fun start(chapter: Chapter?) {
        if (started) return
        started = true
        if (chapter == null) loadNext() else practice(chapter)
    }

    fun practice(chapter: Chapter) {
        started = true
        _state.value = QuestionUiState(practice = Practice(chapter))
        viewModelScope.launch {
            val ids = runCatching { repository.questionsOf(chapter) }.getOrDefault(emptyList())
            show(Practice(chapter, ids.shuffled().take(ChapterRules.QUESTIONS)))
        }
    }

    /** Muestra la pregunta que sigue del capítulo. Las que no se pueden leer se quitan. */
    private suspend fun show(practice: Practice) {
        val id = practice.ids.getOrNull(practice.position)
        val question = id?.let { runCatching { repository.question(it) }.getOrNull() }
        if (id != null && question == null) return show(practice.copy(ids = practice.ids - id))
        shownAt = System.currentTimeMillis()
        _state.value = QuestionUiState(loading = false, question = question, practice = practice)
    }

    fun loadNext() {
        val practice = _state.value.practice
        if (practice != null) {
            viewModelScope.launch { show(practice.copy(position = practice.position + 1)) }
            return
        }
        _state.value = QuestionUiState(loading = true)
        viewModelScope.launch {
            // Si leer la pregunta falla, no se cierra la app: se muestra "no hay preguntas".
            val question = try {
                repository.nextQuestion()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Registro.error("CODELOCK", e, "detalle" to "No se pudo cargar la siguiente pregunta")
                null
            }
            shownAt = System.currentTimeMillis()
            _state.value = QuestionUiState(loading = false, question = question)
        }
    }

    /** Borra la pregunta que se está mostrando (ya confirmado en pantalla) y pasa a otra. */
    fun deleteCurrent() {
        val question = _state.value.question?.question ?: return
        val practice = _state.value.practice
        _state.value = QuestionUiState(loading = true, practice = practice)
        viewModelScope.launch {
            try {
                repository.deleteQuestion(question)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Registro.error("CODELOCK", e, "detalle" to "No se pudo borrar la pregunta ${question.id}")
            }
            if (practice != null) show(practice.copy(ids = practice.ids - question.id)) else loadNext()
        }
    }

    fun answer(index: Int) {
        val current = _state.value
        val question = current.question ?: return
        if (current.answered) return
        val result = if (index == question.question.correctIndex) AnswerResult.CORRECT else AnswerResult.WRONG
        val practice = current.practice?.let { if (result == AnswerResult.CORRECT) it.copy(correct = it.correct + 1) else it }
        _state.value = current.copy(selected = index, practice = practice)
        record(question, result)
    }

    /** "No sé": muestra la respuesta y la explicación; la pregunta vuelve pronto. */
    fun dontKnow() {
        val current = _state.value
        val question = current.question ?: return
        if (current.answered) return
        _state.value = current.copy(dontKnow = true)
        record(question, AnswerResult.DONT_KNOW)
    }

    /** Cerrar sin responder cuenta como "saltada" (no como error). */
    fun skipIfUnanswered() {
        val current = _state.value
        val question = current.question ?: return
        if (!current.answered) record(question, AnswerResult.SKIPPED)
    }

    private fun record(question: QuestionWithCategory, result: AnswerResult) {
        val elapsed = System.currentTimeMillis() - shownAt
        appScope.launch {
            // Si la pregunta se borró mientras tanto, guardar la respuesta falla: no debe cerrar la app.
            try {
                repository.recordAnswer(question.question.id, result, elapsed)
                if (result != AnswerResult.SKIPPED) buey.syncSoon()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Registro.error("CODELOCK", e, "detalle" to "No se pudo guardar la respuesta")
            }
        }
    }
}
