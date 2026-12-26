package io.github.el_ermitanho.codelock.app.ui.question

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import io.github.el_ermitanho.codelock.app.domain.Chapter
import io.github.el_ermitanho.codelock.app.unlock.Notifications
import io.github.el_ermitanho.codelock.app.unlock.QuestionLauncher
import dagger.hilt.android.AndroidEntryPoint
import io.github.el_ermitanho.arcanos.ui.ArcanosTema
import io.github.el_ermitanho.arcanos.ui.arcanosFamiliasGoogle
import io.github.el_ermitanho.codelock.app.R

private val familias by lazy { arcanosFamiliasGoogle(R.array.arcanos_fuentes_certs) }

/** Pantalla que aparece al desbloquear (o al tocar la notificación de pregunta). */
@AndroidEntryPoint
class QuestionActivity : ComponentActivity() {

    private val viewModel: QuestionViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        QuestionLauncher.markOpened()
        viewModel.start(Chapter.parse(intent.getStringExtra(EXTRA_CHAPTER)))
        enableEdgeToEdge()
        Notifications.cancelQuestionPrompt(this)
        setContent {
            ArcanosTema(familias = familias) {
                QuestionScreen(onClose = { finish() }, viewModel = viewModel)
            }
        }
    }

    /** Si la pantalla ya estaba abierta (singleTask), también cuenta como abierta. */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        QuestionLauncher.markOpened()
        // Un desbloqueo no interrumpe el capítulo que estás practicando.
        Chapter.parse(intent.getStringExtra(EXTRA_CHAPTER))?.let(viewModel::practice)
        Notifications.cancelQuestionPrompt(this)
    }

    companion object {
        private const val EXTRA_CHAPTER = "chapter"

        /** Las preguntas de un capítulo, seguidas y con resultado al final. */
        fun practice(context: Context, chapter: Chapter): Intent = intent(context).putExtra(EXTRA_CHAPTER, chapter.code)

        fun intent(context: Context): Intent =
            Intent(context, QuestionActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
}
