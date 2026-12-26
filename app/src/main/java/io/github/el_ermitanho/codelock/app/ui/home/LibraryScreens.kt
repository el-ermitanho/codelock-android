package io.github.el_ermitanho.codelock.app.ui.home

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import io.github.el_ermitanho.arcanos.ui.ArcanosEspacios
import io.github.el_ermitanho.codelock.app.R
import io.github.el_ermitanho.codelock.app.domain.Book
import io.github.el_ermitanho.codelock.app.domain.BookChapter
import io.github.el_ermitanho.codelock.app.domain.Level

/** Un libro por dentro: sus niveles. */
@Composable
fun BookScreen(
    book: Book,
    onBack: () -> Unit,
    onToggleBook: (Boolean) -> Unit,
    onToggleLevel: (Level, Boolean) -> Unit,
    onOpenLevel: (Level) -> Unit,
) {
    SelectionScreen(title = book.name, onBack = onBack) {
        item {
            SelectionRow(
                name = "Incluir en las preguntas",
                detail = questionsLabel(book.activeQuestions, book.questionCount),
                checked = book.enabled,
                onToggle = onToggleBook,
            )
        }
        items(book.levels, key = { it.id }) { level ->
            SelectionRow(
                name = level.name,
                detail = questionsLabel(level.activeQuestions, level.questionCount),
                checked = level.enabled,
                onToggle = { onToggleLevel(level, it) },
                toggleEnabled = book.enabled,
                onOpen = if (level.chapters.isEmpty()) null else ({ onOpenLevel(level) }),
            )
        }
    }
}

/** Un nivel por dentro: sus capítulos. */
@Composable
fun LevelScreen(
    book: Book,
    level: Level,
    onBack: () -> Unit,
    onToggleLevel: (Boolean) -> Unit,
    onToggleChapter: (BookChapter, Boolean) -> Unit,
) {
    // En un libro sin niveles, este interruptor es el del libro.
    val canToggle = book.single || book.enabled
    SelectionScreen(title = level.name, onBack = onBack) {
        item {
            SelectionRow(
                name = "Incluir en las preguntas",
                detail = if (canToggle) {
                    questionsLabel(level.activeQuestions, level.questionCount)
                } else {
                    "El libro está apagado"
                },
                checked = level.enabled,
                onToggle = onToggleLevel,
                toggleEnabled = canToggle,
            )
        }
        items(level.chapters, key = { it.source }) { chapter ->
            SelectionRow(
                name = chapter.name,
                detail = "${chapter.questionCount} preguntas",
                checked = chapter.enabled,
                onToggle = { onToggleChapter(chapter, it) },
                toggleEnabled = book.enabled && level.enabled,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SelectionScreen(title: String, onBack: () -> Unit, content: LazyListScope.() -> Unit) {
    BackHandler(onBack = onBack)
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(title) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(painterResource(R.drawable.ic_arrow_back), contentDescription = "Volver")
                    }
                },
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(ArcanosEspacios.Esp4),
            verticalArrangement = Arrangement.spacedBy(ArcanosEspacios.Esp3),
            content = content,
        )
    }
}

/** Fila con interruptor. Con [onOpen], tocarla entra a lo que hay dentro. */
@Composable
fun SelectionRow(
    name: String,
    detail: String,
    checked: Boolean,
    onToggle: (Boolean) -> Unit,
    toggleEnabled: Boolean = true,
    onOpen: (() -> Unit)? = null,
) {
    val content = @Composable {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = ArcanosEspacios.Esp4, vertical = ArcanosEspacios.Esp2),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(ArcanosEspacios.Esp2),
        ) {
            Column(Modifier.weight(1f)) {
                Text(name)
                Text(
                    detail,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (onOpen != null) {
                Icon(
                    painterResource(R.drawable.ic_chevron_right),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Switch(
                checked = checked,
                onCheckedChange = onToggle,
                enabled = toggleEnabled,
                modifier = Modifier.semantics { contentDescription = name },
            )
        }
    }
    if (onOpen == null) Card { content() } else Card(onClick = onOpen) { content() }
}

fun questionsLabel(active: Int, total: Int): String =
    if (active == total) "$total preguntas" else "$active de $total preguntas activas"
