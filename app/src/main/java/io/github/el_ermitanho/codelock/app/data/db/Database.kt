package io.github.el_ermitanho.codelock.app.data.db

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Database
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import androidx.room.Transaction
import androidx.room.TypeConverter
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import io.github.el_ermitanho.codelock.app.domain.Book
import io.github.el_ermitanho.codelock.app.domain.ChapterRow
import io.github.el_ermitanho.codelock.app.domain.Level
import io.github.el_ermitanho.codelock.app.domain.RepeatedQuestion
import io.github.el_ermitanho.codelock.app.domain.TopicRow
import kotlinx.coroutines.flow.Flow
import org.json.JSONArray

// ------------------------------------------------------------------ tablas

/** Un tema: Programación, Kotlin, Historia... Agregar temas no requiere tocar código. */
@Entity(tableName = "categories", indices = [Index(value = ["name"], unique = true)])
data class CategoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val enabled: Boolean = true,
)

@Entity(
    tableName = "questions",
    foreignKeys = [
        ForeignKey(
            entity = CategoryEntity::class,
            parentColumns = ["id"],
            childColumns = ["categoryId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("categoryId"), Index(value = ["categoryId", "statement"], unique = true)],
)
data class QuestionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val categoryId: Long,
    val statement: String,
    val options: List<String>,
    val correctIndex: Int,
    val explanation: String?,
    val difficulty: Int = 1,
    /** De dónde sale la pregunta: nombre de la documentación (p. ej. "Documentación de Kotlin · Data classes"). */
    val source: String? = null,
    /** Enlace a esa documentación (http/https). */
    val sourceUrl: String? = null,
)

/** Historial: cada vez que respondes (o saltas) una pregunta. */
@Entity(
    tableName = "answer_log",
    foreignKeys = [
        ForeignKey(
            entity = QuestionEntity::class,
            parentColumns = ["id"],
            childColumns = ["questionId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("questionId"), Index("answeredAt")],
)
data class AnswerLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val questionId: Long,
    /** 1 = correcta, 0 = incorrecta, 2 = "no sé", -1 = saltada (ver AnswerResult). */
    val result: Int,
    val responseMs: Long,
    val answeredAt: Long,
)

/** Libros apagados. El libro no tiene tabla propia: es lo que va antes de " · " en el nombre del tema. */
@Entity(tableName = "disabled_books")
data class DisabledBookEntity(@PrimaryKey val name: String)

/** Capítulos apagados de un tema; el capítulo se reconoce por la fuente de sus preguntas. */
@Entity(
    tableName = "disabled_chapters",
    primaryKeys = ["topicId", "source"],
    foreignKeys = [
        ForeignKey(
            entity = CategoryEntity::class,
            parentColumns = ["id"],
            childColumns = ["topicId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
)
data class DisabledChapterEntity(val topicId: Long, val source: String)

// ------------------------------------------------------- filas de consultas

data class QuestionStatsRow(
    val questionId: Long,
    val timesAsked: Int,
    val timesWrong: Int,
    val lastAskedAt: Long?,
)

data class QuestionWithCategory(
    @Embedded val question: QuestionEntity,
    @ColumnInfo(name = "categoryName") val categoryName: String,
)

data class LastAnswerRow(
    val source: String,
    val result: Int,
    val answeredAt: Long,
)

data class SourceCount(
    val source: String,
    val total: Int,
)

data class StatsRow(
    val answered: Int,
    val correct: Int,
)

// --------------------------------------------------------------------- DAO

@Dao
interface QuestionDao {

    @Query(
        """
        SELECT c.id AS id, c.name AS name, c.enabled AS enabled, COUNT(q.id) AS questionCount
        FROM categories c LEFT JOIN questions q ON q.categoryId = c.id
        GROUP BY c.id ORDER BY c.name COLLATE NOCASE
        """,
    )
    fun observeCategories(): Flow<List<TopicRow>>

    @Query(
        """
        SELECT q.categoryId AS topicId, q.source AS source, COUNT(*) AS questionCount,
               NOT EXISTS (
                   SELECT 1 FROM disabled_chapters d WHERE d.topicId = q.categoryId AND d.source = q.source
               ) AS enabled
        FROM questions q
        WHERE q.source LIKE '% · Cap. %'
        GROUP BY q.categoryId, q.source
        """,
    )
    fun observeChapters(): Flow<List<ChapterRow>>

    @Query("SELECT name FROM disabled_books")
    fun observeDisabledBooks(): Flow<List<String>>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun disableBook(book: DisabledBookEntity)

    @Query("DELETE FROM disabled_books WHERE name = :name")
    suspend fun enableBook(name: String)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun disableChapter(chapter: DisabledChapterEntity)

    @Query("DELETE FROM disabled_chapters WHERE topicId = :topicId AND source = :source")
    suspend fun enableChapter(topicId: Long, source: String)

    @Query("DELETE FROM disabled_chapters WHERE topicId = :topicId")
    suspend fun enableAllChapters(topicId: Long)

    /** Enciende el libro; si por dentro estaba todo apagado, lo enciende completo (si no, no preguntaría nada). */
    @Transaction
    suspend fun turnOnBook(book: Book) {
        enableBook(book.name)
        if (book.copy(enabled = true).activeQuestions == 0) {
            book.levels.forEach {
                setCategoryEnabled(it.id, true)
                enableAllChapters(it.id)
            }
        }
    }

    /** Igual que [turnOnBook], para un nivel. */
    @Transaction
    suspend fun turnOnLevel(level: Level) {
        setCategoryEnabled(level.id, true)
        if (level.copy(enabled = true).activeQuestions == 0) enableAllChapters(level.id)
    }

    @Query("SELECT * FROM categories WHERE name = :name LIMIT 1")
    suspend fun findCategory(name: String): CategoryEntity?

    @Insert
    suspend fun insertCategory(category: CategoryEntity): Long

    @Query("UPDATE categories SET enabled = :enabled WHERE id = :id")
    suspend fun setCategoryEnabled(id: Long, enabled: Boolean)

    /** Las preguntas repetidas (mismo tema y enunciado) se ignoran: devuelven -1. */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertQuestions(questions: List<QuestionEntity>): List<Long>

    /** Completa la fuente de una pregunta que ya existía sin ella (bancos de versiones anteriores). */
    @Query(
        """
        UPDATE questions SET source = :source, sourceUrl = :sourceUrl
        WHERE categoryId = :categoryId AND statement = :statement AND (source IS NULL OR source = '')
        """,
    )
    suspend fun fillSource(categoryId: Long, statement: String, source: String, sourceUrl: String?)

    /** Borra una pregunta; su historial de respuestas se borra con ella (ON DELETE CASCADE). */
    @Delete
    suspend fun deleteQuestion(question: QuestionEntity)

    /** Borra una pregunta por id (la que no se puede leer: nunca se muestra, así que no se podría borrar desde la UI). */
    @Query("DELETE FROM questions WHERE id = :id")
    suspend fun deleteQuestionById(id: Long)

    @Query(
        """
        SELECT q.id FROM questions q JOIN categories c ON c.id = q.categoryId
        WHERE c.name = :topic AND q.statement = :statement
        """,
    )
    suspend fun findQuestion(topic: String, statement: String): Long?

    @Query("SELECT id FROM questions WHERE statement = :statement AND source LIKE '% · Cap. %' LIMIT 1")
    suspend fun findBookQuestion(statement: String): Long?

    @Query("UPDATE answer_log SET questionId = :to WHERE questionId = :from")
    suspend fun moveAnswers(from: Long, to: Long)

    /** Borra las repetidas y pasa su historial a la del libro. Si la del libro no está, no toca nada. */
    @Transaction
    suspend fun mergeRepeated(repeated: List<RepeatedQuestion>) {
        repeated.forEach {
            val old = findQuestion(it.topic, it.statement) ?: return@forEach
            val book = findBookQuestion(it.bookStatement) ?: return@forEach
            moveAnswers(from = old, to = book)
            deleteQuestionById(old)
        }
    }

    @Query("SELECT COUNT(*) FROM questions")
    suspend fun questionCount(): Int

    @Query(
        """
        SELECT q.id AS questionId,
               COUNT(l.id) AS timesAsked,
               COALESCE(SUM(CASE WHEN l.result IN (0, 2) THEN 1 ELSE 0 END), 0) AS timesWrong,
               MAX(l.answeredAt) AS lastAskedAt
        FROM questions q
        JOIN categories c ON c.id = q.categoryId
        LEFT JOIN answer_log l ON l.questionId = q.id
        WHERE c.enabled = 1
          AND NOT EXISTS (
              SELECT 1 FROM disabled_books b
              WHERE c.name = b.name OR substr(c.name, 1, length(b.name) + 3) = b.name || ' · '
          )
          AND NOT EXISTS (
              SELECT 1 FROM disabled_chapters d WHERE d.topicId = q.categoryId AND d.source = q.source
          )
        GROUP BY q.id
        """,
    )
    suspend fun candidateStats(): List<QuestionStatsRow>

    @Query("SELECT questionId FROM answer_log ORDER BY answeredAt DESC LIMIT :limit")
    suspend fun recentQuestionIds(limit: Int): List<Long>

    @Query(
        """
        SELECT q.*, c.name AS categoryName
        FROM questions q JOIN categories c ON c.id = q.categoryId
        WHERE q.id = :id
        """,
    )
    suspend fun questionWithCategory(id: Long): QuestionWithCategory?

    /** La última respuesta a cada pregunta de un libro. Con MAX, SQLite toma [LastAnswerRow.result] de esa misma fila. */
    @Query(
        """
        SELECT q.source AS source, l.result AS result, MAX(l.answeredAt) AS answeredAt
        FROM answer_log l JOIN questions q ON q.id = l.questionId
        WHERE l.result != -1 AND q.source LIKE '% · Cap. %'
        GROUP BY q.id
        """,
    )
    suspend fun lastAnswers(): List<LastAnswerRow>

    @Query("SELECT source AS source, COUNT(*) AS total FROM questions WHERE source LIKE '% · Cap. %' GROUP BY source")
    suspend fun questionsBySource(): List<SourceCount>

    /** Las preguntas cuya fuente empieza por [prefix]: las de un capítulo. */
    @Query("SELECT id FROM questions WHERE substr(source, 1, length(:prefix)) = :prefix")
    suspend fun questionIdsBySource(prefix: String): List<Long>

    @Insert
    suspend fun insertAnswer(answer: AnswerLogEntity)

    @Query(
        """
        SELECT COUNT(*) AS answered,
               COALESCE(SUM(CASE WHEN result = 1 THEN 1 ELSE 0 END), 0) AS correct
        FROM answer_log WHERE result IN (0, 1)
        """,
    )
    fun observeStats(): Flow<StatsRow>
}

// --------------------------------------------------------- base de datos

class Converters {
    @TypeConverter
    fun optionsToJson(options: List<String>): String = JSONArray(options).toString()

    @TypeConverter
    fun jsonToOptions(json: String): List<String> {
        val array = JSONArray(json)
        return List(array.length()) { array.getString(it) }
    }
}

@Database(
    entities = [
        CategoryEntity::class,
        QuestionEntity::class,
        AnswerLogEntity::class,
        DisabledBookEntity::class,
        DisabledChapterEntity::class,
    ],
    version = 3,
    exportSchema = false,
)
@TypeConverters(Converters::class)
abstract class AppDatabase : RoomDatabase() {
    abstract fun questionDao(): QuestionDao

    companion object {
        /** v2: fuente y enlace de cada pregunta. Conserva el historial. */
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE questions ADD COLUMN source TEXT")
                db.execSQL("ALTER TABLE questions ADD COLUMN sourceUrl TEXT")
            }
        }

        /** v3: libros y capítulos que se pueden apagar, y los temas del banco inicial unidos en «Preguntas generales». */
        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS `disabled_books` (`name` TEXT NOT NULL, PRIMARY KEY(`name`))")
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `disabled_chapters` (`topicId` INTEGER NOT NULL, " +
                        "`source` TEXT NOT NULL, PRIMARY KEY(`topicId`, `source`), " +
                        "FOREIGN KEY(`topicId`) REFERENCES `categories`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )",
                )
                db.execSQL(
                    "UPDATE OR IGNORE categories SET name = 'Preguntas generales · ' || " +
                        "CASE name WHEN 'Programación general' THEN 'Programación' ELSE name END " +
                        "WHERE name IN ('Programación general', 'Kotlin', 'Python', 'SQL', 'Git', 'HTTP y APIs')",
                )
            }
        }
    }
}
