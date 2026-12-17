package io.github.el_ermitanho.codelock.app.data

import io.github.el_ermitanho.codelock.app.data.db.CategoryEntity
import io.github.el_ermitanho.codelock.app.data.db.QuestionDao
import io.github.el_ermitanho.codelock.app.data.db.QuestionEntity
import io.github.el_ermitanho.codelock.app.domain.ImportLimits
import io.github.el_ermitanho.codelock.app.domain.SourceLinks
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

data class ImportResult(
    val categories: Int,
    val added: Int,
    val duplicates: Int,
    val errors: List<String>,
    /** Si no es null, el archivo se rechazó entero (se pasó de un tope) y no se importó nada. */
    val rejected: String? = null,
) {
    val summary: String
        get() = rejected ?: buildString {
            append("$added preguntas nuevas en $categories tema(s)")
            if (duplicates > 0) append(" · $duplicates ya existían")
            if (errors.isNotEmpty()) append(" · ${errors.size} con errores")
        }
}

/**
 * Importa preguntas desde JSON. Es el mismo formato del banco inicial, así que puedes
 * agregar temas nuevos (Historia, Inglés, Matemáticas...) sin tocar el código:
 *
 * {
 *   "version": 1,
 *   "categories": [
 *     { "name": "Kotlin",
 *       "questions": [
 *         { "statement": "¿...?", "options": ["a", "b", "c", "d"], "correct": 1,
 *           "explanation": "Porque...", "difficulty": 1,
 *           "source": "Documentación de Kotlin · Variables",
 *           "sourceUrl": "https://kotlinlang.org/docs/basic-syntax.html#variables" } ] } ]
 *
 * "source" y "sourceUrl" son opcionales: sin ellos, "Ver documentación" busca la pregunta en la web.
 * "sourceUrl" debe empezar con https://.
 * }
 *
 * Topes (ver [ImportLimits]): si el archivo se pasa de alguno, se rechaza entero.
 */
@Singleton
class QuestionImporter @Inject constructor(
    private val dao: QuestionDao,
) {
    /** Se analiza y se guarda fuera del hilo principal (el JSON puede ser grande). */
    suspend fun importJson(json: String): ImportResult = withContext(Dispatchers.Default) {
        importarJson(json)
    }

    private suspend fun importarJson(json: String): ImportResult {
        if (json.length > ImportLimits.MAX_BYTES) return rechazado(ImportLimits.tooBig())
        val root = runCatching { JSONObject(json) }.getOrElse {
            return ImportResult(0, 0, 0, listOf("El archivo no es un JSON válido: ${it.message}"))
        }
        val categories = root.optJSONArray("categories")
            ?: return ImportResult(0, 0, 0, listOf("Falta la lista \"categories\"."))
        // Primero se revisan los topes de todo el archivo; si algo se pasa, no se toca la base de datos.
        checkLimits(categories)?.let { return rechazado(it) }

        var added = 0
        var duplicates = 0
        var touched = 0
        val errors = mutableListOf<String>()

        for (i in 0 until categories.length()) {
            val category = categories.optJSONObject(i) ?: continue
            val name = category.optString("name").trim()
            if (name.isEmpty()) {
                errors += "Tema ${i + 1}: falta el nombre."
                continue
            }
            val questionsJson = category.optJSONArray("questions") ?: continue
            val categoryId = dao.findCategory(name)?.id ?: dao.insertCategory(CategoryEntity(name = name))
            touched++

            val questions = buildList {
                for (j in 0 until questionsJson.length()) {
                    val q = questionsJson.optJSONObject(j) ?: continue
                    val statement = q.optString("statement").trim()
                    val optionsJson = q.optJSONArray("options")
                    val options = if (optionsJson == null) {
                        emptyList()
                    } else {
                        List(optionsJson.length()) { optionsJson.optString(it).trim() }.filter { it.isNotEmpty() }
                    }
                    val correct = q.optInt("correct", -1)
                    val problem = when {
                        statement.isEmpty() -> "falta el enunciado"
                        options.size !in 2..6 -> "debe tener entre 2 y 6 opciones"
                        correct !in options.indices -> "\"correct\" debe ser la posición (desde 0) de la opción correcta"
                        else -> null
                    }
                    if (problem != null) {
                        errors += "$name, pregunta ${j + 1}: $problem."
                        continue
                    }
                    add(
                        QuestionEntity(
                            categoryId = categoryId,
                            statement = statement,
                            options = options,
                            correctIndex = correct,
                            explanation = q.optString("explanation").trim().ifEmpty { null },
                            difficulty = q.optInt("difficulty", 1).coerceIn(1, 3),
                            source = q.optString("source").trim().ifEmpty { null },
                            sourceUrl = SourceLinks.cleanUrl(q.optString("sourceUrl")),
                        ),
                    )
                }
            }
            val ids = dao.insertQuestions(questions)
            added += ids.count { it != -1L }
            duplicates += ids.count { it == -1L }
            // Las que ya existían: si ahora traen fuente y antes no tenían, se la ponemos.
            questions.zip(ids).forEach { (q, id) ->
                if (id == -1L && q.source != null) dao.fillSource(categoryId, q.statement, q.source, q.sourceUrl)
            }
        }
        return ImportResult(touched, added, duplicates, errors)
    }

    private fun rechazado(message: String) = ImportResult(0, 0, 0, emptyList(), rejected = message)

    /** Mensaje del primer tope que se pasa, o null si el archivo cabe en todos. */
    private fun checkLimits(categories: JSONArray): String? {
        ImportLimits.checkCategories(categories.length())?.let { return it }
        var total = 0
        for (i in 0 until categories.length()) {
            val category = categories.optJSONObject(i) ?: continue
            val tema = "Tema ${i + 1}"
            ImportLimits.checkLength(tema, "el nombre", category.optString("name"), ImportLimits.MAX_CATEGORY_NAME)
                ?.let { return it }
            val questions = category.optJSONArray("questions") ?: continue
            total += questions.length()
            ImportLimits.checkQuestions(total)?.let { return it }
            for (j in 0 until questions.length()) {
                val q = questions.optJSONObject(j) ?: continue
                val where = "$tema, pregunta ${j + 1}"
                ImportLimits.checkLength(where, "el enunciado", q.optString("statement"), ImportLimits.MAX_STATEMENT)
                    ?.let { return it }
                ImportLimits.checkLength(where, "la explicación", q.optString("explanation"), ImportLimits.MAX_EXPLANATION)
                    ?.let { return it }
                ImportLimits.checkLength(where, "la fuente", q.optString("source"), ImportLimits.MAX_SOURCE)
                    ?.let { return it }
                val options = q.optJSONArray("options") ?: continue
                for (k in 0 until options.length()) {
                    ImportLimits.checkLength(where, "la opción ${k + 1}", options.optString(k), ImportLimits.MAX_OPTION)
                        ?.let { return it }
                }
            }
        }
        return null
    }
}
