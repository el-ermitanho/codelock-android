package io.github.el_ermitanho.codelock.app

import android.app.Application
import android.util.Log
import io.github.el_ermitanho.codelock.app.buey.BueySync
import io.github.el_ermitanho.codelock.app.data.QuestionImporter
import io.github.el_ermitanho.codelock.app.data.QuestionRepository
import io.github.el_ermitanho.codelock.app.di.ApplicationScope
import io.github.el_ermitanho.codelock.app.registro.Registro
import io.github.el_ermitanho.codelock.app.unlock.Notifications
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

@HiltAndroidApp
class CodeLockApp : Application() {

    @Inject lateinit var importer: QuestionImporter
    @Inject lateinit var repository: QuestionRepository

    @Inject lateinit var buey: BueySync

    @Inject
    @field:ApplicationScope
    lateinit var appScope: CoroutineScope

    override fun onCreate() {
        // La migración desde la app vieja ya terminó (auditoría del 6 dic): se borra la copia que pudo quedar
        // en el almacenamiento externo, que en Android 8-10 otras apps podían leer o reemplazar.
        runCatching { java.io.File(getExternalFilesDir(null), "migracion").takeIf { it.exists() }?.deleteRecursively() }
        super.onCreate()
        Notifications.createChannels(this)
        syncSeed()
    }

    /**
     * Carga los bancos incluidos en la app (todos los .json de assets: questions_seed.json,
     * programacion-desde-cero.json...) en cada arranque. Las repetidas se ignoran, así que solo
     * agrega las preguntas nuevas de una actualización y completa las fuentes que falten.
     */
    private fun syncSeed() {
        appScope.launch {
            val banks = assets.list("").orEmpty().filter { it.endsWith(".json") }.sorted()
            for (bank in banks) {
                runCatching {
                    val json = assets.open(bank).bufferedReader().use { it.readText() }
                    importer.importJson(json)
                }.onSuccess { Log.i("CodeLock", "Banco $bank: ${it.summary}"); Registro.evento("CODELOCK", "info", "detalle" to "Banco $bank: ${it.summary}") }
                    .onFailure { Log.w("CodeLock", "No se pudo cargar $bank", it); Registro.error("CODELOCK", it, "detalle" to "No se pudo cargar $bank") }
            }
            // Después de cargar los libros: las repetidas necesitan su equivalente para pasarle el historial.
            runCatching { repository.mergeRepeated() }
                .onFailure { Registro.error("CODELOCK", it, "detalle" to "No se pudieron unir las repetidas") }
            // Después de los bancos: necesita las preguntas de cada capítulo.
            buey.start()
        }
    }
}
