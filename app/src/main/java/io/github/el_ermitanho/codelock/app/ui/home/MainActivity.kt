package io.github.el_ermitanho.codelock.app.ui.home

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import dagger.hilt.android.AndroidEntryPoint
import io.github.el_ermitanho.arcanos.ui.ArcanosTema
import io.github.el_ermitanho.arcanos.ui.arcanosFamiliasGoogle
import io.github.el_ermitanho.codelock.app.R
import io.github.el_ermitanho.codelock.app.domain.Chapter
import io.github.el_ermitanho.codelock.app.ui.question.QuestionActivity

private val familias by lazy { arcanosFamiliasGoogle(R.array.arcanos_fuentes_certs) }

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    private val viewModel: HomeViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) receive(intent)
        setContent {
            ArcanosTema(familias = familias) {
                HomeScreen(viewModel)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        receive(intent)
    }

    /** Los enlaces de El Buey: `codelock://conectar?…` y `codelock://practicar?codigo=docker-practico/03`. */
    private fun receive(intent: Intent) {
        val link = intent.data?.takeIf { intent.action == Intent.ACTION_VIEW && it.scheme == "codelock" } ?: return
        when (link.host) {
            "conectar" -> viewModel.offerBuey(link.getQueryParameter("direccion"), link.getQueryParameter("clave"))
            "practicar" -> Chapter.parse(link.getQueryParameter("codigo"))?.let { startActivity(QuestionActivity.practice(this, it)) }
        }
    }
}
