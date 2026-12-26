package io.github.el_ermitanho.codelock.app.data

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.el_ermitanho.codelock.app.domain.ChapterSource
import javax.inject.Inject
import javax.inject.Singleton

/** Los libros que trae la app: «Docker y contenedores: guía práctica» es el banco `docker-practico.json`. */
@Singleton
class BookIndex @Inject constructor(@ApplicationContext private val context: Context) {
    /** Título → nombre del banco. Lee solo el comienzo de cada archivo; se llama fuera del hilo principal. */
    val bookByTitle: Map<String, String> by lazy {
        context.assets.list("").orEmpty().filter { it.endsWith(".json") }.mapNotNull { file ->
            runCatching {
                val start = CharArray(START_CHARS)
                val n = context.assets.open(file).bufferedReader().use { it.read(start) }
                ChapterSource.titleOf(String(start, 0, n.coerceAtLeast(0)))?.let { it to file.removeSuffix(".json") }
            }.getOrNull()
        }.toMap()
    }

    val titleByBook: Map<String, String> by lazy { bookByTitle.entries.associate { (title, book) -> book to title } }

    private companion object {
        const val START_CHARS = 4_000
    }
}
