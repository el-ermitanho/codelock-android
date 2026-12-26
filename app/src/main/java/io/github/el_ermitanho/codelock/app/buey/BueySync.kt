package io.github.el_ermitanho.codelock.app.buey

import android.content.Context
import androidx.core.content.edit
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.el_ermitanho.codelock.app.data.QuestionRepository
import io.github.el_ermitanho.codelock.app.di.ApplicationScope
import io.github.el_ermitanho.codelock.app.domain.BueyConnection
import io.github.el_ermitanho.codelock.app.domain.BueyLink
import io.github.el_ermitanho.codelock.app.registro.Registro
import java.util.concurrent.CancellationException
import javax.inject.Inject
import javax.inject.Singleton
import javax.net.ssl.SSLException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/** Cómo va la conexión con El Buey. */
enum class BueyStatus(val text: String) {
    OFF("En el celular, abre El Buey: Ajustar → CodeLock → Conectar CodeLock."),
    SEARCHING("Buscando tu PC…"),
    UP_TO_DATE("Al día: tus aciertos ya están en El Buey."),
    AWAY("No encuentro tu PC. Envío tus aciertos cuando aparezca."),
    NO_CERTIFICATE("Falta instalar en el celular el certificado de El Buey."),
    BAD_KEY("La clave ya no sirve. Conecta otra vez desde El Buey."),
    NO_PLAN("Conectado. Falta cargar tu plan en El Buey."),
}

/**
 * Le cuenta a [El Buey](https://github.com/el-ermitanho/el-buey) cómo vas en cada capítulo y trae los que ya viste y te
 * falta dominar, para preguntarlos más. Solo viajan el código del capítulo, los aciertos y la hora.
 *
 * Se envían siempre todos los capítulos: así no hay que llevar la cuenta de lo pendiente, y repetir no cambia nada.
 */
@Singleton
class BueySync @Inject constructor(
    @ApplicationContext private val context: Context,
    private val repository: QuestionRepository,
    @ApplicationScope private val scope: CoroutineScope,
) {
    private val prefs = context.getSharedPreferences("buey", Context.MODE_PRIVATE)
    private val turn = Mutex()
    private var pending: Job? = null

    val connection: BueyConnection?
        get() = BueyLink.parse(prefs.getString("address", null), prefs.getString("key", null))

    private val _status = MutableStateFlow(if (connection == null) BueyStatus.OFF else BueyStatus.SEARCHING)
    val status: StateFlow<BueyStatus> = _status.asStateFlow()

    fun connect(c: BueyConnection) {
        prefs.edit(commit = true) { putString("address", c.address).putString("key", c.key) }
        _status.value = BueyStatus.SEARCHING
        BueyJob.schedule(context, true)
        syncSoon(0)
    }

    fun disconnect() {
        pending?.cancel()
        prefs.edit(commit = true) { clear() }
        _status.value = BueyStatus.OFF
        BueyJob.schedule(context, false)
        scope.launch { repository.setPriorityChapters(emptySet()) }
    }

    /** Al abrir la app: retoma lo que se sabía sin esperar al PC y vuelve a preguntar. */
    fun start() {
        BueyJob.schedule(context, connection != null)
        if (connection == null) return
        scope.launch { repository.setPriorityChapters(prefs.getStringSet("priority", null).orEmpty()) }
        syncSoon(0)
    }

    /** Junta varias respuestas seguidas en un solo envío. */
    @Synchronized
    fun syncSoon(waitMs: Long = 2_000) {
        if (connection == null) return
        pending?.cancel()
        pending = scope.launch {
            delay(waitMs)
            sync()
        }
    }

    suspend fun sync() = turn.withLock {
        val c = connection ?: return@withLock
        val result = try {
            val scores = JSONArray()
            repository.chapterScores().forEach {
                scores.put(JSONObject().put("codigo", it.chapter.code).put("aciertos", it.correct).put("cuando", it.answeredAt))
            }
            val answer = withContext(Dispatchers.IO) { BueyClient.post(c, JSONObject().put("resultados", scores).toString()) }
            val list = JSONObject(answer).optJSONArray("porPracticar") ?: JSONArray()
            val codes = List(list.length()) { list.optString(it) }.toSet()
            // Pudiste desconectar mientras respondía.
            if (connection != c) return@withLock
            prefs.edit { putStringSet("priority", codes) }
            repository.setPriorityChapters(codes)
            Registro.evento("BUEY", "al día", "capítulos" to scores.length(), "por practicar" to codes.size)
            BueyStatus.UP_TO_DATE
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Sin el mensaje: trae la dirección del PC.
            Registro.evento("BUEY", "no pude", "por" to e.javaClass.simpleName)
            when {
                e is SSLException -> BueyStatus.NO_CERTIFICATE
                e is BueyException && e.code == 401 -> BueyStatus.BAD_KEY
                e is BueyException && e.code == 409 -> BueyStatus.NO_PLAN
                else -> BueyStatus.AWAY
            }
        }
        if (connection == c) _status.value = result
    }
}
